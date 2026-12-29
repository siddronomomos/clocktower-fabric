package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A message put together a click at a time. */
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
	void itIsAnsweredAsOneRow() {
		Draft draft = card(Draft.EMPTY.with(YES), InfoCard.THIS_PLAYER_IS).with(KAT);
		assertEquals(List.of(Action.CardItem.word("Yes"), Action.CardItem.player(3)), draft.toAnswer());
	}
}
