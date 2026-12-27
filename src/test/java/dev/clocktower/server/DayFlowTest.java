package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.core.Phase;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The day: discussion (timed), then nominations with everyone kept seated, then dusk and the execution. */
class DayFlowTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final List<Stage.Sound> sounds = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		CircleStage circle = new CircleStage(controller.settings(), commands::add);
		controller.attachStage(new Stage() {
			@Override
			public void show(View view) {
				circle.show(view);
			}

			@Override
			public void seatEveryone(List<SeatView> seats) {
				circle.seatEveryone(seats);
			}

			@Override
			public void keepSeated(List<SeatView> seats) {
				circle.keepSeated(seats);
			}

			@Override
			public void play(Scene scene) {
				circle.play(scene);
			}

			@Override
			public boolean executionUnseen() {
				return circle.executionUnseen();
			}

			@Override
			public void clear() {
				circle.clear();
			}

			@Override
			public void sound(UUID player, Sound sound) {
				sounds.add(sound);
			}

			@Override
			public void reveal(List<Reveal> reveals) {
				circle.reveal(reveals);
			}

			@Override
			public List<Integer> tokensTurned() {
				return circle.tokensTurned();
			}

			@Override
			public void tick() {
				circle.tick();
			}

			@Override
			public void settingsChanged(Settings settings) {
				circle.settingsChanged(settings);
			}
		});
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		controller.next(host); // day 1
		commands.clear();
		sounds.clear();
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	private Snapshot.DayTimer day(Actor who) {
		return chat.lastState(who.id()).dayTimer();
	}

	private long keepSeatedChecks() {
		return commands.stream().filter(c -> c.contains("unless entity @s[tag=ct_seated] run ride @s mount")).count();
	}

	@Test
	void theDayStartsWithADiscussionThatHasNoTimerUntilTheStorytellerSetsOne() {
		var day = day(p(1));
		assertEquals(Snapshot.DayTimer.Part.DISCUSSION, day.part());
		assertEquals(-1, day.seconds(), "no timer by itself: the Storyteller starts one when they want one");
		assertEquals(1, chat.lastState(p(1).id()).day(), "the day number is still there");
		assertTrue(chat.received(p(1).id(), "Talk to anyone, privately or publicly."));
		ticks(100);
		assertEquals(0, keepSeatedChecks(), "nobody is kept seated during the discussion");

		controller.handleAction(host, new Action.SetDayTimer(300));
		assertEquals(300, day(p(1)).seconds());
		ticks(100);
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_centre") && c.contains("Discussion 4:55")),
			"the time left shows in the middle of the circle");

		// Set to nothing, there is no time limit again; more than an hour is refused.
		controller.setDayTimer(host, 0);
		assertEquals(-1, day(p(1)).seconds());
		ticks(20 * 60 * 6);
		assertEquals(Snapshot.DayTimer.Part.DISCUSSION, day(p(1)).part());
		controller.setDayTimer(host, 4000);
		assertEquals("Choose a time from 0 to 60 minutes.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void whenTheDiscussionTimeIsUpNominationsOpenAndEveryoneIsSeatedAndKeptSeated() {
		controller.handleAction(host, new Action.SetDayTimer(2));
		assertTrue(chat.received(p(1).id(), "0:02 left for discussion."));
		ticks(40);
		assertTrue(sounds.contains(Stage.Sound.TIME_UP));
		assertTrue(sounds.contains(Stage.Sound.NOMINATIONS_OPEN));
		assertTrue(chat.received(p(1).id(), "Nominations are open (5 minutes). Take your seats."));
		assertEquals(Snapshot.DayTimer.Part.NOMINATIONS, day(p(1)).part());
		assertEquals(5, commands.stream().filter(c -> c.contains(" unless entity @s[tag=ct_seated] run ride @s mount @e")).count(), "everyone sat down");

		commands.clear();
		ticks(20);
		assertEquals(5, keepSeatedChecks(), "each second, anyone standing is sat down again");
		assertTrue(commands.contains("execute as @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s1,limit=1] on passengers run tag @s add ct_seated"));
	}

	@Test
	void theStorytellerCanOpenNominationsEarlyAndANominationAlsoOpensThem() {
		controller.handleAction(host, new Action.StartNominations());
		assertEquals(Snapshot.DayTimer.Part.NOMINATIONS, day(p(2)).part());
		controller.startNominations(host);
		assertEquals("Nominations are already open.", chat.texts(host.id(), Line.Kind.ERROR).getLast());

		controller.next(host); // dusk
		controller.next(host); // day 2
		assertEquals(Snapshot.DayTimer.Part.DISCUSSION, day(p(2)).part());
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		assertEquals(Snapshot.DayTimer.Part.NOMINATIONS, day(p(2)).part(), "a nomination ends the discussion");
	}

	@Test
	void afterTheNominationTimeIsUpANewNominationNeedsConfirming() {
		controller.startNominations(host);
		controller.setDayTimer(host, 1);
		ticks(20);
		assertTrue(chat.received(p(1).id(), "The time for nominations is up."));
		assertTrue(day(p(1)).seconds() == 0);
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		var warning = chat.lastState(host.id()).warning();
		assertEquals("The time for nominations is up.", warning.lines().get(0));
		controller.confirm(host, warning.id());
		assertNotNull(chat.lastState(host.id()).vote());
	}

	@Test
	void atDuskTheMarkedPlayerIsExecutedWithTheAnimationAndNightStarts() {
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		for (int i = 1; i <= 5; i++) {
			controller.vote(p(i), true);
		}
		controller.closeVote(host);
		commands.clear();
		controller.next(host);
		assertEquals(5, commands.stream().filter(c -> c.contains(" unless entity @s[tag=ct_seated] run ride @s mount ")).count(),
			"everyone sits down for the night, the condemned too, before the show begins");
		assertFalse(chat.received(p(3).id(), "Player2 is executed."), "the chat waits for the show");
		assertEquals(Phase.DAY, chat.lastState(p(3).id()).phase(), "and so does their grimoire");
		ticks(1);
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon") && c.contains("\"ct_exec\"")), "the execution animation starts");
		commands.clear();
		ticks(40);
		assertEquals(0, keepSeatedChecks(), "nothing to keep seated at night");
		ticks(Execution.END);
		assertTrue(chat.received(p(3).id(), "Player2 is executed."), "and says it once the show has shown it");
		assertEquals(Phase.NIGHT, chat.lastState(p(3).id()).phase());
		assertNull(chat.lastState(p(3).id()).dayTimer(), "the day's timer is gone at night");
	}
}
