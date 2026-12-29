package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The samples of what a few characters bring to the game's own tools, for the same screenshot run as {@link UiSamples}:
 * votes that count for more or less than one, the box of characters with some in it more than once or dealt to nobody, a
 * token everyone sees, and players who turn out to be another character than they held.
 */
class SpecialUiSamples {
	@Test
	void writeAVoteThatDoesntCountOneByOne() throws IOException {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "monk", "saint", "slayer", "mayor");
		t.act(new Action.AddFabled("godofug"));
		t.act(new Action.AddFabled("ferryman"));
		t.act(new Action.AddToken(5, "Negative Vote", "thief"));
		t.act(new Action.AddToken(6, "3 Votes", "bureaucrat"));
		t.act(new Action.AddToken(8, "Hat", "godofug"));
		t.next();
		t.act(new Action.Kill(2, true));
		t.act(new Action.TakeGhostVote(2));
		t.act(new Action.Nominate(3, 4));
		for (int voter : new int[] {5, 6, 7, 8, 1}) {
			t.controller().vote(t.players().get(voter - 1), true);
		}
		t.act(new Action.StartClock(true));
		t.ticks(4 * t.controller().settings().vote().ticksPerPlayer() + 1);
		assertEquals(List.of(-1, 2, 3, 5), List.copyOf(t.state().voteCounts().values()));
		write("d1-storyteller-specials-vote-clock-closed.json", t.chat(), t.host().id());
		write("d2-player-specials-vote-clock.json", t.chat(), t.player(1));
		t.ticks(400);
		write("d3-storyteller-specials-counted-cog.json", t.chat(), t.host().id());
		write("d4-player-specials-counted-npcs-closed.json", t.chat(), t.player(9));
	}

	@Test
	void writeTheBoxWithDoubles(@TempDir Path config) throws IOException {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/odd-ones.json"), """
			[{"id": "_meta", "name": "Odd ones"}, "washerwoman", "chef", "empath", "monk", "mayor", "slayer", "soldier", "virgin", "ravenkeeper",
			 "librarian", "investigator", "villageidiot", "atheist", "butler", "saint", "drunk", "poisoner", "spy", "marionette", "imp", "legion",
			 "lilmonsta"]""");
		SeatedGame t = SeatedGame.inSetup(ServerData.load(config), "oddones", 12);
		t.act(new Action.DealChosen(List.of("villageidiot", "villageidiot", "villageidiot", "chef", "empath", "monk", "mayor", "slayer", "butler",
			"drunk", "poisoner", "spy", "marionette", "lilmonsta", "soldier")));
		assertEquals(List.of(), t.errors());
		write("d0-storyteller-specials-charpick.json", t.chat(), t.host().id());
	}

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
