package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The stake. A hoist rises from the floor with the condemned hanging from it face down, in a sling, over a sharpened
 * stake; the executioner hauls them higher with each toll, and lets go. They drop onto the stake, and it comes out
 * through their back; or the rope catches a hand's breadth over the point, the stake is taken away, and they are let
 * down.
 */
final class ImpalementExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_STAKE_DIES = "ct.body.stake.dies";
	static final String BODY_STAKE_SURVIVES = "ct.body.stake.survives";

	/**
	 * Over the stake: the rope is let go; they reach its point; and, spared, they are let down onto the floor from this
	 * tick, and get up from that one.
	 */
	static final int STAKE_DROP = STRIKE + 1;
	static final int STAKE_HIT = STAKE_DROP + 3;
	static final int STAKE_DOWN = RISE_FROM;
	static final int STAKE_UP = STAKE_DOWN + 9;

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

	ImpalementExecution(CircleStage stage) {
		super(stage, new Staging(-6, 1.45, 3.1, new double[] {-0.1, 1.5, 0}, STAKE_HIT + 4));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		start.add(standInLying("swimming", xyz(bodyX, hangs, c.z()), -90, seat, dies ? BODY_STAKE_DIES : BODY_STAKE_SURVIVES, EXEC, CONDEMNED));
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
		riseWith(List.of(CONDEMNED), -below, 20, "ct_hoist");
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
			pool(STAKE_HIT + 5, c.x(), c.y(), c.z(), 1.3, 32, EXEC, "ct_pool");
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
		// The hoist sinks back into the floor, and takes the dead with it.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), below, 20, "ct_hoist");
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, rz);
	}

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

	/** A rope that hangs {@code down} blocks from its display (a pulley, a beam), as a shape: it is let out, and hauled in. */
	private static String hangingRope(double down) {
		return ropeShape('y', -0.03, -down, -0.03, 0.06, down, 0.06);
	}
}
