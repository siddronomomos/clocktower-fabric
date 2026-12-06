package dev.clocktower.client;

import dev.clocktower.ClocktowerMod;
import dev.clocktower.mc.ClocktowerServer;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Development only ({@code gradlew runWorldCheck}): plays a short game in a real
 * single-player world, through the real controller, and checks what the circle does there.
 *
 * <p>It checks that every command the circle runs is accepted by the game, that the cushions,
 * labels and clock hand exist, that the player is seated and put back when they stand up during
 * nominations, that every show (executions, deaths in the night, revivals) leaves nothing behind and
 * gives its player their game mode and seat back, that a show turns its player to look at it, and it saves screenshots of each stage to
 * {@code run/worldcheck/screenshots}.
 *
 * <p>The other six players are names who aren't online. With the Carpet mod installed
 * ({@code gradlew runWorldCheckPlayers}) they are Carpet's fake players instead: real players as far as the
 * server can tell, so seating, shows and game modes are checked on seven bodies. Neither replaces a game
 * with real people. Never runs in normal play: Fabric only calls it with {@code -Dfabric.client.gametest}.
 */
public final class WorldCheck implements FabricClientGameTest {
	private static final Actor STORYTELLER = new Actor(UUID.randomUUID(), "Storyteller", true);
	private final List<String> findings = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		String pack = System.getProperty("clocktower.worldcheck.pack");
		if (pack != null && !pack.isBlank()) {
			enablePack(context, pack);
		}
		// Every run starts from the mod's own settings. Near its end this check places seats and a home by hand, which
		// are saved to settings.json like any Storyteller's; left there, the next run's circle would start with them.
		try {
			Files.deleteIfExists(ClocktowerServer.configDir().resolve(dev.clocktower.server.Settings.FILE_NAME));
		} catch (IOException e) {
			findings.add("couldn't reset the check's settings.json: " + e);
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();

			// A flat floor to play on, and daylight.
			double[] at = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				return new double[] {Math.floor(p.getX()), Math.floor(p.getY()) + 20, Math.floor(p.getZ())};
			});
			int x = (int) at[0];
			int y = (int) at[1];
			int z = (int) at[2];
			server.runCommand("fill " + (x - 9) + " " + (y - 1) + " " + (z - 9) + " " + (x + 9) + " " + (y - 1) + " " + (z + 9) + " minecraft:smooth_stone");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			// Peaceful, as many play it: a show that summons a monster fails there.
			server.runCommand("difficulty peaceful");
			server.runCommand("gamemode adventure @a");
			server.runCommand("tp @a " + x + " " + y + " " + z);
			context.waitTicks(20);

			// A seven-player game: the real player and six others. With the Carpet mod installed (gradlew
			// runWorldCheckPlayers) the six are Carpet's fake players: real players on the server, each with a body, so
			// seating, the shows and game modes act on all seven. Without it they are stand-ins who are "offline".
			Actor me = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				return new Actor(p.getUUID(), p.getScoreboardName(), false);
			});
			boolean fakePlayers = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet");
			List<Actor> bots = new ArrayList<>();
			for (int i = 1; i <= 6; i++) {
				String name = "Bot" + i;
				UUID id = UUID.randomUUID();
				if (fakePlayers) {
					server.runCommand("player " + name + " spawn at " + (x - 3 + i) + " " + y + " " + (z + 5));
					context.waitTicks(10);
					UUID spawned = server.computeOnServer(s -> {
						ServerPlayer p = s.getPlayerList().getPlayerByName(name);
						return p == null ? null : p.getUUID();
					});
					if (spawned == null) {
						findings.add("Carpet didn't spawn the fake player " + name);
					} else {
						id = spawned;
					}
				}
				bots.add(new Actor(id, name, false));
			}
			if (fakePlayers) {
				server.runCommand("gamemode adventure @a");
			}
			onController(server, c -> {
				c.newGame(STORYTELLER, "tb");
				c.addPlayer(STORYTELLER, me.id(), me.name());
				for (Actor bot : bots) {
					c.addPlayer(STORYTELLER, bot.id(), bot.name());
					if (!fakePlayers) {
						c.playerLeft(bot.id());
					}
				}
				// Fixed characters, so the executions below never execute the Demon (which would end the game).
				String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator", "librarian", "chef"};
				c.assign(STORYTELLER, me.name(), characters[0]);
				for (int i = 0; i < bots.size(); i++) {
					c.assign(STORYTELLER, bots.get(i).name(), characters[i + 1]);
				}
				c.setCircle(STORYTELLER, "minecraft:overworld", x, y, z);
				c.start(STORYTELLER);
			});
			context.waitTicks(30);
			expect(server, "after the game starts", 7);
			expectSeated(server, me, true, "seated when the game starts");
			if (fakePlayers) {
				for (Actor bot : bots) {
					expectSeated(server, bot, true, "seated when the game starts");
				}
			}
			lookAtCentre(server, me, x, y, z);
			context.waitTicks(10);
			shot(context, "1-night-seated");
			playerInput(context, server, me);

			// Day: a death, a nomination with raised hands, and a player marked for execution.
			onController(server, c -> {
				c.next(STORYTELLER);
				c.kill(STORYTELLER, "Bot2");
				c.nominate(STORYTELLER, "Bot1", "Bot4");
				c.vote(me, true);
				for (Actor bot : List.of(bots.get(0), bots.get(2), bots.get(4), bots.get(5))) {
					c.vote(bot, true);
				}
			});
			context.waitTicks(20);
			shot(context, "2-nominated-hands-up");
			// The boss-bar timer: nominations are timed, so this player (with the client mod) sees the bar.
			// Fake players have no client mod: they get the other bar, which carries the setup count in its title.
			List<List<String>> bar = server.computeOnServer(s -> ClocktowerServer.timerBarViewers());
			if (!bar.get(0).equals(List.of(me.name())) || bar.get(1).size() != (fakePlayers ? bots.size() : 0)) {
				findings.add("the timer bar should show to " + me.name() + " (client mod) "
					+ (fakePlayers ? "and the plain one to the six fake players" : "only") + "; it shows to " + bar);
			}
			onController(server, c -> c.toggleHud(me, "hud"));
			context.waitTicks(10);
			if (server.computeOnServer(s -> ClocktowerServer.timerBarViewers()).get(0).contains(me.name())) {
				findings.add("the timer bar still showed after turning the HUD off");
			}
			onController(server, c -> c.toggleHud(me, "hud"));
			onController(server, c -> c.closeVote(STORYTELLER));
			context.waitTicks(20);
			shot(context, "3-marked-for-execution-and-dead");

			// Nominations keep players seated: stand up and expect to be sat down again.
			server.runCommand("ride " + me.id() + " dismount");
			context.waitTicks(5);
			command(server, "tp " + me.id() + " " + x + " " + y + " " + z);
			context.waitTicks(45);
			expectSeated(server, me, true, "put back on the cushion during nominations");

			// The voting clock: countdown, then the hand goes round.
			onController(server, c -> {
				c.nominate(STORYTELLER, "Bot3", "Bot5");
				c.vote(me, true);
				c.vote(bots.get(0), true);
				c.startClock(STORYTELLER);
			});
			lookAtCentre(server, me, x, y, z);
			context.waitTicks(30);
			shot(context, "4-clock-countdown");
			context.waitTicks(90);
			shot(context, "5-clock-hand-moving");
			context.waitTicks(120);
			// The count stays over the voters' heads after the vote. Look at Bot1 (the next seat clockwise), who voted second.
			double[] bot1 = server.computeOnServer(srv -> {
				double r = dev.clocktower.server.Settings.defaults().circle().radiusFor(7);
				double a = 2 * Math.PI / 7;
				return new double[] {x + 0.5 + r * Math.sin(a), z + 0.5 - r * Math.cos(a)};
			});
			server.runCommand("rotate " + me.id() + " facing " + bot1[0] + " " + (y + 1.2) + " " + bot1[1]);
			context.waitTicks(4);
			shot(context, "5b-vote-count-over-a-voter");
			String count = server.computeOnServer(srv -> {
				for (Entity e : srv.overworld().getAllEntities()) {
					if (e.entityTags().contains("ct_count") && e.entityTags().contains("ct_s2")
						&& e instanceof net.minecraft.world.entity.Display.TextDisplay text) {
						return text.getText().getString();
					}
				}
				return "(no count entity)";
			});
			if (!count.equals("2")) {
				findings.add("Bot1 voted second, but the number over their head is \"" + count + "\"");
			}

			// ---------------------------------------------------------------- the shows
			// Watched as a spectator, from a little above the seats, so the camera stays where it's put. Only the real
			// player is the camera: fake players stay in their seats, in adventure mode, like players at a table.
			String camera = "tp " + me.id() + " " + (x + 3.7) + " " + (y + 1.9) + " " + (z + 3.1) + " facing " + (x + 0.5) + " " + (y + 0.7) + " " + (z + 0.5);
			command(server, "gamemode spectator " + me.name());

			// Dusk: the marked player is executed at the centre, with the axe: struck down, in a pool of blood.
			onController(server, c -> {
				c.handleAction(STORYTELLER, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"style\":\"axe\"}}}");
				c.next(STORYTELLER);
			});
			command(server, camera);
			film(context, "6-axe-dies", 166, 40, 88, 98, 124);
			expectNone(server, "ct_exec", "the axe execution");
			if (fakePlayers) {
				// Bot4 was marked, so it was them: a spectator for the show, then back as they were.
				expectMode(server, bots.get(3), "adventure", "after their execution at dusk");
				expectSeated(server, bots.get(3), true, "back in their seat after their execution at dusk");
			}

			// From above, at night (nobody is kept seated then).
			command(server, "tp " + me.id() + " " + (x + 0.5) + " " + (y + 11) + " " + (z + 0.5) + " 180 90");
			context.waitTicks(30);
			shot(context, "9-from-above");

			// Every other style, each on a new day. Bot5 is executed, and quietly revived after.
			// Each dies, with a moment of their fear before it; and each is spared: the totem popping out of them, with their
			// name in gold, and their joy after.
			Object[][] styles = {
				{"guillotine", true, new int[] {60, 97, 116}}, {"guillotine", false, new int[] {60, 100, 104, 132}},
				{"pyre", true, new int[] {60, 100, 119, 132, 142}}, {"pyre", false, new int[] {60, 100, 104, 132}},
				{"anvil", true, new int[] {60, 88, 99, 120, 130}}, {"anvil", false, new int[] {60, 99, 104, 132}},
				{"judgement", true, new int[] {66, 86, 93, 100, 120, 128}}, {"judgement", false, new int[] {66, 100, 104, 134}},
				{"hanging", true, new int[] {60, 97, 112}}, {"hanging", false, new int[] {60, 100, 104, 134}},
				{"drowning", true, new int[] {60, 86, 112}}, {"drowning", false, new int[] {60, 98, 104, 132}},
				{"crucifixion", true, new int[] {34, 74, 104}}, {"crucifixion", false, new int[] {60, 104, 120, 132}},
				{"gas_chamber", true, new int[] {60, 86, 104, 120}}, {"gas_chamber", false, new int[] {60, 96, 118, 134}},
				{"firing_squad", true, new int[] {60, 93, 100, 120}}, {"firing_squad", false, new int[] {60, 94, 108, 134}},
				{"electrocution", true, new int[] {44, 80, 96, 102, 128}}, {"electrocution", false, new int[] {60, 94, 104, 134}},
				{"impalement", true, new int[] {40, 80, 97, 104, 124}}, {"impalement", false, new int[] {60, 96, 104, 140}},
				{"boiling", true, new int[] {40, 80, 94, 104, 132}}, {"boiling", false, new int[] {60, 96, 110, 132}},
				{"burial", true, new int[] {28, 60, 80, 96, 126}}, {"burial", false, new int[] {60, 100, 116, 132}},
				{"axe", false, new int[] {60, 100, 104, 132}}};
			int number = 10;
			for (Object[] style : styles) {
				boolean dies = (boolean) style[1];
				onController(server, c -> {
					c.next(STORYTELLER);
					c.handleAction(STORYTELLER, "{\"a\":\"execute\",\"seat\":6,\"survives\":" + !dies + ",\"style\":\"" + style[0] + "\"}");
				});
				command(server, camera);
				context.waitTicks(20);
				int standIns = countTagged(server, "ct_condemned");
				if (standIns != 1) {
					findings.add(style[0] + ": expected the condemned's stand-in at the centre, found " + standIns);
				}
				if (fakePlayers) {
					expectMode(server, bots.get(4), "spectator", "during their " + style[0] + " execution");
				}
				film(context, number + "-" + style[0] + (dies ? "-dies" : "-survives"), 146, shifted((int[]) style[2], -20));
				expectNone(server, "ct_exec", "the " + style[0] + " execution");
				if (fakePlayers) {
					expectMode(server, bots.get(4), "adventure", "after their " + style[0] + " execution");
					expectSeated(server, bots.get(4), true, "back in their seat after their " + style[0] + " execution");
				}
				quietRevive(server, "Bot5");
				onController(server, c -> c.next(STORYTELLER));
				number++;
			}

			// Deaths in the night, one style each night: Bot6 (seat 7, next to this player) dies, and is shown dying at dawn
			// in their seat. After the first, their revival is watched too.
			double r7 = dev.clocktower.server.Settings.defaults().circle().radiusFor(7);
			double a7 = 2 * Math.PI * 6 / 7;
			double seat7x = x + 0.5 + r7 * Math.sin(a7);
			double seat7z = z + 0.5 - r7 * Math.cos(a7);
			// Watched from across the circle, a little above the seats.
			String seatCamera = "tp " + me.id() + " " + (x + 0.5 - (seat7x - x - 0.5) * 0.75) + " " + (y + 2.4) + " " + (z + 0.5 - (seat7z - z - 0.5) * 0.75)
				+ " facing " + seat7x + " " + (y + 1.3) + " " + seat7z;
			// The clock tower is up behind the seat: watched from further across the circle, and higher.
			double outX = (seat7x - x - 0.5) / r7;
			double outZ = (seat7z - z - 0.5) / r7;
			String towerCamera = "tp " + me.id() + " " + (x + 0.5 - outX * r7 * 0.55) + " " + (y + 3.4) + " " + (z + 0.5 - outZ * r7 * 0.55)
				+ " facing " + (seat7x + outX * 1.3) + " " + (y + 2.9) + " " + (seat7z + outZ * 1.3);
			Object[][] deaths = {{"reaper", new int[] {20, 46, 52, 68}}, {"crows", new int[] {40, 52, 57, 66}}, {"ghost", new int[] {14, 30, 60}},
				{"clock", new int[] {12, 30, 44, 55, 62, 70}}};
			int deathShot = 24;
			for (Object[] death : deaths) {
				onController(server, c -> {
					c.handleAction(STORYTELLER, "{\"a\":\"settings\",\"changes\":{\"nightDeaths\":{\"automatic\":true,\"style\":\"" + death[0] + "\"}}}");
					c.kill(STORYTELLER, "Bot6");
					c.next(STORYTELLER); // dawn
				});
				command(server, death[0].equals("clock") ? towerCamera : seatCamera);
				// The show starts 40 ticks after dawn.
				context.waitTicks(48);
				if (fakePlayers) {
					expectMode(server, bots.get(5), "spectator", "during their " + death[0] + " death in the night");
				}
				filmFrom(context, deathShot + "-night-" + death[0], 48, 150, shifted((int[]) death[1], 40));
				expectNone(server, "ct_night", "the " + death[0] + " night death");
				if (fakePlayers) {
					expectMode(server, bots.get(5), "adventure", "after their " + death[0] + " death in the night");
					expectSeated(server, bots.get(5), true, "back in their seat after their " + death[0] + " death in the night");
				}
				if (deathShot == 24) {
					onController(server, c -> c.revive(STORYTELLER, "Bot6"));
					// The last show sat this player down again: the camera goes back across the circle, out of their seat.
					command(server, "ride " + me.name() + " dismount");
					command(server, seatCamera);
					context.waitTicks(12);
					if (fakePlayers) {
						expectMode(server, bots.get(5), "spectator", "during their revival");
					}
					filmFrom(context, "28-revive", 12, 112, 20, 46, 63, 70, 80, 90);
					expectNone(server, "ct_revive", "the revival");
					if (fakePlayers) {
						expectMode(server, bots.get(5), "adventure", "after their revival");
						expectSeated(server, bots.get(5), true, "back in their seat after their revival");
					}
				} else {
					quietRevive(server, "Bot6");
				}
				onController(server, c -> c.next(STORYTELLER)); // night again
				deathShot++;
			}

			// Two deaths in one night are shown one after the other: Bot1's (seat 2) first, then Bot6's (seat 7). Everyone
			// watches as a spectator, with a stand-in in their chair, until the last show is over.
			onController(server, c -> {
				c.kill(STORYTELLER, "Bot1");
				c.kill(STORYTELLER, "Bot6");
				c.next(STORYTELLER); // dawn
			});
			command(server, "tp " + me.id() + " " + (x + 0.5) + " " + (y + 10) + " " + (z + 0.5) + " 180 90");
			context.waitTicks(70);
			if (fakePlayers) {
				expectMode(server, bots.get(0), "spectator", "during their death in the night, the first of two");
				expectMode(server, bots.get(5), "spectator", "watching the first of two deaths in the night");
				expectSeated(server, bots.get(5), false, "out of their seat while they watch the first of two deaths in the night");
				if (countTagged(server, "ct_standin_s7") != 1) {
					findings.add("while Bot6 watched the first of two deaths in the night, no stand-in sat in their seat");
				}
			}
			filmFrom(context, "27b-two-night-deaths", 70, 250, 90, 190);
			expectNone(server, "ct_night", "two deaths in one night");
			if (fakePlayers) {
				for (Actor bot : List.of(bots.get(0), bots.get(5))) {
					expectMode(server, bot, "adventure", "after two deaths in one night");
					expectSeated(server, bot, true, "back in their seat after two deaths in one night");
				}
			}
			quietRevive(server, "Bot1");
			quietRevive(server, "Bot6");
			onController(server, c -> c.next(STORYTELLER)); // night again

			// The real player: executed, then revived. They watch their own stand-in as a spectator, from where the show
			// puts them, and get their game mode and their seat back afterwards.
			server.runCommand("gamemode adventure @a");
			onController(server, c -> {
				c.next(STORYTELLER); // day
				c.handleAction(STORYTELLER, "{\"a\":\"everyone.square\"}");
			});
			context.waitTicks(20);
			expectSeated(server, me, true, "seated before their execution");
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"execute\",\"seat\":1,\"style\":\"guillotine\"}"));
			context.waitTicks(20);
			expectMode(server, me, "spectator", "during their own execution");
			// The show put them at its camera (over the front of their own seat, which stands empty) and turned them to
			// look at it from their eyes: at the guillotine, a block and a half up. Its scene is turned to face their seat
			// (the first: north of the middle), so what the camera looks at is a little west of the middle.
			expectLookingAt(server, me, x + 0.5 - 0.156, y + 1.55, z + 0.5 + 0.026, "as their own execution begins");
			film(context, "29-my-own-execution", 150, 40, 78);
			expectMode(server, me, "adventure", "after their execution");
			expectSeated(server, me, true, "back in their seat after their execution");
			onController(server, c -> c.revive(STORYTELLER, me.name()));
			context.waitTicks(20);
			expectMode(server, me, "spectator", "during their own revival");
			film(context, "29-my-own-revival", 95, 30, 44);
			expectMode(server, me, "adventure", "after their revival");
			expectSeated(server, me, true, "back in their seat after their revival");
			onController(server, c -> c.next(STORYTELLER)); // night, as the rest expects

			// Any map: three seats placed by hand off the circle, and a home for the real player.
			server.runCommand("gamemode adventure @a");
			server.runCommand("fill " + (x + 6) + " " + (y + 2) + " " + (z - 2) + " " + (x + 8) + " " + (y + 2) + " " + (z) + " minecraft:oak_planks");
			onController(server, c -> {
				dev.clocktower.server.Settings.Circle circle = c.settings().circle()
					.withSeat(0, new dev.clocktower.server.Settings.Pos(x + 7.5, y + 3, z - 0.5))
					.withSeat(2, new dev.clocktower.server.Settings.Pos(x - 4.5, y, z + 6.5))
					.withSeat(4, new dev.clocktower.server.Settings.Pos(x + 0.5, y, z - 7.5))
					.withHome(0, new dev.clocktower.server.Settings.Pos(x - 8.5, y, z - 8.5).facing(0));
				// The home has a door two blocks south of its spot, with the house to the north of it: its spot keeps
				// the way to look on arriving, south, at the door.
				dev.clocktower.server.Settings.Town town = c.settings().town()
					.withDoor(0, new dev.clocktower.server.Settings.Door(x - 8.5, y, z - 6.5, "north", 1));
				// They are the world's: written to the world's own file, by hand, as a server owner would.
				try {
					Files.writeString(ClocktowerServer.worldFile(), c.settings().withCircle(circle).withTown(town).worldJson());
				} catch (java.io.IOException e) {
					throw new IllegalStateException(e);
				}
				c.reload(STORYTELLER, ClocktowerServer::loadData);
				c.handleAction(STORYTELLER, "{\"a\":\"everyone.square\"}");
			});
			context.waitTicks(20);
			expectNear(server, me, x + 7.5, y + 3, z - 0.5, "sitting on seat 1, placed on a platform off the circle");
			expectSeated(server, me, true, "seated on a seat placed by hand");
			command(server, "gamemode spectator " + me.name());
			command(server, "tp " + me.id() + " " + (x + 0.5) + " " + (y + 14) + " " + (z + 0.5) + " 180 90");
			context.waitTicks(30);
			shot(context, "30-custom-seats-from-above");
			command(server, "gamemode adventure " + me.name());
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"everyone.home\"}"));
			context.waitTicks(10);
			expectNear(server, me, x - 8.5, y, z - 8.5, "sent home");
			// They looked north and straight down a moment ago: the home turned them to its door.
			expectFacing(server, me, 0, "turned to look the way their home's spot keeps");
			// The home's door on foot, with the key held down as a player holds it: out of the house, and in again.
			if (insideOf(server, me) == null) {
				findings.add("sent home, but the game doesn't have the player inside their home");
			}
			// Straight ahead, as they arrived: nothing turns them here but the home.
			context.getInput().holdKeyFor(options -> options.keyUp, 20);
			context.waitTicks(5);
			if (insideOf(server, me) != null) {
				findings.add("the player walked out through their home's door, but the game still has them inside " + insideOf(server, me));
			}
			context.getInput().lookAt(180, 0);
			context.getInput().holdKeyFor(options -> options.keyUp, 14);
			context.waitTicks(5);
			if (insideOf(server, me) == null) {
				findings.add("the player walked back in through their home's door, but the game doesn't have them inside");
			}
			boolean withVoice = Boolean.getBoolean("clocktower.worldcheck.voice");
			if (withVoice) {
				// Simple Voice Chat is running: going home put this player alone in their home's voice group.
				boolean available = server.computeOnServer(s -> ClocktowerServer.voiceAvailable());
				java.util.Optional<UUID> group = server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id()));
				if (!available) {
					findings.add("Simple Voice Chat is installed, but Clocktower didn't connect to it");
				} else if (group.isEmpty()) {
					findings.add("after \"Everyone home\", the player wasn't in a voice group");
				}
				shot(context, "32-voice-home-group");
				// Walking out of the home's door takes them out of its group; walking back in puts them in again.
				for (double step : new double[] {7.5, 6.5, 5.5, 4.5}) {
					// (Looking back north at the door, for the picture of it marked.)
					command(server, "tp " + me.id() + " " + (x - 8.5) + " " + y + " " + (z - step) + " 180 0");
					context.waitTicks(3);
				}
				if (server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isPresent()) {
					findings.add("after walking out of their home's door, the player was still in its voice group");
				}
				onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"doors.show\"}"));
				context.waitTicks(5);
				shot(context, "33-voice-doors-shown");
				for (double step : new double[] {5.5, 6.5, 7.5, 8.5}) {
					command(server, "tp " + me.id() + " " + (x - 8.5) + " " + y + " " + (z - step));
					context.waitTicks(3);
				}
				if (server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isEmpty()) {
					findings.add("after walking back in through their home's door at night, the player wasn't in its voice group");
				}
				context.waitTicks(dev.clocktower.server.CircleStage.DOOR_SHOWN_TICKS);
			}
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"everyone.square\"}"));
			context.waitTicks(10);
			expectNear(server, me, x + 7.5, y + 3, z - 0.5, "back in their seat from the town square");
			if (withVoice && server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isPresent()) {
				findings.add("after the town square, the player was still in a voice group");
			}

			// Following: the followed player glows for the follower only. Here the client stands in as a
			// Storyteller following seat 1 (this player), straight after its state arrives.
			String followed = context.computeOnClient(client -> {
				String before = client.shouldEntityAppearGlowing(client.player) ? "glowed before following" : null;
				ClientState.update("{\"role\":\"storyteller\",\"following\":1,\"seats\":[{\"id\":1,\"uuid\":\"" + me.id() + "\"}]}");
				boolean glows = client.shouldEntityAppearGlowing(client.player);
				ClientState.update("{\"role\":\"storyteller\",\"seats\":[{\"id\":1,\"uuid\":\"" + me.id() + "\"}]}");
				boolean stops = !client.shouldEntityAppearGlowing(client.player);
				return before != null ? before : !glows ? "didn't glow while followed" : !stops ? "still glowed after unfollowing" : null;
			});
			if (followed != null) {
				findings.add("the followed player " + followed);
			}
			if (fakePlayers) {
				// With another player in the world: following them makes them glow, and only them.
				UUID other = bots.get(0).id();
				String glow = context.computeOnClient(client -> {
					Entity them = client.level.getPlayerByUUID(other);
					if (them == null) {
						return "isn't in the client's world";
					}
					ClientState.update("{\"role\":\"storyteller\",\"following\":2,\"seats\":[{\"id\":1,\"uuid\":\"" + me.id()
						+ "\"},{\"id\":2,\"uuid\":\"" + other + "\"}]}");
					boolean glows = client.shouldEntityAppearGlowing(them);
					boolean notMe = !client.shouldEntityAppearGlowing(client.player);
					ClientState.update("{\"role\":\"storyteller\",\"seats\":[]}");
					return !glows ? "didn't glow while followed" : !notMe ? "made the follower glow too" : null;
				});
				if (glow != null) {
					findings.add("another followed player " + glow);
				}
			}

			// The Storyteller's night row, drawn from a sample state: two steps done, the next one framed.
			context.runOnClient(client -> ClientState.update("""
				{"role":"storyteller","phase":"night","hud":{"shown":true,"night":true,"timer":false,"count":[5,1,1,1]},
				 "seats":[{"id":1,"char":{"id":"empath","name":"Empath","type":"townsfolk"},"team":"good"},
				          {"id":2,"char":{"id":"poisoner","name":"Poisoner","type":"minion"},"team":"evil"},
				          {"id":3,"char":{"id":"washerwoman","name":"Washerwoman","type":"townsfolk"},"team":"good"}],
				 "nightSheet":[{"kind":"dusk","seat":-1,"label":"Dusk","done":false},
				               {"kind":"minion_info","seat":-1,"label":"Minion info","done":true},
				               {"kind":"character","seat":2,"label":"Poisoner","done":true},
				               {"kind":"character","seat":1,"label":"Empath","done":false},
				               {"kind":"character","seat":3,"label":"Washerwoman","done":false,"dead":true},
				               {"kind":"dawn","seat":-1,"label":"Dawn","done":false}]}"""));
			context.waitTicks(3);
			context.takeScreenshot("31-hud-night-row");

			// The end of the game, as in the app but grander: the grimoire comes up in the middle, a great book, and out of
			// it flies a token for every seat, to lie face down over it with its player's name under it; the Storyteller
			// shows who won; and each player's character with a click, or all the rest one after another. A revealed
			// player's figure gets up in front of its seat and acts its character out. When everything has been shown,
			// they all take a bow, and the book shuts.
			int seated = bots.size() + 1;
			// A wrong click first, as the app's Cancel undoes: the ending is taken back before anything of it was shown.
			// Everything of it goes from the square, the game goes on, and the player sits in their seat again.
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"win.declare\",\"team\":\"evil\"}"));
			context.waitTicks(80);
			if (countTagged(server, "ct_book") == 0) {
				findings.add("the game ended, but no grimoire came up in the middle of the circle");
			}
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"show.cancel\"}"));
			context.waitTicks(30);
			if (countTagged(server, "ct_ending") != 0) {
				findings.add("the ending was taken back, but " + countTagged(server, "ct_ending") + " of its things are still in the square");
			}
			String phaseNow = context.computeOnClient(client -> ClientState.str(ClientState.ownState(), "phase", ""));
			if (phaseNow.isEmpty() || phaseNow.equals("ended")) {
				findings.add("the ending was taken back, but the game hasn't gone on (the player's grimoire says \"" + phaseNow + "\")");
			}
			expectMode(server, me, "adventure", "after the ending was taken back");
			expectSeated(server, me, true, "in their seat again after the ending was taken back");
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"win.declare\",\"team\":\"good\"}"));
			context.waitTicks(dev.clocktower.server.CircleStage.tokensSettled(seated) + 10);
			// A face, what is on it, and the name under it.
			if (countTagged(server, "ct_seat_token") != seated * 3) {
				findings.add("the game is over: expected " + seated * 3 + " parts of tokens over the seats, found " + countTagged(server, "ct_seat_token"));
			}
			// The book: two halves of four pieces and its spine, and lying open, what is written in it.
			if (countTagged(server, "ct_book") < 10 || countTagged(server, "ct_book_open") == 0) {
				findings.add("the game is over, but the grimoire doesn't lie open in the middle of the circle: " + countTagged(server, "ct_book")
					+ " pieces, " + countTagged(server, "ct_book_open") + " of them only there while it is open");
			}
			if (countTagged(server, "ct_ending_banner") != 0) {
				findings.add("who won was written over the circle before the Storyteller showed it");
			}
			context.takeScreenshot("32-ending-tokens");
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"show.result\"}"));
			context.waitTicks(30);
			// Two lines of it, as the app writes it: the side, and "HAS WON!" under it.
			if (countTagged(server, "ct_ending_banner") != 2) {
				findings.add("the Storyteller showed the result, but who won isn't written over the circle");
			}
			if (revealedInGrimoire(context, 1)) {
				findings.add("the player's grimoire shows the first seat's character before the Storyteller clicked it");
			}
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"show.character\",\"seat\":1}"));
			context.waitTicks(dev.clocktower.server.CircleStage.REVEAL_TICKS / 2);
			if (countTagged(server, "ct_ending_s1_figure") != 1 || countTagged(server, "ct_standin_s1") != 0) {
				findings.add("the first seat's character was shown, but its figure isn't on its feet in place of its stand-in");
			}
			// In the grimoires the token turns over when it does over the seat.
			if (!revealedInGrimoire(context, 1) || revealedInGrimoire(context, 2)) {
				findings.add("the first seat's character was shown, and only that: the player's grimoire should show it, and nobody else's (the first: "
					+ revealedInGrimoire(context, 1) + ", the second: " + revealedInGrimoire(context, 2) + ")");
			}
			context.takeScreenshot("33-ending-reveal");
			onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"show.characters\"}"));
			// "Remaining players": one after another, in the grimoires as in the square. (The first of them turns over
			// when its light lands; a busy computer may take a little longer to say so.)
			int firstTurned = 0;
			while (firstTurned < Controller.REVEAL_TURNS + 30 && !revealedInGrimoire(context, 2)) {
				context.waitTicks(2);
				firstTurned += 2;
			}
			if (!revealedInGrimoire(context, 2) || revealedInGrimoire(context, seated)) {
				findings.add("\"Remaining players\" should turn the tokens over in the player's grimoire one after another (just after the first of them, the"
					+ " second seat's: " + revealedInGrimoire(context, 2) + ", the last seat's: " + revealedInGrimoire(context, seated) + ")");
			}
			context.waitTicks((seated - 1) * Controller.REVEAL_GAP_TICKS + dev.clocktower.server.CircleStage.REVEAL_TICKS + 5 - firstTurned);
			if (!revealedInGrimoire(context, seated)) {
				findings.add("everyone's character was shown, but the player's grimoire hasn't turned the last seat's token over");
			}
			int figures = 0;
			for (int seat = 1; seat <= seated; seat++) {
				figures += countTagged(server, "ct_ending_s" + seat + "_figure");
				// Each reveal's lights have gone back up.
				if (countTagged(server, "ct_ending_s" + seat + "_beam") + countTagged(server, "ct_ending_s" + seat + "_side") != 0) {
					findings.add("seat " + seat + "'s reveal is over, but its light is still there");
				}
			}
			if (figures != seated) {
				findings.add("everyone's character was shown, but only " + figures + " of " + seated + " figures stand in front of their seats");
			}
			context.takeScreenshot("34-ending-everyone");
			// The curtain call: everyone bows, and the book shuts on what was written in it.
			context.waitTicks(dev.clocktower.server.CircleStage.CURTAIN_OVER - dev.clocktower.server.CircleStage.REVEAL_TICKS + 5);
			if (countTagged(server, "ct_book_open") != 0 || countTagged(server, "ct_book") != 9) {
				findings.add("everything was shown, but the grimoire hasn't shut: " + countTagged(server, "ct_book") + " pieces, "
					+ countTagged(server, "ct_book_open") + " of them only there while it is open");
			}
			int plates = 0;
			for (int seat = 1; seat <= seated; seat++) {
				plates += countTagged(server, "ct_ending_s" + seat + "_plate");
			}
			if (plates != seated * 2) {
				findings.add("expected a plate of its side's colour (two squares) under each of the " + seated + " figures, found " + plates + " squares");
			}
			context.takeScreenshot("35-ending-curtain");

			onController(server, c -> c.endGame(STORYTELLER));
			context.waitTicks(10);
			int left = server.computeOnServer(s -> count(s.overworld().getAllEntities()));
			if (left != 0) {
				findings.add("after the game ends, " + left + " circle entities are still there");
			}
			for (String failure : ClocktowerServer.commandFailures()) {
				findings.add("command failed: " + failure);
			}
		}
		readLog();
		report();
	}

	/**
	 * Trouble that Minecraft only writes to its log: a sound the game doesn't have (nothing plays, nobody notices),
	 * or an entity summoned with data it complains about.
	 */
	private void readLog() {
		Path log = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
		java.util.Set<String> seen = new java.util.LinkedHashSet<>();
		try {
			for (String line : Files.readAllLines(log)) {
				for (String trouble : List.of("Unable to play unknown soundEvent", "Block-attached entity at invalid position")) {
					int at = line.indexOf(trouble);
					if (at >= 0) {
						seen.add(line.substring(at));
					}
				}
			}
		} catch (IOException e) {
			findings.add("couldn't read the game's log: " + e);
		}
		seen.forEach(line -> findings.add("in the log: " + line));
	}

	/** Switches on a resource pack from the resourcepacks folder and waits for it to load. */
	private void enablePack(ClientGameTestContext context, String id) {
		boolean found = context.computeOnClient(client -> {
			client.getResourcePackRepository().reload();
			if (client.getResourcePackRepository().getSelectedIds().contains(id)) {
				return true; // still on from the last run
			}
			if (!client.getResourcePackRepository().addPack(id)) {
				return false;
			}
			client.options.updateResourcePacks(client.getResourcePackRepository());
			return true;
		});
		if (!found) {
			findings.add("the resource pack " + id + " isn't in the resourcepacks folder");
			return;
		}
		context.waitTicks(10);
		context.waitFor(client -> client.gui.overlay() == null, 2400);
		context.waitTicks(10);
		List<String> selected = context.computeOnClient(client -> List.copyOf(client.getResourcePackRepository().getSelectedIds()));
		if (!selected.contains(id)) {
			findings.add("the resource pack " + id + " was refused; selected packs: " + selected);
		}
	}

	/**
	 * Runs one of the check's own commands (the camera, mostly). One that Minecraft refuses is a finding: left
	 * unnoticed, it would quietly skew everything after it.
	 */
	private void command(TestServerContext server, String command) {
		String refused = server.computeOnServer(s -> {
			StringBuilder why = new StringBuilder();
			CommandSourceStack source = s.createCommandSourceStack().withSource(new CommandSource() {
				@Override
				public void sendSystemMessage(Component message) {
					why.append(message.getString()).append(' ');
				}

				@Override
				public boolean acceptsSuccess() {
					return false;
				}

				@Override
				public boolean acceptsFailure() {
					return true;
				}

				@Override
				public boolean shouldInformAdmins() {
					return false;
				}
			});
			s.getCommands().performPrefixedCommand(source, command);
			return why.toString().trim();
		});
		if (!refused.isEmpty()) {
			findings.add("the check's own command was refused: " + command + " -> " + refused);
		}
	}

	private static void onController(TestServerContext server, java.util.function.Consumer<Controller> action) {
		server.runOnServer(s -> action.accept(ClocktowerServer.controller()));
	}

	private static int count(Iterable<Entity> entities) {
		int n = 0;
		for (Entity e : entities) {
			if (e.entityTags().contains("clocktower")) {
				n++;
			}
		}
		return n;
	}

	/** Checks the circle's entities: a cushion, seat, label and vote count per player, plus both hands, the hub and the text. */
	private void expect(TestServerContext server, String when, int seats) {
		int found = server.computeOnServer(s -> count(s.overworld().getAllEntities()));
		// Per seat: cushion, seat, label and vote count. In the middle: two hands, the hub and the text.
		// For each seat a cushion (which is the seat), a label and a vote number; then the clock's two hands, its hub and
		// the text over it.
		int wanted = seats * (3 + dev.clocktower.server.CircleStage.CHAIR_PARTS) + 4;
		if (found != wanted) {
			findings.add(when + ": expected " + wanted + " circle entities, found " + found);
		}
	}

	private void expectSeated(TestServerContext server, Actor who, boolean seated, String what) {
		boolean riding = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p != null && p.getVehicle() != null && p.getVehicle().entityTags().contains("ct_seat");
		});
		if (riding != seated) {
			findings.add("the player was not " + what);
		}
	}

	/** The player has the first seat, north of the centre: face south and look slightly down. */
	/** What the game has this player inside of (their home, a place), or null. */
	private static String insideOf(TestServerContext server, Actor who) {
		return server.computeOnServer(s -> ClocktowerServer.controller().insideOf(who.id()).orElse(null));
	}

	/** The hotbar slot this player holds one of the game's items in ("grimoire", "hand", "ping"), or -1. */
	private static int slotOf(TestServerContext server, Actor who, String item) {
		return server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			for (int slot = 0; p != null && slot < 9; slot++) {
				if (ClocktowerServer.gameItem(p.getInventory().getItem(slot)).equals(item)) {
					return slot;
				}
			}
			return -1;
		});
	}

	/** How many of the game's items this player carries, and how many lie about in the world. */
	private static int[] gameItems(TestServerContext server, Actor who) {
		return server.computeOnServer(s -> {
			int carried = 0;
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			for (int slot = 0; p != null && slot < p.getInventory().getContainerSize(); slot++) {
				if (!ClocktowerServer.gameItem(p.getInventory().getItem(slot)).isEmpty()) {
					carried++;
				}
			}
			int lying = 0;
			for (Entity e : s.overworld().getAllEntities()) {
				if (e instanceof net.minecraft.world.entity.item.ItemEntity item && !ClocktowerServer.gameItem(item.getItem()).isEmpty()) {
					lying++;
				}
			}
			return new int[] {carried, lying};
		});
	}

	/**
	 * What a player does with their own hands, done with real key presses and mouse buttons (the rest of this check
	 * goes through the server): the grimoire item and its key open and close their grimoire, a night card comes and
	 * its answer goes back, and one of the game's items thrown away comes straight back.
	 */
	private void playerInput(ClientGameTestContext context, TestServerContext server, Actor me) {
		int book = slotOf(server, me, "grimoire");
		if (book < 0) {
			findings.add("the game has started, but the player holds no grimoire item");
		} else {
			context.runOnClient(client -> client.player.getInventory().setSelectedSlot(book));
			context.waitTicks(3);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			if (!context.computeOnClient(client -> client.gui.screen() instanceof PlayerScreen)) {
				findings.add("a right-click with the grimoire item in hand didn't open the player's grimoire");
			}
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			if (context.computeOnClient(client -> client.gui.screen() != null)) {
				findings.add("Escape didn't close the player's grimoire");
				context.runOnClient(client -> client.setScreenAndShow(null));
			}
		}
		// Its key opens it, and the same key closes it again.
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_G);
		context.waitTicks(10);
		if (!context.computeOnClient(client -> client.gui.screen() instanceof PlayerScreen)) {
			findings.add("the grimoire's key (G) didn't open the player's grimoire");
		}
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_G);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() != null)) {
			findings.add("the grimoire's key (G) didn't close the grimoire it had opened");
			context.runOnClient(client -> client.setScreenAndShow(null));
		}

		// A night card there and back: the Storyteller's card reaches this player's game, and their answer is kept
		// with what they have been told.
		int mySeat = context.computeOnClient(client -> ClientState.integer(ClientState.ownState(), "seatId", -1));
		int other = context.computeOnClient(client -> ClientState.objects(ClientState.ownState(), "seats").stream()
			.mapToInt(seat -> ClientState.integer(seat, "id", -1)).filter(id -> id != mySeat).findFirst().orElse(-1));
		onController(server, c -> c.handleAction(STORYTELLER, "{\"a\":\"card\",\"seat\":" + mySeat + ",\"card\":\"make_a_choice\",\"items\":[]}"));
		context.waitTicks(10);
		int cards = context.computeOnClient(client -> ClientState.objects(ClientState.ownState(), "nightCards").size());
		if (cards == 0) {
			findings.add("the Storyteller's night card didn't reach the player's game");
		}
		if (!context.computeOnClient(client -> client.gui.screen() instanceof NightCardScreen)) {
			findings.add("the Storyteller's night card didn't open on the player's screen");
		}
		context.runOnClient(client -> {
			com.google.gson.JsonObject answer = new com.google.gson.JsonObject();
			answer.addProperty("k", "player");
			answer.addProperty("v", String.valueOf(other));
			com.google.gson.JsonArray items = new com.google.gson.JsonArray();
			items.add(answer);
			ClientState.act("card.reply", "items", items);
		});
		context.waitTicks(10);
		List<String> told = context.computeOnClient(client -> ClientState.strings(ClientState.ownState(), "inbox"));
		if (told.isEmpty() || !told.getLast().startsWith("You answered: ")) {
			findings.add("the player's answer to a night card isn't kept with what they were told: " + told);
		}
		if (context.computeOnClient(client -> ClientState.objects(ClientState.ownState(), "nightCards").size()) <= cards) {
			findings.add("the player's answer to a night card isn't shown on their own card");
		}
		// They put the card away, as a player does.
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() != null)) {
			findings.add("Escape didn't close the player's night card");
			context.runOnClient(client -> client.setScreenAndShow(null));
			context.waitTicks(2);
		}

		// One of the game's items, thrown away (Q): it comes straight back, and never lies on the ground for someone else.
		int[] before = gameItems(server, me);
		int held = slotOf(server, me, "hand");
		if (held >= 0) {
			context.runOnClient(client -> client.player.getInventory().setSelectedSlot(held));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyDrop);
			context.waitTicks(10);
			int[] after = gameItems(server, me);
			if (after[0] != before[0] || after[1] != 0) {
				findings.add("one of the game's items was thrown away: the player carried " + before[0] + " and now carries " + after[0]
					+ ", and " + after[1] + " lie on the ground");
			}
		} else {
			findings.add("the game has started, but the player holds no raise-hand item");
		}
	}

	private void expectNear(TestServerContext server, Actor who, double x, double y, double z, String what) {
		double[] at = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? new double[] {Double.NaN, 0, 0} : new double[] {p.getX(), p.getY(), p.getZ()};
		});
		if (!(Math.abs(at[0] - x) < 0.6 && Math.abs(at[1] - y) < 1.2 && Math.abs(at[2] - z) < 0.6)) {
			findings.add("the player was not " + what + ": expected about " + x + " " + y + " " + z + ", was "
				+ String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", at[0], at[1], at[2]));
		}
	}

	/** The player looks about this way (Minecraft's yaw, in degrees), and level. */
	private void expectFacing(TestServerContext server, Actor who, double yaw, String what) {
		double[] at = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? new double[] {Double.NaN, 0} : new double[] {p.getYRot(), p.getXRot()};
		});
		double off = Math.abs(((at[0] - yaw) % 360 + 540) % 360 - 180);
		if (!(off < 3 && Math.abs(at[1]) < 3)) {
			findings.add("the player was not " + what + ": expected yaw " + yaw + " and level, was "
				+ String.format(java.util.Locale.ROOT, "yaw %.1f, pitch %.1f", at[0], at[1]));
		}
	}

	private static void lookAtCentre(TestServerContext server, Actor who, int x, int y, int z) {
		server.runCommand("rotate " + who.id() + " 0 18");
	}

	/**
	 * Films a show: a screenshot at each moment (ticks from now, rising), named after it, then waits until {@code end}.
	 */
	private static void film(ClientGameTestContext context, String name, int end, int... moments) {
		filmFrom(context, name, 0, end, moments);
	}

	/** As {@link #film}, when {@code already} ticks have gone by: the moments and {@code end} still count from the start. */
	private static void filmFrom(ClientGameTestContext context, String name, int already, int end, int... moments) {
		int now = already;
		for (int moment : moments) {
			// shot() itself takes two ticks.
			context.waitTicks(Math.max(1, moment - 2 - now));
			shot(context, name + "-" + moment);
			now = Math.max(now + 3, moment);
		}
		context.waitTicks(Math.max(1, end - now));
	}

	private static int[] shifted(int[] moments, int by) {
		int[] out = new int[moments.length];
		for (int i = 0; i < moments.length; i++) {
			out[i] = moments[i] + by;
		}
		return out;
	}

	/** Brings a dead player back without the revival show, so the next show isn't played over it. */
	private static void quietRevive(TestServerContext server, String name) {
		onController(server, c -> {
			c.handleAction(STORYTELLER, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"animation\":false}}}");
			c.revive(STORYTELLER, name);
			c.handleAction(STORYTELLER, "{\"a\":\"settings\",\"changes\":{\"execution\":{\"animation\":true}}}");
		});
	}

	/** Whether this player's own grimoire has been shown a seat's character (at the end of the game). */
	private static boolean revealedInGrimoire(ClientGameTestContext context, int seatId) {
		return context.computeOnClient(client -> ClientState.objects(ClientState.ownState(), "seats").stream()
			.anyMatch(seat -> ClientState.integer(seat, "id", -1) == seatId && ClientState.obj(seat, "revealed") != null));
	}

	private static int countTagged(TestServerContext server, String tag) {
		return server.computeOnServer(s -> {
			int n = 0;
			for (Entity e : s.overworld().getAllEntities()) {
				if (e.entityTags().contains(tag)) {
					n++;
				}
			}
			return n;
		});
	}

	private void expectNone(TestServerContext server, String tag, String what) {
		int left = countTagged(server, tag);
		if (left != 0) {
			findings.add("after " + what + ", " + left + " of its props or figures were still there");
		}
	}

	/**
	 * Whether a show has turned this player to look at a point, from their eyes, give or take two degrees. (A
	 * "tp ... facing" aims from the feet unless it is anchored at the eyes, and then they look well over the show.)
	 */
	private void expectLookingAt(TestServerContext server, Actor who, double x, double y, double z, String when) {
		String off = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			if (p == null) {
				return "offline";
			}
			net.minecraft.world.phys.Vec3 wanted = new net.minecraft.world.phys.Vec3(x, y, z).subtract(p.getEyePosition()).normalize();
			double degrees = Math.toDegrees(Math.acos(Math.clamp(p.getLookAngle().dot(wanted), -1, 1)));
			return degrees <= 2 ? null : String.format(java.util.Locale.ROOT, "%.1f degrees away (pitch %.1f)", degrees, p.getXRot());
		});
		if (off != null) {
			findings.add(who.name() + " should look at the show " + when + ", but their view is " + off);
		}
	}

	private void expectMode(TestServerContext server, Actor who, String mode, String when) {
		String actual = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? "offline" : p.gameMode.getGameModeForPlayer().getName();
		});
		if (!mode.equals(actual)) {
			findings.add(who.name() + " should be in " + mode + " mode " + when + ", but is in " + actual);
		}
	}

	private static void shot(ClientGameTestContext context, String name) {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTicks(2);
		context.takeScreenshot(name);
	}

	private void report() {
		Path out = Path.of("worldcheck-findings.txt");
		try {
			Files.writeString(out, findings.isEmpty() ? "OK: no problems found.\n" : String.join("\n", findings) + "\n", StandardCharsets.UTF_8);
		} catch (IOException e) {
			ClocktowerMod.LOGGER.error("Clocktower world check: couldn't write {}", out, e);
		}
		if (findings.isEmpty()) {
			ClocktowerMod.LOGGER.info("Clocktower world check: no problems found.");
			return;
		}
		findings.forEach(f -> ClocktowerMod.LOGGER.error("Clocktower world check: {}", f));
		throw new AssertionError("Clocktower world check found " + findings.size() + " problem(s); see " + out.toAbsolutePath());
	}
}
