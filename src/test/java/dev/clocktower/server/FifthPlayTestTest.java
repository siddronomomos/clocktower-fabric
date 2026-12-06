package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * More of what playing through the screens turned up. What is unusual is said before it happens, not after (the
 * wrong numbers as the characters go out, no bluffs as the Demon is told); what a player is told is on their screen as
 * a card and in their chat once; and a few things they weren't told at all.
 */
class FifthPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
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
			controller.assign(host, p.name(), characters[i - 1]);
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

	private JsonObject state() {
		return chat.lastState(host.id());
	}

	private String phase() {
		return state().get("phase").getAsString();
	}

	private int seatOf(int n) {
		for (JsonElement seat : state().getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("name").getAsString().equals("Player" + n)) {
				return seat.getAsJsonObject().get("id").getAsInt();
			}
		}
		throw new AssertionError("no Player" + n);
	}

	/** The warning waiting in the Storyteller's grimoire, as one text; "" when there is none. */
	private String warning() {
		JsonElement warning = state().get("warning");
		if (warning == null || !warning.isJsonObject()) {
			return "";
		}
		List<String> lines = new ArrayList<>();
		warning.getAsJsonObject().getAsJsonArray("lines").forEach(line -> lines.add(line.getAsString()));
		return String.join(" ", lines);
	}

	private void doItAnyway() {
		controller.handleAction(host, "{\"a\":\"confirm\",\"id\":" + state().getAsJsonObject("warning").get("id").getAsInt() + "}");
	}

	private long toldInChat(Actor who, String text) {
		return chat.lines(who.id()).stream().filter(l -> l.kind() == Line.Kind.PRIVATE && l.text().contains(text)).count();
	}

	/** Tonight's cards on a player's screen, each as "card: item, item". */
	private List<String> cardsOf(Actor who) {
		List<String> out = new ArrayList<>();
		for (JsonElement card : chat.lastState(who.id()).getAsJsonArray("nightCards")) {
			List<String> items = new ArrayList<>();
			card.getAsJsonObject().getAsJsonArray("items").forEach(item -> items.add(item.getAsJsonObject().get("label").getAsString()));
			out.add(card.getAsJsonObject().get("card").getAsString() + ": " + String.join(", ", items));
		}
		return out;
	}

	// ------------------------------------------------------------ said before, not after

	@Test
	void theWrongNumbersAreSaidBeforeTheCharactersGoOut() {
		// A Baron with five Townsfolk and no Outsiders: he wants two Outsiders in place of two Townsfolk.
		seated("empath", "baron", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, "{\"a\":\"start\"}");
		assertEquals("setup", phase(), "nothing has happened yet");
		assertTrue(warning().contains("Expected 2 Outsiders for 7 players, found 0."), warning());
		assertTrue(warning().contains("Expected 3 Townsfolk for 7 players, found 5."), warning());
		assertFalse(chat.received(p(1).id(), "You are the"), "nobody has been told a character");
		doItAnyway();
		assertEquals("first_night", phase(), "the Storyteller's to decide");
		assertTrue(chat.received(p(1).id(), "You are the Empath."));
		assertTrue(chat.received(host.id(), "The game has started."));
	}

	@Test
	void aGameWithNoCircleBuiltSaysSoBeforeItStarts() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.handleAction(host, "{\"a\":\"start\"}");
		assertEquals("setup", phase());
		assertTrue(warning().contains("No circle is built in this world"), warning());
		doItAnyway();
		assertEquals("first_night", phase());
	}

	@Test
	void theUsualNumbersInACircleStartAtOnce() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, "{\"a\":\"start\"}");
		assertEquals("first_night", phase());
		assertEquals("", warning());
	}

	@Test
	void theScreenThatChoosesTheCharactersKnowsWhoChangesTheNumbers() {
		seated("empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian");
		JsonObject changes = state().getAsJsonObject("setupChanges");
		assertEquals(2, changes.get("baron").getAsInt(), "the Baron: two more Outsiders");
		assertFalse(changes.has("poisoner"));
		controller.start(host);
		assertEquals(0, state().getAsJsonObject("setupChanges").size(), "only while the characters are being chosen");
	}

	@Test
	void theDemonIsToldNothingUntilTheStorytellerHasSeenThatTheBluffsAreMissing() {
		started();
		controller.handleAction(host, "{\"a\":\"demoninfo\"}");
		assertTrue(warning().contains("No bluffs are chosen for the Demon"), warning());
		assertEquals(0, toldInChat(p(4), "Your Minions are"), "nothing has been told yet");
		doItAnyway();
		assertEquals(1, toldInChat(p(4), "Your Minions are: Player2."));
		assertEquals(0, toldInChat(p(4), "not in play"), "and nothing is said of bluffs there aren't");
	}

	@Test
	void twoBluffsOfThreeAreSaidToo() {
		started();
		controller.handleAction(host, "{\"a\":\"bluffs\",\"characters\":[\"soldier\",\"mayor\"]}");
		controller.handleAction(host, "{\"a\":\"demoninfo\"}");
		assertTrue(warning().contains("Only 2 of the 3 bluffs are chosen for the Demon."), warning());
		assertEquals(0, toldInChat(p(4), "Your Minions are"));
	}

	@Test
	void choosingNoBluffsIsSaidInWords() {
		started();
		controller.handleAction(host, "{\"a\":\"bluffs\",\"characters\":[]}");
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
		controller.handleAction(host, "{\"a\":\"bluffs\",\"characters\":[\"soldier\",\"mayor\",\"monk\"]}");
		chat.opened.clear();
		controller.handleAction(host, "{\"a\":\"minioninfo\"}");
		assertEquals(List.of("this_is_the_demon: Player4"), cardsOf(p(2)), "the Minion's card shows the Demon");
		assertTrue(chat.opened.contains(p(2).id() + " cards -1"), "and it opens on their screen");
		assertTrue(chat.cards.contains(p(2).id() + ": This is the Demon: Player4"), chat.cards.toString());
		assertEquals(1, toldInChat(p(2), "The Demon is: Player4."), "told in words once");
		assertEquals(0, toldInChat(p(2), "This is the Demon"), "and not a second time for the card");

		controller.handleAction(host, "{\"a\":\"demoninfo\"}");
		assertEquals(List.of("these_are_your_minions: Player2", "not_in_play: Soldier, Mayor, Monk"), cardsOf(p(4)));
		assertTrue(chat.opened.contains(p(4).id() + " cards -1"));
		assertEquals(1, toldInChat(p(4), "These characters are not in play: Soldier, Mayor, Monk."));
		// Shown a card, they aren't left "awake" for the Storyteller to put to sleep again.
		for (JsonElement seat : state().getAsJsonArray("seats")) {
			assertFalse(seat.getAsJsonObject().get("awake").getAsBoolean(), seat.toString());
		}
	}

	@Test
	void aNightCardIsInTheChatOnceAndTheAnswerIsKeptWithIt() {
		started();
		int first = seatOf(1);
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":" + first + ",\"card\":\"make_a_choice\",\"items\":[]}");
		assertEquals(1, toldInChat(p(1), "Make a choice"), "the card's words, once");
		assertTrue(chat.cards.contains(p(1).id() + ": Make a choice"), "the card itself goes on their screen: " + chat.cards);

		controller.handleAction(p(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"" + seatOf(3) + "\"}]}");
		assertTrue(chat.received(p(1).id(), "Sent to the Storyteller: Player3"));
		JsonArray told = chat.lastState(p(1).id()).getAsJsonArray("inbox");
		assertEquals("You answered: Player3", told.get(told.size() - 1).getAsString(), "kept with what they were told");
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
		controller.handleAction(host, "{\"a\":\"kill\",\"seat\":" + seatOf(3) + "}");
		controller.nominate(host, "Player1", "Player2");
		chat.clear();
		controller.handleAction(p(5), "{\"a\":\"vote\",\"raised\":true}");
		assertFalse(chat.received(p(5).id(), "your one vote"), "the living vote as often as they like");
		controller.handleAction(p(3), "{\"a\":\"vote\",\"raised\":true}");
		assertTrue(chat.received(p(3).id(), "You are dead: this is your one vote."), chat.texts(p(3).id()).toString());
	}

	// ------------------------------------------------------------ a second game straight after the first

	private List<String> seatNames() {
		List<String> names = new ArrayList<>();
		state().getAsJsonArray("seats").forEach(s -> names.add(s.getAsJsonObject().get("name").getAsString()));
		return names;
	}

	@Test
	void theLastGamesPlayersCanBeSeatedAgainAsTheySat() {
		started();
		assertNull(state().get("lastCircle"), "nothing to offer in a game that is under way");
		controller.endGame(host);
		controller.newGame(host, "tb");
		assertEquals(List.of(), seatNames(), "a new game has an empty circle");
		assertEquals(7, state().get("lastCircle").getAsInt(), "and offers the seven who just played");
		chat.clear();
		controller.handleAction(host, "{\"a\":\"seat.again\"}");
		assertEquals(List.of("Player1", "Player2", "Player3", "Player4", "Player5", "Player6", "Player7"), seatNames());
		assertTrue(chat.received(host.id(), "7 players seated as in the last game."), chat.texts(host.id()).toString());
		assertNull(state().get("lastCircle"), "offered for an empty circle only");
		for (JsonElement seat : state().getAsJsonArray("seats")) {
			assertTrue(seat.getAsJsonObject().get("char").isJsonNull(), "nobody keeps a character: " + seat);
		}
		// Once only: the circle has to be empty.
		controller.handleAction(host, "{\"a\":\"seat.again\"}");
		assertTrue(chat.texts(host.id()).getLast().contains("The circle has seats already"), chat.texts(host.id()).getLast());
	}

	@Test
	void whoeverTellsTheNextStoryIsNotSeatedInIt() {
		started();
		controller.endGame(host);
		Actor next = new Actor(p(3).id(), "Player3", true);
		controller.newGame(next, "tb");
		assertEquals(6, chat.lastState(next.id()).get("lastCircle").getAsInt());
		controller.handleAction(next, "{\"a\":\"seat.again\"}");
		List<String> names = new ArrayList<>();
		chat.lastState(next.id()).getAsJsonArray("seats").forEach(s -> names.add(s.getAsJsonObject().get("name").getAsString()));
		assertEquals(List.of("Player1", "Player2", "Player4", "Player5", "Player6", "Player7"), names);
	}

	@Test
	void withNoGameBeforeThereIsNobodyToSeatAgain() {
		controller.newGame(host, "tb");
		assertEquals(0, state().get("lastCircle").getAsInt());
		controller.handleAction(host, "{\"a\":\"seat.again\"}");
		assertTrue(chat.texts(host.id()).getLast().contains("No game was played before this one."), chat.texts(host.id()).getLast());
	}

	@Test
	void whoTakesASeatIsSaidByItsPlaceInTheCircle() {
		controller.newGame(host, "tb");
		controller.handleAction(host, "{\"a\":\"seat.add\"}");
		controller.handleAction(host, "{\"a\":\"seat.add\"}");
		controller.handleAction(host, "{\"a\":\"remove\",\"seat\":" + state().getAsJsonArray("seats").get(0).getAsJsonObject().get("id").getAsInt() + "}");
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
		for (JsonElement e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("current").getAsBoolean()) {
				return e.getAsJsonObject().get("key").getAsString();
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
		controller.execute(host, "Player5", true);
		controller.next(host);
		assertEquals("night", phase());
		String step = current();
		assertNotNull(step, "the second night has someone to wake");
		int evilWins = -1;
		for (JsonElement s : state().getAsJsonArray("suggestions")) {
			if (s.getAsJsonObject().get("text").getAsString().contains("The Saint was executed")) {
				evilWins = s.getAsJsonObject().get("id").getAsInt();
			}
		}
		assertTrue(evilWins >= 0, "the Saint's execution is still waiting to be applied");
		controller.applySuggestion(host, evilWins);
		assertEquals("ended", phase());
		controller.cancelReveal(host);
		assertEquals("night", phase());
		assertEquals(step, current(), "the night goes on with the step it was on, not with everyone seen to");
	}

	@Test
	void aSuggestionThatEndsTheGameSaysSoAndNoOtherDoes() {
		seated("empath", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		// The Poisoner's token: a suggestion like any other, and the space bar's.
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[1]}");
		assertFalse(state().getAsJsonArray("suggestions").isEmpty());
		for (JsonElement s : state().getAsJsonArray("suggestions")) {
			assertFalse(s.getAsJsonObject().get("ends").getAsBoolean(), s.toString());
		}
		controller.next(host);
		controller.execute(host, "Player5", true);
		controller.next(host);
		assertEquals("night", phase());
		// The Saint's execution waits into the night, where the space bar is the first button: but never this one's.
		int wins = 0;
		for (JsonElement s : state().getAsJsonArray("suggestions")) {
			boolean win = s.getAsJsonObject().get("text").getAsString().contains("The Saint was executed");
			assertEquals(win, s.getAsJsonObject().get("ends").getAsBoolean(), s.toString());
			wins += win ? 1 : 0;
		}
		assertEquals(1, wins);
	}
}
