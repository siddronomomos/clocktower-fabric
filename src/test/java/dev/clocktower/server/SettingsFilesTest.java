package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.action.Action;
import dev.clocktower.action.NumberSetting;
import dev.clocktower.action.SettingsChange;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where the settings are kept: what is placed in a world in that world's own file, everything else in the config
 * folder's, and a town from before the world's file taken into it once.
 */
class SettingsFilesTest {
	private final FakeMessenger chat = new FakeMessenger();
	/** What the server's log was told, and the errors it was handed with it. */
	private final List<String> logged = new ArrayList<>();
	private final List<Throwable> errors = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);

	@TempDir
	Path folder;

	/** A town: the circle, seat 1's home and its door. */
	private static Settings town() {
		Settings d = Settings.defaults();
		return d.withCircle(d.circle().at("minecraft:overworld", 5.5, 70, 5.5).withHome(0, new Settings.Pos(20.5, 70, 20.5)))
			.withTown(d.town().withDoor(0, new Settings.Door(20.5, 70, 18.5, "south", 1)));
	}

	/** What an older version kept in the config folder: the town, and the server's own speed for the voting clock. */
	private static Settings olderConfig() {
		return town().with(clockSpeed(1.5), new ArrayList<>());
	}

	/** A change of the voting clock's speed, as the settings screen sends it. */
	private static SettingsChange clockSpeed(double moveSeconds) {
		return new SettingsChange(new SettingsChange.Vote(moveSeconds, null, null));
	}

	/** A config folder whose settings file holds all of these settings, what is placed too. */
	private Path configWith(Settings settings) throws IOException {
		Path configDir = Files.createDirectories(folder.resolve("config"));
		Files.writeString(configDir.resolve(Settings.FILE_NAME), settings.toJson());
		return configDir;
	}

	private void log(String message, Throwable error) {
		logged.add(message);
		if (error != null) {
			errors.add(error);
		}
	}

	private Controller controller(Path configDir) {
		return new Controller(ServerData.load(configDir), chat, new Random(1), this::log);
	}

	/** A server over this config folder with this world open. */
	private Controller server(Path configDir, Path worldDir) {
		Controller c = controller(configDir);
		c.attachStage(new CircleStage(c.settings(), command -> { }));
		c.attachFiles(configDir.resolve(Settings.FILE_NAME), worldDir.resolve(Settings.WORLD_FILE_NAME));
		return c;
	}

	// ------------------------------------------------------------ a town from before the world's file

	@Test
	void anOlderTownMovesIntoTheWorldsFileAndOutOfTheConfigFolders() throws IOException {
		Path configDir = configWith(olderConfig());
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path world = folder.resolve("first-world").resolve(Settings.WORLD_FILE_NAME);
		Controller first = server(configDir, world.getParent());
		assertEquals(olderConfig(), first.settings(), "the world that is open takes the town");
		assertEquals(olderConfig().worldJson(), Files.readString(world));
		assertEquals(olderConfig().configJson(), Files.readString(config), "and the config lets go of it, and of nothing else");

		Controller second = server(configDir, folder.resolve("second-world"));
		assertFalse(second.settings().circle().placed(), "so the next world doesn't get a town from somewhere else");
		assertFalse(Files.exists(folder.resolve("second-world")), "a world with nothing placed gets no file");
		assertEquals(List.of(), logged);
	}

	@Test
	void ifTheWorldCannotTakeAnOlderTownTheConfigKeepsIt() throws IOException {
		Path configDir = configWith(olderConfig());
		Path blocked = Files.writeString(folder.resolve("blocked"), "a file where the world's folder would be");
		Controller c = server(configDir, blocked);
		assertEquals(olderConfig(), c.settings(), "the town is still in force");
		assertEquals(olderConfig().toJson(), Files.readString(configDir.resolve(Settings.FILE_NAME)),
			"and still in the config: it is let go only once the world has it");
		assertEquals(List.of("Clocktower: couldn't read or write " + blocked.resolve(Settings.WORLD_FILE_NAME)), logged);
		assertEquals(1, errors.size(), "the log is told why");
		assertInstanceOf(IOException.class, errors.getFirst());
	}

	@Test
	void anOlderTownMovesAndAChangeIsSavedTheSameWhenTheFilesAreAttachedBeforeTheStage() throws IOException {
		Path configDir = configWith(olderConfig());
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path world = folder.resolve("first-world").resolve(Settings.WORLD_FILE_NAME);
		Controller first = controller(configDir);
		first.attachFiles(config, world);
		first.attachStage(new CircleStage(first.settings(), command -> { }));
		assertEquals(olderConfig(), first.settings());
		assertEquals(olderConfig().worldJson(), Files.readString(world));
		assertEquals(olderConfig().configJson(), Files.readString(config), "the config lets go of it with no stage there yet");
		// The circle is built with the stage attached last: it is saved to both files all the same.
		first.setCircle(host, "minecraft:overworld", 10.7, 64, -3.2);
		assertEquals(first.settings().worldJson(), Files.readString(world));
		assertEquals(first.settings().configJson(), Files.readString(config));

		Controller second = controller(configDir);
		second.attachFiles(config, folder.resolve("second-world").resolve(Settings.WORLD_FILE_NAME));
		second.attachStage(new CircleStage(second.settings(), command -> { }));
		assertFalse(second.settings().circle().placed(), "so the next world doesn't get a town from somewhere else");
		assertEquals(List.of(), logged);
	}

	// ------------------------------------------------------------ saving

	@Test
	void whatIsPlacedIsSavedWithTheWorldAndTheRestInTheConfigFolder() throws IOException {
		Path configDir = folder.resolve("config");
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		Controller c = server(configDir, world.getParent());
		assertTrue(Files.readString(config).contains("\"placed\""), "a config file the mod has just made holds every setting");
		assertFalse(Files.exists(world), "and nothing is placed in the world");

		// A Trouble Brewing game of five: its Storyteller builds the circle where they stand.
		c.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			c.addPlayer(host, UUID.randomUUID(), "Player" + i);
		}
		c.setCircle(host, "minecraft:overworld", 10.7, 64, -3.2);
		assertEquals(c.settings().worldJson(), Files.readString(world));
		assertEquals(c.settings().configJson(), Files.readString(config));
		assertTrue(Files.readString(world).contains("\"x\": 10.5"), "where the circle is, is the world's");
		assertFalse(Files.readString(config).contains("\"placed\""), "and not the config folder's");

		// The clock's speed is the server's: it goes to the config folder, and the world's file stays as it is.
		String placed = Files.readString(world);
		c.handleAction(host, new Action.UpdateSettings(clockSpeed(1.5)));
		assertTrue(chat.received(host.id(), "Settings saved."));
		assertEquals(c.settings().configJson(), Files.readString(config));
		assertTrue(Files.readString(config).contains("\"moveSeconds\": 1.5"));
		assertEquals(placed, Files.readString(world));
		assertEquals(List.of(), logged);
	}

	@Test
	void aChangeWithNothingInItLeavesTheSettingsAsTheyAre() throws IOException {
		Path configDir = configWith(Settings.defaults().with(clockSpeed(1.5), new ArrayList<>()));
		Path config = configDir.resolve(Settings.FILE_NAME);
		Controller c = server(configDir, folder.resolve("world"));
		Settings before = c.settings();
		// The file, edited by hand since the server read it.
		String byHand = "{\"vote\": {\"moveSeconds\": 1.5}}";
		Files.writeString(config, byHand);
		String refused = "Nothing was changed. No setting was given.";
		c.handleAction(host, new Action.UpdateSettings(new SettingsChange(null, null, null, null, null, null)));
		assertEquals(List.of(refused), chat.texts(host.id(), Line.Kind.ERROR));
		c.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(null, null, null))));
		assertEquals(List.of(refused, refused), chat.texts(host.id(), Line.Kind.ERROR), "and so is one whose sections are empty");
		assertFalse(chat.received(host.id(), "Settings saved."));
		assertEquals(byHand, Files.readString(config), "the file is left as it was");
		assertEquals(before, c.settings());
		assertEquals(List.of(), logged);
	}

	@Test
	void aChangeWithOneEmptySectionSavesTheRestAndLeavesThatSectionAsItIs() throws IOException {
		Path configDir = configWith(Settings.parse("{\"day\": {\"discussionMinutes\": 2.5, \"nominationMinutes\": 0}}", new ArrayList<>()));
		Path config = configDir.resolve(Settings.FILE_NAME);
		Controller c = server(configDir, folder.resolve("world"));
		// Both of the day's boxes left empty: the settings screen sends the day's section with nothing in it, beside the others.
		c.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(1.5, 0.8, 2.0), new SettingsChange.Day(null, null),
			new SettingsChange.Circle(6.0, "blue", "black"), new SettingsChange.Execution(false, "axe"), new SettingsChange.NightDeaths(false, "crows"),
			new SettingsChange.Clock(false))));
		assertTrue(chat.received(host.id(), "Settings saved."));
		Settings saved = Settings.parse("""
			{"vote": {"moveSeconds": 1.5, "pauseSeconds": 0.8, "countdownSeconds": 2}, "day": {"discussionMinutes": 2.5, "nominationMinutes": 0},
			 "circle": {"radius": 6, "cushion": "blue", "deadCushion": "black"}, "execution": {"animation": false, "style": "axe"},
			 "nightDeaths": {"automatic": false, "style": "crows"}, "clock": {"drawn": false}}""", new ArrayList<>());
		assertEquals(saved, c.settings(), "the rest is taken, and the day stays as it was");
		assertEquals(saved.configJson(), Files.readString(config));
		assertEquals(List.of(), logged);
	}

	@Test
	void aChangeOfEverySettingLeavesWhatIsPlacedAsItIs() throws IOException {
		// The town, with a seat of its own and a public place too.
		Settings placed = town().withCircle(town().circle().withSeat(2, new Settings.Pos(8.5, 70, 2.5)))
			.withTown(town().town().withPlace(new Settings.Place("Graveyard", new Settings.Door(-12.5, 64, 30.5, "east", 2))));
		Path world = Files.createDirectories(folder.resolve("world")).resolve(Settings.WORLD_FILE_NAME);
		Files.writeString(world, placed.worldJson());
		Controller c = server(folder.resolve("config"), world.getParent());
		assertEquals(placed, c.settings());
		c.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(1.5, 0.8, 2.5),
			new SettingsChange.Day(2.5, 0.0), new SettingsChange.Circle(6.0, "blue", "black"), new SettingsChange.Execution(false, "axe"),
			new SettingsChange.NightDeaths(false, "crows"), new SettingsChange.Clock(false))));
		assertTrue(chat.received(host.id(), "Settings saved."));
		assertEquals(placed.worldJson(), c.settings().worldJson(), "the circle, every seat, home and door, and the places stay");
		assertEquals(placed.worldJson(), Files.readString(world));
		assertEquals(List.of(), logged);
	}

	@Test
	void everySettingAChangeCanHoldHasItsNameInTheSettingsFile() {
		JsonObject file = JsonParser.parseString(Settings.defaults().toJson()).getAsJsonObject();
		for (RecordComponent section : SettingsChange.class.getRecordComponents()) {
			for (RecordComponent part : section.getType().getRecordComponents()) {
				assertTrue(file.get(section.getName()) instanceof JsonObject values && values.has(part.getName()),
					section.getName() + "." + part.getName());
			}
		}
	}

	@Test
	void everyNumberAChangeCanHoldHasItsBoxAndItsRange() {
		Set<String> numbers = new HashSet<>();
		for (RecordComponent section : SettingsChange.class.getRecordComponents()) {
			for (RecordComponent part : section.getType().getRecordComponents()) {
				if (part.getType() == Double.class) {
					numbers.add(section.getName() + "." + part.getName());
				}
			}
		}
		Set<String> known = new HashSet<>();
		for (NumberSetting setting : NumberSetting.values()) {
			known.add(setting.section() + "." + setting.key());
		}
		assertEquals(numbers, known);
	}

	@Test
	void theFilesNumbersAreTakenFromOneEndOfTheirRangeToTheOtherAndNoFurther() {
		for (NumberSetting setting : NumberSetting.values()) {
			NumberSetting.Range range = setting.range();
			assertEquals(List.of(), problemsWith(setting, range.from()), setting + ": its lowest");
			assertEquals(List.of(), problemsWith(setting, range.to()), setting + ": its highest");
			for (double outside : new double[] {range.from() - 0.01, range.to() + 0.01}) {
				List<String> problems = problemsWith(setting, outside);
				assertEquals(1, problems.size(), setting + ": " + outside);
				assertTrue(problems.getFirst().startsWith("settings.json: \"" + setting.key() + "\" " + range.rule() + "; using "), problems.getFirst());
			}
		}
	}

	/** What is wrong with a settings file that holds only this number. */
	private static List<String> problemsWith(NumberSetting setting, double number) {
		List<String> problems = new ArrayList<>();
		Settings.parse("{\"" + setting.section() + "\": {\"" + setting.key() + "\": " + number + "}}", problems);
		return problems;
	}

	@Test
	void withNoFilesAttachedTheCircleIsPlacedAndNothingIsRefused() {
		Controller c = new Controller(ServerData.builtInOnly(), chat, new Random(1), this::log);
		c.attachStage(new CircleStage(c.settings(), command -> { }));
		c.setCircle(host, "minecraft:overworld", 10.7, 64, -3.2);
		assertTrue(c.settings().circle().placed(), "the circle is placed all the same");
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.ERROR));
	}

	// ------------------------------------------------------------ reading the world's file

	@Test
	void aWorldsFileThatIsTooLargeOrCannotBeReadPlacesNothingAndTheLogSaysSo() throws IOException {
		Path configDir = configWith(olderConfig());
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path large = Files.createDirectories(folder.resolve("large")).resolve(Settings.WORLD_FILE_NAME);
		Files.writeString(large, " ".repeat((int) ServerData.MAX_FILE_BYTES + 1));
		Controller c = server(configDir, large.getParent());
		assertEquals(olderConfig().withoutWorld(), c.settings(), "not even the town an older config holds; the rest of it stays");
		assertEquals(List.of("Clocktower: clocktower-town.json is too large; nothing is placed in this world."), logged);
		assertEquals(ServerData.MAX_FILE_BYTES + 1, Files.size(large));
		assertEquals(olderConfig().toJson(), Files.readString(config), "reading it changes neither file");

		logged.clear();
		Path broken = Files.createDirectories(folder.resolve("broken")).resolve(Settings.WORLD_FILE_NAME);
		Files.writeString(broken, "[1, 2]");
		c = server(configDir, broken.getParent());
		assertEquals(olderConfig().withoutWorld(), c.settings());
		assertEquals(1, logged.size(), logged.toString());
		assertTrue(logged.getFirst().startsWith("Clocktower: clocktower-town.json couldn't be read (")
			&& logged.getFirst().endsWith("); nothing is placed in this world."), logged.getFirst());
		assertEquals("[1, 2]", Files.readString(broken));
		assertEquals(olderConfig().toJson(), Files.readString(config));
	}

	@Test
	void aWorldsFileOfExactlyTheSizeLimitIsRead() throws IOException {
		Path world = Files.createDirectories(folder.resolve("world")).resolve(Settings.WORLD_FILE_NAME);
		String placed = town().worldJson();
		Files.writeString(world, placed + " ".repeat((int) ServerData.MAX_FILE_BYTES - placed.length()));
		assertEquals(ServerData.MAX_FILE_BYTES, Files.size(world));
		Controller c = server(folder.resolve("config"), world.getParent());
		assertEquals(town(), c.settings());
		assertEquals(List.of(), logged);
	}

	@Test
	void whatIsWrongInTheWorldsFileIsLeftOutAndLoggedUnderItsName() throws IOException {
		Path world = Files.createDirectories(folder.resolve("world")).resolve(Settings.WORLD_FILE_NAME);
		Files.writeString(world, "{\"circle\": {\"placed\": true, \"seats\": [{\"x\": \"far\"}]}}");
		Controller c = server(folder.resolve("config"), world.getParent());
		assertTrue(c.settings().circle().placed());
		assertNull(c.settings().circle().seat(0));
		assertEquals(List.of("Clocktower: clocktower-town.json: seats entry 1 must be {\"x\": .., \"y\": .., \"z\": ..} or null; it was left out."),
			logged);
	}

	@Test
	void aReloadReadsBothFilesAgain() throws IOException {
		Path configDir = configWith(town());
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		Controller c = server(configDir, world.getParent());
		// Both files are edited by hand: the clock's speed in the config folder, a second home in the world.
		Settings more = town().withCircle(town().circle().withHome(1, new Settings.Pos(30.5, 70, 30.5)));
		Files.writeString(config, "{\"vote\": {\"moveSeconds\": 1.5}}");
		Files.writeString(world, more.worldJson());
		c.reload(host, () -> ServerData.load(configDir));
		assertTrue(chat.received(host.id(), "Reloaded: "));
		assertEquals(1.5, c.settings().vote().moveSeconds(), 1e-9);
		assertEquals(more.circle(), c.settings().circle());
		assertEquals(more.town(), c.settings().town());
		assertEquals("{\"vote\": {\"moveSeconds\": 1.5}}", Files.readString(config), "a reload writes nothing");
		assertEquals(more.worldJson(), Files.readString(world));
		assertEquals(List.of(), logged);
	}

	@Test
	void aReloadInAWorldWithNothingPlacedUsesTheConfigFolderAndTakesAnOlderTownFromIt() throws IOException {
		Path configDir = folder.resolve("config");
		Path config = configDir.resolve(Settings.FILE_NAME);
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		Controller c = server(configDir, world.getParent());
		// The clock's speed is edited by hand in the config folder.
		Files.writeString(config, "{\"vote\": {\"moveSeconds\": 2.5}}");
		c.reload(host, () -> ServerData.load(configDir));
		assertEquals(2.5, c.settings().vote().moveSeconds(), 1e-9);
		assertFalse(Files.exists(world), "nothing is placed, so the world still has no file");

		// An older version's file is put back in the config folder.
		Files.writeString(config, olderConfig().toJson());
		c.reload(host, () -> ServerData.load(configDir));
		assertEquals(olderConfig(), c.settings(), "the world that is open takes its town");
		assertEquals(olderConfig().worldJson(), Files.readString(world));
		assertEquals(olderConfig().configJson(), Files.readString(config), "and the config lets go of it");
		assertEquals(List.of(), logged);
	}

	// ------------------------------------------------------------ the stage and the files

	@Test
	void theStageHearsOfTheWorldsTownWhicheverIsAttachedFirst() throws IOException {
		Path configDir = folder.resolve("config");
		Path world = Files.createDirectories(folder.resolve("world")).resolve(Settings.WORLD_FILE_NAME);
		Files.writeString(world, town().worldJson());
		List<List<String>> heard = new ArrayList<>();
		for (boolean filesFirst : new boolean[] {false, true}) {
			List<String> ran = new ArrayList<>();
			Controller c = controller(configDir);
			Stage stage = new CircleStage(c.settings(), ran::add);
			if (filesFirst) {
				c.attachFiles(configDir.resolve(Settings.FILE_NAME), world);
				c.attachStage(stage);
			} else {
				c.attachStage(stage);
				c.attachFiles(configDir.resolve(Settings.FILE_NAME), world);
			}
			assertEquals(town(), c.settings());
			heard.add(List.copyOf(ran));
			// A Trouble Brewing game of five: its circle is laid where the world keeps it.
			c.newGame(host, "tb");
			for (int i = 1; i <= 5; i++) {
				c.addPlayer(host, UUID.randomUUID(), "Player" + i);
			}
			assertTrue(ran.stream().anyMatch(command -> command.contains("summon minecraft:cushion 5.5 70.28 2.5 ")),
				ran.toString());
		}
		assertFalse(heard.getFirst().isEmpty(), "the stage is told of the town");
		assertEquals(heard.getFirst(), heard.getLast(), "and does the same whichever came first");
		assertEquals(List.of(), logged);
	}
}
