package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.grimoire.TableLayout.Area;
import dev.clocktower.grimoire.TableLayout.Box;
import dev.clocktower.grimoire.TableLayout.Middle;
import dev.clocktower.grimoire.TableLayout.Ring;
import dev.clocktower.grimoire.TableLayout.Room;
import dev.clocktower.grimoire.TableLayout.SeatSpot;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Where the seats are on a grimoire's table, what is in its middle and where a menu opens, for the circles of real games
 * in windows of several sizes.
 */
class TableLayoutTest {
	/** Characters of Trouble Brewing, as many as the largest game has players. */
	private static final String[] CHARACTERS = {"washerwoman", "librarian", "investigator", "chef", "empath", "fortuneteller",
		"undertaker", "monk", "ravenkeeper", "virgin", "slayer", "soldier", "butler", "poisoner", "imp"};

	/** The room in a window of 1280 by 720 at GUI scale 2, with only the tabs at the sides. */
	private static final Room WIDE = new Room(12, 628, 356);
	/** The same with a bar of buttons under the table. */
	private static final Room OVER_THE_BAR = new Room(12, 628, 334);
	/** The room in Minecraft's own window, 854 by 480 at GUI scale 2. */
	private static final Room SMALL = new Room(12, 415, 236);
	/** The same with the INFO panel open and a bar of buttons. */
	private static final Room BY_THE_PANEL = new Room(12, 245, 214);
	/** The least there is: 640 by 480 at GUI scale 2, with the panel and the bar. */
	private static final Room LEAST = new Room(12, 148, 214);
	/** A window dragged as low as it goes: nothing on the table has the room it asks for. */
	private static final Room LOW = new Room(12, 415, 60);
	/** The room in a window of 1920 by 1080 at GUI scale 2. */
	private static final Room LARGE = new Room(12, 948, 536);

	private static final String MAJORITY = "Majority is 3 votes";
	/** The longest names there are. */
	private static final String LONG_NOMINATION = "xXDragonSlayerXx nominated ABCDEFGHIJKLMNOP  ✋ 0";
	private static final List<String> VOTES_BUTTONS = List.of("Countdown", "Start", "Count now", "Cancel vote");
	private static final List<String> SEATS_BUTTONS = List.of("Add seat", "Shuffle", "Clear empty", "Clear all");
	private static final List<String> REVEALS_BUTTONS = List.of("Game result", "Remaining players", "Cancel");
	private static final Middle NOTHING = new Middle.Buttons(List.of());
	private static final Middle REVEAL = reveal(true, REVEALS_BUTTONS);
	/** The same once everyone has been shown who won. */
	private static final Middle WON = new Middle.Won(REVEALS_BUTTONS);

	/** Every letter 6 wide, and icons whole at every multiple of 8: an even GUI scale. */
	private static final TableLayout.Measure EVEN = measure(6, 8);
	/** The same at an odd GUI scale: only multiples of 16. */
	private static final TableLayout.Measure ODD = measure(6, 16);

	private static TableLayout.Measure measure(int letter, int step) {
		return new TableLayout.Measure() {
			@Override
			public int width(String words) {
				return letter * words.length();
			}

			@Override
			public int crisp(int room) {
				return Math.max(8, room / step * step);
			}
		};
	}

	/** The seats of those circles that are only laid out, by how many there are. */
	private static final Map<Integer, List<? extends Snapshot.Seat>> CIRCLES = new HashMap<>();

	/** Before a game of Trouble Brewing: that many seats, a player with a character in each of the first fifteen. */
	private static Table circle(int seats) {
		int players = Math.min(seats, CHARACTERS.length);
		Table t = Table.inSetup("tb", Arrays.copyOf(CHARACTERS, players));
		for (int i = players; i < seats; i++) {
			t.act(new Action.AddSeat());
		}
		assertEquals(seats, t.state().seats().size());
		return t;
	}

	/** The Storyteller's table: every token shows its character. */
	private static TableLayout table(Room room, int seats, Middle middle) {
		return new TableLayout(EVEN, room, CIRCLES.computeIfAbsent(seats, n -> circle(n).state().seats()), Snapshot.Seat::character, false, middle);
	}

	private static Middle vote(List<String> buttons) {
		return new Middle.Box(MAJORITY, "Notch nominated TheOneAndOnly  ✋ 0", buttons, false);
	}

	/** The reveal's box with two lines of text over its buttons. */
	private static Middle reveal(boolean note, List<String> buttons) {
		return new Middle.Reveal(width -> List.of("As wide as " + width, "and a second line"), note, buttons);
	}

	private static List<SeatSpot> spots(TableLayout table) {
		return List.copyOf(table.spots().values());
	}

	// ------------------------------------------------------------ the seats

