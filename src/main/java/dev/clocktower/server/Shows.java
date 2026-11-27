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
		// Everyone else watches as a spectator too, a stand-in in each of their seats.
		stage.audience(0, END, seat.seatId(), centre(1.0));
		List<String> start = new ArrayList<>(toSpectator(seat, xyz(c.x() + 3.4, c.y() + 2.4, c.z() + 3.4), centre(1.0)));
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
			case ANVIL -> anvil(seat, dies);
			case JUDGEMENT -> judgement(seat, dies);
			case HANGING -> hanging(seat, dies);
			case DROWNING -> drowning(seat, dies);
			case CRUCIFIXION -> crucifixion(seat, dies);
		}
		if (dies) {
			at(AFTERMATH, soulFire());
		} else {
			spared(seat);
		}
		// Whatever is left of the stand-in goes quietly, then every prop.
		vanish(END - 3, CONDEMNED);
		at(END, "kill @e[tag=" + EXEC + "]");
		at(END, clock(true));
		finish(END + 1, seat);
	}

	/** While an execution is being staged: how high the survivor's chest is when they are spared, and their name. */
	private double survivorChest = 1.2;
	private double nameHeight = NAME_HEIGHT;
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
			in() + "particle minecraft:totem_of_undying " + burst + " 0.2 0.2 0.2 0.55 70 force",
			in() + "particle minecraft:end_rod " + burst + " 0.1 0.1 0.1 0.09 24 force",
			in() + "particle minecraft:happy_villager " + centre(chest) + " 0.6 0.7 0.6 0 16 force",
			in() + "playsound minecraft:entity.player.levelup master @a " + centre(1) + " 1.5 1.1",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + centre(1) + " 2 1.3");
		at(AFTERMATH + 23, "kill @e[tag=" + totem + "]");
		// Their name turns gold, with "spared!" over it.
		String name = seat.name() == null ? "" : seat.name().replace("\\", "\\\\").replace("\"", "\\\"");
		at(sparedName, "kill @e[tag=" + NAME + "]",
			in() + "summon minecraft:text_display " + centre(nameHeight) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
				+ "shadow:1b,background:0,brightness:{sky:15,block:15},text:{text:\"" + name + "\",color:\"gold\",bold:true}}",
			in() + "summon minecraft:text_display " + centre(nameHeight + 0.3) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\",teleport_duration:1,"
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
		double block = c.x() + 0.58;
		double ex = c.x() + 0.85;
		double ez = c.z() - 1.3;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), -90, seat, dies ? BODY_AXE_DIES : BODY_AXE_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, NAME_HEIGHT));
		start.add(prop(block, c.y() - 0.5, c.z(), "{id:\"minecraft:dark_oak_log\",properties:{axis:\"z\"}}",
			0, 0, -0.32, 0.62, 0.36, 0.64, 10, "", EXEC, "ct_block"));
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
	 * The lunette, from the guillotine's middle (where the blade falls, at the neck of the body lying on the plank): how
	 * far east of it the board stands, and how thick it is. The board reaches to the posts either side; the hole round
	 * the neck is a little more than a head, which turns in it.
	 */
	private static final double LUNETTE_AT = 0.07;
	private static final double LUNETTE_THICK = 0.12;
	private static final double LUNETTE_HALF = 0.7;
	private static final double HOLE_HALF = 0.3;
	private static final double HOLE_FROM = 0.36;
	private static final double HOLE_TO = 0.9;
	/** The tag of the lunette's top bar, which lifts to let a survivor out. */
	private static final String LUNETTE_TOP = "ct_lunette";
	/** The lunette's pieces (z from, z to, y from, y to): below the hole, either side of it, and the top bar, last. */
	private static final double[][] LUNETTE = {
		{-LUNETTE_HALF, LUNETTE_HALF, 0, HOLE_FROM},
		{-LUNETTE_HALF, -HOLE_HALF, HOLE_FROM, HOLE_TO},
		{HOLE_HALF, LUNETTE_HALF, HOLE_FROM, HOLE_TO},
		{-LUNETTE_HALF, LUNETTE_HALF, HOLE_TO, HOLE_TO + 0.24},
	};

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
		// Their name is over the top beam.
		start.add(nameOver(seat, 4.0));
		for (double side : new double[] {-0.85, 0.85}) {
			start.add(prop(c.x(), c.y() + below, c.z() + side, "\"minecraft:dark_oak_log\"",
				-0.15, 0, -0.15, 0.3, 3.3, 0.3, 20, "", EXEC, "ct_frame"));
		}
		start.add(prop(c.x(), c.y() + 3.3 + below, c.z(), "\"minecraft:dark_oak_planks\"",
			-0.2, 0, -1.0, 0.4, 0.35, 2.0, 20, "", EXEC, "ct_frame"));
		start.add(prop(c.x(), c.y() + 2.7 + below, c.z(), "\"minecraft:iron_block\"",
			-0.06, 0, -0.7, 0.12, 0.5, 1.4, 20, "", EXEC, "ct_blade"));
		// The rope that holds the blade up: over the top beam and down from a crosspiece at its end, beside the post on
		// the executioner's side (where it shows against what is behind it, not against the post), to where the
		// executioner reaches up for it. Pulled, it comes down with their hand.
		start.add(prop(c.x(), c.y() + 3.3 + below, c.z(), "\"minecraft:dark_oak_planks\"",
			-RIGHT_HAND - 0.1, 0.05, PULL_AT - 0.1, RIGHT_HAND + 0.25, 0.25, -0.98 - PULL_AT + 0.1, 20, "", EXEC, "ct_frame"));
		start.add(prop(c.x() - RIGHT_HAND, c.y() + 3.3 + below, c.z() + PULL_AT, "\"minecraft:brown_wool\"", pullRope(PULL_REACHED), 20, EXEC,
			"ct_frame", PULL_ROPE));
		// The plank they lie on, west of the blade; and just east of the blade the lunette, the wooden collar that holds
		// their neck: a board across the guillotine between its posts, with a square hole round their neck, so that their
		// head shows through beyond it. Its top bar comes down over their neck, and lifts to let a survivor out.
		start.add(prop(c.x() - 1.55, c.y() + below, c.z(), "\"minecraft:dark_oak_planks\"",
			0, 0, -0.33, 1.55, 0.5, 0.66, 20, "", EXEC, "ct_frame"));
		for (int i = 0; i < LUNETTE.length; i++) {
			double[] piece = LUNETTE[i];
			String[] tags = i == LUNETTE.length - 1 ? new String[] {EXEC, "ct_frame", LUNETTE_TOP} : new String[] {EXEC, "ct_frame"};
			start.add(prop(c.x(), c.y() + below, c.z(), "\"minecraft:dark_oak_planks\"", LUNETTE_AT, piece[2], piece[0],
				LUNETTE_THICK, piece[3] - piece[2], piece[1] - piece[0], 20, "", tags));
		}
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
			glide(STRIKE + 1, "ct_blade", -2.28, 3);
			String mouth = xyz(c.x() + 0.7, c.y() + 0.6, c.z());
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 1.5 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.7",
				blood(mouth, 50), gore(mouth, 16),
				// Their head drops out of the lunette (from where it was, in the hole)...
				head(xyz(c.x() + 0.86, c.y() + 0.25, c.z()), seat, transform(-0.55, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
			at(STRIKE + 6, reshape("ct_head", 3, transform(0, 0, 0, NO_ROTATION, 1, 1, 1)));
			// ...and rolls away across the floor.
			for (int i = 1; i <= 5; i++) {
				at(STRIKE + 5 + i * 4, reshape("ct_head", 4, transform(0.3 * i, 0, 0.12 * i, aboutZ(-90 * i), 1, 1, 1)),
					blood(xyz(c.x() + 0.86 + 0.3 * i, c.y() + 0.15, c.z() + 0.12 * i), 4));
			}
			at(STRIKE + 12, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(STRIKE + 6, EXEC, "ct_pool", c.x() + 0.8, c.y(), c.z(), 1.3, 34);
		} else {
			// The blade jams half way down.
			survivorChest = 0.75;
			glide(STRIKE + 1, "ct_blade", -0.6, 3);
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
				at(RISE_FROM + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() - 0.33 - out * part, c.y() + LYING_ON_PLANK, c.z()) + " -90 0");
			}
			at(GUILLOTINE_UP, pose(CONDEMNED, "standing"));
			follow(CONDEMNED, GUILLOTINE_UP, GUILLOTINE_STEP - 1, t -> (PLANK_TOP - LYING_ON_PLANK) * (1 - stillLying(t - GUILLOTINE_UP)));
			int steps = 5;
			for (int i = 1; i <= steps; i++) {
				double part = (double) i / steps;
				double x = c.x() - 0.33 - out + (out - 0.3) * part;
				at(GUILLOTINE_STEP - 1 + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(x, c.y() + PLANK_TOP * (1 - part) + 0.15 * Math.sin(Math.PI * part),
					c.z() + 1.35 * part) + " " + num(-90 + 90 * part) + " 0");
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
		// Four logs in a square around the feet, lying down, and a stake behind the condemned.
		double[][] logs = {{0, -0.6, 1}, {0, 0.6, 1}, {-0.6, 0, 0}, {0.6, 0, 0}};
		for (double[] log : logs) {
			boolean alongX = log[2] == 1;
			start.add(prop(c.x() + log[0], c.y() - 0.6, c.z() + log[1],
				"{id:\"minecraft:oak_log\",properties:{axis:\"" + (alongX ? "x" : "z") + "\"}}",
				alongX ? -0.75 : -0.18, 0, alongX ? -0.18 : -0.75, alongX ? 1.5 : 0.36, 0.36, alongX ? 0.36 : 1.5, 10, "", EXEC, "ct_logs"));
		}
		start.add(prop(c.x(), c.y() - 2.5, c.z() - 0.36, "\"minecraft:stripped_dark_oak_log\"",
			-0.11, 0, -0.11, 0.22, 2.5, 0.22, 10, "", EXEC, "ct_stake"));
		start.addAll(executioner(dies ? "Executioner.torch.dies" : "Executioner.torch.survives", "minecraft:torch", ex, c.z(), -90));
		at(0, start);
		outOfTheFloor(0, 4, "ct_logs", 0.6, 10);
		outOfTheFloor(0, 4, "ct_stake", 2.5, 14);
		at(4, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.6");
		// Once the stake is up behind them, they are tied to it: a rope round their chest and one round their legs,
		// each round the stake behind them too.
		List<String> rope = new ArrayList<>();
		for (double[] band : new double[][] {{1.18, 0.53}, {0.42, 0.28}}) {
			for (double[] bar : binding(band[0], band[1])) {
				rope.add(prop(c.x(), c.y(), c.z(), "\"minecraft:brown_wool\"", bar[0], bar[1], bar[2], bar[3], bar[4], bar[5], 0, "", EXEC, "ct_bound"));
			}
		}
		rope.add(in() + "playsound minecraft:item.lead.tied master @a " + centre(1) + " 1.5 0.8");
		at(19, rope);
		// The torch is raised while the bell tolls, then lowered to the logs (the pack's doing).
		at(STRIKE, in() + "playsound minecraft:item.flintandsteel.use master @a " + centre(0) + " 2 0.8");
		if (dies) {
			List<String> fire = new ArrayList<>();
			for (double[] log : logs) {
				fire.add(prop(c.x() + log[0], c.y() + 0.2, c.z() + log[1], "\"minecraft:fire\"",
					-0.4, 0, -0.4, 0.8, 1.0, 0.8, 0, "", EXEC, "ct_fire"));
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

	/** The stake behind the pyre's condemned: how far behind them it is, and half how thick. */
	private static final double STAKE_AT = -0.36;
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
	private void anvil(SeatView seat, boolean dies) {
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
					in() + "particle minecraft:electric_spark " + centre(1.8) + " 0.5 0.8 0.5 0.4 30 force");
			}
			at(STRIKE + 4, in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + centre(0) + " 2 0.9",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.6 1 0.6 0.15 60 force");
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
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.6 1 0.6 0.05 40 force");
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

	/**
	 * The gallows. They come up out of the floor standing on a stool, the noose round their neck, and the executioner
	 * kicks the stool away. They drop, kick, and hang still; or the rope snaps and they land on their feet.
	 */
	private void hanging(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.9;
		double stool = 0.6;
		double drop = 0.25;
		// The condemned faces south; the post is behind them and the executioner beside the stool, to the west.
		double ex = c.x() - 1.15;
		double ez = c.z() + 0.15;
		String rope = "\"minecraft:brown_wool\"";
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y() + stool + below, c.z()), 0, seat, dies ? BODY_HANG_DIES : BODY_HANG_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 4.0));
		// The post, and the beam that reaches from it over their head.
		double beam = 3.3;
		start.add(prop(c.x(), c.y() + below, c.z() - 1.0, "\"minecraft:dark_oak_log\"", -0.15, 0, -0.15, 0.3, beam + 0.3, 0.3, 20, "", EXEC, "ct_gallows"));
		start.add(prop(c.x(), c.y() + beam + below, c.z(), "\"minecraft:dark_oak_planks\"", -0.13, 0, -1.2, 0.26, 0.3, 1.35, 20, "", EXEC, "ct_gallows"));
		// The rope comes straight down from the beam, behind their head, to the noose's knot at the back of their neck
		// (and reaches far enough up into the beam to stay in it when they drop); the noose's loop goes round their neck,
		// under their chin.
		// (Each is placed at their neck, in the air: a display is drawn in the light of the block it is placed in, and
		// one placed at the floor would go black when it drops into it with them.)
		double neck = c.y() + stool + 1.4 + below;
		double ropeTop = beam + 0.28 - stool - 1.4;
		start.add(prop(c.x(), neck, c.z(), rope, -0.03, KNOT_TOP - 0.02, -NOOSE_KNOT - 0.03, 0.06, ropeTop - KNOT_TOP + 0.02, 0.06, 20, "", EXEC,
			"ct_gallows", "ct_rope"));
		for (double[] piece : NOOSE) {
			start.add(prop(c.x(), neck, c.z(), rope, piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 20, "", EXEC, "ct_gallows", "ct_noose"));
		}
		start.add(prop(c.x(), c.y() + below, c.z(), "{id:\"minecraft:barrel\",properties:{facing:\"up\"}}",
			-0.3, 0, -0.3, 0.6, stool, 0.6, 20, "", EXEC, "ct_gallows", "ct_stool"));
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
			reshape("ct_stool", 6, transform(1.4, stool, -0.3, aboutZ(-90), 0.6, stool, 0.6)));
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
				String place = num(c.x() - NOOSE_KNOT * Math.sin(turn)) + " ~ " + num(c.z() - NOOSE_KNOT + NOOSE_KNOT * Math.cos(turn)) + " " + num(yaw) + " 0";
				at(t, "execute as @e[tag=" + CONDEMNED + ",limit=1] at @s run tp @s " + place,
					"execute as @e[tag=ct_noose] at @s run tp @s " + place);
			}
		} else {
			// The rope snaps: a stub is left on the beam, the rest comes down with them, its end falling from the knot down
			// their back, and they land on their feet.
			survivorChest = 1.25;
			at(HANG_DROP, "kill @e[tag=ct_rope]",
				prop(c.x(), c.y() + 3.0, c.z(), rope, -0.03, 0, -NOOSE_KNOT - 0.03, 0.06, 0.55, 0.06, 20, "", EXEC, "ct_gallows"),
				prop(c.x(), c.y() + stool + 1.4, c.z(), rope, -0.03, -0.5, -0.21, 0.06, 0.46, 0.06, 4, "", EXEC, "ct_gallows", "ct_noose"),
				in() + "particle minecraft:block{block_state:\"minecraft:brown_wool\"} " + xyz(c.x(), c.y() + 2.7, c.z() - NOOSE_KNOT)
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
				in() + "particle minecraft:block{block_state:\"minecraft:brown_wool\"} " + centre(1.45) + " 0.12 0.06 0.12 0.05 12 force",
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
		double tall = 2.5;
		double floats = 0.3;
		double ex = c.x() + PUMP_HAND[0] - PUMP_REACH;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_DROWN_DIES : BODY_DROWN_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 3.1));
		start.add(prop(c.x(), c.y() - tall, c.z(), "\"minecraft:glass\"", -0.7, 0, -0.7, 1.4, tall, 1.4, 18, "", EXEC, "ct_tank", "ct_glass"));
		for (double[] corner : new double[][] {{-0.76, -0.76}, {0.66, -0.76}, {-0.76, 0.66}, {0.66, 0.66}}) {
			start.add(prop(c.x(), c.y() - tall, c.z(), "\"minecraft:iron_block\"", corner[0], 0, corner[1], 0.1, tall + 0.06, 0.1, 18, "", EXEC, "ct_tank"));
		}
		// The pump beside the tank: an iron column with a handle on top, and a copper pipe from it up the side of the
		// tank and over its rim, to a spout over the water. The executioner works the handle (the pack's doing: its hand
		// and the handle go up and down together).
		double pz = c.z() + PUMP_HAND[1];
		double px = c.x() + PUMP_HAND[0];
		for (double[] piece : new double[][] {{-0.1, 0, -0.1, 0.2, PUMP_TOP - 0.04, 0.2}, {-0.13, PUMP_TOP - 0.1, -0.13, 0.26, 0.12, 0.26}}) {
			start.add(prop(px, c.y() - tall, pz, "\"minecraft:iron_block\"", piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 18, "", EXEC,
				"ct_tank"));
		}
		for (double[] piece : new double[][] {{0.1, 0.92, -0.04, 0.16, 0.08, 0.08}, {0.18, 0.92, -0.04, 0.08, 1.78, 0.08},
			{0.18, 2.62, -0.04, 0.58, 0.08, 0.08}, {0.68, 2.44, -0.04, 0.08, 0.26, 0.08}}) {
			start.add(prop(px, c.y() - tall, pz, "\"minecraft:copper_block\"", piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 18, "",
				EXEC, "ct_tank"));
		}
		start.add(prop(px, c.y() - tall + PUMP_TOP, pz - 0.03, "\"minecraft:iron_block\"", pumpHandle(PUMP_DOWN), 18, EXEC, "ct_tank", PUMP_HANDLE));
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
		// The water: a pale blue block that grows upwards inside the glass.
		at(22, in() + "summon minecraft:block_display " + centre(0) + " {Tags:[" + tags(EXEC, "ct_tank", "ct_water") + "],teleport_duration:18,"
			+ "block_state:\"minecraft:light_blue_stained_glass\",transformation:" + water(0.02) + "}");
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
				reshape("ct_water", 7, "{left_rotation:" + NO_ROTATION + ",right_rotation:" + NO_ROTATION
					+ ",translation:[-1.7f,0.01f,-1.7f],scale:[3.4f,0.03f,3.4f]}"));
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
	 * floor, and down to 0.75. A handle 0.7 long from a pivot 1.19 up reaches those at 37.6 degrees up and 38.3 down.
	 */
	private static final double[] PUMP_HAND = {-0.96, 0.3125};
	private static final double PUMP_REACH = 1.04;
	private static final double PUMP_TOP = 1.19;
	private static final double PUMP_ARM = 0.7;
	private static final double PUMP_UP = 37.6;
	private static final double PUMP_DOWN = -38.3;
	private static final String PUMP_HANDLE = "ct_pump";

	/** The pump's handle, its end raised {@code degrees} (lowered, if negative), pointing west from its pivot. */
	private static String pumpHandle(double degrees) {
		// The box lies along x from the pivot; turned half round about z (and by the angle), it points west.
		return "{left_rotation:" + aboutZ(180 - degrees) + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + num(PUMP_ARM)
			+ "f,0.06f,0.06f]}";
	}

	/** The water in the tank, {@code deep} blocks deep. */
	private static String water(double deep) {
		return transform(-0.66, 0, -0.66, NO_ROTATION, 1.32, deep, 1.32);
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
	private void crucifixion(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.4;
		double lift = 0.45;
		double front = c.z() + 0.95;
		// The condemned faces south. The executioner stands in front of each nail in turn, its hammer arm in line with
		// it, and walks from one to the next.
		double[] stands = {c.x() - 1.3, c.x() + 0.6, c.x() - 0.35};
		String[] nails = {xyz(c.x() - 0.95, c.y() + lift + 1.3, c.z() + 0.1), xyz(c.x() + 0.95, c.y() + lift + 1.3, c.z() + 0.1),
			xyz(c.x(), c.y() + lift + 0.1, c.z() + 0.1)};
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_CROSS_DIES : BODY_CROSS_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 3.6));
		// The upright behind them, the bar behind their arms, and a rest under their feet.
		start.add(prop(c.x(), c.y() + below, c.z(), "\"minecraft:dark_oak_log\"", -0.15, 0, -0.42, 0.3, 3.2, 0.27, 20, "", EXEC, "ct_cross"));
		start.add(prop(c.x(), c.y() + lift + 1.14 + below, c.z(), "{id:\"minecraft:dark_oak_log\",properties:{axis:\"x\"}}",
			-1.15, 0, -0.44, 2.3, 0.28, 0.29, 20, "", EXEC, "ct_cross"));
		start.add(prop(c.x(), c.y() + lift - 0.1 + below, c.z(), "\"minecraft:dark_oak_planks\"", -0.2, 0, -0.16, 0.4, 0.1, 0.36, 20, "", EXEC, "ct_cross"));
		start.addAll(executioner(dies ? "Executioner.hammer.dies" : "Executioner.hammer.survives", "minecraft:mace", stands[0], front, 180));
		at(0, start);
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
					at(from + step, "execute as @e[tag=" + EXECUTIONER + ",limit=1] at @s run tp @s ~" + num((stands[i] - stands[i - 1]) / NAIL_WALK) + " ~ ~");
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
			at(RISE_FROM - 2, "kill @e[tag=ct_nail]", in() + "playsound minecraft:block.chain.break master @a " + centre(1) + " 1.2 1.6");
			for (int t = RISE_FROM; t < RISE_TO; t++) {
				at(t, nudge(CONDEMNED, -lift / (RISE_TO - RISE_FROM)));
			}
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
		executionerLeaves(END - 4, stands[2], front);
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
		return List.of(in() + "particle minecraft:totem_of_undying " + centre(1) + " 0.3 0.7 0.3 0.4 80 force",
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
		// On the clock tower everything happens up behind the seat, between its deck and its clock: everyone looks there
		// (the neighbours, close by, see the deck as well as the clock). The others happen in the seat.
		boolean tower = style == NightDeathStyle.CLOCK;
		String look = tower ? s.at(TOP_OUT, 0, 3.4) : s.at(0, 0, 1.0);
		stage.audience(delay, delay + NIGHT_END, seat.seatId(), look);
		List<String> start = new ArrayList<>(toSpectator(seat, tower ? s.at(-3.6, 1.6, 3.0) : s.at(-3.2, 1.8, 2.0), look));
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
		at(delay + NIGHT_END, "kill @e[tag=" + tag + "]");
		finish(delay + NIGHT_END + 1, seat);
	}

	/**
	 * A hooded reaper rises out of the ground behind the seat, raises a scythe and swings it. The player dies in
	 * their seat, and their soul rises out of the body.
	 */
	private void reaper(Spot s, SeatView seat, String tag, String body, int t0) {
		String reaper = tag + "_reaper";
		at(t0,
			figure(s.at(1.3, 0, -2), s.facingIn(), "reaper", CircleStage.REAPER_NAME, SCYTHE, NIGHT, tag, reaper),
			in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.3) + " 0.4 0.2 0.4 0.01 30 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(0, 0, 1) + " 1.5 0.5");
		// It rises out of the ground.
		drift(t0 + 2, reaper, 2.0, 20);
		for (int step = 1; step <= 10; step++) {
			at(t0 + step * 2, in() + "particle minecraft:soul " + s.at(1.3, 0, 0.1) + " 0.3 0.05 0.3 0.01 2 force");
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
		drift(t0 + 72, reaper, -2.2, 18);
		vanish(t0 + 90, reaper);
		at(t0 + 72, in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.6) + " 0.4 0.4 0.4 0.01 20 force");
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
	private static final double TOWER_HALF = 0.7;
	private static final double TOWER_DECK = 4.0;
	private static final double TOWER_DEPTH = 4.6;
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
		double[] hourHub = s.point(TOWER_OUT - TOWER_HALF - 0.05, 0, HUB_UP - TOWER_DEPTH);
		double[] minuteHub = s.point(TOWER_OUT - TOWER_HALF - 0.1, 0, HUB_UP - TOWER_DEPTH);
		List<String> start = new ArrayList<>();
		// Dark stone on a plinth, a cornice and a wooden deck on top, a pinnacle at each corner, and a soul lantern on each
		// of the two at the back. (x is to the right as seen from the middle of the circle, z towards it.)
		start.add(towerBlock(base, in, "\"minecraft:polished_blackstone\"", -0.85, 0, -0.85, 1.7, 0.3, 1.7, "", NIGHT, tag, tower));
		start.add(towerBlock(base, in, "\"minecraft:deepslate_bricks\"", -TOWER_HALF, 0.3, -TOWER_HALF, 2 * TOWER_HALF, 3.35, 2 * TOWER_HALF, "", NIGHT, tag, tower));
		start.add(towerBlock(base, in, "\"minecraft:polished_blackstone\"", -0.82, 3.65, -0.82, 1.64, 0.2, 1.64, "", NIGHT, tag, tower));
		start.add(towerBlock(base, in, "\"minecraft:dark_oak_planks\"", -0.8, 3.85, -0.8, 1.6, 0.15, 1.6, "", NIGHT, tag, tower));
		for (double[] corner : new double[][] {{-0.82, -0.82}, {0.62, -0.82}, {-0.82, 0.62}, {0.62, 0.62}}) {
			start.add(towerBlock(base, in, "\"minecraft:polished_blackstone\"", corner[0], TOWER_DECK, corner[1], 0.2, 0.5, 0.2, "", NIGHT, tag, tower));
		}
		for (double x : new double[] {-0.92, 0.52}) {
			start.add(towerBlock(base, in, "\"minecraft:soul_lantern\"", x, TOWER_DECK + 0.5, -0.92, 0.6, 0.6, 0.6, LIT, NIGHT, tag, tower));
		}
		// The clock: a gold frame, a quartz face with a mark at twelve, three, six and nine, the hour hand at four, the
		// minute hand at nine, and a gold hub over them.
		start.add(towerBlock(wall, in, "\"minecraft:gold_block\"", -0.66, -0.66, 0, 1.32, 1.32, 0.03, "", NIGHT, tag, tower));
		start.add(towerBlock(wall, in, "\"minecraft:smooth_quartz\"", -0.58, -0.58, 0, 1.16, 1.16, 0.05, "", NIGHT, tag, tower));
		for (double[] mark : new double[][] {{-0.025, 0.4, 0.05, 0.14}, {-0.025, -0.54, 0.05, 0.14}, {0.4, -0.025, 0.14, 0.05}, {-0.54, -0.025, 0.14, 0.05}}) {
			start.add(towerBlock(wall, in, "\"minecraft:black_concrete\"", mark[0], mark[1], 0.05, mark[2], mark[3], 0.012, "", NIGHT, tag, tower));
		}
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
	 * The angel blesses them and rises away.
	 */
	void revive(SeatView seat) {
		Spot s = spot(seat);
		if (s == null || !stage.settings().executionAnimation()) {
			return;
		}
		String tag = REVIVE + "_" + seat.seatId();
		String angel = tag + "_angel";
		String soul = tag + "_soul";
		String body = tag + "_body";
		String light = tag + "_light";
		double[] foot = s.point(0, 0, 0);
		double[] beside = s.point(0.5, 1.3, 6.5);
		float in = s.facingIn();
		stage.audience(0, REVIVE_END, seat.seatId(), s.at(0, 0, 1.0));
		List<String> start = new ArrayList<>(toSpectator(seat, s.at(-3.9, -1.6, 2.4), s.at(0.2, 0.5, 1.4)));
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
		at(REVIVE_END, "kill @e[tag=" + tag + "]");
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
			+ "hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:[" + num(yaw) + "f,0f]}";
	}

	/**
	 * The condemned's name, floating over the middle of the circle while they are executed. (The stand-in's own name
	 * is its clip's, and isn't shown.)
	 */
	private String nameOver(SeatView seat, double height) {
		nameHeight = height;
		String name = seat.name() == null ? "" : seat.name().replace("\\", "\\\\").replace("\"", "\\\"");
		return in() + "summon minecraft:text_display " + centre(height) + " {Tags:[" + tags(EXEC, NAME) + "],billboard:\"center\","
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
			+ num(yaw) + "f,0f]" + (item == null ? "" : ",equipment:{mainhand:" + item + "}") + "}";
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
		return in() + "summon minecraft:item_display " + pos + " {Tags:[" + tags(tags) + "],item_display:\"fixed\",item:" + headItem(seat.name())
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
			+ "Rotation:[" + num(yaw) + "f,0f]}";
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
		return prop(x, y, z, "\"minecraft:gray_concrete_powder\"", -0.45, 0, -0.45, 0.9, 0.12, 0.9, 0, "", EXEC, "ct_ash");
	}

	/**
	 * Puts the player in spectator mode for the show, at {@code eye} (where their feet go: their eyes are 1.62 above)
	 * looking at {@code lookAt}. Their game mode is remembered with a tag, so {@link #fromSpectator} can give it back.
	 * Nothing for an offline player.
	 */
	private List<String> toSpectator(SeatView seat, String eye, String lookAt) {
		if (seat.player() == null) {
			return List.of();
		}
		String player = "execute as " + seat.player() + " ";
		List<String> out = new ArrayList<>();
		out.add(player + "run ride @s dismount");
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode);
		}
		out.add(player + "unless entity @s[gamemode=spectator] run gamemode spectator @s");
		out.add(player + "in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s " + eye + " facing " + lookAt);
		return out;
	}

	/**
	 * "tp ... facing" turns someone to look at a point from wherever the command is anchored, and that is their feet
	 * unless the command says otherwise: they would look over the point, 1.62 blocks too high. From their eyes, they
	 * look at it.
	 */
	static final String LOOK_FROM_EYES = "anchored eyes ";
	/** How high over the floor someone watching a show is put, behind their seat (their feet). */
	static final double AUDIENCE_UP = 1.4;

	/**
	 * For someone in a show's audience: spectator mode, lifted up behind their own seat and looking at
	 * {@code lookAt}, so they don't sit inside their own stand-in. High enough to see over the back of their chair and
	 * their stand-in's head (their eyes are {@link #AUDIENCE_UP} plus 1.62 over the floor). Someone who is watching
	 * already (a spectator from the show before) is left where they have flown to.
	 */
	List<String> toAudience(SeatView seat, String lookAt) {
		Spot s = spot(seat);
		if (s == null || seat.player() == null) {
			return List.of();
		}
		String player = "execute as " + seat.player() + " ";
		List<String> out = new ArrayList<>();
		out.add(player + "unless entity @s[gamemode=spectator] run ride @s dismount");
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode);
		}
		out.add(player + "unless entity @s[gamemode=spectator] in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s "
			+ s.at(1.8, 0, AUDIENCE_UP) + " facing " + lookAt);
		out.add(player + "unless entity @s[gamemode=spectator] run gamemode spectator @s");
		return out;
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
	/** How high over the floor "Good wins" / "Evil wins" floats. */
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
	/** How long "The game is over" stays on everyone's screen, and who won: less than other words, for what they would hide. */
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
	/** A token's back is its face, darkened; its mark and its icon are drawn this far in front of the face (never in it). */
	private static final String TOKEN_BACK = "#4a4060";
	private static final double TOKEN_FRONT = 0.03;
	/** Edge on, a token is this wide (not nothing: a display can't be squeezed to nothing and come back). */
	private static final double TOKEN_EDGE = 0.03;
	/** How high over the middle of the circle the audience of the reveal first looks: about as high as the tokens. */
	static final double AUDIENCE_LOOKS_AT = 3.6;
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
		// They look a little up, over the middle: at the tokens, their own (just before them) and everyone else's.
		stage.audience(0, -1, -1, centre(AUDIENCE_LOOKS_AT));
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
		// It ends high over the circle, so it never hides a chair, a token or a reveal from anyone sitting or flying round.
		start.add(in() + "summon minecraft:text_display " + xyz(overTheBook(0.4)) + " {Tags:[" + tags(ENDING, banner) + "],billboard:\"center\",shadow:1b,"
			+ "background:0,brightness:{sky:15,block:15},teleport_duration:14,transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2)
			+ ",text:{text:\"" + (goodWon ? "Good wins" : "Evil wins") + "\",color:\"" + (goodWon ? "aqua" : "red") + "\",bold:true}}");
		start.add(in() + "playsound minecraft:" + (goodWon ? "ui.toast.challenge_complete" : "entity.wither.spawn") + " master @a " + centre(0) + " 3 "
			+ (goodWon ? "1" : "0.7"));
		start.add(in() + "particle minecraft:enchant " + xyz(overTheBook(1.2)) + " 0.6 0.5 0.7 1.4 150 force");
		if (!goodWon) {
			start.add("execute as @e[tag=" + BOOK + "_e_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}");
			start.add("execute as @e[tag=" + BOOK + "_w_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}");
		}
		at(0, start);
		at(1, "execute as @e[tag=" + banner + "] run tp @s " + centre(BANNER_HEIGHT));
		at(2, reshape(banner, 16, transform(0, 0, 0, NO_ROTATION, 2.6, 2.6, 2.6)));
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
		busyUntil = stage.now() + shut + BOOK_OPEN_TICKS;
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
			stage.seatAfter(tick, seat);
		}
	}

	// ================================================================ commands

	private Settings.Circle circle() {
		return stage.settings().circle();
	}

	private String in() {
		return stage.in();
	}

	private void at(int tick, String... commands) {
		stage.schedule(tick, List.of(commands));
	}

	private void at(int tick, List<String> commands) {
		stage.schedule(tick, commands);
	}

	/** The centre of the circle, {@code up} blocks above the floor, as "x y z". */
	private String centre(double up) {
		Settings.Circle c = circle();
		return xyz(c.x(), c.y() + up, c.z());
	}

	private static String xyz(double x, double y, double z) {
		return num(x) + " " + num(y) + " " + num(z);
	}

	private static String xyz(double[] p) {
		return xyz(p[0], p[1], p[2]);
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
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "],teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transform(tx, ty, tz, NO_ROTATION, sx, sy, sz) + extra + "}";
	}

	/** A block display placed at (x, y, z), its block put inside it by a whole transformation (turned, say). */
	private String prop(double x, double y, double z, String block, String transformation, int teleportTicks, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "],teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transformation + "}";
	}

	/** How far a figure's right hand is from its middle, to its right: the player model's shoulder (5 pixels). */
	private static final double RIGHT_HAND = 0.3125;
	/**
	 * The guillotine's pull rope: how far north of the middle it hangs (where the executioner's raised hand is), and how
	 * far below the top beam its end is when the executioner reaches up for it, pulls it down, and yanks a jammed one
	 * back up a little: where the pack's clip has the hand (an arm 12 pixels long from a shoulder 22 up, at -2.6, -0.7
	 * and -1.7 radians).
	 */
	private static final double PULL_AT = -1.12;
	private static final double PULL_REACHED = 1.28;
	private static final double PULL_PULLED = 2.5;
	private static final double PULL_YANKED = 1.83;
	private static final String PULL_ROPE = "ct_pull";

	/** The guillotine's pull rope, hanging {@code down} blocks from under the top beam. */
	private static String pullRope(double down) {
		return transform(-0.03, -down, -0.03, NO_ROTATION, 0.06, down + 0.05, 0.06);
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

	/** As above, with these tags; the last is the pool's own. */
	private void pool(int tick, double x, double y, double z, double size, int ticks, String... tags) {
		at(tick, in() + "summon minecraft:block_display " + xyz(x, y + 0.012, z) + " {Tags:[" + tags(tags)
			+ "],block_state:\"minecraft:red_concrete\",transformation:" + transform(-0.1, 0, -0.1, NO_ROTATION, 0.2, 0.02, 0.2) + "}");
		at(tick + 2, reshape(tags[tags.length - 1], ticks, transform(-size / 2, 0, -size / 2, NO_ROTATION, size, 0.02, size)));
	}

	/**
	 * Removes figures without a death scene: they are whisked far overhead first, so nobody sees them fall over
	 * and puff into smoke, and there they die at once (their dying is set to its last moment).
	 */
	private void vanish(int tick, String tag) {
		at(tick, "execute as @e[tag=" + tag + "] run ride @s dismount", "execute as @e[tag=" + tag + "] at @s run tp @s ~ ~300 ~");
		at(tick + 1, "execute as @e[tag=" + tag + "] run data merge entity @s {DeathTime:19s}", "kill @e[tag=" + tag + "]");
	}
}
