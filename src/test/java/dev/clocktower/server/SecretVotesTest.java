package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Votes with an Organ Grinder at work: whatever hands go up, nobody but their own player and the Storyteller can tell, from
 * the chat, their screens, the boss bar, the square or a sound.
 */
class SecretVotesTest {
	/** A stage with no world that notes what it was shown, and who heard what. */
	private static final class Watched extends EmptyStage {
		private final List<View> square = new ArrayList<>();
		private final List<Sound> players = new ArrayList<>();
		private final List<Sound> storyteller = new ArrayList<>();
		private UUID host;

		@Override
		public void show(View view) {
			square.add(view);
		}

		@Override
		public void sound(UUID player, Sound sound) {
			(player.equals(host) ? storyteller : players).add(sound);
		}
	}

	private Watched stage;
	private SeatedGame t;

	/** Seven players on the first day, the Organ Grinder in seat 6; seat 2 is dead. */
	private void aDay(double pause) {
		stage = new Watched();
		t = SeatedGame.of("tb", "chef", "empath", "washerwoman", "librarian", "monk", "organgrinder", "imp");
		stage.host = t.host().id();
		t.controller().attachStage(stage);
		t.act(new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(0.2, pause, 1.0))));
		t.next();
		t.act(new Action.Kill(2, true));
		stage.square.clear();
		t.chat().clear();
	}

	private void hands(boolean up, int... seats) {
		for (int seat : seats) {
			t.controller().handleAction(t.players().get(seat - 1), new Action.Vote(up));
		}
	}

	private Snapshot.Vote vote(int seat) {
		return ((Snapshot.Player) t.stateOf(seat)).vote();
	}

	private List<String> lines(int seat) {
		return t.chat().texts(t.player(seat));
	}

	/** All that seats 1 and 7, who don't vote, could tell of a vote with these hands up: from the nomination until it is long over. */
	private List<String> seenByTheOthers(double pause, int... up) {
		aDay(pause);
		List<String> seen = new ArrayList<>();
		t.act(new Action.Nominate(1, 7));
		hands(true, up);
		t.act(new Action.StartClock(false));
		for (int i = 0; i < 200; i++) {
			t.ticks(1);
			seen.add(String.valueOf(t.controller().timerBar()));
		}
		assertNull(t.state().vote(), "it is over");
		t.act(new Action.GiveGhostVotes());
		for (int seat : new int[] {1, 7}) {
			t.chat().lines(t.player(seat)).forEach(line -> seen.add(line.toString()));
			t.chat().states(t.player(seat)).forEach(state -> seen.add(SnapshotJson.write(state).replaceAll("\"[0-9a-f-]{36}\"", "\"someone\"")));
		}
		stage.square.forEach(view -> seen.add(view.toString().replaceAll("player=[0-9a-f-]+", "")));
		stage.players.forEach(sound -> seen.add(sound.toString()));
		return seen;
	}

	@Test
	void whateverHandsGoUpTheOthersSeeTheSame() {
		for (double pause : new double[] {0.2, 0}) {
			assertEquals(seenByTheOthers(pause), seenByTheOthers(pause, 2, 3, 4, 5, 6), "a pause of " + pause);
			assertEquals(7, t.state().aboutToDie(), "and it did come to something");
		}
	}

	@Test
	void whatAVoterAndTheStorytellerAreTold() {
		aDay(0.2);
		t.act(new Action.Nominate(1, 3));
		assertTrue(vote(3).secret());
		assertEquals("Organ Grinder", t.state().vote().hiddenBy());
		assertNull(vote(3).hiddenBy());
		t.chat().clear();
		hands(true, 2);
		assertEquals(List.of("Your hand is up.", "You are dead: this is your one vote. It is spent if your hand is up when the clock reaches you."), lines(2));
		hands(true, 3);
		hands(false, 3);
		assertEquals(List.of("Your hand is up.", "Your hand is down."), lines(3));
		assertTrue(vote(2).myHand());
		assertEquals(List.of(), vote(2).hands(), "not in the list of hands: that is everyone's");
		assertEquals(List.of(2), t.state().vote().hands());
		assertTrue(t.chat().texts(t.host().id()).contains("TheOneAndOnly raises their hand."));
		hands(true, 4, 5, 6);
		t.act(new Action.StartClock(false));
		assertNull(t.state().vote().hiddenBy(), "the clock has started: it stays as it is");
		t.act(new Action.SetVoteSecret(false));
		assertEquals("The vote is being counted already.", t.errors().getLast());
		t.ticks(200);
		assertEquals("The vote is over. Who is about to die is secret until dusk.", lines(1).getLast());
		assertTrue(t.chat().received(t.host().id(), "Papa received 4 votes (3 needed). Papa is about to die."));
		// The numbers stay in the Storyteller's grimoire, and are nobody else's.
		assertEquals(Map.of(4, 1, 5, 2, 6, 3, 2, 4), t.state().voteCounts());
		assertEquals(Map.of(), ((Snapshot.Player) t.stateOf(3)).voteCounts());
		assertTrue(stage.storyteller.contains(Stage.Sound.VOTE_COUNTED));
		assertEquals(List.of(), stage.players.stream().filter(sound -> sound != Stage.Sound.NOMINATION).toList());
		// Whoever has spent their ghost vote sees that it is gone; the others see it go at dusk.
		assertFalse(t.stateOf(2).seats().get(1).ghost());
		assertTrue(t.stateOf(3).seats().get(1).ghost());
		assertFalse(t.seat(2).ghost());
		t.next();
		assertFalse(t.stateOf(3).seats().get(1).ghost());
	}

	@Test
	void theBarSaysNothingOfTheCount() {
		aDay(0.2);
		t.act(new Action.Nominate(1, 7));
		hands(true, 3, 4);
		t.act(new Action.StartClock(false));
		assertEquals("Secret vote on Grumm in 1", t.controller().timerBar().title());
		t.ticks(60);
		assertEquals("Secret vote on Grumm", t.controller().timerBar().title());
		assertTrue(stage.square.getLast().clock().secret());
		assertEquals(0, stage.square.getLast().clock().counted());
	}

	/** Switched by the Storyteller, it is a vote like any other, and the hands go up again. */
	@Test
	void theStorytellerSwitchesIt() {
		aDay(0.2);
		t.act(new Action.Nominate(1, 7));
		hands(true, 3);
		t.act(new Action.SetVoteSecret(false));
		assertFalse(vote(1).secret());
		assertEquals(List.of(), vote(1).hands());
		assertEquals("The vote is open now: raise your hands again.", lines(1).getLast());
		hands(true, 3);
		assertEquals(List.of(3), vote(1).hands());
		assertEquals("Papa raises their hand.", lines(1).getLast());
		assertEquals("Organ Grinder", t.state().vote().hiddenBy(), "and back again, if they like");
	}

	/** In the night nobody is to know who is awake: a hand up is for the Storyteller alone. */
	@Test
	void aHandUpInTheNightIsTheStorytellersToSee() {
		aDay(0.2);
		t.next();
		stage.square.clear();
		t.controller().toggleHand(t.players().get(2));
		assertTrue(((Snapshot.StorytellerSeat) t.seat(3)).hand());
		assertTrue(stage.square.stream().flatMap(view -> view.seats().stream()).noneMatch(Stage.SeatView::handRaised));
	}
}
