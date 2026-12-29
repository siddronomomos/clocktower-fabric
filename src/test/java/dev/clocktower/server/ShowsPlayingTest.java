package dev.clocktower.server;

import static dev.clocktower.server.Commands.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.server.Stage.Died;
import dev.clocktower.server.Stage.Scene;
import dev.clocktower.server.Stage.SeatView;
import dev.clocktower.server.Stage.View;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The shows playing, as the stage keeps them: who watches each from its camera with a stand-in in their seat, whose
 * seat keeps its look until the show gets there, and who sits down again when it is over.
 */
class ShowsPlayingTest {
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0));
	/** What puts the words over the middle out of sight with the voting clock, and what brings them back. */
	private static final String CLOCK_HIDDEN = sight(CircleStage.CENTRE, false);
	private static final String CLOCK_BACK = sight(CircleStage.CENTRE, true);
	/** The bell in the middle of the circle, as an execution begins and as the end of the game does. */
	private static final String BELL = "playsound minecraft:block.bell.resonate";
	private final Commands commands = new Commands();
	private CircleStage circle;
	private Stage stage;
	/** The tick in which the scenes were last handed over: a show that begins at once plays from the next one. */
	private int handedOver;

	private static UUID player(int seatId) {
		return new UUID(0, seatId);
	}

	private static SeatView seat(int id, boolean alive) {
		return new SeatView(id, player(id), "Player" + id, alive, true, false, false, null);
	}

	/** Seven seats, Player1 to Player7, the ones named dead. */
	private static List<SeatView> seats(int... dead) {
		List<SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 7; id++) {
			boolean alive = true;
			for (int d : dead) {
				alive &= d != id;
			}
			seats.add(seat(id, alive));
		}
		return seats;
	}

	/** A circle with these settings, drawn for these seats. */
	private void place(Settings settings, List<SeatView> seats) {
		circle = new CircleStage(settings, commands);
		stage = new RecordingStage(circle, commands);
		stage.show(new View(seats, null, ""));
	}

	/** Scenes handed over as the controller hands them over: in one call, then the town's view. */
	private void handOver(List<SeatView> seats, Scene... scenes) {
		for (Scene scene : scenes) {
			stage.play(scene);
		}
		stage.show(new View(seats, null, ""));
		handedOver = commands.now();
	}

	private static Scene executed(int seatId, ExecutionStyle style) {
		return new Scene.Executed(seat(seatId, false), true, style);
	}

	/** Ticks until this tick has run. */
	private void tickUntil(int tick) {
		while (commands.now() < tick) {
			stage.tick();
		}
	}

	/** The seats whose players were sat on their cushions, in the order they were. */
	private List<Integer> seated() {
		List<Integer> seated = new ArrayList<>();
		for (String command : commands) {
			for (int id = 1; id <= 7; id++) {
				if (command.startsWith(sitsDown(player(id)))) {
					seated.add(id);
				}
			}
		}
		return seated;
	}

	private static String standInSummoned(int seatId) {
		return "\"" + CircleStage.standInTag(seatId) + "\"";
	}

	/** What makes a seat's player a spectator, as a show puts them where they watch it from. */
	private static String spectator(int seatId) {
		return "execute as " + player(seatId) + " unless entity @s[gamemode=spectator] run gamemode spectator @s";
	}

	/** How the commands begin that give a seat's player the game mode they had before a show. */
	private static String ownGameMode(int seatId) {
		return "execute as " + player(seatId) + " if entity @s[tag=ct_gm_";
	}

	/** What sets a seat's cushion: it shows whether its player is alive. */
	private static String cushion(int seatId) {
		return "data merge entity @e[tag=ct_cushion,tag=ct_s" + seatId + ",limit=1]";
	}

	/** Asserts that each of these first ran in this tick, one after the other. */
	private void assertInOrder(int tick, String... parts) {
		int before = -1;
		for (String part : parts) {
			assertEquals(tick, commands.firstTick(part), part);
			int index = 0;
			while (!commands.get(index).contains(part)) {
				index++;
			}
			assertTrue(index > before, "out of its turn: " + part);
			before = index;
		}
	}

	@Test
	void anExecutionHoldsItsSeatsLookUntilTheBlowAndItsAudienceUntilItsEnd() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		int from = handedOver + 1;
		int blow = handedOver + Execution.of(circle, ExecutionStyle.AXE).outcomeTicks();
		int end = handedOver + Execution.END;
		commands.clear();
		assertTrue(stage.audienceChanged(), "everyone is in it from the moment it is handed over");
		assertFalse(stage.audienceChanged(), "and is told so once");
		for (int id = 1; id <= 7; id++) {
			assertTrue(stage.inAShow(id), "seat " + id);
			assertEquals(id != 2, circle.watching(id), "a stand-in in every seat but the condemned's: seat " + id);
		}
		assertTrue(circle.keepsLook(2));

		tickUntil(from);
		assertEquals(from, commands.firstTick(spectator(2)), "the condemned watches it from its camera too");
		assertEquals(from, commands.firstTick(spectator(1)), "as everyone else does");
		assertEquals(from, commands.firstTick(CLOCK_HIDDEN), "the voting clock goes out of sight");
		tickUntil(blow - 1);
		assertEquals(List.of(), commands.matching(cushion(2)), "their seat looks as it did until the blow falls");
		assertTrue(circle.keepsLook(2));
		tickUntil(blow);
		assertEquals(blow, commands.firstTick(cushion(2)));
		assertTrue(commands.matching(cushion(2)).getFirst().contains("color:\"gray\""), commands.matching(cushion(2)).getFirst());
		assertFalse(circle.keepsLook(2));

		tickUntil(end - 1);
		assertFalse(stage.audienceChanged());
		for (int id = 1; id <= 7; id++) {
			assertTrue(stage.inAShow(id), "seat " + id);
		}
		tickUntil(end);
		for (int id = 1; id <= 7; id++) {
			assertFalse(stage.inAShow(id), "seat " + id);
			assertFalse(circle.watching(id), "seat " + id);
		}
		assertTrue(stage.audienceChanged(), "everyone is told it is over");
		assertEquals(end, commands.firstTick("kill @e[tag=" + Execution.EXEC + "]"), "its props go");
		assertEquals(end, commands.firstTick(nameOver(2, true)), "the name over the seat is back");
		assertEquals(end, commands.firstTick(CLOCK_BACK), "and so is the clock");
		assertEquals(List.of(), seated(), "nobody sits down while it is cleared away");
		tickUntil(end + 1);
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), seated().stream().sorted().toList(), "a tick later everyone sits down, each once");
		commands.clear();
		stage.seatEveryone(seats(2));
		for (int id = 1; id <= 7; id++) {
			assertFalse(commands.seating(player(id)).isEmpty(), "the show has let go of them: seat " + id);
		}
	}

	@Test
	void revivedThenSparedAtOnceTheSeatTakesItsLookOnceBothHaveBeenSeen() {
		place(PLACED, seats(2));
		tickUntil(3);
		handOver(seats(), new Scene.Revived(seat(2, true)), new Scene.Executed(seat(2, true), false, ExecutionStyle.AXE));
		int back = handedOver + Revival.REVIVE_BACK;
		int stroke = handedOver + Execution.AXE_CHOP;
		int end = handedOver + Execution.END;
		commands.clear();
		tickUntil(back);
		assertTrue(circle.keepsLook(2), "the revival has brought them back, but the axe hasn't fallen");
		tickUntil(stroke - 1);
		assertEquals(List.of(), commands.matching(cushion(2)), "the seat stays a dead player's until then");
		assertTrue(circle.keepsLook(2));
		tickUntil(stroke);
		assertFalse(circle.keepsLook(2));
		assertEquals(stroke, commands.firstTick(cushion(2)));
		assertTrue(commands.matching(cushion(2)).getFirst().contains("color:\"red\""), commands.matching(cushion(2)).getFirst());
		tickUntil(end);
		assertEquals(List.of(), commands.seating(player(2)));
		tickUntil(end + 1);
		assertEquals(1, commands.seating(player(2)).size(), "sat down once, when both are over");
	}

	@Test
	void theEndOfTheGameKeepsEveryoneInItAndARevealedSeatFreeOfStandInsUntilTheGameIsClosed() {
		place(PLACED, seats());
		tickUntil(3);
		stage.revealBegins(seats(), List.of());
		int from = commands.now() + 1;
		tickUntil(10);
		for (int id = 1; id <= 7; id++) {
			assertEquals(from, commands.firstTick(standInSummoned(id)), "everyone watches it from the next tick: seat " + id);
		}
		stage.reveal(List.of(new Stage.Reveal(seat(4, true), "empath", "Empath", "townsfolk", true)));
		// Its light lands once its token, the fourth out of the book, lies over the seat.
		int lands = from - 1 + Ending.tokensSettled(4) + Ending.REVEAL_LAND;
		tickUntil(lands);
		assertEquals(lands, commands.firstTick(whisked(CircleStage.standInTag(4))), "the revealed figure takes the seat from its stand-in");
		for (int id = 1; id <= 7; id++) {
			assertTrue(stage.inAShow(id), "seat " + id);
			assertTrue(circle.watching(id), "seat " + id);
		}

		commands.clear();
		stage.settingsChanged(PLACED.withCircle(PLACED.circle().at("minecraft:overworld", 10, 64, 10)));
		for (int id = 1; id <= 7; id++) {
			assertEquals(id == 4 ? 0 : 1, commands.summons(CircleStage.standInTag(id)).size(), "the circle laid again: seat " + id);
			assertTrue(stage.inAShow(id), "seat " + id);
		}
		stage.clear();
		for (int id = 1; id <= 7; id++) {
			assertFalse(stage.inAShow(id), "the game is closed: seat " + id);
			assertFalse(circle.watching(id), "the game is closed: seat " + id);
		}
	}

	@Test
	void aStandInGoesOnlyWhenItsPlayerWatchesNoShowAnyMore() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		int first = handedOver;
		tickUntil(first + 40);
		handOver(seats(2, 3), executed(3, ExecutionStyle.AXE));
		int second = handedOver;
		assertTrue(circle.watching(1) && circle.watching(2) && circle.watching(3), "Player3 still watches the first show");
		tickUntil(second + Execution.END - 1);
		assertTrue(circle.watching(1) && circle.watching(2));
		assertFalse(circle.watching(3), "the second show is about Player3: no stand-in in their seat");
		tickUntil(second + Execution.END);
		assertFalse(circle.watching(1) || circle.watching(2));
		assertEquals(second + 1, commands.firstTick(whisked(CircleStage.standInTag(3))), "the second show's figure takes seat 3");
		assertEquals(first + Execution.END, commands.firstTick(standInSummoned(2)), "Player2 watches the second show once theirs is over");
		assertEquals(second + Execution.END, commands.firstTick(whisked(CircleStage.standInTag(1))), "Player1 watched both");
	}

	@Test
	void aSeatWithNoPlayerHasAStandInAndNobodyToSeatAfterwards() {
		List<SeatView> offline = new ArrayList<>(seats());
		offline.set(5, new SeatView(6, null, "Player6", true, true, false, false, null));
		place(PLACED, offline);
		tickUntil(3);
		List<SeatView> condemned = new ArrayList<>(offline);
		condemned.set(1, seat(2, false));
		handOver(condemned, executed(2, ExecutionStyle.AXE));
		int from = handedOver + 1;
		int end = handedOver + Execution.END;
		assertTrue(stage.inAShow(6));
		assertTrue(circle.watching(6), "nobody to fetch, but a stand-in in the seat");
		tickUntil(from);
		assertEquals(from, commands.firstTick(standInSummoned(6)));
		tickUntil(end);
		assertEquals(end, commands.firstTick(whisked(CircleStage.standInTag(6))));
		tickUntil(end + 1);
		assertEquals(List.of(1, 2, 3, 4, 5, 7), seated().stream().sorted().toList(), "everyone who is there sits down, each once");
		assertEquals(List.of(), commands.stream().filter(command -> command.contains("null")).toList());
	}

	@Test
	void twoExecutionsHandedOverTogetherSeatEveryoneOnceWhenBothAreOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2, 3), executed(2, ExecutionStyle.AXE), executed(3, ExecutionStyle.GUILLOTINE));
		int end = handedOver + Execution.END;
		tickUntil(end);
		assertEquals(List.of(), seated(), "nobody before both are over");
		tickUntil(end + 1);
		assertEquals(List.of(1, 2, 4, 5, 6, 7, 3), seated(),
			"each once, by the show handed over last: those who watched it, round the circle, then the player it was about");
	}

	@Test
	void aShowWhileEveryoneIsAtHomeHasNobodyFromTheCircle() {
		Settings.Circle homes = PLACED.circle();
		for (int i = 0; i < 7; i++) {
			homes = homes.withHome(i, new Settings.Pos(40 + i * 3, 70, 12, 180f));
		}
		place(PLACED.withCircle(homes), seats());
		stage.sendHome(seats());
		tickUntil(3);
		handOver(seats(4), executed(4, ExecutionStyle.AXE));
		int from = handedOver + 1;
		int end = handedOver + Execution.END;
		commands.clear();
		assertTrue(stage.audienceChanged(), "the condemned is in it");
		for (int id = 1; id <= 7; id++) {
			assertFalse(circle.watching(id), "seat " + id);
			assertEquals(id == 4, stage.inAShow(id), "nobody but the condemned, who is fetched: seat " + id);
		}
		assertTrue(circle.keepsLook(4), "their seat keeps its look until the blow all the same");
		tickUntil(from);
		assertEquals(from, commands.firstTick(spectator(4)), "the condemned is fetched to watch it");
		tickUntil(end + 1);
		assertTrue(stage.audienceChanged(), "and is told it is over");
		assertEquals(List.of(), commands.matching("\"" + Show.STAND_IN + "\""), "no stand-in sits in for anyone");
		assertEquals(List.of(), seated(), "nobody is sat down in the circle");
		assertEquals(end + 1, commands.firstTick("run tp " + player(4) + " "), "the condemned goes home after everyone");
		assertEquals(end + 1, commands.firstTick(ownGameMode(4)), "in their own game mode");
	}

	@Test
	void aPlayerWhoseSeatIsGoneWhenTheShowEndsGetsTheirGameModeBackWhereTheyAre() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		int end = handedOver + Execution.END;
		tickUntil(handedOver + 20);
		// Player5 leaves the game: the circle is laid again without their seat.
		List<SeatView> left = new ArrayList<>(seats(2));
		left.remove(4);
		stage.show(new View(left, null, ""));
		commands.clear();
		tickUntil(end + 1);
		assertEquals(List.of(1, 2, 3, 4, 6, 7), seated().stream().sorted().toList(), "everyone who still has a seat sits down, each once");
		assertEquals(end + 1, commands.firstTick(ownGameMode(5)), "no seat, but their own game mode");
	}

	@Test
	void eachOfLastNightsDeathsHidesTheClockFromWhenItBeginsUntilItIsOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3, 5), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER),
			new Stage.Died(seat(5, false), NightDeathStyle.REAPER)), List.of(), false));
		int second = handedOver + NightDeath.EVERY;
		commands.clear();
		tickUntil(handedOver + NightDeath.NIGHT_END);
		assertEquals(handedOver + 1, commands.firstTick(CLOCK_HIDDEN), "the first death begins");
		assertEquals(handedOver + NightDeath.NIGHT_END, commands.firstTick(CLOCK_BACK), "and is over");
		commands.clear();
		tickUntil(second + NightDeath.NIGHT_END);
		assertEquals(second, commands.firstTick(CLOCK_HIDDEN), "the second begins");
		assertEquals(second + NightDeath.NIGHT_END, commands.firstTick(CLOCK_BACK), "and is over");
	}

	@Test
	void eachOfLastNightsDeathsHidesTheNameOverItsOwnSeatFromWhenItBeginsUntilItIsOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3, 5), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER),
			new Stage.Died(seat(5, false), NightDeathStyle.REAPER)), List.of(), false));
		int second = handedOver + NightDeath.EVERY;
		tickUntil(second + NightDeath.NIGHT_END);
		assertEquals(handedOver + 1, commands.firstTick(nameOver(3, false)), "the first death begins");
		assertEquals(handedOver + NightDeath.NIGHT_END, commands.firstTick(nameOver(3, true)),
			"and is over: the one still to come is about another player");
		assertEquals(second, commands.firstTick(nameOver(5, false)), "the second begins");
		assertEquals(second + NightDeath.NIGHT_END, commands.firstTick(nameOver(5, true)), "and is over");
	}

	@Test
	void atDawnEachDeathTakesItsAudienceWhenItBeginsAndItsSeatKeepsItsLookUntilItsOwnBlow() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3, 5), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER),
			new Stage.Died(seat(5, false), NightDeathStyle.REAPER)), List.of(), true));
		int first = handedOver + NightDeath.DAWN_PAUSE;
		int second = first + NightDeath.EVERY;
		commands.clear();
		assertTrue(stage.inAShow(1) && circle.watching(1), "in both from the moment they are handed over");
		tickUntil(first - 1);
		assertFalse(stage.takenByAShow(1), "but where they were until the first begins");
		tickUntil(first);
		assertTrue(stage.takenByAShow(1));
		tickUntil(first + NightDeath.NIGHT_END);
		assertFalse(stage.takenByAShow(1), "nor has the second taken them yet");
		assertEquals(first, commands.firstTick(spectator(1)), "the first death takes its audience when it begins, after the pause");
		assertEquals(first, commands.firstTick(standInSummoned(5)), "Player5 among them, a stand-in in their seat");
		assertEquals(first + ReaperDeath.REAPER_KILL, commands.firstTick(cushion(3)), "its seat looks as it did until the reaper strikes");
		assertEquals(first + NightDeath.NIGHT_END, commands.firstTick(whisked(CircleStage.standInTag(5))),
			"Player5's stand-in sits there until it is over: the next death is their own");
		commands.clear();
		tickUntil(second + ReaperDeath.REAPER_KILL - 1);
		assertEquals(second, commands.firstTick(spectator(1)), "the second takes its audience when it begins");
		assertEquals(List.of(), commands.matching(cushion(5)), "Player5's seat looks as it did until the reaper strikes them");
		assertTrue(circle.keepsLook(5));
		tickUntil(second + ReaperDeath.REAPER_KILL);
		assertEquals(second + ReaperDeath.REAPER_KILL, commands.firstTick(cushion(5)));
		assertTrue(commands.matching(cushion(5)).getFirst().contains("color:\"gray\""), commands.matching(cushion(5)).getFirst());
		assertFalse(circle.keepsLook(5));
	}

	@Test
	void aCircleLaidAgainDuringADeathKeepsTheSeatAsItWasUntilTheBlow() {
		aDeathInTheNightIsShownAtSeat3();
		List<SeatView> withATraveller = new ArrayList<>(seats(3));
		withATraveller.add(seat(8, true));
		stage.show(new View(withATraveller, null, ""));
		assertTrue(cushionLaid(3).contains("color:\"red\""), cushionLaid(3));
		assertTrue(commands.contains(nameOver(3, false)), "nor does the name over it come back before the show is over");
		tickUntil(handedOver + ReaperDeath.REAPER_KILL);
		assertEquals(handedOver + ReaperDeath.REAPER_KILL, commands.firstTick(cushion(3)));
		assertTrue(commands.matching(cushion(3)).getFirst().contains("color:\"gray\""), commands.matching(cushion(3)).getFirst());
	}

	@Test
	void aCircleLaidAfterItsShowsWereCutIsLaidAsItIs() {
		aDeathInTheNightIsShownAtSeat3();
		stage.clear();
		stage.show(new View(seats(3), null, ""));
		assertTrue(cushionLaid(3).contains("color:\"gray\""), cushionLaid(3));
	}

	private void aDeathInTheNightIsShownAtSeat3() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER)), List.of(), false));
		tickUntil(handedOver + 10);
		commands.clear();
	}

	/** What summoned a seat's cushion. */
	private String cushionLaid(int seatId) {
		return commands.matching("summon minecraft:cushion").stream().filter(c -> c.contains("\"ct_s" + seatId + "\"")).findFirst().orElseThrow();
	}

	@Test
	void anExecutionThatEndsDuringTheEndOfTheGameSeatsNobody() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(4), executed(4, ExecutionStyle.AXE));
		stage.revealBegins(seats(4), List.of());
		int end = handedOver + Execution.END;
		commands.clear();
		tickUntil(end + 1);
		assertEquals(end, commands.firstTick(standInSummoned(4)), "the condemned watches the end of the game once their own show is over");
		assertEquals(List.of(), seated(), "nobody sits down: the end of the game has them all");
		for (int id = 1; id <= 7; id++) {
			assertTrue(stage.inAShow(id), "seat " + id);
			assertTrue(circle.watching(id), "seat " + id);
		}
		commands.clear();
		stage.clear();
		for (int id = 1; id <= 7; id++) {
			assertFalse(commands.matching(ownGameMode(id)).isEmpty(), "the game is closed: their own game mode, seat " + id);
		}
	}

	@Test
	void aSeatThatChangesHandsBetweenTwoShowsSeatsThePlayerTheLastOneTook() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 40);
		// A substitute takes seat 5 while the first execution plays; then the second is handed over.
		UUID substitute = new UUID(0, 50);
		List<SeatView> substituted = new ArrayList<>(seats(2, 3));
		substituted.set(4, new SeatView(5, substitute, "Substitute", true, true, false, false, null));
		handOver(substituted, executed(3, ExecutionStyle.AXE));
		commands.clear();
		tickUntil(handedOver + Execution.END + 1);
		assertEquals(1, commands.seating(substitute).size(), "whoever the second show found in the seat sits down in it");
		assertEquals(List.of(), commands.seating(player(5)), "not whoever the first show found there");
	}

	/** Whoever leaves the server gets up first: Minecraft would take along what they sit on. Whatever a show is still to tell of them makes no difference. */
	@Test
	void whoeverLeavesTheServerGetsUpThoughTheirDeathIsStillToBeShown() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3), new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.REAPER)), List.of(), true));
		commands.clear();
		changed(with(seats(3), empty(3)));
		assertEquals(List.of("execute as " + player(3) + " on vehicle if entity @s[tag=ct_seat,tag=ct_s3] run ride " + player(3) + " dismount"), commands.matching("dismount"));
		assertEquals(List.of(), commands.matching("ct_cushion"), "their cushion stays as it is");
	}

	/** A wider circle, say: whoever sat in it sits in the new one, unless everyone is at home. */
	@Test
	void aCircleLaidAgainByTheSettingsHasWhoeverSatInItSitDownAgain() {
		for (boolean atHome : new boolean[] {false, true}) {
			Settings.Circle homes = PLACED.circle();
			for (int i = 0; i < 6; i++) {
				homes = homes.withHome(i, new Settings.Pos(40 + i * 3, 70, 12, 180f));
			}
			place(PLACED.withCircle(homes), seats());
			stage.seatEveryone(seats());
			if (atHome) {
				stage.sendHome(seats());
			}
			commands.clear();
			stage.settingsChanged(PLACED.withCircle(homes.at("minecraft:overworld", 1, 64, 1)));
			for (int id = 1; id <= 7; id++) {
				assertEquals(atHome ? 0 : 1, commands.stream().filter(("execute as " + player(id) + " if entity @s[tag=ct_reseat] run ride @s mount "
					+ "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + id + ",limit=1]")::equals).count(), "seat " + id);
			}
		}
	}

	/** These seats, but this one as it is here. */
	private static List<SeatView> with(List<SeatView> seats, SeatView other) {
		return seats.stream().map(seat -> seat.seatId() == other.seatId() ? other : seat).toList();
	}

	private static SeatView empty(int id) {
		return new SeatView(id, null, "Seat " + id, true, true, false, false, null);
	}

	private List<SeatView> changed(List<SeatView> seats) {
		stage.show(new View(seats, null, ""));
		return seats;
	}

	// What runs in one tick runs in an order, and each kind of show has its own.

	@Test
	void anExecutionPutsEveryoneAtItsCameraBeforeItsBellTollsAndBringsTheClockBackBeforeTheName() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		commands.clear();
		tickUntil(handedOver + Execution.END);
		// Its audience, then the condemned; the name over their seat goes and the bell tolls, then the clock goes.
		assertInOrder(handedOver + 1, spectator(7), spectator(2), nameOver(2, false), BELL, CLOCK_HIDDEN);
		// Its props go, then the clock is back, then the name.
		assertInOrder(handedOver + Execution.END, "kill @e[tag=" + Execution.EXEC + "]", CLOCK_BACK, nameOver(2, true));
	}

	@Test
	void aDeathInTheNightAndARevivalPutEveryoneAtTheirCameraBeforeTheClockGoesThenTheName() {
		place(PLACED, seats(5));
		tickUntil(3);
		handOver(seats(3), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER)), List.of(seat(5, true)), false));
		int revival = handedOver + NightDeath.EVERY;
		commands.clear();
		tickUntil(handedOver + 1);
		assertInOrder(handedOver + 1, spectator(7), spectator(3), CLOCK_HIDDEN, nameOver(3, false));
		commands.clear();
		tickUntil(revival);
		assertInOrder(revival, spectator(7), spectator(5), CLOCK_HIDDEN, nameOver(5, false));
	}

	@Test
	void theEndOfTheGamePutsEveryoneInPlaceBeforeTheClockGoesAndItsBellTolls() {
		place(PLACED, seats());
		tickUntil(3);
		stage.revealBegins(seats(), List.of());
		commands.clear();
		tickUntil(4);
		assertInOrder(4, spectator(7), CLOCK_HIDDEN, BELL);
	}

	@Test
	void theStandInsOfACircleLaidAgainDuringAShowSitDownInTheOrderOfTheirSeatNumbers() {
		place(PLACED, List.of(seat(5, true), seat(17, true), seat(2, true), seat(9, true)));
		tickUntil(3);
		handOver(List.of(seat(5, true), seat(17, true), seat(2, false), seat(9, true)), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		commands.clear();
		stage.settingsChanged(PLACED.withCircle(PLACED.circle().at("minecraft:overworld", 10, 64, 10)));
		assertInOrder(commands.now(), standInSummoned(5), standInSummoned(9), standInSummoned(17));
	}
}
