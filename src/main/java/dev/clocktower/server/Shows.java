package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The shows the stage plays at the circle: executions at its centre, deaths in the night and revivals at the
 * player's seat. The server does its part with commands and vanilla entities: it puts the props and figures in
 * place, moves them about, and makes the sounds and particles. The <em>acting</em> is the animation pack's
 * (resourcepack/clocktower-animations, with Entity Model Features and Entity Texture Features): how the
 * executioner swings, how the condemned kneels and loses their head, how wings beat. Without the pack the shows
 * still run, but the figures stand stiff and a beheaded body keeps its head.
 *
 * <p><b>The player's stand-in.</b> While a show is about a player, that player is put in spectator mode a few
 * steps away, looking at it, and a <em>mannequin with their skin</em> takes their place: it is the stand-in that is
 * beheaded, burnt, flattened or struck down, so everyone (the player too) sees it happen. When the show ends the
 * stand-in is removed, the player gets their game mode back and is sat on their cushion again. An offline player's
 * stand-in still plays its part.
 *
 * <p><b>Figures and clips.</b> Every figure is a <em>body model</em>: the executioner, the reaper and the angel are
 * mannequins too, in skins of the mod's own, and a player's soul is their own body model again. (Only the crows are
 * not: they are parrots.) A figure's name picks its <em>clip</em> in the pack: an animation that plays by itself on
 * every player's computer from the moment the figure appears, so it is smooth however busy the server is. The
 * stand-in of an execution has a clip too ("ct.body.axe.dies" ...). The clips keep the times in this class (a test
 * checks the pack against them). See docs/ANIMATIONS.md.
 */
final class Shows {
	/** When each part of an execution happens, in ticks from its start (20 ticks = 1 second). */
	static final int TOLL_1 = 32;
	static final int TOLL_2 = 52;
	static final int TOLL_3 = 72;
	static final int STRIKE = 91;
	static final int AFTERMATH = 96;
	static final int LEAVE = 136;
	static final int END = 158;
	/** When a death in the night has finished and its props are gone (less than {@link Controller#NIGHT_DEATH_TICKS}). */
	static final int NIGHT_END = 92;
	/**
	 * When things happen in a death in the night, in ticks from its start; the stand-in's acting keeps these times. The
	 * reaper swings, strikes, and the player dies; the crows dive, and the third peck kills; the ghost's player slumps
	 * out of their seat.
	 */
	static final int REAPER_SWING = 48;
	static final int REAPER_HIT = REAPER_SWING + 2;
	static final int REAPER_KILL = REAPER_SWING + 5;
	static final int CROWS_DIVE = 52;
	static final int CROWS_KILL = CROWS_DIVE + 9;
	static final int GHOST_SLUMP = 24;
	/**
	 * The clock tower: it has risen with the player on top; the shadow appears behind them; it pushes them, as the clock
	 * strikes; the minute hand swings out of the face and through them as they fall past it; the tower sinks again.
	 */
	static final int CLOCK_TOP = 22;
	static final int CLOCK_SHADOW = 34;
	static final int CLOCK_PUSH = 50;
	static final int CLOCK_STAB = CLOCK_PUSH + 8;
	static final int CLOCK_SINK = 74;
	/** How long a revival takes, and when the revived player sits in their seat again. */
	static final int REVIVE_END = 104;
	static final int REVIVE_BACK = 60;

	/** Every execution prop has this tag, so one command removes them all. */
	static final String EXEC = "ct_exec";
	/** Every prop of a death in the night has this tag, plus one for that death. */
	static final String NIGHT = "ct_night";
	/** Every prop of a revival has this tag, plus one for that revival. */
	static final String REVIVE = "ct_revive";
	/** The stand-in of the player being executed. */
	private static final String CONDEMNED = "ct_condemned";
	private static final String EXECUTIONER = "ct_executioner";

	private static final double EXECUTIONER_DISTANCE = 1.6;
	/**
	 * The clips of the animation pack (Entity Model Features): a figure's name picks what it does, and the pack plays
	 * it by itself from the moment the figure appears. These times and names are the pack's too: its clips use the
	 * same ones.
	 */
	static final int AXE_CHOP = STRIKE + 2;
	static final int BLADE_CHOP = STRIKE + 4;
	static final int KNEEL_FROM = 12;
	static final int KNEEL_TO = 26;
	static final int RISE_FROM = 112;
	static final int RISE_TO = 124;
	/**
	 * Spared at the guillotine, they are slid back out of the lunette still lying down; they get up on the plank (a
	 * mannequin takes about eleven ticks to get up from lying down), then step down onto the floor, and only then throw
	 * their arms up.
	 */
	static final int GUILLOTINE_UP = RISE_FROM + 5;
	static final int GUILLOTINE_STEP = GUILLOTINE_UP + 12;
	/** How far the stand-in is lowered to kneel: its hips come down to just above the floor. */
	static final double KNEEL_DEPTH = 0.625;
	static final String BODY_GUILLOTINE_DIES = "ct.body.guillotine.dies";
	static final String BODY_GUILLOTINE_SURVIVES = "ct.body.guillotine.survives";
	static final String BODY_AXE_DIES = "ct.body.axe.dies";
	static final String BODY_AXE_SURVIVES = "ct.body.axe.survives";
	static final String BODY_HANG_DIES = "ct.body.hang.dies";
	static final String BODY_HANG_SURVIVES = "ct.body.hang.survives";
	static final String BODY_DROWN_DIES = "ct.body.drown.dies";
	static final String BODY_DROWN_SURVIVES = "ct.body.drown.survives";
	static final String BODY_CROSS_DIES = "ct.body.cross.dies";
	static final String BODY_CROSS_SURVIVES = "ct.body.cross.survives";
	static final String BODY_PYRE_DIES = "ct.body.pyre.dies";
	static final String BODY_PYRE_SURVIVES = "ct.body.pyre.survives";
	static final String BODY_ANVIL_DIES = "ct.body.anvil.dies";
	static final String BODY_ANVIL_SURVIVES = "ct.body.anvil.survives";
	static final String BODY_JUDGEMENT_DIES = "ct.body.judgement.dies";
	static final String BODY_JUDGEMENT_SURVIVES = "ct.body.judgement.survives";
	static final String BODY_GAS_DIES = "ct.body.gas.dies";
	static final String BODY_GAS_SURVIVES = "ct.body.gas.survives";
	static final String BODY_SHOT_DIES = "ct.body.shot.dies";
	static final String BODY_SHOT_SURVIVES = "ct.body.shot.survives";
	static final String BODY_CHAIR_DIES = "ct.body.chair.dies";
	static final String BODY_CHAIR_SURVIVES = "ct.body.chair.survives";
	static final String BODY_STAKE_DIES = "ct.body.stake.dies";
	static final String BODY_STAKE_SURVIVES = "ct.body.stake.survives";
	static final String BODY_BOIL_DIES = "ct.body.boil.dies";
	static final String BODY_BOIL_SURVIVES = "ct.body.boil.survives";
	static final String BODY_GRAVE_DIES = "ct.body.grave.dies";
	static final String BODY_GRAVE_SURVIVES = "ct.body.grave.survives";
	/** In the gas chamber, the condemned sinks to their knees between these ticks; spared, they walk out of it from this one. */
	static final int GAS_FALL_FROM = STRIKE + 2;
	static final int GAS_FALL_TO = STRIKE + 12;
	static final int GAS_OUT = RISE_FROM;
	/** Before the firing squad, spared: the tick at which one of the muskets goes off late, at the sky. */
	static final int LATE_SHOT = STRIKE + 15;
	/**
	 * In the electric chair: the cap is down on their head; the current runs between these two ticks; the cap lifts off
	 * the dead (and, sooner, off the spared).
	 */
	static final int CAP_ON = TOLL_1 + 8;
	static final int ZAP_FROM = STRIKE + 2;
	static final int ZAP_TO = STRIKE + 14;
	static final int CAP_OFF = STRIKE + 22;
	static final int CAP_FREE = STRIKE + 10;
	/**
	 * Over the stake: the rope is let go; they reach its point; and, spared, they are let down onto the floor from this
	 * tick, and get up from that one.
	 */
	static final int STAKE_DROP = STRIKE + 1;
	static final int STAKE_HIT = STAKE_DROP + 3;
	static final int STAKE_DOWN = RISE_FROM;
	static final int STAKE_UP = STAKE_DOWN + 9;
	/** In the cauldron: they are pushed under from this tick, and gone under by that one. */
	static final int BOIL_UNDER = STRIKE + 8;
	static final int BOIL_GONE = BOIL_UNDER + 10;
	/**
	 * In the grave: the hand that still reaches out of the earth slips under between these ticks; spared, they burst
	 * out of the earth at this tick, and stand in the open by that one.
	 */
	static final int GRAVE_HAND_FROM = STRIKE + 8;
	static final int GRAVE_HAND_TO = STRIKE + 18;
	static final int GRAVE_BURST = RISE_FROM;
	static final int GRAVE_OUT = GRAVE_BURST + 12;
	/** The stand-in in a death in the night (it sits in its seat; on the clock tower it stands on top). */
	static final String BODY_NIGHT_REAPER = "ct.body.night.reaper";
	static final String BODY_NIGHT_CROWS = "ct.body.night.crows";
	static final String BODY_NIGHT_GHOST = "ct.body.night.ghost";
	static final String BODY_NIGHT_CLOCK = "ct.body.night.clock";
	/** A revived player, alive in their seat again. */
	static final String BODY_REVIVED = "ct.body.revived";
	/** The stand-ins that sit in the others' seats while they watch a show. */
	static final String BODY_WATCH = "ct.body.watch";
	/** The stool of the gallows is kicked away a tick after the strike, and the condemned drops. */
	static final int HANG_DROP = STRIKE + 1;
	/** On the cross, the condemned's arms are spread between these ticks. */
	static final int CROSS_ARMS_FROM = 8;
	static final int CROSS_ARMS_TO = 20;
	/** In the tank, the condemned starts to fight for air at this tick. */
	static final int DROWN_FIGHT = TOLL_3 + 4;
	/** The condemned's name over the show, and how high over the floor it floats: clear of their head and the centre's own text. */
	private static final String NAME = "ct_name";
	private static final double NAME_HEIGHT = 2.75;
	/** The executioner at the cross walks from one nail to the next: for this long, and it has arrived this long before the toll. */
	static final int NAIL_WALK = 8;
	static final int NAIL_WALK_BEFORE = 8;
	/**
	 * When the last blow at the cross is stopped, the executioner steps back from it between these ticks, this far: out of
	 * the way of whoever comes down off it (its hammer comes down where they will stand).
	 */
	static final int CROSS_BACK_FROM = AFTERMATH + 8;
	static final int CROSS_BACK_TO = AFTERMATH + 14;
	private static final double CROSS_BACK = 0.95;
	/** The reaper's scythe: an item of the mod's own (a hoe, to anyone who somehow lacks its picture). */
	private static final String SCYTHE = "{id:\"minecraft:netherite_hoe\",count:1,components:{\"minecraft:item_model\":\"clocktower:show_scythe\"}}";
	private static final String NO_ROTATION = "[0f,0f,0f,1f]";
	/** A head turned to look straight up, then squashed flat and wide: what an anvil leaves. */
	private static final String FACE_UP_PANCAKE = "{left_rotation:[0f,0f,0f,1f],right_rotation:[-0.70711f,0f,0f,0.70711f],"
		+ "translation:[0f,0f,0f],scale:[2.7f,0.3f,2.7f]}";
	private static final String LIT = ",brightness:{sky:15,block:15}";
	/** The game modes a player may be in before a show, remembered with a tag while they watch it as a spectator. */
	private static final String[] GAME_MODES = {"survival", "adventure", "creative"};
	private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

	private final CircleStage stage;

	Shows(CircleStage stage) {
		this.stage = stage;
	}

	// ================================================================ executions

	/**
	 * Shows an execution at the centre of the circle in one of the {@link ExecutionStyle styles}. Every style brings
	 * the player's stand-in to the centre, tolls the bell three times, then shows what happens to them: death, in a
	 * way that fits the style, or survival. Then everything is cleared away and the player is back in their seat.
	 */
	void execution(SeatView seat, boolean dies, ExecutionStyle style) {
		Settings.Circle c = circle();
		if (!c.placed() || !stage.settings().executionAnimation()) {
			return;
		}
		// The scene is turned to show its best side to the condemned's own seat, which stands empty: the camera is there.
		Spot own = spot(seat);
		Staging staging = staging(style);
		turned = own == null ? 0 : CircleStage.yawToward(own.ox(), own.oz()) - staging.from();
		try {
			staged(seat, dies, style, staging, own == null ? 3 : Math.hypot(own.x() - c.x(), own.z() - c.z()));
		} finally {
			turned = 0;
		}
	}

	/**
	 * How an execution is seen, as its scene is written: the yaw from the middle of the circle towards the camera, how
	 * high the camera's eye is and how far from the middle it may stand, what it looks at (from the middle), and the
	 * tick at which the condemned is seen to die (their seat keeps its look until then).
	 */
	private record Staging(double from, double eye, double far, double[] lookAt, int dead) {
	}

	/** How many ticks into an execution of this style the condemned is seen to die or be spared; 0 when none would be shown. */
	int executionOutcomeTicks(ExecutionStyle style) {
		return circle().placed() && stage.settings().executionAnimation() ? staging(style).dead() : 0;
	}

	private static Staging staging(ExecutionStyle style) {
		return switch (style) {
			case AXE -> new Staging(-22, 1.5, 2.7, new double[] {0.35, 1.1, -0.3}, AXE_CHOP);
			case GUILLOTINE -> new Staging(-62, 1.15, 3.2, new double[] {0.05, 1.55, -0.15}, STRIKE + 4);
			case PYRE -> new Staging(-18, 1.6, 2.8, new double[] {-0.3, 1.35, 0}, STRIKE + 20);
			case ANVIL -> new Staging(0, 1.5, 2.8, new double[] {0, 1.6, 0}, STRIKE + 3);
			case JUDGEMENT -> new Staging(0, 1.5, 2.8, new double[] {0, 1.75, 0}, STRIKE + 10);
			case HANGING -> new Staging(-32, 1.5, 3.2, new double[] {-0.1, 1.62, -0.3}, HANG_DROP + 18);
			case DROWNING -> new Staging(-16, 1.6, 3.1, new double[] {-0.45, 1.55, 0}, STRIKE + 6);
			case CRUCIFIXION -> new Staging(-42, 1.6, 3.2, new double[] {-0.15, 1.6, 0}, AXE_CHOP + 10);
			// (Looking up a little: its roof is all but as high as the picture, and their name is over it.)
			case GAS_CHAMBER -> new Staging(-14, 1.5, 3.1, new double[] {-0.45, 1.75, 0}, GAS_FALL_TO);
			// Over the riflemen's shoulders: one to each side of the picture, one on its knees under it.
			case FIRING_SQUAD -> new Staging(0, 1.85, 3.0, new double[] {0, 1.25, -0.2}, STRIKE + 6);
			case ELECTROCUTION -> new Staging(-10, 1.6, 3.0, new double[] {-0.5, 1.45, 0.1}, ZAP_TO);
			case IMPALEMENT -> new Staging(-6, 1.45, 3.1, new double[] {-0.1, 1.5, 0}, STAKE_HIT + 4);
			case BOILING -> new Staging(-12, 1.75, 2.9, new double[] {-0.35, 1.6, 0}, BOIL_GONE);
			// From over the foot of the grave, high up, looking down into it.
			case BURIAL -> new Staging(0, 2.6, 1.85, new double[] {0, 0.4, -0.6}, GRAVE_HAND_TO);
		};
	}

	/** How near the middle an execution's camera comes, when the condemned's seat is nearer than its staging asks. */
	private static final double CAMERA_NEAR = 2.4;
	/** How far in front of the middle of the condemned's seat the camera is: over the front of its cushion. */
	private static final double CAMERA_BEFORE_SEAT = 0.35;

	/** A camera of the execution being staged, at a place written as its scene is: turned with it. */
	private Camera cameraAt(double x, double y, double z, double lookX, double lookY, double lookZ) {
		double[] eye = turnedXz(x, z);
		double[] look = turnedXz(lookX, lookZ);
		return new Camera(new double[] {eye[0], y, eye[1]}, new double[] {look[0], lookY, look[1]});
	}

	/** The camera an execution's staging asks for, as near as the condemned's seat ({@code seatFar} from the middle) lets it stand. */
	private Camera cameraOf(Staging staging, double seatFar) {
		Settings.Circle c = circle();
		// (A staging that asks for a camera nearer the middle than any seat is has it there: the grave's, which looks
		// down into it from over its foot.)
		double far = staging.far() < CAMERA_NEAR ? staging.far() : Math.clamp(seatFar - CAMERA_BEFORE_SEAT, CAMERA_NEAR, staging.far());
		double a = Math.toRadians(staging.from());
		return cameraAt(c.x() - Math.sin(a) * far, c.y() + staging.eye(), c.z() + Math.cos(a) * far,
			c.x() + staging.lookAt()[0], c.y() + staging.lookAt()[1], c.z() + staging.lookAt()[2]);
	}

