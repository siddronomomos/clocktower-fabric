package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * The samples of what the town decides together besides an ordinary vote, for the same screenshot run as {@link UiSamples}:
 * a secret vote.
 */
class DecidingUiSamples {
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
