package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A message put together a click at a time, and what the Storyteller's grimoire fills in on its cards. */
class DraftTest {
	private static final Shown YES = Shown.word("Yes");
	private static final Shown KAT = Shown.player(3, "Kat");

	private static Draft card(Draft draft, InfoCard card, Shown... filledIn) {
		return draft.withCard(NightCard.of(card, List.of(filledIn)));
	}

	@Test
	void whatIsPickedGoesOnTheLastCard() {
		Draft draft = card(card(Draft.EMPTY, InfoCard.THIS_IS_THE_DEMON).with(KAT), InfoCard.NOT_IN_PLAY).with(YES);
		assertEquals(List.of(new NightCard("this_is_the_demon", "This is the Demon", List.of(KAT)),
			new NightCard("not_in_play", "These characters are not in play", List.of(YES))), draft.cards());
	}

	/** A sign picked before any card is on the first one, after what the grimoire fills in for it. */
	@Test
	void theFirstCardTakesWhatWasPickedBeforeIt() {
		Draft loose = Draft.EMPTY.with(YES).with(KAT);
		assertEquals(List.of(new NightCard("", "", List.of(YES, KAT))), loose.cards());
		Shown good = Shown.word("Good");
		assertEquals(List.of(new NightCard("you_are", "You are", List.of(good, YES, KAT))), card(loose, InfoCard.YOU_ARE, good).cards());
	}

	@Test
	void aCardTakenOutTakesAllThatIsOnIt() {
		Draft draft = card(card(Draft.EMPTY, InfoCard.THIS_IS_THE_DEMON).with(KAT), InfoCard.NOT_IN_PLAY).with(YES);
		assertEquals(1, draft.indexOf("not_in_play"));
		assertEquals(List.of("not_in_play"), draft.withoutCard(0).cards().stream().map(NightCard::card).toList());
		assertFalse(draft.withoutCard(0).has("this_is_the_demon"));
		// One thing taken off a card leaves the card; the last of what is on none leaves nothing.
		assertEquals(List.of(), draft.without(0, 0).cards().getFirst().items());
		assertTrue(Draft.EMPTY.with(YES).without(0, 0).isEmpty());
	}

	@Test
	void itIsSentCardByCardAndAnsweredAsOneRow() {
		Draft draft = card(Draft.EMPTY.with(YES), InfoCard.THIS_PLAYER_IS).with(KAT);
		assertEquals(new Action.SendMessage(List.of(2, 5), List.of(new Action.Card("this_player_is", List.of(Action.CardItem.word("Yes"),
			Action.CardItem.player(3)))), null), draft.toSend(List.of(2, 5)));
		assertEquals(List.of(Action.CardItem.word("Yes"), Action.CardItem.player(3)), draft.toAnswer());
	}

	private static List<String> filledIn(Table t, InfoCard card, Integer... seats) {
		return Draft.filledIn(t.state(), List.of(seats), card).stream().map(Shown::label).toList();
	}

