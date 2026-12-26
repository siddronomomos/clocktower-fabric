package dev.clocktower.grimoire;

import static dev.clocktower.grimoire.Nights.seat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.grimoire.Gestures.Key;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Line;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What the Storyteller's keys do, with their rows in the cog's menu and their buttons under the table, in real games.
 */
class StorytellerKeysTest {
	/** Every key of the Storyteller's, in the order of their rows. */
	private static final List<String> ORDER = List.of("1", "2", "3", "4", "5", "N", "C", "O", "Z", "R", "Q");

	/** The first night of the seven, round a circle built in the world. */
	private static Table seven() {
		Table t = Nights.seven();
		buildCircle(t);
		return t;
	}

	private static void buildCircle(Table t) {
		t.controller().setCircle(t.host(), "minecraft:overworld", 0, 64, 0);
	}

	/** The next game, before it starts. */
	private static Table setup() {
		Table t = ended();
		t.act(new Action.NewGame("tb"));
		assertEquals(Phase.SETUP, t.state().phase());
		return t;
	}

	/** The first day of the seven. */
	private static Table day() {
		Table t = seven();
		t.act(new Action.Next());
		return t;
	}

	/** The second night of the seven. */
	private static Table night() {
		Table t = day();
		t.act(new Action.Next());
		assertEquals(Phase.NIGHT, t.state().phase());
		return t;
	}

	/** The first day, Notch nominating Papa: a vote is open. */
	private static Table vote() {
		Table t = day();
		t.act(new Action.Nominate(1, 3));
		assertNotNull(t.state().vote(), "a vote is open");
		return t;
	}

	/** The seven's game, over on its first night. */
	private static Table ended() {
		Table t = seven();
		t.act(new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, t.state().phase());
		return t;
	}

	private static List<String> names(Snapshot state, boolean seatsMode) {
		return Gestures.keys(state, seatsMode).stream().map(Key::name).toList();
	}

	/** That key in a grimoire drawn from this state, seats mode off. */
	private static Key entry(Snapshot state, String name) {
		return Gestures.keys(state, false).stream().filter(key -> key.name().equals(name)).findFirst()
			.orElseThrow(() -> new AssertionError("no " + name + " among " + names(state, false)));
	}

	@Test
	void beforeTheGameTheSetupScreensHaveTheirKeysAndButtons() {
		Snapshot state = setup().state();
		List<Key> keys = Gestures.keys(state, false);
		assertEquals(List.of("1", "2", "3", "4", "5", "C", "O", "R", "Q"), keys.stream().map(Key::name).toList());
		assertEquals(List.of("Gather your players", "Select edition", "The town: seats, homes, doors…",
			"Add Fabled or Loric", "Select characters", "Character sheet", "Night order sheet", "Recall to the town square",
			"Settings…"), keys.stream().map(Key::row).toList());
		List<String> bars = keys.stream().map(Key::bar).toList();
		assertEquals(Arrays.asList("Seats (1)", "Edition (2)", "Town (3)", "NPCs (4)", "Characters (5)", null, null, null,
			null), bars);
		assertEquals(List.of(new Does.SeatsMode(), new Does.Edition(), new Does.Town(), new Does.AddNpc(),
			new Does.Characters(), new Does.Sheet("characters"), new Does.Sheet("first"),
			new Does.Send(new Action.SeatEveryone()), new Does.Settings()), keys.stream().map(Key::does).toList());
		List<String> seatsMode = Gestures.keys(state, true).stream().map(Key::bar).toList();
		assertEquals("Seats ✔ (1)", seatsMode.getFirst());
		assertEquals(bars.subList(1, bars.size()), seatsMode.subList(1, seatsMode.size()));
	}

	/** Before the server has sent a state, the grimoire's keys are those before the game. */
	@Test
	void aStateWithNoPhaseHasTheKeysOfBeforeTheGame() {
		Snapshot empty = SnapshotJson.read("{}");
		assertNull(empty.phase());
		assertEquals(Gestures.keys(Table.inSetup("tb").state(), false), Gestures.keys(empty, false));
	}

	@Test
	void onTheFirstNightNGoesToTheDayAndItsButtonSaysDawn() {
		Table t = seven();
		assertEquals(Phase.FIRST_NIGHT, t.state().phase());
		assertEquals(List.of("3", "4", "N", "C", "O", "R", "Q"), names(t.state(), false));
		Key n = entry(t.state(), "N");
		assertEquals("Go to the day", n.row());
		assertEquals("Dawn", n.bar());
		assertEquals(new Does.Send(new Action.Next()), n.does());
		assertEquals(List.of("N"), Gestures.keys(t.state(), false).stream().filter(key -> key.bar() != null)
			.map(Key::name).toList(), "only N has a button");
		assertEquals(new Does.Sheet("first"), entry(t.state(), "O").does());
		t.act(((Does.Send) n.does()).action());
		assertEquals(Phase.DAY, t.state().phase());
	}