	@Test
	void theSeatsGoRoundClockwiseFromTheTop() {
		Table t = circle(12);
		TableLayout table = new TableLayout(EVEN, WIDE, t.state().seats(), Snapshot.Seat::character, false, NOTHING);
		assertEquals(t.state().seats().stream().map(Snapshot.Seat::id).toList(), List.copyOf(table.spots().keySet()));
		List<SeatSpot> spots = spots(table);
		Ring ring = table.ring();
		assertEquals(320, ring.cx());
		assertEquals(179, ring.cy());
		assertEquals(ring.cx(), spots.get(0).cx());
		assertEquals(ring.cy() - ring.ry(), spots.get(0).cy());
		assertEquals(ring.cx() + ring.rx(), spots.get(3).cx());
		assertEquals(ring.cy(), spots.get(3).cy());
		assertEquals(ring.cy() + ring.ry(), spots.get(6).cy());
		assertEquals(ring.cx() - ring.rx(), spots.get(9).cx());
		// In the order they sit, not by their numbers: a player who was moved to the top is there.
		t.act(new Action.MoveSeat(5, 0));
		TableLayout moved = new TableLayout(EVEN, WIDE, t.state().seats(), Snapshot.Seat::character, false, NOTHING);
		assertEquals(5, t.state().seats().getFirst().id());
		assertEquals(t.state().seats().stream().map(Snapshot.Seat::id).toList(), List.copyOf(moved.spots().keySet()));
		assertEquals(ring.cy() - ring.ry(), moved.spots().get(5).cy());
	}

	@Test
	void theOvalSaysHowFarAndWhichWayEachSeatIs() {
		TableLayout table = table(WIDE, 12, NOTHING);
		Ring ring = table.ring();
		List<SeatSpot> spots = spots(table);
		for (int i = 0; i < 12; i++) {
			int across = spots.get(i).cx() - ring.cx();
			int down = spots.get(i).cy() - ring.cy();
			assertEquals(Math.hypot(across, down), ring.reach(spots.get(i).angle()), 1, "seat " + (i + 1));
			assertEquals(Math.atan2(down, across), ring.direction(spots.get(i).angle()), 0.01, "seat " + (i + 1));
		}
	}

	@Test
	void neighboursNeverTouch() {
		for (Room room : List.of(WIDE, OVER_THE_BAR, SMALL, BY_THE_PANEL)) {
			for (int seats = 5; seats <= 20; seats++) {
				List<SeatSpot> spots = spots(table(room, seats, NOTHING));
				for (int i = 0; i < seats; i++) {
					SeatSpot a = spots.get(i);
					SeatSpot b = spots.get((i + 1) % seats);
					String where = "seats " + (i + 1) + " and next of " + seats + " in " + room;
					assertTrue(Math.max(Math.abs(a.cx() - b.cx()), Math.abs(a.cy() - b.cy())) > a.size(), "tokens, " + where);
					assertTrue(Math.max(Math.abs(a.picture().x() - b.picture().x()), Math.abs(a.picture().y() - b.picture().y())) > a.picture().w(),
						"pictures, " + where);
				}
			}
		}
	}

	@Test
	void thePicturesAreAsLargeAsTheRoomLeavesThem() {
		assertEquals(64, table(WIDE, 1, NOTHING).ring().avatar());
		assertEquals(64, table(WIDE, 5, NOTHING).ring().avatar());
		assertEquals(58, table(WIDE, 12, NOTHING).ring().avatar());
		assertEquals(47, table(WIDE, 15, NOTHING).ring().avatar());
		// (With more seats it is the pictures that would touch first, not the tokens.)
		assertEquals(45, table(WIDE, 16, NOTHING).ring().avatar());
		assertEquals(38, table(WIDE, 19, NOTHING).ring().avatar());
		// A bar of buttons under the table leaves it less, and a small window less again.
		assertEquals(55, table(OVER_THE_BAR, 12, NOTHING).ring().avatar());
		assertEquals(37, table(SMALL, 12, NOTHING).ring().avatar());
		// (Four in a narrow one have them smaller than would fit: the top seat's token would lie over the phase.)
		assertEquals(43, table(BY_THE_PANEL, 4, NOTHING).ring().avatar());
		assertEquals(46, table(WIDE, 12, NOTHING).ring().token());
		assertEquals(30, table(SMALL, 12, NOTHING).ring().token());
		// In a narrow room the seats at the ends reach to its sides.
		assertEquals(new Ring(128, 108, 77, 63, 25, 28, 31, 22, 36), table(BY_THE_PANEL, 12, NOTHING).ring());
	}

	@Test
	void whereNothingFitsTheTableIsStillThere() {
		assertEquals(new Ring(213, 31, 33, 18, 14, 5, 16, 12, 8), table(LOW, 20, NOTHING).ring());
		assertEquals(new Ring(213, 31, 18, 16, 30, 32, 37, 27, 60), table(LOW, 2, NOTHING).ring());
		assertEquals(new Ring(80, 108, 16, 43, 38, 86, 47, 34, 154), table(LEAST, 2, NOTHING).ring());
		assertEquals(16, table(LEAST, 2, NOTHING).ring().radius());
	}

	@Test
	void theTokensLeaveThePhaseItsLineInTheMiddle() {
		int phase = (int) Math.ceil(EVEN.width("Day 9  Nominations") * 0.75 / 2) + 1;
		for (Room room : List.of(WIDE, OVER_THE_BAR, SMALL, BY_THE_PANEL)) {
			for (int seats = 5; seats <= 20; seats++) {
				TableLayout table = table(room, seats, NOTHING);
				int top = table.ring().cy() - TableLayout.PHASE_ABOVE;
				assertTrue(table.clear(top, top + 8, List.of()) >= phase, seats + " seats in " + room);
			}
		}
		// Where not even pictures half the size would leave it, they stay as large as fits.
		TableLayout least = table(LEAST, 5, NOTHING);
		assertEquals(33, least.ring().avatar());
		int top = least.ring().cy() - TableLayout.PHASE_ABOVE;
		assertTrue(least.clear(top, top + 8, List.of()) < phase);
		// (Pictures of 18 would leave it here: less than half of these.)
		assertEquals(37, table(new Room(12, 415, 120), 2, NOTHING).ring().avatar());
	}

