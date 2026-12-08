package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The gas chamber. A booth of iron and glass rises from the floor with the condemned shut in it, and a canister
 * beside it; the executioner turns the wheel on the canister's valve with each toll, and the gas comes in at their
 * feet and rises, thicker each time. They choke, sink to their knees, and fall against the glass; or the wheel
 * comes off in the executioner's hands, the gas blows out into its face, the chamber clears, and its door comes
 * open.
 */
final class GasChamberExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_GAS_DIES = "ct.body.gas.dies";
	static final String BODY_GAS_SURVIVES = "ct.body.gas.survives";

	/** In the gas chamber, the condemned sinks to their knees between these ticks; spared, they walk out of it from this one. */
	static final int GAS_FALL_FROM = STRIKE + 2;
	static final int GAS_FALL_TO = STRIKE + 12;
	static final int GAS_OUT = RISE_FROM;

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

	GasChamberExecution(CircleStage stage) {
		// (Seen looking up a little: its roof is all but as high as the picture, and their name is over it.)
		super(stage, new Staging(-14, 1.5, 3.1, new double[] {-0.45, 1.75, 0}, GAS_FALL_TO));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		riseWith(List.of(CONDEMNED), -below, 20, "ct_chamber");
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
		// The chamber sinks back into the floor, and takes the dead with it.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), below, 20, "ct_chamber");
		at(LEAVE, in() + "playsound minecraft:block.copper.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, cz);
	}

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
		double[] way = turnedWay(dx, dz);
		return num(way[0]) + " " + num(dy) + " " + num(way[1]);
	}
}
