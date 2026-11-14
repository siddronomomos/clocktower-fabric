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
	void hostingNeedsPermission() {
		controller.newGame(p(1), null);
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getFirst().contains("clocktower:storyteller"));
		controller.newGame(host, null);
		assertTrue(chat.received(host.id(), "You are the Storyteller of a new game"));
	}

	@Test
	void onlyTheStorytellerRunsStorytellerCommands() {
		controller.newGame(host, "tb");
		controller.addPlayer(host, p(1).id(), p(1).name());
		controller.deal(p(1));
		controller.addPlayer(otherHost, p(2).id(), p(2).name());
		assertEquals("Only the Storyteller (Host) can do that.", chat.texts(p(1).id(), Line.Kind.ERROR).getFirst());
		assertEquals("Only the Storyteller (Host) can do that.", chat.texts(otherHost.id(), Line.Kind.ERROR).getFirst(),
			"having permission isn't enough: you must be this game's Storyteller");
	}

	@Test
	void onlyOneGameAtATime() {
		controller.newGame(host, null);
		controller.newGame(otherHost, null);
		assertTrue(chat.texts(otherHost.id(), Line.Kind.ERROR).getFirst().startsWith("Host is already running a game"));
	}

	@Test
	void storytellerCannotAlsoPlay() {
		controller.newGame(host, null);
		controller.addPlayer(host, host.id(), host.name());
		assertEquals("The Storyteller can't also play.", chat.texts(host.id(), Line.Kind.ERROR).getFirst());
	}

	// ------------------------------------------------- information

	@Test
	void eachPlayerPrivatelyLearnsOnlyTheirOwnCharacter() {
		fixedFivePlayerGame();
		controller.me(p(1));
		controller.me(p(2));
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
	void privateMessagesAreCopiedToTheStorytellerOnly() {
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
		}
		controller.deal(host);
		chat.clear();
		controller.start(host);
		for (int i = 1; i <= 5; i++) {
			assertEquals(1, chat.texts(p(i).id(), Line.Kind.PRIVATE).size(), p(i).name());
		}
		assertEquals(5, chat.texts(host.id(), Line.Kind.STORYTELLER).stream().filter(t -> t.startsWith("[to ")).count());
	}

	@Test
	void publicMessagesReachPlayersStorytellerAndWatchersButNotOthers() {
		fixedFivePlayerGame();
		controller.watch(p(6));
		controller.announce(host, "Hello town");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Hello town"));
		assertTrue(chat.texts(host.id(), Line.Kind.PUBLIC).contains("Hello town"));
		assertTrue(chat.texts(p(6).id(), Line.Kind.PUBLIC).contains("Hello town"));
		assertTrue(chat.texts(outsider.id()).isEmpty());
	}

	@Test
	void storytellerResolvesAnAbilityAndSendsTheSuggestedInformation() {
		fixedFivePlayerGame();
		controller.act(host, "Player1", List.of());
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> l.text().startsWith("[Send:")
			&& "/clocktower st sendinfo Player1".equals(l.clickCommand())));
		controller.sendInfo(host, "Player1");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("1 of your living neighbours is evil."));
		controller.sendInfo(host, "Player1");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no suggested information"));
	}

	@Test
	void storytellerCanSendDifferentInformation() {
		fixedFivePlayerGame();
		controller.act(host, "Player1", List.of());
		controller.tell(host, "Player1", "2 of your living neighbours are evil.");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("2 of your living neighbours are evil."));
		controller.sendInfo(host, "Player1");
		assertFalse(chat.texts(host.id(), Line.Kind.ERROR).isEmpty(), "the suggestion was replaced by the custom text");
	}

	@Test
	void nightSheetLinesAreClickable() {
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, p(i).name(), List.of("empath", "poisoner", "washerwoman", "imp", "investigator").get(i - 1));
		}
		chat.clear();
		controller.start(host);
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> "/clocktower st prompt Player2".equals(l.clickCommand())));
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> "/clocktower st next".equals(l.clickCommand())));
	}

	// ---------------------------------------------------------- voting

	@Test
	void playersNominateAndVoteAndTheStorytellerCounts() {
		fixedFivePlayerGame();
		controller.next(host); // day 1
		controller.nominate(p(1), "Player2");
		assertTrue(chat.lines(p(3).id()).stream().anyMatch(l -> "/clocktower vote yes".equals(l.clickCommand())));
		controller.vote(p(1), true);
		controller.vote(p(3), true);
		controller.vote(p(4), true);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).contains("Player3 raises their hand."), "hands are public");
		controller.closeVote(host);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).stream().anyMatch(t -> t.startsWith("Player2 received 3 votes")));
	}

	@Test
	void nonPlayersCannotNominateOrVote() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.nominate(outsider, "Player1");
		assertEquals("You aren't playing in this game.", chat.texts(outsider.id(), Line.Kind.ERROR).getFirst());
	}

	@Test
	void bluffedDayAbilityLooksTheSameAsAMiss() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.useAbility(p(3), List.of("Player4"));
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player3 uses their ability on Player4."));
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Nothing happens."));
		assertTrue(chat.received(host.id(), "claimed a day ability they don't have"));
	}

	// --------------------------------------------------- winning

	@Test
	void storytellerConfirmsAWinAndTheGrimoireIsRevealedToEveryone() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.execute(host, "Player4", true); // the Imp
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> "/clocktower st win confirm".equals(l.clickCommand())));
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("wins")), "not before it's confirmed");
		controller.confirmWin(host);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Good wins! The Demon is dead."));
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player4 was the Imp (evil)"));
		controller.endGame(host);
		assertEquals(1, chat.texts(p(1).id()).stream().filter(t -> t.equals("Player4 was the Imp (evil)")).count(),
			"revealed once");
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
	void anotherHostCanTakeOverOnlyWhenTheStorytellerIsOffline() {
		fixedFivePlayerGame();
		controller.takeOver(otherHost, true);
		assertTrue(chat.texts(otherHost.id(), Line.Kind.ERROR).getFirst().startsWith("Host is online"));
		controller.playerLeft(host.id());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).stream().anyMatch(t -> t.startsWith("The Storyteller has disconnected")));
		controller.takeOver(otherHost, false);
		assertTrue(controller.isStoryteller(otherHost.id()));
		controller.next(otherHost);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Day 1 begins."));
	}

	@Test
	void playerCannotTakeOverTheirOwnGame() {
		Actor playingHost = new Actor(p(1).id(), p(1).name(), true);
		fixedFivePlayerGame();
		controller.takeOver(playingHost, false);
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
	void unknownScriptsAndCharactersAreReportedClearly() {
		controller.newGame(host, "nonexistent");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getFirst().startsWith("There is no script called \"nonexistent\". Available: base"));
		controller.newGame(host, "tb");
		controller.addPlayer(host, p(1).id(), p(1).name());
		controller.assign(host, "Player1", "Wizard");
		assertEquals("Unknown character \"Wizard\".", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void charactersCanBeNamedByIdOrName() {
		controller.newGame(host, "tb");
		controller.addPlayer(host, p(1).id(), p(1).name());
		controller.assign(host, "Player1", "No Dashii");
		assertTrue(chat.received(host.id(), "Player1 is the No Dashii."));
	}
}