	@Test
	void aPlateLiesAcrossTheOuterEdgeOfItsPicture() {
		TableLayout table = table(WIDE, 12, NOTHING);
		Ring ring = table.ring();
		List<SeatSpot> spots = spots(table);
		for (int i = 0; i < 12; i++) {
			SeatSpot spot = spots.get(i);
			// (Over the picture on the upper half; under it on the lower, and at the two ends.)
			Area plate = spot.plate();
			Area picture = spot.picture();
			assertEquals(i < 3 || i > 9 ? picture.y() - 6 : picture.y() + picture.h() - 4, plate.y(), "seat " + (i + 1));
			assertEquals(11, plate.h());
			assertEquals(picture.x() + picture.w() / 2, plate.x() + plate.w() / 2);
			double toToken = Math.hypot(spot.cx() - ring.cx(), spot.cy() - ring.cy());
			double toPicture = Math.hypot(picture.x() + picture.w() / 2 - ring.cx(), picture.y() + picture.h() / 2 - ring.cy());
			assertTrue(toPicture > toToken + picture.w() / 2.0, "seat " + (i + 1));
		}
		// (A short name's plate is nearly as wide as the picture all the same.)
		assertEquals(new SeatSpot(-Math.PI / 2 + 2 * Math.PI * 11 / 12, 234, 92, 46, 24, true, new Area(186, 21, 54, 11), new Area(184, 27, 58, 58)),
			spots.getLast());
	}

	/** The room in a window of 1920 by 1080 at GUI scale 4, Minecraft's own choice there; and with a bar of buttons. */
	private static final Room LARGE_LETTERS = new Room(12, 468, 266);
	private static final Room LARGE_LETTERS_OVER_THE_BAR = new Room(12, 468, 244);

	/** The seats whose line of words by the name plate lies over their picture. */
	private static List<Integer> overTheirPicture(TableLayout table) {
		return table.spots().entrySet().stream().filter(seat -> {
			int line = table.lineByThePlate(seat.getValue());
			Area picture = seat.getValue().picture();
			return line > picture.y() && line + 8 < picture.y() + picture.h();
		}).map(Map.Entry::getKey).toList();
	}

	/**
	 * What is written by a name plate (whom somebody points at, a Traveller's character) is off the picture, on the plate's
	 * other side; but at the top and the foot of the table there is no room for it there, and it is over the picture.
	 */
	@Test
	void theLineByANamePlateIsNeverOffTheTable() {
		TableLayout crowded = table(LARGE_LETTERS_OVER_THE_BAR, 15, NOTHING);
		assertEquals(25, crowded.ring().token(), "too small for the words to be on it");
		assertEquals(List.of(1, 8, 9), overTheirPicture(crowded));
		for (Room room : List.of(WIDE, OVER_THE_BAR, SMALL, BY_THE_PANEL, LARGE_LETTERS, LARGE_LETTERS_OVER_THE_BAR)) {
			for (int seats = 5; seats <= 20; seats++) {
				TableLayout table = table(room, seats, NOTHING);
				table.spots().forEach((id, spot) -> {
					String where = "seat " + id + " of " + table.spots().size() + " in " + room;
					Area line = new Area(spot.plate().x(), table.lineByThePlate(spot), spot.plate().w(), 8);
					assertTrue(line.y() >= 0 && line.y() + line.h() <= room.bottom(), where + ": " + line);
					assertFalse(line.over(spot.plate()), where + ", on the name");
				});
			}
		}
	}

	@Test
	void aLongNamesPlateStopsShortOfItsNeighbours() {
		// (Seat 6's name, of 16 letters, would be 104 wide on it: at most 24 wider than the picture...)
		SeatSpot roomy = spots(table(WIDE, 8, NOTHING)).get(5);
		assertEquals(64, roomy.picture().w());
		assertEquals(64 + 24, roomy.plate().w());
		// ...and never as wide as the pictures are apart. (Seat 2's, of 13 letters, would be 86.)
		TableLayout twelve = table(WIDE, 12, NOTHING);
		assertEquals(70, twelve.ring().apart());
		assertEquals(70 - 4, spots(twelve).get(1).plate().w());
	}

	@Test
	void anEmptySeatsPlateIsALineTaller() {
		Table t = circle(5);
		t.act(new Action.AddSeat());
		List<? extends Snapshot.Seat> seats = t.state().seats();
		TableLayout table = new TableLayout(EVEN, WIDE, seats, Snapshot.Seat::character, false, NOTHING);
		for (Snapshot.Seat seat : seats) {
			assertEquals(seat.empty() ? 15 : 11, table.spots().get(seat.id()).plate().h(), seat.name());
		}
		assertTrue(seats.getLast().empty());
	}

