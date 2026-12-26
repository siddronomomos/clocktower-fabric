package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.EndingSeen;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the town is told while an execution is being shown waits for the show's end, and then goes to whoever is in the
 * game; and the end of the game is the Storyteller's alone until the town sees it. On a stage with no world, which only
 * says whether an execution is being shown, and how much of the end of the game has been.
 */
class HeldLinesTest {
	/**
	 * A stage with no world, on which an execution is being shown while {@code showing} is set: everyone in the game
	 * watches it, and the chat waits for its end. Of the end of the game the town has seen {@code ending}. Closing the
	 * game, or taking its ending back once the town has seen it begin, cuts the show and the ending, as on every stage.
	 */
	private static final class ShowingStage implements Stage {
		boolean showing;
		EndingSeen ending = EndingSeen.NOTHING;
		/** Whether the execution was being shown when the controller last asked who is in a show. */
		private boolean shownWhenAsked;

		@Override
		public void play(Scene scene) {
			if (scene instanceof Scene.EndingTakenBack && ending != EndingSeen.NOTHING) {
				clear();
			}
		}

		@Override
		public boolean chatWaits() {
			return showing;
		}

		@Override
		public EndingSeen endingSeen() {
			return ending;
		}

		@Override
		public boolean inAShow(int seatId) {
			return showing;
		}

		@Override
		public boolean audienceChanged() {
			boolean changed = showing != shownWhenAsked;
			shownWhenAsked = showing;
			return changed;
		}

		@Override
		public void reveal(List<Reveal> reveals) {
		}

		@Override
		public List<Integer> tokensTurned() {
			return List.of();
		}

		@Override
		public void clear() {
			showing = false;
			ending = EndingSeen.NOTHING;
		}
	}

	private final ShowingStage stage = new ShowingStage();
	private FakeMessenger chat;
	private Controller controller;
	private Actor host;
	private List<Actor> players;

