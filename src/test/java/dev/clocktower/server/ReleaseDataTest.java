package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Game;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.script.Script;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Loading the toolmaker files (roles.json, jinxes.json, nightsheet.json): the copies that come with the mod, or
 * newer ones in config/clocktower/botc. The made-up characters here only mimic the files' shape.
 */
class ReleaseDataTest {
	private static final String ROLES = """
		[
		  {"id": "bellwether", "name": "Bellwether", "team": "townsfolk", "edition": "tb", "ability": "A.",
		   "firstNightReminder": "Wake them.", "reminders": [], "setup": false, "flavor": "..."},
		  {"id": "candlemaker", "name": "Candlemaker", "team": "townsfolk", "edition": "tb", "ability": "B.",
		   "reminders": ["Lit"], "setup": false, "flavor": "...", "special": [{"type": "reminder", "name": "public"}]},
		  {"id": "mudlark", "name": "Mudlark", "team": "outsider", "edition": "snv", "ability": "C.", "reminders": [], "setup": false},
		  {"id": "hollowking", "name": "Hollow King", "team": "demon", "edition": "snv", "ability": "C2.", "reminders": [], "setup": false},
		  {"id": "warlock", "name": "Warlock", "team": "demon", "edition": "tb", "ability": "D.",
		   "otherNightReminder": "They choose a player.", "reminders": ["Dead"], "setup": false},
		  {"id": "pedlar", "name": "Pedlar", "team": "traveller", "edition": "tb", "ability": "E.", "reminders": [], "setup": false},
		  {"id": "oracle", "name": "Oracle", "team": "fabled", "edition": "fabled", "ability": "F.", "reminders": [], "setup": false},
		  {"id": "gardener", "name": "Gardener", "team": "fabled", "edition": "fabled", "ability": "G.", "reminders": [], "setup": false},
		  {"id": "jester", "name": "Jester", "team": "minion", "edition": "carousel", "ability": "H.", "reminders": [], "setup": false}
		]""";
	private static final String JINXES = """
		[{"id": "warlock", "jinx": [{"id": "candlemaker", "reason": "They don't mix."}]}]""";
	private static final String NIGHT_SHEET = """
		{"firstNight": ["dusk", "minioninfo", "demoninfo", "bellwether", "dawn"],
		 "otherNight": ["dusk", "warlock", "dawn"]}""";

	@TempDir
	Path config;

	private ServerData loadWith(String roles, String jinxes, String nightSheet) throws IOException {
		Path botc = Files.createDirectories(config.resolve("botc"));
		if (roles != null) {
			Files.writeString(botc.resolve("roles.json"), roles);
		}
		if (jinxes != null) {
			Files.writeString(botc.resolve("jinxes.json"), jinxes);
		}
		if (nightSheet != null) {
			Files.writeString(botc.resolve("nightsheet.json"), nightSheet);
		}
		return ServerData.load(config);
	}

	@Test
	void theThreeBaseScriptsComeWithTheMod() {
		// Nothing in the config folder: the mod's own copies of the files are used.
		ServerData data = ServerData.load(config);
		assertEquals(List.of(), data.problems());
		assertEquals("Trouble Brewing", data.script("tb").orElseThrow().name());
		assertEquals("Sects & Violets", data.script("snv").orElseThrow().name());
		assertEquals("Bad Moon Rising", data.script("bmr").orElseThrow().name());
		for (String key : List.of("tb", "snv", "bmr")) {
			List<RoleDefinition> characters = data.script(key).orElseThrow().characters();
			assertEquals(key.equals("tb") ? 22 : 25, characters.stream().filter(c -> c.type() != CharacterType.TRAVELLER).count(), key);
			assertTrue(characters.stream().noneMatch(c -> c.type() == CharacterType.FABLED || c.type() == CharacterType.LORIC), key);
		}
		assertEquals(List.of("tb", "snv", "bmr"), List.copyOf(data.scripts().keySet()), "they are all the scripts a server has at first");
		assertTrue(data.registry().find("imp").isPresent());
		assertFalse(data.nightOrder().firstNight().isEmpty(), "and the night order that comes with them");
		// Without a config folder at all (as the tests of the engine use it) it is the same.
		ServerData alone = ServerData.builtInOnly();
		assertEquals(data.scripts().keySet(), alone.scripts().keySet());
		assertEquals(data.registry().size(), alone.registry().size());
		assertEquals(data.nightOrder().firstNight(), alone.nightOrder().firstNight());
	}

