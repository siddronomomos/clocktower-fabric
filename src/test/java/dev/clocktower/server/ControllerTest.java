package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ControllerTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> logged = new ArrayList<>();

	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final Actor otherHost = new Actor(UUID.randomUUID(), "Backup", true);
	private final Actor outsider = new Actor(UUID.randomUUID(), "Passerby", false);
	private final List<Actor> players = new ArrayList<>();

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(7), (message, error) -> logged.add(message));
		players.clear();
		for (int i = 1; i <= 7; i++) {
			players.add(new Actor(UUID.randomUUID(), "Player" + i, false));
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	/** Host runs a 5-player game with fixed characters: Empath, Poisoner, Washerwoman, Imp, Investigator. */
	private void fixedFivePlayerGame() {
		controller.newGame(host, "tb");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, p(i).name(), characters[i - 1]);
		}
		controller.start(host);
		chat.clear();
	}

	// ----------------------------------------------------- permissions

	@Test
	void hostingNeedsPermissionThereIsOneGameAtATimeAndTheStorytellerDoesntPlay() {
		controller.newGame(p(1), null);
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getFirst().contains("clocktower:storyteller"));
		controller.newGame(host, null);
		assertTrue(chat.received(host.id(), "You are the Storyteller of a new game"));
		controller.newGame(otherHost, null);
		assertTrue(chat.texts(otherHost.id(), Line.Kind.ERROR).getFirst().startsWith("Host is already running a game"));
		controller.addPlayer(host, host.id(), host.name());
		assertEquals("The Storyteller can't also play.", chat.texts(host.id(), Line.Kind.ERROR).getFirst());
	}

	@Test
	void onlyTheStorytellerRunsTheGameAndOnlyPlayersVote() {
		fixedFivePlayerGame();
		controller.deal(p(1));
		controller.addPlayer(otherHost, p(6).id(), p(6).name());
		assertEquals("Only the Storyteller (Host) can do that.", chat.texts(p(1).id(), Line.Kind.ERROR).getFirst());
		assertEquals("Only the Storyteller (Host) can do that.", chat.texts(otherHost.id(), Line.Kind.ERROR).getFirst(),
			"having permission isn't enough: you must be this game's Storyteller");
		controller.next(host);
		controller.nominate(p(1), "Player1", "Player2");
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
		controller.nominate(host, "Player1", "Player2");
		controller.vote(outsider, true);
		assertEquals("You aren't playing in this game.", chat.texts(outsider.id(), Line.Kind.ERROR).getFirst());
	}

	// ------------------------------------------------- information

	@Test
	void eachPlayerPrivatelyLearnsOnlyTheirOwnCharacterAndTheStorytellerGetsACopy() {
		controller.newGame(host, "tb");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, p(i).name(), characters[i - 1]);
		}
		chat.clear();
		controller.start(host);
		for (int i = 1; i <= 5; i++) {
			assertEquals(1, chat.texts(p(i).id(), Line.Kind.PRIVATE).size(), p(i).name());
		}
		assertEquals(5, chat.texts(host.id(), Line.Kind.STORYTELLER).stream().filter(t -> t.startsWith("[to ")).count());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).getFirst().startsWith("You are the Empath."));
		assertTrue(chat.texts(p(2).id(), Line.Kind.PRIVATE).getFirst().startsWith("You are the Poisoner."));
		for (int i = 1; i <= 5; i++) {
			for (String text : chat.texts(p(i).id())) {
				for (String other : List.of("Empath", "Poisoner")) {
					if (!(i == 1 && other.equals("Empath")) && !(i == 2 && other.equals("Poisoner"))) {
						assertFalse(text.contains(other), p(i).name() + " saw " + other + " in: " + text);
					}
				}
			}
		}
	}

	@Test
	void storytellerResolvesAnAbilityAndSendsTheSuggestedInformationOrTheirOwn() {
		fixedFivePlayerGame();
		controller.act(host, "Player1", List.of());
		assertEquals("1 of your living neighbours is evil.", chat.lastState(host.id()).getAsJsonArray("pendingInfo")
			.get(0).getAsJsonObject().get("text").getAsString(), "the Storyteller's grimoire offers it; nothing is sent yet");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.contains("neighbours")));
		controller.sendInfo(host, "Player1");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("1 of your living neighbours is evil."));
		controller.sendInfo(host, "Player1");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no suggested information"));

		// Something else told instead replaces the suggestion.
		controller.next(host);
		controller.next(host); // night 2
		controller.act(host, "Player1", List.of());
		controller.tell(host, "Player1", "2 of your living neighbours are evil.");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("2 of your living neighbours are evil."));
		int errors = chat.texts(host.id(), Line.Kind.ERROR).size();
		controller.sendInfo(host, "Player1");
		assertEquals(errors + 1, chat.texts(host.id(), Line.Kind.ERROR).size(), "the suggestion was replaced by the custom text");
	}

	@Test
	void theStorytellersChatHasNoCommandButtons() {
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, p(i).name(), List.of("empath", "poisoner", "washerwoman", "imp", "investigator").get(i - 1));
		}
		chat.clear();
		controller.start(host);
		assertTrue(chat.lastState(host.id()).getAsJsonArray("nightSheet").size() > 2, "the night sheet is in the grimoire state");
		controller.prompt(host, "Player2");
		controller.act(host, "Player2", List.of("Player1"));
		controller.next(host);
		controller.nominate(host, "Player1", "Player2");
		controller.nominate(host, "Player1", "Player3");
		assertTrue(chat.lines(host.id()).stream().allMatch(l -> l.clickCommand() == null),
			"the Storyteller works from the grimoire; chat lines never point at commands");
	}

	// ---------------------------------------------------------- voting

	@Test
	void theStorytellerRecordsANominationPlayersVoteAndTheStorytellerCounts() {
		fixedFivePlayerGame();
		controller.next(host); // day 1
		controller.nominate(host, "Player1", "Player2");
		assertTrue(chat.lines(p(3).id()).stream().anyMatch(l -> "/clocktower vote yes".equals(l.clickCommand())));
		controller.vote(p(1), true);
		controller.vote(p(3), true);
		controller.vote(p(4), true);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).contains("Player3 raises their hand."), "hands are public");
		controller.closeVote(host);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).stream().anyMatch(t -> t.startsWith("Player2 received 3 votes")));
	}

	@Test
	void secondNominationOfTheSamePlayerNeedsConfirming() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.nominate(host, "Player1", "Player2");
		controller.closeVote(host);
		chat.clear();
		controller.nominate(host, "Player3", "Player2");
		assertEquals(List.of("Player2 has already been nominated today."), chat.texts(host.id(), Line.Kind.WARNING).subList(0, 1));
		assertFalse(chat.texts(p(5).id()).stream().anyMatch(t -> t.contains("nominates")), "nothing happened yet");
		int id = chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt();
		controller.confirm(host, id);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).contains("Player3 nominates Player2."));
		controller.confirm(host, id);
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("That warning has expired"), "a confirmation works once");
	}

	@Test
	void abilityEffectsAreSuggestedAndAppliedByTheStoryteller() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.next(host); // night 2
		chat.clear();
		controller.act(host, "Player4", List.of("Player3")); // Imp
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).contains("Suggested: Kill Player3"));
		int suggestion = chat.lastState(host.id()).getAsJsonArray("suggestions").get(0).getAsJsonObject().get("id").getAsInt();
		controller.next(host);
		assertFalse(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player3 died last night."), "not applied, so nobody died");
		controller.applySuggestion(host, suggestion);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player3 has died."));
	}

	@Test
	void wakingADeadPlayerNeedsConfirmingAndCardsGoOnlyToThatPlayer() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.kill(host, "Player1");
		controller.next(host); // night 2
		chat.clear();
		controller.wake(host, "Player1");
		assertTrue(chat.texts(host.id(), Line.Kind.WARNING).contains("Player1 is dead; dead players normally don't act."));
		assertTrue(chat.texts(p(1).id()).isEmpty());
		controller.wake(host, "Player2");
		assertEquals("Wake up", chat.lines(p(2).id()).getFirst().text());
		controller.showCardFromWords(host, "Player2", "this_is_the_demon", List.of("Player4"));
		Line card = chat.lines(p(2).id()).stream().filter(l -> l.kind() == Line.Kind.CARD && l.text().equals("This is the Demon"))
			.findFirst().orElseThrow();
		assertEquals("Player4", card.detail());
		for (int i : new int[] {1, 3, 4, 5}) {
			assertTrue(chat.lines(p(i).id()).stream().noneMatch(l -> l.kind() == Line.Kind.CARD), "card leaked to Player" + i);
		}
		assertTrue(chat.received(host.id(), "[to Player2] This is the Demon: Player4"));
		controller.me(p(2));
		assertTrue(chat.texts(p(2).id(), Line.Kind.PRIVATE).stream().anyMatch(t -> t.contains("This is the Demon: Player4")),
			"cards are kept in the player's notes");
		// A custom card takes its title from its text.
		controller.showCardFromWords(host, "Player2", "custom", List.of("You", "feel", "uneasy"));
		assertTrue(chat.lines(p(2).id()).stream().anyMatch(l -> l.kind() == Line.Kind.CARD && l.text().equals("You feel uneasy")));
	}

	// --------------------------------------------------- winning

	@Test
	void storytellerConfirmsAWinAndRevealsWhoWasWhoOneClickAtATime() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.execute(host, "Player4", true); // the Imp
		assertEquals("good", chat.lastState(host.id()).getAsJsonObject("pendingWin").get("team").getAsString());
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("wins")), "not before it's confirmed");
		controller.confirmWin(host);
		// The game is over for everyone. Who won is the Storyteller's to show, as in the app: until then only they know.
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The game is over."));
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("wins")), "not before the Storyteller shows the result");
		assertFalse(chat.lastState(p(1).id()).has("result"));
		assertFalse(chat.lastState(host.id()).getAsJsonObject("result").get("announced").getAsBoolean());
		controller.showResult(host);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Good wins! The Demon is dead."));
		assertEquals("good", chat.lastState(p(1).id()).getAsJsonObject("result").get("team").getAsString());
		assertTrue(chat.lastState(host.id()).getAsJsonObject("result").get("announced").getAsBoolean());
		controller.showResult(host);
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("told who won already"));
		assertTrue(chat.texts(p(1).id()).stream().noneMatch(t -> t.contains(" was the ")), "nobody is revealed until the Storyteller does it");
		assertFalse(seatOf(chat.lastState(p(1).id()), 4).has("revealed"));

		// A click on a player in the Storyteller's grimoire: everyone is told, and sees it in their own grimoire.
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":4}");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player4 was the Imp (evil)"));
		com.google.gson.JsonObject revealed = seatOf(chat.lastState(p(1).id()), 4).getAsJsonObject("revealed");
		assertEquals("imp", revealed.getAsJsonObject("char").get("id").getAsString());
		assertEquals("evil", revealed.get("team").getAsString());
		assertFalse(seatOf(chat.lastState(p(1).id()), 1).has("revealed"), "only the one who was clicked");
		assertTrue(seatOf(chat.lastState(host.id()), 4).get("shownToAll").getAsBoolean());
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":4}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// Closing the game tells everyone about whoever was left, and nobody twice.
		controller.endGame(host);
		assertEquals(1, chat.texts(p(1).id()).stream().filter(t -> t.equals("Player4 was the Imp (evil)")).count(), "revealed once");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player1 was the Empath (good)"));
	}

	@Test
	void theStorytellerDeclaresAWinnerByHandAndRevealsEveryoneAtOnceEachPlayerOnce() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":1}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("when the game is over"), "not while it is being played");
		controller.handleAction(host, "{\"a\":\"win.declare\",\"team\":\"evil\"}");
		assertEquals("evil", chat.lastState(host.id()).getAsJsonObject("result").get("team").getAsString());
		assertFalse(chat.lastState(p(1).id()).has("result"), "the players aren't told who won until the Storyteller shows it");
		controller.handleAction(host, "{\"a\":\"show.result\"}");
		assertEquals("evil", chat.lastState(p(1).id()).getAsJsonObject("result").get("team").getAsString());
		assertTrue(chat.received(p(1).id(), "Evil wins! Declared by the Storyteller."));
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":1}");
		controller.handleAction(host, "{\"a\":\"show.characters\"}");
		List<String> told = chat.texts(p(2).id(), Line.Kind.PUBLIC).stream().filter(t -> t.contains(" was the ")).toList();
		assertEquals(5, told.size(), told.toString());
		assertEquals(5, told.stream().distinct().count());
		chat.lastState(p(2).id()).getAsJsonArray("seats").forEach(seat -> assertTrue(seat.getAsJsonObject().has("revealed")));
		controller.handleAction(host, "{\"a\":\"show.characters\"}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));
	}

	private static com.google.gson.JsonObject seatOf(com.google.gson.JsonObject state, int seatId) {
		for (com.google.gson.JsonElement seat : state.getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("id").getAsInt() == seatId) {
				return seat.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + seatId);
	}

	// ----------------------------------------------- connections

	@Test
	void reconnectingPlayerIsCaughtUp() {
		fixedFivePlayerGame();
		controller.playerLeft(p(1).id());
		assertTrue(chat.received(host.id(), "Player1 disconnected."));
		chat.clear();
		controller.playerJoined(p(1).id(), p(1).name());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).getFirst().startsWith("You are the Empath."));
		assertTrue(chat.received(host.id(), "Player1 reconnected."));
	}

	@Test
	void playerCannotTakeOverTheirOwnGame() {
		Actor playingHost = new Actor(p(1).id(), p(1).name(), true);
		fixedFivePlayerGame();
		controller.playerLeft(host.id());
		controller.takeOver(playingHost);
		assertTrue(chat.texts(playingHost.id(), Line.Kind.ERROR).getFirst().contains("You are playing in this game"));
	}

	// -------------------------------------------------- robustness

	@Test
	void unexpectedErrorsAreLoggedAndReportedWithoutThrowing() {
		assertDoesNotThrow(() -> controller.reload(host, () -> {
			throw new IllegalStateException("disk on fire");
		}));
		assertEquals(List.of("Clocktower command failed for Host"), logged);
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getFirst().startsWith("Something went wrong"));
	}

	@Test
	void namesMatchIgnoringCaseOrByAUniqueStart() {
		fixedFivePlayerGame();
		controller.tell(host, "player2", "hi");
		assertTrue(chat.texts(p(2).id(), Line.Kind.PRIVATE).contains("hi"));
		controller.tell(host, "Play", "hi");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getFirst().startsWith("\"Play\" matches more than one player"));
		controller.tell(host, "Nobody", "hi");
		assertEquals("There is no player called \"Nobody\" in the game.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void charactersAreNamedByIdOrNameAndUnknownScriptsAndCharactersAreReportedClearly() {
		controller.newGame(host, "nonexistent");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getFirst().startsWith("There is no script called \"nonexistent\". Available: tb"));
		controller.newGame(host, "tb");
		controller.addPlayer(host, p(1).id(), p(1).name());
		controller.assign(host, "Player1", "Mapmaker");
		assertEquals("Unknown character \"Mapmaker\".", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.assign(host, "Player1", "Scarlet Woman");
		assertTrue(chat.received(host.id(), "Player1 is the Scarlet Woman."));
	}
}