	@Test
	void inSeatsModeAPlateHasRoomForItsCross() {
		Table t = circle(5);
		List<? extends Snapshot.Seat> seats = t.state().seats();
		// (A name wider than its picture, and with room beside it for the cross.)
		Area plain = spots(new TableLayout(EVEN, WIDE, seats, Snapshot.Seat::character, false, NOTHING)).get(4).plate();
		SeatSpot crossed = spots(new TableLayout(EVEN, WIDE, seats, Snapshot.Seat::character, true, NOTHING)).get(4);
		Area plate = crossed.plate();
		assertEquals(6 * seats.get(4).name().length() + 8, plain.w());
		assertEquals(plain.w() + 9, plate.w());
		int right = plate.x() + plate.w();
		int middle = plate.y() + plate.h() / 2;
		assertTrue(crossed.onCross(right - 1, middle));
		assertTrue(crossed.onCross(right - 9, middle));
		assertFalse(crossed.onCross(right - 10, middle));
		assertFalse(crossed.onCross(right, middle));
		// (Over and under it are the seat's picture and token.)
		assertTrue(crossed.onCross(right - 1, plate.y()));
		assertFalse(crossed.onCross(right - 1, plate.y() - 1));
		assertFalse(crossed.onCross(right - 1, plate.y() + plate.h()));
	}

	@Test
	void aNameOnATokenTakesRoomFromItsIcon() {
		Table t = circle(15);
		List<? extends Snapshot.Seat> storytellers = t.state().seats();
		List<? extends Snapshot.Seat> players = t.sent().latest(t.players().getFirst().id()).seats();
		SeatSpot named = spots(new TableLayout(EVEN, WIDE, storytellers, Snapshot.Seat::character, false, NOTHING)).getFirst();
		SeatSpot blank = spots(new TableLayout(EVEN, WIDE, players, Snapshot.Seat::character, false, NOTHING)).getFirst();
		assertEquals(38, named.size());
		assertTrue(named.named());
		assertEquals(16, named.icon());
		assertFalse(blank.named());
		assertEquals(24, blank.icon());
		// A player's guess is on the token in their own grimoire; a character without a name takes no room for one.
		Snapshot.Character guess = storytellers.getFirst().character();
		assertTrue(spots(new TableLayout(EVEN, WIDE, players, seat -> guess, false, NOTHING)).getFirst().named());
		Snapshot.Character nameless = new Snapshot.Character(guess.id(), null, null, "", List.of(), List.of());
		assertFalse(spots(new TableLayout(EVEN, WIDE, players, seat -> nameless, false, NOTHING)).getFirst().named());
		// At an odd GUI scale an icon's pixels are whole at fewer sizes.
		assertEquals(16, spots(new TableLayout(ODD, WIDE, players, Snapshot.Seat::character, false, NOTHING)).getFirst().icon());
		// The smallest token with a name on it is 26 wide; on a smaller one there is no room for it.
		SeatSpot smallest = spots(table(SMALL, 14, NOTHING)).getFirst();
		assertEquals(26, smallest.size());
		assertTrue(smallest.named());
		SeatSpot smaller = spots(table(BY_THE_PANEL, 12, NOTHING)).getFirst();
		assertEquals(25, smaller.size());
		assertFalse(smaller.named());
	}

	// ------------------------------------------------------------ what a place is on

	@Test
	void aSeatIsFoundByItsPictureItsPlateAndItsToken() {
		for (int seats = 5; seats <= 20; seats++) {
			TableLayout table = table(WIDE, seats, NOTHING);
			assertNull(table.seatAt(table.ring().cx(), table.ring().cy()));
			assertNull(table.seatAt(1, 1));
			table.spots().forEach((id, spot) -> {
				assertEquals(id, table.seatAt(spot.cx(), spot.cy()));
				assertEquals(id, table.seatAt(spot.picture().x() + spot.picture().w() / 2, spot.picture().y() + spot.picture().h() / 2));
				assertEquals(id, table.seatAt(spot.plate().x() + spot.plate().w() / 2, spot.plate().y() + spot.plate().h() / 2));
			});
		}
		// Where two seats of a crowded table lie over each other a little, it is the first of them.
		assertTrue(spots(table(WIDE, 17, NOTHING)).get(12).on(120, 248));
		assertEquals(12, table(WIDE, 17, NOTHING).seatAt(120, 248));
		// To the edge of the token and no further. (The foot of the top seat's, which its picture doesn't reach.)
		SeatSpot top = spots(table(WIDE, 12, NOTHING)).getFirst();
		int foot = top.cy() + 23;
		assertEquals(46, top.size());
		assertEquals(new Area(top.cx() - 23, foot - 46, 46, 46), top.token());
		assertTrue(top.on(top.cx() - 23, foot));
		assertTrue(top.on(top.cx() + 23, foot));
		assertFalse(top.on(top.cx() - 24, foot));
		assertFalse(top.on(top.cx() + 24, foot));
		assertFalse(top.on(top.cx(), foot + 1));
		// Of the picture, which reaches further to the sides than the token does; and of a plate wider than both.
		Area picture = top.picture();
		int beside = picture.y() + picture.h() / 2;
		assertTrue(top.on(picture.x(), beside));
		assertTrue(top.on(picture.x() + picture.w() - 1, beside));
		assertFalse(top.on(picture.x() - 1, beside));
		assertFalse(top.on(picture.x() + picture.w(), beside));
		SeatSpot wide = spots(table(WIDE, 8, NOTHING)).get(5);
		Area plate = wide.plate();
		int along = plate.y() + plate.h() - 1;
		assertTrue(plate.w() > wide.picture().w());
		assertTrue(wide.on(plate.x(), along));
		assertTrue(wide.on(plate.x() + plate.w() - 1, along));
		assertFalse(wide.on(plate.x() - 1, along));
		assertFalse(wide.on(plate.x() + plate.w(), along));
		assertFalse(wide.on(plate.x(), along + 1));
	}

