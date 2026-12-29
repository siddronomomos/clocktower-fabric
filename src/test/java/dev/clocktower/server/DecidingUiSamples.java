package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The samples of what the town decides together besides an ordinary vote, for the same screenshot run as {@link UiSamples}:
 * who lives through an explosion, players pointing at players, and a secret vote.
 */
class DecidingUiSamples {
	/** Nine players on the first day, one of them dead; the Boomdandy is in seat 5, the Imp in seat 7. */
	private static SeatedGame aDay() {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "sailor", "chef", "monk", "boomdandy", "empath", "imp", "slayer", "poisoner");
		t.next();
		t.act(new Action.Kill(4, true));
		return t;
	}

	private static void point(SeatedGame t, int from, Integer at) {
		t.controller().handleAction(t.players().get(from - 1), new Action.Point(at));
	}

	@Test
	void writeTheExplosionAndThePointing() throws IOException {
		SeatedGame t = aDay();
		t.act(new Action.Execute(5, false, null));
		assertEquals("Explode", t.state().suggestions().getFirst().toCome().button());
		write("e1-storyteller-deciding-explosion.json", t.chat(), t.host().id());
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id(), List.of(1, 7, 8)));
		write("e1b-storyteller-deciding-explosion-warned.json", t.chat(), t.host().id());
		t.act(new Action.Confirm(t.state().warning().id()));
		assertEquals(List.of(), t.errors());
		write("e2-storyteller-deciding-exploded.json", t.chat(), t.host().id());
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id()));
		point(t, 1, 7);
		point(t, 2, 7);
		point(t, 3, 8);
		point(t, 5, 1);
		point(t, 6, 7);
		point(t, 7, 8);
		write("e3-storyteller-deciding-pointing-closed.json", t.chat(), t.host().id());
		write("e4-player-deciding-pointing-closed.json", t.chat(), t.player(3));
		t.act(new Action.CountDownPointing());
		t.ticks(60);
		write("e5-storyteller-deciding-countdown-closed.json", t.chat(), t.host().id());
		t.act(new Action.FreezePointing());
		assertEquals(List.of(), t.errors());
		assertEquals("Grumm dies", t.state().pointing().outcome().button());
		write("e6-storyteller-deciding-frozen-closed.json", t.chat(), t.host().id());
		write("e7-player-deciding-frozen.json", t.chat(), t.player(8));
	}

	@Test
	void writeAContest() throws IOException {
		SeatedGame t = aDay();
		t.act(new Action.AddFabled("fiddler"));
		write("e8-storyteller-deciding-npcs-choosetwo.json", t.chat(), t.host().id());
		t.act(new Action.StartPointing("fiddler", List.of(7, 2)));
		point(t, 1, 7);
		point(t, 3, 2);
		point(t, 8, 7);
		write("e9-storyteller-deciding-contest-closed.json", t.chat(), t.host().id());
		write("f0-player-deciding-contest-closed.json", t.chat(), t.player(6));
	}

	@Test
	void writeASecretVote() throws IOException {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "organgrinder", "chef", "monk", "imp", "empath", "slayer", "poisoner", "mayor");
		t.next();
		t.act(new Action.Kill(4, true));
		t.act(new Action.Kill(8, true));
		t.act(new Action.TakeGhostVote(8));
		t.act(new Action.Nominate(1, 5));
		for (int voter : new int[] {2, 4, 6}) {
			t.controller().vote(t.players().get(voter - 1), true);
		}
		write("f5-storyteller-deciding-secret.json", t.chat(), t.host().id());
		write("f6-player-deciding-secret.json", t.chat(), t.player(2));
		t.act(new Action.StartClock(true));
		t.ticks(3);
		write("f7-player-deciding-dark-up.json", t.chat(), t.player(2));
		write("f8-player-deciding-dark-down.json", t.chat(), t.player(3));
		write("f9-player-deciding-dark-dead.json", t.chat(), t.player(4));
		write("g0-player-deciding-dark-novote.json", t.chat(), t.player(8));
		t.ticks(4 * t.controller().settings().vote().ticksPerPlayer());
		write("g1-player-deciding-dark-passed.json", t.chat(), t.player(6));
		t.ticks(600);
		assertTrue(t.state().vote() == null, "the clock has gone round");
		for (int voter : new int[] {1, 2, 3, 6, 7}) {
			assertFalse(t.stateOf(voter).markIsSecret());
		}
		t.act(new Action.Nominate(2, 7));
		for (int voter : new int[] {1, 2, 3, 6, 7, 9}) {
			t.controller().vote(t.players().get(voter - 1), true);
		}
		t.act(new Action.CloseVote());
		assertEquals(7, t.state().aboutToDie());
		assertTrue(t.state().markIsSecret());
		write("g2-storyteller-deciding-secret-mark-closed.json", t.chat(), t.host().id());
		write("g3-player-deciding-secret-mark-closed.json", t.chat(), t.player(1));
	}
}
