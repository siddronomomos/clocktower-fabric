package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The cross. It rises behind the condemned and lifts them, their arms spread along its bar. The executioner
 * drives a nail with each toll (a hand, the other hand, the feet), then swings the hammer at their legs: their
 * head drops and they hang there; or the last blow is stopped, and they are let down.
 */
final class CrucifixionExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_CROSS_DIES = "ct.body.cross.dies";
	static final String BODY_CROSS_SURVIVES = "ct.body.cross.survives";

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

	/**
	 * The heads of the cross's nails, from the middle of the foot rest's top (where the condemned stands): in their right
	 * palm, their left, and through their feet (x, y, z from, then width, height, depth). Their arms lie along the bar;
	 * the front of a hand or foot is 2 pixels in front of the middle.
	 */
	private static final double[][] NAIL_HEADS = {{-0.86, 1.2, 0.125, 0.09, 0.09, 0.05}, {0.77, 1.2, 0.125, 0.09, 0.09, 0.05},
		{-0.045, 0.06, 0.125, 0.09, 0.09, 0.05}};

	/** Spared, they step this far forward off the cross's foot rest before they are down: clear of it, and of the cross. */
	private static final double OFF_THE_REST = 0.36;

	CrucifixionExecution(CircleStage stage) {
		super(stage, new Staging(-42, 1.6, 3.2, new double[] {-0.15, 1.6, 0}, AXE_CHOP + 10));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		cut(AXE_CHOP + 6, camera);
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
					executionerSteps(from + step, (stands[i] - stands[i - 1]) / NAIL_WALK, 0);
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
			pool(AXE_CHOP + 8, c.x(), c.y(), c.z() + 0.15, 1.2, 34, EXEC, "ct_pool");
		} else {
			// The hammer is stopped half way, and they are let down: the nails are drawn out first.
			survivorChest = 1.65;
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			// The executioner steps back (backwards: it goes on facing the cross).
			int back = CROSS_BACK_TO - CROSS_BACK_FROM;
			for (int i = 0; i < back; i++) {
				executionerSteps(CROSS_BACK_FROM + i, 0, CROSS_BACK / back);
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
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), below, 20, "ct_cross", "ct_nail");
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, stands[2], dies ? front : front + CROSS_BACK);
	}

	/** The executioner takes a step, {@code east} and {@code south} as the scene is written. */
	private void executionerSteps(int tick, double east, double south) {
		double[] step = turnedWay(east, south);
		at(tick, "execute as @e[tag=" + EXECUTIONER + ",limit=1] at @s run tp @s ~" + num(step[0]) + " ~ ~" + num(step[1]));
	}

	/** A nail's head, at its place from the cross's foot rest. */
	private String nail(double[] head, double x, double y, double z) {
		return prop(x, y, z, "\"minecraft:iron_block\"", head[0], head[1], head[2], head[3], head[4], head[5], 20, "", EXEC, "ct_nail");
	}
}