	@Test
	void byDayNGoesToTheNightAndItsButtonSaysWhomDuskExecutes() {
		Table t = day();
		assertEquals(List.of("3", "4", "N", "C", "O", "Z", "R", "Q"), names(t.state(), false));
		Key n = entry(t.state(), "N");
		assertEquals("Go to the night", n.row());
		assertEquals("Dusk", n.bar());
		assertEquals(new Does.Sheet("other"), entry(t.state(), "O").does());
		Key z = entry(t.state(), "Z");
		assertEquals("Set timer…", z.row());
		assertEquals(new Does.Timer(), z.does());
		assertNull(z.bar());
		t.act(new Action.Mark(3));
		n = entry(t.state(), "N");
		assertEquals("Dusk: execute Papa", n.bar());
		t.act(((Does.Send) n.does()).action());
		assertEquals(Phase.NIGHT, t.state().phase());
		assertFalse(seat(t.state(), 3).alive(), "Papa was executed");
		assertEquals(List.of("3", "4", "N", "C", "O", "R", "Q"), names(t.state(), false));
		assertEquals("Go to the day", entry(t.state(), "N").row());
		assertEquals("Dawn", entry(t.state(), "N").bar());
	}

	/** In a circle moved before the game a seat's number is not its place in the circle: Dusk names the player marked. */
	@Test
	void inACircleMovedBeforeTheGameDuskNamesWhomItExecutes() {
		Table t = Nights.twoAnswersWaitInAMovedCircle();
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		assertEquals(2, t.state().seats().getFirst().id(), "the second seat sits first");
		t.act(new Action.Mark(1));
		assertEquals("Dusk: execute Notch", entry(t.state(), "N").bar());
	}

	@Test
	void afterTheGameTheTownTheSheetsTheSquareAndTheSettingsHaveKeys() {
		Snapshot state = ended().state();
		assertEquals(List.of("3", "C", "O", "R", "Q"), names(state, false));
		assertTrue(Gestures.keys(state, false).stream().allMatch(key -> key.bar() == null), "no buttons");
		assertEquals(new Does.Sheet("other"), entry(state, "O").does());
	}

	/** While a vote is open the game would refuse dusk, so N is not there; once the vote is cancelled, it is back. */
	@Test
	void duringAVoteTheNightIsNotOffered() {
		Table t = vote();
		assertEquals(List.of("3", "4", "C", "O", "Z", "R", "Q"), names(t.state(), false));
		t.act(new Action.CancelVote());
		assertNull(t.state().vote(), "the vote is cancelled");
		Key n = entry(t.state(), "N");
		assertEquals("Go to the night", n.row());
		assertEquals("Dusk", n.bar());
		assertEquals(new Does.Send(new Action.Next()), n.does());
	}

	/** While a win waits the game would refuse dawn and dusk; once it is dismissed, N is back. */
	@Test
	void whileAWinWaitsTheNextPhaseIsNotOffered() {
		Table byDay = day();
		byDay.act(new Action.Kill(4, false));
		for (Table t : List.of(Nights.aWinWaitsAtNight(), byDay)) {
			Phase phase = t.state().phase();
			assertNotNull(t.state().pendingWin(), phase + ": a win waits");
			assertFalse(names(t.state(), false).contains("N"), phase.toString());
			t.act(new Action.Next());
			assertEquals(phase, t.state().phase(), "the game refuses it");
			assertEquals("A win is waiting for the Storyteller: confirm it or dismiss it first.",
				t.sent().lines(t.host().id()).getLast().text());
			t.act(new Action.DismissWin());
			Key n = entry(t.state(), "N");
			assertEquals(phase.isNight() ? "Dawn" : "Dusk", n.bar());
			t.act(((Does.Send) n.does()).action());
			assertNotEquals(phase, t.state().phase());
		}
	}

	@Test
	void theGameRefusesDuskDuringAVote() {
		Table t = vote();
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		assertNotNull(t.state().vote(), "the vote is still open");
		Line last = t.sent().lines(t.host().id()).getLast();
		assertEquals(Line.Kind.ERROR, last.kind());
		assertEquals("Close or cancel the current vote first.", last.text());
	}

