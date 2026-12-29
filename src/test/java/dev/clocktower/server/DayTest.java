package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Seat;
import dev.clocktower.core.script.Script;
import dev.clocktower.server.Day.Event;
import dev.clocktower.snapshot.Snapshot.DayTimer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The day on its own, without a controller or a stage: the test does what the Storyteller and the players would, ticks
 * it, and looks at what it says happened and what the town was told. ({@link DayFlowTest} plays the day through the
 * controller, with the circle.)
 */
class DayTest {
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	private Game game;
	private Day day;
	/** What the town was told as the game began and the first day broke. */
	private List<String> opening;

	@BeforeEach
	void setUp() {
		ServerData data = ServerData.builtInOnly();
		Script tb = data.script("tb").orElseThrow();
		game = new Game();
		game.setNightOrderSheet(data.nightOrder());
		game.useScript(tb);
		for (int i = 0; i < CHARACTERS.length; i++) {
			Seat seat = game.addPlayer(UUID.randomUUID().toString(), "Player" + (i + 1));
			game.assignCharacter(seat.id(), tb.find(CHARACTERS[i]).orElseThrow());
		}
		game.start();
		day = new Day(game, Settings::defaults);
		next(); // day 1
		opening = told();
	}

	/** Dawn or dusk, as the Storyteller's "next" does it. */
	private void next() {
		day.newPhase(game.advancePhase());
		day.changeSeen();
	}

	private int seat(int n) {
		return game.seats().get(n - 1).id();
	}

	/** What the town has been told since the last time this was asked. */
	private List<String> told() {
		return game.drainOutbox().stream().map(Message::text).toList();
	}

