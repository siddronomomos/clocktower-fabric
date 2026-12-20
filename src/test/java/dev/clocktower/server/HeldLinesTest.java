package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the town is told while an execution is being shown waits for the show's end, and then goes to whoever is in the
 * game. On a stage with no world, which only says whether an execution is being shown.
 */
class HeldLinesTest {
	/**
	 * A stage with no world, on which an execution is being shown while {@code showing} is set: everyone in the game
	 * watches it, and the chat waits for its end. Closing the game, or taking its ending back, cuts the show, as on every
	 * stage.
	 */
	private static final class ShowingStage implements Stage {
		boolean showing;
		/** Whether the execution was being shown when the controller last asked who is in a show. */
		private boolean shownWhenAsked;

		@Override
		public void play(Scene scene) {
			if (scene instanceof Scene.EndingTakenBack) {
				showing = false;
			}
		}

		@Override
		public boolean chatWaits() {
			return showing;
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
	void anEndingTakenBackDuringItsExecutionTellsTheTownAtOnceHowItEnded() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		controller.handleAction(host, new Action.CancelReveal());
		// The execution goes with the ending: what waited for it is told at once, before what follows.
		List<String> told = List.of("Player4 is executed.", "Player4 dies.", "The game has ended.", "The game goes on.");
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC));
		controller.tick();
		assertEquals(told, chat.texts(p(1).id(), Line.Kind.PUBLIC), "once");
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
	void whatAGameWaitsToTellNeverReachesAGameOnAnotherServer() {
		// Another server, with a game of its own on a stage that waits for nothing.
		FivePlayerGame other = FivePlayerGame.seated();
		other.controller().start(other.host());
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		other.controller().next(other.host());
		Actor otherPlayer = other.players().getFirst();
		assertFalse(other.chat().received(otherPlayer.id(), "Player2 is executed."), other.chat().texts(otherPlayer.id()).toString());
		stage.showing = false;
		controller.tick();
		assertEquals(List.of("Player2 is executed.", "Player2 dies."), chat.texts(p(1).id(), Line.Kind.PUBLIC), "its own town hears it");
	}
}
