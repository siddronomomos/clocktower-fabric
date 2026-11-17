package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
	/** How long a revival takes. */
	static final int REVIVE_END = 104;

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
		at(AFTERMATH, dies ? soulFire() : totem());
		// Whatever is left of the stand-in goes quietly, then every prop.
		vanish(END - 3, CONDEMNED);
		at(END, "kill @e[tag=" + EXEC + "]");
		at(END, clock(true));
		finish(END + 1, seat);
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
		glide(3, "ct_block", 0.5, 10);
		at(3, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		// They kneel at the block (the pack bends them over it as they go down).
		for (int t = KNEEL_FROM; t < KNEEL_TO; t++) {
			at(t, nudge(CONDEMNED, -KNEEL_DEPTH / (KNEEL_TO - KNEEL_FROM)));
		}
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
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			for (int t = RISE_FROM; t < RISE_TO; t++) {
				at(t, nudge(CONDEMNED, KNEEL_DEPTH / (RISE_TO - RISE_FROM)));
			}
		}
		glide(LEAVE, "ct_block", -0.6, 12);
		executionerLeaves(END - 4, ex, ez);
	}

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
		start.add(standIn(xyz(c.x() - 0.33, c.y() + 0.325 + below, c.z()), -90, seat, dies ? BODY_GUILLOTINE_DIES : BODY_GUILLOTINE_SURVIVES, EXEC, CONDEMNED)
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
		// The plank they lie on, west of the blade, and the lunette that holds their head, east of it.
		start.add(prop(c.x() - 1.55, c.y() + below, c.z(), "\"minecraft:dark_oak_planks\"",
			0, 0, -0.33, 1.55, 0.5, 0.66, 20, "", EXEC, "ct_frame"));
		start.add(prop(c.x(), c.y() + 0.3 + below, c.z(), "{id:\"minecraft:barrel\",properties:{facing:\"east\",open:\"true\"}}",
			0, 0, -0.31, 0.58, 0.62, 0.62, 20, "", EXEC, "ct_frame"));
		start.addAll(executioner("Executioner.rope", "minecraft:lead", c.x(), ez, 0));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		glide(2 + BODY_LAG, "ct_frame", -below, 20);
		glide(2 + BODY_LAG, "ct_blade", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		at(24, in() + "playsound minecraft:block.chain.place master @a " + centre(0) + " 2 0.7");
		// The executioner reaches up for the rope while the bell tolls, and pulls (the pack's doing).
		at(STRIKE, in() + "playsound minecraft:block.chain.break master @a " + centre(0) + " 2 0.8");
		if (dies) {
			glide(STRIKE + 1, "ct_blade", -2.28, 3);
			String mouth = xyz(c.x() + 0.7, c.y() + 0.6, c.z());
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 1.5 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.7",
				blood(mouth, 50), gore(mouth, 16),
				// Their head drops out of the lunette...
				head(xyz(c.x() + 0.86, c.y() + 0.25, c.z()), seat, transform(0, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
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
			glide(STRIKE + 1, "ct_blade", -0.6, 3);
			at(STRIKE + 4, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.6");
		}
		// The guillotine sinks back into the floor, and takes the body with it.
		glide(LEAVE + BODY_LAG, "ct_frame", below, 20);
		glide(LEAVE + BODY_LAG, "ct_blade", below - 3, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		for (int i = 0; i < 20; i++) {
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
		start.add(standIn(centre(0), 0, seat, null, EXEC, CONDEMNED));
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
		start.addAll(executioner("Executioner.torch", "minecraft:torch", ex, c.z(), -90));
		at(0, start);
		glide(4, "ct_logs", 0.6, 10);
		glide(4, "ct_stake", 2.5, 14);
		at(4, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.6");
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
			at(STRIKE + 20, "kill @e[tag=" + NAME + "]");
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
			at(STRIKE + 3, in() + "particle minecraft:cloud " + centre(0.4) + " 0.6 0.2 0.6 0.02 40 force",
				in() + "particle minecraft:falling_water " + centre(3) + " 0.8 0.2 0.8 0 60 force",
				in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0) + " 2 1");
		}
		glide(LEAVE, "ct_logs", -3, 20);
		glide(LEAVE, "ct_stake", -3, 20);
		executionerLeaves(END - 4, ex, c.z());
	}

	/**
	 * The anvil. It appears high above, creeps down with each toll, and falls: the condemned is flattened under it,
	 * and it lifts again to show what is left; or it stops just above their head while they duck, and floats away.
	 */
	private void anvil(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		at(0, standIn(centre(0), 0, seat, null, EXEC, CONDEMNED), nameOver(seat, NAME_HEIGHT),
			prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:anvil\",properties:{facing:\"north\"}}",
				-0.5, 0, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil"));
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
			glide(STRIKE, "ct_anvil", -4.84, 3);
			// Flattened: only a pancake with their face on it is left under the anvil.
			vanish(STRIKE + 2, CONDEMNED);
			at(STRIKE + 3, head(xyz(c.x(), c.y() + 0.08, c.z()), seat, FACE_UP_PANCAKE, EXEC, "ct_head"),
				in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 2 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.6",
				in() + "particle minecraft:cloud " + centre(0.2) + " 0.7 0.1 0.7 0.05 30 force",
				blood(centre(0.3), 60), gore(centre(0.3), 20));
			pool(STRIKE + 4, EXEC, "ct_pool", c.x(), c.y(), c.z(), 2.0, 30);
			// The anvil lifts again, slowly, to show what is left of them; then it floats away.
			glide(STRIKE + 16, "ct_anvil", 1.7, 14);
			at(STRIKE + 16, in() + "playsound minecraft:block.chain.step master @a " + centre(1) + " 2 0.5");
			glide(LEAVE, "ct_anvil", 14, 20);
		} else {
			// It stops just above their head, then floats away.
			glide(STRIKE, "ct_anvil", -2.8, 4);
			at(STRIKE, pose(CONDEMNED, "crouching"));
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.place master @a " + centre(2) + " 2 1.4");
			glide(112, "ct_anvil", 14, 30);
			at(112, pose(CONDEMNED, "standing"));
		}
	}

	/**
	 * Judgement. A column of light comes down around the condemned and lifts them off the ground. Thunder: for a
	 * moment their bones show through, then only charred bones hang there, fall, and crumble to ash; or the light
	 * sets them down again, unharmed.
	 */
	private void judgement(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		String hidden = xyz(c.x(), c.y() + 120, c.z());
		String lifted = xyz(c.x(), c.y() + 1.0, c.z());
		at(0, standIn(centre(0), 0, seat, null, EXEC, CONDEMNED), nameOver(seat, NAME_HEIGHT),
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
			at(0, bones(hidden, 0, false));
			at(STRIKE, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + centre(0) + " 2 0.8");
			// Their bones show through the flash, twice, and then bones are all that is left.
			for (int flash = 0; flash < 5; flash++) {
				boolean showBones = flash % 2 == 0;
				at(STRIKE + flash * 2,
					in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + (showBones ? hidden : lifted),
					in() + "tp @e[tag=ct_bones,limit=1] " + (showBones ? lifted : hidden),
					in() + "particle minecraft:electric_spark " + centre(1.8) + " 0.5 0.8 0.5 0.4 30 force");
			}
			at(STRIKE + 4, in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + centre(0) + " 2 0.9",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.6 1 0.6 0.15 60 force");
			at(STRIKE + 10, "kill @e[tag=" + CONDEMNED + "]", "kill @e[tag=" + NAME + "]");
			// The bones fall, and crumble to ash.
			at(STRIKE + 20, in() + "tp @e[tag=ct_bones,limit=1] " + centre(0));
			crumble(STRIKE + 30);
		} else {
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
		start.add(prop(c.x(), c.y() + below, c.z() - 1.0, "\"minecraft:dark_oak_log\"", -0.15, 0, -0.15, 0.3, 3.6, 0.3, 20, "", EXEC, "ct_gallows"));
		start.add(prop(c.x(), c.y() + 3.3 + below, c.z(), "\"minecraft:dark_oak_planks\"", -0.13, 0, -1.2, 0.26, 0.3, 1.35, 20, "", EXEC, "ct_gallows"));
		// The rope comes down behind their head to the noose round their neck.
		start.add(prop(c.x(), c.y() + stool + 1.42 + below, c.z(), rope, -0.03, 0, -0.3, 0.06, 1.55, 0.06, 20, "", EXEC, "ct_gallows", "ct_rope"));
		start.add(prop(c.x(), c.y() + stool + 1.38 + below, c.z(), rope, -0.27, 0, -0.27, 0.54, 0.07, 0.54, 20, "", EXEC, "ct_gallows", "ct_noose"));
		start.add(prop(c.x(), c.y() + below, c.z(), "{id:\"minecraft:barrel\",properties:{facing:\"up\"}}",
			-0.3, 0, -0.3, 0.6, stool, 0.6, 20, "", EXEC, "ct_gallows", "ct_stool"));
		start.addAll(executioner("Executioner.kick", null, ex, ez, -90));
		at(0, start);
		for (int i = 0; i < 20; i++) {
			at(2 + i, nudge(CONDEMNED, -below / 20));
		}
		glide(2 + BODY_LAG, "ct_gallows", -below, 20);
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
		} else {
			// The rope snaps: a stub is left on the beam, the rest comes down with them, and they land on their feet.
			at(HANG_DROP, "kill @e[tag=ct_rope]",
				prop(c.x(), c.y() + 3.0, c.z(), rope, -0.03, 0, -0.3, 0.06, 0.6, 0.06, 20, "", EXEC, "ct_gallows"),
				prop(c.x(), c.y() + stool + 1.42, c.z(), rope, -0.03, 0, -0.3, 0.06, 0.45, 0.06, 4, "", EXEC, "ct_gallows", "ct_noose"),
				in() + "particle minecraft:block{block_state:\"minecraft:brown_wool\"} " + centre(2.7) + " 0.05 0.3 0.05 0.05 20 force",
				in() + "playsound minecraft:item.lead.break master @a " + centre(2) + " 2 0.7",
				in() + "playsound minecraft:item.shield.block master @a " + centre(2) + " 1.5 1.2");
			for (int i = 0; i < 4; i++) {
				at(HANG_DROP + i, nudge(CONDEMNED, -stool / 4));
			}
			glide(HANG_DROP + BODY_LAG, "ct_noose", -stool, 4);
			at(HANG_DROP + 5, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 2 0.9");
		}
		// The gallows sinks back into the floor, and takes the body with it.
		glide(LEAVE + BODY_LAG, "ct_gallows", below, 20);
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
		double ex = c.x() - 1.7;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, dies ? BODY_DROWN_DIES : BODY_DROWN_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 3.1));
		start.add(prop(c.x(), c.y() - tall, c.z(), "\"minecraft:glass\"", -0.7, 0, -0.7, 1.4, tall, 1.4, 18, "", EXEC, "ct_tank", "ct_glass"));
		for (double[] corner : new double[][] {{-0.76, -0.76}, {0.66, -0.76}, {-0.76, 0.66}, {0.66, 0.66}}) {
			start.add(prop(c.x(), c.y() - tall, c.z(), "\"minecraft:iron_block\"", corner[0], 0, corner[1], 0.1, tall + 0.06, 0.1, 18, "", EXEC, "ct_tank"));
		}
		start.addAll(executioner("Executioner.pump", "minecraft:bucket", ex, c.z(), -90));
		at(0, start);
		glide(3, "ct_tank", tall, 18);
		at(3, in() + "playsound minecraft:block.copper.place master @a " + centre(0) + " 2 0.5");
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
		glide(LEAVE + BODY_LAG, "ct_tank", -(tall + 0.4), 18);
		at(LEAVE, in() + "playsound minecraft:block.copper.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, c.z());
	}

	/** The water in the tank, {@code deep} blocks deep. */
	private static String water(double deep) {
		return transform(-0.66, 0, -0.66, NO_ROTATION, 1.32, deep, 1.32);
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
		glide(2 + BODY_LAG, "ct_cross", -below, 20);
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
			at(tolls[i], hurt(CONDEMNED), blood(nails[i], 14),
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
			// The hammer is stopped half way, and they are let down.
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			for (int t = RISE_FROM; t < RISE_TO; t++) {
				at(t, nudge(CONDEMNED, -lift / (RISE_TO - RISE_FROM)));
			}
		}
		// The cross sinks back into the floor, and takes the body with it.
		glide(LEAVE + BODY_LAG, "ct_cross", below, 20);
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
		stage.audience(delay, delay + NIGHT_END, seat.seatId(), s.at(0, 0, 1.0));
		List<String> start = new ArrayList<>(toSpectator(seat, s.at(-3.2, 1.8, 2.0), s.at(0, 0, 1.0)));
		start.add(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, null, NIGHT, tag, body));
		start.add("ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat));
		at(delay, start);
		switch (style) {
			case REAPER -> reaper(s, seat, tag, body, delay);
			case CROWS -> crows(s, tag, body, delay);
			case GHOST -> ghost(s, seat, tag, body, delay);
			case CANDLE -> candle(s, tag, body, delay);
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
		// The scythe goes up, and comes down through the player (the pack's doing).
		at(t0 + 48, in() + "playsound minecraft:entity.player.attack.sweep master @a " + s.at(0, 0, 1) + " 2 0.5");
		at(t0 + 50, hurt(body),
			in() + "particle minecraft:sweep_attack " + s.at(0.3, 0, 1.2) + " 0.2 0.2 0.2 0 2 force",
			in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 0.7");
		// They die in their seat...
		at(t0 + 53, "kill @e[tag=" + body + "]", in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// ...and their soul leaves the body.
		String soul = tag + "_soul";
		at(t0 + 56, soul(s.at(0, 0, 0.3), s.facingIn(), seat, NIGHT, tag, soul),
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
			at(t0 + 52, fly(tag + "_crow" + i, p, CircleStage.yawToward(s.x() - p[0], s.z() - p[2]), 40));
		}
		// They peck: once, twice, and the third time the player dies in their seat.
		for (int peck = 0; peck < 3; peck++) {
			at(t0 + 53 + peck * 3, hurt(body),
				in() + "particle minecraft:squid_ink " + s.at(0, 0, 1.3) + " 0.3 0.3 0.3 0.02 10 force",
				in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 " + num(0.8 - peck * 0.08),
				peck == 0 ? in() + "playsound minecraft:entity.phantom.bite master @a " + s.at(0, 0, 1) + " 1.5 0.7"
					: in() + "playsound minecraft:entity.parrot.hurt master @a " + s.at(0, 0, 1) + " 1.5 0.5",
				blood(s.at(0, 0, 1.2), 12));
		}
		at(t0 + 61, "kill @e[tag=" + body + "]", in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// And away, up and out.
		for (int step = 1; step <= 20; step++) {
			List<String> list = new ArrayList<>();
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows;
				list.add(fly(tag + "_crow" + i, s.point(Math.cos(a) * 0.4 + step * 0.35, Math.sin(a) * (0.4 + step * 0.15), 1.3 + step * 0.4),
					s.facingIn() + 180, -30));
			}
			at(t0 + 62 + step, list);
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
		at(t0 + 10, slump(s, body), in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.7");
		at(t0 + 16, soul(s.at(0, 0, 0.2), s.facingIn(), seat, NIGHT, tag, ghost),
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 2) + " 2 1.2");
		drift(t0 + 18, ghost, 4.6, 52);
		for (int t = 0; t <= 60; t += 4) {
			double up = 1 + 4.5 * Math.min(1, t / 60.0);
			at(t0 + 14 + t, in() + "particle minecraft:end_rod " + s.at(0, 0, up) + " 0.2 0.4 0.2 0.01 4 force",
				in() + "particle minecraft:soul " + s.at(0, 0, up - 0.5) + " 0.25 0.3 0.25 0.01 2 force",
				in() + "particle minecraft:white_ash " + s.at(0, 0, up) + " 0.4 1 0.4 0 10 force");
		}
		at(t0 + 72, in() + "particle minecraft:cloud " + s.at(0, 0, 5.8) + " 0.3 0.4 0.3 0.02 20 force",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 5) + " 1.5 1.4");
		vanish(t0 + 72, ghost);
	}

	/**
	 * A tall candle burns on the floor in front of the seat, gutters and goes out; as it does, the player slumps out
	 * of their seat, dead, and its smoke drifts up.
	 */
	private void candle(Spot s, String tag, String body, int t0) {
		String candle = tag + "_candle";
		double[] at = s.point(-1.0, 0.7, 0);
		// A candle block is small: this one is drawn 2.5 times its size, its flame just above the top.
		String flame = s.at(-1.0, 0.7, 1.0);
		at(t0, prop(at[0], at[1], at[2], "{id:\"minecraft:white_candle\",properties:{candles:\"1\",lit:\"true\"}}",
				-1.25, 0, -1.25, 2.5, 2.5, 2.5, 0, LIT, NIGHT, tag, candle),
			in() + "playsound minecraft:block.candle.place master @a " + flame + " 1 1");
		for (int t = 2; t < 60; t += 3) {
			// Steady at first, then it gutters.
			boolean gutter = t > 40 && t % 2 == 0;
			if (!gutter) {
				at(t0 + t, in() + "particle minecraft:flame " + flame + " 0.01 0.02 0.01 0.002 1 force");
			}
		}
		at(t0 + 20, in() + "playsound minecraft:block.candle.ambient master @a " + flame + " 1 0.8");
		at(t0 + 62,
			only(candle) + "data merge entity @s {block_state:{id:\"minecraft:white_candle\",properties:{candles:\"1\",lit:\"false\"}}}",
			in() + "playsound minecraft:block.candle.extinguish master @a " + flame + " 2 0.8",
			in() + "particle minecraft:smoke " + flame + " 0.02 0.05 0.02 0.01 10 force",
			// Their life goes out with it.
			slump(s, body), in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.7",
			in() + "particle minecraft:soul " + s.at(-0.8, 0, 0.6) + " 0.3 0.2 0.3 0.02 16 force");
		for (int t = 66; t < 88; t += 4) {
			at(t0 + t, in() + "particle minecraft:smoke " + s.at(-1.0, 0.7, 1.1 + (t - 66) * 0.05) + " 0.02 0.1 0.02 0.005 2 force");
		}
	}

	/** The stand-in slumps out of its seat towards the centre and lies face down on the floor. */
	private String slump(Spot s, String body) {
		return only(body) + "ride @s dismount\n"
			+ in() + "tp @e[tag=" + body + ",limit=1] " + s.at(-0.9, 0, 0) + " " + num(s.facingIn()) + " 0\n"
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
		at(18, soul(s.at(0, 0, 5.3), in, seat, REVIVE, tag, soul),
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 3) + " 2 0.8");
		drift(20, soul, -5.0, 38);
		// A burst of light, and they sit there again, alive.
		vanish(59, soul);
		at(60, standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), in, seat, null, REVIVE, tag, body),
			"ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat),
			in() + "particle minecraft:totem_of_undying " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.45 90 force",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.2 0.5 0.2 0.12 40 force",
			in() + "playsound minecraft:item.totem.use master @a " + s.at(0, 0, 1) + " 1.5 1.1");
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
	 * The player's soul: their own body model again, afloat (the pack's doing). The mod draws a figure of this name
	 * see-through on each player's computer.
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
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(EXEC, "ct_bones") + "],profile:{texture:\"clocktower:entity/figure/bones\","
			+ "model:\"wide\"},CustomName:\"" + BONES_NAME + "\",hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,"
			+ (burning ? "HasVisualFire:1b," : "") + "Rotation:[" + num(yaw) + "f,0f]}";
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
	 * Puts the player in spectator mode for the show, at {@code eye} looking at {@code lookAt}. Their game mode is
	 * remembered with a tag, so {@link #fromSpectator} can give it back. Nothing for an offline player.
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
		out.add(player + "in " + circle().dimension() + " run tp @s " + eye + " facing " + lookAt);
		return out;
	}

	/**
	 * For someone in a show's audience: spectator mode, lifted up behind their own seat and looking at
	 * {@code lookAt}, so they don't sit inside their own stand-in. Someone who is watching already (a spectator from
	 * the show before) is left where they have flown to.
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
		out.add(player + "unless entity @s[gamemode=spectator] in " + circle().dimension() + " run tp @s " + s.at(1.8, 0, 1.0) + " facing " + lookAt);
		out.add(player + "unless entity @s[gamemode=spectator] run gamemode spectator @s");
		return out;
	}

	/** The stand-in that sits in a seat while its player watches a show: their own body model, on their cushion. */
	List<String> standInFor(SeatView seat) {
		Spot s = spot(seat);
		if (s == null) {
			return List.of();
		}
		String tag = CircleStage.standInTag(seat.seatId());
		return List.of(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, null, STAND_IN, tag),
			"ride @e[tag=" + tag + ",limit=1] mount " + seatOf(seat));
	}

	// ================================================================ the end of the game

	/** Every stand-in of an audience carries this tag. */
	static final String STAND_IN = "ct_standin";
	/** What the end of the game puts in the world: the winner over the centre, and what each reveal adds. */
	static final String ENDING = "ct_ending";
	/** How high over the floor "Good wins" / "Evil wins" floats. */
	static final double BANNER_HEIGHT = 5.2;
	/** A reveal's light and sparks last this long; the character's name stays over the seat. */
	static final int REVEAL_TICKS = 50;
	/** The stand-ins of the revealed glow in their side's colour: a glow takes the colour of its team. */
	private static final String GOOD_TEAM = "ct_good";
	private static final String EVIL_TEAM = "ct_evil";

	/**
	 * The game is over. Everyone becomes a spectator, with a stand-in in each seat, until the game is closed; the
	 * clock goes; the winner's name grows over the middle of the circle: for good with bells and fireworks, for
	 * evil with smoke, soul fire and thunder.
	 */
	void gameOver(boolean goodWon) {
		Settings.Circle c = circle();
		if (!c.placed() || !stage.built()) {
			return;
		}
		stage.audience(0, -1, -1, centre(2.5));
		String banner = ENDING + "_banner";
		List<String> start = new ArrayList<>(clock(false));
		start.add("team add " + GOOD_TEAM);
		start.add("team modify " + GOOD_TEAM + " color blue");
		start.add("team add " + EVIL_TEAM);
		start.add("team modify " + EVIL_TEAM + " color red");
		// High over the circle, so it never hides a chair or a reveal from anyone sitting or flying round.
		start.add(in() + "summon minecraft:text_display " + centre(BANNER_HEIGHT) + " {Tags:[" + tags(ENDING, banner) + "],billboard:\"center\",shadow:1b,"
			+ "background:0,brightness:{sky:15,block:15},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2)
			+ ",text:{text:\"" + (goodWon ? "Good wins" : "Evil wins") + "\",color:\"" + (goodWon ? "aqua" : "red") + "\",bold:true}}");
		start.add(in() + "playsound minecraft:" + (goodWon ? "ui.toast.challenge_complete" : "entity.wither.spawn") + " master @a " + centre(0) + " 3 "
			+ (goodWon ? "1" : "0.7"));
		at(0, start);
		at(2, reshape(banner, 16, transform(0, 0, 0, NO_ROTATION, 2.6, 2.6, 2.6)));
		for (int i = 0; i < 9; i++) {
			int t = 6 + i * 11;
			// Bursts round the centre, a different place each time.
			double angle = i * 2.4;
			String where = xyz(c.x() + Math.cos(angle) * 2.6, c.y() + 3.5 + (i % 3) * 0.9, c.z() + Math.sin(angle) * 2.6);
			if (goodWon) {
				at(t, in() + "playsound minecraft:entity.firework_rocket.launch master @a " + where + " 2 1");
				at(t + 5, in() + "particle minecraft:firework " + where + " 0.1 0.1 0.1 0.22 70 force",
					in() + "particle minecraft:end_rod " + where + " 0.2 0.2 0.2 0.12 25 force",
					in() + "playsound minecraft:entity.firework_rocket." + (i % 2 == 0 ? "large_blast" : "twinkle") + " master @a " + where + " 3 1");
			} else {
				at(t, in() + "particle minecraft:soul_fire_flame " + where + " 0.5 0.6 0.5 0.04 50 force",
					in() + "particle minecraft:large_smoke " + where + " 0.6 0.6 0.6 0.02 30 force");
				if (i % 3 == 0) {
					at(t, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + where + " 2 0.7");
				}
			}
		}
		at(20, goodWon ? totem().getFirst() : in() + "particle minecraft:smoke " + centre(0.3) + " 2.5 0.2 2.5 0.01 200 force");
	}

	/**
	 * After the game: a player's character is shown to everyone at their seat. A beam of their side's colour comes
	 * down on them, their stand-in glows in it, sparks fly, and the character's name rises over the seat, where it
	 * stays. The Demon gets the loudest entrance.
	 */
	void reveal(SeatView seat, String character, String type, boolean good, int delay) {
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = ENDING + "_s" + seat.seatId();
		String beam = tag + "_beam";
		String name = tag + "_name";
		double[] foot = s.point(0, 0, 0);
		boolean demon = "demon".equals(type);
		String text = character == null ? "" : character.replace("\\", "\\\\").replace("\"", "\\\"");
		List<String> start = new ArrayList<>();
		start.add(prop(foot[0], foot[1] + 12, foot[2], good ? "\"minecraft:light_blue_stained_glass\"" : "\"minecraft:red_stained_glass\"",
			-0.45, 0, -0.45, 0.9, 12, 0.9, 8, LIT, ENDING, tag, beam));
		start.add(in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 " + (good ? "1.4" : "0.7"));
		at(delay, start);
		glide(delay + 2, beam, -12, 8);
		// The light lands: their stand-in glows in their side's colour, and the name of their character rises over them.
		String standIn = "@e[tag=" + CircleStage.standInTag(seat.seatId()) + "]";
		List<String> landed = new ArrayList<>();
		landed.add("team join " + (good ? GOOD_TEAM : EVIL_TEAM) + " " + standIn);
		landed.add("execute as " + standIn + " run data merge entity @s {Glowing:1b}");
		landed.add(in() + "summon minecraft:text_display " + s.at(0, 0, 1.9) + " {Tags:[" + tags(ENDING, tag, name) + "],billboard:\"center\",shadow:1b,"
			+ "background:0,brightness:{sky:15,block:15},teleport_duration:10,transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2)
			+ ",text:{text:\"" + text + "\",color:\"" + (good ? "aqua" : "red") + "\",bold:true}}");
		if (good) {
			landed.add(in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.1 40 force");
			landed.add(in() + "particle minecraft:happy_villager " + s.at(0, 0, 1) + " 0.5 0.6 0.5 0 16 force");
			landed.add(in() + "playsound minecraft:entity.player.levelup master @a " + s.at(0, 0, 1) + " 1.5 1.2");
		} else {
			landed.add(in() + "particle minecraft:flame " + s.at(0, 0, 0.8) + " 0.3 0.5 0.3 0.05 " + (demon ? 90 : 40) + " force");
			landed.add(in() + "particle minecraft:large_smoke " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.02 " + (demon ? 40 : 15) + " force");
			landed.add(in() + "playsound minecraft:" + (demon ? "entity.ender_dragon.growl" : "entity.evoker.prepare_summon") + " master @a "
				+ s.at(0, 0, 1) + " " + (demon ? "2 0.8" : "1.5 0.9"));
		}
		at(delay + 10, landed);
		at(delay + 12, reshape(name, 8, transform(0, 0, 0, NO_ROTATION, 1.6, 1.6, 1.6)));
		at(delay + 12, "execute as @e[tag=" + name + "] at @s run tp @s ~ ~0.6 ~");
		if (demon) {
			at(delay + 16, in() + "particle minecraft:soul_fire_flame " + s.at(0, 0, 1.2) + " 0.5 0.9 0.5 0.06 80 force",
				in() + "playsound minecraft:entity.wither.ambient master @a " + s.at(0, 0, 1) + " 2 0.6");
		}
		// The beam goes back up; the glow and the name stay until the game is closed.
		glide(delay + REVEAL_TICKS - 12, beam, 12, 10);
		at(delay + REVEAL_TICKS, "kill @e[tag=" + beam + "]");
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
		at(tick, in() + "summon minecraft:block_display " + xyz(x, y + 0.012, z) + " {Tags:[" + tags(group, tag)
			+ "],block_state:\"minecraft:red_concrete\",transformation:" + transform(-0.1, 0, -0.1, NO_ROTATION, 0.2, 0.02, 0.2) + "}");
		at(tick + 2, reshape(tag, ticks, transform(-size / 2, 0, -size / 2, NO_ROTATION, size, 0.02, size)));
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
