package dev.clocktower.server;

import dev.clocktower.server.CircleStage.Playing;
import dev.clocktower.server.Stage.SeatView;
import dev.clocktower.server.Stage.Struck;
import java.util.List;

/**
 * The clock strikes. Its long hand comes to a player, and they go up in smoke, or get off with a fright.
 *
 * <p>After a blast it goes all the way round. A player's chair blows up under them; from there the hand sets off, and
 * everyone's eyes go round with it in one even sweep: whoever is to die goes as it passes them. Without a blast it comes to
 * the one it is sent to, and goes no further.
 *
 * <p>Going round, everyone looks through one display that nobody sees, which glides along with the hand: they spectate it.
 * (Whoever presses Shift is off it, and free to fly, as at every show.)
 */
final class ClockStrikes extends Show {
	/** Everything this show brings has this tag. */
	static final String STRIKES = "ct_strikes";
	/** The display everyone looks through, and the show's own long hand. */
	static final String LENS = "ct_strikes_lens";
	static final String HAND = "ct_strikes_hand";

	/** When the chair blows up; when everyone is put behind the lens; and when it sets off, and the hand with it. */
	static final int BOOM = 28;
	static final int BEHIND_THE_LENS = 40;
	static final int SETS_OFF = 44;
	/**
	 * They go round in so many glides, each as long as this: in a big circle a little slower, for each player to be seen. A
	 * long one won't do: a display turns the short way round. (Turns are told in 256ths of a circle, and rounded down: a
	 * glide is eight of them exactly.)
	 */
	static final int GLIDES = 32;
	private static final double GLIDE = 360.0 / GLIDES;
	private static final double STEP = 360.0 / 256;
	private static final double ROUNDED_DOWN = 0.01;
	static final int EACH = 4;
	static final int EACH_IN_A_BIG_CIRCLE = 5;
	private static final int BIG = 13;
	/** A display takes this much longer over a glide than until the next: it is drawn a little behind, and never stops. */
	private static final int BEHIND = 2;
	/** Sent to one player, the hand is there this long after the show begins. */
	static final int COMES = 30;
	/** The town knows what came of it this long after the hand has done its work; and the show goes on for so long after that. */
	private static final int TOLD_AFTER = 6;
	private static final int LINGERS = 14;

	/**
	 * How a player acts, by the pack: what is to come of them is told by their figure's health, which nothing shows. They see
	 * the hand coming this long before it is there; as it is there, they live, or they go.
	 */
	static final String BODY_ROUND = "ct.body.round";
	static final int REACH = 8;
	static final int COMING = 19;
	static final int LIVES = 18;
	static final int GOES = 17;
	/** The one whose chair is about to blow up: they look down at the fuse, throw up their arms and laugh. */
	static final String BODY_FUSE = "ct.body.fuse";

	/** Where everyone's eyes are, from the seat they look at: this far before it, this high, and looking at this height of it. */
	private static final double LENS_BEFORE = 4.2;
	private static final double LENS_UP = 2.0;
	private static final double LOOKED_AT = 0.95;
	/** How much of the hand is seen from there, and a little more. */
	private static final double SEEN_OF_THE_HAND = 4;
	/** How high a figure is sat on the floor, for its legs to lie on it. */
	private static final double ON_THE_FLOOR = 0.13;

	private final SeatView blownUp;
	private final List<Struck> struck;
	/** How long each glide is, and when the hand has done its work. */
	private final int each;
	private final int done;

	/**
	 * The clock strikes these players: once {@code blownUp}'s chair has blown up, going all the way round from there; or, when
	 * that is null, the only one of them.
	 */
	ClockStrikes(CircleStage stage, SeatView blownUp, List<Struck> struck) {
		super(stage);
		this.blownUp = blownUp;
		this.struck = List.copyOf(struck);
		each = stage.seatCount() < BIG ? EACH : EACH_IN_A_BIG_CIRCLE;
		done = blownUp == null ? COMES : SETS_OFF + GLIDES * each;
	}

	/** Whom the show is about as it begins: whose chair blows up, or whom the hand comes to. */
	SeatView first() {
		return blownUp != null ? blownUp : struck.getFirst().seat();
	}

	/** How many ticks into it the town knows what came of it; 0 when none would be shown. */
	int outcomeTicks() {
		return stage.settings().executionAnimation() && spot(first()) != null ? done + TOLD_AFTER : 0;
	}

	/** How long it takes. */
	int ends() {
		return done + TOLD_AFTER + LINGERS;
	}

