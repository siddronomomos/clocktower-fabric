package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.EndingSeen;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * What a stage keeps of the shows' time: when the chat may say how an execution ended and when each revealed token
 * turns over (both for the controller to ask), when each of last night's shows begins, and when the end of the game
 * does while an execution is being shown.
 */
class StageTimeTest {
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0));
	private final List<String> commands = new ArrayList<>();

	private static Stage.SeatView seat(int id) {
		return new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, 0);
	}

	private static List<Stage.SeatView> seats() {
		List<Stage.SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 7; id++) {
			seats.add(seat(id));
		}
		return seats;
	}

	/** A stage with its circle placed and built, as in a game. */
	private CircleStage circle() {
		CircleStage stage = new CircleStage(PLACED, commands::add);
		stage.show(new Stage.View(seats(), null, ""));
		return stage;
	}

	/** Every stage a game can have: no world, a world with the circle in it, and a world with no circle placed. */
	private Map<String, Stage> stages() {
		Map<String, Stage> stages = new LinkedHashMap<>();
		stages.put("no world", new EmptyStage());
		stages.put("a circle", circle());
		stages.put("no circle", new CircleStage(Settings.defaults(), commands::add));
		return stages;
	}

	private static List<Stage.Reveal> reveals(int... seatIds) {
		List<Stage.Reveal> reveals = new ArrayList<>();
		for (int id : seatIds) {
			reveals.add(new Stage.Reveal(seat(id), "empath", "Empath", "townsfolk", true));
		}
		return reveals;
	}

	private static void ticks(Stage stage, int n) {
		for (int i = 0; i < n; i++) {
			stage.tick();
		}
	}

	/** Seat 2 executed, as the controller hands it over: the scene, then the town's view. */
	private static void execution(Stage stage, ExecutionStyle style) {
		stage.play(new Stage.Scene.Executed(seat(2), true, style));
		stage.show(new Stage.View(seats(), null, ""));
	}

	@Test
	void everyStageTurnsEachTokenOverWhenItsLightLandsCircleOrNot() {
		stages().forEach((which, stage) -> {
			stage.revealBegins(seats(), List.of());
			stage.reveal(reveals(4));
			// On a circle the reveal waits for its token, the fourth out of the book, to lie over the seat.
			int out = which.equals("a circle") ? Ending.tokensSettled(4) : 0;
			ticks(stage, out + Ending.REVEAL_LAND - 1);
			assertEquals(List.of(), stage.tokensTurned(), which);
			ticks(stage, 1);
			assertEquals(List.of(4), stage.tokensTurned(), which);
			assertEquals(List.of(), stage.tokensTurned(), which + ": told once");
			// "Remaining players": one after another round the circle.
			stage.reveal(reveals(1, 2, 3));
			ticks(stage, Ending.REVEAL_LAND);
			assertEquals(List.of(1), stage.tokensTurned(), which);
			ticks(stage, Ending.REVEAL_EVERY - 1);
			assertEquals(List.of(), stage.tokensTurned(), which);
			ticks(stage, 1);
			assertEquals(List.of(2), stage.tokensTurned(), which);
			ticks(stage, 3 * Ending.REVEAL_EVERY);
			assertEquals(List.of(3), stage.tokensTurned(), which + ": asked late, still told");
		});
	}

	/**
	 * When each token turns over in the next {@code n} ticks, counted from now: in the same tick as its figure appears at
	 * the seat.
	 */
	private Map<Integer, Integer> turned(CircleStage stage, int n) {
		Map<Integer, Integer> turned = new HashMap<>();
		Map<Integer, Integer> landed = new HashMap<>();
		for (int tick = 1; tick <= n; tick++) {
			commands.clear();
			stage.tick();
			for (int seat : stage.tokensTurned()) {
				turned.put(seat, tick);
			}
			for (int seat = 1; seat <= 7; seat++) {
				String figure = "\"" + Ending.ENDING + "_s" + seat + "_figure\"";
				if (!landed.containsKey(seat) && commands.stream().anyMatch(command -> command.contains("summon") && command.contains(figure))) {
					landed.put(seat, tick);
				}
			}
		}
		assertEquals(landed, turned, "the grimoires turn each token as its figure appears in the square");
		return turned;
	}

	@Test
	void aTokenTurnsOverOnTheTickItsFigureLandsAtTheSeat() {
		CircleStage stage = circle();
		stage.revealBegins(seats(), List.of());
		stage.reveal(reveals(1, 2, 3));
		assertEquals(Set.of(1, 2, 3), turned(stage, Ending.tokensSettled(3) + Ending.REVEAL_LAND + 2 * Ending.REVEAL_EVERY + 1).keySet());
	}

	@Test
	void whoeverIsShownBeforeTheTokensAreOutKeepsTheirPlaceInTheOrderTheyWereAskedFor() {
		CircleStage stage = circle();
		stage.revealBegins(seats(), List.of());
		// Seat 5, seat 1 and seat 3, clicked while the book is still shut; then "Remaining players".
		stage.reveal(reveals(5));
		stage.reveal(reveals(1));
		stage.reveal(reveals(3));
		stage.reveal(reveals(2, 4, 6, 7));
		int first = Ending.tokensSettled(5) + Ending.REVEAL_LAND;
		assertEquals(Map.of(5, first, 1, first + Ending.REVEAL_EVERY, 3, first + 2 * Ending.REVEAL_EVERY, 2, first + 3 * Ending.REVEAL_EVERY,
			4, first + 4 * Ending.REVEAL_EVERY, 6, first + 5 * Ending.REVEAL_EVERY, 7, first + 6 * Ending.REVEAL_EVERY),
			turned(stage, first + 6 * Ending.REVEAL_EVERY), "one at a time, each with its moment");
	}

	@Test
	void whoeverIsShownWhileTheirTokenIsOnItsWayLeavesTheOneJustShownTheirMoment() {
		CircleStage stage = circle();
		stage.revealBegins(seats(), List.of());
		stage.reveal(reveals(1));
		// Seat 1's token is out of the book, and its reveal has just begun; seat 7's token is still to come.
		ticks(stage, Ending.tokensSettled(1));
		stage.reveal(reveals(7));
		int second = Ending.REVEAL_EVERY + Ending.REVEAL_LAND;
		assertEquals(Map.of(1, Ending.REVEAL_LAND, 7, second), turned(stage, second));
	}

	@Test
	void onceTheTokensAreOutAClickIsShownAtOnceUnlessOthersStillWait() {
		CircleStage stage = circle();
		stage.revealBegins(seats(), List.of());
		stage.reveal(reveals(6));
		stage.reveal(reveals(2));
		// Every token is out and seat 6 is being shown, but seat 2 waits its turn: seat 4 comes after it.
		ticks(stage, Ending.tokensSettled(7));
		stage.reveal(reveals(4));
		int second = Ending.tokensSettled(6) + Ending.REVEAL_EVERY - Ending.tokensSettled(7) + Ending.REVEAL_LAND;
		assertEquals(Map.of(6, Ending.tokensSettled(6) - Ending.tokensSettled(7) + Ending.REVEAL_LAND, 2, second, 4, second + Ending.REVEAL_EVERY),
			turned(stage, second + Ending.REVEAL_EVERY));
		// Nobody waits any more: each is shown at its click, while seat 4 still has its moment.
		stage.reveal(reveals(7));
		stage.reveal(reveals(1));
		assertEquals(Map.of(7, Ending.REVEAL_LAND, 1, Ending.REVEAL_LAND), turned(stage, Ending.REVEAL_LAND));
	}

	@Test
	void closingTheGameForgetsTheTokensStillToTurnOver() {
		stages().forEach((which, stage) -> {
			stage.revealBegins(seats(), List.of());
			stage.reveal(reveals(1, 2, 3));
			int out = which.equals("a circle") ? Ending.tokensSettled(3) : 0;
			ticks(stage, out + Ending.REVEAL_LAND);
			assertEquals(List.of(1), stage.tokensTurned(), which);
			stage.clear();
			ticks(stage, 3 * Ending.REVEAL_EVERY);
			assertEquals(List.of(), stage.tokensTurned(), which + ": the next game's grimoires are left alone");
		});
	}

	@Test
	void aSceneByDayPlaysWithTheTownsViewEvenAnUnchangedOne() {
		CircleStage stage = circle();
		stage.play(new Stage.Scene.Executed(seat(2), true, ExecutionStyle.AXE));
		assertTrue(stage.chatWaits(), "what the town is told waits from the moment the execution is handed over");
		assertFalse(stage.inAShow(2), "but the show waits for the town's view");
		stage.show(new Stage.View(seats(), null, ""));
		assertTrue(stage.inAShow(2), "which plays it, though nothing in it changed");
		CircleStage revived = circle();
		revived.play(new Stage.Scene.Revived(seat(3)));
		assertFalse(revived.inAShow(3));
		revived.show(new Stage.View(seats(), null, ""));
		assertTrue(revived.inAShow(3));
	}

	@Test
	void theChatWaitsUntilTheEndOfAnExecutionIsSeen() {
		CircleStage stage = circle();
		assertFalse(stage.chatWaits());
		execution(stage, ExecutionStyle.AXE);
		ticks(stage, Execution.AXE_CHOP - 1);
		assertTrue(stage.chatWaits(), "not before the axe falls");
		ticks(stage, 1);
		assertFalse(stage.chatWaits(), "at the stroke");
		// A second execution while the first is still being shown: the chat waits for whichever ends later.
		execution(stage, ExecutionStyle.AXE);
		ticks(stage, 10);
		execution(stage, ExecutionStyle.AXE);
		ticks(stage, Execution.AXE_CHOP - 1);
		assertTrue(stage.chatWaits());
		ticks(stage, 1);
		assertFalse(stage.chatWaits());
		ExecutionStyle longest = Arrays.stream(ExecutionStyle.values())
			.max(Comparator.comparingInt(style -> Execution.of(stage, style).outcomeTicks())).orElseThrow();
		int longer = Execution.of(stage, longest).outcomeTicks();
		assertTrue(longer > Execution.AXE_CHOP + 10, longest + " is seen to end at " + longer);
		execution(stage, longest);
		ticks(stage, 10);
		execution(stage, ExecutionStyle.AXE);
		ticks(stage, longer - 11);
		assertTrue(stage.chatWaits(), "the axe ends first, but " + longest + " is still being shown");
		ticks(stage, 1);
		assertFalse(stage.chatWaits());
		// With no circle, or no world, no execution is shown: nothing waits for one.
		for (Stage none : List.<Stage>of(new CircleStage(Settings.defaults(), commands::add), new EmptyStage())) {
			execution(none, ExecutionStyle.AXE);
			assertFalse(none.chatWaits());
		}
	}

	@Test
	void anExecutionCutShortIsWaitedForNoMore() {
		// The game is closed while the axe is raised: the show goes, and its end will never be seen.
		CircleStage closed = circle();
		execution(closed, ExecutionStyle.AXE);
		ticks(closed, 10);
		assertTrue(closed.chatWaits());
		closed.clear();
		assertFalse(closed.chatWaits(), "the game is closed");
		// The execution ended the game, and the ending is taken back before the axe falls: the show goes with the ending.
		CircleStage cancelled = circle();
		execution(cancelled, ExecutionStyle.AXE);
		cancelled.revealBegins(seats(), List.of());
		ticks(cancelled, 10);
		assertTrue(cancelled.chatWaits());
		cancelled.play(new Stage.Scene.EndingTakenBack(seats()));
		assertFalse(cancelled.chatWaits(), "the ending is taken back, before the town is told anything more");
		cancelled.show(new Stage.View(seats(), null, ""));
		// The chat only stopped waiting because nothing more of either show plays.
		commands.clear();
		ticks(closed, Execution.END);
		ticks(cancelled, Execution.END);
		assertEquals(List.of(), commands.stream().filter(command -> command.contains(Execution.EXEC)).toList());
		// The next execution is waited for as ever.
		execution(cancelled, ExecutionStyle.AXE);
		ticks(cancelled, Execution.AXE_CHOP - 1);
		assertTrue(cancelled.chatWaits());
		ticks(cancelled, 1);
		assertFalse(cancelled.chatWaits());
	}

	@Test
	void theTownMayKnowEachPartOfTheEndOnceItIsShownAndAllOfItAtOnceWhereNothingIs() {
		CircleStage stage = circle();
		execution(stage, ExecutionStyle.AXE);
		stage.revealBegins(seats(), List.of());
		stage.gameOver(true, List.of());
		ticks(stage, Execution.END - 2);
		assertEquals(EndingSeen.NOTHING, stage.endingSeen(), "an execution is still being shown");
		ticks(stage, 1);
		assertEquals(EndingSeen.BEGUN, stage.endingSeen());
		ticks(stage, Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS - 1);
		assertEquals(EndingSeen.BEGUN, stage.endingSeen(), "the book isn't open yet");
		ticks(stage, 1);
		assertEquals(EndingSeen.WINNER, stage.endingSeen());
		stage.clear();
		assertEquals(EndingSeen.NOTHING, stage.endingSeen(), "the next game hasn't ended");
		// With no circle there is no book to wait for, and with no world nothing at all.
		CircleStage noCircle = new CircleStage(Settings.defaults(), commands::add);
		assertEquals(EndingSeen.NOTHING, noCircle.endingSeen());
		noCircle.revealBegins(seats(), List.of());
		assertEquals(EndingSeen.BEGUN, noCircle.endingSeen());
		noCircle.gameOver(true, List.of());
		assertEquals(EndingSeen.WINNER, noCircle.endingSeen());
		assertEquals(EndingSeen.WINNER, new EmptyStage().endingSeen());
	}

	@Test
	void theEndOfTheGameWaitsForWhicheverExecutionEndsLater() {
		CircleStage stage = circle();
		execution(stage, ExecutionStyle.AXE);
		ticks(stage, 40);
		// A second execution while the first is still being shown, and with it the game is over.
		execution(stage, ExecutionStyle.AXE);
		stage.revealBegins(seats(), List.of());
		ticks(stage, Execution.END - 2);
		assertFalse(commands.contains("team add ct_good"), "the first is over, but the second is still being shown");
		ticks(stage, 1);
		assertTrue(commands.contains("team add ct_good"), "a tick before the second one's end");
	}

	@Test
	void aSceneWhoseViewNeverCameIsNotPlayedLater() {
		// Something failed between the hand-over and the town's view: by the next tick the scene has gone.
		CircleStage late = circle();
		late.play(new Stage.Scene.Executed(seat(2), true, ExecutionStyle.AXE));
		ticks(late, 1);
		late.show(new Stage.View(seats(), null, ""));
		assertFalse(late.inAShow(2));
		// Nor is it played once the circle has been cleared.
		CircleStage cleared = circle();
		cleared.play(new Stage.Scene.Executed(seat(2), true, ExecutionStyle.AXE));
		cleared.clear();
		cleared.show(new Stage.View(seats(), null, ""));
		assertFalse(cleared.inAShow(2));
	}

	@Test
	void lastNightShowsEachDeathThenEachRevivalInTurnAfterAPauseAtDawn() {
		List<Stage.Died> deaths = List.of(new Stage.Died(seat(3), NightDeathStyle.REAPER), new Stage.Died(seat(5), NightDeathStyle.REAPER));
		Map<String, Integer> atDawn = firstTicks(deaths, true);
		Map<String, Integer> byButton = firstTicks(deaths, false);
		Map<String, Integer> noDeaths = firstTicks(List.of(), true);
		assertEquals(Set.of("ct_night_3", "ct_night_5", "ct_revive_2", "ct_revive_4"), atDawn.keySet(), "every show began");
		assertEquals(Set.of("ct_revive_2", "ct_revive_4"), noDeaths.keySet());
		// (The first death by the button starts at once: on the first tick, whatever its first cue.)
		for (String later : List.of("ct_night_5", "ct_revive_2", "ct_revive_4")) {
			assertEquals(NightDeath.DAWN_PAUSE, atDawn.get(later) - byButton.get(later), "at dawn, a pause first: " + later);
		}
		assertEquals(NightDeath.EVERY, atDawn.get("ct_night_5") - atDawn.get("ct_night_3"), "one death after the other");
		assertEquals(2 * NightDeath.EVERY, atDawn.get("ct_revive_2") - noDeaths.get("ct_revive_2"), "then whoever came back to life");
		assertEquals(Revival.EVERY, atDawn.get("ct_revive_4") - atDawn.get("ct_revive_2"), "one after the other");
	}

	/** The tick at which each of last night's shows first runs a command of its own (by its tag). */
	private Map<String, Integer> firstTicks(List<Stage.Died> deaths, boolean afterAPause) {
		Commands ran = new Commands();
		Stage stage = new RecordingStage(PLACED, ran);
		stage.show(new Stage.View(seats(), null, ""));
		stage.play(new Stage.Scene.LastNight(deaths, List.of(seat(2), seat(4)), afterAPause));
		ticks(stage, NightDeath.DAWN_PAUSE + 2 * NightDeath.EVERY + 2 * Revival.EVERY);
		Map<String, Integer> first = new HashMap<>();
		for (String tag : List.of("ct_night_3", "ct_night_5", "ct_revive_2", "ct_revive_4")) {
			int tick = ran.firstTick(tag);
			if (tick >= 0) {
				first.put(tag, tick);
			}
		}
		return first;
	}
}
