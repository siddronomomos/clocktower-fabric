package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.ability.AbilityRunner;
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

class DealerAndDataTest {
	private static final Script TB = ServerData.builtInOnly().script("tb").orElseThrow();

	private static Game seated(int players) {
		Game game = new Game();
		for (int i = 1; i <= players; i++) {
			game.addPlayer("id" + i, "P" + i);
		}
		return game;
	}

	@Test
	void dealsAValidSetupForEveryPlayerCount() {
		for (int players = 5; players <= 15; players++) {
			dealsAValidSetupFor(players);
		}
	}

	private static void dealsAValidSetupFor(int players) {
		for (int seed = 0; seed < 20; seed++) {
			Game game = seated(players);
			Dealer.Deal deal = Dealer.deal(game, TB, new Random(seed));
			assertEquals(players, deal.characters().size());
			Map<CharacterType, Long> counts = deal.characters().values().stream()
				.collect(Collectors.groupingBy(RoleDefinition::type, Collectors.counting()));
			Distribution expected = Distribution.forPlayerCount(players);
			boolean baron = deal.characters().values().stream().anyMatch(r -> r.id().equals("baron"));
			assertEquals(expected.demons(), counts.getOrDefault(CharacterType.DEMON, 0L));
			assertEquals(expected.minions(), counts.getOrDefault(CharacterType.MINION, 0L));
			// The Drunk is an Outsider of the town, but nobody is dealt it.
			long outsiders = counts.getOrDefault(CharacterType.OUTSIDER, 0L) + deal.drunks().size();
			long wantedOutsiders = Math.min(4, expected.outsiders() + (baron ? 2 : 0));
			assertEquals(wantedOutsiders, outsiders, players + " players, seed " + seed + (baron ? " with Baron" : ""));
			assertEquals(players, new HashSet<>(deal.characters().values()).size(), "no character twice");

			assertTrue(deal.characters().values().stream().noneMatch(RoleDefinition::neverDealt), "nobody is dealt the Drunk");
			deal.drunks().forEach((seat, drunk) -> {
				assertEquals("drunk", drunk.id());
				assertEquals(CharacterType.TOWNSFOLK, deal.characters().get(seat).type(), "the Drunk holds a Townsfolk");
			});
		}
	}

	@Test
	void theDrunkComesUpInSomeDealsAndNotOthers() {
		Set<Integer> sizes = new HashSet<>();
		for (int seed = 0; seed < 60; seed++) {
			sizes.add(Dealer.deal(seated(9), TB, new Random(seed)).drunks().size());
		}
		assertEquals(Set.of(0, 1), sizes);
	}

	@Test
	void dealtSetupStartsWithoutCountWarnings() {
		for (int seed = 0; seed < 20; seed++) {
			Game game = seated(9);
			new AbilityRunner(game, new Random(seed));
			game.useScript(TB);
			Dealer.Deal deal = Dealer.deal(game, TB, new Random(seed));
			deal.characters().forEach(game::assignCharacter);
			deal.drunks().forEach(game::makeSecretly);
			assertEquals(List.of(), game.start(), "seed " + seed);
		}
	}

	@Test
	void whatTheStartCheckSaysOfADealOnEachEdition() {
		ServerData data = ServerData.builtInOnly();
		String fine = ". This is fine only if a character in play changes the setup.";
		int met = 0;
		int vigormortisWithOutsiders = 0;
		int baron = 0;
		for (String edition : List.of("tb", "snv", "bmr")) {
			Script script = data.script(edition).orElseThrow();
			for (int players = 5; players <= 15; players++) {
				for (int seed = 0; seed < 10; seed++) {
					Game game = seated(players);
					new AbilityRunner(game, new Random(seed));
					game.useScript(script);
					Dealer.Deal deal = Dealer.deal(game, script, new Random(seed));
					deal.characters().forEach(game::assignCharacter);
					deal.drunks().forEach(game::makeSecretly);
					Distribution usual = Distribution.forPlayerCount(players);
					boolean vigormortis = deal.characters().values().stream().anyMatch(r -> r.id().equals("vigormortis"));
					// The Vigormortis takes an Outsider away; where the table has none, the deal can take none.
					boolean noneToTake = usual.outsiders() == 0 && vigormortis;
					List<String> said = noneToTake
						? List.of("Expected " + (usual.townsfolk() + 1) + " Townsfolk for " + players + " players, found "
								+ usual.townsfolk() + fine,
							"Expected -1 Outsiders for " + players + " players, found 0" + fine)
						: List.of();
					assertEquals(said, game.startWarnings(), edition + ", " + players + " players, seed " + seed);
					met += noneToTake ? 1 : 0;
					vigormortisWithOutsiders += vigormortis && !noneToTake ? 1 : 0;
					baron += deal.characters().values().stream().anyMatch(r -> r.id().equals("baron")) ? 1 : 0;
				}
			}
		}
		assertTrue(met > 0, "the Vigormortis came up at a table with no Outsiders");
		assertTrue(vigormortisWithOutsiders > 0, "and at a table with some");
		assertTrue(baron > 0, "the Baron came up");
	}

	@Test
	void aChosenSetNeedsACharacterForEachPlayerBesidesTheDrunk() {
		List<String> ids = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "poisoner", "imp", "drunk");
		List<RoleDefinition> sevenAndTheDrunk = ids.stream().map(id -> TB.find(id).orElseThrow()).toList();
		GameRuleException refused = assertThrows(GameRuleException.class,
			() -> Dealer.dealChosen(seated(8), TB, new Random(1), sevenAndTheDrunk));
		assertEquals("7 characters were chosen to deal to 8 players."
			+ " (The Drunk isn't dealt: one more Townsfolk is, and one of the Townsfolk gets its token.)",
			refused.getMessage());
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
