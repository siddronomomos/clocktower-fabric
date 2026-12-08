package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The clock tower. A small clock tower of dark stone rises out of the ground behind the seat with the player standing
 * on top, while the minute hand of its clock ticks towards twelve. A shadow appears behind them; they turn, and plead.
 * As the clock strikes twelve it pushes them off, and as they fall past the clock its minute hand swings out of the
 * face and runs them through. They hang there, their soul leaves them, and the tower sinks back into the ground.
 */
final class ClockTowerDeath extends NightDeath {
	/**
	 * The clock tower: it has risen with the player on top; the shadow appears behind them; it pushes them, as the clock
	 * strikes; the minute hand swings out of the face and through them as they fall past it; the tower sinks again.
	 */
	static final int CLOCK_TOP = 22;
	static final int CLOCK_SHADOW = 34;
	static final int CLOCK_PUSH = 50;
	static final int CLOCK_STAB = CLOCK_PUSH + 8;
	static final int CLOCK_SINK = 74;

	/** The stand-in's clip: it stands on top of the tower. */
	static final String BODY_NIGHT_CLOCK = "ct.body.night.clock";

	/** How far behind the seat the clock tower's middle is, half its width, how high its deck is, and how deep it starts. */
	private static final double TOWER_OUT = 2.2;
	private static final double TOWER_HALF = 11.0 / 16;
	private static final double TOWER_DECK = 4.0;
	private static final double TOWER_DEPTH = 4.6;
	/** How far from the tower's middle its pinnacles stand (each way), and how high their tops are: a lantern stands on each of the two at the back. */
	private static final double PINNACLES = 11.5 / 16;
	private static final double PINNACLE_TOP = 72.5 / 16;
	/**
	 * The middle of the clock face over the floor, and the hands' lengths from the hub: the minute hand fits the face,
	 * and grows long as it swings out of it.
	 */
	private static final double HUB_UP = 2.75;
	private static final double MINUTE_HAND = 0.56;
	private static final double MINUTE_SPIKE = 1.05;
	private static final double HOUR_HAND = 0.38;
	/** Where the player stands on the deck, and where they end, on the minute hand: how far out from the seat, and how high their feet are. */
	private static final double TOP_OUT = TOWER_OUT - 0.55;
	private static final double SPIKED_OUT = TOWER_OUT - TOWER_HALF - 0.52;
	private static final double SPIKED_UP = HUB_UP - 1.2;

	/**
	 * A piece of a hand of the clock, in the hand's own frame (the hand points along y from its hub): a box from
	 * {@code corner}, {@code size} big, first turned by {@code own} about the point {@code centre}.
	 */
	private record HandPiece(String name, Quat own, double[] centre, double[] corner, double[] size) {
	}

	/** The hour hand: an iron rod. */
	private static final HandPiece HOUR = new HandPiece("hour", Quat.NONE, new double[3], new double[] {-0.03, -0.08, -0.03},
		new double[] {0.06, HOUR_HAND + 0.08, 0.06});

	ClockTowerDeath(CircleStage stage, int delay) {
		super(stage, delay, CLOCK_STAB + 8);
	}

	@Override
	Camera camera(Spot s) {
		// Everything happens up behind the seat, between the tower's deck and its clock: this camera stands further back
		// than the others, low down in front of the seat, and looks up at the tower as it rises (then it is up beside the
		// deck, and before the clock: see the scene).
		return new Camera(s.point(-3.2, 0, 1.2), s.point(TOP_OUT - 0.3, 0, 3.0));
	}

