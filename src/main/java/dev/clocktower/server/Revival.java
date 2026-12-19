package dev.clocktower.server;

import dev.clocktower.server.CircleStage.Playing;
import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * A player comes back to life, at their seat: a column of light comes down, an angel descends beside the seat,
 * the player's soul floats down the light into the seat, and in a burst of light they sit there again, alive.
 * The angel blesses them and rises away.
 */
final class Revival extends Show {
	/** How long a revival takes, and when the revived player sits in their seat again. */
	static final int REVIVE_END = 104;
	static final int REVIVE_BACK = 60;

	/** At dawn, one revival starts this long after the one before: once that has ended, and a moment has passed. */
	static final int EVERY = REVIVE_END + 8;

	/** Every prop of a revival has this tag, plus one for that revival. */
	static final String REVIVE = "ct_revive";

	/** A revived player, alive in their seat again. */
	static final String BODY_REVIVED = "ct.body.revived";

	/** A revival that begins {@code delay} ticks from now. */
	Revival(CircleStage stage, int delay) {
		super(stage, delay);
	}

	/** Shows the revival at the player's seat. */
	void play(SeatView seat) {
		Spot s = spot(seat);
		if (s == null || !stage.settings().executionAnimation()) {
			return;
		}
		String tag = REVIVE + "_" + seat.seatId();
		String angel = tag + "_angel";
		String soul = tag + "_soul";
		String body = tag + "_body";
		String light = tag + "_light";
		double[] foot = s.point(0, 0, 0);
		double[] beside = s.point(0.5, 1.3, 6.5);
		float in = s.facingIn();
		// Everyone sees it from inside the circle, a little above and to one side of the seat, the angel on the other.
		Camera camera = new Camera(s.point(-3.9, -1.6, 2.4 + EYE), s.point(0.2, 0.5, 1.4));
		// Their seat stays a dead player's until they sit in it again, alive.
		Playing playing = watched(seat, camera, REVIVE_END, REVIVE_BACK);
		// The voting clock and the words over the middle are out of the picture, and the name over the seat.
		clockOutOfSight();
		List<String> start = new ArrayList<>();
		start.add(seatLabel(seat, false));
		start.add(prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 12, 0.9, 10, LIT, REVIVE, tag, light));
		start.add(in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 1.2");
		// The angel: a figure in white with golden hair (its halo and wings are the pack's), turned a little towards the seat.
		double turn = Math.toRadians(30);
		float towards = CircleStage.yawToward(-s.ox() * Math.cos(turn) + s.oz() * Math.sin(turn), -s.oz() * Math.cos(turn) - s.ox() * Math.sin(turn));
		start.add(figure(xyz(beside[0], beside[1], beside[2]), towards, "angel", CircleStage.ANGEL_NAME, null, REVIVE, tag, angel));
		at(0, start);
		glide(2, light, -12, 10);
		// The angel comes down beside the seat, beating its wings (the wings are the pack's doing).
		drift(3, angel, -6.0, 30);
		for (int t = 4; t < 64; t += 4) {
			at(t, in() + "particle minecraft:end_rod " + s.at(0, 0, 0.5 + (t % 12) * 0.4) + " 0.25 1.5 0.25 0.01 4 force");
		}
		// Their soul floats down the light into the seat.
		at(18, standIn(s.at(0, 0, 5.3), in, seat, CircleStage.SOUL_RETURN_NAME, REVIVE, tag, soul),
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 3) + " 2 0.8");
		drift(20, soul, -5.0, 38);
		// A burst of light, and they sit there again, alive.
		vanish(REVIVE_BACK - 1, soul);
		at(REVIVE_BACK, standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), in, seat, BODY_REVIVED, REVIVE, tag, body),
			"ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat),
			in() + "particle minecraft:totem_of_undying " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.45 90 force",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.2 0.5 0.2 0.12 40 force",
			in() + "playsound minecraft:item.totem.use master @a " + s.at(0, 0, 1) + " 1.5 1.1");
		// They gasp, alive.
		at(REVIVE_BACK + 1, in() + "playsound minecraft:entity.player.breath master @a " + s.at(0, 0, 1) + " 2 1.1");
		at(64, in() + "particle minecraft:heart " + s.at(0, 0, 1.6) + " 0.4 0.3 0.4 0 6 force");
		// The angel raises its arms over them (the pack's doing), and rises away.
		at(70, in() + "playsound minecraft:block.beacon.power_select master @a " + s.at(0, 0, 1) + " 2 1.4",
			in() + "particle minecraft:happy_villager " + s.at(0, 0, 1) + " 0.5 0.6 0.5 0 14 force");
		drift(78, angel, 6.0, 20);
		at(98, in() + "particle minecraft:cloud " + xyz(beside[0], beside[1], beside[2]) + " 0.4 0.4 0.4 0.02 25 force");
		vanish(98, angel);
		glide(92, light, 12, 10);
		vanish(REVIVE_END - 4, body);
		stage.over(playing, tag);
	}
}
