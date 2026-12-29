package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.snapshot.Snapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a few characters bring to the game's own tools, from the Storyteller's screen to everyone's: tokens everyone sees. */
class SpecialFeaturesTest {
	private SeatedGame t;

	@BeforeEach
	void aSquare() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "monk", "saint");
	}

	// ------------------------------------------------------------ the hat

	/** The Loric of the script that is put away takes the hat along. */
	@Test
	void anotherScriptTakesTheTokensOfTheOldOnesNpcsAway(@TempDir Path dir) throws Exception {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts/ug.json"), "[{\"id\": \"_meta\", \"name\": \"Ug\"}, \"chef\", \"imp\", \"godofug\"]");
		t = SeatedGame.inSetup(ServerData.load(dir), "ug", 5);
		t.act(new Action.AddToken(2, "Hat", "godofug"));
		t.act(new Action.AddToken(2, "A note", ""));
		t.act(new Action.UseScript("tb"));
		assertEquals(List.of("A note"), t.seat(2).tokens().stream().map(Snapshot.Token::label).toList());
	}

	/** The number of a token everyone sees says nothing of how many were laid before it. */
	@Test
	void aPublicTokensNumberTellsThePlayersNothing() {
		t.act(new Action.AddToken(1, "Poisoned", "poisoner"));
		t.act(new Action.AddToken(5, "Safe", "monk"));
		t.act(new Action.AddToken(3, "Hat", "godofug"));
		assertEquals(List.of(new Snapshot.Token(1, "Hat", 3, true, "godofug")), ((Snapshot.Player) t.stateOf(2)).publicTokens());
		assertEquals(3, t.seat(3).tokens().getFirst().id(), "the Storyteller's is the game's own");
	}
}