	@Test
	void filesInTheConfigFolderReplaceTheModsCopiesButAServersOwnPackWinsAnIdClash() throws IOException {
		Files.writeString(Files.createDirectories(config.resolve("packs")).resolve("own.json"), """
			[{"id": "gardener", "name": "Gardener", "team": "townsfolk", "ability": "Tend."}]""");
		ServerData data = loadWith(ROLES, null, null);
		assertEquals(List.of(), data.problems());
		assertTrue(data.registry().find("bellwether").isPresent());
		assertTrue(data.registry().find("imp").isEmpty(), "only the folder's characters, not the mod's copies as well");
		assertEquals(CharacterType.TOWNSFOLK, data.registry().find("gardener").orElseThrow().type());
		assertTrue(data.notes().stream().anyMatch(n -> n.contains("\"gardener\" was left out")));
		assertTrue(data.registry().find("oracle").isPresent(), "the rest of the file still loads");
	}

	@Test
	void rolesLoadTheBaseEditionsBecomeScriptsAndTheJinxesAndNightSheetAreUsed() throws IOException {
		ServerData data = loadWith(ROLES, JINXES, NIGHT_SHEET);
		assertEquals(List.of(), data.problems());
		assertTrue(data.registry().find("bellwether").isPresent());
		assertEquals(CharacterType.FABLED, data.registry().find("oracle").orElseThrow().type());

		Script tb = data.script("tb").orElseThrow();
		assertEquals("Trouble Brewing", tb.name());
		assertEquals(List.of("bellwether", "candlemaker", "warlock", "pedlar"),
			tb.characters().stream().map(RoleDefinition::id).toList(), "its edition only, without Fabled");
		assertEquals("Sects & Violets", data.script("snv").orElseThrow().name());
		assertTrue(data.script("bmr").isEmpty(), "an edition with no characters gets no script");

		assertTrue(data.registry().jinxes().stream()
			.anyMatch(j -> j.reason().equals("They don't mix.")));
		assertEquals(3, data.nightOrder().indexOf("bellwether", true));
		assertEquals(1, data.nightOrder().indexOf("warlock", false));
	}

	@Test
	void aNightOrderFileBeatsTheNightSheet() throws IOException {
		Files.writeString(config.resolve("night_order.json"), """
			{"firstNight": ["dusk", "minioninfo", "demoninfo", "candlemaker", "bellwether", "dawn"], "otherNight": ["dusk", "dawn"]}""");
		ServerData data = loadWith(ROLES, null, NIGHT_SHEET);
		assertEquals(4, data.nightOrder().indexOf("bellwether", true));
		assertTrue(Files.isDirectory(config.resolve("packs")), "the folders are made");
	}

	@Test
	void brokenFilesAreReportedNotFatal() throws IOException {
		ServerData data = loadWith("{not json", "[1]", null);
		assertTrue(data.problems().stream().anyMatch(p -> p.contains("botc/roles.json is not valid JSON")));
		assertTrue(data.script("tb").isEmpty());
		assertTrue(data.scripts().isEmpty(), "nor are the mod's copies used instead of a broken file");
	}

	/** Checks the real files when they've been copied into run/config/clocktower/botc on this PC; skipped otherwise. */
	@Test
	void theLocalCopyOfTheOfficialFilesLoads() {
		Path local = Path.of("run", "config", "clocktower");
		Assumptions.assumeTrue(Files.exists(local.resolve("botc").resolve("roles.json")), "no local botc files");
		ServerData data = ServerData.load(local);
		assertEquals(List.of(), data.problems());
		for (String key : List.of("tb", "snv", "bmr")) {
			Script script = data.script(key).orElseThrow(() -> new AssertionError("missing script " + key));
			for (int players = 5; players <= 15; players++) {
				Game game = new Game();
				for (int i = 1; i <= players; i++) {
					game.addPlayer("id" + i, "P" + i);
				}
				Dealer.Deal deal = Dealer.deal(game, script, new Random(players));
				assertEquals(players, deal.characters().size(), key + " with " + players + " players");
				assertTrue(deal.characters().values().stream().noneMatch(r -> r.type() == CharacterType.TRAVELLER));
			}
		}
	}
}