	@Test
	void theTopQuarterOfATokenIsForTheShroudAndItsMiddleForTheVoteToken() {
		SeatSpot spot = spots(table(WIDE, 12, NOTHING)).getFirst();
		int top = spot.cy() - spot.size() / 2;
		assertTrue(spot.onTop(spot.cx(), top + 1));
		assertTrue(spot.onTop(spot.cx(), top + spot.size() / 4 - 1));
		assertFalse(spot.onTop(spot.cx(), top + spot.size() / 4.0));
		assertFalse(spot.onTop(spot.cx(), top - 1));
		// The vote token is half as large as the icon, and hangs from the shroud's top.
		assertEquals(24, spot.icon());
		assertTrue(spot.onVoteToken(spot.cx() - 6, top + 1));
		assertTrue(spot.onVoteToken(spot.cx() + 5, top + 12));
		assertFalse(spot.onVoteToken(spot.cx() - 7, top + 1));
		assertFalse(spot.onVoteToken(spot.cx(), top + 13));
		// On a small token it is only 4 across, and is aimed at as if it were 8.
		SeatSpot small = spots(table(SMALL, 13, NOTHING)).getFirst();
		int smallTop = small.cy() - small.size() / 2;
		assertEquals(8, small.icon());
		assertTrue(small.onVoteToken(small.cx() - 4, smallTop));
		assertTrue(small.onVoteToken(small.cx() + 3, smallTop + 7));
		assertFalse(small.onVoteToken(small.cx() - 5, smallTop));
		assertFalse(small.onVoteToken(small.cx(), smallTop + 8));
	}

	@Test
	void anEmptyCircleHasNobodyToFind() {
		TableLayout table = new TableLayout(EVEN, WIDE, circle(0).state().seats(), Snapshot.Seat::character, false,
			new Middle.Buttons(SEATS_BUTTONS));
		assertTrue(table.spots().isEmpty());
		assertNull(table.seatAt(320, 179));
		assertTrue(table.fits());
		assertEquals(4, table.box().buttons().size());
	}

	// ------------------------------------------------------------ the middle

	@Test
	void theSeatsButtonsAreTwoToARowAllAlike() {
		for (int seats : new int[] {5, 7, 8, 12, 15}) {
			TableLayout table = table(WIDE, seats, new Middle.Buttons(SEATS_BUTTONS));
			// (As wide as the widest of their words.)
			assertEquals(List.of(new Area(243, 171, 76, 16), new Area(321, 171, 76, 16), new Area(243, 189, 76, 16), new Area(321, 189, 76, 16)),
				table.box().buttons());
			assertEquals(new Area(243, 171, 154, 34), table.box().area());
			assertTrue(table.fits());
		}
		// Among the tokens of a small window: each as wide as its own words, two to a row or in one.
		assertEquals(List.of(new Area(157, 111, 58, 16), new Area(217, 111, 52, 16), new Area(142, 129, 76, 16), new Area(220, 129, 64, 16)),
			table(SMALL, 9, new Middle.Buttons(SEATS_BUTTONS)).box().buttons());
		assertEquals(new Area(85, 111, 256, 16), table(SMALL, 2, new Middle.Buttons(SEATS_BUTTONS)).box().area());
		// (A button is at least 30 wide.)
		assertEquals(List.of(new Area(196, 171, 30, 16), new Area(228, 171, 184, 16), new Area(414, 171, 30, 16)),
			table(WIDE, 6, new Middle.Buttons(List.of("No", "Everybody who is still hidden", "Go"))).box().buttons());
		// (Two to a row and cut short they are at most 96 wide.)
		assertEquals(194, table(new Room(12, 508, 516), 12, new Middle.Buttons(Collections.nCopies(4, "Everybody who is still hidden"))).box().area().w());
		// A pixel or two from a token is too near.
		assertFalse(table(SMALL, 6, new Middle.Buttons(SEATS_BUTTONS)).fits());
		// Where even as narrow as they get they lie over a token, they still go there: it is the way that covers least.
		assertEquals(new Area(170, 111, 86, 34), table(SMALL, 5, new Middle.Buttons(SEATS_BUTTONS)).box().area());
	}