	@Override
	void scene(Spot s, SeatView seat, String tag, String body) {
		String tower = tag + "_tower";
		String minute = tag + "_minute";
		String shadow = tag + "_shadow";
		float in = s.facingIn();
		double[] base = s.point(TOWER_OUT, 0, -TOWER_DEPTH);
		// The face is on the wall that looks at the circle; the hands turn on its hub, a little in front of it.
		double[] wall = s.point(TOWER_OUT - TOWER_HALF, 0, HUB_UP - TOWER_DEPTH);
		double[] hourHub = s.point(TOWER_OUT - TOWER_HALF - 0.08, 0, HUB_UP - TOWER_DEPTH);
		double[] minuteHub = s.point(TOWER_OUT - TOWER_HALF - 0.15, 0, HUB_UP - TOWER_DEPTH);
		List<String> start = new ArrayList<>();
		// Dark stone on a plinth, a cornice and a wooden deck on top, a pinnacle at each corner, and a soul lantern on each
		// of the two at the back. (x is to the right as seen from the middle of the circle, z towards it.)
		start.add(towerModel("tower_low", base, in, 0, STANDING, NIGHT, tag, tower));
		start.add(towerModel("tower_high", base, in, 3, STANDING, NIGHT, tag, tower));
		for (double x : new double[] {-PINNACLES - 0.3, PINNACLES - 0.3}) {
			start.add(towerBlock(base, in, "\"minecraft:soul_lantern\"", x, PINNACLE_TOP, -PINNACLES - 0.3, 0.6, 0.6, 0.6, LIT, NIGHT, tag, tower));
		}
		// The clock: a gold frame round a pale face with a mark at each hour, the hour hand at four, the minute hand at
		// nine, and a gold hub over them.
		start.add(towerModel("clock", wall, in, 0, shape(0, 0, 0, Quat.NONE, 1, 1, 1), NIGHT, tag, tower));
		start.add(handPiece(hourHub, in, "\"minecraft:iron_block\"", Quat.aboutZ(-120), HOUR, NIGHT, tag, tower));
		for (HandPiece piece : minute(MINUTE_HAND)) {
			start.add(handPiece(minuteHub, in, "\"minecraft:gold_block\"", Quat.aboutZ(-270), piece, NIGHT, tag, tower, minute + "_" + piece.name()));
		}
		start.add(towerBlock(minuteHub, in, "\"minecraft:gold_block\"", -0.075, -0.075, -0.05, 0.15, 0.15, 0.11, "", NIGHT, tag, tower));
		// The player stands on the deck, at its front edge, looking down.
		start.add(standIn(xyz(s.point(TOP_OUT, 0, TOWER_DECK - TOWER_DEPTH)), in, seat, BODY_NIGHT_CLOCK, NIGHT, tag, body));
		start.add(in() + "playsound minecraft:entity.warden.emerge master @a " + s.at(TOWER_OUT, 0, 1) + " 1.2 1.3");
		start.add(in() + "playsound minecraft:block.deepslate_bricks.place master @a " + s.at(TOWER_OUT, 0, 1) + " 2 0.5");
		at(0, start);

		// It rises out of the ground, the player on top of it.
		riseWith(List.of(body), TOWER_DEPTH, 20, tower);
		for (int t = 2; t <= 20; t += 6) {
			at(t, in() + "particle minecraft:block{block_state:\"minecraft:deepslate_bricks\"} " + s.at(TOWER_OUT, 0, 0.2) + " 0.7 0.1 0.7 0.1 30 force",
				in() + "playsound minecraft:block.stone.break master @a " + s.at(TOWER_OUT, 0, 0.5) + " 1.5 0.6");
		}
		at(CLOCK_TOP, in() + "playsound minecraft:block.deepslate.place master @a " + s.at(TOWER_OUT, 0, 1) + " 2 0.5",
			in() + "playsound minecraft:block.bell.use master @a " + s.at(TOWER_OUT, 0, 3) + " 2 0.5",
			in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT, 0, 0.3) + " 0.8 0.1 0.8 0.02 20 force");
		// The minute hand ticks towards twelve; their heart pounds.
		for (int i = 1; i <= 5; i++) {
			int t = CLOCK_PUSH - 6 * (5 - i);
			turnMinuteHand(t, minute, Quat.aboutZ(-(270 + 18 * i)), MINUTE_HAND, 2);
			if (i < 5) {
				at(t, in() + "playsound minecraft:block.lever.click master @a " + s.at(TOWER_OUT - 1, 0, HUB_UP) + " 1.5 0.6");
			}
		}
		for (int beat : new int[] {28, 38, 44, 48}) {
			at(beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 " + num(0.95 + beat / 160.0));
		}
		// Once it is up, the camera is up beside its deck: they stand there, and a shadow comes up behind them. As they
		// are pushed, it is before the clock, where they end.
		cut(CLOCK_TOP + 6, new Camera(s.point(-1.5, -1.3, TOWER_DECK + 1.1), s.point(TOP_OUT + 0.15, 0, TOWER_DECK + 0.95)));
		cut(CLOCK_PUSH - 1, new Camera(s.point(-2.1, 1.0, 2.3), s.point(SPIKED_OUT, 0, HUB_UP - 0.1)));
		// A shadow comes up behind them.
		double[] behind = s.point(TOWER_OUT + 0.38, 0, TOWER_DECK);
		at(CLOCK_SHADOW, figure(xyz(behind), in, "shadow", CircleStage.SHADOW_NAME, null, NIGHT, tag, shadow),
			in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.01 30 force",
			in() + "particle minecraft:squid_ink " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.02 16 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 1.5 0.5",
			in() + "playsound minecraft:ambient.cave master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 0.8");
		// The clock strikes twelve, and it pushes them off.
		at(CLOCK_PUSH, in() + "playsound minecraft:block.bell.use master @a " + s.at(TOWER_OUT, 0, 3) + " 3 0.45",
			in() + "playsound minecraft:entity.player.attack.knockback master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 0.8",
			in() + "playsound minecraft:entity.player.hurt master @a " + s.at(TOP_OUT, 0, TOWER_DECK) + " 2 1.25");
		// They fall forward off the deck, past the clock...
		int fall = CLOCK_STAB - CLOCK_PUSH;
		for (int i = 1; i <= fall; i++) {
			double part = (double) i / fall;
			double out = TOP_OUT - (TOP_OUT - SPIKED_OUT) * Math.min(1, part * 1.8);
			double up = TOWER_DECK - (TOWER_DECK - SPIKED_UP) * part * part;
			at(CLOCK_PUSH + i, in() + "tp @e[tag=" + body + ",limit=1] " + xyz(s.point(out, 0, up)) + " " + num(in) + " 0");
		}
		// ...and its minute hand, at twelve, swings out of the face, growing long, and goes through them.
		for (int i = 1; i <= 3; i++) {
			turnMinuteHand(CLOCK_STAB + i - 1, minute, Quat.aboutX(30 * i), MINUTE_HAND + (MINUTE_SPIKE - MINUTE_HAND) * i / 3, 1);
		}
		String chest = s.at(SPIKED_OUT, 0, HUB_UP);
		at(CLOCK_STAB + 1, hurt(body), blood(chest, 55), gore(chest, 18),
			in() + "particle minecraft:crit " + chest + " 0.2 0.2 0.2 0.3 20 force",
			in() + "playsound minecraft:item.trident.hit master @a " + chest + " 2 0.6",
			in() + "playsound minecraft:entity.player.attack.crit master @a " + chest + " 2 0.6",
			in() + "playsound minecraft:entity.player.hurt master @a " + chest + " 2 0.7",
			in() + "playsound minecraft:block.anvil.place master @a " + chest + " 1 1.6");
		// They sag on it a little, and bleed.
		for (int i = 0; i < 3; i++) {
			at(CLOCK_STAB + 3 + i, nudge(body, -0.03));
		}
		for (int t = CLOCK_STAB + 4; t < CLOCK_SINK; t += 3) {
			at(t, in() + "particle minecraft:block{block_state:\"minecraft:redstone_block\"} " + s.at(SPIKED_OUT, 0, SPIKED_UP + 0.2) + " 0.08 0.05 0.08 0 2 force",
				blood(s.at(SPIKED_OUT, 0, HUB_UP - 0.1), 3));
		}
		double[] floor = s.point(SPIKED_OUT, 0, 0);
		pool(CLOCK_STAB + 8, floor[0], floor[1], floor[2], 0.9, 30, NIGHT, tag, tag + "_pool");
		at(CLOCK_STAB + 8, in() + "playsound minecraft:entity.player.death master @a " + chest + " 2 0.8",
			in() + "playsound minecraft:block.bell.resonate master @a " + s.at(TOWER_OUT, 0, 3) + " 1.5 0.6");
		// The shadow is gone as it came.
		at(CLOCK_STAB + 6, in() + "particle minecraft:large_smoke " + s.at(TOWER_OUT + 0.38, 0, TOWER_DECK + 1) + " 0.25 0.6 0.25 0.01 30 force");
		vanish(CLOCK_STAB + 6, shadow);
		// Their soul leaves the body.
		String soul = tag + "_soul";
		at(CLOCK_STAB + 10, soul(s.at(SPIKED_OUT, 0, SPIKED_UP), in, seat, NIGHT, tag, soul),
			in() + "particle minecraft:soul " + chest + " 0.25 0.5 0.25 0.03 30 force",
			in() + "playsound minecraft:particle.soul_escape master @a " + chest + " 2 0.8");
		drift(CLOCK_STAB + 12, soul, 2.4, 16);
		at(CLOCK_STAB + 28, in() + "particle minecraft:cloud " + s.at(SPIKED_OUT, 0, SPIKED_UP + 3.6) + " 0.3 0.4 0.3 0.02 20 force");
		vanish(CLOCK_STAB + 28, soul);
		// The tower sinks back into the ground, and takes them with it.
		sinkWith(CLOCK_SINK, List.of(body), -TOWER_DEPTH, NIGHT_END - 4 - CLOCK_SINK, tower);
		for (int t = CLOCK_SINK; t < NIGHT_END - 4; t += 5) {
			at(t, in() + "particle minecraft:block{block_state:\"minecraft:deepslate_bricks\"} " + s.at(TOWER_OUT, 0, 0.2) + " 0.7 0.1 0.7 0.1 24 force",
				in() + "playsound minecraft:block.stone.break master @a " + s.at(TOWER_OUT, 0, 0.5) + " 1.5 0.5");
		}
	}

