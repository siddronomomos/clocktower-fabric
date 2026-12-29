package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The stage the tests hand the controller, and the record of what its circle ran. */
class RecordingStageTest {
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0));

	/** A call the stage underneath was given, and what it answered. */
	private record Call(Method method, List<Object> arguments, Object answer) {
	}

	private static Stage.SeatView seat(int id) {
		return new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, null);
	}

	@Test
	void everyCallReachesTheStageItPlaysOn() throws ReflectiveOperationException {
		List<Call> calls = new ArrayList<>();
		boolean[] yes = {true};
		Stage under = (Stage) Proxy.newProxyInstance(Stage.class.getClassLoader(), new Class<?>[] {Stage.class}, (proxy, method, args) -> {
			Object answer = method.getReturnType() == boolean.class ? yes[0] : method.getReturnType() == List.class ? List.of(yes[0] ? 7 : 8) : null;
			calls.add(new Call(method, args == null ? List.of() : Arrays.asList(args), answer));
			return answer;
		});
		RecordingStage stage = new RecordingStage(under, new Commands());
		List<Method> methods = Arrays.stream(Stage.class.getMethods()).filter(m -> !Modifier.isStatic(m.getModifiers())).toList();
		// Twice over, with other arguments and the other answers: whatever the recording stage gave in place of them would show.
		for (int round = 0; round < 2; round++) {
			yes[0] = round == 0;
			for (Method method : methods) {
				Object[] args = new Object[method.getParameterCount()];
				for (int i = 0; i < args.length; i++) {
					args[i] = argument(method.getGenericParameterTypes()[i], i, round);
				}
				Object answer = method.invoke(stage, args);
				Call last = calls.getLast();
				assertEquals(method, last.method(), method.getName() + " is passed on");
				assertEquals(Arrays.asList(args), last.arguments(), method.getName() + " is passed on as it came");
				assertEquals(last.answer(), answer, method.getName() + " answers what the stage under it answers");
				switch (method.getName()) {
					case "play" -> assertEquals(args[0], stage.scenes.getLast());
					case "sound" -> assertEquals(args[1], stage.sounds.getLast());
					case "actionBar" -> assertEquals(args[1], stage.actionBars.getLast());
					case "teleport" -> assertEquals(args.length == 6
						? new Players.Location((String) args[1], (double) args[2], (double) args[3], (double) args[4], (float) args[5])
						: new Players.Location((String) args[1], (double) args[2], (double) args[3], (double) args[4]), stage.sentTo.get((UUID) args[0]));
					default -> {
					}
				}
			}
		}
		assertEquals(2 * methods.size(), calls.size(), "each call is passed on once: what is read is reset as it is read");
		assertEquals(2, stage.scenes.size());
		assertEquals(2, stage.sounds.size());
		assertEquals(2, stage.actionBars.size());
		assertEquals(2, stage.sentTo.size());
	}

	/** An argument of this type, told apart from every other one by its place in the call and by the round. */
	private static Object argument(Type type, int place, int round) {
		Stage.SeatView seat = seat(2 + round);
		if (type instanceof ParameterizedType list) {
			return List.of(argument(list.getActualTypeArguments()[0], place, round));
		}
		if (type == UUID.class) {
			return new UUID(round, 9);
		}
		if (type == String.class) {
			return "text " + place + " of round " + round;
		}
		if (type == double.class) {
			return 1.5 + place + 10 * round;
		}
		if (type == float.class) {
			return 90f + round;
		}
		if (type == int.class) {
			return 3 + round;
		}
		if (type == boolean.class) {
			return round == 0;
		}
		if (type == Stage.SeatView.class) {
			return seat;
		}
		if (type == Stage.Reveal.class) {
			return new Stage.Reveal(seat, "imp", "Imp", "demon", round == 1);
		}
		if (type == Stage.View.class) {
			return new Stage.View(List.of(seat), null, "Day " + round);
		}
		if (type == Stage.Scene.class) {
			return new Stage.Scene.Revived(seat);
		}
		if (type == Stage.Sound.class) {
			return Stage.Sound.values()[round];
		}
		if (type == Settings.class) {
			return round == 0 ? Settings.defaults() : PLACED;
		}
		if (type == Settings.Door.class) {
			return new Settings.Door(1.5, 64, 2.5 + round, "south", 1);
		}
		return fail("no argument of the type " + type);
	}

	@Test
	void eachCommandCarriesTheTickOfTheCircleThatRanIt() {
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		Commands commands = new Commands();
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		Actor host = new Actor(UUID.randomUUID(), "Host", true);
		controller.newGame(host, "tb");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		for (int i = 1; i <= characters.length; i++) {
			controller.addPlayer(host, UUID.randomUUID(), "Player" + i);
			controller.assign(host, chat.seat("Player" + i), characters[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.start(host);
		controller.next(host); // day 1
		for (int i = 0; i < 30; i++) {
			controller.tick();
		}
		controller.handleAction(host, new Action.Mark(chat.seat("Player2")));
		commands.clear();
		controller.next(host); // dusk: Player2 is executed
		int dusk = commands.now();
		assertEquals(30, dusk, "the circle's own count of its ticks");
		assertEquals(dusk, commands.firstTick(" run ride @s mount "), "the town sits down at once");
		for (int i = 0; i < Execution.TOLL_1; i++) {
			controller.tick();
		}
		assertEquals(dusk + 1, commands.firstTick("\"" + Execution.EXEC + "\""), "the show begins on the next tick");
		assertEquals(dusk + Execution.TOLL_1, commands.firstTick("playsound minecraft:block.bell.use master @a "), "and tolls on time");
	}

	@Test
	void clearingForgetsWhatRanButNotTheTime() {
		Commands commands = new Commands();
		commands.accept("say one");
		commands.tick();
		commands.tick();
		commands.accept("say two");
		assertEquals(0, commands.firstTick("one"));
		assertEquals(2, commands.firstTick("two"));
		assertEquals(0, commands.firstTick("say"), "the first that ran");
		assertEquals(-1, commands.firstTick("three"));
		assertEquals(List.of("say two"), commands.matching("two"));
		commands.clear();
		assertEquals(List.of(), commands);
		assertEquals(-1, commands.firstTick("two"));
		commands.accept("say three");
		assertEquals(2, commands.firstTick("three"), "the time goes on");
	}

	@Test
	void itReadsAsTheListOfTheTextsThatRan() {
		Commands commands = new Commands();
		commands.accept("say one");
		commands.accept("say two");
		assertEquals(List.of("say one", "say two"), commands);
		assertEquals("[say one, say two]", commands.toString(), "as a failed check prints it");
		assertEquals(1, commands.indexOf("say two"));
	}

	@Test
	void theShapesTestsAskAboutAreTheCirclesOwnCommands() {
		Commands commands = new Commands();
		Stage stage = new RecordingStage(PLACED, commands);
		List<Stage.SeatView> seats = List.of(seat(1), seat(2), seat(3));
		stage.show(new Stage.View(seats, null, ""));
		stage.seatEveryone(seats);
		assertEquals(List.of("execute as " + seat(2).player() + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"),
			commands.seating(seat(2).player()), "the circle sits them on their cushion: that line, and not the two that get them there");
		assertEquals(List.of(), commands.seating(new UUID(0, 9)), "and nobody who isn't in it");
		commands.clear();
		commands.accept("execute in minecraft:overworld run summon minecraft:block_display 0 64 0 {Tags:[\"clocktower\",\"ct_stool\"]}");
		commands.accept("execute in minecraft:overworld run summon minecraft:block_display 0 65 0 {Tags:[\"clocktower\",\"ct_stool_leg\"]}");
		commands.accept("data merge entity @e[tag=ct_stool,limit=1] {CustomName:\"ct_stool\"}");
		assertEquals(List.of(commands.getFirst()), commands.summons("ct_stool"), "what summons that very tag, and nothing else");
	}
}
