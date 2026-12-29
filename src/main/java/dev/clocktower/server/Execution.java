package dev.clocktower.server;

import dev.clocktower.server.CircleStage.Playing;
import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

/**
 * An execution at the centre of the circle, in one of the {@link ExecutionStyle styles}. Every style brings the
 * player's stand-in to the centre, tolls the bell three times, then shows what happens to them: death, in a way that
 * fits the style, or survival. Then everything is cleared away and the player is back in their seat. Each style is a
 * class of its own: it writes its scene, and says how that scene is seen. One is made for each execution.
 */
abstract class Execution extends Show {
	/** When each part of an execution happens, in ticks from its start (20 ticks = 1 second). */
	static final int TOLL_1 = 32;
	static final int TOLL_2 = 52;
	static final int TOLL_3 = 72;
	static final int STRIKE = 91;
	static final int AFTERMATH = 96;
	static final int LEAVE = 136;
	static final int END = 158;

	/** Every execution prop has this tag, so one command removes them all. */
	static final String EXEC = "ct_exec";

	/** The stand-in of the player being executed. */
	static final String CONDEMNED = "ct_condemned";
	static final String EXECUTIONER = "ct_executioner";

	/**
	 * A figure's name picks its clip in the animation pack (Entity Model Features), which plays it by itself from the
	 * moment the figure appears: so the times a style acts to are the pack's too, and its clips use the same ones. More
	 * than one style keeps these: the axe (or the hammer) lands; and a survivor gets up, or is let go, between the two.
	 */
	static final int AXE_CHOP = STRIKE + 2;
	static final int RISE_FROM = 112;
	static final int RISE_TO = 124;

	/** How far the stand-in is lowered to kneel: its hips come down to just above the floor. */
	static final double KNEEL_DEPTH = 0.625;

	/** The condemned's name over the show, and how high over the floor it floats: clear of their head and the centre's own text. */
	static final String NAME = "ct_name";
	static final double NAME_HEIGHT = 2.75;

	/** How near the middle an execution's camera comes, when the condemned's seat is nearer than its staging asks. */
	private static final double CAMERA_NEAR = 2.4;
	/** How far in front of the middle of the condemned's seat the camera is: over the front of its cushion. */
	private static final double CAMERA_BEFORE_SEAT = 0.35;

	/** An execution in a style, yet to be played. */
	static Execution of(CircleStage stage, ExecutionStyle style) {
		return switch (style) {
			case AXE -> new AxeExecution(stage);
			case GUILLOTINE -> new GuillotineExecution(stage);
			case PYRE -> new PyreExecution(stage);
			case ANVIL -> new AnvilExecution(stage);
			case JUDGEMENT -> new JudgementExecution(stage);
			case HANGING -> new HangingExecution(stage);
			case DROWNING -> new DrowningExecution(stage);
			case CRUCIFIXION -> new CrucifixionExecution(stage);
			case GAS_CHAMBER -> new GasChamberExecution(stage);
			case FIRING_SQUAD -> new FiringSquadExecution(stage);
			case ELECTROCUTION -> new ElectrocutionExecution(stage);
			case IMPALEMENT -> new ImpalementExecution(stage);
			case BOILING -> new BoilingExecution(stage);
			case BURIAL -> new BurialExecution(stage);
		};
	}

	/**
	 * How an execution is seen, as its scene is written: the yaw from the middle of the circle towards the camera, how
	 * high the camera's eye is and how far from the middle it may stand, what it looks at (from the middle), and the
	 * tick at which the condemned is seen to die (their seat keeps its look until then).
	 */
	record Staging(double from, double eye, double far, double[] lookAt, int dead) {
	}

	private final Staging staging;
	/** Where the execution is seen from, as its staging asks: a style that cuts away for a moment comes back to it. */
	Camera camera;

	/** What a scene says of its survivor: how high their chest is (the totem that spares them comes out of it), and their name. */
	double survivorChest = 1.2;
	double nameHeight = NAME_HEIGHT;
	/** Where their name is, east and south of the middle as the scene is written (it is in front of whatever stands there). */
	private double nameEast;
	private double nameSouth;

	/** When a survivor's name turns gold (later where something is in the way of it until then). */
	int sparedName = AFTERMATH + 2;

	Execution(CircleStage stage, Staging staging) {
		super(stage);
		this.staging = staging;
	}

	/** What the style does to the condemned, from their coming to the centre to the last of it. */
	abstract void scene(SeatView seat, boolean dies);

