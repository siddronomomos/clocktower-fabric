package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Writes realistic grimoire states to build/uitest, made by the real controller,
 * for the development-only screenshot run ({@code gradlew runUiScreenshots}).
 */
class UiSamples {
	private static final Path OUT = Path.of("build", "uitest");
	private static final String[] NAMES = {"Notch", "TheOneAndOnly", "Papa", "jeb_", "Dinnerbone", "ABCDEFGHIJKLMNOP",
		"Grumm", "Alex", "Steve", "xXDragonSlayerXx", "Moo", "Kat", "Lily", "Bo", "TheChosenOne"};

	private record Table(Controller controller, FakeMessenger chat, Actor host, List<Actor> players) {
	}

	private static Table table(int count) {
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(3), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
		controller.newGame(host, "tb");
		List<Actor> players = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			Actor p = new Actor(UUID.randomUUID(), NAMES[i], false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
		}
		return new Table(controller, chat, host, players);
	}

	private static void write(String name, FakeMessenger chat, UUID who) throws IOException {
		Files.createDirectories(OUT);
		Files.writeString(OUT.resolve(name), chat.lastState(who).toString());
	}

	/**
	 * A game on an official script, if this PC has the toolmaker files in run/config/clocktower/botc
	 * (they are never part of the repository).
	 */
	@Test
	void writeOfficialScriptSamples() throws IOException {
		Path local = Path.of("run", "config", "clocktower");
		org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(local.resolve("botc").resolve("roles.json")), "no local botc files");
		FakeMessenger chat = new FakeMessenger();
		Controller c = new Controller(ServerData.load(local), chat, new Random(5), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
		c.newGame(host, "tb");
		List<Actor> players = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			Actor p = new Actor(UUID.randomUUID(), NAMES[i], false);
			players.add(p);
			c.addPlayer(host, p.id(), p.name());
		}
		c.deal(host);
		c.start(host);
		c.next(host);
		c.kill(host, "Grumm");
		Actor jeb = players.get(3);
		String[] guesses = {"imp", "washerwoman", "poisoner", null, "empath", "butler", "slayer", "baron"};
		for (int i = 0; i < guesses.length; i++) {
			if (guesses[i] != null) {
				c.guess(jeb, i + 1, guesses[i]);
			}
		}
		c.addToken(host, "Papa", "Poisoned", "poisoned", "poisoner");
		c.addToken(host, "Moo", "Red herring", "none", "fortuneteller");
		c.addToken(host, "Kat", "Is the Drunk", "drunk", "drunk");
		c.addToken(host, "Kat", "said they're the Chef", "none", null);
		c.addToken(host, "Steve", "Safe", "protected", "monk");
		c.addToken(host, "Steve", "Townsfolk", "none", "washerwoman");
		c.addToken(host, "Steve", "Wrong", "none", "washerwoman");
		c.nominate(host, "Notch", "Papa");
		for (Actor voter : players.subList(4, 9)) {
			c.vote(voter, true);
		}
		c.startClock(host);
		for (int i = 0; i < 60 + 20 * 7 + 5; i++) {
			c.tick();
		}
		write("9-storyteller-12-official.json", chat, host.id());
		write("9b-storyteller-12-official-selected.json", chat, host.id());
		c.addNote(jeb, 1, "Is the Demon", "imp");
		c.addNote(jeb, 3, "Poisoned", "poisoner");
		c.addNote(jeb, 3, "voted twice", null);
		write("9c-player-12-official.json", chat, jeb.id());
		write("9f-player-12-official-tokens.json", chat, jeb.id());
		write("9d-storyteller-12-official-picker.json", chat, host.id());
		write("9d2-storyteller-12-official-picker-travellers.json", chat, host.id());
		write("9d3-storyteller-12-official-picker-fabled.json", chat, host.id());
		write("9d4-storyteller-12-official-picker-loric.json", chat, host.id());
		write("9e-storyteller-12-official-tokens.json", chat, host.id());
		write("9g-storyteller-12-official-settings.json", chat, host.id());
		write("9h-storyteller-12-official-menu.json", chat, host.id());

