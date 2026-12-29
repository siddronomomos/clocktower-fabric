package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The night's messages as they go from the Storyteller's screen to the players': several cards in one, the same to several
 * players, all of it checked before any of it goes; and how long a message lasts.
 */
class NightMessagesTest {
	private SeatedGame t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "magician", "saint");

	private void send(List<Integer> to, Action.Card... cards) {
		t.act(new Action.SendMessage(to, List.of(cards)));
	}

	private List<NightMessage> of(int seat) {
		return t.stateOf(seat).nightMessages();
	}

	// ------------------------------------------------------------ one message, several cards and players

	@Test
	void severalCardsGoAsOneMessage() {
		t.chat().opened.clear();
		send(List.of(5), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)), Action.Card.of(InfoCard.USE_YOUR_ABILITY));
		assertEquals(1, of(5).size());
		assertEquals(List.of("this_is_the_demon", "use_your_ability"), of(5).getFirst().cards().stream().map(NightCard::card).toList());
		assertEquals("This is the Demon: jeb_. Use your ability?", of(5).getFirst().words());
		assertEquals(1, t.chat().texts(t.player(5), Line.Kind.PRIVATE).stream().filter("This is the Demon: jeb_. Use your ability?"::equals).count(), "one line");
		assertEquals(List.of(t.player(5) + " cards -1"), t.chat().opened);
		assertEquals(of(5), t.seat(5).exchange(), "the Storyteller sees the same");
	}

	@Test
	void theSameGoesToSeveralPlayersAndTheStorytellerReadsItOnce() {
		send(List.of(1, 5, 1), new Action.Card("", List.of(Action.CardItem.word("Good evening"))));
		for (int id : new int[] {1, 5}) {
			assertEquals("Good evening", of(id).getFirst().words());
			assertTrue(t.seat(id).awake());
		}
		assertEquals(1, of(1).size(), "nobody gets it twice");
		assertEquals(List.of(), of(2));
		assertTrue(t.chat().received(t.host().id(), "[to Notch, Dinnerbone] Good evening"));
	}

	// ------------------------------------------------------------ what is refused

	/** Refused as a whole: nobody gets any of it. */
	private void refused(String why, List<Integer> to, Action.Card... cards) {
		int errors = t.errors().size();
		send(to, cards);
		assertEquals(errors + 1, t.errors().size(), why);
		assertEquals(why, t.errors().getLast());
		assertTrue(IntStream.rangeClosed(1, 7).allMatch(id -> of(id).isEmpty()));
	}

	@Test
	void whatCantBeSentIsRefusedBeforeAnyoneGetsIt() {
		Action.Card hello = new Action.Card("", List.of(Action.CardItem.word("Hello")));
		refused("Nobody is to get it.", List.of(), hello);
		refused("There is nothing on it yet.", List.of(1));
		refused("There is nothing on it yet.", List.of(1), new Action.Card("", List.of(Action.CardItem.word("  "))));
		refused("Unknown card \"nonsense\".", List.of(1), hello, new Action.Card("nonsense", List.of()));
		refused("Angel is a fabled character and can't be given to a player.", List.of(1), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("angel")));
		t.act(new Action.VacateSeat(7));
		refused("Seat 7 is empty.", List.of(1, 7), hello);
	}

	@Test
	void fortyThingsAreTheMost() {
		Action.CardItem[] many = Collections.nCopies(39, Action.CardItem.word("0")).toArray(Action.CardItem[]::new);
		refused("That is too much for one message.", List.of(1), Action.Card.of(InfoCard.YOU_LEARN, many), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		send(List.of(1), Action.Card.of(InfoCard.YOU_LEARN, many));
		assertEquals(39, of(1).getFirst().cards().getFirst().items().size());
	}

	@Test
	void aPlayerAnswersOnlyAMessageAndNotAtLength() {
		Actor notch = t.players().getFirst();
		t.controller().handleAction(notch, new Action.Answer(List.of(Action.CardItem.word("Yes"))));
		assertEquals("The Storyteller hasn't sent you a message tonight.", t.chat().texts(notch.id(), Line.Kind.ERROR).getLast());
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().handleAction(notch, new Action.Answer(Collections.nCopies(13, Action.CardItem.word("Yes"))));
		assertEquals("That answer is too long.", t.chat().texts(notch.id(), Line.Kind.ERROR).getLast());
		t.controller().handleAction(notch, new Action.Answer(List.of(Action.CardItem.player(2))));
		assertEquals(NightMessage.From.PLAYER, t.seat(1).exchange().getLast().from());
	}

	/** The answer that waited was for who they were: it goes, and the character they are told they are has its own. */
	@Test
	void whoeverIsToldAtTheirStepThatTheyAreSomeoneElseHasThatCharactersStepToo() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "monk", "saint");
		for (Snapshot.SheetStep before : List.of(t.step(NightStep.Kind.MINION_INFO), t.step(NightStep.Kind.DEMON_INFO), t.step(2))) {
			t.act(new Action.MarkNightStep(before.key(), true));
		}
		assertTrue(t.step(1).current());
		String washerwomans = t.state().pendingInfo().getFirst().text();
		t.act(new Action.Assign(1, "librarian"));
		send(List.of(1), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("librarian")));
		assertTrue(t.step(1).label().startsWith("Librarian"), t.step(1).label());
		assertFalse(t.step(1).done(), t.state().nightSheet()::toString);
		t.turnTo(t.step(1));
		String librarians = t.state().pendingInfo().stream().filter(answer -> answer.seat() == 1).findFirst().orElseThrow().text();
		assertNotEquals(washerwomans, librarians);
	}

	// ------------------------------------------------------------ Lil' Monsta

	private static SeatedGame withLilMonsta(Path config) throws Exception {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/evil.json"), """
			[{"id": "_meta", "name": "Evil"}, "washerwoman", "chef", "monk", "mayor", "soldier", "poisoner", "spy", "legion", "lilmonsta"]""");
		SeatedGame game = SeatedGame.inSetup(ServerData.load(config), "evil", 7);
		game.act(new Action.DealChosen(List.of("washerwoman", "chef", "monk", "mayor", "soldier", "poisoner", "spy", "lilmonsta")));
		game.controller().start(game.host());
		return game;
	}

	private int holderOf(String character) {
		return t.state().seats().stream().filter(seat -> seat.character().id().equals(character)).findFirst().orElseThrow().id();
	}

	/** Their token is shown with "You are", as the sheet says: they keep their own character, and their own step. */
	@Test
	void whoeverBabysitsLilMonstaIsStillWhoTheyWere(@TempDir Path config) throws Exception {
		t = withLilMonsta(config);
		int poisoner = holderOf("poisoner");
		send(List.of(poisoner), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("lilmonsta")));
		assertEquals("You are: Lil' Monsta", of(poisoner).getLast().words());
		assertEquals("poisoner", t.stateOf(poisoner).me().character().id());
		assertTrue(t.step(poisoner).label().startsWith("Poisoner"), t.step(poisoner).label());
		// Any other character is one they are told they are.
		send(List.of(poisoner), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("spy")));
		assertEquals("spy", t.stateOf(poisoner).me().character().id());
	}

	/** From the number of a message its player could tell how many the others have had. */
	@Test
	void theNumbersOfAPlayersMessagesAreTheirOwn() {
		send(List.of(2, 3, 4), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().handleAction(t.players().get(4), new Action.Answer(List.of(Action.CardItem.word("Yes"))));
		send(List.of(2), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals(List.of(1, 2), of(5).stream().map(NightMessage::id).toList());
		assertEquals(List.of(1, 2), of(2).stream().map(NightMessage::id).toList());
		t.next();
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals(3, of(5).getFirst().id(), "and go on after dawn");
	}

	// ------------------------------------------------------------ who a player is told they are

	/** An evil Marionette isn't to know; a Drunk who has turned evil is. */
	@Test
	void aPlayerIsToldNoMoreOfWhoTheyAreThanTheyMayKnow() {
		t = SeatedGame.of("tb", "chef", "poisoner", "spy", "imp", "empath", "washerwoman", "saint");
		t.act(new Action.AddToken(5, "Is the Marionette", "marionette"));
		assertEquals(Team.EVIL, t.seat(5).team());
		assertEquals(t.seat(5).thinksTeam(), t.seat(5).sideToTell(), "there is nothing to tell them");
		t.act(new Action.Assign(5, "monk"));
		t.act(new Action.TellWhoTheyAre(5));
		assertEquals("You are: Good, Monk", of(5).getLast().words());
		assertEquals("monk", t.stateOf(5).me().character().id());
		assertNotEquals(Team.EVIL, t.stateOf(5).me().team());

		t.act(new Action.Assign(1, "drunk"));
		assertEquals(t.seat(1).thinksTeam(), t.seat(1).sideToTell());
		t.act(new Action.SetTeam(1, "evil"));
		assertEquals(Team.GOOD, t.seat(1).thinksTeam());
		assertEquals(Team.EVIL, t.seat(1).sideToTell());
		t.act(new Action.TellWhoTheyAre(1));
		assertEquals("You are: Evil, Chef", of(1).getLast().words());
		assertEquals(Team.EVIL, t.stateOf(1).me().team());
	}

	@Test
	void aDrunkWhoBeginsEvilIsToldSo() {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", 5);
		List<String> characters = List.of("chef", "poisoner", "washerwoman", "imp", "empath");
		for (int seat = 1; seat <= 5; seat++) {
			t.act(new Action.Assign(seat, characters.get(seat - 1)));
		}
		t.act(new Action.Assign(1, "drunk"));
		t.act(new Action.SetTeam(1, "evil"));
		t.controller().start(t.host());
		assertEquals(Team.EVIL, t.stateOf(1).me().team());
		assertEquals("chef", t.stateOf(1).me().character().id());
	}

	// ------------------------------------------------------------ how long it lasts

	/** By day it wakes nobody, and is still there until the next dawn. */
	@Test
	void aMessageByDayWakesNobody() {
		t.controller().next(t.host());
		send(List.of(1), new Action.Card("", List.of(Action.CardItem.word("Later"))));
		assertFalse(t.seat(1).awake());
		assertEquals(0, of(1).getFirst().night());
		t.controller().next(t.host());
		send(List.of(1), new Action.Card("", List.of(Action.CardItem.word("Now"))));
		assertEquals(List.of(0, 2), of(1).stream().map(NightMessage::night).toList());
		t.controller().next(t.host());
		assertEquals(List.of(), of(1));
	}

	/** With the game over the night's cards are put away; taken back, the game goes on with them. */
	@Test
	void theGamesEndPutsThemAwayUntilItIsTakenBack() {
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().declareWinner(t.host(), "evil", null);
		assertEquals(List.of(), of(1));
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals("The game is over.", t.errors().getLast());
		t.act(new Action.CancelReveal());
		assertEquals(1, of(1).size());
	}

	/** By the time their game is told to open a message, it has it. */
	@Test
	void aMessageIsThereBeforeItOpens() {
		FakeMessenger chat = new FakeMessenger() {
			@Override
			public void open(UUID player, String screen, int seat) {
				super.open(player, screen, seat);
				assertTrue(!screen.equals("cards") || !lastState(player).nightMessages().isEmpty());
			}
		};
		Controller c = new Controller(ServerData.builtInOnly(), chat, new java.util.Random(3), (m, e) -> fail(m, e));
		c.newGame(t.host(), "tb");
		t.players().subList(0, 5).forEach(p -> c.addPlayer(t.host(), p.id(), p.name()));
		c.deal(t.host());
		c.start(t.host());
		c.handleAction(t.host(), Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		assertTrue(chat.opened.contains(t.player(1) + " cards -1"));
	}
}
