package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.core.BehaviourSpec;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.NightHelper;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenEffect;
import dev.clocktower.core.script.Script;
import dev.clocktower.server.ServerData;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The night helper with the official characters of the base editions: the behaviours the mod gives them
 * ({@code clocktower/official-behaviours.json}), who wakes tonight and why not, and what may change what they learn.
 * The characters are stand-ins with the official ids and the mod's behaviours; their official text plays no part here.
 */
class OfficialNightTest {
	/** Official ids, with a name and type, for the stand-ins. */
	private static final Map<String, Object[]> OFFICIAL = Map.ofEntries(
		Map.entry("washerwoman", new Object[] {"Washerwoman", CharacterType.TOWNSFOLK}),
		Map.entry("chef", new Object[] {"Chef", CharacterType.TOWNSFOLK}),
		Map.entry("fortuneteller", new Object[] {"Fortune Teller", CharacterType.TOWNSFOLK}),
		Map.entry("undertaker", new Object[] {"Undertaker", CharacterType.TOWNSFOLK}),
		Map.entry("ravenkeeper", new Object[] {"Ravenkeeper", CharacterType.TOWNSFOLK}),
		Map.entry("clockmaker", new Object[] {"Clockmaker", CharacterType.TOWNSFOLK}),
		Map.entry("seamstress", new Object[] {"Seamstress", CharacterType.TOWNSFOLK}),
		Map.entry("oracle", new Object[] {"Oracle", CharacterType.TOWNSFOLK}),
		Map.entry("towncrier", new Object[] {"Town Crier", CharacterType.TOWNSFOLK}),
		Map.entry("drunk", new Object[] {"Drunk", CharacterType.OUTSIDER}),
		Map.entry("recluse", new Object[] {"Recluse", CharacterType.OUTSIDER}),
		Map.entry("poisoner", new Object[] {"Poisoner", CharacterType.MINION}),
		Map.entry("spy", new Object[] {"Spy", CharacterType.MINION}),
		Map.entry("imp", new Object[] {"Imp", CharacterType.DEMON}),
		Map.entry("vortox", new Object[] {"Vortox", CharacterType.DEMON}));

	private static Map<String, JsonObject> mapping() throws IOException {
		try (InputStream in = OfficialNightTest.class.getResourceAsStream("/clocktower/official-behaviours.json")) {
			assertNotNull(in, "the mapping is in the mod's resources");
			JsonObject root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, JsonObject> map = new LinkedHashMap<>();
			root.entrySet().stream().filter(e -> !e.getKey().startsWith("_")).forEach(e -> map.put(e.getKey(), e.getValue().getAsJsonObject()));
			return map;
		}
	}

	private static BehaviourSpec spec(JsonObject behaviour) {
		List<String> params = new ArrayList<>();
		behaviour.entrySet().stream().filter(e -> !e.getKey().equals("kind")).forEach(e -> {
			params.add(e.getKey());
			params.add(e.getValue().getAsString());
		});
		return BehaviourSpec.of(behaviour.get("kind").getAsString(), params.toArray(String[]::new));
	}

	private static RoleDefinition role(String id) throws IOException {
		Object[] info = OFFICIAL.get(id);
		RoleDefinition.Builder b = RoleDefinition.builder(id, (String) info[0], (CharacterType) info[1]);
		JsonObject behaviour = mapping().get(id);
		if (behaviour != null) {
			BehaviourSpec s = spec(behaviour);
			List<String> params = new ArrayList<>();
			s.params().forEach((k, v) -> {
				params.add(k);
				params.add(v);
			});
			b.behaviour(s.kind(), params.toArray(String[]::new));
		}
		return b.build();
	}

	/** A started game (first night) with these characters in seats 1, 2, ... (players P1, P2, ...). */
	private static Table table(String... ids) throws IOException {
		Game game = new Game();
		for (int i = 0; i < ids.length; i++) {
			Seat seat = game.addPlayer("uuid-" + (i + 1), "P" + (i + 1));
			game.assignCharacter(seat.id(), role(ids[i]));
		}
		Table t = new Table(game, new AbilityRunner(game, new Random(7)));
		return t.start();
	}