	private void staged(SeatView seat, boolean dies, ExecutionStyle style, Staging staging, double seatFar) {
		Settings.Circle c = circle();
		Camera camera = cameraOf(staging, seatFar);
		// Everyone watches as a spectator from the camera, a stand-in in each of their seats; the condemned too.
		stage.audience(0, END, seat.seatId(), watcher -> toCamera(watcher, camera));
		// Their seat keeps its look until they are seen to die: no grey cushion before the blow falls.
		stage.holdLook(seat.seatId(), dies ? staging.dead() : END);
		List<String> start = new ArrayList<>(toCamera(seat, camera));
		start.add(seatLabel(seat, false));
		start.add(in() + "playsound minecraft:block.bell.resonate master @a " + centre(0) + " 2 0.6");
		// The voting clock lies at the centre, where this happens: it is out of sight until the show is over.
		start.addAll(clock(false));
		at(0, start);
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			at(toll, in() + "playsound minecraft:block.bell.use master @a " + centre(0) + " 3 0.5");
		}
		// Where the survivor's chest is when they are spared, and their name, as each style leaves them.
		survivorChest = 1.2;
		sparedName = AFTERMATH + 2;
		switch (style) {
			case AXE -> axe(seat, dies);
			case GUILLOTINE -> guillotine(seat, dies);
			case PYRE -> pyre(seat, dies);
			case ANVIL -> anvil(seat, dies, camera);
			case JUDGEMENT -> judgement(seat, dies);
			case HANGING -> hanging(seat, dies);
			case DROWNING -> drowning(seat, dies);
			case CRUCIFIXION -> crucifixion(seat, dies, camera);
			case GAS_CHAMBER -> gasChamber(seat, dies);
			case FIRING_SQUAD -> firingSquad(seat, dies);
			case ELECTROCUTION -> electrocution(seat, dies);
			case IMPALEMENT -> impalement(seat, dies);
			case BOILING -> boiling(seat, dies);
			case BURIAL -> burial(seat, dies, camera);
		}
		if (dies) {
			at(AFTERMATH, soulFire());
		} else {
			spared(seat);
		}
		// Whatever is left of the stand-in goes quietly, then every prop.
		vanish(END - 3, CONDEMNED);
		at(END, clearAway(EXEC));
		at(END, clock(true));
		at(END, seatLabel(seat, true));
		finish(END + 1, seat);
	}

	/** Shows or hides the label over a seat (its player's name): hidden while a show about them plays, where it would be in the way. */
	private static String seatLabel(SeatView seat, boolean shown) {
		return "execute as @e[tag=ct_label,tag=ct_s" + seat.seatId() + "] run data merge entity @s {view_range:" + (shown ? "1f" : "0f") + "}";
	}

	/** While an execution is being staged: how high the survivor's chest is when they are spared, and their name. */
	private double survivorChest = 1.2;
	private double nameHeight = NAME_HEIGHT;
	/** Where their name is, east and south of the middle as the scene is written (it is in front of whatever stands there). */
	private double nameEast;
	private double nameSouth;

	/** Where the condemned's name is, {@code up} blocks over where it was put. */
	private String nameAt(double up) {
		Settings.Circle c = circle();
		return xyz(c.x() + nameEast, c.y() + nameHeight + up, c.z() + nameSouth);
	}
	/** When a survivor's name turns gold (later where something is in the way of it until then). */
	private int sparedName = AFTERMATH + 2;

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
		String name = seat.name() == null ? "" : seat.name().replace("\\", "\\\\").replace("\"", "\\\"");
		at(sparedName, "kill @e[tag=" + NAME + "]",
			in() + "summon minecraft:text_display " + nameAt(0) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
				+ "shadow:1b,background:0,brightness:{sky:15,block:15},text:{text:\"" + name + "\",color:\"gold\",bold:true}}",
			in() + "summon minecraft:text_display " + nameAt(0.3) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
				+ "shadow:1b,background:0,brightness:{sky:15,block:15},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.8, 0.8, 0.8)
				+ ",text:{text:\"spared!\",color:\"yellow\",italic:true}}");
	}

	/** The parts of the voting clock at the centre of the circle: its two hands, its hub and the text over it. */
	private static final String[] CLOCK = {"ct_hand", "ct_hour", "ct_hub", "ct_centre"};

	/**
	 * Shows or hides the voting clock. Hidden, it stays where it is and still turns; it just isn't drawn, so nothing
	 * pokes through the guillotine or lies on what the anvil leaves.
	 */
	private static List<String> clock(boolean shown) {
		List<String> out = new ArrayList<>();
		for (String part : CLOCK) {
			out.add("execute as @e[tag=" + part + "] run data merge entity @s {view_range:" + (shown ? "1f" : "0f") + "}");
		}
		return out;
	}

	/**
	 * The headsman's axe. A block rises from the floor and the condemned kneels at it, their neck across it; the
	 * executioner raises the axe with the tolls and strikes. Their head comes off and rolls away; or the axe is
	 * stopped half way, and they get up again.
	 */
	private void axe(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		// The condemned faces east; the block is in front of them and the executioner beside it, to the north.
		double block = c.x() + 0.89;
		double ex = c.x() + 0.85;
		double ez = c.z() - 1.3;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), -90, seat, dies ? BODY_AXE_DIES : BODY_AXE_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 2.5));
		start.add(model("block", block, c.y() - 0.5, c.z(), 10, EXEC, "ct_block"));
		start.addAll(executioner(dies ? "Executioner.axe.dies" : "Executioner.axe.survives", "minecraft:iron_axe", ex, ez, 0));
		at(0, start);
		outOfTheFloor(0, 3, "ct_block", 0.5, 10);
		at(3, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		// They kneel at the block (the pack folds their legs back and bends them over it as they go down), lowered just
		// as fast as their legs fold, so that their legs rest on the floor all the way down.
		follow(CONDEMNED, KNEEL_FROM, KNEEL_TO, t -> -kneelDepth(ease(t, KNEEL_FROM, KNEEL_TO)));
		// The axe rises with the first toll, stays up until the third has rung, and falls (the pack's doing).
		at(STRIKE, in() + "playsound minecraft:entity.player.attack.sweep master @a " + centre(0) + " 2 0.6");
		if (dies) {
			String neck = xyz(c.x() + 0.62, c.y() + 0.62, c.z());
			at(AXE_CHOP, hurt(CONDEMNED), blood(neck, 50), gore(neck, 16),
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.8",
				in() + "playsound minecraft:entity.player.attack.crit master @a " + centre(1) + " 2 0.7",
				in() + "playsound minecraft:block.wood.hit master @a " + centre(0) + " 2 0.6",
				// Their head comes off: it drops beyond the block...
				head(xyz(c.x() + 0.98, c.y() + 0.25, c.z()), seat, transform(0, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
			at(AXE_CHOP + 2, reshape("ct_head", 4, transform(0.42, 0, 0.05, aboutZ(-90), 1, 1, 1)));
			// ...and rolls away across the floor.
			for (int i = 1; i <= 4; i++) {
				at(AXE_CHOP + 3 + i * 4, reshape("ct_head", 4, transform(0.42 + 0.3 * i, 0, 0.05 + 0.1 * i, aboutZ(-90 - 90 * i), 1, 1, 1)),
					blood(xyz(c.x() + 1.4 + 0.3 * i, c.y() + 0.15, c.z() + 0.05 + 0.1 * i), 4));
			}
			at(AXE_CHOP + 10, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(AXE_CHOP + 4, EXEC, "ct_pool", c.x() + 1.05, c.y(), c.z(), 1.4, 34);
		} else {
			// The axe is stopped half way; they flinch, and get up again.
			survivorChest = 0.75;
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			// Up again as their legs unfold, standing on them all the way.
			follow(CONDEMNED, RISE_FROM, RISE_TO, t -> kneelDepth(1) - kneelDepth(1 - ease(t, RISE_FROM, RISE_TO)));
		}
		intoTheFloor(LEAVE, "ct_block", -0.6, 12);
		executionerLeaves(END - 4, ex, ez);
	}

	/** The top of the guillotine's plank over the floor, and where a body lying on it is (Minecraft lays it 0.3 up). */
	private static final double PLANK_TOP = 0.5;
	private static final double LYING_ON_PLANK = 0.325;
	/**
	 * The guillotine's blade: how high over the floor its lowest corner hangs, under the beam, and how far it falls. Its
	 * edge slants: it stops with its lowest corner under the board, and all of its edge below the neck of the body lying
	 * there. And how far it falls before it jams.
	 */
	private static final double BLADE_UP = 31.0 / 16;
	private static final double BLADE_FALLS = BLADE_UP - 0.3;
	private static final double BLADE_JAMS = 0.6;
	/**
	 * The top of the lunette (the wooden collar that holds their neck): the tag of the bar that comes down over it and
	 * lifts to let a survivor out, and how high over the floor that model's own floor is.
	 */
	private static final String LUNETTE_TOP = "ct_lunette";
	private static final double LUNETTE_TOP_AT = 13.0 / 16;

	/**
	 * The guillotine. It rises from the floor; the condemned is laid face down on its plank with their head through
	 * the lunette; the executioner pulls the rope and the blade falls. Their head drops out and rolls away; or the
	 * blade jams half way.
	 */
	private void guillotine(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.6;
		double ez = c.z() - 1.6;
		List<String> start = new ArrayList<>();
		// They lie face down on the plank from the start, their neck under the blade and their head inside the lunette,
		// and come up out of the floor with the guillotine.
		start.add(standIn(xyz(c.x() - 0.33, c.y() + LYING_ON_PLANK + below, c.z()), -90, seat, dies ? BODY_GUILLOTINE_DIES : BODY_GUILLOTINE_SURVIVES, EXEC, CONDEMNED)
			.replace("hide_description:1b,", "hide_description:1b,pose:\"swimming\","));
		// Their name is before the guillotine's beam, like a plate on it: clear of the blade and of whoever gets up from
		// under it. (It is well in front of the beam: a name turns to face whoever reads it, and one any nearer the beam
		// would have an end of it inside the beam. Over the beam, the beam's near end would hide it from the camera,
		// which looks up at it.)
		start.add(nameOver(seat, 0.65, GUILLOTINE_TALL - 0.45, 0));
		// The guillotine: two posts on their feet, the board the condemned lies on, west of the blade, and just east of the
		// blade the lunette, the wooden collar that holds their neck: a board across the guillotine between its posts with
		// a bite out of it, so that their head shows beyond it. Across the posts' tops, the beam.
		start.add(model("guillotine", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_frame"));
		// The lunette's top bar comes down over their neck, and lifts to let a survivor out.
		start.add(model("lunette_top", c.x(), c.y() + LUNETTE_TOP_AT + below, c.z(), 20, EXEC, "ct_frame", LUNETTE_TOP));
		// The blade hangs under the beam: steel with a slanting edge, under a heavy block of wood.
		start.add(model("blade", c.x(), c.y() + BLADE_UP + below, c.z(), 20, EXEC, "ct_blade"));
		// The rope that holds the blade up comes down from an arm at the end of the beam, beside the post on the
		// executioner's side (where it shows against what is behind it, not against the post), to where the executioner
		// reaches up for it. Pulled, it comes down with their hand.
		start.add(model("rope", c.x() - RIGHT_HAND, c.y() + PULL_FROM + below, c.z() + PULL_AT, pullRope(PULL_REACHED), 20, EXEC, "ct_frame", PULL_ROPE));
		// The executioner faces the guillotine from the north, its right hand (on its west) under the rope.
		start.addAll(executioner(dies ? "Executioner.rope.dies" : "Executioner.rope.survives", null, c.x(), ez, 0));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_frame", -below, 20);
		outOfTheFloor(0, 2 + BODY_LAG, "ct_blade", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		at(24, in() + "playsound minecraft:block.chain.place master @a " + centre(0) + " 2 0.7");
		// The executioner reaches up for the rope while the bell tolls, and pulls it down (the pack's doing); the rope
		// comes down with its hand.
		at(STRIKE, in() + "playsound minecraft:block.chain.break master @a " + centre(0) + " 2 0.8");
		at(STRIKE - 1, reshape(PULL_ROPE, 3, pullRope(PULL_PULLED)));
		if (!dies) {
			// It yanks the jammed rope twice more: up a little, and down again.
			for (int yank : new int[] {98, 105}) {
				at(yank, reshape(PULL_ROPE, 2, pullRope(PULL_YANKED)));
				at(yank + 3, reshape(PULL_ROPE, 1, pullRope(PULL_PULLED)));
			}
		}
		if (dies) {
			glide(STRIKE + 1, "ct_blade", -BLADE_FALLS, 3);
			String mouth = xyz(c.x() + 0.7, c.y() + 0.6, c.z());
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 1.5 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.7",
				blood(mouth, 50), gore(mouth, 16),
				// Their head drops out of the lunette (from where it was, in the hole)...
				head(xyz(c.x() + 0.86, c.y() + 0.25, c.z()), seat, transform(-0.55, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
			at(STRIKE + 6, reshape("ct_head", 3, transform(0, 0, 0, NO_ROTATION, 1, 1, 1)));
			// ...and rolls away across the floor: north, across the picture (not to the camera's feet), to the executioner's.
			for (int i = 1; i <= 5; i++) {
				at(STRIKE + 5 + i * 4, reshape("ct_head", 4, transform(0, 0, -0.33 * i, Quat.aboutX(-90 * i).snbt(), 1, 1, 1)),
					blood(xyz(c.x() + 0.86, c.y() + 0.15, c.z() - 0.33 * i), 4));
			}
			at(STRIKE + 12, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(STRIKE + 6, EXEC, "ct_pool", c.x() + 0.8, c.y(), c.z(), 1.3, 34);
		} else {
			// The blade jams half way down.
			survivorChest = 0.75;
			glide(STRIKE + 1, "ct_blade", -BLADE_JAMS, 3);
			at(STRIKE + 4, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.6");
			// The lunette's top bar lifts off their neck...
			glide(RISE_FROM - 3, LUNETTE_TOP, 0.4, 3);
			at(RISE_FROM - 3, in() + "playsound minecraft:block.wooden_trapdoor.open master @a " + centre(1) + " 1.5 0.7");
			// ...and they are let up: slid back out of the lunette along the plank, still lying down; they get up on the plank
			// (standing up from lying takes a mannequin about eleven ticks: moved sideways meanwhile, it would fly out half
			// lying), rising from lying on it to standing on it as they do; and they step down out of the guillotine onto
			// the floor beside it, turning to the circle as they go.
			double out = 0.55;
			int slide = GUILLOTINE_UP - RISE_FROM - 1;
			for (int i = 1; i <= slide; i++) {
				double part = (double) i / slide;
				at(RISE_FROM + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() - 0.33 - out * part, c.y() + LYING_ON_PLANK, c.z()) + " " + num(yaw(-90)) + " 0");
			}
			at(GUILLOTINE_UP, stoodUp(CONDEMNED, xyz(c.x() - 0.33 - out, c.y() + LYING_ON_PLANK, c.z()), -90));
			follow(CONDEMNED, GUILLOTINE_UP, GUILLOTINE_STEP - 1, t -> (PLANK_TOP - LYING_ON_PLANK) * (1 - stillLying(t - GUILLOTINE_UP)));
			int steps = 5;
			for (int i = 1; i <= steps; i++) {
				double part = (double) i / steps;
				double x = c.x() - 0.33 - out + (out - 0.3) * part;
				at(GUILLOTINE_STEP - 1 + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(x, c.y() + PLANK_TOP * (1 - part) + 0.15 * Math.sin(Math.PI * part),
					c.z() + 1.35 * part) + " " + num(yaw(-90 + 90 * part)) + " 0");
			}
			at(RISE_FROM + 2, in() + "playsound minecraft:block.wood.step master @a " + centre(0) + " 1.5 0.8");
			at(GUILLOTINE_STEP + steps - 1, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 1.5 0.9");
		}
		// The guillotine sinks back into the floor, and takes the body with it.
		intoTheFloor(LEAVE + BODY_LAG, "ct_frame", below, 20);
		intoTheFloor(LEAVE + BODY_LAG, "ct_blade", below - 3, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		for (int i = 0; dies && i < 20; i++) {
			at(LEAVE + i, nudge(CONDEMNED, below / 20));
		}
		executionerLeaves(END - 4, c.x(), ez);
	}

	/**
	 * The pyre. Logs gather at the feet of the condemned, tied to a stake, and the executioner lights them. They burn
	 * until only charred bones stand there, which crumble to ash; or the fire won't take.
	 */
	private void pyre(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double ex = c.x() - EXECUTIONER_DISTANCE;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_PYRE_DIES : BODY_PYRE_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, NAME_HEIGHT));
		// Logs stacked crosswise round their feet, with brushwood leaning on them, and a stake behind the condemned.
		start.add(model("pyre", c.x(), c.y() - PYRE_HIGH, c.z(), 10, EXEC, "ct_logs"));
		start.add(model("stake", c.x(), c.y() - 2.5, c.z(), 10, EXEC, "ct_stake"));
		start.addAll(executioner(dies ? "Executioner.torch.dies" : "Executioner.torch.survives", "minecraft:torch", ex, c.z(), -90));
		at(0, start);
		outOfTheFloor(0, 4, "ct_logs", PYRE_HIGH, 10);
		outOfTheFloor(0, 4, "ct_stake", 2.5, 14);
		at(4, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.6");
		// Once the stake is up behind them, they are tied to it: a rope round their chest and one round their legs (over
		// the logs), each round the stake behind them too.
		List<String> tied = new ArrayList<>();
		for (double[] band : new double[][] {{1.18, 0.53}, {0.86, 0.28}}) {
			for (double[] bar : binding(band[0], band[1])) {
				tied.add(rope(c.x(), c.y(), c.z(), bar[0], bar[1], bar[2], bar[3], bar[4], bar[5], 0, EXEC, "ct_bound"));
			}
		}
		tied.add(in() + "playsound minecraft:item.lead.tied master @a " + centre(1) + " 1.5 0.8");
		at(19, tied);
		// The torch is raised while the bell tolls, then lowered to the logs (the pack's doing).
		at(STRIKE, in() + "playsound minecraft:item.flintandsteel.use master @a " + centre(0) + " 2 0.8");
		if (dies) {
			List<String> fire = new ArrayList<>();
			// Flames on each side of the stack.
			for (double[] side : new double[][] {{0, -0.5}, {0, 0.5}, {-0.5, 0}, {0.5, 0}}) {
				fire.add(prop(c.x() + side[0], c.y() + 0.3, c.z() + side[1], "\"minecraft:fire\"",
					-0.3, 0, -0.3, 0.6, 0.8, 0.6, 0, "", EXEC, "ct_fire"));
			}
			fire.add(in() + "playsound minecraft:item.firecharge.use master @a " + centre(0) + " 2 0.7");
			// The flames take them.
			fire.add(only(CONDEMNED) + "data merge entity @s {HasVisualFire:1b}");
			fire.add(in() + "playsound minecraft:entity.player.hurt_on_fire master @a " + centre(1) + " 2 0.9");
			at(STRIKE + 2, fire);
			for (int t = STRIKE + 6; t < STRIKE + 20; t += 6) {
				at(t, in() + "particle minecraft:flame " + centre(0.6) + " 0.5 0.7 0.5 0.02 25 force",
					in() + "particle minecraft:campfire_cosy_smoke " + centre(1.8) + " 0.4 0.4 0.4 0.01 3 force",
					in() + "playsound minecraft:block.fire.ambient master @a " + centre(0) + " 1.5 1");
			}
			for (int t : new int[] {STRIKE + 8, STRIKE + 15}) {
				at(t, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_on_fire master @a " + centre(1) + " 2 " + (t == STRIKE + 8 ? "0.8" : "0.7"));
			}
			// Burnt to the bone: charred bones stand at the stake, still burning as the fire around them dies down...
			at(STRIKE + 20, bones(centre(0), 0, true), in() + "particle minecraft:large_smoke " + centre(1) + " 0.3 0.7 0.3 0.02 16 force",
				in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.6");
			vanish(STRIKE + 20, CONDEMNED);
			at(STRIKE + 20, "kill @e[tag=" + NAME + "]", "kill @e[tag=ct_bound]");
			at(STRIKE + 24, "kill @e[tag=ct_fire]", in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0) + " 1.5 0.8");
			// ...then they only smoke...
			at(STRIKE + 32, "execute as @e[tag=ct_bones] run data merge entity @s {HasVisualFire:0b}");
			for (int t = STRIKE + 26; t < LEAVE - 3; t += 5) {
				at(t, in() + "particle minecraft:smoke " + centre(1.2) + " 0.25 0.5 0.25 0.01 6 force",
					in() + "particle minecraft:small_flame " + centre(0.3) + " 0.4 0.1 0.4 0.01 5 force");
			}
			// ...and crumble to ash.
			crumble(LEAVE - 3);
		} else {
			// The flame won't take: a puff of steam and it goes out.
			survivorChest = 1.25;
			at(STRIKE + 3, in() + "particle minecraft:cloud " + centre(0.4) + " 0.6 0.2 0.6 0.02 40 force",
				in() + "particle minecraft:falling_water " + centre(3) + " 0.8 0.2 0.8 0 60 force",
				in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0) + " 2 1");
			// They are untied before they throw their arms up.
			at(RISE_FROM, "kill @e[tag=ct_bound]", in() + "playsound minecraft:item.lead.break master @a " + centre(1) + " 1.5 0.9");
		}
		intoTheFloor(LEAVE, "ct_logs", -3, 20);
		intoTheFloor(LEAVE, "ct_stake", -3, 20);
		executionerLeaves(END - 4, ex, c.z());
	}

	/** How tall the pyre is, with its brushwood: it starts this far under the floor. */
	private static final double PYRE_HIGH = 1.0;
	/** The stake behind the pyre's condemned: how far behind them it is, and half how thick. */
	private static final double STAKE_AT = -0.39;
	private static final double STAKE_HALF = 0.11;

	/**
	 * A rope round the pyre's condemned and the stake behind them, at a height and {@code out} to either side (round
	 * their arms, at the chest): a band across their front, one along each side back to the stake, and one round the
	 * back of the stake (each as x, y, z from, then width, height, depth).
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

	/** How many blocks of chain the anvil hangs from (they go up out of sight). */
	private static final int ANVIL_CHAIN = 14;

	/**
	 * The anvil. It hangs high above on a chain, is let down a little with each toll, and drops: the condemned is
	 * flattened under it, and it is hauled up again to show what is left; or the chain catches it just above their head
	 * while they duck, and it is hauled away.
	 */
	private void anvil(SeatView seat, boolean dies, Camera front) {
		Settings.Circle c = circle();
		List<String> start = new ArrayList<>(List.of(standIn(centre(0), 0, seat, dies ? BODY_ANVIL_DIES : BODY_ANVIL_SURVIVES, EXEC, CONDEMNED),
			nameOver(seat, NAME_HEIGHT), prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:anvil\",properties:{facing:\"north\"}}",
				-0.5, 0, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil")));
		// It hangs on a chain that goes up out of sight, and is let down on it: the chain moves with it.
		for (int link = 0; link < ANVIL_CHAIN; link++) {
			start.add(prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:iron_chain\",properties:{axis:\"y\"}}",
				-0.5, 1 + link, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil"));
		}
		at(0, start);
		// While the bell tolls, the camera lies at their feet and looks up past them at the anvil coming down; it is back
		// in front of them for the drop.
		cut(TOLL_1 - 8, cameraAt(c.x(), c.y() + 0.35, c.z() + 2.0, c.x(), c.y() + 4.2, c.z()));
		cut(STRIKE - 7, front);
		glide(TOLL_1, "ct_anvil", -4, 10);
		at(TOLL_1, in() + "playsound minecraft:block.chain.step master @a " + centre(10) + " 2 0.6");
		glide(TOLL_2, "ct_anvil", -4, 10);
		at(TOLL_2, in() + "playsound minecraft:block.chain.step master @a " + centre(7) + " 2 0.6");
		glide(TOLL_3, "ct_anvil", -3, 10);
		at(TOLL_3, in() + "playsound minecraft:block.chain.step master @a " + centre(5) + " 2 0.6",
			in() + "particle minecraft:white_ash " + centre(4) + " 0.4 0.2 0.4 0 30 force");
		// The anvil comes down through where their name is.
		at(STRIKE, "kill @e[tag=" + NAME + "]");
		if (dies) {
			// The chain is let go: it runs out with a rattle, and the anvil drops.
			glide(STRIKE, "ct_anvil", -4.84, 3);
			at(STRIKE, in() + "playsound minecraft:block.chain.fall master @a " + centre(4) + " 2 0.8");
			// Flattened: only a pancake with their face on it is left under the anvil.
			vanish(STRIKE + 2, CONDEMNED);
			at(STRIKE + 3, head(xyz(c.x(), c.y() + 0.08, c.z()), seat, FACE_UP_PANCAKE, EXEC, "ct_head"),
				in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 2 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.6",
				in() + "particle minecraft:cloud " + centre(0.2) + " 0.7 0.1 0.7 0.05 30 force",
				blood(centre(0.3), 60), gore(centre(0.3), 20));
			pool(STRIKE + 4, EXEC, "ct_pool", c.x(), c.y(), c.z(), 2.0, 30);
			// It is hauled up again, slowly, to show what is left of them; then away.
			glide(STRIKE + 16, "ct_anvil", 1.7, 14);
			at(STRIKE + 16, in() + "playsound minecraft:block.chain.step master @a " + centre(1) + " 2 0.5");
			glide(LEAVE, "ct_anvil", 14, 20);
		} else {
			// It drops, and the chain catches it just above their head with a jerk; then it is hauled away. (Their name
			// comes back when it has gone.)
			survivorChest = 0.9;
			sparedName = 118;
			// They duck under it, and straighten up as it is hauled off (the pack's doing: Minecraft's own crouch is a jump).
			glide(STRIKE, "ct_anvil", -2.8, 4);
			at(STRIKE, in() + "playsound minecraft:block.chain.fall master @a " + centre(4) + " 2 0.8");
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.place master @a " + centre(2) + " 2 1.4",
				in() + "playsound minecraft:block.chain.hit master @a " + centre(4) + " 2 0.7");
			glide(112, "ct_anvil", 14, 30);
			at(112, in() + "playsound minecraft:block.chain.step master @a " + centre(3) + " 2 0.6");
		}
	}

	/**
	 * Judgement. A column of light comes down around the condemned and lifts them off the ground. Thunder: for a
	 * moment their bones show through, then only charred bones hang there, fall, and crumble to ash; or the light
	 * sets them down again, unharmed.
	 */
	private void judgement(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		String lifted = xyz(c.x(), c.y() + 1.0, c.z());
		at(0, standIn(centre(0), 0, seat, dies ? BODY_JUDGEMENT_DIES : BODY_JUDGEMENT_SURVIVES, EXEC, CONDEMNED), nameOver(seat, NAME_HEIGHT),
			prop(c.x(), c.y() + 60, c.z(), "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 40, 0.9, 6, LIT, EXEC, "ct_light"),
			in() + "particle minecraft:end_rod " + centre(6) + " 1.5 2 1.5 0.01 60 force");
		glide(TOLL_2, "ct_light", -60, 12);
		at(TOLL_2, in() + "particle minecraft:end_rod " + centre(4) + " 1 2 1 0.01 60 force",
			in() + "playsound minecraft:block.beacon.ambient master @a " + centre(0) + " 2 0.6");
		at(TOLL_3, in() + "playsound minecraft:block.beacon.power_select master @a " + centre(0) + " 2 0.5");
		// The light lifts them off the ground, and their name with them.
		for (int i = 0; i < 18; i++) {
			at(TOLL_3 + 1 + i, nudge(CONDEMNED, 1.0 / 18));
		}
		glide(TOLL_3 + 1 + BODY_LAG, NAME, 1.0, 18);
		if (dies) {
			// Their bones wait inside them, too small to see. At the flash the two swap sizes: the bones show through,
			// twice, and then bones are all that is left. (Nothing is moved away and back: a body whisked off and
			// back streaks through the light, its cape flying out as if it fell.)
			at(STRIKE - 2, bones(lifted, 0, false, TINY));
			at(STRIKE, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + centre(0) + " 2 0.8");
			for (int flash = 0; flash < 5; flash++) {
				boolean showBones = flash % 2 == 0;
				at(STRIKE + flash * 2,
					size(CONDEMNED, showBones ? TINY : 1),
					size("ct_bones", showBones ? 1 : TINY),
					in() + "particle minecraft:electric_spark " + centre(1.8) + " 0.5 0.8 0.5 0.12 30 force");
			}
			at(STRIKE + 4, in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + centre(0) + " 2 0.9",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.5 0.9 0.5 0.05 50 force");
			at(STRIKE + 10, "kill @e[tag=" + NAME + "]");
			vanish(STRIKE + 10, CONDEMNED);
			// The bones fall, and crumble to ash.
			at(STRIKE + 20, in() + "tp @e[tag=ct_bones,limit=1] " + centre(0));
			crumble(STRIKE + 30);
		} else {
			// They are still up in the light, their name over them.
			survivorChest = 2.2;
			nameHeight = NAME_HEIGHT + 1.0;
			at(STRIKE, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + centre(0) + " 2 0.8",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.5 0.9 0.5 0.03 40 force");
			// The light fades without harming them, and sets them down.
			at(AFTERMATH + 2, in() + "playsound minecraft:block.beacon.deactivate master @a " + centre(0) + " 2 1");
			for (int i = 0; i < 18; i++) {
				at(108 + i, nudge(CONDEMNED, -1.0 / 18));
			}
			glide(108 + BODY_LAG, NAME, -1.0, 18);
		}
		glide(LEAVE, "ct_light", 60, 20);
	}

	/**
	 * How far behind the middle of the condemned's neck the noose's knot is, and the rope that goes up from it: just
	 * behind their head (a player's head reaches 0.234 back, and turns a little further back when they look round).
	 */
	static final double NOOSE_KNOT = 0.3;
	/** A player's head reaches this far back, and to either side, from the middle of their neck. */
	static final double HEAD_HALF = 0.234;
	/**
	 * The noose, from the middle of their neck: its loop under their chin and round the back of their neck (as wide as
	 * their neck is), and its knot at the nape, behind their head. Each is x, y, z, then width, height and depth.
	 */
	private static final double[][] NOOSE = {
		{-0.2, -0.05, 0.11, 0.4, 0.06, 0.04},
		{-0.2, -0.05, -0.15, 0.4, 0.06, 0.04},
		{-0.06, -0.06, -NOOSE_KNOT - 0.06, 0.12, 0.22, 0.21}};
	/** The top of the noose's knot, over the middle of their neck, where the rope goes up from it. */
	private static final double KNOT_TOP = 0.16;
	/** How tall the stool under the gallows is. */
	private static final double STOOL = 0.5;
	/** How tall the gallows is, and how high the underside of its beam. */
	private static final double GALLOWS_TALL = 3.0;
	private static final double GALLOWS_BEAM = 43.0 / 16;

	/**
	 * The gallows. They come up out of the floor standing on a stool, the noose round their neck, and the executioner
	 * kicks the stool away. They drop, kick, and hang still; or the rope snaps and they land on their feet.
	 */
	private void hanging(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.9;
		double stool = STOOL;
		double drop = 0.15;
		// The condemned faces south; the post is behind them and the executioner beside the stool, to the west.
		double ex = c.x() - 1.15;
		double ez = c.z() + 0.15;
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y() + stool + below, c.z()), 0, seat, dies ? BODY_HANG_DIES : BODY_HANG_SURVIVES, EXEC, CONDEMNED));
		// Their name is over the gallows.
		start.add(nameOver(seat, 0, GALLOWS_TALL + 0.2, -0.1));
		// The gallows: a post on its foot behind them, and the beam that reaches from its top over their head, on a brace.
		double beam = GALLOWS_BEAM;
		start.add(model("gallows", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_gallows"));
		// The rope comes straight down from the beam, behind their head, to the noose's knot at the back of their neck
		// (and reaches far enough up into the beam to stay in it when they drop); the noose's loop goes round their neck,
		// under their chin.
		// (Each is placed at their neck, in the air: a display is drawn in the light of the block it is placed in, and
		// one placed at the floor would go black when it drops into it with them.)
		double neck = c.y() + stool + 1.4 + below;
		double ropeTop = beam + 0.28 - stool - 1.4;
		start.add(rope(c.x(), neck, c.z(), -0.03, KNOT_TOP - 0.02, -NOOSE_KNOT - 0.03, 0.06, ropeTop - KNOT_TOP + 0.02, 0.06, 20, EXEC,
			"ct_gallows", "ct_rope"));
		for (double[] piece : NOOSE) {
			start.add(rope(c.x(), neck, c.z(), piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 20, EXEC, "ct_gallows", "ct_noose"));
		}
		// The stool they stand on: a seat on four legs. (Its model is drawn about its own middle: it tumbles.)
		start.add(model("stool", c.x(), c.y() + below, c.z(), shape(0, stool / 2, 0, Quat.NONE, 1, 1, 1), 20, EXEC, "ct_gallows", "ct_stool"));
		start.addAll(executioner(dies ? "Executioner.kick.dies" : "Executioner.kick.survives", null, ex, ez, -90));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_gallows", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			at(toll + 6, in() + "playsound minecraft:block.ladder.step master @a " + centre(3) + " 1.5 0.5");
		}
		// The executioner kicks the stool away (the kick is the pack's doing): it tumbles off across the floor.
		at(STRIKE, in() + "playsound minecraft:entity.zombie.attack_wooden_door master @a " + centre(0) + " 1.2 1.3",
			reshape("ct_stool", 3, shape(0.55, 0.55, -0.55, Quat.about(-1, 0, -1, 45).times(Quat.about(0, 1, 0, 22.5)), 1, 1, 1)));
		// It tumbles away to the north-east, behind the gallows as the camera sees it (not to the camera's feet), and
		// comes to rest on one of its sides (it is ten pixels across): turned an eighth round as it goes over.
		at(STRIKE + 3, reshape("ct_stool", 3, shape(1.2, 0.3125, -1.2, Quat.about(-1, 0, -1, 90).times(Quat.about(0, 1, 0, 45)), 1, 1, 1)));
		if (dies) {
			// They drop until the rope is taut, kick, and hang still.
			for (int i = 0; i < 3; i++) {
				at(HANG_DROP + i, nudge(CONDEMNED, -drop / 3));
			}
			glide(HANG_DROP + BODY_LAG, "ct_rope", -drop, 3);
			glide(HANG_DROP + BODY_LAG, "ct_noose", -drop, 3);
			at(HANG_DROP + 3, hurt(CONDEMNED),
				in() + "playsound minecraft:item.lead.tied master @a " + centre(2) + " 2 0.5",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.7");
			at(HANG_DROP + 10, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 1.5 0.6");
			for (int t = HANG_DROP + 6; t < LEAVE; t += 14) {
				at(t, in() + "playsound minecraft:block.ladder.step master @a " + centre(3) + " 1.2 0.5");
			}
			at(HANG_DROP + 18, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.7");
			// Hanging still, the body turns slowly on the rope, one way and back, and the noose with it. The rope hangs
			// behind their head, so they turn about it, and it stays where it hangs.
			for (int t = HANG_DROP + 22; t < LEAVE; t += 3) {
				double yaw = 24 * Math.sin((t - HANG_DROP - 22) / 9.0);
				double turn = Math.toRadians(yaw);
				double[] hangs = turnedXz(c.x() - NOOSE_KNOT * Math.sin(turn), c.z() - NOOSE_KNOT + NOOSE_KNOT * Math.cos(turn));
				String place = num(hangs[0]) + " ~ " + num(hangs[1]) + " " + num(yaw(yaw)) + " 0";
				at(t, "execute as @e[tag=" + CONDEMNED + ",limit=1] at @s run tp @s " + place,
					"execute as @e[tag=ct_noose] at @s run tp @s " + place);
			}
		} else {
			// The rope snaps: a stub is left on the beam, the rest comes down with them, its end falling from the knot down
			// their back, and they land on their feet.
			survivorChest = 1.25;
			at(HANG_DROP, "kill @e[tag=ct_rope]",
				rope(c.x(), c.y() + 3.0, c.z(), -0.03, 0, -NOOSE_KNOT - 0.03, 0.06, 0.55, 0.06, 20, EXEC, "ct_gallows"),
				rope(c.x(), c.y() + stool + 1.4, c.z(), -0.03, -0.5, -0.21, 0.06, 0.46, 0.06, 4, EXEC, "ct_gallows", "ct_noose"),
				in() + "particle minecraft:block{block_state:\"minecraft:oak_planks\"} " + xyz(c.x(), c.y() + 2.7, c.z() - NOOSE_KNOT)
					+ " 0.05 0.3 0.05 0.05 20 force",
				in() + "playsound minecraft:item.lead.break master @a " + centre(2) + " 2 0.7",
				in() + "playsound minecraft:item.shield.block master @a " + centre(2) + " 1.5 1.2");
			for (int i = 0; i < 4; i++) {
				at(HANG_DROP + i, nudge(CONDEMNED, -stool / 4));
			}
			glide(HANG_DROP + BODY_LAG, "ct_noose", -stool, 4);
			at(HANG_DROP + 5, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 2 0.9");
			// Untied, they put a hand to their neck and pull the noose off, before they look up and throw their arms up
			// (with its knot behind their head, a head thrown back would go through it).
			at(RISE_FROM + 9, "kill @e[tag=ct_noose]",
				in() + "particle minecraft:block{block_state:\"minecraft:oak_planks\"} " + centre(1.45) + " 0.12 0.06 0.12 0.05 12 force",
				in() + "playsound minecraft:item.lead.untied master @a " + centre(1.4) + " 1.5 1");
		}
		// The gallows sinks back into the floor, and takes the body with it.
		intoTheFloor(LEAVE + BODY_LAG, "ct_gallows", below, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		if (dies) {
			for (int i = 0; i < 20; i++) {
				at(LEAVE + i, nudge(CONDEMNED, below / 20));
			}
		}
		executionerLeaves(END - 4, ex, ez);
	}

	/**
	 * The tank. Glass walls rise round the condemned, and the executioner pumps: the water climbs with each toll,
	 * to their knees, their chest, and over their head. They fight for air and go limp; or the glass bursts and the
	 * water runs away over the floor.
	 */
	private void drowning(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		// The tank is two and a half blocks tall. It, and its pump (a little taller), start this far under the floor.
		double tall = 2.75;
		double floats = 0.3;
		double ex = c.x() + PUMP_HAND[0] - PUMP_REACH;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_DROWN_DIES : BODY_DROWN_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 3.1));
		// The tank: glass, in an iron frame.
		start.add(model("tank_glass", c.x(), c.y() - tall, c.z(), 18, EXEC, "ct_tank", "ct_glass"));
		start.add(model("tank_frame", c.x(), c.y() - tall, c.z(), 18, EXEC, "ct_tank"));
		// The pump beside the tank: an iron column with a handle on top, and a copper pipe from it up the side of the
		// tank and over its rim, to a spout over the water. The executioner works the handle (the pack's doing: its hand
		// and the handle go up and down together).
		double pz = c.z() + PUMP_HAND[1];
		double px = c.x() + PUMP_HAND[0];
		start.add(model("pump", px, c.y() - tall, pz, 18, EXEC, "ct_tank"));
		start.add(model("pump_handle", px, c.y() - tall + PUMP_TOP, pz, pumpHandle(PUMP_DOWN), 18, EXEC, "ct_tank", PUMP_HANDLE));
		start.addAll(executioner(dies ? "Executioner.pump.dies" : "Executioner.pump.survives", null, ex, c.z(), -90));
		at(0, start);
		outOfTheFloor(0, 3, "ct_tank", tall, 18);
		at(3, in() + "playsound minecraft:block.copper.place master @a " + centre(0) + " 2 0.5");
		// The handle: up before each toll, and down with it; and with each stroke the water gushes out of the spout.
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			at(toll - 8, reshape(PUMP_HANDLE, 7, pumpHandle(PUMP_UP)), in() + "playsound minecraft:block.iron_trapdoor.open master @a " + xyz(px, c.y() + 1, pz) + " 1 1.4");
			at(toll, reshape(PUMP_HANDLE, 8, pumpHandle(PUMP_DOWN)), in() + "playsound minecraft:block.iron_trapdoor.close master @a " + xyz(px, c.y() + 1, pz) + " 1 1.2");
			for (int t = toll + 1; t <= toll + 9; t += 2) {
				at(t, in() + "particle minecraft:falling_water " + xyz(px + 0.72, c.y() + 2.4, pz) + " 0.03 0 0.03 0 6 force");
			}
		}
		// The water: as deep as it ever gets, and raised out of the floor inside the glass.
		at(22, model("water", c.x(), c.y(), c.z(), water(0.02), 18, EXEC, "ct_tank", "ct_water"));
		double[] levels = {0.75, 1.45, 2.3};
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		for (int i = 0; i < tolls.length; i++) {
			at(tolls[i] + 1, reshape("ct_water", 14, water(levels[i])),
				in() + "playsound minecraft:item.bucket.empty master @a " + centre(1) + " 2 0.7",
				in() + "playsound minecraft:block.water.ambient master @a " + centre(1) + " 2 1");
			for (int t = 2; t < 16; t += 4) {
				at(tolls[i] + t, in() + "particle minecraft:splash " + centre(levels[i] * t / 16) + " 0.35 0.05 0.35 0 12 force");
			}
		}
		// Under water: they float up off the floor, and fight for air.
		for (int i = 0; i < 10; i++) {
			at(DROWN_FIGHT + i, nudge(CONDEMNED, floats / 10));
		}
		for (int t = DROWN_FIGHT; t < STRIKE; t += 3) {
			at(t, in() + "particle minecraft:bubble_pop " + centre(2.0) + " 0.2 0.25 0.2 0.02 8 force",
				in() + "playsound minecraft:block.bubble_column.upwards_inside master @a " + centre(1) + " 1.2 " + num(1.0 + (t % 2) * 0.2));
		}
		at(DROWN_FIGHT + 5, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_drown master @a " + centre(1) + " 2 0.9");
		at(DROWN_FIGHT + 12, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_drown master @a " + centre(1) + " 2 0.8");
		if (dies) {
			// A last breath of bubbles, and they hang limp in the water.
			at(STRIKE, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_drown master @a " + centre(1) + " 2 0.7",
				in() + "particle minecraft:bubble_pop " + centre(2.1) + " 0.25 0.3 0.25 0.02 30 force");
			at(STRIKE + 6, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.6");
			for (int t = STRIKE + 10; t < LEAVE; t += 9) {
				at(t, in() + "particle minecraft:bubble_pop " + centre(1.9) + " 0.15 0.2 0.15 0.01 2 force");
			}
			for (int i = 0; i < 18; i++) {
				at(LEAVE + i, nudge(CONDEMNED, -(tall + 0.4) / 18));
			}
		} else {
			// The glass bursts: the water runs away over the floor, and they are left standing, coughing.
			survivorChest = 1.25;
			at(STRIKE, "kill @e[tag=ct_glass]",
				in() + "particle minecraft:block{block_state:\"minecraft:glass\"} " + centre(1.2) + " 0.7 1.1 0.7 0.3 120 force",
				in() + "playsound minecraft:block.glass.break master @a " + centre(1) + " 2 0.8",
				in() + "playsound minecraft:block.glass.break master @a " + centre(1) + " 2 1.2",
				in() + "playsound minecraft:entity.generic.splash master @a " + centre(0) + " 2 0.8",
				reshape("ct_water", 7, water(0.03)),
				model("puddle", c.x(), c.y() + 0.02, c.z(), shape(0, 0, 0, Quat.NONE, 0.45, 1, 0.45), 18, EXEC, "ct_tank", "ct_puddle"));
			at(STRIKE + 2, reshape("ct_puddle", 7, shape(0, 0, 0, Quat.NONE, 1.13, 1, 1.13)));
			for (int t = 0; t < 8; t += 2) {
				at(STRIKE + t, in() + "particle minecraft:splash " + centre(0.2) + " " + num(0.5 + t * 0.15) + " 0.2 " + num(0.5 + t * 0.15) + " 0 40 force");
			}
			for (int i = 0; i < 3; i++) {
				at(STRIKE + i, nudge(CONDEMNED, -floats / 3));
			}
			at(STRIKE + 8, in() + "playsound minecraft:entity.player.breath master @a " + centre(1) + " 2 0.9");
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_tank", -(tall + 0.4), 18);
		at(LEAVE, in() + "playsound minecraft:block.copper.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, c.z());
	}

	/**
	 * The tank's pump. Its handle turns on top of it, where the executioner's right hand is when it works it: the
	 * executioner stands {@code PUMP_REACH} west of it, facing the tank, its hand (an arm 12 pixels long from a shoulder
	 * 22 up, 5 to its right: the south) going between -1.9 and -0.6 radians (the pack's clip): up to 1.62 over the
	 * floor, and down to 0.75. A handle 0.7 long from a pivot 1.19 up reaches those at 37.6 degrees up and 38.3 down
	 * (the handle's model is that long to the middle of its grip).
	 */
	private static final double[] PUMP_HAND = {-0.96, 0.3125};
	private static final double PUMP_REACH = 1.04;
	private static final double PUMP_TOP = 1.19;
	private static final double PUMP_UP = 37.6;
	private static final double PUMP_DOWN = -38.3;
	private static final String PUMP_HANDLE = "ct_pump";

	/** The pump's handle, its end raised {@code degrees} (lowered, if negative), pointing west from its pivot. */
	private static String pumpHandle(double degrees) {
		// The model points west from its pivot, which is its middle.
		return shape(0, 0, 0, Quat.aboutZ(-degrees), 1, 1, 1);
	}

	/** How deep the tank's water is made: as deep as it ever gets. */
	private static final double WATER_DEEP = 37.0 / 16;

	/** The water in the tank, {@code deep} blocks deep: the rest of it is under the floor. */
	private static String water(double deep) {
		return shape(0, PROP_MIDDLE + deep - WATER_DEEP, 0, Quat.NONE, 1, 1, 1);
	}

	/**
	 * The heads of the cross's nails, from the middle of the foot rest's top (where the condemned stands): in their right
	 * palm, their left, and through their feet (x, y, z from, then width, height, depth). Their arms lie along the bar;
	 * the front of a hand or foot is 2 pixels in front of the middle.
	 */
	private static final double[][] NAIL_HEADS = {{-0.86, 1.2, 0.125, 0.09, 0.09, 0.05}, {0.77, 1.2, 0.125, 0.09, 0.09, 0.05},
		{-0.045, 0.06, 0.125, 0.09, 0.09, 0.05}};

	/** A nail's head, at its place from the cross's foot rest. */
	private String nail(double[] head, double x, double y, double z) {
		return prop(x, y, z, "\"minecraft:iron_block\"", head[0], head[1], head[2], head[3], head[4], head[5], 20, "", EXEC, "ct_nail");
	}

	/**
	 * The cross. It rises behind the condemned and lifts them, their arms spread along its bar. The executioner
	 * drives a nail with each toll (a hand, the other hand, the feet), then swings the hammer at their legs: their
	 * head drops and they hang there; or the last blow is stopped, and they are let down.
	 */
	/** Spared, they step this far forward off the cross's foot rest before they are down: clear of it, and of the cross. */
	private static final double OFF_THE_REST = 0.36;

	private void crucifixion(SeatView seat, boolean dies, Camera wide) {
		Settings.Circle c = circle();
		double below = -3.4;
		double lift = 0.4375;
		double front = c.z() + 0.95;
		// The condemned faces south. The executioner stands in front of each nail in turn, its hammer arm in line with
		// it, and walks from one to the next.
		double[] stands = {c.x() - 1.3, c.x() + 0.6, c.x() - 0.35};
		String[] nails = {xyz(c.x() - 0.95, c.y() + lift + 1.3, c.z() + 0.1), xyz(c.x() + 0.95, c.y() + lift + 1.3, c.z() + 0.1),
			xyz(c.x(), c.y() + lift + 0.1, c.z() + 0.1)};
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_CROSS_DIES : BODY_CROSS_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 0, 2.82, 0.3));
		// The cross: the upright behind them, the bar behind their arms, and a rest under their feet.
		start.add(model("cross", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_cross"));
		start.addAll(executioner(dies ? "Executioner.hammer.dies" : "Executioner.hammer.survives", "minecraft:mace", stands[0], front, 180));
		at(0, start);
		// The executioner stands in front of what it nails, its back to the south, and the executioner's body is west of
		// its hammer. So everything is seen from east of south, where it never stands between the camera and its work:
		// each nail from closer in, the executioner on the left of the picture and the nail in the middle of it (the
		// camera moves on as the executioner sets off for the next one, before it could walk across the picture), and how
		// it ends from where it began.
		double hands = c.y() + lift + 1.3;
		int walk = NAIL_WALK_BEFORE + NAIL_WALK + 1;
		cut(TOLL_1 - 9, cameraAt(c.x() + 0.3, c.y() + 1.9, c.z() + 1.9, c.x() - 0.86, hands, c.z() + 0.1));
		cut(TOLL_2 - walk, cameraAt(c.x() + 2.2, c.y() + 1.85, c.z() + 1.2, c.x() + 0.77, hands, c.z() + 0.1));
		// (The feet from the side: the hammer comes in from the left, and the cross is behind their legs.)
		cut(TOLL_3 - walk, cameraAt(c.x() + 1.7, c.y() + 0.85, c.z() + 0.45, c.x() - 0.05, c.y() + lift + 0.4, c.z() + 0.3));
		cut(AXE_CHOP + 6, wide);
		outOfTheFloor(0, 2 + BODY_LAG, "ct_cross", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		// The foot rest comes up under their feet and lifts them (their arms spread as it does: the pack's doing).
		for (int i = 0; i < 3; i++) {
			at(19 + i, nudge(CONDEMNED, lift / 3));
		}
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		for (int i = 0; i < tolls.length; i++) {
			if (i > 0) {
				// The executioner walks along to the next nail (its legs are the pack's doing).
				int from = tolls[i] - NAIL_WALK_BEFORE - NAIL_WALK;
				for (int step = 0; step < NAIL_WALK; step++) {
					double pace = (stands[i] - stands[i - 1]) / NAIL_WALK;
					at(from + step, "execute as @e[tag=" + EXECUTIONER + ",limit=1] at @s run tp @s ~" + num(pace * Math.cos(Math.toRadians(turned))) + " ~ ~"
						+ num(pace * Math.sin(Math.toRadians(turned))));
				}
				at(from, in() + "playsound minecraft:block.wood.step master @a " + centre(0) + " 1.5 0.7");
				at(from + NAIL_WALK / 2, in() + "playsound minecraft:block.wood.step master @a " + centre(0) + " 1.5 0.8");
			}
			// The nail stays where it went in: its head on their palm, or on the front of their feet.
			at(tolls[i], hurt(CONDEMNED), blood(nails[i], 14), nail(NAIL_HEADS[i], c.x(), c.y() + lift, c.z()),
				in() + "playsound minecraft:block.anvil.place master @a " + nails[i] + " 1.2 1.8",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 " + num(0.9 - i * 0.08));
		}
		at(STRIKE, in() + "playsound minecraft:entity.player.attack.sweep master @a " + centre(0) + " 2 0.6");
		if (dies) {
			String shins = xyz(c.x(), c.y() + lift + 0.4, c.z() + 0.1);
			at(AXE_CHOP, hurt(CONDEMNED), blood(shins, 30),
				in() + "playsound minecraft:block.bone_block.break master @a " + centre(0) + " 2 0.6",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6");
			at(AXE_CHOP + 10, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.7");
			for (int t = AXE_CHOP + 6; t < LEAVE; t += 7) {
				at(t, blood(nails[(t / 7) % 3], 3));
			}
			pool(AXE_CHOP + 8, EXEC, "ct_pool", c.x(), c.y(), c.z() + 0.15, 1.2, 34);
		} else {
			// The hammer is stopped half way, and they are let down: the nails are drawn out first.
			survivorChest = 1.65;
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			// The executioner steps back (backwards: it goes on facing the cross).
			int back = CROSS_BACK_TO - CROSS_BACK_FROM;
			for (int i = 0; i < back; i++) {
				double pace = CROSS_BACK / back;
				at(CROSS_BACK_FROM + i, "execute as @e[tag=" + EXECUTIONER + ",limit=1] at @s run tp @s ~" + num(-pace * Math.sin(Math.toRadians(turned))) + " ~ ~"
					+ num(pace * Math.cos(Math.toRadians(turned))));
			}
			at(CROSS_BACK_FROM, in() + "playsound minecraft:block.wood.step master @a " + centre(0) + " 1.5 0.7");
			at(RISE_FROM - 2, "kill @e[tag=ct_nail]", in() + "playsound minecraft:block.chain.break master @a " + centre(1) + " 1.2 1.6");
			// They come down off the foot rest: a step forward off it, and then down onto the floor before it. (Let
			// straight down, they would go through it, and stand in it.)
			int down = RISE_TO - RISE_FROM;
			for (int i = 1; i <= down; i++) {
				double off = Math.min(1, 2.0 * i / down);
				double drop = Math.max(0, 2.0 * i / down - 1);
				at(RISE_FROM + i - 1, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] "
					+ xyz(c.x(), c.y() + lift * (1 - drop) + 0.04 * Math.sin(Math.PI * off), c.z() + OFF_THE_REST * off) + " " + num(yaw(0)) + " 0");
			}
			at(RISE_TO - 1, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 1.5 0.9");
		}
		// The cross sinks back into the floor, and takes the body with it (and the nails in it).
		intoTheFloor(LEAVE + BODY_LAG, "ct_cross", below, 20);
		intoTheFloor(LEAVE + BODY_LAG, "ct_nail", below, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		if (dies) {
			for (int i = 0; i < 20; i++) {
				at(LEAVE + i, nudge(CONDEMNED, below / 20));
			}
		}
		executionerLeaves(END - 4, stands[2], dies ? front : front + CROSS_BACK);
	}

	// ---------------------------------------------------------------- the gas chamber

	/** The chamber's floor is a plate this thick: they stand on it. */
	private static final double CHAMBER_FLOOR = 1.0 / 16;
	/**
	 * The canister of gas: where it stands from the middle (west of the chamber: its pipe reaches the chamber's wall),
	 * how high the wheel on its valve is, and how far west of it the executioner stands, both hands on the wheel.
	 */
	private static final double[] CANISTER = {-20.5 / 16, 0.3};
	private static final double WHEEL_UP = 18.75 / 16;
	private static final double WHEEL_REACH = 0.75;
	private static final String VALVE_WHEEL = "ct_wheel";
	private static final String CHAMBER_DOOR = "ct_door";

	/** The chamber's door, swung so many degrees out on its hinge. */
	private static String door(double degrees) {
		return shape(0, 0, 0, Quat.about(0, 1, 0, degrees), 1, 1, 1);
	}

	/** The valve's wheel, turned so many quarter turns. */
	private static String wheel(int quarters) {
		return shape(0, 0, 0, Quat.about(0, 1, 0, -90 * quarters), 1, 1, 1);
	}

	/** One of the three hazes of gas (each a little inside the last), risen to {@code part} of the chamber's height. */
	private static String gas(double part, int layer) {
		double wide = 1 - 0.035 * layer;
		return shape(0, PROP_MIDDLE * part, 0, Quat.NONE, wide, part, wide);
	}

	/** A direction of the scene being staged, turned with it, as "dx dy dz" (for a puff sent on its way). */
	private String way(double dx, double dy, double dz) {
		double a = Math.toRadians(turned);
		return num(dx * Math.cos(a) - dz * Math.sin(a)) + " " + num(dy) + " " + num(dx * Math.sin(a) + dz * Math.cos(a));
	}

	/**
	 * The gas chamber. A booth of iron and glass rises from the floor with the condemned shut in it, and a canister
	 * beside it; the executioner turns the wheel on the canister's valve with each toll, and the gas comes in at their
	 * feet and rises, thicker each time. They choke, sink to their knees, and fall against the glass; or the wheel
	 * comes off in the executioner's hands, the gas blows out into its face, the chamber clears, and its door comes
	 * open.
	 */
	private void gasChamber(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.0;
		double cx = c.x() + CANISTER[0];
		double cz = c.z() + CANISTER[1];
		double ex = cx - WHEEL_REACH;
		List<String> start = new ArrayList<>();
		// They stand in it from the start, and come up out of the floor with it (its roof couldn't rise through them).
		start.add(standIn(xyz(c.x(), c.y() + CHAMBER_FLOOR + below, c.z()), 0, seat, dies ? BODY_GAS_DIES : BODY_GAS_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 2.95));
		start.add(model("chamber", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_chamber"));
		start.add(model("chamber_glass", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_chamber"));
		// Its door is its east side, hinged at the back.
		start.add(model("chamber_door", c.x() + 12.5 / 16, c.y() + 18.25 / 16 + below, c.z() - 11.5 / 16, door(0), 20, EXEC, "ct_chamber", CHAMBER_DOOR));
		start.add(model("canister", cx, c.y() + below, cz, 20, EXEC, "ct_chamber"));
		start.add(model("valve_wheel", cx, c.y() + WHEEL_UP + below, cz, wheel(0), 20, EXEC, "ct_chamber", VALVE_WHEEL));
		start.addAll(executioner(dies ? "Executioner.valve.dies" : "Executioner.valve.survives", null, ex, cz, -90));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_chamber", -below, 20);
		at(2, in() + "playsound minecraft:block.copper.place master @a " + centre(0) + " 2 0.5");
		at(25, in() + "playsound minecraft:block.iron_door.close master @a " + centre(1) + " 2 0.6");
		// They beat on the glass (the pack's doing).
		for (int knock : new int[] {16, 21, 27}) {
			at(knock, in() + "playsound minecraft:block.glass.hit master @a " + centre(1.4) + " 2 0.8");
		}
		String valve = xyz(cx, c.y() + WHEEL_UP, cz);
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		for (int i = 0; i < tolls.length; i++) {
			int toll = tolls[i];
			int until = i == 2 ? STRIKE : tolls[i + 1];
			// A quarter turn of the wheel with each toll (the executioner's hands are on it: the pack's doing)...
			at(toll - 2, reshape(VALVE_WHEEL, 8, wheel(i + 1)),
				in() + "playsound minecraft:block.iron_trapdoor.open master @a " + valve + " 1.5 " + num(0.6 + 0.1 * i));
			// ...and more gas comes in at their feet, with a hiss, and rises: a haze, thicker each time.
			at(toll + 2, modelLit(LIT, "gas", c.x(), c.y(), c.z(), gas(0.02, i), 0, EXEC, "ct_chamber", "ct_gas", "ct_gas" + i),
				in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0.3) + " 1.5 " + num(0.5 + 0.1 * i),
				in() + "playsound minecraft:entity.creeper.primed master @a " + centre(0.3) + " 1 0.5");
			at(toll + 4, reshape("ct_gas" + i, 16, gas(1, i)));
			for (int t = toll + 3; t < until; t += 4) {
				double up = 0.25 + (0.5 + 0.45 * i) * Math.min(1, (t - toll) / 14.0);
				at(t, in() + "particle minecraft:noxious_gas " + centre(up) + " 0.2 0.1 0.2 0.01 " + (1 + i) + " force");
			}
		}
		// It is in their lungs: they choke.
		at(TOLL_3 + 8, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_drown master @a " + centre(1) + " 2 1.1");
		at(TOLL_3 + 14, in() + "playsound minecraft:entity.player.hurt_drown master @a " + centre(1) + " 2 1");
		if (dies) {
			// The valve is opened all the way, and the gas roars in.
			at(STRIKE - 1, reshape(VALVE_WHEEL, 3, wheel(4)));
			at(STRIKE + 2, reshape(VALVE_WHEEL, 3, wheel(5)));
			at(STRIKE, in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0.3) + " 2 0.4",
				in() + "particle minecraft:noxious_gas " + centre(0.9) + " 0.22 0.5 0.22 0.02 10 force");
			at(STRIKE + 1, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.7");
			// Their knees give: they sink down, just as fast as their legs fold (the pack's doing), and fall forward
			// against the glass.
			follow(CONDEMNED, GAS_FALL_FROM, GAS_FALL_TO, t -> -kneelDepth(ease(t, GAS_FALL_FROM, GAS_FALL_TO)));
			at(GAS_FALL_TO, in() + "playsound minecraft:block.glass.hit master @a " + centre(0.8) + " 2 0.6",
				in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.7");
			for (int t = STRIKE + 4; t < LEAVE; t += 5) {
				at(t, in() + "particle minecraft:noxious_gas " + centre(1.2) + " 0.22 0.5 0.22 0.01 2 force");
			}
			// The chamber sinks back into the floor, and takes them with it.
			for (int i = 0; i < 20; i++) {
				at(LEAVE + i, nudge(CONDEMNED, below / 20));
			}
		} else {
			// The wheel comes off in the executioner's hands, and lands at its feet: the gas blows out of the broken
			// valve, into its face, and the chamber clears.
			survivorChest = 1.25;
			at(STRIKE, reshape(VALVE_WHEEL, 3, shape(-0.3, 0.45, 0.3, Quat.about(1, 0, 1, 80), 1, 1, 1)),
				in() + "playsound minecraft:entity.item.break master @a " + valve + " 2 0.7",
				in() + "playsound minecraft:block.chain.break master @a " + valve + " 2 0.6");
			at(STRIKE + 3, reshape(VALVE_WHEEL, 4, shape(-0.4, 0.035 - WHEEL_UP, 0.62, Quat.NONE, 1, 1, 1)));
			at(STRIKE + 7, in() + "playsound minecraft:block.chain.fall master @a " + valve + " 1.5 1.2");
			for (int t = STRIKE; t < STRIKE + 26; t += 2) {
				// (A count of none: one puff, sent the way the three numbers before its speed say.)
				at(t, in() + "particle minecraft:noxious_gas " + valve + " " + way(-1, 0.5, 0) + " 0.25 0 force",
					in() + "playsound minecraft:block.fire.extinguish master @a " + valve + " 0.6 " + num(0.6 + (t % 4) * 0.1));
			}
			for (int layer = 0; layer < 3; layer++) {
				at(STRIKE + 4 + layer * 5, reshape("ct_gas" + layer, 14, gas(0.02, layer)));
			}
			at(STRIKE + 30, "kill @e[tag=ct_gas]");
			at(STRIKE + 10, in() + "playsound minecraft:entity.player.breath master @a " + centre(1) + " 2 0.9");
			// The door comes open (what is left of the gas pours out of it), and they stagger out of it, and round to
			// face the circle: a figure turns the way it walks, so the last of it is a few short steps that way.
			at(GAS_OUT - 4, reshape(CHAMBER_DOOR, 5, door(95)), in() + "playsound minecraft:block.iron_door.open master @a " + centre(1) + " 2 0.7");
			for (int t = GAS_OUT - 3; t < GAS_OUT + 8; t += 3) {
				at(t, in() + "particle minecraft:noxious_gas " + xyz(c.x() + 0.95, c.y() + 0.9, c.z()) + " " + way(1, 0.3, 0) + " 0.12 0 force");
			}
			// (Well clear of the chamber: when it goes back into the floor, its roof comes down past where they stand.)
			int out = 7;
			double clear = 1.53;
			for (int i = 1; i <= out; i++) {
				at(GAS_OUT + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() + clear * i / out, c.y() + (i < 4 ? CHAMBER_FLOOR : 0), c.z()) + " "
					+ num(yaw(-90)) + " 0");
			}
			for (int i = 1; i <= 6; i++) {
				at(GAS_OUT + out + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() + clear - 0.013 * i, c.y(), c.z() + 0.055 * i) + " " + num(yaw(0))
					+ " 0");
			}
			at(GAS_OUT + 2, in() + "playsound minecraft:block.copper.step master @a " + centre(0) + " 1.5 0.8");
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_chamber", below, 20);
		at(LEAVE, in() + "playsound minecraft:block.copper.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, cz);
	}

	// ---------------------------------------------------------------- the firing squad

	/** How far north of the middle the condemned stands at their post, and the wall behind it. */
	private static final double POST_AT = -0.25;
	private static final double WALL_AT = -1.0;
	/**
	 * Where the three riflemen stand, from the middle: one on its feet to either side of the camera's picture, and one
	 * on its knees between them, under it. And where a standing rifleman's musket ends when it is levelled: how far
	 * before it, and how high.
	 */
	private static final double[][] RIFLEMEN = {{-1.2, 1.3}, {1.2, 1.3}, {-0.35, 1.8}};
	private static final double MUZZLE_OUT = 1.35;
	private static final double MUZZLE_UP = 1.5;

	/** The puff of smoke a rifleman comes and goes in: a small one for the one on its knees, right under the camera. */
	private String puff(double[] rifleman, boolean low) {
		Settings.Circle c = circle();
		return in() + "particle minecraft:large_smoke " + xyz(c.x() + rifleman[0], c.y() + (low ? 0.5 : 1), c.z() + rifleman[1]) + " 0.25 " + (low ? "0.25" : "0.6")
			+ " 0.25 0.01 " + (low ? 4 : 8) + " force";
	}

	/**
	 * The firing squad. A brick wall and a post rise behind the condemned, and they are tied to the post; three hooded
	 * riflemen bring their muskets up at the first toll, level them at the second, and cock them at the third. Then
	 * they fire: the condemned sags in the ropes, their blood on the wall behind them; or every musket misfires, and
	 * one goes off late, at the sky.
	 */
	private void firingSquad(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double pz = c.z() + POST_AT;
		double wz = c.z() + WALL_AT;
		// The face of the wall that looks at them.
		double wall = wz + 0.13;
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y(), pz), 0, seat, dies ? BODY_SHOT_DIES : BODY_SHOT_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 0, 2.75, POST_AT));
		start.add(model("wall", c.x(), c.y() - 2.6, wz, 14, EXEC, "ct_wall"));
		start.add(model("stake", c.x(), c.y() - 2.6, pz, 14, EXEC, "ct_wall"));
		// The squad: a musket each. Two stand; the third kneels before them. Each faces the post.
		String[] clips = dies ? new String[] {"Executioner.rifle.dies", "Executioner.rifle.dies", "Executioner.rifle.low.dies"}
			: new String[] {"Executioner.rifle.survives", "Executioner.rifle.late.survives", "Executioner.rifle.low.survives"};
		double[][] muzzles = new double[RIFLEMEN.length][];
		for (int i = 0; i < RIFLEMEN.length; i++) {
			boolean low = i == 2;
			double far = Math.hypot(RIFLEMEN[i][0], RIFLEMEN[i][1] - POST_AT);
			double fx = -RIFLEMEN[i][0] / far;
			double fz = (POST_AT - RIFLEMEN[i][1]) / far;
			double x = c.x() + RIFLEMEN[i][0];
			double z = c.z() + RIFLEMEN[i][1];
			start.add(armed(clips[i], "musket", x, c.y() - (low ? KNEEL_DEPTH : 0), z, CircleStage.yawToward(fx, fz)));
			start.add(puff(RIFLEMEN[i], low));
			muzzles[i] = new double[] {x + fx * MUZZLE_OUT, c.y() + MUZZLE_UP - (low ? 0.4 : 0), z + fz * MUZZLE_OUT};
		}
		at(0, start);
		outOfTheFloor(0, 3, "ct_wall", 2.6, 14);
		at(3, in() + "playsound minecraft:block.stone.place master @a " + centre(0) + " 2 0.5");
		// Once the post is up behind them they are tied to it, at the chest and at the knees.
		List<String> tied = new ArrayList<>();
		for (double[] band : new double[][] {{1.18, 0.53}, {0.5, 0.28}}) {
			for (double[] bar : binding(band[0], band[1])) {
				tied.add(rope(c.x(), c.y(), pz, bar[0], bar[1], bar[2], bar[3], bar[4], bar[5], 0, EXEC, "ct_bound"));
			}
		}
		tied.add(in() + "playsound minecraft:item.lead.tied master @a " + centre(1) + " 1.5 0.8");
		at(19, tied);
		// Ready: the muskets come up. Aim: they are levelled (the pack's doing). And cocked, one after another.
		at(TOLL_1, in() + "playsound minecraft:item.armor.equip_chain master @a " + centre(1) + " 2 0.7");
		at(TOLL_2, in() + "playsound minecraft:item.armor.equip_iron master @a " + centre(1) + " 2 0.8");
		for (int i = 0; i < muzzles.length; i++) {
			at(TOLL_3 + 2 + 3 * i, in() + "playsound minecraft:block.tripwire.click_on master @a " + xyz(muzzles[i]) + " 2 " + num(0.6 + 0.1 * i));
		}
		if (dies) {
			// Fire: flame and a cloud of smoke at each muzzle, all but together.
			int[] fires = {0, 1, 1};
			for (int i = 0; i < muzzles.length; i++) {
				at(STRIKE + fires[i], shot(muzzles[i]));
			}
			// Through them and into the wall: three holes in the brick, its dust, and their blood on it.
			String chest = xyz(c.x(), c.y() + 1.2, pz + 0.1);
			List<String> hit = new ArrayList<>(List.of(hurt(CONDEMNED), blood(chest, 50), gore(chest, 14),
				in() + "playsound minecraft:entity.player.hurt master @a " + chest + " 2 0.7",
				in() + "particle minecraft:block{block_state:\"minecraft:bricks\"} " + xyz(c.x(), c.y() + 1.2, wall + 0.05) + " 0.4 0.3 0.02 0.1 30 force",
				in() + "playsound minecraft:block.stone.break master @a " + xyz(c.x(), c.y() + 1.2, wall) + " 2 0.7",
				model("blood", c.x() + 0.05, c.y() + 1.2, wall, shape(0, 0, 0, Quat.aboutX(90), 0.1, 1, 0.1), 0, EXEC, "ct_wall", "ct_splash")));
			for (double[] hole : new double[][] {{-0.42, 1.42}, {0.4, 1.02}, {0.3, 1.66}}) {
				hit.add(prop(c.x() + hole[0], c.y() + hole[1], wall, "\"minecraft:black_concrete\"", -0.035, -0.035, -0.02, 0.07, 0.07, 0.03, 0, "", EXEC,
					"ct_wall"));
			}
			at(STRIKE + 1, hit);
			at(STRIKE + 3, reshape("ct_splash", 7, shape(0, 0, 0, Quat.aboutX(90), 0.45, 1, 0.45)));
			// They sag in the ropes, and bleed.
			for (int i = 0; i < 4; i++) {
				at(STRIKE + 3 + i, nudge(CONDEMNED, -0.1 / 4));
			}
			at(STRIKE + 9, in() + "playsound minecraft:entity.player.death master @a " + chest + " 2 0.8");
			pool(STRIKE + 7, EXEC, "ct_pool", c.x(), c.y(), pz + 0.2, 1.2, 34);
			for (int t = STRIKE + 8; t < LEAVE; t += 7) {
				at(t, blood(xyz(c.x(), c.y() + 0.9, pz + 0.12), 3));
			}
		} else {
			// Three clicks, and nothing: a wisp of smoke from one pan...
			survivorChest = 1.25;
			int[] clicks = {0, 2, 3};
			for (int i = 0; i < muzzles.length; i++) {
				at(STRIKE + clicks[i], in() + "playsound minecraft:block.dispenser.fail master @a " + xyz(muzzles[i]) + " 2 " + num(1.1 + 0.1 * i));
			}
			at(STRIKE + 2, in() + "particle minecraft:smoke " + xyz(muzzles[0]) + " 0.05 0.05 0.05 0.01 6 force",
				in() + "playsound minecraft:block.fire.extinguish master @a " + xyz(muzzles[0]) + " 1 1.6");
			// ...until one of the muskets, held up to be looked at, goes off late: at the sky.
			at(LATE_SHOT, shot(new double[] {c.x() + RIFLEMEN[1][0], c.y() + 2.75, c.z() + RIFLEMEN[1][1]}));
			// They are untied before they throw their arms up.
			at(RISE_FROM, "kill @e[tag=ct_bound]", in() + "playsound minecraft:item.lead.break master @a " + centre(1) + " 1.5 0.9");
		}
		// The wall and the post sink back into the floor, and take the body with them.
		intoTheFloor(LEAVE + BODY_LAG, "ct_wall", -3, 20);
		at(LEAVE, in() + "playsound minecraft:block.stone.break master @a " + centre(0) + " 2 0.5");
		if (dies) {
			intoTheFloor(LEAVE + BODY_LAG, "ct_bound", -3, 20);
			for (int i = 0; i < 20; i++) {
				at(LEAVE + i, nudge(CONDEMNED, -3.0 / 20));
			}
		}
		for (int i = 0; i < RIFLEMEN.length; i++) {
			at(END - 4, puff(RIFLEMEN[i], i == 2));
		}
		vanish(END - 4, EXECUTIONER);
	}

	/** A musket goes off: a spit of flame, sparks and a puff of smoke at its mouth (soon gone: it mustn't hide what it did), and its bang. */
	private List<String> shot(double[] muzzle) {
		String at = xyz(muzzle);
		return List.of(in() + "particle minecraft:small_flame " + at + " 0.03 0.03 0.03 0.08 5 force",
			in() + "particle minecraft:firework " + at + " 0.03 0.03 0.03 0.1 6 force",
			in() + "particle minecraft:poof " + at + " 0.08 0.08 0.08 0.03 6 force",
			in() + "playsound minecraft:entity.generic.explode master @a " + at + " 1.2 1.8",
			in() + "playsound minecraft:entity.firework_rocket.blast master @a " + at + " 2 0.6");
	}

	// ---------------------------------------------------------------- the electric chair

	/**
	 * The chair's seat over the floor. A seated figure is put 0.6 under what it rides, and its thighs are 0.586 over its
	 * own feet (which it doesn't stand on): so this is how high what the condemned sits on is, and how high over the
	 * floor their own feet are, from which everything on them is measured.
	 */
	private static final double CHAIR_SEAT = 9.0 / 16;
	private static final double CHAIR_RIDE = CHAIR_SEAT + 0.6 - 0.586;
	private static final double SEATED = CHAIR_SEAT - 0.586;
	/**
	 * The cap: where its rim is when it is down on their head (the top of which is 1.875 over their feet; the cap's crown
	 * is two pixels over its rim), and how far up it waits.
	 */
	private static final double CAP_DOWN = SEATED + 1.875 + 0.01 - 2.0 / 16;
	private static final double CAP_LIFT = 0.3;
	private static final String CAP = "ct_cap";
	/** Spared, they get up out of the chair at this tick. */
	static final int CHAIR_UP = RISE_FROM + 4;
	/**
	 * The switchboard: where it stands from the middle (its face to the south). Its great switch turns on a hinge this
	 * high, on its face; the executioner stands this far west of the hinge, its right hand on the lever, which points
	 * up to it before it is thrown and down after (in degrees: where the pack's clip has the hand).
	 */
	private static final double[] BOARD = {-1.15, 0.75};
	private static final double SWITCH_UP = 21.6 / 16;
	private static final double SWITCH_REACH = 0.945;
	private static final double LEVER_READY = 40;
	private static final double LEVER_THROWN = -41;
	private static final String LEVER = "ct_lever";
	/**
	 * The chair's straps, from the middle of its floor: over each wrist, over both ankles, and across their lap (each is
	 * x, y, z from, then width, height, depth).
	 */
	private static final double[][] STRAPS = {
		{0.21, 1.03, 0.38, 0.28, 0.05, 0.07}, {0.47, 0.8125, 0.38, 0.04, 0.2675, 0.07}, {0.19, 0.8125, 0.38, 0.04, 0.2675, 0.07},
		{-0.49, 1.03, 0.38, 0.28, 0.05, 0.07}, {-0.51, 0.8125, 0.38, 0.04, 0.2675, 0.07}, {-0.23, 0.8125, 0.38, 0.04, 0.2675, 0.07},
		{-0.47, 0.7, 0.55, 0.94, 0.05, 0.07}, {0.44, 0.4375, 0.55, 0.04, 0.3125, 0.07}, {-0.48, 0.4375, 0.55, 0.04, 0.3125, 0.07},
		{-0.26, 0.8, 0.12, 0.52, 0.05, 0.07}, {0.25, 0.5625, 0.12, 0.04, 0.2875, 0.07}, {-0.29, 0.5625, 0.12, 0.04, 0.2875, 0.07}};

	/**
	 * The cables, from the middle of the chair's floor: down the back of the board, along the floor to the chair, up its
	 * back (beside its west post, which is this far north of the middle), and along its top to the arm the cap hangs on.
	 */
	private static final double CHAIR_BACK = -0.465;

	private static double[][] cables() {
		double x = BOARD[0] + 0.2;
		double z = BOARD[1] - 0.12;
		return new double[][] {
			{x - 0.03, 0.03, z - 0.03, 0.06, 0.845, 0.06},
			{x - 0.03, 0.01, CHAIR_BACK, 0.06, 0.06, z + 0.03 - CHAIR_BACK},
			{x - 0.03, 0.01, CHAIR_BACK, -0.47 - (x - 0.03), 0.06, 0.06},
			{-0.53, 0.125, CHAIR_BACK, 0.06, 2.5, 0.06},
			{-0.53, 2.625, CHAIR_BACK, 0.5, 0.06, 0.06}};
	}

	/** The great switch's lever, its grip raised so many degrees (lowered, if negative), pointing west from its hinge. */
	private static String lever(double degrees) {
		return shape(0, 0, 1.75 / 16, Quat.aboutZ(-degrees), 1, 1, 1);
	}

	/** The meter's needle: hard over to the left with no current, and to the right with all of it. */
	private static String needle(double part) {
		return shape(0, 0, 1.9 / 16, Quat.aboutZ(60 - 120 * part), 1, 1, 1);
	}

	/** Lights one of the board's three lamps, or puts it out. */
	private static String lamp(int which, boolean lit) {
		return "execute as @e[tag=ct_lamp" + which + "] run data merge entity @s {block_state:" + (lit
			? "{id:\"minecraft:redstone_lamp\",properties:{lit:\"true\"}},brightness:{sky:15,block:15}" : "\"minecraft:redstone_lamp\",brightness:{sky:15,block:0}") + "}";
	}

	/**
	 * The electric chair. It rises from the floor with the condemned strapped into it, and a switchboard beside it. The
	 * cap comes down on their head with the first toll; with each toll a lamp lights on the board and its needle climbs;
	 * then the executioner throws the great switch. They go rigid, shake, their bones showing through, and are left
	 * smoking in the chair; or the board blows instead, and it is the executioner who gets the current.
	 */
	private void electrocution(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.5;
		double bx = c.x() + BOARD[0];
		double bz = c.z() + BOARD[1];
		double ex = bx - SWITCH_REACH;
		// Its right hand (to its south: it faces east) is in the plane the lever swings in, just before the board's face.
		double ez = bz + 1.75 / 16 - RIGHT_HAND * 15 / 16;
		String rides = "ct_rides";
		List<String> start = new ArrayList<>();
		// What they sit on: a seated figure is drawn sitting on whatever it rides, and goes where that goes.
		start.add(in() + "summon minecraft:item_display " + xyz(c.x(), c.y() + CHAIR_RIDE + below, c.z()) + " {Tags:[" + tags(EXEC, "ct_chair", rides)
			+ "],teleport_duration:20}");
		start.add(standIn(xyz(c.x(), c.y() + SEATED + below, c.z()), 0, seat, dies ? BODY_CHAIR_DIES : BODY_CHAIR_SURVIVES, EXEC, CONDEMNED));
		start.add("ride @e[tag=" + CONDEMNED + ",limit=1] mount @e[tag=" + rides + ",limit=1]");
		start.add(nameOver(seat, 2.95));
		start.add(model("chair", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_chair"));
		start.add(model("chair_cap", c.x(), c.y() + CAP_DOWN + CAP_LIFT + below, c.z(), 20, EXEC, "ct_chair", CAP));
		for (double[] strap : STRAPS) {
			start.add(band("strap", c.x(), c.y() + below, c.z(), strap[0], strap[1], strap[2], strap[3], strap[4], strap[5], 20, EXEC, "ct_chair", "ct_strap"));
		}
		for (double[] cable : cables()) {
			start.add(band("cable", c.x(), c.y() + below, c.z(), cable[0], cable[1], cable[2], cable[3], cable[4], cable[5], 20, EXEC, "ct_chair"));
		}
		// The switchboard: its lamps (dark), its meter's needle (at nothing), and the great switch's lever (up).
		start.add(model("switchboard", bx, c.y() + below, bz, 20, EXEC, "ct_chair"));
		for (int i = 0; i < 3; i++) {
			start.add(prop(bx, c.y() + below, bz, "\"minecraft:redstone_lamp\"", (-4.75 + 3.75 * i) / 16, 35.25 / 16, 1.5 / 16, 2.0 / 16, 2.0 / 16, 1.0 / 16, 20,
				SKY_LIGHT, EXEC, "ct_chair", "ct_lamp" + i));
		}
		start.add(model("needle", bx, c.y() + 28.5 / 16 + below, bz, needle(0), 20, EXEC, "ct_chair", "ct_needle"));
		start.add(model("knife_switch", bx, c.y() + SWITCH_UP + below, bz, lever(LEVER_READY), 20, EXEC, "ct_chair", LEVER));
		start.addAll(executioner(dies ? "Executioner.switch.dies" : "Executioner.switch.survives", null, ex, ez, -90));
		at(0, start);
		outOfTheFloor(0, 2, "ct_chair", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		at(24, in() + "playsound minecraft:item.armor.equip_leather master @a " + centre(1) + " 2 0.7");
		// With the first toll the cap comes down onto their head.
		glide(TOLL_1, CAP, -CAP_LIFT, CAP_ON - TOLL_1);
		at(TOLL_1, in() + "playsound minecraft:block.chain.step master @a " + centre(2.4) + " 2 0.6");
		at(CAP_ON, in() + "playsound minecraft:block.iron_trapdoor.close master @a " + centre(1.9) + " 2 0.7");
		// With each toll a lamp lights on the board, the needle climbs, and the hum rises.
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		String board = xyz(bx, c.y() + 2.2, bz + 0.15);
		for (int i = 0; i < tolls.length; i++) {
			at(tolls[i] + 2, lamp(i, true), reshape("ct_needle", 6, needle((i + 1) / 3.0)),
				in() + "playsound minecraft:block.lever.click master @a " + board + " 2 0.7",
				in() + "playsound minecraft:block.beacon.ambient master @a " + board + " 2 " + num(0.7 + 0.25 * i),
				in() + "particle minecraft:electric_spark " + board + " 0.2 0.1 0.05 0.3 " + (4 + 4 * i) + " force");
		}
		at(TOLL_3 + 6, in() + "particle minecraft:electric_spark " + centre(2) + " 0.2 0.05 0.2 0.3 8 force",
			in() + "playsound minecraft:block.beacon.power_select master @a " + centre(2) + " 1.5 1.6");
		// The great switch is thrown (the executioner's hand is on its lever: the pack's doing).
		at(STRIKE - 1, reshape(LEVER, 3, lever(LEVER_THROWN)));
		at(STRIKE + 1, in() + "playsound minecraft:block.iron_door.close master @a " + board + " 2 0.6",
			in() + "particle minecraft:electric_spark " + xyz(bx - 0.2, c.y() + 1.15, bz + 0.15) + " 0.1 0.1 0.05 0.5 12 force");
		if (dies) {
			// The current: they go rigid and shake, and their bones show through, again and again. (The bones wait inside
			// them, too small to see, seated as they are; the two swap sizes.)
			String rides2 = "ct_rides2";
			at(ZAP_FROM - 3, in() + "summon minecraft:item_display " + xyz(c.x(), c.y() + CHAIR_RIDE, c.z()) + " {Tags:[" + tags(EXEC, "ct_chair", rides2)
					+ "],teleport_duration:20}",
				bones(xyz(c.x(), c.y() + SEATED, c.z()), 0, false, TINY),
				"ride @e[tag=ct_bones,limit=1] mount @e[tag=" + rides2 + ",limit=1]");
			at(ZAP_FROM, hurt(CONDEMNED), in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + centre(1) + " 1.5 1.4",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6");
			for (int flash = 0; flash < 6; flash++) {
				boolean showBones = flash % 2 == 0;
				at(ZAP_FROM + flash * 2, size(CONDEMNED, showBones ? TINY : 1), size("ct_bones", showBones ? 1 : TINY), lamp(flash % 3, !showBones),
					in() + "particle minecraft:electric_spark " + centre(1.2) + " 0.35 0.6 0.35 0.25 28 force",
					in() + "playsound minecraft:entity.guardian.attack master @a " + centre(1) + " 1.2 " + num(1.6 + 0.1 * (flash % 2)));
			}
			vanish(ZAP_TO + 1, "ct_bones");
			// The current is cut: the lamps go out, the needle falls back, the lever is put up again; and they smoke.
			at(ZAP_TO, lamp(0, false), lamp(1, false), lamp(2, false), reshape("ct_needle", 8, needle(0)), reshape(LEVER, 4, lever(LEVER_READY)),
				in() + "playsound minecraft:block.beacon.deactivate master @a " + board + " 2 0.8",
				in() + "playsound minecraft:block.fire.extinguish master @a " + centre(1.9) + " 1.5 1.2");
			at(ZAP_TO + 4, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.6");
			for (int t = ZAP_TO; t < LEAVE; t += 4) {
				at(t, in() + "particle minecraft:smoke " + centre(1.95) + " 0.2 0.1 0.2 0.01 4 force",
					(t - ZAP_TO) % 8 == 0 ? in() + "particle minecraft:campfire_cosy_smoke " + centre(2) + " 0.1 0.05 0.1 0.005 1 force"
						: in() + "particle minecraft:small_flame " + centre(1.9) + " 0.15 0.03 0.15 0.005 1 force");
			}
			// The cap lifts off them, and their head drops (the pack's doing).
			glide(CAP_OFF, CAP, CAP_LIFT, 10);
			at(CAP_OFF, in() + "playsound minecraft:block.chain.step master @a " + centre(2.4) + " 2 0.6");
		} else {
			// The switch is thrown, and the board blows instead: its lamps burst, its fuse goes with a bang, and the current
			// goes up the lever into the executioner (whose bones show through, for a moment).
			survivorChest = 1.3;
			String hooded = xyz(ex, c.y() + 1.2, ez);
			at(STRIKE - 3, bonesOf("ct_xbones", xyz(ex, c.y(), ez), -90, TINY));
			at(STRIKE + 1, "kill @e[tag=ct_lamp0]", "kill @e[tag=ct_lamp1]", "kill @e[tag=ct_lamp2]", reshape("ct_needle", 3, needle(0)),
				in() + "particle minecraft:block{block_state:\"minecraft:redstone_lamp\"} " + board + " 0.3 0.1 0.05 0.2 30 force",
				in() + "particle minecraft:electric_spark " + xyz(bx, c.y() + 1.8, bz + 0.15) + " 0.35 0.5 0.1 0.6 50 force",
				in() + "particle minecraft:large_smoke " + xyz(bx, c.y() + 1.8, bz) + " 0.2 0.4 0.1 0.02 16 force",
				in() + "playsound minecraft:block.glass.break master @a " + board + " 2 1.2",
				in() + "playsound minecraft:entity.generic.explode master @a " + board + " 1 1.9",
				in() + "playsound minecraft:entity.guardian.attack master @a " + hooded + " 1.2 1.7");
			for (int flash = 0; flash < 6; flash++) {
				boolean showBones = flash % 2 == 0;
				at(STRIKE + 1 + flash, size(EXECUTIONER, showBones ? TINY : 1), size("ct_xbones", showBones ? 1 : TINY),
					in() + "particle minecraft:electric_spark " + hooded + " 0.25 0.6 0.25 0.25 14 force");
			}
			vanish(STRIKE + 8, "ct_xbones");
			for (int t = STRIKE + 6; t < RISE_FROM + 6; t += 4) {
				at(t, in() + "particle minecraft:large_smoke " + xyz(bx, c.y() + 2.3, bz) + " 0.25 0.3 0.1 0.01 3 force",
					in() + "particle minecraft:smoke " + xyz(ex, c.y() + 1.9, ez) + " 0.15 0.2 0.15 0.01 3 force");
			}
			// The cap lifts off them; the straps are undone; and they get up out of the chair, and step down off it.
			glide(CAP_FREE, CAP, CAP_LIFT, 8);
			at(CAP_FREE, in() + "playsound minecraft:block.chain.step master @a " + centre(2.4) + " 2 0.7");
			at(RISE_FROM, "kill @e[tag=ct_strap]", in() + "playsound minecraft:item.armor.equip_leather master @a " + centre(1) + " 2 1.1");
			// (They stand up on the board their legs lay on, clear of the cap; step down off it to the side away from the
			// switchboard, far enough to land clear of the chair's platform; and step back beside the chair, facing the
			// circle: no nearer the camera than they sat.)
			double board0 = 7.0 / 16;
			double down = 0.95;
			at(CHAIR_UP, only(CONDEMNED) + "ride @s dismount",
				in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x(), c.y() + board0, c.z() + 0.6) + " " + num(yaw(0)) + " 0",
				in() + "playsound minecraft:block.wood.step master @a " + centre(0.5) + " 1.5 0.8");
			int steps = 4;
			for (int i = 1; i <= steps; i++) {
				double part = (double) i / steps;
				at(CHAIR_UP + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() + down * part, c.y() + board0 * (1 - part) + 0.12 * Math.sin(Math.PI * part),
					c.z() + 0.6 - 0.05 * part) + " " + num(yaw(-90)) + " 0");
			}
			at(CHAIR_UP + steps, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 1.5 0.9");
			for (int i = 1; i <= steps; i++) {
				double part = (double) i / steps;
				// (Not beside the posts of its back: their hand would be in one when they throw their arms up.)
				at(CHAIR_UP + steps + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() + down + 0.25 * part, c.y(), c.z() + 0.55 - 0.65 * part) + " "
					+ num(yaw(0)) + " 0");
			}
		}
		// The chair sinks back into the floor, and takes whoever still sits in it along.
		intoTheFloor(LEAVE, "ct_chair", below, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, ez);
	}

	// ---------------------------------------------------------------- the stake

	/** The hoist stands a little east of the middle, so that whoever hangs from it clears its posts; the stake is at the middle. */
	private static final double HOIST_EAST = 0.1;
	/**
	 * A body lying face down lies along the way it faces: its feet are this far behind where it "is", and its underside
	 * and its back this far over that.
	 */
	private static final double LYING_FEET = 1.076;
	private static final double LYING_UNDER = 0.175;
	private static final double LYING_BACK = 0.41;
	/** How far from their feet their belly is, which is over the stake. */
	private static final double BELLY = 0.879;
	/**
	 * The stake's point over the floor; how high over the floor their underside hangs at first; and how much higher each
	 * heave takes them.
	 */
	private static final double SPIKE_TOP = 22.0 / 16;
	private static final double HANGS = 1.5;
	private static final double HEAVE = 0.22;
	/**
	 * The bottom of the hoist's pulley block over the floor; and the block at the end of its beam that the hauling rope
	 * comes down from: how far west and south of the hoist's middle, how high, and how long that rope is.
	 */
	private static final double PULLEY = 40.0 / 16;
	private static final double[] HAUL = {-23.4 / 16, 3.75 / 16, 42.5 / 16};
	private static final double HAUL_LONG = 2.6;
	private static final String SLING = "ct_sling";
	private static final String HOIST_ROPE = "ct_hoist_rope";
	private static final String HAUL_ROPE = "ct_haul";

	/** How long the rope from the pulley down to their back is, when they hang with their underside this high. */
	private static double hoistRope(double under) {
		return PULLEY - (under - LYING_UNDER + LYING_BACK) - 0.04;
	}

	/**
	 * Whoever hangs in the sling falls: at each tick from {@code tick} they have fallen so far in all (a rise, where the
	 * numbers go down again), and the sling with them.
	 */
	private void falls(int tick, double[] fallen) {
		at(tick + BODY_LAG - 1, "execute as @e[tag=" + SLING + "] run data merge entity @s {teleport_duration:1}");
		double before = 0;
		for (int i = 0; i < fallen.length; i++) {
			double step = before - fallen[i];
			at(tick + i, nudge(CONDEMNED, step));
			at(tick + i + BODY_LAG, "execute as @e[tag=" + SLING + "] at @s run tp @s ~ ~" + num(step) + " ~");
			before = fallen[i];
		}
	}

	/**
	 * The stake. A hoist rises from the floor with the condemned hanging from it face down, in a sling, over a sharpened
	 * stake; the executioner hauls them higher with each toll, and lets go. They drop onto the stake, and it comes out
	 * through their back; or the rope catches a hand's breadth over the point, the stake is taken away, and they are let
	 * down.
	 */
	private void impalement(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.5;
		double hx = c.x() + HOIST_EAST;
		double rx = hx + HAUL[0];
		double rz = c.z() + HAUL[1];
		double ex = rx - 0.5;
		// They lie along the picture, their head to the east and their belly over the middle.
		double bodyX = c.x() - BELLY + LYING_FEET;
		double hangs = c.y() + HANGS - LYING_UNDER + below;
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(bodyX, hangs, c.z()), -90, seat, dies ? BODY_STAKE_DIES : BODY_STAKE_SURVIVES, EXEC, CONDEMNED)
			.replace("hide_description:1b,", "hide_description:1b,pose:\"swimming\","));
		// Their name is before the hoist's beam, like a plate on it.
		start.add(nameOver(seat, HOIST_EAST, 2.74, 0.35));
		start.add(model("hoist", hx, c.y() + below, c.z(), 20, EXEC, "ct_hoist"));
		start.add(model("spike", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_hoist", "ct_spike"));
		// The sling round their chest, under the pulley: over their back, under them, and up each side.
		double tall = LYING_BACK - LYING_UNDER + 0.09;
		for (double[] piece : new double[][] {{-0.03, LYING_BACK - 0.01, -0.27, 0.06, 0.055, 0.54}, {-0.03, LYING_UNDER - 0.045, -0.27, 0.06, 0.055, 0.54},
			{-0.03, LYING_UNDER - 0.045, 0.24, 0.06, tall, 0.055}, {-0.03, LYING_UNDER - 0.045, -0.295, 0.06, tall, 0.055}}) {
			start.add(rope(hx, hangs, c.z(), piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 20, EXEC, "ct_hoist", SLING));
		}
		// The rope from the sling up to the pulley; and its other end, which comes down from the block at the end of the
		// beam to the executioner's hands.
		start.add(model("rope", hx, c.y() + PULLEY + below, c.z(), hangingRope(hoistRope(HANGS)), 20, EXEC, "ct_hoist", HOIST_ROPE));
		start.add(model("rope", rx, c.y() + HAUL[2] + below, rz, hangingRope(HAUL_LONG), 20, EXEC, "ct_hoist", HAUL_ROPE));
		start.addAll(executioner(dies ? "Executioner.haul.dies" : "Executioner.haul.survives", null, ex, rz, -90));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_hoist", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		// With each toll the executioner hauls on the rope (the pack's doing), and they go up a little.
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		for (int i = 0; i < tolls.length; i++) {
			int toll = tolls[i];
			for (int step = 0; step < 8; step++) {
				at(toll + step, nudge(CONDEMNED, HEAVE / 8));
			}
			glide(toll + BODY_LAG, SLING, HEAVE, 8);
			at(toll + BODY_LAG, reshape(HOIST_ROPE, 8, hangingRope(hoistRope(HANGS + HEAVE * (i + 1)))),
				in() + "playsound minecraft:item.crossbow.loading_middle master @a " + centre(2.4) + " 2 0.6",
				in() + "playsound minecraft:block.ladder.step master @a " + centre(2.6) + " 1.5 0.5");
		}
		double high = HANGS + HEAVE * tolls.length;
		if (dies) {
			// The rope is let go. They drop, faster and faster, onto the stake; it comes out through their back; and they
			// slide down it a little, and are still.
			double rest = 0.8;
			double[] fallen = {0.12, 0.42, 0.79, 1.12, high - rest};
			falls(STAKE_DROP, fallen);
			at(STAKE_DROP + BODY_LAG, reshape(HOIST_ROPE, fallen.length, hangingRope(hoistRope(rest))), reshape(HAUL_ROPE, 4, hangingRope(HAUL_LONG - (high - rest))),
				in() + "playsound minecraft:item.crossbow.loading_end master @a " + centre(2.4) + " 2 0.6");
			String point = xyz(c.x(), c.y() + SPIKE_TOP - 0.05, c.z());
			at(STAKE_HIT, model("spike_red", c.x(), c.y(), c.z(), 20, EXEC, "ct_hoist"), "kill @e[tag=ct_spike]", hurt(CONDEMNED), blood(point, 55), gore(point, 18),
				in() + "playsound minecraft:item.trident.hit master @a " + point + " 2 0.6",
				in() + "playsound minecraft:entity.player.attack.crit master @a " + point + " 2 0.6",
				in() + "playsound minecraft:entity.player.hurt master @a " + point + " 2 0.7");
			at(STAKE_HIT + 8, in() + "playsound minecraft:entity.player.death master @a " + point + " 2 0.8");
			for (int t = STAKE_HIT + 4; t < LEAVE; t += 5) {
				at(t, in() + "particle minecraft:block{block_state:\"minecraft:redstone_block\"} " + xyz(c.x(), c.y() + 0.5, c.z()) + " 0.05 0.2 0.05 0 2 force",
					blood(xyz(c.x(), c.y() + 1.05, c.z()), 2));
			}
			pool(STAKE_HIT + 5, EXEC, "ct_pool", c.x(), c.y(), c.z(), 1.3, 32);
			// The hoist sinks back into the floor, and takes them with it.
			for (int i = 0; i < 20; i++) {
				at(LEAVE + i, nudge(CONDEMNED, below / 20));
			}
		} else {
			// The rope is let go, and catches: they drop, and stop with a jerk a hand's breadth over the point.
			survivorChest = 1.3;
			double caught = SPIKE_TOP + 0.14;
			falls(STAKE_DROP, new double[] {0.15, 0.45, high - caught + 0.06, high - caught});
			at(STAKE_DROP + BODY_LAG, reshape(HOIST_ROPE, 3, hangingRope(hoistRope(caught))), reshape(HAUL_ROPE, 3, hangingRope(HAUL_LONG - (high - caught))));
			at(STAKE_DROP + 3, in() + "playsound minecraft:block.chain.hit master @a " + centre(2.4) + " 2 0.6",
				in() + "playsound minecraft:item.shield.block master @a " + centre(2.4) + " 1.5 0.7");
			// The executioner hauls at it twice more (the pack's doing): they bob on the rope.
			for (int yank : new int[] {98, 104}) {
				falls(yank, new double[] {0.03, 0.05, 0.02, 0});
			}
			// The stake goes back into the floor...
			intoTheFloor(STAKE_DOWN - 7, "ct_spike", -(SPIKE_TOP + 0.3), 6);
			at(STAKE_DOWN - 7, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.7");
			// ...and they are let down onto the floor where it stood, the sling is taken off them, and they get up (which
			// takes a figure about eleven ticks), rising from lying on the floor to standing on it, and turn to the circle.
			int lower = STAKE_UP - STAKE_DOWN - 1;
			for (int i = 0; i < lower; i++) {
				at(STAKE_DOWN + i, nudge(CONDEMNED, -caught / lower));
			}
			glide(STAKE_DOWN + BODY_LAG, SLING, -caught, lower);
			at(STAKE_DOWN + BODY_LAG, reshape(HOIST_ROPE, lower, hangingRope(hoistRope(0))), reshape(HAUL_ROPE, lower, hangingRope(HAUL_LONG - high)));
			at(STAKE_UP, "kill @e[tag=" + SLING + "]", reshape(HOIST_ROPE, 6, hangingRope(0.3)),
				reshape(HAUL_ROPE, 6, hangingRope(HAUL_LONG - high + hoistRope(0) - 0.3)),
				in() + "playsound minecraft:item.lead.untied master @a " + centre(0.5) + " 1.5 1");
			at(STAKE_UP, stoodUp(CONDEMNED, xyz(bodyX, c.y() - LYING_UNDER, c.z()), -90));
			follow(CONDEMNED, STAKE_UP, STAKE_UP + 11, t -> LYING_UNDER * (1 - stillLying(t - STAKE_UP)));
			// (A figure turns the way it walks: a few short steps towards the circle bring it round to face it.)
			for (int i = 1; i <= 8; i++) {
				at(STAKE_UP + 11 + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(bodyX, c.y(), c.z() + 0.06 * i) + " " + num(yaw(0)) + " 0");
			}
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_hoist", below, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, rz);
	}

	// ---------------------------------------------------------------- the cauldron

	/**
	 * The cauldron's floor (they stand on it) and its water's surface over the ground; and the box the executioner stands
	 * on beside it: where it is from the middle, and how tall.
	 */
	private static final double POT_FLOOR = 0.5;
	private static final double POT_WATER = 19.2 / 16;
	/**
	 * Pushed under, they go down a block and a quarter (their head just under the water); and then this much further:
	 * to where their head, and the hand they hold up, are under the floor the cauldron stands on.
	 */
	private static final double BOILED_AWAY = POT_FLOOR + 1.875 + 0.2 - 1.25;
	private static final double[] STEP = {-1.55, 0.15};
	private static final double STEP_TALL = 10.0 / 16;

	/** A flame under the cauldron, so tall. */
	private static String flame(double tall) {
		return transform(-0.3, 0, -0.3, NO_ROTATION, 0.6, tall, 0.6);
	}

	/**
	 * The cauldron. It rises from the floor over a low fire with the condemned standing in it, up to their waist in
	 * water, and the executioner on a box beside it with a paddle. The fire grows with each toll: the water steams,
	 * simmers, and boils. They are pushed under with the paddle, and what bobs up again is a skull; or the fire goes
	 * out under them, and the water is only warm.
	 */
	private void boiling(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -2.6;
		double sx = c.x() + STEP[0];
		double sz = c.z() + STEP[1];
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y() + POT_FLOOR + below, c.z()), 0, seat, dies ? BODY_BOIL_DIES : BODY_BOIL_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 2.9));
		start.add(model("cauldron", c.x(), c.y() + below, c.z(), 18, EXEC, "ct_pot"));
		start.add(model("broth", c.x(), c.y() + below, c.z(), 18, EXEC, "ct_pot", "ct_broth"));
		start.add(model("step", sx, c.y() + below, sz, 18, EXEC, "ct_pot"));
		// A low fire under it: a flame at each side.
		for (double[] side : new double[][] {{0, -0.72}, {0, 0.72}, {-0.72, 0}, {0.72, 0}}) {
			start.add(prop(c.x() + side[0], c.y() + 0.05 + below, c.z() + side[1], "\"minecraft:fire\"", -0.3, 0, -0.3, 0.6, 0.3, 0.6, 18, LIT, EXEC, "ct_pot",
				"ct_fire"));
		}
		// The executioner stands on its box, a paddle in its hand, and comes up with it.
		start.add(armed(dies ? "Executioner.paddle.dies" : "Executioner.paddle.survives", "paddle", sx, c.y() + STEP_TALL + below, sz, -90));
		at(0, start);
		for (int i = 0; i < 18; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 18), nudge(EXECUTIONER, -below / 18));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_pot", -below, 18);
		at(2, in() + "playsound minecraft:block.anvil.place master @a " + centre(0) + " 1 0.5");
		String surface = centre(POT_WATER + 0.05);
		// With each toll the fire grows under them: the water steams, then simmers, then boils.
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		double[] flames = {0.5, 0.7, 0.9};
		for (int i = 0; i < tolls.length; i++) {
			at(tolls[i], reshape("ct_fire", 8, flame(flames[i])),
				in() + "playsound minecraft:item.firecharge.use master @a " + centre(0.3) + " 1.5 " + num(0.6 + 0.15 * i),
				in() + "particle minecraft:flame " + centre(0.25) + " 0.5 0.1 0.5 0.02 " + (10 + 8 * i) + " force");
		}
		for (int t = TOLL_1 + 2; t < (dies ? LEAVE : STRIKE); t += 3) {
			// (Once they have gone under it simmers down again, and steams only a little by the time something comes up: it
			// is to be seen.)
			int heat = t < TOLL_2 ? 1 : t < TOLL_3 ? 2 : t < STRIKE ? 3 : t < BOIL_GONE + 6 ? 4 : t < STRIKE + 34 ? 2 : 1;
			List<String> hot = new ArrayList<>();
			hot.add(in() + "particle minecraft:cloud " + centre(POT_WATER + 0.2) + " 0.35 0.08 0.35 0.01 " + heat + " force");
			if (heat >= 2) {
				hot.add(in() + "particle minecraft:bubble_pop " + surface + " 0.4 0.02 0.4 0.01 " + 3 * heat + " force");
			}
			if (heat >= 3 && t % 2 == 0) {
				hot.add(in() + "particle minecraft:splash " + surface + " 0.4 0.02 0.4 0 " + 2 * heat + " force");
				hot.add(in() + "playsound minecraft:block.bubble_column.upwards_inside master @a " + centre(1) + " 1.2 " + num(0.8 + (t % 3) * 0.15));
			}
			if (heat == 4 && t % 3 == 0) {
				hot.add(in() + "particle minecraft:campfire_cosy_smoke " + centre(POT_WATER + 0.4) + " 0.3 0.1 0.3 0.01 1 force");
			}
			at(t, hot);
		}
		// At the third toll they try to climb out (the pack's doing), and are rapped back in with the paddle.
		at(TOLL_3 + 12, hurt(CONDEMNED), in() + "playsound minecraft:block.wood.hit master @a " + centre(1.8) + " 2 0.8",
			in() + "particle minecraft:splash " + surface + " 0.4 0.05 0.4 0 30 force",
			in() + "playsound minecraft:entity.generic.splash master @a " + centre(1) + " 1.5 1");
		if (dies) {
			// A rolling boil: they thrash in it.
			for (int scald : new int[] {STRIKE, STRIKE + 6}) {
				at(scald, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_on_fire master @a " + centre(1.5) + " 2 " + (scald == STRIKE ? "0.9" : "0.8"));
			}
			at(STRIKE, in() + "particle minecraft:poof " + centre(POT_WATER + 0.3) + " 0.4 0.15 0.4 0.03 14 force",
				in() + "playsound minecraft:block.lava.extinguish master @a " + centre(1) + " 1.5 0.7");
			// The paddle comes down on their head (the pack's doing), and pushes them under...
			int under = BOIL_GONE - BOIL_UNDER;
			for (int i = 0; i < under; i++) {
				at(BOIL_UNDER + i, nudge(CONDEMNED, -1.25 / under));
			}
			at(BOIL_UNDER + 2, in() + "playsound minecraft:block.wood.hit master @a " + centre(2.2) + " 2 0.6");
			// ...and their hand, the last of them, goes down after: all the way down, out through the bottom of the pot and
			// under the floor (the water hides nothing, and when the pot goes nothing of them may be left standing in the
			// floor where it stood).
			for (int i = 0; i < 8; i++) {
				at(BOIL_GONE + 4 + i, nudge(CONDEMNED, -BOILED_AWAY / 8));
			}
			at(BOIL_GONE, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:bubble_pop " + surface + " 0.3 0.05 0.3 0.02 40 force");
			// What comes up again, bobbing, is a skull.
			int up = STRIKE + 36;
			at(up, skull(xyz(c.x() + 0.1, c.y() + POT_WATER - 0.4, c.z() + 0.15), transform(0, 0, 0, aboutZ(12), 1, 1, 1), 5, EXEC, "ct_pot", "ct_skull"));
			at(up + 2, "execute as @e[tag=ct_skull] at @s run tp @s ~ ~0.5 ~",
				in() + "playsound minecraft:entity.fishing_bobber.splash master @a " + centre(1.2) + " 2 0.8",
				in() + "particle minecraft:splash " + surface + " 0.2 0.05 0.2 0 20 force");
			for (int t = up + 8; t < LEAVE - 4; t += 6) {
				boolean dips = t / 6 % 2 == 0;
				at(t, reshape("ct_skull", 6, transform(0, dips ? -0.04 : 0.02, 0, aboutZ(dips ? -10 : 12), 1, 1, 1)));
			}
		} else {
			// The fire goes out under them, with a hiss and a cloud of smoke: the water is only warm.
			survivorChest = POT_FLOOR + 1.25;
			at(STRIKE, "kill @e[tag=ct_fire]", in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0.3) + " 2 0.7",
				in() + "playsound minecraft:block.lava.extinguish master @a " + centre(0.3) + " 1.5 1",
				in() + "particle minecraft:large_smoke " + centre(0.3) + " 0.6 0.15 0.6 0.02 30 force",
				in() + "particle minecraft:cloud " + centre(0.4) + " 0.6 0.1 0.6 0.02 20 force");
			for (int t = STRIKE + 4; t < RISE_FROM; t += 5) {
				at(t, in() + "particle minecraft:smoke " + centre(0.3) + " 0.6 0.1 0.6 0.01 4 force",
					in() + "particle minecraft:cloud " + centre(POT_WATER + 0.2) + " 0.35 0.08 0.35 0.01 1 force");
			}
			// When the cauldron goes, they are left standing where it was.
			for (int i = 0; i < 3; i++) {
				at(LEAVE + i, nudge(CONDEMNED, -POT_FLOOR / 3));
			}
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_pot", below, 18);
		at(LEAVE, in() + "playsound minecraft:block.anvil.break master @a " + centre(0) + " 1 0.5");
		// The executioner steps down as its box goes, and is gone.
		for (int i = 0; i < 4; i++) {
			at(LEAVE + i, nudge(EXECUTIONER, -STEP_TALL / 4));
		}
		at(END - 4, smoke(sx, sz));
		vanish(END - 4, EXECUTIONER);
	}

	// ---------------------------------------------------------------- the grave

	/** The floor of the grave's pit, and its turf, over the ground. */
	private static final double PIT_FLOOR = 1.0 / 16;
	private static final double TURF = 10.0 / 16;
	/**
	 * A body lying on its back is drawn about its own middle line, its feet where it "is": how high that is when they lie
	 * on the pit's floor, and how far south of the middle their feet are (their head is to the north).
	 */
	private static final double LIES_UP = PIT_FLOOR + 0.2;
	private static final double FEET_SOUTH = 15.0 / 16;
	/** Where each spadeful of earth lands, feet to head (south of the middle), and how far under the pit's floor it waits. */
	private static final double[] SPADEFULS = {13.5 / 16, 4.5 / 16, -4.5 / 16, -13.5 / 16};
	private static final double EARTH_UNDER = 10.5 / 16;
	/** Where the executioner stands with its spade, west of the grave, and how far west of the middle the heap it digs from is. */
	private static final double[] DIGGER = {-1.6, 0.1};
	private static final double HEAP_AT = -1.05;
	/** How far north of the middle the headstone stands. */
	private static final double STONE_AT = -1.25;

	/** The heap of earth beside the grave, with this much of it left. */
	private static String heap(double left) {
		return shape(0, PROP_MIDDLE * left, 0, Quat.NONE, 0.5 + 0.5 * left, left, 0.5 + 0.5 * left);
	}

	/**
	 * The grave. A plot of earth rises from the floor with the condemned lying in its pit, under a headstone, and the
	 * executioner beside it with a spade. A spadeful of earth with each toll: their legs, their waist, their chest;
	 * and a last one, over their face. A hand still reaches out of the earth, and slips under. Or, buried, they are
	 * spared: and come up out of the earth on their feet.
	 */
	private void burial(SeatView seat, boolean dies, Camera wide) {
		Settings.Circle c = circle();
		double below = -1.9;
		double ex = c.x() + DIGGER[0];
		double ez = c.z() + DIGGER[1];
		List<String> start = new ArrayList<>();
		// They lie on their back in the pit, their head to the north, under the stone. (As its yaw grows, a figure lying
		// on its back turns the other way round from one on its feet: so its yaw is turned back twice over.)
		start.add(standIn(xyz(c.x(), c.y() + LIES_UP + below, c.z() + FEET_SOUTH), (float) (-90 - 2 * turned), seat, dies ? BODY_GRAVE_DIES : BODY_GRAVE_SURVIVES,
			EXEC, CONDEMNED).replace("hide_description:1b,", "hide_description:1b,pose:\"sleeping\","));
		start.add(nameOver(seat, 0, 1.85, STONE_AT));
		start.add(model("grave", c.x(), c.y() + below, c.z(), 16, EXEC, "ct_grave"));
		start.add(model("headstone", c.x(), c.y() + TURF + below, c.z() + STONE_AT, 16, EXEC, "ct_grave"));
		start.add(in() + "summon minecraft:text_display " + xyz(c.x(), c.y() + TURF + 0.52 + below, c.z() + STONE_AT + 0.105) + " {Tags:[" + tags(EXEC, "ct_grave")
			+ "]," + turnedDisplay() + "teleport_duration:16,background:0,text:{text:\"R.I.P.\",color:\"#26262B\"},transformation:"
			+ transform(0, 0, 0, NO_ROTATION, 0.55, 0.55, 0.55) + "}");
		start.add(model("heap", c.x() + HEAP_AT, c.y() + below, ez, heap(1), 16, EXEC, "ct_grave", "ct_heap"));
		// The earth that will go in: four spadefuls, waiting under the pit.
		for (int i = 0; i < SPADEFULS.length; i++) {
			start.add(modelLit(SKY_LIGHT, "earth", c.x(), c.y() + PIT_FLOOR - EARTH_UNDER + below, c.z() + SPADEFULS[i], STANDING, 16, EXEC, "ct_grave", "ct_earth",
				"ct_earth" + i));
		}
		start.addAll(executioner(dies ? "Executioner.spade.dies" : "Executioner.spade.survives", "minecraft:iron_shovel", ex, ez, -90));
		at(0, start);
		for (int i = 0; i < 16; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 16));
		}
		outOfTheFloor(0, 2 + BODY_LAG, "ct_grave", -below, 16);
		at(2, in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0) + " 2 0.5");
		// For the first spadeful the camera lies in the grave with them, and looks up at who is burying them: until the
		// earth flies. (It is back above before they lift their head to look at what landed on them: into the camera.)
		cut(TOLL_1 - 12, cameraAt(c.x() + 0.05, c.y() + TURF + 0.03, c.z() - 0.5, ex + 0.3, c.y() + 1.55, ez - 0.2));
		cut(TOLL_1 + 4, wide);
		// A spadeful with each toll, and a last one after: their legs, their waist, their chest, their face.
		int[] spades = {TOLL_1, TOLL_2, TOLL_3, STRIKE};
		String heap = xyz(c.x() + HEAP_AT, c.y() + 0.3, ez);
		String dirt = in() + "particle minecraft:block{block_state:\"minecraft:coarse_dirt\"} ";
		for (int i = 0; i < spades.length; i++) {
			int t = spades[i];
			String lands = xyz(c.x(), c.y() + TURF + 0.2, c.z() + SPADEFULS[i]);
			at(t - 7, reshape("ct_heap", 5, heap(1 - 0.24 * (i + 1))), in() + "playsound minecraft:item.shovel.flatten master @a " + heap + " 1.5 0.7",
				dirt + heap + " 0.15 0.1 0.2 0.05 8 force");
			// The earth flies off the spade (the swing is the pack's doing), lands on them, and stays.
			at(t, dirt + xyz(c.x() - 0.45, c.y() + 1.35, c.z() + SPADEFULS[i] * 0.6) + " 0.2 0.15 0.2 0.05 16 force");
			at(t + 2, dirt + lands + " 0.25 0.1 0.15 0.05 30 force", in() + "playsound minecraft:block.rooted_dirt.place master @a " + lands + " 2 0.6",
				in() + "playsound minecraft:block.gravel.fall master @a " + lands + " 1.5 0.7");
			glide(t + 3, "ct_earth" + i, EARTH_UNDER, 5);
		}
		// Their hand still reaches out of the earth; it shakes, and slips under (they are drawn down into the ground).
		int sinks = GRAVE_HAND_TO - GRAVE_HAND_FROM;
		for (int i = 0; i < sinks; i++) {
			at(GRAVE_HAND_FROM + i - BODY_LAG, nudge(CONDEMNED, -0.6 / sinks));
		}
		at(STRIKE + 4, in() + "playsound minecraft:entity.player.hurt master @a " + centre(0.3) + " 1 0.5");
		if (dies) {
			at(GRAVE_HAND_TO, in() + "playsound minecraft:entity.player.death master @a " + centre(0.3) + " 1 0.5");
			// The earth is heaped up over them, and patted flat with the back of the spade (the pack's doing). And a
			// flower, for what that is worth.
			glide(STRIKE + 22, "ct_earth", 0.1, 6);
			for (int pat : new int[] {RISE_FROM + 2, RISE_FROM + 8, RISE_FROM + 14}) {
				at(pat, in() + "playsound minecraft:item.shovel.flatten master @a " + centre(0.7) + " 2 0.8",
					dirt + xyz(c.x() - 0.2, c.y() + TURF + 0.15, c.z() + 0.1) + " 0.2 0.03 0.3 0.02 6 force");
			}
			at(LEAVE - 10, prop(c.x() + 0.05, c.y() + TURF + 0.08, c.z() + 0.2, "\"minecraft:wither_rose\"", -0.25, 0, -0.25, 0.5, 0.5, 0.5, 16, SKY_LIGHT, EXEC,
				"ct_grave"), in() + "playsound minecraft:block.grass.place master @a " + centre(0.7) + " 1.5 1.2");
		} else {
			// Spared, as someone is who holds a totem of undying: it comes up out of the grave. Then the earth heaves, and
			// they come up out of it on their feet, the earth falling away from them into the pit.
			survivorChest = TURF + 0.1;
			sparedName = GRAVE_BURST + 6;
			at(GRAVE_BURST - 6, in() + "playsound minecraft:block.gravel.hit master @a " + centre(0.6) + " 2 0.6",
				dirt + centre(TURF + 0.1) + " 0.3 0.05 0.5 0.05 20 force");
			glide(GRAVE_BURST - 5, "ct_earth", 0.08, 3);
			double under = TURF - 1.95;
			at(GRAVE_BURST, stoodUp(CONDEMNED, xyz(c.x(), c.y() + under, c.z()), 0));
			at(GRAVE_BURST, dirt + centre(TURF + 0.2) + " 0.35 0.2 0.6 0.2 70 force",
				in() + "playsound minecraft:block.gravel.break master @a " + centre(0.6) + " 2 0.6",
				in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0.6) + " 2 0.8");
			int rise = GRAVE_OUT - GRAVE_BURST;
			for (int i = 0; i < rise; i++) {
				at(GRAVE_BURST + 1 + i, nudge(CONDEMNED, (PIT_FLOOR - under) / rise));
			}
			for (int i = 0; i < SPADEFULS.length; i++) {
				glide(GRAVE_BURST + 2 + 2 * i, "ct_earth" + (SPADEFULS.length - 1 - i), -(EARTH_UNDER + 0.2), 7);
			}
			for (int t = GRAVE_BURST + 2; t < GRAVE_OUT; t += 2) {
				at(t, dirt + centre(TURF + 0.3) + " 0.3 0.3 0.4 0.1 16 force");
			}
			at(GRAVE_BURST + 3, in() + "playsound minecraft:entity.player.breath master @a " + centre(1) + " 2 0.9");
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_grave", below, 16);
		at(LEAVE, in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, ez);
	}

	/**
	 * The executioner appears in a puff of smoke, facing {@code yaw}, holding an item. Its name is its {@code clip}:
	 * the animation pack plays what an executioner of that name does (raising the axe and striking, pulling the rope,
	 * lighting the pyre ...), in time with the show. No {@code item}: empty hands.
	 */
	private List<String> executioner(String clip, String item, double x, double z, float yaw) {
		Settings.Circle c = circle();
		return List.of(figure(xyz(x, c.y(), z), yaw, "executioner", clip, item == null ? null : "{id:\"" + item + "\",count:1}", EXEC, EXECUTIONER),
			smoke(x, z));
	}

	/** An executioner that holds one of the mod's own things (a musket, a paddle), standing at a height. */
	private String armed(String clip, String thing, double x, double y, double z, float yaw) {
		return figure(xyz(x, y, z), yaw, "executioner", clip, modelItem(thing), EXEC, EXECUTIONER);
	}

	/** The executioner is gone in a puff of smoke. */
	private void executionerLeaves(int tick, double x, double z) {
		at(tick, smoke(x, z));
		vanish(tick, EXECUTIONER);
	}

	/** The puff of smoke the executioner comes and goes in. */
	private String smoke(double x, double z) {
		return in() + "particle minecraft:large_smoke " + xyz(x, circle().y() + 1, z) + " 0.25 0.6 0.25 0.01 25 force";
	}

	private List<String> soulFire() {
		return List.of(in() + "particle minecraft:soul_fire_flame " + centre(1) + " 0.3 0.7 0.3 0.02 60 force",
			in() + "particle minecraft:large_smoke " + centre(1) + " 0.3 0.7 0.3 0.01 30 force",
			in() + "playsound minecraft:entity.wither.ambient master @a " + centre(0) + " 2 0.6");
	}

	private List<String> totem() {
		return List.of(in() + "particle minecraft:totem_of_undying " + centre(1) + " 0.3 0.7 0.3 0.2 60 force",
			in() + "playsound minecraft:item.totem.use master @a " + centre(0) + " 1.5 1");
	}

	// ================================================================ deaths in the night

	/** Where a seat is, and which way is "out" (away from the centre), to place things around it. */
	private record Spot(double x, double y, double z, double ox, double oz) {
		/** A point {@code out} blocks further out than the seat (negative: towards the centre), {@code side} to its right. */
		String at(double out, double side, double up) {
			return num(x + ox * out - oz * side) + " " + num(y + up) + " " + num(z + oz * out + ox * side);
		}

		double[] point(double out, double side, double up) {
			return new double[] {x + ox * out - oz * side, y + up, z + oz * out + ox * side};
		}

		/** The yaw that faces the centre from the seat. */
		float facingIn() {
			return CircleStage.yawToward(-ox, -oz);
		}
	}

	private Spot spot(SeatView seat) {
		Settings.Circle c = circle();
		int index = stage.seatIndex(seat.seatId());
		if (!c.placed() || !stage.built() || index < 0) {
			return null;
		}
		double[] p = stage.seatPlace(index, stage.seatCount());
		double dx = p[0] - c.x();
		double dz = p[2] - c.z();
		double length = Math.hypot(dx, dz);
		return new Spot(p[0], p[1], p[2], length < 1e-6 ? 0 : dx / length, length < 1e-6 ? 1 : dz / length);
	}

	private static String seatOf(SeatView seat) {
		return "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
	}

	/**
	 * Shows a death in the night at the player's seat, where their stand-in sits. Everything it summoned is gone
	 * {@link #NIGHT_END} ticks later, and the player is back in their seat.
	 */
	void nightDeath(SeatView seat, NightDeathStyle style, int delay) {
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = NIGHT + "_" + seat.seatId();
		String body = tag + "_body";
		// Everyone sees it from its camera, inside the circle in front of the seat. (On the clock tower everything happens
		// up behind the seat, between its deck and its clock: that camera stands further back, and looks up.)
		boolean tower = style == NightDeathStyle.CLOCK;
		Camera camera = nightCamera(s, style);
		stage.audience(delay, delay + NIGHT_END, seat.seatId(), watcher -> toCamera(watcher, camera));
		// Their seat keeps its look until they are seen to die.
		stage.holdLook(seat.seatId(), delay + switch (style) {
			case REAPER -> REAPER_KILL;
			case CROWS -> CROWS_KILL;
			case GHOST -> GHOST_SLUMP;
			case CLOCK -> CLOCK_STAB + 8;
		});
		List<String> start = new ArrayList<>(toCamera(seat, camera));
		// The voting clock and the words over the middle are out of the picture, and the name over the seat.
		start.addAll(clock(false));
		start.add(seatLabel(seat, false));
		if (!tower) {
			// They sit in their seat as the day breaks, and act out their last moments there (the pack's doing).
			start.add(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, switch (style) {
				case REAPER -> BODY_NIGHT_REAPER;
				case CROWS -> BODY_NIGHT_CROWS;
				default -> BODY_NIGHT_GHOST;
			}, NIGHT, tag, body));
			start.add("ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat));
		}
		at(delay, start);
		switch (style) {
			case REAPER -> reaper(s, seat, tag, body, delay);
			case CROWS -> crows(s, tag, body, delay);
			case GHOST -> ghost(s, seat, tag, body, delay);
			case CLOCK -> clockTower(s, seat, tag, body, delay);
		}
		vanish(delay + NIGHT_END - 4, body);
		at(delay + NIGHT_END, clearAway(tag));
		at(delay + NIGHT_END, clock(true));
		at(delay + NIGHT_END, seatLabel(seat, true));
		finish(delay + NIGHT_END + 1, seat);
	}

	/** Where a death in the night is seen from, by its seat: how far out from it (negative: towards the middle), to its side, and how high. */
	private static Camera nightCamera(Spot s, NightDeathStyle style) {
		return switch (style) {
			// The reaper: from in front of the seat, the reaper over the back of the chair.
			case REAPER -> new Camera(s.point(-2.45, -0.35, 1.7), s.point(0.35, 0, 1.8));
			// The crows: from low down, looking up at them circling (and closer in for the dive: see crows()).
			case CROWS -> new Camera(s.point(-2.7, 0, 1.0), s.point(0, 0, 2.7));
			// The ghost: from a little above and to one side, the floor before the seat in the picture (they slump onto it).
			case GHOST -> new Camera(s.point(-2.5, 0.6, 2.0), s.point(-0.8, 0, 0.7));
			// The clock tower: from low down in front of the seat, looking up at it as it rises (then up beside its deck,
			// and before its clock: see clockTower()).
			case CLOCK -> new Camera(s.point(-3.2, 0, 1.2), s.point(TOP_OUT - 0.3, 0, 3.0));
		};
	}

	/**
	 * How far behind the middle of the seat the reaper rises, and how high over the floor it hangs there: over the back
	 * of the chair (which stands as high as a head), where everyone in front of the seat sees it loom.
	 */
	static final double REAPER_BEHIND = 1.05;
	static final double REAPER_UP = 1.15;

	/**
	 * A hooded reaper rises out of the ground behind the seat until it hangs over the back of the chair, raises a
	 * scythe and swings it. The player dies in their seat, and their soul rises out of the body.
	 */
	private void reaper(Spot s, SeatView seat, String tag, String body, int t0) {
		String reaper = tag + "_reaper";
		at(t0,
			figure(s.at(REAPER_BEHIND, 0, -2), s.facingIn(), "reaper", CircleStage.REAPER_NAME, SCYTHE, NIGHT, tag, reaper),
			in() + "particle minecraft:large_smoke " + s.at(REAPER_BEHIND, 0, 0.3) + " 0.4 0.2 0.4 0.01 30 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(0, 0, 1) + " 1.5 0.5");
		// It rises out of the ground, and on up over the back of the chair.
		drift(t0 + 2, reaper, 2.0 + REAPER_UP, 20);
		for (int step = 1; step <= 10; step++) {
			at(t0 + step * 2, in() + "particle minecraft:soul " + s.at(REAPER_BEHIND, 0, 0.1 + step * 0.12) + " 0.3 0.15 0.3 0.01 2 force");
		}
		// They wake, turn, and see it: their heart pounds while it raises the scythe.
		for (int beat : new int[] {16, 26, 34, 41}) {
			at(t0 + beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(0, 0, 1) + " 2 " + num(1.0 + beat / 80.0));
		}
		// The scythe goes up, and comes down through the player (the pack's doing).
		at(t0 + REAPER_SWING, in() + "playsound minecraft:entity.player.attack.sweep master @a " + s.at(0, 0, 1) + " 2 0.5");
		at(t0 + REAPER_HIT, hurt(body),
			in() + "particle minecraft:sweep_attack " + s.at(0.3, 0, 1.2) + " 0.2 0.2 0.2 0 2 force",
			blood(s.at(0, 0, 1.1), 20),
			in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 0.7");
		// They die in their seat, and slump there (the pack's doing; not Minecraft's own death, which would tip them over
		// sideways through the arm of the chair and puff them into smoke a moment later)...
		at(t0 + REAPER_KILL, in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// ...and their soul leaves the body.
		String soul = tag + "_soul";
		at(t0 + REAPER_KILL + 3, soul(s.at(0, 0, 0.3), s.facingIn(), seat, NIGHT, tag, soul),
			in() + "particle minecraft:soul " + s.at(0, 0, 1) + " 0.25 0.5 0.25 0.03 30 force",
			in() + "particle minecraft:soul_fire_flame " + s.at(0, 0, 1) + " 0.2 0.4 0.2 0.02 20 force",
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 1) + " 2 0.8");
		drift(t0 + 58, soul, 3.1, 26);
		at(t0 + 85, in() + "particle minecraft:cloud " + s.at(0, 0, 4.2) + " 0.3 0.4 0.3 0.02 20 force");
		vanish(t0 + 85, soul);
		// The reaper sinks back into the ground.
		drift(t0 + 72, reaper, -2.2 - REAPER_UP, 18);
		vanish(t0 + 90, reaper);
		at(t0 + 72, in() + "particle minecraft:large_smoke " + s.at(REAPER_BEHIND, 0, 0.6) + " 0.4 0.4 0.4 0.01 20 force");
	}

	/** Three crows circle down above the seat, dive at the player and peck them to death, and fly off. */
	private void crows(Spot s, String tag, String body, int t0) {
		int crows = 3;
		String flock = tag + "_crows";
		List<String> start = new ArrayList<>();
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			double[] p = s.point(0, 0, 6);
			// A crow is a grey parrot that does nothing by itself (the pack paints it black): the show flies it.
			start.add(in() + "summon minecraft:parrot " + xyz(p[0] + Math.cos(a) * 1.5, p[1], p[2] + Math.sin(a) * 1.5) + " {Tags:["
				+ tags(NIGHT, tag, tag + "_crow" + i, flock) + "],CustomName:\"" + CircleStage.CROW_NAME + "\",Variant:4,NoAI:1b,NoGravity:1b,Silent:1b,"
				+ "Invulnerable:1b,PersistenceRequired:1b,DeathLootTable:\"minecraft:empty\",attributes:[{id:\"minecraft:scale\",base:1.4d}]}");
		}
		start.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, 5) + " 2 0.5");
		at(t0, start);
		// As they come down to dive, the camera is close in front of the seat.
		cut(t0 + CROWS_DIVE - 8, new Camera(s.point(-2.2, -0.45, 1.6), s.point(0, 0, 1.35)));
		// Circling down: from 6 blocks up to 2.5, a third of the way round apart, a small step every tick so they
		// glide. They beat their wings by themselves, as birds in the air do.
		int steps = 48;
		for (int step = 0; step < steps; step++) {
			List<String> list = new ArrayList<>();
			double up = 6 - 3.5 * step / (steps - 1.0);
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows + step * 0.15;
				double[] p = s.point(0, 0, up);
				// Flying round: facing along the circle.
				float yaw = CircleStage.yawToward(-Math.sin(a), Math.cos(a));
				list.add(fly(tag + "_crow" + i, new double[] {p[0] + Math.cos(a) * 1.5, p[1], p[2] + Math.sin(a) * 1.5}, yaw, 0));
			}
			if (step % 15 == 6) {
				list.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, up) + " 1.5 " + num(0.45 + 0.05 * (step % 3)));
			}
			at(t0 + 2 + step, list);
		}
		// The dive: each to its side of the player's head, beak towards it.
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			double[] p = s.point(Math.cos(a) * 0.4, Math.sin(a) * 0.4, 1.3);
			at(t0 + CROWS_DIVE, fly(tag + "_crow" + i, p, CircleStage.yawToward(s.x() - p[0], s.z() - p[2]), 40));
		}
		// They peck: once, twice, and the third time the player dies in their seat.
		for (int peck = 0; peck < 3; peck++) {
			at(t0 + CROWS_DIVE + 1 + peck * 3, hurt(body),
				in() + "particle minecraft:squid_ink " + s.at(0, 0, 1.3) + " 0.3 0.3 0.3 0.02 10 force",
				in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 " + num(0.8 - peck * 0.08),
				peck == 0 ? in() + "playsound minecraft:entity.phantom.bite master @a " + s.at(0, 0, 1) + " 1.5 0.7"
					: in() + "playsound minecraft:entity.parrot.hurt master @a " + s.at(0, 0, 1) + " 1.5 0.5",
				blood(s.at(0, 0, 1.2), 12));
		}
		// The player dies in their seat, and slumps there (the pack's doing: not Minecraft's own death, which would tip
		// them over through the arm of the chair and puff them into smoke).
		at(t0 + CROWS_KILL, in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// And away, up and out.
		for (int step = 1; step <= 20; step++) {
			List<String> list = new ArrayList<>();
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows;
				list.add(fly(tag + "_crow" + i, s.point(Math.cos(a) * 0.4 + step * 0.35, Math.sin(a) * (0.4 + step * 0.15), 1.3 + step * 0.4),
					s.facingIn() + 180, -30));
			}
			at(t0 + CROWS_KILL + 1 + step, list);
		}
		vanish(t0 + 83, flock);
	}

	/**
	 * Puts a crow somewhere, facing a way. Not with /tp: that tells a bird it has landed, and a parrot on the ground
	 * folds its wings. Set like this it stays in the air, and beats them.
	 */
	private static String fly(String crow, double[] p, float yaw, float pitch) {
		return "data merge entity @e[tag=" + crow + ",limit=1] {Pos:[" + num(p[0]) + "d," + num(p[1]) + "d," + num(p[2]) + "d],Rotation:["
			+ num(yaw) + "f," + num(pitch) + "f]}";
	}

	/**
	 * The rising ghost: the player slumps out of their seat, dead, and their ghost (their own body model again,
	 * see-through) rises from the seat in a column of light and fades away.
	 */
	private void ghost(Spot s, SeatView seat, String tag, String body, int t0) {
		String ghost = tag + "_ghost";
		double[] foot = s.point(0, 0, 0);
		at(t0, prop(foot[0], foot[1] + 0.3, foot[2], "\"minecraft:white_stained_glass\"", -0.4, 0, -0.4, 0.8, 6.5, 0.8, 0, LIT, NIGHT, tag),
			in() + "playsound minecraft:entity.vex.ambient master @a " + s.at(0, 0, 1) + " 1.5 0.6",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.02 20 force");
		// Their heart is giving out: it beats faster and faster, clutched at, and stops; they slump out of their seat.
		for (int beat : new int[] {3, 9, 14, 18, 21}) {
			at(t0 + beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(0, 0, 1) + " 2 " + num(0.9 + beat / 40.0));
		}
		at(t0 + GHOST_SLUMP, slump(s, body), in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.7");
		at(t0 + GHOST_SLUMP + 6, soul(s.at(0, 0, 0.2), s.facingIn(), seat, NIGHT, tag, ghost),
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 2) + " 2 1.2");
		drift(t0 + GHOST_SLUMP + 8, ghost, 4.6, 50);
		// Their ghost is looked up at as it rises, from low down in front of the seat.
		cut(t0 + GHOST_SLUMP + 18, new Camera(s.point(-2.6, 0, 1.0), s.point(0, 0, 3.0)));
		for (int t = 0; t <= 56; t += 4) {
			double up = 1 + 4.5 * Math.min(1, t / 56.0);
			at(t0 + GHOST_SLUMP + 4 + t, in() + "particle minecraft:end_rod " + s.at(0, 0, up) + " 0.2 0.4 0.2 0.01 4 force",
				in() + "particle minecraft:soul " + s.at(0, 0, up - 0.5) + " 0.25 0.3 0.25 0.01 2 force",
				in() + "particle minecraft:white_ash " + s.at(0, 0, up) + " 0.4 1 0.4 0 10 force");
		}
		at(t0 + GHOST_SLUMP + 60, in() + "particle minecraft:cloud " + s.at(0, 0, 5.8) + " 0.3 0.4 0.3 0.02 20 force",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 5) + " 1.5 1.4");
		vanish(t0 + GHOST_SLUMP + 60, ghost);
	}

	// ---------------------------------------------------------------- the clock tower

	/** How far behind the seat the clock tower's middle is, half its width, how high its deck is, and how deep it starts. */
	private static final double TOWER_OUT = 2.2;
	private static final double TOWER_HALF = 11.0 / 16;
	private static final double TOWER_DECK = 4.0;
	private static final double TOWER_DEPTH = 4.6;
	/** How far from the tower's middle its pinnacles stand (each way), and how high their tops are: a lantern stands on each of the two at the back. */
	private static final double PINNACLES = 11.5 / 16;
	private static final double PINNACLE_TOP = 72.5 / 16;
	/**
	 * The middle of the clock face over the floor, and the hands' lengths from the hub: the minute hand fits the face,
	 * and grows long as it swings out of it.
	 */
	private static final double HUB_UP = 2.75;
	private static final double MINUTE_HAND = 0.56;
	private static final double MINUTE_SPIKE = 1.05;
	private static final double HOUR_HAND = 0.38;
	/** Where the player stands on the deck, and where they end, on the minute hand: how far out from the seat, and how high their feet are. */
	private static final double TOP_OUT = TOWER_OUT - 0.55;
	private static final double SPIKED_OUT = TOWER_OUT - TOWER_HALF - 0.52;
	private static final double SPIKED_UP = HUB_UP - 1.2;

	/**
	 * The clock tower. A small clock tower of dark stone rises out of the ground behind the seat with the player standing
	 * on top, while the minute hand of its clock ticks towards twelve. A shadow appears behind them; they turn, and plead.
	 * As the clock strikes twelve it pushes them off, and as they fall past the clock its minute hand swings out of the
	 * face and runs them through. They hang there, their soul leaves them, and the tower sinks back into the ground.
	 */
	private void clockTower(Spot s, SeatView seat, String tag, String body, int t0) {
		String tower = tag + "_tower";
		String minute = tag + "_minute";
		String shadow = tag + "_shadow";
		float in = s.facingIn();
		double[] base = s.point(TOWER_OUT, 0, -TOWER_DEPTH);
		// The face is on the wall that looks at the circle; the hands turn on its hub, a little in front of it.
		double[] wall = s.point(TOWER_OUT - TOWER_HALF, 0, HUB_UP - TOWER_DEPTH);
		double[] hourHub = s.point(TOWER_OUT - TOWER_HALF - 0.08, 0, HUB_UP - TOWER_DEPTH);
		double[] minuteHub = s.point(TOWER_OUT - TOWER_HALF - 0.15, 0, HUB_UP - TOWER_DEPTH);
		List<String> start = new ArrayList<>();
		// Dark stone on a plinth, a cornice and a wooden deck on top, a pinnacle at each corner, and a soul lantern on each
		// of the two at the back. (x is to the right as seen from the middle of the circle, z towards it.)
		start.add(towerModel("tower_low", base, in, 0, STANDING, NIGHT, tag, tower));
		start.add(towerModel("tower_high", base, in, 3, STANDING, NIGHT, tag, tower));
		for (double x : new double[] {-PINNACLES - 0.3, PINNACLES - 0.3}) {
			start.add(towerBlock(base, in, "\"minecraft:soul_lantern\"", x, PINNACLE_TOP, -PINNACLES - 0.3, 0.6, 0.6, 0.6, LIT, NIGHT, tag, tower));
		}
		// The clock: a gold frame round a pale face with a mark at each hour, the hour hand at four, the minute hand at
		// nine, and a gold hub over them.
		start.add(towerModel("clock", wall, in, 0, shape(0, 0, 0, Quat.NONE, 1, 1, 1), NIGHT, tag, tower));
		start.add(handPiece(hourHub, in, "\"minecraft:iron_block\"", Quat.aboutZ(-120), HOUR, NIGHT, tag, tower));
		for (HandPiece piece : minute(MINUTE_HAND)) {
			start.add(handPiece(minuteHub, in, "\"minecraft:gold_block\"", Quat.aboutZ(-270), piece, NIGHT, tag, tower, minute + "_" + piece.name()));
		}
		start.add(towerBlock(minuteHub, in, "\"minecraft:gold_block\"", -0.075, -0.075, -0.05, 0.15, 0.15, 0.11, "", NIGHT, tag, tower));
		// The player stands on the deck, at its front edge, looking down.
		start.add(standIn(xyz(s.point(TOP_OUT, 0, TOWER_DECK - TOWER_DEPTH)), in, seat, BODY_NIGHT_CLOCK, NIGHT, tag, body));
		start.add(in() + "playsound minecraft:entity.warden.emerge master @a " + s.at(TOWER_OUT, 0, 1) + " 1.2 1.3");
		start.add(in() + "playsound minecraft:block.deepslate_bricks.place master @a " + s.at(TOWER_OUT, 0, 1) + " 2 0.5");
		at(t0, start);

		// It rises out of the ground, the player on top of it.
		for (int i = 0; i < 20; i++) {
			at(t0 + 2 + i, nudge(body, TOWER_DEPTH / 20));
		}
		outOfTheFloor(t0, t0 + 2 + BODY_LAG, tower, TOWER_DEPTH, 20);
		for (int t = 2; t <= 20; t += 6) {
			at(t0 + t, in() + "particle minecraft:block{block_state:\"minecraft:deepslate_bricks\"} " + s.at(TOWER_OUT, 0, 0.2) + " 0.7 0.1 0.7 0.1 30 force",
				in() + "playsound minecraft:block.stone.break master @a " + s.at(TOWER_OUT, 0, 0.5) + " 1.5 0.6");
		}
		at(t0 + CLOCK_TOP, in() + "playsound minecraft:block.deepslate.place master @a " + s.at(TOWER_OUT, 0, 1) + " 2 0.5",
			in() + "playsound minecraft:block.bell.use master @a " + s.at(TOWER_OUT, 0, 3) + " 2 0.5",
			in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT, 0, 0.3) + " 0.8 0.1 0.8 0.02 20 force");
		// The minute hand ticks towards twelve; their heart pounds.
		for (int i = 1; i <= 5; i++) {
			int t = CLOCK_PUSH - 6 * (5 - i);
			turnMinuteHand(t0 + t, minute, Quat.aboutZ(-(270 + 18 * i)), MINUTE_HAND, 2);
			if (i < 5) {
				at(t0 + t, in() + "playsound minecraft:block.lever.click master @a " + s.at(TOWER_OUT - 1, 0, HUB_UP) + " 1.5 0.6");
			}
		}
		for (int beat : new int[] {28, 38, 44, 48}) {
			at(t0 + beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 " + num(0.95 + beat / 160.0));
		}
		// Once it is up, the camera is up beside its deck: they stand there, and a shadow comes up behind them. As they
		// are pushed, it is before the clock, where they end.
		cut(t0 + CLOCK_TOP + 6, new Camera(s.point(-1.5, -1.3, TOWER_DECK + 1.1), s.point(TOP_OUT + 0.15, 0, TOWER_DECK + 0.95)));
		cut(t0 + CLOCK_PUSH - 1, new Camera(s.point(-2.1, 1.0, 2.3), s.point(SPIKED_OUT, 0, HUB_UP - 0.1)));
		// A shadow comes up behind them.
		double[] behind = s.point(TOWER_OUT + 0.38, 0, TOWER_DECK);
		at(t0 + CLOCK_SHADOW, figure(xyz(behind), in, "shadow", CircleStage.SHADOW_NAME, null, NIGHT, tag, shadow),
			in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.01 30 force",
			in() + "particle minecraft:squid_ink " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.02 16 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 1.5 0.5",
			in() + "playsound minecraft:ambient.cave master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 0.8");
		// The clock strikes twelve, and it pushes them off.
		at(t0 + CLOCK_PUSH, in() + "playsound minecraft:block.bell.use master @a " + s.at(TOWER_OUT, 0, 3) + " 3 0.45",
			in() + "playsound minecraft:entity.player.attack.knockback master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 0.8",
			in() + "playsound minecraft:entity.player.hurt master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 1.25");
		// They fall forward off the deck, past the clock...
		int fall = CLOCK_STAB - CLOCK_PUSH;
		for (int i = 1; i <= fall; i++) {
			double part = (double) i / fall;
			double out = TOP_OUT - (TOP_OUT - SPIKED_OUT) * Math.min(1, part * 1.8);
			double up = TOWER_DECK - (TOWER_DECK - SPIKED_UP) * part * part;
			at(t0 + CLOCK_PUSH + i, in() + "tp @e[tag=" + body + ",limit=1] " + xyz(s.point(out, 0, up)) + " " + num(in) + " 0");
		}
		// ...and its minute hand, at twelve, swings out of the face, growing long, and goes through them.
		for (int i = 1; i <= 3; i++) {
			turnMinuteHand(t0 + CLOCK_STAB + i - 1, minute, Quat.aboutX(30 * i), MINUTE_HAND + (MINUTE_SPIKE - MINUTE_HAND) * i / 3, 1);
		}
		String chest = s.at(SPIKED_OUT, 0, HUB_UP);
		at(t0 + CLOCK_STAB + 1, hurt(body), blood(chest, 55), gore(chest, 18),
			in() + "particle minecraft:crit " + chest + " 0.2 0.2 0.2 0.3 20 force",
			in() + "playsound minecraft:item.trident.hit master @a " + chest + " 2 0.6",
			in() + "playsound minecraft:entity.player.attack.crit master @a " + chest + " 2 0.6",
			in() + "playsound minecraft:entity.player.hurt master @a " + chest + " 2 0.7",
			in() + "playsound minecraft:block.anvil.place master @a " + chest + " 1 1.6");
		// They sag on it a little, and bleed.
		for (int i = 0; i < 3; i++) {
			at(t0 + CLOCK_STAB + 3 + i, nudge(body, -0.03));
		}
		for (int t = CLOCK_STAB + 4; t < CLOCK_SINK; t += 3) {
			at(t0 + t, in() + "particle minecraft:block{block_state:\"minecraft:redstone_block\"} " + s.at(SPIKED_OUT, 0, SPIKED_UP + 0.2) + " 0.08 0.05 0.08 0 2 force",
				blood(s.at(SPIKED_OUT, 0, HUB_UP - 0.1), 3));
		}
		double[] floor = s.point(SPIKED_OUT, 0, 0);
		pool(t0 + CLOCK_STAB + 8, floor[0], floor[1], floor[2], 0.9, 30, NIGHT, tag, tag + "_pool");
		at(t0 + CLOCK_STAB + 8, in() + "playsound minecraft:entity.player.death master @a " + chest + " 2 0.8",
			in() + "playsound minecraft:block.bell.resonate master @a " + s.at(TOWER_OUT, 0, 3) + " 1.5 0.6");
		// The shadow is gone as it came.
		at(t0 + CLOCK_STAB + 6, in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.01 30 force");
		vanish(t0 + CLOCK_STAB + 6, shadow);
		// Their soul leaves the body.
		String soul = tag + "_soul";
		at(t0 + CLOCK_STAB + 10, soul(s.at(SPIKED_OUT, 0, SPIKED_UP), in, seat, NIGHT, tag, soul),
			in() + "particle minecraft:soul " + chest + " 0.25 0.5 0.25 0.03 30 force",
			in() + "playsound minecraft:particle.soul_escape master @a " + chest + " 2 0.8");
		drift(t0 + CLOCK_STAB + 12, soul, 2.4, 16);
		at(t0 + CLOCK_STAB + 28, in() + "particle minecraft:cloud " + s.at(SPIKED_OUT, 0, SPIKED_UP + 3.6) + " 0.3 0.4 0.3 0.02 20 force");
		vanish(t0 + CLOCK_STAB + 28, soul);
		// The tower sinks back into the ground, and takes them with it.
		int sink = NIGHT_END - 4 - CLOCK_SINK;
		for (int i = 0; i < sink; i++) {
			at(t0 + CLOCK_SINK + i, nudge(body, -TOWER_DEPTH / sink));
		}
		intoTheFloor(t0 + CLOCK_SINK + BODY_LAG, tower, -TOWER_DEPTH, sink);
		for (int t = CLOCK_SINK; t < NIGHT_END - 4; t += 5) {
			at(t0 + t, in() + "particle minecraft:block{block_state:\"minecraft:deepslate_bricks\"} " + s.at(TOWER_OUT, 0, 0.2) + " 0.7 0.1 0.7 0.1 24 force",
				in() + "playsound minecraft:block.stone.break master @a " + s.at(TOWER_OUT, 0, 0.5) + " 1.5 0.5");
		}
	}

	/** A block of the clock tower: a display turned the way it faces, its block filling the box from (x, y, z), w wide, h tall and d deep. */
	private String towerBlock(double[] at, float yaw, String block, double x, double y, double z, double w, double h, double d, String extra, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(at) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw) + "f,0f],block_state:" + block
			+ ",transformation:" + transform(x, y, z, NO_ROTATION, w, h, d) + extra + "}";
	}

	/** A part of the clock tower of the mod's own making: a model turned the way the tower faces, {@code up} blocks over {@code at}. */
	private String towerModel(String name, double[] at, float yaw, double up, String shaped, String... tags) {
		return in() + "summon minecraft:item_display " + xyz(at[0], at[1] + up, at[2]) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw)
			+ "f,0f],item:" + modelItem(name) + ",transformation:" + shaped + "}";
	}

	/**
	 * A piece of a hand of the clock, in the hand's own frame (the hand points along y from its hub): a box from
	 * {@code corner}, {@code size} big, first turned by {@code own} about the point {@code centre}.
	 */
	private record HandPiece(String name, Quat own, double[] centre, double[] corner, double[] size) {
	}

	/** The hour hand: an iron rod. */
	private static final HandPiece HOUR = new HandPiece("hour", Quat.NONE, new double[3], new double[] {-0.03, -0.08, -0.03},
		new double[] {0.06, HOUR_HAND + 0.08, 0.06});
	/** The minute hand, {@code length} long: a gold rod with a diamond point, and a weight at its tail. */
	private static List<HandPiece> minute(double length) {
		return List.of(
			new HandPiece("rod", Quat.NONE, new double[3], new double[] {-0.035, -0.2, -0.035}, new double[] {0.07, length + 0.2 - 0.24, 0.07}),
			new HandPiece("point", Quat.aboutZ(45), new double[] {0, length - 0.15, 0}, new double[] {-0.105, -0.105, -0.03},
				new double[] {0.21, 0.21, 0.06}),
			new HandPiece("weight", Quat.NONE, new double[3], new double[] {-0.06, -0.26, -0.03}, new double[] {0.12, 0.08, 0.06}));
	}

	/** A piece of a hand turned by {@code turn} about the hub, as a display's transformation. */
	private static String handTransform(Quat turn, HandPiece piece) {
		double[] c = piece.own().rotate(piece.corner());
		double[] at = turn.rotate(new double[] {piece.centre()[0] + c[0], piece.centre()[1] + c[1], piece.centre()[2] + c[2]});
		return "{left_rotation:" + turn.times(piece.own()).snbt() + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(at[0]) + "f," + num(at[1]) + "f,"
			+ num(at[2]) + "f],scale:[" + num(piece.size()[0]) + "f," + num(piece.size()[1]) + "f," + num(piece.size()[2]) + "f]}";
	}

	/** A piece of a hand of the clock, on its hub, turned the way the tower faces and then by {@code turn}. */
	private String handPiece(double[] hub, float yaw, String block, Quat turn, HandPiece piece, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(hub) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw) + "f,0f],block_state:"
			+ block + ",transformation:" + handTransform(turn, piece) + "}";
	}

	/** Turns the minute hand to {@code turn} and makes it {@code length} long, over {@code ticks}. */
	private void turnMinuteHand(int tick, String minute, Quat turn, double length, int ticks) {
		List<String> out = new ArrayList<>();
		for (HandPiece piece : minute(length)) {
			out.add(reshape(minute + "_" + piece.name(), ticks, handTransform(turn, piece)));
		}
		at(tick, out);
	}

	/** A turn, as a quaternion (x, y, z, w), for the clock tower's hands. */
	record Quat(double x, double y, double z, double w) {
		static final Quat NONE = new Quat(0, 0, 0, 1);

		/** A turn about the display's own x axis (to its right, as seen from the middle of the circle), in degrees. */
		static Quat aboutX(double degrees) {
			double half = Math.toRadians(degrees) / 2;
			return new Quat(Math.sin(half), 0, 0, Math.cos(half));
		}

		/** A turn about any axis (x, y, z), in degrees. */
		static Quat about(double x, double y, double z, double degrees) {
			double half = Math.toRadians(degrees) / 2;
			double s = Math.sin(half) / Math.sqrt(x * x + y * y + z * z);
			return new Quat(x * s, y * s, z * s, Math.cos(half));
		}

		/** A turn about the display's own z axis (towards the middle of the circle), in degrees. */
		static Quat aboutZ(double degrees) {
			double half = Math.toRadians(degrees) / 2;
			return new Quat(0, 0, Math.sin(half), Math.cos(half));
		}

		/** This turn after {@code first}. */
		Quat times(Quat first) {
			return new Quat(w * first.x + x * first.w + y * first.z - z * first.y,
				w * first.y - x * first.z + y * first.w + z * first.x,
				w * first.z + x * first.y - y * first.x + z * first.w,
				w * first.w - x * first.x - y * first.y - z * first.z);
		}

		double[] rotate(double[] v) {
			// v' = q v q*, written out.
			double tx = 2 * (y * v[2] - z * v[1]);
			double ty = 2 * (z * v[0] - x * v[2]);
			double tz = 2 * (x * v[1] - y * v[0]);
			return new double[] {v[0] + w * tx + (y * tz - z * ty), v[1] + w * ty + (z * tx - x * tz), v[2] + w * tz + (x * ty - y * tx)};
		}

		String snbt() {
			return "[" + String.format(Locale.ROOT, "%.5ff,%.5ff,%.5ff,%.5ff", x, y, z, w) + "]";
		}
	}

	/**
	 * How far in front of its seat a body that slumps out of it lies (its middle). Minecraft lays a body down a block
	 * behind its feet; the mod draws it falling forward over them, so it pitches out of the front of the chair.
	 */
	static final double SLUMP_OUT = 1.6;

	/** The stand-in slumps out of its seat towards the centre and lies face down on the floor. */
	private String slump(Spot s, String body) {
		return only(body) + "ride @s dismount\n"
			+ in() + "tp @e[tag=" + body + ",limit=1] " + s.at(-SLUMP_OUT, 0, 0) + " " + num(s.facingIn()) + " 0\n"
			+ pose(body, "swimming");
	}

	// ================================================================ revivals

	/**
	 * A player comes back to life, at their seat: a column of light comes down, an angel descends beside the seat,
	 * the player's soul floats down the light into the seat, and in a burst of light they sit there again, alive.
	 * The angel blesses them and rises away. It starts {@code delay} ticks from now.
	 */
	void revive(SeatView seat, int delay) {
		Spot s = spot(seat);
		if (s == null || !stage.settings().executionAnimation()) {
			return;
		}
		startsAt = Math.max(0, delay);
		try {
			reviveShow(s, seat);
		} finally {
			startsAt = 0;
		}
	}

	private void reviveShow(Spot s, SeatView seat) {
		String tag = REVIVE + "_" + seat.seatId();
		String angel = tag + "_angel";
		String soul = tag + "_soul";
		String body = tag + "_body";
		String light = tag + "_light";
		double[] foot = s.point(0, 0, 0);
		double[] beside = s.point(0.5, 1.3, 6.5);
		float in = s.facingIn();
		// Everyone sees it from inside the circle, a little above and to one side of the seat, the angel on the other.
		Camera camera = new Camera(s.point(-3.9, -1.6, 2.4 + EYE), s.point(0.2, 0.5, 1.4));
		stage.audience(startsAt, startsAt + REVIVE_END, seat.seatId(), watcher -> toCamera(watcher, camera));
		// Their seat stays a dead player's until they sit in it again, alive.
		stage.holdLook(seat.seatId(), startsAt + REVIVE_BACK);
		List<String> start = new ArrayList<>(toCamera(seat, camera));
		// The voting clock and the words over the middle are out of the picture, and the name over the seat.
		start.addAll(clock(false));
		start.add(seatLabel(seat, false));
		start.add(prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 12, 0.9, 10, LIT, REVIVE, tag, light));
		start.add(in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 1.2");
		// The angel: a figure in white with golden hair (its halo and wings are the pack's), turned a little towards the seat.
		double turn = Math.toRadians(30);
		float towards = CircleStage.yawToward(-s.ox() * Math.cos(turn) + s.oz() * Math.sin(turn), -s.oz() * Math.cos(turn) - s.ox() * Math.sin(turn));
		start.add(figure(xyz(beside[0], beside[1], beside[2]), towards, "angel", CircleStage.ANGEL_NAME, null, REVIVE, tag, angel));
		at(0, start);
		glide(2, light, -12, 10);
		// The angel comes down beside the seat, beating its wings (the wings are the pack's doing).
		drift(3, angel, -6.0, 30);
		for (int t = 4; t < 64; t += 4) {
			at(t, in() + "particle minecraft:end_rod " + s.at(0, 0, 0.5 + (t % 12) * 0.4) + " 0.25 1.5 0.25 0.01 4 force");
		}
		// Their soul floats down the light into the seat.
		at(18, standIn(s.at(0, 0, 5.3), in, seat, CircleStage.SOUL_RETURN_NAME, REVIVE, tag, soul),
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 3) + " 2 0.8");
		drift(20, soul, -5.0, 38);
		// A burst of light, and they sit there again, alive.
		vanish(REVIVE_BACK - 1, soul);
		at(REVIVE_BACK, standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), in, seat, BODY_REVIVED, REVIVE, tag, body),
			"ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat),
			in() + "particle minecraft:totem_of_undying " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.45 90 force",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.2 0.5 0.2 0.12 40 force",
			in() + "playsound minecraft:item.totem.use master @a " + s.at(0, 0, 1) + " 1.5 1.1");
		// They gasp, alive.
		at(REVIVE_BACK + 1, in() + "playsound minecraft:entity.player.breath master @a " + s.at(0, 0, 1) + " 2 1.1");
		at(64, in() + "particle minecraft:heart " + s.at(0, 0, 1.6) + " 0.4 0.3 0.4 0 6 force");
		// The angel raises its arms over them (the pack's doing), and rises away.
		at(70, in() + "playsound minecraft:block.beacon.power_select master @a " + s.at(0, 0, 1) + " 2 1.4",
			in() + "particle minecraft:happy_villager " + s.at(0, 0, 1) + " 0.5 0.6 0.5 0 14 force");
		drift(78, angel, 6.0, 20);
		at(98, in() + "particle minecraft:cloud " + xyz(beside[0], beside[1], beside[2]) + " 0.4 0.4 0.4 0.02 25 force");
		vanish(98, angel);
		glide(92, light, 12, 10);
		vanish(REVIVE_END - 4, body);
		at(REVIVE_END, clearAway(tag));
		at(REVIVE_END, clock(true));
		at(REVIVE_END, seatLabel(seat, true));
		finish(REVIVE_END + 1, seat);
	}

	// ================================================================ the stand-in and its player

	/**
	 * The player's stand-in: a mannequin with their skin. Players can't hurt or push it, so nobody ends the show
	 * early with their fists; only the show strikes it (see {@link #hurt}). Nothing drops when it dies. With a
	 * {@code clip}, that is its name (never shown), and the animation pack makes it act that part.
	 */
	private String standIn(String pos, float yaw, SeatView seat, String clip, String... tags) {
		boolean known = knownName(seat.name());
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(tags) + "]," + (known ? "profile:{name:\"" + seat.name() + "\"}," : "")
			+ (clip != null ? "CustomName:\"" + clip + "\"," : "")
			+ "hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:[" + num(yaw(yaw)) + "f,0f]}";
	}

	/**
	 * The condemned's name, floating over the middle of the circle while they are executed. (The stand-in's own name
	 * is its clip's, and isn't shown.)
	 */
	private String nameOver(SeatView seat, double height) {
		return nameOver(seat, 0, height, 0);
	}

	/** The condemned's name, {@code east} and {@code south} of the middle as the scene is written, and {@code height} over the floor. */
	private String nameOver(SeatView seat, double east, double height, double south) {
		nameEast = east;
		nameHeight = height;
		nameSouth = south;
		String name = seat.name() == null ? "" : seat.name().replace("\\", "\\\\").replace("\"", "\\\"");
		return in() + "summon minecraft:text_display " + nameAt(0) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\","
			+ "teleport_duration:1,shadow:1b,background:0,text:{text:\"" + name + "\",color:\"white\"}}";
	}

	/**
	 * A figure of the shows: a mannequin, which Minecraft draws with the player model, in one of the mod's own skins
	 * (the executioner, the reaper, the angel). Its name is its clip: the animation pack makes it act that part.
	 * Players can't hurt or push it. {@code item}: what it holds in its right hand, or null.
	 */
	private String figure(String pos, float yaw, String skin, String clip, String item, String... tags) {
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(tags) + "],profile:{texture:\"clocktower:entity/figure/" + skin
			+ "\",model:\"wide\"},CustomName:\"" + clip + "\",hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:["
			+ num(yaw(yaw)) + "f,0f]" + (item == null ? "" : ",equipment:{mainhand:" + item + "}") + "}";
	}

	/**
	 * The player's soul leaving their body: their own body model again, afloat (the pack's doing). The mod draws a
	 * figure of this name see-through on each player's computer. (A soul coming back, in a revival, has a name of its
	 * own: {@link CircleStage#SOUL_RETURN_NAME}.)
	 */
	private String soul(String pos, float yaw, SeatView seat, String... tags) {
		return standIn(pos, yaw, seat, CircleStage.SOUL_NAME, tags);
	}

	/** The player's head on its own, as an item display (for a head that has left its body). */
	private String head(String pos, SeatView seat, String transformation, String... tags) {
		return in() + "summon minecraft:item_display " + pos + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "item_display:\"fixed\",item:" + headItem(seat.name())
			+ ",transformation:" + transformation + "}";
	}

	private static String headItem(String name) {
		return "{id:\"minecraft:player_head\",count:1" + (knownName(name) ? ",components:{\"minecraft:profile\":{name:\"" + name + "\"}}" : "") + "}";
	}

	/** A name Minecraft can look a skin up for; anything else gets the default skin. */
	private static boolean knownName(String name) {
		return name != null && PLAYER_NAME.matcher(name).matches();
	}

	/** What the charred bones are called. The animation pack has no part for them: they only stand there. */
	static final String BONES_NAME = "ct.bones";

	/**
	 * Charred bones, burning or not: a body model in the mod's "bones" skin. (Not a skeleton: monsters can't be
	 * summoned on Peaceful.)
	 */
	private String bones(String pos, float yaw, boolean burning) {
		return bones(pos, yaw, burning, 1);
	}

	/** Charred bones of a size (1 is a body's own). */
	private String bones(String pos, float yaw, boolean burning, double size) {
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(EXEC, "ct_bones") + "],profile:{texture:\"clocktower:entity/figure/bones\","
			+ "model:\"wide\"},CustomName:\"" + BONES_NAME + "\",hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,"
			+ (burning ? "HasVisualFire:1b," : "") + (size == 1 ? "" : "attributes:[{id:\"minecraft:scale\",base:" + num(size) + "d}],")
			+ "Rotation:[" + num(yaw(yaw)) + "f,0f]}";
	}

	/** Charred bones with a tag of their own (not the condemned's: an executioner's). */
	private String bonesOf(String tag, String pos, float yaw, double size) {
		return bones(pos, yaw, false, size).replace("\"ct_bones\"", "\"" + tag + "\"");
	}

	/** A skull, as an item display (what the cauldron leaves). */
	private String skull(String pos, String transformation, int teleportTicks, String... tags) {
		return in() + "summon minecraft:item_display " + pos + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "item_display:\"fixed\",teleport_duration:"
			+ teleportTicks + ",item:{id:\"minecraft:skeleton_skull\",count:1},transformation:" + transformation + "}";
	}

	/** A body's size when it hides inside another (Minecraft's least is 1/16): a figure an eighth of a block tall. */
	static final double TINY = 0.07;

	/** Sets the size of the figure with this tag (1 is its own). */
	private String size(String tag, double size) {
		return "attribute @e[tag=" + tag + ",limit=1] minecraft:scale base set " + num(size);
	}

	/**
	 * The charred bones crumble where they stand, into a heap of ash: gone in a puff of dust. They get no death
	 * scene of their own (a dying figure turns red and topples over, which doesn't suit bones).
	 */
	private void crumble(int tick) {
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

	/**
	 * A show's camera: where the eyes of everyone who watches it are put, and what they look at. Each show is staged for
	 * its camera, close by and in front of it at about eye level, and everybody sees it from there: nobody watches the
	 * back of it from across the circle, or over the back of their own chair. (They are spectators: free to fly off and
	 * look from anywhere else. The mod doesn't draw the other spectators who share the camera with them.)
	 */
	record Camera(double[] eye, double[] lookAt) {
	}

	/** A spectator's eyes are this far above their feet. */
	static final double EYE = 1.62;
	/**
	 * "tp ... facing" turns someone to look at a point from wherever the command is anchored, and that is their feet
	 * unless the command says otherwise: they would look over the point, 1.62 blocks too high. From their eyes, they
	 * look at it.
	 */
	static final String LOOK_FROM_EYES = "anchored eyes ";
	/** Whoever the mod has made a spectator for a show carries one of these tags (the game mode they get back). */
	private static final String FOR_A_SHOW = "unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] ";

	/**
	 * Puts a player at a show's camera: in spectator mode (their game mode is remembered with a tag, so
	 * {@link #fromSpectator} can give it back), their eyes where the camera is, looking at what it looks at. Someone who
	 * is a spectator of their own accord, and not for a show, is left where they are. Nothing for an offline player.
	 */
	List<String> toCamera(SeatView seat, Camera camera) {
		if (seat.player() == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>(toSpectator(seat));
		out.add(look(seat, camera));
		return out;
	}

	/** Makes a player a spectator for a show, remembering their game mode. */
	private static List<String> toSpectator(SeatView seat) {
		String player = "execute as " + seat.player() + " ";
		List<String> out = new ArrayList<>();
		out.add(player + "unless entity @s[gamemode=spectator] run ride @s dismount");
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode);
		}
		out.add(player + "unless entity @s[gamemode=spectator] run gamemode spectator @s");
		return out;
	}

	/** Moves someone to a camera, if the mod made them a spectator for a show. */
	private String look(SeatView seat, Camera camera) {
		double[] eye = camera.eye();
		double[] at = camera.lookAt();
		return "execute as " + seat.player() + " " + FOR_A_SHOW + "in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s "
			+ num(eye[0]) + " " + num(eye[1] - EYE) + " " + num(eye[2]) + " facing " + num(at[0]) + " " + num(at[1]) + " " + num(at[2]);
	}

	/** A cut: at {@code tick}, everyone watching the show is moved to another camera. */
	private void cut(int tick, Camera camera) {
		for (SeatView seat : stage.playersSeated()) {
			at(tick, look(seat, camera));
		}
	}

	/**
	 * Someone watching the end of the game is at their own seat: this far in front of the middle of it (their stand-in
	 * sits just behind them), their eyes this high. Their own token is over the seat: over and behind them, never
	 * before their eyes, where it would hide the circle from them.
	 */
	static final double OWN_SEAT_BEFORE = 0.35;
	static final double OWN_SEAT_EYE = 1.7;
	/**
	 * Once they have been revealed, their own figure stands before their seat ({@link #REVEAL_OUT}), and they stand this
	 * far before it: far enough that it isn't in the corner of their eye when they turn to a neighbour, and that it
	 * doesn't bow into their face.
	 */
	static final double OWN_FIGURE_BEFORE = 1.05;

	/**
	 * For the end of the game, which is all round the circle: everyone watches from their own seat, looking at
	 * {@code lookAt}. (The show turns them to what happens: see {@link #turnTo}.)
	 */
	List<String> toOwnSeat(SeatView seat, String lookAt) {
		Spot s = spot(seat);
		if (s == null || seat.player() == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>(toSpectator(seat));
		out.add(atOwnSeat(seat, s, lookAt));
		return out;
	}

	/** What puts a watcher of the end of the game at their own place (before their seat, or before their figure), looking at {@code lookAt}. */
	private String atOwnSeat(SeatView seat, Spot s, String lookAt) {
		double before = revealed.containsKey(seat.seatId()) ? REVEAL_OUT + OWN_FIGURE_BEFORE : OWN_SEAT_BEFORE;
		return "execute as " + seat.player() + " " + FOR_A_SHOW + "in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s "
			+ s.at(-before, 0, OWN_SEAT_EYE - EYE) + " facing " + lookAt;
	}

	/**
	 * At {@code tick}, turns everyone who watches the end of the game to look at a point, from wherever they are (they
	 * are free to fly round: they aren't moved). Not the player of one seat ({@code -1}: everyone).
	 */
	private void turnTo(int tick, String point, int notSeat) {
		for (SeatView seat : stage.playersSeated()) {
			if (seat.seatId() != notSeat) {
				at(tick, "execute as " + seat.player() + " " + FOR_A_SHOW + "at @s " + LOOK_FROM_EYES + "run tp @s ~ ~ ~ facing " + point);
			}
		}
	}

	/**
	 * The stand-in that sits in a seat while its player watches a show: their own body model, on their cushion, watching
	 * uneasily (the pack's doing).
	 */
	List<String> standInFor(SeatView seat) {
		Spot s = spot(seat);
		if (s == null) {
			return List.of();
		}
		String tag = CircleStage.standInTag(seat.seatId());
		return List.of(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, BODY_WATCH, STAND_IN, tag),
			"ride @e[tag=" + tag + ",limit=1] mount " + seatOf(seat));
	}

	// ================================================================ the end of the game

	/** Every stand-in of an audience carries this tag. */
	static final String STAND_IN = "ct_standin";
	/** What the end of the game puts in the world: a token over each seat, the winner over the centre, and what each reveal adds. */
	static final String ENDING = "ct_ending";
	/** How high over the floor the winner's banner floats. */
	static final double BANNER_HEIGHT = 5.6;
	/** The figures of the revealed glow in their side's colour: a glow takes the colour of its team. */
	private static final String GOOD_TEAM = "ct_good";
	private static final String EVIL_TEAM = "ct_evil";

	/**
	 * A reveal, in ticks. The light lands on the seat {@link #REVEAL_LAND} after it begins; the figure that gets up
	 * then acts its character out on three beats, is back at rest, and shows its side: the animation pack's clips keep
	 * these times, counted from when the figure appears.
	 */
	static final int REVEAL_LAND = 10;
	static final int EMOTE_FROM = 6;
	static final int BEAT_1 = 14;
	static final int BEAT_2 = 26;
	static final int BEAT_3 = 38;
	static final int EMOTE_TO = 50;
	static final int ALIGN_FROM = 56;
	static final int ALIGN_PEAK = 66;
	static final int ALIGN_TO = 86;
	/** The light has gone back up. The figure, its token and the names stay until the game is closed. */
	static final int REVEAL_TICKS = REVEAL_LAND + ALIGN_TO + 14;
	/**
	 * How a clip knows its figure's side: an evil figure is given {@link #EVIL_HEALTH}, and the pack's clips play the
	 * evil flourish for a figure with less health than {@link #EVIL_BELOW_HEALTH}. Nothing shows a figure's health.
	 */
	static final int GOOD_HEALTH = 20;
	static final int EVIL_HEALTH = 10;
	static final int EVIL_BELOW_HEALTH = 13;
	/**
	 * And what else its health says, once it is so: its side won or lost ({@link #HEALTH_WON} or {@link #HEALTH_LOST}
	 * less), and it is taking its bow ({@link #HEALTH_BOW} less still). The pack's clips react to the result no sooner
	 * than {@link #REACT_FROM} after the figure appeared, for {@link #REACT_TICKS} before they settle; a bow takes
	 * {@link #BOW_TICKS}.
	 */
	static final int HEALTH_WON = 1;
	static final int HEALTH_LOST = 2;
	static final int HEALTH_BOW = 3;
	static final int REACT_FROM = ALIGN_TO + 4;
	static final int REACT_TICKS = 60;
	static final int BOW_TICKS = 38;
	/** What the name of every reveal clip starts with; the character's id follows (or its type's, after an underscore). */
	static final String REVEAL_CLIP = "ct.body.reveal.";

	/**
	 * A token floats over each seat, above its player's name: face down, its middle at {@link #TOKEN_HEIGHT}, until
	 * the player is revealed; then face up a little higher, over the character's name and the player's. Its size is
	 * its scale: a token's face is half a block across at 1. Turned over, it swells to {@link #TOKEN_POP} before it
	 * settles.
	 */
	static final double TOKEN_HEIGHT = 3.8;
	static final double TOKEN_SHOWN_HEIGHT = 4.35;
	static final double TOKEN_SIZE = 1.6;
	static final double TOKEN_POP = 4.0;
	static final double TOKEN_SHOWN = 2.0;
	/**
	 * The names under a token, from this high and this large: the player's (their stand-in shows no name), and over
	 * it, once it is shown, their character's. Not bold: small bold letters run together from across the circle.
	 */
	static final double NAMES_HEIGHT = 3.08;
	static final double NAMES_SIZE = 0.9;
	/** A character's name longer than this is written on two lines, so that neighbours' names stay apart. */
	static final int ROLE_NAME_LINE = 12;
	/**
	 * The grimoire itself: a great book in the middle of the circle, its spine {@link #BOOK_HEIGHT} over the floor and
	 * running north and south. Each half is {@link #BOOK_WIDE} from the spine to its edge and {@link #BOOK_LONG} along
	 * it: pages on a cover.
	 */
	static final String BOOK = "ct_book";
	static final double BOOK_HEIGHT = 0.95;
	static final double BOOK_WIDE = 1.1;
	static final double BOOK_LONG = 1.5;
	private static final double PAGES_THICK = 0.14;
	private static final double COVER_THICK = 0.06;
	/** How much of the cover shows round the pages. */
	private static final double PAGE_MARGIN = 0.1;
	private static final String BOOK_PAGES = "\"minecraft:smooth_sandstone\"";
	private static final String BOOK_PAGES_EVIL = "\"minecraft:smooth_red_sandstone\"";
	private static final String BOOK_COVER = "\"minecraft:purple_terracotta\"";
	private static final String BOOK_GOLD = "\"minecraft:gold_block\"";
	/**
	 * The book comes up out of the floor as the words on everyone's screen go ({@link #OVER_WORDS}), shut; it has risen
	 * {@link #BOOK_RISE} later, and falls open at {@link #BOOK_OPENS}, which takes {@link #BOOK_OPEN_TICKS}.
	 */
	static final int BOOK_FROM = 48;
	/** Who won, as the app's banner says it: the side, and under it these words. */
	static final String HAS_WON = "HAS WON!";

	static String sideWord(boolean good) {
		return good ? "GOOD" : "EVIL";
	}

	/** The colour of a side's name on the banner: the app's blue for good, its orange-red for evil. */
	static String sideColour(boolean good) {
		return good ? "#3C96FF" : "#F04A0A";
	}

	/** How large the banner's two lines are written: the side, and "HAS WON!" under it. */
	static final double BANNER_SIDE = 3.6;
	static final double BANNER_WON = 1.3;

	/** How long "The game has ended" stays on everyone's screen, and who won: less than other words, for what they would hide. */
	static final int OVER_WORDS = 34;
	static final int RESULT_WORDS = 44;
	static final int BOOK_RISE = 22;
	static final int BOOK_OPENS = BOOK_FROM + BOOK_RISE + 8;
	static final int BOOK_OPEN_TICKS = 14;
	/** The tokens fly out of the open book from this tick on, one every {@link #TOKEN_EVERY}; each is {@link #TOKEN_FLIGHT} on its way. */
	static final int TOKENS_FROM = BOOK_OPENS + BOOK_OPEN_TICKS + 8;
	static final int TOKEN_EVERY = 4;
	static final int TOKEN_FLIGHT = 10;
	/** Every display of a seat's token (its two layers, and the names under it) carries this. */
	static final String SEAT_TOKEN = "ct_seat_token";
	/**
	 * Once the result is known, a revealed winner's token is this much higher and larger, and a loser's this much lower
	 * and smaller, and dull.
	 */
	static final double TOKEN_WON_UP = 0.3;
	static final double TOKEN_LOST_DOWN = 0.15;
	static final double TOKEN_WON = 1.15;
	static final double TOKEN_LOST = 0.85;
	private static final String TOKEN_DULL = "#77778a";
	/**
	 * The result: {@link #ROCKETS} rockets, one every {@link #ROCKET_EVERY}, each {@link #ROCKET_RISE} going up; the
	 * revealed react {@link #RESULT_REACTS} after the winner's name appears; and it is all over by {@link #RESULT_TICKS}.
	 */
	static final int ROCKETS = 10;
	static final int ROCKET_EVERY = 11;
	static final int ROCKET_RISE = 7;
	static final int RESULT_REACTS = 24;
	static final int RESULT_TICKS = 8 + ROCKETS * ROCKET_EVERY + 16;
	/** The plate under a revealed figure is this wide. */
	static final double PLATE = 1.05;
	/**
	 * The curtain call begins this long after the last thing shown is over. The figures bow {@link #CURTAIN_BOW} into
	 * it, as this many rockets go up at once, and the book begins to shut at {@link #CURTAIN_SHUT}. When the last
	 * thing shown is a reveal and everyone knows who won, the book is shut {@link #CURTAIN_OVER} after that reveal began.
	 */
	static final int CURTAIN_PAUSE = 14;
	static final int CURTAIN_ROCKETS = 8;
	static final int CURTAIN_BOW = 12;
	static final int CURTAIN_SHUT = CURTAIN_BOW + BOW_TICKS + 6;
	static final int CURTAIN_OVER = REVEAL_LAND + REACT_FROM + REACT_TICKS + CURTAIN_PAUSE + CURTAIN_SHUT + BOOK_OPEN_TICKS;
	/** The shut book stands for this long, and then sinks back into the floor (as fast as it rose). */
	static final int BOOK_SINKS_AFTER = 14;
	/** A token's back is its face, darkened; its mark and its icon are drawn this far in front of the face (never in it). */
	private static final String TOKEN_BACK = "#4a4060";
	private static final double TOKEN_FRONT = 0.03;
	/** Edge on, a token is this wide (not nothing: a display can't be squeezed to nothing and come back). */
	private static final double TOKEN_EDGE = 0.03;
	/**
	 * How high over the middle of the circle the audience of the reveal looks from their seats: over the book, with the
	 * figures across the circle and the tokens over them in the picture.
	 */
	static final double AUDIENCE_LOOKS_AT = 2.0;
	/** How high over the middle they look while the result is shown: up at the winner's name, and the rockets. */
	static final double RESULT_LOOKS_AT = 4.6;
	/** How high over a seat (and half way to its figure) everyone looks while its player is revealed: figure, names and token. */
	static final double REVEAL_LOOKS_AT = 2.5;
	/** A revealed player's figure stands this far in front of its seat, towards the middle. */
	static final double REVEAL_OUT = 0.95;

	/** The clip that acts a character out: its own, or its type's for a character the pack doesn't know. */
	static String revealClip(String roleId, String type) {
		return REVEAL_CLIP + (RevealEmotes.has(roleId) ? roleId : "_" + (RevealEmotes.types().contains(type) ? type : "townsfolk"));
	}

	/**
	 * A long name on two lines, broken at the space nearest its middle (as a command writes a line break); a short
	 * one, or one word, as it is.
	 */
	static String twoLines(String name) {
		if (name.length() <= ROLE_NAME_LINE) {
			return name;
		}
		int best = -1;
		for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
			if (best < 0 || Math.abs(i - name.length() / 2.0) < Math.abs(best - name.length() / 2.0)) {
				best = i;
			}
		}
		return best < 0 ? name : name.substring(0, best) + "\\n" + name.substring(best + 1);
	}

	/** A name as a command writes it between double quotes. */
	private static String quoted(String name) {
		return name == null ? "" : name.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	/**
	 * The names under a token: the player's, and over it their character's once it is shown ({@code character} as a
	 * command writes it, in {@code colour}; null before it is shown).
	 */
	private static String namesText(SeatView seat, String character, String colour) {
		String player = "{text:\"" + quoted(seat.name()) + "\",color:\"white\"}";
		return character == null ? player
			: "{text:\"\",extra:[{text:\"" + character + "\",color:\"" + colour + "\"},{text:\"\\n\"}," + player + "]}";
	}

	private static String tokenTag(SeatView seat) {
		return ENDING + "_s" + seat.seatId();
	}

	/**
	 * The shape of one of a token's two layers, the token as wide and as tall as this: the picture's drawing dead centre
	 * on the seat's spot (each picture is moved by what {@link Tokens} measured, which grows and shrinks with the
	 * token), the face flat on it and anything on the face just in front.
	 */
	private static String tokenShape(double wide, double tall, Tokens.Letter picture, boolean onFace) {
		return "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(picture.x() * wide) + "f," + exact(picture.y() * tall)
			+ "f," + num(onFace ? TOKEN_FRONT : 0) + "f],scale:[" + num(wide) + "f," + num(tall) + "f,1f]}";
	}

	/** A small distance to a tenth of a millimetre: a token's pictures are centred finer than a prop is placed. */
	private static String exact(double value) {
		String text = String.format(Locale.ROOT, "%.4f", Math.abs(value) < 5e-5 ? 0 : value).replaceAll("0+$", "");
		return text.endsWith(".") ? text + "0" : text;
	}

	/**
	 * One of a token's two layers: a letter of the mod's token font, floating at {@code where} and facing whoever looks.
	 * {@code moves} is how many ticks a move of it takes.
	 */
	private String tokenLayer(String where, Tokens.Letter picture, String colour, boolean onFace, int moves, String... tags) {
		return in() + "summon minecraft:text_display " + where + " {Tags:[" + tags(tags) + "],billboard:\"center\",background:0,"
			+ "brightness:{sky:15,block:15},teleport_duration:" + moves + ",transformation:" + tokenShape(TOKEN_EDGE, TOKEN_EDGE, picture, onFace)
			+ ",text:" + tokenText(picture, colour) + "}";
	}

	private static String tokenText(Tokens.Letter picture, String colour) {
		return "{text:\"" + picture.text() + "\",font:\"" + Tokens.FONT + "\"" + (colour == null ? "" : ",color:\"" + colour + "\"") + "}";
	}

	/** Changes the shape of both of a token's layers, over {@code ticks}; {@code onIt} is the picture on its face now. */
	private List<String> tokenTo(String tag, int ticks, double wide, double tall, Tokens.Letter onIt) {
		return List.of(reshape(tag + "_face", ticks, tokenShape(wide, tall, Tokens.face(), false)),
			reshape(tag + "_icon", ticks, tokenShape(wide, tall, onIt, true)));
	}

	// ---------------------------------------------------------------- the grimoire itself

	/**
	 * One piece of one half of the book: a box hinged on the spine, which runs north and south through the middle of
	 * the circle. {@code x0} is how far from the spine it begins and {@code d0} how far under the open page's surface,
	 * {@code sx} and {@code sy} how far it goes on from there; {@code z0} and {@code sz} are along the spine.
	 */
	private record Leaf(String name, boolean east, String block, double x0, double d0, double sx, double sy, double z0, double sz) {
		String tag() {
			return BOOK + "_" + name;
		}

		/**
		 * Its shape when its half stands {@code up} degrees from lying open (90: the book is shut, upright on its spine).
		 * The west half is the east one turned half way round the spine, so every piece's own corner stays by the hinge
		 * and swings true.
		 */
		String shape(double up) {
			double degrees = east ? up : 180 - up;
			double turn = Math.toRadians(degrees);
			double y0 = east ? -(d0 + sy) : d0;
			return "{left_rotation:" + aboutZ(degrees) + ",right_rotation:[0f,0f,0f,1f],translation:["
				+ exact(x0 * Math.cos(turn) - y0 * Math.sin(turn)) + "f," + exact(x0 * Math.sin(turn) + y0 * Math.cos(turn)) + "f," + exact(z0)
				+ "f],scale:[" + exact(sx) + "f," + exact(sy) + "f," + exact(sz) + "f]}";
		}
	}

	/** The book's halves: on each side its pages, its cover under them, and a gold corner at each outer corner of the cover. */
	private static List<Leaf> leaves() {
		List<Leaf> out = new ArrayList<>();
		for (boolean east : new boolean[] {true, false}) {
			String side = east ? "e" : "w";
			out.add(new Leaf(side + "_pages", east, BOOK_PAGES, 0, 0, BOOK_WIDE - PAGE_MARGIN, PAGES_THICK, -BOOK_LONG / 2 + PAGE_MARGIN, BOOK_LONG - 2 * PAGE_MARGIN));
			out.add(new Leaf(side + "_cover", east, BOOK_COVER, 0, PAGES_THICK, BOOK_WIDE, COVER_THICK, -BOOK_LONG / 2, BOOK_LONG));
			out.add(new Leaf(side + "_north", east, BOOK_GOLD, BOOK_WIDE - 0.2, PAGES_THICK - 0.01, 0.215, COVER_THICK + 0.025, -BOOK_LONG / 2 - 0.015, 0.215));
			out.add(new Leaf(side + "_south", east, BOOK_GOLD, BOOK_WIDE - 0.2, PAGES_THICK - 0.01, 0.215, COVER_THICK + 0.025, BOOK_LONG / 2 - 0.2, 0.215));
		}
		return out;
	}

	/** A piece of the book, where the book is: every piece is placed on the spine and shaped from there. */
	private String bookPiece(String at, String block, String shape, String... tags) {
		return in() + "summon minecraft:block_display " + at + " {Tags:[" + tags(tags) + "],teleport_duration:" + BOOK_RISE + ",block_state:" + block
			+ ",transformation:" + shape + LIT + "}";
	}

	/**
	 * The book's halves swing between two angles, starting at {@code tick}: in three steps, because a display's shape
	 * changes in straight lines, and a corner far from the hinge would cut across its arc.
	 */
	private void swing(int tick, double from, double to, int ticks) {
		int steps = 3;
		for (int i = 0; i < steps; i++) {
			double up = from + (to - from) * (i + 1) / steps;
			int start = tick + ticks * i / steps;
			int length = tick + ticks * (i + 1) / steps - start;
			for (Leaf leaf : leaves()) {
				at(start, reshape(leaf.tag(), length, leaf.shape(up)));
			}
		}
	}

	/** Where the book's light comes from: just over the middle of its open pages. */
	private double[] overTheBook(double up) {
		Settings.Circle c = circle();
		return new double[] {c.x(), c.y() + BOOK_HEIGHT + up, c.z()};
	}

	/** What is on the book only while it lies open carries this: what is written in it, its gutter, its ribbon. */
	private static final String BOOK_OPEN = BOOK + "_open";
	/** Lying flat, face up, its top to the north: read from the south. */
	private static final String FLAT = "[-0.70711f,0f,0f,0.70711f]";

	/**
	 * Words on an open page, in the letters of the enchanting table: {@code x} east of the spine and {@code z} south of
	 * the book's middle is the middle of their {@code lines} lines.
	 */
	private String runes(double x, double z, double size, String words, int lines) {
		Settings.Circle c = circle();
		double tall = lines * 0.25 * size;
		return in() + "summon minecraft:text_display " + xyz(c.x() + x, c.y() + BOOK_HEIGHT + 0.006, c.z() + z + tall / 2)
			+ " {Tags:[" + tags(ENDING, BOOK, BOOK_OPEN) + "],background:0,brightness:{sky:15,block:15},line_width:120,transformation:"
			+ "{left_rotation:" + FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + num(size) + "f," + num(size) + "f,"
			+ num(size) + "f]},text:{text:\"" + words + "\",font:\"minecraft:alt\",color:\"#4a3320\"}}";
	}

	/** The mod's mark drawn on an open page, as on the back of a token: its middle {@code x} east and {@code z} south. */
	private String emblem(double x, double z, double size) {
		Settings.Circle c = circle();
		Tokens.Letter mark = Tokens.mark();
		// Where a token's picture is moved to sit on its token's middle, turned flat with it.
		return in() + "summon minecraft:text_display " + xyz(c.x() + x, c.y() + BOOK_HEIGHT + 0.006, c.z() + z)
			+ " {Tags:[" + tags(ENDING, BOOK, BOOK_OPEN) + "],background:0,brightness:{sky:15,block:15},transformation:"
			+ "{left_rotation:" + FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(mark.x() * size) + "f,0f," + exact(-mark.y() * size)
			+ "f],scale:[" + num(size) + "f," + num(size) + "f,1f]},text:" + tokenText(mark, "#6b4a26") + "}";
	}

	/** A box on the open book, from this corner (east, up and south of the middle of the spine) and this large. */
	private String onTheBook(String block, double x0, double y0, double z0, double sx, double sy, double sz) {
		return bookPiece(centre(BOOK_HEIGHT), block, "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(x0) + "f,"
			+ exact(y0) + "f," + exact(z0) + "f],scale:[" + exact(sx) + "f," + exact(sy) + "f," + exact(sz) + "f]}", ENDING, BOOK, BOOK_OPEN);
	}

	/** The book lies open: the dark of its gutter, a red ribbon to keep the place, and what is written on its two pages. */
	private List<String> written() {
		double page = (BOOK_WIDE - PAGE_MARGIN) / 2;
		double pages = BOOK_LONG - 2 * PAGE_MARGIN;
		return List.of(
			onTheBook("\"minecraft:dark_oak_planks\"", -0.02, -0.01, -pages / 2, 0.04, 0.013, pages),
			onTheBook("\"minecraft:red_wool\"", 0.07, -0.004, -0.2, 0.07, 0.008, BOOK_LONG / 2 + 0.2 + 0.02),
			onTheBook("\"minecraft:red_wool\"", 0.07, -(PAGES_THICK + COVER_THICK + 0.22), BOOK_LONG / 2 + 0.012, 0.07, PAGES_THICK + COVER_THICK + 0.224, 0.008),
			runes(-page, 0, 0.55, "blood\\non the\\nclock\\ntower", 4),
			emblem(page + 0.06, -0.16, 1.9),
			runes(page + 0.06, 0.42, 0.5, "grimoire", 1));
	}

	/** Sparks along a line, a step a tick: something flying from one place to another. */
	private void streak(int tick, double[] from, double[] to, int ticks, String particle, int each) {
		for (int i = 0; i <= ticks; i++) {
			double part = (double) i / ticks;
			at(tick + i, in() + "particle minecraft:" + particle + " " + xyz(from[0] + (to[0] - from[0]) * part, from[1] + (to[1] - from[1]) * part,
				from[2] + (to[2] - from[2]) * part) + " 0.04 0.04 0.04 0.01 " + each + " force");
		}
	}

	/** Sparks in a ring, flat, round a point. */
	private List<String> ring(double[] middle, double radius, int points, String particle, String speed, int each) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < points; i++) {
			double angle = 2 * Math.PI * i / points;
			out.add(in() + "particle minecraft:" + particle + " " + xyz(middle[0] + Math.cos(angle) * radius, middle[1], middle[2] + Math.sin(angle) * radius)
				+ " 0.03 0.03 0.03 " + speed + " " + each + " force");
		}
		return out;
	}

	/** The book turns a page, from its east half over to its west one: a leaf of paper, there while it turns. */
	private void turnPage(int tick) {
		String tag = BOOK + "_leaf" + (leafNumber++);
		Leaf page = new Leaf("leaf", true, BOOK_PAGES, 0.02, -0.012, BOOK_WIDE - 0.1, 0.012, -BOOK_LONG / 2 + 0.08, BOOK_LONG - 0.16);
		at(tick, bookPiece(centre(BOOK_HEIGHT), BOOK_PAGES, page.shape(4), ENDING, BOOK, tag),
			in() + "playsound minecraft:item.book.page_turn master @a " + centre(BOOK_HEIGHT) + " 2 0.9");
		at(tick + 1, reshape(tag, 3, page.shape(60)));
		at(tick + 4, reshape(tag, 3, page.shape(120)));
		at(tick + 7, reshape(tag, 3, page.shape(176)));
		at(tick + 11, "kill @e[tag=" + tag + "]");
	}

	// ---------------------------------------------------------------- what the ending remembers

	/** A player whose character has been shown: their seat, their side, and when their figure is on its feet (in the stage's ticks). */
	private record Revealed(SeatView seat, boolean good, long landsAt, Tokens.Letter sided) {
	}

	/** Who has been shown, by seat; how many seats have a token; and who won, once the Storyteller has shown it. */
	private final Map<Integer, Revealed> revealed = new LinkedHashMap<>();
	private int tokens;
	private Boolean goodWon;
	/** The last of what is being shown is over by then: the curtain call waits for it. */
	private long busyUntil;
	private boolean curtainCalled;
	private int leafNumber;

	/** The game is closed: nothing of its ending is remembered. */
	void endingOver() {
		revealed.clear();
		tokens = 0;
		goodWon = null;
		busyUntil = 0;
		curtainCalled = false;
	}

	/** What a figure's health says of it: its side, whether that side won (null: not known yet), and whether it bows. */
	static int health(boolean good, Boolean won, boolean bows) {
		return (good ? GOOD_HEALTH : EVIL_HEALTH) - (won == null ? 0 : won ? HEALTH_WON : HEALTH_LOST) - (bows ? HEALTH_BOW : 0);
	}

	private static String setHealth(String figure, int health) {
		return "execute as @e[tag=" + figure + "] run data merge entity @s {Health:" + health + "f}";
	}

	/**
	 * The result has reached a revealed player's token: a winner's rises and swells, with its side's sparks; a loser's
	 * sinks, shrinks and goes dull.
	 */
	private void tokenKnows(int tick, Revealed who) {
		Spot s = spot(who.seat());
		if (s == null) {
			return;
		}
		String tag = tokenTag(who.seat());
		boolean won = who.good() == goodWon;
		at(tick, "execute as @e[tag=" + tag + "_token] at @s run tp @s ~ ~" + num(won ? TOKEN_WON_UP : -TOKEN_LOST_DOWN) + " ~");
		double size = TOKEN_SHOWN * (won ? TOKEN_WON : TOKEN_LOST);
		at(tick, tokenTo(tag, 6, size, size, who.sided()));
		String top = s.at(0, 0, TOKEN_SHOWN_HEIGHT + (won ? TOKEN_WON_UP : -TOKEN_LOST_DOWN));
		if (won) {
			at(tick, in() + "particle minecraft:" + (who.good() ? "scrape" : "wax_on") + " " + top + " 0.35 0.35 0.35 6 18 force",
				in() + "playsound minecraft:block.amethyst_block.chime master @a " + top + " 1.6 " + (who.good() ? "1.4" : "0.7"));
		} else {
			at(tick, "execute as @e[tag=" + tag + "_face] run data merge entity @s {text:" + tokenText(Tokens.face(), TOKEN_DULL) + "}",
				"execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + tokenText(who.sided(), TOKEN_DULL) + "}",
				in() + "particle minecraft:smoke " + top + " 0.25 0.25 0.25 0.01 10 force");
		}
	}

	// ---------------------------------------------------------------- the game is over

	/**
	 * The game is over, and the grimoire is about to be opened. Everyone becomes a spectator, with a stand-in in each
	 * seat, until the game is closed; the clock goes; and the grimoire itself comes up out of the floor in the middle
	 * of the circle: a great book, shut, standing on its spine. It falls open, its pages alight, and out of it fly the
	 * tokens, one after another, each to its place over a seat, face down, above its player's name; then a glint runs
	 * round them twice. Who won isn't shown yet ({@link #gameOver}), and nobody's character is ({@link #reveal}): both
	 * are the Storyteller's to show.
	 */
	void revealBegins(List<SeatView> seats) {
		Settings.Circle c = circle();
		if (!c.placed() || !stage.built()) {
			return;
		}
		endingOver();
		// They watch from their own seats, looking over the book: at the figures across the circle, and the tokens over them.
		String lookAt = centre(AUDIENCE_LOOKS_AT);
		stage.audience(0, -1, -1, watcher -> toOwnSeat(watcher, lookAt));
		List<String> start = new ArrayList<>(clock(false));
		start.add("team add " + GOOD_TEAM);
		start.add("team modify " + GOOD_TEAM + " color blue");
		start.add("team add " + EVIL_TEAM);
		start.add("team modify " + EVIL_TEAM + " color red");
		start.add(in() + "playsound minecraft:block.bell.resonate master @a " + centre(0) + " 3 0.6");
		at(0, start);

		// The book comes up, shut; dust where it breaks the floor, and a hum as it rises.
		double under = BOOK_HEIGHT + BOOK_WIDE + 0.4;
		List<String> book = new ArrayList<>();
		String below = centre(BOOK_HEIGHT - under);
		for (Leaf leaf : leaves()) {
			book.add(bookPiece(below, leaf.block(), leaf.shape(90), ENDING, BOOK, BOOK + "_rises", leaf.tag()));
		}
		double spine = PAGES_THICK + COVER_THICK + 0.012;
		book.add(bookPiece(below, BOOK_COVER, "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(-spine) + "f,-0.075f,"
			+ exact(-BOOK_LONG / 2) + "f],scale:[" + exact(2 * spine) + "f,0.07f," + exact(BOOK_LONG) + "f]}", ENDING, BOOK, BOOK + "_rises", BOOK + "_spine"));
		book.add(in() + "playsound minecraft:block.beacon.activate master @a " + centre(0) + " 3 0.6");
		at(BOOK_FROM - 2, book);
		at(BOOK_FROM, "execute as @e[tag=" + BOOK + "_rises] at @s run tp @s ~ ~" + num(under) + " ~",
			in() + "particle minecraft:poof " + centre(0.1) + " 0.5 0.05 0.5 0.03 30 force",
			in() + "particle minecraft:block{block_state:\"minecraft:stone\"} " + centre(0.1) + " 0.5 0.05 0.5 0.1 40 force");
		streak(BOOK_FROM + 2, overTheBook(-BOOK_HEIGHT), overTheBook(BOOK_WIDE), BOOK_RISE - 2, "enchant", 6);

		// It falls open. Light and letters pour out of it, and go on rising from its pages.
		at(BOOK_OPENS, in() + "playsound minecraft:block.ender_chest.open master @a " + centre(BOOK_HEIGHT) + " 3 0.8",
			in() + "playsound minecraft:block.enchantment_table.use master @a " + centre(BOOK_HEIGHT) + " 3 0.8");
		swing(BOOK_OPENS, 90, 0, BOOK_OPEN_TICKS);
		at(BOOK_OPENS + BOOK_OPEN_TICKS - 4, in() + "particle minecraft:end_rod " + xyz(overTheBook(0.3)) + " 0.5 0.1 0.6 0.12 60 force",
			in() + "particle minecraft:enchant " + xyz(overTheBook(1.2)) + " 0.6 0.5 0.7 1.2 120 force");
		at(BOOK_OPENS + BOOK_OPEN_TICKS + 1, written());
		streak(BOOK_OPENS + BOOK_OPEN_TICKS, overTheBook(0.1), overTheBook(3.2), 10, "end_rod", 3);

		// The tokens fly out of it, up and over to their seats, each a note higher than the one before.
		List<SeatView> placed = seats.stream().filter(seat -> spot(seat) != null).toList();
		int count = placed.size();
		tokens = count;
		double[] from = overTheBook(0.35);
		for (int i = 0; i < count; i++) {
			SeatView seat = placed.get(i);
			Spot s = spot(seat);
			String tag = tokenTag(seat);
			int leave = TOKENS_FROM + i * TOKEN_EVERY;
			int arrive = leave + TOKEN_FLIGHT;
			double pitch = 0.6 + 0.9 * i / Math.max(1, count - 1);
			double[] to = s.point(0, 0, TOKEN_HEIGHT);
			double[] top = {from[0] + (to[0] - from[0]) * 0.4, to[1] + 1.1, from[2] + (to[2] - from[2]) * 0.4};
			String here = xyz(from);
			at(leave, tokenLayer(here, Tokens.face(), TOKEN_BACK, false, TOKEN_FLIGHT / 2, ENDING, SEAT_TOKEN, tag, tag + "_token", tag + "_face"),
				tokenLayer(here, Tokens.mark(), null, true, TOKEN_FLIGHT / 2, ENDING, SEAT_TOKEN, tag, tag + "_token", tag + "_icon"),
				in() + "playsound minecraft:item.book.page_turn master @a " + here + " 1.5 " + num(0.8 + 0.6 * i / Math.max(1, count - 1)),
				in() + "particle minecraft:enchant " + xyz(overTheBook(0.9)) + " 0.3 0.3 0.3 0.8 12 force");
			at(leave + 1, "execute as @e[tag=" + tag + "_token] run tp @s " + xyz(top));
			at(leave + 1, tokenTo(tag, TOKEN_FLIGHT - 1, TOKEN_SIZE, TOKEN_SIZE, Tokens.mark()));
			at(leave + 1 + TOKEN_FLIGHT / 2, "execute as @e[tag=" + tag + "_token] run tp @s " + xyz(to));
			streak(leave + 1, from, top, TOKEN_FLIGHT / 2, "end_rod", 1);
			streak(leave + 1 + TOKEN_FLIGHT / 2, top, to, TOKEN_FLIGHT / 2, "end_rod", 1);
			// It is there: a chime, and under it whose it is (the stand-in in the seat shows no name).
			at(arrive + 1, "execute as @e[tag=" + tag + "_token] run data merge entity @s {teleport_duration:6}",
				in() + "playsound minecraft:block.note_block.chime master @a " + s.at(0, 0, TOKEN_HEIGHT) + " 1.5 " + num(pitch),
				in() + "particle minecraft:wax_off " + s.at(0, 0, TOKEN_HEIGHT) + " 0.25 0.25 0.25 4 8 force",
				in() + "summon minecraft:text_display " + s.at(0, 0, NAMES_HEIGHT) + " {Tags:[" + tags(ENDING, SEAT_TOKEN, tag, tag + "_name") + "],"
					+ "billboard:\"center\",shadow:1b,background:0,brightness:{sky:15,block:15},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2)
					+ ",text:" + namesText(seat, null, null) + "}");
			at(arrive + 2, reshape(tag + "_name", 5, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE, NAMES_SIZE, NAMES_SIZE)));
			// The glint: twice round the circle, each token swelling as it passes.
			for (int lap = 0; lap < 2; lap++) {
				int glint = tokensSettled(count) + 4 + lap * (count * 2 + 14) + i * 2;
				at(glint, tokenTo(tag, 2, TOKEN_SIZE * 1.3, TOKEN_SIZE * 1.3, Tokens.mark()));
				at(glint, in() + "particle minecraft:end_rod " + s.at(0, 0, TOKEN_HEIGHT + 0.3) + " 0.2 0.2 0.2 0.02 4 force");
				at(glint + 2, tokenTo(tag, 4, TOKEN_SIZE, TOKEN_SIZE, Tokens.mark()));
			}
		}
		busyUntil = stage.now() + tokensSettled(count);
	}

	/** Every token is in its place over its seat, this long after the game is over. */
	static int tokensSettled(int seats) {
		return TOKENS_FROM + Math.max(0, seats - 1) * TOKEN_EVERY + TOKEN_FLIGHT + 8;
	}

	/**
	 * The Storyteller shows who won. Light shoots up out of the book, and the winner's name rises out of it with the
	 * light and grows over the middle of the circle; rockets go up all round and burst, in the winner's colours (for
	 * good with bells, for evil with thunder, and the book's pages turn red). Everyone who has been revealed reacts:
	 * the winners' tokens rise and the losers' go dull, and their figures do as the animation pack has winners and
	 * losers do. Those revealed later react when their side has shown.
	 */
	void gameOver(boolean goodWon) {
		Settings.Circle c = circle();
		if (!c.placed() || !stage.built()) {
			return;
		}
		this.goodWon = goodWon;
		String banner = ENDING + "_banner";
		List<String> start = new ArrayList<>();
		// As the app writes it over its table: the side in great letters of its colour, and "HAS WON!" under it in white.
		// It ends high over the circle, so it never hides a chair, a token or a reveal from anyone sitting or flying round.
		String rising = "{Tags:[" + tags(ENDING, banner, banner + "_%s") + "],billboard:\"center\",shadow:1b,background:0,brightness:{sky:15,block:15},"
			+ "teleport_duration:14,transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2) + ",text:{text:\"%s\",color:\"%s\",bold:true}}";
		start.add(in() + "summon minecraft:text_display " + xyz(overTheBook(0.4)) + " "
			+ String.format(Locale.ROOT, rising, "side", sideWord(goodWon), sideColour(goodWon)));
		start.add(in() + "summon minecraft:text_display " + xyz(overTheBook(0.4)) + " " + String.format(Locale.ROOT, rising, "won", HAS_WON, "white"));
		start.add(in() + "playsound minecraft:" + (goodWon ? "ui.toast.challenge_complete" : "entity.wither.spawn") + " master @a " + centre(0) + " 3 "
			+ (goodWon ? "1" : "0.7"));
		start.add(in() + "particle minecraft:enchant " + xyz(overTheBook(1.2)) + " 0.6 0.5 0.7 1.4 150 force");
		if (!goodWon) {
			start.add("execute as @e[tag=" + BOOK + "_e_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}");
			start.add("execute as @e[tag=" + BOOK + "_w_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}");
		}
		at(0, start);
		// Everyone looks up at it as it rises, and at the rockets; and back down when they have burst.
		turnTo(4, centre(RESULT_LOOKS_AT), -1);
		turnTo(RESULT_TICKS, centre(AUDIENCE_LOOKS_AT), -1);
		at(1, "execute as @e[tag=" + banner + "] run tp @s " + centre(BANNER_HEIGHT));
		// Both are where the banner is, and turn to whoever reads them: the second line is moved down under the first.
		at(2, reshape(banner + "_side", 16, transform(0, 0, 0, NO_ROTATION, BANNER_SIDE, BANNER_SIDE, BANNER_SIDE)),
			reshape(banner + "_won", 16, transform(0, -BANNER_WON * 0.3, 0, NO_ROTATION, BANNER_WON, BANNER_WON, BANNER_WON)));
		streak(0, overTheBook(0.1), overTheBook(BANNER_HEIGHT - BOOK_HEIGHT), 12, goodWon ? "end_rod" : "flame", 4);
		// Rockets: each goes up from outside the ring of seats, a different place each time, and bursts overhead.
		double out = stage.radius() + 1.7;
		for (int i = 0; i < ROCKETS; i++) {
			int t = 8 + i * ROCKET_EVERY;
			double angle = i * 2.4;
			double[] foot = {c.x() + Math.cos(angle) * out, c.y() + 0.3, c.z() + Math.sin(angle) * out};
			double[] top = {c.x() + Math.cos(angle) * (out - 1.2), c.y() + 6.2 + (i % 3) * 1.1, c.z() + Math.sin(angle) * (out - 1.2)};
			rocket(t, foot, top, goodWon, i);
		}
		at(20, goodWon ? totem().getFirst() : in() + "particle minecraft:smoke " + centre(0.3) + " 2.5 0.2 2.5 0.01 200 force");
		// Whoever has been revealed already hears it: their figure (when it is on its feet) and their token (when its
		// side has shown).
		long now = stage.now();
		for (Revealed who : revealed.values()) {
			int landed = (int) Math.max(0, who.landsAt() - now);
			String figure = tokenTag(who.seat()) + "_figure";
			at(Math.max(RESULT_REACTS, landed + 1), setHealth(figure, health(who.good(), who.good() == goodWon, false)));
			tokenKnows(Math.max(RESULT_REACTS + 4, landed + REACT_FROM), who);
			busyUntil = Math.max(busyUntil, now + landed + REACT_FROM + REACT_TICKS);
		}
		busyUntil = Math.max(busyUntil, now + RESULT_TICKS);
		curtainCall();
	}

	/** A rocket: a trail of sparks from the ground to where it bursts, in the winner's colours. */
	private void rocket(int tick, double[] foot, double[] top, boolean good, int number) {
		at(tick, in() + "playsound minecraft:entity.firework_rocket.launch master @a " + xyz(foot) + " 3 " + num(0.9 + (number % 3) * 0.1));
		streak(tick, foot, top, ROCKET_RISE, "firework", 2);
		String where = xyz(top);
		List<String> burst = new ArrayList<>();
		burst.add(in() + "particle minecraft:firework " + where + " 0.1 0.1 0.1 0.24 80 force");
		if (good) {
			burst.add(in() + "particle minecraft:scrape " + where + " 0.5 0.5 0.5 14 60 force");
			burst.add(in() + "particle minecraft:end_rod " + where + " 0.2 0.2 0.2 0.14 30 force");
			burst.add(in() + "particle minecraft:dust{color:[0.35,0.75,1.0],scale:2.2} " + where + " 0.9 0.9 0.9 0 40 force");
		} else {
			burst.add(in() + "particle minecraft:flame " + where + " 0.2 0.2 0.2 0.16 70 force");
			burst.add(in() + "particle minecraft:wax_on " + where + " 0.5 0.5 0.5 14 50 force");
			burst.add(in() + "particle minecraft:dust{color:[0.9,0.08,0.05],scale:2.2} " + where + " 0.9 0.9 0.9 0 40 force");
			burst.add(in() + "particle minecraft:large_smoke " + where + " 0.6 0.6 0.6 0.03 16 force");
		}
		burst.add(in() + "playsound minecraft:entity.firework_rocket." + (number % 2 == 0 ? "large_blast" : "twinkle") + " master @a " + where + " 3 "
			+ (good ? "1" : "0.7"));
		if (!good && number % 3 == 0) {
			burst.add(in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + where + " 2 0.7");
		}
		if (good && number % 3 == 0) {
			burst.add(in() + "playsound minecraft:block.bell.use master @a " + where + " 3 " + num(0.8 + (number % 4) * 0.15));
		}
		at(tick + ROCKET_RISE, burst);
	}

	/**
	 * After the game: a player's character is shown to everyone at their seat.
	 *
	 * <p>The book turns a page, and a spark flies from it to the player's token, to a roll of drums; a white light comes
	 * down on the seat. When it lands, the token over the seat turns face up, swells, and settles over the character's
	 * name and the player's; and the player's stand-in is on its feet in front of its seat, in a ring of sparks of its
	 * kind (a Demon's is of fire, and every other token shudders at it). The light lifts, and the figure acts its
	 * character out with what the character carries, to its sounds and sparks (the acting is the animation pack's:
	 * {@link #revealClip}). Then its side shows: a blue or a red light comes down on it, and the token's icon, the
	 * character's name and the figure's glow take that colour, and a plate of that colour spreads on the floor under
	 * it, while the figure opens its arms to the light, or hunches and rubs its hands. That light lifts too; the rest
	 * stays until the game is closed. If everyone knows who won, the figure then takes it as a winner or a loser does,
	 * and its token with it ({@link #gameOver}); and when the last player has been shown, and the result, they all
	 * take their bow ({@link #curtainCall}).
	 *
	 * @param roleId    the character's id (the character acted out: a Drunk's is the Drunk)
	 * @param character the character's name, as it is written over the seat
	 * @param type      "townsfolk", "outsider", "minion", "demon" or "traveller"
	 */
	void reveal(SeatView seat, String roleId, String character, String type, boolean good, int delay) {
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = tokenTag(seat);
		String beam = tag + "_beam";
		String name = tag + "_name";
		String figure = tag + "_figure";
		double[] foot = s.point(-REVEAL_OUT / 2, 0, 0);
		double[] feet = s.point(-REVEAL_OUT, 0, 0.1);
		boolean demon = "demon".equals(type);
		String text = twoLines(quoted(character));
		RevealEmotes.Emote emote = RevealEmotes.of(roleId, type);
		int land = delay + REVEAL_LAND;
		String at = s.at(-REVEAL_OUT, 0, 1);
		Tokens.Letter icon = Tokens.icon(roleId, type, "n");
		Tokens.Letter sided = Tokens.icon(roleId, type, good ? "g" : "e");
		Revealed who = new Revealed(seat, good, stage.now() + land, sided);
		revealed.put(seat.seatId(), who);

		// Everyone turns to the seat. Its own player couldn't see any of it from there (it is over and before them): they
		// see it from across the circle, a little to one side of the book; when it is over they are back at their own
		// place, which is before their figure now.
		turnTo(delay, s.at(-REVEAL_OUT / 2, 0, REVEAL_LOOKS_AT), seat.seatId());
		if (seat.player() != null) {
			at(delay, look(seat, new Camera(s.point(-4.0, 1.0, 2.5), s.point(-0.5, 0, 2.75))));
			at(delay + REVEAL_TICKS, atOwnSeat(seat, s, centre(AUDIENCE_LOOKS_AT)));
		}
		// The book names them: a page turns, and a spark flies from it to their token, to a roll of drums.
		turnPage(delay);
		streak(delay + 1, overTheBook(0.2), s.point(0, 0, TOKEN_HEIGHT), REVEAL_LAND - 3, "end_rod", 2);
		for (int i = 0; i < 5; i++) {
			at(delay + i * 2, in() + "playsound minecraft:block.note_block.snare master @a " + centre(1) + " 2 " + num(0.8 + i * 0.15));
		}

		// The light comes down, wide enough for the seat and the figure in front of it; the token turns on its edge.
		at(delay, prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:white_stained_glass\"", -0.7, 0, -0.7, 1.4, 12, 1.4, 8, LIT, ENDING, tag, beam),
			in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 1.1");
		glide(delay + 2, beam, -12, 8);
		at(land - 4, tokenTo(tag, 4, TOKEN_EDGE, TOKEN_SIZE, Tokens.mark()));
		// It has done its work: it goes back up as the figure starts to act, so nothing stands between the figure and
		// whoever watches it (seen through the light, it would be washed out).
		glide(land + EMOTE_FROM, beam, 12, 8);
		at(land + EMOTE_FROM + 9, "kill @e[tag=" + beam + "]");

		// It lands. The stand-in makes room for the figure, on its feet in front of the seat with what its character carries.
		Boolean won = goodWon == null ? null : good == goodWon;
		at(land, "__subject " + seat.seatId(),
			in() + "summon minecraft:mannequin " + s.at(-REVEAL_OUT, 0, 0) + " {Tags:[" + tags(ENDING, tag, figure) + "],"
				+ (knownName(seat.name()) ? "profile:{name:\"" + seat.name() + "\"}," : "") + "CustomName:\"" + revealClip(roleId, type) + "\","
				+ "hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Health:" + health(good, won, false) + "f,"
				+ "Rotation:[" + num(s.facingIn()) + "f,0f]" + emote.equipment() + "}",
			in() + "particle minecraft:end_rod " + at + " 0.3 0.7 0.3 0.12 40 force",
			in() + "particle minecraft:firework " + at + " 0.2 0.5 0.2 0.1 20 force",
			in() + "playsound minecraft:entity.firework_rocket.blast master @a " + at + " 1.5 1.3",
			// The token is face up: its face its own colour again, and on it the character's icon.
			"execute as @e[tag=" + tag + "_face] run data merge entity @s {text:" + tokenText(Tokens.face(), "white") + "}",
			"execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + tokenText(icon, null) + ",transformation:"
				+ tokenShape(TOKEN_EDGE, TOKEN_SIZE, icon, true) + "}",
			"execute as @e[tag=" + tag + "_token] at @s run tp @s ~ ~" + num(TOKEN_SHOWN_HEIGHT - TOKEN_HEIGHT) + " ~");
		at(land, entrance(type, feet, at));
		if (demon) {
			// Every other token shudders.
			String others = "execute as @e[tag=" + SEAT_TOKEN + ",tag=!" + tag + "] at @s run tp @s ~ ~";
			at(land + 1, others + "-0.12 ~");
			at(land + 4, others + "0.24 ~");
			at(land + 7, others + "-0.24 ~");
			at(land + 10, others + "0.12 ~");
		}
		at(land + 1, tokenTo(tag, 4, TOKEN_POP, TOKEN_POP, icon));
		// It settles, and the character's name is written under it.
		at(land + 16, tokenTo(tag, 6, TOKEN_SHOWN, TOKEN_SHOWN, icon));
		at(land + 18, "execute as @e[tag=" + name + "] run data merge entity @s {text:" + namesText(seat, text, "yellow") + "}",
			reshape(name, 2, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE * 1.3, NAMES_SIZE * 1.3, NAMES_SIZE * 1.3)));
		at(land + 21, reshape(name, 4, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE, NAMES_SIZE, NAMES_SIZE)));

		// The character's own sounds and sparks, on the emote's beats.
		for (RevealEmotes.Cue cue : emote.cues()) {
			int beat = land + (cue.beat() == 1 ? BEAT_1 : cue.beat() == 2 ? BEAT_2 : BEAT_3);
			List<String> now = new ArrayList<>();
			now.add(in() + "playsound minecraft:" + cue.sound() + " master @a " + at + " 1.6 " + num(cue.pitch()));
			if (cue.particle() != null) {
				now.add(in() + "particle minecraft:" + cue.particle() + " " + s.at(-REVEAL_OUT - 0.3, 0, 1.2) + " 0.25 0.3 0.25 0.03 " + cue.count() + " force");
			}
			at(beat, now);
		}

		// Its side: the light takes its colour, and so do the token's icon, the name, and the figure's glow.
		String whom = "@e[tag=" + figure + "]";
		List<String> side = new ArrayList<>();
		side.add("team join " + (good ? GOOD_TEAM : EVIL_TEAM) + " " + whom);
		side.add("execute as " + whom + " run data merge entity @s {Glowing:1b}");
		side.add("execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + tokenText(sided, null) + "}");
		side.add("execute as @e[tag=" + name + "] run data merge entity @s {text:" + namesText(seat, text, good ? "aqua" : "red") + "}");
		if (good) {
			side.add(in() + "particle minecraft:end_rod " + at + " 0.3 0.6 0.3 0.1 40 force");
			side.add(in() + "particle minecraft:happy_villager " + at + " 0.5 0.6 0.5 0 16 force");
			side.add(in() + "playsound minecraft:entity.player.levelup master @a " + at + " 1.5 1.2");
		} else {
			side.add(in() + "particle minecraft:flame " + s.at(-REVEAL_OUT, 0, 0.8) + " 0.3 0.5 0.3 0.05 " + (demon ? 90 : 40) + " force");
			side.add(in() + "particle minecraft:large_smoke " + at + " 0.3 0.6 0.3 0.02 " + (demon ? 40 : 15) + " force");
			side.add(in() + "playsound minecraft:" + (demon ? "entity.ender_dragon.growl" : "entity.evoker.prepare_summon") + " master @a "
				+ at + " " + (demon ? "2 0.8" : "1.5 0.9"));
		}
		at(land + ALIGN_FROM, side);
		at(land + ALIGN_FROM, tokenTo(tag, 3, TOKEN_SHOWN * 1.35, TOKEN_SHOWN * 1.35, sided));
		at(land + ALIGN_FROM + 4, tokenTo(tag, 5, TOKEN_SHOWN, TOKEN_SHOWN, sided));
		if (demon) {
			at(land + ALIGN_PEAK, in() + "particle minecraft:soul_fire_flame " + s.at(-REVEAL_OUT, 0, 1.2) + " 0.5 0.9 0.5 0.06 80 force",
				in() + "playsound minecraft:entity.wither.ambient master @a " + at + " 2 0.6");
		}
		// A plate of its side's colour spreads on the floor under it: two squares, one turned an eighth of a turn. It stays.
		String plate = tag + "_plate";
		String block = "\"minecraft:" + (good ? "light_blue" : "red") + "_concrete\"";
		at(land + ALIGN_FROM, plate(feet, block, 0, 0.05, 0, ENDING, tag, plate, plate + "_a"), plate(feet, block, 45, 0.05, 0.004, ENDING, tag, plate, plate + "_b"));
		at(land + ALIGN_FROM + 1, reshape(plate + "_a", 7, plateShape(0, PLATE)), reshape(plate + "_b", 7, plateShape(45, PLATE)));
		// Its side's own light comes down on it for that, blue or red, and goes back up when it is over; the figure, its
		// glow, the token, the plate and the names stay until the game is closed.
		String sideLight = tag + "_side";
		at(land + ALIGN_FROM - 10, prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:" + (good ? "light_blue" : "red") + "_stained_glass\"",
			-0.7, 0, -0.7, 1.4, 12, 1.4, 8, LIT, ENDING, tag, sideLight));
		glide(land + ALIGN_FROM - 8, sideLight, -12, 8);
		glide(delay + REVEAL_TICKS - 12, sideLight, 12, 10);
		at(delay + REVEAL_TICKS, "kill @e[tag=" + sideLight + "]");

		// If the result is known, its token takes it as soon as its side has shown (the figure does, by the pack).
		long over = stage.now() + delay + REVEAL_TICKS;
		if (goodWon != null) {
			tokenKnows(land + REACT_FROM, who);
			over = Math.max(over, stage.now() + land + REACT_FROM + REACT_TICKS);
		}
		busyUntil = Math.max(busyUntil, over);
		curtainCall();
	}

	/** How a figure of each kind arrives: a ring of sparks round its feet, and a sound, of its kind. */
	private List<String> entrance(String type, double[] feet, String at) {
		List<String> out = new ArrayList<>();
		switch (type) {
			case "outsider" -> {
				out.addAll(ring(feet, 0.7, 12, "glow", "0.02", 3));
				out.add(in() + "playsound minecraft:block.amethyst_block.chime master @a " + at + " 2 0.8");
			}
			case "minion" -> {
				out.addAll(ring(feet, 0.7, 12, "flame", "0.02", 3));
				out.add(in() + "particle minecraft:smoke " + at + " 0.3 0.6 0.3 0.02 20 force");
				out.add(in() + "playsound minecraft:entity.blaze.shoot master @a " + at + " 1.5 0.7");
			}
			case "demon" -> {
				out.addAll(ring(feet, 0.75, 16, "soul_fire_flame", "0.03", 4));
				out.addAll(ring(feet, 1.1, 16, "flame", "0.03", 3));
				out.add(in() + "particle minecraft:large_smoke " + at + " 0.4 0.9 0.4 0.03 50 force");
				out.add(in() + "particle minecraft:lava " + at + " 0.4 0.3 0.4 0 12 force");
				out.add(in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + at + " 3 0.6");
				out.add(in() + "playsound minecraft:entity.ravager.roar master @a " + at + " 2 0.6");
			}
			case "traveller" -> {
				out.addAll(ring(feet, 0.7, 12, "cloud", "0.02", 2));
				out.add(in() + "playsound minecraft:entity.wandering_trader.reappeared master @a " + at + " 2 1");
			}
			default -> {
				out.addAll(ring(feet, 0.7, 12, "wax_off", "3", 3));
				out.add(in() + "playsound minecraft:block.note_block.bell master @a " + at + " 2 1.2");
			}
		}
		return out;
	}

	/** The shape of one square of the plate under a revealed figure: flat on the floor, this wide, turned this far. */
	private static String plateShape(double degrees, double wide) {
		double turn = Math.toRadians(degrees);
		double half = wide / 2;
		// Turned about its own middle: where its corner goes to.
		double x = -half * Math.cos(turn) - half * Math.sin(turn);
		double z = half * Math.sin(turn) - half * Math.cos(turn);
		return "{left_rotation:[0f," + String.format(Locale.ROOT, "%.5f", Math.sin(turn / 2)) + "f,0f," + String.format(Locale.ROOT, "%.5f", Math.cos(turn / 2))
			+ "f],right_rotation:[0f,0f,0f,1f],translation:[" + exact(x) + "f,0f," + exact(z) + "f],scale:[" + exact(wide) + "f,0.012f," + exact(wide) + "f]}";
	}

	private String plate(double[] feet, String block, double degrees, double wide, double up, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(feet[0], feet[1] - 0.1 + 0.012 + up, feet[2]) + " {Tags:[" + tags(tags) + "],block_state:" + block
			+ ",transformation:" + plateShape(degrees, wide) + LIT + "}";
	}

	/**
	 * The curtain call: when everyone has been shown, and who won, and the last of it has had its moment. A roll of
	 * drums; every figure bows to the middle (the pack's doing: the winners deeper), every token swelling in a wave
	 * round the circle; rockets burst all round at once as they are down; and when they are up again the book shuts
	 * on its spine, and that is the end. Everything stays as it is until the game is closed.
	 */
	private void curtainCall() {
		Settings.Circle c = circle();
		if (curtainCalled || goodWon == null || tokens == 0 || revealed.size() < tokens) {
			return;
		}
		curtainCalled = true;
		boolean good = goodWon;
		int from = (int) Math.max(0, busyUntil - stage.now()) + CURTAIN_PAUSE;
		// Everyone looks at the middle again: every figure bows to it.
		turnTo(from, centre(AUDIENCE_LOOKS_AT), -1);
		for (int i = 0; i < 6; i++) {
			at(from + i * 2, in() + "playsound minecraft:block.note_block.snare master @a " + centre(1) + " 3 " + num(0.7 + i * 0.12));
		}
		int bow = from + CURTAIN_BOW;
		int i = 0;
		for (Revealed who : revealed.values()) {
			String tag = tokenTag(who.seat());
			at(bow, setHealth(tag + "_figure", health(who.good(), who.good() == good, true)));
			boolean won = who.good() == good;
			double size = TOKEN_SHOWN * (won ? TOKEN_WON : TOKEN_LOST);
			at(bow + i * 2, tokenTo(tag, 3, size * 1.3, size * 1.3, who.sided()));
			at(bow + i * 2 + 3, tokenTo(tag, 5, size, size, who.sided()));
			i++;
		}
		at(bow, in() + "playsound minecraft:block.bell.use master @a " + centre(2) + " 3 0.8");
		// They are down: everything goes up at once.
		int down = bow + 10;
		double out = stage.radius() + 1.7;
		for (int r = 0; r < CURTAIN_ROCKETS; r++) {
			double angle = 2 * Math.PI * r / CURTAIN_ROCKETS;
			double[] foot = {c.x() + Math.cos(angle) * out, c.y() + 0.3, c.z() + Math.sin(angle) * out};
			double[] top = {c.x() + Math.cos(angle) * (out - 1.2), c.y() + 6.4 + (r % 2) * 1.3, c.z() + Math.sin(angle) * (out - 1.2)};
			rocket(down - ROCKET_RISE + (r % 2) * 3, foot, top, good, r);
		}
		at(down, totem().getFirst(), in() + "playsound minecraft:ui.toast.challenge_complete master @a " + centre(0) + " 3 " + (good ? "1.2" : "0.6"));
		// They are up. The book shuts: its letters go, its halves swing up together, and a last breath of light leaves it.
		int shut = from + CURTAIN_SHUT;
		at(shut, "kill @e[tag=" + BOOK_OPEN + "]", in() + "playsound minecraft:block.ender_chest.close master @a " + centre(BOOK_HEIGHT) + " 3 0.7");
		swing(shut, 0, 90, BOOK_OPEN_TICKS - 4);
		at(shut + BOOK_OPEN_TICKS - 4, in() + "particle minecraft:enchant " + xyz(overTheBook(1.3)) + " 0.3 0.5 0.6 1 80 force",
			in() + "particle minecraft:poof " + xyz(overTheBook(0.6)) + " 0.15 0.4 0.5 0.02 14 force",
			in() + "playsound minecraft:block.note_block.chime master @a " + centre(BOOK_HEIGHT) + " 3 0.5");
		// Shut, it goes back down into the floor it came up out of: it would stand in the middle of the circle between
		// everyone and the figures across it.
		int sinks = shut + BOOK_OPEN_TICKS + BOOK_SINKS_AFTER;
		at(sinks, "execute as @e[tag=" + BOOK + "] at @s run tp @s ~ ~" + num(-(BOOK_HEIGHT + BOOK_WIDE + 0.4)) + " ~",
			in() + "playsound minecraft:block.beacon.deactivate master @a " + centre(BOOK_HEIGHT) + " 3 0.6",
			in() + "particle minecraft:poof " + centre(0.1) + " 0.5 0.05 0.5 0.03 30 force");
		busyUntil = stage.now() + sinks + BOOK_RISE;
	}

	/** Gives a player back the game mode they had before the show. Does nothing for anyone who wasn't in one. */
	static List<String> fromSpectator(java.util.UUID id) {
		String player = "execute as " + id + " ";
		List<String> out = new ArrayList<>();
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[tag=ct_gm_" + mode + "] run gamemode " + mode + " @s");
			out.add(player + "if entity @s[tag=ct_gm_" + mode + "] run tag @s remove ct_gm_" + mode);
		}
		return out;
	}

	/**
	 * When the show is over ({@code tick} from now), the player gets their game mode back and is sat on their cushion
	 * again. Until then nothing else seats them (they are watching as a spectator).
	 */
	private void finish(int tick, SeatView seat) {
		if (seat.player() != null) {
			stage.seatAfter(startsAt + tick, seat);
		}
	}

	/** How many ticks from now the show being laid out begins: every tick given to {@link #at} counts from there. */
	private int startsAt;

	// ================================================================ commands

	private Settings.Circle circle() {
		return stage.settings().circle();
	}

	private String in() {
		return stage.in();
	}

	private void at(int tick, String... commands) {
		stage.schedule(startsAt + tick, List.of(commands));
	}

	private void at(int tick, List<String> commands) {
		stage.schedule(startsAt + tick, commands);
	}

	/** The centre of the circle, {@code up} blocks above the floor, as "x y z". */
	private String centre(double up) {
		Settings.Circle c = circle();
		return xyz(c.x(), c.y() + up, c.z());
	}

	/**
	 * While an execution is being staged: how far its whole scene is turned about the middle of the circle from the way
	 * it is written here (a yaw, in degrees). The scenes are written facing one way (the condemned looks south, or
	 * east); each is turned so that its best side faces the camera ({@link #execution}). Zero the rest of the time.
	 */
	private double turned;

	/** "x y z" for a point of the show being staged: turned about the middle of the circle with the rest of its scene. */
	private String xyz(double x, double y, double z) {
		if (turned == 0) {
			return num(x) + " " + num(y) + " " + num(z);
		}
		double[] p = turnedXz(x, z);
		return num(p[0]) + " " + num(y) + " " + num(p[1]);
	}

	private String xyz(double[] p) {
		return xyz(p[0], p[1], p[2]);
	}

	/** Where (x, z) is once the scene is turned. */
	private double[] turnedXz(double x, double z) {
		if (turned == 0) {
			return new double[] {x, z};
		}
		Settings.Circle c = circle();
		double a = Math.toRadians(turned);
		double dx = x - c.x();
		double dz = z - c.z();
		return new double[] {c.x() + dx * Math.cos(a) - dz * Math.sin(a), c.z() + dx * Math.sin(a) + dz * Math.cos(a)};
	}

	/** A yaw of the scene being staged, turned with it. */
	private float yaw(double written) {
		return turned == 0 ? (float) written : (float) ((((written + turned) % 360) + 360) % 360);
	}

	/** Entity data that turns a display with the scene it belongs to (nothing while no scene is turned). */
	private String turnedDisplay() {
		return turned == 0 ? "" : "Rotation:[" + num(yaw(0)) + "f,0f],";
	}

	private static String num(double value) {
		return CircleStage.num(value);
	}

	/** Entity tags as SNBT list items: Clocktower's own tag first. */
	private static String tags(String... tags) {
		StringBuilder out = new StringBuilder("\"" + CircleStage.TAG + "\"");
		for (String tag : tags) {
			out.append(",\"").append(tag).append('"');
		}
		return out.toString();
	}

	/** "As the one entity with this tag, if it's there": commands after it do nothing, quietly, once it's gone. */
	private static String only(String tag) {
		return "execute as @e[tag=" + tag + ",limit=1] run ";
	}

	/** A block display: placed at (x, y, z), its block shifted and scaled inside it. {@code extra} is more entity data, starting with a comma. */
	private String prop(double x, double y, double z, String block, double tx, double ty, double tz,
	                    double sx, double sy, double sz, int teleportTicks, String extra, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transform(tx, ty, tz, NO_ROTATION, sx, sy, sz) + extra + "}";
	}

	/** A block display placed at (x, y, z), its block put inside it by a whole transformation (turned, say). */
	private String prop(double x, double y, double z, String block, String transformation, int teleportTicks, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transformation + "}";
	}

	// ---------------------------------------------------------------- props of the mod's own making

	/**
	 * A half turn about the upright axis. Minecraft draws an item display's model turned half round: every model of the
	 * mod's own is turned back, so that it stands as it was made (x east, z south, as a scene is written).
	 */
	private static final Quat HALF_TURN = new Quat(0, 1, 0, 0);
	/** A prop's model is drawn about its middle, which is this far over its floor. */
	private static final double PROP_MIDDLE = 1.5;
	/** How a prop stands on its display, as it was made. */
	private static final String STANDING = shape(0, PROP_MIDDLE, 0, Quat.NONE, 1, 1, 1);

	/** The shape of one of the mod's own models: where its middle is from its display, how it is turned, and how much bigger it is. */
	private static String shape(double tx, double ty, double tz, Quat turn, double sx, double sy, double sz) {
		return "{left_rotation:" + turn.times(HALF_TURN).snbt() + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f," + num(tz)
			+ "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}";
	}

	/** The item that shows one of the mod's own models ({@code clocktower:show_<name>}). */
	private static String modelItem(String name) {
		return "{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:show_" + name + "\"}}";
	}

	/** A prop of the mod's own making, standing with the middle of its floor at (x, y, z). */
	private String model(String name, double x, double y, double z, int teleportTicks, String... tags) {
		return model(name, x, y, z, STANDING, teleportTicks, tags);
	}

	/** One of the mod's own models, by a display at (x, y, z), in a shape (see {@link #shape}). */
	private String model(String name, double x, double y, double z, String shaped, int teleportTicks, String... tags) {
		return in() + "summon minecraft:item_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",item:" + modelItem(name) + ",transformation:" + shaped + "}";
	}

	/** One of the mod's own models, as above, lit as in the open sky wherever it is (earth that waits under a floor), or fully (what glows). */
	private String modelLit(String light, String name, double x, double y, double z, String shaped, int teleportTicks, String... tags) {
		String summon = model(name, x, y, z, shaped, teleportTicks, tags);
		return summon.substring(0, summon.length() - 1) + light + "}";
	}

	private static final String SKY_LIGHT = ",brightness:{sky:15,block:0}";

	/** A length of rope is made a block long and this thick. */
	private static final double ROPE_THICK = 0.125;

	/** The shape of a length of rope that runs {@code along} an axis: it fills the box from (tx, ty, tz) by its display, sx by sy by sz. */
	private static String ropeShape(char along, double tx, double ty, double tz, double sx, double sy, double sz) {
		return shape(tx + sx / 2, ty + sy / 2, tz + sz / 2, Quat.NONE, along == 'x' ? sx : sx / ROPE_THICK, along == 'y' ? sy : sy / ROPE_THICK,
			along == 'z' ? sz : sz / ROPE_THICK);
	}

	/**
	 * A length of rope, by a display at (x, y, z): it fills the box from (tx, ty, tz), sx by sy by sz, and runs along
	 * the longest of the three.
	 */
	private String rope(double x, double y, double z, double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks, String... tags) {
		return band("rope", x, y, z, tx, ty, tz, sx, sy, sz, teleportTicks, tags);
	}

	/** A band made as rope is (a "strap" of leather, a "cable"): it fills the box from (tx, ty, tz) by its display, and runs along the longest of the three. */
	private String band(String kind, double x, double y, double z, double tx, double ty, double tz, double sx, double sy, double sz, int teleportTicks,
	                    String... tags) {
		char along = sy >= sx && sy >= sz ? 'y' : sx >= sz ? 'x' : 'z';
		return model(along == 'y' ? kind : kind + "_" + along, x, y, z, ropeShape(along, tx, ty, tz, sx, sy, sz), teleportTicks, tags);
	}

	/** A rope that hangs {@code down} blocks from its display (a pulley, a beam), as a shape: it is let out, and hauled in. */
	private static String hangingRope(double down) {
		return ropeShape('y', -0.03, -down, -0.03, 0.06, down, 0.06);
	}

	/** How far a figure's right hand is from its middle, to its right: the player model's shoulder (5 pixels). */
	private static final double RIGHT_HAND = 0.3125;
	/** How tall the guillotine is. */
	private static final double GUILLOTINE_TALL = 3.0;
	/**
	 * The guillotine's pull rope: how far north of the middle it hangs (where the executioner's raised hand is), how high
	 * it hangs from (the top of the posts), and how far below that its end is when the executioner reaches up for it,
	 * pulls it down, and yanks a jammed one back up a little: where the pack's clip has the hand (an arm 12 pixels long
	 * from a shoulder 22 up, at -2.6, -0.7 and -1.7 radians: 2.02, 0.8 and 1.47 over the floor).
	 */
	private static final double PULL_AT = -1.12;
	private static final double PULL_FROM = 2.7;
	private static final double PULL_REACHED = 0.68;
	private static final double PULL_PULLED = 1.9;
	private static final double PULL_YANKED = 1.23;
	private static final String PULL_ROPE = "ct_pull";

	/** The guillotine's pull rope, hanging {@code down} blocks from the top of the posts (and reaching up into the arm it hangs from). */
	private static String pullRope(double down) {
		return ropeShape('y', -0.03, -down, -0.03, 0.06, down + 0.1, 0.06);
	}

	private static String transform(double tx, double ty, double tz, String rotation, double sx, double sy, double sz) {
		return "{left_rotation:" + rotation + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f," + num(tz)
			+ "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}";
	}

	/** A turn about the display's own z axis (the way it faces), as a quaternion. */
	private static String aboutZ(double degrees) {
		double half = Math.toRadians(degrees) / 2;
		return "[0f,0f," + String.format(Locale.ROOT, "%.5f", Math.sin(half)) + "f," + String.format(Locale.ROOT, "%.5f", Math.cos(half)) + "f]";
	}

	/** Changes a display's shape smoothly over {@code ticks}. */
	private static String reshape(String tag, int ticks, String transformation) {
		return "execute as @e[tag=" + tag + "] run data merge entity @s {start_interpolation:0,interpolation_duration:" + ticks
			+ ",transformation:" + transformation + "}";
	}

	/**
	 * Moves every display with a tag up or down, gliding over {@code ticks}, starting at {@code tick} (2 or later).
	 * How long the glide takes is set a tick before the move: a client only uses it for moves it hears of afterwards,
	 * so setting both at once would make this move glide for as long as the one before it.
	 */
	private void glide(int tick, String tag, double dy, int ticks) {
		at(tick - 1, "execute as @e[tag=" + tag + "] run data merge entity @s {teleport_duration:" + ticks + "}");
		at(tick, "execute as @e[tag=" + tag + "] at @s run tp @s ~ ~" + num(dy) + " ~");
	}

	/** The tag of a prop drawn in the open sky's light while it is under the floor (see {@link #outOfTheFloor}). */
	static final String SKY_LIT = "ct_skylit";

	/**
	 * Draws the props with this tag in the open sky's light from {@code tick}: a display is drawn in the light of the
	 * block it is in, so one under the floor would be drawn black. Props that glow keep their own light.
	 */
	private void inSkyLight(int tick, String tag) {
		at(tick, "execute as @e[tag=" + tag + "] unless data entity @s brightness run tag @s add " + SKY_LIT,
			"execute as @e[tag=" + tag + ",tag=" + SKY_LIT + "] run data merge entity @s {brightness:{sky:15,block:0}}");
	}

	/**
	 * Props summoned under the floor at {@code spawn} come up out of it by {@code dy}, gliding from {@code tick} for
	 * {@code ticks}: drawn in the open sky's light while they are under it (as the floor around them is: not black), and
	 * in their own light once they are up.
	 */
	private void outOfTheFloor(int spawn, int tick, String tag, double dy, int ticks) {
		inSkyLight(spawn, tag);
		glide(tick, tag, dy, ticks);
		at(tick + ticks + 1, "execute as @e[tag=" + tag + ",tag=" + SKY_LIT + "] run data remove entity @s brightness");
	}

	/** Props go down into the floor by {@code dy} (negative), drawn in the open sky's light as they go. */
	private void intoTheFloor(int tick, String tag, double dy, int ticks) {
		inSkyLight(tick - 1, tag);
		glide(tick, tag, dy, ticks);
	}

	/**
	 * A figure moved a step a tick ({@link #nudge}) is drawn about this many ticks behind where it is; displays that
	 * {@link #glide} beside it start this much later, to stay with it.
	 */
	private static final int BODY_LAG = 2;

	/** Moves a figure up or down a little (body models can't glide like display entities). */
	private static String nudge(String tag, double dy) {
		return "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~" + num(dy) + " ~";
	}

	/**
	 * Moves a figure up or down by {@code dy} over {@code ticks}: a step every tick, small at first and at the end, so
	 * it sets off and arrives gently. (Each player's game fills in between the steps, so it floats.)
	 */
	private void drift(int tick, String tag, double dy, int ticks) {
		double done = 0;
		for (int i = 1; i <= ticks; i++) {
			double part = (double) i / ticks;
			double target = Math.round(dy * part * part * (3 - 2 * part) * 1000) / 1000.0;
			if (Math.abs(target - done) > 1e-9) {
				at(tick + i - 1, nudge(tag, target - done));
			}
			done = target;
		}
	}

	/**
	 * Moves a figure up or down so that it is drawn at {@code height} (in blocks, from where it is at {@code from}) at each
	 * tick from {@code from} to {@code to}: a step a tick, taken {@link #BODY_LAG} ticks early. For a body whose limbs the
	 * animation pack moves at those same ticks, so that body and limbs go together.
	 */
	private void follow(String tag, int from, int to, java.util.function.IntToDoubleFunction height) {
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

	/** Sets a stand-in's pose: "standing", "crouching", or "swimming" (which lays it face down). */
	private static String pose(String tag, String pose) {
		return only(tag) + "data merge entity @s {pose:\"" + pose + "\"}";
	}

	/**
	 * Stands a stand-in up that was lying down, at a place. The place has to be given again: when a figure's pose makes
	 * it taller the game itself moves it, to wherever near it a standing figure fits (off a plank that isn't a block and
	 * onto the floor under it; down through a floor one block thick). So: on its feet first, and then put where it is
	 * to be.
	 */
	private List<String> stoodUp(String tag, String place, float yaw) {
		return List.of(pose(tag, "standing"), in() + "tp @e[tag=" + tag + ",limit=1] " + place + " " + num(yaw(yaw)) + " 0");
	}

	/**
	 * The stand-in is struck: it flashes red. The stand-in is invulnerable, so this uses the one kind of damage that
	 * still reaches it.
	 */
	private static String hurt(String tag) {
		return only(tag) + "damage @s 1 minecraft:out_of_world";
	}

	/** A spray of blood. */
	private String blood(String pos, int count) {
		return in() + "particle minecraft:dust{color:[0.62,0.02,0.02],scale:1.3} " + pos + " 0.25 0.2 0.25 0.02 " + count + " force";
	}

	private String gore(String pos, int count) {
		return in() + "particle minecraft:block{block_state:\"minecraft:redstone_block\"} " + pos + " 0.2 0.15 0.2 0.1 " + count + " force";
	}

	/** A pool of blood that spreads over the floor to {@code size} blocks across. */
	private void pool(int tick, String group, String tag, double x, double y, double z, double size, int ticks) {
		pool(tick, x, y, z, size, ticks, group, tag);
	}

	/** As above, with these tags; the last is the pool's own. (The puddle's picture is two blocks across, and the puddle a little less.) */
	private void pool(int tick, double x, double y, double z, double size, int ticks, String... tags) {
		at(tick, model("blood", x, y + 0.012, z, shape(0, 0, 0, Quat.NONE, 0.1, 1, 0.1), 0, tags));
		at(tick + 2, reshape(tags[tags.length - 1], ticks, shape(0, 0, 0, Quat.NONE, size / 1.8, 1, size / 1.8)));
	}

	/** A figure on its way out of the world carries this tag for the few ticks until it is gone. */
	static final String LEAVING = "ct_leaving";
	/**
	 * How long after a figure is whisked away it is killed. A player's game takes a few ticks to move a figure, and a
	 * dying one is drawn red: killed any sooner, it would flash red where it stood.
	 */
	static final int GONE_AFTER = 6;

	/** What takes the figures with a tag out of sight at once: too small to see, and far overhead. */
	static List<String> whiskAway(String tag) {
		String who = "execute as @e[tag=" + tag + ",tag=!" + LEAVING + "] ";
		return List.of(who + "run ride @s dismount",
			who + "run attribute @s minecraft:scale base set " + num(TINY),
			who + "at @s run tp @s ~ ~300 ~",
			who + "run tag @s add " + LEAVING);
	}

	/**
	 * What clears a show away: everything with its tag goes. Whichever of its figures was whisked away a moment ago is
	 * ended at once, where it is (out of sight): simply killed, a figure takes a second to die, and is still there
	 * meanwhile.
	 */
	static List<String> clearAway(String tag) {
		return List.of("execute as @e[tag=" + tag + ",tag=" + LEAVING + "] run data merge entity @s {DeathTime:19s}", "kill @e[tag=" + tag + "]");
	}

	/** What ends the figures that were whisked away: they die at once, unseen (their dying is set to its last moment). */
	static List<String> endWhisked(String tag) {
		String gone = "@e[tag=" + tag + ",tag=" + LEAVING + "]";
		return List.of("execute as " + gone + " run data merge entity @s {DeathTime:19s}", "kill " + gone);
	}

	/**
	 * Removes figures without a death scene: at once they are too small to see and far overhead, so nobody sees them
	 * turn red, fall over and puff into smoke; they die there a few ticks later.
	 */
	private void vanish(int tick, String tag) {
		at(tick, whiskAway(tag));
		at(tick + GONE_AFTER, endWhisked(tag));
	}
}
