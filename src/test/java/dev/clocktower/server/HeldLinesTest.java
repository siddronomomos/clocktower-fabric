package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.EndingSeen;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the town is told while an execution is being shown waits for the show's end, and then goes to whoever is in the
 * game; their screens stay as they were until then; and the end of the game is the Storyteller's alone until the town
 * sees it. On a stage with no world, which only says whether an execution is being shown, and how much of the end of the
 * game has been.
 */
class HeldLinesTest {
	/**
	 * A stage with no world, on which an execution is being shown while {@code showing} is set: everyone in the game
	 * watches it, and hasn't seen how it ends until {@code blowSeen}. Of the end of the game the town has seen
	 * {@code ending}. Closing the game, or taking its ending back once the town has seen it begin, cuts the show and the
	 * ending, as on every stage.
	 */
	private static final class ShowingStage implements Stage {
		boolean showing;
		/** Whether what is shown has got to its blow: the rest of the show is still to play. */
		boolean blowSeen;
		EndingSeen ending = EndingSeen.NOTHING;
		/** Whether the execution was being shown when the controller last asked who is in a show. */
		private boolean shownWhenAsked;
		/** What the square shows. */
		private View square;
		private final List<Sound> heard = new ArrayList<>();

		@Override
		public void sound(UUID player, Sound sound) {
			heard.add(sound);
		}

		@Override
		public void show(View view) {
			square = view;
		}

		@Override
		public void play(Scene scene) {
			if (scene instanceof Scene.EndingTakenBack && ending != EndingSeen.NOTHING) {
				clear();
			}
			// (An explosion waits for the last show to be over: it is shown from the click on.)
			showing |= scene instanceof Scene.ClockStrikes;
		}