	@Test
	void everyMappedBehaviourIsAValidBuiltInBehaviour() throws IOException {
		Map<String, JsonObject> map = mapping();
		assertTrue(map.size() >= 30, "the three base editions' characters the mod can run");
		map.forEach((id, behaviour) -> assertEquals(List.of(), Abilities.validate(spec(behaviour)), id));
	}

	@Test
	void theFortuneTellerSeesTheDemonAndTheRedHerring() throws IOException {
		Table t = table("fortuneteller", "imp", "washerwoman", "chef", "poisoner");
		assertEquals("Yes (P2 is the Imp).", t.night(1, 2, 3).suggestedInfo());
		t.next().next();
		assertEquals("No: neither P3 nor P4 is the Demon.", t.night(1, 3, 4).suggestedInfo());
		t.game().placeReminder("fortuneteller", "Red Herring", 4, TokenEffect.NONE);
		t.next().next();
		assertEquals("Yes (P4 is the Red Herring).", t.night(1, 3, 4).suggestedInfo());
	}

	@Test
	void theUndertakerWakesOnlyAfterAnExecutionThatKilled() throws IOException {
		Table t = table("undertaker", "imp", "washerwoman", "chef", "poisoner");
		assertEquals(new AbilityRunner.Wake(false, "not tonight"), t.runner().wakeTonight(1), "not on the first night");
		t.next().next();
		assertFalse(t.runner().wakeTonight(1).wakes(), "nobody was executed");
		t.next();
		t.game().execute(3, true);
		t.next();
		assertTrue(t.runner().wakeTonight(1).wakes());
		assertEquals("The player executed today, P3, is the Washerwoman.", t.night(1).suggestedInfo());
	}

	@Test
	void aTownsfolkWithTheDrunksTokenIsTheDrunkInTrueInformation(@org.junit.jupiter.api.io.TempDir Path config) {
		// The Drunk is never dealt: a Townsfolk holds the Chef's token, with the Drunk's reminder token beside them.
		Script tb = ServerData.load(config).script("tb").orElseThrow();
		Game game = new Game();
		String[] ids = {"undertaker", "imp", "chef", "washerwoman", "poisoner"};
		for (int i = 0; i < ids.length; i++) {
			Seat seat = game.addPlayer("uuid-" + (i + 1), "P" + (i + 1));
			game.assignCharacter(seat.id(), tb.find(ids[i]).orElseThrow());
		}
		game.useScript(tb);
		game.placeReminder("drunk", "Drunk", 3, TokenEffect.DRUNK);
		assertEquals("Drunk", game.characterOf(game.seat(3)).name());
		assertEquals("Chef", game.seat(3).trueRole().name(), "the token they hold");
		Table t = new Table(game, new AbilityRunner(game, new Random(7))).start();
		t.next().next().next();
		t.game().execute(3, true);
		t.next();
		assertEquals("The player executed today, P3, is the Drunk.", t.night(1).suggestedInfo());
	}

	@Test
	void theDrunkIsNoTownsfolkToTheVirgin(@org.junit.jupiter.api.io.TempDir Path config) {
		Script tb = ServerData.load(config).script("tb").orElseThrow();
		Game game = new Game();
		String[] ids = {"virgin", "imp", "chef", "washerwoman", "poisoner"};
		for (int i = 0; i < ids.length; i++) {
			Seat seat = game.addPlayer("uuid-" + (i + 1), "P" + (i + 1));
			game.assignCharacter(seat.id(), tb.find(ids[i]).orElseThrow());
		}
		game.useScript(tb);
		game.placeReminder("drunk", "Drunk", 3, TokenEffect.DRUNK);
		Table t = new Table(game, new AbilityRunner(game, new Random(7))).start().next();
		t.game().nominate(3, 1);
		assertEquals(List.of(), t.runner().pendingSuggestions(), "they hold the Chef's token, but they are the Drunk: an Outsider");
	}

