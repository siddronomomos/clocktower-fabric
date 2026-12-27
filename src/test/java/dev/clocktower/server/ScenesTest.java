package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the controller hands the stage to play, as values: which scene, with whose seats, in which style. */
class ScenesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final RecordingStage stage = new RecordingStage();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(stage);
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.of(new Location("minecraft:overworld", 30, 64, 30));
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.NightDeaths(null, "reaper"))));
		controller.start(host);
	}

	private static List<Integer> seatIds(List<Stage.SeatView> seats) {
		return seats.stream().map(Stage.SeatView::seatId).toList();
	}

	private static List<Integer> deaths(Stage.Scene.LastNight lastNight) {
		return lastNight.deaths().stream().map(died -> died.seat().seatId()).toList();
	}

	@Test
	void atDuskTheTownSitsDownThenWatchesTheExecutionTheDayEndedWith() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(2));
		stage.scenes.clear();
		controller.next(host); // dusk
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, stage.scenes.getLast());
		assertEquals(1, stage.scenes.size());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(dusk.seated()));
		assertEquals(2, dusk.executed().seat().seatId());
		assertFalse(dusk.executed().seat().alive(), "the condemned as the town now sees them");
		assertTrue(dusk.executed().dies());
		assertEquals(ExecutionStyle.AXE, dusk.executed().style());
	}

	@Test
	void atDuskWhileEveryoneIsAtHomeNobodySitsDown() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(2));
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		stage.scenes.clear();
		controller.next(host); // dusk
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, stage.scenes.getLast());
		assertEquals(List.of(), dusk.seated(), "they stay at home");
		assertEquals(2, dusk.executed().seat().seatId());
	}

	@Test
	void atDawnLastNightIsShownAfterAPause() {
		controller.kill(host, chat.seat("Player5"));
		stage.scenes.clear();
		controller.next(host); // dawn
		Stage.Scene.LastNight dawn = assertInstanceOf(Stage.Scene.LastNight.class, stage.scenes.getLast());
		assertEquals(List.of(5), deaths(dawn));
		assertEquals(NightDeathStyle.REAPER, dawn.deaths().getFirst().style());
		assertEquals(List.of(), dawn.revivals());
		assertTrue(dawn.afterAPause());
	}

	@Test
	void whenEveryoneIsAtHomeLastNightWaitsUntilTheyAreBackInTheSquare() {
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		controller.kill(host, chat.seat("Player5"));
		stage.scenes.clear();
		controller.next(host); // dawn: nobody is in the circle to see it
		assertEquals(List.of(), stage.scenes);
		controller.handleAction(host, new Action.SeatEveryone());
		Stage.Scene.BackInTheSquare back = assertInstanceOf(Stage.Scene.BackInTheSquare.class, stage.scenes.getLast());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(back.seated()));
		assertEquals(List.of(5), deaths(back.lastNight()));
		assertTrue(back.lastNight().afterAPause());
		controller.handleAction(host, new Action.SeatEveryone());
		assertNull(assertInstanceOf(Stage.Scene.BackInTheSquare.class, stage.scenes.getLast()).lastNight(), "shown once");
	}

	@Test
	void byDayAnExecutionAndARevivalAreEachAScene() {
		controller.next(host); // day 1
		stage.scenes.clear();
		controller.handleAction(host, new Action.Execute(2, false, "pyre"));
		Stage.Scene.Executed executed = assertInstanceOf(Stage.Scene.Executed.class, stage.scenes.getLast());
		assertEquals(2, executed.seat().seatId());
		assertFalse(executed.seat().alive());
		assertTrue(executed.dies());
		assertEquals(ExecutionStyle.PYRE, executed.style());
		controller.revive(host, 2);
		Stage.Scene.Revived revived = assertInstanceOf(Stage.Scene.Revived.class, stage.scenes.getLast());
		assertEquals(2, revived.seat().seatId());
		assertTrue(revived.seat().alive());
		assertEquals(2, stage.scenes.size());
	}

	@Test
	void aDeadPlayerIsExecutedWithoutDyingAgain() {
		controller.next(host); // day 1
		controller.kill(host, 2);
		stage.scenes.clear();
		int heard = chat.texts(host.id(), Line.Kind.PUBLIC).size();
		controller.handleAction(host, new Action.Execute(2, false, "axe"));
		Stage.Scene.Executed executed = assertInstanceOf(Stage.Scene.Executed.class, stage.scenes.getLast());
		assertEquals(1, stage.scenes.size());
		assertEquals(2, executed.seat().seatId());
		assertFalse(executed.seat().alive());
		assertFalse(executed.dies(), "they were dead already");
		List<String> told = chat.texts(host.id(), Line.Kind.PUBLIC);
		assertEquals(List.of("Player2 is executed."), told.subList(heard, told.size()));
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).contains("Player2 was already dead."));
		// It is the day's execution all the same.
		controller.handleAction(host, new Action.Execute(3, false, "axe"));
		assertEquals(List.of("There has already been an execution today."), chat.lastState(host.id()).warning().lines());
		assertEquals(1, stage.scenes.size());
	}

	@Test
	void atDuskADeadPlayerMarkedForExecutionIsExecutedWithoutDyingAgain() {
		controller.next(host); // day 1
		controller.kill(host, 2);
		controller.handleAction(host, new Action.Mark(2));
		stage.scenes.clear();
		controller.next(host); // dusk
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, stage.scenes.getLast());
		assertEquals(1, stage.scenes.size());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(dusk.seated()), "night falls all the same");
		assertEquals(2, dusk.executed().seat().seatId());
		assertFalse(dusk.executed().dies(), "they were dead already");
	}

	@Test
	void atDuskAnExecutionThatMeetsAWinSitsTheTownDownAsAnyOtherDoes() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(4)); // the Imp
		stage.scenes.clear();
		controller.next(host); // dusk: good's win waits for the Storyteller, and it stays day
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, stage.scenes.getLast());
		assertEquals(1, stage.scenes.size());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(dusk.seated()), "staying up would tell them that a win waits");
		assertEquals(4, dusk.executed().seat().seatId());
		assertTrue(dusk.executed().dies());
	}

	@Test
	void anEndingTakenBackSitsEveryoneDownAgain() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		stage.scenes.clear();
		controller.handleAction(host, new Action.CancelReveal());
		Stage.Scene.EndingTakenBack back = assertInstanceOf(Stage.Scene.EndingTakenBack.class, stage.scenes.getLast());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(back.seated()));
	}
}
