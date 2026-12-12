package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the controller hands the stage to play, as values: which scene, with whose seats, in which style. */
class ScenesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<Stage.Scene> played = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new EmptyStage() {
			@Override
			public void play(Stage.Scene scene) {
				played.add(scene);
			}
		}, config.resolve(Settings.FILE_NAME));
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
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"style\":\"axe\"}}}");
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"nightDeaths\":{\"style\":\"reaper\"}}}");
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
		played.clear();
		controller.next(host); // dusk
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, played.getLast());
		assertEquals(1, played.size());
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
		played.clear();
		controller.next(host); // dusk
		Stage.Scene.Dusk dusk = assertInstanceOf(Stage.Scene.Dusk.class, played.getLast());
		assertEquals(List.of(), dusk.seated(), "they stay at home");
		assertEquals(2, dusk.executed().seat().seatId());
	}

	@Test
	void atDawnLastNightIsShownAfterAPause() {
		controller.kill(host, chat.seat("Player5"));
		played.clear();
		controller.next(host); // dawn
		Stage.Scene.LastNight dawn = assertInstanceOf(Stage.Scene.LastNight.class, played.getLast());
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
		played.clear();
		controller.next(host); // dawn: nobody is in the circle to see it
		assertEquals(List.of(), played);
		controller.handleAction(host, new Action.SeatEveryone());
		Stage.Scene.BackInTheSquare back = assertInstanceOf(Stage.Scene.BackInTheSquare.class, played.getLast());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(back.seated()));
		assertEquals(List.of(5), deaths(back.lastNight()));
		assertTrue(back.lastNight().afterAPause());
		controller.handleAction(host, new Action.SeatEveryone());
		assertNull(assertInstanceOf(Stage.Scene.BackInTheSquare.class, played.getLast()).lastNight(), "shown once");
	}

	@Test
	void byDayAnExecutionAndARevivalAreEachAScene() {
		controller.next(host); // day 1
		played.clear();
		controller.handleAction(host, new Action.Execute(2, false, "pyre"));
		Stage.Scene.Executed executed = assertInstanceOf(Stage.Scene.Executed.class, played.getLast());
		assertEquals(2, executed.seat().seatId());
		assertFalse(executed.seat().alive());
		assertTrue(executed.dies());
		assertEquals(ExecutionStyle.PYRE, executed.style());
		controller.revive(host, 2);
		Stage.Scene.Revived revived = assertInstanceOf(Stage.Scene.Revived.class, played.getLast());
		assertEquals(2, revived.seat().seatId());
		assertTrue(revived.seat().alive());
		assertEquals(2, played.size());
	}

	@Test
	void anEndingTakenBackSitsEveryoneDownAgain() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(4, false, "axe")); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		played.clear();
		controller.handleAction(host, new Action.CancelReveal());
		Stage.Scene.EndingTakenBack back = assertInstanceOf(Stage.Scene.EndingTakenBack.class, played.getLast());
		assertEquals(List.of(1, 2, 3, 4, 5), seatIds(back.seated()));
	}
}
