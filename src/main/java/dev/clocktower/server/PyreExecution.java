package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The pyre. Logs gather at the feet of the condemned, tied to a stake, and the executioner lights them. They burn
 * until only charred bones stand there, which crumble to ash; or the fire won't take.
 */
final class PyreExecution extends Execution {
	/** How far west of the pyre its executioner stands. */
	private static final double EXECUTIONER_DISTANCE = 1.6;

	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_PYRE_DIES = "ct.body.pyre.dies";
	static final String BODY_PYRE_SURVIVES = "ct.body.pyre.survives";

	/** How tall the pyre is, with its brushwood: it starts this far under the floor. */
	private static final double PYRE_HIGH = 1.0;

	PyreExecution(CircleStage stage) {
		super(stage, new Staging(-18, 1.6, 2.8, new double[] {-0.3, 1.35, 0}, STRIKE + 20));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		// Once the stake is up behind them, they are tied to it (round their legs over the logs).
		tieToTheStake(19, c.z(), 0.86);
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
			at(STRIKE + 20, "kill @e[tag=" + NAME + "]", "kill @e[tag=" + BOUND + "]");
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
			untie();
		}
		intoTheFloor(LEAVE, "ct_logs", -3, 20);
		intoTheFloor(LEAVE, "ct_stake", -3, 20);
		executionerLeaves(END - 4, ex, c.z());
	}
}
