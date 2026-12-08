package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The cauldron. It rises from the floor over a low fire with the condemned standing in it, up to their waist in
 * water, and the executioner on a box beside it with a paddle. The fire grows with each toll: the water steams,
 * simmers, and boils. They are pushed under with the paddle, and what bobs up again is a skull; or the fire goes
 * out under them, and the water is only warm.
 */
final class BoilingExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_BOIL_DIES = "ct.body.boil.dies";
	static final String BODY_BOIL_SURVIVES = "ct.body.boil.survives";

	/** In the cauldron: they are pushed under from this tick, and gone under by that one. */
	static final int BOIL_UNDER = STRIKE + 8;
	static final int BOIL_GONE = BOIL_UNDER + 10;

	/**
	 * The cauldron's floor (they stand on it) and its water's surface over the ground; and the box the executioner stands
	 * on beside it: where it is from the middle, and how tall.
	 */
	private static final double POT_FLOOR = 0.5;
	private static final double POT_WATER = 19.2 / 16;
	private static final double[] STEP = {-1.55, 0.15};
	private static final double STEP_TALL = 10.0 / 16;
	/**
	 * Pushed under, they go down a block and a quarter (their head just under the water); and then this much further:
	 * to where their head, and the hand they hold up, are under the floor the cauldron stands on.
	 */
	private static final double BOILED_AWAY = POT_FLOOR + 1.875 + 0.2 - 1.25;

	BoilingExecution(CircleStage stage) {
		super(stage, new Staging(-12, 1.75, 2.9, new double[] {-0.35, 1.6, 0}, BOIL_GONE));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -2.6;
		double sx = c.x() + STEP[0];
		double sz = c.z() + STEP[1];
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y() + POT_FLOOR + below, c.z()), 0, seat, dies ? BODY_BOIL_DIES : BODY_BOIL_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 2.9));
		start.add(model("cauldron", c.x(), c.y() + below, c.z(), 18, EXEC, "ct_pot"));
		start.add(model("broth", c.x(), c.y() + below, c.z(), 18, EXEC, "ct_pot", "ct_broth"));
		start.add(model("step", sx, c.y() + below, sz, 18, EXEC, "ct_pot"));
		// A low fire under it: a flame at each side.
		for (double[] side : new double[][] {{0, -0.72}, {0, 0.72}, {-0.72, 0}, {0.72, 0}}) {
			start.add(prop(c.x() + side[0], c.y() + 0.05 + below, c.z() + side[1], "\"minecraft:fire\"", -0.3, 0, -0.3, 0.6, 0.3, 0.6, 18, LIT, EXEC, "ct_pot",
				"ct_fire"));
		}
		// The executioner stands on its box, a paddle in its hand, and comes up with it.
		start.add(armed(dies ? "Executioner.paddle.dies" : "Executioner.paddle.survives", "paddle", sx, c.y() + STEP_TALL + below, sz, -90));
		at(0, start);
		riseWith(List.of(CONDEMNED, EXECUTIONER), -below, 18, "ct_pot");
		at(2, in() + "playsound minecraft:block.anvil.place master @a " + centre(0) + " 1 0.5");
		String surface = centre(POT_WATER + 0.05);
		// With each toll the fire grows under them: the water steams, then simmers, then boils.
		int[] tolls = {TOLL_1, TOLL_2, TOLL_3};
		double[] flames = {0.5, 0.7, 0.9};
		for (int i = 0; i < tolls.length; i++) {
			at(tolls[i], reshape("ct_fire", 8, flame(flames[i])),
				in() + "playsound minecraft:item.firecharge.use master @a " + centre(0.3) + " 1.5 " + num(0.6 + 0.15 * i),
				in() + "particle minecraft:flame " + centre(0.25) + " 0.5 0.1 0.5 0.02 " + (10 + 8 * i) + " force");
		}
		for (int t = TOLL_1 + 2; t < (dies ? LEAVE : STRIKE); t += 3) {
			// (Once they have gone under it simmers down again, and steams only a little by the time something comes up: it
			// is to be seen.)
			int heat = t < TOLL_2 ? 1 : t < TOLL_3 ? 2 : t < STRIKE ? 3 : t < BOIL_GONE + 6 ? 4 : t < STRIKE + 34 ? 2 : 1;
			List<String> hot = new ArrayList<>();
			hot.add(in() + "particle minecraft:cloud " + centre(POT_WATER + 0.2) + " 0.35 0.08 0.35 0.01 " + heat + " force");
			if (heat >= 2) {
				hot.add(in() + "particle minecraft:bubble_pop " + surface + " 0.4 0.02 0.4 0.01 " + 3 * heat + " force");
			}
			if (heat >= 3 && t % 2 == 0) {
				hot.add(in() + "particle minecraft:splash " + surface + " 0.4 0.02 0.4 0 " + 2 * heat + " force");
				hot.add(in() + "playsound minecraft:block.bubble_column.upwards_inside master @a " + centre(1) + " 1.2 " + num(0.8 + (t % 3) * 0.15));
			}
			if (heat == 4 && t % 3 == 0) {
				hot.add(in() + "particle minecraft:campfire_cosy_smoke " + centre(POT_WATER + 0.4) + " 0.3 0.1 0.3 0.01 1 force");
			}
			at(t, hot);
		}
		// At the third toll they try to climb out (the pack's doing), and are rapped back in with the paddle.
		at(TOLL_3 + 12, hurt(CONDEMNED), in() + "playsound minecraft:block.wood.hit master @a " + centre(1.8) + " 2 0.8",
			in() + "particle minecraft:splash " + surface + " 0.4 0.05 0.4 0 30 force",
			in() + "playsound minecraft:entity.generic.splash master @a " + centre(1) + " 1.5 1");
		if (dies) {
			// A rolling boil: they thrash in it.
			for (int scald : new int[] {STRIKE, STRIKE + 6}) {
				at(scald, hurt(CONDEMNED), in() + "playsound minecraft:entity.player.hurt_on_fire master @a " + centre(1.5) + " 2 " + (scald == STRIKE ? "0.9" : "0.8"));
			}
			at(STRIKE, in() + "particle minecraft:poof " + centre(POT_WATER + 0.3) + " 0.4 0.15 0.4 0.03 14 force",
				in() + "playsound minecraft:block.lava.extinguish master @a " + centre(1) + " 1.5 0.7");
			// The paddle comes down on their head (the pack's doing), and pushes them under...
			int under = BOIL_GONE - BOIL_UNDER;
			for (int i = 0; i < under; i++) {
				at(BOIL_UNDER + i, nudge(CONDEMNED, -1.25 / under));
			}
			at(BOIL_UNDER + 2, in() + "playsound minecraft:block.wood.hit master @a " + centre(2.2) + " 2 0.6");
			// ...and their hand, the last of them, goes down after: all the way down, out through the bottom of the pot and
			// under the floor (the water hides nothing, and when the pot goes nothing of them may be left standing in the
			// floor where it stood).
			for (int i = 0; i < 8; i++) {
				at(BOIL_GONE + 4 + i, nudge(CONDEMNED, -BOILED_AWAY / 8));
			}
			at(BOIL_GONE, in() + "playsound minecraft:entity.player.death master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:bubble_pop " + surface + " 0.3 0.05 0.3 0.02 40 force");
			// What comes up again, bobbing, is a skull.
			int up = STRIKE + 36;
			at(up, skull(xyz(c.x() + 0.1, c.y() + POT_WATER - 0.4, c.z() + 0.15), transform(0, 0, 0, aboutZ(12), 1, 1, 1), 5, EXEC, "ct_pot", "ct_skull"));
			at(up + 2, "execute as @e[tag=ct_skull] at @s run tp @s ~ ~0.5 ~",
				in() + "playsound minecraft:entity.fishing_bobber.splash master @a " + centre(1.2) + " 2 0.8",
				in() + "particle minecraft:splash " + surface + " 0.2 0.05 0.2 0 20 force");
			for (int t = up + 8; t < LEAVE - 4; t += 6) {
				boolean dips = t / 6 % 2 == 0;
				at(t, reshape("ct_skull", 6, transform(0, dips ? -0.04 : 0.02, 0, aboutZ(dips ? -10 : 12), 1, 1, 1)));
			}
		} else {
			// The fire goes out under them, with a hiss and a cloud of smoke: the water is only warm.
			survivorChest = POT_FLOOR + 1.25;
			at(STRIKE, "kill @e[tag=ct_fire]", in() + "playsound minecraft:block.fire.extinguish master @a " + centre(0.3) + " 2 0.7",
				in() + "playsound minecraft:block.lava.extinguish master @a " + centre(0.3) + " 1.5 1",
				in() + "particle minecraft:large_smoke " + centre(0.3) + " 0.6 0.15 0.6 0.02 30 force",
				in() + "particle minecraft:cloud " + centre(0.4) + " 0.6 0.1 0.6 0.02 20 force");
			for (int t = STRIKE + 4; t < RISE_FROM; t += 5) {
				at(t, in() + "particle minecraft:smoke " + centre(0.3) + " 0.6 0.1 0.6 0.01 4 force",
					in() + "particle minecraft:cloud " + centre(POT_WATER + 0.2) + " 0.35 0.08 0.35 0.01 1 force");
			}
			// When the cauldron goes, they are left standing where it was.
			for (int i = 0; i < 3; i++) {
				at(LEAVE + i, nudge(CONDEMNED, -POT_FLOOR / 3));
			}
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_pot", below, 18);
		at(LEAVE, in() + "playsound minecraft:block.anvil.break master @a " + centre(0) + " 1 0.5");
		// The executioner steps down as its box goes, and is gone.
		for (int i = 0; i < 4; i++) {
			at(LEAVE + i, nudge(EXECUTIONER, -STEP_TALL / 4));
		}
		executionerLeaves(END - 4, sx, sz);
	}

	/** A flame under the cauldron, so tall. */
	private static String flame(double tall) {
		return transform(-0.3, 0, -0.3, NO_ROTATION, 0.6, tall, 0.6);
	}

	/** A skull, as an item display (what the cauldron leaves). */
	private String skull(String pos, String transformation, int teleportTicks, String... tags) {
		return in() + "summon minecraft:item_display " + pos + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "item_display:\"fixed\",teleport_duration:"
			+ teleportTicks + ",item:{id:\"minecraft:skeleton_skull\",count:1},transformation:" + transformation + "}";
	}
}
