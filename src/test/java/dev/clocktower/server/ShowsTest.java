package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The shows: the player's stand-in (a mannequin with their skin) is what gets killed, the player watches as a
 * spectator and gets their game mode back, and a revived player comes back with an angel.
 */
class ShowsTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		controller.next(host); // day
		commands.clear();
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	private List<String> matching(String text) {
		return commands.stream().filter(c -> c.contains(text)).toList();
	}

	@Test
	void thePlayerWatchesTheirOwnExecutionAsASpectatorAndGetsTheirGameModeBack() {
		String uuid = p(2).id().toString();
		controller.execute(host, "Player2", true, "anvil");
		ticks(1);
		// Whatever mode they were in is remembered with a tag before they become a spectator...
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(commands.contains("execute as " + uuid + " if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode));
		}
		int spectator = commands.indexOf("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s");
		assertTrue(spectator > commands.indexOf("execute as " + uuid + " if entity @s[gamemode=adventure,tag=!ct_gm_adventure] run tag @s add ct_gm_adventure"));
		// ...and they are put where they can see it.
		assertEquals("execute as " + uuid + " in minecraft:overworld run tp @s 3.9 66.4 3.9 facing 0.5 65 0.5", commands.get(spectator + 1));

		ticks(Shows.END + 5);
		int cleared = commands.indexOf("kill @e[tag=ct_exec]");
		List<String> after = commands.subList(cleared, commands.size());
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run gamemode " + mode + " @s"));
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run tag @s remove ct_gm_" + mode));
		}
		assertTrue(after.indexOf("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s")
			< after.indexOf("ride " + uuid + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s2,limit=1]"), "then they sit down again");
	}

	@Test
	void theStandInIsRemovedWithoutADeathSceneOfItsOwn() {
		controller.execute(host, "Player2", false, "anvil");
		ticks(Shows.END + 5);
		// A survivor's stand-in mustn't fall over and puff into smoke when the show ends: it's whisked away first.
		int whisked = commands.indexOf("execute as @e[tag=ct_condemned] at @s run tp @s ~ ~300 ~");
		int killed = commands.indexOf("kill @e[tag=ct_condemned]");
		assertTrue(whisked >= 0 && killed > whisked);
		assertTrue(killed < commands.indexOf("kill @e[tag=ct_exec]"));
	}

	@Test
	void theGuillotineTakesTheirHeadOffAndItRollsAway() {
		controller.execute(host, "Player2", true, "guillotine");
		ticks(Shows.END + 5);
		assertTrue(commands.contains("execute as @e[tag=ct_condemned,limit=1] run data merge entity @s {pose:\"swimming\"}"), "laid on the plank");
		List<String> head = matching("\"ct_head\"");
		assertEquals(1, head.size());
		assertTrue(head.getFirst().startsWith("execute in minecraft:overworld run summon minecraft:item_display "), head.getFirst());
		assertTrue(head.getFirst().contains("item:{id:\"minecraft:player_head\",count:1,components:{\"minecraft:profile\":{name:\"Player2\"}}}"),
			"their own head");
		assertEquals(6, matching("execute as @e[tag=ct_head] run data merge entity @s {start_interpolation:0").size(), "it drops, then rolls");
		assertEquals(1, matching("\"ct_pool\"").stream().filter(c -> c.contains("summon")).count());

		commands.clear();
		controller.revive(host, "Player2");
		controller.execute(host, "Player2", false, "guillotine");
		controller.confirm(host, chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt());
		ticks(Shows.END + 5);
		assertEquals(0, matching("\"ct_head\"").size(), "the blade jams: they keep their head");
	}

	@Test
	void theVotingClockIsOutOfSightWhileAnExecutionPlays() {
		// It lies at the centre, where the execution happens: its hands would poke through the guillotine, and its hub
		// would lie on the face the anvil leaves.
		List<String> clock = List.of("ct_hand", "ct_hour", "ct_hub", "ct_centre");
		controller.execute(host, "Player2", true, "anvil");
		ticks(1);
		for (String part : clock) {
			assertTrue(commands.contains("execute as @e[tag=" + part + "] run data merge entity @s {view_range:0f}"), part);
		}
		ticks(Shows.END + 5);
		int cleared = commands.indexOf("kill @e[tag=ct_exec]");
		for (String part : clock) {
			assertTrue(commands.indexOf("execute as @e[tag=" + part + "] run data merge entity @s {view_range:1f}") > cleared, part + " is back");
		}
	}

	@Test
	void theBladeIsToldHowFastToFallATickBeforeItFalls() {
		// A client only uses a display's new glide time for moves it hears of afterwards. Set in the same tick as the
		// move, the blade would fall as slowly as the guillotine rose, and land long after the head had dropped.
		controller.execute(host, "Player2", true, "guillotine");
		int told = -1;
		int falls = -1;
		int head = -1;
		for (int tick = 0; tick <= Shows.END + 5; tick++) {
			int before = commands.size();
			controller.tick();
			List<String> now = commands.subList(before, commands.size());
			if (now.contains("execute as @e[tag=ct_blade] run data merge entity @s {teleport_duration:3}")) {
				told = tick;
			}
			if (now.contains("execute as @e[tag=ct_blade] at @s run tp @s ~ ~-2.28 ~")) {
				falls = tick;
			}
			if (now.stream().anyMatch(c -> c.contains("\"ct_head\"") && c.contains("summon"))) {
				head = tick;
			}
		}
		assertTrue(told >= 0 && falls == told + 1, "told at " + told + ", falls at " + falls);
		assertEquals(falls + 3, head, "the head drops as the blade arrives");
	}

	@Test
	void fireAndLightLeaveOnlyCharredBonesThatCrumble() {
		for (String style : List.of("pyre", "judgement")) {
			commands.clear();
			controller.execute(host, "Player3", true, style);
			if (chat.lastState(host.id()).has("warning")) {
				controller.confirm(host, chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt());
			}
			ticks(Shows.END + 5);
			List<String> bones = matching("summon minecraft:wither_skeleton");
			assertEquals(1, bones.size(), style);
			assertTrue(bones.getFirst().contains("NoAI:1b") && bones.getFirst().contains("DeathLootTable:\"minecraft:empty\""), "they do nothing and drop nothing");
			assertTrue(commands.contains("kill @e[tag=ct_bones]"), style + ": the bones crumble");
			assertEquals(1, matching("\"ct_ash\"").size(), style + ": to ash");
			controller.revive(host, "Player3");
			ticks(Shows.REVIVE_END + 5);
		}
	}

	@Test
	void anOfflinePlayersStandInStillPlaysButNobodyIsMadeASpectator() {
		controller.playerLeft(p(4).id());
		commands.clear();
		controller.execute(host, "Player4", false, "axe");
		ticks(Shows.END + 5);
		assertEquals(1, matching("summon minecraft:mannequin").size());
		assertTrue(matching(p(4).id().toString()).isEmpty(), "no commands for someone who isn't there");
		// Other players can't punch the stand-in out of the show or push it about.
		String standIn = matching("summon minecraft:mannequin").getFirst();
		assertTrue(standIn.contains("Invulnerable:1b") && standIn.contains("immovable:1b"), standIn);
	}

	@Test
	void aNameMinecraftCantLookUpGetsTheDefaultSkin() {
		Actor odd = new Actor(UUID.randomUUID(), "Sir \"Quote\" O'Brien", false);
		controller.endGame(host);
		controller.newGame(host, "tb");
		controller.addPlayer(host, odd.id(), odd.name());
		for (int i = 1; i <= 4; i++) {
			controller.addPlayer(host, p(i).id(), p(i).name());
		}
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator"};
		controller.assign(host, odd.name(), characters[0]);
		for (int i = 1; i <= 4; i++) {
			controller.assign(host, p(i).name(), characters[i]);
		}
		controller.start(host);
		controller.next(host);
		commands.clear();
		controller.execute(host, odd.name(), true, "guillotine");
		ticks(Shows.END + 5);
		String standIn = matching("summon minecraft:mannequin").getFirst();
		assertFalse(standIn.contains("profile") || standIn.contains("Quote"), standIn);
		assertTrue(matching("\"ct_head\"").getFirst().contains("item:{id:\"minecraft:player_head\",count:1}"));
	}

	@Test
	void aRevivedPlayerComesBackWithAnAngel() {
		String uuid = p(2).id().toString();
		controller.kill(host, "Player2");
		commands.clear();
		controller.revive(host, "Player2");
		ticks(1);
		assertTrue(commands.contains("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
		String angel = matching("CustomName:\"" + CircleStage.ANGEL_NAME + "\"").getFirst();
		assertTrue(angel.startsWith("execute in minecraft:overworld run summon minecraft:armor_stand ") && angel.contains("\"ct_revive_2\""), angel);
		assertEquals(2, matching("item:{id:\"minecraft:feather\",count:1}").size(), "two wings");

		ticks(Shows.REVIVE_END + 5);
		// Their soul comes down first, wearing their own head; then they sit in their seat again.
		String soul = matching("\"ct_revive_2_soul\"").getFirst();
		assertTrue(soul.contains("Invisible:1b") && soul.contains("head:{id:\"minecraft:player_head\",count:1,components:{\"minecraft:profile\":{name:\"Player2\"}}}"), soul);
		int body = commands.indexOf(matching("summon minecraft:mannequin").getFirst());
		assertTrue(body > commands.indexOf(soul));
		assertEquals("ride @e[tag=ct_revive_2_body,limit=1] mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s2,limit=1]", commands.get(body + 1));
		assertEquals(1, matching("totem_of_undying").size());
		int cleared = commands.indexOf("kill @e[tag=ct_revive_2]");
		List<String> after = commands.subList(cleared, commands.size());
		assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertTrue(after.contains("ride " + uuid + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s2,limit=1]"));
		assertTrue(commands.stream().noneMatch(c -> c.contains("\n")), "one command per line");
	}

	@Test
	void noRevivalShowWithAnimationsOffOrForSomeoneAlive() {
		controller.kill(host, "Player2");
		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"animation\":false}}}");
		commands.clear();
		controller.revive(host, "Player2");
		ticks(Shows.REVIVE_END + 5);
		assertTrue(matching("ct_revive").isEmpty(), "animations are off");

		controller.handleAction(host, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"animation\":true}}}");
		commands.clear();
		controller.revive(host, "Player2");
		assertTrue(matching("ct_revive").isEmpty(), "they are alive already");
	}

	@Test
	void seatingEveryoneLeavesThePlayerOfARunningShowWatchingIt() {
		String uuid = p(2).id().toString();
		controller.execute(host, "Player2", true, "pyre");
		ticks(20);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		assertTrue(matching("ride " + uuid + " mount").isEmpty(), "not sat down in the middle of their own execution");
		assertFalse(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
			"and still a spectator");
		assertFalse(matching("ride " + p(1).id() + " mount").isEmpty(), "everyone else is seated");
		ticks(Shows.END + 5);
		assertFalse(matching("ride " + uuid + " mount").isEmpty(), "when it ends, so are they");
	}

	@Test
	void endingTheGameDuringAShowGivesTheGameModeBack() {
		String uuid = p(2).id().toString();
		controller.execute(host, "Player2", true, "pyre");
		ticks(20);
		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertTrue(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run tag @s remove ct_gm_adventure"));
		assertTrue(commands.contains("kill @e[tag=clocktower]"), "the stand-in and the props go with the circle");
		commands.clear();
		ticks(Shows.END + 5);
		assertTrue(commands.isEmpty(), "the rest of the show is dropped: " + commands);
	}

	@Test
	void someoneWhoComesBackAfterAShowGetsTheirGameModeBackAtOnce() {
		String restore = "execute as " + p(2).id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s";
		controller.execute(host, "Player2", true, "anvil");
		ticks(20);
		commands.clear();
		controller.playerJoined(p(2).id(), "Player2");
		assertFalse(commands.contains(restore), "back in the middle of their own show: they keep watching it");
		ticks(Shows.END + 5);
		commands.clear();
		controller.playerJoined(p(2).id(), "Player2");
		assertTrue(commands.contains(restore), "back after it: restored on joining, wherever the game has got to");
		// Anyone else who joins: the same commands, which only act on a player carrying a show's tag.
		UUID stranger = UUID.randomUUID();
		controller.playerJoined(stranger, "Stranger");
		assertTrue(commands.contains("execute as " + stranger + " if entity @s[tag=ct_gm_survival] run gamemode survival @s"));
	}

	@Test
	void seatingSomeoneGivesBackAGameModeLeftOverFromAShow() {
		// A player who left during a show comes back as a spectator with the tag; seating everyone restores them.
		String uuid = p(1).id().toString();
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		int restore = commands.indexOf("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s");
		assertTrue(restore >= 0 && restore < commands.indexOf("ride " + uuid + " mount @e[type=minecraft:item_display,tag=ct_seat,tag=ct_s1,limit=1]"));
	}
}