	@Test
	void theGrimoireFillsInWhatWhoeverGetsItIsToLearn() {
		Table t = Nights.seated("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "magician", "saint");
		t.act(new Action.Bluffs(List.of("monk", "chef", "mayor")));
		assertEquals(List.of("jeb_", "ABCDEFGHIJKLMNOP"), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 2), "the Magician too");
		assertEquals(List.of("jeb_", "ABCDEFGHIJKLMNOP"), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 2, 3));
		assertEquals(List.of("TheOneAndOnly", "Papa", "ABCDEFGHIJKLMNOP"), filledIn(t, InfoCard.THESE_ARE_YOUR_MINIONS, 4));
		assertEquals(List.of("Monk", "Chef", "Mayor"), filledIn(t, InfoCard.NOT_IN_PLAY, 4));
		assertEquals(List.of("Monk", "Chef", "Mayor"), filledIn(t, InfoCard.NOT_IN_PLAY, 5), "whoever it is shown to");
		assertEquals(List.of(), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 5), "nobody else learns the Demon by a slip");
		assertEquals(List.of(), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 2, 5));
		assertEquals(List.of(), filledIn(t, InfoCard.THESE_ARE_YOUR_MINIONS, 2));
		assertEquals(List.of("Good", "Empath"), filledIn(t, InfoCard.YOU_ARE, 5));
		assertEquals(List.of(), filledIn(t, InfoCard.YOU_ARE, 5, 7), "nobody is two players");
		assertEquals(List.of(), filledIn(t, InfoCard.MAKE_A_CHOICE, 5));
	}

	/** Of Legion there are many: each is shown the others. */
	@Test
	void legionLearnWhoTheOthersAre() {
		Table t = Nights.seated("tb", "legion", "chef", "legion", "legion", "empath");
		assertEquals(List.of("Notch", "Papa", "jeb_"), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 1, 4));
		assertEquals(List.of(), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 1, 2));
	}

	/** By the rules they learn who the Demon is as they join; and no more than that. */
	@Test
	void anEvilTravellerLearnsWhoTheDemonIs() {
		Table t = Nights.seven();
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Tess", "thief", "evil");
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Uma", "scapegoat", "good");
		assertEquals(1, filledIn(t, InfoCard.THIS_IS_THE_DEMON, 8).size());
		assertEquals(List.of(), filledIn(t, InfoCard.THE_OTHER_MINIONS, 8));
		assertEquals(List.of(), filledIn(t, InfoCard.THIS_IS_THE_DEMON, 9));
	}

	@Test
	void theMarionetteIsNoMoreThanTheyThinkTheyAre() {
		Table t = Nights.seven();
		List<String> before = filledIn(t, InfoCard.YOU_ARE, 5);
		t.act(new Action.AddToken(5, "Is the Marionette", "marionette"));
		assertEquals(Team.EVIL, t.state().seats().get(4).team());
		assertEquals(before, filledIn(t, InfoCard.YOU_ARE, 5));
		assertEquals("Good", before.getFirst());
	}

	@Test
	void whatWasFilledInForOnePlayerIsFilledInAnewForAnother() {
		Table t = Nights.seated("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "chef", "saint");
		Snapshot own = t.state();
		Draft draft = card(Draft.EMPTY, InfoCard.YOU_ARE, Draft.filledIn(own, List.of(5), InfoCard.YOU_ARE).toArray(Shown[]::new));
		assertEquals("You are: Good, Empath", draft.cards().getFirst().words());
		assertEquals("You are: Good, Chef", draft.sentTo(own, List.of(5), List.of(6)).cards().getFirst().words());
		assertEquals("You are", draft.sentTo(own, List.of(5), List.of(5, 6)).cards().getFirst().words(), "nobody is two players");
		assertEquals("You are: Good, Empath, Yes", draft.with(YES).sentTo(own, List.of(5), List.of(6)).cards().getFirst().words(),
			"what the Storyteller put there stays");
		Draft demon = card(Draft.EMPTY, InfoCard.THIS_IS_THE_DEMON, Draft.filledIn(own, List.of(2), InfoCard.THIS_IS_THE_DEMON).toArray(Shown[]::new));
		assertEquals("This is the Demon: jeb_", demon.cards().getFirst().words());
		assertEquals("This is the Demon", demon.sentTo(own, List.of(2), List.of(1)).cards().getFirst().words());
	}

	/** The copy goes with its card: out of the message it is forgotten, and so it is where not everyone looks at it. */
	@Test
	void theGrimoireStaysWithItsCard() {
		Table t = Nights.seated("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "widow", "saint");
		Snapshot own = t.state();
		Snapshot.GrimoireCopy copy = GrimoireCopies.of(own);
		Draft draft = card(Draft.EMPTY, InfoCard.MAKE_A_CHOICE).withGrimoire(copy);
		assertEquals(List.of("make_a_choice", "grimoire"), draft.cards().stream().map(NightCard::card).toList());
		assertEquals(draft, draft.withGrimoire(copy), "once");
		assertNotNull(draft.with(YES).toSend(List.of(3)).grimoire());
		assertNull(draft.withoutCard(1).withGrimoire(null).grimoire());
		assertNull(draft.withoutCard(1).grimoire());
		assertSame(copy, draft.sentTo(own, List.of(3), List.of(3, 6)).grimoire(), "the Widow looks at it too");
		Draft others = draft.sentTo(own, List.of(3), List.of(3, 1));
		assertNull(others.grimoire());
		assertEquals(List.of("make_a_choice"), others.cards().stream().map(NightCard::card).toList());
	}
}
