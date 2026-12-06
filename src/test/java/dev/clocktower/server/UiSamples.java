package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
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
	 * A game on an official script (Trouble Brewing, from the data that comes with the mod, or from newer files in
	 * run/config/clocktower/botc if this PC has them).
	 */
	@Test
	void writeOfficialScriptSamples() throws IOException {
		Path local = Path.of("run", "config", "clocktower");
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
		// The same two, with the Storyteller and two players talking: their pictures are ringed in orange.
		write("9c2-player-12-official-talking-closed.json", chat, jeb.id());
		write("9c3-storyteller-12-official-talking-closed.json", chat, host.id());
		write("9f-player-12-official-tokens.json", chat, jeb.id());
		write("9d-storyteller-12-official-picker.json", chat, host.id());
		write("9d2-storyteller-12-official-picker-travellers.json", chat, host.id());
		write("9d3-storyteller-12-official-picker-fabled.json", chat, host.id());
		write("9d4-storyteller-12-official-picker-loric.json", chat, host.id());
		write("9e-storyteller-12-official-tokens.json", chat, host.id());
		write("9g-storyteller-12-official-settings.json", chat, host.id());
		write("9h-storyteller-12-official-menu.json", chat, host.id());
		// The frame of the grimoire: the table alone, the edge tabs and the cog.
		c.addFabled(host, "angel");
		c.addFabled(host, "doomsayer");
		write("9m-storyteller-12-official-closed.json", chat, host.id());
		write("9n-storyteller-12-official-npcs-closed.json", chat, host.id());
		write("9o-storyteller-12-official-bluffs-scriptsheet.json", chat, host.id());
		write("9p-storyteller-12-official-text-closed-cog.json", chat, host.id());
		c.handleAction(jeb, "{\"a\":\"mybluff\",\"slot\":0,\"character\":\"washerwoman\"}");
		c.handleAction(jeb, "{\"a\":\"mybluff\",\"slot\":2,\"character\":\"soldier\"}");
		write("9q-player-12-official-bluffs-firstnightwide.json", chat, jeb.id());
		write("9r-player-12-official-closed.json", chat, jeb.id());

		// Setting up, as in the app: seats (two of them still empty), the edition, the characters to deal.
		FakeMessenger setupChat = new FakeMessenger();
		Controller setup = new Controller(ServerData.load(local), setupChat, new Random(7), (m, e) -> fail(m, e));
		setup.newGame(host, "tb");
		for (int i = 0; i < 7; i++) {
			setup.addPlayer(host, UUID.randomUUID(), NAMES[i]);
		}
		setup.handleAction(host, "{\"a\":\"seat.add\"}");
		setup.handleAction(host, "{\"a\":\"seat.add\"}");
		write("9u-storyteller-setup-seatsmode-closed.json", setupChat, host.id());
		write("9v-storyteller-setup-charpick.json", setupChat, host.id());
		write("9w-storyteller-setup-edition.json", setupChat, host.id());
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		setup.requestState(passerby);
		write("9x-lobby-setup-claim.json", setupChat, passerby.id());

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
		// As the night begins the helper is on its first step: the Poisoner, whose choice it waits for.
		write("9i0-storyteller-12-official-night-helper-ask.json", nightChat, host.id());
		com.google.gson.JsonObject st = nightChat.lastState(host.id());
		com.google.gson.JsonObject poisoner = null;
		com.google.gson.JsonObject reader = null;
		for (var e : st.getAsJsonArray("seats")) {
			com.google.gson.JsonObject seat = e.getAsJsonObject();
			String id = seat.has("char") && seat.get("char").isJsonObject() ? seat.getAsJsonObject("char").get("id").getAsString() : "";
			if (id.equals("poisoner") && seat.get("alive").getAsBoolean()) {
				poisoner = seat;
			}
			if ((id.equals("empath") || id.equals("fortuneteller")) && seat.get("alive").getAsBoolean() && reader == null) {
				reader = seat;
			}
		}
		if (reader != null) {
			int seatId = reader.get("id").getAsInt();
			if (poisoner != null) {
				// The Poisoner is asked and answers on their card: the poison is there to apply, and the helper has moved on.
				Actor poisonerPlayer = new Actor(UUID.fromString(poisoner.get("uuid").getAsString()), poisoner.get("name").getAsString(), false);
				n.handleAction(host, "{\"a\":\"card\",\"seat\":" + poisoner.get("id").getAsInt() + ",\"card\":\"make_a_choice\",\"items\":[]}");
				n.handleAction(poisonerPlayer, "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":" + seatId + "}]}");
				write("9i1-storyteller-12-official-night-helper-apply.json", nightChat, host.id());
				n.handleAction(host, "{\"a\":\"apply\",\"id\":"
					+ nightChat.lastState(host.id()).getAsJsonArray("suggestions").get(0).getAsJsonObject().get("id").getAsInt() + "}");
			} else {
				n.addToken(host, reader.get("name").getAsString(), "Poisoned", "poisoned", "poisoner");
			}
			// On to the player who learns something: poisoned, so the true answer comes with what may change it.
			n.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:" + seatId + "\"}");
			String id = reader.getAsJsonObject("char").get("id").getAsString();
			if (id.equals("fortuneteller")) {
				n.handleAction(host, "{\"a\":\"act\",\"seat\":" + seatId + ",\"targets\":[1,2]}");
			}
		}
		write("9i-storyteller-12-official-night-helper.json", nightChat, host.id());
		write("9j-storyteller-12-official-nightcard.json", nightChat, host.id());
		write("9s-storyteller-12-official-night-othernights.json", nightChat, host.id());
		write("9t-storyteller-12-official-night-othernightswide.json", nightChat, host.id());

		// Cards go back and forth with that player: what the Storyteller sees of it, and what the player sees.
		com.google.gson.JsonObject woken = null;
		for (var e : nightChat.lastState(host.id()).getAsJsonArray("seats")) {
			String id = e.getAsJsonObject().has("char") && e.getAsJsonObject().get("char").isJsonObject()
				? e.getAsJsonObject().getAsJsonObject("char").get("id").getAsString() : "";
			if ((id.equals("empath") || id.equals("fortuneteller")) && e.getAsJsonObject().get("alive").getAsBoolean() && woken == null) {
				woken = e.getAsJsonObject();
			}
		}
		if (woken != null) {
			int seat = woken.get("id").getAsInt();
			Actor player = new Actor(UUID.fromString(woken.get("uuid").getAsString()), woken.get("name").getAsString(), false);
			n.handleAction(host, "{\"a\":\"card\",\"seat\":" + seat + ",\"card\":\"use_your_ability\",\"items\":[]}");
			n.handleAction(player, "{\"a\":\"card.reply\",\"items\":[{\"k\":\"word\",\"v\":\"Yes\"},{\"k\":\"player\",\"v\":1},{\"k\":\"player\",\"v\":2}]}");
			n.handleAction(host, "{\"a\":\"card\",\"seat\":" + seat + ",\"card\":\"this_player_is\",\"items\":["
				+ "{\"k\":\"player\",\"v\":1},{\"k\":\"character\",\"v\":\"imp\"},{\"k\":\"word\",\"v\":\"Evil\"}]}");
			write("9k-storyteller-12-official-nightcard-exchange.json", nightChat, host.id());
			write("9l-player-12-official-mycards.json", nightChat, player.id());
		}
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

		// A day with two hands up to speak, one of them a player whose alignment changed without their being told.
		Table talk = table(5);
		talk.controller().deal(talk.host());
		talk.controller().start(talk.host());
		talk.controller().next(talk.host());
		talk.controller().toggleHand(talk.players().get(2));
		talk.controller().toggleHand(talk.players().get(4));
		String papaIs = "good";
		for (var e : talk.chat().lastState(talk.host().id()).getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("name").getAsString().equals("Papa")) {
				papaIs = e.getAsJsonObject().get("team").getAsString();
			}
		}
		talk.controller().setTeam(talk.host(), "Papa", papaIs.equals("good") ? "evil" : "good");
		write("8b-storyteller-5-day-hands-selected.json", talk.chat(), talk.host().id());
		write("8e-storyteller-5-day-shortmenu-closed.json", talk.chat(), talk.host().id());
		write("8c-player-5-day-hands.json", talk.chat(), talk.players().get(0).id());
		write("8d-player-5-day-ping.json", talk.chat(), talk.players().get(0).id());
		assertTrue(Files.exists(OUT.resolve("5-player-5-day.json")));
	}

	/**
	 * The third play-test's screens: the Town (seats, homes, doors and places), the Grimoire shown to a Spy, the
	 * chooser with the Drunk in it, and the end of a game with some characters revealed.
	 */
	@Test
	void writeThirdRoundSamples() throws IOException {
		Path local = Path.of("run", "config", "clocktower");
		FakeMessenger chat = new FakeMessenger();
		Controller c = new Controller(ServerData.load(local), chat, new Random(11), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
		double[] at = {0.5, 64, 0.5};
		float[] yaw = {0};
		c.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public java.util.Optional<Location> locationOf(UUID id) {
				return java.util.Optional.of(new Location("minecraft:overworld", at[0], at[1], at[2], yaw[0]));
			}
		}, null);
		c.newGame(host, "tb");
		List<Actor> players = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			Actor p = new Actor(UUID.randomUUID(), NAMES[i], false);
			players.add(p);
			c.addPlayer(host, p.id(), p.name());
		}
		// The town: a circle, a few homes with their doors, one seat of its own, two public places.
		c.setCircle(host, "minecraft:overworld", 120, 71, -44);
		for (int i = 0; i < 6; i++) {
			at[0] = 100 + i * 9.0;
			at[2] = -70;
			yaw[0] = 180;
			if (i != 3) {
				c.handleAction(host, "{\"a\":\"town.set\",\"what\":\"home\",\"index\":" + i + "}");
			}
			at[2] = -66;
			if (i != 3 && i != 4) {
				c.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":" + i + "}");
			}
		}
		at[0] = 126;
		at[2] = -40;
		c.handleAction(host, "{\"a\":\"town.set\",\"what\":\"seat\",\"index\":2}");
		at[0] = 88;
		at[2] = -20;
		yaw[0] = 90;
		c.handleAction(host, "{\"a\":\"place.add\",\"name\":\"Graveyard\"}");
		at[0] = 140;
		yaw[0] = 270;
		c.handleAction(host, "{\"a\":\"place.add\",\"name\":\"Church\"}");
		write("9y-storyteller-setup-town.json", chat, host.id());

		// The chooser with the Drunk chosen: it is an Outsider of the town, and one more Townsfolk is dealt.
		c.handleAction(host, "{\"a\":\"deal.chosen\",\"characters\":[\"washerwoman\",\"librarian\",\"chef\",\"empath\",\"monk\",\"slayer\","
			+ "\"spy\",\"imp\",\"drunk\"]}");
		write("9y2-storyteller-setup-charpick-drunk.json", chat, host.id());
		write("9y3-storyteller-setup-drunk-token-closed.json", chat, host.id());

		// A night: the Storyteller shows the Spy the Grimoire.
		c.handleAction(host, "{\"a\":\"bluffs\",\"characters\":[\"soldier\",\"mayor\",\"ravenkeeper\"]}");
		c.start(host);
		c.addToken(host, "Papa", "Poisoned", "poisoned", "poisoner");
		Actor spy = null;
		for (var e : chat.lastState(host.id()).getAsJsonArray("seats")) {
			if (e.getAsJsonObject().getAsJsonObject("char").get("id").getAsString().equals("spy")) {
				String name = e.getAsJsonObject().get("name").getAsString();
				spy = players.stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow();
				c.handleAction(host, "{\"a\":\"grimoire.show\",\"seat\":" + e.getAsJsonObject().get("id").getAsInt() + "}");
			}
		}
		assertNotNull(spy);
		write("9z-player-night-showngrimoire.json", chat, spy.id());

		// The game has ended, and evil won: the grimoire's reveal. First with every token still face down (the reveal can
		// still be cancelled), then with three players revealed, then with the result shown too.
		c.next(host);
		c.declareWinner(host, "evil", "The last good player gave up.");
		write("9z0-storyteller-ended-reveal-begins-closed.json", chat, host.id());
		write("9z1-player-ended-reveal-begins-closed.json", chat, players.get(0).id());
		for (int seat : new int[] {2, 5, 7}) {
			c.handleAction(host, "{\"a\":\"show.character\",\"seat\":" + seat + "}");
		}
		// (A token turns over in the grimoires when its reveal's light lands on the seat.)
		for (int i = 0; i < Controller.REVEAL_TURNS; i++) {
			c.tick();
		}
		write("9za-storyteller-ended-reveal.json", chat, host.id());
		write("9zb-storyteller-ended-reveal-closed.json", chat, host.id());
		write("9zc-player-ended-reveal-closed.json", chat, players.get(0).id());
		c.handleAction(host, "{\"a\":\"show.result\"}");
		write("9zd-storyteller-ended-reveal-result-closed.json", chat, host.id());
		write("9ze-player-ended-reveal-result-closed.json", chat, players.get(0).id());
		assertTrue(Files.exists(OUT.resolve("9ze-player-ended-reveal-result-closed.json")));
	}

	/** A game on that script, started (the first night), with these characters in seats 1, 2, ... */
	private static Table seated(String script, String... characters) {
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(3), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
		controller.newGame(host, script);
		List<Actor> players = new ArrayList<>();
		for (int i = 0; i < characters.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), NAMES[i], false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), characters[i]);
		}
		controller.start(host);
		return new Table(controller, chat, host, players);
	}

	private static void nightStep(Table t, int seat) {
		t.controller().handleAction(t.host(), "{\"a\":\"night.go\",\"key\":\"character:" + seat + "\"}");
	}

	/**
	 * The night helper on the steps that ask for more than players: a character too (a Gambler), a choice the
	 * Storyteller enters themself (a dead Moonchild's), the Grimoire to show (the Spy), and suggestions of which one is
	 * to be applied (a Sailor's drink, a Fool's first death); and the warning before an execution that shouldn't kill.
	 */
	@Test
	void writeNightHelperChoiceSamples() throws IOException {
		String[] bmr = {"gambler", "sailor", "chambermaid", "po", "moonchild", "fool", "devilsadvocate", "innkeeper", "courtier"};
		Table t = seated("bmr", bmr);
		Controller c = t.controller();
		Actor host = t.host();
		// The first night: the Sailor drinks with the Chambermaid; either may be the drunk one.
		nightStep(t, 2);
		c.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		write("9i2-storyteller-9-night-helper-eitheror.json", t.chat(), host.id());
		c.handleAction(host, "{\"a\":\"apply\",\"id\":" + t.chat().lastState(host.id()).getAsJsonArray("suggestions").get(0).getAsJsonObject().get("id").getAsInt() + "}");
		// The Courtier: a character, and no player.
		nightStep(t, 9);
		write("9i3-storyteller-9-night-helper-character-only.json", t.chat(), host.id());
		// The Devil's Advocate protects the Fool, who is then marked for execution: dusk warns.
		c.handleAction(host, "{\"a\":\"act\",\"seat\":7,\"targets\":[6]}");
		for (var e : t.chat().lastState(host.id()).getAsJsonArray("suggestions")) {
			c.handleAction(host, "{\"a\":\"apply\",\"id\":" + e.getAsJsonObject().get("id").getAsInt() + "}");
		}
		c.next(host);
		c.handleAction(host, "{\"a\":\"mark\",\"seat\":6}");
		c.next(host);
		write("9i4-storyteller-9-night-helper-execution-warning.json", t.chat(), host.id());
		c.handleAction(host, "{\"a\":\"warning.dismiss\"}");
		c.handleAction(host, "{\"a\":\"mark\"}");
		c.kill(host, NAMES[4]); // the Moonchild dies by day
		c.next(host);
		for (var e : t.chat().lastState(host.id()).getAsJsonArray("suggestions")) {
			c.handleAction(host, "{\"a\":\"apply\",\"id\":" + e.getAsJsonObject().get("id").getAsInt() + "}");
		}
		// Night 2. The Gambler: a player and a character.
		nightStep(t, 1);
		write("9i5-storyteller-9-night-helper-character.json", t.chat(), host.id());
		// The Po attacks the Fool: the kill, or the token that says their one time is spent.
		c.handleAction(host, "{\"a\":\"act\",\"seat\":4,\"targets\":[6]}");
		write("9i6-storyteller-9-night-helper-fool.json", t.chat(), host.id());
		for (var e : t.chat().lastState(host.id()).getAsJsonArray("suggestions")) {
			if (e.getAsJsonObject().get("text").getAsString().startsWith("Or ")) {
				c.handleAction(host, "{\"a\":\"apply\",\"id\":" + e.getAsJsonObject().get("id").getAsInt() + "}");
			}
		}
		// The dead Moonchild's step: who they chose is the Storyteller's to enter.
		nightStep(t, 5);
		write("9i7-storyteller-9-night-helper-storyteller-enters.json", t.chat(), host.id());

		// Trouble Brewing: the Spy's step is the Grimoire, to show.
		Table tb = seated("tb", "washerwoman", "spy", "recluse", "imp", "empath", "butler", "soldier");
		nightStep(tb, 2);
		write("9i8-storyteller-7-night-helper-grimoire.json", tb.chat(), tb.host().id());
		assertTrue(Files.exists(OUT.resolve("9i8-storyteller-7-night-helper-grimoire.json")));

		// The Saint was executed, and that win still waits as night falls: the first thing to decide, but with a click
		// (the space bar is the night helper's, and doesn't end a game).
		Table saint = seated("tb", "empath", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		saint.controller().next(saint.host());
		saint.controller().execute(saint.host(), NAMES[4], true);
		saint.controller().next(saint.host());
		write("9i9-storyteller-7-night-helper-ends-game.json", saint.chat(), saint.host().id());
	}

	/**
	 * Who is where, on the Storyteller's grimoire: at night everyone at home, one player in another's home and one
	 * out of doors; by day two of them in the church. With 8 players, and with 15 (smaller pictures).
	 */
	@Test
	void writeIndoorsSamples() throws IOException {
		for (int count : new int[] {8, 15}) {
			FakeMessenger chat = new FakeMessenger();
			Controller c = new Controller(ServerData.builtInOnly(), chat, new Random(5), (m, e) -> fail(m, e));
			Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
			java.util.Map<UUID, Players.Location> at = new java.util.HashMap<>();
			c.attachServer(new Players() {
				@Override
				public List<Person> online() {
					return List.of();
				}

				@Override
				public java.util.Optional<Location> locationOf(UUID id) {
					return java.util.Optional.ofNullable(at.get(id));
				}
			}, null);
			c.newGame(host, "tb");
			List<Actor> players = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Actor p = new Actor(UUID.randomUUID(), NAMES[i], false);
				players.add(p);
				c.addPlayer(host, p.id(), p.name());
				at.put(p.id(), new Players.Location("minecraft:overworld", 0.5, 64, 0.5));
			}
			at.put(host.id(), new Players.Location("minecraft:overworld", 0.5, 64, 0.5));
			c.setCircle(host, "minecraft:overworld", 0, 64, 0);
			// A row of houses to the north: each home's spot, and its door four blocks south of it (the house to the north).
			for (int i = 0; i < count; i++) {
				at.put(host.id(), new Players.Location("minecraft:overworld", 100.5 + i * 9, 64, -70.5, 180));
				c.handleAction(host, "{\"a\":\"town.set\",\"what\":\"home\",\"index\":" + i + "}");
				at.put(host.id(), new Players.Location("minecraft:overworld", 100.5 + i * 9, 64, -66.5, 180));
				c.handleAction(host, "{\"a\":\"town.set\",\"what\":\"door\",\"index\":" + i + "}");
			}
			// The church, further south, its door looking east.
			at.put(host.id(), new Players.Location("minecraft:overworld", 60.5, 64, -30.5, 270));
			c.handleAction(host, "{\"a\":\"place.add\",\"name\":\"Church\"}");
			at.put(host.id(), new Players.Location("minecraft:overworld", 0.5, 64, 0.5));
			c.deal(host);
			c.start(host);
			c.tick();
			c.handleAction(host, "{\"a\":\"everyone.home\"}");
			for (int i = 0; i < count; i++) {
				at.put(players.get(i).id(), new Players.Location("minecraft:overworld", 100.5 + i * 9, 64, -70.5));
			}
			c.tick();
			c.tick();
			// The third player walks out of their door, along the street, and into the sixth's; the seventh only walks out.
			walk(c, at, players.get(2), 118.5, -62.5);
			walk(c, at, players.get(2), 145.5, -62.5);
			walk(c, at, players.get(2), 145.5, -69.5);
			walk(c, at, players.get(6), 154.5, -62.5);
			JsonObject visitor = chat.lastState(host.id()).getAsJsonArray("seats").get(2).getAsJsonObject();
			assertEquals("home:6", visitor.get("inside").getAsString(), "the sample's visitor is in the sixth seat's home");
			assertTrue(chat.lastState(host.id()).getAsJsonArray("seats").get(6).getAsJsonObject().get("inside").isJsonNull());
			write("9y5-storyteller-" + count + "-night-indoors-closed.json", chat, host.id());
			if (count == 8) {
				write("9y6-storyteller-8-night-indoors-selected.json", chat, host.id());
			}
			// Day: the first two walk into the church (through its door, eastwards).
			c.next(host);
			for (int i = 0; i < 2; i++) {
				at.put(players.get(i).id(), new Players.Location("minecraft:overworld", 57.5, 64, -30.5 + i * 0.4));
			}
			c.tick();
			c.tick();
			walk(c, at, players.get(0), 63.5, -30.5);
			walk(c, at, players.get(1), 63.5, -30.1);
			assertTrue(chat.lastState(host.id()).getAsJsonArray("seats").get(0).getAsJsonObject().get("private").getAsBoolean(), "in the church, by day");
			write("9y7-storyteller-" + count + "-day-church-closed.json", chat, host.id());
		}
	}

	/** Walks someone to a spot in steps of half a block, a tick each, so the doors on the way are walked through. */
	private static void walk(Controller c, java.util.Map<UUID, Players.Location> at, Actor who, double x, double z) {
		Players.Location from = at.get(who.id());
		int steps = (int) Math.ceil(Math.max(Math.abs(x - from.x()), Math.abs(z - from.z())) / 0.5);
		for (int i = 1; i <= steps; i++) {
			at.put(who.id(), new Players.Location("minecraft:overworld", from.x() + (x - from.x()) * i / steps, 64, from.z() + (z - from.z()) * i / steps));
			c.tick();
		}
	}
}
