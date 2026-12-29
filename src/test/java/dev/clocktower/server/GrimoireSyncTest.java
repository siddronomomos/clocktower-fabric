package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What each person's grimoire screen is sent, and actions coming back from screens. */
class GrimoireSyncTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m));
		players.clear();
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private Snapshot stateOf(Actor actor) {
		return chat.lastState(actor.id());
	}

	private static List<String> names(List<Snapshot.NightOrderEntry> night) {
		return night.stream().map(Snapshot.NightOrderEntry::name).toList();
	}

	@Test
	void playersDontSeeTheirCharacterBeforeTheGameStarts() {
		var me = stateOf(p(1)).me();
		assertNull(me.character());
		controller.start(host);
		assertEquals("empath", stateOf(p(1)).me().character().id());
	}

	@Test
	void theChatDoesntTellThemTheirCharacterBeforeTheGameStartsEither() {
		controller.tell(host, chat.seat("Player1"), "Wait by the well.");
		List<String> notYet = List.of("You haven't been given a character yet.", "Wait by the well.");
		chat.clear();
		controller.me(p(1));
		assertEquals(notYet, chat.texts(p(1).id(), Line.Kind.PRIVATE), "what they have been told, and no character");
		controller.playerLeft(p(1).id());
		chat.clear();
		controller.playerJoined(p(1).id(), p(1).name());
		assertEquals(notYet, chat.texts(p(1).id(), Line.Kind.PRIVATE), "the same when they come back");
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		controller.substitute(host, chat.seat("Player2"), newcomer.id(), newcomer.name());
		assertEquals(List.of("You haven't been given a character yet."), chat.texts(newcomer.id(), Line.Kind.PRIVATE),
			"and for whoever takes a seat over");
		controller.start(host);
		chat.clear();
		controller.me(p(1));
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).getFirst().startsWith("You are the Empath."));
	}

	@Test
	void playerStateHasNoOtherCharactersAlignmentsOrPrivateTokens() {
		controller.start(host);
		controller.addToken(host, chat.seat("Player2"), "Poisoned", null);
		var state = stateOf(p(1));
		assertEquals(Snapshot.Role.PLAYER, state.role());
		assertEquals(chat.seat("Player1"), state.seatId(), "their own seat");
		assertEquals(0, state.publicTokens().size(), "private tokens stay private");
		// What goes over the network to them:
		JsonObject sent = JsonParser.parseString(SnapshotJson.write(state)).getAsJsonObject();
		for (var seat : sent.getAsJsonArray("seats")) {
			for (String hidden : List.of("char", "believes", "team", "tokens", "awake")) {
				assertFalse(seat.getAsJsonObject().has(hidden), "a player's seat list must not include \"" + hidden + "\"");
			}
		}
		for (String key : List.of("suggestions", "nightSheet", "bluffs", "inPlay", "pendingInfo", "prompt", "warning", "scripts")) {
			assertFalse(sent.has(key), "player state must not include \"" + key + "\"");
		}
	}

	/** A public token is on the table for everyone, so it shows its character's icon, like the physical token. */
	@Test
	void publicTokensReachPlayersWithTheirCharacter() {
		controller.start(host);
		controller.addToken(host, chat.seat("Player3"), "Poisoned", "poisoner");
		var st = stateOf(host);
		int tokenId = st.seats().get(2).tokens().get(0).id();
		controller.handleAction(host, new Action.SetTokenPublic(tokenId, true));
		var token = stateOf(p(1)).publicTokens().get(0);
		assertEquals("Poisoned", token.label());
		assertEquals(3, token.seat());
		assertEquals("poisoner", token.source());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The Storyteller places a \"Poisoned\" token by Player3."));
		controller.handleAction(host, new Action.SetTokenPublic(tokenId, false));
		assertEquals(0, stateOf(p(1)).publicTokens().size(), "only while the Storyteller says so");
		assertTrue(chat.received(host.id(), "\"Poisoned\" is now private."));
	}

	@Test
	void onlyTheStorytellerIsToldOfATokenPlacedByHand() {
		controller.start(host);
		chat.clear();
		controller.handleAction(host, new Action.AddToken(2, "Poisoned", "poisoner"));
		assertEquals(List.of("Token 1 \"Poisoned\" placed on Player2."), chat.texts(host.id(), Line.Kind.FEEDBACK));
		for (Actor player : players) {
			assertEquals(List.of(), chat.texts(player.id()), player.name());
		}
	}

	@Test
	void aTokenThatCannotBePlacedSaysWhyOneThingAtATime() {
		assertEquals("Only the Storyteller (Host) can do that.", refused(p(1), new Action.AddToken(9, " ", "nobody")));
		assertEquals("There is no seat 9.", refused(host, new Action.AddToken(9, " ", "nobody")));
		assertEquals("Unknown character \"nobody\".", refused(host, new Action.AddToken(1, " ", "nobody")));
		assertEquals("Some text is needed.", refused(host, new Action.AddToken(1, " ", "poisoner")));
		assertEquals(0, stateOf(host).seats().getFirst().tokens().size());
	}

	/** What someone is told when an action of theirs is refused. */
	private String refused(Actor actor, Action action) {
		controller.handleAction(actor, action);
		return chat.texts(actor.id(), Line.Kind.ERROR).getLast();
	}

	@Test
	void storytellerStateHasTheWholeGrimoire() {
		controller.start(host);
		var st = stateOf(host);
		assertEquals(Snapshot.Role.STORYTELLER, st.role());
		var seat2 = st.seats().get(1);
		assertEquals("poisoner", seat2.character().id());
		assertEquals(Team.EVIL, seat2.team());
		assertTrue(st.nightSheet().size() > 2);
		assertEquals("tb", st.scripts().get(0).key());
	}

	@Test
	void openPromptAndWarningsAreInTheStorytellersState() {
		controller.start(host);
		controller.handleAction(host, new Action.OpenPrompt(2));
		var prompt = stateOf(host).prompt();
		assertEquals(2, prompt.seat());
		assertEquals(1, prompt.max());
		controller.handleAction(host, new Action.WorkOut(2, List.of(1), List.of()));
		assertTrue(stateOf(host).prompt() == null || stateOf(host).prompt().seat() != 2,
			"closed once worked out (the night helper may have the next player's open)");
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			stateOf(host).suggestions().get(0).text());

		controller.handleAction(host, new Action.ApplySuggestion(stateOf(host).suggestions().getFirst().id()));
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		var warning = stateOf(host).warning();
		assertEquals("Player2 has already acted tonight.", warning.lines().get(0));
		controller.handleAction(host, new Action.Confirm(warning.id()));
		assertNull(stateOf(host).warning());
	}

	/** A player's guesses and reminder tokens (from a character, or their own words) are theirs alone, and kept. */
	@Test
	void playersNotesAndTokensAreTheirsAloneAndSurviveAReconnect() {
		controller.start(host);
		controller.handleAction(p(1), new Action.Guess(2, "Poisoner"));
		controller.handleAction(p(1), new Action.AddNote(2, "Poisoned", "Poisoner"));
		controller.handleAction(p(1), new Action.AddNote(3, "claims Ravenkeeper", ""));
		controller.handleAction(p(1), new Action.AddNote(5, "trust", null));
		var mine = stateOf(p(1));
		assertEquals("Poisoner", mine.guesses().get(2).character().name());
		assertNull(mine.guesses().get(2).team(), "a guess says nothing of their side");
		var notes = mine.notes();
		assertEquals(3, notes.size());
		assertEquals("poisoner", notes.get(0).source(), "a character's token shows its icon");
		assertEquals("", notes.get(1).source(), "a custom token is text");
		assertEquals("claims Ravenkeeper", notes.get(1).label());
		assertEquals(0, stateOf(p(3)).notes().size());
		assertFalse(SnapshotJson.write(stateOf(host)).contains("claims Ravenkeeper"), "not even the Storyteller sees them");

		int id = notes.get(0).id();
		controller.handleAction(p(1), new Action.MoveNote(id, 4));
		var moved = stateOf(p(1)).notes().get(0);
		assertEquals(4, moved.seat());
		assertEquals("poisoner", moved.source(), "moving keeps its character");
		controller.handleAction(p(1), new Action.AddNote(2, "X", "nobody"));
		assertEquals("Unknown character \"nobody\".", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());

		controller.playerLeft(p(1).id());
		controller.playerJoined(p(1).id(), p(1).name());
		assertEquals("trust", stateOf(p(1)).notes().get(2).label(), "kept through a reconnect");
		controller.handleAction(p(1), new Action.RemoveNote(id));
		assertEquals(2, stateOf(p(1)).notes().size());
	}

	@Test
	void playersVoteFromTheirGrimoire() {
		controller.start(host);
		controller.next(host);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		var vote = stateOf(p(3)).vote();
		assertTrue(vote.canVote());
		assertFalse(vote.myHand());
		controller.handleAction(p(3), new Action.Vote(true));
		assertTrue(stateOf(p(3)).vote().myHand());
		assertEquals(1, stateOf(p(5)).vote().hands().size());
	}

	@Test
	void screensCantDoMoreThanCommands() {
		controller.start(host);
		controller.handleAction(p(1), new Action.Kill(2, false));
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
		controller.handleAction(p(1), "{\"a\":\"teleport\"}");
		assertEquals("Unknown action \"teleport\".", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
		controller.handleAction(p(1), "not json");
		assertEquals("That action couldn't be read.", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
		controller.handleAction(p(1), "{\"a\":\"note.add\",\"seat\":2,\"label\":\"" + "x".repeat(17000) + "\"}");
		assertEquals("That action is too large.", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void unchangedStateIsNotResent() {
		controller.start(host);
		int before = chat.stateCount(p(1).id());
		controller.announce(host, "Hello");
		assertEquals(before, chat.stateCount(p(1).id()), "an announcement doesn't change anyone's grimoire");
		controller.requestState(p(1));
		assertEquals(before + 1, chat.stateCount(p(1).id()), "a screen opening always gets the state");
	}

	@Test
	void endingTheGameClearsEveryonesGrimoire() {
		controller.start(host);
		controller.endGame(host);
		assertEquals(Snapshot.Role.NONE, stateOf(p(1)).role());
		assertEquals(Snapshot.Role.NONE, stateOf(host).role());
	}

	@Test
	void theNightTabsListTheScriptsCharactersThatWakeInTheSheetsOrder() {
		controller.addFabled(host, "toymaker");
		controller.addFabled(host, "tor");
		controller.addTraveller(host, UUID.randomUUID(), "Tess", "thief", "evil");
		Snapshot.NightOrder order = stateOf(host).nightOrder();
		assertEquals(List.of("Dusk", "Toymaker", "Thief", "Tor", "Minion info", "Demon info", "Poisoner", "Washerwoman",
			"Librarian", "Investigator", "Chef", "Empath", "Fortune Teller", "Butler", "Spy", "Dawn"), names(order.first()),
			"in play or not; the Fabled and Loric in the game; of the Travellers, only the one at the table");
		assertEquals(List.of("Dusk", "Toymaker", "Thief", "Poisoner", "Monk", "Scarlet Woman", "Imp", "Tor", "Ravenkeeper",
			"Empath", "Fortune Teller", "Undertaker", "Butler", "Spy", "Dawn"), names(order.other()));
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.MINION_INFO, null, "Minion info", null,
			"With 7 or more players, wake the Minions together. Show them who the Demon is and each other."),
			order.first().get(4));
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.DEMON_INFO, null, "Demon info", null,
			"With 7 or more players, wake the Demon. Show them their Minions and three good characters not in play."),
			order.first().get(5));
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.DUSK, null, "Dusk", null, "Everyone closes their eyes."),
			order.other().getFirst());
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.DAWN, null, "Dawn", null,
			"Wait a few seconds, then call for eyes open."), order.other().getLast());
		var toymaker = controller.data().registry().find("toymaker").orElseThrow();
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.CHARACTER, "toymaker", "Toymaker", CharacterType.FABLED,
			toymaker.firstNightReminder()), order.first().get(1));
		assertEquals(new Snapshot.NightOrderEntry(NightStep.Kind.CHARACTER, "toymaker", "Toymaker", CharacterType.FABLED,
			toymaker.otherNightReminder()), order.other().get(1));
		assertEquals(CharacterType.TRAVELLER, order.first().get(2).type());
		assertEquals(CharacterType.LORIC, order.first().get(3).type());
		assertEquals(order, stateOf(p(1)).nightOrder(), "every player's tabs show the same");
	}

	@Test
	void theNightTabsWakeCharactersTheSheetLeavesOutJustBeforeDawnByTheirOwnNumber(@TempDir Path config) throws IOException {
		Files.writeString(Files.createDirectories(config.resolve("packs")).resolve("stand-ins.json"), """
			[{"id": "empath", "name": "Empath", "team": "townsfolk",
			  "firstNight": 30, "firstNightReminder": "Show a number.",
			  "otherNight": 40, "otherNightReminder": "Show a number."},
			 {"id": "chef", "name": "Chef", "team": "townsfolk",
			  "firstNight": 30, "firstNightReminder": "Show a number."},
			 {"id": "washerwoman", "name": "Washerwoman", "team": "townsfolk",
			  "firstNight": 20, "firstNightReminder": "Show a player."},
			 {"id": "poisoner", "name": "Poisoner", "team": "minion",
			  "firstNight": 15, "firstNightReminder": "Choose a player.",
			  "otherNight": 15, "otherNightReminder": "Choose a player."},
			 {"id": "imp", "name": "Imp", "team": "demon",
			  "otherNight": 25, "otherNightReminder": "Choose a player."},
			 {"id": "scapegoat", "name": "Scapegoat", "team": "traveller",
			  "otherNight": 12, "otherNightReminder": "Choose a player."},
			 {"id": "doomsayer", "name": "Doomsayer", "team": "fabled",
			  "firstNight": 20, "firstNightReminder": "Remind everyone."}]""");
		Files.writeString(config.resolve("night_order.json"), """
			{"firstNight": ["dusk", "minioninfo", "demoninfo", "dawn"], "otherNight": ["dusk", "dawn"]}""");
		FakeMessenger messages = new FakeMessenger();
		Controller server = new Controller(ServerData.load(config), messages, new Random(1), (m, e) -> fail(m));
		server.newGame(host, null); // no script: every character the server knows
		server.addFabled(host, "doomsayer");
		server.addTraveller(host, UUID.randomUUID(), "Tess", "scapegoat", "good");
		Snapshot.NightOrder order = messages.lastState(host.id()).nightOrder();
		assertEquals(List.of("Dusk", "Minion info", "Demon info", "Poisoner", "Doomsayer", "Washerwoman", "Empath", "Chef",
			"Dawn"), names(order.first()), "the Fabled first among equal numbers, then the server's characters in their order");
		assertEquals(List.of("Dusk", "Scapegoat", "Poisoner", "Imp", "Empath", "Dawn"), names(order.other()));
	}

	@Test
	void theNightTabsKeepAnExiledTraveller() {
		controller.addTraveller(host, UUID.randomUUID(), "Tess", "thief", "evil");
		controller.start(host);
		controller.next(host);
		controller.callForExile(host, chat.seat("Player1"), chat.seat("Tess"));
		for (int i = 1; i <= 5; i++) {
			controller.vote(p(i), true);
		}
		controller.closeVote(host);
		Snapshot state = stateOf(host);
		assertFalse(state.seats().stream().filter(seat -> seat.name().equals("Tess")).findFirst().orElseThrow().alive(),
			"exiled");
		assertTrue(names(state.nightOrder().first()).contains("Thief"), "on the first night's tab");
		assertTrue(names(state.nightOrder().other()).contains("Thief"), "and on the other nights'");
	}
}
