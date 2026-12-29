package dev.clocktower.server;

import static dev.clocktower.server.CircleStage.TAG;
import static dev.clocktower.server.CircleStage.num;

import dev.clocktower.server.Show.Quat;
import dev.clocktower.server.Stage.SeatView;
import dev.clocktower.server.Stage.View;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Players pointing at each other in the square. Before the chair of whoever points a small gold hand of the clock floats,
 * turned to whom they point at, with the name over it (the one next to them is not far off); and over whoever is pointed
 * at, how many do.
 */
final class PointingHands {
	/** The tags of all of them; each has its seat's too. */
	static final String HAND = "ct_finger";
	static final String NAME = "ct_finger_name";
	static final String COUNT = "ct_finger_count";
	/**
	 * How long a hand is; how far before the middle of its seat its own middle is, and how high; and how far it leans towards
	 * the middle of the circle, for everyone across it to see its face. So it turns clear of every chair, its own and the
	 * next ones', in the smallest circle there is, and over the feet of whoever sits there.
	 */
	private static final double LENGTH = 1.2;
	private static final double BEFORE = 1.5;
	private static final double UP = 0.48;
	private static final double LEANS = 25;
	/** How thick it is: twice as thick as a flat picture is drawn. */
	private static final double THICK = 2;
	/** How high over its hand the name is, and how big. */
	private static final double NAME_OVER = 0.32;
	private static final double NAME_SIZE = 0.5;
	/**
	 * In a wide circle everyone sits far apart and far off: both are larger there, up to so many times. They are as above
	 * where the middle of the circle is no further off than this, or the next seat this near.
	 */
	private static final double LARGEST = 2.5;
	private static final double LARGEST_NAME = 3;
	private static final double FAR = 4;
	private static final double NEAR = 2;
	/** How long a hand takes to turn to somebody else, in ticks. */
	private static final int TURN = 6;

	private final CircleStage circle;
	private final Consumer<String> run;
	/** Whom each points at now, by seat; and how many point at each. */
	private final Map<Integer, Integer> at = new HashMap<>();
	private final Map<Integer, Integer> counts = new HashMap<>();

	PointingHands(CircleStage circle, Consumer<String> run) {
		this.circle = circle;
		this.run = run;
	}

	/** The hands as this view has them. */
	void draw(View view) {
		Map<Integer, Integer> pointing = view.pointing() == null ? Map.of() : view.pointing();
		int seats = view.seats().size();
		for (int i = 0; i < seats; i++) {
			SeatView seat = view.seats().get(i);
			Integer target = pointing.get(seat.seatId());
			int index = target == null ? -1 : circle.seatIndex(target);
			Integer was = index < 0 ? at.remove(seat.seatId()) : at.put(seat.seatId(), target);
			if (index >= 0 && !target.equals(was)) {
				point(seat, i, index, view, was == null);
			} else if (index < 0 && was != null) {
				run.accept("kill @e[" + of(HAND, seat) + "]");
				run.accept("kill @e[" + of(NAME, seat) + "]");
			}
			count(seat, i, seats, Collections.frequency(pointing.values(), seat.seatId()));
		}
	}

	/** The circle has been taken away, and all of it with it. */
	void removed() {
		at.clear();
		counts.clear();
	}

	private static String of(String tag, SeatView seat) {
		return "tag=" + tag + ",tag=ct_s" + seat.seatId();
	}

	private static String tags(String tag, SeatView seat) {
		return "Tags:[\"" + TAG + "\",\"" + tag + "\",\"ct_s" + seat.seatId() + "\"]";
	}

