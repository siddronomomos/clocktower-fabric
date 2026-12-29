package dev.clocktower.server;

import static dev.clocktower.server.Commands.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.SettingsChange;
import dev.clocktower.server.Stage.Died;
import dev.clocktower.server.Stage.Scene;
import dev.clocktower.server.Stage.SeatView;
import dev.clocktower.server.Stage.Struck;
import dev.clocktower.server.Stage.View;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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
	private RecordingStage stage;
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
		}
		assertTrue(circle.keepsLook(2));

		tickUntil(from);
		for (int id = 1; id <= 7; id++) {
			assertEquals(id == 2 ? 0 : 1, commands.summons(CircleStage.standInTag(id)).size(), "a stand-in in every seat but the condemned's: seat " + id);
		}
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
		assertEquals(List.of(), seated(), "nobody sits down while it plays");
		tickUntil(end);
		for (int id = 1; id <= 7; id++) {
			assertFalse(stage.inAShow(id), "seat " + id);
		}
		assertTrue(stage.audienceChanged(), "everyone is told it is over");
		assertEquals(end, commands.firstTick("kill @e[tag=" + Execution.EXEC + "]"), "its props go");
		assertEquals(end, commands.firstTick(nameOver(2, true)), "the name over the seat is back");
		assertEquals(end, commands.firstTick(CLOCK_BACK), "and so is the clock");
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), seated().stream().sorted().toList(), "and everyone sits down, each once");
		assertEquals(end, commands.firstTick(standInSummoned(2)), "a stand-in in the condemned's seat now too");
		tickUntil(end + CircleStage.UNSEEN - 1);
		for (int id = 1; id <= 7; id++) {
			assertEquals(List.of(), commands.matching(ownGameMode(id)), "still unseen there: seat " + id);
			assertEquals(List.of(), commands.matching(whisked(CircleStage.standInTag(id))), "their stand-in still in their place: seat " + id);
		}
		tickUntil(end + CircleStage.UNSEEN);
		for (int id = 1; id <= 7; id++) {
			assertEquals(end + CircleStage.UNSEEN, commands.firstTick(ownGameMode(id)), "seen again: seat " + id);
			assertEquals(end + CircleStage.UNSEEN, commands.firstTick(whisked(CircleStage.standInTag(id))), "and their stand-in makes room: seat " + id);
		}
	}

	@Test
	void closedAMomentAfterAShowNobodyIsLeftASpectator() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + Execution.END + 1);
		commands.clear();
		stage.clear();
		for (int id = 1; id <= 7; id++) {
			assertFalse(commands.matching(ownGameMode(id)).isEmpty(), "seat " + id);
		}
	}

	@Test
	void closedDuringAShowEveryoneStandsWhereTheirChairWas() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 40);
		assertTheClosedGameLeavesEveryoneInTheirOwnPlace();
	}

	@Test
	void closedAfterTheEndHasBeenShownEveryoneStandsWhereTheirChairWas() {
		place(PLACED, seats());
		tickUntil(3);
		stage.revealBegins(seats(), List.of());
		tickUntil(200);
		assertTheClosedGameLeavesEveryoneInTheirOwnPlace();
	}

	private void assertTheClosedGameLeavesEveryoneInTheirOwnPlace() {
		commands.clear();
		stage.clear();
		Set<String> places = new HashSet<>();
		for (int id = 1; id <= 7; id++) {
			List<String> put = commands.matching("tp " + player(id) + " ");
			assertEquals(1, put.size(), "seat " + id);
			places.add(put.getFirst().substring(put.getFirst().indexOf("tp ") + 40));
			assertEquals(List.of(), commands.seating(player(id)), "there is no chair to sit in any more: seat " + id);
			assertFalse(commands.matching(ownGameMode(id)).isEmpty(), "seat " + id);
		}
		assertEquals(7, places.size(), "each in a place of their own: " + places);
	}

	@Test
	void takenByANewShowAMomentAfterTheLastTheyStaySpectators() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2), executed(2, ExecutionStyle.AXE));
		int end = handedOver + Execution.END;
		tickUntil(end + 1);
		commands.clear();
		handOver(seats(2, 3), executed(3, ExecutionStyle.AXE));
		int over = handedOver + Execution.END;
		tickUntil(over - 1);
		for (int id = 1; id <= 7; id++) {
			assertEquals(List.of(), commands.matching(ownGameMode(id)), "nobody gets up in the middle of it: seat " + id);
			assertEquals(id == 3 ? 1 : 0, commands.matching(whisked(CircleStage.standInTag(id))).size(), "nor does any stand-in but the condemned's: seat " + id);
		}
		tickUntil(over + CircleStage.UNSEEN);
		for (int id = 1; id <= 7; id++) {
			assertEquals(over + CircleStage.UNSEEN, commands.firstTick(ownGameMode(id)), "seat " + id);
		}
	}

	@Test
	void revivedThenSparedAtOnceTheSeatIsALivingPlayersFromTheMomentTheyAreBack() {
		place(PLACED, seats(2));
		tickUntil(3);
		handOver(seats(), new Scene.Revived(seat(2, true)));
		handOver(seats(), new Scene.Executed(seat(2, true), false, ExecutionStyle.AXE));
		int back = handedOver + Revival.REVIVE_BACK;
		int second = handedOver + Revival.REVIVE_END + CircleStage.BETWEEN_SHOWS;
		int end = second + Execution.END;
		commands.clear();
		tickUntil(back - 1);
		assertEquals(List.of(), commands.matching(cushion(2)), "the seat stays a dead player's until then");
		tickUntil(end - 1);
		assertEquals(back, commands.firstTick(cushion(2)));
		assertEquals(1, commands.matching(cushion(2)).size(), "and nothing changes as they are spared");
		assertTrue(commands.matching(cushion(2)).getFirst().contains("color:\"red\""), commands.matching(cushion(2)).getFirst());
		assertEquals(List.of(), commands.seating(player(2)));
		tickUntil(end + CircleStage.UNSEEN);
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
		int second = first + Execution.END + CircleStage.BETWEEN_SHOWS;
		tickUntil(second - 1);
		assertEquals(List.of(), commands.matching(whisked(CircleStage.standInTag(3))), "Player3 watches the first show, and waits for theirs");
		tickUntil(second + Execution.END + CircleStage.UNSEEN);
		assertEquals(second, commands.firstTick(whisked(CircleStage.standInTag(3))), "the second show's figure takes seat 3");
		assertEquals(first + Execution.END, commands.firstTick(standInSummoned(2)), "Player2 watches the second show once theirs is over");
		assertEquals(second + Execution.END + CircleStage.UNSEEN, commands.firstTick(whisked(CircleStage.standInTag(1))), "Player1 watched both");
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
		tickUntil(from);
		assertEquals(from, commands.firstTick(standInSummoned(6)), "nobody to fetch, but a stand-in in the seat");
		tickUntil(end);
		assertEquals(end, commands.firstTick(whisked(CircleStage.standInTag(6))));
		assertEquals(List.of(1, 2, 3, 4, 5, 7), seated().stream().sorted().toList(), "everyone who is there sits down, each once");
		assertEquals(List.of(), commands.stream().filter(command -> command.contains("null")).toList());
	}

	@Test
	void twoExecutionsAtOnceSeatEveryoneOnceWhenBothAreOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(2, 3), executed(2, ExecutionStyle.AXE));
		handOver(seats(2, 3), executed(3, ExecutionStyle.GUILLOTINE));
		int end = handedOver + Execution.END + CircleStage.BETWEEN_SHOWS + Execution.END;
		tickUntil(end - 1);
		assertEquals(List.of(), seated(), "nobody before both are over");
		tickUntil(end + CircleStage.UNSEEN);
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
			assertEquals(id == 4, stage.inAShow(id), "nobody but the condemned, who is fetched: seat " + id);
		}
		assertTrue(circle.keepsLook(4), "their seat keeps its look until the blow all the same");
		tickUntil(from);
		assertEquals(from, commands.firstTick(spectator(4)), "the condemned is fetched to watch it");
		tickUntil(end + CircleStage.UNSEEN);
		assertTrue(stage.audienceChanged(), "and is told it is over");
		assertEquals(List.of(), commands.matching("\"" + Show.STAND_IN + "\""), "no stand-in sits in for anyone");
		assertEquals(List.of(), seated(), "nobody is sat down in the circle");
		assertEquals(end, commands.firstTick("run tp " + player(4) + " "), "the condemned goes home after everyone");
		assertEquals(end + CircleStage.UNSEEN, commands.firstTick(ownGameMode(4)), "and is seen there, in their own game mode");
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
		tickUntil(end + CircleStage.UNSEEN);
		assertEquals(List.of(1, 2, 3, 4, 6, 7), seated().stream().sorted().toList(), "everyone who still has a seat sits down, each once");
		assertEquals(end + CircleStage.UNSEEN, commands.firstTick(ownGameMode(5)), "no seat, but their own game mode");
	}

	@Test
	void lastNightsDeathsHideTheClockFromWhenTheFirstBeginsUntilTheLastIsOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3, 5), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER),
			new Stage.Died(seat(5, false), NightDeathStyle.REAPER)), List.of(), false));
		int second = handedOver + Commands.NEXT_DEATH;
		commands.clear();
		tickUntil(second);
		assertEquals(handedOver + 1, commands.firstTick(CLOCK_HIDDEN), "the first death begins");
		assertEquals(List.of(), commands.matching(CLOCK_BACK), "nor does it come back for the moment between the two");
		tickUntil(second + NightDeath.NIGHT_END + 20);
		assertEquals(second + NightDeath.NIGHT_END, commands.firstTick(CLOCK_BACK), "both are over");
		assertEquals(1, commands.matching(CLOCK_BACK).size());
	}

	@Test
	void eachOfLastNightsDeathsHidesTheNameOverItsOwnSeatFromWhenItBeginsUntilItIsOver() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(3, 5), new Scene.LastNight(List.of(new Stage.Died(seat(3, false), NightDeathStyle.REAPER),
			new Stage.Died(seat(5, false), NightDeathStyle.REAPER)), List.of(), false));
		int second = handedOver + Commands.NEXT_DEATH;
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
		int second = first + Commands.NEXT_DEATH;
		commands.clear();
		assertTrue(stage.inAShow(1), "in both from the moment they are handed over");
		tickUntil(first - 1);
		assertFalse(stage.takenByAShow(1), "but where they were until the first begins");
		tickUntil(first);
		assertTrue(stage.takenByAShow(1));
		tickUntil(first + NightDeath.NIGHT_END);
		assertFalse(stage.takenByAShow(1), "nor has the second taken them yet");
		assertEquals(first, commands.firstTick(spectator(1)), "the first death takes its audience when it begins, after the pause");
		assertEquals(first, commands.firstTick(standInSummoned(5)), "Player5 among them, a stand-in in their seat");
		assertEquals(first + ReaperDeath.REAPER_KILL, commands.firstTick(cushion(3)), "its seat looks as it did until the reaper strikes");
		assertEquals(List.of(), commands.matching(whisked(CircleStage.standInTag(5))));
		commands.clear();
		tickUntil(second + ReaperDeath.REAPER_KILL - 1);
		assertEquals(second, commands.firstTick(spectator(1)), "the second takes its audience when it begins");
		assertEquals(second, commands.firstTick(whisked(CircleStage.standInTag(5))), "Player5's stand-in sits there until then: this death is their own");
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
			assertEquals(List.of(), commands.matching(whisked(CircleStage.standInTag(id))), "their stand-in stays too: seat " + id);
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
		int first = handedOver;
		tickUntil(first + 40);
		// A substitute takes seat 5 while the first execution plays; then the second is handed over.
		UUID substitute = new UUID(0, 50);
		List<SeatView> substituted = new ArrayList<>(seats(2, 3));
		substituted.set(4, new SeatView(5, substitute, "Substitute", true, true, false, false, null));
		handOver(substituted, executed(3, ExecutionStyle.AXE));
		commands.clear();
		tickUntil(first + Execution.END + CircleStage.BETWEEN_SHOWS + Execution.END + 1);
		assertEquals(1, commands.seating(substitute).size(), "whoever the second show found in the seat sits down in it");
		assertEquals(List.of(), commands.seating(player(5)), "not whoever the first show found there");
	}

	// ------------------------------------------------------------ how every show ends

	/** A kind of show: the seats as the town knows them when it is handed over, and the tag of the things that go as it ends. */
	private record Kind(String name, List<SeatView> seats, Scene scene, String things) {
	}

	private static List<Kind> kinds() {
		Scene lastNight = new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.CROWS), new Died(seat(5, false), NightDeathStyle.GHOST)),
			List.of(seat(2, true)), false);
		Scene explosion = new Scene.ClockStrikes(seat(2, false), List.of(new Struck(seat(1, true), false), new Struck(seat(3, false), true),
			new Struck(seat(4, true), false), new Struck(seat(7, false), true)));
		return List.of(new Kind("an execution", seats(), executed(2, ExecutionStyle.AXE), Execution.EXEC),
			new Kind("a revival", seats(), new Scene.Revived(seat(2, true)), "ct_revive_2"),
			new Kind("two deaths in the night and a revival", seats(3, 5), lastNight, "ct_revive_2"),
			new Kind("an explosion", seats(2, 5), explosion, ClockStrikes.STRIKES),
			new Kind("the clock coming for Player4", seats(), new Scene.ClockStrikes(null, List.of(new Struck(seat(4, false), true))), ClockStrikes.STRIKES));
	}

	/** Hands a scene over in a circle of its own, with these seats. */
	private void play(Settings settings, List<SeatView> seats, Scene scene) {
		commands.clear();
		place(settings, seats);
		handOver(seats, scene);
	}

	/** Ticks until nobody is in a show any more: the tick in which the last one ended. */
	private int tickUntilItIsOver() {
		while (IntStream.rangeClosed(1, 8).anyMatch(stage::inAShow)) {
			stage.tick();
		}
		return commands.now();
	}

	/** The square with whoever has one of these seats sitting in it, in their own game mode: no spectator and no stand-in is left. */
	private static RecordingStage.Square justThem(List<SeatView> seats) {
		return new RecordingStage.Square(Set.of(), sitting(seats), Set.of());
	}

	private static Map<UUID, Integer> sitting(List<SeatView> seats) {
		return seats.stream().filter(seat -> seat.player() != null).collect(Collectors.toMap(SeatView::player, SeatView::seatId));
	}

	@Test
	void asAnyShowEndsEveryoneIsBackInTheirSeatAndAMomentLaterTheyAreSeenThere() {
		for (Kind kind : kinds()) {
			play(PLACED, kind.seats(), kind.scene());
			int over = tickUntilItIsOver();
			assertEquals(over, commands.firstTick("kill @e[tag=" + kind.things() + "]"), kind.name() + ": its things go in that same tick");
			for (int id = 1; id <= 7; id++) {
				assertEquals(over, commands.firstTick(sitsDown(player(id))), kind.name() + ": nobody sits down before it, Player" + id);
			}
			RecordingStage.Square asItEnds = stage.square();
			assertEquals(sitting(seats()), asItEnds.sitting(), kind.name());
			assertEquals(sitting(seats()).keySet(), asItEnds.spectators(), kind.name() + ": nobody is seen there yet...");
			assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7), asItEnds.standIns(), kind.name() + ": ...but a stand-in in each seat");
			tickUntil(over + CircleStage.UNSEEN - 1);
			assertEquals(asItEnds, stage.square(), kind.name());
			tickUntil(over + CircleStage.UNSEEN);
			assertEquals(justThem(seats()), stage.square(), kind.name());
		}
	}

	/** What is still there at the end of a show, by its tag, and the tag of all that goes then: taken away any earlier, it would be missing from the picture. */
	private record ToTheEnd(Scene scene, String things, String... stay) {
	}

	@Test
	void whatIsThereAtTheEndOfAShowIsThereToItsLastTick() {
		List<ToTheEnd> shows = new ArrayList<>();
		for (ExecutionStyle style : ExecutionStyle.values()) {
			shows.add(new ToTheEnd(new Scene.Executed(seat(2, true), false, style), Execution.EXEC, Execution.CONDEMNED));
			// (Nobody's body is left on the pyre, under the anvil or where the light has struck.)
			if (!Set.of(ExecutionStyle.PYRE, ExecutionStyle.ANVIL, ExecutionStyle.JUDGEMENT).contains(style)) {
				shows.add(new ToTheEnd(executed(2, style), Execution.EXEC, Execution.CONDEMNED));
			}
		}
		for (NightDeathStyle style : NightDeathStyle.values()) {
			shows.add(new ToTheEnd(new Scene.LastNight(List.of(new Died(seat(2, false), style)), List.of(), false), "ct_night_2", "ct_night_2_body"));
		}
		shows.add(new ToTheEnd(new Scene.Revived(seat(2, true)), "ct_revive_2", "ct_revive_2_body"));
		// (Whoever sat on the chair that blew up may live through it too, on the floor.)
		shows.add(new ToTheEnd(new Scene.ClockStrikes(seat(2, true), List.of(new Struck(seat(2, true), false), new Struck(seat(4, true), false),
			new Struck(seat(6, false), true))), ClockStrikes.STRIKES, "ct_strikes_fuse", "ct_strikes_4", ClockStrikes.HAND));
		shows.add(new ToTheEnd(new Scene.ClockStrikes(null, List.of(new Struck(seat(4, false), true))), ClockStrikes.STRIKES, ClockStrikes.HAND));
		for (ToTheEnd show : shows) {
			play(PLACED, seats(), show.scene());
			int over = tickUntilItIsOver();
			for (String tag : show.stay()) {
				assertEquals(1, commands.summons(tag).size(), show.scene() + ": " + tag);
				assertEquals(List.of(), commands.stream().filter(command -> command.equals(whisked(tag)) || command.equals("kill @e[tag=" + tag + "]")).toList(),
					show.scene().toString());
			}
			assertEquals(over, commands.firstTick("kill @e[tag=" + show.things() + "]"), show.scene().toString());
		}
	}

	/** One show at a time: whatever is asked for while one plays begins a moment after it is over, and everyone stays for it. */
	@Test
	void aShowAskedForDuringAnotherBeginsOnceThatIsOver() {
		for (Kind first : kinds()) {
			play(PLACED, first.seats(), first.scene());
			int lasts = tickUntilItIsOver() - handedOver;
			for (Kind second : kinds()) {
				for (int moment : new int[] {0, 1, lasts / 2, lasts - 1}) {
					String when = second.name() + ", asked for " + moment + " ticks into " + first.name();
					play(PLACED, first.seats(), first.scene());
					int over = handedOver + lasts;
					tickUntil(handedOver + moment);
					handOver(second.seats(), second.scene());
					commands.clear();
					tickUntil(over);
					assertEquals(over, commands.firstTick("kill @e[tag=" + first.things() + "]"), when);
					assertEquals(List.of(), seated(), when + ": nobody gets up in between");
					commands.clear();
					tickUntil(over + CircleStage.BETWEEN_SHOWS - 1);
					assertEquals(List.of(), commands.stream().filter(command -> command.contains("summon") && !command.contains("\"" + Show.STAND_IN + "\"")).toList(), when);
					tickUntil(over + CircleStage.BETWEEN_SHOWS);
					assertEquals(7, IntStream.rangeClosed(1, 7).filter(id -> commands.matching("execute as " + player(id) + " run tp").size()
						+ commands.matching("run tp " + player(id) + " ").size() + commands.matching(spectator(id)).size() > 0).count(), when + ": everyone is put where it is seen from");
					int end = tickUntilItIsOver();
					assertEquals(end, commands.firstTick("kill @e[tag=" + second.things() + "]"), when);
					assertEquals(sitting(seats()), stage.square().sitting(), when);
					tickUntil(end + CircleStage.UNSEEN);
					assertEquals(justThem(seats()), stage.square(), when);
				}
			}
		}
	}

	/** Dawn comes as the execution at dusk is over, and last night's deaths are shown after a pause: nobody is missing from their chair until then. */
	@Test
	void noChairIsEmptyInThePauseBeforeAShow() {
		for (int moment : new int[] {-30, -10, -1, 0, 1, 2}) {
			play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
			int over = handedOver + Execution.END;
			tickUntil(over + moment);
			handOver(seats(2, 3), new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.REAPER)), List.of(), true));
			tickUntil(Math.max(handedOver, over));
			while (commands.now() < handedOver + NightDeath.DAWN_PAUSE - 1) {
				stage.tick();
				RecordingStage.Square square = stage.square();
				for (int id = 1; id <= 7; id++) {
					boolean seen = square.sitting().containsKey(player(id)) && !square.spectators().contains(player(id));
					assertTrue(seen || square.standIns().contains(id), "seat " + id + ", " + (commands.now() - over) + " ticks after it, handed over after " + moment);
				}
			}
		}
	}

	/** Whoever leaves the game while a show waits its turn isn't taken to it any more, once a later one has the substitute in their seat. */
	@Test
	void whoeverIsSubstitutedWhileShowsWaitIsLeftAlone() {
		SeatView substitute = new SeatView(5, new UUID(0, 50), "Substitute", true, true, false, false, null);
		for (int about : new int[] {3, 5}) {
			play(PLACED, seats(), executed(2, ExecutionStyle.AXE));
			tickUntil(handedOver + 10);
			handOver(seats(), executed(about, ExecutionStyle.AXE));
			takes(substitute, with(seats(), substitute));
			tickUntil(handedOver + 10);
			handOver(with(seats(), substitute), executed(4, ExecutionStyle.AXE));
			commands.clear();
			tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
			assertEquals(List.of(), commands.matching(spectator(5)), "the second execution is of Player" + about);
			assertEquals(justThem(with(seats(), substitute)), stage.square());
		}
	}

	/** Whoever takes a seat while a show plays isn't in it: they sit there, and the stand-in in it makes room. In one still to begin they are. */
	@Test
	void whoeverTakesASeatDuringAShowSitsThereAlone() {
		List<SeatView> seats = with(seats(2), empty(6));
		play(PLACED, seats, executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 30);
		assertTrue(stage.square().standIns().contains(6));
		takes(seat(6, true), with(seats, seat(6, true)));
		assertFalse(stage.square().standIns().contains(6));
		assertEquals(6, stage.square().sitting().get(player(6)));
		tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
		assertEquals(justThem(seats()), stage.square());

		List<SeatView> dawn = with(seats(3), empty(6));
		play(PLACED, dawn, new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.REAPER)), List.of(), true));
		tickUntil(handedOver + 10);
		takes(seat(6, true), with(dawn, seat(6, true)));
		assertEquals(6, stage.square().sitting().get(player(6)));
		tickUntil(handedOver + NightDeath.DAWN_PAUSE + 5);
		assertTrue(stage.square().spectators().contains(player(6)), "they watch it with everyone");
		assertTrue(stage.square().standIns().contains(6));
		tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
		assertEquals(justThem(seats()), stage.square());
	}

	/** Whoever has been seen to die is dead in the square from then on, though the town's view follows only once what waits behind them is seen too. */
	@Test
	void whoeverIsSeenToDieStaysSoWhileAnotherShowWaits() {
		Scene deathInTheNight = new Scene.LastNight(List.of(new Died(seat(2, false), NightDeathStyle.REAPER)), List.of(), false);
		Map<Scene, Scene> waiting = new LinkedHashMap<>();
		waiting.put(executed(2, ExecutionStyle.AXE), executed(3, ExecutionStyle.GUILLOTINE));
		waiting.put(executed(2, ExecutionStyle.GUILLOTINE), new Scene.Revived(seat(2, true)));
		waiting.put(deathInTheNight, deathInTheNight);
		waiting.forEach((first, second) -> {
			boolean atNight = first == second;
			List<SeatView> view = atNight ? seats(2) : seats();
			int seen = atNight ? ReaperDeath.REAPER_KILL : ((Scene.Executed) first).style() == ExecutionStyle.AXE ? Execution.AXE_CHOP : GuillotineExecution.BLADE_CHOP;
			String dead = "color:\"" + PLACED.circle().deadCushion() + "\"";
			place(PLACED, seats());
			tickUntil(3);
			handOver(view, first);
			int blow = handedOver + seen;
			tickUntil(handedOver + 20);
			handOver(view, second);
			commands.clear();
			tickUntil(blow - 1);
			assertEquals(List.of(), commands.matching(cushion(2)), first + ": not before");
			tickUntil(blow);
			assertTrue(commands.matching(cushion(2)).getLast().contains(dead), first.toString());
			commands.clear();
			tickUntil(blow + 5);
			changed(with(view, new SeatView(5, player(5), "Player5", true, true, false, true, null)));
			assertEquals(List.of(), commands.matching(cushion(2)), first + ": whatever else changes in the town's view");
			stage.settingsChanged(PLACED.withCircle(PLACED.circle().at("minecraft:overworld", 9, 64, 9)));
			assertTrue(cushionLaid(2).contains(dead), first + ": in a circle laid again too");
			commands.clear();
			while (stage.outcomeUnseen()) {
				stage.tick();
			}
			changed(second instanceof Scene.Revived ? seats() : second instanceof Scene.Executed ? seats(2, 3) : seats(2));
			tickUntil(tickUntilItIsOver());
			assertEquals(second instanceof Scene.Revived ? 1 : 0, commands.matching(cushion(2)).size(), second + ": until they are back");
		});
	}

	/** Last night is shown again as they are just being seen to die: their seat doesn't come back to life for it. */
	@Test
	void aShowAskedForInTheTickOfABlowLeavesTheSeatAsItIsByThen() {
		Scene night = new Scene.LastNight(List.of(new Died(seat(2, false), NightDeathStyle.REAPER)), List.of(), false);
		play(PLACED, seats(2), night);
		tickUntil(handedOver + ReaperDeath.REAPER_KILL);
		handOver(seats(2), night);
		commands.clear();
		tickUntil(tickUntilItIsOver() + 5);
		assertEquals(List.of(), commands.matching(cushion(2)));
	}

	/** Executed once more, dead already, before the town has been told of any of it: they stay as dead as they were seen to be. */
	@Test
	void whoeverIsExecutedTwiceIsNotAliveAgain() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		handOver(seats(), new Scene.Executed(seat(2, false), false, ExecutionStyle.AXE));
		commands.clear();
		while (stage.outcomeUnseen()) {
			stage.tick();
		}
		changed(seats(2));
		tickUntil(tickUntilItIsOver() + 5);
		assertEquals(1, commands.matching(cushion(2)).size());
		assertTrue(commands.matching(cushion(2)).getFirst().contains(PLACED.circle().deadCushion()));
	}

	/** Executed, brought back, and then another is executed: the town hears of all of it only then, and sees each as it is shown. */
	@Test
	void whoeverIsSeenToComeBackIsAliveInTheSquareThoughAThirdShowWaits() {
		place(PLACED, seats());
		tickUntil(3);
		handOver(seats(), executed(2, ExecutionStyle.AXE));
		int first = handedOver;
		tickUntil(first + 10);
		handOver(seats(), new Scene.Revived(seat(2, true)));
		tickUntil(first + 20);
		handOver(seats(), executed(3, ExecutionStyle.AXE));
		int back = first + Execution.END + CircleStage.BETWEEN_SHOWS + Revival.REVIVE_BACK;
		commands.clear();
		tickUntil(back - 1);
		assertEquals(1, commands.matching(cushion(2)).size());
		assertTrue(commands.matching(cushion(2)).getFirst().contains(PLACED.circle().deadCushion()));
		tickUntil(back);
		assertTrue(stage.outcomeUnseen(), "the third is still to come");
		assertEquals(2, commands.matching(cushion(2)).size());
		assertTrue(commands.matching(cushion(2)).getLast().contains("color:\"" + PLACED.circle().cushion() + "\""));
		tickUntil(tickUntilItIsOver());
		changed(seats(3));
		assertEquals(2, commands.matching(cushion(2)).size(), "and so they stay");
	}

	/** A blown-up player who dies has a dead player's chair as it is there again; a spared one's isn't marked any more. Whatever else waits. */
	@Test
	void aSeatLooksAsItsPlayerWasLastSeen() {
		SeatView marked = new SeatView(2, player(2), "Player2", true, true, true, false, null);
		List<SeatView> view = with(seats(), marked);
		play(PLACED, view, new Scene.ClockStrikes(marked, List.of(new Struck(marked, true), new Struck(seat(4, true), false))));
		int blast = handedOver;
		tickUntil(blast + 10);
		handOver(view, executed(3, ExecutionStyle.AXE));
		tickUntil(blast + ClockStrikes.BOOM);
		commands.clear();
		stage.tick();
		while (commands.stream().noneMatch(command -> command.contains("summon minecraft:cushion"))) {
			assertEquals(List.of(), commands.matching(cushion(2)), "there is none in the meantime");
			stage.tick();
		}
		assertTrue(cushionLaid(2).contains(PLACED.circle().deadCushion()), cushionLaid(2));

		play(PLACED, view, new Scene.Executed(marked, false, ExecutionStyle.AXE));
		int blow = handedOver + Execution.AXE_CHOP;
		tickUntil(handedOver + 10);
		handOver(view, executed(3, ExecutionStyle.AXE));
		commands.clear();
		tickUntil(blow - 1);
		assertEquals(List.of(), commands.matching(cushion(2)));
		tickUntil(blow);
		assertTrue(commands.matching(cushion(2)).getLast().contains("Glowing:0b"), commands.matching(cushion(2)).toString());
		assertTrue(commands.matching(cushion(2)).getLast().contains("color:\"" + PLACED.circle().cushion() + "\""));
	}

	/** Sent home while a show is on, or about to begin: they go once, as it ends. Whoever has taken over a seat meanwhile goes at once. */
	@Test
	void whoeverIsSentHomeBeforeAShowGoesOnceItIsOver() {
		Settings.Circle homes = PLACED.circle();
		for (int i = 0; i < 7; i++) {
			homes = homes.withHome(i, new Settings.Pos(40 + i * 3, 70, 12, 180f));
		}
		Settings settings = PLACED.withCircle(homes);
		play(settings, seats(3), new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.REAPER)), List.of(), true));
		tickUntil(handedOver + 10);
		commands.clear();
		stage.sendHome(seats(3));
		int end = tickUntilItIsOver();
		for (int id = 1; id <= 7; id++) {
			assertEquals(1, commands.matching("tp " + player(id) + " " + (40 + (id - 1) * 3)).size(), "seat " + id);
			assertEquals(end, commands.firstTick("tp " + player(id) + " " + (40 + (id - 1) * 3)), "seat " + id);
		}

		play(settings, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		SeatView substitute = new SeatView(4, new UUID(0, 40), "Substitute", true, true, false, false, null);
		takes(substitute, with(seats(2), substitute));
		commands.clear();
		stage.sendHome(with(seats(2), substitute));
		assertEquals(1, commands.matching("tp " + substitute.player() + " 49").size());
		tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
		assertEquals(1, commands.matching("tp " + substitute.player() + " ").size());
	}

	/** Back in the middle of the show after the one they dropped out of: they watch it from where everyone does. */
	@Test
	void whoeverIsBackDuringTheNextShowWatchesItFromItsCamera() {
		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		int second = handedOver + Execution.END + CircleStage.BETWEEN_SHOWS;
		changed(with(seats(2), empty(4)));
		handOver(with(seats(2), empty(4)), new Scene.Revived(seat(6, true)));
		tickUntil(second + 10);
		String put = Show.FOR_A_SHOW + "in minecraft:overworld anchored eyes run tp @s ";
		String camera = commands.matching("execute as " + player(1) + " " + put).getLast();
		commands.clear();
		stage.playerJoined(player(4));
		assertEquals(List.of(camera.replace(player(1).toString(), player(4).toString())), commands.matching("execute as " + player(4) + " " + put));
		changed(seats(2));
		tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
		assertEquals(4, stage.square().sitting().get(player(4)));
	}

	/** Whoever is back from being offline during a show watches the next one, their own death too: nobody has two bodies in their chair, or keeps one. */
	@Test
	void whoeverIsBackBetweenTwoShowsIsInTheSecond() {
		for (int gone : new int[] {4, 5}) {
			for (int back : new int[] {10, NightDeath.NIGHT_END - 1, NightDeath.NIGHT_END + 3}) {
				String when = "Player" + gone + " back after " + back;
				List<SeatView> dawn = seats(3, 5);
				SeatView offline = new SeatView(gone, null, "Player" + gone, gone != 5, true, false, false, null);
				play(PLACED, with(dawn, offline), new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.REAPER),
					new Died(offline.alive() ? seat(5, false) : offline, NightDeathStyle.GHOST)), List.of(), false));
				int second = handedOver + Commands.NEXT_DEATH;
				tickUntil(handedOver + back);
				stage.playerJoined(player(gone));
				changed(dawn);
				tickUntil(second + GhostDeath.GHOST_SLUMP);
				assertEquals(second, commands.firstTick(spectator(gone)), when);
				assertEquals(gone != 5, stage.square().standIns().contains(gone), when + ": a stand-in, unless the show has its own figure of them");
				assertFalse(stage.square().standIns().contains(5), when);
				tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
				assertEquals(justThem(dawn), stage.square(), when);
			}
		}
	}

	/** Whoever is back in the middle of a show finds a stand-in in their chair: they are put on it once that has gone. */
	@Test
	void nobodyIsMadeToSitInTheirStandIn() {
		SeatView offline = new SeatView(4, null, "Player4", true, true, false, false, null);
		play(PLACED, with(seats(2), offline), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		stage.playerJoined(player(4));
		changed(seats(2));
		stage.keepSeated(seats(2));
		assertEquals(Map.of(), stage.square().sitting(), "during nominations, say");
		int over = tickUntilItIsOver();
		stage.keepSeated(seats(2));
		tickUntil(over + CircleStage.UNSEEN);
		assertEquals(justThem(seats(2)), stage.square());

		play(PLACED, with(seats(2), offline), executed(2, ExecutionStyle.AXE));
		over = handedOver + Execution.END;
		tickUntil(handedOver + 20);
		handOver(with(seats(2), offline), new Scene.Revived(seat(6, true)));
		stage.playerJoined(player(4));
		changed(seats(2));
		tickUntil(over + 2);
		stage.keepSeated(seats(2));
		assertEquals(Map.of(), stage.square().sitting(), "nor between two shows");
	}

	/** In the blast everyone's own figure sits in their chair: a substitute sits down once it has gone. */
	@Test
	void nobodySitsDownInAShowsOwnFigure() {
		SeatView offline = new SeatView(4, null, "Player4", true, true, false, false, null);
		SeatView substitute = new SeatView(4, new UUID(0, 40), "Substitute", true, true, false, false, null);
		play(PLACED, with(seats(), offline), new Scene.ClockStrikes(seat(2, true), List.of(new Struck(seat(2, true), true), new Struck(offline, false))));
		tickUntil(handedOver + 60);
		takes(substitute, with(seats(), substitute));
		assertFalse(stage.square().sitting().containsKey(substitute.player()));
		tickUntilItIsOver();
		assertEquals(4, stage.square().sitting().get(substitute.player()));
		assertFalse(stage.square().standIns().contains(4), "they are seen at once: no stand-in keeps their place");
		tickUntil(commands.now() + CircleStage.UNSEEN);
		assertEquals(justThem(with(seats(), substitute)), stage.square());
	}

	/** A show is worked out as its turn comes: where the seats are by then, and who is in them. */
	@Test
	void aShowThatWaitsIsPlayedWhereTheCircleIsByThen() {
		String light = "\"ct_revive_6_light\"";
		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(6, true)));
		String there = summoned(light, () -> tickUntilItIsOver());

		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(6, true)));
		Settings elsewhere = PLACED.withCircle(PLACED.circle().at("minecraft:overworld", 30, 64, 30));
		stage.settingsChanged(elsewhere);
		String moved = summoned(light, () -> tickUntilItIsOver());
		assertNotEquals(there, moved);

		play(elsewhere, seats(2), new Scene.Revived(seat(6, true)));
		assertEquals(summoned(light, () -> tickUntilItIsOver()), moved, "as in one asked for in the circle that is there now");

		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(6, true)));
		SeatView substitute = new SeatView(6, new UUID(0, 60), "Substitute", true, true, false, false, null);
		takes(substitute, with(seats(2), substitute));
		tickUntilItIsOver();
		String back = commands.matching("CustomName:\"" + Revival.BODY_REVIVED + "\"").getFirst();
		assertTrue(back.contains("name:\"Substitute\""), back);
	}

	/** Where the first thing with this tag was put while this happened. */
	private String summoned(String tag, Runnable happens) {
		happens.run();
		return commands.stream().filter(command -> command.contains(" summon ") && command.contains(tag)).map(command -> command.substring(0, command.indexOf('{')))
			.findFirst().orElseThrow();
	}

	/** Asked for while everyone is at home, and they are called back before its turn: they all watch it. Sent home meanwhile, they stay for it. */
	@Test
	void whoWatchesAShowThatWaitsGoesByWhereEveryoneIsByThen() {
		for (boolean calledBack : new boolean[] {true, false}) {
			place(PLACED, seats());
			tickUntil(3);
			if (calledBack) {
				stage.sendHome(seats());
			}
			handOver(seats(2), executed(2, ExecutionStyle.AXE));
			tickUntil(handedOver + 20);
			handOver(seats(2), new Scene.Revived(seat(6, true)));
			assertEquals(!calledBack, stage.inAShow(4));
			if (calledBack) {
				stage.seatEveryone(seats(2));
			} else {
				stage.sendHome(seats(2));
			}
			assertTrue(stage.inAShow(4));
			tickUntil(handedOver - 20 + Execution.END + CircleStage.BETWEEN_SHOWS + 1);
			for (int id = 1; id <= 7; id++) {
				assertTrue(stage.square().spectators().contains(player(id)), "seat " + id + (calledBack ? ", called back" : ", sent home"));
			}
		}
	}

	/** A Traveller who leaves before their revival has its turn: there is nothing to show, and nobody is kept for it. */
	@Test
	void aShowOfSomebodyWhoHasGoneByThenIsOverAtOnce() {
		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		int over = handedOver + Execution.END;
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(6, true)));
		List<SeatView> left = seats(2).stream().filter(seat -> seat.seatId() != 6).toList();
		changed(left);
		commands.clear();
		tickUntil(over + CircleStage.BETWEEN_SHOWS + CircleStage.UNSEEN);
		assertEquals(List.of(), commands.matching("ct_revive_6"));
		assertEquals(justThem(left), stage.square());
		assertTrue(IntStream.rangeClosed(1, 7).noneMatch(stage::inAShow));
	}

	/** Nor is anyone kept while nothing plays, though a third show is still to come at its time; and the name over the seat isn't lost with the show that never was. */
	@Test
	void nobodyHangsInTheAirWhileThereIsNothingToSee() {
		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		int over = handedOver + Execution.END;
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(6, true)));
		handOver(seats(2), executed(3, ExecutionStyle.AXE));
		int third = over + CircleStage.BETWEEN_SHOWS + Revival.REVIVE_END + CircleStage.BETWEEN_SHOWS;
		List<SeatView> left = seats(2).stream().filter(seat -> seat.seatId() != 6).toList();
		changed(left);
		tickUntil(over + CircleStage.BETWEEN_SHOWS + CircleStage.UNSEEN);
		assertEquals(justThem(left), stage.square());
		tickUntil(third);
		assertTrue(stage.square().spectators().contains(player(1)));

		play(PLACED, seats(2), executed(2, ExecutionStyle.AXE));
		tickUntil(handedOver + 20);
		handOver(seats(2), new Scene.Revived(seat(2, true)));
		stage.settingsChanged(PLACED.with(new SettingsChange(new SettingsChange.Execution(false, null)), new ArrayList<>()));
		commands.clear();
		tickUntil(handedOver - 20 + Execution.END + CircleStage.BETWEEN_SHOWS);
		assertEquals(1, commands.matching(nameOver(2, true)).size());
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

	/** What else can happen to a circle with these seats, as the controller tells the stage of it; each gives the seats that are sat in after it. */
	private Map<String, Supplier<List<SeatView>>> whateverElse(Settings settings, List<SeatView> seats) {
		Map<String, Supplier<List<SeatView>>> happens = new LinkedHashMap<>();
		happens.put("Player2 is out of the game", () -> changed(with(seats, empty(2))));
		happens.put("Player4 is out of the game", () -> changed(with(seats, empty(4))));
		SeatView substitute = new SeatView(4, new UUID(0, 40), "Substitute", true, true, false, false, null);
		happens.put("a substitute has Player4's seat", () -> takes(substitute, with(seats, substitute)));
		happens.put("Player6 takes the empty seat", () -> takes(seat(6, true), with(seats, seat(6, true))));
		happens.put("Player8 joins, with a seat more", () -> takes(seat(8, true), Stream.concat(seats.stream(), Stream.of(seat(8, true))).toList()));
		happens.put("Player5 leaves, seat and all", () -> changed(seats.stream().filter(seat -> seat.seatId() != 5).toList()));
		happens.put("the circle is laid somewhere else", () -> {
			stage.settingsChanged(settings.withCircle(settings.circle().at("minecraft:overworld", 30, 64, 30)));
			return sitDown(changed(seats));
		});
		happens.put("everyone goes home", () -> {
			stage.sendHome(seats);
			return List.of();
		});
		happens.put("everyone goes home, and is called back a tick later", () -> {
			stage.sendHome(seats);
			stage.tick();
			return sitDown(seats);
		});
		happens.put("everyone is told to sit down", () -> sitDown(seats));
		Map.of("Player3 is executed", executed(3, ExecutionStyle.AXE),
			"the clock comes for Player3", new Scene.ClockStrikes(null, List.of(new Struck(seat(3, false), true))),
			"day breaks, and Player3's death is shown after a pause", new Scene.LastNight(List.of(new Died(seat(3, false), NightDeathStyle.CLOCK)), List.of(), true))
			.forEach((what, scene) -> happens.put(what, () -> {
				handOver(seats, scene);
				return seats;
			}));
		happens.put("Player3 is executed, and the game closed meanwhile", () -> {
			handOver(seats, executed(3, ExecutionStyle.AXE));
			return closed(40);
		});
		happens.put("the game is over, and closed later", () -> {
			stage.revealBegins(seats, List.of());
			return closed(40);
		});
		happens.put("the game is over, which is taken back", () -> {
			stage.revealBegins(seats, List.of());
			stage.tick();
			handOver(seats, new Scene.EndingTakenBack(seats));
			return seats;
		});
		happens.put("the game is closed", () -> closed(0));
		return happens;
	}

	private List<SeatView> changed(List<SeatView> seats) {
		stage.show(new View(seats, null, ""));
		return seats;
	}

	/** Somebody takes a seat, and sits down in it at once. */
	private List<SeatView> takes(SeatView newcomer, List<SeatView> seats) {
		changed(seats);
		sitDown(List.of(newcomer));
		return seats;
	}

	private List<SeatView> sitDown(List<SeatView> seats) {
		stage.seatEveryone(seats);
		return seats;
	}

	/** The game is closed so many ticks from now: there is no seat any more. */
	private List<SeatView> closed(int ticks) {
		tickUntil(commands.now() + ticks);
		stage.clear();
		return List.of();
	}

	@Test
	void whateverElseHappensAsAShowEndsNobodyIsLeftASpectatorAndNoStandInIsLeft() {
		Settings.Circle homes = PLACED.circle();
		for (int i = 0; i < 8; i++) {
			homes = homes.withHome(i, new Settings.Pos(40 + i * 3, 70, 12, 180f));
		}
		Settings settings = PLACED.withCircle(homes);
		for (Kind kind : kinds()) {
			List<SeatView> seats = with(kind.seats(), empty(6));
			play(settings, seats, kind.scene());
			int lasts = tickUntilItIsOver() - handedOver;
			whateverElse(settings, seats).forEach((what, happens) -> {
				// From its last tick but one until everyone is seen again.
				for (int moment = -1; moment < CircleStage.UNSEEN; moment++) {
					play(settings, seats, kind.scene());
					tickUntil(handedOver + lasts + moment);
					List<SeatView> satIn = happens.get();
					tickUntil(tickUntilItIsOver() + CircleStage.UNSEEN);
					assertEquals(justThem(satIn), stage.square(), what + ", " + moment + " ticks after " + kind.name());
				}
			});
		}
	}

	@Test
	void aCircleLaidAgainBeforeAnyoneIsSeenHasThemAndTheirStandInsInItAgain() {
		play(PLACED, seats(), executed(2, ExecutionStyle.AXE));
		int over = tickUntilItIsOver();
		tickUntil(over + 1);
		List<SeatView> more = new ArrayList<>(seats(2));
		more.add(seat(8, true));
		takes(seat(8, true), more);
		assertEquals(new RecordingStage.Square(sitting(seats()).keySet(), sitting(more), Set.of(1, 2, 3, 4, 5, 6, 7)), stage.square(),
			"whoever has just joined is seen at once");
		tickUntil(over + CircleStage.UNSEEN);
		assertEquals(justThem(more), stage.square());
	}

	@Test
	void whoeverLeavesTheServerAsAShowEndsHasTheirOwnGameModeAsSoonAsTheyAreBack() {
		for (int left = -1; left < CircleStage.UNSEEN; left++) {
			for (int away : new int[] {1, 2, 60}) {
				play(PLACED, seats(), executed(2, ExecutionStyle.AXE));
				tickUntil(handedOver + Execution.END + left);
				changed(with(seats(2), empty(4)));
				tickUntil(commands.now() + away);
				commands.clear();
				stage.playerJoined(player(4));
				assertFalse(commands.matching(ownGameMode(4)).isEmpty(), "gone " + left + " ticks after its end, for " + away);
			}
		}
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
		int revival = handedOver + Commands.NEXT_DEATH;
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