	@Test
	void aVotesBoxTakesTheFirstWayThatIsClearOfTheTokens() {
		// All in one row, two to a row and narrower, or no way at all.
		TableLayout fifteen = table(WIDE, 15, vote(VOTES_BUTTONS));
		assertTrue(fifteen.fits());
		assertEquals(new Area(190, 188, 260, 45), fifteen.box().area());
		assertEquals(List.of(new Area(195, 213, 64, 16), new Area(261, 213, 40, 16), new Area(303, 213, 64, 16), new Area(369, 213, 76, 16)),
			fifteen.box().buttons());
		TableLayout five = table(WIDE, 5, vote(VOTES_BUTTONS));
		assertTrue(five.fits());
		assertEquals(new Area(259, 188, 122, 63), five.box().area());
		// Two to a row under the whole of a line longer than they are, where there is room for it.
		TableLayout fourteen = table(WIDE, 14, new Middle.Box(MAJORITY, LONG_NOMINATION, VOTES_BUTTONS, false));
		assertTrue(fourteen.fits());
		assertEquals(new Area(208, 188, 224, 63), fourteen.box().area());
		// Where there is not, the line is cut, and the box is no wider than the buttons.
		TableLayout thirteen = table(OVER_THE_BAR, 13, new Middle.Box(MAJORITY, LONG_NOMINATION, VOTES_BUTTONS, false));
		assertTrue(thirteen.fits());
		assertEquals(new Area(238, 177, 164, 63), thirteen.box().area());
		// While the clock counts there is one button: as wide as its words, though the line over it is cut.
		TableLayout counting = table(WIDE, 8, new Middle.Box(MAJORITY, LONG_NOMINATION, List.of("Cancel vote"), false));
		assertTrue(counting.fits());
		assertEquals(new Area(260, 188, 120, 45), counting.box().area());
		assertEquals(List.of(new Area(282, 213, 76, 16)), counting.box().buttons());
		assertFalse(table(WIDE, 12, vote(VOTES_BUTTONS)).fits());
		for (int seats = 5; seats <= 20; seats++) {
			assertFalse(table(SMALL, seats, vote(VOTES_BUTTONS)).fits(), seats + " seats");
		}
	}

	@Test
	void aVotesBoxWithoutButtonsIsAsWideAsItsLines() {
		TableLayout table = table(WIDE, 12, vote(List.of()));
		assertEquals(new Area(240, 188, 161, 25), table.box().area());
		assertTrue(table.box().buttons().isEmpty());
		// (The majority is written larger than who nominated whom.)
		assertEquals(122, table(WIDE, 12, new Middle.Box(MAJORITY, "Bo nominated Bo", List.of(), false)).box().area().w());
		// (Even over the tokens of a small window.)
		assertEquals(161, table(SMALL, 5, vote(List.of())).box().area().w());
	}

	/** What a pointing's box says is on the tokens too: its words give way to them, and its buttons never move for them. */
	@Test
	void aPointingsWordsGiveWayToItsButtonsAndToTheTokens() {
		List<String> buttons = List.of("Notch babysits", "Point again", "Cancel");
		String count = "3 point at TheOneAndOnly, 2 at Notch, 1 at Papa, 1 at Dinnerbone";
		Box asked = table(WIDE, 5, new Middle.Box("Who babysits?", "0 of 5 point", buttons, true)).box();
		Box frozen = table(WIDE, 5, new Middle.Box("They don't agree", count, buttons, true)).box();
		assertEquals(asked, frozen, "nothing moves, whatever it comes to say");
		// With no buttons it is as wide as its words where there is room for them, and else ends where the tokens begin.
		TableLayout roomy = table(WIDE, 5, new Middle.Box("Who dies?", "Click a player to point at them", List.of(), true));
		assertEquals((int) Math.ceil(EVEN.width("Click a player to point at them") * 0.75f) + 8, roomy.box().area().w());
		for (int seats = 5; seats <= 20; seats++) {
			for (Room room : List.of(WIDE, SMALL)) {
				TableLayout table = table(room, seats, new Middle.Box("Who dies?", count, List.of(), true));
				int title = EVEN.width("Who dies?") + 8;
				assertTrue(table.fits() || table.box().area().w() == title, seats + " seats: " + table.box().area());
				assertTrue(table.box().area().w() >= title, "but the question is always read");
			}
		}
	}

	@Test
	void onlyAVotesBoxPutsTheRemindersUnderItAway() {
		TableLayout voting = table(WIDE, 12, vote(List.of()));
		Area box = voting.box().area();
		assertTrue(voting.underBox(box.x(), box.y(), 16, 16));
		assertTrue(voting.underBox(box.x() - 15, box.y() - 15, 16, 16));
		assertFalse(voting.underBox(box.x() - 16, box.y(), 16, 16));
		assertFalse(voting.underBox(box.x(), box.y() + box.h(), 16, 16));
		assertFalse(voting.underBox(box.x() + box.w(), box.y(), 16, 16));
		assertFalse(voting.underBox(box.x(), box.y() - 16, 16, 16));
		TableLayout seats = table(WIDE, 12, new Middle.Buttons(SEATS_BUTTONS));
		assertFalse(seats.underBox(seats.box().area().x(), seats.box().area().y(), 16, 16));
		TableLayout ended = table(WIDE, 12, REVEAL);
		assertFalse(ended.underBox(ended.box().area().x(), ended.box().area().y(), 16, 16));
	}

