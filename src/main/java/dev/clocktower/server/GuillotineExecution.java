package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The guillotine. It rises from the floor; the condemned is laid face down on its plank with their head through
 * the lunette; the executioner pulls the rope and the blade falls. Their head drops out and rolls away; or the
 * blade jams half way.
 */
final class GuillotineExecution extends Execution {
	/** The blade is through at this tick; the animation pack's clips keep this time too. */
	static final int BLADE_CHOP = STRIKE + 4;

	/**
	 * Spared at the guillotine, they are slid back out of the lunette still lying down; they get up on the plank (a
	 * mannequin takes about eleven ticks to get up from lying down), then step down onto the floor, and only then throw
	 * their arms up.
	 */
	static final int GUILLOTINE_UP = RISE_FROM + 5;
	static final int GUILLOTINE_STEP = GUILLOTINE_UP + 12;

	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_GUILLOTINE_DIES = "ct.body.guillotine.dies";
	static final String BODY_GUILLOTINE_SURVIVES = "ct.body.guillotine.survives";

	/** The top of the guillotine's plank over the floor, and where a body lying on it is (Minecraft lays it 0.3 up). */
	private static final double PLANK_TOP = 0.5;
	private static final double LYING_ON_PLANK = 0.325;
	/**
	 * The guillotine's blade: how high over the floor its lowest corner hangs, under the beam, and how far it falls. Its
	 * edge slants: it stops with its lowest corner under the board, and all of its edge below the neck of the body lying
	 * there. And how far it falls before it jams.
	 */
	private static final double BLADE_UP = 31.0 / 16;
	private static final double BLADE_FALLS = BLADE_UP - 0.3;
	private static final double BLADE_JAMS = 0.6;
	/**
	 * The top of the lunette (the wooden collar that holds their neck): the tag of the bar that comes down over it and
	 * lifts to let a survivor out, and how high over the floor that model's own floor is.
	 */
	private static final String LUNETTE_TOP = "ct_lunette";
	private static final double LUNETTE_TOP_AT = 13.0 / 16;

	/** How tall the guillotine is. */
	private static final double GUILLOTINE_TALL = 3.0;
	/**
	 * The guillotine's pull rope: how far north of the middle it hangs (where the executioner's raised hand is), how high
	 * it hangs from (the top of the posts), and how far below that its end is when the executioner reaches up for it,
	 * pulls it down, and yanks a jammed one back up a little: where the pack's clip has the hand (an arm 12 pixels long
	 * from a shoulder 22 up, at -2.6, -0.7 and -1.7 radians: 2.02, 0.8 and 1.47 over the floor).
	 */
	private static final double PULL_AT = -1.12;
	private static final double PULL_FROM = 2.7;
	private static final double PULL_REACHED = 0.68;
	private static final double PULL_PULLED = 1.9;
	private static final double PULL_YANKED = 1.23;
	private static final String PULL_ROPE = "ct_pull";

