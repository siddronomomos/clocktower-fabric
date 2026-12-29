package dev.clocktower.server;

import static dev.clocktower.server.UiSamples.write;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.snapshot.Snapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The samples of the card screens, for the same screenshot run as {@link UiSamples}: the message the Storyteller puts
 * together, a player's own night cards, the copy of the Grimoire from both sides, and the table to pick a player at. They
 * are the cases with the least room: long names, many things in a message, a player with a sign or a card of their own.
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

	/** The players with more to read, or more signs, than the others; and a night in which much is said. */
	@Test
	void writeTheOnesWithMoreOnTheirScreen() throws IOException {
		SeatedGame t = SeatedGame.of("snv", "snakecharmer", "witch", "clockmaker", "fanggu", "dreamer", "mutant", "oracle");
		t.act(new Action.AddToken(1, "Poisoned", "poisoner"));
		t.turnTo(t.step(1));
		write("b0-storyteller-cards-nightcard.json", t.chat(), t.host().id());

		t = SeatedGame.of("tb", "shugenja", "poisoner", "washerwoman", "imp", "empath");
		t.turnTo(t.step(1));
		write("b1-storyteller-cards-nightcard.json", t.chat(), t.host().id());

		for (int i = 0; i < 4; i++) {
			t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
			t.controller().handleAction(t.players().getFirst(), new Action.Answer(List.of(Action.CardItem.player(2), Action.CardItem.player(i + 2))));
			t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.THIS_PLAYER_IS, Action.CardItem.player(i + 2), Action.CardItem.character("fortuneteller"))));
			t.controller().handleAction(t.players().getFirst(), new Action.Answer(List.of(Action.CardItem.word("Got it"))));
		}
		write("b2-player-cards-mycards.json", t.chat(), t.players().getFirst().id());
		write("b3-storyteller-cards-nightcard-exchange.json", t.chat(), t.host().id());
	}

	/** A script that gives one of its characters a card and an answer of its own, as long as they may be. */
	@Test
	void writeAScriptsOwnCards(@TempDir Path config) throws IOException {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/own.json"), """
			[{"id": "_meta", "name": "Own cards"},
			 {"id": "savant", "name": "Savant", "team": "townsfolk", "ability": "Each day, visit the Storyteller to learn 2 things.",
			  "firstNight": 40, "firstNightReminder": "Tell them.",
			  "special": [{"type": "signal", "name": "card", "value": "One of these two is true and the other one is not"},
			   {"type": "signal", "name": "card", "value": "Come back tomorrow"},
			   {"type": "signal", "name": "player", "value": "I would rather hear about it when the day is over"}]},
			 "chef", "empath", "saint", "poisoner", "imp"]""");
		SeatedGame t = SeatedGame.of(ServerData.load(config), "own", "savant", "poisoner", "chef", "imp", "empath");
		t.turnTo(t.step(1));
		assertEquals(2, t.state().seats().getFirst().specialCards().size());
		write("b4-storyteller-cards-nightcard.json", t.chat(), t.host().id());
		t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.USE_YOUR_ABILITY)));
		t.act(Action.SendMessage.to(1, new Action.Card(t.state().seats().getFirst().specialCards().getFirst().card(),
			List.of(Action.CardItem.word("The Imp is beside you"), Action.CardItem.word("Nobody is poisoned")))));
		write("b5-player-cards-mycards.json", t.chat(), t.players().getFirst().id());
	}

	/** The Grimoire on its way to a poisoned Spy, with a Magician in it, and three reminder tokens beside one player. */
	@Test
	void writeTheCopyOfTheGrimoire() throws IOException {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "spy", "magician", "imp", "empath", "butler", "saint", "poisoner");
		t.act(new Action.Bluffs(List.of("fortuneteller", "ravenkeeper", "virgin")));
		t.act(new Action.AddToken(1, "Townsfolk", "washerwoman"));
		t.act(new Action.AddToken(1, "Wrong", "washerwoman"));
		t.act(new Action.AddToken(1, "Master", "butler"));
		t.act(new Action.AddToken(2, "Poisoned", "poisoner"));
		t.act(new Action.AddToken(5, "said they're the Chef", null));
		t.turnTo(t.step(2));
		write("c0-storyteller-cards-spy-step.json", t.chat(), t.host().id());
		write("c1-storyteller-cards-copy.json", t.chat(), t.host().id());
		write("c2-storyteller-cards-copy-folded.json", t.chat(), t.host().id());
		write("c3-storyteller-cards-nightcard.json", t.chat(), t.host().id());
		t.act(Action.SendMessage.to(2, Action.Card.of(InfoCard.GRIMOIRE), Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		Actor spy = t.players().get(1);
		write("c4-player-cards-showngrimoire.json", t.chat(), spy.id());
		write("c5-player-cards-mycards.json", t.chat(), spy.id());
		Snapshot own = t.chat().lastState(spy.id());
		t.controller().handleAction(spy, new Action.CopyToMyGrimoire(own.nightMessages().getFirst().id()));
		write("c6-player-cards-closed.json", t.chat(), spy.id());
		assertEquals(7, t.chat().lastState(spy.id()).guesses().size(), "everyone's character but their own");

		// The Widow's step is the Storyteller's to run: the Grimoire is one of its buttons.
		t = SeatedGame.of("tb", "washerwoman", "widow", "chef", "imp", "empath", "butler", "saint");
		t.turnTo(t.step(2));
		write("c7-storyteller-cards-widow-step.json", t.chat(), t.host().id());
	}
}