	@Test
	void theSpySeesTheGrimoireItselfEveryNight() throws IOException {
		Table t = table("washerwoman", "spy", "chef", "imp", "poisoner");
		AbilityResult seen = t.runner().previewNight(2).orElseThrow();
		assertEquals(List.of(AbilityResult.Part.grimoire()), seen.answer(), "not words on a card: the Grimoire");
		assertEquals(List.of(), t.runner().pendingSuggestions(), "working it out ahead changes nothing");
		t.next().next();
		assertTrue(t.runner().wakeTonight(2).wakes(), "and again on the other nights");
	}

	@Test
	void theRavenkeeperWakesOnlyOnTheNightTheyDie() throws IOException {
		Table t = table("ravenkeeper", "imp", "washerwoman", "chef", "poisoner");
		t.next().next();
		assertFalse(t.runner().wakeTonight(1).wakes());
		t.game().kill(1, DeathCause.NIGHT_KILL);
		assertTrue(t.runner().wakeTonight(1).wakes(), "dead, but this is their night");
		assertEquals("P2 is the Imp.", t.night(1, 2).suggestedInfo());
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(1), "and never again");
	}

	@Test
	void deadPlayersAndUsedAbilitiesDontWake() throws IOException {
		Table t = table("seamstress", "imp", "chef", "washerwoman", "poisoner");
		assertEquals("P2 and P3 are not on the same team.", t.night(1, 2, 3).suggestedInfo());
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "used up"), t.runner().wakeTonight(1));
		t.game().kill(5, DeathCause.NIGHT_KILL);
		t.next().next();
		assertEquals(new AbilityRunner.Wake(false, "dead"), t.runner().wakeTonight(5), "the Poisoner is dead");
		assertTrue(t.runner().wakeTonight(2).wakes(), "the Imp wakes");
	}

	@Test
	void theClockmakerCountsStepsRoundTheCircle() throws IOException {
		Table t = table("clockmaker", "imp", "washerwoman", "poisoner", "chef");
		assertEquals("The Demon is 2 steps from its nearest Minion.", t.night(1).suggestedInfo());
	}

	@Test
	void theOracleAndTheTownCrierCountTheDeadAndTheNominations() throws IOException {
		Table t = table("oracle", "imp", "towncrier", "poisoner", "chef");
		t.next();
		t.game().nominate(4, 5);
		t.game().closeVote();
		t.game().kill(4, DeathCause.DAY_KILL);
		t.next();
		assertEquals("1 dead player is evil.", t.night(1).suggestedInfo());
		assertEquals("Yes: a Minion nominated today (P4).", t.night(3).suggestedInfo());
	}

	@Test
	void poisonDrunkennessTheVortoxTheSpyAndTheRecluseAreFlagged() throws IOException {
		Table t = table("washerwoman", "vortox", "drunk", "spy", "recluse");
		t.game().setBelievedCharacter(3, role("chef"));
		t.game().placeReminder("poisoner", "Poisoned", 1, TokenEffect.POISONED);
		List<String> caveats = NightHelper.caveats(t.game(), t.seat(1));
		// A few words each: the Storyteller knows what they mean.
		assertTrue(caveats.stream().anyMatch(c -> c.startsWith("Poisoned")), caveats.toString());
		assertTrue(caveats.contains("Vortox: must be false"), caveats.toString());
		assertTrue(caveats.contains("Spy (P4) may read as good"), caveats.toString());
		assertTrue(caveats.contains("Recluse (P5) may read as evil"), caveats.toString());
		assertTrue(caveats.stream().allMatch(c -> c.length() <= 40), "none of them explains a rule: " + caveats);
		List<String> drunk = NightHelper.caveats(t.game(), t.seat(3));
		assertTrue(drunk.contains("Really the Drunk"),
			drunk.toString());
		assertFalse(drunk.stream().anyMatch(c -> c.contains("Vortox")), "the Drunk isn't a Townsfolk: the Vortox doesn't change their answer");
		t.game().kill(4, DeathCause.NIGHT_KILL);
		assertFalse(NightHelper.caveats(t.game(), t.seat(1)).stream().anyMatch(c -> c.contains("Spy")), "a dead Spy registers no more");
	}
}
