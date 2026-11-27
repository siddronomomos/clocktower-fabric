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

	/** What a show may summon: displays, body models and the crows' parrots. Never a monster. */
	private static final java.util.Set<String> PEACEFUL = java.util.Set.of("mannequin", "item_display", "block_display", "text_display",
		"parrot", "lightning_bolt", "cushion", "falling_block");

	private List<String> matching(String text) {
		return commands.stream().filter(c -> c.contains(text)).toList();
	}

	@Test
	void thePlayerWatchesTheirOwnExecutionAsASpectatorAndGetsTheirGameModeBack() {
		String uuid = p(2).id().toString();
		controller.execute(host, "Player2", true, "anvil");
		ticks(1);
		// The voting clock lies at the centre, where the execution happens: it is out of sight until the show is over.
		List<String> clock = List.of("ct_hand", "ct_hour", "ct_hub", "ct_centre");
		for (String part : clock) {
			assertTrue(commands.contains("execute as @e[tag=" + part + "] run data merge entity @s {view_range:0f}"), part);
		}
		// Whatever mode they were in is remembered with a tag before they become a spectator...
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(commands.contains("execute as " + uuid + " if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode));
		}
		int spectator = commands.indexOf("execute as " + uuid + " unless entity @s[gamemode=spectator] run gamemode spectator @s");
		assertTrue(spectator > commands.indexOf("execute as " + uuid + " if entity @s[gamemode=adventure,tag=!ct_gm_adventure] run tag @s add ct_gm_adventure"));
		// ...and they are put where they can see it, looking at it from their eyes (a "facing" from their feet would aim
		// them 1.62 blocks over it).
		assertEquals("execute as " + uuid + " in minecraft:overworld anchored eyes run tp @s 3.9 66.4 3.9 facing 0.5 65 0.5", commands.get(spectator + 1));

		ticks(Shows.END + 5);
		int cleared = commands.indexOf("kill @e[tag=ct_exec]");
		List<String> after = commands.subList(cleared, commands.size());
		for (String mode : List.of("survival", "adventure", "creative")) {
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run gamemode " + mode + " @s"));
			assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_" + mode + "] run tag @s remove ct_gm_" + mode));
		}
		assertTrue(after.indexOf("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s")
			< after.indexOf("ride " + uuid + " mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"), "then they sit down again");
		for (String part : clock) {
			assertTrue(after.contains("execute as @e[tag=" + part + "] run data merge entity @s {view_range:1f}"), part + " is back");
		}
	}

	@Test
	void judgementSwapsTheBodyAndItsBonesBySizeAndMovesNeither() {
		controller.execute(host, "Player2", true, "judgement");
		if (chat.lastState(host.id()).has("warning")) {
			controller.confirm(host, chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt());
		}
		ticks(Shows.END + 5);
		// The bones wait inside the body, too small to see; each flash swaps their sizes. Nothing is whisked off and
		// back: a body moved far away and back streaks through the light, its cape flying out as if it fell.
		String bones = matching("\"ct_bones\"").getFirst();
		assertTrue(bones.contains("attributes:[{id:\"minecraft:scale\",base:0.07d}]"), bones);
		List<String> sizes = matching("minecraft:scale base set");
		assertEquals(List.of("attribute @e[tag=ct_condemned,limit=1] minecraft:scale base set 0.07",
			"attribute @e[tag=ct_bones,limit=1] minecraft:scale base set 1",
			"attribute @e[tag=ct_condemned,limit=1] minecraft:scale base set 1",
			"attribute @e[tag=ct_bones,limit=1] minecraft:scale base set 0.07"), sizes.subList(0, 4));
		assertEquals(10, sizes.size(), "five flashes");
		assertTrue(commands.stream().noneMatch(c -> c.contains("tp @e[tag=ct_condemned,limit=1] ")), "the body isn't moved away and back");
		// Then it is whisked off out of sight and gone, with no death scene in the light.
		int whisked = commands.indexOf("execute as @e[tag=ct_condemned] at @s run tp @s ~ ~300 ~");
		assertTrue(whisked > commands.lastIndexOf(sizes.getLast()) && commands.indexOf("kill @e[tag=ct_condemned]") > whisked);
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
		String standIn = matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).findFirst().orElseThrow();
		assertTrue(standIn.contains("pose:\"swimming\""), "laid on the plank: " + standIn);
		// Their neck is held in the lunette: a board round it, their head through it (not in a barrel).
		assertEquals(0, matching("minecraft:barrel").size());
		assertEquals(1, matching("\"ct_lunette\"").stream().filter(c -> c.contains("summon minecraft:block_display")).count(), "its top bar");
		// Its name is the clip in which it loses its head; the name isn't shown (the player's own is, on a label).
		assertTrue(standIn.contains("CustomName:\"" + Shows.BODY_GUILLOTINE_DIES + "\"") && !standIn.contains("CustomNameVisible"), standIn);
		String label = matching("summon minecraft:text_display").stream().filter(c -> c.contains("\"ct_name\"")).findFirst().orElseThrow();
		assertTrue(label.contains("text:{text:\"Player2\""), label);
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
		// They get up only once slid out of the lunette, and aren't moved while they get up: a mannequin takes a while to
		// stand up from lying down, and moved meanwhile it would fly out of the guillotine half lying.
		int up = -1;
		List<Integer> moved = new ArrayList<>();
		java.util.Map<Integer, Double> lifted = new java.util.TreeMap<>();
		String lift = "execute as @e[tag=ct_condemned,limit=1] at @s run tp @s ~ ~";
		for (int tick = 0; tick <= Shows.END + 5; tick++) {
			int before = commands.size();
			controller.tick();
			for (String command : commands.subList(before, commands.size())) {
				if (command.contains("@e[tag=ct_condemned,limit=1]") && command.contains("{pose:\"standing\"}")) {
					up = tick;
				} else if (command.contains("run tp @e[tag=ct_condemned,limit=1] ")) {
					moved.add(tick);
				} else if (command.startsWith(lift)) {
					lifted.merge(tick, Double.parseDouble(command.substring(lift.length(), command.length() - 2)), Double::sum);
				}
			}
		}
		int gotUp = up;
		assertTrue(gotUp > 0, "they get up");
		assertTrue(moved.stream().anyMatch(t -> t < gotUp), "slid out first: " + moved);
		assertTrue(moved.stream().noneMatch(t -> t >= gotUp && t < gotUp + 11), "not moved sideways while they get up (from " + gotUp + "): " + moved);
		assertTrue(commands.contains("execute as @e[tag=ct_lunette] at @s run tp @s ~ ~0.4 ~"), "the lunette lets them out");
		// As they get up they rise from lying on the plank to standing on it, a little at a time.
		double rose = lifted.entrySet().stream().filter(e -> e.getKey() >= gotUp - 2 && e.getKey() < gotUp + 11).mapToDouble(java.util.Map.Entry::getValue).sum();
		assertEquals(0.175, rose, 1e-9, "onto the plank: " + lifted);
		assertEquals(0, matching("\"ct_head\"").size(), "the blade jams: they keep their head");
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_GUILLOTINE_SURVIVES + "\"").size());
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
			List<String> bones = matching("\"ct_bones\"");
			assertEquals(1, bones.size(), style);
			// A body model in the bones skin, not a skeleton: monsters can't be summoned on Peaceful.
			assertTrue(bones.getFirst().contains("summon minecraft:mannequin") && bones.getFirst().contains("clocktower:entity/figure/bones"), bones.getFirst());
			assertTrue(bones.getFirst().contains("CustomName:\"" + Shows.BONES_NAME + "\""), "named, so no player's skin is looked up");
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
		List<String> standIns = matching("\"ct_condemned\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).toList();
		assertEquals(1, standIns.size());
		assertTrue(matching(p(4).id().toString()).isEmpty(), "no commands for someone who isn't there");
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
		controller.assign(host, odd.name(), characters[0]);
		for (int i = 1; i <= 4; i++) {
			controller.assign(host, p(i).name(), characters[i]);
		}
		controller.start(host);
		controller.next(host);
		commands.clear();
		controller.execute(host, odd.name(), true, "guillotine");
		ticks(Shows.END + 5);
		String standIn = matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).findFirst().orElseThrow();
		assertFalse(standIn.contains("profile") || standIn.contains("Quote"), standIn);
		assertTrue(matching("\"ct_head\"").getFirst().contains("item:{id:\"minecraft:player_head\",count:1}"));
		// Their name is still shown over the show, its quotes escaped.
		assertTrue(matching("\"ct_name\"").getFirst().contains("text:{text:\"Sir \\\"Quote\\\" O'Brien\""), matching("\"ct_name\"").getFirst());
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
		// The angel is a body model: a mannequin in the angel's skin. Its wings and halo are the animation pack's.
		assertTrue(angel.startsWith("execute in minecraft:overworld run summon minecraft:mannequin ") && angel.contains("\"ct_revive_2\"")
			&& angel.contains("profile:{texture:\"clocktower:entity/figure/angel\",model:\"wide\"}"), angel);

		ticks(Shows.REVIVE_END + 5);
		assertEquals(0, matching("minecraft:armor_stand").size(), "no armor stands in a revival");
		// Their soul comes down first: their own body model, named as a soul coming back (drawn see-through, as every name
		// that begins as a soul's is); then they sit in their seat again, and act being alive again.
		String soul = matching("\"ct_revive_2_soul\"").getFirst();
		assertTrue(soul.contains("summon minecraft:mannequin") && soul.contains("profile:{name:\"Player2\"}")
			&& soul.contains("CustomName:\"" + CircleStage.SOUL_RETURN_NAME + "\"") && CircleStage.SOUL_RETURN_NAME.startsWith(CircleStage.SOUL_NAME), soul);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_REVIVED + "\"").size(), "the revived player's clip");
		int body = commands.indexOf(matching("\"ct_revive_2_body\"").getFirst());
		assertTrue(body > commands.indexOf(soul));
		assertEquals("ride @e[tag=ct_revive_2_body,limit=1] mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]", commands.get(body + 1));
		assertEquals(1, matching("totem_of_undying").size());
		int cleared = commands.indexOf("kill @e[tag=ct_revive_2]");
		List<String> after = commands.subList(cleared, commands.size());
		assertTrue(after.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertTrue(after.contains("ride " + uuid + " mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"));
		assertTrue(commands.stream().noneMatch(c -> c.contains("\n")), "one command per line");
		// The angel comes down six blocks and rises away again, a small step every tick; the soul comes down five.
		assertEquals(-6.0, steps("ct_revive_2_angel", false), 1e-6, "the angel comes down");
		assertEquals(6.0, steps("ct_revive_2_angel", true), 1e-6, "and rises away");
		assertEquals(-5.0, steps("ct_revive_2_soul", false), 1e-6, "the soul comes down into the seat");
		// Neither falls over and puffs into smoke when it goes: each is whisked away first.
		for (String figure : List.of("ct_revive_2_angel", "ct_revive_2_soul")) {
			int whisked = commands.indexOf("execute as @e[tag=" + figure + "] at @s run tp @s ~ ~300 ~");
			assertTrue(whisked >= 0 && commands.indexOf("kill @e[tag=" + figure + "]") > whisked, figure);
		}
	}

	/** How far a figure is moved a step at a time, in all: its steps up, or its steps down. */
	private double steps(String tag, boolean up) {
		String start = "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~";
		return commands.stream().filter(c -> c.startsWith(start)).mapToDouble(c -> Double.parseDouble(c.substring(start.length(), c.length() - 2)))
			.filter(dy -> up == dy > 0).sum();
	}

	/** A display's block, from its summon: x, y and z (its corner, from where the display is), then width, height and depth. */
	private static double[] box(String summon) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("translation:\\[(\\S+?)f,(\\S+?)f,(\\S+?)f],scale:\\[(\\S+?)f,(\\S+?)f,(\\S+?)f]")
			.matcher(summon);
		assertTrue(m.find(), summon);
		double[] box = new double[6];
		for (int i = 0; i < 6; i++) {
			box[i] = Double.parseDouble(m.group(i + 1));
		}
		return box;
	}

	// ---------------------------------------------------------------- the new executions

	private void execute(String style, boolean dies) {
		commands.clear();
		controller.execute(host, "Player3", dies, style);
		if (chat.lastState(host.id()).has("warning")) {
			controller.confirm(host, chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt());
		}
		ticks(Shows.END + 5);
	}

	private void bringBack() {
		controller.revive(host, "Player3");
		ticks(Shows.REVIVE_END + 5);
	}

	@Test
	void theGallowsDropsThemOrItsRopeSnaps() {
		execute("hanging", true);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_HANG_DIES + "\"").size());
		assertEquals(1, matching("CustomName:\"Executioner.kick.dies\"").size());
		assertFalse(matching("CustomName:\"Executioner.kick.dies\"").getFirst().contains("mainhand"), "its hands are empty");
		assertEquals(1, matching("\"ct_stool\"").stream().filter(c -> c.contains("summon")).count());
		assertEquals(1, matching("execute as @e[tag=ct_stool] run data merge entity @s {start_interpolation:0").size(), "the stool is kicked away");
		assertTrue(commands.contains("execute as @e[tag=ct_rope] at @s run tp @s ~ ~-0.25 ~"), "the rope goes taut with them");
		assertTrue(commands.contains("execute as @e[tag=ct_noose] at @s run tp @s ~ ~-0.25 ~"));
		assertFalse(commands.contains("kill @e[tag=ct_rope]"));
		// The noose: a loop round their neck under their chin, and a knot behind their head that the rope comes down to
		// (not a flat slab, which read as a gag over their mouth when they looked down). Both are in the middle, side to
		// side, and the rope comes down behind their head, clear of it.
		List<String> noose = matching("\"ct_noose\"").stream().filter(c -> c.contains("summon")).toList();
		assertEquals(3, noose.size(), "the loop's front and back, and the knot");
		List<String> rope = matching("\"ct_rope\"").stream().filter(c -> c.contains("summon")).toList();
		assertEquals(1, rope.size());
		for (String piece : commands.stream().filter(c -> c.contains("summon") && (c.contains("\"ct_noose\"") || c.contains("\"ct_rope\""))).toList()) {
			double[] box = box(piece);
			assertEquals(0, box[0] + box[3] / 2, 0.001, "in the middle: " + piece);
		}
		double[] hanging = box(rope.getFirst());
		assertEquals(-Shows.NOOSE_KNOT, hanging[2] + hanging[5] / 2, 0.001);
		assertTrue(hanging[2] + hanging[5] < -Shows.HEAD_HALF - 0.03, "behind their head");
		assertTrue(noose.stream().map(ShowsTest::box).anyMatch(knot -> knot[2] < -Shows.HEAD_HALF - 0.1 && knot[1] + knot[4] > hanging[1]),
			"the knot is behind their head, and the rope goes up from it");
		// Hanging still, they turn slowly on the rope, and the noose with them: about the rope, which hangs behind their
		// head, so that it stays where it is and the knot stays on it.
		assertTrue(matching("execute as @e[tag=ct_rope] at @s run tp @s ~ ~ ~ ").isEmpty(), "the rope doesn't swing round");
		java.util.regex.Pattern turn = java.util.regex.Pattern.compile("execute as @e\\[tag=ct_noose] at @s run tp @s (\\S+) ~ (\\S+) (\\S+) 0");
		List<double[]> knots = new ArrayList<>();
		for (String c : commands) {
			java.util.regex.Matcher m = turn.matcher(c);
			if (m.matches()) {
				double yaw = Math.toRadians(Double.parseDouble(m.group(3)));
				knots.add(new double[] {Double.parseDouble(m.group(1)) + Shows.NOOSE_KNOT * Math.sin(yaw), Double.parseDouble(m.group(2))
					- Shows.NOOSE_KNOT * Math.cos(yaw), yaw});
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
		execute("hanging", false);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_HANG_SURVIVES + "\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_rope]"), "the rope snaps");
		assertTrue(commands.contains("execute as @e[tag=ct_noose] at @s run tp @s ~ ~-0.6 ~"), "and they come down to the floor");
		assertTrue(commands.contains("kill @e[tag=ct_noose]"), "they pull the noose off before they throw their head back");
		assertEquals(1, matching("item.lead.untied").size());
		assertEquals(1, matching("CustomName:\"Executioner.kick.survives\"").size());
		assertEquals(1, matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "spared");
	}

	@Test
	void theTankFillsWithEachTollAndDrownsThemOrBursts() {
		execute("drowning", true);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_DROWN_DIES + "\"").size());
		assertEquals(1, matching("CustomName:\"Executioner.pump.dies\"").size());
		assertEquals(1, matching("\"ct_water\"").stream().filter(c -> c.contains("summon")).count());
		assertEquals(3, matching("execute as @e[tag=ct_water] run data merge entity @s {start_interpolation:0").size(), "higher with each toll");
		assertEquals(3, matching("entity.player.hurt_drown").size());
		assertFalse(commands.contains("kill @e[tag=ct_glass]"));
		// The executioner works a pump beside the tank (not a bucket in the air): its handle goes up and down with each
		// toll, and the water gushes out of the pipe's spout over the tank.
		assertFalse(matching("CustomName:\"Executioner.pump.dies\"").getFirst().contains("mainhand"), "its hands are on the pump's handle");
		assertEquals(1, matching("\"ct_pump\"").stream().filter(c -> c.contains("summon")).count(), "the handle");
		assertEquals(6, matching("execute as @e[tag=ct_pump] run data merge entity @s {start_interpolation:0").size(), "three strokes, up and down");
		assertFalse(matching("particle minecraft:falling_water").isEmpty());

		bringBack();
		execute("drowning", false);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_DROWN_SURVIVES + "\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_glass]"), "the glass bursts");
		assertEquals(4, matching("execute as @e[tag=ct_water] run data merge entity @s {start_interpolation:0").size(), "and the water runs away");
		assertEquals(1, matching("CustomName:\"Executioner.pump.survives\"").size(), "the glass bursts in the executioner's face");
		assertEquals(1, matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(), "spared");
	}

	@Test
	void theCrossTakesANailWithEachTollAndTheExecutionerMovesFromNailToNail() {
		execute("crucifixion", true);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_CROSS_DIES + "\"").size());
		String executioner = matching("CustomName:\"Executioner.hammer.dies\"").getFirst();
		assertTrue(executioner.contains("mainhand:{id:\"minecraft:mace\",count:1}"), executioner);
		assertEquals(3, matching("\"ct_cross\"").stream().filter(c -> c.contains("summon")).count(), "upright, bar and foot rest");
		assertEquals(3, matching("block.anvil.place").size(), "three nails");
		assertEquals(3, matching("\"ct_nail\"").stream().filter(c -> c.contains("summon")).count(), "and they stay in");
		assertFalse(commands.contains("kill @e[tag=ct_nail]"), "they go down with the cross");
		assertEquals(2 * Shows.NAIL_WALK, matching("execute as @e[tag=ct_executioner,limit=1] at @s run tp @s ~").size(), "it walks from nail to nail");
		assertEquals(1, matching("block.bone_block.break").size());

		bringBack();
		execute("crucifixion", false);
		assertEquals(1, matching("CustomName:\"" + Shows.BODY_CROSS_SURVIVES + "\"").size());
		assertEquals(1, matching("CustomName:\"Executioner.hammer.survives\"").size());
		assertEquals(0, matching("block.bone_block.break").size());
		assertEquals(1, matching("item.shield.block").size(), "the last blow is stopped");
		assertEquals(0, matching("\"ct_pool\"").size());
		assertTrue(commands.contains("kill @e[tag=ct_nail]"), "the nails are drawn out before they are let down");
	}

	@Test
	void propsThatComeUpOutOfTheFloorAreNotDrawnBlack() {
		// Minecraft draws a display in the light of the block it is in: one still under the floor would be drawn black.
		// While they come up (and go down), the props are drawn in the open sky's light; once up, in their own.
		for (String style : List.of("axe", "guillotine", "pyre", "hanging", "drowning", "crucifixion")) {
			commands.clear();
			controller.execute(host, "Player3", false, style);
			if (chat.lastState(host.id()).has("warning")) {
				controller.confirm(host, chat.lastState(host.id()).getAsJsonObject("warning").get("id").getAsInt());
			}
			ticks(Shows.END + 5);
			List<String> lit = matching("run data merge entity @s {brightness:{sky:15,block:0}}");
			List<String> unlit = matching("run data remove entity @s brightness");
			assertFalse(lit.isEmpty(), style);
			assertFalse(unlit.isEmpty(), style);
			// Only props that don't glow of themselves.
			assertTrue(matching("unless data entity @s brightness run tag @s add " + Shows.SKY_LIT).size() >= lit.size(), style);
			// Lit as they come up, their own light once up, and lit again before they go down.
			assertTrue(commands.indexOf(lit.getFirst()) < commands.indexOf(unlit.getFirst()) && commands.lastIndexOf(lit.getLast()) > commands.indexOf(unlit.getFirst()),
				style);
		}
	}

	@Test
	void theAnvilHangsOnAChainAndTheGuillotinesRopeIsPulled() {
		execute("anvil", false);
		List<String> anvil = matching("\"ct_anvil\"").stream().filter(c -> c.contains("summon")).toList();
		assertEquals(1, anvil.stream().filter(c -> c.contains("minecraft:anvil")).count());
		assertTrue(anvil.stream().filter(c -> c.contains("minecraft:iron_chain")).count() >= 10, "on a chain going up out of sight");
		assertFalse(matching("block.chain.hit").isEmpty(), "the chain catches it");

		bringBack();
		execute("guillotine", true);
		String executioner = matching("CustomName:\"Executioner.rope.dies\"").getFirst();
		assertFalse(executioner.contains("mainhand"), "it pulls the guillotine's rope, not a lead of its own");
		assertEquals(1, matching("\"ct_pull\"").stream().filter(c -> c.contains("summon")).count());
		assertEquals(1, matching("execute as @e[tag=ct_pull] run data merge entity @s {start_interpolation:0").size(), "pulled down");
	}

	@Test
	void thePyresCondemnedIsTiedToTheStake() {
		execute("pyre", true);
		assertEquals(8, matching("\"ct_bound\"").stream().filter(c -> c.contains("summon")).count(), "two ropes, round them and the stake");
		assertTrue(commands.contains("kill @e[tag=ct_bound]"), "and they burn with them");
		bringBack();
		execute("pyre", false);
		assertTrue(commands.contains("kill @e[tag=ct_bound]"), "spared, they are untied");
	}

	@Test
	void everyExecutionCleansUpSeatsThePlayerAgainAndNamesItsFiguresForClipsOfThePack() throws java.io.IOException {
		// The pack plays a figure's part by its name. A name the pack doesn't know would leave the figure standing
		// stiff, so every name used by any execution, either way, must be in the pack's lists, with a model file.
		java.util.Set<String> names = new java.util.TreeSet<>();
		java.util.regex.Pattern named = java.util.regex.Pattern.compile("summon minecraft:mannequin .*CustomName:\"([^\"]+)\"");
		String uuid = p(3).id().toString();
		for (ExecutionStyle style : ExecutionStyle.values()) {
			for (boolean dies : new boolean[] {true, false}) {
				execute(style.id(), dies);
				// Every prop is the show's (the stand-ins in the others' seats are the audience's), there is one condemned
				// figure, and when the props go the player sits down again.
				assertTrue(matching("summon ").stream().filter(c -> !c.contains("\"ct_standin\"")).allMatch(c -> c.contains("\"ct_exec\"")),
					style + ": props tagged");
				assertEquals(1, matching("summon minecraft:mannequin").stream().filter(c -> c.contains("\"ct_condemned\"")).count(),
					style + ": one stand-in");
				int removed = commands.indexOf("kill @e[tag=ct_exec]");
				assertTrue(removed >= 0, style + " removes its props");
				assertTrue(commands.subList(removed, commands.size()).stream().anyMatch(c -> c.startsWith("ride " + uuid + " mount")),
					style + " seats the player again");
				assertEquals(dies ? 1 : 0, matching("soul_fire_flame").size(), style + (dies ? " dies" : " survives"));
				// Spared: a totem pops out of them and bursts, and their name turns gold, with "spared!" over it.
				assertEquals(dies, matching("totem_of_undying").isEmpty(), style + (dies ? " dies" : " survives"));
				assertEquals(dies ? 0 : 1, matching("summon minecraft:item_display").stream().filter(c -> c.contains("totem_of_undying")).count(),
					style + ": one totem");
				assertEquals(dies ? 0 : 1, matching("spared!").size(), style + ": spared");
				assertTrue(commands.stream().noneMatch(c -> c.contains("\n")), "one command per line");
				for (String command : commands) {
					java.util.regex.Matcher m = named.matcher(command);
					if (m.find() && !m.group(1).equals(Shows.BONES_NAME)) {
						names.add(m.group(1));
					}
					assertFalse(command.contains("minecraft:armor_stand"), "every figure is a body model: " + command);
					// Nothing a show summons is a monster: those can't be summoned on Peaceful.
					java.util.regex.Matcher summoned = java.util.regex.Pattern.compile("summon minecraft:([a-z_]+)").matcher(command);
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
				java.util.Properties rules = new java.util.Properties();
				try (var in = java.nio.file.Files.newBufferedReader(cem.resolve(model + ".properties"))) {
					rules.load(in);
				}
				String rule = rules.stringPropertyNames().stream().filter(k -> k.startsWith("name.") && rules.getProperty(k).equals(name)).findFirst()
					.orElseThrow(() -> new AssertionError("the pack has no clip for " + name + " in " + model + ".properties"));
				String number = rules.getProperty("models." + rule.substring(5));
				assertTrue(java.nio.file.Files.exists(cem.resolve(model + number + ".jem")), model + number + ".jem for " + name);
			}
		}
		assertTrue(names.contains("Executioner.axe.dies") && names.contains(Shows.BODY_AXE_DIES), names.toString());
		assertEquals(12 + 16 + 1, names.size(), "twelve parts for the executioner, sixteen for the stand-in, and the watchers' in the other seats: "
			+ names);
		controller.handleAction(host, "{\"a\":\"execute\",\"seat\":3,\"style\":\"catapult\"}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().startsWith("There is no execution style \"catapult\""));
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
	void seatingEveryoneLeavesEveryoneWatchingARunningShow() {
		String uuid = p(2).id().toString();
		controller.execute(host, "Player2", true, "pyre");
		ticks(20);
		commands.clear();
		controller.handleAction(host, "{\"a\":\"everyone.square\"}");
		assertTrue(matching("ride " + uuid + " mount").isEmpty(), "not sat down in the middle of their own execution");
		assertFalse(commands.contains("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
			"and still a spectator");
		assertTrue(matching("ride " + p(1).id() + " mount").isEmpty(), "nor is anyone who is watching it");
		ticks(Shows.END + 5);
		assertFalse(matching("ride " + uuid + " mount").isEmpty(), "when it ends, so are they");
		assertFalse(matching("ride " + p(1).id() + " mount").isEmpty(), "and so is everyone else");
	}

	@Test
	void everyoneWatchesAShowAsASpectatorWithAStandInInTheirSeat() {
		String watcher = p(1).id().toString();
		commands.clear();
		controller.execute(host, "Player2", true, "axe");
		ticks(2);
		// Everyone but the condemned: spectator mode, lifted up behind their own seat, and their game mode remembered.
		assertTrue(commands.contains("execute as " + watcher + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
		assertTrue(commands.contains("execute as " + watcher + " if entity @s[gamemode=adventure,tag=!ct_gm_adventure] run tag @s add ct_gm_adventure"));
		assertEquals(1, matching("execute as " + watcher + " unless entity @s[gamemode=spectator] in minecraft:overworld anchored eyes run tp @s ").size(),
			"turned to the show from their eyes, not their feet");
		// A stand-in with their skin sits in each of their seats; the condemned's seat is empty (their figure is at the centre).
		for (int seat : new int[] {1, 3, 4, 5}) {
			String summon = matching("\"ct_standin_s" + seat + "\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
			assertTrue(summon.contains("profile:{name:\"Player" + seat + "\"}"), summon);
			assertTrue(commands.contains("ride @e[tag=ct_standin_s" + seat + ",limit=1] mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat + ",limit=1]"));
		}
		assertTrue(matching("\"ct_standin_s2\"").isEmpty(), "not in the seat of the one it is about");

		commands.clear();
		ticks(Shows.END + 5);
		// When it is over the stand-ins go (without a death scene) and everyone sits down again in their own game mode.
		assertTrue(commands.contains("execute as @e[tag=ct_standin_s1] at @s run tp @s ~ ~300 ~"));
		assertTrue(commands.contains("kill @e[tag=ct_standin_s1]"));
		assertTrue(commands.contains("execute as " + watcher + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
		assertFalse(matching("ride " + watcher + " mount").isEmpty());
		assertTrue(commands.indexOf("execute as @e[tag=ct_standin_s1] run ride @s dismount") < commands.indexOf(matching("ride " + watcher + " mount").getFirst()),
			"the stand-in is out of the seat before they sit in it");
	}

	@Test
	void theEndOfTheGameOpensTheGrimoireAsTheAppDoes() {
		controller.declareWinner(host, "good", null);
		ticks(3);
		// Everyone is a spectator with a stand-in in their seat, and is told the game is over. Not who won: that is the
		// Storyteller's to show, as in the app.
		for (int seat = 1; seat <= 5; seat++) {
			assertFalse(matching("\"ct_standin_s" + seat + "\"").isEmpty(), "seat " + seat);
			assertTrue(commands.contains("execute as " + p(seat).id() + " unless entity @s[gamemode=spectator] run gamemode spectator @s"));
			assertTrue(commands.contains("execute as " + p(seat).id() + " run title @s title {text:\"The game is over\",color:\"gold\",bold:true}"));
		}
		assertTrue(commands.contains("execute as " + host.id() + " run title @s title {text:\"The game is over\",color:\"gold\",bold:true}"));
		assertTrue(matching("Good wins").isEmpty(), "who won isn't shown yet");

		// The grimoire itself comes up out of the floor in the middle: a book, shut, standing on its spine (each half
		// its pages, its cover and two gold corners). It falls open, and there is writing in it.
		ticks(Shows.BOOK_OPENS - 3);
		List<String> book = matching("\"" + Shows.BOOK + "\"").stream().filter(c -> c.contains("summon minecraft:block_display")).toList();
		assertEquals(9, book.size(), "two halves of four pieces, and the spine");
		assertTrue(book.stream().allMatch(c -> c.contains("\"ct_ending\"")), "it goes with the rest when the game is closed");
		String pages = book.stream().filter(c -> c.contains("\"ct_book_e_pages\"")).findFirst().orElseThrow();
		assertTrue(pages.contains("left_rotation:[0f,0f,0.70711f,0.70711f]"), "shut: its halves stand upright. " + pages);
		assertTrue(matching("font:\"minecraft:alt\"").isEmpty(), "nothing can be read in a shut book");
		ticks(Shows.BOOK_OPEN_TICKS + 2);
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_e_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,0.00000f,1.00000f]")), "open: its east half lies flat");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_w_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,1.00000f,0.00000f]")), "and its west half, the other way");
		assertEquals(2, matching("font:\"minecraft:alt\"").size(), "a page of writing on each side");

		// Out of it flies a token for every seat, to its place over the seat, face down, with its player's name under
		// it when it gets there (the stand-in in the seat shows no name): its face, the mark on its back, and the name.
		ticks(Shows.tokensSettled(5) - Shows.BOOK_OPENS - Shows.BOOK_OPEN_TICKS);
		for (int seat = 1; seat <= 5; seat++) {
			List<String> token = matching("\"ct_ending_s" + seat + "_token\"").stream().filter(c -> c.contains("summon minecraft:text_display")).toList();
			assertEquals(2, token.size(), "seat " + seat);
			assertTrue(token.stream().allMatch(c -> c.contains(" " + CircleStage.num(64 + Shows.BOOK_HEIGHT + 0.35) + " ")), "it comes out of the book: " + token);
			String flies = "execute as @e[tag=ct_ending_s" + seat + "_token] run tp @s ";
			assertTrue(commands.stream().anyMatch(c -> c.startsWith(flies) && c.contains(" " + CircleStage.num(64 + Shows.TOKEN_HEIGHT) + " ")), "and flies to its seat");
			assertTrue(token.stream().allMatch(c -> c.contains("font:\"" + Tokens.FONT + "\"")), token.toString());
			int at = seat;
			assertTrue(token.stream().anyMatch(c -> c.contains("\"ct_ending_s" + at + "_face\"") && c.contains("text:\"" + Tokens.face().text() + "\"")),
				"a token's face");
			assertTrue(token.stream().anyMatch(c -> c.contains("\"ct_ending_s" + at + "_icon\"") && c.contains("text:\"" + Tokens.mark().text() + "\"")),
				"the mark of a token's back");
			String name = matching("\"ct_ending_s" + seat + "_name\"").getFirst();
			assertTrue(name.contains("text:{text:\"Player" + seat + "\",color:\"white\"}"), name);
		}
		assertTrue(matching("\"ct_ending_banner\"").isEmpty());
		assertTrue(matching("ride " + p(1).id() + " mount").isEmpty(), "they stay spectators for the reveals");

		// Every picture of a token is moved by what was measured of it, times the token's size: its drawing is dead
		// centre on the token's spot at any size. So a token swells about its own middle, and what is on it stays in
		// the middle of it.
		double[] face = box(commands.stream().filter(c -> c.startsWith("execute as @e[tag=ct_ending_s1_face] run data merge entity @s "
			+ "{start_interpolation:0,interpolation_duration:" + (Shows.TOKEN_FLIGHT - 1) + ",")).findFirst().orElseThrow());
		assertEquals(Shows.TOKEN_SIZE, face[3], 1e-9);
		assertEquals(Shows.TOKEN_SIZE, face[4], 1e-9);
		assertEquals(Tokens.face().x() * Shows.TOKEN_SIZE, face[0], 1e-4);
		assertEquals(Tokens.face().y() * Shows.TOKEN_SIZE, face[1], 1e-4);
		assertEquals(0, face[2], 1e-9);
		double[] mark = box(commands.stream().filter(c -> c.startsWith("execute as @e[tag=ct_ending_s1_icon] run data merge entity @s "
			+ "{start_interpolation:0,interpolation_duration:" + (Shows.TOKEN_FLIGHT - 1) + ",")).findFirst().orElseThrow());
		assertEquals(Tokens.mark().x() * Shows.TOKEN_SIZE, mark[0], 1e-4);
		assertEquals(Tokens.mark().y() * Shows.TOKEN_SIZE, mark[1], 1e-4);
		assertTrue(mark[2] > 0, "what is on a token's face is drawn just in front of it, never in it");

		// The Storyteller shows the result: across everyone's screen, and over the circle.
		commands.clear();
		controller.handleAction(host, "{\"a\":\"show.result\"}");
		ticks(3);
		for (int seat = 1; seat <= 5; seat++) {
			assertTrue(commands.contains("execute as " + p(seat).id() + " run title @s title {text:\"Good wins\",color:\"aqua\",bold:true}"));
		}
		assertTrue(commands.contains("execute as " + host.id() + " run title @s title {text:\"Good wins\",color:\"aqua\",bold:true}"));
		String banner = matching("\"ct_ending_banner\"").getFirst();
		assertTrue(banner.contains("summon minecraft:text_display") && banner.contains("text:{text:\"Good wins\",color:\"aqua\",bold:true}"), banner);
		assertTrue(banner.contains(" " + CircleStage.num(64 + Shows.BOOK_HEIGHT + 0.4) + " "), "it comes up out of the book: " + banner);
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_banner] run tp @s ")
			&& c.contains(" " + CircleStage.num(64 + Shows.BANNER_HEIGHT) + " ")), "and rises over the circle");
		ticks(Shows.RESULT_TICKS);
		assertEquals(Shows.ROCKETS, matching("playsound minecraft:entity.firework_rocket.launch").size(), "rockets go up all round");
		assertEquals(Shows.ROCKETS, matching("particle minecraft:scrape ").size(), "and burst in good's colours");
		assertTrue(matching("smooth_red_sandstone").isEmpty(), "the book's pages only turn red for evil");
		assertTrue(matching("Health:").isEmpty(), "nobody has been revealed: nobody takes it yet");

		// A reveal: Player4 is the Imp, the Demon. A white light comes down on the seat; the token turns over; the
		// stand-in makes room for the player's figure, on its feet in front of the seat. The animation pack picks the
		// figure's emote by its name (the character's), and its side's flourish by its health (an evil figure has less).
		commands.clear();
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":4}");
		ticks(Shows.REVEAL_TICKS + 2);
		assertEquals(1, matching("minecraft:white_stained_glass").size());
		String figure = matching("\"ct_ending_s4_figure\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
		assertTrue(figure.contains("CustomName:\"ct.body.reveal.imp\""), figure);
		assertTrue(figure.contains("profile:{name:\"Player4\"}"), figure);
		// Its health says more now that everyone knows who won: evil, and it lost.
		assertEquals(8, Shows.health(false, false, false));
		assertTrue(figure.contains("Health:8f"), figure);
		assertTrue(commands.contains("execute as @e[tag=ct_standin_s4] at @s run tp @s ~ ~300 ~"), "the stand-in makes room for it");
		String turned = "execute as @e[tag=ct_ending_s4_icon] run data merge entity @s {text:{text:\"";
		assertTrue(commands.stream().anyMatch(c -> c.startsWith(turned + Tokens.icon("imp", "demon", "n").text() + "\"")), "face up: the character's icon");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_s4_face] run data merge entity @s {text:{text:\""
			+ Tokens.face().text() + "\",font:\"" + Tokens.FONT + "\",color:\"white\"}")), "and its face its own colour again");
		// The character's own sounds, on the emote's beats; then its side: a red light, the icon and the name in red,
		// the figure glowing red; and the Demon gets the loudest entrance.
		assertFalse(matching("playsound minecraft:entity.witch.celebrate").isEmpty(), "the Imp's own sound");
		assertTrue(figure.contains("equipment:{mainhand:{id:\"minecraft:trident\",count:1}}"), "and what it holds: " + figure);
		assertEquals(1, matching("minecraft:red_stained_glass").size(), "Player4 is the Imp: evil");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith(turned + Tokens.icon("imp", "demon", "e").text() + "\"")), "the icon in its side's colours");
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_name] run data merge entity @s {text:{text:\"\",extra:[{text:\"Imp\",color:\"red\"},"
			+ "{text:\"\\n\"},{text:\"Player4\",color:\"white\"}]}}"), "the character's name over the player's");
		assertTrue(commands.contains("team join ct_evil @e[tag=ct_ending_s4_figure]"));
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_figure] run data merge entity @s {Glowing:1b}"));
		assertFalse(matching("entity.ender_dragon.growl").isEmpty(), "the Demon gets the loudest entrance");
		// Before all that the book turned a page and sent a spark to the token, to a roll of drums; the Demon arrives in
		// rings of fire, and every other token shudders; a red plate spreads under it; and its token, a loser's, sinks
		// and goes dull.
		assertEquals(1, matching("playsound minecraft:item.book.page_turn").size());
		assertEquals(5, matching("playsound minecraft:block.note_block.snare").size());
		assertEquals(16, matching("particle minecraft:soul_fire_flame ").stream().filter(c -> c.contains(" 0.03 0.03 0.03 ")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_seat_token,tag=!ct_ending_s4] at @s run tp @s ~ ~-0.12 ~"));
		assertEquals(2, matching("\"ct_ending_s4_plate\"").stream().filter(c -> c.contains("minecraft:red_concrete")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s4_token] at @s run tp @s ~ ~" + CircleStage.num(-Shows.TOKEN_LOST_DOWN) + " ~"));
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_ending_s4_face] run data merge entity @s {text:{text:\""
			+ Tokens.face().text() + "\",font:\"" + Tokens.FONT + "\",color:\"#")), "dull");
		// Both lights have gone back up: the white one as the figure starts to act, so that it is seen plainly.
		int lifts = commands.indexOf(matching("execute as @e[tag=ct_ending_s4_beam] at @s run tp @s ~ ~12").getFirst());
		int acts = commands.indexOf(matching("playsound minecraft:entity.blaze.ambient").getFirst());
		assertTrue(lifts < acts, "the white light lifts before the emote's first beat");
		assertTrue(commands.contains("kill @e[tag=ct_ending_s4_beam]"));
		assertTrue(commands.contains("kill @e[tag=ct_ending_s4_side]"));

		// A good one: Player1 is the Empath.
		commands.clear();
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":1}");
		ticks(Shows.REVEAL_TICKS + 2);
		String good = matching("\"ct_ending_s1_figure\"").stream().filter(c -> c.contains("summon minecraft:mannequin")).findFirst().orElseThrow();
		assertTrue(good.contains("CustomName:\"ct.body.reveal.empath\"") && good.contains("Health:19f"), "good, and it won: " + good);
		assertEquals(2, matching("\"ct_ending_s1_plate\"").stream().filter(c -> c.contains("minecraft:light_blue_concrete")).count());
		assertTrue(commands.contains("execute as @e[tag=ct_ending_s1_token] at @s run tp @s ~ ~" + CircleStage.num(Shows.TOKEN_WON_UP) + " ~"), "a winner's token rises");
		assertEquals(1, matching("minecraft:light_blue_stained_glass").size(), "Player1 is the Empath: good");
		assertTrue(commands.contains("team join ct_good @e[tag=ct_ending_s1_figure]"));
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_ending_s1_name") && c.contains("{text:\"Empath\",color:\"aqua\"}")));
		controller.handleAction(host, "{\"a\":\"show.character\",\"seat\":1}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// The remaining players, one after another round the circle: each one's light comes down as the one before
		// finishes acting, so every emote has its moment.
		commands.clear();
		controller.handleAction(host, "{\"a\":\"show.characters\"}");
		ticks(2 * Controller.REVEAL_GAP_TICKS + Shows.REVEAL_TICKS + 2);
		List<String> lights = matching("minecraft:white_stained_glass");
		assertEquals(3, lights.size(), "seats 2, 3 and 5");
		assertTrue(lights.get(0).contains("ct_ending_s2_beam") && lights.get(1).contains("ct_ending_s3_beam") && lights.get(2).contains("ct_ending_s5_beam"),
			lights.toString());
		assertTrue(Controller.REVEAL_GAP_TICKS + Shows.EMOTE_FROM >= Shows.EMOTE_TO, "the next figure starts to act when this one's emote has ended");
		controller.handleAction(host, "{\"a\":\"show.characters\"}");
		assertTrue(chat.texts(host.id(), Line.Kind.ERROR).getLast().contains("shown already"));

		// The curtain call: everyone has been shown, and who won, so when the last of them has had its moment they all
		// bow (their health says so to the pack: three less), rockets burst all round at once, and the book shuts.
		assertTrue(matching("Health:16f").isEmpty() && matching("Health:5f").isEmpty(), "not before the last one has taken the result");
		commands.clear();
		ticks(Shows.CURTAIN_OVER - Shows.REVEAL_TICKS);
		assertEquals(16, Shows.health(true, true, true));
		assertEquals(5, Shows.health(false, false, true));
		for (int seat : new int[] {1, 3, 5}) {
			assertTrue(commands.contains("execute as @e[tag=ct_ending_s" + seat + "_figure] run data merge entity @s {Health:16f}"), "seat " + seat);
		}
		// Player2 is the Minion, Player4 the Demon.
		for (int seat : new int[] {2, 4}) {
			assertTrue(commands.contains("execute as @e[tag=ct_ending_s" + seat + "_figure] run data merge entity @s {Health:5f}"), "seat " + seat);
		}
		assertEquals(Shows.CURTAIN_ROCKETS, matching("playsound minecraft:entity.firework_rocket.launch").size());
		assertTrue(commands.contains("kill @e[tag=ct_book_open]"), "what was written goes as it shuts");
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as @e[tag=ct_book_e_pages] run data merge entity @s ")
			&& c.contains("left_rotation:[0f,0f,0.70711f,0.70711f]")), "the book is shut again");
		commands.clear();
		ticks(200);
		assertTrue(matching("Health:").isEmpty() && matching("firework_rocket").isEmpty(), "once");

		// Closing the game: everything goes (the figures without toppling over), and everyone has their game mode back.
		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("kill @e[tag=clocktower]"));
		assertTrue(commands.contains("execute as @e[type=minecraft:mannequin,tag=clocktower] run tag @s add ct_gone"));
		controller.tick();
		assertTrue(commands.contains("kill @e[tag=ct_gone]"), "they die out of sight, a tick later");
		assertTrue(commands.contains("execute as " + p(1).id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"));
	}

	@Test
	void aRevealedCharactersNameAndClip() {
		// A long name is written on two lines under its token, broken at the space nearest its middle.
		assertEquals("Washerwoman", Shows.twoLines("Washerwoman"));
		assertEquals("Drunk (Chef)", Shows.twoLines("Drunk (Chef)"));
		assertEquals("Fortune\\nTeller", Shows.twoLines("Fortune Teller"));
		assertEquals("Lord of\\nTyphon", Shows.twoLines("Lord of Typhon"));
		assertEquals("Drunk (Fortune\\nTeller)", Shows.twoLines("Drunk (Fortune Teller)"));
		assertEquals("Mathematicians", Shows.twoLines("Mathematicians"), "one word stays whole");
		// A character acts itself out; one the mod has no emote for (a homebrew script's) acts as its type does.
		assertEquals("ct.body.reveal.imp", Shows.revealClip("imp", "demon"));
		assertEquals("ct.body.reveal._minion", Shows.revealClip("somebodys_homebrew", "minion"));
		assertEquals("ct.body.reveal._townsfolk", Shows.revealClip("somebodys_homebrew", "fabled"));
		assertTrue(Shows.EVIL_HEALTH < Shows.EVIL_BELOW_HEALTH && Shows.EVIL_BELOW_HEALTH < 20, "a figure's full health is 20");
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
		// Only the figures whisked out of sight are finished off; the rest of the show is dropped.
		assertTrue(commands.stream().allMatch(c -> c.contains("ct_gone")), "the rest of the show is dropped: " + commands);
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
		assertTrue(restore >= 0 && restore < commands.indexOf("ride " + uuid + " mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s1,limit=1]"));
	}
}
