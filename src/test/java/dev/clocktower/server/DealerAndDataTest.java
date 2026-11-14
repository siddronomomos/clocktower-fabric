package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.script.Script;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DealerAndDataTest {
	private static final Script BASE = ServerData.builtInOnly().script("tb").orElseThrow();

	private static Game seated(int players) {
		Game game = new Game();
		for (int i = 1; i <= players; i++) {
			game.addPlayer("id" + i, "P" + i);
		}
		return game;
	}

	@ParameterizedTest
	@ValueSource(ints = {5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15})
	void dealsAValidSetupForEveryPlayerCount(int players) {
		for (int seed = 0; seed < 20; seed++) {
			Game game = seated(players);
			Dealer.Deal deal = Dealer.deal(game, BASE, new Random(seed));
			assertEquals(players, deal.characters().size());
			Map<CharacterType, Long> counts = deal.characters().values().stream()
				.collect(Collectors.groupingBy(RoleDefinition::type, Collectors.counting()));
			Distribution expected = Distribution.forPlayerCount(players);
			boolean baron = deal.characters().values().stream().anyMatch(r -> r.id().equals("baron"));
			assertEquals(expected.demons(), counts.getOrDefault(CharacterType.DEMON, 0L));
			assertEquals(expected.minions(), counts.getOrDefault(CharacterType.MINION, 0L));
			long outsiders = counts.getOrDefault(CharacterType.OUTSIDER, 0L);
			long wantedOutsiders = Math.min(4, expected.outsiders() + (baron ? 2 : 0));
			assertEquals(wantedOutsiders, outsiders, "seed " + seed + (baron ? " with Baron" : ""));
			assertEquals(players, new HashSet<>(deal.characters().values()).size(), "no character twice");

			Set<String> inPlay = deal.characters().values().stream().map(RoleDefinition::id).collect(Collectors.toSet());
			for (RoleDefinition bluff : deal.bluffs()) {
				assertFalse(inPlay.contains(bluff.id()), "bluffs aren't in play");
				assertTrue(bluff.type() == CharacterType.TOWNSFOLK || bluff.type() == CharacterType.OUTSIDER);
			}
			deal.believed().forEach((seat, believed) -> {
				assertEquals("drunk", deal.characters().get(seat).id());
				assertEquals(CharacterType.TOWNSFOLK, believed.type());
				assertFalse(inPlay.contains(believed.id()));
			});
		}
	}

	@Test
	void dealtSetupStartsWithoutCountWarnings() {
		for (int seed = 0; seed < 20; seed++) {
			Game game = seated(9);
			new dev.clocktower.core.ability.AbilityRunner(game, new Random(seed));
			game.useScript(BASE);
			Dealer.Deal deal = Dealer.deal(game, BASE, new Random(seed));
			deal.characters().forEach(game::assignCharacter);
			deal.believed().forEach(game::setBelievedCharacter);
			game.setDemonBluffs(deal.bluffs());
			assertEquals(List.of(), game.start(), "seed " + seed);
		}
	}

	@Test
	void builtInDataHasTheBaseScript() {
		ServerData data = ServerData.builtInOnly();
		assertEquals(List.of(), data.problems());
		assertEquals("Trouble Brewing", data.script("tb").orElseThrow().name());
		assertEquals(24, data.registry().size());
	}

	@Test
	void loadsConfigFilesAndReportsBrokenOnesWithoutStopping(@TempDir Path dir) throws IOException {
		Files.createDirectories(dir.resolve("packs"));
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("packs/extra.json"), """
			[{"id": "gardener", "name": "Gardener", "team": "townsfolk", "ability": "Tend."}]""");
		Files.writeString(dir.resolve("packs/broken.json"), "[{\"id\": \"x\"}]");
		Files.writeString(dir.resolve("scripts/My-Town.json"), """
			[{"id": "_meta", "name": "My Town"}, "gardener", "empath", "washerwoman", "poisoner", "imp"]""");
		Files.writeString(dir.resolve("scripts/bad.json"), "[\"ghost\"]");
		Files.writeString(dir.resolve("night_order.json"), "{\"firstNight\": [\"dawn\"]}");

		ServerData data = ServerData.load(dir);
		assertTrue(data.registry().find("gardener").isPresent(), "the good pack loaded");
		assertEquals("My Town", data.script("mytown").orElseThrow().name());
		assertEquals("My Town", data.script("My-Town").orElseThrow().name(), "keys ignore case and punctuation");
		assertTrue(data.script("bad").isEmpty());
		assertEquals(3, data.problems().size(), data.problems()::toString);
		assertTrue(data.problems().stream().anyMatch(p -> p.startsWith("Role pack \"broken.json\"")));
		assertTrue(data.problems().stream().anyMatch(p -> p.startsWith("bad.json: The script")));
		assertTrue(data.problems().stream().anyMatch(p -> p.startsWith("The night order") && p.contains("own night number")));
	}

	@Test
	void validNightOrderIsUsed(@TempDir Path dir) throws IOException {
		Files.writeString(dir.resolve("night_order.json"), """
			{"firstNight": ["dusk", "minioninfo", "demoninfo", "ravenkeeper", "dawn"], "otherNight": ["dusk", "dawn"]}""");
		ServerData data = ServerData.load(dir);
		assertEquals(List.of("dusk", "minioninfo", "demoninfo", "ravenkeeper", "dawn"), data.nightOrder().firstNight());
		assertTrue(Files.isDirectory(dir.resolve("packs")), "folders are created");
	}

	@Test
	void hugeFilesAreSkipped(@TempDir Path dir) throws IOException {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts/huge.json"), " ".repeat((int) ServerData.MAX_FILE_BYTES + 1));
		ServerData data = ServerData.load(dir);
		assertTrue(data.problems().stream().anyMatch(p -> p.startsWith("huge.json was skipped")));
	}

	@Test
	void aScriptFileCantReplaceABaseEdition(@TempDir Path dir) throws IOException {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts/tb.json"), "[\"imp\"]");
		ServerData data = ServerData.load(dir);
		assertEquals("Trouble Brewing", data.script("tb").orElseThrow().name());
		assertTrue(data.problems().getFirst().contains("already used"));
	}
}
