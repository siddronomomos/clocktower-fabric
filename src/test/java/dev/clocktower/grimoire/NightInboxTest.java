package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.grimoire.NightInbox.Opens;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What opens on a player's screen when a message comes, and what is new to them. The player is the Spy. */
class NightInboxTest {
	private static final int SPY = 2;

	private final Table t = Nights.seven();
	private final NightInbox inbox = new NightInbox();

	private List<NightMessage> tonight() {
		return t.sent().latest(t.players().get(SPY - 1).id()).nightMessages();
	}

	private void send(InfoCard... cards) {
		for (InfoCard card : cards) {
			t.act(Action.SendMessage.to(SPY, Action.Card.of(card)));
			inbox.arrived();
		}
	}

	private int newest() {
		return tonight().getLast().id();
	}

	@Test
	void aMessageOpensTheirCardsOnceAndTheGrimoireOpensItself() {
		assertEquals(new Opens.Nothing(), inbox.next(tonight(), true));
		send(InfoCard.MAKE_A_CHOICE);
		assertEquals(new Opens.Cards(), inbox.next(tonight(), true));
		assertEquals(new Opens.Nothing(), inbox.next(tonight(), true));
		send(InfoCard.GRIMOIRE);
		assertEquals(new Opens.TheGrimoire(tonight().getLast()), inbox.next(tonight(), true));
		send(InfoCard.MAKE_A_CHOICE);
		assertEquals(new Opens.Cards(), inbox.next(tonight(), true), "a Grimoire opens by itself once");
	}

	/** Their open cards have every message as soon as it is there: before anything is to open for it. */
	@Test
	void theGrimoireOpensOverCardsThatHaveItAlready() {
		send(InfoCard.MAKE_A_CHOICE);
		inbox.next(tonight(), true);
		inbox.read(tonight());
		send(InfoCard.GRIMOIRE);
		inbox.read(tonight());
		assertEquals(new Opens.TheGrimoire(tonight().getLast()), inbox.next(tonight(), true));
	}

	@Test
	void whileTheyAreBusyItWaits() {
		send(InfoCard.GRIMOIRE);
		assertEquals(new Opens.Nothing(), inbox.next(tonight(), false));
		assertTrue(inbox.isWaiting());
		send(InfoCard.MAKE_A_CHOICE);
		assertEquals(new Opens.TheGrimoire(tonight().getFirst()), inbox.next(tonight(), true), "though another has come since");
		assertFalse(inbox.isWaiting());
	}

	@Test
	void whatCameSinceTheyLastHadTheirCardsOpenIsNew() {
		send(InfoCard.MAKE_A_CHOICE, InfoCard.USE_YOUR_ABILITY);
		assertEquals(0, inbox.read(tonight()));
		int last = newest();
		assertEquals(last, inbox.read(tonight()), "opened again, nothing is");
		send(InfoCard.MAKE_A_CHOICE);
		assertEquals(last, inbox.read(tonight()));
	}

	@Test
	void atDawnAllIsForgotten() {
		send(InfoCard.GRIMOIRE);
		inbox.read(tonight());
		t.controller().next(t.host());
		assertEquals(List.of(), tonight());
		assertEquals(new Opens.Nothing(), inbox.next(tonight(), true));
		assertFalse(inbox.isWaiting());
		assertEquals(0, inbox.read(tonight()));
	}
}
