package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/**
 * The samples of what a few characters bring to the game's own tools, for the same screenshot run as {@link UiSamples}:
 * players who turn out to be another character than they held.
 */
class SpecialUiSamples {
	/** The Drunk, the Marionette and the Philosopher held another character: it is on their token as the smaller one. */
	@Test
	void writeWhoTheyTurnOutToBe() throws IOException {
		SeatedGame t = SeatedGame.of("tb", "chef", "poisoner", "dreamer", "imp", "empath", "washerwoman", "saint");
		t.act(new Action.AddToken(1, "Is The Drunk", "drunk"));
		t.act(new Action.AddToken(3, "Is The Philosopher", "philosopher"));
		t.act(new Action.AddToken(5, "Is The Marionette", "marionette"));
		t.next();
		t.controller().declareWinner(t.host(), "good", null);
		t.act(new Action.RevealAll());
		t.ticks(400);
		assertEquals("drunk", t.stateOf(2).seats().getFirst().revealed().character().id());
		write("d5-storyteller-specials-reveal.json", t.chat(), t.host().id());
		write("d6-player-specials-reveal.json", t.chat(), t.player(2));
	}
}
