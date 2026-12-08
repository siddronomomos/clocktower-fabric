package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The grave. A plot of earth rises from the floor with the condemned lying in its pit, under a headstone, and the
 * executioner beside it with a spade. A spadeful of earth with each toll: their legs, their waist, their chest;
 * and a last one, over their face. A hand still reaches out of the earth, and slips under. Or, buried, they are
 * spared: and come up out of the earth on their feet.
 */
final class BurialExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_GRAVE_DIES = "ct.body.grave.dies";
	static final String BODY_GRAVE_SURVIVES = "ct.body.grave.survives";

	/**
	 * In the grave: the hand that still reaches out of the earth slips under between these ticks; spared, they burst
	 * out of the earth at this tick, and stand in the open by that one.
	 */
	static final int GRAVE_HAND_FROM = STRIKE + 8;
	static final int GRAVE_HAND_TO = STRIKE + 18;
	static final int GRAVE_BURST = RISE_FROM;
	static final int GRAVE_OUT = GRAVE_BURST + 12;

	/** The floor of the grave's pit, and its turf, over the ground. */
	private static final double PIT_FLOOR = 1.0 / 16;
	private static final double TURF = 10.0 / 16;
	/**
	 * A body lying on its back is drawn about its own middle line, its feet where it "is": how high that is when they lie
	 * on the pit's floor, and how far south of the middle their feet are (their head is to the north).
	 */
	private static final double LIES_UP = PIT_FLOOR + 0.2;
	private static final double FEET_SOUTH = 15.0 / 16;
	/** Where each spadeful of earth lands, feet to head (south of the middle), and how far under the pit's floor it waits. */
	private static final double[] SPADEFULS = {13.5 / 16, 4.5 / 16, -4.5 / 16, -13.5 / 16};
	private static final double EARTH_UNDER = 10.5 / 16;
	/** Where the executioner stands with its spade, west of the grave, and how far west of the middle the heap it digs from is. */
	private static final double[] DIGGER = {-1.6, 0.1};
	private static final double HEAP_AT = -1.05;
	/** How far north of the middle the headstone stands. */
	private static final double STONE_AT = -1.25;

	BurialExecution(CircleStage stage) {
		// Seen from over the foot of the grave, high up, looking down into it.
		super(stage, new Staging(0, 2.6, 1.85, new double[] {0, 0.4, -0.6}, GRAVE_HAND_TO));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		double below = -1.9;
		double ex = c.x() + DIGGER[0];
		double ez = c.z() + DIGGER[1];
		List<String> start = new ArrayList<>();
		// They lie on their back in the pit, their head to the north, under the stone. (As its yaw grows, a figure lying
		// on its back turns the other way round from one on its feet: so its yaw is turned back twice over.)
		start.add(standInLying("sleeping", xyz(c.x(), c.y() + LIES_UP + below, c.z() + FEET_SOUTH), (float) (-90 - 2 * turned), seat,
			dies ? BODY_GRAVE_DIES : BODY_GRAVE_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 0, 1.85, STONE_AT));
		start.add(model("grave", c.x(), c.y() + below, c.z(), 16, EXEC, "ct_grave"));
		start.add(model("headstone", c.x(), c.y() + TURF + below, c.z() + STONE_AT, 16, EXEC, "ct_grave"));
		start.add(in() + "summon minecraft:text_display " + xyz(c.x(), c.y() + TURF + 0.52 + below, c.z() + STONE_AT + 0.105) + " {Tags:[" + tags(EXEC, "ct_grave")
			+ "]," + turnedDisplay() + "teleport_duration:16,background:0,text:{text:\"R.I.P.\",color:\"#26262B\"},transformation:"
			+ transform(0, 0, 0, NO_ROTATION, 0.55, 0.55, 0.55) + "}");
		start.add(model("heap", c.x() + HEAP_AT, c.y() + below, ez, heap(1), 16, EXEC, "ct_grave", "ct_heap"));
		// The earth that will go in: four spadefuls, waiting under the pit.
		for (int i = 0; i < SPADEFULS.length; i++) {
			start.add(modelLit(SKY_LIGHT, "earth", c.x(), c.y() + PIT_FLOOR - EARTH_UNDER + below, c.z() + SPADEFULS[i], STANDING, 16, EXEC, "ct_grave", "ct_earth",
				"ct_earth" + i));
		}
		start.addAll(executioner(dies ? "Executioner.spade.dies" : "Executioner.spade.survives", "minecraft:iron_shovel", ex, ez, -90));
		at(0, start);
		riseWith(List.of(CONDEMNED), -below, 16, "ct_grave");
		at(2, in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0) + " 2 0.5");
		// For the first spadeful the camera lies in the grave with them, and looks up at who is burying them: until the
		// earth flies. (It is back above before they lift their head to look at what landed on them: into the camera.)
		cut(TOLL_1 - 12, cameraAt(c.x() + 0.05, c.y() + TURF + 0.03, c.z() - 0.5, ex + 0.3, c.y() + 1.55, ez - 0.2));
		cut(TOLL_1 + 4, camera);
		// A spadeful with each toll, and a last one after: their legs, their waist, their chest, their face.
		int[] spades = {TOLL_1, TOLL_2, TOLL_3, STRIKE};
		String heap = xyz(c.x() + HEAP_AT, c.y() + 0.3, ez);
		String dirt = in() + "particle minecraft:block{block_state:\"minecraft:coarse_dirt\"} ";
		for (int i = 0; i < spades.length; i++) {
			int t = spades[i];
			String lands = xyz(c.x(), c.y() + TURF + 0.2, c.z() + SPADEFULS[i]);
			at(t - 7, reshape("ct_heap", 5, heap(1 - 0.24 * (i + 1))), in() + "playsound minecraft:item.shovel.flatten master @a " + heap + " 1.5 0.7",
				dirt + heap + " 0.15 0.1 0.2 0.05 8 force");
			// The earth flies off the spade (the swing is the pack's doing), lands on them, and stays.
			at(t, dirt + xyz(c.x() - 0.45, c.y() + 1.35, c.z() + SPADEFULS[i] * 0.6) + " 0.2 0.15 0.2 0.05 16 force");
			at(t + 2, dirt + lands + " 0.25 0.1 0.15 0.05 30 force", in() + "playsound minecraft:block.rooted_dirt.place master @a " + lands + " 2 0.6",
				in() + "playsound minecraft:block.gravel.fall master @a " + lands + " 1.5 0.7");
			glide(t + 3, "ct_earth" + i, EARTH_UNDER, 5);
		}
		// Their hand still reaches out of the earth; it shakes, and slips under (they are drawn down into the ground).
		int sinks = GRAVE_HAND_TO - GRAVE_HAND_FROM;
		for (int i = 0; i < sinks; i++) {
			at(GRAVE_HAND_FROM + i - BODY_LAG, nudge(CONDEMNED, -0.6 / sinks));
		}
		at(STRIKE + 4, in() + "playsound minecraft:entity.player.hurt master @a " + centre(0.3) + " 1 0.5");
		if (dies) {
			at(GRAVE_HAND_TO, in() + "playsound minecraft:entity.player.death master @a " + centre(0.3) + " 1 0.5");
			// The earth is heaped up over them, and patted flat with the back of the spade (the pack's doing). And a
			// flower, for what that is worth.
			glide(STRIKE + 22, "ct_earth", 0.1, 6);
			for (int pat : new int[] {RISE_FROM + 2, RISE_FROM + 8, RISE_FROM + 14}) {
				at(pat, in() + "playsound minecraft:item.shovel.flatten master @a " + centre(0.7) + " 2 0.8",
					dirt + xyz(c.x() - 0.2, c.y() + TURF + 0.15, c.z() + 0.1) + " 0.2 0.03 0.3 0.02 6 force");
			}
			at(LEAVE - 10, prop(c.x() + 0.05, c.y() + TURF + 0.08, c.z() + 0.2, "\"minecraft:wither_rose\"", -0.25, 0, -0.25, 0.5, 0.5, 0.5, 16, SKY_LIGHT, EXEC,
				"ct_grave"), in() + "playsound minecraft:block.grass.place master @a " + centre(0.7) + " 1.5 1.2");
		} else {
			// Spared, as someone is who holds a totem of undying: it comes up out of the grave. Then the earth heaves, and
			// they come up out of it on their feet, the earth falling away from them into the pit.
			survivorChest = TURF + 0.1;
			sparedName = GRAVE_BURST + 6;
			at(GRAVE_BURST - 6, in() + "playsound minecraft:block.gravel.hit master @a " + centre(0.6) + " 2 0.6",
				dirt + centre(TURF + 0.1) + " 0.3 0.05 0.5 0.05 20 force");
			glide(GRAVE_BURST - 5, "ct_earth", 0.08, 3);
			double under = TURF - 1.95;
			at(GRAVE_BURST, stoodUp(CONDEMNED, xyz(c.x(), c.y() + under, c.z()), 0));
			at(GRAVE_BURST, dirt + centre(TURF + 0.2) + " 0.35 0.2 0.6 0.2 70 force",
				in() + "playsound minecraft:block.gravel.break master @a " + centre(0.6) + " 2 0.6",
				in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0.6) + " 2 0.8");
			int rise = GRAVE_OUT - GRAVE_BURST;
			for (int i = 0; i < rise; i++) {
				at(GRAVE_BURST + 1 + i, nudge(CONDEMNED, (PIT_FLOOR - under) / rise));
			}
			for (int i = 0; i < SPADEFULS.length; i++) {
				glide(GRAVE_BURST + 2 + 2 * i, "ct_earth" + (SPADEFULS.length - 1 - i), -(EARTH_UNDER + 0.2), 7);
			}
			for (int t = GRAVE_BURST + 2; t < GRAVE_OUT; t += 2) {
				at(t, dirt + centre(TURF + 0.3) + " 0.3 0.3 0.4 0.1 16 force");
			}
			at(GRAVE_BURST + 3, in() + "playsound minecraft:entity.player.breath master @a " + centre(1) + " 2 0.9");
		}
		intoTheFloor(LEAVE + BODY_LAG, "ct_grave", below, 16);
		at(LEAVE, in() + "playsound minecraft:block.rooted_dirt.break master @a " + centre(0) + " 2 0.5");
		executionerLeaves(END - 4, ex, ez);
	}

	/** The heap of earth beside the grave, with this much of it left. */
	private static String heap(double left) {
		return shape(0, PROP_MIDDLE * left, 0, Quat.NONE, 0.5 + 0.5 * left, left, 0.5 + 0.5 * left);
	}
}
