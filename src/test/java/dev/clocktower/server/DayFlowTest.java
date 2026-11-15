package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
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
			public void execution(SeatView seat, boolean dies, ExecutionStyle style) {
				circle.execution(seat, dies, style);
			}

			@Override
			public void sound(UUID player, Sound sound) {
				sounds.add(sound);
			}

			@Override
			public void tick() {
				circle.tick();
			}

			@Override
			public void settingsChanged(Settings settings) {
				circle.settingsChanged(settings);
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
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

	private JsonObject day(Actor who) {
		JsonObject state = chat.lastState(who.id());
		return state.get("dayTimer").isJsonObject() ? state.getAsJsonObject("dayTimer") : null;
	}

	private long keepSeatedChecks() {
		return commands.stream().filter(c -> c.contains("unless entity @s[tag=ct_seated] run ride @s mount")).count();
	}

	@Test
	void theDayStartsWithATimedDiscussionAndPlayersCanWalkAround() {
		JsonObject day = day(p(1));
		assertEquals("discussion", day.get("part").getAsString());
		assertEquals(300, day.get("seconds").getAsInt(), "5 minutes by default (settings.json)");
		assertEquals(1, chat.lastState(p(1).id()).get("day").getAsInt(), "the day number is still there next to the timer");
		assertTrue(chat.received(p(1).id(), "Talk to anyone, privately or publicly (5 minutes)."));
		ticks(100);
		assertEquals(0, keepSeatedChecks(), "nobody is kept seated during the discussion");
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_centre") && c.contains("Discussion 4:55")),
			"the time left shows in the middle of the circle");
	}

	@Test
	void whenTheDiscussionTimeIsUpNominationsOpenAndEveryoneIsSeatedAndKeptSeated() {
		controller.handleAction(host, "{\"a\":\"timer\",\"seconds\":2}");
		assertTrue(chat.received(p(1).id(), "0:02 left for discussion."));
		ticks(40);
		assertTrue(sounds.contains(Stage.Sound.TIME_UP));
		assertTrue(sounds.contains(Stage.Sound.NOMINATIONS_OPEN));
		assertTrue(chat.received(p(1).id(), "Nominations are open (5 minutes). Take your seats."));
		assertEquals("nominations", day(p(1)).get("part").getAsString());
		assertEquals(5, commands.stream().filter(c -> c.startsWith("ride ") && c.contains(" mount @e")).count(), "everyone sat down");

		commands.clear();
		ticks(20);
		assertEquals(5, keepSeatedChecks(), "each second, anyone standing is sat down again");
		assertTrue(commands.contains("execute as @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s1,limit=1] on passengers run tag @s add ct_seated"));
	}

	@Test
	void theStorytellerCanOpenNominationsEarlyAndANominationAlsoOpensThem() {
		controller.handleAction(host, "{\"a\":\"nominations\"}");
		assertEquals("nominations", day(p(2)).get("part").getAsString());
		controller.startNominations(host);
		assertEquals("Nominations are already open.", chat.texts(host.id(), Line.Kind.ERROR).getLast());

		controller.next(host); // dusk
		controller.next(host); // day 2
		assertEquals("discussion", day(p(2)).get("part").getAsString());
		controller.nominate(host, "Player1", "Player2");
		assertEquals("nominations", day(p(2)).get("part").getAsString(), "a nomination ends the discussion");
	}

	@Test
	void afterTheNominationTimeIsUpANewNominationNeedsConfirming() {
		controller.startNominations(host);
		controller.setDayTimer(host, 1);
		ticks(20);
		assertTrue(chat.received(p(1).id(), "The time for nominations is up."));
		assertTrue(day(p(1)).get("seconds").getAsInt() == 0);
		controller.nominate(host, "Player1", "Player2");
		JsonObject warning = chat.lastState(host.id()).getAsJsonObject("warning");
		assertEquals("The time for nominations is up.", warning.getAsJsonArray("lines").get(0).getAsString());
		controller.confirm(host, warning.get("id").getAsInt());
		assertTrue(chat.lastState(host.id()).get("vote").isJsonObject());
	}

	@Test
	void noTimeLimitWhenSetToZero() {
		controller.setDayTimer(host, 0);
		assertEquals(-1, day(p(1)).get("seconds").getAsInt());
		ticks(20 * 60 * 6);
		assertEquals("discussion", day(p(1)).get("part").getAsString());
		controller.setDayTimer(host, 4000);
		assertEquals("Choose a time from 0 to 60 minutes.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void atDuskTheMarkedPlayerIsExecutedWithTheAnimationAndNightStarts() {
		controller.nominate(host, "Player1", "Player2");
		for (int i = 1; i <= 5; i++) {
			controller.vote(p(i), true);
		}
		controller.closeVote(host);
		commands.clear();
		controller.next(host);
		assertTrue(chat.received(p(3).id(), "Player2 is executed."));
		assertFalse(chat.lastState(p(3).id()).get("dayTimer").isJsonObject(), "the day's timer is gone at night");
		ticks(1);
		assertTrue(commands.stream().anyMatch(c -> c.contains("summon") && c.contains("\"ct_exec\"")), "the execution animation starts");
		commands.clear();
		ticks(40);
		assertEquals(0, keepSeatedChecks(), "nothing to keep seated at night");
	}

	@Test
	void dayTimesComeFromSettings() {
		List<String> problems = new ArrayList<>();
		Settings s = Settings.parse("{\"day\": {\"discussionMinutes\": 2.5, \"nominationMinutes\": 0}}", problems);
		assertEquals(150, s.day().discussionSeconds());
		assertEquals(0, s.day().nominationSeconds());
		assertEquals(List.of(), problems);
	}
}
