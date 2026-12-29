package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * More of what playing through the screens turned up. What is unusual is said before it happens, not after (the
 * wrong numbers as the characters go out, no bluffs as the Demon is told); what a player is told is on their screen as
 * a card and in their chat once; and a few things they weren't told at all.
 */
class FifthPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), c -> { }));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.of(new Location("minecraft:overworld", 30, 64, 30));
			}
		}, null);
	}

	/** Seven players sit down, with these characters; nothing is sent out yet. */
	private void seated(String... characters) {
		controller.newGame(host, "tb");
		for (int i = 1; i <= characters.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), characters[i - 1]);
		}
	}

	/** A game of seven with the usual numbers, in its circle, on its first night. Player2 is the Minion, Player4 the Demon. */
	private void started() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private Snapshot state() {
		return chat.lastState(host.id());
	}

	private Phase phase() {
		return state().phase();
	}

	private int seatOf(int n) {
		for (var seat : state().seats()) {
			if (seat.name().equals("Player" + n)) {
				return seat.id();
			}
		}
		throw new AssertionError("no Player" + n);
	}

	/** The warning waiting in the Storyteller's grimoire, as one text; "" when there is none. */
	private String warning() {
		var warning = state().warning();
		return warning == null ? "" : String.join(" ", warning.lines());
	}

	private void doItAnyway() {
		controller.handleAction(host, new Action.Confirm(state().warning().id()));
	}

	private long toldInChat(Actor who, String text) {
		return chat.lines(who.id()).stream().filter(l -> l.kind() == Line.Kind.PRIVATE && l.text().contains(text)).count();
	}

	/** Tonight's cards on a player's screen, each as "card: item, item". */
	private List<String> cardsOf(Actor who) {
		List<String> out = new ArrayList<>();
		for (var message : chat.lastState(who.id()).nightMessages()) {
			for (var card : message.cards()) {
				List<String> items = new ArrayList<>();
				card.items().forEach(item -> items.add(item.label()));
				out.add(card.card() + ": " + String.join(", ", items));
			}
		}
		return out;
	}

	// ------------------------------------------------------------ said before, not after

	@Test
	void theWrongNumbersAreSaidBeforeTheCharactersGoOut() {
		// A Baron with five Townsfolk and no Outsiders: he wants two Outsiders in place of two Townsfolk.
		seated("empath", "baron", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Start());
		assertEquals(Phase.SETUP, phase(), "nothing has happened yet");
		assertTrue(warning().contains("Expected 2 Outsiders for 7 players, found 0."), warning());
		assertTrue(warning().contains("Expected 3 Townsfolk for 7 players, found 5."), warning());
		assertFalse(chat.received(p(1).id(), "You are the"), "nobody has been told a character");
		doItAnyway();
		assertEquals(Phase.FIRST_NIGHT, phase(), "the Storyteller's to decide");
		assertTrue(chat.received(p(1).id(), "You are the Empath."));
		assertTrue(chat.received(host.id(), "The game has started."));
	}

	@Test
	void aGameWithNoCircleBuiltSaysSoBeforeItStarts() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.handleAction(host, new Action.Start());
		assertEquals(Phase.SETUP, phase());
		assertTrue(warning().contains("No circle is built in this world"), warning());
		doItAnyway();
		assertEquals(Phase.FIRST_NIGHT, phase());
	}

	@Test
	void theUsualNumbersInACircleStartAtOnce() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.Start());
		assertEquals(Phase.FIRST_NIGHT, phase());
		assertEquals("", warning());
	}

	@Test
	void theScreenThatChoosesTheCharactersKnowsWhoChangesTheNumbers() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		var changes = state().setupChanges();
		assertEquals(2, changes.get("baron"), "the Baron: two more Outsiders");
		assertFalse(changes.containsKey("poisoner"));
		controller.start(host);
		assertEquals(0, state().setupChanges().size(), "only while the characters are being chosen");
	}

	@Test
	void theDemonIsToldNothingUntilTheStorytellerHasSeenThatTheBluffsAreMissing() {
		started();
		controller.handleAction(host, new Action.DemonInfo());
		assertTrue(warning().contains("No bluffs are chosen for the Demon"), warning());
		assertEquals(0, toldInChat(p(4), "These are your Minions"), "nothing has been told yet");
		doItAnyway();
		assertEquals(1, toldInChat(p(4), "These are your Minions: Player2"));
		assertEquals(0, toldInChat(p(4), "not in play"), "and nothing is said of bluffs there aren't");
		assertEquals(List.of("these_are_your_minions: Player2"), cardsOf(p(4)), "nor is there a card for them");
	}

	@Test
	void twoBluffsOfThreeAreSaidToo() {
		started();
		controller.handleAction(host, new Action.Bluffs(List.of("soldier", "mayor")));
		controller.handleAction(host, new Action.DemonInfo());
		assertTrue(warning().contains("Only 2 of the 3 bluffs are chosen for the Demon."), warning());
		assertEquals(0, toldInChat(p(4), "These are your Minions"));
	}

	@Test
	void choosingNoBluffsIsSaidInWords() {
		started();
		controller.handleAction(host, new Action.Bluffs(List.of()));
		assertTrue(chat.received(host.id(), "No Demon bluffs are chosen now."));
		assertFalse(chat.received(host.id(), "Demon bluffs: ."));
	}

	// ------------------------------------------------------------ on their screen, and in their chat once

	@Test
	void whoTheyAreIsOnEveryPlayersScreenAsTheGameBegins() {
		started();
		assertTrue(chat.cards.contains(p(1).id() + ": You are: Empath"), chat.cards.toString());
		assertTrue(chat.cards.contains(p(4).id() + ": You are: Imp"), chat.cards.toString());
		assertEquals(1, toldInChat(p(1), "You are the Empath."), "and in their chat, once");
	}

	@Test
	void minionAndDemonInfoAreNightCardsToo() {
		started();
		controller.handleAction(host, new Action.Bluffs(List.of("soldier", "mayor", "monk")));
		chat.opened.clear();
		controller.handleAction(host, new Action.MinionInfo());
		assertEquals(List.of("this_is_the_demon: Player4"), cardsOf(p(2)), "the Minion's card shows the Demon");
		assertTrue(chat.opened.contains(p(2).id() + " cards -1"), "and it opens on their screen");
		assertTrue(chat.cards.contains(p(2).id() + ": This is the Demon: Player4"), chat.cards.toString());
		assertEquals(1, toldInChat(p(2), "This is the Demon: Player4"), "told in words once");

		controller.handleAction(host, new Action.DemonInfo());
		assertEquals(List.of("these_are_your_minions: Player2", "not_in_play: Soldier, Mayor, Monk"), cardsOf(p(4)));
		assertTrue(chat.opened.contains(p(4).id() + " cards -1"));
		assertEquals(1, toldInChat(p(4), "These are your Minions: Player2. These characters are not in play: Soldier, Mayor, Monk"));
		// Shown a card, they aren't left "awake" for the Storyteller to put to sleep again.
		for (var seat : state().seats()) {
			assertFalse(seat.awake(), seat.toString());
		}
	}

	@Test
	void aNightCardIsInTheChatOnceAndTheAnswerIsKeptWithIt() {
		started();
		int first = seatOf(1);
		controller.handleAction(host, Action.SendMessage.to(first, new Action.Card("make_a_choice", List.of())));
		assertEquals(1, toldInChat(p(1), "Make a choice"), "the card's words, once");
		assertTrue(chat.cards.contains(p(1).id() + ": Make a choice"), "the card itself goes on their screen: " + chat.cards);

		controller.handleAction(p(1), new Action.Answer(List.of(Action.CardItem.player(seatOf(3)))));
		assertTrue(chat.received(p(1).id(), "Sent to the Storyteller: Player3"));
		var told = chat.lastState(p(1).id()).inbox();
		assertEquals("You answered: Player3", told.getLast(), "kept with what they were told");
		assertEquals(0, toldInChat(p(1), "You answered"), "without saying it to them again");
		assertFalse(chat.received(host.id(), "[to Player1] You answered"), "or to the Storyteller, who has the answer");
	}

	@Test
	void someoneBackInTheGameIsToldWhoTheyAreOnce() {
		started();
		controller.playerLeft(p(1).id());
		chat.clear();
		controller.playerJoined(p(1).id(), "Player1");
		assertEquals(1, chat.texts(p(1).id()).stream().filter(t -> t.contains("You are the Empath")).count(), chat.texts(p(1).id()).toString());
	}

	// ------------------------------------------------------------ what they weren't told

	@Test
	void aDeadPlayerIsToldTheirHandIsTheirOneVote() {
		started();
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Kill(seatOf(3), false));
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		chat.clear();
		controller.handleAction(p(5), new Action.Vote(true));
		assertFalse(chat.received(p(5).id(), "your one vote"), "the living vote as often as they like");
		controller.handleAction(p(3), new Action.Vote(true));
		assertTrue(chat.received(p(3).id(), "You are dead: this is your one vote."), chat.texts(p(3).id()).toString());
		// Their hand item is told the same.
		controller.toggleHand(p(3)); // down
		chat.clear();
		controller.toggleHand(p(3));
		assertTrue(chat.received(p(3).id(), "Player3 raises their hand."));
		assertTrue(chat.received(p(3).id(), "You are dead: this is your one vote."), chat.texts(p(3).id()).toString());
	}

	// ------------------------------------------------------------ a second game straight after the first

	private List<String> seatNames() {
		List<String> names = new ArrayList<>();
		state().seats().forEach(s -> names.add(s.name()));
		return names;
	}

	@Test
	void theLastGamesPlayersCanBeSeatedAgainAsTheySat() {
		started();
		assertNull(state().lastCircle(), "nothing to offer in a game that is under way");
		controller.endGame(host);
		controller.newGame(host, "tb");
		assertEquals(List.of(), seatNames(), "a new game has an empty circle");
		assertEquals(7, state().lastCircle(), "and offers the seven who just played");
		chat.clear();
		controller.handleAction(host, new Action.SameSeatsAgain());
		assertEquals(List.of("Player1", "Player2", "Player3", "Player4", "Player5", "Player6", "Player7"), seatNames());
		assertTrue(chat.received(host.id(), "7 players seated as in the last game."), chat.texts(host.id()).toString());
		assertNull(state().lastCircle(), "offered for an empty circle only");
		for (var seat : state().seats()) {
			assertNull(seat.character(), "nobody keeps a character: " + seat);
		}
		// Once only: the circle has to be empty.
		controller.handleAction(host, new Action.SameSeatsAgain());
		assertTrue(chat.texts(host.id()).getLast().contains("The circle has seats already"), chat.texts(host.id()).getLast());
	}

	@Test
	void whoeverTellsTheNextStoryIsNotSeatedInIt() {
		started();
		controller.endGame(host);
		Actor next = new Actor(p(3).id(), "Player3", true);
		controller.newGame(next, "tb");
		assertEquals(6, chat.lastState(next.id()).lastCircle());
		controller.handleAction(next, new Action.SameSeatsAgain());
		List<String> names = new ArrayList<>();
		chat.lastState(next.id()).seats().forEach(s -> names.add(s.name()));
		assertEquals(List.of("Player1", "Player2", "Player4", "Player5", "Player6", "Player7"), names);
	}

	@Test
	void withNoGameBeforeThereIsNobodyToSeatAgain() {
		controller.newGame(host, "tb");
		assertEquals(0, state().lastCircle());
		controller.handleAction(host, new Action.SameSeatsAgain());
		assertTrue(chat.texts(host.id()).getLast().contains("No game was played before this one."), chat.texts(host.id()).getLast());
	}

	@Test
	void whoTakesASeatIsSaidByItsPlaceInTheCircle() {
		controller.newGame(host, "tb");
		controller.handleAction(host, new Action.AddSeat());
		controller.handleAction(host, new Action.AddSeat());
		controller.handleAction(host, new Action.RemovePlayer(state().seats().get(0).id()));
		assertEquals(List.of("Seat 1"), seatNames(), "the one seat left is the first");
		Actor ann = new Actor(UUID.randomUUID(), "Ann", false);
		controller.addPlayer(host, ann.id(), ann.name());
		assertTrue(chat.received(host.id(), "Ann takes seat 2."), chat.texts(host.id()).toString());
	}

	@Test
	void whoeverIsInTheGameHasNothingToWatch() {
		started();
		chat.clear();
		controller.watch(host);
		assertTrue(chat.texts(host.id()).getLast().contains("You are in this game"), chat.texts(host.id()).toString());
		controller.watch(p(2));
		assertTrue(chat.texts(p(2).id()).getLast().contains("You are in this game"), chat.texts(p(2).id()).toString());
		Actor outsider = new Actor(UUID.randomUUID(), "Outsider", false);
		controller.watch(outsider);
		assertTrue(chat.received(outsider.id(), "You are watching."));
	}

	/** The step the night helper is on; null when it is on none. */
	private String current() {
		for (var e : state().nightSheet()) {
			if (e.current()) {
				return e.key();
			}
		}
		return null;
	}

	@Test
	void anEndingTakenBackAtNightLeavesTheHelperWhereItWas() {
		seated("empath", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		controller.next(host);
		controller.execute(host, chat.seat("Player5"), false);
		controller.next(host);
		assertEquals(Phase.NIGHT, phase());
		String step = current();
		assertNotNull(step, "the second night has someone to wake");
		int evilWins = -1;
		for (var s : state().suggestions()) {
			if (s.text().contains("The Saint was executed")) {
				evilWins = s.id();
			}
		}
		assertTrue(evilWins >= 0, "the Saint's execution is still waiting to be applied");
		controller.applySuggestion(host, evilWins, List.of());
		assertEquals(Phase.ENDED, phase());
		controller.cancelReveal(host);
		assertEquals(Phase.NIGHT, phase());
		assertEquals(step, current(), "the night goes on with the step it was on, not with everyone seen to");
	}

	@Test
	void aSuggestionThatEndsTheGameSaysSoAndNoOtherDoes() {
		seated("empath", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		// The Poisoner's token: a suggestion like any other, and the space bar's.
		controller.handleAction(host, new Action.WorkOut(2, List.of(1), List.of()));
		assertFalse(state().suggestions().isEmpty());
		for (var s : state().suggestions()) {
			assertFalse(s.ends(), s.toString());
		}
		controller.next(host);
		controller.execute(host, chat.seat("Player5"), false);
		controller.next(host);
		assertEquals(Phase.NIGHT, phase());
		// The Saint's execution waits into the night, where the space bar is the first button: but never this one's.
		int wins = 0;
		for (var s : state().suggestions()) {
			boolean win = s.text().contains("The Saint was executed");
			assertEquals(win, s.ends(), s.toString());
			wins += win ? 1 : 0;
		}
		assertEquals(1, wins);
	}
}