	@Test
	void theRevealsBoxIsInTheMiddleUntilTheResultIsShown() {
		TableLayout before = table(WIDE, 5, REVEAL);
		assertEquals(new Area(196, 147, 248, 65), before.box().area());
		assertEquals(List.of("As wide as 248", "and a second line"), before.box().lines());
		assertEquals(3, before.box().buttons().size());
		assertTrue(before.fits());

		TableLayout after = table(WIDE, 5, WON);
		TableLayout.Result name = after.result();
		Area box = after.box().area();
		assertTrue(after.box().lines().isEmpty());
		assertEquals(name.top() + name.height() + 5, box.y());
		assertEquals(248, box.w());
		assertEquals(23, box.h());
		assertEquals(List.of(new Area(201, 200, 76, 15), new Area(279, 200, 112, 15), new Area(393, 200, 46, 15)), after.box().buttons());
		// The two together are in the middle.
		assertEquals(after.ring().cy(), (name.top() + box.y() + box.h()) / 2);
		assertTrue(after.fits());
		// (No wider than its buttons.)
		assertEquals(new Area(292, 196, 56, 23), table(WIDE, 5, new Middle.Won(List.of("Cancel"))).box().area());
		// With no box under it, for the players, the name has the middle to itself.
		TableLayout.Result alone = table(WIDE, 5, NOTHING).result();
		assertEquals(after.ring().cy(), alone.top() + alone.height() / 2);
		assertEquals(name.scale(), alone.scale());
		// With one button it is still wide enough for its words.
		assertEquals(170, table(WIDE, 5, reveal(true, List.of("Cancel"))).box().area().w());
		// Without a note it is a line shorter.
		assertEquals(new Area(196, 151, 248, 57), table(WIDE, 5, reveal(false, REVEALS_BUTTONS)).box().area());
		// It is never wider than 250, however long a button's words are, and in the narrowest window never narrower than 120.
		TableLayout.Box widest = table(WIDE, 5, reveal(true, List.of("Everybody who is still hidden, one after another"))).box();
		assertEquals(250, widest.area().w());
		assertEquals(240, widest.buttons().getFirst().w());
		assertEquals(120, table(new Room(12, 108, 236), 5, REVEAL).box().area().w());
	}

	@Test
	void theWinnersNameIsAsLargeAsTheMiddleIs() {
		assertEquals(new TableLayout.Result(153, 93 * 1.15f / 24, 93 * 1.15f / 24 / 2.6f, 52), table(WIDE, 5, NOTHING).result());
		// But no larger than six times the letters' size, and no smaller than twice; "HAS WON!" no smaller than they are.
		assertEquals(6f, table(LARGE, 15, NOTHING).result().scale());
		assertEquals(new TableLayout.Result(18, 2f, 1f, 26), table(LOW, 5, NOTHING).result());
	}

	@Test
	void inAWindowTooLowForThemTheNameAndTheBoxStayOnTheTable() {
		assertEquals(2, table(LOW, 5, REVEAL).box().area().y());
		TableLayout after = table(new Room(12, 245, 60), 5, WON);
		assertEquals(2, after.result().top());
		assertEquals(61, after.box().area().y() + after.box().area().h());
	}

	@Test
	void aButtonOfTheRevealThatDoesNotFitGoesOnTheNextRow() {
		TableLayout.Box before = table(BY_THE_PANEL, 5, REVEAL).box();
		assertEquals(new Area(28, 67, 200, 82), before.area());
		assertEquals(List.of(new Area(33, 112, 76, 15), new Area(111, 112, 112, 15), new Area(105, 129, 46, 15)), before.buttons());
		assertEquals(new Area(28, 106, 200, 40), table(BY_THE_PANEL, 5, WON).box().area());
		// Two that just fit are side by side; in a room a pixel narrower they are not.
		Middle two = new Middle.Won(List.of("Game result", "Remaining players"));
		assertEquals(23, table(new Room(12, 220, 356), 5, two).box().area().h());
		assertEquals(40, table(new Room(12, 219, 356), 5, two).box().area().h());
	}

	@Test
	void theWinnersNameHasToFitWithTheRevealsBox() {
		for (int seats : new int[] {5, 15, 20}) {
			assertTrue(table(WIDE, seats, REVEAL).fits(), seats + " seats");
			assertTrue(table(WIDE, seats, WON).fits(), seats + " seats");
		}
		// With eight, the box alone lies clear of the tokens; pushed down by the name, its buttons reach the two at the bottom.
		assertTrue(table(WIDE, 8, REVEAL).fits());
		assertFalse(table(WIDE, 8, WON).fits());
		// With seven, it is the name that reaches the tokens over it, as wide as the box; over one button it is clear of them.
		assertFalse(table(WIDE, 7, WON).fits());
		assertTrue(table(WIDE, 7, new Middle.Won(List.of("Cancel"))).fits());
		// (A box of an odd width is measured from the middle, both sides alike: these tokens leave it just that.)
		TableLayout odd = new TableLayout(measure(5, 8), new Room(12, 415, 214), circle(20).state().seats(), Snapshot.Seat::character, false,
			reveal(true, List.of("Game result", "Remaining players", "Close")));
		assertEquals(209, odd.box().area().w());
		assertTrue(odd.fits());
		// With nine, the two tokens at the bottom reach up to the box.
		assertFalse(table(WIDE, 9, REVEAL).fits());
		// Where the box under it is narrower than the name, the name still has to fit.
		assertFalse(table(BY_THE_PANEL, 8, new Middle.Won(List.of("Cancel"))).fits());
		for (int seats = 5; seats <= 20; seats++) {
			assertFalse(table(SMALL, seats, REVEAL).fits(), seats + " seats");
		}
	}

