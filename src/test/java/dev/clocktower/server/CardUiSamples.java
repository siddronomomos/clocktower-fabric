package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The samples of the card screens, for the same screenshot run as {@link UiSamples}: the message the Storyteller puts
 * together, a player's own night cards, and the table to pick a player at. They are the cases with the least room: long
 * names, many things in a message.
 */
class CardUiSamples {
	/** Demon info at its longest, and the step it is at; the same players to pick from. */
	@Test
	void writeWhatEvilLearns() throws IOException {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "chef", "imp", "baron", "magician", "empath", "saint", "butler", "monk", "slayer", "soldier");
		t.act(new Action.Bluffs(List.of("fortuneteller", "ravenkeeper", "virgin")));
		t.turnTo(t.step(NightStep.Kind.DEMON_INFO));
		write("a0-storyteller-cards-demon-info.json", t.chat(), t.host().id());
		write("a1-storyteller-cards-nightcard-begun.json", t.chat(), t.host().id());
		write("a2-storyteller-cards-nightcard-many.json", t.chat(), t.host().id());
		write("a3-storyteller-cards-choose.json", t.chat(), t.host().id());
		write("a4-storyteller-cards-choose-several.json", t.chat(), t.host().id());

		// Without the Magician, and with a Marionette: three cards in one message to the Demon.
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "chef", "imp", "baron", "mayor", "empath", "saint", "butler", "monk", "slayer", "soldier");
		t.act(new Action.AddToken(7, "Is The Marionette", "marionette"));
		t.act(new Action.Bluffs(List.of("fortuneteller", "ravenkeeper", "virgin")));
		t.act(new Action.DemonInfo());
		write("a5-player-cards-mycards.json", t.chat(), t.players().get(4).id());
		write("a6-player-cards-choose.json", t.chat(), t.players().get(4).id());
		t.act(new Action.MinionInfo());
		write("a7-player-cards-mycards.json", t.chat(), t.players().get(1).id());
		assertEquals(3, t.chat().lastState(t.players().get(4).id()).nightMessages().getFirst().cards().size());
	}

	/** A player with more to read than the others, and a night in which much is said. */
	@Test
	void writeTheOnesWithMoreOnTheirScreen() throws IOException {
		SeatedGame t = SeatedGame.of("snv", "snakecharmer", "witch", "clockmaker", "fanggu", "dreamer", "mutant", "oracle");
		t.act(new Action.AddToken(1, "Poisoned", "poisoner"));
		t.turnTo(t.step(1));
		write("b0-storyteller-cards-nightcard.json", t.chat(), t.host().id());

		t = SeatedGame.of("tb", "shugenja", "poisoner", "washerwoman", "imp", "empath");
		for (int i = 0; i < 4; i++) {
			t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
			t.controller().handleAction(t.players().getFirst(), new Action.Answer(List.of(Action.CardItem.player(2), Action.CardItem.player(i + 2))));
			t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.THIS_PLAYER_IS, Action.CardItem.player(i + 2), Action.CardItem.character("fortuneteller"))));
			t.controller().handleAction(t.players().getFirst(), new Action.Answer(List.of(Action.CardItem.word("Got it"))));
		}
		write("b2-player-cards-mycards.json", t.chat(), t.players().getFirst().id());
		write("b3-storyteller-cards-nightcard-exchange.json", t.chat(), t.host().id());
	}
}