	/** Shows it. */
	void play(Playing playing) {
		if (outcomeTicks() == 0) {
			return;
		}
		SeatView about = playing.about();
		int ends = ends();
		double start = Math.round(yawTo(about) / STEP) * STEP;
		if (blownUp != null) {
			// (Asked for first, so it is done first in that tick: as the show ends its player sits down on that cushion.)
			stage.chairBack(about.seatId(), ends);
		}
		watched(playing, lens(start));
		// The clock itself is out of sight, as at every show: the hand that goes round is the show's own.
		clockOutOfSight();
		at(0, seatLabel(about, false), hand());
		handComes(start, blownUp != null ? BOOM - 4 : COMES);
		for (Struck one : struck) {
			boolean isInTheBlast = blownUp != null && one.seat().seatId() == blownUp.seatId();
			// (Nor whoever has gone since, seat and all.)
			if (!isInTheBlast && spot(one.seat()) != null) {
				meets(playing, stage.asItIsNow(one.seat()), one.dies(), blownUp == null ? COMES : reaches(start, one.seat()));
			}
		}
		if (blownUp != null) {
			blast(about, spot(about), struck.stream().anyMatch(one -> one.seat().seatId() == about.seatId() && !one.dies()), ends);
			goesRound(start);
		}
		stage.over(playing, STRIKES);
	}

	// ================================================================ the hand, and everyone's eyes

	/** The yaw that looks at a seat from the middle of the circle. */
	private double yawTo(SeatView seat) {
		return stage.yawToSeat(stage.seatIndex(seat.seatId()), stage.seatCount());
	}

	/** When the hand is with a player, going round from {@code start}. */
	private int reaches(double start, SeatView seat) {
		double on = ((yawTo(seat) - start) % 360 + 360) % 360;
		return SETS_OFF + 1 + (int) Math.round(on / GLIDE * each);
	}

	/**
	 * The show's own long hand: it reaches as far as the clock's, and begins pointing the same way. But no more of it is
	 * there than can be seen from before a seat: the whole of a wide circle's hand is so broad that its tip fills the
	 * picture. (It and the lens carry the show's tags alone: a circle laid again meanwhile leaves them, and the round goes on.)
	 */
	private String hand() {
		double reach = stage.clock().handLength();
		return in() + SquareClock.goldHand(stage.settings().drawnClock(), centre(SquareClock.HAND_HEIGHT), stage.clock().longHand(), reach,
			circle().hasCustomSeats() ? reach : Math.min(reach, SEEN_OF_THE_HAND), STRIKES, HAND);
	}

	private String handTo(double yaw) {
		return only(HAND) + in() + "tp @s " + centre(SquareClock.HAND_HEIGHT) + " " + num(turned(yaw)) + " 0";
	}

	/** A yaw as it is told: a hair more than it is, so that it isn't rounded down to the step before. */
	private static double turned(double yaw) {
		return ((yaw % 360) + 360) % 360 + ROUNDED_DOWN;
	}

	/** The hand goes to where the show begins, clockwise, and is there at {@code by}: in steps, as a display turns the short way round. */
	private void handComes(double to, int by) {
		double from = stage.clock().longHand();
		double turn = ((to - from) % 360 + 360) % 360;
		int steps = Math.max(1, (int) Math.ceil(turn / 120));
		int step = (by - 2) / steps;
		at(1, glidesFor(HAND, step));
		for (int i = 0; i < steps; i++) {
			at(2 + i * step, handTo(from + turn * (i + 1) / steps));
		}
	}

	private static String glidesFor(String tag, int ticks) {
		return only(tag) + "data merge entity @s {teleport_duration:" + ticks + "}";
	}

	/** All the way round, the hand and everyone's eyes with it. */
	private void goesRound(double start) {
		at(1, in() + "summon minecraft:item_display " + lensAt(start, false) + " {Tags:[\"" + STRIKES + "\",\"" + LENS + "\"],Rotation:[" + num(turned(start))
			+ "f," + num(pitch(start) + ROUNDED_DOWN) + "f],teleport_duration:" + (each + BEHIND) + "}");
		for (SeatView watcher : stage.playersSeated()) {
			at(BEHIND_THE_LENS, "execute as " + watcher.player() + " " + FOR_A_SHOW + "run spectate @e[tag=" + LENS + ",limit=1] @s");
		}
		at(SETS_OFF - 2, glidesFor(HAND, each + BEHIND));
		for (int i = 0; i < GLIDES; i++) {
			double yaw = start + (i + 1) * GLIDE;
			at(SETS_OFF + i * each, handTo(yaw), only(LENS) + in() + "tp @s " + lensAt(yaw, true));
		}
	}