	/** Everything the day says happened in the next {@code n} ticks. */
	private List<Event> ticks(int n) {
		List<Event> events = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			events.addAll(day.tick());
		}
		return events;
	}

	private List<Event> clockEvents(List<Event> events) {
		return events.stream().filter(Event.Clock.class::isInstance).toList();
	}

	/** A nomination, these players' hands raised, and the clock run round until it counts the vote. */
	private void voteWithTheClock(int nominator, int nominee, int... raised) {
		game.nominate(seat(nominator), seat(nominee));
		day.nominated();
		for (int n : raised) {
			game.setHand(seat(n), true);
		}
		day.startClock(false);
		for (int i = 0; i < 1000 && day.voteClock() != null; i++) {
			day.tick();
		}
		assertNull(day.voteClock(), "the clock went round");
	}

	@Test
	void aDayBeginsWithADiscussionThatHasNoTimerUntilTheStorytellerSetsOne() {
		assertTrue(opening.contains("Talk to anyone, privately or publicly."));
		assertEquals(new DayTimer(DayTimer.Part.DISCUSSION, -1, false), day.timer());
		assertEquals("Discussion", day.text());
		assertNull(day.bar(), "nothing is timed");
		assertEquals(Collections.nCopies(5, new Event.Second()), ticks(100), "a second at a time, and nothing else");

		day.setTimer(75);
		assertEquals(List.of("1:15 left for discussion."), told());
		ticks(1);
		assertEquals(new DayTimer(DayTimer.Part.DISCUSSION, 75, false), day.timer(), "seconds are rounded up");
		assertEquals("Discussion 1:15", day.text());
		assertEquals(new Controller.Bar("Discussion 1:15", 1499 / 1500f, "discussion"), day.bar());
	}

	@Test
	void whenTheDiscussionTimeIsUpNominationsOpenTimedAsTheSettingsSay() {
		day.setTimer(11);
		told();
		assertEquals(List.of(new Event.TenSecondsLeft(), new Event.Second()), ticks(20));
		List<Event> rest = ticks(200);
		assertEquals(new Event.TimeUp(true), rest.getLast());
		assertEquals(Collections.nCopies(9, new Event.Second()), rest.subList(0, rest.size() - 1));
		assertEquals(List.of("Time's up.", "Nominations are open (5 minutes). Take your seats."), told());
		assertTrue(day.nominationsOpen());
		assertEquals(new DayTimer(DayTimer.Part.NOMINATIONS, 300, false), day.timer());
	}

	@Test
	void whenTheNominationTimeIsUpTheTownIsToldAndANominationBecomesAWarning() {
		day.startNominations();
		assertEquals(List.of("Nominations are open (5 minutes). Take your seats."), told());
		GameRuleException again = assertThrows(GameRuleException.class, day::startNominations);
		assertEquals("Nominations are already open.", again.getMessage());
		assertFalse(day.nominationTimeIsUp());

		day.setTimer(1);
		told();
		assertEquals(List.of(new Event.TimeUp(false)), ticks(20));
		assertEquals(List.of("The time for nominations is up."), told());
		assertTrue(day.nominationTimeIsUp());
		assertTrue(day.nominationsOpen(), "they stay open: the Storyteller decides when to go to dusk");
		assertEquals("Nominations: time's up", day.text());
		assertNull(day.bar(), "no bar once the time is up");
		assertEquals(List.of(new Event.Second()), ticks(20));
	}

	@Test
	void aNominationOpensNominationsAndTakesDownTheHandsUpToSpeak() {
		assertTrue(day.toggleHand(seat(3)));
		assertTrue(day.wantsToSpeak(seat(3)));
		assertFalse(day.toggleHand(seat(3)), "pressed again, it comes down");
		day.toggleHand(seat(3));
		day.toggleHand(seat(4));
		day.lowerHand(seat(4));
		assertFalse(day.wantsToSpeak(seat(4)), "the Storyteller lowered it");

		game.nominate(seat(1), seat(2));
		told();
		day.nominated();
		assertEquals(new DayTimer(DayTimer.Part.NOMINATIONS, 300, false), day.timer(), "a nomination ends the discussion");
		assertEquals(List.of(), told(), "no announcement of its own: the nomination says it");
		assertFalse(day.wantsToSpeak(seat(3)), "a raised hand is a vote now");

		day.cancelVote();
		day.setTimer(60);
		game.nominate(seat(3), seat(4));
		day.nominated();
		assertEquals(new DayTimer(DayTimer.Part.NOMINATIONS, 60, false), day.timer(), "nominations were open already: their time goes on");
	}

	@Test
	void theClockLocksEachVoteInTurnThenCountsTheVoteAndKeepsTheNumbersUp() {
		game.nominate(seat(1), seat(2));
		day.nominated();
		game.setHand(seat(3), true);
		game.setHand(seat(5), true);
		told();
		day.startClock(true);
		assertEquals(List.of("The vote begins. The clock hand starts at Player2 and goes clockwise; raise your hand before it reaches you."),
			told());
		assertEquals("Vote on Player2 in 3", day.bar().title());
		GameRuleException twice = assertThrows(GameRuleException.class, () -> day.startClock(true));
		assertEquals("The clock is already running.", twice.getMessage());

		assertEquals(List.of(new Event.Countdown(3), new Event.Countdown(2), new Event.Countdown(1),
			new Event.HandMoves(0, seat(3)), new Event.Locked(seat(3), true),
			new Event.HandMoves(1, seat(4)), new Event.Locked(seat(4), false),
			new Event.HandMoves(2, seat(5)), new Event.Locked(seat(5), true),
			new Event.HandMoves(3, seat(1)), new Event.Locked(seat(1), false),
			new Event.HandMoves(4, seat(2)), new Event.Locked(seat(2), false),
			new Event.Counted()), clockEvents(ticks(400)));
		assertNull(day.voteClock());
		assertTrue(game.currentVote().isEmpty(), "the vote is counted and closed");
		assertEquals(Map.of(seat(3), 1, seat(5), 2), day.voteNumbers(), "each counted voter keeps their number");

		game.nominate(seat(3), seat(4));
		day.nominated();
		assertEquals(Map.of(), day.voteNumbers(), "until the next vote");
	}

	@Test
	void theClockStopsWhenTheStorytellerClosesTheVoteOrItIsGone() {
		GameRuleException nobody = assertThrows(GameRuleException.class, () -> day.startClock(true));
		assertEquals("Nobody has been nominated.", nobody.getMessage());
		game.nominate(seat(1), seat(2));
		day.nominated();
		day.startClock(false);
		ticks(5);
		day.closeVote();
		assertNull(day.voteClock(), "counted as it stood");
		assertEquals(List.of(), clockEvents(ticks(40)));

		game.nominate(seat(3), seat(4));
		day.nominated();
		day.startClock(false);
		game.cancelVote();
		assertEquals(List.of(new Event.Stopped()), clockEvents(ticks(1)));
		assertNull(day.voteClock());
	}

	@Test
	void atDuskTheDayGoesWithItsHandsAndNumbers() {
		voteWithTheClock(1, 2, 3);
		assertEquals(Map.of(seat(3), 1), day.voteNumbers());
		day.toggleHand(seat(4));

		next(); // dusk
		assertNull(day.timer());
		assertNull(day.bar());
		assertEquals(Map.of(), day.voteNumbers());
		assertFalse(day.wantsToSpeak(seat(4)));
		assertEquals(List.of(), ticks(40), "nothing ticks at night");
		GameRuleException timer = assertThrows(GameRuleException.class, () -> day.setTimer(60));
		assertEquals("The timer is for the day.", timer.getMessage());
		GameRuleException nominations = assertThrows(GameRuleException.class, day::startNominations);
		assertEquals("Nominations happen during the day.", nominations.getMessage());

		next(); // day 2
		assertEquals(new DayTimer(DayTimer.Part.DISCUSSION, -1, false), day.timer());
	}

	@Test
	void aDuskThatKeepsTheDayOpenForAWinLeavesThePartOfTheDayAsItWas() {
		day.startNominations();
		DayTimer nominations = day.timer();
		game.markForExecution(seat(4)); // the Imp
		told();
		next(); // dusk
		assertTrue(game.pendingWin().isPresent(), "good's win waits for the Storyteller, and it stays day");
		assertEquals(nominations, day.timer());
		assertFalse(told().contains("Talk to anyone, privately or publicly."), "no new day begins");
	}

	@Test
	void theTimerStandsStillWhileTheTownWatchesAnExecution() {
		day.setTimer(11);
		ticks(19);
		game.execute(seat(2), true);
		game.townWatches(true);
		DayTimer watched = day.timer();
		assertTrue(watched.still(), "nor does it run on by itself on their screens");
		Controller.Bar bar = day.bar();
		assertEquals(List.of(), ticks(300), "neither ten seconds left nor the end of the discussion");
		assertEquals(watched, day.timer());
		assertEquals(bar, day.bar());
		game.townWatches(false);
		assertEquals(new DayTimer(watched.part(), watched.seconds(), false), day.timer());
		assertEquals(List.of(new Event.TenSecondsLeft(), new Event.Second()), ticks(1), "it goes on from there");
	}

	/** An execution that something is still to come of (a Boomdandy's): the day goes on, and hands with it. */
	@Test
	void aHandRaisedOrLoweredWhileTheTownWatchesSuchAnExecutionStaysAsItWasSet() {
		day.toggleHand(seat(3));
		game.execute(seat(2), true);
		game.townWatches(true);
		day.goesOnUntimed();
		day.lowerHand(seat(3));
		assertTrue(day.toggleHand(seat(4)));
		assertTrue(day.wantsToSpeak(seat(4)));
		game.townWatches(false);
		day.changeSeen();
		assertFalse(day.wantsToSpeak(seat(3)), "the Storyteller lowered it");
		assertTrue(day.wantsToSpeak(seat(4)), "and this one is still up");
	}

	@Test
	void theStorytellerKeepsTheNumbersOfASecretVoteWhileTheTownWatchesSuchAnExecution() {
		game.nominate(seat(1), seat(2));
		day.nominated();
		day.setVoteSecret(true);
		game.setHand(seat(1), true);
		game.setHand(seat(3), true);
		day.startClock(false);
		ticks(1000);
		Map<Integer, Integer> counted = Map.of(seat(3), 1, seat(1), 2);
		assertEquals(counted, day.voteNumbers());
		game.execute(seat(2), true);
		game.townWatches(true);
		day.goesOnUntimed();
		assertEquals(counted, day.voteNumbers());
		assertEquals(Map.of(), day.townNumbers(), "the town learns none of them");
		game.townWatches(false);
		day.changeSeen();
		assertEquals(counted, day.voteNumbers());
		assertEquals(Map.of(), day.townNumbers());
	}

	@Test
	void aDuskWithAnExecutionLeavesTheTimerThereUntilTheTownHasSeenIt() {
		day.startNominations();
		DayTimer nominations = day.timer();
		game.markForExecution(seat(2));
		next(); // dusk
		game.townWatches(true);
		assertEquals(Phase.NIGHT, game.phase());
		assertEquals(new DayTimer(nominations.part(), nominations.seconds(), true), day.timer(), "to them it is still day");
		assertNotNull(day.bar());
		game.townWatches(false);
		assertNull(day.timer());
		assertNull(day.bar());
		assertFalse(day.nominationsOpen());
	}

	@Test
	void theTimerRunsUpToAnHourAndTheStorytellerCanNameIt() {
		GameRuleException tooLong = assertThrows(GameRuleException.class, () -> day.setTimer(3601));
		assertEquals("Choose a time from 0 to 60 minutes.", tooLong.getMessage());
		day.setTimer(3600);
		assertEquals("Lunch", day.nameTimer("  Lunch "));
		assertEquals("Lunch 60:00", day.bar().title());
		assertNull(day.nameTimer(""), "blank: its usual name again");
		assertEquals("Discussion 60:00", day.bar().title());
		GameRuleException longName = assertThrows(GameRuleException.class, () -> day.nameTimer("x".repeat(41)));
		assertEquals("Keep the timer's name under 40 letters.", longName.getMessage());

		day.nameTimer("Lunch");
		day.startNominations();
		assertEquals("Nominations 5:00", day.bar().title(), "a new part of the day has its usual name");
		day.setTimer(0);
		assertEquals("No time limit for nominations.", told().getLast());
		assertNull(day.bar());
	}
}
