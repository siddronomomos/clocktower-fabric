package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The electric chair. It rises from the floor with the condemned strapped into it, and a switchboard beside it. The
 * cap comes down on their head with the first toll; with each toll a lamp lights on the board and its needle climbs;
 * then the executioner throws the great switch. They go rigid, shake, their bones showing through, and are left
 * smoking in the chair; or the board blows instead, and it is the executioner who gets the current.
 */
final class ElectrocutionExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_CHAIR_DIES = "ct.body.chair.dies";
	static final String BODY_CHAIR_SURVIVES = "ct.body.chair.survives";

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

	ElectrocutionExecution(CircleStage stage) {
		super(stage, new Staging(-10, 1.6, 3.0, new double[] {-0.5, 1.45, 0.1}, ZAP_TO));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
			at(STRIKE - 3, bones("ct_xbones", xyz(ex, c.y(), ez), -90, false, TINY));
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
}
