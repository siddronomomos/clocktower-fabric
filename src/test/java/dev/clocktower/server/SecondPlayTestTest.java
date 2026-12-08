package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the second play-test asked for: vote tokens the Storyteller can take and give back, a shroud put on or taken
 * off silently (Shift), and night cards that stay with the player for the night and can be answered.
 */
class SecondPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private JsonObject seatForHost(int id) {
		for (var seat : chat.lastState(host.id()).getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("id").getAsInt() == id) {
				return seat.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + id);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	// ------------------------------------------------------------ vote tokens

	@Test
	void theStorytellerTakesAVoteTokenAndGivesItBack() {
		controller.next(host);
		controller.kill(host, "Player1");
		assertTrue(seatForHost(1).get("ghost").getAsBoolean(), "the dead keep one vote");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":1}");
		assertEquals("Player1 still has their ghost vote.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, "{\"a\":\"ghostvote.take\",\"seat\":1}");
		assertFalse(seatForHost(1).get("ghost").getAsBoolean());
		assertTrue(chat.received(p(2).id(), "Player1 has no ghost vote any more"), "the town can see a vote token go");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":1}");
		assertTrue(seatForHost(1).get("ghost").getAsBoolean());
		assertTrue(chat.received(p(2).id(), "Player1 has their ghost vote back."), "and come back");