	/**
	 * What everyone sees from as the hand points along a yaw: from before the seat that is there. With seats that have places
	 * of their own, they may be anywhere, and walls between them: then from over the middle, only turning.
	 */
	private Camera lens(double yaw) {
		double[] eye = eye(yaw);
		double far = stage.radius() + LENS_BEFORE;
		double a = Math.toRadians(yaw);
		double down = Math.tan(Math.toRadians(pitch(yaw)));
		return new Camera(eye, new double[] {eye[0] - Math.sin(a) * far, eye[1] - down * far, eye[2] + Math.cos(a) * far});
	}

	private double[] eye(double yaw) {
		Settings.Circle c = circle();
		double out = c.hasCustomSeats() ? 0 : stage.radius() - LENS_BEFORE;
		double a = Math.toRadians(yaw);
		return new double[] {c.x() - Math.sin(a) * out, c.y() + LENS_UP, c.z() + Math.cos(a) * out};
	}

	/**
	 * How far down it looks there, in degrees: at the one who sits nearest to that way. (In whole steps: a display's turn is
	 * told in no others, and everyone goes from a camera that looks just as far down to that display.)
	 */
	private double pitch(double yaw) {
		return Math.round(downTo(yaw) / STEP) * STEP;
	}

	private double downTo(double yaw) {
		Settings.Circle c = circle();
		if (!c.hasCustomSeats()) {
			return Math.toDegrees(Math.atan2(LENS_UP - LOOKED_AT, LENS_BEFORE));
		}
		double least = Double.MAX_VALUE;
		double pitch = 0;
		for (int i = 0; i < stage.seatCount(); i++) {
			double off = Math.abs(((stage.yawToSeat(i, stage.seatCount()) - yaw) % 360 + 540) % 360 - 180);
			if (off < least) {
				least = off;
				double[] seat = stage.seatPlace(i, stage.seatCount());
				pitch = Math.toDegrees(Math.atan2(c.y() + LENS_UP - seat[1] - LOOKED_AT, Math.hypot(seat[0] - c.x(), seat[2] - c.z())));
			}
		}
		return pitch;
	}

	private String lensAt(double yaw, boolean turns) {
		return xyz(eye(yaw)) + (turns ? " " + num(turned(yaw)) + " " + num(pitch(yaw) + ROUNDED_DOWN) : "");
	}

	// ================================================================ whom it comes to

	/**
	 * A player the hand comes to. Their figure is in their chair from the start (put there under the cut, in the place of
	 * the stand-in that watches): they see the hand coming, and as it is there they go up in smoke, or are let off.
	 */
	private void meets(Playing playing, SeatView seat, boolean dies, int reached) {
		Spot s = spot(seat);
		String body = STRIKES + "_" + seat.seatId();
		stage.figureFrom(playing, 0, seat.seatId());
		at(0, seated(s, seat, BODY_ROUND, STRIKES, body));
		at(reached - REACH, told(body, COMING));
		at(reached, told(body, dies ? GOES : LIVES),
			in() + "playsound minecraft:block.note_block.basedrum master @a " + s.at(0, 0, 1) + " 2 0.6");
		if (!dies) {
			at(reached + 4, in() + "playsound minecraft:entity.player.breath master @a " + s.at(0, 0, 1) + " 2 1");
			return;
		}
		String at = s.at(0, 0, 1);
		at(reached + 1, in() + "particle minecraft:large_smoke " + at + " 0.3 0.6 0.3 0.04 60 force",
			in() + "particle minecraft:poof " + at + " 0.25 0.5 0.25 0.06 24 force",
			in() + "particle minecraft:campfire_cosy_smoke " + at + " 0.2 0.4 0.2 0.01 6 force",
			in() + "playsound minecraft:block.fire.extinguish master @a " + at + " 2 0.7",
			in() + "playsound minecraft:entity.firework_rocket.blast master @a " + at + " 2 0.6");
		vanish(reached + 2, body);
		// Behind the smoke their seat is a dead player's already; the town's own view of it follows once the hand has been round.
		stage.cue(reached + 2, () -> stage.seenToBe(seat.seatId(), false));
	}

	/** Tells a figure what is to come of it. */
	private static String told(String body, int health) {
		return only(body) + "data merge entity @s {Health:" + health + "f}";
	}