	/** Until the circle is built there is no town square, and the game refuses to call anyone back to it. */
	@Test
	void thePlayersAreRecalledOnlyToACircleThatIsBuilt() {
		Table t = Nights.seven();
		assertFalse(names(t.state(), false).contains("R"));
		t.act(new Action.SeatEveryone());
		Line last = t.sent().lines(t.host().id()).getLast();
		assertEquals(Line.Kind.ERROR, last.kind());
		assertTrue(last.text().startsWith("Place the circle first"), last.text());
		buildCircle(t);
		Key r = entry(t.state(), "R");
		assertEquals("Recall to the town square", r.row());
		int before = t.sent().lines(t.host().id()).size();
		t.act(((Does.Send) r.does()).action());
		List<Line> lines = t.sent().lines(t.host().id());
		assertTrue(lines.subList(before, lines.size()).stream().noneMatch(line -> line.kind() == Line.Kind.ERROR));
	}

	/** C and O have the character sheet and the night's order: the first night's until it is over, then the other nights'. */
	@Test
	void theSheetKeysHaveTheCharactersAndTheNightsOrder() {
		sheets("before the game", setup().state(), "first");
		sheets("the first night", Nights.seven().state(), "first");
		sheets("the first day", day().state(), "other");
		sheets("the second night", night().state(), "other");
		sheets("after the game", ended().state(), "other");
	}

	/** C and O in a grimoire drawn from this state. */
	private static void sheets(String moment, Snapshot state, String night) {
		assertEquals(new Does.Sheet("characters"), entry(state, "C").does(), moment);
		assertEquals(new Does.Sheet(night), entry(state, "O").does(), moment);
	}

	/**
	 * In every night of {@link Nights}, before the game and during a vote, seats mode off and on: each key is there
	 * once, in its place, exactly in the phases it belongs to, and does its one thing; a button is there exactly
	 * for 1 to 5 before the game, with the key in brackets, and for N, with dawn or dusk.
	 */
	@Test
	void inEveryNightEachKeyIsThereOnceInItsPlaceWithItsButton() throws ReflectiveOperationException {
		Map<String, Snapshot> states = new LinkedHashMap<>();
		Nights.all().forEach((name, t) -> states.put(name, t.state()));
		states.put("setup", setup().state());
		states.put("vote", vote().state());
		for (Map.Entry<String, Snapshot> moment : states.entrySet()) {
			everyKey(moment.getKey(), moment.getValue(), false);
			everyKey(moment.getKey() + ", seats mode", moment.getValue(), true);
		}
	}

	private static void everyKey(String moment, Snapshot state, boolean seatsMode) {
		Phase phase = state.phase();
		boolean setup = phase == Phase.SETUP;
		List<Key> keys = Gestures.keys(state, seatsMode);
		List<String> belong = ORDER.stream().filter(name -> switch (name) {
			case "1", "2", "5" -> setup;
			case "4" -> phase != Phase.ENDED;
			case "N" -> (phase == Phase.DAY || phase.isNight()) && state.vote() == null && state.pendingWin() == null;
			case "Z" -> phase == Phase.DAY;
			case "R" -> state.town().placed();
			default -> true;
		}).toList();
		assertEquals(belong, keys.stream().map(Key::name).toList(), moment);
		for (Key key : keys) {
			assertEquals(does(key.name(), phase), key.does(), moment + ": " + key.name());
			String bar = key.bar();
			switch (key.name()) {
				case "1", "2", "3", "4", "5" -> {
					if (setup) {
						assertTrue(bar.endsWith(" (" + key.name() + ")"), moment + ": " + bar);
					} else {
						assertNull(bar, moment + ": " + key.name());
					}
				}
				case "N" -> assertEquals(phase.isNight() ? "Dawn" : dusk(state), bar, moment);
				default -> assertNull(bar, moment + ": " + key.name());
			}
		}
	}

	/** What the key of that name does, in every phase that has it. */
	private static Does does(String key, Phase phase) {
		return switch (key) {
			case "1" -> new Does.SeatsMode();
			case "2" -> new Does.Edition();
			case "3" -> new Does.Town();
			case "4" -> new Does.AddNpc();
			case "5" -> new Does.Characters();
			case "N" -> new Does.Send(new Action.Next());
			case "C" -> new Does.Sheet("characters");
			case "O" -> new Does.Sheet(phase == Phase.SETUP || phase == Phase.FIRST_NIGHT ? "first" : "other");
			case "Z" -> new Does.Timer();
			case "R" -> new Does.Send(new Action.SeatEveryone());
			case "Q" -> new Does.Settings();
			default -> throw new AssertionError("no key " + key);
		};
	}

	/** By day, N's button: dusk, and whom it executes. */
	private static String dusk(Snapshot state) {
		Integer marked = state.aboutToDie();
		return marked == null ? "Dusk" : "Dusk: execute " + seat(state, marked).name();
	}
}
