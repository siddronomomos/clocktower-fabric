package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What people outside the game see (the lobby), and everything the Storyteller does with
 * people by name from the grimoire: adding, Travellers, substitutes, taking over, reloading.
 */
class LobbyAndPeopleTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<Players.Person> online = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final Actor backup = new Actor(UUID.randomUUID(), "Backup", true);
	private final Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
	private final List<Actor> players = new ArrayList<>();
	private int reloads;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.copyOf(online);
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(new Location("minecraft:the_nether", 8.9, 70.2, -3.1)) : Optional.empty();
			}
		}, () -> {
			reloads++;
			return ServerData.builtInOnly();
		});
		for (Actor a : List.of(host, backup, passerby)) {
			online.add(new Players.Person(a.id(), a.name()));
		}
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			online.add(new Players.Person(p.id(), p.name()));
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void act(Actor who, Action action) {
		controller.handleAction(who, action);
	}

	private Snapshot state(Actor who) {
		return chat.lastState(who.id());
	}

	private void startedGame() {
		act(host, new Action.NewGame("tb"));
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= 5; i++) {
			act(host, new Action.AddOnline("player" + i));
			controller.assign(host, chat.seat("Player" + i), characters[i - 1]);
		}
		controller.start(host);
	}

	// ------------------------------------------------------------- lobby

	@Test
	void withNoGameTheLobbySaysSoAndWhoMayHost() {
		controller.requestState(host);
		controller.requestState(passerby);
		assertEquals(Snapshot.Role.NONE, state(host).role());
		assertTrue(state(host).canHost());
		assertFalse(state(passerby).canHost());
		assertNull(state(host).game());
	}

	@Test
	void peopleOutsideARunningGameSeeOnlyPublicFactsAboutIt() {
		startedGame();
		controller.requestState(passerby);
		var lobby = state(passerby);
		assertEquals(Snapshot.Role.NONE, lobby.role());
		var game = lobby.game();
		assertEquals("Host", game.storyteller());
		assertEquals(Phase.FIRST_NIGHT, game.phase());
		assertEquals(5, game.players());
		assertEquals("Trouble Brewing", game.script());
		String text = SnapshotJson.write(lobby).toLowerCase();
		for (String secret : List.of("empath", "poisoner", "imp", "tokens", "team")) {
			assertFalse(text.contains(secret), "the lobby must not mention \"" + secret + "\"");
		}
		// Who sits where is public (everyone sees the players in the world), so people watching can follow them.
		for (var seat : lobby.seats()) {
			assertInstanceOf(Snapshot.PublicSeat.class, seat);
			assertNull(seat.revealed(), "nobody's character is shown before the game is over");
		}
	}

	@Test
	void theLobbyFollowsTheGameAndWatchingIsAToggle() {
		startedGame();
		controller.requestState(passerby);
		controller.next(host);
		assertEquals(Phase.DAY, state(passerby).game().phase(), "kept up to date");
		assertFalse(state(passerby).watching());
		controller.announce(host, "Before watching");
		assertFalse(chat.received(passerby.id(), "Before watching"), "the town's news is for the people in the game");
		act(passerby, new Action.Watch());
		assertTrue(state(passerby).watching());
		controller.announce(host, "Hello town");
		assertTrue(chat.texts(passerby.id(), Line.Kind.PUBLIC).contains("Hello town"), "and for whoever watches");
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Hello town"));
		assertTrue(chat.texts(host.id(), Line.Kind.PUBLIC).contains("Hello town"));
		act(passerby, new Action.Watch());
		assertFalse(state(passerby).watching());
		controller.endGame(host);
		assertNull(state(passerby).game());
	}

	@Test
	void whoeverWatchesHearsThatAGameIsBeingSetUp() {
		act(passerby, new Action.Watch());
		act(host, new Action.NewGame("tb"));
		assertEquals(List.of("Host is starting a game of Clocktower."), chat.texts(passerby.id(), Line.Kind.PUBLIC));
		assertEquals(List.of(), chat.texts(backup.id(), Line.Kind.PUBLIC), "nobody else outside the game is told");
	}

	// --------------------------------------------------------- take over

	@Test
	void anotherHostTakesOverFromTheLobbyOnlyWhileTheStorytellerIsOffline() {
		startedGame();
		controller.requestState(backup);
		assertTrue(state(backup).game().storytellerOnline());
		act(backup, new Action.TakeOver());
		assertTrue(chat.texts(backup.id(), Line.Kind.ERROR).getLast().startsWith("Host is online"));

		controller.playerLeft(host.id());
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).stream().anyMatch(t -> t.startsWith("The Storyteller has disconnected")));
		assertFalse(state(backup).game().storytellerOnline());
		act(passerby, new Action.TakeOver());
		assertTrue(chat.texts(passerby.id(), Line.Kind.ERROR).getLast().startsWith("You don't have permission"));
		act(backup, new Action.TakeOver());
		assertEquals(Snapshot.Role.STORYTELLER, state(backup).role());
		controller.next(backup);
		assertTrue(chat.texts(p(1).id(), Line.Kind.PUBLIC).contains("Day 1 begins."), "and runs the game from now on");

		controller.playerJoined(host.id(), host.name());
		controller.requestState(host);
		assertEquals(Snapshot.Role.NONE, state(host).role(), "the old Storyteller is now outside the game");
		assertEquals("Backup", state(host).game().storyteller());
	}

	// ------------------------------------------------------------ people

	@Test
	void playersAreAddedByNameOrAllAtOnce() {
		act(host, new Action.NewGame("tb"));
		act(host, new Action.AddOnline("PLAYER2"));
		assertEquals(List.of("Player2"), controller.seatNames());
		act(host, new Action.AddOnline("Nobody"));
		assertEquals("Nobody isn't online.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		act(host, new Action.AddAllOnline());
		assertEquals(7, controller.seatNames().size(), "everyone online except the Storyteller, nobody twice");
		assertFalse(controller.seatNames().contains("Host"));
		assertTrue(chat.received(host.id(), "6 players added."));
		act(p(1), new Action.AddAllOnline());
		assertTrue(chat.texts(p(1).id(), Line.Kind.ERROR).getLast().startsWith("Only the Storyteller"));
	}

	@Test
	void aTravellerJoinsMidGameFromTheGrimoire() {
		startedGame();
		act(host, new Action.AddTraveller("Passerby", "scapegoat", "evil"));
		assertEquals(Snapshot.Role.PLAYER, state(passerby).role());
		assertEquals("Scapegoat", state(p(1)).seats().get(5).traveller(),
			"a Traveller's character is public");
		assertNull(state(p(1)).seats().get(5).team(), "their alignment is not");
		act(host, new Action.AddTraveller("Backup", "empath", "good"));
		assertEquals("Empath is not a Traveller.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void aSubstituteTakesASeatWithItsCharacterAndTheOldPlayerIsOut() {
		startedGame();
		act(host, new Action.Substitute(2, "Passerby"));
		assertEquals("poisoner", state(passerby).me().character().id());
		assertEquals(Snapshot.Role.NONE, state(p(2)).role());
		assertTrue(chat.received(p(1).id(), "Passerby takes over Player2's seat."));

		act(host, new Action.Substitute(1, "Host"));
		assertEquals("The Storyteller can't also play.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		act(host, new Action.Substitute(1, "Player3"));
		assertEquals("Player3 is already in the game.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	// ------------------------------------------------------ reload, circle

	@Test
	void hostsReloadFromTheGrimoireAndOthersCant() {
		act(host, new Action.Reload());
		assertEquals(1, reloads);
		assertTrue(chat.texts(host.id(), Line.Kind.FEEDBACK).getLast().startsWith("Reloaded: "));
		act(passerby, new Action.Reload());
		assertEquals(1, reloads);
		assertTrue(chat.texts(passerby.id(), Line.Kind.ERROR).getLast().startsWith("You don't have permission"));
	}

	@Test
	void theCircleIsBuiltWhereTheStorytellerStands() {
		act(host, new Action.BuildCircleHere());
		Settings.Circle circle = controller.settings().circle();
		assertTrue(circle.placed());
		assertEquals("minecraft:the_nether", circle.dimension());
		assertEquals(8.5, circle.x());
		assertEquals(70.0, circle.y());
		assertEquals(-3.5, circle.z());
		act(backup, new Action.BuildCircleHere());
		assertEquals("Couldn't tell where you are standing.", chat.texts(backup.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void duringAGameOnlyItsStorytellerMovesTheCircle() {
		startedGame();
		act(host, new Action.BuildCircleHere());
		Settings.Circle built = controller.settings().circle();
		assertEquals("minecraft:the_nether", built.dimension(), "its Storyteller moves it");
		act(backup, new Action.BuildCircleHere());
		controller.setCircle(backup, "minecraft:overworld", 0, 64, 0);
		String refused = "Only the Storyteller (Host) can do that.";
		assertEquals(List.of(refused, refused), chat.texts(backup.id(), Line.Kind.ERROR));
		assertEquals(built, controller.settings().circle(), "nobody else does");
		controller.declareWinner(host, "good", null);
		controller.setCircle(backup, "minecraft:overworld", 0, 64, 0);
		Settings.Circle moved = controller.settings().circle();
		assertEquals("minecraft:overworld", moved.dimension(), "once the game is over, any host may");
		act(host, new Action.NewGame("tb"));
		controller.setCircle(backup, "minecraft:the_end", 0, 64, 0);
		assertEquals(List.of(refused, refused, refused), chat.texts(backup.id(), Line.Kind.ERROR));
		assertEquals(moved, controller.settings().circle(), "nor while the next game is set up");
	}

	@Test
	void whoeverMayNotDoItIsToldSoFirst() {
		startedGame();
		act(p(1), new Action.AddOnline("Nobody"));
		act(p(1), new Action.AddTraveller("Nobody", "scapegoat", "evil"));
		act(p(1), new Action.Substitute(2, "Nobody"));
		act(p(1), new Action.Execute(2, false, "catapult"));
		String refused = "Only the Storyteller (Host) can do that.";
		assertEquals(List.of(refused, refused, refused, refused), chat.texts(p(1).id(), Line.Kind.ERROR));
		act(passerby, new Action.BuildCircleHere());
		assertEquals(List.of("You don't have permission to place the circle (clocktower:storyteller)."),
			chat.texts(passerby.id(), Line.Kind.ERROR));
		act(host, new Action.AddTraveller("Nobody", "scapegoat", "evil"));
		act(host, new Action.Substitute(2, "Nobody"));
		assertEquals(List.of("Nobody isn't online.", "Nobody isn't online."), chat.texts(host.id(), Line.Kind.ERROR),
			"the Storyteller reads what is wrong");
	}

	// ------------------------------------------------------- day timer

	@Test
	void theDayTimerStopsBeingSentOnceTheGameEnds() {
		startedGame();
		controller.next(host);
		assertNotNull(state(p(1)).dayTimer());
		controller.declareWinner(host, "good", null);
		assertNull(state(p(1)).dayTimer(), "no countdown on screen after the game is over");
	}
}
