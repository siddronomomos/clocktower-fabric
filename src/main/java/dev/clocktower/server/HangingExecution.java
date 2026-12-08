package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The gallows. They come up out of the floor standing on a stool, the noose round their neck, and the executioner
 * kicks the stool away. They drop, kick, and hang still; or the rope snaps and they land on their feet.
 */
final class HangingExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_HANG_DIES = "ct.body.hang.dies";
	static final String BODY_HANG_SURVIVES = "ct.body.hang.survives";

	/** The stool of the gallows is kicked away a tick after the strike, and the condemned drops. */
	static final int HANG_DROP = STRIKE + 1;

	/**
	 * How far behind the middle of the condemned's neck the noose's knot is, and the rope that goes up from it: just
	 * behind their head (a player's head reaches 0.234 back, and turns a little further back when they look round).
	 */
	static final double NOOSE_KNOT = 0.3;
	/** A player's head reaches this far back, and to either side, from the middle of their neck. */
	static final double HEAD_HALF = 0.234;
	/**
	 * The noose, from the middle of their neck: its loop under their chin and round the back of their neck (as wide as
	 * their neck is), and its knot at the nape, behind their head. Each is x, y, z, then width, height and depth.
	 */
	private static final double[][] NOOSE = {
		{-0.2, -0.05, 0.11, 0.4, 0.06, 0.04},
		{-0.2, -0.05, -0.15, 0.4, 0.06, 0.04},
		{-0.06, -0.06, -NOOSE_KNOT - 0.06, 0.12, 0.22, 0.21}};
	/** The top of the noose's knot, over the middle of their neck, where the rope goes up from it. */
	private static final double KNOT_TOP = 0.16;
	/** How tall the stool under the gallows is. */
	private static final double STOOL = 0.5;
	/** How tall the gallows is, and how high the underside of its beam. */
	private static final double GALLOWS_TALL = 3.0;
	private static final double GALLOWS_BEAM = 43.0 / 16;

	HangingExecution(CircleStage stage) {
		super(stage, new Staging(-32, 1.5, 3.2, new double[] {-0.1, 1.62, -0.3}, HANG_DROP + 18));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.9;
		double stool = STOOL;
		double drop = 0.15;
		// The condemned faces south; the post is behind them and the executioner beside the stool, to the west.
		double ex = c.x() - 1.15;
		double ez = c.z() + 0.15;
		List<String> start = new ArrayList<>();
		start.add(standIn(xyz(c.x(), c.y() + stool + below, c.z()), 0, seat, dies ? BODY_HANG_DIES : BODY_HANG_SURVIVES, EXEC, CONDEMNED));
		// Their name is over the gallows.
		start.add(nameOver(seat, 0, GALLOWS_TALL + 0.2, -0.1));
		// The gallows: a post on its foot behind them, and the beam that reaches from its top over their head, on a brace.
		double beam = GALLOWS_BEAM;
		start.add(model("gallows", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_gallows"));
		// The rope comes straight down from the beam, behind their head, to the noose's knot at the back of their neck
		// (and reaches far enough up into the beam to stay in it when they drop); the noose's loop goes round their neck,
		// under their chin.
		// (Each is placed at their neck, in the air: a display is drawn in the light of the block it is placed in, and
		// one placed at the floor would go black when it drops into it with them.)
		double neck = c.y() + stool + 1.4 + below;
		double ropeTop = beam + 0.28 - stool - 1.4;
		start.add(rope(c.x(), neck, c.z(), -0.03, KNOT_TOP - 0.02, -NOOSE_KNOT - 0.03, 0.06, ropeTop - KNOT_TOP + 0.02, 0.06, 20, EXEC,
			"ct_gallows", "ct_rope"));
		for (double[] piece : NOOSE) {
			start.add(rope(c.x(), neck, c.z(), piece[0], piece[1], piece[2], piece[3], piece[4], piece[5], 20, EXEC, "ct_gallows", "ct_noose"));
		}
		// The stool they stand on: a seat on four legs. (Its model is drawn about its own middle: it tumbles.)
		start.add(model("stool", c.x(), c.y() + below, c.z(), shape(0, stool / 2, 0, Quat.NONE, 1, 1, 1), 20, EXEC, "ct_gallows", "ct_stool"));
		start.addAll(executioner(dies ? "Executioner.kick.dies" : "Executioner.kick.survives", null, ex, ez, -90));
		at(0, start);
		riseWith(List.of(CONDEMNED), -below, 20, "ct_gallows");
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		for (int toll : new int[] {TOLL_1, TOLL_2, TOLL_3}) {
			at(toll + 6, in() + "playsound minecraft:block.ladder.step master @a " + centre(3) + " 1.5 0.5");
		}
		// The executioner kicks the stool away (the kick is the pack's doing): it tumbles off across the floor.
		at(STRIKE, in() + "playsound minecraft:entity.zombie.attack_wooden_door master @a " + centre(0) + " 1.2 1.3",
			reshape("ct_stool", 3, shape(0.55, 0.55, -0.55, Quat.about(-1, 0, -1, 45).times(Quat.about(0, 1, 0, 22.5)), 1, 1, 1)));
		// It tumbles away to the north-east, behind the gallows as the camera sees it (not to the camera's feet), and
		// comes to rest on one of its sides (it is ten pixels across): turned an eighth round as it goes over.
		at(STRIKE + 3, reshape("ct_stool", 3, shape(1.2, 0.3125, -1.2, Quat.about(-1, 0, -1, 90).times(Quat.about(0, 1, 0, 45)), 1, 1, 1)));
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
			// Hanging still, the body turns slowly on the rope, one way and back, and the noose with it. The rope hangs
			// behind their head, so they turn about it, and it stays where it hangs.
			for (int t = HANG_DROP + 22; t < LEAVE; t += 3) {
				double yaw = 24 * Math.sin((t - HANG_DROP - 22) / 9.0);
				double turn = Math.toRadians(yaw);
				double[] hangs = turnedXz(c.x() - NOOSE_KNOT * Math.sin(turn), c.z() - NOOSE_KNOT + NOOSE_KNOT * Math.cos(turn));
				String place = num(hangs[0]) + " ~ " + num(hangs[1]) + " " + num(yaw(yaw)) + " 0";
				at(t, "execute as @e[tag=" + CONDEMNED + ",limit=1] at @s run tp @s " + place,
					"execute as @e[tag=ct_noose] at @s run tp @s " + place);
			}
		} else {
			// The rope snaps: a stub is left on the beam, the rest comes down with them, its end falling from the knot down
			// their back, and they land on their feet.
			survivorChest = 1.25;
			at(HANG_DROP, "kill @e[tag=ct_rope]",
				rope(c.x(), c.y() + 3.0, c.z(), -0.03, 0, -NOOSE_KNOT - 0.03, 0.06, 0.55, 0.06, 20, EXEC, "ct_gallows"),
				rope(c.x(), c.y() + stool + 1.4, c.z(), -0.03, -0.5, -0.21, 0.06, 0.46, 0.06, 4, EXEC, "ct_gallows", "ct_noose"),
				in() + "particle minecraft:block{block_state:\"minecraft:oak_planks\"} " + xyz(c.x(), c.y() + 2.7, c.z() - NOOSE_KNOT)
					+ " 0.05 0.3 0.05 0.05 20 force",
				in() + "playsound minecraft:item.lead.break master @a " + centre(2) + " 2 0.7",
				in() + "playsound minecraft:item.shield.block master @a " + centre(2) + " 1.5 1.2");
			for (int i = 0; i < 4; i++) {
				at(HANG_DROP + i, nudge(CONDEMNED, -stool / 4));
			}
			glide(HANG_DROP + BODY_LAG, "ct_noose", -stool, 4);
			at(HANG_DROP + 5, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 2 0.9");
			// Untied, they put a hand to their neck and pull the noose off, before they look up and throw their arms up
			// (with its knot behind their head, a head thrown back would go through it).
			at(RISE_FROM + 9, "kill @e[tag=ct_noose]",
				in() + "particle minecraft:block{block_state:\"minecraft:oak_planks\"} " + centre(1.45) + " 0.12 0.06 0.12 0.05 12 force",
				in() + "playsound minecraft:item.lead.untied master @a " + centre(1.4) + " 1.5 1");
		}
		// The gallows sinks back into the floor, and takes the body with it.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), below, 20, "ct_gallows");
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, ez);
	}
}
