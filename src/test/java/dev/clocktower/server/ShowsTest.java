package dev.clocktower.server;

import static dev.clocktower.server.Commands.*;
import static dev.clocktower.server.SeatLooks.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.Team;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The shows: the player's stand-in (a mannequin with their skin) is what gets killed, the player watches as a
 * spectator and gets their game mode back, and a revived player comes back with an angel.
 */
class ShowsTest {
	private FakeMessenger chat;
	private Controller controller;
	private Commands commands;
	private Actor host;
	private List<Actor> players;

	@BeforeEach
	void setUp() {
		FivePlayerGame game = FivePlayerGame.seated();
		chat = game.chat();
		controller = game.controller();
		commands = game.commands();
		host = game.host();
		players = game.players();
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

	/** What a show may summon: displays, body models and the crows' parrots. Never a monster. */
	private static final Set<String> PEACEFUL = Set.of("mannequin", "item_display", "block_display", "text_display",
		"parrot", "lightning_bolt", "cushion", "falling_block");

	@Test
	void thePlayerWatchesTheirOwnExecutionAsASpectatorAndGetsTheirGameModeBack() {
		String uuid = p(2).id().toString();
		controller.execute(host, chat.seat("Player2"), false, "anvil");
		ticks(1);
		// The voting clock lies at the centre, where the execution happens: it is out of sight until the show is over.
		for (String part : CLOCK_PARTS) {
			assertTrue(commands.contains(sight(part, false)), part);
		}
		// Whatever mode they were in is remembered with a tag before they become a spectator...
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(commands.contains("execute as " + uuid + " if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode));
		}
		int spectator = commands.indexOf("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s");
		assertTrue(spectator > commands.indexOf("execute as " + uuid + " if entity @s[gamemode=adventure,tag=!ct_gm_adventure] run tag @s add ct_gm_adventure"));
		// ...and they are put at the show's camera, looking at the show from their eyes (a "facing" from their feet would
		// aim them 1.62 blocks over it). Only who the mod made a spectator: whoever was one already is left where they are.
		String put = "execute as " + uuid + " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] "
			+ "in minecraft:overworld anchored eyes run tp @s ";
		String look = commands.get(spectator + 1);
		assertTrue(look.startsWith(put) && look.endsWith(" facing 0.5 65.6 0.5"), look);
		// The camera is over the front of their own seat, which stands empty (the second of five, three blocks from the
		// middle), its eye a block and a half over the floor: the scene is turned to face it.
		String[] at = look.substring(put.length(), look.indexOf(" facing ")).split(" ");
		double out = 3.0 - 0.35;
		assertEquals(0.5 + out * Math.sin(Math.toRadians(72)), Double.parseDouble(at[0]), 0.01, look);
		assertEquals(64 + 1.5 - Show.EYE, Double.parseDouble(at[1]), 0.01, look);
		assertEquals(0.5 - out * Math.cos(Math.toRadians(72)), Double.parseDouble(at[2]), 0.01, look);

		ticks(Execution.END + 5);
		int cleared = commands.indexOf("kill @e[tag=ct_exec]");
		List<String> after = commands.subList(cleared, commands.size());
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run gamemode " + mode + " @s"));
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run tag @s remove ct_gm_" + mode));
		}
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]"),
			commands.firstTick("execute as " + uuid + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"),
			"they sit down again as the show is cleared away");
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]") + CircleStage.UNSEEN,
			commands.firstTick("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"), "and are seen there a moment later");
		for (String part : CLOCK_PARTS) {
			assertTrue(after.contains(sight(part, true)), part + " is back");
		}
	}

	/** One show at a time: the execution begins a moment after the revival is over. */
	@Test
	void revivedThenExecutedAtOnceTheNameOverTheSeatComesBackWhenBothAreOver() {
		controller.kill(host, chat.seat("Player2"));
		controller.revive(host, chat.seat("Player2"));
		controller.execute(host, chat.seat("Player2"), false, "axe");
		String clock = sight("ct_hand", true);
		String name = nameOver(2, true);
		int revived = Revival.REVIVE_END;
		int executed = revived + CircleStage.BETWEEN_SHOWS + Execution.END;
		ticks(revived + CircleStage.BETWEEN_SHOWS - 1);
		assertTrue(commands.contains("kill @e[tag=ct_revive_2]"), "the revival is over");
		assertEquals(List.of(), commands.summons(Execution.EXEC));
		assertEquals(List.of(), commands.matching(name), "the name stays away: the execution is about them too");
		ticks(1);
		assertNotEquals(List.of(), commands.summons(Execution.EXEC));
		ticks(executed - revived - CircleStage.BETWEEN_SHOWS - 1);
		assertFalse(commands.contains("kill @e[tag=ct_exec]"));
		assertEquals(List.of(), commands.matching(clock), "nor is the clock back in between");
		ticks(1);
		assertTrue(commands.contains("kill @e[tag=ct_exec]"), "and then the execution");
		assertEquals(List.of(clock), commands.matching(clock));
		assertEquals(List.of(name), commands.matching(name));
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]"), commands.firstTick(name), "as the execution is cleared away");
	}

	@Test
	void judgementSwapsTheBodyAndItsBonesBySizeAndMovesNeither() {
		controller.execute(host, chat.seat("Player2"), false, "judgement");
		if (chat.lastState(host.id()).warning() != null) {
			controller.confirm(host, chat.lastState(host.id()).warning().id());
		}
		ticks(Execution.END + 5);
		// The bones wait inside the body, too small to see; each flash swaps their sizes. Nothing is whisked off and
		// back: a body moved far away and back streaks through the light, its cape flying out as if it fell.
		String bones = commands.matching("\"ct_bones\"").getFirst();
		assertTrue(bones.contains("attributes:[{id:\"minecraft:scale\",base:0.07d}]"), bones);
		List<String> sizes = commands.stream().filter(c -> c.startsWith("attribute @e[tag=") && c.contains("minecraft:scale base set")).toList();
		assertEquals(List.of("attribute @e[tag=ct_condemned,limit=1] minecraft:scale base set 0.07",
			"attribute @e[tag=ct_bones,limit=1] minecraft:scale base set 1",
			"attribute @e[tag=ct_condemned,limit=1] minecraft:scale base set 1",
			"attribute @e[tag=ct_bones,limit=1] minecraft:scale base set 0.07"), sizes.subList(0, 4));
		assertEquals(10, sizes.size(), "five flashes");
		assertTrue(commands.stream().noneMatch(c -> c.contains("tp @e[tag=ct_condemned,limit=1] ")), "the body isn't moved away and back");
		// Then it is whisked off out of sight and gone, with no death scene in the light.
		int whisked = commands.indexOf(whisked("ct_condemned"));
		assertTrue(whisked > commands.lastIndexOf(sizes.getLast()) && commands.indexOf(gone("ct_condemned")) > whisked);
	}

	@Test
	void theStandInIsRemovedWithoutADeathSceneOfItsOwn() {
		ticks(1);
		commands.clear();
		controller.execute(host, chat.seat("Player2"), true, "anvil");
		ticks(Execution.END + 5);
		// A survivor's stand-in mustn't fall over and puff into smoke when the show ends: it's whisked away first (too small
		// to see, and far overhead), as the show's props are cleared away, and it with them.
		int cleared = commands.indexOf("kill @e[tag=ct_exec]");
		int whisked = commands.indexOf(whiskedAtTheEnd("ct_exec"));
		assertTrue(whisked >= 0 && whisked < cleared);
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]"), commands.firstTick(whiskedAtTheEnd("ct_exec")), "not before: it would be missing from the picture");
		int small = commands.indexOf("execute as @e[type=minecraft:mannequin,tag=ct_exec,tag=!ct_leaving] run attribute @s minecraft:scale base set 0.07");
		assertTrue(small >= 0 && small < whisked, "made too small to see first");
		// It is ended there a tick later: players are told at once of a death, and see it red, but only then that it moved.
		// (Simply killed, it would take a second to die.)
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]") + 1, commands.firstTick("kill @e[tag=ct_gone]"));
		assertEquals("execute as @e[tag=ct_gone] run data merge entity @s {DeathTime:19s}", commands.get(commands.indexOf("kill @e[tag=ct_gone]") - 1));
		// Marking who is leaving never complains when nobody is there (a figure that left earlier in the show).
		assertTrue(commands.stream().noneMatch(c -> c.startsWith("tag @e[")), "every tag is given by whoever gets it");
	}

	@Test
	void theGuillotineTakesTheirHeadOffAndItRollsAway() {
		controller.execute(host, chat.seat("Player2"), false, "guillotine");
		ticks(Execution.END + 5);
		String standIn = commands.matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).findFirst().orElseThrow();
		assertTrue(standIn.contains("pose:\"swimming\""), "laid on the plank: " + standIn);
		// Their neck is held in the lunette: a board round it, their head through it (not in a barrel).
		assertEquals(0, commands.matching("minecraft:barrel").size());
		assertEquals(1, commands.matching("\"ct_lunette\"").stream().filter(c -> c.contains("summon minecraft:item_display")).count(), "its top bar");
		// The guillotine is a model of the mod's own, and so are its blade and the rope the executioner pulls.
		for (String prop : List.of("guillotine", "blade", "lunette_top", "rope")) {
			assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("\"minecraft:item_model\":\"clocktower:show_" + prop + "\"")).count(), prop);
		}
		assertEquals(0, commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).count(), "nothing of it is a stretched block");
		// Its name is the clip in which it loses its head; the name isn't shown (the player's own is, on a label).
		assertTrue(standIn.contains("CustomName:\"" + GuillotineExecution.BODY_GUILLOTINE_DIES + "\"") && !standIn.contains("CustomNameVisible"), standIn);
		String label = commands.matching("summon minecraft:text_display").stream().filter(c -> c.contains("\"ct_name\"")).findFirst().orElseThrow();
		assertTrue(label.contains("text:{text:\"Player2\""), label);
		List<String> head = commands.matching("\"ct_head\"");
		assertEquals(1, head.size());
		assertTrue(head.getFirst().startsWith("execute in minecraft:overworld run summon minecraft:item_display "), head.getFirst());
		assertTrue(head.getFirst().contains("item:{id:\"minecraft:player_head\",count:1,components:{\"minecraft:profile\":{name:\"Player2\"}}}"),
			"their own head");
		assertEquals(6, commands.matching("execute as @e[tag=ct_head] run data merge entity @s {start_interpolation:0").size(), "it drops, then rolls");
		assertEquals(1, commands.summons("ct_pool").size());

		controller.revive(host, chat.seat("Player2"));
		ticks(Revival.REVIVE_END + CircleStage.BETWEEN_SHOWS);
		commands.clear();
		controller.execute(host, chat.seat("Player2"), true, "guillotine");
		controller.confirm(host, chat.lastState(host.id()).warning().id());
		// They get up only once slid out of the lunette, and aren't moved while they get up: a mannequin takes a while to
		// stand up from lying down, and moved meanwhile it would fly out of the guillotine half lying. But the moment they
		// are on their feet they are put back exactly where they lay: getting up, the game itself moves a figure to
		// where a standing one fits (off the plank, which isn't a block, and onto the floor under it).
		int up = -1;
		List<Integer> moved = new ArrayList<>();
		String lastPlace = null;
		String layAt = null;
		String putAt = null;
		Map<Integer, Double> lifted = new TreeMap<>();
		String lift = "execute as @e[tag=ct_condemned,limit=1] at @s run tp @s ~ ~";
		for (int tick = 0; tick <= Execution.END + 5; tick++) {
			int before = commands.size();
			controller.tick();
			for (String command : commands.subList(before, commands.size())) {
				if (command.contains("@e[tag=ct_condemned,limit=1]") && command.contains("{pose:\"standing\"}")) {
					up = tick;
					layAt = lastPlace;
				} else if (command.contains("run tp @e[tag=ct_condemned,limit=1] ")) {
					lastPlace = command.substring(command.indexOf("limit=1] ") + 9);
					if (tick == up && putAt == null) {
						putAt = lastPlace;
					} else {
						moved.add(tick);
					}
				} else if (command.startsWith(lift)) {
					lifted.merge(tick, Double.parseDouble(command.substring(lift.length(), command.length() - 2)), Double::sum);
				}
			}
		}
		int gotUp = up;
		assertTrue(gotUp > 0, "they get up");
		assertTrue(moved.stream().anyMatch(t -> t < gotUp), "slid out first: " + moved);
		assertEquals(layAt, putAt, "on their feet, and then put back where they lay");
		assertTrue(moved.stream().noneMatch(t -> t >= gotUp && t < gotUp + 11), "not moved sideways while they get up (from " + gotUp + "): " + moved);
		assertTrue(commands.contains("execute as @e[tag=ct_lunette] at @s run tp @s ~ ~0.4 ~"), "the lunette lets them out");
		// As they get up they rise from lying on the plank to standing on it, a little at a time.
		double rose = lifted.entrySet().stream().filter(e -> e.getKey() >= gotUp - 2 && e.getKey() < gotUp + 11).mapToDouble(Map.Entry::getValue).sum();
		assertEquals(0.175, rose, 1e-9, "onto the plank: " + lifted);
		assertEquals(0, commands.matching("\"ct_head\"").size(), "the blade jams: they keep their head");
		assertEquals(1, commands.matching("CustomName:\"" + GuillotineExecution.BODY_GUILLOTINE_SURVIVES + "\"").size());
	}

	@Test
	void theBladeIsToldHowFastToFallATickBeforeItFalls() {
		// A client only uses a display's new glide time for moves it hears of afterwards. Set in the same tick as the
		// move, the blade would fall as slowly as the guillotine rose, and land long after the head had dropped.
		controller.execute(host, chat.seat("Player2"), false, "guillotine");
		int told = -1;
		int falls = -1;
		int head = -1;
		for (int tick = 0; tick <= Execution.END + 5; tick++) {
			int before = commands.size();
			controller.tick();
			List<String> now = commands.subList(before, commands.size());
			if (now.contains("execute as @e[tag=ct_blade] run data merge entity @s {teleport_duration:3}")) {
				told = tick;
			}
			if (now.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_blade] at @s run tp @s ~ ~-1.6"))) {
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
			controller.execute(host, chat.seat("Player3"), false, style);
			if (chat.lastState(host.id()).warning() != null) {
				controller.confirm(host, chat.lastState(host.id()).warning().id());
			}
			ticks(Execution.END + 5);
			List<String> bones = commands.matching("\"ct_bones\"");
			assertEquals(1, bones.size(), style);
			// A body model in the bones skin, not a skeleton: monsters can't be summoned on Peaceful.
			assertTrue(bones.getFirst().contains("summon minecraft:mannequin") && bones.getFirst().contains("clocktower:entity/figure/bones"), bones.getFirst());
			assertTrue(bones.getFirst().contains("CustomName:\"" + Execution.BONES_NAME + "\""), "named, so no player's skin is looked up");
			assertTrue(commands.contains(gone("ct_bones")), style + ": the bones crumble");
			assertEquals(1, commands.matching("\"ct_ash\"").size(), style + ": to ash");
			controller.revive(host, chat.seat("Player3"));
			ticks(Revival.REVIVE_END + 5);
		}
	}

	@Test
	void anOfflinePlayersStandInStillPlaysButNobodyIsMadeASpectator() {
		controller.playerLeft(p(4).id());
		commands.clear();
		controller.execute(host, chat.seat("Player4"), true, "axe");
		ticks(Execution.END + 5);
		List<String> standIns = commands.matching("\"ct_condemned\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).toList();
		assertEquals(1, standIns.size());
		assertTrue(commands.matching(p(4).id().toString()).isEmpty(), "no commands for someone who isn't there");
		// Other players can't punch the stand-in out of the show or push it about.
		String standIn = standIns.getFirst();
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
		controller.assign(host, chat.seat(odd.name()), characters[0]);
		for (int i = 1; i <= 4; i++) {
			controller.assign(host, chat.seat(p(i).name()), characters[i]);
		}
		controller.start(host);
		controller.next(host);
		commands.clear();
		controller.execute(host, chat.seat(odd.name()), false, "guillotine");
		ticks(Execution.END + 5);
		String standIn = commands.matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).findFirst().orElseThrow();
		assertFalse(standIn.contains("profile") || standIn.contains("Quote"), standIn);
		assertTrue(commands.matching("\"ct_head\"").getFirst().contains("item:{id:\"minecraft:player_head\",count:1}"));
		// Their name is still shown over the show, its quotes escaped.
		assertTrue(commands.matching("\"ct_name\"").getFirst().contains("text:{text:\"Sir \\\"Quote\\\" O'Brien\""), commands.matching("\"ct_name\"").getFirst());
	}

	@Test
	void aSeatRevivedByDayLooksDeadUntilItsPlayerIsBackInIt() {
		int seat = chat.seat("Player2");
		controller.kill(host, seat);
		assertEquals(DEAD, cushion(commands, seat));
		controller.revive(host, seat);
		assertEquals(DEAD, cushion(commands, seat), "the show begins with the seat as it was");
		ticks(Revival.REVIVE_BACK - 1);
		assertEquals(DEAD, cushion(commands, seat));
		ticks(1);
		assertEquals(ALIVE, cushion(commands, seat), "alive once they sit in it again");
	}

	/** Brought back while they are being executed, quietly or not: the show goes on, and after all of it their seat is a living player's, as they are. */
	@Test
	void aSeatIsWhatItsPlayerIsOnceTheShowsAreOver() {
		int second = chat.seat("Player2");
		int third = chat.seat("Player3");
		for (boolean quietly : new boolean[] {true, false}) {
			for (boolean anotherWaits : new boolean[] {false, true}) {
				String when = (quietly ? "quietly" : "with an angel") + (anotherWaits ? ", and another execution waits" : "");
				controller.execute(host, second, false, "axe");
				if (chat.lastState(host.id()).warning() != null) {
					controller.confirm(host, chat.lastState(host.id()).warning().id());
				}
				ticks(20);
				controller.revive(host, second, quietly);
				if (anotherWaits) {
					controller.execute(host, third, true, "axe");
					controller.confirm(host, chat.lastState(host.id()).warning().id());
				}
				ticks(3 * (Execution.END + CircleStage.BETWEEN_SHOWS));
				assertTrue(alive(p(1).id(), second), when);
				String look = cushion(commands, second);
				assertTrue(look.isEmpty() || look.equals(ALIVE), when + ": " + look);
			}
		}
	}

	/** The town has seen how the execution ended, and still watches the rest of it: the revival is told as its own show begins. */
	@Test
	void aRevivalThatWaitsForAnotherShowIsToldAsItBegins() {
		int seat = chat.seat("Player3");
		UUID one = p(1).id();
		controller.kill(host, seat);
		controller.execute(host, chat.seat("Player2"), false, "axe");
		for (int i = 0; i < Execution.END && !chat.received(one, "Player2 dies."); i++) {
			ticks(1);
		}
		controller.revive(host, seat);
		assertTrue(chat.received(host.id(), "Player3 was revived."), "the Storyteller hears of it at once");
		assertTrue(alive(host.id(), seat));
		ticks(1);
		while (commands.summons("ct_revive_3").isEmpty()) {
			assertFalse(chat.received(one, "Player3 has come back to life."), "nobody is told before they see it");
			assertFalse(alive(one, seat), "nor does any grimoire show it");
			ticks(1);
		}
		assertTrue(commands.contains("kill @e[tag=ct_exec]"), "once the execution is over");
		assertTrue(chat.received(one, "Player3 has come back to life."));
		assertTrue(alive(one, seat));
		assertEquals(DEAD, cushion(commands, seat), "in the square once they are back in their seat");
	}

	private boolean alive(UUID player, int seat) {
		return chat.lastState(player).seats().stream().filter(s -> s.id() == seat).findFirst().orElseThrow().alive();
	}

	@Test
	void aRevivedPlayerComesBackWithAnAngel() {
		String uuid = p(2).id().toString();
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.revive(host, chat.seat("Player2"));
		ticks(1);
		assertTrue(commands.contains("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
		String angel = commands.matching("CustomName:\"" + CircleStage.ANGEL_NAME + "\"").getFirst();
		// The angel is a body model: a mannequin in the angel's skin. Its wings and halo are the animation pack's.
		assertTrue(angel.startsWith("execute in minecraft:overworld run summon minecraft:mannequin ") && angel.contains("\"ct_revive_2\"")
			&& angel.contains("profile:{texture:\"clocktower:entity/figure/angel\",model:\"wide\"}"), angel);

		ticks(Revival.REVIVE_END + 5);
		assertEquals(0, commands.matching("minecraft:armor_stand").size(), "no armor stands in a revival");
		// Their soul comes down first: their own body model, named as a soul coming back (drawn see-through, as every name
		// that begins as a soul's is); then they sit in their seat again, and act being alive again.
		String soul = commands.matching("\"ct_revive_2_soul\"").getFirst();
		assertTrue(soul.contains("summon minecraft:mannequin") && soul.contains("profile:{name:\"Player2\"}")
			&& soul.contains("CustomName:\"" + CircleStage.SOUL_RETURN_NAME + "\"") && CircleStage.SOUL_RETURN_NAME.startsWith(CircleStage.SOUL_NAME), soul);
		assertEquals(1, commands.matching("CustomName:\"" + Revival.BODY_REVIVED + "\"").size(), "the revived player's clip");
		int body = commands.indexOf(commands.matching("\"ct_revive_2_body\"").getFirst());
		assertTrue(body > commands.indexOf(soul));
		assertEquals("ride @e[tag=ct_revive_2_body,tag=!ct_leaving,limit=1] mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]", commands.get(body + 1));
		assertEquals(1, commands.matching("totem_of_undying").size());
		int cleared = commands.firstTick("kill @e[tag=ct_revive_2]");
		assertEquals(cleared, commands.firstTick("execute as " + uuid + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"));
		assertEquals(cleared + CircleStage.UNSEEN, commands.firstTick("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertTrue(commands.stream().noneMatch(c -> c.contains("\n")), "one command per line");
		// The angel comes down six blocks and rises away again, a small step every tick; the soul comes down five.
		assertEquals(-6.0, steps("ct_revive_2_angel", false), 1e-6, "the angel comes down");
		assertEquals(6.0, steps("ct_revive_2_angel", true), 1e-6, "and rises away");
		assertEquals(-5.0, steps("ct_revive_2_soul", false), 1e-6, "the soul comes down into the seat");
		// Neither falls over and puffs into smoke when it goes: each is whisked away first.
		for (String figure : List.of("ct_revive_2_angel", "ct_revive_2_soul")) {
			int whisked = commands.indexOf(whisked(figure));
			assertTrue(whisked >= 0 && commands.indexOf(gone(figure)) > whisked, figure);
		}
	}

	/**
	 * A length of rope, from its summon: x, y and z (its corner, from where the display is), then width, height and depth.
	 * Its model is a block long and an eighth of a block thick, about its middle, and lies along x, y or z.
	 */
	private static double[] rope(String summon) {
		double[] shape = box(summon);
		int along = summon.contains("clocktower:show_rope_x\"") ? 0 : summon.contains("clocktower:show_rope_z\"") ? 2 : 1;
		assertTrue(summon.contains("clocktower:show_rope"), summon);
		double[] out = new double[6];
		for (int axis = 0; axis < 3; axis++) {
			out[axis + 3] = shape[axis + 3] * (axis == along ? 1 : 0.125);
			out[axis] = shape[axis] - out[axis + 3] / 2;
		}
		return out;
	}

	/** How far a figure is moved a step at a time, in all: its steps up, or its steps down. */
	private double steps(String tag, boolean up) {
		return commands.steps(tag).stream().mapToDouble(Double::doubleValue).filter(dy -> up == dy > 0).sum();
	}

	/** A display's block, from its summon: x, y and z (its corner, from where the display is), then width, height and depth. */
	private static double[] box(String summon) {
		Matcher m = Pattern.compile("translation:\\[(\\S+?)f,(\\S+?)f,(\\S+?)f],scale:\\[(\\S+?)f,(\\S+?)f,(\\S+?)f]")
			.matcher(summon);
		assertTrue(m.find(), summon);
		double[] box = new double[6];
		for (int i = 0; i < 6; i++) {
			box[i] = Double.parseDouble(m.group(i + 1));
		}
		return box;
	}

	// ---------------------------------------------------------------- the new executions

	private void execute(String style, boolean survives) {
		commands.clear();
		controller.execute(host, chat.seat("Player3"), survives, style);
		if (chat.lastState(host.id()).warning() != null) {
			controller.confirm(host, chat.lastState(host.id()).warning().id());
		}
		ticks(Execution.END + 5);
	}

	private void bringBack() {
		controller.revive(host, chat.seat("Player3"));
		ticks(Revival.REVIVE_END + 5);
	}

	@Test
	void theGallowsDropsThemOrItsRopeSnaps() {
		execute("hanging", false);
		assertEquals(1, commands.matching("CustomName:\"" + HangingExecution.BODY_HANG_DIES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.kick.dies\"").size());
		assertFalse(commands.matching("CustomName:\"Executioner.kick.dies\"").getFirst().contains("mainhand"), "its hands are empty");
		assertEquals(1, commands.summons("ct_stool").size());
		assertEquals(2, commands.matching("execute as @e[tag=ct_stool] run data merge entity @s {start_interpolation:0").size(),
			"the stool is kicked away: up and over, and down on its side");
		assertTrue(commands.contains("execute as @e[tag=ct_rope] at @s run tp @s ~ ~-0.15 ~"), "the rope goes taut with them");
		assertTrue(commands.contains("execute as @e[tag=ct_noose] at @s run tp @s ~ ~-0.15 ~"));
		// The gallows and the stool are models of the mod's own, and every rope is a length of the mod's rope.
		for (String prop : List.of("gallows", "stool")) {
			assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("\"minecraft:item_model\":\"clocktower:show_" + prop + "\"")).count(), prop);
		}
		assertEquals(0, commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).count(), "nothing of it is a stretched block");
		assertFalse(commands.contains("kill @e[tag=ct_rope]"));
		// The noose: a loop round their neck under their chin, and a knot behind their head that the rope comes down to
		// (not a flat slab, which read as a gag over their mouth when they looked down). Both are in the middle, side to
		// side, and the rope comes down behind their head, clear of it.
		List<String> noose = commands.summons("ct_noose");
		assertEquals(3, noose.size(), "the loop's front and back, and the knot");
		List<String> rope = commands.summons("ct_rope");
		assertEquals(1, rope.size());
		for (String piece : commands.stream().filter(c -> c.contains("summon") && (c.contains("\"ct_noose\"") || c.contains("\"ct_rope\""))).toList()) {
			double[] box = rope(piece);
			assertEquals(0, box[0] + box[3] / 2, 0.001, "in the middle: " + piece);
		}
		double[] hanging = rope(rope.getFirst());
		assertEquals(-HangingExecution.NOOSE_KNOT, hanging[2] + hanging[5] / 2, 0.001);
		assertEquals(0.06, hanging[3], 0.001, "a rope, not a beam: " + rope.getFirst());
		assertTrue(hanging[4] > 0.8, "it runs up to the beam: " + rope.getFirst());
		assertTrue(hanging[2] + hanging[5] < -HangingExecution.HEAD_HALF - 0.03, "behind their head");
		assertTrue(noose.stream().map(ShowsTest::rope).anyMatch(knot -> knot[2] < -HangingExecution.HEAD_HALF - 0.1 && knot[1] + knot[4] > hanging[1]),
			"the knot is behind their head, and the rope goes up from it");
		// Hanging still, they turn slowly on the rope, and the noose with them: about the rope, which hangs behind their
		// head, so that it stays where it is and the knot stays on it.
		assertTrue(commands.matching("execute as @e[tag=ct_rope] at @s run tp @s ~ ~ ~ ").isEmpty(), "the rope doesn't swing round");
		Pattern turn = Pattern.compile("execute as @e\\[tag=ct_noose] at @s run tp @s (\\S+) ~ (\\S+) (\\S+) 0");
		List<double[]> knots = new ArrayList<>();
		for (String c : commands) {
			Matcher m = turn.matcher(c);
			if (m.matches()) {
				double yaw = Math.toRadians(Double.parseDouble(m.group(3)));
				knots.add(new double[] {Double.parseDouble(m.group(1)) + HangingExecution.NOOSE_KNOT * Math.sin(yaw), Double.parseDouble(m.group(2))
					- HangingExecution.NOOSE_KNOT * Math.cos(yaw), yaw});
				assertTrue(commands.contains(c.replace("@e[tag=ct_noose]", "@e[tag=ct_condemned,limit=1]")), "the body turns with it: " + c);
			}
		}
		assertTrue(knots.size() > 5);
		assertTrue(knots.stream().anyMatch(k -> Math.abs(k[2]) > 0.3), "they turn");
		for (double[] knot : knots) {
			assertEquals(knots.getFirst()[0], knot[0], 0.002, "the knot stays on the rope");
			assertEquals(knots.getFirst()[1], knot[1], 0.002, "the knot stays on the rope");
		}

		bringBack();
		execute("hanging", true);
		assertEquals(1, commands.matching("CustomName:\"" + HangingExecution.BODY_HANG_SURVIVES + "\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_rope]"), "the rope snaps");
		assertTrue(commands.contains("execute as @e[tag=ct_noose] at @s run tp @s ~ ~-0.5 ~"), "and they come down to the floor");
		assertTrue(commands.contains("kill @e[tag=ct_noose]"), "they pull the noose off before they throw their head back");
		assertEquals(1, commands.matching("item.lead.untied").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.kick.survives\"").size());
		assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "spared");
	}

	@Test
	void theTankFillsWithEachTollAndDrownsThemOrBursts() {
		execute("drowning", false);
		assertEquals(1, commands.matching("CustomName:\"" + DrowningExecution.BODY_DROWN_DIES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.pump.dies\"").size());
		assertEquals(1, commands.summons("ct_water").size());
		assertEquals(3, commands.matching("execute as @e[tag=ct_water] run data merge entity @s {start_interpolation:0").size(), "higher with each toll");
		assertEquals(3, commands.matching("entity.player.hurt_drown").size());
		assertFalse(commands.contains("kill @e[tag=ct_glass]"));
		// The executioner works a pump beside the tank (not a bucket in the air): its handle goes up and down with each
		// toll, and the water gushes out of the pipe's spout over the tank.
		assertFalse(commands.matching("CustomName:\"Executioner.pump.dies\"").getFirst().contains("mainhand"), "its hands are on the pump's handle");
		assertEquals(1, commands.summons("ct_pump").size(), "the handle");
		assertEquals(6, commands.matching("execute as @e[tag=ct_pump] run data merge entity @s {start_interpolation:0").size(), "three strokes, up and down");
		assertFalse(commands.matching("particle minecraft:falling_water").isEmpty());

		bringBack();
		execute("drowning", true);
		assertEquals(1, commands.matching("CustomName:\"" + DrowningExecution.BODY_DROWN_SURVIVES + "\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_glass]"), "the glass bursts");
		assertEquals(4, commands.matching("execute as @e[tag=ct_water] run data merge entity @s {start_interpolation:0").size(), "and the water runs away");
		assertEquals(1, commands.matching("CustomName:\"Executioner.pump.survives\"").size(), "the glass bursts in the executioner's face");
		assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "spared");
	}

	@Test
	void theCrossTakesANailWithEachTollAndTheExecutionerMovesFromNailToNail() {
		execute("crucifixion", false);
		assertEquals(1, commands.matching("CustomName:\"" + CrucifixionExecution.BODY_CROSS_DIES + "\"").size());
		String executioner = commands.matching("CustomName:\"Executioner.hammer.dies\"").getFirst();
		assertTrue(executioner.contains("mainhand:{id:\"minecraft:mace\",count:1}"), executioner);
		List<String> cross = commands.summons("ct_cross");
		assertEquals(1, cross.size(), "the cross: upright, bar and foot rest are one model");
		assertTrue(cross.getFirst().contains("summon minecraft:item_display") && cross.getFirst().contains("\"minecraft:item_model\":\"clocktower:show_cross\""),
			cross.getFirst());
		assertEquals(3, commands.matching("block.anvil.place").size(), "three nails");
		assertEquals(3, commands.summons("ct_nail").size(), "and they stay in");
		assertFalse(commands.contains("kill @e[tag=ct_nail]"), "they go down with the cross");
		assertEquals(2 * CrucifixionExecution.NAIL_WALK, commands.matching("execute as @e[tag=ct_executioner,limit=1] at @s run tp @s ~").size(), "it walks from nail to nail");
		assertEquals(1, commands.matching("block.bone_block.break").size());

		bringBack();
		execute("crucifixion", true);
		assertEquals(1, commands.matching("CustomName:\"" + CrucifixionExecution.BODY_CROSS_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.hammer.survives\"").size());
		assertEquals(0, commands.matching("block.bone_block.break").size());
		assertEquals(1, commands.matching("item.shield.block").size(), "the last blow is stopped");
		assertEquals(0, commands.matching("\"ct_pool\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_nail]"), "the nails are drawn out before they are let down");
		// Let down, they step forward off the foot rest and then down onto the floor before it: never down through it.
		List<double[]> steps = commands.matching("run tp @e[tag=ct_condemned,limit=1] ").stream().map(c -> {
			String[] p = c.substring(c.indexOf("limit=1] ") + 9).split(" ");
			return new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])};
		}).toList();
		assertEquals(Execution.RISE_TO - Execution.RISE_FROM, steps.size());
		double[] first = steps.getFirst();
		double[] middle = steps.get(steps.size() / 2 - 1);
		double[] last = steps.getLast();
		assertEquals(0.36, Math.hypot(middle[0] - first[0], middle[2] - first[2]) * 6 / 5, 0.01, "off the rest first");
		assertEquals(first[1], middle[1], 0.05, "still as high as the rest");
		assertEquals(0, Math.hypot(last[0] - middle[0], last[2] - middle[2]), 1e-6, "then straight down");
		assertEquals(0.4375, middle[1] - last[1], 0.01, "onto the floor");
	}

	/** How many of the mod's own models of a name a show has summoned. */
	private long models(String name) {
		return commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("\"minecraft:item_model\":\"clocktower:show_" + name + "\"")).count();
	}

	@Test
	void theGasChamberFillsWithEachTurnOfTheValveOrTheWheelComesOff() {
		execute("gas_chamber", false);
		assertEquals(1, commands.matching("CustomName:\"" + GasChamberExecution.BODY_GAS_DIES + "\"").size());
		assertFalse(commands.matching("CustomName:\"Executioner.valve.dies\"").getFirst().contains("mainhand"), "both its hands are on the valve's wheel");
		for (String prop : List.of("chamber", "chamber_glass", "chamber_door", "canister", "valve_wheel")) {
			assertEquals(1, models(prop), prop);
		}
		assertEquals(0, commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).count(), "nothing of it is a stretched block");
		// A quarter turn of the wheel with each toll, and then wide open; and with each toll more gas: three hazes, one
		// inside the other, each coming in at the floor and rising to fill the chamber.
		assertEquals(5, commands.matching("execute as @e[tag=ct_wheel] run data merge entity @s {start_interpolation:0").size());
		assertEquals(3, models("gas"));
		for (int layer = 0; layer < 3; layer++) {
			assertEquals(1, commands.matching("execute as @e[tag=ct_gas" + layer + "] run data merge entity @s {start_interpolation:0").size(), "haze " + layer);
		}
		assertFalse(commands.matching("particle minecraft:noxious_gas").isEmpty());
		assertEquals(2, commands.matching("entity.player.hurt_drown").size(), "they choke");
		// They come up out of the floor inside it, sink to their knees as their legs fold, and go down with it.
		assertEquals(3.0, steps("ct_condemned", true), 1e-6);
		assertEquals(-(3.0 + Execution.KNEEL_DEPTH), steps("ct_condemned", false), 1e-6);
		assertFalse(commands.contains("kill @e[tag=ct_gas]"), "the gas stays");
		assertTrue(commands.matching("execute as @e[tag=ct_door] run data merge entity @s {start_interpolation:0").isEmpty(), "and the door stays shut");

		bringBack();
		execute("gas_chamber", true);
		assertEquals(1, commands.matching("CustomName:\"" + GasChamberExecution.BODY_GAS_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.valve.survives\"").size());
		assertEquals(1, commands.matching("entity.item.break").size(), "the wheel comes off");
		assertEquals(5, commands.matching("execute as @e[tag=ct_wheel] run data merge entity @s {start_interpolation:0").size(), "three turns; then it flies off, and lands");
		for (int layer = 0; layer < 3; layer++) {
			assertEquals(2, commands.matching("execute as @e[tag=ct_gas" + layer + "] run data merge entity @s {start_interpolation:0").size(), "it thins again");
		}
		assertTrue(commands.contains("kill @e[tag=ct_gas]"), "and is gone");
		// The door comes open, and they walk out of it before the chamber goes back into the floor: they don't go with it.
		int opens = commands.indexOf(commands.matching("execute as @e[tag=ct_door] run data merge entity @s {start_interpolation:0").getFirst());
		int sinks = commands.indexOf("execute as @e[tag=ct_chamber] at @s run tp @s ~ ~-3 ~");
		assertEquals(1, commands.matching("execute as @e[tag=ct_door] run data merge entity @s {start_interpolation:0").size());
		assertTrue(opens > 0 && opens < sinks, opens + " " + sinks);
		assertEquals(13, commands.subList(opens, sinks).stream().filter(c -> c.contains("run tp @e[tag=ct_condemned,limit=1] ")).count(), "seven steps out, and round");
		// They end well clear of the chamber: its roof is 0.84 from the middle, and comes down past where they stand.
		String last = commands.subList(opens, sinks).stream().filter(c -> c.contains("run tp @e[tag=ct_condemned,limit=1] ")).reduce((a, b) -> b).orElseThrow();
		String[] place = last.substring(last.indexOf("limit=1] ") + 9).split(" ");
		double far = Math.hypot(Double.parseDouble(place[0]) - controller.settings().circle().x(), Double.parseDouble(place[2]) - controller.settings().circle().z());
		assertTrue(far > 0.84 + 0.5, "clear of its roof by more than an arm: " + far);
		assertEquals(0, steps("ct_condemned", false), 1e-6, "they stay on their feet");
		assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "spared");
	}

	@Test
	void theFiringSquadIsThreeRiflemenWhoFireOrMisfire() {
		execute("firing_squad", false);
		assertEquals(1, commands.matching("CustomName:\"" + FiringSquadExecution.BODY_SHOT_DIES + "\"").size());
		assertEquals(2, commands.matching("CustomName:\"Executioner.rifle.dies\"").size(), "two on their feet");
		assertEquals(1, commands.matching("CustomName:\"Executioner.rifle.low.dies\"").size(), "and one on its knees");
		List<String> squad = commands.matching("CustomName:\"Executioner.rifle");
		assertEquals(3, squad.size());
		for (String rifleman : squad) {
			assertTrue(rifleman.contains("equipment:{mainhand:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:show_musket\"}}}"),
				"a musket of the mod's own: " + rifleman);
		}
		// A wall, and before it the post they are tied to: the pyre's stake, and its ropes, at the chest and the knees.
		assertEquals(1, models("wall"));
		assertEquals(1, models("stake"));
		assertEquals(8, commands.summons("ct_bound").size());
		assertEquals(3, commands.matching("playsound minecraft:entity.generic.explode").size(), "three shots");
		assertEquals(3, commands.matching("minecraft:black_concrete").size(), "three holes in the wall");
		assertEquals(1, commands.summons("ct_splash").size(), "and their blood on it");
		assertEquals(1, commands.summons("ct_pool").size());
		assertFalse(commands.contains("kill @e[tag=ct_bound]"), "they hang in the ropes");

		bringBack();
		execute("firing_squad", true);
		assertEquals(1, commands.matching("CustomName:\"" + FiringSquadExecution.BODY_SHOT_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.rifle.survives\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.rifle.late.survives\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.rifle.low.survives\"").size());
		assertEquals(3, commands.matching("block.dispenser.fail").size(), "three clicks");
		assertEquals(1, commands.matching("playsound minecraft:entity.generic.explode").size(), "and one musket goes off late, at the sky");
		assertEquals(0, commands.matching("minecraft:black_concrete").size());
		assertEquals(0, commands.matching("\"ct_pool\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_bound]"), "spared, they are untied");
	}

	@Test
	void theElectricChairSeatsThemUnderItsCapAndTheCurrentShowsTheirBones() {
		execute("electrocution", false);
		assertEquals(1, commands.matching("CustomName:\"" + ElectrocutionExecution.BODY_CHAIR_DIES + "\"").size());
		assertFalse(commands.matching("CustomName:\"Executioner.switch.dies\"").getFirst().contains("mainhand"), "its hand is on the switch's lever");
		// They sit in the chair: a figure sits on what it rides, and goes where that goes (up out of the floor, and back).
		assertTrue(commands.contains("ride @e[tag=ct_condemned,limit=1] mount @e[tag=ct_rides,limit=1]"));
		assertEquals(0, steps("ct_condemned", true), 1e-9, "they aren't moved themselves");
		for (String prop : List.of("chair", "chair_cap", "switchboard", "knife_switch", "needle")) {
			assertEquals(1, models(prop), prop);
		}
		assertEquals(12, commands.summons("ct_strap").size(), "strapped at the wrists, the ankles and the lap");
		assertEquals(5, commands.matching("clocktower:show_cable").size(), "cabled from the board to the cap");
		// The cap comes down with the first toll, and lifts off them afterwards.
		assertTrue(commands.contains("execute as @e[tag=ct_cap] at @s run tp @s ~ ~-0.3 ~"));
		assertTrue(commands.contains("execute as @e[tag=ct_cap] at @s run tp @s ~ ~0.3 ~"));
		// A lamp with each toll: the only things here that are Minecraft's own blocks.
		List<String> blocks = commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).toList();
		assertEquals(3, blocks.size());
		assertTrue(blocks.stream().allMatch(c -> c.contains("minecraft:redstone_lamp")), blocks.toString());
		String lit = "run data merge entity @s {block_state:{id:\"minecraft:redstone_lamp\",properties:{lit:\"true\"}}";
		for (int lamp = 0; lamp < 3; lamp++) {
			assertTrue(commands.indexOf("execute as @e[tag=ct_lamp" + lamp + "] " + lit + ",brightness:{sky:15,block:15}}") > 0, "lamp " + lamp);
		}
		assertEquals(2, commands.matching("execute as @e[tag=ct_lever] run data merge entity @s {start_interpolation:0").size(), "the switch is thrown, and put up again");
		// The current: their bones wait inside them, seated as they are, and the two swap sizes.
		String bones = commands.matching("\"ct_bones\"").getFirst();
		assertTrue(bones.contains("summon minecraft:mannequin") && bones.contains("attributes:[{id:\"minecraft:scale\",base:0.07d}]"), bones);
		assertTrue(commands.contains("ride @e[tag=ct_bones,limit=1] mount @e[tag=ct_rides2,limit=1]"));
		List<String> sizes = commands.stream().filter(c -> c.startsWith("attribute @e[tag=") && c.contains("minecraft:scale base set")).toList();
		assertEquals(12, sizes.size(), "six flashes");
		assertEquals("attribute @e[tag=ct_condemned,limit=1] minecraft:scale base set 1", sizes.get(10), "and they are left themselves");
		assertEquals("attribute @e[tag=ct_bones,limit=1] minecraft:scale base set 0.07", sizes.get(11));
		assertTrue(commands.contains(gone("ct_bones")));
		assertFalse(commands.contains("kill @e[tag=ct_strap]"));

		bringBack();
		execute("electrocution", true);
		assertEquals(1, commands.matching("CustomName:\"" + ElectrocutionExecution.BODY_CHAIR_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.switch.survives\"").size());
		// The board blows: its lamps burst, and it is the executioner whose bones show through.
		for (int lamp = 0; lamp < 3; lamp++) {
			assertTrue(commands.contains("kill @e[tag=ct_lamp" + lamp + "]"), "lamp " + lamp);
		}
		assertTrue(commands.matching("\"ct_bones\"").isEmpty(), "not the condemned's");
		assertEquals(1, commands.matching("\"ct_xbones\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).count());
		assertEquals(6, commands.stream().filter(c -> c.startsWith("attribute @e[tag=ct_executioner,limit=1] minecraft:scale base set")).count());
		assertEquals(1, commands.matching("execute as @e[tag=ct_lever] run data merge entity @s {start_interpolation:0").size(), "the lever stays down");
		// Unstrapped, they get up out of the chair before it goes back into the floor.
		assertTrue(commands.contains("kill @e[tag=ct_strap]"));
		int up = commands.indexOf("execute as @e[tag=ct_condemned,limit=1] run ride @s dismount");
		assertTrue(up > commands.indexOf("kill @e[tag=ct_strap]"), "unstrapped first");
		assertTrue(up < commands.indexOf("execute as @e[tag=ct_electric_chair] at @s run tp @s ~ ~-3.5 ~"), "and out of it before it sinks");
	}

	@Test
	void theStakeTakesThemWhenTheRopeIsLetGoOrTheRopeCatches() {
		execute("impalement", false);
		String standIn = commands.matching("CustomName:\"" + ImpalementExecution.BODY_STAKE_DIES + "\"").getFirst();
		assertTrue(standIn.contains("pose:\"swimming\""), "hung face down: " + standIn);
		assertFalse(commands.matching("CustomName:\"Executioner.haul.dies\"").getFirst().contains("mainhand"), "both its hands are on the rope");
		assertEquals(1, models("hoist"));
		assertEquals(1, models("spike"));
		assertEquals(4, commands.summons("ct_sling").size(), "a sling round them");
		assertEquals(1, commands.summons("ct_hoist_rope").size(), "the rope up to the pulley");
		assertEquals(1, commands.summons("ct_haul").size(), "and its other end, down to the executioner");
		assertEquals(0, commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).count(), "nothing of it is a stretched block");
		// Three heaves (a step a tick, written to the thousandth); then the fall.
		assertEquals(3.5 + 0.66, steps("ct_condemned", true), 0.02);
		assertEquals(-(2.16 - 0.8) - 3.5, steps("ct_condemned", false), 0.02, "onto the stake, and down with the hoist");
		assertEquals(3, commands.matching("execute as @e[tag=ct_sling] at @s run tp @s ~ ~0.22 ~").size(), "the sling goes up with them");
		assertEquals(1, models("spike_red"), "the stake, afterwards");
		assertTrue(commands.contains("kill @e[tag=ct_spike]"));
		assertEquals(1, commands.summons("ct_pool").size());
		assertTrue(commands.matching("{pose:\"standing\"}").isEmpty());

		bringBack();
		execute("impalement", true);
		assertEquals(1, commands.matching("CustomName:\"" + ImpalementExecution.BODY_STAKE_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.haul.survives\"").size());
		assertEquals(0, models("spike_red"));
		assertEquals(0, commands.matching("\"ct_pool\"").size());
		assertEquals(1, commands.matching("block.chain.hit").size(), "the rope catches");
		// The stake goes back into the floor before they are let down where it stood; then the sling is taken off them
		// and they get up.
		int stake = commands.indexOf(commands.matching("execute as @e[tag=ct_spike] at @s run tp @s ~ ~-").getFirst());
		int untied = commands.indexOf("kill @e[tag=ct_sling]");
		int up = commands.indexOf(commands.matching("{pose:\"standing\"}").getFirst());
		assertTrue(stake > 0 && stake < untied && untied < up, stake + " " + untied + " " + up);
		// Up, three heaves, down to a hand's breadth over the point (a bounce in it), two tugs, down to the floor, and up
		// onto their feet: they end where they began, less what they hung over the floor.
		assertEquals(3.5 - 1.5 + 0.175, steps("ct_condemned", true) + steps("ct_condemned", false), 0.03);
	}

	@Test
	void theCauldronBoilsThemDownToASkullOrItsFireGoesOut() {
		execute("boiling", false);
		assertEquals(1, commands.matching("CustomName:\"" + BoilingExecution.BODY_BOIL_DIES + "\"").size());
		String executioner = commands.matching("CustomName:\"Executioner.paddle.dies\"").getFirst();
		assertTrue(executioner.contains("\"minecraft:item_model\":\"clocktower:show_paddle\""), executioner);
		for (String prop : List.of("cauldron", "broth", "step")) {
			assertEquals(1, models(prop), prop);
		}
		// The fire under it is Minecraft's own flames: four, and they grow with each toll.
		List<String> blocks = commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).toList();
		assertEquals(4, blocks.size());
		assertTrue(blocks.stream().allMatch(c -> c.contains("\"minecraft:fire\"") && c.contains("\"ct_fire\"")), blocks.toString());
		assertEquals(3, commands.matching("execute as @e[tag=ct_fire] run data merge entity @s {start_interpolation:0").size());
		assertFalse(commands.contains("kill @e[tag=ct_fire]"));
		// Pushed under, and their reaching hand after: down through the bottom of the pot until their head (a block and
		// seven eighths over their feet, which stood half a block up) is under the floor, where nothing of them is left
		// standing when the cauldron goes. What comes up again is a skull.
		assertEquals(-(0.5 + 1.875 + 0.2), steps("ct_condemned", false), 0.01);
		assertEquals(1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("minecraft:skeleton_skull")).count());
		assertEquals(2, commands.matching("entity.player.hurt_on_fire").size());

		bringBack();
		execute("boiling", true);
		assertEquals(1, commands.matching("CustomName:\"" + BoilingExecution.BODY_BOIL_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.paddle.survives\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_fire]"), "the fire goes out");
		assertTrue(commands.matching("minecraft:skeleton_skull").isEmpty());
		assertEquals(-0.5, steps("ct_condemned", false), 0.01, "left standing where the cauldron was");
	}

	@Test
	void theGraveIsFilledASpadefulWithEachTollOrTheyComeUpOutOfIt() {
		execute("burial", false);
		String standIn = commands.matching("CustomName:\"" + BurialExecution.BODY_GRAVE_DIES + "\"").getFirst();
		assertTrue(standIn.contains("pose:\"sleeping\""), "laid on their back: " + standIn);
		String executioner = commands.matching("CustomName:\"Executioner.spade.dies\"").getFirst();
		assertTrue(executioner.contains("mainhand:{id:\"minecraft:iron_shovel\",count:1}"), executioner);
		for (String prop : List.of("grave", "headstone", "heap")) {
			assertEquals(1, models(prop), prop);
		}
		assertEquals(1, commands.matching("text:{text:\"R.I.P.\"").size(), "on the stone");
		// Four spadefuls, feet to head: each waits under the pit (lit as the open sky lights it, not black) and comes up.
		assertEquals(4, models("earth"));
		for (int spadeful = 0; spadeful < 4; spadeful++) {
			String earth = commands.matching("\"ct_earth" + spadeful + "\"").getFirst();
			assertTrue(earth.contains("brightness:{sky:15,block:0}"), earth);
			assertTrue(commands.contains("execute as @e[tag=ct_earth" + spadeful + "] at @s run tp @s ~ ~0.656 ~"), "spadeful " + spadeful);
		}
		assertEquals(4, commands.matching("execute as @e[tag=ct_heap] run data merge entity @s {start_interpolation:0").size(), "the heap goes down as the grave fills");
		// For the first spadeful everyone lies in the grave with them: a cut there, and a cut back.
		String put = "execute as " + p(3).id() + " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] "
			+ "in minecraft:overworld anchored eyes run tp @s ";
		assertEquals(3, commands.matching(put).size());
		assertEquals(commands.matching(put).get(0), commands.matching(put).get(2), "back where it was");
		// The only block of Minecraft's own is the flower on the grave.
		List<String> blocks = commands.matching("summon minecraft:block_display").stream().filter(c -> c.contains("\"ct_exec\"")).toList();
		assertEquals(1, blocks.size());
		assertTrue(blocks.getFirst().contains("minecraft:wither_rose"), blocks.getFirst());
		assertTrue(commands.matching("{pose:\"standing\"}").isEmpty());

		bringBack();
		execute("burial", true);
		assertEquals(1, commands.matching("CustomName:\"" + BurialExecution.BODY_GRAVE_SURVIVES + "\"").size());
		assertEquals(1, commands.matching("CustomName:\"Executioner.spade.survives\"").size());
		assertTrue(commands.matching("minecraft:wither_rose").isEmpty());
		// Buried all the same; then the totem comes up out of the grave, and they after it, on their feet, while the
		// earth falls back into the pit.
		for (int spadeful = 0; spadeful < 4; spadeful++) {
			assertTrue(commands.contains("execute as @e[tag=ct_earth" + spadeful + "] at @s run tp @s ~ ~0.656 ~"), "spadeful " + spadeful);
			assertTrue(commands.contains("execute as @e[tag=ct_earth" + spadeful + "] at @s run tp @s ~ ~-0.856 ~"), "and away again: " + spadeful);
		}
		int totem = commands.indexOf(commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).findFirst().orElseThrow());
		int up = commands.indexOf(commands.matching("{pose:\"standing\"}").getFirst());
		assertTrue(totem > 0 && totem < up, "the totem first");
		// On their feet first, and only then put where they come up (getting up, the game moves a figure by itself: on a
		// floor one block thick, down through it). From there they rise onto the pit's floor: with the grave's own rise
		// out of the ground, that is all the way up they are ever moved.
		assertTrue(commands.get(up + 1).contains("run tp @e[tag=ct_condemned,limit=1] "), commands.get(up + 1));
		assertEquals(1.9 + 1.0 / 16 + 1.325, steps("ct_condemned", true), 0.02);
	}

	@Test
	void propsThatComeUpOutOfTheFloorAreNotDrawnBlack() {
		// Minecraft draws a display in the light of the block it is in: one still under the floor would be drawn black.
		// While they come up (and go down), the props are drawn in the open sky's light; once up, in their own.
		for (String style : List.of("axe", "guillotine", "pyre", "hanging", "drowning", "crucifixion", "gas_chamber", "firing_squad", "electrocution",
			"impalement", "boiling", "burial")) {
			commands.clear();
			controller.execute(host, chat.seat("Player3"), true, style);
			if (chat.lastState(host.id()).warning() != null) {
				controller.confirm(host, chat.lastState(host.id()).warning().id());
			}
			ticks(Execution.END + 5);
			List<String> lit = commands.matching("run data merge entity @s {brightness:{sky:15,block:0}}");
			List<String> unlit = commands.matching("run data remove entity @s brightness");
			assertFalse(lit.isEmpty(), style);
			assertFalse(unlit.isEmpty(), style);
			// Only props that don't glow of themselves.
			assertTrue(commands.matching("unless data entity @s brightness run tag @s add " + Show.SKY_LIT).size() >= lit.size(), style);
			// Lit as they come up, their own light once up, and lit again before they go down.
			assertTrue(commands.indexOf(lit.getFirst()) < commands.indexOf(unlit.getFirst()) && commands.lastIndexOf(lit.getLast()) > commands.indexOf(unlit.getFirst()),
				style);
		}
	}

	@Test
	void theAnvilHangsOnAChainAndTheGuillotinesRopeIsPulled() {
		execute("anvil", true);
		List<String> anvil = commands.summons("ct_anvil");
		assertEquals(1, anvil.stream().filter(c -> c.contains("minecraft:anvil")).count());
		assertTrue(anvil.stream().filter(c -> c.contains("minecraft:iron_chain")).count() >= 10, "on a chain going up out of sight");
		assertFalse(commands.matching("block.chain.hit").isEmpty(), "the chain catches it");

		bringBack();
		execute("guillotine", false);
		String executioner = commands.matching("CustomName:\"Executioner.rope.dies\"").getFirst();
		assertFalse(executioner.contains("mainhand"), "it pulls the guillotine's rope, not a lead of its own");
		assertEquals(1, commands.summons("ct_pull").size());
		assertEquals(1, commands.matching("execute as @e[tag=ct_pull] run data merge entity @s {start_interpolation:0").size(), "pulled down");
	}

	@Test
	void thePyresCondemnedIsTiedToTheStake() {
		execute("pyre", false);
		assertEquals(8, commands.summons("ct_bound").size(), "two ropes, round them and the stake");
		assertTrue(commands.contains("kill @e[tag=ct_bound]"), "and they burn with them");
		bringBack();
		execute("pyre", true);
		assertTrue(commands.contains("kill @e[tag=ct_bound]"), "spared, they are untied");
	}

	@Test
	void everyExecutionCleansUpSeatsThePlayerAgainAndNamesItsFiguresForClipsOfThePack() throws IOException {
		// The pack plays a figure's part by its name. A name the pack doesn't know would leave the figure standing
		// stiff, so every name used by any execution, either way, must be in the pack's lists, with a model file.
		Set<String> names = new TreeSet<>();
		Pattern named = Pattern.compile("summon minecraft:mannequin .*CustomName:\"([^\"]+)\"");
		for (ExecutionStyle style : ExecutionStyle.values()) {
			for (boolean dies : new boolean[] {true, false}) {
				execute(style.id(), !dies);
				// Every prop is the show's (the stand-ins in the others' seats are the audience's), there is one condemned
				// figure, and when the props go the player sits down again.
				assertTrue(commands.matching("summon ").stream().filter(c -> !c.contains("\"ct_standin\"")).allMatch(c -> c.contains("\"ct_exec\"")),
					style + ": props tagged");
				assertEquals(1, commands.matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).count(),
					style + ": one stand-in");
				int removed = commands.firstTick("kill @e[tag=ct_exec]");
				assertTrue(removed >= 0, style + " removes its props");
				assertEquals(removed, commands.firstTick(sitsDown(p(3).id())), style + " seats the player again");
				assertEquals(dies ? 1 : 0, commands.matching("soul_fire_flame").size(), style + (dies ? " dies" : " survives"));
				// Spared: a totem pops out of them and bursts, and their name turns gold, with "spared!" over it.
				assertEquals(dies, commands.matching("totem_of_undying").isEmpty(), style + (dies ? " dies" : " survives"));
				assertEquals(dies ? 0 : 1, commands.matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(),
					style + ": one totem");
				assertEquals(dies ? 0 : 1, commands.matching("spared!").size(), style + ": spared");
				assertTrue(commands.stream().noneMatch(c -> c.contains("\n")), "one command per line");
				for (String command : commands) {
					Matcher m = named.matcher(command);
					if (m.find() && !m.group(1).equals(Execution.BONES_NAME)) {
						names.add(m.group(1));
					}
					assertFalse(command.contains("minecraft:armor_stand"), "every figure is a body model: " + command);
					// Nothing a show summons is a monster: those can't be summoned on Peaceful.
					Matcher summoned = Pattern.compile("summon minecraft:([a-z_]+)").matcher(command);
					while (summoned.find()) {
						assertTrue(PEACEFUL.contains(summoned.group(1)), "a show summons a " + summoned.group(1) + ": " + command);
					}
				}
				if (dies) {
					bringBack();
				}
			}
		}
		Path cem = Path.of("resourcepack", "clocktower-animations", "assets", "minecraft", "optifine", "cem");
		for (String name : names) {
			for (String model : List.of("player", "player_slim")) {
				Properties rules = new Properties();
				try (var in = Files.newBufferedReader(cem.resolve(model + ".properties"))) {
					rules.load(in);
				}
				String rule = rules.stringPropertyNames().stream().filter(k -> k.startsWith("name.") && rules.getProperty(k).equals(name)).findFirst()
					.orElseThrow(() -> new AssertionError("the pack has no clip for " + name + " in " + model + ".properties"));
				String number = rules.getProperty("models." + rule.substring(5));
				assertTrue(Files.exists(cem.resolve(model + number + ".jem")), model + number + ".jem for " + name);
			}
		}
		assertTrue(names.contains("Executioner.axe.dies") && names.contains(AxeExecution.BODY_AXE_DIES), names.toString());
		assertEquals(22 + 5 + 2 * ExecutionStyle.values().length + 1, names.size(),
			"two parts for each of the executioner's eleven jobs, five for the riflemen, two for the stand-in in each style, and the watchers' in the other seats: " + names);
		controller.handleAction(host, new Action.Execute(3, false, "catapult"));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no execution style \"catapult\""));
	}

	@Test
	void noRevivalShowWithAnimationsOffOrForSomeoneAlive() {
		controller.kill(host, chat.seat("Player2"));
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(false, null))));
		commands.clear();
		controller.revive(host, chat.seat("Player2"));
		ticks(Revival.REVIVE_END + 5);
		assertTrue(commands.matching("ct_revive").isEmpty(), "animations are off");

		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(true, null))));
		commands.clear();
		controller.revive(host, chat.seat("Player2"));
		assertTrue(commands.matching("ct_revive").isEmpty(), "they are alive already");
	}

	@Test
	void seatingEveryoneLeavesEveryoneWatchingARunningShow() {
		String uuid = p(2).id().toString();
		controller.execute(host, chat.seat("Player2"), false, "pyre");
		ticks(20);
		commands.clear();
		controller.handleAction(host, new Action.SeatEveryone());
		assertTrue(commands.seating(p(2).id()).isEmpty(), "not sat down in the middle of their own execution");
		assertFalse(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
			"and still a spectator");
		assertTrue(commands.seating(p(1).id()).isEmpty(), "nor is anyone who is watching it");
		ticks(Execution.END + 5);
		assertFalse(commands.seating(p(2).id()).isEmpty(), "when it ends, so are they");
		assertFalse(commands.seating(p(1).id()).isEmpty(), "and so is everyone else");
	}

	@Test
	void aSeatThatChangesHandsDuringAShowSeatsWhoeverHoldsItWhenItEnds() {
		int given = chat.seat("Player3");
		int emptied = chat.seat("Player4");
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(20);
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		controller.substitute(host, given, newcomer.id(), newcomer.name());
		controller.vacateSeat(host, emptied);
		commands.clear();
		ticks(Execution.END + 5);
		// When it is over, whoever holds a seat by then sits down in it, not the player the show took from it.
		assertEquals(List.of(sitsDown(newcomer.id()) + " @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + given + ",limit=1]"),
			commands.seating(newcomer.id()), "whoever took over seat 3 sits down in it");
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]"), commands.firstTick(sitsDown(newcomer.id())), "as the show is cleared away");
		assertEquals(List.of(), commands.matching("mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + emptied + ",limit=1]"),
			"and nobody is sat in seat 4, emptied meanwhile");
		for (int n = 3; n <= 4; n++) {
			assertEquals(List.of(), commands.seating(p(n).id()), "Player" + n + " is out of the game, and sits nowhere");
			assertTrue(commands.contains("execute as " + p(n).id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
				"but gets their game mode back: Player" + n);
		}
	}

	@Test
	void someoneWhoTakesAnEmptySeatDuringAShowIsInItAndSitsDownAtOnce() {
		int empty = chat.seat("Player5");
		controller.vacateSeat(host, empty);
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(20);
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		commands.clear();
		controller.claimSeat(newcomer, empty);
		assertFalse(commands.seating(newcomer.id()).isEmpty(), "sat down at once");
		assertTrue(chat.lastState(newcomer.id()).watching(), "in the show, as everyone in the circle is");
		ticks(Execution.END + 5);
		assertFalse(chat.lastState(newcomer.id()).watching(), "told again when it is over");
		assertTrue(commands.matching("execute as " + newcomer.id() + " unless entity @s[gamemode=spectator] run gamemode spectator").isEmpty(),
			"never made a spectator");
	}

	@Test
	void everyoneWatchesAShowAsASpectatorWithAStandInInTheirSeat() {
		String watcher = p(1).id().toString();
		commands.clear();
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(2);
		// Everyone but the condemned: spectator mode, lifted up behind their own seat, and their game mode remembered.
		assertTrue(commands.contains("execute as " + watcher + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
		assertTrue(commands.contains("execute as " + watcher + " if entity @s[gamemode=adventure,tag=!ct_gm_adventure] run tag @s add ct_gm_adventure"));
		String put = "execute as " + watcher + " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] "
			+ "in minecraft:overworld anchored eyes run tp @s ";
		assertEquals(1, commands.matching(put).size(), "turned to the show from their eyes, not their feet");
		// Everyone sees the show from the same place: its camera. (The mod doesn't draw them to each other there.)
		String condemned = "execute as " + p(2).id() + put.substring(("execute as " + watcher).length());
		assertEquals(commands.matching(put).getFirst().substring(put.length()), commands.matching(condemned).getFirst().substring(condemned.length()));
		// A stand-in with their skin sits in each of their seats; the condemned's seat is empty (their figure is at the centre).
		for (int seat : new int[] {1, 3, 4, 5}) {
			String summon = commands.matching("\"ct_standin_s" + seat + "\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
			assertTrue(summon.contains("profile:{name:\"Player" + seat + "\"}"), summon);
			assertTrue(commands.contains("ride @e[tag=ct_standin_s" + seat + ",tag=!ct_leaving,limit=1] mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat + ",limit=1]"));
		}
		assertTrue(commands.matching("\"ct_standin_s2\"").isEmpty(), "not in the seat of the one it is about");

		commands.clear();
		ticks(Execution.END + CircleStage.UNSEEN + Show.GONE_AFTER);
		// When it is over everyone sits down again at once. The others see them a moment later, in their own game mode, as
		// their stand-in goes (without a death scene): players hear only then where the others are.
		int over = commands.firstTick("kill @e[tag=ct_exec]");
		assertEquals(over, commands.firstTick(sitsDown(p(1).id())));
		assertEquals(over + CircleStage.UNSEEN, commands.firstTick("execute as " + watcher + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertEquals(over + CircleStage.UNSEEN, commands.firstTick(whisked("ct_standin_s1")));
		assertTrue(commands.contains(gone("ct_standin_s1")));
	}

	@Test
	void whoeverIsInAShowIsToldSoForTheShowsLens() {
		// The mod on a player's computer shows a show through the lens it was staged for: it has to know they are in one.
		assertFalse(chat.lastState(p(1).id()).watching());
		controller.execute(host, chat.seat("Player2"), false, "axe");
		ticks(2);
		assertTrue(chat.lastState(p(1).id()).watching(), "one of its audience");
		assertTrue(chat.lastState(p(2).id()).watching(), "the one it is about");
		assertFalse(chat.lastState(host.id()).watching(), "the Storyteller watches as they like");
		ticks(Execution.END + 5);
		assertFalse(chat.lastState(p(1).id()).watching(), "told again when it is over");
		assertFalse(chat.lastState(p(2).id()).watching());
	}

	@Test
	void theEndOfTheGameIsWatchedFromOnesOwnSeatAndTheShowTurnsEveryoneToWhatHappens() {
		controller.declareWinner(host, "good", null);
		ticks(3);
		String forAShow = " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] ";
		// Each watches from their own seat: a little in front of the middle of it (their own token is over and behind
		// them), looking over the book. Seat 1 of 5 is north of the middle, three blocks out.
		String put = "execute as " + p(1).id() + forAShow + "in minecraft:overworld anchored eyes run tp @s ";
		String placed = commands.matching(put).getFirst();
		assertTrue(placed.endsWith(" facing 0.5 " + CircleStage.num(64 + Ending.AUDIENCE_LOOKS_AT) + " 0.5"), placed);
		String[] at = placed.substring(put.length(), placed.indexOf(" facing ")).split(" ");
		assertEquals(0.5, Double.parseDouble(at[0]), 0.01, placed);
		assertEquals(64 + Ending.OWN_SEAT_EYE - Show.EYE, Double.parseDouble(at[1]), 0.01, placed);
		assertEquals(0.5 - 3 + Ending.OWN_SEAT_BEFORE, Double.parseDouble(at[2]), 0.01, placed);
		assertTrue(chat.lastState(p(1).id()).watching(), "through the show's lens until the game is closed");

		// A reveal: everyone else is turned to the seat from wherever they are (they are free to fly round: not moved).
		ticks(Ending.tokensSettled(5));
		commands.clear();
		controller.handleAction(host, new Action.RevealCharacter(4));
		ticks(12);
		String turned = "execute as " + p(1).id() + forAShow + "at @s anchored eyes run tp @s ~ ~ ~ facing ";
		assertEquals(1, commands.matching(turned).size(), "turned to the seat, not moved");
		assertTrue(commands.matching("execute as " + p(4).id() + forAShow + "at @s anchored eyes run tp @s ~ ~ ~ facing ").isEmpty());
		// Its own player couldn't see it from their place (it is over and before them): they see it from across the
		// circle, and are then put before their own figure, clear of it.
		String own = "execute as " + p(4).id() + forAShow + "in minecraft:overworld anchored eyes run tp @s ";
		assertEquals(1, commands.matching(own).size(), "their own reveal, from across the circle");
		ticks(Ending.REVEAL_TICKS);
		assertEquals(2, commands.matching(own).size(), "and back to their own place");
		String back = commands.matching(own).getLast();
		String[] where = back.substring(own.length(), back.indexOf(" facing ")).split(" ");
		double fromMiddle = 3 - Ending.REVEAL_OUT - Ending.OWN_FIGURE_BEFORE;
		double angle = 2 * Math.PI * 3 / 5;
		assertEquals(0.5 + Math.sin(angle) * fromMiddle, Double.parseDouble(where[0]), 0.01, back);
		assertEquals(0.5 - Math.cos(angle) * fromMiddle, Double.parseDouble(where[2]), 0.01, back);

		// The result: everyone looks up at it, and back down when the rockets have burst.
		commands.clear();
		controller.handleAction(host, new Action.ShowResult());
		ticks(6);
		assertTrue(commands.contains(turned + "0.5 " + CircleStage.num(64 + Ending.RESULT_LOOKS_AT) + " 0.5"), "up at the winner's name");
		ticks(Ending.RESULT_TICKS);
		assertTrue(commands.contains(turned + "0.5 " + CircleStage.num(64 + Ending.AUDIENCE_LOOKS_AT) + " 0.5"), "and back at the circle");
	}

	@Test
	void theEndOfTheGameOpensTheGrimoireAsTheAppDoes() {
		controller.declareWinner(host, "good", null);
		ticks(3);
		// Everyone is a spectator with a stand-in in their seat, and is told the game is over. Not who won: that is the
		// Storyteller's to show, as in the app.
		for (int seat = 1; seat <= 5; seat++) {
			assertFalse(commands.matching("\"ct_standin_s" + seat + "\"").isEmpty(), "seat " + seat);
			assertTrue(commands.contains("execute as " + p(seat).id() + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
			assertTrue(commands.contains("execute as " + p(seat).id() + " run title @s title {text:\"Grimoire reveal\",color:\"gold\",bold:true}"));
		}
		assertTrue(commands.contains("execute as " + host.id() + " run title @s title {text:\"Grimoire reveal\",color:\"gold\",bold:true}"));
		assertTrue(commands.matching("GOOD").isEmpty() && commands.matching("HAS WON").isEmpty(), "who won isn't shown yet");

		// The grimoire itself comes up out of the floor in the middle: a book, shut, standing on its spine (each half
		// its pages, its cover and two gold corners). It falls open, and there is writing in it.
		ticks(Ending.BOOK_OPENS - 3);
		List<String> book = commands.matching("\"" + GrimoireBook.BOOK + "\"").stream().filter(c -> c.contains("summon minecraft:block_display")).toList();
		assertEquals(9, book.size(), "two halves of four pieces, and the spine");
		assertTrue(book.stream().allMatch(c -> c.contains("\"ct_ending\"")), "it goes with the rest when the game is closed");
		String pages = book.stream().filter(c -> c.contains("\"ct_book_e_pages\"")).findFirst().orElseThrow();
		assertTrue(pages.contains("left_rotation:[0f,0f,0.70711f,0.70711f]"), "shut: its halves stand upright. " + pages);
		assertTrue(commands.matching("font:\"minecraft:alt\"").isEmpty(), "nothing can be read in a shut book");
		ticks(GrimoireBook.BOOK_OPEN_TICKS + 2);
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_e_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,0.00000f,1.00000f]")), "open: its east half lies flat");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_w_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,1.00000f,0.00000f]")), "and its west half, the other way");
		assertEquals(2, commands.matching("font:\"minecraft:alt\"").size(), "a page of writing on each side");

		// Out of it flies a token for every seat, to its place over the seat, face down, with its player's name under
		// it when it gets there (the stand-in in the seat shows no name): its face, the mark on its back, and the name.
		ticks(Ending.tokensSettled(5) - Ending.BOOK_OPENS - GrimoireBook.BOOK_OPEN_TICKS);
		for (int seat = 1; seat <= 5; seat++) {
			List<String> token = commands.matching("\"ct_ending_s" + seat + "_token\"").stream().filter(c -> c.contains("summon minecraft:text_display")).toList();
			assertEquals(2, token.size(), "seat " + seat);
			assertTrue(token.stream().allMatch(c -> c.contains(" " + CircleStage.num(64 + GrimoireBook.BOOK_HEIGHT + 0.35) + " ")), "it comes out of the book: " + token);
			String flies = "execute as @e[tag=ct_ending_s" + seat + "_token] run tp @s ";
			assertTrue(commands.stream().anyMatch(c -> c.startsWith(flies) && c.contains(" " + CircleStage.num(64 + Ending.TOKEN_HEIGHT) + " ")), "and flies to its seat");
			assertTrue(token.stream().allMatch(c -> c.contains("font:\"" + Tokens.FONT + "\"")), token.toString());
			int at = seat;
			assertTrue(token.stream().anyMatch(c -> c.contains("\"ct_ending_s" + at + "_face\"") && c.contains("text:\"" + Tokens.face().text() + "\"")),
				"a token's face");
			assertTrue(token.stream().anyMatch(c -> c.contains("\"ct_ending_s" + at + "_icon\"") && c.contains("text:\"" + Tokens.mark().text() + "\"")),
				"the mark of a token's back");
			String name = commands.matching("\"ct_ending_s" + seat + "_name\"").getFirst();
			assertTrue(name.contains("text:{text:\"Player" + seat + "\",color:\"white\"}"), name);
		}
		assertTrue(commands.matching("\"ct_ending_banner\"").isEmpty());
		assertTrue(commands.seating(p(1).id()).isEmpty(), "they stay spectators for the reveals");

		// Every picture of a token is moved by what was measured of it, times the token's size: its drawing is dead
		// centre on the token's spot at any size. So a token swells about its own middle, and what is on it stays in
		// the middle of it.
		double[] face = box(commands.stream().filter(c -> c.startsWith("execute as @e[tag=ct_ending_s1_face] run data merge entity @s "
			+ "{start_interpolation:0,interpolation_duration:" + (Ending.TOKEN_FLIGHT - 1) + ",")).findFirst().orElseThrow());
		assertEquals(Ending.TOKEN_SIZE, face[3], 1e-9);
		assertEquals(Ending.TOKEN_SIZE, face[4], 1e-9);
		assertEquals(Tokens.face().x() * Ending.TOKEN_SIZE, face[0], 1e-4);
		assertEquals(Tokens.face().y() * Ending.TOKEN_SIZE, face[1], 1e-4);
		assertEquals(0, face[2], 1e-9);
		double[] mark = box(commands.stream().filter(c -> c.startsWith("execute as @e[tag=ct_ending_s1_icon] run data merge entity @s "
			+ "{start_interpolation:0,interpolation_duration:" + (Ending.TOKEN_FLIGHT - 1) + ",")).findFirst().orElseThrow());
		assertEquals(Tokens.mark().x() * Ending.TOKEN_SIZE, mark[0], 1e-4);
		assertEquals(Tokens.mark().y() * Ending.TOKEN_SIZE, mark[1], 1e-4);
		assertTrue(mark[2] > 0, "what is on a token's face is drawn just in front of it, never in it");

		// The Storyteller shows the result: across everyone's screen, and over the circle.
		commands.clear();
		controller.handleAction(host, new Action.ShowResult());
		ticks(3);
		// As the app writes it over its table: the side in great letters of its colour, and "HAS WON!" under it.
		for (int seat = 1; seat <= 5; seat++) {
			assertTrue(commands.contains("execute as " + p(seat).id() + " run title @s title {text:\"GOOD\",color:\"#3C96FF\",bold:true}"));
			assertTrue(commands.contains("execute as " + p(seat).id() + " run title @s subtitle {text:\"HAS WON!\",color:\"white\"}"));
		}
		assertTrue(commands.contains("execute as " + host.id() + " run title @s title {text:\"GOOD\",color:\"#3C96FF\",bold:true}"));
		String banner = commands.matching("\"ct_ending_banner_side\"").getFirst();
		assertTrue(banner.contains("summon minecraft:text_display") && banner.contains("text:{text:\"GOOD\",color:\"#3C96FF\",bold:true}"), banner);
		assertTrue(commands.matching("\"ct_ending_banner_won\"").getFirst().contains("text:{text:\"HAS WON!\",color:\"white\",bold:true}"));
		assertTrue(banner.contains(" " + CircleStage.num(64 + GrimoireBook.BOOK_HEIGHT + 0.4) + " "), "it comes up out of the book: " + banner);
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_banner] run tp @s ")
			&& c.contains(" " + CircleStage.num(64 + Ending.BANNER_HEIGHT) + " ")), "and rises over the circle");
		ticks(Ending.RESULT_TICKS);
		assertEquals(Ending.ROCKETS, commands.matching("playsound minecraft:entity.firework_rocket.launch").size(), "rockets go up all round");
		assertEquals(Ending.ROCKETS, commands.matching("particle minecraft:scrape ").size(), "and burst in good's colours");
		assertTrue(commands.matching("smooth_red_sandstone").isEmpty(), "the book's pages only turn red for evil");
		assertTrue(commands.matching("Health:").isEmpty(), "nobody has been revealed: nobody takes it yet");

		// A reveal: Player4 is the Imp, the Demon. A white light comes down on the seat; the token turns over; the
		// stand-in makes room for the player's figure, on its feet in front of the seat. The animation pack picks the
		// figure's emote by its name (the character's), and its side's flourish by its health (an evil figure has less).
		commands.clear();
		controller.handleAction(host, new Action.RevealCharacter(4));
		ticks(Ending.REVEAL_TICKS + 2);
		assertEquals(1, commands.matching("minecraft:white_stained_glass").size());
		String figure = commands.matching("\"ct_ending_s4_figure\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
		assertTrue(figure.contains("CustomName:\"ct.body.reveal.imp\""), figure);
		assertTrue(figure.contains("profile:{name:\"Player4\"}"), figure);
		// Its health says more now that everyone knows who won: evil, and it lost.
		assertEquals(8, Ending.health(false, false, false));
		assertTrue(figure.contains("Health:8f"), figure);
		assertTrue(commands.contains(whisked("ct_standin_s4")), "the stand-in makes room for it");
		String turned = "execute as @e[tag=ct_ending_s4_icon] run data merge entity @s {text:{text:\"";
		assertTrue(commands.stream().anyMatch(c -> c.startsWith(turned + Tokens.icon("imp", "demon", "n").text() + "\"")), "face up: the character's icon");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_s4_face] run data merge entity @s {text:{text:\""
			+ Tokens.face().text() + "\",font:\"" + Tokens.FONT + "\",color:\"white\"}")), "and its face its own colour again");
		// The character's own sounds, on the emote's beats; then its side: a red light, the icon and the name in red,
		// the figure glowing red; and the Demon gets the loudest entrance.
		assertFalse(commands.matching("playsound minecraft:entity.witch.celebrate").isEmpty(), "the Imp's own sound");
		assertTrue(figure.contains("equipment:{mainhand:{id:\"minecraft:trident\",count:1}}"), "and what it holds: " + figure);
		assertEquals(1, commands.matching("minecraft:red_stained_glass").size(), "Player4 is the Imp: evil");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith(turned + Tokens.icon("imp", "demon", "e").text() + "\"")), "the icon in its side's colours");
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_name] run data merge entity @s {text:{text:\"\",extra:[{text:\"Imp\",color:\"red\"},"
			+ "{text:\"\\n\"},{text:\"Player4\",color:\"white\"}]}}"), "the character's name over the player's");
		assertTrue(commands.contains("team join ct_evil @e[tag=ct_ending_s4_figure]"));
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_figure] run data merge entity @s {Glowing:1b}"));
		assertFalse(commands.matching("entity.ender_dragon.growl").isEmpty(), "the Demon gets the loudest entrance");
		// Before all that the book turned a page and sent a spark to the token, to a roll of drums; the Demon arrives in
		// rings of fire, and every other token shudders; a red plate spreads under it; and its token, a loser's, sinks
		// and goes dull.
		assertEquals(1, commands.matching("playsound minecraft:item.book.page_turn").size());
		assertEquals(5, commands.matching("playsound minecraft:block.note_block.snare").size());
		assertEquals(16, commands.matching("particle minecraft:soul_fire_flame ").stream().filter(c -> c.contains(" 0.03 0.03 0.03 ")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_seat_token,tag=!ct_ending_s4] at @s run tp @s ~ ~-0.12 ~"));
		assertEquals(2, commands.matching("\"ct_ending_s4_plate\"").stream().filter(c -> c.contains("minecraft:red_concrete")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_token] at @s run tp @s ~ ~" + CircleStage.num(-Ending.TOKEN_LOST_DOWN) + " ~"));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_s4_face] run data merge entity @s {text:{text:\""
			+ Tokens.face().text() + "\",font:\"" + Tokens.FONT + "\",color:\"#")), "dull");
		// Both lights have gone back up: the white one as the figure starts to act, so that it is seen plainly.
		int lifts = commands.indexOf(commands.matching("execute as @e[tag=ct_ending_s4_beam] at @s run tp @s ~ ~12").getFirst());
		int acts = commands.indexOf(commands.matching("playsound minecraft:entity.blaze.ambient").getFirst());
		assertTrue(lifts < acts, "the white light lifts before the emote's first beat");
		assertTrue(commands.contains("kill @e[tag=ct_ending_s4_beam]"));
		assertTrue(commands.contains("kill @e[tag=ct_ending_s4_side]"));

		// A good one: Player1 is the Empath.
		commands.clear();
		controller.handleAction(host, new Action.RevealCharacter(1));
		ticks(Ending.REVEAL_TICKS + 2);
		String good = commands.matching("\"ct_ending_s1_figure\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
		assertTrue(good.contains("CustomName:\"ct.body.reveal.empath\"") && good.contains("Health:19f"), "good, and it won: " + good);
		assertEquals(2, commands.matching("\"ct_ending_s1_plate\"").stream().filter(c -> c.contains("minecraft:light_blue_concrete")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s1_token] at @s run tp @s ~ ~" + CircleStage.num(Ending.TOKEN_WON_UP) + " ~"), "a winner's token rises");
		assertEquals(1, commands.matching("minecraft:light_blue_stained_glass").size(), "Player1 is the Empath: good");
		assertTrue(commands.contains("team join ct_good @e[tag=ct_ending_s1_figure]"));
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_ending_s1_name") && c.contains("{text:\"Empath\",color:\"aqua\"}")));
		controller.handleAction(host, new Action.RevealCharacter(1));
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// The remaining players, one after another round the circle: each one's light comes down as the one before
		// finishes acting, so every emote has its moment.
		commands.clear();
		controller.handleAction(host, new Action.RevealAll());
		ticks(2 * Ending.REVEAL_EVERY + Ending.REVEAL_TICKS + 2);
		List<String> lights = commands.matching("minecraft:white_stained_glass");
		assertEquals(3, lights.size(), "seats 2, 3 and 5");
		assertTrue(lights.get(0).contains("ct_ending_s2_beam") && lights.get(1).contains("ct_ending_s3_beam") && lights.get(2).contains("ct_ending_s5_beam"),
			lights.toString());
		assertTrue(Ending.REVEAL_EVERY + Ending.EMOTE_FROM >= Ending.EMOTE_TO, "the next figure starts to act when this one's emote has ended");
		controller.handleAction(host, new Action.RevealAll());
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// The curtain call: everyone has been shown, and who won, so when the last of them has had its moment they all
		// bow (their health says so to the pack: three less), rockets burst all round at once, and the book shuts.
		assertTrue(commands.matching("Health:16f").isEmpty() && commands.matching("Health:5f").isEmpty(), "not before the last one has taken the result");
		commands.clear();
		ticks(Ending.CURTAIN_OVER - Ending.REVEAL_TICKS);
		assertEquals(16, Ending.health(true, true, true));
		assertEquals(5, Ending.health(false, false, true));
		for (int seat : new int[] {1, 3, 5}) {
			assertTrue(commands.contains("execute as @e[tag=ct_ending_s" + seat + "_figure] run data merge entity @s {Health:16f}"), "seat " + seat);
		}
		// Player2 is the Minion, Player4 the Demon.
		for (int seat : new int[] {2, 4}) {
			assertTrue(commands.contains("execute as @e[tag=ct_ending_s" + seat + "_figure] run data merge entity @s {Health:5f}"), "seat " + seat);
		}
		assertEquals(Ending.CURTAIN_ROCKETS, commands.matching("playsound minecraft:entity.firework_rocket.launch").size());
		assertTrue(commands.contains("kill @e[tag=ct_book_open]"), "what was written goes as it shuts");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_e_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,0.70711f,0.70711f]")), "the book is shut again");
		commands.clear();
		ticks(200);
		assertTrue(commands.matching("Health:").isEmpty() && commands.matching("firework_rocket").isEmpty(), "once");
		// Shut, the book goes back into the floor it came out of: nothing stands between anyone and the figures across.
		assertTrue(commands.contains("execute as @e[tag=ct_book] at @s run tp @s ~ ~"
			+ CircleStage.num(-(GrimoireBook.BOOK_HEIGHT + GrimoireBook.BOOK_WIDE + 0.4)) + " ~"), "the book sinks away");

		// Closing the game: everything goes (the figures without toppling over), and everyone has their game mode back.
		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("kill @e[tag=clocktower]"));
		assertTrue(commands.contains("execute as @e[type=minecraft:mannequin,tag=clocktower] run tag @s add ct_gone"));
		controller.tick();
		assertTrue(commands.contains("kill @e[tag=ct_gone]"), "they die out of sight, a tick later");
		assertTrue(commands.contains("execute as " + p(1).id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
	}

	/** Whether the grimoires show this seat's character: its token has turned over in them. */
	private boolean turnedOver(int seatId) {
		return chat.lastState(p(1).id()).seats().stream().filter(seat -> seat.id() == seatId).findFirst().orElseThrow().revealed() != null;
	}

	@Test
	void whoWonAndARevealShownAsTheGameEndsWaitForTheBookAndTheToken() {
		// In the moment the game ends, the Storyteller shows that evil won and turns Player4's token over: the book has yet
		// to come up, and the token to fly out of it.
		controller.declareWinner(host, "evil", null);
		int ended = commands.now();
		controller.handleAction(host, new Action.ShowResult());
		controller.handleAction(host, new Action.RevealCharacter(4));
		int turned = -1;
		while (commands.now() < ended + Ending.tokensSettled(5) + Ending.REVEAL_TICKS) {
			ticks(1);
			if (turned < 0 && turnedOver(4)) {
				turned = commands.now();
			}
		}
		// Who won rises out of the book once it lies open, and is across everyone's screen with it; the pages turn red.
		int open = ended + Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS;
		String red = "execute as @e[tag=ct_book_e_pages] run data merge entity @s {block_state:\"minecraft:smooth_red_sandstone\"}";
		assertTrue(commands.indexOf(red) > commands.indexOf(commands.summons("ct_book_e_pages").getFirst()), "the pages turn red once there is a book");
		assertEquals(open, commands.firstTick(red), "as it lies open");
		assertEquals(open, commands.firstTick("\"ct_ending_banner_side\""), "the winner rises out of the open book");
		assertEquals(open, commands.firstTick("execute as " + p(1).id() + " run title @s title {text:\"EVIL\""), "and is across the screens with it");
		// Player4 is shown once their token lies over their seat (their name is under it as it gets there): the light
		// comes down, and the figure gets up under it.
		int there = commands.firstTick("\"ct_ending_s4_name\"");
		assertTrue(commands.firstTick("\"ct_ending_s4_beam\"") >= there, "the light comes down once the token is there");
		int lands = commands.firstTick("\"ct_ending_s4_figure\"");
		assertTrue(lands > there, "and the figure gets up");
		// The token turns face up once it is out of the book, and stays so: the character's icon, then in its side's colours.
		String picture = "execute as @e[tag=ct_ending_s4_icon] run data merge entity @s {text:{text:\"";
		List<String> pictures = commands.matching(picture);
		assertTrue(commands.indexOf(pictures.getFirst()) > commands.indexOf(commands.summons("ct_ending_s4_icon").getFirst()), "face up once it is out");
		assertTrue(pictures.getFirst().startsWith(picture + Tokens.icon("imp", "demon", "n").text() + "\""), pictures.getFirst());
		assertTrue(pictures.getLast().startsWith(picture + Tokens.icon("imp", "demon", "e").text() + "\""), pictures.getLast());
		// In the grimoires it turns over as its light lands.
		assertEquals(lands, turned, "the grimoires turn it as the figure gets up at the seat");
	}

	@Test
	void whoWonIsInTheChatAndTheGrimoiresOnceItRisesOutOfTheOpenBook() {
		controller.declareWinner(host, "evil", null);
		controller.handleAction(host, new Action.ShowResult());
		assertTrue(chat.lastState(host.id()).result().announced(), "the Storyteller's own grimoire says so at the click");
		ticks(Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS - 1);
		assertFalse(chat.received(p(1).id(), "The Evil team has won!"), "nobody reads it before it is shown");
		assertNull(chat.lastState(p(1).id()).result(), "nor in the middle of their table");
		// Someone who starts to watch just before it is shown hears it with everyone.
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		controller.watch(passerby);
		ticks(1);
		assertEquals(commands.now(), commands.firstTick("execute as " + p(1).id() + " run title @s title {text:\"EVIL\""), "it is across the screens");
		for (Actor who : List.of(p(1), p(5), host, passerby)) {
			assertEquals("The Evil team has won!", chat.texts(who.id(), Line.Kind.PUBLIC).getLast(), who.name());
		}
		assertEquals(Team.EVIL, chat.lastState(p(1).id()).result().team());
	}

	@Test
	void aGameClosedBeforeTheBookLiesOpenTellsWhoWonAtOnce() {
		controller.declareWinner(host, "evil", null);
		controller.handleAction(host, new Action.ShowResult());
		ticks(10);
		controller.endGame(host);
		ticks(Ending.BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS);
		assertEquals(1, chat.texts(p(1).id(), Line.Kind.PUBLIC).stream().filter("The Evil team has won!"::equals).count());
	}

	@Test
	void remainingPlayersShownAsTheGameEndsBeginOnceEveryTokenIsOut() {
		controller.declareWinner(host, "good", null);
		int ended = commands.now();
		controller.handleAction(host, new Action.RevealAll());
		ticks(Ending.tokensSettled(5) + 4 * Ending.REVEAL_EVERY + Ending.REVEAL_LAND);
		// One after another round the circle, from the moment the last token lies over its seat.
		for (int seat = 1; seat <= 5; seat++) {
			assertEquals(ended + Ending.tokensSettled(5) + (seat - 1) * Ending.REVEAL_EVERY, commands.firstTick("\"ct_ending_s" + seat + "_beam\""), "seat " + seat);
			assertTrue(turnedOver(seat), "seat " + seat);
		}
	}

	@Test
	void whoeverIsClickedBeforeTheTokensAreOutIsShownInTheOrderOfTheClicksAndTheRemainingPlayersAfterThem() {
		controller.declareWinner(host, "good", null);
		int ended = commands.now();
		controller.handleAction(host, new Action.RevealCharacter(4));
		controller.handleAction(host, new Action.RevealCharacter(1));
		controller.handleAction(host, new Action.RevealAll());
		ticks(Ending.tokensSettled(5) + 4 * Ending.REVEAL_EVERY + Ending.REVEAL_LAND);
		// Player4 once every token is out of the book that has to be; then each when the one before has had their moment.
		int first = commands.firstTick("\"ct_ending_s4_beam\"");
		assertEquals(ended + Ending.tokensSettled(4), first, "Player4's token lies over their seat");
		int after = 0;
		for (int seat : new int[] {4, 1, 2, 3, 5}) {
			assertEquals(first + after * Ending.REVEAL_EVERY, commands.firstTick("\"ct_ending_s" + seat + "_beam\""), "seat " + seat);
			assertTrue(turnedOver(seat), "seat " + seat);
			after++;
		}
	}

	@Test
	void whoWonAndARevealShownOnceTheTokensAreOutBeginAtOnce() {
		controller.declareWinner(host, "evil", null);
		ticks(Ending.tokensSettled(5));
		int clicked = commands.now();
		controller.handleAction(host, new Action.ShowResult());
		controller.handleAction(host, new Action.RevealCharacter(4));
		int turned = -1;
		while (commands.now() < clicked + Ending.REVEAL_LAND) {
			ticks(1);
			if (turned < 0 && turnedOver(4)) {
				turned = commands.now();
			}
		}
		assertEquals(clicked, commands.firstTick("execute as " + p(1).id() + " run title @s title {text:\"EVIL\""), "across the screens at once");
		assertEquals(clicked + 1, commands.firstTick("\"ct_ending_banner_side\""), "over the circle in the next tick");
		assertEquals(clicked + 1, commands.firstTick("execute as @e[tag=ct_book_e_pages] run data merge entity @s {block_state:\"minecraft:smooth_red_sandstone\"}"));
		assertEquals(clicked + 1, commands.firstTick("\"ct_ending_s4_beam\""), "the light comes down on Player4's seat in the next tick");
		assertEquals(clicked + Ending.REVEAL_LAND, commands.firstTick("\"ct_ending_s4_figure\""), "and lands there half a second after the click");
		assertEquals(clicked + Ending.REVEAL_LAND, turned, "as the token turns over in the grimoires");
	}

	@Test
	void aRevealedCharactersNameAndClip() {
		// A long name is written on two lines under its token, broken at the space nearest its middle.
		assertEquals("Washerwoman", Ending.twoLines("Washerwoman"));
		assertEquals("Drunk (Chef)", Ending.twoLines("Drunk (Chef)"));
		assertEquals("Fortune\\nTeller", Ending.twoLines("Fortune Teller"));
		assertEquals("Lord of\\nTyphon", Ending.twoLines("Lord of Typhon"));
		assertEquals("Drunk (Fortune\\nTeller)", Ending.twoLines("Drunk (Fortune Teller)"));
		assertEquals("Mathematicians", Ending.twoLines("Mathematicians"), "one word stays whole");
		// A character acts itself out; one the mod has no emote for (a homebrew script's) acts as its type does.
		assertEquals("ct.body.reveal.imp", Ending.revealClip("imp", "demon"));
		assertEquals("ct.body.reveal._minion", Ending.revealClip("somebodys_homebrew", "minion"));
		assertEquals("ct.body.reveal._townsfolk", Ending.revealClip("somebodys_homebrew", "fabled"));
		assertTrue(Ending.EVIL_HEALTH < Ending.EVIL_BELOW_HEALTH && Ending.EVIL_BELOW_HEALTH < 20, "a figure's full health is 20");
	}

	@Test
	void endingTheGameDuringAShowGivesTheGameModeBack() {
		String uuid = p(2).id().toString();
		controller.execute(host, chat.seat("Player2"), false, "pyre");
		ticks(20);
		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertTrue(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run tag @s remove ct_gm_adventure"));
		assertTrue(commands.contains("kill @e[tag=clocktower]"), "the stand-in and the props go with the circle");
		commands.clear();
		ticks(Execution.END + 5);
		// Only the figures whisked out of sight are finished off; the rest of the show is dropped.
		assertTrue(commands.stream().allMatch(c -> c.contains("ct_gone")), "the rest of the show is dropped: " + commands);
	}

	@Test
	void someoneWhoComesBackAfterAShowGetsTheirGameModeBackAtOnce() {
		String restore = "execute as " + p(2).id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s";
		controller.execute(host, chat.seat("Player2"), false, "anvil");
		ticks(20);
		commands.clear();
		controller.playerJoined(p(2).id(), "Player2");
		assertFalse(commands.contains(restore), "back in the middle of their own show: they keep watching it");
		ticks(Execution.END + 5);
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
		controller.handleAction(host, new Action.SeatEveryone());
		int restore = commands.indexOf("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s");
		assertTrue(restore >= 0 && restore < commands.indexOf("execute as " + uuid + " unless entity @s[tag=ct_seated] run ride @s mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s1,limit=1]"));
	}
}