	@BeforeEach
	void setUp() {
		FivePlayerGame game = FivePlayerGame.seated();
		chat = game.chat();
		controller = game.controller();
		host = game.host();
		players = game.players();
		controller.attachStage(stage);
		controller.start(host);
		controller.next(host); // day 1
		chat.clear();
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	@Test
	void whatWaitsIsToldToWhoeverIsInTheGameWhenItIsTold() {
		Actor backup = new Actor(UUID.randomUUID(), "Backup", true);
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		// While it is shown, the Storyteller leaves, another host takes over and someone starts to watch.
		controller.playerLeft(host.id());
		controller.takeOver(backup);
		controller.watch(passerby);
		controller.tick();
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC), "nothing is told while the execution is shown");
		stage.showing = false;
		controller.tick();
		List<String> told = List.of("Player2 is executed.", "Player2 dies.",
			"The Storyteller has disconnected. The game waits for them, or another host can take over from their grimoire.",
			"Backup is now the Storyteller.");
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC));
		assertEquals(told, chat.texts(backup.id(), Line.Kind.PUBLIC), "the new Storyteller hears all of it");
		assertEquals(told, chat.texts(passerby.id(), Line.Kind.PUBLIC), "and so does whoever is watching by then");
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.PUBLIC), "the Storyteller who left hears none of it");
	}

	@Test
	void aLineSaidWhileTheTownWaitsIsToldAfterWhatWaited() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.announce(host, "Keep your voices down.");
		stage.showing = false;
		controller.tick();
		List<String> told = List.of("Player2 is executed.", "Player2 dies.", "Keep your voices down.");
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC));
		controller.tick();
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC), "once");
	}

	@Test
	void whatWaitedForAShowThatWasCutComesBeforeWhatIsSaidNext() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		// The show is cut between two ticks: the next thing the town is told brings what waited with it, first.
		stage.showing = false;
		controller.announce(host, "Keep your voices down.");
		assertEquals(List.of("Player2 is executed.", "Player2 dies.", "Keep your voices down."), chat.texts(p(1).id(), Line.Kind.PUBLIC));
	}

	@Test
	void onlyWhatTheWholeTownIsToldWaits() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.tell(host, chat.seat("Player1"), "Psst.");
		assertEquals("Psst.", chat.texts(p(1).id(), Line.Kind.PRIVATE).getLast(), "a player's own line is told at once");
		assertEquals("[to Player1] Psst.", chat.texts(host.id(), Line.Kind.STORYTELLER).getLast(), "and so is the Storyteller's copy");
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC), "while the town's lines wait");
	}

	@Test
	void anEndingTakenBackDuringItsExecutionTellsTheTownNothingBeforeThatEndsAndNothingOfTheEnding() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		assertEquals(Phase.ENDED, chat.lastState(host.id()).phase(), "the Storyteller's grimoire turns to the reveal at once");
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase(), "the players' stay as they were");
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals("The ending is taken back: the game goes on (day 1).", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
		// The execution goes on. That the game was over for a moment, the town never learns.
		controller.tick();
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC), "the axe hasn't fallen");
		stage.showing = false;
		controller.tick();
		controller.tick();
		assertEquals(List.of("Player4 is executed.", "Player4 dies."), chat.texts(p(1).id(), Line.Kind.PUBLIC), "once");
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase());
	}

	@Test
	void anEndingTakenBackOnceTheTownHasSeenItBeginSaysThatTheGameGoesOn() {
		controller.declareWinner(host, "good", null);
		stage.ending = EndingSeen.BEGUN;
		controller.tick();
		assertEquals(Phase.ENDED, chat.lastState(p(1).id()).phase());
		controller.handleAction(host, new Action.CancelReveal());
		assertEquals(List.of("The game has ended.", "The game goes on."), chat.texts(p(1).id(), Line.Kind.PUBLIC));
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase());
		// Ended again, it is told again as it is seen.
		controller.declareWinner(host, "evil", null);
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase());
		stage.ending = EndingSeen.BEGUN;
		controller.tick();
		assertEquals(List.of("The game has ended.", "The game goes on.", "The game has ended."), chat.texts(p(1).id(), Line.Kind.PUBLIC));
	}

	@Test
	void theTownLearnsEachPartOfTheEndOfTheGameAsItSeesItAndTheStorytellerKnowsAtOnce() {
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.requestState(passerby); // in the lobby, looking in from outside
		controller.declareWinner(host, "evil", null);
		controller.handleAction(host, new Action.ShowResult());
		assertEquals(Phase.ENDED, chat.lastState(host.id()).phase());
		assertTrue(chat.lastState(host.id()).result().announced());
		controller.watch(passerby); // in the middle of it
		controller.tick();
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC));
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase());
		assertEquals(Phase.DAY, chat.lastState(passerby.id()).game().phase());
		stage.ending = EndingSeen.BEGUN;
		controller.tick();
		for (Actor who : List.of(p(1), passerby, host)) {
			assertEquals(List.of("The game has ended."), chat.texts(who.id(), Line.Kind.PUBLIC), who.name());
		}
		assertEquals(Phase.ENDED, chat.lastState(p(1).id()).phase());
		assertEquals(Phase.ENDED, chat.lastState(passerby.id()).game().phase());
		assertNull(chat.lastState(p(1).id()).result(), "who won is still to be seen");
		stage.ending = EndingSeen.WINNER;
		controller.tick();
		for (Actor who : List.of(p(1), passerby, host)) {
			assertEquals(List.of("The game has ended.", "The Evil team has won!"), chat.texts(who.id(), Line.Kind.PUBLIC), who.name());
		}
		assertEquals(Team.EVIL, chat.lastState(p(1).id()).result().team());
	}

	@Test
	void aGrimoireAPlayerIsShownDoesntGiveTheEndAwayEither() {
		controller.handleAction(host, new Action.Assign(2, "spy"));
		controller.handleAction(host, new Action.ShowGrimoire(2, false));
		controller.declareWinner(host, "evil", null);
		assertEquals(Phase.DAY, chat.lastState(p(2).id()).grimoire().phase());
		stage.ending = EndingSeen.BEGUN;
		controller.tick();
		assertEquals(Phase.ENDED, chat.lastState(p(2).id()).grimoire().phase());
	}

	@Test
	void whyTheGameEndedIsForTheStorytellerAlone() {
		stage.ending = EndingSeen.WINNER;
		controller.handleAction(host, new Action.Execute(4, false, null)); // the Imp
		controller.handleAction(host, new Action.ConfirmWin());
		controller.handleAction(host, new Action.ShowResult());
		assertNotEquals("", chat.lastState(host.id()).result().reason());
		assertEquals("", chat.lastState(p(1).id()).result().reason(), "it may name a character nobody has been shown");
	}

	@Test
	void onAStageThatShowsNothingTheTownLearnsAllOfTheEndAtOnce() {
		stage.ending = EndingSeen.WINNER; // as every stage with nothing to show says
		controller.declareWinner(host, "evil", null);
		assertEquals(List.of("The game has ended."), chat.texts(p(1).id(), Line.Kind.PUBLIC), "who won is the Storyteller's to show");
		assertEquals(Phase.ENDED, chat.lastState(p(1).id()).phase());
		assertNull(chat.lastState(p(1).id()).result());
		controller.handleAction(host, new Action.ShowResult());
		assertEquals(List.of("The game has ended.", "The Evil team has won!"), chat.texts(p(1).id(), Line.Kind.PUBLIC));
		assertEquals(Team.EVIL, chat.lastState(p(1).id()).result().team());
	}

	@Test
	void closingAGameThatIsOverWhileItsExecutionIsShownTellsItsTownHowItEndedAndWhoWon() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC), "the chat doesn't give the ending away");
		controller.endGame(host);
		List<String> told = List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The Good team has won!");
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC));
		assertEquals("The game is closed. The players were not shown 5 players' characters.",
			chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
		controller.tick();
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC), "once");
	}

	@Test
	void aGameThatIsOverTellsItsTownHowItsExecutionEndedAndWhoWonOnceItsEndIsSeen() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		controller.handleAction(host, new Action.ShowResult());
		controller.tick();
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC), "the chat doesn't give the ending away");
		stage.showing = false;
		controller.tick();
		assertEquals(List.of("Player4 is executed.", "Player4 dies."), chat.texts(p(1).id(), Line.Kind.PUBLIC), "its blow has fallen");
		stage.ending = EndingSeen.WINNER;
		controller.tick();
		List<String> told = List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The Good team has won!");
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC));
		controller.endGame(host);
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC), "closing the game tells none of it again");
	}

	@Test
	void theTownHearsWhatWaitedBeforeItsComputersAreToldTheShowIsOver() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.tick();
		chat.clear();
		// In the tick its end is seen, the show is over for everyone who watched it.
		stage.showing = false;
		controller.tick();
		assertEquals(List.of("Player2 is executed.", "Player2 dies.", "(state)"), chat.sent(p(1).id()));
	}

	@Test
	void theTownHearsThatTheGameIsOverBeforeItsGrimoiresSaySo() {
		controller.declareWinner(host, "good", null);
		controller.tick();
		chat.clear();
		stage.ending = EndingSeen.BEGUN;
		controller.tick();
		assertEquals(List.of("The game has ended.", "(state)"), chat.sent(p(1).id()));
	}
}