	GuillotineExecution(CircleStage stage) {
		super(stage, new Staging(-62, 1.15, 3.2, new double[] {0.05, 1.55, -0.15}, BLADE_CHOP));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -3.6;
		double ez = c.z() - 1.6;
		List<String> start = new ArrayList<>();
		// They lie face down on the plank from the start, their neck under the blade and their head inside the lunette,
		// and come up out of the floor with the guillotine.
		start.add(standInLying("swimming", xyz(c.x() - 0.33, c.y() + LYING_ON_PLANK + below, c.z()), -90, seat,
			dies ? BODY_GUILLOTINE_DIES : BODY_GUILLOTINE_SURVIVES, EXEC, CONDEMNED));
		// Their name is before the guillotine's beam, like a plate on it: clear of the blade and of whoever gets up from
		// under it. (It is well in front of the beam: a name turns to face whoever reads it, and one any nearer the beam
		// would have an end of it inside the beam. Over the beam, the beam's near end would hide it from the camera,
		// which looks up at it.)
		start.add(nameOver(seat, 0.65, GUILLOTINE_TALL - 0.45, 0));
		// The guillotine: two posts on their feet, the board the condemned lies on, west of the blade, and just east of the
		// blade the lunette, the wooden collar that holds their neck: a board across the guillotine between its posts with
		// a bite out of it, so that their head shows beyond it. Across the posts' tops, the beam.
		start.add(model("guillotine", c.x(), c.y() + below, c.z(), 20, EXEC, "ct_frame"));
		// The lunette's top bar comes down over their neck, and lifts to let a survivor out.
		start.add(model("lunette_top", c.x(), c.y() + LUNETTE_TOP_AT + below, c.z(), 20, EXEC, "ct_frame", LUNETTE_TOP));
		// The blade hangs under the beam: steel with a slanting edge, under a heavy block of wood.
		start.add(model("blade", c.x(), c.y() + BLADE_UP + below, c.z(), 20, EXEC, "ct_blade"));
		// The rope that holds the blade up comes down from an arm at the end of the beam, beside the post on the
		// executioner's side (where it shows against what is behind it, not against the post), to where the executioner
		// reaches up for it. Pulled, it comes down with their hand.
		start.add(model("rope", c.x() - RIGHT_HAND, c.y() + PULL_FROM + below, c.z() + PULL_AT, pullRope(PULL_REACHED), 20, EXEC, "ct_frame", PULL_ROPE));
		// The executioner faces the guillotine from the north, its right hand (on its west) under the rope.
		start.addAll(executioner(dies ? "Executioner.rope.dies" : "Executioner.rope.survives", null, c.x(), ez, 0));
		at(0, start);
		riseWith(List.of(CONDEMNED), -below, 20, "ct_frame", "ct_blade");
		at(2, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		at(24, in() + "playsound minecraft:block.chain.place master @a " + centre(0) + " 2 0.7");
		// The executioner reaches up for the rope while the bell tolls, and pulls it down (the pack's doing); the rope
		// comes down with its hand.
		at(STRIKE, in() + "playsound minecraft:block.chain.break master @a " + centre(0) + " 2 0.8");
		at(STRIKE - 1, reshape(PULL_ROPE, 3, pullRope(PULL_PULLED)));
		if (dies) {
			glide(STRIKE + 1, "ct_blade", -BLADE_FALLS, 3);
			String mouth = xyz(c.x() + 0.7, c.y() + 0.6, c.z());
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 1.5 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.7",
				blood(mouth, 50), gore(mouth, 16),
				// Their head drops out of the lunette (from where it was, in the hole)...
				head(xyz(c.x() + 0.86, c.y() + 0.25, c.z()), seat, transform(-0.55, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
			at(STRIKE + 6, reshape("ct_head", 3, transform(0, 0, 0, NO_ROTATION, 1, 1, 1)));
			// ...and rolls away across the floor: north, across the picture (not to the camera's feet), to the executioner's.
			for (int i = 1; i <= 5; i++) {
				at(STRIKE + 5 + i * 4, reshape("ct_head", 4, transform(0, 0, -0.33 * i, Quat.aboutX(-90 * i).snbt(), 1, 1, 1)),
					blood(xyz(c.x() + 0.86, c.y() + 0.15, c.z() - 0.33 * i), 4));
			}
			at(STRIKE + 12, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(STRIKE + 6, c.x() + 0.8, c.y(), c.z(), 1.3, 34, EXEC, "ct_pool");
		} else {
			// The blade jams half way down.
			survivorChest = 0.75;
			glide(STRIKE + 1, "ct_blade", -BLADE_JAMS, 3);
			at(STRIKE + 4, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.6");
			// The executioner yanks the jammed rope twice more: up a little, and down again.
			for (int yank : new int[] {98, 105}) {
				at(yank, reshape(PULL_ROPE, 2, pullRope(PULL_YANKED)));
				at(yank + 3, reshape(PULL_ROPE, 1, pullRope(PULL_PULLED)));
			}
			// The lunette's top bar lifts off their neck...
			glide(RISE_FROM - 3, LUNETTE_TOP, 0.4, 3);
			at(RISE_FROM - 3, in() + "playsound minecraft:block.wooden_trapdoor.open master @a " + centre(1) + " 1.5 0.7");
			// ...and they are let up: slid back out of the lunette along the plank, still lying down; they get up on the plank
			// (standing up from lying takes a mannequin about eleven ticks: moved sideways meanwhile, it would fly out half
			// lying), rising from lying on it to standing on it as they do; and they step down out of the guillotine onto
			// the floor beside it, turning to the circle as they go.
			double out = 0.55;
			int slide = GUILLOTINE_UP - RISE_FROM - 1;
			for (int i = 1; i <= slide; i++) {
				double part = (double) i / slide;
				at(RISE_FROM + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(c.x() - 0.33 - out * part, c.y() + LYING_ON_PLANK, c.z()) + " " + num(yaw(-90)) + " 0");
			}
			at(GUILLOTINE_UP, stoodUp(CONDEMNED, xyz(c.x() - 0.33 - out, c.y() + LYING_ON_PLANK, c.z()), -90));
			follow(CONDEMNED, GUILLOTINE_UP, GUILLOTINE_STEP - 1, t -> (PLANK_TOP - LYING_ON_PLANK) * (1 - stillLying(t - GUILLOTINE_UP)));
			int steps = 5;
			for (int i = 1; i <= steps; i++) {
				double part = (double) i / steps;
				double x = c.x() - 0.33 - out + (out - 0.3) * part;
				at(GUILLOTINE_STEP - 1 + i, in() + "tp @e[tag=" + CONDEMNED + ",limit=1] " + xyz(x, c.y() + PLANK_TOP * (1 - part) + 0.15 * Math.sin(Math.PI * part),
					c.z() + 1.35 * part) + " " + num(yaw(-90 + 90 * part)) + " 0");
			}
			at(RISE_FROM + 2, in() + "playsound minecraft:block.wood.step master @a " + centre(0) + " 1.5 0.8");
			at(GUILLOTINE_STEP + steps - 1, in() + "playsound minecraft:entity.player.small_fall master @a " + centre(0) + " 1.5 0.9");
		}
		// The guillotine sinks back into the floor, and takes the body with it.
		sinkWith(LEAVE, dies ? List.of(CONDEMNED) : List.of(), below, 20, "ct_frame");
		intoTheFloor(LEAVE + BODY_LAG, "ct_blade", below - 3, 20);
		at(LEAVE, in() + "playsound minecraft:block.wood.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, c.x(), ez);
	}

	/** The guillotine's pull rope, hanging {@code down} blocks from the top of the posts (and reaching up into the arm it hangs from). */
	private static String pullRope(double down) {
		return ropeShape('y', -0.03, -down, -0.03, 0.06, down + 0.1, 0.06);
	}
}
