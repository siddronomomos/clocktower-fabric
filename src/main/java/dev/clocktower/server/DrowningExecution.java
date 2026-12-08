package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The tank. Glass walls rise round the condemned, and the executioner pumps: the water climbs with each toll,
 * to their knees, their chest, and over their head. They fight for air and go limp; or the glass bursts and the
 * water runs away over the floor.
 */
final class DrowningExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_DROWN_DIES = "ct.body.drown.dies";
	static final String BODY_DROWN_SURVIVES = "ct.body.drown.survives";

	/** In the tank, the condemned starts to fight for air at this tick. */
	static final int DROWN_FIGHT = TOLL_3 + 4;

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

	/** How deep the tank's water is made: as deep as it ever gets. */
	private static final double WATER_DEEP = 37.0 / 16;

	DrowningExecution(CircleStage stage) {
		super(stage, new Staging(-16, 1.6, 3.1, new double[] {-0.45, 1.55, 0}, STRIKE + 6));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		// The tank sinks back into the floor, and takes the dead with it.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), -(tall + 0.4), 18, "ct_tank");
		at(LEAVE, in() + "playsound minecraft:block.copper.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, c.z());
	}

	/** The pump's handle, its end raised {@code degrees} (lowered, if negative), pointing west from its pivot. */
	private static String pumpHandle(double degrees) {
		// The model points west from its pivot, which is its middle.
		return shape(0, 0, 0, Quat.aboutZ(-degrees), 1, 1, 1);
	}

	/** The water in the tank, {@code deep} blocks deep: the rest of it is under the floor. */
	private static String water(double deep) {
		return shape(0, PROP_MIDDLE + deep - WATER_DEEP, 0, Quat.NONE, 1, 1, 1);
	}
}
