package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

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
 * turns over (both for the controller to ask), and when each of last night's shows begins.
 */
class StageTimeTest {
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
		CircleStage stage = new CircleStage(Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0)), commands::add);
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

	@Test
	void everyStageTurnsEachTokenOverWhenItsLightLandsCircleOrNot() {
		stages().forEach((which, stage) -> {
			stage.revealBegins(seats(), List.of());
			stage.reveal(reveals(4));
			ticks(stage, Ending.REVEAL_LAND - 1);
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

	@Test
	void aTokenTurnsOverOnTheTickItsFigureLandsAtTheSeat() {
		CircleStage stage = circle();
		stage.revealBegins(seats(), List.of());
		stage.reveal(reveals(1, 2, 3));
		Map<Integer, Integer> turned = new HashMap<>();
		Map<Integer, Integer> landed = new HashMap<>();
		for (int tick = 1; tick <= Ending.REVEAL_LAND + 2 * Ending.REVEAL_EVERY + 1; tick++) {
			commands.clear();
			stage.tick();
			for (int seat : stage.tokensTurned()) {
				turned.put(seat, tick);
			}
			for (int seat = 1; seat <= 3; seat++) {
				String figure = "\"" + Ending.ENDING + "_s" + seat + "_figure\"";
				if (!landed.containsKey(seat) && commands.stream().anyMatch(command -> command.contains("summon") && command.contains(figure))) {
					landed.put(seat, tick);
				}
			}
		}
		assertEquals(Set.of(1, 2, 3), landed.keySet(), "every figure landed");
		assertEquals(landed, turned, "the grimoires turn each token as its figure appears in the square");
	}

	@Test
	void closingTheGameForgetsTheTokensStillToTurnOver() {
		stages().forEach((which, stage) -> {
			stage.revealBegins(seats(), List.of());
			stage.reveal(reveals(1, 2, 3));
			ticks(stage, Ending.REVEAL_LAND);
			assertEquals(List.of(1), stage.tokensTurned(), which);
			stage.clear();
			ticks(stage, 3 * Ending.REVEAL_EVERY);
			assertEquals(List.of(), stage.tokensTurned(), which + ": the next game's grimoires are left alone");
		});
	}

	@Test
	void theChatWaitsUntilTheEndOfAnExecutionIsSeen() {
		CircleStage stage = circle();
		assertFalse(stage.chatWaits());
		stage.executionComing(ExecutionStyle.AXE);
		ticks(stage, Execution.AXE_CHOP - 1);
		assertTrue(stage.chatWaits(), "not before the axe falls");
		ticks(stage, 1);
		assertFalse(stage.chatWaits(), "at the stroke");
		// A second execution while the first is still being shown: the chat waits for whichever ends later.
		stage.executionComing(ExecutionStyle.AXE);
		ticks(stage, 10);
		stage.executionComing(ExecutionStyle.AXE);
		ticks(stage, Execution.AXE_CHOP - 1);
		assertTrue(stage.chatWaits());
		ticks(stage, 1);
		assertFalse(stage.chatWaits());
		ExecutionStyle longest = Arrays.stream(ExecutionStyle.values())
			.max(Comparator.comparingInt(style -> Execution.of(stage, style).outcomeTicks())).orElseThrow();
		int longer = Execution.of(stage, longest).outcomeTicks();
		assertTrue(longer > Execution.AXE_CHOP + 10, longest + " is seen to end at " + longer);
		stage.executionComing(longest);
		ticks(stage, 10);
		stage.executionComing(ExecutionStyle.AXE);
		ticks(stage, longer - 11);
		assertTrue(stage.chatWaits(), "the axe ends first, but " + longest + " is still being shown");
		ticks(stage, 1);
		assertFalse(stage.chatWaits());
		// With no circle, or no world, no execution is shown: nothing waits for one.
		for (Stage none : List.<Stage>of(new CircleStage(Settings.defaults(), commands::add), new EmptyStage())) {
			none.executionComing(ExecutionStyle.AXE);
			assertFalse(none.chatWaits());
		}
	}

	@Test
	void anExecutionCutShortIsWaitedForNoMore() {
		// The game is closed while the axe is raised: the show goes, and its end will never be seen.
		CircleStage closed = circle();
		closed.executionComing(ExecutionStyle.AXE);
		closed.execution(seat(2), true, ExecutionStyle.AXE);
		ticks(closed, 10);
		assertTrue(closed.chatWaits());
		closed.clear();
		assertFalse(closed.chatWaits(), "the game is closed");
		// The execution ended the game, and the ending is taken back before the axe falls: the show goes with the ending.
		CircleStage cancelled = circle();
		cancelled.executionComing(ExecutionStyle.AXE);
		cancelled.execution(seat(2), true, ExecutionStyle.AXE);
		cancelled.revealBegins(seats(), List.of());
		ticks(cancelled, 10);
		assertTrue(cancelled.chatWaits());
		cancelled.revealCancelled();
		assertFalse(cancelled.chatWaits(), "the ending is taken back");
		// The chat only stopped waiting because nothing more of either show plays.
		commands.clear();
		ticks(closed, Execution.END);
		ticks(cancelled, Execution.END);
		assertEquals(List.of(), commands.stream().filter(command -> command.contains(Execution.EXEC)).toList());
		// The next execution is waited for as ever.
		cancelled.executionComing(ExecutionStyle.AXE);
		ticks(cancelled, Execution.AXE_CHOP - 1);
		assertTrue(cancelled.chatWaits());
		ticks(cancelled, 1);
		assertFalse(cancelled.chatWaits());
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
		CircleStage stage = circle();
		stage.lastNight(deaths, List.of(seat(2), seat(4)), afterAPause);
		Map<String, Integer> first = new HashMap<>();
		for (int tick = 1; tick <= NightDeath.DAWN_PAUSE + 2 * NightDeath.EVERY + 2 * Revival.EVERY; tick++) {
			commands.clear();
			stage.tick();
			for (String tag : List.of("ct_night_3", "ct_night_5", "ct_revive_2", "ct_revive_4")) {
				if (!first.containsKey(tag) && commands.stream().anyMatch(command -> command.contains(tag))) {
					first.put(tag, tick);
				}
			}
		}
		return first;
	}
}