	// ================================================================ the blast

	/** A piece of the chair in the air: its block and size, and where it is as it flies off, at the top, and as it is down. */
	private record Piece(String block, double[] size, double[] from, double[] top, double[] down, double[] tumbles) {
	}

	private static final String DARK = "\"minecraft:dark_oak_planks\"";
	private static final String LIGHT = "\"minecraft:spruce_planks\"";
	private static final String BRASS = "\"minecraft:gold_block\"";
	/** (Out from the seat, to its side, and up: most of it goes up and back, where nobody sits.) */
	private static final List<Piece> PIECES = List.of(
		new Piece(DARK, xyz3(0.12, 1.1, 0.12), xyz3(0.5, -0.55, 1.2), xyz3(1.0, -0.7, 3.2), xyz3(1.6, -0.8, 0.2), xyz3(1, 0, 0.4)),
		new Piece(DARK, xyz3(0.12, 1.1, 0.12), xyz3(0.5, 0.55, 1.2), xyz3(1.2, 0.65, 3.0), xyz3(2.0, 0.8, 0.2), xyz3(0.3, 0.2, 1)),
		new Piece(LIGHT, xyz3(1.0, 0.7, 0.07), xyz3(0.55, 0, 1.2), xyz3(1.1, 0.1, 3.6), xyz3(1.9, 0.2, 0.2), xyz3(1, 0.2, 0)),
		new Piece(LIGHT, xyz3(0.9, 0.08, 0.9), xyz3(0, 0, 0.5), xyz3(-0.3, -0.2, 2.9), xyz3(-0.9, -0.4, 0.2), xyz3(1, 0, 0.6)),
		new Piece(DARK, xyz3(0.17, 0.07, 1.0), xyz3(0, -0.57, 0.9), xyz3(-0.4, -0.75, 2.6), xyz3(-1.2, -0.85, 0.2), xyz3(0, 0.5, 1)),
		new Piece(DARK, xyz3(0.17, 0.07, 1.0), xyz3(0, 0.57, 0.9), xyz3(-0.2, 0.75, 2.8), xyz3(-0.8, 0.85, 0.2), xyz3(0.2, 1, 0.3)),
		new Piece(DARK, xyz3(1.2, 0.14, 0.15), xyz3(0.57, 0, 1.8), xyz3(0.8, -0.2, 4.0), xyz3(1.3, -0.3, 0.2), xyz3(0.2, 0.3, 1)),
		new Piece(BRASS, xyz3(0.14, 0.14, 0.14), xyz3(0.57, -0.57, 2.0), xyz3(-0.6, -0.6, 3.9), xyz3(-1.9, -0.6, 0.2), xyz3(1, 1, 0)),
		new Piece(BRASS, xyz3(0.14, 0.14, 0.14), xyz3(0.57, 0.57, 2.0), xyz3(0.9, 0.6, 4.2), xyz3(1.4, 0.7, 0.2), xyz3(0, 1, 1)));
	/** How far to the side a piece may go at most, and how much of the way to the next seat its chair and the piece itself take up. */
	private static final double WIDEST = 0.85;
	private static final double NEXT_CHAIR = 1.2;
	/** How long the pieces go up, and how long they come down. */
	private static final int UP = 6;
	private static final int DOWN = 9;

	private static double[] xyz3(double x, double y, double z) {
		return new double[] {x, y, z};
	}