		// The night helper on night 2: the dead and those with nothing to do greyed, and an Empath (or Fortune
		// Teller) who is poisoned, so the true answer comes with what may change it.
		FakeMessenger nightChat = new FakeMessenger();
		Controller n = new Controller(ServerData.load(local), nightChat, new Random(11), (m, e) -> fail(m, e));
		n.newGame(host, "tb");
		for (int i = 0; i < 12; i++) {
			n.addPlayer(host, UUID.randomUUID(), NAMES[i]);
		}
		n.deal(host);
		n.start(host);
		n.next(host);
		n.kill(host, NAMES[7]); // with this deal, the Monk: greyed tonight, "dead"
		n.next(host); // night 2
		com.google.gson.JsonObject st = nightChat.lastState(host.id());
		for (var e : st.getAsJsonArray("seats")) {
			com.google.gson.JsonObject seat = e.getAsJsonObject();
			String id = seat.has("char") && seat.get("char").isJsonObject() ? seat.getAsJsonObject("char").get("id").getAsString() : "";
			int seatId = seat.get("id").getAsInt();
			if ((id.equals("empath") || id.equals("fortuneteller")) && seat.get("alive").getAsBoolean()) {
				n.addToken(host, seat.get("name").getAsString(), "Poisoned", "poisoned", "poisoner");
				String targets = id.equals("fortuneteller") ? "[1,2]" : "[]";
				n.handleAction(host, "{\"a\":\"act\",\"seat\":" + seatId + ",\"targets\":" + targets + "}");
				break;
			}
		}
		write("9i-storyteller-12-official-night-helper.json", nightChat, host.id());
	}

	@Test
	void writeSamples() throws IOException {
		// A 15-player day: deaths, a marked player, tokens, notes, and the voting clock half way round.
		Table big = table(15);
		Controller c = big.controller();
		c.deal(big.host());
		c.start(big.host());
		c.addToken(big.host(), "Papa", "Poisoned", "poisoned");
		c.addToken(big.host(), "Papa", "Is the Demon", "none");
		c.addToken(big.host(), "Papa", "Red herring", "none");
		c.addToken(big.host(), "Notch", "Protected", "protected");
		c.next(big.host());
		c.kill(big.host(), "Alex");
		c.kill(big.host(), "Lily");
		c.nominate(big.host(), "Notch", "Papa");
		for (String voter : List.of("jeb_", "Dinnerbone", "Steve", "Grumm", "Moo", "Kat", "Alex", "Bo", "TheChosenOne")) {
			c.vote(big.players().stream().filter(p -> p.name().equals(voter)).findFirst().orElseThrow(), true);
		}
		c.closeVote(big.host());
		c.nominate(big.host(), "TheOneAndOnly", "Kat");
		for (String voter : List.of("jeb_", "Dinnerbone", "Moo")) {
			c.vote(big.players().stream().filter(p -> p.name().equals(voter)).findFirst().orElseThrow(), true);
		}
		c.startClock(big.host());
		for (int i = 0; i < 60 + 20 * 5 + 10; i++) {
			c.tick();
		}
		Actor jeb = big.players().get(3);
		c.guess(jeb, 1, "imp");
		c.addNote(jeb, 2, "claims Ravenkeeper, voted for Papa");
		c.addNote(jeb, 2, "trust?");
		c.follow(big.host(), 5);
		write("1-storyteller-15-vote.json", big.chat(), big.host().id());
		write("1b-storyteller-15-vote-closed.json", big.chat(), big.host().id());
		write("1c-storyteller-15-vote-menu.json", big.chat(), big.host().id());
		write("2-player-15-vote.json", big.chat(), jeb.id());

		// A first night with 9 players: night sheet, an open ability prompt and a warning.
		Table night = table(9);
		Controller n = night.controller();
		n.deal(night.host());
		n.start(night.host());
		n.handleAction(night.host(), "{\"a\":\"prompt\",\"seat\":2}");
		n.kill(night.host(), "Papa");
		n.handleAction(night.host(), "{\"a\":\"wake\",\"seat\":3}");
		write("3-storyteller-9-night.json", night.chat(), night.host().id());
		write("6-storyteller-9-night-selected.json", night.chat(), night.host().id());

		// Someone outside that game opens their grimoire while its Storyteller is offline.
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", true);
		n.playerLeft(night.host().id());
		n.requestState(passerby);
		write("7-lobby-game-running.json", night.chat(), passerby.id());

		// Setup with 7 players, and a 5-player game from a player's side.
		Table setup = table(7);
		write("4-storyteller-7-setup.json", setup.chat(), setup.host().id());
		Table small = table(5);
		small.controller().deal(small.host());
		small.controller().start(small.host());
		small.controller().next(small.host());
		write("5-player-5-day.json", small.chat(), small.players().get(0).id());
		small.controller().nominate(small.host(), "Notch", "Papa");
		write("8-storyteller-5-day-selected.json", small.chat(), small.host().id());
		assertTrue(Files.exists(OUT.resolve("5-player-5-day.json")));
	}
}