	/** The hand of the seat at {@code index} points at the one at {@code target}: laid there, or turned from where it pointed. */
	private void point(SeatView seat, int index, int target, View view, boolean isNew) {
		int count = view.seats().size();
		double[] from = circle.seatPlace(index, count);
		Settings.Circle c = circle.settings().circle();
		double dx = c.x() - from[0];
		double dz = c.z() - from[2];
		double far = Math.max(1e-6, Math.hypot(dx, dz));
		double times = Math.clamp(Math.min(far / FAR, circle.toTheNextSeat(seat.seatId()) / NEAR), 1, LARGEST);
		double length = LENGTH * times;
		// (Its near end is as far from the chair, and its low one as high over the floor, whatever its length.)
		double longer = (length - LENGTH) / 2;
		double x = from[0] + dx / far * (BEFORE + longer);
		double z = from[2] + dz / far * (BEFORE + longer);
		double up = UP + longer * Math.sin(Math.toRadians(LEANS));
		double[] to = circle.seatPlace(target, count);
		double faces = CircleStage.yawToward(dx, dz);
		// (It is turned within its own plane, which leans the way the chair faces.)
		Quat turn = Quat.about(0, 1, 0, faces - CircleStage.yawToward(to[0] - x, to[2] - z)).times(SquareClock.LYING_ALONG);
		boolean drawn = circle.settings().drawnClock();
		String shape = "{left_rotation:" + (drawn ? turn : turn.times(Quat.aboutZ(45))).snbt() + ",right_rotation:" + Show.NO_ROTATION
			+ ",translation:[0f,0f,0f],scale:[" + num(length) + "f," + num(length) + "f," + num(THICK * times) + "f]}";
		String name = "{text:" + CircleStage.component("☞ " + CircleStage.escape(view.seats().get(target).name()), "gold", true) + "}";
		if (!isNew) {
			run.accept(Show.reshape(HAND + ",tag=ct_s" + seat.seatId(), TURN, shape));
			run.accept("data merge entity @e[" + of(NAME, seat) + ",limit=1] " + name);
			return;
		}
		// (Of a clock made of blocks, the hand is an arrow everyone has: it is drawn from corner to corner of its picture.)
		run.accept(circle.in() + "summon minecraft:item_display " + num(x) + " " + num(from[1] + up) + " " + num(z) + " {" + tags(HAND, seat)
			+ ",Rotation:[" + num(faces) + "f," + num(LEANS) + "f]," + (drawn ? SquareClock.clockItem("clock_finger") : "item:{id:\"minecraft:arrow\",count:1}")
			+ ",transformation:" + shape + "}");
		double size = NAME_SIZE * Math.clamp(far / FAR, 1, LARGEST_NAME);
		run.accept(circle.in() + "summon minecraft:text_display " + num(x) + " " + num(from[1] + up + NAME_OVER * times) + " " + num(z) + " {" + tags(NAME, seat)
			+ ",billboard:\"center\",background:0,shadow:1b,transformation:" + Show.transform(0, 0, 0, Show.NO_ROTATION, size, size, size) + ","
			+ name.substring(1));
	}

	/** So many point at whoever sits here: a big gold number over their head, where a vote's is. */
	private void count(SeatView seat, int index, int seats, int fingers) {
		int was = counts.getOrDefault(seat.seatId(), 0);
		if (fingers == was) {
			return;
		}
		counts.put(seat.seatId(), fingers);
		String text = "text:" + CircleStage.component(String.valueOf(fingers), "gold", true) + "}";
		if (fingers == 0) {
			run.accept("kill @e[" + of(COUNT, seat) + "]");
		} else if (was > 0) {
			run.accept("data merge entity @e[" + of(COUNT, seat) + ",limit=1] {" + text);
		} else {
			double[] place = circle.seatPlace(index, seats);
			run.accept(circle.in() + "summon minecraft:text_display " + num(place[0]) + " " + num(place[1] + CircleStage.COUNT_HEIGHT) + " " + num(place[2]) + " {"
				+ tags(COUNT, seat) + ",billboard:\"center\",background:0,shadow:1b,transformation:" + Show.transform(0, 0, 0, Show.NO_ROTATION, 2, 2, 2) + "," + text);
		}
	}
}
