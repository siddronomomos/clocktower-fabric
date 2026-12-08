package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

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
 * What playing a whole game through the screens turned up: who dies or comes back to life in the night is the town's
 * to learn at dawn, not the moment the Storyteller clicks; and someone who joins a game that is under way (a Traveller,
 * a substitute, someone taking an empty seat) gets its items and a seat at once, while whoever leaves it gives the items
 * back.
 */
class FourthPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final Actor watcher = new Actor(UUID.randomUUID(), "Watcher", false);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian"};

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
		controller.newGame(host, "tb");
		for (int i = 1; i <= CHARACTERS.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"nightDeaths\":{\"style\":\"reaper\"}}}");
		controller.start(host);
		controller.watch(watcher);
		controller.requestState(watcher);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	private List<String> matching(String text) {
		return commands.stream().filter(c -> c.contains(text)).toList();
	}

	private static JsonObject seat(JsonObject state, int id) {
		for (JsonElement seat : state.getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("id").getAsInt() == id) {
				return seat.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + id);
	}

	/** Whether this person's grimoire has the player in that seat alive. */
	private boolean alive(Actor who, int seatId) {
		return seat(chat.lastState(who.id()), seatId).get("alive").getAsBoolean();
	}

	private int seatOf(int n) {
		return seatOf("Player" + n);
	}

	private int seatOf(String name) {
		for (JsonElement seat : chat.lastState(host.id()).getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("name").getAsString().equals(name)) {
				return seat.getAsJsonObject().get("id").getAsInt();
			}
		}
		throw new AssertionError("no " + name);
	}

	// ------------------------------------------------------------ the night keeps its secrets until dawn

	@Test
	void aDeathInTheNightIsTheTownsToLearnAtDawn() {
		int seat = seatOf(2);
		int threshold = chat.lastState(p(1).id()).get("threshold").getAsInt();
		commands.clear();
		controller.kill(host, "Player2");
		ticks(2);
		assertFalse(alive(host, seat), "the Grimoire has them dead");
		assertEquals(threshold - 1, chat.lastState(host.id()).get("threshold").getAsInt(), "and counts the votes without them");
		assertTrue(alive(p(1), seat), "another player doesn't see it");
		assertTrue(alive(p(2), seat), "nor do they themself: they wake up dead");
		assertEquals(threshold, chat.lastState(p(1).id()).get("threshold").getAsInt(), "the votes needed don't give it away");
		assertTrue(matching("ct_cushion,tag=ct_s" + seat).isEmpty() && matching("ct_label,tag=ct_s" + seat).isEmpty(),
			"their seat in the world stays as it was: " + commands);
		chat.clear();
		controller.circle(p(1));
		assertTrue(chat.received(p(1).id(), "Player2 (alive"), chat.texts(p(1).id()).toString());
		controller.circle(host);
		assertTrue(chat.received(host.id(), "Player2 (dead"), "the Storyteller is told how it is");

		controller.next(host); // dawn
		assertFalse(alive(p(1), seat), "at dawn everyone knows");
		assertFalse(alive(p(2), seat));
		assertEquals(threshold - 1, chat.lastState(p(1).id()).get("threshold").getAsInt());
		assertTrue(chat.received(p(1).id(), "Player2 died last night."));
		// Their seat turns in the death's show, not before: it keeps its look until the reaper strikes.
		assertTrue(matching("ct_cushion,tag=ct_s" + seat).isEmpty(), "not yet: " + matching("ct_cushion,tag=ct_s" + seat));
		ticks(45 + Controller.NIGHT_DEATH_TICKS);
		assertFalse(matching("ct_cushion,tag=ct_s" + seat).isEmpty(), "the show turns their cushion");
	}

	@Test
	void aQuietKillInTheNightPutsTheGrimoireRightForEveryoneAtOnce() {
		int seat = seatOf(3);
		controller.kill(host, "Player3", true);
		ticks(2);
		assertFalse(alive(host, seat));
		assertFalse(alive(p(1), seat), "nothing to wait for: it was never the night's doing");
		chat.clear();
		commands.clear();
		controller.next(host); // dawn
		ticks(200);
		assertTrue(chat.received(p(1).id(), "Nobody died last night."));
		assertTrue(matching("ct_night").isEmpty(), "and no show");
	}

	@Test
	void backToLifeInTheNightIsToldAndShownAtDawnAfterTheDeaths() {
		int seat = seatOf(2);
		controller.next(host); // day 1
		controller.kill(host, "Player2"); // by day: everyone sees it at once
		ticks(2);
		assertFalse(alive(p(1), seat));
		controller.next(host); // night 2
		commands.clear();
		chat.clear();
		controller.revive(host, "Player2");
		controller.kill(host, "Player5");
		ticks(Revival.REVIVE_END + 20);
		assertTrue(alive(host, seat), "the Grimoire has them alive");
		assertFalse(alive(p(1), seat), "the town still takes them for dead");
		assertFalse(alive(p(2), seat));
		assertTrue(matching("ct_revive").isEmpty(), "no angel in the night");
		assertFalse(chat.received(p(1).id(), "come back to life"));

		controller.next(host); // dawn
		assertTrue(alive(p(1), seat), "at dawn everyone knows");
		assertTrue(chat.received(p(1).id(), "Player5 died last night."));
		assertTrue(chat.received(p(1).id(), "Player2 has come back to life."));
		ticks(45);
		assertFalse(matching("\"ct_night_" + seatOf(5) + "\"").isEmpty(), "the death is shown first");
		assertTrue(matching("\"ct_revive_" + seat + "\"").isEmpty(), "the revival waits for it");
		ticks(Controller.NIGHT_DEATH_TICKS);
		assertFalse(matching("\"ct_revive_" + seat + "\"").isEmpty(), "then they are seen coming back");
		assertEquals("[\"Player2\"]", chat.lastState(host.id()).get("nightRevivals").toString());
	}

	@Test
	void deadAtDuskRevivedAndKilledAgainIsNoneOfTheTownsBusiness() {
		int seat = seatOf(2);
		controller.next(host); // day 1
		controller.kill(host, "Player2");
		controller.next(host); // night 2
		boolean ghost = seat(chat.lastState(p(1).id()), seat).get("ghost").getAsBoolean();
		controller.revive(host, "Player2");
		ticks(2);
		assertEquals(ghost, seat(chat.lastState(p(1).id()), seat).get("ghost").getAsBoolean(), "their ghost vote looks as it did");
		controller.kill(host, "Player2");
		ticks(2);
		assertFalse(alive(p(1), seat));
		chat.clear();
		commands.clear();
		controller.next(host); // dawn: dead at dusk, dead at dawn
		ticks(200);
		assertTrue(chat.received(p(1).id(), "Nobody died last night."), chat.texts(p(1).id()).toString());
		assertFalse(chat.received(p(1).id(), "come back to life"));
		assertTrue(matching("ct_night").isEmpty() && matching("ct_revive").isEmpty(), "nothing to show");
		assertEquals("[]", chat.lastState(host.id()).get("nightDeaths").toString());
	}

	// ------------------------------------------------------------ joining a game that is under way

	@Test
	void aTravellerWhoJoinsMidGameGetsTheItemsAndASeatAndWhoeverWasSittingSitsDownAgain() {
		controller.next(host); // day 1
		Actor tess = new Actor(UUID.randomUUID(), "Tess", false);
		commands.clear();
		controller.addTraveller(host, tess.id(), tess.name(), "scapegoat", "good");
		assertEquals(3, matching("execute as " + tess.id() + " unless items entity @s container.*").size(), "the three items, at once");
		int seat = seatOf("Tess");
		// The circle is laid again for eight seats. Whoever was sitting is noted before their cushion goes...
		int noted = commands.indexOf("execute as @e[type=minecraft:cushion,tag=ct_seat] on passengers run tag @s add ct_reseat");
		int laid = commands.indexOf(matching("summon minecraft:cushion").getFirst());
		assertTrue(noted >= 0 && noted < laid, "noted first, then laid again");
		// ...and sits down again in their new one; whoever was up and about is left alone.
		for (int n = 1; n <= CHARACTERS.length; n++) {
			String again = "execute as " + p(n).id() + " if entity @s[tag=ct_reseat] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seatOf(n) + ",limit=1]";
			assertTrue(commands.indexOf(again) > laid, "Player" + n + " sits down again: " + again);
		}
		// The Traveller is taken to their seat.
		assertTrue(commands.contains("execute as " + tess.id() + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat + ",limit=1]"),
			"and the Traveller is sat in theirs");
	}

	@Test
	void aSubstituteGetsTheItemsAndTheSeatAndWhoeverLeftKeepsNothing() {
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		commands.clear();
		controller.substitute(host, "Player3", newcomer.id(), newcomer.name());
		assertEquals(3, matching("execute as " + p(3).id() + " run clear @s *[minecraft:custom_data~{clocktower_ui:").size(), "the three items go with the seat");
		assertEquals(3, matching("execute as " + newcomer.id() + " unless items entity @s container.*").size());
		assertTrue(commands.contains("execute as " + newcomer.id() + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seatOf("Newcomer") + ",limit=1]"),
			"sat in the seat they took over");
		assertTrue(matching("summon minecraft:cushion").isEmpty(), "the circle has the same seats: it isn't laid again");
		// Whoever left gets up from it: a cushion takes whoever is put on it, so they would be sitting in each other.
		String up = "execute as " + p(3).id() + " on vehicle if entity @s[tag=ct_seat,tag=ct_s" + seatOf("Newcomer") + "] run ride " + p(3).id() + " dismount";
		assertEquals(1, commands.stream().filter(up::equals).count(), "the one who left gets up from the seat, once: " + up);
		commands.clear();
		ticks(40);
		assertTrue(matching("execute as " + p(3).id() + " on vehicle").isEmpty(), "and isn't told to again");
	}

	@Test
	void whoeverIsTakenOutOfASeatGivesBackTheItemsAndWhoeverTakesItGetsThemAndTheSeat() {
		int seat = seatOf(5);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"seat.vacate\",\"seat\":" + seat + "}");
		assertEquals(3, matching("execute as " + p(5).id() + " run clear @s *[minecraft:custom_data~{clocktower_ui:").size(), "the three items go with the seat");
		commands.clear();
		controller.claimSeat(watcher, seat);
		assertEquals(3, matching("execute as " + watcher.id() + " unless items entity @s container.*").size(), "the three items, at once");
		assertTrue(commands.contains("execute as " + watcher.id() + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat + ",limit=1]"),
			"and they are sat in it");
	}

	@Test
	void aTravellerWhoLeavesGivesBackTheItems() {
		controller.next(host); // day 1
		Actor tess = new Actor(UUID.randomUUID(), "Tess", false);
		controller.addTraveller(host, tess.id(), tess.name(), "scapegoat", "good");
		commands.clear();
		controller.travellerLeaves(host, "Tess");
		assertEquals(3, matching("execute as " + tess.id() + " run clear @s *[minecraft:custom_data~{clocktower_ui:").size());
	}

	@Test
	void whoeverIsTakenOutOfASeatGetsUpFromIt() {
		int seat = seatOf(5);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"seat.vacate\",\"seat\":" + seat + "}");
		ticks(2);
		String up = "execute as " + p(5).id() + " on vehicle if entity @s[tag=ct_seat,tag=ct_s" + seat + "] run ride " + p(5).id() + " dismount";
		assertTrue(commands.contains(up), "the seat is empty, and nobody sits in it: " + commands);
	}

	@Test
	void someoneWatchingSeesWhatTheTownSees() {
		int seat = seatOf(2);
		controller.kill(host, "Player2");
		ticks(2);
		JsonObject lobby = chat.lastState(watcher.id());
		assertNotNull(lobby, "the watcher has the lobby's state");
		assertTrue(seat(lobby, seat).get("alive").getAsBoolean(), "alive until dawn");
		controller.next(host);
		ticks(2);
		assertFalse(seat(chat.lastState(watcher.id()), seat).get("alive").getAsBoolean());
	}
}
