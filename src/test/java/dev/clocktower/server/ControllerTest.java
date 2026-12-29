package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;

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

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	/** Host runs a 5-player game with fixed characters: Empath, Poisoner, Washerwoman, Imp, Investigator. */
	private void fixedFivePlayerGame() {
		controller.newGame(host, "tb");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, chat.seat(p(i).name()), characters[i - 1]);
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
		controller.nominate(p(1), chat.seat("Player1"), chat.seat("Player2"));
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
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
			controller.assign(host, chat.seat(p(i).name()), characters[i - 1]);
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
		controller.workOut(host, chat.seat("Player1"), List.of(), List.of());
		assertEquals("1 of your living neighbours is evil.", chat.lastState(host.id()).pendingInfo()
			.get(0).text(), "the Storyteller's grimoire offers it; nothing is sent yet");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.contains("neighbours")));
		// Sent, it is a night card with the answer on it and nothing more: they know what their own ability tells them.
		controller.sendInfo(host, chat.seat("Player1"));
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("You learn: 1"), chat.texts(p(1).id(), Line.Kind.PRIVATE).toString());
		controller.sendInfo(host, chat.seat("Player1"));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no suggested information"));

		// Something else told instead replaces the suggestion.
		controller.next(host);
		controller.next(host); // night 2
		controller.workOut(host, chat.seat("Player1"), List.of(), List.of());
		controller.tell(host, chat.seat("Player1"), "2 of your living neighbours are evil.");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PRIVATE).contains("2 of your living neighbours are evil."));
		int errors = chat.texts(host.id(), Line.Kind.ERROR).size();
		controller.sendInfo(host, chat.seat("Player1"));
		assertEquals(errors + 1, chat.texts(host.id(), Line.Kind.ERROR).size(), "the suggestion was replaced by the custom text");
	}

	@Test
	void theStorytellersChatHasNoCommandButtons() {
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
			controller.assign(host, chat.seat(p(i).name()), List.of("empath", "poisoner", "washerwoman", "imp", "investigator").get(i - 1));
		}
		chat.clear();
		controller.start(host);
		assertTrue(chat.lastState(host.id()).nightSheet().size() > 2, "the night sheet is in the grimoire state");
		controller.prompt(host, chat.seat("Player2"));
		controller.workOut(host, chat.seat("Player2"), List.of(chat.seat("Player1")), List.of());
		controller.next(host);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		assertTrue(chat.lines(host.id()).stream().allMatch(l -> l.clickCommand() == null),
			"the Storyteller works from the grimoire; chat lines never point at commands");
	}

	// ---------------------------------------------------------- voting

	@Test
	void theStorytellerRecordsANominationPlayersVoteAndTheStorytellerCounts() {
		fixedFivePlayerGame();
		controller.next(host); // day 1
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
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
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		controller.closeVote(host);
		chat.clear();
		controller.nominate(host, chat.seat("Player3"), chat.seat("Player2"));
		assertEquals(List.of("Player2 has already been nominated today."), chat.texts(host.id(), Line.Kind.WARNING).subList(0, 1));
		assertFalse(chat.texts(p(5).id()).stream().anyMatch(t -> t.contains("nominates")), "nothing happened yet");
		int id = chat.lastState(host.id()).warning().id();
		controller.confirm(host, id);
		assertTrue(chat.texts(p(5).id(), Line.Kind.PUBLIC).contains("Player3 nominates Player2."));
		controller.confirm(host, id);
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("That warning has expired"), "a confirmation works once");
	}

	@Test
	void aNominationIsTakenWhileADayAbilityIsOpen() {
		fixedFivePlayerGame();
		controller.next(host); // day 1
		controller.prompt(host, chat.seat("Player5"));
		Snapshot.Prompt prompt = chat.lastState(host.id()).prompt();
		assertNotNull(prompt, "the Investigator's ability is open");
		assertFalse(prompt.automatic(), "run by hand");
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		Snapshot.Vote vote = chat.lastState(host.id()).vote();
		assertNotNull(vote, "a vote is on");
		assertEquals(chat.seat("Player1"), vote.nominator());
		assertEquals(chat.seat("Player2"), vote.nominee());
		for (int i = 1; i <= 5; i++) {
			assertTrue(chat.texts(p(i).id(), Line.Kind.PUBLIC).contains("Player1 nominates Player2."), p(i).name());
		}
	}

	@Test
	void abilityEffectsAreSuggestedAndAppliedByTheStoryteller() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.next(host); // night 2
		chat.clear();
		controller.workOut(host, chat.seat("Player4"), List.of(chat.seat("Player3")), List.of()); // Imp
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).contains("Suggested: Kill Player3"));
		int suggestion = chat.lastState(host.id()).suggestions().get(0).id();
		controller.next(host);
		assertFalse(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player3 died last night."), "not applied, so nobody died");
		controller.applySuggestion(host, suggestion, List.of());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Player3 has died."));
	}

	@Test
	void wakingADeadPlayerNeedsConfirmingAndCardsGoOnlyToThatPlayer() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.kill(host, chat.seat("Player1"));
		controller.next(host); // night 2
		chat.clear();
		controller.wake(host, chat.seat("Player1"));
		assertTrue(chat.texts(host.id(), Line.Kind.WARNING).contains("Player1 is dead."));
		assertTrue(chat.texts(p(1).id()).isEmpty());
		controller.wake(host, chat.seat("Player2"));
		assertEquals("Wake up", chat.lines(p(2).id()).getFirst().text());
		controller.handleAction(host, Action.SendMessage.to(chat.seat("Player2"),
			Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(chat.seat("Player4")))));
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
		// Words with no card are its title themselves.
		controller.handleAction(host, Action.SendMessage.to(chat.seat("Player2"), new Action.Card("", List.of(Action.CardItem.word("You feel uneasy")))));
		assertTrue(chat.lines(p(2).id()).stream().anyMatch(l -> l.kind() == Line.Kind.CARD && l.text().equals("You feel uneasy")));
	}

	// --------------------------------------------------- winning

	@Test
	void anExecutionTheImpSurvivesEndsNothing() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.execute(host, chat.seat("Player4"), true); // the Imp
		assertTrue(seatOf(chat.lastState(host.id()), 4).alive());
		assertNull(chat.lastState(host.id()).pendingWin());
	}

	@Test
	void storytellerConfirmsAWinAndRevealsWhoWasWhoOneClickAtATime() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.execute(host, chat.seat("Player4"), false); // the Imp
		assertEquals(Team.GOOD, chat.lastState(host.id()).pendingWin().team());
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("wins")), "not before it's confirmed");
		controller.confirmWin(host);
		// The game has ended for everyone. Who won is the Storyteller's to show, as in the app: until then only they know.
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The game has ended."));
		assertFalse(chat.texts(p(1).id()).stream().anyMatch(t -> t.contains("wins")), "not before the Storyteller shows the result");
		assertNull(chat.lastState(p(1).id()).result());
		assertFalse(chat.lastState(host.id()).result().announced());
		controller.showResult(host);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The Good team has won!"));
		assertEquals(Team.GOOD, chat.lastState(p(1).id()).result().team());
		assertTrue(chat.lastState(host.id()).result().announced());
		controller.showResult(host);
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("already chosen to show who won"));
		assertTrue(chat.texts(p(1).id()).stream().noneMatch(t -> t.contains(" was the ")), "nobody is revealed until the Storyteller does it");
		assertNull(seatOf(chat.lastState(p(1).id()), 4).revealed());

		// A click on a player in the Storyteller's grimoire: everyone sees who they were in their own grimoire (and at
		// their seat). Nothing about it is written in the chat.
		int said = chat.texts(p(1).id()).size();
		controller.handleAction(host, new Action.RevealCharacter(4));
		// The token turns over in the grimoires when it does over the seat: when the reveal's light lands there.
		assertNull(seatOf(chat.lastState(p(1).id()), 4).revealed(), "not before it turns over at their seat");
		assertTrue(seatOf(chat.lastState(host.id()), 4).revealing());
		assertFalse(seatOf(chat.lastState(host.id()), 4).shownToAll());
		ticks(Ending.REVEAL_LAND - 1);
		assertNull(seatOf(chat.lastState(p(1).id()), 4).revealed());
		ticks(1);
		assertFalse(seatOf(chat.lastState(host.id()), 4).revealing());
		assertEquals(said, chat.texts(p(1).id()).size(), "a reveal says nothing in the chat: " + chat.texts(p(1).id()));
		var revealed = seatOf(chat.lastState(p(1).id()), 4).revealed();
		assertEquals("imp", revealed.character().id());
		assertEquals(Team.EVIL, revealed.team());
		assertNull(seatOf(chat.lastState(p(1).id()), 1).revealed(), "only the one who was clicked");
		assertTrue(seatOf(chat.lastState(host.id()), 4).shownToAll());
		controller.handleAction(host, new Action.RevealCharacter(4));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// Closing the game shows nothing more: whoever the Storyteller didn't click stays unrevealed, and nobody's
		// character is ever written in the chat. Only the Storyteller is reminded what was left unshown.
		controller.endGame(host);
		for (int i = 1; i <= 5; i++) {
			List<String> lines = chat.texts(p(i).id());
			assertTrue(lines.stream().noneMatch(t -> t.contains(" was the ") || t.contains("The grimoire")), "Player" + i + ": " + lines);
		}
		assertEquals("The game is closed. The players were not shown 4 players' characters.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}

	@Test
	void closingTheGameRevealsNobodyTheStorytellerDidNotClick() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		// The Storyteller reveals nobody, and closes the game. As in the app, its log then says who won (that was chosen
		// when the game ended); who was who stays untold, for good.
		controller.endGame(host);
		for (int i = 1; i <= 5; i++) {
			List<String> lines = chat.texts(p(i).id());
			assertEquals(1, lines.stream().filter(t -> t.equals("The Evil team has won!")).count(), "Player" + i + ": " + lines);
			assertTrue(lines.stream().noneMatch(t -> t.contains(" was the ") || t.contains("The grimoire")), "Player" + i + ": " + lines);
			for (String character : List.of("Empath", "Poisoner", "Washerwoman", "Imp", "Investigator")) {
				assertTrue(lines.stream().skip(lines.indexOf("The game has ended.")).noneMatch(t -> t.contains(character)), character + " told to Player" + i + ": " + lines);
			}
		}
		assertEquals("The game is closed. The players were not shown 5 players' characters.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}

	@Test
	void aNewGameOverOneThatIsOverClosesItAsItsStorytellerWould() {
		VoiceTest.FakeVoice voice = new VoiceTest.FakeVoice();
		controller.attachVoice(voice);
		Commands commands = new Commands();
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		// A script nobody has is refused before anything happens to the game that is over.
		controller.newGame(otherHost, "nonexistent");
		assertTrue(chat.texts(otherHost.id(), Line.Kind.ERROR).getLast().startsWith("There is no script called"));
		assertTrue(controller.isStoryteller(host.id()), "the game that is over is still Host's");
		assertFalse(voice.removed);
		assertFalse(chat.received(p(1).id(), "The Evil team has won!"));
		// Another host starts the next game over this one's ending: it is closed first, as its Storyteller would close it.
		commands.clear();
		controller.newGame(otherHost, "tb");
		for (int i = 1; i <= 5; i++) {
			List<String> lines = chat.texts(p(i).id());
			assertEquals(1, lines.stream().filter(t -> t.equals("The Evil team has won!")).count(), "Player" + i + ": " + lines);
		}
		assertEquals("The game is closed. The players were not shown 5 players' characters.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast(),
			"only its own Storyteller is reminded of whoever they didn't show");
		assertFalse(chat.received(otherHost.id(), "The game is closed."));
		assertTrue(voice.removed, "Clocktower's voice groups go");
		for (Actor who : List.of(host, p(1), p(2), p(3), p(4), p(5))) {
			assertFalse(commands.matching("execute as " + who.id() + " run clear @s ").isEmpty(), "the items are taken back from " + who.name());
		}
		assertTrue(controller.isStoryteller(otherHost.id()), "and the next game is started");
		assertEquals(List.of(), logged);
	}

	@Test
	void theStorytellerCanTakeAnEndingBackUntilAnyOfItIsShown() {
		fixedFivePlayerGame();
		controller.next(host);
		Phase phase = chat.lastState(host.id()).phase();
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, chat.lastState(p(1).id()).phase());
		// A wrong click: Cancel, as in the app. The game goes on from where it was, and nobody learnt anything.
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals(phase, chat.lastState(host.id()).phase());
		assertEquals(phase, chat.lastState(p(1).id()).phase());
		assertNull(chat.lastState(host.id()).result());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("The game goes on."));
		assertTrue(chat.texts(p(1).id()).stream().noneMatch(t -> t.contains("has won")), chat.texts(p(1).id()).toString());
		controller.handleAction(host, new Action.CancelReveal());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("when the game is over"), "nothing to take back");

		// Once a token has been turned over, it can't be taken back: the reveal's third button is Close from then on.
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		controller.handleAction(host, new Action.RevealCharacter(1));
		controller.handleAction(host, new Action.CancelReveal());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("can't be taken back"), chat.texts(host.id(), Line.Kind.ERROR).getLast());
		assertEquals(Phase.ENDED, chat.lastState(host.id()).phase());
	}

	/** The town learns who died in the night the game ended in from the first thing shown, not from a wrong click. */
	@Test
	void whoDiedTonightIsTheStorytellersUntilTheEndingStands() {
		fixedFivePlayerGame();
		controller.handleAction(host, new Action.Kill(5, false));
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		assertTrue(chat.lastState(p(1).id()).seats().get(4).alive());
		controller.handleAction(host, new Action.CancelReveal());
		assertTrue(chat.lastState(p(1).id()).seats().get(4).alive());
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		controller.handleAction(host, new Action.RevealCharacter(1));
		assertFalse(chat.lastState(p(1).id()).seats().get(4).alive());
	}

	@Test
	void aGameClosedWithoutAWinnerRevealsNobody() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.endGame(host);
		for (int i = 1; i <= 5; i++) {
			List<String> lines = chat.texts(p(i).id());
			assertTrue(lines.contains("The Storyteller has ended the game."), lines.toString());
			assertTrue(lines.stream().noneMatch(t -> t.contains(" was the ") || t.contains("The grimoire")), "Player" + i + ": " + lines);
		}
		assertTrue(chat.texts(host.id(), Line.Kind.FEEDBACK).getLast().startsWith("The game is closed. Nobody's character was shown"),
			chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}

	@Test
	void theStorytellerDeclaresAWinnerByHandAndRevealsTheRestOneAfterAnotherEachPlayerOnce() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.RevealCharacter(1));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("when the game is over"), "not while it is being played");
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		assertEquals(Team.EVIL, chat.lastState(host.id()).result().team());
		assertNull(chat.lastState(p(1).id()).result(), "the players aren't told who won until the Storyteller shows it");
		controller.handleAction(host, new Action.ShowResult());
		assertEquals(Team.EVIL, chat.lastState(p(1).id()).result().team());
		assertTrue(chat.received(p(1).id(), "The Evil team has won!"));
		controller.handleAction(host, new Action.RevealCharacter(1));
		ticks(Ending.REVEAL_LAND);
		assertNotNull(seatOf(chat.lastState(p(2).id()), 1).revealed());
		// "Remaining players": the rest turn over one after another round the circle, as in the app, each once. (Seat 1
		// was shown already, and isn't shown again.)
		controller.handleAction(host, new Action.RevealAll());
		for (int seat = 2; seat <= 5; seat++) {
			assertTrue(seatOf(chat.lastState(host.id()), seat).revealing(), "seat " + seat + " is on its way");
			assertNull(seatOf(chat.lastState(p(2).id()), seat).revealed(), "seat " + seat + " hasn't turned over yet");
		}
		int errors = chat.texts(host.id(), Line.Kind.ERROR).size();
		controller.handleAction(host, new Action.RevealAll());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"), "nobody is left to start revealing");
		assertEquals(errors + 1, chat.texts(host.id(), Line.Kind.ERROR).size());
		ticks(Ending.REVEAL_LAND);
		for (int seat = 2; seat <= 5; seat++) {
			assertEquals(seat == 2, seatOf(chat.lastState(p(2).id()), seat).revealed() != null, "only the first of them yet: seat " + seat);
		}
		ticks(Ending.REVEAL_EVERY);
		for (int seat = 2; seat <= 5; seat++) {
			assertEquals(seat <= 3, seatOf(chat.lastState(p(2).id()), seat).revealed() != null, "then the next: seat " + seat);
			assertEquals(seat <= 3, seatOf(chat.lastState(host.id()), seat).shownToAll());
			assertEquals(seat > 3, seatOf(chat.lastState(host.id()), seat).revealing());
		}
		ticks(2 * Ending.REVEAL_EVERY);
		// Everyone is revealed in everyone's grimoire now; none of it is written in the chat.
		assertTrue(chat.texts(p(2).id()).stream().noneMatch(t -> t.contains(" was the ")), chat.texts(p(2).id()).toString());
		chat.lastState(p(2).id()).seats().forEach(seat -> assertNotNull(seat.revealed()));
		controller.handleAction(host, new Action.RevealAll());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));
		// Closed now, nothing was left unshown.
		controller.endGame(host);
		assertEquals("The game is closed.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}

	@Test
	void aGameClosedWhileTokensAreTurningOverLeavesNothingBehind() {
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		controller.handleAction(host, new Action.RevealAll());
		ticks(Ending.REVEAL_LAND);
		// Closed in the middle of "Remaining players": those on their way count as shown, and the next game starts clean.
		controller.endGame(host);
		assertEquals("The game is closed.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
		ticks(5 * Ending.REVEAL_EVERY);
		assertTrue(logged.isEmpty(), logged.toString());
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		ticks(5 * Ending.REVEAL_EVERY);
		for (int seat = 1; seat <= 5; seat++) {
			assertNull(seatOf(chat.lastState(p(1).id()), seat).revealed(), "nothing of the last game's reveal: seat " + seat);
			assertFalse(seatOf(chat.lastState(host.id()), seat).revealing());
			assertFalse(seatOf(chat.lastState(host.id()), seat).shownToAll());
		}
	}

	@Test
	void withNoCirclePlacedTheEndingIsStillWrittenOnTheScreensAndTheTokensStillTurn() {
		// A world, but no circle in it: nothing is shown in the square, and the rest of the ending goes as anywhere.
		Commands commands = new Commands();
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		fixedFivePlayerGame();
		controller.next(host);
		controller.handleAction(host, new Action.DeclareWinner("good", null));
		assertTrue(commands.contains("execute as " + p(1).id() + " run title @s title {text:\"Grimoire reveal\",color:\"gold\",bold:true}"), commands.toString());
		assertTrue(commands.stream().anyMatch(c -> c.matches("execute as " + p(1).id() + " run title @s times \\d+ " + Ending.OVER_WORDS + " \\d+")),
			"as long as the book takes to come up");
		controller.handleAction(host, new Action.ShowResult());
		assertTrue(commands.contains("execute as " + p(1).id() + " run title @s title {text:\"GOOD\",color:\"#3C96FF\",bold:true}"), commands.toString());
		assertTrue(commands.stream().anyMatch(c -> c.matches("execute as " + p(1).id() + " run title @s times \\d+ " + Ending.RESULT_WORDS + " \\d+")));
		controller.handleAction(host, new Action.RevealAll());
		ticks(Ending.REVEAL_LAND - 1);
		assertNull(seatOf(chat.lastState(p(2).id()), 1).revealed());
		ticks(1);
		assertNotNull(seatOf(chat.lastState(p(2).id()), 1).revealed(), "the first turns over when its light would have landed");
		assertNull(seatOf(chat.lastState(p(2).id()), 2).revealed());
		ticks(4 * Ending.REVEAL_EVERY);
		chat.lastState(p(2).id()).seats().forEach(seat -> assertNotNull(seat.revealed(), "seat " + seat.id()));
		assertTrue(commands.stream().noneMatch(c -> c.contains("summon")), "nothing is shown in the square: " + commands);
		assertTrue(logged.isEmpty(), logged.toString());
	}

	private static Snapshot.Seat seatOf(Snapshot state, int seatId) {
		for (var seat : state.seats()) {
			if (seat.id() == seatId) {
				return seat;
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
	void seatsAreGivenByIdAndAnUnknownOneIsReportedClearly() {
		fixedFivePlayerGame();
		controller.tell(host, chat.seat("Player2"), "hi");
		assertTrue(chat.texts(p(2).id(), Line.Kind.PRIVATE).contains("hi"));
		controller.tell(host, 9, "hi");
		assertEquals("There is no seat 9.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, "{\"a\":\"kill\",\"seat\":\"Player2\"}");
		assertEquals("That action couldn't be read.", chat.texts(host.id(), Line.Kind.ERROR).getLast(), "a name is no seat");
	}

	@Test
	void charactersAreNamedByIdOrNameAndUnknownScriptsAndCharactersAreReportedClearly() {
		controller.newGame(host, "nonexistent");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getFirst().startsWith("There is no script called \"nonexistent\". Available: tb"));
		controller.newGame(host, "tb");
		controller.addPlayer(host, p(1).id(), p(1).name());
		controller.assign(host, chat.seat("Player1"), "Mapmaker");
		assertEquals("Unknown character \"Mapmaker\".", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.assign(host, chat.seat("Player1"), "Scarlet Woman");
		assertTrue(chat.received(host.id(), "Player1 is the Scarlet Woman."));
	}
}