	// ------------------------------------------------------------ the room left

	@Test
	void theFirstRemindersAreJustClearOfTheirSeatsToken() {
		for (Room room : List.of(WIDE, OVER_THE_BAR, SMALL, BY_THE_PANEL)) {
			for (int seats = 5; seats <= 15; seats++) {
				TableLayout table = table(room, seats, NOTHING);
				Ring ring = table.ring();
				List<SeatSpot> spots = spots(table);
				for (int i = 0; i < seats; i++) {
					double angle = spots.get(i).angle();
					int inset = ring.tokenInset(angle, 16);
					int apart = Math.max(Math.abs(ring.x(angle, inset) - spots.get(i).cx()), Math.abs(ring.y(angle, inset) - spots.get(i).cy()));
					double gap = apart - (ring.token() + 16) / 2.0;
					assertTrue(gap >= 2 && gap <= 6, "seat " + (i + 1) + " of " + seats + " in " + room + ": " + gap);
				}
			}
		}
		TableLayout twelve = table(WIDE, 12, NOTHING);
		Ring ring = twelve.ring();
		// (From a seat at a slant it is further to be clear of the token's corner.)
		assertEquals(35, ring.tokenInset(spots(twelve).get(0).angle(), 16));
		assertEquals(41, ring.tokenInset(spots(twelve).get(1).angle(), 16));
		assertEquals(ring.ry() - 40, ring.fromCentre(-Math.PI / 2, 40), 0.001);
		assertEquals(ring.rx() - 40, ring.fromCentre(0, 40), 0.001);
		assertEquals(0, ring.fromCentre(0, ring.radius()));
	}

	@Test
	void wordsKeepClearOfTheSeatsAndOfWhatElseIsInTheirRows() {
		TableLayout table = table(WIDE, 12, NOTHING);
		Ring ring = table.ring();
		// Beside the middle are the tokens at the two ends.
		assertEquals(ring.rx() - ring.token() / 2 - 2, table.clear(ring.cy() - 4, ring.cy() + 4, List.of()));
		int row = ring.cy() - TableLayout.PHASE_ABOVE;
		Area beside = new Area(ring.cx() + 20, row, 8, 8);
		assertEquals(18, table.clear(row, row + 8, List.of(beside)));
		assertEquals(18, table.clear(row, row + 8, List.of(new Area(ring.cx() - 28, row, 8, 8))));
		// The nearest of several counts.
		assertEquals(18, table.clear(row, row + 8, List.of(beside, new Area(ring.cx() + 40, row, 8, 8))));
		// A pixel over or under them is in their rows; further off is not.
		assertEquals(18, table.clear(row, row + 8, List.of(new Area(ring.cx() + 20, row + 8, 8, 8))));
		assertEquals(18, table.clear(row, row + 8, List.of(new Area(ring.cx() + 20, row - 8, 8, 8))));
		int free = table.clear(row, row + 8, List.of());
		assertEquals(free, table.clear(row, row + 8, List.of(new Area(ring.cx() + 20, row + 9, 8, 8))));
		assertEquals(free, table.clear(row, row + 8, List.of(new Area(ring.cx() + 20, row - 9, 8, 8))));
		// Something across the middle itself leaves nothing.
		assertTrue(table.clear(row, row + 8, List.of(new Area(ring.cx() - 4, row, 8, 8))) < 0);
	}

	@Test
	void aMenuOpensInTheMiddleOrWhereItHidesTheFewest() {
		assertEquals(new Area(265, 149, 110, 60), table(WIDE, 7, NOTHING).menuAt(110, 60));
		// Too tall for the middle: the first corner that hides nobody.
		assertEquals(new Area(14, 16, 110, 120), table(WIDE, 7, NOTHING).menuAt(110, 120));
		assertEquals(new Area(14, 246, 150, 110), table(WIDE, 5, NOTHING).menuAt(150, 110));
		// The corners at the right, where a long name's plate on the left is in the way: seat 10's, of 16 letters, and seat 5's, of 10.
		assertEquals(new Area(373, 16, 40, 120), table(SMALL, 12, NOTHING).menuAt(40, 120));
		assertEquals(new Area(436, 274, 190, 60), table(OVER_THE_BAR, 7, NOTHING).menuAt(190, 60));
		assertEquals(new Area(183, 127, 60, 60), table(SMALL, 5, NOTHING).menuAt(60, 60));
		// A little lower comes before a little higher, and the pictures and the name plates count as the tokens do.
		assertEquals(new Area(275, 187, 90, 150), table(WIDE, 8, NOTHING).menuAt(90, 150));
		assertEquals(new Area(14, 16, 110, 90), table(SMALL, 8, NOTHING).menuAt(110, 90));
		// Everywhere over somebody: where it is over the fewest.
		TableLayout small = table(SMALL, 5, NOTHING);
		Area menu = small.menuAt(110, 60);
		assertEquals(new Area(158, 51, 110, 60), menu);
		List<Integer> hidden = new ArrayList<>();
		small.spots().forEach((id, spot) -> {
			if (menu.over(spot.token())) {
				hidden.add(id);
			}
		});
		assertEquals(1, hidden.size());
	}
}
