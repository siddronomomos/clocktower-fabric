package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.EndingSeen;
import dev.clocktower.server.Stage.Scene;
import dev.clocktower.server.Stage.SeatView;
import dev.clocktower.server.Stage.Struck;
import dev.clocktower.server.Stage.View;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The clock strikes: the chair that blows up, the hand that goes round from there, whom it stops at, and what the town sees when. */
class ClockStrikesTest {
	private static final Settings PLACED = Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0));
	private final Commands commands = new Commands();
	private CircleStage circle;
	private RecordingStage stage;
	/** The tick in which the scene was handed over: a show's ticks count from it, and its first plays in the next one. */
	private int handedOver;

	private static final Set<Integer> EVERY_SEAT = Set.of(1, 2, 3, 4, 5, 6, 7);
	private static final Set<UUID> EVERYONE = EVERY_SEAT.stream().map(ClockStrikesTest::player).collect(Collectors.toSet());

	private static UUID player(int seatId) {
		return new UUID(0, seatId);
	}

	private static SeatView seat(int id, boolean alive) {
		return new SeatView(id, player(id), "Player" + id, alive, true, false, false, null);
	}

	/** Seven seats, the ones named dead. */
	private static List<SeatView> seats(Integer... dead) {
		List<SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 7; id++) {
			seats.add(seat(id, !List.of(dead).contains(id)));
		}
		return seats;
	}

	private void place(Settings settings, List<SeatView> seats) {
		circle = new CircleStage(settings, commands);
		stage = new RecordingStage(circle, commands);
		stage.show(new View(seats, null, ""));
	}

	/** A scene as the controller hands it over: the scene, then the town's view, which knows nothing of it yet. */
	private void handOver(List<SeatView> asTheTownKnows, Scene scene) {
		stage.play(scene);
		stage.show(new View(asTheTownKnows, null, ""));
		handedOver = commands.now();
	}

	private static Struck struck(int seatId, boolean dies) {
		return new Struck(seat(seatId, !dies), dies);
	}

	/** Player2 has blown up (dead already, as player 5 is): of the others 3, 4 and 7 die, 1 and 6 live. */
	private static Scene.ClockStrikes blast() {
		return new Scene.ClockStrikes(seat(2, false), List.of(struck(1, false), struck(3, true), struck(4, true), struck(6, false), struck(7, true)));
	}

	private void tickUntil(int tick) {
		while (commands.now() < tick) {
			stage.tick();
		}
	}

	/** Ticks until everything it brought goes: the tick in which it is over. */
	private int tickUntilItIsOver() {
		while (!commands.contains("kill @e[tag=" + ClockStrikes.STRIKES + "]")) {
			stage.tick();
		}
		return commands.now();
	}

	/** The ticks each of these commands ran in. */
	private int only(String part) {
		assertEquals(1, commands.matching(part).size(), part + ": " + commands.matching(part));
		return commands.firstTick(part);
	}

	private static String clip(int seatId, String clip) {
		return "profile:{name:\"Player" + seatId + "\"},CustomName:\"" + clip + "\"";
	}

	/** What tells a player's figure what is to come of it. */
	private static String told(int seatId, int health) {
		return "execute as @e[tag=" + ClockStrikes.STRIKES + "_" + seatId + ",limit=1] run data merge entity @s {Health:" + health + "f}";
	}

	/** When the hand, going round from Player2, is with this one. */
	private int reaches(int seatId) {
		// (It sets off along a yaw that can be told exactly: in 256ths of a circle.)
		double start = Math.round(circle.yawToSeat(1, 7) / (360.0 / 256)) * (360.0 / 256);
		double on = ((circle.yawToSeat(seatId - 1, 7) - start) % 360 + 360) % 360;
		return handedOver + ClockStrikes.SETS_OFF + 1 + (int) Math.round(on / (360.0 / ClockStrikes.GLIDES) * ClockStrikes.EACH);
	}

	/** What makes a seat's cushion a dead player's. */
	private static String greyed(int seatId) {
		return "data merge entity @e[tag=ct_cushion,tag=ct_s" + seatId + ",limit=1] {color:\"gray\"";
	}

	@Test
	void theHandGoesRoundOnceAndEveryonesFateIsSeenAsItPasses() {
		place(PLACED, seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(handedOver + 300);
		assertEquals(handedOver + 1, only(clip(2, ClockStrikes.BODY_FUSE)));
		assertEquals(handedOver + ClockStrikes.BOOM, commands.firstTick("minecraft:explosion "));
		for (int id : List.of(3, 4, 6, 7, 1)) {
			assertEquals(handedOver + 1, only(clip(id, ClockStrikes.BODY_ROUND)), "in their chair from the start");
			assertEquals(reaches(id) - ClockStrikes.REACH, only(told(id, ClockStrikes.COMING)));
			boolean lives = id == 1 || id == 6;
			assertEquals(reaches(id), only(told(id, lives ? ClockStrikes.LIVES : ClockStrikes.GOES)), "seat " + id);
		}
		assertEquals(List.of(), commands.matching(clip(5, ClockStrikes.BODY_ROUND)), "the dead are passed by");
		// One even sweep: as many glides, as far apart, each as far; back where it began.
		for (String part : List.of(ClockStrikes.LENS, ClockStrikes.HAND)) {
			List<String> glides = commands.matching("as @e[tag=" + part + ",limit=1] run execute in minecraft:overworld run tp @s");
			List<String> round = glides.subList(glides.size() - ClockStrikes.GLIDES, glides.size());
			List<Double> yaws = round.stream().map(command -> command.split(" ")).map(words -> Double.valueOf(words[words.length - 2])).toList();
			for (int i = 1; i < yaws.size(); i++) {
				assertEquals(11.25, ((yaws.get(i) - yaws.get(i - 1)) % 360 + 360) % 360, 1e-6);
			}
			assertEquals(circle.yawToSeat(1, 7), yaws.getLast(), 1.5, "at Player2's again");
		}
	}

	/** With seats in places of their own, everyone looks from over the middle: there may be a wall on the way. */
	@Test
	void withSeatsOfTheirOwnTheLensOnlyTurns() {
		Settings.Circle far = PLACED.circle().withSeat(3, new Settings.Pos(14.0, 68.0, 9.0));
		place(PLACED.withCircle(far), seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(handedOver + 300);
		List<String> lens = commands.matching("as @e[tag=" + ClockStrikes.LENS + ",limit=1] run execute in minecraft:overworld run tp @s");
		assertEquals(ClockStrikes.GLIDES, lens.size());
		assertTrue(lens.stream().allMatch(command -> command.contains("tp @s 0 66 0 ")), lens.toString());
		assertTrue(lens.stream().anyMatch(command -> command.split(" ")[command.split(" ").length - 1].startsWith("-")), "looking up at the one on the balcony");
	}

	@Test
	void theDeadAreGreyBehindTheirSmokeAndTheTownIsToldAtTheEnd() {
		place(PLACED, seats(2, 5));
		stage.tick();
		commands.clear();
		handOver(seats(2, 5), blast());
		assertTrue(stage.outcomeUnseen(), "from the moment it is handed over");
		while (stage.outcomeUnseen()) {
			stage.tick();
		}
		int told = commands.now();
		// The town's view has them dead from here on, and nothing more changes on those seats.
		assertEquals(reaches(3) + 2, commands.firstTick(greyed(3)));
		assertEquals(reaches(7) + 2, commands.firstTick(greyed(7)));
		assertTrue(reaches(7) < told);
		assertEquals(-1, commands.firstTick(greyed(1)));
		assertEquals(-1, commands.firstTick(greyed(6)));
		commands.clear();
		stage.show(new View(seats(2, 3, 4, 5, 7), null, ""));
		tickUntil(told + 20);
		for (int id = 1; id <= 7; id++) {
			assertEquals(List.of(), commands.matching("data merge entity @e[tag=ct_cushion,tag=ct_s" + id), "seat " + id + " looks as it did");
		}
	}

	@Test
	void theChairIsGoneFromTheBlastToTheEndAndOnlyThatOne() {
		place(PLACED, seats(2, 5));
		stage.tick();
		commands.clear();
		handOver(seats(2, 5), blast());
		int boom = handedOver + ClockStrikes.BOOM;
		tickUntil(boom);
		assertEquals(boom, only("kill @e[tag=ct_cushion,tag=ct_s2]"));
		assertEquals(boom, commands.firstTick("execute as @e[tag=ct_chair,tag=ct_s2] run data merge entity @s {view_range:0f}"));
		assertEquals(List.of(), commands.summons("ct_cushion"));
		tickUntil(boom + 400);
		assertEquals(1, commands.summons("ct_cushion").size(), "it has one again");
		int back = commands.firstTick("summon minecraft:cushion");
		assertEquals(back - 1, commands.firstTick("execute as @e[tag=ct_chair,tag=ct_s2] run data merge entity @s {view_range:1f}"),
			"its wood is told of a tick before: they are seen together");
		assertEquals(back, commands.firstTick(Commands.sitsDown(player(2))));
		assertTrue(commands.indexOf(commands.summons("ct_cushion").getFirst()) < commands.indexOf(commands.seating(player(2)).getFirst()),
			"and only then does its player sit down in it");
		// It trembled, and stands where it stood.
		double[] moved = new double[2];
		for (String command : commands.matching("execute as @e[tag=ct_chair,tag=ct_s2] at @s run tp @s ~")) {
			String[] by = command.substring(command.indexOf("tp @s ~") + 7).split(" ~", -1);
			moved[0] += by[0].isEmpty() ? 0 : Double.parseDouble(by[0]);
			moved[1] += by[2].isEmpty() ? 0 : Double.parseDouble(by[2]);
		}
		assertArrayEquals(new double[2], moved, 1e-9);
	}

	/**
	 * The circle laid again while the hand goes round: the chair is still gone, whoever has died sits there dead, with no
	 * figure put back, and the hand and the lens go on. Closed instead, the next circle has every chair.
	 */
	@Test
	void aCircleLaidAgainMeanwhileKeepsWhatHasBeenSeen() {
		place(PLACED, seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(reaches(4) + 5);
		commands.clear();
		stage.settingsChanged(PLACED.with(new SettingsChange(null, null, null, null, null, new SettingsChange.Clock(false)), new ArrayList<>()));
		assertEquals(7, commands.summons("ct_cushion").size());
		assertEquals(1, commands.matching("kill @e[tag=ct_cushion,tag=ct_s2]").size(), "the gap is there again at once");
		assertTrue(commands.summons("ct_cushion").get(2).contains("color:\"gray\""), "Player3 has gone up in smoke");
		assertTrue(commands.summons("ct_cushion").get(6).contains("color:\"red\""), "Player7 hasn't");
		assertEquals(List.of(), commands.matching(clip(3, Show.BODY_WATCH)));
		assertEquals(List.of(), commands.matching("kill @e[tag=" + ClockStrikes.STRIKES + "]"));
		commands.clear();
		stage.clear();
		stage.show(new View(seats(2, 5), null, ""));
		assertEquals(7, commands.summons("ct_cushion").size());
		assertEquals(List.of(), commands.matching("kill @e[tag=ct_cushion,tag=ct_s2]"), "closed, and begun again: every chair is there");
	}

	@Test
	void itWaitsForTheExecutionToBeOver() {
		place(PLACED, seats());
		handOver(seats(), new Scene.Executed(seat(2, false), true, ExecutionStyle.AXE));
		while (stage.outcomeUnseen()) {
			stage.tick();
		}
		int executed = handedOver + Execution.END;
		assertTrue(commands.now() < executed);
		handOver(seats(2), blast());
		assertTrue(stage.outcomeUnseen(), "at once: nobody is told of the blast before they have seen it");
		while (stage.outcomeUnseen()) {
			stage.tick();
		}
		assertEquals(1, commands.matching(told(1, ClockStrikes.LIVES)).size(), "nor before the hand has been with the last of them");
		tickUntil(executed + 400);
		int fuse = only(clip(2, ClockStrikes.BODY_FUSE));
		assertTrue(fuse > executed + 1, "the execution is over, and a moment has passed: " + fuse + " after " + executed);
		assertEquals(fuse, commands.firstTick("\"" + ClockStrikes.STRIKES + "\""), "nothing of it is there before");
	}

	/** Pressed as the hand goes round, it would take everyone away from it. */
	@Test
	void aRevivalWaitsUntilTheHandHasGoneRound() {
		place(PLACED, seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(reaches(3) + 5);
		handOver(seats(2), new Scene.Revived(seat(5, true)));
		int over = tickUntilItIsOver();
		assertEquals(List.of(), commands.summons("ct_revive"), "nothing of it is there while the hand goes round");
		assertEquals(7, commands.matching(Show.LOOK_FROM_EYES).size(), "each has been put at one camera, before they were behind the lens");
		assertEquals(EVERYONE, stage.square().spectators(), "and stays for what comes");
		tickUntil(over + 10);
		int angel = commands.firstTick("\"ct_revive_5_angel\"");
		assertTrue(angel > over, "it comes a moment later: at " + angel + ", after " + over);
		tickUntil(angel + Revival.REVIVE_BACK - 1);
		assertEquals(SeatLooks.DEAD, SeatLooks.cushion(commands, 5), "their seat is a dead player's until they are back in it");
		tickUntil(angel + Revival.REVIVE_BACK);
		assertEquals(SeatLooks.ALIVE, SeatLooks.cushion(commands, 5));
	}

	/** Good's win, say, confirmed while it is still shown: nothing of that is seen before the hand has done its work. */
	@Test
	void theEndOfTheGameWaitsUntilTheHandHasGoneRound() {
		for (Scene.ClockStrikes scene : List.of(blast(), new Scene.ClockStrikes(null, List.of(struck(7, true))))) {
			commands.clear();
			place(PLACED, seats(2, 5));
			handOver(seats(2, 5), scene);
			tickUntil(handedOver + 20);
			stage.revealBegins(seats(2, 5), List.of(player(1)));
			stage.gameOver(true, List.of(player(1)));
			while (stage.endingSeen() == EndingSeen.NOTHING) {
				assertEquals(List.of(), commands.matching("run title @s"), "no words across anyone's screen");
				assertEquals(List.of(), commands.matching(Ending.ENDING), "nothing of it in the square");
				stage.tick();
			}
			int begins = commands.now();
			assertEquals(begins + 1, tickUntilItIsOver(), "it begins a tick before the show is over: nobody gets up in between");
			assertFalse(commands.matching("execute as " + player(1) + " run title @s title {text:\"Grimoire reveal\"").isEmpty());
			tickUntil(begins + Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS);
			assertEquals(EndingSeen.WINNER, stage.endingSeen(), "and who won, once the book lies open");
		}
	}

	/** The show has a figure of its own in the chair of everyone who was alive: as it ends, each has a stand-in there again. */
	@Test
	void ifTheGameEndsWithItNoChairIsEmptyInTheReveal() {
		place(PLACED, seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(reaches(3) + 5);
		stage.revealBegins(seats(2, 5), List.of());
		int over = tickUntilItIsOver();
		assertEquals(EVERY_SEAT, stage.square().standIns());
		tickUntil(over + 200);
		assertEquals(EVERY_SEAT, stage.square().standIns(), "and they stay");
		assertEquals(EVERYONE, stage.square().spectators());
	}

	/** Whoever is killed where they are turns red and topples over: the figures are far overhead before that. */
	@Test
	void closedAsTheHandGoesRoundNobodyIsSeenToFallOver() {
		place(PLACED, seats(2, 5));
		handOver(seats(2, 5), blast());
		tickUntil(reaches(3) + 5);
		commands.clear();
		stage.clear();
		int away = commands.indexOf(Commands.whiskedAtTheEnd(CircleStage.TAG));
		assertTrue(away >= 0);
		List<String> killed = commands.subList(0, away).stream().filter(command -> command.startsWith("kill ")).toList();
		assertEquals(List.of(), killed.stream().filter(kill -> picks(kill, CircleStage.TAG, ClockStrikes.STRIKES, ClockStrikes.STRIKES + "_7")).toList(), "Player7 still sat there");
		// What goes round isn't the circle's: it goes all the same.
		for (String part : List.of(ClockStrikes.LENS, ClockStrikes.HAND)) {
			assertTrue(commands.stream().anyMatch(command -> command.startsWith("kill ") && picks(command, ClockStrikes.STRIKES, part)), part);
		}
	}

	/** Whether a command on {@code @e[...]} finds something with these tags, and no others. */
	private static boolean picks(String command, String... tags) {
		String[] wanted = command.substring(command.indexOf('[') + 1, command.indexOf(']')).split(",");
		return Arrays.stream(wanted).allMatch(want -> want.startsWith("tag=!") != List.of(tags).contains(want.replaceAll("tag=!?", "")));
	}

	@Test
	void sentToOnePlayerItGoesNoFurther() {
		place(PLACED, seats(2, 3, 4, 5));
		stage.tick();
		commands.clear();
		handOver(seats(2, 3, 4, 5), new Scene.ClockStrikes(null, List.of(struck(6, true))));
		tickUntil(handedOver + 200);
		assertEquals(handedOver + 1, only(clip(6, ClockStrikes.BODY_ROUND)));
		assertEquals(handedOver + ClockStrikes.COMES, only(told(6, ClockStrikes.GOES)));
		assertEquals(handedOver + ClockStrikes.COMES + 2, commands.firstTick(greyed(6)));
		assertEquals(List.of(), commands.matching("minecraft:explosion "));
		assertEquals(List.of(), commands.matching("kill @e[tag=ct_cushion"));
		assertEquals(List.of(), commands.matching("spectate"), "its camera never moves: there is no lens to look through");
		assertFalse(stage.outcomeUnseen());
	}

	/** Everyone who watches looks through the one lens; whoever is a spectator of their own accord is left alone; and all are free at the end. */
	@Test
	void everyoneLooksThroughTheOneLens() {
		place(PLACED, seats(2, 5));
		stage.tick();
		commands.clear();
		handOver(seats(2, 5), blast());
		tickUntil(handedOver + 400);
		assertEquals(handedOver + 1, commands.firstTick("\"" + ClockStrikes.LENS + "\""));
		for (int id = 1; id <= 7; id++) {
			assertEquals(handedOver + ClockStrikes.BEHIND_THE_LENS, only("execute as " + player(id) + " " + Show.FOR_A_SHOW + "run spectate @e[tag=" + ClockStrikes.LENS + ",limit=1] @s"));
		}
		assertTrue(commands.firstTick("kill @e[tag=" + ClockStrikes.STRIKES + "]") > 0, "it all goes at the end");
	}

	/** Everyone is put behind the lens in the middle of the picture, which mustn't jump: it is where their eyes were, and looks the same way. */
	@Test
	void theLensShowsWhatEveryoneSawBeforeIt() {
		List<Settings> circles = new ArrayList<>(List.of(PLACED));
		// Seats of their own: the chair that blows up in a cellar, on a level with the others, and on balconies.
		for (double height : new double[] {58, 62.5, 64, 66.3, 69, 73}) {
			circles.add(PLACED.withCircle(PLACED.circle().withSeat(1, new Settings.Pos(6.5, height, -4.0))));
		}
		for (Settings settings : circles) {
			commands.clear();
			place(settings, seats(2, 5));
			handOver(seats(2, 5), blast());
			tickUntil(handedOver + ClockStrikes.BEHIND_THE_LENS);
			String camera = commands.matching("execute as " + player(1) + " " + Show.FOR_A_SHOW + "in ").getFirst();
			double[] eyes = numbers(camera, " run tp @s ", " facing ");
			double[] at = numbers(camera, " facing ", null);
			double down = Math.toDegrees(Math.atan2(eyes[1] + Show.EYE - at[1], Math.hypot(at[0] - eyes[0], at[2] - eyes[2])));
			String lens = commands.summons(ClockStrikes.LENS).getFirst();
			double[] place = numbers(lens, "item_display ", " {");
			String[] turned = lens.substring(lens.indexOf("Rotation:[") + 10, lens.indexOf("f],")).split("f,");
			assertArrayEquals(new double[] {eyes[0], eyes[1] + Show.EYE, eyes[2]}, place, 0.002, lens);
			assertEquals(CircleStage.yawToward(at[0] - eyes[0], at[2] - eyes[2]), turnedForAPlayer(turned[0]), 0.1, camera + "\n" + lens);
			assertEquals(down, turnedForAPlayer(turned[1]), 0.1, camera + "\n" + lens);
		}
	}

	/** The numbers in a command between these words (null: to its end). */
	private static double[] numbers(String command, String from, String to) {
		int begins = command.indexOf(from) + from.length();
		return Arrays.stream(command.substring(begins, to == null ? command.length() : command.indexOf(to, begins)).split(" ")).mapToDouble(Double::parseDouble).toArray();
	}

	/** How far a display is turned for a player, when it is turned so far: Minecraft tells them in 256ths of a circle, rounded down. */
	private static double turnedForAPlayer(String degrees) {
		return Math.floor(Double.parseDouble(degrees) * 256 / 360) * 360 / 256;
	}

	/** Spared from the execution, and picked to live: they are left sitting in the ash. */
	@Test
	void aSparedOneWhoLivesIsLeftOnTheFloor() {
		place(PLACED, seats());
		stage.tick();
		commands.clear();
		handOver(seats(), new Scene.ClockStrikes(seat(2, true), List.of(struck(2, false), struck(3, true))));
		tickUntil(handedOver + ClockStrikes.BOOM);
		assertEquals(1, commands.matching("ride @e[tag=" + ClockStrikes.STRIKES + "_fuse,limit=1] mount @e[tag=" + ClockStrikes.STRIKES + "_floor").size());
		assertEquals(List.of(), commands.matching(Commands.whisked(ClockStrikes.STRIKES + "_fuse")));
		tickUntil(handedOver + 300);
		assertEquals(List.of(), commands.matching(clip(2, ClockStrikes.BODY_ROUND)), "the hand comes back to where it set off");
		assertEquals(-1, commands.firstTick(greyed(2)));
	}

	@Test
	void withoutShowsThereIsNothingToWaitFor() {
		Settings none = PLACED.with(new SettingsChange(new SettingsChange.Execution(false, null)), new ArrayList<>());
		assertFalse(none.executionAnimation());
		place(none, seats(2, 5));
		commands.clear();
		handOver(seats(2, 5), blast());
		assertFalse(stage.outcomeUnseen());
		tickUntil(handedOver + 50);
		assertEquals(List.of(), commands.matching(ClockStrikes.STRIKES));
	}

	/** With the smallest circle there is, no piece of the chair comes near the chairs beside it, or into anyone's eyes. */
	@Test
	void thePiecesOfTheChairFlyClearOfTheNeighbours() {
		for (int count : new int[] {5, 7, 15, 20}) {
			List<String> ran = new ArrayList<>();
			CircleStage small = new CircleStage(PLACED, ran::add);
			List<SeatView> seats = new ArrayList<>();
			for (int id = 1; id <= count; id++) {
				seats.add(seat(id, true));
			}
			small.show(new View(seats, null, ""));
			ran.clear();
			small.play(new Scene.ClockStrikes(seats.get(1), List.of(new Struck(seats.get(2), true))));
			small.show(new View(seats, null, ""));
			for (int i = 0; i < 100; i++) {
				small.tick();
			}
			double[] first = small.seatPlace(0, count);
			double[] third = small.seatPlace(2, count);
			Pattern places = Pattern.compile("_piece\\d+(?:,limit=1\\] run execute in minecraft:overworld run tp @s |.*?)([-0-9.]+) ([-0-9.]+) ([-0-9.]+)$");
			int moves = 0;
			for (String command : ran) {
				Matcher place = places.matcher(command);
				if (!command.contains("tp @s") || !command.contains("_piece") || !place.find()) {
					continue;
				}
				moves++;
				double x = Double.parseDouble(place.group(1));
				double z = Double.parseDouble(place.group(3));
				for (double[] other : List.of(first, third)) {
					assertTrue(Math.hypot(x - other[0], z - other[2]) > 1.1, count + " seats: " + command);
				}
			}
			assertEquals(18, moves, "nine pieces, up and down");
		}
	}

	@Test
	void everythingItBringsCarriesItsTag() {
		place(PLACED, seats(2, 5));
		stage.tick();
		commands.clear();
		handOver(seats(2, 5), blast());
		tickUntil(handedOver + 400);
		for (String command : commands) {
			assertTrue(!command.contains("summon") || command.contains("\"" + ClockStrikes.STRIKES + "\"") || command.contains("\"ct_standin\"")
				|| command.contains("\"ct_cushion\""), "the others' stand-ins and the new cushion are the circle's; the rest is the show's: " + command);
		}
		assertEquals(1, commands.matching("kill @e[tag=" + ClockStrikes.STRIKES + "]").size());
	}

	// ------------------------------------------------------------ as the Storyteller runs it

	private static void apply(SeatedGame game, String suggested, Integer... picked) {
		game.act(new Action.ApplySuggestion(game.state().suggestions().stream().filter(suggestion -> suggestion.text().startsWith(suggested)).findFirst().orElseThrow().id(),
			List.of(picked)));
	}

	private static boolean alive(SeatedGame game, int inWhose, int seat) {
		return game.stateOf(inWhose).seats().stream().filter(one -> one.id() == seat).findFirst().orElseThrow().alive();
	}

	/** Everyone has pointed at Grumm while Papa is still seen to come back to life: the clock waits for that, and so does what is told of it. */
	@Test
	void whomEveryonePointedAtIsDeadForTheTownOnceTheHandHasComeForThem() {
		SeatedGame game = SeatedGame.of("tb", "chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		game.controller().attachStage(new RecordingStage(game.controller().settings(), commands));
		game.controller().setCircle(game.host(), "minecraft:overworld", 0, 64, 0);
		game.next();
		game.act(new Action.Execute(5, false, "axe"));
		game.ticks(Execution.END);
		apply(game, "Dinnerbone explodes", 1, 2, 7);
		while (commands.matching("kill @e[tag=" + ClockStrikes.STRIKES + "]").isEmpty()) {
			game.ticks(1);
		}
		apply(game, "Everyone points at who dies");
		game.players().forEach(player -> game.controller().handleAction(player, new Action.Point(7)));
		game.act(new Action.Revive(3, false));
		game.ticks(30);
		game.act(new Action.FreezePointing());
		assertEquals("Grumm dies", game.state().pointing().outcome().button());
		game.act(new Action.ApplySuggestion(game.state().pointing().outcome().suggestion()));
		assertFalse(game.seat(7).alive(), "the Storyteller's grimoire has it at once");
		while (commands.matching(told(7, ClockStrikes.GOES)).isEmpty()) {
			assertFalse(game.chat().received(game.player(1), "Grumm dies."), "nothing in the chat before the hand is there");
			assertTrue(alive(game, 1, 7), "nor in anyone's grimoire");
			game.ticks(1);
		}
		assertTrue(commands.contains("kill @e[tag=ct_revive_3]"), "it waited for Papa to be back");
		game.ticks(6);
		assertTrue(game.chat().received(game.player(1), "Grumm dies."));
		assertFalse(alive(game, 1, 7));
	}
}