	/** A block of the clock tower: a display turned the way it faces, its block filling the box from (x, y, z), w wide, h tall and d deep. */
	private String towerBlock(double[] at, float yaw, String block, double x, double y, double z, double w, double h, double d, String extra, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(at) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw) + "f,0f],block_state:" + block
			+ ",transformation:" + transform(x, y, z, NO_ROTATION, w, h, d) + extra + "}";
	}

	/** A part of the clock tower of the mod's own making: a model turned the way the tower faces, {@code up} blocks over {@code at}. */
	private String towerModel(String name, double[] at, float yaw, double up, String shaped, String... tags) {
		return in() + "summon minecraft:item_display " + xyz(at[0], at[1] + up, at[2]) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw)
			+ "f,0f],item:" + modelItem(name) + ",transformation:" + shaped + "}";
	}

	/** The minute hand, {@code length} long: a gold rod with a diamond point, and a weight at its tail. */
	private static List<HandPiece> minute(double length) {
		return List.of(
			new HandPiece("rod", Quat.NONE, new double[3], new double[] {-0.035, -0.2, -0.035}, new double[] {0.07, length + 0.2 - 0.24, 0.07}),
			new HandPiece("point", Quat.aboutZ(45), new double[] {0, length - 0.15, 0}, new double[] {-0.105, -0.105, -0.03},
				new double[] {0.21, 0.21, 0.06}),
			new HandPiece("weight", Quat.NONE, new double[3], new double[] {-0.06, -0.26, -0.03}, new double[] {0.12, 0.08, 0.06}));
	}

	/** A piece of a hand turned by {@code turn} about the hub, as a display's transformation. */
	private static String handTransform(Quat turn, HandPiece piece) {
		double[] c = piece.own().rotate(piece.corner());
		double[] at = turn.rotate(new double[] {piece.centre()[0] + c[0], piece.centre()[1] + c[1], piece.centre()[2] + c[2]});
		return "{left_rotation:" + turn.times(piece.own()).snbt() + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(at[0]) + "f," + num(at[1]) + "f,"
			+ num(at[2]) + "f],scale:[" + num(piece.size()[0]) + "f," + num(piece.size()[1]) + "f," + num(piece.size()[2]) + "f]}";
	}

	/** A piece of a hand of the clock, on its hub, turned the way the tower faces and then by {@code turn}. */
	private String handPiece(double[] hub, float yaw, String block, Quat turn, HandPiece piece, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(hub) + " {Tags:[" + tags(tags) + "],teleport_duration:20,Rotation:[" + num(yaw) + "f,0f],block_state:"
			+ block + ",transformation:" + handTransform(turn, piece) + "}";
	}

	/** Turns the minute hand to {@code turn} and makes it {@code length} long, over {@code ticks}. */
	private void turnMinuteHand(int tick, String minute, Quat turn, double length, int ticks) {
		List<String> out = new ArrayList<>();
		for (HandPiece piece : minute(length)) {
			out.add(reshape(minute + "_" + piece.name(), ticks, handTransform(turn, piece)));
		}
		at(tick, out);
	}
}
