package dev.clocktower.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VoteClockTest {
	/** Runs the clock to the end, returning every event with the tick it happened on. */
	private static List<String> run(VoteClock clock, Set<Integer> raised) {
		List<String> log = new ArrayList<>();
		for (int tick = 0; tick < 10_000 && !clock.isFinished(); tick++) {
			for (VoteClock.Event e : clock.tick(raised::contains)) {
				log.add(tick + " " + e);
			}
		}
		return log;
	}

	@Test
	void countsDownThenMovesToEachVoterAndStopsThereEndingWithTheNominee() {
		VoteClock clock = new VoteClock(List.of(3, 4, 5, 1, 2), 6, 4, 3);
		List<String> log = run(clock, Set.of(4, 1));
		assertEquals(List.of(
			"0 Countdown[secondsLeft=3]",
			"20 Countdown[secondsLeft=2]",
			"40 Countdown[secondsLeft=1]",
			"60 Moving[index=0, seatId=3]",
			"66 Locked[seatId=3, counted=false]",
			"70 Moving[index=1, seatId=4]",
			"76 Locked[seatId=4, counted=true]",
			"80 Moving[index=2, seatId=5]",
			"86 Locked[seatId=5, counted=false]",
			"90 Moving[index=3, seatId=1]",
			"96 Locked[seatId=1, counted=true]",
			"100 Moving[index=4, seatId=2]",
			"106 Locked[seatId=2, counted=false]",
			"110 Finished[]"), log);
		assertEquals(List.of(4, 1), clock.counted());
	}

	/** Someone who leaves is passed over, whether the hand has yet to come to them, is on its way, or is at them. */
	@Test
	void theHandGoesOnPastWhoeverLeaves() {
		for (int leaves : List.of(0, 7, 12, 16)) {
			VoteClock clock = new VoteClock(List.of(3, 4, 5, 2), 6, 4, 0);
			List<String> log = new ArrayList<>();
			for (int tick = 0; tick < 200 && !clock.isFinished(); tick++) {
				if (tick == leaves) {
					clock.remove(4);
					clock.remove(9);
				}
				clock.tick(seat -> true).forEach(event -> log.add(event.toString()));
			}
			assertEquals(List.of(3, 5, 2), clock.counted(), "left at " + leaves);
			assertEquals(List.of(3, 5, 2), clock.order());
			assertEquals(List.of("Moving[index=1, seatId=5]", "Locked[seatId=5, counted=true]", "Moving[index=2, seatId=2]",
				"Locked[seatId=2, counted=true]", "Finished[]"), log.subList(log.size() - 5, log.size()), "left at " + leaves);
		}
	}

	@Test
	void theTimingCanChangeWhileTheClockRunsFromTheNextMoveOrStop() {
		VoteClock clock = new VoteClock(List.of(3, 4, 2), 6, 4, 0);
		List<String> log = new ArrayList<>();
		for (int tick = 0; !clock.isFinished(); tick++) {
			if (tick == 3) {
				clock.setTiming(2, 10); // half way to the first voter: this move still takes 6
			}
			for (VoteClock.Event e : clock.tick(s -> false)) {
				log.add(tick + " " + e);
			}
		}
		assertEquals(List.of(
			"0 Moving[index=0, seatId=3]",
			"6 Locked[seatId=3, counted=false]",
			"16 Moving[index=1, seatId=4]",
			"18 Locked[seatId=4, counted=false]",
			"28 Moving[index=2, seatId=2]",
			"30 Locked[seatId=2, counted=false]",
			"40 Finished[]"), log);
	}

	@Test
	void withNoStopTheHandMovesStraightOn() {
		VoteClock clock = new VoteClock(List.of(3, 2), 5, 0, 0);
		List<String> log = run(clock, Set.of());
		assertEquals(List.of("0 Moving[index=0, seatId=3]", "5 Locked[seatId=3, counted=false]", "5 Moving[index=1, seatId=2]",
			"10 Locked[seatId=2, counted=false]", "10 Finished[]"), log);
	}

	@Test
	void theHandStartsAtTheNomineeAndMovesOneSeatAtATime() {
		VoteClock clock = new VoteClock(List.of(3, 4, 2), 3, 2, 1);
		assertEquals(2, clock.fromSeat());
		assertEquals(2, clock.toSeat(), "during the countdown the hand rests on the nominee");
		for (int i = 0; i <= 20; i++) {
			clock.tick(s -> false);
		}
		assertEquals(0, clock.countdownLeft());
		assertEquals(2, clock.fromSeat());
		assertEquals(3, clock.toSeat());
		for (int i = 0; i < 5; i++) {
			clock.tick(s -> false);
		}
		assertEquals(3, clock.fromSeat());
		assertEquals(4, clock.toSeat());
	}

	@Test
	void aHandRaisedBeforeTheClockArrivesCountsAndOneRaisedLaterDoesNot() {
		VoteClock clock = new VoteClock(List.of(3, 4, 2), 2, 2, 0);
		List<Integer> raised = new ArrayList<>();
		List<VoteClock.Event> all = new ArrayList<>();
		for (int tick = 0; !clock.isFinished(); tick++) {
			if (tick == 6) {
				raised.add(3); // too late: the hand reached seat 3 at tick 2
				raised.add(4); // in time: the hand reaches seat 4 at tick 6
			}
			all.addAll(clock.tick(raised::contains));
		}
		assertEquals(List.of(4), clock.counted());
		assertTrue(all.contains(new VoteClock.Event.Locked(3, false)));
	}

	@Test
	void lockedHandsCantChange() {
		Game game = TestRoles.dayOne(5);
		game.nominate(1, 2);
		game.setHand(3, true);
		assertTrue(game.lockHand(3));
		GameRuleException e = assertThrows(GameRuleException.class, () -> game.setHand(3, false));
		assertTrue(e.getMessage().contains("locked in"));
		assertFalse(game.lockHand(4));
		assertThrows(GameRuleException.class, () -> game.setHand(4, true));
		game.setHand(5, true);
		assertEquals(2, game.closeVote().votes());
	}
}