		// Spent by voting, it can be given back too.
		controller.nominate(host, "Player2", "Player3");
		controller.vote(p(1), true);
		controller.closeVote(host);
		assertFalse(seatForHost(1).get("ghost").getAsBoolean(), "used by voting");
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":1}");
		assertTrue(seatForHost(1).get("ghost").getAsBoolean());

		// Only the dead have one.
		controller.handleAction(host, "{\"a\":\"ghostvote.take\",\"seat\":2}");
		assertTrue(chat.texts(host.id()).getLast().contains("alive"), chat.texts(host.id()).getLast());
		controller.handleAction(host, "{\"a\":\"ghostvote.give\",\"seat\":2}");
		assertEquals("Player2 is alive; only dead players have a ghost vote.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------------ silent shrouds

	@Test
	void aSilentShroudByDaySaysNothingToTheTown() {
		controller.next(host);
		int heard = chat.lines(p(2).id()).size();
		controller.handleAction(host, "{\"a\":\"kill\",\"seat\":1,\"quiet\":true}");
		assertFalse(seatForHost(1).get("alive").getAsBoolean());
		assertEquals(heard, chat.lines(p(2).id()).size(), "nobody is told");
		assertTrue(chat.texts(host.id()).stream().anyMatch(t -> t.contains("Player1 died") && t.contains("quietly")), "but the Storyteller is");
	}

	@Test
	void takingAShroudOffSilentlyPlaysNoShowAndHandsTheGhostVoteBack() {
		controller.next(host);
		controller.kill(host, "Player1");
		controller.handleAction(host, "{\"a\":\"ghostvote.take\",\"seat\":1}");
		int heard = chat.lines(p(2).id()).size();
		commands.clear();
		// The app's trick for giving a vote token back: shroud off, shroud on. With Shift held, nobody sees a thing.
		controller.handleAction(host, "{\"a\":\"revive\",\"seat\":1,\"quiet\":true}");
		ticks(Revival.REVIVE_END + 5);
		assertTrue(commands.stream().noneMatch(c -> c.contains(CircleStage.ANGEL_NAME)), "no angel comes");
		assertTrue(seatForHost(1).get("alive").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"kill\",\"seat\":1,\"quiet\":true}");
		assertFalse(seatForHost(1).get("alive").getAsBoolean());
		assertTrue(seatForHost(1).get("ghost").getAsBoolean(), "dead again, with their vote");
		assertEquals(heard, chat.lines(p(2).id()).size(), "and the town heard nothing of it");

		// Without Shift, the angel comes as before.
		controller.handleAction(host, "{\"a\":\"revive\",\"seat\":1}");
		ticks(5);
		assertTrue(commands.stream().anyMatch(c -> c.contains(CircleStage.ANGEL_NAME)));
	}

	@Test
	void aSilentShroudAtNightIsNotOneOfTheNightsDeaths() {
		controller.next(host); // day 1
		controller.next(host); // night 2
		controller.handleAction(host, "{\"a\":\"kill\",\"seat\":1,\"quiet\":true}");
		controller.kill(host, "Player2");
		commands.clear();
		controller.next(host); // dawn
		JsonArray deaths = chat.lastState(host.id()).getAsJsonArray("nightDeaths");
		assertEquals(1, deaths.size(), "only the death the town is meant to see: " + deaths);
		assertEquals("Player2", deaths.get(0).getAsString());
		assertTrue(chat.received(p(3).id(), "Player2 died last night"));
		assertFalse(chat.received(p(3).id(), "Player1"), "the silent one is never mentioned");
	}

	// ------------------------------------------------------------ night cards

	private JsonArray myCards(int n) {
		return chat.lastState(p(n).id()).getAsJsonArray("nightCards");
	}

	@Test
	void aNightCardStaysWithThePlayerInTheOrderItWasPutTogether() {
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"this_player_is\",\"items\":["
			+ "{\"k\":\"player\",\"v\":2},{\"k\":\"character\",\"v\":\"poisoner\"},{\"k\":\"word\",\"v\":\"Evil\"}]}");
		JsonArray cards = myCards(1);
		assertEquals(1, cards.size());
		JsonObject card = cards.get(0).getAsJsonObject();
		assertEquals("storyteller", card.get("from").getAsString());
		assertEquals("this_player_is", card.get("card").getAsString());
		assertEquals("This player is", card.get("title").getAsString());
		List<String> labels = new ArrayList<>();
		card.getAsJsonArray("items").forEach(i -> labels.add(i.getAsJsonObject().get("k").getAsString() + ":" + i.getAsJsonObject().get("label").getAsString()));
		assertEquals(List.of("player:Player2", "character:Poisoner", "word:Evil"), labels);
		// Their game opens it, they are awake, and nobody else has it.
		assertTrue(chat.opened.contains(p(1).id() + " cards -1"), chat.opened.toString());
		assertTrue(seatForHost(1).get("awake").getAsBoolean());
		assertEquals(0, myCards(2).size());
		// The Storyteller sees the same exchange on that seat.
		assertEquals(1, seatForHost(1).getAsJsonArray("exchange").size());
	}

	@Test
	void thePlayerAnswersAndTheStorytellerIsToldAtOnce() {
		controller.handleAction(p(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"word\",\"v\":\"Yes\"}]}");
		assertTrue(chat.texts(p(1).id()).getLast().contains("hasn't shown you a card"), "nothing to answer yet");

		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"make_a_choice\",\"items\":[]}");
		controller.handleAction(p(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":3},{\"k\":\"word\",\"v\":\"Got it\"}]}");
		Line told = chat.lines(host.id()).stream().filter(l -> l.text().contains("Player1 answers")).findFirst().orElseThrow();
		assertTrue(told.text().contains("Player3, Got it"), told.text());
		assertTrue(told.buttons().stream().anyMatch(b -> b.label().equals("[Card]") && b.command().endsWith("st card 1")), "with a way back to their card");
		assertEquals(2, myCards(1).size());
		assertEquals("player", myCards(1).get(1).getAsJsonObject().get("from").getAsString());
		assertEquals(2, seatForHost(1).getAsJsonArray("exchange").size());
		// Someone else's seat is not a way to speak for them, and an empty answer says nothing.
		controller.handleAction(p(1), "{\"a\":\"card.reply\",\"items\":[]}");
		assertEquals(2, myCards(1).size());
	}

	@Test
	void theNightsCardsAreGoneWhenDayComes() {
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"use_your_ability\",\"items\":[]}");
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"custom\",\"items\":[{\"k\":\"word\",\"v\":\"3\"}]}");
		assertEquals(2, myCards(1).size(), "words alone are a card too");
		assertEquals("", myCards(1).get(1).getAsJsonObject().get("card").getAsString());
		controller.next(host);
		assertEquals(0, myCards(1).size());
		assertEquals(0, seatForHost(1).getAsJsonArray("exchange").size());
		controller.handleAction(p(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"word\",\"v\":\"Yes\"}]}");
		assertTrue(chat.texts(p(1).id()).getLast().contains("hasn't shown you a card"));
	}

	@Test
	void aYouAreCardPutTogetherInTheQueueStillTellsThePlayerWhoTheyAre() {
		controller.handleAction(host, "{\"a\":\"assign\",\"seat\":1,\"character\":\"investigator\"}");
		controller.handleAction(host, "{\"a\":\"team\",\"seat\":1,\"team\":\"evil\"}");
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"you_are\",\"items\":["
			+ "{\"k\":\"word\",\"v\":\"Evil\"},{\"k\":\"character\",\"v\":\"investigator\"}]}");
		JsonObject me = chat.lastState(p(1).id()).getAsJsonObject("me");
		assertEquals("investigator", me.getAsJsonObject("char").get("id").getAsString());
		assertEquals("evil", me.get("team").getAsString());
		assertTrue(chat.lines(p(1).id()).stream().anyMatch(l -> l.kind() == Line.Kind.CARD && l.text().equals("You are") && l.detail().equals("Evil, Investigator")));
	}

	// ------------------------------------------------------------ seats, as on the table of the game

	/** A new game in setup, with nobody seated yet. */
	private Controller setup(FakeMessenger messenger) {
		Controller c = new Controller(ServerData.builtInOnly(), messenger, new Random(2), (m, e) -> fail(m, e));
		c.newGame(host, "tb");
		return c;
	}

	private static List<Integer> seatIds(FakeMessenger messenger, UUID who) {
		List<Integer> ids = new ArrayList<>();
		messenger.lastState(who).getAsJsonArray("seats").forEach(s -> ids.add(s.getAsJsonObject().get("id").getAsInt()));
		return ids;
	}

	private static List<String> names(FakeMessenger messenger, UUID who) {
		List<String> names = new ArrayList<>();
		messenger.lastState(who).getAsJsonArray("seats").forEach(s -> names.add(s.getAsJsonObject().get("name").getAsString()));
		return names;
	}

	@Test
	void seatsAreAddedEmptyAndTakenByWhoeverClicksOne() {
		FakeMessenger messenger = new FakeMessenger();
		Controller c = setup(messenger);
		for (int i = 0; i < 5; i++) {
			c.handleAction(host, "{\"a\":\"seat.add\"}");
		}
		assertEquals(List.of("Seat 1", "Seat 2", "Seat 3", "Seat 4", "Seat 5"), names(messenger, host.id()));
		assertTrue(messenger.lastState(host.id()).getAsJsonArray("seats").get(0).getAsJsonObject().get("empty").getAsBoolean());

		Actor ann = new Actor(UUID.randomUUID(), "Ann", false);
		Actor bob = new Actor(UUID.randomUUID(), "Bob", false);
		c.handleAction(ann, "{\"a\":\"seat.claim\",\"seat\":2}");
		assertEquals(List.of("Seat 1", "Ann", "Seat 3", "Seat 4", "Seat 5"), names(messenger, host.id()));
		assertEquals("player", messenger.lastState(ann.id()).get("role").getAsString(), "they are in the game now");
		// A taken seat can't be taken again, nobody sits twice, and the Storyteller doesn't play.
		c.handleAction(bob, "{\"a\":\"seat.claim\",\"seat\":2}");
		assertTrue(messenger.texts(bob.id()).getLast().contains("already sits there"));
		c.handleAction(ann, "{\"a\":\"seat.claim\",\"seat\":3}");
		assertEquals(List.of("Seat 1", "Ann", "Seat 3", "Seat 4", "Seat 5"), names(messenger, host.id()));
		c.handleAction(host, "{\"a\":\"seat.claim\",\"seat\":3}");
		assertTrue(messenger.texts(host.id()).getLast().contains("can't also play"));

		// The game can't start round an empty seat; the empty ones can be cleared away.
		c.handleAction(host, "{\"a\":\"start\"}");
		assertTrue(messenger.texts(host.id()).getLast().contains("is empty"), messenger.texts(host.id()).getLast());
		c.handleAction(host, "{\"a\":\"seat.clear\"}");
		assertEquals(List.of("Ann"), names(messenger, host.id()));
		c.handleAction(host, "{\"a\":\"seat.vacate\",\"seat\":2}");
		assertEquals(List.of("Seat 1"), names(messenger, host.id()), "an empty seat is called by its place in the circle");
		// ...whatever was added or taken away before it.
		c.handleAction(host, "{\"a\":\"seat.add\"}");
		c.handleAction(host, "{\"a\":\"seat.add\"}");
		assertEquals(List.of("Seat 1", "Seat 2", "Seat 3"), names(messenger, host.id()));
		c.handleAction(host, "{\"a\":\"remove\",\"seat\":" + seatIds(messenger, host.id()).get(0) + "}");
		assertEquals(List.of("Seat 1", "Seat 2"), names(messenger, host.id()));
		c.handleAction(host, "{\"a\":\"seat.clear\",\"all\":true}");
		assertEquals(List.of(), names(messenger, host.id()));
	}

	@Test
	void seatsCanBeMovedAndShuffledBeforeTheGame() {
		FakeMessenger messenger = new FakeMessenger();
		Controller c = setup(messenger);
		for (String name : List.of("Ann", "Bob", "Cy", "Di", "Ed")) {
			c.addPlayer(host, UUID.randomUUID(), name);
		}
		c.handleAction(host, "{\"a\":\"seat.move\",\"seat\":1,\"index\":3}");
		assertEquals(List.of("Bob", "Cy", "Di", "Ann", "Ed"), names(messenger, host.id()));
		c.handleAction(host, "{\"a\":\"seat.shuffle\"}");
		List<String> shuffled = names(messenger, host.id());
		assertEquals(5, shuffled.size());
		assertTrue(shuffled.containsAll(List.of("Ann", "Bob", "Cy", "Di", "Ed")));
		c.assign(host, "Ann", "empath");
		c.assign(host, "Bob", "poisoner");
		c.assign(host, "Cy", "washerwoman");
		c.assign(host, "Di", "imp");
		c.assign(host, "Ed", "investigator");
		c.start(host);
		c.handleAction(host, "{\"a\":\"seat.shuffle\"}");
		assertEquals(shuffled, names(messenger, host.id()), "the circle is fixed once the game has begun");
	}

	// ------------------------------------------------------------ whispers, and the day's timer

	@Test
	void playersWhisperOnlyToTheirNeighboursAndOnlyWhileBothSit() {
		Set<UUID> sitting = new HashSet<>();
		players.forEach(a -> sitting.add(a.id()));
		// Player1 sits between Player5 and Player2.
		assertNull(controller.whisperRefusal(p(1).id(), p(2).id(), sitting::contains));
		assertNull(controller.whisperRefusal(p(1).id(), p(5).id(), sitting::contains), "the circle closes on itself");
		assertTrue(controller.whisperRefusal(p(1).id(), p(3).id(), sitting::contains).contains("Player5 and Player2"));
		sitting.remove(p(2).id());
		assertTrue(controller.whisperRefusal(p(1).id(), p(2).id(), sitting::contains).contains("Player2 isn't in their seat"));
		assertTrue(controller.whisperRefusal(p(2).id(), p(1).id(), sitting::contains).contains("Sit in your seat"));
		// The Storyteller, and people who aren't playing, are left alone.
		UUID outsider = UUID.randomUUID();
		assertNull(controller.whisperRefusal(host.id(), p(3).id(), sitting::contains));
		assertNull(controller.whisperRefusal(p(3).id(), host.id(), sitting::contains));
		assertNull(controller.whisperRefusal(outsider, UUID.randomUUID(), sitting::contains));
		assertNotNull(controller.whisperRefusal(outsider, p(1).id(), sitting::contains), "but nobody outside whispers to a player");
		// Before a game starts, and after it ends, whispers are Minecraft's own again.
		controller.endGame(host);
		assertNull(controller.whisperRefusal(p(1).id(), p(3).id(), sitting::contains));
	}

	// ------------------------------------------------------------ marking a player for execution

	@Test
	void theStorytellerMarksAPlayerForExecutionOrClearsTheMark() {
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"mark\",\"seat\":3}");
		assertEquals(3, chat.lastState(host.id()).get("aboutToDie").getAsInt());
		assertTrue(chat.received(p(1).id(), "Player3 is marked for execution."));
		controller.handleAction(host, "{\"a\":\"mark\"}");
		assertTrue(chat.lastState(host.id()).get("aboutToDie").isJsonNull());
		assertTrue(chat.received(p(1).id(), "Nobody is marked for execution now."));
		// Marked by hand, they are the one executed at dusk.
		controller.handleAction(host, "{\"a\":\"mark\",\"seat\":4}");
		controller.next(host);
		assertFalse(seatForHost(4).get("alive").getAsBoolean());
	}
}
