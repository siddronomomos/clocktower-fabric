package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.script.Script;
import dev.clocktower.core.script.ScriptImporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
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
			long outsiders = counts.getOrDefault(CharacterType.OUTSIDER, 0L) + deal.secretly().size();
			long wantedOutsiders = Math.min(4, expected.outsiders() + (baron ? 2 : 0));
			assertEquals(wantedOutsiders, outsiders, players + " players, seed " + seed + (baron ? " with Baron" : ""));
			assertEquals(players, new HashSet<>(deal.characters().values()).size(), "no character twice");

			assertTrue(deal.characters().values().stream().noneMatch(RoleDefinition::neverDealt), "nobody is dealt the Drunk");
			deal.secretly().forEach((seat, drunk) -> {
				assertEquals("drunk", drunk.id());
				assertEquals(CharacterType.TOWNSFOLK, deal.characters().get(seat).type(), "the Drunk holds a Townsfolk");
			});
		}
	}

	@Test
	void theDrunkComesUpInSomeDealsAndNotOthers() {
		Set<Integer> sizes = new HashSet<>();
		for (int seed = 0; seed < 60; seed++) {
			sizes.add(Dealer.deal(seated(9), TB, new Random(seed)).secretly().size());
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
			deal.secretly().forEach(game::makeSecretly);
			assertEquals(List.of(), game.start(), "seed " + seed);
		}
	}

	@Test
	void aDealOnEachEditionStartsWithoutCountWarnings() {
		ServerData data = ServerData.builtInOnly();
		int vigormortisWithNoOutsiders = 0;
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
					deal.secretly().forEach(game::makeSecretly);
					Distribution usual = Distribution.forPlayerCount(players);
					boolean vigormortis = deal.characters().values().stream().anyMatch(r -> r.id().equals("vigormortis"));
					// The Vigormortis takes an Outsider away; where the table has none, the deal can take none.
					boolean noneToTake = usual.outsiders() == 0 && vigormortis;
					assertEquals(List.of(), game.startWarnings(), edition + ", " + players + " players, seed " + seed);
					vigormortisWithNoOutsiders += noneToTake ? 1 : 0;
					vigormortisWithOutsiders += vigormortis && !noneToTake ? 1 : 0;
					baron += deal.characters().values().stream().anyMatch(r -> r.id().equals("baron")) ? 1 : 0;
				}
			}
		}
		assertTrue(vigormortisWithNoOutsiders > 0, "the Vigormortis came up at a table with no Outsiders");
		assertTrue(vigormortisWithOutsiders > 0, "and at a table with some");
		assertTrue(baron > 0, "the Baron came up");
	}

	@Test
	void aChosenSetNeedsACharacterForEachPlayerBesidesTheDrunk() {
		List<String> ids = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "poisoner", "imp", "drunk");
		List<RoleDefinition> sevenAndTheDrunk = ids.stream().map(id -> TB.find(id).orElseThrow()).toList();
		GameRuleException refused = assertThrows(GameRuleException.class,
			() -> Dealer.dealChosen(seated(8), new Random(1), sevenAndTheDrunk));
		assertEquals("7 characters were chosen to deal to 8 players. Not dealt: Drunk (one more Townsfolk in its place).",
			refused.getMessage());
	}

	private static List<RoleDefinition> characters(String... ids) {
		return Arrays.stream(ids).map(id -> ServerData.builtInOnly().registry().find(id).orElseThrow()).toList();
	}

	/** One more good character is dealt, and the player beside the Demon who has it, or swaps for it, gets the token. */
	@Test
	void theMarionetteIsAGoodPlayerBesideTheDemon() {
		aMarionetteIn(11, true, "empath", "chef", "washerwoman", "investigator", "librarian", "monk", "soldier", "mayor", "butler", "marionette",
			"poisoner", "imp");
		// (One more Outsider instead of a Townsfolk: then it is an Outsider who is the Marionette.)
		aMarionetteIn(11, true, "empath", "chef", "washerwoman", "investigator", "librarian", "monk", "soldier", "saint", "butler", "marionette",
			"poisoner", "imp");
		// In so small a circle both of the Demon's neighbours are often Minions.
		aMarionetteIn(5, false, "empath", "chef", "marionette", "poisoner", "spy", "imp");
	}

	private static void aMarionetteIn(int players, boolean usualNumbers, String... chosen) {
		for (int seed = 0; seed < 100; seed++) {
			Game game = seated(players);
			new AbilityRunner(game, new Random(seed));
			Dealer.Deal deal = Dealer.dealChosen(game, new Random(seed), characters(chosen));
			int seat = deal.secretly().keySet().iterator().next();
			assertEquals("marionette", deal.secretly().get(seat).id());
			assertEquals(Team.GOOD, deal.characters().get(seat).type().defaultTeam());
			int demon = deal.characters().entrySet().stream().filter(e -> e.getValue().type() == CharacterType.DEMON).findFirst().orElseThrow().getKey();
			assertTrue(Set.of(1, players - 1).contains(Math.floorMod(seat - demon, players)), "seat " + seat + " and the Demon in seat " + demon);
			assertEquals(players, new HashSet<>(deal.characters().values()).size(), "each of the others is dealt once");
			assertEquals(List.of(), deal.nobodys());
			if (usualNumbers) {
				deal.characters().forEach(game::assignCharacter);
				game.setKnownCharacters(ServerData.builtInOnly().registry()::find);
				deal.secretly().forEach(game::makeSecretly);
				assertEquals(List.of(), game.startWarnings());
			}
		}
	}

	@Test
	void besideTravellersTheMarionetteStillFindsTheDemon() {
		for (int seed = 0; seed < 50; seed++) {
			Game game = seated(7);
			Seat traveller = game.addTraveller("t", "Tess", characters("thief").getFirst(), Team.GOOD);
			Dealer.Deal deal = Dealer.dealChosen(game, new Random(seed), characters("empath", "chef", "washerwoman", "investigator", "librarian",
				"monk", "marionette", "imp"));
			assertFalse(deal.characters().containsKey(traveller.id()));
			assertFalse(deal.secretly().containsKey(traveller.id()));
			assertEquals(1, deal.secretly().size());
			int demon = deal.characters().entrySet().stream().filter(e -> e.getValue().type() == CharacterType.DEMON).findFirst().orElseThrow().getKey();
			int apart = Math.floorMod(deal.secretly().keySet().iterator().next() - demon, 8);
			// (Beside the Traveller the Demon has one player next to them.)
			assertTrue(Set.of(1, 7).contains(apart), "seat " + demon + " is the Demon, the Marionette " + apart + " on");
		}
	}

	/** With the Pope there can be two: each has a token of their own, on another player. */
	@Test
	void twoMarionettesAreTwoPlayers() {
		for (int seed = 0; seed < 200; seed++) {
			Game game = seated(7);
			game.addFabled(characters("pope").getFirst());
			Dealer.Deal deal = Dealer.dealChosen(game, new Random(seed), characters("empath", "chef", "washerwoman", "investigator", "librarian",
				"poisoner", "marionette", "marionette", "imp"));
			assertEquals(List.of("marionette", "marionette"), deal.secretly().values().stream().map(RoleDefinition::id).toList());
			deal.secretly().keySet().forEach(seat -> assertEquals(Team.GOOD, deal.characters().get(seat).type().defaultTeam()));
		}
	}

	/** With nobody evil the Atheist is to be true; with evil in the game nobody can be the Atheist but the Drunk, or the Marionette. */
	@Test
	void theDrunkHoldsTheAtheistOnlyInAGameWithEvilInIt() {
		for (int seed = 0; seed < 100; seed++) {
			Dealer.Deal good = Dealer.dealChosen(seated(5), new Random(seed), characters("atheist", "empath", "chef", "saint", "butler", "drunk"));
			assertEquals(1, good.secretly().size());
			assertNotEquals("atheist", good.characters().get(good.secretly().keySet().iterator().next()).id());
			for (String secret : List.of("drunk", "marionette")) {
				Dealer.Deal evil = Dealer.dealChosen(seated(7), new Random(seed), characters("atheist", "empath", "chef", "monk", "saint", "poisoner", secret, "imp"));
				assertEquals("atheist", evil.characters().get(evil.secretly().keySet().iterator().next()).id());
			}
		}
	}

	/** What the script has too few of for a random deal, always in the same order. */
	@Test
	void whatCouldntBeDealtAtRandomIsSaid() {
		Script few = ServerData.builtInOnly().script("tb").orElseThrow();
		assertEquals(List.of(), Dealer.deal(seated(8), few, new Random(1)).notes());
		Script legion = new ScriptImporter(ServerData.builtInOnly().registry())
			.importScript("[\"chef\", \"empath\", \"washerwoman\", \"librarian\", \"investigator\", \"monk\", \"soldier\", \"mayor\", \"poisoner\", \"legion\"]");
		Dealer.Deal deal = Dealer.deal(seated(8), legion, new Random(1));
		assertEquals(List.of("Only 0 of 1 Demon: the script has no more to deal at random. There are more Townsfolk instead.",
			"Only 0 of 1 Outsider: the script has no more to deal at random. There are more Townsfolk instead."), deal.notes());
		assertEquals(8, deal.characters().size());
	}

	@Test
	void lilMonstaIsNobodysAndOneMoreMinionIsDealt() {
		Dealer.Deal deal = Dealer.dealChosen(seated(7), new Random(1), characters("empath", "chef", "washerwoman", "investigator", "librarian",
			"poisoner", "spy", "lilmonsta"));
		assertEquals(List.of("lilmonsta"), deal.nobodys().stream().map(RoleDefinition::id).toList());
		assertEquals(Map.of(), deal.secretly());
		assertEquals(2, deal.characters().values().stream().filter(role -> role.type() == CharacterType.MINION).count());
		assertEquals("6 characters were chosen to deal to 7 players. Not dealt: Lil' Monsta (one more Minion in its place).",
			assertThrows(GameRuleException.class, () -> Dealer.dealChosen(seated(7), new Random(1), characters("empath", "chef", "washerwoman",
				"investigator", "librarian", "poisoner", "lilmonsta"))).getMessage());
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
