package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.Game;
import dev.clocktower.core.Message;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The tokens everyone sees (the God of Ug's hat). */
class VotesAndTokensTest {
	/** Seven players and a Bureaucrat in seat 8, on the first day. */
	private final Table t = withATraveller("bureaucrat");

	private static Table withATraveller(String character) {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "monk", "poisoner", "imp");
		t.game().addTraveller("uuid-8", "P8", Table.role(character), Team.GOOD);
		return t.start().next();
	}

	private List<String> said() {
		return t.game().drainOutbox().stream().map(Message::text).toList();
	}

	// ------------------------------------------------------------ the hat

	@Test
	void theHatIsSeenByEveryoneWhereverItGoes() {
		said();
		ReminderToken hat = t.put("godofug", "Hat", 2);
		assertTrue(hat.isPublic());
		assertEquals(List.of("The Storyteller places a \"Hat\" token by P2."), said());
		t.game().moveReminder(hat.id(), 5);
		assertEquals(List.of("The Storyteller places a \"Hat\" token by P5."), said());
		t.game().moveReminder(hat.id(), 5);
		assertEquals(List.of(), said(), "it hasn't gone anywhere");
		ReminderToken mine = t.put("poisoner", "Poisoned", 1);
		t.game().moveReminder(mine.id(), 4);
		assertFalse(mine.isPublic());
		assertEquals(List.of(), said(), "nothing is said of any other");
	}

	@Test
	void aHatPutDownBeforeTheGameIsToldOfAsItBegins() {
		Game game = Table.amongAll("chef", "empath", "washerwoman", "poisoner", "imp").game();
		assertTrue(game.placeReminder("godofug", "Hat", 1, TokenEffect.NONE).isPublic());
		game.placeReminder("poisoner", "Poisoned", 2, TokenEffect.NONE);
		assertEquals(List.of(), game.drainOutbox());
		game.start();
		assertEquals(List.of("The game begins. Night 1 falls.", "The Storyteller places a \"Hat\" token by P1."),
			game.drainOutbox().stream().filter(message -> message.audience().equals(Audience.everyone())).map(Message::text).toList());
	}
}