	/**
	 * Their chair blows up under them. A fuse hisses along the floor to it; the chair trembles, and its cushions flash white
	 * faster and faster, as TNT does; and it flies apart, up and back, not into the neighbours, and they are gone with it. Or
	 * they live, by some miracle: then they are left sitting on the floor. Where the chair stood a heap of ash smokes until the
	 * show ends, when the circle has its chair again.
	 */
	private void blast(SeatView seat, Spot s, boolean lives, int ends) {
		String body = STRIKES + "_fuse";
		int id = seat.seatId();
		at(0, seated(s, seat, BODY_FUSE, STRIKES, body));
		at(1, in() + "playsound minecraft:entity.tnt.primed master @a " + s.at(0, 0, 0.5) + " 2 1");
		// (On their right, where they look for it.)
		double[] from = s.point(-1.5, -0.95, 0.08);
		double[] to = s.point(-0.2, -0.72, 0.08);
		streak(1, from, to, BOOM - 3, "flame", 1);
		streak(1, from, to, BOOM - 3, "smoke", 2);
		for (int flash : new int[] {6, 13, 18, 22, 25}) {
			stage.cue(flash, () -> stage.chairFlashes(id, true));
			stage.cue(flash + 2, () -> stage.chairFlashes(id, false));
		}
		// (There and back as often: it ends up where it stood.)
		for (int i = 0; i < 8; i++) {
			double side = i % 2 == 0 ? 0.03 : -0.03;
			at(BOOM - 16 + 2 * i, "execute as @e[tag=ct_chair,tag=ct_s" + id + "] at @s run tp @s ~" + num(-s.oz() * side) + " ~ ~" + num(s.ox() * side));
		}

		String at = s.at(0, 0, 1);
		stage.cue(BOOM, () -> {
			stage.chairGone(id);
			stage.seenToBe(id, lives);
		});
		if (lives) {
			String floor = STRIKES + "_floor";
			at(BOOM, only(body) + "ride @s dismount", in() + "summon minecraft:item_display " + s.at(0, 0, ON_THE_FLOOR) + " {Tags:[" + tags(STRIKES, floor) + "]}",
				"ride @e[tag=" + body + ",limit=1] mount @e[tag=" + floor + ",limit=1]", told(body, LIVES));
		} else {
			vanish(BOOM, body);
		}
		// (Three small puffs, side by side: a big blast would hide the chair as it flies apart.)
		at(BOOM, puff(s, -0.4, 0.8), puff(s, 0, 1.2), puff(s, 0.4, 0.7),
			in() + "particle minecraft:flame " + at + " 0.3 0.5 0.3 0.12 40 force",
			in() + "particle minecraft:lava " + at + " 0.2 0.3 0.2 0 12 force",
			in() + "particle minecraft:large_smoke " + at + " 0.5 0.7 0.5 0.05 60 force",
			in() + "playsound minecraft:entity.generic.explode master @a " + at + " 4 0.8",
			in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + at + " 2 0.6");
		double wide = Math.clamp((stage.toTheNextSeat(id) - NEXT_CHAIR) / WIDEST, 0.2, 1);
		for (int i = 0; i < PIECES.size(); i++) {
			flies(PIECES.get(i), STRIKES + "_piece" + i, s, wide);
		}
		at(BOOM + 2, model("ash", s.x(), s.y(), s.z(), 0, STRIKES, "ct_strikes_ash"));
		for (int t = BOOM + 5; t < ends - 6; t += 5) {
			at(t, in() + "particle minecraft:campfire_cosy_smoke " + s.at(0, 0, 0.3) + " 0.15 0.05 0.15 0.004 1 force");
		}
	}

	/** A small puff of an explosion ({@code count} 0: its first number is then its size). */
	private String puff(Spot s, double side, double up) {
		return in() + "particle minecraft:explosion " + s.at(0, side, up) + " 1 0 0 1 0 force";
	}

	/** A piece of the chair flies off tumbling, up and then down, and has burnt away as it gets there. */
	private void flies(Piece piece, String tag, Spot s, double wide) {
		double[] from = piece.from();
		double[] top = piece.top();
		double[] down = piece.down();
		double[] t = piece.tumbles();
		double[] p = s.point(from[0], from[1] * wide, from[2]);
		at(BOOM, prop(p[0], p[1], p[2], piece.block(), tumbled(piece.size(), Quat.NONE, 1), UP, STRIKES, tag));
		at(BOOM + 1, only(tag) + in() + "tp @s " + s.at(top[0], top[1] * wide, top[2]),
			reshape(tag, UP, tumbled(piece.size(), Quat.about(t[0], t[1], t[2], 150), 1)));
		at(BOOM + UP, only(tag) + "data merge entity @s {teleport_duration:" + DOWN + "}");
		at(BOOM + 1 + UP, only(tag) + in() + "tp @s " + s.at(down[0], down[1] * wide, down[2]),
			reshape(tag, DOWN, tumbled(piece.size(), Quat.about(t[0], t[1], t[2], 310), 0.05)));
		at(BOOM + 1 + UP + DOWN, "kill @e[tag=" + tag + "]");
	}

	/** The shape of a piece turned about its own middle, {@code much} of its size. */
	private static String tumbled(double[] size, Quat turn, double much) {
		double[] middle = turn.rotate(new double[] {size[0] * much / 2, size[1] * much / 2, size[2] * much / 2});
		return transform(-middle[0], -middle[1], -middle[2], turn.snbt(), size[0] * much, size[1] * much, size[2] * much);
	}
}