		@Override
		public boolean outcomeUnseen() {
			return showing && !blowSeen;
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
	void theTownsScreensWaitForTheEndOfAnExecutionAndTheStorytellersDoesNot() {
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.requestState(passerby); // in the lobby, looking in from outside
		controller.handleAction(host, new Action.Mark(2));
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.tick();
		assertFalse(alive(host, 2), "the Storyteller's grimoire has it at once");
		assertNull(chat.lastState(host.id()).aboutToDie());
		for (Actor who : List.of(p(1), p(2), passerby)) {
			assertTrue(alive(who, 2), who.name());
		}
		assertEquals(2, chat.lastState(p(1).id()).aboutToDie());
		controller.circle(p(3));
		assertTrue(chat.texts(p(3).id()).contains("Player2 (alive)"), "nor does the chat's list of the circle say it");
		controller.circle(host);
		assertTrue(chat.texts(host.id()).contains("Player2 (dead, has ghost vote)"));

		stage.showing = false;
		controller.tick();
		for (Actor who : List.of(p(1), p(2), passerby)) {
			assertFalse(alive(who, 2), who.name());
		}
		assertNull(chat.lastState(p(1).id()).aboutToDie());
	}

	private boolean alive(Actor who, int seat) {
		return chat.lastState(who.id()).seats().get(seat - 1).alive();
	}

	/** What the Storyteller does with this player marked for execution. */
	private record Click(String what, int marked, Runnable click) {
	}

	/** Whatever the execution comes to, no player's screen changes in anything from the click until its end is seen. */
	@Test
	void untilTheEndIsSeenNothingOnAPlayersScreenTellsHowItEndsOrWhatFollows() {
		List<Click> clicks = List.of(
			new Click("they die", 2, () -> controller.handleAction(host, new Action.Execute(2, false, "axe"))),
			new Click("they are spared", 2, () -> controller.handleAction(host, new Action.Execute(2, true, "axe"))),
			new Click("they die, and are to explode", 2, () -> {
				controller.assign(host, 2, "boomdandy");
				controller.handleAction(host, new Action.Execute(2, false, "axe"));
				assertNotNull(chat.lastState(host.id()).suggestions().getFirst().toCome());
			}),
			new Click("they are spared, and are to explode", 2, () -> {
				controller.assign(host, 2, "boomdandy");
				controller.handleAction(host, new Action.Execute(2, true, "axe"));
			}),
			new Click("night falls", 2, () -> controller.next(host)),
			new Click("night falls during a show by day", 2, () -> {
				controller.handleAction(host, new Action.Execute(2, false, "axe"));
				controller.tick();
				controller.next(host);
			}),
			new Click("day breaks", 2, () -> {
				controller.next(host);
				controller.next(host);
				assertEquals(2, chat.lastState(host.id()).day());
			}),
			new Click("a win waits", 4, () -> {
				controller.next(host);
				assertNotNull(chat.lastState(host.id()).pendingWin());
			}),
			new Click("the game is over", 2, () -> {
				controller.next(host);
				controller.declareWinner(host, "evil", null);
				controller.handleAction(host, new Action.ShowResult());
			}));
		clicks.forEach(clicked -> {
			String what = clicked.what();
			setUp();
			Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
			controller.requestState(passerby);
			controller.startNominations(host);
			controller.addToken(host, 5, "Poisoned", "poisoner");
			controller.handleAction(host, new Action.SetTokenPublic(chat.lastState(host.id()).seats().get(4).tokens().getFirst().id(), true));
			controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
			controller.nominate(host, 1, 5);
			controller.vote(p(3), true);
			controller.startClock(host);
			while (chat.lastState(host.id()).vote() != null) {
				controller.tick();
			}
			controller.setDayTimer(host, 11);
			controller.handleAction(p(4), new Action.ToggleHand());
			assertEquals(Map.of(3, 1), chat.lastState(p(1).id()).voteCounts());
			assertTrue(stage.square.seats().get(3).handRaised());
			controller.handleAction(host, new Action.Mark(clicked.marked()));
			stage.showing = true;
			controller.tick(); // everyone is in the show from here on
			List<Actor> town = List.of(p(1), p(3), p(5), passerby);
			List<List<Snapshot>> before = town.stream().map(who -> chat.states(who.id())).toList();
			Controller.Bar bar = controller.timerBar();
			Stage.View square = stage.square;
			clicked.click().run();
			// The one thing the players hear is that the day's timer stands still, for as long as they watch.
			List<List<Snapshot>> watching = town.stream().map(who -> chat.states(who.id())).toList();
			assertEquals(before.getLast(), watching.getLast(), "not even that, for whoever isn't in the game");
			for (int who = 0; who < town.size() - 1; who++) {
				assertEquals(before.get(who).size() + 1, watching.get(who).size(), what);
				assertEquals(before.get(who).getLast().toString().replace("still=false", "still=true"), watching.get(who).getLast().toString(), what);
				assertTrue(watching.get(who).getLast().dayTimer().still(), what);
			}
			for (int i = 0; i < 100; i++) {
				controller.tick();
				assertEquals(watching, town.stream().map(who -> chat.states(who.id())).toList(), what);
				assertEquals(bar, controller.timerBar(), what);
				assertEquals(square, stage.square, what);
			}
			stage.showing = false;
			controller.tick();
			assertNotEquals(watching, town.stream().map(who -> chat.states(who.id())).toList(), what);
		});
	}

	/** Nothing times what is left of a Boomdandy's day but what the Storyteller times: at once for them, and for the town once it has seen the blow. */
	@Test
	void aTimeSetBeforeTheBlowIsForWhatIsLeftOfTheDay() {
		controller.handleAction(host, new Action.Assign(2, "boomdandy"));
		controller.startNominations(host);
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, true, "axe"));
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.AFTERWARDS, -1, true), chat.lastState(host.id()).dayTimer());
		assertEquals(Snapshot.DayTimer.Part.NOMINATIONS, chat.lastState(p(1).id()).dayTimer().part());
		controller.setDayTimer(host, 180);
		assertEquals(180, chat.lastState(host.id()).dayTimer().seconds());
		assertFalse(chat.received(p(1).id(), "3 minutes left."));
		stage.showing = false;
		controller.tick();
		assertTrue(chat.received(p(1).id(), "3 minutes left."));
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.AFTERWARDS, 180, false), chat.lastState(p(1).id()).dayTimer());
		controller.execute(host, 2, true, "axe");
		controller.confirm(host, chat.lastState(host.id()).warning().id());
		assertEquals(180, chat.lastState(host.id()).dayTimer().seconds(), "nor does another execution that day take it away");
	}

	/** The Storyteller has gone on to the next day meanwhile: that one is timed as it is. */
	@Test
	void aBoomdandysBlowSeenLateLeavesTheNextDayAlone() {
		controller.handleAction(host, new Action.Assign(2, "boomdandy"));
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.next(host);
		controller.confirm(host, chat.lastState(host.id()).warning().id()); // dusk, though they haven't exploded
		controller.next(host);
		controller.startNominations(host);
		controller.setDayTimer(host, 120);
		stage.showing = false;
		controller.tick();
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.NOMINATIONS, 120, false), chat.lastState(host.id()).dayTimer());
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.NOMINATIONS, 120, false), chat.lastState(p(3).id()).dayTimer());
	}

	/** Who dies of an explosion, and whoever they point at after it, the town learns from the clock's hand: until it has gone round nothing says so. */
	@Test
	void whoDiesOfAnExplosionIsNotOnAnyScreenBeforeTheClockHasStruck() {
		controller.handleAction(host, new Action.Assign(2, "boomdandy"));
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		Snapshot.Suggestion explodes = chat.lastState(host.id()).suggestions().getFirst();
		List<Integer> living = new ArrayList<>(explodes.toCome().picks().among());
		living.remove(Integer.valueOf(living.stream().filter(id -> !explodes.toCome().picks().picked().contains(id)).findFirst().orElseThrow()));
		heldUntilSeen(() -> controller.handleAction(host, new Action.ApplySuggestion(explodes.id(), living)), "An explosion! ");

		controller.handleAction(host, new Action.StartPointing("boomdandy", List.of()));
		int dies = living.getFirst();
		players.forEach(who -> controller.handleAction(who, new Action.Point(dies)));
		controller.handleAction(host, new Action.FreezePointing());
		int outcome = chat.lastState(host.id()).pointing().outcome().suggestion();
		heldUntilSeen(() -> controller.handleAction(host, new Action.ApplySuggestion(outcome)), " dies.");
	}

	/** The Storyteller does this, and what is shown of it begins: the town's screens, bar and chat stay as they were until it is over. */
	private void heldUntilSeen(Runnable click, String told) {
		List<List<Boolean>> alive = players.stream().map(who -> chat.lastState(who.id()).seats().stream().map(Snapshot.Seat::alive).toList()).toList();
		chat.clear();
		click.run();
		assertTrue(stage.showing, "it is being shown");
		for (int i = 0; i < 100; i++) {
			controller.tick();
			players.forEach(who -> assertTrue(chat.texts(who.id()).stream().noneMatch(line -> line.contains(told)), who.name()));
			for (int seat = 0; seat < players.size(); seat++) {
				Snapshot now = chat.lastState(players.get(seat).id());
				assertEquals(alive.get(seat), now == null ? alive.get(seat) : now.seats().stream().map(Snapshot.Seat::alive).toList());
			}
		}
		assertTrue(chat.lastState(host.id()).seats().stream().filter(Snapshot.Seat::alive).count() < alive.getFirst().stream().filter(on -> on).count(),
			"the Storyteller's grimoire has it at once");
		stage.showing = false;
		controller.tick();
		players.forEach(who -> assertTrue(chat.texts(who.id()).stream().anyMatch(line -> line.contains(told)), chat.texts(who.id()).toString()));
		assertNotEquals(alive.getFirst(), chat.lastState(players.getFirst().id()).seats().stream().map(Snapshot.Seat::alive).toList());
	}

	@Test
	void theirScreensAndTheChatLearnItOnTheTickTheSeatInTheSquareShowsItInEveryStyle() {
		for (ExecutionStyle style : ExecutionStyle.values()) {
			FivePlayerGame game = FivePlayerGame.seated();
			game.controller().setCircle(game.host(), "minecraft:overworld", 0, 64, 0);
			game.controller().start(game.host());
			game.controller().next(game.host()); // day 1
			game.controller().handleAction(game.host(), new Action.Mark(2));
			game.controller().execute(game.host(), 2, false, style.id());
			UUID someone = game.players().getFirst().id();
			assertEquals(SeatLooks.MARKED, SeatLooks.cushion(game.commands(), 2), style + ": as it was");
			int ticks = 0;
			while (game.chat().lastState(someone).seats().get(1).alive()) {
				assertFalse(game.chat().received(someone, "Player2 dies."), style + " after " + ticks);
				assertEquals(SeatLooks.MARKED, SeatLooks.cushion(game.commands(), 2), style + " after " + ticks);
				game.controller().tick();
				ticks++;
			}
			assertTrue(ticks >= Execution.TOLL_3, style + ": not before the last bell has tolled, but after " + ticks);
			assertTrue(game.chat().received(someone, "Player2 dies."), style.toString());
			assertEquals(SeatLooks.DEAD, SeatLooks.cushion(game.commands(), 2), style.toString());
		}
	}

	@Test
	void aDawnThatComesBeforeTheEndIsSeenIsNoNewDayToTheTownYet() {
		controller.setDayTimer(host, 90);
		Snapshot.DayTimer timer = chat.lastState(p(3).id()).dayTimer();
		Controller.Bar bar = controller.timerBar();
		stage.showing = true;
		controller.handleAction(host, new Action.Mark(2));
		controller.next(host); // dusk
		controller.next(host); // dawn, before the blow
		controller.circle(p(3));
		assertTrue(chat.texts(p(3).id(), Line.Kind.HEADER).getLast().startsWith("The circle (day 1, "));
		assertEquals(1, chat.lastState(p(3).id()).day());
		assertFalse(timer.still());
		assertEquals(new Snapshot.DayTimer(timer.part(), timer.seconds(), true), chat.lastState(p(3).id()).dayTimer(), "the last day's timer stands");
		assertEquals(bar, controller.timerBar());
		controller.circle(host);
		assertTrue(chat.texts(host.id(), Line.Kind.HEADER).getLast().startsWith("The circle (day 2, "));
		assertEquals(-1, chat.lastState(host.id()).dayTimer().seconds(), "the Storyteller has the new day at once");
		stage.showing = false;
		controller.tick();
		assertEquals(2, chat.lastState(p(3).id()).day());
		assertEquals(-1, chat.lastState(p(3).id()).dayTimer().seconds(), "a day begins with no timer");
		assertNull(controller.timerBar());
	}

	@Test
	void whatTheStorytellerDoesInADayThatHasBrokenBeforeTheEndIsSeenIsThatDays() {
		controller.startNominations(host);
		controller.setDayTimer(host, 1);
		for (int i = 0; i < 20; i++) {
			controller.tick();
		}
		assertEquals(0, chat.lastState(host.id()).dayTimer().seconds(), "the time for nominations is up");
		stage.showing = true;
		controller.handleAction(host, new Action.Mark(2));
		controller.next(host); // dusk
		controller.next(host); // dawn, before the blow
		controller.startNominations(host);
		controller.setDayTimer(host, 120);
		controller.nominate(host, 1, 3);
		assertNotNull(chat.lastState(host.id()).vote(), "with no warning that the time is up");
		assertEquals(120, chat.lastState(host.id()).dayTimer().seconds());
		assertEquals(0, chat.lastState(p(3).id()).dayTimer().seconds());
		stage.showing = false;
		controller.tick();
		controller.tick();
		assertEquals(120, chat.lastState(p(3).id()).dayTimer().seconds());
	}

	/** An execution, and a vote opened before its end is seen (the Storyteller may do as they like). */
	private void condemnedAndAVoteOpened() {
		controller.startNominations(host);
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.nominate(host, 1, 3);
		controller.confirm(host, chat.lastState(host.id()).warning().id());
		assertNotNull(chat.lastState(host.id()).vote());
	}

	@Test
	void theCondemnedIsntToldTheyAreDeadAsTheyRaiseTheirHandBeforeTheBlow() {
		condemnedAndAVoteOpened();
		controller.vote(p(2), true);
		assertFalse(chat.texts(p(2).id()).stream().anyMatch(line -> line.startsWith("You are dead")));
		controller.vote(p(2), false);
		stage.showing = false;
		controller.tick();
		controller.vote(p(2), true);
		assertTrue(chat.texts(p(2).id()).stream().anyMatch(line -> line.startsWith("You are dead")));
	}

	@Test
	void theTownIsAskedForItsHandsOnceItHasHeardOfTheVote() {
		condemnedAndAVoteOpened();
		assertFalse(chat.received(p(1).id(), "[Raise your hand]"));
		stage.showing = false;
		controller.tick();
		controller.handleAction(p(3), new Action.ToggleHand());
		List<String> told = chat.texts(p(1).id(), Line.Kind.PUBLIC);
		assertEquals(1, told.stream().filter("[Raise your hand]"::equals).count(), "once");
		assertTrue(told.indexOf("[Raise your hand]") > told.indexOf("Player2 dies."));
	}

	/** With the condemned dead the votes needed fall from 3 to 2. */
	@Test
	void theVotesNeededOverEveryonesScreenWaitForTheEnd() {
		condemnedAndAVoteOpened();
		controller.startClock(host, true);
		assertTrue(controller.timerBar().title().endsWith(", 3 needed"), controller.timerBar().title());
		stage.showing = false;
		controller.tick();
		assertTrue(controller.timerBar().title().endsWith(", 2 needed"), controller.timerBar().title());
	}

	@Test
	void theBellForTheNominationsWaitsWithTheWordsForThem() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.startNominations(host);
		assertFalse(stage.heard.contains(Stage.Sound.NOMINATIONS_OPEN));
		assertEquals(List.of(), chat.texts(p(1).id(), Line.Kind.PUBLIC));
		stage.showing = false;
		controller.tick();
		assertTrue(stage.heard.contains(Stage.Sound.NOMINATIONS_OPEN));
	}

	/** The Storyteller goes on with the night while the town still watches: it would tell whoever they wake that it is night. */
	@Test
	void whatIsPutBeforeAPlayerInANightTheTownDoesntKnowOfWaitsForTheEnd() {
		controller.handleAction(host, new Action.Assign(3, "spy"));
		controller.handleAction(host, new Action.Mark(2));
		stage.showing = true;
		controller.next(host); // dusk
		List<UUID> town = players.stream().map(Actor::id).toList();
		List<Snapshot> before = town.stream().map(chat::lastState).toList();
		chat.clear();
		controller.handleAction(host, new Action.Wake(1));
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("you_learn", List.of(new Action.CardItem("word", "0")))));
		controller.handleAction(host, new Action.Sleep(1));
		controller.handleAction(host, Action.SendMessage.to(3, Action.Card.of(InfoCard.GRIMOIRE)));
		controller.handleAction(host, new Action.Tell(4, "Psst."));
		controller.handleAction(host, new Action.Assign(5, "imp"));
		controller.handleAction(host, new Action.TellWhoTheyAre(5));
		controller.tick();
		assertEquals(List.of(), town.stream().flatMap(id -> chat.texts(id).stream()).toList());
		assertEquals(List.of(), chat.opened);
		assertEquals(before, town.stream().map(chat::lastState).toList());
		assertTrue(chat.received(host.id(), "Player1 is awake."), "the Storyteller goes on at once");
		assertEquals(List.of("Watching a show: Player1. It waits for them.", "Watching a show: Player3. It waits for them.",
			"Watching a show: Player5. It waits for them."), chat.texts(host.id(), Line.Kind.WARNING), "and is told what waits");

		stage.blowSeen = true;
		controller.tick();
		assertTrue(chat.received(p(1).id(), "Player2 dies."));
		assertFalse(chat.received(p(1).id(), "Wake up"), "the rest of the show isn't covered");
		assertEquals(List.of(), chat.opened);
		controller.handleAction(host, new Action.Tell(4, "And again."));
		controller.tick();
		assertFalse(chat.received(p(4).id(), "And again."), "nor by what comes after the blow");

		stage.showing = false;
		controller.tick();
		assertEquals(List.of("Wake up", "You learn: 0"), chat.texts(p(1).id()).stream().filter(List.of("Wake up", "You learn: 0")::contains).toList());
		assertEquals(1, chat.lastState(p(1).id()).nightMessages().size());
		assertFalse(chat.lastState(p(3).id()).nightMessages().getFirst().grimoire().seats().get(1).alive());
		assertEquals(List.of("Psst.", "And again."), chat.texts(p(4).id(), Line.Kind.PRIVATE));
		assertEquals("imp", chat.lastState(p(5).id()).me().character().id());
		assertEquals(3, chat.opened.size(), "two cards and the Grimoire: " + chat.opened);
	}

	/** A character whose player may look at the Grimoire by day too: what is sent while a show plays says no more than the town knows. */
	@Test
	void aGrimoireSentByDayDuringAShowIsAsTheTownKnowsIt(@TempDir Path config) throws Exception {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/own.json"), """
			[{"id": "_meta", "name": "By day"},
			 {"id": "savant", "name": "Savant", "team": "townsfolk", "ability": "Visit the Storyteller.",
			  "special": [{"type": "signal", "name": "grimoire"}]},
			 "chef", "empath", "poisoner", "imp"]""");
		SeatedGame t = SeatedGame.of(ServerData.load(config), "own", "savant", "poisoner", "chef", "imp", "empath");
		ShowingStage town = new ShowingStage();
		t.controller().attachStage(town);
		t.next(); // day 1
		town.showing = true;
		t.act(new Action.Execute(3, false, "axe"));
		t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.GRIMOIRE)));
		Snapshot.GrimoireCopy early = t.stateOf(1).nightMessages().getLast().grimoire();
		assertTrue(early.seats().get(2).alive(), "the axe is still on its way");
		town.blowSeen = true;
		town.showing = false;
		t.ticks(1);
		t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.GRIMOIRE)));
		assertFalse(t.stateOf(1).nightMessages().getLast().grimoire().seats().get(2).alive());
	}

	/** A character's own answers for the day and for the night: they would tell its player that night has fallen. */
	@Test
	void aCharactersOwnAnswersChangeOnceTheTownKnowsThatItIsNight(@TempDir Path config) throws Exception {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/own.json"), """
			[{"id": "_meta", "name": "Own answers"},
			 {"id": "savant", "name": "Savant", "team": "townsfolk", "ability": "Visit the Storyteller.",
			  "special": [{"type": "signal", "name": "player", "time": "day", "value": "Until tonight"},
			   {"type": "signal", "name": "player", "time": "night", "value": "Until tomorrow"}]},
			 "chef", "empath", "poisoner", "imp"]""");
		SeatedGame t = SeatedGame.of(ServerData.load(config), "own", "savant", "poisoner", "chef", "imp", "empath");
		ShowingStage town = new ShowingStage();
		t.controller().attachStage(town);
		t.next(); // day 1
		t.act(Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		t.act(new Action.Mark(3));
		town.showing = true;
		t.next(); // dusk
		assertEquals(List.of("Until tonight"), t.stateOf(1).ownAnswers());
		t.controller().handleAction(t.players().getFirst(), new Action.Answer(List.of(Action.CardItem.word("Until tonight"))));
		assertEquals(0, t.stateOf(1).nightMessages().getLast().night(), "said by day, for all they know");
		town.blowSeen = true;
		town.showing = false;
		t.ticks(1);
		assertEquals(List.of("Until tomorrow"), t.stateOf(1).ownAnswers());
	}

	@Test
	void whateverWaitsIsDoneAsItsOwnEndIsSeen() {
		stage.showing = true;
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		controller.startNominations(host);
		controller.next(host); // dusk
		controller.handleAction(host, new Action.Tell(1, "Psst."));
		stage.blowSeen = true;
		controller.tick();
		assertTrue(stage.heard.contains(Stage.Sound.NOMINATIONS_OPEN), "the bell waited for the blow");
		assertFalse(chat.received(p(1).id(), "Psst."), "the words for the show to end");
		stage.showing = false;
		controller.tick();
		assertTrue(chat.received(p(1).id(), "Psst."));
	}

	/** The Saint is executed at dusk: the Storyteller goes on with the night, and then accepts that evil has won. */
	@Test
	void whatWaitsInANightIsDroppedWhenTheGameEndsFirst() {
		controller.handleAction(host, new Action.Mark(2));
		stage.showing = true;
		controller.next(host); // dusk
		controller.handleAction(host, new Action.TellWhoTheyAre(1));
		controller.handleAction(host, Action.SendMessage.to(3, new Action.Card("you_learn", List.of(new Action.CardItem("word", "0")))));
		controller.declareWinner(host, "evil", null);
		stage.showing = false;
		controller.tick();
		assertEquals(List.of(), chat.opened);
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.ERROR));
		assertFalse(alive(p(1), 2), "and the town still sees how it ended");
	}

	@Test
	void whatAPlayerAnswersInANightTheTownDoesntKnowOfIsStillTheDaysToThem() {
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		controller.handleAction(host, new Action.Mark(2));
		stage.showing = true;
		controller.next(host); // dusk
		controller.answer(p(1), List.of(new Action.CardItem("word", "Psst.")));
		controller.me(p(1));
		assertEquals("[day 1] You answered: Psst.", chat.texts(p(1).id(), Line.Kind.PRIVATE).getLast());
		stage.showing = false;
		controller.tick();
		controller.me(p(1));
		assertEquals("[night] You answered: Psst.", chat.texts(p(1).id(), Line.Kind.PRIVATE).getLast());
	}

	@Test
	void whoeverComesBackWhileTheTownWatchesLearnsNoMoreThanTheRest() {
		controller.handleAction(host, new Action.Mark(2));
		stage.showing = true;
		controller.next(host); // dusk
		controller.playerLeft(p(1).id());
		controller.playerJoined(p(1).id(), p(1).name());
		assertTrue(chat.received(p(1).id(), "Welcome back to the game (day 1)."));
		assertTrue(alive(p(1), 2));
		assertEquals(Phase.DAY, chat.lastState(p(1).id()).phase());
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
