package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The shows the stage plays at the circle: executions at its centre, deaths in the night and revivals at the
 * player's seat. Everything is done with commands and vanilla entities, so players need nothing extra.
 *
 * <p><b>The player's stand-in.</b> While a show is about a player, that player is put in spectator mode a few
 * steps away, looking at it, and a <em>mannequin with their skin</em> takes their place: it is the stand-in that is
 * beheaded, burnt, flattened or struck down, so everyone (the player too) sees it happen. When the show ends the
 * stand-in is removed, the player gets their game mode back and is sat on their cushion again. An offline player's
 * stand-in still plays its part.
 *
 * <p><b>Figures.</b> The executioner, the reaper, the crows and the angel are armor stands with names
 * ("Executioner", "Reaper", "Crow", "Angel"); the optional resource pack gives them their own models and glowing
 * textures (Entity Model Features and Entity Texture Features). See docs/ANIMATIONS.md.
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
	private static final double AXE_RESTING = -20;
	private static final double AXE_RAISED = -165;
	private static final double AXE_DOWN = -35;
	private static final int BLACK_CLOTH = 0x141418;
	private static final int PALE_CLOTH = 0xE4EEF6;
	private static final int WHITE_CLOTH = 0xF6F4EE;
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
	 * The headsman's axe. An iron cage drops over the condemned and lifts again for the blow; the executioner raises
	 * the axe with the tolls and strikes. They are struck down and lie in their blood; or the axe is stopped half way.
	 */
	private void axe(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double ex = c.x() - 1.25;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, true, EXEC, CONDEMNED));
		double[][] sides = {{-0.6, 0, 1}, {0.6, 0, 1}, {0, -0.6, 0}, {0, 0.6, 0}};
		for (double[] side : sides) {
			String props = side[2] == 1 ? "north:\"true\",south:\"true\"" : "east:\"true\",west:\"true\"";
			start.add(prop(c.x() + side[0], c.y() + 6, c.z() + side[1], "{id:\"minecraft:iron_bars\",properties:{" + props + "}}",
				-0.5, 0, -0.5, 1, 2.2, 1, 20, "", EXEC, "ct_cage"));
		}
		start.addAll(executioner("minecraft:iron_axe", ex, c.z(), -90));
		at(0, start);
		glide(2, "ct_cage", -6, 20);
		at(22, in() + "playsound minecraft:block.iron_door.close master @a " + centre(0) + " 2 0.5",
			in() + "playsound minecraft:block.chain.place master @a " + centre(0) + " 2 0.6");
		// The axe rises with the first toll, and stays up until the third has rung.
		for (int step = 0; step <= 10; step++) {
			at(TOLL_1 - 2 + step * 2, arm(AXE_RESTING + (AXE_RAISED - AXE_RESTING) * step / 10.0));
		}
		// The cage lifts for the blow.
		glide(TOLL_3 - 4, "ct_cage", 2.9, 12);
		at(TOLL_3 - 4, in() + "playsound minecraft:block.chain.break master @a " + centre(2) + " 2 0.6");
		at(STRIKE, arm(AXE_RAISED * 0.65), in() + "playsound minecraft:entity.player.attack.sweep master @a " + centre(0) + " 2 0.6");
		if (dies) {
			at(STRIKE + 1, arm(AXE_RAISED * 0.3));
			at(STRIKE + 2, arm(AXE_DOWN), hurt(CONDEMNED), blood(centre(1.4), 40), gore(centre(1.3), 14),
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.8",
				in() + "playsound minecraft:entity.player.attack.crit master @a " + centre(1) + " 2 0.7");
			// Struck down: they fall on their face and don't get up.
			at(STRIKE + 4, pose(CONDEMNED, "swimming"));
			at(STRIKE + 10, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(STRIKE + 8, EXEC, "ct_pool", c.x(), c.y(), c.z() + 0.4, 1.5, 36);
		} else {
			// The axe is stopped half way; they flinch, and stand.
			at(STRIKE + 2, arm(AXE_RAISED * 0.5), pose(CONDEMNED, "crouching"),
				in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			at(STRIKE + 18, pose(CONDEMNED, "standing"));
		}
		double from = dies ? AXE_DOWN : AXE_RAISED * 0.5;
		for (int step = 0; step <= 5; step++) {
			at(112 + step * 2, arm(from + (AXE_RESTING - from) * step / 5.0));
		}
		glide(LEAVE, "ct_cage", 6, 20);
		at(END - 4, executionerLeaves(ex, c.z()));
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
		start.add(standIn(centre(0), -90, seat, true, EXEC, CONDEMNED));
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
		start.addAll(executioner("minecraft:lead", c.x(), ez, 0));
		at(0, start);
		glide(2, "ct_frame", -below, 20);
		glide(2, "ct_blade", -below, 20);
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		at(22, in() + "playsound minecraft:block.chain.place master @a " + centre(0) + " 2 0.7");
		// Laid face down on the plank, their neck under the blade and their head inside the lunette.
		at(24, pose(CONDEMNED, "swimming"),
			in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() - 0.33, c.y() + 0.325, c.z()) + " -90 0");
		// The executioner reaches up for the rope while the bell tolls.
		for (int step = 0; step <= 8; step++) {
			at(TOLL_2 + step * 2, arm(AXE_RESTING + (-150 - AXE_RESTING) * step / 8.0));
		}
		at(STRIKE, arm(-40), in() + "playsound minecraft:block.chain.break master @a " + centre(0) + " 2 0.8");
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
		at(112, arm(AXE_RESTING));
		// The guillotine sinks back into the floor, and takes the body with it.
		glide(LEAVE, "ct_frame", below, 20);
		glide(LEAVE, "ct_blade", below - 3, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		for (int i = 0; i < 20; i++) {
			at(LEAVE + i, nudge(CONDEMNED, below / 20));
		}
		at(END - 4, executionerLeaves(c.x(), ez));
	}

	/**
	 * The pyre. Logs gather at the feet of the condemned, tied to a stake, and the executioner lights them. They burn
	 * until only charred bones stand there, which crumble to ash; or the fire won't take.
	 */
	private void pyre(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double ex = c.x() - EXECUTIONER_DISTANCE;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), 0, seat, true, EXEC, CONDEMNED));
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
		start.addAll(executioner("minecraft:torch", ex, c.z(), -90));
		at(0, start);
		glide(4, "ct_logs", 0.6, 10);
		glide(4, "ct_stake", 2.5, 14);
		at(4, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.6");
		// The torch is raised while the bell tolls, then lowered to the logs.
		for (int step = 0; step <= 6; step++) {
			at(TOLL_1 + step * 3, arm(AXE_RESTING + (-110 - AXE_RESTING) * step / 6.0));
		}
		at(STRIKE, arm(-55), in() + "playsound minecraft:item.flintandsteel.use master @a " + centre(0) + " 2 0.8");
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
		at(112, arm(AXE_RESTING));
		glide(LEAVE, "ct_logs", -3, 20);
		glide(LEAVE, "ct_stake", -3, 20);
		at(END - 4, executionerLeaves(ex, c.z()));
	}

	/**
	 * The anvil. It appears high above, creeps down with each toll, and falls: the condemned is flattened under it,
	 * and it lifts again to show what is left; or it stops just above their head while they duck, and floats away.
	 */
	private void anvil(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		at(0, standIn(centre(0), 0, seat, true, EXEC, CONDEMNED),
			prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:anvil\",properties:{facing:\"north\"}}",
				-0.5, 0, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil"));
		glide(TOLL_1, "ct_anvil", -4, 10);
		at(TOLL_1, in() + "playsound minecraft:block.chain.step master @a " + centre(10) + " 2 0.6");
		glide(TOLL_2, "ct_anvil", -4, 10);
		at(TOLL_2, in() + "playsound minecraft:block.chain.step master @a " + centre(7) + " 2 0.6");
		glide(TOLL_3, "ct_anvil", -3, 10);
		at(TOLL_3, in() + "playsound minecraft:block.chain.step master @a " + centre(5) + " 2 0.6",
			in() + "particle minecraft:white_ash " + centre(4) + " 0.4 0.2 0.4 0 30 force");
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
		at(0, standIn(centre(0), 0, seat, true, EXEC, CONDEMNED),
			prop(c.x(), c.y() + 60, c.z(), "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 40, 0.9, 6, LIT, EXEC, "ct_light"),
			in() + "particle minecraft:end_rod " + centre(6) + " 1.5 2 1.5 0.01 60 force");
		glide(TOLL_2, "ct_light", -60, 12);
		at(TOLL_2, in() + "particle minecraft:end_rod " + centre(4) + " 1 2 1 0.01 60 force",
			in() + "playsound minecraft:block.beacon.ambient master @a " + centre(0) + " 2 0.6");
		at(TOLL_3, in() + "playsound minecraft:block.beacon.power_select master @a " + centre(0) + " 2 0.5");
		// The light lifts them off the ground.
		for (int i = 0; i < 18; i++) {
			at(TOLL_3 + 1 + i, nudge(CONDEMNED, 1.0 / 18));
		}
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
			at(STRIKE + 10, "kill @e[tag=" + CONDEMNED + "]");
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
		}
		glide(LEAVE, "ct_light", 60, 20);
	}

	/** The executioner appears in a puff of smoke, facing {@code yaw}, holding an item. */
	private List<String> executioner(String item, double x, double z, float yaw) {
		Settings.Circle c = circle();
		return List.of(
			in() + "summon minecraft:armor_stand " + xyz(x, c.y(), z) + " {Tags:[" + tags(EXEC, EXECUTIONER) + "],CustomName:\""
				+ CircleStage.EXECUTIONER_NAME + "\",NoGravity:1b,Invulnerable:1b,ShowArms:1b,"
				+ "NoBasePlate:1b,DisabledSlots:4144959,Rotation:[" + num(yaw) + "f,0f],equipment:{mainhand:{id:\"" + item + "\",count:1},"
				+ "head:{id:\"minecraft:wither_skeleton_skull\",count:1}},"
				+ "Pose:{RightArm:[" + num(AXE_RESTING) + "f,0f,0f],LeftArm:[-10f,0f,-10f],Head:[12f,0f,0f]}}",
			in() + "particle minecraft:large_smoke " + xyz(x, c.y() + 1, z) + " 0.25 0.6 0.25 0.01 25 force");
	}

	private List<String> executionerLeaves(double x, double z) {
		return List.of(in() + "particle minecraft:large_smoke " + xyz(x, circle().y() + 1, z) + " 0.25 0.6 0.25 0.01 25 force",
			"kill @e[tag=" + EXECUTIONER + "]");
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

	/** Sets the executioner's right arm: 0 hangs down, negative raises it forwards and up. */
	private static String arm(double degrees) {
		return limb(EXECUTIONER, "RightArm", degrees, 0);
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
		return "@e[type=minecraft:item_display,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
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
		List<String> start = new ArrayList<>(toSpectator(seat, s.at(-3.2, 1.8, 2.0), s.at(0, 0, 1.0)));
		start.add(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, false, NIGHT, tag, body));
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
			in() + "summon minecraft:armor_stand " + s.at(1.3, 0, -2) + " {Tags:[" + tags(NIGHT, tag, reaper) + "],CustomName:\""
				+ CircleStage.REAPER_NAME + "\",NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,"
				+ "DisabledSlots:4144959,Rotation:[" + num(s.facingIn()) + "f,0f],equipment:{mainhand:{id:\"minecraft:netherite_hoe\",count:1},"
				+ "head:{id:\"minecraft:wither_skeleton_skull\",count:1}," + dyed("chest", "leather_chestplate", BLACK_CLOTH) + ","
				+ dyed("legs", "leather_leggings", BLACK_CLOTH) + "," + dyed("feet", "leather_boots", BLACK_CLOTH) + "},"
				+ "Pose:{RightArm:[-20f,0f,0f],LeftArm:[-30f,0f,-10f],Head:[15f,0f,0f]}}",
			in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.3) + " 0.4 0.2 0.4 0.01 30 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(0, 0, 1) + " 1.5 0.5");
		// It rises out of the ground.
		for (int step = 1; step <= 10; step++) {
			at(t0 + step * 2, nudge(reaper, 0.2), in() + "particle minecraft:soul " + s.at(1.3, 0, 0.1) + " 0.3 0.05 0.3 0.01 2 force");
		}
		// The scythe goes up...
		for (int step = 0; step <= 10; step++) {
			at(t0 + 24 + step * 2, limb(reaper, "RightArm", -20 + (-160 + 20) * step / 10.0, 0));
		}
		// ...and comes down through the player.
		at(t0 + 48, limb(reaper, "RightArm", -100, 0),
			in() + "playsound minecraft:entity.player.attack.sweep master @a " + s.at(0, 0, 1) + " 2 0.5");
		at(t0 + 50, limb(reaper, "RightArm", -35, 0), hurt(body),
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
		for (int step = 1; step <= 28; step++) {
			at(t0 + 56 + step, nudge(soul, 0.11));
		}
		at(t0 + 85, "kill @e[tag=" + soul + "]", in() + "particle minecraft:cloud " + s.at(0, 0, 4.2) + " 0.3 0.4 0.3 0.02 20 force");
		// The reaper sinks back into the ground.
		for (int step = 1; step <= 10; step++) {
			at(t0 + 70 + step * 2, nudge(reaper, -0.22));
		}
		at(t0 + 72, in() + "particle minecraft:large_smoke " + s.at(1.3, 0, 0.6) + " 0.4 0.4 0.4 0.01 20 force");
	}

	/** Three crows circle down above the seat, dive at the player and peck them to death, and fly off. */
	private void crows(Spot s, String tag, String body, int t0) {
		int crows = 3;
		List<String> start = new ArrayList<>();
		for (int i = 0; i < crows; i++) {
			start.add(in() + "summon minecraft:armor_stand " + s.at(0, 0, 6) + " {Tags:[" + tags(NIGHT, tag, tag + "_crow" + i) + "],CustomName:\""
				+ CircleStage.CROW_NAME + "\",Small:1b,NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,"
				// No equipment: the animation pack's crow model would show it floating around the bird.
				+ "DisabledSlots:4144959,Pose:{RightArm:[0f,0f,80f],LeftArm:[0f,0f,-80f]}}");
		}
		start.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, 5) + " 2 0.5");
		at(t0, start);
		// Circling down: from 6 blocks up to 2.5, a third of the way round apart.
		int steps = 16;
		for (int step = 0; step < steps; step++) {
			List<String> list = new ArrayList<>();
			double up = 6 - 3.5 * step / (steps - 1.0);
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows + step * 0.45;
				double[] p = s.point(0, 0, up);
				// Flying round: facing along the circle.
				float yaw = CircleStage.yawToward(-Math.sin(a), Math.cos(a));
				list.add(in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] " + xyz(p[0] + Math.cos(a) * 1.5, p[1], p[2] + Math.sin(a) * 1.5)
					+ " " + num(yaw) + " 0");
				list.add(limb(tag + "_crow" + i, "RightArm", 0, step % 2 == 0 ? 60 : 110));
				list.add(limb(tag + "_crow" + i, "LeftArm", 0, step % 2 == 0 ? -60 : -110));
			}
			if (step % 5 == 2) {
				list.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, up) + " 1.5 " + num(0.45 + 0.05 * (step % 3)));
			}
			at(t0 + 2 + step * 3, list);
		}
		// The dive.
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			at(t0 + 52, in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] " + s.at(Math.cos(a) * 0.4, Math.sin(a) * 0.4, 1.3) + " ~ 40");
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
		for (int step = 1; step <= 10; step++) {
			List<String> list = new ArrayList<>();
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows;
				list.add(in() + "tp @e[tag=" + tag + "_crow" + i + ",limit=1] "
					+ s.at(Math.cos(a) * 0.4 + step * 0.7, Math.sin(a) * (0.4 + step * 0.3), 1.3 + step * 0.8) + " "
					+ num(s.facingIn() + 180) + " -30");
				list.add(limb(tag + "_crow" + i, "RightArm", 0, step % 2 == 0 ? 60 : 110));
				list.add(limb(tag + "_crow" + i, "LeftArm", 0, step % 2 == 0 ? -60 : -110));
			}
			at(t0 + 62 + step * 2, list);
		}
	}

	/**
	 * The rising ghost: the player slumps out of their seat, dead, and their ghost (their own head on a pale,
	 * empty suit of clothes) rises from the seat in a column of light and fades away.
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
		for (int t = 0; t < 54; t++) {
			at(t0 + 17 + t, nudge(ghost, 0.085));
		}
		for (int t = 0; t <= 60; t += 4) {
			double up = 1 + 4.5 * Math.min(1, t / 60.0);
			at(t0 + 14 + t, in() + "particle minecraft:end_rod " + s.at(0, 0, up) + " 0.2 0.4 0.2 0.01 4 force",
				in() + "particle minecraft:soul " + s.at(0, 0, up - 0.5) + " 0.25 0.3 0.25 0.01 2 force",
				in() + "particle minecraft:white_ash " + s.at(0, 0, up) + " 0.4 1 0.4 0 10 force");
		}
		at(t0 + 72, "kill @e[tag=" + ghost + "]",
			in() + "particle minecraft:cloud " + s.at(0, 0, 5.8) + " 0.3 0.4 0.3 0.02 20 force",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 5) + " 1.5 1.4");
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
		String wings = tag + "_wings";
		String soul = tag + "_soul";
		String body = tag + "_body";
		String light = tag + "_light";
		double[] foot = s.point(0, 0, 0);
		double[] beside = s.point(0.5, 1.3, 6.5);
		float in = s.facingIn();
		List<String> start = new ArrayList<>(toSpectator(seat, s.at(-3.9, -1.6, 2.4), s.at(0.2, 0.5, 1.4)));
		start.add(prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 12, 0.9, 10, LIT, REVIVE, tag, light));
		start.add(in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 1.2");
		// The angel: a figure in white with a halo, and two great feathers for wings.
		start.add(in() + "summon minecraft:armor_stand " + xyz(beside[0], beside[1], beside[2]) + " {Tags:[" + tags(REVIVE, tag, angel) + "],CustomName:\""
			+ CircleStage.ANGEL_NAME + "\",NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,DisabledSlots:4144959,Rotation:[" + num(in) + "f,0f],"
			+ "equipment:{" + dyed("head", "leather_helmet", WHITE_CLOTH) + "," + dyed("chest", "leather_chestplate", WHITE_CLOTH) + ","
			+ dyed("legs", "leather_leggings", WHITE_CLOTH) + "," + dyed("feet", "leather_boots", WHITE_CLOTH) + "},"
			+ "Pose:{RightArm:[-25f,0f,12f],LeftArm:[-25f,0f,-12f],Head:[8f,0f,0f]}}");
		for (int side : new int[] {-1, 1}) {
			start.add(in() + "summon minecraft:item_display " + xyz(beside[0], beside[1], beside[2]) + " {Tags:[" + tags(REVIVE, tag, wings, wings + (side < 0 ? "_l" : "_r"))
				+ "],Rotation:[" + num(in) + "f,0f],teleport_duration:1,item:{id:\"minecraft:feather\",count:1}" + LIT
				+ ",transformation:" + wing(side, false) + "}");
		}
		start.add(in() + "summon minecraft:block_display " + xyz(beside[0], beside[1], beside[2]) + " {Tags:[" + tags(REVIVE, tag, wings)
			+ "],Rotation:[" + num(in) + "f,0f],teleport_duration:1,block_state:\"minecraft:light_weighted_pressure_plate\"" + LIT
			+ ",transformation:" + transform(-0.3, 2.08, -0.3, NO_ROTATION, 0.6, 1, 0.6) + "}");
		at(0, start);
		glide(2, light, -12, 10);
		// The angel comes down beside the seat, beating its wings.
		for (int i = 0; i < 30; i++) {
			at(3 + i, nudge(angel, -0.2));
		}
		glide(3 + BODY_LAG, wings, -6.0, 30);
		for (int beat = 0; beat * 6 < REVIVE_END - 14; beat++) {
			at(4 + beat * 6, reshape(wings + "_l", 6, wing(-1, beat % 2 == 0)), reshape(wings + "_r", 6, wing(1, beat % 2 == 0)));
		}
		for (int t = 4; t < 64; t += 4) {
			at(t, in() + "particle minecraft:end_rod " + s.at(0, 0, 0.5 + (t % 12) * 0.4) + " 0.25 1.5 0.25 0.01 4 force");
		}
		// Their soul floats down the light into the seat.
		at(18, soul(s.at(0, 0, 5.3), in, seat, REVIVE, tag, soul),
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 3) + " 2 0.8");
		for (int i = 0; i < 40; i++) {
			at(19 + i, nudge(soul, -0.125));
		}
		// A burst of light, and they sit there again, alive.
		at(60, "kill @e[tag=" + soul + "]",
			standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), in, seat, false, REVIVE, tag, body),
			"ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat),
			in() + "particle minecraft:totem_of_undying " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.45 90 force",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.2 0.5 0.2 0.12 40 force",
			in() + "playsound minecraft:item.totem.use master @a " + s.at(0, 0, 1) + " 1.5 1.1");
		at(64, in() + "particle minecraft:heart " + s.at(0, 0, 1.6) + " 0.4 0.3 0.4 0 6 force");
		// The angel raises its arms over them, and rises away.
		for (int step = 0; step <= 6; step++) {
			double x = -25 + (-150 + 25) * step / 6.0;
			at(62 + step, limb(angel, "RightArm", x, 12), limb(angel, "LeftArm", x, -12));
		}
		at(70, in() + "playsound minecraft:block.beacon.power_select master @a " + s.at(0, 0, 1) + " 2 1.4",
			in() + "particle minecraft:happy_villager " + s.at(0, 0, 1) + " 0.5 0.6 0.5 0 14 force");
		for (int i = 0; i < 20; i++) {
			at(76 + i, nudge(angel, 0.3));
		}
		glide(76 + BODY_LAG, wings, 6.0, 20);
		at(96 + BODY_LAG, "kill @e[tag=" + angel + "]", "kill @e[tag=" + wings + "]",
			in() + "particle minecraft:cloud " + xyz(beside[0], beside[1], beside[2]) + " 0.4 0.4 0.4 0.02 25 force");
		glide(92, light, 12, 10);
		vanish(REVIVE_END - 4, body);
		at(REVIVE_END, "kill @e[tag=" + tag + "]");
		finish(REVIVE_END + 1, seat);
	}

	/** One of the angel's wings: a great feather behind its shoulder, spread ({@code up}) or lowered. */
	private static String wing(int side, boolean up) {
		double angle = (up ? 28 : 52) * side;
		return transform(0.55 * side, 1.35, -0.24, aboutZ(angle), -1.9 * side, 1.9, 1.9);
	}

	// ================================================================ the stand-in and its player

	/**
	 * The player's stand-in: a mannequin with their skin (and, for executions, their name over its head). Players
	 * can't hurt or push it, so nobody ends the show early with their fists; only the show strikes it (see
	 * {@link #hurt}). Nothing drops when it dies.
	 */
	private String standIn(String pos, float yaw, SeatView seat, boolean named, String... tags) {
		boolean known = knownName(seat.name());
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(tags) + "]," + (known ? "profile:{name:\"" + seat.name() + "\"}," : "")
			+ (known && named ? "CustomName:\"" + seat.name() + "\",CustomNameVisible:1b," : "")
			+ "hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:[" + num(yaw) + "f,0f]}";
	}

	/** The player's soul: their head on a pale, empty suit of clothes (an armor stand nobody can see). */
	private String soul(String pos, float yaw, SeatView seat, String... tags) {
		return in() + "summon minecraft:armor_stand " + pos + " {Tags:[" + tags(tags) + "],Invisible:1b,Marker:1b,NoGravity:1b,Invulnerable:1b,"
			+ "DisabledSlots:4144959,Rotation:[" + num(yaw) + "f,0f],equipment:{head:" + headItem(seat.name()) + ","
			+ dyed("chest", "leather_chestplate", PALE_CLOTH) + "," + dyed("legs", "leather_leggings", PALE_CLOTH) + ","
			+ dyed("feet", "leather_boots", PALE_CLOTH) + "}}";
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

	/** Charred bones (a small wither skeleton that does nothing), burning or not. Nothing drops when they crumble. */
	private String bones(String pos, float yaw, boolean burning) {
		return in() + "summon minecraft:wither_skeleton " + pos + " {Tags:[" + tags(EXEC, "ct_bones") + "],NoAI:1b,Silent:1b,Invulnerable:1b,"
			+ "PersistenceRequired:1b,DeathLootTable:\"minecraft:empty\",attributes:[{id:\"minecraft:scale\",base:0.75d}],"
			+ (burning ? "HasVisualFire:1b," : "") + "Rotation:[" + num(yaw) + "f,0f]}";
	}

	/**
	 * The charred bones crumble where they stand, into a heap of ash: gone in a puff of dust. They get no death
	 * scene of their own (a dying skeleton turns red and topples over, which doesn't suit bones).
	 */
	private void crumble(int tick) {
		Settings.Circle c = circle();
		at(tick, "execute as @e[tag=ct_bones] run data merge entity @s {DeathTime:19s}", "kill @e[tag=ct_bones]",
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

	/** Moves a figure up or down a little (armor stands and stand-ins can't glide like display entities). */
	private static String nudge(String tag, double dy) {
		return "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~" + num(dy) + " ~";
	}

	/** Sets one limb of an armor stand: {@code x} degrees forward (negative raises it), {@code z} degrees sideways. */
	private static String limb(String tag, String limb, double x, double z) {
		return only(tag) + "data merge entity @s {Pose:{" + limb + ":[" + num(x) + "f,0f," + num(z) + "f]}}";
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

	/** An armor slot holding a piece of dyed leather armour, as SNBT ({@code chest:{...}}). */
	private static String dyed(String slot, String item, int colour) {
		return slot + ":{id:\"minecraft:" + item + "\",count:1,components:{\"minecraft:dyed_color\":" + colour + "}}";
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
