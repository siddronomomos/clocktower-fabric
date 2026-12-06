package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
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

/** The night helper in the grimoire: the true answer and what may change it, and who won't wake. */
class NightHelperTest {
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
		begin("tb", CHARACTERS);
	}

	/** A new game on that script, started (the first night), with these characters in seats 1, 2, ... (Player1, Player2, ...). */
	private void begin(String script, String... characters) {
		chat = new FakeMessenger();
		commands.clear();
		players.clear();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, script);
		for (int i = 1; i <= characters.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), characters[i - 1]);
		}
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(new Location("minecraft:overworld", 40, 70, 40)) : Optional.empty();
			}
		}, null);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private JsonObject state() {
		return chat.lastState(host.id());
	}

	@Test
	void theTrueAnswerIsWhatToSayUnlessSomethingMayChangeIt() {
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[]}");
		JsonObject info = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject();
		assertEquals(0, info.getAsJsonArray("caveats").size(), "nothing bends it: the grimoire says \"You should say\"");

		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":1}");
		controller.addToken(host, "Player1", "Poisoned", "poisoned", "poisoner");
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[]}");
		JsonArray caveats = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject().getAsJsonArray("caveats");
		assertEquals(1, caveats.size());
		assertEquals("Poisoned (Poisoner)", caveats.get(0).getAsString(), "a few words, not a rule");

		controller.handleAction(host, "{\"a\":\"prompt\",\"seat\":1}");
		JsonObject again = state().getAsJsonArray("pendingInfo").get(0).getAsJsonObject();
		assertEquals(1, again.get("seat").getAsInt(), "turning to them again, their answer is there at once");
		assertTrue(again.getAsJsonArray("caveats").toString().contains("Poisoned"));
	}

	private String current() {
		for (var e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("current").getAsBoolean()) {
				return e.getAsJsonObject().get("key").getAsString();
			}
		}
		return null;
	}

	private JsonObject pending(int seat) {
		for (var e : state().getAsJsonArray("pendingInfo")) {
			if (e.getAsJsonObject().get("seat").getAsInt() == seat) {
				return e.getAsJsonObject();
			}
		}
		return null;
	}

	/** Tonight: the Poisoner (Player2), the Washerwoman (Player3), the Investigator (Player5), the Empath (Player1). */
	@Test
	void theHelperGoesThroughTheNightAStepAtATimeAndTellsNobodyAnythingByItself() {
		assertEquals("character:2", current(), "the Poisoner is first tonight");
		assertEquals(2, state().getAsJsonObject("prompt").get("seat").getAsInt(), "their prompt is open: they choose a player");
		assertEquals("", state().getAsJsonObject("prompt").get("instruction").getAsString(), "and it doesn't explain the Poisoner");
		assertEquals(0, state().getAsJsonArray("pendingInfo").size());

		// The Poisoner's choice is worked out: their step is done and the helper is on the Washerwoman. Her answer
		// waits for the poison to be applied or dismissed first (it could change what she is told).
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		assertEquals("character:3", current());
		assertNull(pending(3), "not while a suggestion waits");
		int poison = state().getAsJsonArray("suggestions").get(0).getAsJsonObject().get("id").getAsInt();
		controller.handleAction(host, "{\"a\":\"apply\",\"id\":" + poison + "}");
		JsonObject answer = pending(3);
		assertNotNull(answer, "her answer is there, worked out ahead");
		assertEquals(3, answer.getAsJsonArray("parts").size(), "two players and a character, as they go on her card");
		assertEquals("[\"Poisoned (Poisoner)\"]", answer.getAsJsonArray("caveats").toString());
		assertFalse(state().has("prompt"), "nothing to work out by hand");
		assertTrue(chat.texts(players.get(2).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")),
			"nothing is told until the Storyteller sends it");
		String before = answer.get("brief").getAsString();
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:3\"}");
		assertEquals(before, pending(3).get("brief").getAsString(), "and it stays as it is while it waits");

		// Sent: a night card on her screen, her step done, the helper on the Investigator.
		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":3}");
		assertEquals("You learn: " + before, chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(2).id() + " cards -1"), chat.opened.toString());
		assertEquals("character:5", current());
		for (var e : state().getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("id").getAsInt() == 3) {
				assertFalse(e.getAsJsonObject().get("awake").getAsBoolean(), "her step is done: nobody has to put her to sleep by hand");
			}
		}

		// The Storyteller can turn to any step: the Empath's answer is 1 (the Poisoner sits beside them).
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		assertEquals("character:1", current());
		assertEquals("1", pending(1).get("brief").getAsString());
		// Done without telling them: the answer is dropped, and the helper is back on the first step still to do.
		controller.handleAction(host, "{\"a\":\"night.done\",\"key\":\"character:1\",\"done\":true}");
		assertNull(pending(1));
		assertEquals("character:5", current());
		assertTrue(chat.texts(players.get(0).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")));
		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":5}");
		assertNull(current(), "the night's steps are done: dawn is the Storyteller's to call");
	}

	/** A player's answer on their night card is the choice their ability asked for. */
	@Test
	void aPlayersAnswerIsWorkedOutButItsEffectIsStillTheStorytellersToApply() {
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":2,\"card\":\"make_a_choice\",\"items\":[]}");
		assertEquals("character:2", current(), "asking them isn't their step done");
		controller.handleAction(players.get(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"1\"}]}");
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			state().getAsJsonArray("suggestions").get(0).getAsJsonObject().get("text").getAsString());
		assertEquals("character:3", current(), "the helper moves on");
		JsonObject empath = null;
		for (var e : state().getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("id").getAsInt() == 1) {
				empath = e.getAsJsonObject();
			}
		}
		assertEquals(0, empath.getAsJsonArray("tokens").size(), "nobody is poisoned until the Storyteller applies it");

		// An answer that isn't what was asked for (no player, or too many) is left to the Storyteller.
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		int suggestions = state().getAsJsonArray("suggestions").size();
		controller.handleAction(players.get(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"word\",\"v\":\"Got it\"}]}");
		assertEquals(suggestions, state().getAsJsonArray("suggestions").size());
		assertEquals("character:2", current());
	}

	/** Showing them something else than the answer that was waiting is the Storyteller's choice, and closes their step. */
	@Test
	void aCardOfTheStorytellersOwnReplacesTheAnswerThatWasWaiting() {
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		assertEquals("1", pending(1).get("brief").getAsString());
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"you_learn\",\"items\":[{\"k\":\"word\",\"v\":\"2\"}]}");
		assertNull(pending(1));
		assertEquals("You learn: 2", chat.texts(players.get(0).id(), Line.Kind.PRIVATE).getLast());
		for (var e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("key").getAsString().equals("character:1")) {
				assertTrue(e.getAsJsonObject().get("done").getAsBoolean());
			}
		}
	}

	@Test
	void theNightSheetGreysOutWhoWontWake() {
		controller.next(host);
		controller.kill(host, "Player1");
		controller.next(host); // night 2
		for (var e : state().getAsJsonArray("nightSheet")) {
			JsonObject step = e.getAsJsonObject();
			if (step.get("seat").getAsInt() == 1) {
				assertFalse(step.get("wakes").getAsBoolean(), "dead");
				assertEquals("dead", step.get("why").getAsString());
			}
			if (step.get("seat").getAsInt() == 4) {
				assertTrue(step.get("wakes").getAsBoolean(), "the Demon wakes");
			}
		}
	}

	private JsonObject seat(int id) {
		for (var e : state().getAsJsonArray("seats")) {
			if (e.getAsJsonObject().get("id").getAsInt() == id) {
				return e.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + id);
	}

	private JsonObject step(String key) {
		for (var e : state().getAsJsonArray("nightSheet")) {
			if (e.getAsJsonObject().get("key").getAsString().equals(key)) {
				return e.getAsJsonObject();
			}
		}
		throw new AssertionError("no step " + key);
	}

	private List<String> toApply() {
		List<String> out = new ArrayList<>();
		state().getAsJsonArray("suggestions").forEach(e -> out.add(e.getAsJsonObject().get("text").getAsString()));
		return out;
	}

	private void apply(String text) {
		for (var e : state().getAsJsonArray("suggestions")) {
			if (e.getAsJsonObject().get("text").getAsString().equals(text)) {
				controller.handleAction(host, "{\"a\":\"apply\",\"id\":" + e.getAsJsonObject().get("id").getAsInt() + "}");
				return;
			}
		}
		throw new AssertionError("nothing to apply called \"" + text + "\": " + toApply());
	}

	// ------------------------------------------------------------ Trouble Brewing

	@Test
	void theSpyIsShownTheGrimoireItselfWithOneButton() {
		begin("tb", "washerwoman", "spy", "chef", "imp", "empath");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		JsonObject answer = pending(2);
		assertNotNull(answer, "there already, like any answer that needs no choice");
		assertEquals("The Grimoire", answer.get("brief").getAsString());
		assertEquals("grimoire", answer.getAsJsonArray("parts").get(0).getAsJsonObject().get("kind").getAsString());
		assertFalse(state().has("prompt"), "nothing to do by hand");
		assertFalse(chat.lastState(players.get(1).id()).has("grimoire"), "not until the Storyteller shows it");

		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":2}");
		assertTrue(chat.opened.contains(players.get(1).id() + " grimoire -1"), "it opens on their screen: " + chat.opened);
		assertEquals("imp", chat.lastState(players.get(1).id()).getAsJsonObject("grimoire").getAsJsonArray("seats").get(3)
			.getAsJsonObject().getAsJsonObject("char").get("id").getAsString(), "the Storyteller's grimoire, characters and all");
		assertTrue(chat.texts(players.get(1).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")), "and not a card of words");
		assertTrue(seat(2).get("grimoireShown").getAsBoolean());
		assertTrue(step("character:2").get("done").getAsBoolean(), "their step is done");
		assertFalse(chat.lastState(players.get(0).id()).has("grimoire"), "nobody else sees it");
	}

	@Test
	void theButlersStepIsAChoiceAndAToken() {
		begin("tb", "butler", "poisoner", "washerwoman", "imp", "empath");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		JsonObject prompt = state().getAsJsonObject("prompt");
		assertEquals(1, prompt.get("seat").getAsInt(), "not \"by hand\": they choose a player");
		assertEquals(1, prompt.get("max").getAsInt());
		assertEquals("", prompt.get("instruction").getAsString(), "and it doesn't explain the Butler");
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"make_a_choice\",\"items\":[]}");
		controller.handleAction(players.get(0), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"3\"}]}");
		assertEquals(List.of("Place \"Master\" on Player3 (until dusk)"), toApply());
		assertTrue(step("character:1").get("done").getAsBoolean());
		assertEquals(0, seat(3).getAsJsonArray("tokens").size(), "nothing is placed until the Storyteller applies it");
		apply("Place \"Master\" on Player3 (until dusk)");
		assertEquals("Master", seat(3).getAsJsonArray("tokens").get(0).getAsJsonObject().get("label").getAsString());
	}

	@Test
	void theVirginsExecutionIsTheStorytellersToApplyAndIsShownLikeAnyOther() {
		begin("tb", "virgin", "poisoner", "washerwoman", "imp", "empath");
		controller.next(host); // day 1
		commands.clear();
		controller.handleAction(host, "{\"a\":\"nominate\",\"nominator\":3,\"nominee\":1}");
		assertEquals(List.of("Execute Player3 (Townsfolk nominated the Virgin)"), toApply());
		assertTrue(seat(3).get("alive").getAsBoolean(), "nobody is executed until the Storyteller applies it");
		apply("Execute Player3 (Townsfolk nominated the Virgin)");
		assertFalse(seat(3).get("alive").getAsBoolean());
		assertTrue(state().get("vote").isJsonNull(), "the vote on the Virgin is over, uncounted");
		controller.tick();
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon") && c.contains("\"ct_exec\"")), "the execution is shown");
		// (The chat says it once the show has reached its end.)
		for (int i = 0; i < 200; i++) {
			controller.tick();
		}
		assertTrue(chat.received(players.get(0).id(), "Player3 is executed."));
	}

	@Test
	void theMayorsWinWaitsToBeAppliedAsNightFalls() {
		begin("tb", "mayor", "poisoner", "washerwoman", "imp", "empath");
		controller.next(host); // day 1
		controller.kill(host, "Player3");
		controller.kill(host, "Player5");
		controller.next(host); // dusk: nobody was executed, three alive
		assertEquals("good wins: No execution with 3 players alive (Mayor).", toApply().getFirst());
		assertEquals("night", state().get("phase").getAsString(), "the game goes on until the Storyteller says otherwise");
		apply("good wins: No execution with 3 players alive (Mayor).");
		assertEquals("good", state().getAsJsonObject("result").get("team").getAsString());
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).stream().anyMatch(t -> t.startsWith("Reveal the game result")),
			"the game ends as with any other win: the reveal is the Storyteller's");
	}

	// ------------------------------------------------------------ Bad Moon Rising

	/** Night 2 of a Bad Moon Rising game. */
	private void bmrNightTwo(String... characters) {
		begin("bmr", characters);
		controller.next(host);
		controller.next(host);
	}

	@Test
	void theDemonTheExorcistChoseIsShownACardAndTheHelperPassesThemBy() {
		bmrNightTwo("exorcist", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"make_a_choice\",\"items\":[]}");
		controller.handleAction(players.get(0), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"4\"}]}");
		assertEquals(List.of("Place \"Chosen\" on Player4 (until dawn)", "Show Player4: This character selected you, Exorcist, Player1"), toApply());
		assertTrue(step("character:4").get("wakes").getAsBoolean(), "nothing has changed yet");

		apply("Show Player4: This character selected you, Exorcist, Player1");
		assertEquals("This character selected you: Exorcist, Player1", chat.texts(players.get(3).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(3).id() + " cards -1"), "as a night card on the Demon's screen: " + chat.opened);
		apply("Place \"Chosen\" on Player4 (until dawn)");
		assertFalse(step("character:4").get("wakes").getAsBoolean());
		assertEquals("Exorcist", step("character:4").get("why").getAsString(), "greyed, with whose doing it is");
		assertNotEquals("character:4", current(), "and the helper doesn't stop at the Demon");
	}

	@Test
	void aGamblersAnswerWithAPlayerAndACharacterIsWorkedOut() {
		bmrNightTwo("gambler", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		JsonObject prompt = state().getAsJsonObject("prompt");
		assertEquals(1, prompt.get("characters").getAsInt(), "the grimoire knows a character is asked for too");
		assertTrue(prompt.get("ask").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"make_a_choice\",\"items\":[]}");
		// A player alone isn't the whole answer: it waits for the Storyteller.
		controller.handleAction(players.get(0), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"2\"}]}");
		assertEquals(List.of(), toApply());
		assertEquals("character:1", current());
		controller.handleAction(players.get(0), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"2\"},{\"k\":\"character\",\"v\":\"godfather\"}]}");
		assertEquals(List.of("Kill Player1"), toApply(), "the Assassin is no Godfather");
		assertTrue(step("character:1").get("done").getAsBoolean());
	}

	@Test
	void theCourtierChoosesACharacterAndNoPlayer() {
		begin("bmr", "courtier", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		JsonObject prompt = state().getAsJsonObject("prompt");
		assertEquals(0, prompt.get("max").getAsInt());
		assertEquals(1, prompt.get("characters").getAsInt());
		assertNull(pending(1), "nothing is worked out ahead: the choice is theirs");
		// Entered by the Storyteller (they said it aloud), by the character's id.
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[],\"characters\":[\"po\"]}");
		assertEquals(List.of("Place \"Drunk\" on Player4 (for 3 days)"), toApply());
		assertTrue(step("character:1").get("done").getAsBoolean());
	}

	@Test
	void whatADeadMoonchildChoseIsTheStorytellersToEnter() {
		bmrNightTwo("moonchild", "assassin", "chambermaid", "po", "pacifist");
		assertFalse(step("character:1").get("wakes").getAsBoolean(), "alive, their step is passed by");
		controller.next(host);
		controller.kill(host, "Player1");
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		JsonObject prompt = state().getAsJsonObject("prompt");
		assertFalse(prompt.get("ask").getAsBoolean(), "they chose aloud, by day: nobody is asked tonight");
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[3]}");
		assertEquals(List.of("Kill Player3"), toApply());
	}

	@Test
	void theDevilsAdvocatesPlayerIsWarnedOfAtDuskAndAtTheirExecution() {
		begin("bmr", "pacifist", "devilsadvocate", "chambermaid", "po", "innkeeper");
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		apply("Place \"Survives Execution\" on Player3 (until dusk)");
		controller.next(host); // day 1
		controller.handleAction(host, "{\"a\":\"mark\",\"seat\":3}");
		controller.next(host); // dusk would execute Player3
		JsonObject warning = state().getAsJsonObject("warning");
		assertEquals("Player3 wouldn't normally die: Devil's Advocate.", warning.getAsJsonArray("lines").get(0).getAsString());
		assertEquals("day", state().get("phase").getAsString(), "nothing has happened");
		assertTrue(seat(3).get("alive").getAsBoolean());

		// The Storyteller has them executed, and live.
		controller.handleAction(host, "{\"a\":\"warning.dismiss\"}");
		controller.handleAction(host, "{\"a\":\"execute\",\"seat\":3,\"survives\":true}");
		assertFalse(state().has("warning"), "no warning for an execution they live through");
		assertTrue(seat(3).get("alive").getAsBoolean());
		controller.next(host);
		assertEquals("night", state().get("phase").getAsString());
	}

	@Test
	void theProfessorsRevivalIsShownAtTheSeat() {
		begin("bmr", "professor", "assassin", "chambermaid", "po", "pacifist");
		controller.next(host);
		controller.kill(host, "Player3");
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":1,\"targets\":[3]}");
		commands.clear();
		apply("Revive Player3");
		assertTrue(seat(3).get("alive").getAsBoolean());
		controller.tick();
		assertFalse(commands.isEmpty(), "the revival is staged, as when the Storyteller revives someone");
	}

	// ------------------------------------------------------------ Sects & Violets

	@Test
	void theMathematiciansNumberIsTheTallyOfTheTokensTheStorytellerPlaced() {
		begin("snv", "mathematician", "witch", "dreamer", "vortox", "oracle");
		controller.addToken(host, "Player3", "Abnormal", "none", "mathematician");
		controller.addToken(host, "Player5", "Abnormal", "none", "mathematician");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		JsonObject answer = pending(1);
		assertEquals("2", answer.get("brief").getAsString(), "there already, to send as it is");
		assertEquals("[\"Vortox: must be false\"]", answer.getAsJsonArray("caveats").toString(), "and what to tell them is still the Storyteller's");
		controller.handleAction(host, "{\"a\":\"sendinfo\",\"seat\":1}");
		assertEquals("You learn: 2", chat.texts(players.get(0).id(), Line.Kind.PRIVATE).getLast());
		controller.next(host);
		assertEquals(List.of("It's dawn: remove the Mathematician's \"Abnormal\" tokens"), toApply());
	}

	@Test
	void thePitHagsAnswerMakesAChangeAndThenTellingThemIsNext() {
		begin("snv", "clockmaker", "pithag", "dreamer", "vortox", "oracle");
		controller.next(host);
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		controller.handleAction(host, "{\"a\":\"card\",\"seat\":2,\"card\":\"make_a_choice\",\"items\":[]}");
		controller.handleAction(players.get(1), "{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":\"3\"},{\"k\":\"character\",\"v\":\"sage\"}]}");
		assertEquals(List.of("Player3 becomes the Sage"), toApply());
		assertEquals("dreamer", seat(3).getAsJsonObject("char").get("id").getAsString(), "nothing has changed yet");

		apply("Player3 becomes the Sage");
		assertEquals("sage", seat(3).getAsJsonObject("char").get("id").getAsString());
		assertEquals("dreamer", chat.lastState(players.get(2).id()).getAsJsonObject("me").getAsJsonObject("char").get("id").getAsString(),
			"quietly: their own screen still says Dreamer");
		assertEquals(List.of("Tell Player3 who they are"), toApply());
		apply("Tell Player3 who they are");
		assertEquals("sage", chat.lastState(players.get(2).id()).getAsJsonObject("me").getAsJsonObject("char").get("id").getAsString());
		assertEquals("You are: Sage, good", chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
	}

	@Test
	void theEvilTwinsStepIsTheStorytellersChoiceOfTwinAndACardForEach() {
		begin("snv", "clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		assertFalse(state().getAsJsonObject("prompt").get("ask").getAsBoolean(), "nobody is asked: the twin is the Storyteller's choice");
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":2,\"targets\":[3]}");
		assertEquals(List.of("Place \"Twin\" on Player3", "Show Player2: This player is, Player3, Dreamer",
			"Show Player3: This player is, Player2, Evil Twin"), toApply());
		apply("Show Player3: This player is, Player2, Evil Twin");
		assertEquals("This player is: Player2, Evil Twin", chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(2).id() + " cards -1"), chat.opened.toString());
	}

	@Test
	void theSpysGrimoireCarriesNoWordAboutWhoMightReadAsWhat() {
		begin("tb", "washerwoman", "spy", "recluse", "imp", "empath");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:2\"}");
		assertEquals(0, pending(2).getAsJsonArray("caveats").size(), "the Grimoire shows the Recluse as the Recluse");
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:5\"}");
		assertTrue(pending(5).getAsJsonArray("caveats").toString().contains("Recluse"), "while the Empath's number may well depend on them");
	}

	@Test
	void anImpWhoKillsThemselvesIsFollowedByTheMinionTheStorytellerChooses() {
		begin("tb", "washerwoman", "poisoner", "chef", "imp", "baron");
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, "{\"a\":\"act\",\"seat\":4,\"targets\":[4]}");
		apply("Kill Player4");
		assertEquals("good", state().getAsJsonObject("pendingWin").get("team").getAsString(), "the win waits, as at any Demon's death");
		assertEquals(List.of("Player2 (Poisoner) becomes the Imp", "Or Player5 (Baron) becomes the Imp"), toApply());
		apply("Or Player5 (Baron) becomes the Imp");
		assertFalse(state().has("pendingWin"), "dismissed with it");
		assertEquals(List.of("Tell Player5 who they are"), toApply());
		apply("Tell Player5 who they are");
		assertEquals("imp", chat.lastState(players.get(4).id()).getAsJsonObject("me").getAsJsonObject("char").get("id").getAsString());
		assertFalse(step("character:5").get("wakes").getAsBoolean(), "the new Imp doesn't act tonight");
	}

	@Test
	void theGrandchildIsMarkedFirstAndTheGrandmotherIsShownThem() {
		begin("bmr", "grandmother", "assassin", "chambermaid", "po", "tinker");
		List<String> marking = toApply();
		assertEquals(1, marking.size());
		assertTrue(marking.getFirst().startsWith("Place \"Grandchild\" on Player"), marking.toString());
		controller.handleAction(host, "{\"a\":\"night.go\",\"key\":\"character:1\"}");
		assertNull(pending(1), "her answer waits for the mark");
		apply(marking.getFirst());
		int marked = -1;
		for (var e : state().getAsJsonArray("seats")) {
			for (var token : e.getAsJsonObject().getAsJsonArray("tokens")) {
				if (token.getAsJsonObject().get("label").getAsString().equals("Grandchild")) {
					marked = e.getAsJsonObject().get("id").getAsInt();
				}
			}
		}
		assertEquals(seat(marked).get("name").getAsString() + ", " + seat(marked).getAsJsonObject("char").get("name").getAsString(),
			pending(1).get("brief").getAsString(), "the player with the mark, and their character");
	}

	@Test
	void officialCharactersGetTheModsBehavioursUnlessTheyHaveTheirOwn() {
		List<String> problems = new ArrayList<>();
		JsonArray merged = ReleaseData.rolesWithJinxes("""
			[{"id": "fortuneteller", "name": "Fortune Teller", "team": "townsfolk"},
			 {"id": "monk", "name": "Monk", "team": "townsfolk", "behaviour": {"kind": "protect"}},
			 {"id": "savant", "name": "Savant", "team": "townsfolk"}]""", null, problems);
		assertEquals(List.of(), problems);
		assertEquals("demonCheck", merged.get(0).getAsJsonObject().getAsJsonObject("behaviour").get("kind").getAsString());
		assertFalse(merged.get(1).getAsJsonObject().getAsJsonObject("behaviour").has("token"), "a behaviour in roles.json wins");
		assertFalse(merged.get(2).getAsJsonObject().has("behaviour"), "not mapped: run by hand");
	}
}