	/** How many ticks into the execution the condemned is seen to die or be spared; 0 when none would be shown. */
	int outcomeTicks() {
		return circle().placed() && stage.settings().executionAnimation() ? staging.dead() : 0;
	}

	/** Shows the execution. */
	void play(Playing playing, boolean dies) {
		Settings.Circle c = circle();
		if (outcomeTicks() == 0) {
			return;
		}
		SeatView seat = playing.about();
		// The scene is turned to show its best side to the condemned's own seat, which stands empty: the camera is there.
		Spot own = spot(seat);
		turned = own == null ? 0 : CircleStage.yawToward(own.ox(), own.oz()) - staging.from();
		camera = cameraFor(own == null ? 3 : Math.hypot(own.x() - c.x(), own.z() - c.z()));
		// Everyone watches as a spectator from the camera, a stand-in in each of their seats; the condemned too. Their
		// seat keeps its look, mark and all, until it is seen how this ends: nothing in the square tells it before.
		watched(playing, camera);
		at(0, seatLabel(seat, false), in() + "playsound minecraft:block.bell.resonate master @a " + centre(0) + " 2 0.6");
		// The voting clock lies at the centre, where this happens: it is out of sight until the show is over.
		clockOutOfSight();
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			at(toll, in() + "playsound minecraft:block.bell.use master @a " + centre(0) + " 3 0.5");
		}
		scene(seat, dies);
		// (Spared, or executed though they were dead already, they are as they were.)
		stage.cue(staging.dead(), () -> stage.seenToBe(seat.seatId(), !dies && stage.looksAlive(seat.seatId())));
		if (dies) {
			at(AFTERMATH, soulFire());
		} else {
			spared(seat);
		}
		stage.over(playing, EXEC);
	}

	/** A camera of the execution being staged, at a place written as its scene is: turned with it. */
	Camera cameraAt(double x, double y, double z, double lookX, double lookY, double lookZ) {
		double[] eye = turnedXz(x, z);
		double[] look = turnedXz(lookX, lookZ);
		return new Camera(new double[] {eye[0], y, eye[1]}, new double[] {look[0], lookY, look[1]});
	}

	/** The camera the staging asks for, as near as the condemned's seat ({@code seatFar} from the middle) lets it stand. */
	private Camera cameraFor(double seatFar) {
		Settings.Circle c = circle();
		// (A staging that asks for a camera nearer the middle than any seat is has it there: the grave's, which looks
		// down into it from over its foot.)
		double far = staging.far() < CAMERA_NEAR ? staging.far() : Math.clamp(seatFar - CAMERA_BEFORE_SEAT, CAMERA_NEAR, staging.far());
		double a = Math.toRadians(staging.from());
		return cameraAt(c.x() - Math.sin(a) * far, c.y() + staging.eye(), c.z() + Math.cos(a) * far,
			c.x() + staging.lookAt()[0], c.y() + staging.lookAt()[1], c.z() + staging.lookAt()[2]);
	}

	// ================================================================ the condemned's name, and the spared

	/**
	 * The condemned's name, floating over the middle of the circle while they are executed. (The stand-in's own name
	 * is its clip's, and isn't shown.)
	 */
	String nameOver(SeatView seat, double height) {
		return nameOver(seat, 0, height, 0);
	}

	/** The condemned's name, {@code east} and {@code south} of the middle as the scene is written, and {@code height} over the floor. */
	String nameOver(SeatView seat, double east, double height, double south) {
		nameEast = east;
		nameHeight = height;
		nameSouth = south;
		String name = CircleStage.escape(seat.name());
		return in() + "summon minecraft:text_display " + nameAt(0) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\","
			+ "teleport_duration:1,shadow:1b,background:0,text:{text:\"" + name + "\",color:\"white\"}}";
	}

	/** Where the condemned's name is, {@code up} blocks over where it was put. */
	private String nameAt(double up) {
		Settings.Circle c = circle();
		return xyz(c.x() + nameEast, c.y() + nameHeight + up, c.z() + nameSouth);
	}

	/**
	 * They survive the execution, and are shown to be spared as a player is who holds a totem of undying: the totem pops
	 * out of them, glowing, rocks as it rises, and bursts in sparks with a chime; their name over the show turns gold,
	 * with "spared!" over it. (How they take it, relief and then joy, is their stand-in's acting.)
	 */
	private void spared(SeatView seat) {
		String totem = "ct_totem";
		double chest = survivorChest;
		List<String> pop = new ArrayList<>(totem());
		pop.add(in() + "summon minecraft:item_display " + centre(chest) + " {Tags:[" + tags(EXEC, totem) + "],billboard:\"center\",teleport_duration:14,"
			+ "brightness:{sky:15,block:15},item:{id:\"minecraft:totem_of_undying\",count:1},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.05, 0.05, 0.05)
			+ "}");
		at(AFTERMATH, pop);
		at(AFTERMATH + 1, reshape(totem, 5, transform(0, 0, 0, NO_ROTATION, 1.1, 1.1, 1.1)));
		glide(AFTERMATH + 2, totem, 1.15, 14);
		// It rocks from side to side as it rises.
		at(AFTERMATH + 6, reshape(totem, 4, transform(0, 0, 0, aboutZ(14), 1.1, 1.1, 1.1)));
		at(AFTERMATH + 10, reshape(totem, 4, transform(0, 0, 0, aboutZ(-14), 1.1, 1.1, 1.1)));
		at(AFTERMATH + 14, reshape(totem, 4, transform(0, 0, 0, aboutZ(6), 1.25, 1.25, 1.25)));
		// And it bursts.
		String burst = centre(chest + 1.15);
		at(AFTERMATH + 19, reshape(totem, 3, transform(0, 0, 0, NO_ROTATION, 0.01, 0.01, 0.01)),
			in() + "particle minecraft:totem_of_undying " + burst + " 0.2 0.2 0.2 0.25 50 force",
			in() + "particle minecraft:end_rod " + burst + " 0.1 0.1 0.1 0.05 20 force",
			in() + "particle minecraft:happy_villager " + centre(chest) + " 0.6 0.7 0.6 0 16 force",
			in() + "playsound minecraft:entity.player.levelup master @a " + centre(1) + " 1.5 1.1",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + centre(1) + " 2 1.3");
		at(AFTERMATH + 23, "kill @e[tag=" + totem + "]");
		// Their name turns gold, with "spared!" over it.
		String name = CircleStage.escape(seat.name());
		at(sparedName, "kill @e[tag=" + NAME + "]",
			in() + "summon minecraft:text_display " + nameAt(0) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
				+ "shadow:1b,background:0,brightness:{sky:15,block:15},text:{text:\"" + name + "\",color:\"gold\",bold:true}}",
			in() + "summon minecraft:text_display " + nameAt(0.3) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
				+ "shadow:1b,background:0,brightness:{sky:15,block:15},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.8, 0.8, 0.8)
				+ ",text:{text:\"spared!\",color:\"yellow\",italic:true}}");
	}

	// ================================================================ the executioner

	/** How far a figure's right hand is from its middle, to its right: the player model's shoulder (5 pixels). */
	static final double RIGHT_HAND = 0.3125;

	/**
	 * The executioner appears in a puff of smoke, facing {@code yaw}, holding an item. Its name is its {@code clip}:
	 * the animation pack plays what an executioner of that name does (raising the axe and striking, pulling the rope,
	 * lighting the pyre ...), in time with the show. No {@code item}: empty hands.
	 */
	List<String> executioner(String clip, String item, double x, double z, float yaw) {
		Settings.Circle c = circle();
		return List.of(figure(xyz(x, c.y(), z), yaw, "executioner", clip, item == null ? null : "{id:\"" + item + "\",count:1}", EXEC, EXECUTIONER),
			smoke(x, z));
	}

	/** An executioner that holds one of the mod's own things (a musket, a paddle), standing at a height. */
	String armed(String clip, String thing, double x, double y, double z, float yaw) {
		return figure(xyz(x, y, z), yaw, "executioner", clip, modelItem(thing), EXEC, EXECUTIONER);
	}

	/** The executioner is gone in a puff of smoke. */
	void executionerLeaves(int tick, double x, double z) {
		at(tick, smoke(x, z));
		vanish(tick, EXECUTIONER);
	}

	/** The puff of smoke the executioner comes and goes in. */
	String smoke(double x, double z) {
		return in() + "particle minecraft:large_smoke " + xyz(x, circle().y() + 1, z) + " 0.25 0.6 0.25 0.01 25 force";
	}

	private List<String> soulFire() {
		return List.of(in() + "particle minecraft:soul_fire_flame " + centre(1) + " 0.3 0.7 0.3 0.02 60 force",
			in() + "particle minecraft:large_smoke " + centre(1) + " 0.3 0.7 0.3 0.01 30 force",
			in() + "playsound minecraft:entity.wither.ambient master @a " + centre(0) + " 2 0.6");
	}

	// ================================================================ what is left of the condemned

	/** The player's head on its own, as an item display (for a head that has left its body). */
	String head(String pos, SeatView seat, String transformation, String... tags) {
		return in() + "summon minecraft:item_display " + pos + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "item_display:\"fixed\",item:" + headItem(seat.name())
			+ ",transformation:" + transformation + "}";
	}

	private static String headItem(String name) {
		return "{id:\"minecraft:player_head\",count:1" + (knownName(name) ? ",components:{\"minecraft:profile\":{name:\"" + name + "\"}}" : "") + "}";
	}

	/** What the charred bones are called. The animation pack has no part for them: they only stand there. */
	static final String BONES_NAME = "ct.bones";

	/**
	 * Charred bones, burning or not: a body model in the mod's "bones" skin. (Not a skeleton: monsters can't be
	 * summoned on Peaceful.)
	 */
	String bones(String pos, float yaw, boolean burning) {
		return bones(pos, yaw, burning, 1);
	}

	/** Charred bones of a size (1 is a body's own). */
	String bones(String pos, float yaw, boolean burning, double size) {
		return bones("ct_bones", pos, yaw, burning, size);
	}

	/** Charred bones with a tag of their own: the condemned's are "ct_bones". */
	String bones(String tag, String pos, float yaw, boolean burning, double size) {
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(EXEC, tag) + "],profile:{texture:\"clocktower:entity/figure/bones\","
			+ "model:\"wide\"},CustomName:\"" + BONES_NAME + "\",hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,"
			+ (burning ? "HasVisualFire:1b," : "") + (size == 1 ? "" : "attributes:[{id:\"minecraft:scale\",base:" + num(size) + "d}],")
			+ "Rotation:[" + num(yaw(yaw)) + "f,0f]}";
	}

	/** Sets the size of the figure with this tag (1 is its own). */
	String size(String tag, double size) {
		return "attribute @e[tag=" + tag + ",limit=1] minecraft:scale base set " + num(size);
	}

	/**
	 * The charred bones crumble where they stand, into a heap of ash: gone in a puff of dust. They get no death
	 * scene of their own (a dying figure turns red and topples over, which doesn't suit bones).
	 */
	void crumble(int tick) {
		Settings.Circle c = circle();
		vanish(tick, "ct_bones");
		at(tick,
			in() + "particle minecraft:block{block_state:\"minecraft:coal_block\"} " + centre(0.8) + " 0.2 0.5 0.2 0.1 50 force",
			in() + "particle minecraft:ash " + centre(0.6) + " 0.4 0.5 0.4 0.01 60 force",
			in() + "playsound minecraft:entity.skeleton.death master @a " + centre(0) + " 1.5 0.6");
		at(tick + 1, ash(c.x(), c.y(), c.z()));
	}

	/** A low heap of ash on the floor. */
	private String ash(double x, double y, double z) {
		return model("ash", x, y, z, 0, EXEC, "ct_ash");
	}

	// ================================================================ ropes

	/** The stake behind the pyre's condemned: how far behind them it is, and half how thick. */
	private static final double STAKE_AT = -0.39;
	private static final double STAKE_HALF = 0.11;

	/** The ropes that tie the condemned to a stake. */
	static final String BOUND = "ct_bound";

	/**
	 * The condemned, standing at {@code z} with a stake behind them, is tied to it at {@code tick}: a rope round their
	 * chest, and one round their legs at {@code legs} over the floor, each round the stake too.
	 */
	void tieToTheStake(int tick, double z, double legs) {
		Settings.Circle c = circle();
		List<String> tied = new ArrayList<>();
		for (double[] band : new double[][] {{1.18, 0.53}, {legs, 0.28}}) {
			for (double[] bar : binding(band[0], band[1])) {
				tied.add(rope(c.x(), c.y(), z, bar[0], bar[1], bar[2], bar[3], bar[4], bar[5], 0, EXEC, BOUND));
			}
		}
		tied.add(in() + "playsound minecraft:item.lead.tied master @a " + centre(1) + " 1.5 0.8");
		at(tick, tied);
	}

	/** Spared at the stake, they are untied before they throw their arms up. */
	void untie() {
		at(RISE_FROM, "kill @e[tag=" + BOUND + "]", in() + "playsound minecraft:item.lead.break master @a " + centre(1) + " 1.5 0.9");
	}

	/**
	 * A rope round the condemned and the stake behind them, at a height and {@code out} to either side (round their
	 * arms, at the chest): a band across their front, one along each side back to the stake, and one round the back of
	 * the stake (each as x, y, z from, then width, height, depth).
	 */
	private static double[][] binding(double height, double out) {
		double band = 0.06;
		double front = 0.14;
		double back = STAKE_AT - STAKE_HALF - band;
		return new double[][] {
			{-out, height, front, 2 * out, band, band},
			{-out - band, height, back, band, band, front + band - back},
			{out, height, back, band, band, front + band - back},
			{-out, height, back, 2 * out, band, band},
		};
	}

	/** A length of rope is made a block long and this thick. */
	private static final double ROPE_THICK = 0.125;

	/** The shape of a length of rope that runs {@code along} an axis: it fills the box from (tx, ty, tz) by its display, sx by sy by sz. */
	static String ropeShape(char along, double tx, double ty, double tz, double sx, double sy, double sz) {
		return shape(tx + sx / 2, ty + sy / 2, tz + sz / 2, Quat.NONE, along == 'x' ? sx : sx / ROPE_THICK, along == 'y' ? sy : sy / ROPE_THICK,
			along == 'z' ? sz : sz / ROPE_THICK);
	}

	/**
	 * A length of rope, by a display at (x, y, z): it fills the box from (tx, ty, tz), sx by sy by sz, and runs along
	 * the longest of the three.
	 */
	String rope(double x, double y, double z, double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks, String... tags) {
		return band("rope", x, y, z, tx, ty, tz, sx, sy, sz, teleportTicks, tags);
	}

	/** A band made as rope is (a "strap" of leather, a "cable"): it fills the box from (tx, ty, tz) by its display, and runs along the longest of the three. */
	String band(String kind, double x, double y, double z, double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks,
			String... tags) {
		char along = sy >= sx && sy >= sz ? 'y' : sx >= sz ? 'x' : 'z';
		return model(along == 'y' ? kind : kind + "_" + along, x, y, z, ropeShape(along, tx, ty, tz, sx, sy, sz), teleportTicks, tags);
	}

	// ================================================================ bodies that kneel, lie down and get up

	/**
	 * Moves a figure up or down so that it is drawn at {@code height} (in blocks, from where it is at {@code from}) at each
	 * tick from {@code from} to {@code to}: a step a tick, taken {@link #BODY_LAG} ticks early. For a body whose limbs the
	 * animation pack moves at those same ticks, so that body and limbs go together.
	 */
	void follow(String tag, int from, int to, IntToDoubleFunction height) {
		double done = Math.round(height.applyAsDouble(from) * 1000) / 1000.0;
		for (int t = from + 1; t <= to; t++) {
			double target = Math.round(height.applyAsDouble(t) * 1000) / 1000.0;
			if (Math.abs(target - done) > 1e-9) {
				at(t - BODY_LAG, nudge(tag, target - done));
			}
			done = target;
		}
	}

	/** Easing in and out, as the animation pack's clips do: 0 until {@code from}, 1 from {@code to}. */
	static double ease(double at, double from, double to) {
		double part = Math.clamp((at - from) / (to - from), 0, 1);
		return part * part * (3 - 2 * part);
	}

	/** A leg of the player model: how long it is and half how thick, in pixels (sixteenths of a block). */
	private static final double LEG = 12;
	private static final double LEG_HALF = 2;

	/**
	 * How far down a kneeling stand-in is, when the pack has turned its legs back by {@code k} of a right angle: just
	 * enough for its legs to rest on the floor and not go through it ({@link #KNEEL_DEPTH} once they lie flat).
	 */
	static double kneelDepth(double k) {
		double turn = k * Math.PI / 2;
		return Math.max(0, LEG - LEG * Math.cos(turn) - LEG_HALF * Math.sin(turn)) / 16;
	}

	/** How much of the way Minecraft lays a body down, or gets it up, each tick (its swimming pose). */
	static final double LIE_STEP = 0.09;

	/** How far a body getting up (from lying) still is from standing, {@code ticks} after it began, as the mod draws it. */
	static double stillLying(int ticks) {
		double lying = Math.clamp(1 - LIE_STEP * ticks, 0, 1);
		return lying * lying * (3 - 2 * lying);
	}

	/**
	 * Stands a stand-in up that was lying down, at a place. The place has to be given again: when a figure's pose makes
	 * it taller the game itself moves it, to wherever near it a standing figure fits (off a plank that isn't a block and
	 * onto the floor under it; down through a floor one block thick). So: on its feet first, and then put where it is
	 * to be.
	 */
	List<String> stoodUp(String tag, String place, float yaw) {
		return List.of(pose(tag, "standing"), in() + "tp @e[tag=" + tag + ",limit=1] " + place + " " + num(yaw(yaw)) + " 0");
	}
}
