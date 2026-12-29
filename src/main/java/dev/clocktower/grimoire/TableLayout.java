package dev.clocktower.grimoire;

import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Where the seats are on a grimoire's table, what is in its middle and where a menu opens, worked out before any of it
 * is painted: the oval the seats are on, each seat's token, picture and name plate, the box or the buttons in the middle,
 * and the room left for a line of words. What paints the table, what a click lands on and where a menu opens all ask
 * here. (The reminder tokens and the notes are laid by the screen, inwards from each seat's {@link Ring#tokenInset}.)
 *
 * <p>It is an oval like a table, wider than tall when the screen is, so the seats use the room at the sides. As in the
 * app, each seat is two rings deep: the player's picture on the outer ring, with their name plate across its outer
 * edge, and their character token on the inner ring, over the picture's inner side.
 */
public final class TableLayout {
	/** How tall a name plate is. */
	public static final int BANNER_H = 11;
	/** A name plate with a small second line under the name (an empty seat's "Click to claim", the corner's title). */
	public static final int BANNER_TWO_H = BANNER_H + 4;
	/** How wide the cross is that takes a seat away, at the end of its plate in seats mode. */
	public static final int CROSS_W = 9;
	/** How far above the middle of the table the phase is written. */
	public static final int PHASE_ABOVE = 22;
	/** The smallest token with room for words along its bottom. */
	public static final int NAMED = 26;
	/** How far down the box in the middle its second line is (who nominated whom), under the first (the majority). */
	public static final int BOX_LINE = 15;
	/** How tall the heading of the reveal's box is, over its text. */
	public static final int REVEAL_HEADING_H = 17;
	/** How tall a line of the reveal's text is, and its note. */
	public static final int REVEAL_LINE_H = 8;
	/** The longest the phase's line gets: the day and its part together, where the timer has no line of its own. */
	private static final String WIDEST_PHASE = "Day 9  Nominations";
	/** The wider of the two sides' names: whichever has won is written as large as this one fits. */
	private static final String WIDEST_SIDE = "GOOD";
	/** Where the table begins: it reaches the top of the screen, as in the app (whose corners keep the Storyteller's picture and the cog). */
	private static final int TOP = 2;
	/** The strip along the top that a menu in a corner of the table keeps under: who you are, the latest message, the cog. */
	private static final int TOP_BAR = 14;
	/** Between the buttons in the middle, both ways. */
	private static final int GAP = 2;
	private static final int CENTRE_BUTTON_H = 16;
	/** How far under the middle of the table that box begins. */
	private static final int BOX_TOP = 9;
	/** Its two lines, over its buttons. */
	private static final int BOX_LINES_H = BOX_LINE + 10;
	private static final int REVEAL_BUTTON_H = 15;

	/** Measures what the table has to make room for. */
	public interface Measure {
		/** How wide a line of words is at full size. */
		int width(String words);

		/** The largest size within {@code room} at which each pixel of an icon is whole on screen. */
		int crisp(int room);
	}

	/** The room the table has: from {@code left} to {@code right}, and down to {@code bottom}. */
	public record Room(int left, int right, int bottom) {
	}

	/** A place on the table: x, y, width and height. */
	public record Area(int x, int y, int w, int h) {
		/** Whether a point is on it. (Its right and lower edges are not.) */
		public boolean holds(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		/** Whether the two lie over each other. */
		public boolean over(Area other) {
			return x < other.x + other.w && x + w > other.x && y < other.y + other.h && y + h > other.y;
		}
	}

	/** What is in the middle of the table. */
	public sealed interface Middle {
		/** The words of its buttons, in order; empty for none. */
		List<String> buttons();

		/** Only buttons: the seats', before the game. */
		record Buttons(List<String> buttons) implements Middle {
		}

		/**
		 * The box of what the town decides together ({@link MiddleBox}): its two lines, the second written smaller, over its
		 * buttons.
		 *
		 * @param title   the first line, with what is at its end
		 * @param line    the second, or the longest it has to have room for
		 * @param buttons the longest words each of them will hold: they keep their places
		 * @param gives   whether its words give way: over buttons it is no wider than those are, and with none its second line
		 *                ends where the tokens begin
		 */
		record Box(String title, String line, List<String> buttons, boolean gives) implements Middle {
		}

		/**
		 * The Storyteller's box during the reveal, until everyone has been shown who won: what to do is written in it.
		 *
		 * @param text what it says, as the lines that fit in a box this wide
		 * @param note whether there is a note under that
		 */
		record Reveal(IntFunction<List<String>> text, boolean note, List<String> buttons) implements Middle {
		}

		/** The same box after that: only its buttons, under the winner's name. */
		record Won(List<String> buttons) implements Middle {
		}
	}

	/**
	 * The oval the seats are on: {@code rx} and {@code ry} are the tokens' ring; the pictures are {@code pull} further
	 * out. An angle is in screen radians, clockwise from the right: the first seat is at the top, and the others follow
	 * it clockwise.
	 *
	 * @param token  the tokens' size
	 * @param chord  the distance between neighbouring tokens (the closest pair)
	 * @param avatar the pictures' size
	 * @param pull   how much further out than its token a seat's picture is
	 * @param apart  the distance between neighbouring pictures (the closest pair)
	 */
	public record Ring(int cx, int cy, int rx, int ry, int token, int chord, int avatar, int pull, int apart) {
		/** The smaller radius, for sizing things in the middle. */
		public int radius() {
			return Math.min(rx, ry);
		}

		/** A point at angle {@code a}, {@code inset} pixels in from the tokens' ring. */
		public int x(double a, double inset) {
			return cx + (int) Math.round(Math.cos(a) * (rx - inset));
		}

		public int y(double a, double inset) {
			return cy + (int) Math.round(Math.sin(a) * (ry - inset));
		}

		/** How far the seat at angle {@code a} is from the centre. */
		public double reach(double a) {
			return Math.hypot(rx * Math.cos(a), ry * Math.sin(a));
		}

		/** The screen direction from the centre to the seat at angle {@code a}. */
		public double direction(double a) {
			return Math.atan2(ry * Math.sin(a), rx * Math.cos(a));
		}

		/**
		 * How far in from a seat its first reminder tokens (of this size) are: just clear of the seat's own token. That
		 * token is square, so on the way to the middle from a seat at a slant its corner reaches further than its sides
		 * do.
		 */
		public int tokenInset(double a, int size) {
			double along = Math.max(Math.abs(Math.cos(a)), Math.abs(Math.sin(a)));
			return (int) Math.ceil((token / 2.0 + size / 2.0 + 4) / along);
		}

		/**
		 * How far from the middle of the table the point {@code inset} in from the seat at angle {@code a} is; nothing,
		 * once that is past the middle.
		 */
		public double fromCentre(double a, int inset) {
			if (inset >= radius()) {
				return 0;
			}
			return Math.hypot(Math.cos(a) * (rx - inset), Math.sin(a) * (ry - inset));
		}
	}

	/**
	 * Where a seat is.
	 *
	 * @param angle   where on the {@link Ring} it is
	 * @param cx      its token's centre
	 * @param size    its token's size
	 * @param icon    the size of the icon on its token
	 * @param named   whether the character's name runs along the bottom of its token
	 * @param plate   its name plate
	 * @param picture its picture: a square
	 */
	public record SeatSpot(double angle, int cx, int cy, int size, int icon, boolean named, Area plate, Area picture) {
		private boolean onToken(double mx, double my) {
			return Math.abs(mx - cx) <= size / 2.0 && Math.abs(my - cy) <= size / 2.0;
		}

		/** Anywhere on the seat: its picture, its plate or its token. */
		public boolean on(double mx, double my) {
			return onToken(mx, my) || plate.holds(mx, my) || picture.holds(mx, my);
		}

		/** The top quarter of the token, where the shroud goes. */
		public boolean onTop(double mx, double my) {
			return onToken(mx, my) && my < cy - size / 4.0;
		}

		/** On the vote token's place in the shroud's middle, or the pixel round it (never less than 8 across, to aim at). */
		public boolean onVoteToken(double mx, double my) {
			int aim = Math.max(8, icon / 2);
			return new Area(cx - aim / 2, cy - size / 2 + icon / 16, aim, aim).holds(mx, my);
		}

		/** On the cross at the end of the plate, in seats mode. */
		public boolean onCross(double mx, double my) {
			return new Area(plate.x() + plate.w() - CROSS_W, plate.y(), CROSS_W, plate.h()).holds(mx, my);
		}

		/** What the token covers. */
		public Area token() {
			int half = size / 2;
			return new Area(cx - half, cy - half, 2 * half, 2 * half);
		}

		/** Whether something there lies over any of the seat. */
		private boolean under(Area area) {
			return area.over(token()) || area.over(plate) || area.over(picture);
		}
	}

	/** What is in the middle: where it lies, its lines of text (the reveal's), and where each of its buttons goes. */
	public record Box(Area area, List<String> lines, List<Area> buttons) {
	}

	/**
	 * Where the winner's name is written: its top, how large it is, how large "HAS WON!" is under it, and how tall the
	 * two are together.
	 */
	public record Result(int top, float scale, float small, int height) {
	}

	private final Measure measure;
	private final Room room;
	private final int seats;
	private final Middle middle;
	private final Ring ring;
	private final Map<Integer, SeatSpot> spots = new LinkedHashMap<>();
	private final Box box;

	/**
	 * Lays the table out.
	 *
	 * @param shown   the character this grimoire shows on a seat's token; null for none
	 * @param crosses whether each plate carries the cross that takes the seat away (seats mode)
	 */
	public TableLayout(Measure measure, Room room, List<? extends Snapshot.Seat> seats, Function<Snapshot.Seat, Snapshot.Character> shown,
		boolean crosses, Middle middle) {
		this.measure = measure;
		this.room = room;
		this.seats = seats.size();
		this.middle = middle;
		ring = largest();
		for (int i = 0; i < seats.size(); i++) {
			Snapshot.Seat seat = seats.get(i);
			spots.put(seat.id(), spot(angle(i), seat, shown.apply(seat), crosses));
		}
		box = switch (middle) {
			case Middle.Buttons _, Middle.Box _ -> centreBox();
			case Middle.Reveal reveal -> revealBox(reveal);
			case Middle.Won _ -> wonBox();
		};
	}

	public Ring ring() {
		return ring;
	}

	/** Each seat's spot, by its number, in the order they sit. */
	public Map<Integer, SeatSpot> spots() {
		return Collections.unmodifiableMap(spots);
	}

	/** The seat there; null for none. */
	public Integer seatAt(double x, double y) {
		for (Map.Entry<Integer, SeatSpot> e : spots.entrySet()) {
			if (e.getValue().on(x, y)) {
				return e.getKey();
			}
		}
		return null;
	}

	public Box box() {
		return box;
	}

	/**
	 * Whether what is in the middle lies clear of every seat's token (the reveal's box with the winner's name over it).
	 * In a small window the tokens may leave no room for it: its buttons then go in the bar under the table.
	 */
	public boolean fits() {
		Area at = box.area();
		if (middle instanceof Middle.Buttons || middle instanceof Middle.Box) {
			return covered(at) == 0;
		}
		// (Measured from the middle, both sides alike: a box of an odd width may come that pixel nearer to a token.)
		int top = at.y();
		int half = at.w() / 2;
		if (middle instanceof Middle.Won) {
			Result name = result();
			top = name.top();
			half = Math.max(half, (int) Math.ceil(measure.width(WIDEST_SIDE) * name.scale() / 2));
		}
		return covered(new Area(ring.cx() - half, top, 2 * half, at.y() + at.h() - top)) == 0;
	}

	/**
	 * Whether the box of what the town decides together lies over this place. The reminders under it are put away until it
	 * is over: neither drawn in pieces round its buttons, nor picked up by a click meant for the box.
	 */
	public boolean underBox(int x, int y, int w, int h) {
		return middle instanceof Middle.Box && box.area().over(new Area(x, y, w, h));
	}

	/** How tall a line of small words is that is written by a name plate. */
	private static final int LINE_BY_PLATE = 8;

	/**
	 * Where a line of small words by a seat's name plate begins: on the plate's outer side (over it where it lies over the
	 * picture, under it where it lies under); or on its inner side, over the picture, where that would be off the table.
	 */
	public int lineByThePlate(SeatSpot spot) {
		Area plate = spot.plate();
		int over = plate.y() - LINE_BY_PLATE;
		int under = plate.y() + plate.h() + 1;
		boolean outerIsOver = plate.y() < spot.picture().y();
		return outerIsOver ? over >= 0 ? over : under : under + LINE_BY_PLATE <= room.bottom() ? under : over;
	}

	/** The winner's name: it and the box of buttons under it, where there is one, are in the middle together. */
	public Result result() {
		return resultOver(box.area().h());
	}

	/**
	 * How far to each side of the middle a line of words may reach in the rows from {@code top} to {@code bottom}: up to
	 * the nearest thing lying in them, a seat's token or one of {@code others}. (Less than nothing where one lies across
	 * the middle itself: in a small window the top seat's token reaches down to the words.)
	 */
	public int clear(int top, int bottom, List<Area> others) {
		int clear = clearOfSeats(ring, top, bottom);
		for (Area other : others) {
			clear = Math.min(clear, clearOf(ring, top, bottom, other));
		}
		return clear;
	}

	/**
	 * Where a menu of this size opens: in the middle if it covers nobody there; otherwise a little lower or higher, or
	 * in a corner of the table: the first place where it lies over the fewest seats' tokens, names and pictures.
	 */
	public Area menuAt(int w, int h) {
		int centred = ring.cx() - w / 2;
		int left = room.left() + 2;
		int right = room.right() - w - 2;
		int bottom = room.bottom() - h;
		List<Area> places = List.of(new Area(centred, ring.cy() - h / 2, w, h), new Area(centred, ring.cy() + 8, w, h),
			new Area(centred, ring.cy() - h - 8, w, h), new Area(left, TOP_BAR + 2, w, h), new Area(right, TOP_BAR + 2, w, h),
			new Area(left, bottom, w, h), new Area(right, bottom, w, h));
		Area best = places.getFirst();
		long fewest = Long.MAX_VALUE;
		for (Area place : places) {
			long covered = spots.values().stream().filter(spot -> spot.under(place)).count();
			if (covered < fewest) {
				fewest = covered;
				best = place;
			}
		}
		return best;
	}

	/**
	 * The ring with the largest pictures that fit: the pictures may not touch, and the tokens (four fifths of a picture)
	 * may not either. (Smaller pictures leave a wider table, so the first size that fits, coming down, is the largest.)
	 * A few players in a small window would have tokens so large that they lie over the phase in the middle of the table:
	 * there the pictures are smaller still, as small as leaves the phase its line, but never under half.
	 */
	private Ring largest() {
		int phase = (int) Math.ceil(measure.width(WIDEST_PHASE) * 0.75f / 2) + 1;
		Ring largest = null;
		for (int avatar = 64; avatar > 16; avatar--) {
			Ring r = ring(avatar);
			if (avatar > Math.min(r.apart() - 3, (int) ((r.chord() - 2) / 0.8))) {
				continue;
			}
			if (largest == null) {
				largest = r;
			}
			if (2 * avatar < largest.avatar()) {
				break;
			}
			if (clearOfSeats(r, r.cy() - PHASE_ABOVE, r.cy() - PHASE_ABOVE + 8) >= phase) {
				return r;
			}
		}
		return largest != null ? largest : ring(16);
	}

	/** The ring for pictures of a size: each name plate lies across the outer edge of its picture, half off it. */
	private Ring ring(int avatar) {
		int areaW = room.right() - room.left();
		int areaH = room.bottom() - TOP;
		int pull = (int) Math.round(avatar * 0.72);
		int ary = Math.max(30, areaH / 2 - avatar / 2 - BANNER_H / 2 - 1);
		// Wider than tall, but not so flat that the seats at the ends crowd together.
		int arx = Math.max(30, Math.min(areaW / 2 - avatar / 2 - 2, (int) (ary * 1.5)));
		int ry = Math.max(16, ary - pull);
		int rx = Math.max(16, arx - pull);
		return new Ring(room.left() + areaW / 2, TOP + areaH / 2, rx, ry, Math.max(14, (int) Math.round(avatar * 0.8)), closest(rx, ry),
			avatar, pull, closest(arx, ary));
	}

	/**
	 * How far apart the closest two neighbours round an oval are, for squares: across or down, whichever is more (two
	 * squares that far apart just don't overlap).
	 */
	private int closest(int rx, int ry) {
		int chord = 200;
		for (int i = 0; seats > 1 && i < seats; i++) {
			double a1 = angle(i);
			double a2 = angle(i + 1);
			chord = Math.min(chord, (int) Math.max(Math.abs(rx * (Math.cos(a1) - Math.cos(a2))), Math.abs(ry * (Math.sin(a1) - Math.sin(a2)))));
		}
		return chord;
	}

	/** The angle of the seat at this place in the circle. */
	private double angle(int index) {
		return -Math.PI / 2 + 2 * Math.PI * index / seats;
	}

	private SeatSpot spot(double angle, Snapshot.Seat seat, Snapshot.Character character, boolean cross) {
		int size = ring.token();
		int av = ring.avatar();
		int acx = ring.x(angle, -ring.pull());
		int ax = acx - av / 2;
		int ay = ring.y(angle, -ring.pull()) - av / 2;
		// The name runs along the bottom of a token where there is one, and room for it: the icon is smaller over it.
		boolean named = character != null && character.name() != null && size >= NAMED;
		int icon = measure.crisp((int) (size * (named ? 0.56 : 0.66)));
		// The name plate lies across the picture's outer edge: over it at the top of the table, under it below.
		boolean above = Math.sin(ring.direction(angle)) < -0.05;
		int bannerW = Math.clamp(measure.width(seat.name()) + 8 + (cross ? CROSS_W : 0), av - 4,
			Math.max(av - 4, Math.min(ring.apart() - 4, av + 24)));
		// An empty seat's plate says so under its name, small, as the app's says "Click to claim": a line taller.
		int bannerH = seat.empty() ? BANNER_TWO_H : BANNER_H;
		int bannerY = above ? ay - bannerH / 2 - 1 : ay + av - bannerH / 2 + 1;
		return new SeatSpot(angle, ring.x(angle, 0), ring.y(angle, 0), size, icon, named, new Area(acx - bannerW / 2, bannerY, bannerW, bannerH),
			new Area(ax, ay, av, av));
	}

	/**
	 * The buttons in the middle of the table: a vote's or a pointing's, in its box under the hub, or the seats', in setup, by
	 * the phase. They are as wide as their words wherever the tokens leave the room: all in one row or two to a row,
	 * whichever lies clear of every token (a vote's box is better short, so its row is tried first; the seats' four
	 * are better two to a row, all alike, or else each as wide as its own words). On a table too crowded for any of
	 * those they are two to a row and as narrow as they must be; and of the ways that all lie over a token, the one
	 * that covers the least is taken.
	 */
	private Box centreBox() {
		int count = middle.buttons().size();
		int words = 0;
		for (String button : middle.buttons()) {
			words = Math.max(words, measure.width(button) + 10);
		}
		int narrow = Math.min(Math.max(words, 42), Math.clamp((int) (ring.radius() * 0.6), 42, 96));
		List<Box> ways = new ArrayList<>();
		if (middle instanceof Middle.Box decides) {
			int text = Math.max(measure.width(decides.title()), (int) Math.ceil(measure.width(decides.line()) * 0.75f)) + 8;
			if (decides.gives()) {
				int top = ring.cy() + BOX_TOP;
				text = count > 0 ? 0 : Math.max(Math.min(text, 2 * clearOfSeats(ring, top - 2, top + BOX_LINES_H + 2) - 4), measure.width(decides.title()) + 8);
			}
			// (Tight: the box as narrow as its buttons let it be, its lines cut to fit.)
			int tight = Math.min(text, 2 * narrow + 10);
			ways.add(centreBox(count, 0, text));
			if (!decides.buttons().isEmpty()) {
				// (With no buttons in it, its two lines are all there is: as wide as they are.)
				ways.add(centreBox(2, words, text));
				ways.add(centreBox(2, words, tight));
				ways.add(centreBox(2, narrow, tight));
			}
		} else {
			ways.add(centreBox(2, words, 0));
			ways.add(centreBox(count, 0, 0));
			ways.add(centreBox(2, 0, 0));
			ways.add(centreBox(2, narrow, 0));
		}
		Box best = ways.getFirst();
		int least = Integer.MAX_VALUE;
		for (Box way : ways) {
			int covered = covered(way.area());
			if (covered < least) {
				best = way;
				least = covered;
			}
		}
		return best;
	}

	/**
	 * One way to lay the middle's buttons out: {@code perRow} to a row, each {@code width} wide (0: each as wide as its
	 * own words), every row centred; in a vote under its two lines, in a box at least {@code text} wide.
	 */
	private Box centreBox(int perRow, int width, int text) {
		List<List<Integer>> rows = new ArrayList<>();
		for (int i = 0; i < middle.buttons().size(); i++) {
			if (i % perRow == 0) {
				rows.add(new ArrayList<>());
			}
			rows.getLast().add(width > 0 ? width : Math.max(30, measure.width(middle.buttons().get(i)) + 10));
		}
		int widest = widest(rows);
		int buttonsH = rows.size() * (CENTRE_BUTTON_H + GAP);
		if (!(middle instanceof Middle.Box)) {
			// No box: only the buttons themselves.
			int top = ring.cy() - 8;
			Area area = new Area(ring.cx() - widest / 2, top, widest, Math.max(0, buttonsH - GAP));
			return new Box(area, List.of(), centred(rows, top, CENTRE_BUTTON_H));
		}
		int top = ring.cy() + BOX_TOP;
		int w = Math.max(widest + 10, text);
		return new Box(new Area(ring.cx() - w / 2, top, w, BOX_LINES_H + buttonsH + (rows.isEmpty() ? 0 : 2)), List.of(),
			centred(rows, top + BOX_LINES_H, CENTRE_BUTTON_H));
	}

	/** How wide a row of buttons is, the gaps between them with it. */
	private static int across(List<Integer> row) {
		return row.stream().mapToInt(Integer::intValue).sum() + GAP * (row.size() - 1);
	}

	private static int widest(List<List<Integer>> rows) {
		return rows.stream().mapToInt(TableLayout::across).max().orElse(0);
	}

	/** Where the buttons of these rows go (a row is how wide each of its buttons is): under each other from {@code top}, every row centred. */
	private List<Area> centred(List<List<Integer>> rows, int top, int height) {
		List<Area> places = new ArrayList<>();
		int y = top;
		for (List<Integer> row : rows) {
			int x = ring.cx() - across(row) / 2;
			for (int w : row) {
				places.add(new Area(x, y, w, height));
				x += w + GAP;
			}
			y += height + GAP;
		}
		return places;
	}

	/** How much of the seats' tokens something in the middle lies over, in pixels: 0 when it is clear of them all. */
	private int covered(Area area) {
		int half = ring.token() / 2 + 2;
		int covered = 0;
		for (SeatSpot spot : spots.values()) {
			int across = Math.min(area.x() + area.w(), spot.cx() + half) - Math.max(area.x(), spot.cx() - half);
			int down = Math.min(area.y() + area.h(), spot.cy() + half) - Math.max(area.y(), spot.cy() - half);
			if (across > 0 && down > 0) {
				covered += across * down;
			}
		}
		return covered;
	}

	/** The reveal's box until the result is shown: in the middle of the table, with what to do written in it over its buttons. */
	private Box revealBox(Middle.Reveal reveal) {
		List<List<Integer>> rows = revealRows();
		int w = Math.min(mostAcross(), Math.max(widest(rows) + 10, 170));
		List<String> lines = reveal.text().apply(w);
		int words = REVEAL_HEADING_H + (lines.size() + (reveal.note() ? 1 : 0)) * REVEAL_LINE_H + 4;
		int h = words + rows.size() * (REVEAL_BUTTON_H + GAP) + 3;
		int y = onTheTable(ring.cy() - h / 2, h);
		return new Box(new Area(ring.cx() - w / 2, y, w, h), lines, centred(rows, y + words, REVEAL_BUTTON_H));
	}

	/**
	 * The reveal's box once the winner's name has the middle: only its buttons, under the name. (The app's box moves down
	 * out of the name's way too; here there is less room, and it would lie over the tokens at the bottom of the table.)
	 */
	private Box wonBox() {
		List<List<Integer>> rows = revealRows();
		int w = widest(rows) + 10;
		int h = 4 + rows.size() * (REVEAL_BUTTON_H + GAP) + 2;
		Result name = resultOver(h);
		int y = onTheTable(name.top() + name.height() + 5, h);
		return new Box(new Area(ring.cx() - w / 2, y, w, h), List.of(), centred(rows, y + 4, REVEAL_BUTTON_H));
	}

	/** The widest the reveal's box may be, in this room. */
	private int mostAcross() {
		return Math.max(120, Math.min(room.right() - room.left() - 8, 250));
	}

	/** The reveal's buttons, as wide as their words, side by side; whatever doesn't fit goes on the next row. */
	private List<List<Integer>> revealRows() {
		int most = mostAcross() - 10;
		List<List<Integer>> rows = new ArrayList<>();
		for (String button : middle.buttons()) {
			int w = Math.min(measure.width(button) + 10, most);
			if (rows.isEmpty() || across(rows.getLast()) + GAP + w > most) {
				rows.add(new ArrayList<>());
			}
			rows.getLast().add(w);
		}
		return rows;
	}

	/** The nearest to {@code y} at which something this tall is all on the table. */
	private int onTheTable(int y, int h) {
		return Math.max(TOP, Math.min(y, room.bottom() + 1 - h));
	}

	/** The winner's name with something {@code under} tall under it, or nothing. */
	private Result resultOver(int under) {
		float scale = Math.clamp(ring.radius() * 1.15f / Math.max(1, measure.width(WIDEST_SIDE)), 2f, 6f);
		float small = Math.max(1f, scale / 2.6f);
		int height = (int) Math.ceil(8 * scale + 2 + 8 * small);
		return new Result(Math.max(TOP, ring.cy() - (height + (under > 0 ? 5 + under : 0)) / 2), scale, small, height);
	}

	/** The same as {@link #clear} for the seats' tokens alone, on a ring of any size: what the table's size is decided by. */
	private int clearOfSeats(Ring r, int top, int bottom) {
		int clear = 10000;
		int half = r.token() / 2;
		for (int i = 0; i < seats; i++) {
			double angle = angle(i);
			clear = Math.min(clear, clearOf(r, top, bottom, new Area(r.x(angle, 0) - half, r.y(angle, 0) - half, r.token(), r.token())));
		}
		return clear;
	}

	/** How far from the middle one token leaves a line of words in those rows; no limit where it isn't in them. */
	private static int clearOf(Ring r, int top, int bottom, Area token) {
		int left = token.x() - 1;
		int right = token.x() + token.w() + 1;
		if (token.y() - 1 >= bottom || token.y() + token.h() + 1 <= top) {
			return 10000;
		}
		int gap = left >= r.cx() ? left - r.cx() : right <= r.cx() ? r.cx() - right : 0;
		return gap - 1;
	}
}
