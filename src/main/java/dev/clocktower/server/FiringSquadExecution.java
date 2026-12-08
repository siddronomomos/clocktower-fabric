package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The firing squad. A brick wall and a post rise behind the condemned, and they are tied to the post; three hooded
 * riflemen bring their muskets up at the first toll, level them at the second, and cock them at the third. Then
 * they fire: the condemned sags in the ropes, their blood on the wall behind them; or every musket misfires, and
 * one goes off late, at the sky.
 */
final class FiringSquadExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_SHOT_DIES = "ct.body.shot.dies";
	static final String BODY_SHOT_SURVIVES = "ct.body.shot.survives";

	/** Before the firing squad, spared: the tick at which one of the muskets goes off late, at the sky. */
	static final int LATE_SHOT = STRIKE + 15;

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

	FiringSquadExecution(CircleStage stage) {
		// Seen over the riflemen's shoulders: one to each side of the picture, one on its knees under it.
		super(stage, new Staging(0, 1.85, 3.0, new double[] {0, 1.25, -0.2}, STRIKE + 6));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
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
		tieToTheStake(19, pz, 0.5);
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
			pool(STRIKE + 7, c.x(), c.y(), pz + 0.2, 1.2, 34, EXEC, "ct_pool");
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
			untie();
		}
		// The wall and the post sink back into the floor, and take the body with them, in its ropes.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), -3, 20, "ct_wall", BOUND);
		at(LEAVE, in() + "playsound minecraft:block.stone.break master @a " + centre(0) + " 2 0.5");
		for (int i = 0; i < RIFLEMEN.length; i++) {
			at(END - 4, puff(RIFLEMEN[i], i == 2));
		}
		vanish(END - 4, EXECUTIONER);
	}

	/** The puff of smoke a rifleman comes and goes in: a small one for the one on its knees, right under the camera. */
	private String puff(double[] rifleman, boolean low) {
		Settings.Circle c = circle();
		return in() + "particle minecraft:large_smoke " + xyz(c.x() + rifleman[0], c.y() + (low ? 0.5 : 1), c.z() + rifleman[1]) + " 0.25 " + (low ? "0.25" : "0.6")
			+ " 0.25 0.01 " + (low ? 4 : 8) + " force";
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
}
