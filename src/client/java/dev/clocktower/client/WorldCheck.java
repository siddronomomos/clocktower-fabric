package dev.clocktower.client;

import dev.clocktower.ClocktowerMod;
import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.mc.ClocktowerServer;
import dev.clocktower.server.Actor;
import dev.clocktower.server.CircleStage;
import dev.clocktower.server.Settings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Development only ({@code gradlew runWorldCheck}): plays a short game in a real
 * single-player world, through the real controller, and checks what the circle does there.
 *
 * <p>It checks that every command the circle runs is accepted by the game, that the cushions,
 * labels and clock hand exist, that the player is seated and put back when they stand up during
 * nominations, that every show (executions, deaths in the night, revivals) leaves nothing behind and
 * gives its player their game mode and seat back, that a show turns its player to look at it, and it
 * saves screenshots of each stage to {@code run/worldcheck/screenshots}.
 *
 * <p>The other six players are names who aren't online. With the Carpet mod installed
 * ({@code gradlew runWorldCheckPlayers}) they are Carpet's fake players instead: real players as far as the
 * server can tell, so seating, shows and game modes are checked on seven bodies. Neither replaces a game
 * with real people. Never runs in normal play: Fabric only calls it with {@code -Dfabric.client.gametest}.
 *
 * <p>The game is played from the top of {@link #runTest} down, a part at a time. What a check can do in a world,
 * and ask of it, is {@link WorldProbe}'s.
 */
public final class WorldCheck extends WorldProbe implements FabricClientGameTest {
	/** A show to film: its style, whether its player dies of it, and the moments (ticks into it) worth a picture. */
	private record Take(String style, boolean dies, int... moments) {
	}

	/** The middle of the circle, on the floor this check lays. */
	private int x;
	private int y;
	private int z;
	/** The real player, in the first seat; and the six others, in theirs. */
	private Actor me;
	private final List<Actor> bots = new ArrayList<>();
	/** Whether the six others are Carpet's fake players, with bodies in the world: else they are names who aren't online. */
	private boolean fakePlayers;
	/** Seats are numbered in the order players are added: the real player's is 1, and BotN's is N + 1. */
	private static final int MY_SEAT = 1;

	private static int seatOfBot(int n) {
		return MY_SEAT + n;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		String pack = System.getProperty("clocktower.worldcheck.pack");
		if (pack != null && !pack.isBlank()) {
			enablePack(pack);
		}
		// Every run starts from the mod's own settings. This check picks styles for the shows, which are saved to
		// settings.json like any Storyteller's; left there, the next run would start with them.
		try {
			Files.deleteIfExists(ClocktowerServer.configDir().resolve(Settings.FILE_NAME));
		} catch (IOException e) {
			findings.add("couldn't reset the check's settings.json: " + e);
		}
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			enter(world);
			layTheFloor();
			startTheGame();
			playerInput();
			theDay();
			executions();
			deathsInTheNight();
			twoDeathsInOneNight();
			ownExecutionAndRevival();
			anExplosionAndEveryonePoints();
			aSecretVote();
			seatsAndAHomeByHand();
			following();
			nightRow();
			choosingCharacters();
			theEnding();
			endTheGame();
			leaveDuringAGame();
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			enter(world);
			backWithoutTheGame();
		}
		readLog();
		report();
	}

	private void enter(TestSingleplayerContext world) {
		server = world.getServer();
		world.getConnection().waitForChunksRender();
	}

	/** A flat floor to play on, early in the morning: the middle of it is where the circle goes. */
	private void layTheFloor() {
		double[] at = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			return new double[] {Math.floor(p.getX()), Math.floor(p.getY()) + 20, Math.floor(p.getZ())};
		});
		x = (int) at[0];
		y = (int) at[1];
		z = (int) at[2];
		server.runCommand("fill " + (x - 9) + " " + (y - 1) + " " + (z - 9) + " " + (x + 9) + " " + (y - 1) + " " + (z + 9) + " minecraft:smooth_stone");
		server.runCommand("time set day");
		server.runCommand("weather clear");
		// Peaceful, as many play it: a show that summons a monster fails there.
		server.runCommand("difficulty peaceful");
		server.runCommand("gamemode adventure @a");
		server.runCommand("tp @a " + x + " " + y + " " + z);
		context.waitTicks(20);
	}

	/**
	 * A seven-player game: the real player and six others. With the Carpet mod installed (gradlew
	 * runWorldCheckPlayers) the six are Carpet's fake players: real players on the server, each with a body, so
	 * seating, the shows and game modes act on all seven. Without it they are stand-ins who are "offline".
	 */
	private void startTheGame() {
		me = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			return new Actor(p.getUUID(), p.getScoreboardName(), false);
		});
		fakePlayers = FabricLoader.getInstance().isModLoaded("carpet");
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
		onController(c -> {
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
			c.assign(STORYTELLER, MY_SEAT, characters[0]);
			for (int i = 0; i < bots.size(); i++) {
				c.assign(STORYTELLER, seatOfBot(i + 1), characters[i + 1]);
			}
			c.setCircle(STORYTELLER, "minecraft:overworld", x, y, z);
			c.start(STORYTELLER);
		});
		context.waitTicks(30);
		expectCircle("after the game starts", 7);
		expectSeated(me, true, "seated when the game starts");
		if (fakePlayers) {
			for (Actor bot : bots) {
				expectSeated(bot, true, "seated when the game starts");
			}
		}
		lookAtCentre(me);
		context.waitTicks(60);
		expectSky(18000, "in the first night");
		shot("1-night-seated");
	}

	/** Day: a death, a nomination with raised hands, and a player marked for execution; then the voting clock. */
	private void theDay() {
		onController(c -> {
			c.next(STORYTELLER);
			c.kill(STORYTELLER, seatOfBot(2));
			c.nominate(STORYTELLER, seatOfBot(1), seatOfBot(4));
			c.vote(me, true);
			for (Actor bot : List.of(bots.get(0), bots.get(2), bots.get(4), bots.get(5))) {
				c.vote(bot, true);
			}
		});
		context.waitTicks(20);
		shot("2-nominated-hands-up");
		// The boss-bar timer: nominations are timed, so this player (with the client mod) sees the bar.
		// Fake players have no client mod: they get the other bar, which carries the setup count in its title.
		List<List<String>> bar = server.computeOnServer(s -> ClocktowerServer.timerBarViewers());
		if (!bar.get(0).equals(List.of(me.name())) || bar.get(1).size() != (fakePlayers ? bots.size() : 0)) {
			findings.add("the timer bar should show to " + me.name() + " (client mod) "
				+ (fakePlayers ? "and the plain one to the six fake players" : "only") + "; it shows to " + bar);
		}
		onController(c -> c.toggleHud(me, "hud"));
		context.waitTicks(10);
		if (server.computeOnServer(s -> ClocktowerServer.timerBarViewers()).get(0).contains(me.name())) {
			findings.add("the timer bar still showed after turning the HUD off");
		}
		onController(c -> c.toggleHud(me, "hud"));
		onController(c -> c.closeVote(STORYTELLER));
		context.waitTicks(50);
		expectSky(6000, "by day");
		shot("3-marked-for-execution-and-dead");

		// Nominations keep players seated: stand up and expect to be sat down again.
		server.runCommand("ride " + me.id() + " dismount");
		context.waitTicks(5);
		command("tp " + me.id() + " " + x + " " + y + " " + z);
		context.waitTicks(45);
		expectSeated(me, true, "put back on the cushion during nominations");

		// The voting clock: countdown, then the hand goes round.
		onController(c -> {
			c.nominate(STORYTELLER, seatOfBot(3), seatOfBot(5));
			c.vote(me, true);
			c.vote(bots.get(0), true);
			c.startClock(STORYTELLER);
		});
		lookAtCentre(me);
		context.waitTicks(30);
		shot("4-clock-countdown");
		context.waitTicks(90);
		shot("5-clock-hand-moving");
		context.waitTicks(120);
		// The count stays over the voters' heads after the vote. Look at Bot1 (the next seat clockwise), who voted second.
		double[] bot1 = server.computeOnServer(srv -> {
			double r = Settings.defaults().circle().radiusFor(7);
			double a = 2 * Math.PI / 7;
			return new double[] {x + 0.5 + r * Math.sin(a), z + 0.5 - r * Math.cos(a)};
		});
		server.runCommand("rotate " + me.id() + " facing " + bot1[0] + " " + (y + 1.2) + " " + bot1[1]);
		context.waitTicks(4);
		shot("5b-vote-count-over-a-voter");
		String count = server.computeOnServer(srv -> {
			for (Entity e : srv.overworld().getAllEntities()) {
				if (e.entityTags().contains("ct_count") && e.entityTags().contains("ct_s2")
					&& e instanceof Display.TextDisplay text) {
					return text.getText().getString();
				}
			}
			return "(no count entity)";
		});
		if (!count.equals("2")) {
			findings.add("Bot1 voted second, but the number over their head is \"" + count + "\"");
		}
	}

	/**
	 * The shows begin: every style of execution, dying and spared. They are watched as a spectator, from a little above
	 * the seats, so the camera stays where it's put. Only the real player is the camera: fake players stay in their
	 * seats, in adventure mode, like players at a table.
	 */
	private void executions() {
		String camera = "tp " + me.id() + " " + (x + 3.7) + " " + (y + 1.9) + " " + (z + 3.1) + " facing " + (x + 0.5) + " " + (y + 0.7) + " " + (z + 0.5);
		command("gamemode spectator " + me.name());

		// Dusk: the marked player is executed at the centre, with the axe: struck down, in a pool of blood.
		onController(c -> {
			c.handleAction(STORYTELLER, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
			c.next(STORYTELLER);
		});
		command(camera);
		film("6-axe-dies", 166, 40, 88, 98, 124);
		expectNone("ct_exec", "the axe execution");
		if (fakePlayers) {
			// Bot4 was marked, so it was them: a spectator for the show, then back as they were.
			expectMode(bots.get(3), "adventure", "after their execution at dusk");
			expectSeated(bots.get(3), true, "back in their seat after their execution at dusk");
		}

		// From above, at night (nobody is kept seated then).
		command("tp " + me.id() + " " + (x + 0.5) + " " + (y + 11) + " " + (z + 0.5) + " 180 90");
		context.waitTicks(30);
		shot("9-from-above");

		// Every other style, each on a new day. Bot5 is executed, and quietly revived after.
		// Each dies, with a moment of their fear before it; and each is spared: the totem popping out of them, with their
		// name in gold, and their joy after.
		List<Take> styles = List.of(
			new Take("guillotine", true, 60, 97, 116), new Take("guillotine", false, 60, 100, 104, 132),
			new Take("pyre", true, 60, 100, 119, 132, 142), new Take("pyre", false, 60, 100, 104, 132),
			new Take("anvil", true, 60, 88, 99, 120, 130), new Take("anvil", false, 60, 99, 104, 132),
			new Take("judgement", true, 66, 86, 93, 100, 120, 128), new Take("judgement", false, 66, 100, 104, 134),
			new Take("hanging", true, 60, 97, 112), new Take("hanging", false, 60, 100, 104, 134),
			new Take("drowning", true, 60, 86, 112), new Take("drowning", false, 60, 98, 104, 132),
			new Take("crucifixion", true, 34, 74, 104), new Take("crucifixion", false, 60, 104, 120, 132),
			new Take("gas_chamber", true, 60, 86, 104, 120), new Take("gas_chamber", false, 60, 96, 118, 134),
			new Take("firing_squad", true, 60, 93, 100, 120), new Take("firing_squad", false, 60, 94, 108, 134),
			new Take("electrocution", true, 44, 80, 96, 102, 128), new Take("electrocution", false, 60, 94, 104, 134),
			new Take("impalement", true, 40, 80, 97, 104, 124), new Take("impalement", false, 60, 96, 104, 140),
			new Take("boiling", true, 40, 80, 94, 104, 132), new Take("boiling", false, 60, 96, 110, 132),
			new Take("burial", true, 28, 60, 80, 96, 126), new Take("burial", false, 60, 100, 116, 132),
			new Take("axe", false, 60, 100, 104, 132));
		int number = 10;
		for (Take take : styles) {
			onController(c -> {
				c.next(STORYTELLER);
				c.handleAction(STORYTELLER, new Action.Execute(seatOfBot(5), !take.dies(), take.style()));
			});
			command(camera);
			context.waitTicks(20);
			int standIns = countTagged("ct_condemned");
			if (standIns != 1) {
				findings.add(take.style() + ": expected the condemned's stand-in at the centre, found " + standIns);
			}
			if (fakePlayers) {
				expectMode(bots.get(4), "spectator", "during their " + take.style() + " execution");
			}
			film(number + "-" + take.style() + (take.dies() ? "-dies" : "-survives"), 146, shifted(take.moments(), -20));
			expectNone("ct_exec", "the " + take.style() + " execution");
			if (fakePlayers) {
				expectMode(bots.get(4), "adventure", "after their " + take.style() + " execution");
				expectSeated(bots.get(4), true, "back in their seat after their " + take.style() + " execution");
			}
			quietRevive(seatOfBot(5));
			onController(c -> c.next(STORYTELLER));
			number++;
		}
	}

	/**
	 * Deaths in the night, one style each night: Bot6 (seat 7, next to this player) dies, and is shown dying at dawn
	 * in their seat. After the first, their revival is watched too.
	 */
	private void deathsInTheNight() {
		double r7 = Settings.defaults().circle().radiusFor(7);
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
		List<Take> deaths = List.of(new Take("reaper", true, 20, 46, 52, 68), new Take("crows", true, 40, 52, 57, 66), new Take("ghost", true, 14, 30, 60),
			new Take("clock", true, 12, 30, 44, 55, 62, 70));
		int deathShot = 24;
		for (Take death : deaths) {
			onController(c -> {
				c.handleAction(STORYTELLER, new Action.UpdateSettings(new SettingsChange(new SettingsChange.NightDeaths(true, death.style()))));
				c.kill(STORYTELLER, seatOfBot(6));
				c.next(STORYTELLER); // dawn
			});
			command(death.style().equals("clock") ? towerCamera : seatCamera);
			// The show starts 40 ticks after dawn.
			context.waitTicks(48);
			if (fakePlayers) {
				expectMode(bots.get(5), "spectator", "during their " + death.style() + " death in the night");
			}
			filmFrom(deathShot + "-night-" + death.style(), 48, 150, shifted(death.moments(), 40));
			expectNone("ct_night", "the " + death.style() + " night death");
			if (fakePlayers) {
				expectMode(bots.get(5), "adventure", "after their " + death.style() + " death in the night");
				expectSeated(bots.get(5), true, "back in their seat after their " + death.style() + " death in the night");
			}
			if (deathShot == 24) {
				onController(c -> c.revive(STORYTELLER, seatOfBot(6)));
				// The last show sat this player down again: the camera goes back across the circle, out of their seat.
				command("ride " + me.name() + " dismount");
				command(seatCamera);
				context.waitTicks(12);
				if (fakePlayers) {
					expectMode(bots.get(5), "spectator", "during their revival");
				}
				filmFrom("28-revive", 12, 112, 20, 46, 63, 70, 80, 90);
				expectNone("ct_revive", "the revival");
				if (fakePlayers) {
					expectMode(bots.get(5), "adventure", "after their revival");
					expectSeated(bots.get(5), true, "back in their seat after their revival");
				}
			} else {
				quietRevive(seatOfBot(6));
			}
			onController(c -> c.next(STORYTELLER)); // night again
			deathShot++;
		}
	}

	/**
	 * Two deaths in one night are shown one after the other: Bot1's (seat 2) first, then Bot6's (seat 7). Everyone
	 * watches as a spectator, with a stand-in in their chair, until the last show is over.
	 */
	private void twoDeathsInOneNight() {
		onController(c -> {
			c.kill(STORYTELLER, seatOfBot(1));
			c.kill(STORYTELLER, seatOfBot(6));
			c.next(STORYTELLER); // dawn
		});
		command("tp " + me.id() + " " + (x + 0.5) + " " + (y + 10) + " " + (z + 0.5) + " 180 90");
		context.waitTicks(70);
		if (fakePlayers) {
			expectMode(bots.get(0), "spectator", "during their death in the night, the first of two");
			expectMode(bots.get(5), "spectator", "watching the first of two deaths in the night");
			expectSeated(bots.get(5), false, "out of their seat while they watch the first of two deaths in the night");
			if (countTagged("ct_standin_s7") != 1) {
				findings.add("while Bot6 watched the first of two deaths in the night, no stand-in sat in their seat");
			}
		}
		filmFrom("27b-two-night-deaths", 70, 250, 90, 190);
		expectNone("ct_night", "two deaths in one night");
		if (fakePlayers) {
			for (Actor bot : List.of(bots.get(0), bots.get(5))) {
				expectMode(bot, "adventure", "after two deaths in one night");
				expectSeated(bot, true, "back in their seat after two deaths in one night");
			}
		}
		quietRevive(seatOfBot(1));
		quietRevive(seatOfBot(6));
		onController(c -> c.next(STORYTELLER)); // night again
	}

	/**
	 * The real player: executed, then revived. They watch their own stand-in as a spectator, from where the show
	 * puts them, and get their game mode and their seat back afterwards.
	 */
	private void ownExecutionAndRevival() {
		server.runCommand("gamemode adventure @a");
		onController(c -> {
			c.next(STORYTELLER); // day
			c.handleAction(STORYTELLER, new Action.SeatEveryone());
		});
		context.waitTicks(20);
		expectSeated(me, true, "seated before their execution");
		onController(c -> c.handleAction(STORYTELLER, new Action.Execute(MY_SEAT, false, "guillotine")));
		context.waitTicks(20);
		expectMode(me, "spectator", "during their own execution");
		// The show put them at its camera (over the front of their own seat, which stands empty) and turned them to
		// look at it from their eyes: at the guillotine, a block and a half up. Its scene is turned to face their seat
		// (the first: north of the middle), so what the camera looks at is a little west of the middle.
		expectLookingAt(me, x + 0.5 - 0.156, y + 1.55, z + 0.5 + 0.026, "as their own execution begins");
		film("29-my-own-execution", 150, 40, 78);
		expectMode(me, "adventure", "after their execution");
		expectSeated(me, true, "back in their seat after their execution");
		onController(c -> c.revive(STORYTELLER, MY_SEAT));
		context.waitTicks(20);
		expectMode(me, "spectator", "during their own revival");
		film("29-my-own-revival", 95, 30, 44);
		expectMode(me, "adventure", "after their revival");
		expectSeated(me, true, "back in their seat after their revival");
		onController(c -> c.next(STORYTELLER)); // night, as the rest expects
	}

	/**
	 * A Boomdandy is executed: their chair blows up, and the clock's hand goes round, with everyone's eyes behind it. Then
	 * everyone points at Bot1, with the small hands before the seats, and the clock strikes them. This player, Bot1 and Bot3
	 * (the Demon) live through the explosion.
	 */
	private void anExplosionAndEveryonePoints() {
		onController(c -> {
			c.next(STORYTELLER); // day
			// (Nothing else waits to be applied: what is applied below is what comes of this.)
			forEverySuggestion(id -> c.handleAction(STORYTELLER, new Action.DismissSuggestion(id)));
			c.handleAction(STORYTELLER, new Action.Assign(seatOfBot(5), "boomdandy"));
			c.handleAction(STORYTELLER, new Action.Execute(seatOfBot(5), false, "axe"));
		});
		context.waitTicks(200);
		List<Integer> living = List.of(MY_SEAT, seatOfBot(1), seatOfBot(3));
		onController(c -> forEverySuggestion(id -> c.handleAction(STORYTELLER, new Action.ApplySuggestion(id, living))));
		context.waitTicks(20);
		expectMode(me, "spectator", "as the Boomdandy's chair is about to blow up");
		filmFrom("29b-explosion", 20, 56, 26, 31, 38, 50);
		// (A display has no eyes of its own height: they are exactly where it is, and at once.)
		String eyes = context.computeOnClient(client -> {
			Entity through = client.getCameraEntity();
			double high = client.gameRenderer.mainCamera().position().y;
			return !(through instanceof Display) ? "through " + through
				: Math.abs(high - through.getY()) > 0.05 ? "from " + high + ", not " + through.getY() + " high" : null;
		});
		if (eyes != null) {
			findings.add("as the clock's hand goes round, the player looks " + eyes);
		}
		filmFrom("29c-the-clock-goes-round", 56, 205, 64, 80, 96, 112, 128, 144, 160, 176);
		expectNone("ct_strikes", "the explosion, and the clock that went round");
		expectMode(me, "adventure", "after the explosion");
		expectSeated(me, true, "in their seat after the explosion");

		onController(c -> {
			forEverySuggestion(id -> c.handleAction(STORYTELLER, new Action.ApplySuggestion(id)));
			c.handleAction(me, new Action.Point(seatOfBot(1)));
			bots.forEach(bot -> c.handleAction(bot, new Action.Point(bot == bots.getFirst() ? MY_SEAT : seatOfBot(1))));
		});
		lookAtCentre(me);
		context.waitTicks(30);
		shot("29d-everyone-points");
		int hands = countTagged("ct_finger");
		if (hands != 7) {
			findings.add("everyone points at someone, but there are " + hands + " small hands before the seven seats");
		}
		onController(c -> {
			c.handleAction(STORYTELLER, new Action.FreezePointing());
			forEverySuggestion(id -> c.handleAction(STORYTELLER, new Action.ApplySuggestion(id)));
		});
		filmFrom("29e-the-clock-strikes", 0, 80, 12, 26, 33, 46);
		expectNone("ct_strikes", "the clock had struck whoever they pointed at");
		expectNone("ct_finger", "the pointing");
		onController(c -> {
			// (With two left alive evil would win: the game goes on all the same.)
			c.handleAction(STORYTELLER, new Action.DismissWin());
			c.handleAction(STORYTELLER, new Action.Assign(seatOfBot(5), "librarian"));
		});
		List.of(1, 2, 4, 5, 6).forEach(bot -> quietRevive(seatOfBot(bot)));
		onController(c -> c.next(STORYTELLER)); // night again
	}

	/** Does this with the number of every suggestion there can have been: with that of one that isn't waiting nothing happens. */
	private static void forEverySuggestion(IntConsumer does) {
		IntStream.range(0, 200).forEach(does);
	}

	/** A secret vote: from when its clock starts until it is over, this player's screen is dark, with their own hand on it. */
	private void aSecretVote() {
		onController(c -> {
			c.next(STORYTELLER); // day
			c.handleAction(STORYTELLER, new Action.Assign(seatOfBot(6), "organgrinder"));
			c.nominate(STORYTELLER, seatOfBot(1), seatOfBot(2));
			c.vote(bots.get(2), true);
			c.vote(bots.get(3), true);
		});
		context.waitTicks(20);
		shot("29f-secret-vote");
		onController(c -> c.startClock(STORYTELLER));
		context.waitTicks(20);
		if (!context.computeOnClient(client -> client.gui.screen() instanceof EyesClosedScreen)) {
			findings.add("the clock of a secret vote has started, but the player's screen isn't dark");
		}
		context.getInput().pressKey(InputConstants.KEY_SPACE);
		context.waitTicks(5);
		if (!context.computeOnClient(client -> ClientState.state().vote() != null && ClientState.state().vote().myHand())) {
			findings.add("in the dark of a secret vote, the space bar didn't raise the player's hand");
		}
		context.takeScreenshot("29g-eyes-closed");
		context.waitFor(client -> ClientState.state().vote() == null, 600);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() != null)) {
			findings.add("the secret vote is over, but the player's screen is still dark");
		}
		onController(c -> {
			c.handleAction(STORYTELLER, new Action.Mark(null));
			c.handleAction(STORYTELLER, new Action.Assign(seatOfBot(6), "chef"));
			c.next(STORYTELLER); // night again
		});
	}

	/**
	 * Any map: three seats placed by hand off the circle, and a home for the real player, with a door they walk out
	 * of and in through (and, with Simple Voice Chat running, its voice group).
	 */
	private void seatsAndAHomeByHand() {
		server.runCommand("gamemode adventure @a");
		server.runCommand("fill " + (x + 6) + " " + (y + 2) + " " + (z - 2) + " " + (x + 8) + " " + (y + 2) + " " + (z) + " minecraft:oak_planks");
		onController(c -> {
			Settings.Circle circle = c.settings().circle()
				.withSeat(0, new Settings.Pos(x + 7.5, y + 3, z - 0.5))
				.withSeat(2, new Settings.Pos(x - 4.5, y, z + 6.5))
				.withSeat(4, new Settings.Pos(x + 0.5, y, z - 7.5))
				.withHome(0, new Settings.Pos(x - 8.5, y, z - 8.5).facing(0));
			// The home has a door two blocks south of its spot, with the house to the north of it: its spot keeps
			// the way to look on arriving, south, at the door.
			Settings.Town town = c.settings().town()
				.withDoor(0, new Settings.Door(x - 8.5, y, z - 6.5, "north", 1));
			// They are the world's: written to the world's own file, by hand, as a server owner would.
			try {
				Files.writeString(ClocktowerServer.worldFile(), c.settings().withCircle(circle).withTown(town).worldJson());
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			c.reload(STORYTELLER, ClocktowerServer::loadData);
			c.handleAction(STORYTELLER, new Action.SeatEveryone());
		});
		context.waitTicks(20);
		expectNear(me, x + 7.5, y + 3, z - 0.5, "sitting on seat 1, placed on a platform off the circle");
		expectSeated(me, true, "seated on a seat placed by hand");
		command("gamemode spectator " + me.name());
		command("tp " + me.id() + " " + (x + 0.5) + " " + (y + 14) + " " + (z + 0.5) + " 180 90");
		context.waitTicks(30);
		shot("30-custom-seats-from-above");
		command("gamemode adventure " + me.name());
		onController(c -> c.handleAction(STORYTELLER, new Action.EveryoneHome()));
		context.waitTicks(10);
		expectNear(me, x - 8.5, y, z - 8.5, "sent home");
		// They looked north and straight down a moment ago: the home turned them to its door.
		expectFacing(me, 0, "turned to look the way their home's spot keeps");
		// The home's door on foot, with the key held down as a player holds it: out of the house, and in again.
		if (insideOf(me) == null) {
			findings.add("sent home, but the game doesn't have the player inside their home");
		}
		// Straight ahead, as they arrived: nothing turns them here but the home.
		context.getInput().holdKeyFor(options -> options.keyUp, 20);
		context.waitTicks(5);
		if (insideOf(me) != null) {
			findings.add("the player walked out through their home's door, but the game still has them inside " + insideOf(me));
		}
		context.getInput().lookAt(180, 0);
		context.getInput().holdKeyFor(options -> options.keyUp, 14);
		context.waitTicks(5);
		if (insideOf(me) == null) {
			findings.add("the player walked back in through their home's door, but the game doesn't have them inside");
		}
		boolean withVoice = Boolean.getBoolean("clocktower.worldcheck.voice");
		if (withVoice) {
			// Simple Voice Chat is running: going home put this player alone in their home's voice group.
			boolean available = server.computeOnServer(s -> ClocktowerServer.voiceAvailable());
			Optional<UUID> group = server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id()));
			if (!available) {
				findings.add("Simple Voice Chat is installed, but Clocktower didn't connect to it");
			} else if (group.isEmpty()) {
				findings.add("after \"Everyone home\", the player wasn't in a voice group");
			}
			shot("32-voice-home-group");
			// Walking out of the home's door takes them out of its group; walking back in puts them in again.
			for (double step : new double[] {7.5, 6.5, 5.5, 4.5}) {
				// (Looking back north at the door, for the picture of it marked.)
				command("tp " + me.id() + " " + (x - 8.5) + " " + y + " " + (z - step) + " 180 0");
				context.waitTicks(3);
			}
			if (server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isPresent()) {
				findings.add("after walking out of their home's door, the player was still in its voice group");
			}
			onController(c -> c.handleAction(STORYTELLER, new Action.ShowDoors()));
			context.waitTicks(5);
			shot("33-voice-doors-shown");
			for (double step : new double[] {5.5, 6.5, 7.5, 8.5}) {
				command("tp " + me.id() + " " + (x - 8.5) + " " + y + " " + (z - step));
				context.waitTicks(3);
			}
			if (server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isEmpty()) {
				findings.add("after walking back in through their home's door at night, the player wasn't in its voice group");
			}
			context.waitTicks(CircleStage.DOOR_SHOWN_TICKS);
		}
		onController(c -> c.handleAction(STORYTELLER, new Action.SeatEveryone()));
		context.waitTicks(10);
		expectNear(me, x + 7.5, y + 3, z - 0.5, "back in their seat from the town square");
		if (withVoice && server.computeOnServer(s -> ClocktowerServer.voiceGroupOf(me.id())).isPresent()) {
			findings.add("after the town square, the player was still in a voice group");
		}
	}

	/**
	 * Following: the followed player glows for the follower only. Here the client stands in as a
	 * Storyteller following seat 1 (this player), straight after its state arrives.
	 */
	private void following() {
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
	}

	/** The Storyteller's night row, drawn from a sample state: two steps done, the next one framed. */
	private void nightRow() {
		context.runOnClient(client -> ClientState.update("""
			{"role":"storyteller","phase":"night","hud":{"shown":true,"night":true,"timer":false,"count":[5,1,1,1]},
			 "seats":[{"id":1,"char":{"id":"empath","name":"Empath","type":"townsfolk"},"team":"good"},
			          {"id":2,"char":{"id":"poisoner","name":"Poisoner","type":"minion"},"team":"evil"},
			          {"id":3,"char":{"id":"washerwoman","name":"Washerwoman","type":"townsfolk"},"team":"good"}],
			 "nightSheet":[{"kind":"dusk","seat":-1,"label":"Dusk","done":false,"wakes":true},
			               {"kind":"minion_info","seat":-1,"label":"Minion info","done":true,"wakes":true},
			               {"kind":"character","seat":2,"label":"Poisoner","done":true,"wakes":true},
			               {"kind":"character","seat":1,"label":"Empath","done":false,"wakes":true},
			               {"kind":"character","seat":3,"label":"Washerwoman","done":false,"wakes":true,"dead":true},
			               {"kind":"dawn","seat":-1,"label":"Dawn","done":false,"wakes":true}]}"""));
		context.waitTicks(3);
		context.takeScreenshot("31-hud-night-row");
	}

	/** The Storyteller's box of characters, from a sample state: a click puts one in, one with the other button takes it out. */
	private void choosingCharacters() {
		context.runOnClient(client -> {
			ClientState.update("""
				{"role":"storyteller","phase":"setup","seats":[{"id":1},{"id":2},{"id":3},{"id":4},{"id":5}],
				 "characters":[{"id":"chef","name":"Chef","type":"townsfolk","ability":"You start knowing something."}]}""");
			client.setScreenAndShow(new CharactersScreen(null));
		});
		context.waitTicks(8);
		double[] chef = context.computeOnClient(client -> {
			CharactersScreen.Tile tile = ((CharactersScreen) client.gui.screen()).tiles.stream()
				.filter(t -> t.character().id().equals("chef")).findFirst().orElseThrow();
			double scale = client.getWindow().getGuiScale();
			return new double[] {(tile.x() + tile.size() / 2.0) * scale, (tile.y() + tile.size() / 2.0) * scale};
		});
		context.getInput().setCursorPos(chef[0], chef[1]);
		clickForChefs(InputConstants.MOUSE_BUTTON_LEFT, 1);
		context.takeScreenshot("32-choosing-characters");
		clickForChefs(InputConstants.MOUSE_BUTTON_RIGHT, 0);
		context.runOnClient(client -> client.setScreenAndShow(null));
	}

	private void clickForChefs(int button, int expected) {
		context.getInput().pressMouse(button);
		context.waitTicks(3);
		int chosen = context.computeOnClient(client -> client.gui.screen() instanceof CharactersScreen box ? box.bag().count("chef") : -1);
		if (chosen != expected) {
			findings.add("mouse button " + button + " on a character in the box left it chosen " + chosen + " times, not " + expected);
		}
	}

	/**
	 * The end of the game, as in the app but grander: the grimoire comes up in the middle, a great book, and out of
	 * it flies a token for every seat, to lie face down over it with its player's name under it; the Storyteller
	 * shows who won; and each player's character with a click, or all the rest one after another. A revealed
	 * player's figure gets up in front of its seat and acts its character out. When everything has been shown,
	 * they all take a bow, and the book shuts.
	 */
	private void theEnding() {
		int seated = bots.size() + 1;
		// It ends while everyone is at home: they are all brought to their seats to watch it.
		onController(c -> c.handleAction(STORYTELLER, new Action.EveryoneHome()));
		context.waitTicks(10);
		onController(c -> c.handleAction(STORYTELLER, new Action.DeclareWinner("evil", null)));
		context.waitTicks(CircleStage.tokensSettled(seated) + 10);
		expectMode(me, "spectator", "watching the end of the game, brought from their home");
		expectNear(me, x + 7.5, y + 3, z - 0.5, "at their own seat for the end of the game, brought from their home");
		if (countTagged("ct_standin_s1") != 1) {
			findings.add("the game ended while everyone was at home, but no stand-in sits in the player's seat");
		}
		// A face, what is on it, and the name under it.
		if (countTagged("ct_seat_token") != seated * 3) {
			findings.add("the game is over: expected " + seated * 3 + " parts of tokens over the seats, found " + countTagged("ct_seat_token"));
		}
		// The book: two halves of four pieces and its spine, and lying open, what is written in it.
		if (countTagged("ct_book") < 10 || countTagged("ct_book_open") == 0) {
			findings.add("the game is over, but the grimoire doesn't lie open in the middle of the circle: " + countTagged("ct_book")
				+ " pieces, " + countTagged("ct_book_open") + " of them only there while it is open");
		}
		if (countTagged("ct_ending_banner") != 0) {
			findings.add("who won was written over the circle before the Storyteller showed it");
		}
		context.takeScreenshot("32-ending-tokens");
		// It was a wrong click, as the app's Cancel undoes: the ending is taken back before anything of it was shown.
		// Everything of it goes from the square, the game goes on, and the player sits in their seat again.
		onController(c -> c.handleAction(STORYTELLER, new Action.CancelReveal()));
		context.waitTicks(30);
		if (countTagged("ct_ending") != 0) {
			findings.add("the ending was taken back, but " + countTagged("ct_ending") + " of its things are still in the square");
		}
		Phase phaseNow = context.computeOnClient(client -> ClientState.state().phase());
		if (phaseNow == null || phaseNow == Phase.ENDED) {
			findings.add("the ending was taken back, but the game hasn't gone on (the player's grimoire says " + phaseNow + ")");
		}
		expectMode(me, "adventure", "after the ending was taken back");
		expectSeated(me, true, "in their seat again after the ending was taken back");
		// Ended again, and who won is shown at once, and then two players, the last seat's first. Who won waits for the book
		// to lie open, in the grimoires as in the square; the last seat for its token, and the first seat for the last.
		onController(c -> {
			c.handleAction(STORYTELLER, new Action.DeclareWinner("good", null));
			c.handleAction(STORYTELLER, new Action.ShowResult());
			c.handleAction(STORYTELLER, new Action.RevealCharacter(seated));
			c.handleAction(STORYTELLER, new Action.RevealCharacter(1));
		});
		context.waitTicks(40);
		if (countTagged("ct_ending_banner") != 0 || resultInGrimoire()) {
			findings.add("who won was told before the book in the middle of the circle lay open (over the circle: " + countTagged("ct_ending_banner")
				+ ", in the player's grimoire: " + resultInGrimoire() + ")");
		}
		context.waitTicks(CircleStage.tokensSettled(seated) - 30);
		// Two lines of it, as the app writes it: the side, and "HAS WON!" under it.
		if (countTagged("ct_ending_banner") != 2 || !resultInGrimoire()) {
			findings.add("the Storyteller showed the result, but who won isn't written over the circle (" + countTagged("ct_ending_banner")
				+ " lines) or in the player's grimoire (" + resultInGrimoire() + ")");
		}
		// The last seat's light has landed; the first seat's comes when that one has had its moment.
		context.waitTicks(CircleStage.REVEAL_LAND);
		if (!revealedInGrimoire(seated) || revealedInGrimoire(1)) {
			findings.add("the last seat was clicked before the first, while the tokens were on their way: the player's grimoire should show it first (the"
				+ " last: " + revealedInGrimoire(seated) + ", the first: " + revealedInGrimoire(1) + ")");
		}
		context.waitTicks(CircleStage.REVEAL_EVERY + CircleStage.REVEAL_TICKS / 2 - 2 * CircleStage.REVEAL_LAND);
		if (countTagged("ct_ending_s1_figure") != 1 || countTagged("ct_standin_s1") != 0) {
			findings.add("the first seat's character was shown, but its figure isn't on its feet in place of its stand-in");
		}
		// In the grimoires the token turns over when it does over the seat.
		if (!revealedInGrimoire(1) || revealedInGrimoire(2)) {
			findings.add("the last and the first seats' characters were shown, and only those: the player's grimoire should show them, and nobody"
				+ " else's (the first: " + revealedInGrimoire(1) + ", the second: " + revealedInGrimoire(2) + ")");
		}
		context.takeScreenshot("33-ending-reveal");
		onController(c -> c.handleAction(STORYTELLER, new Action.RevealAll()));
		// "Remaining players": one after another, in the grimoires as in the square. (The first of them turns over
		// when its light lands; a busy computer may take a little longer to say so.)
		int firstTurned = 0;
		while (firstTurned < CircleStage.REVEAL_LAND + 30 && !revealedInGrimoire(2)) {
			context.waitTicks(2);
			firstTurned += 2;
		}
		if (!revealedInGrimoire(2) || revealedInGrimoire(seated - 1)) {
			findings.add("\"Remaining players\" should turn the tokens over in the player's grimoire one after another (just after the first of them, the"
				+ " second seat's: " + revealedInGrimoire(2) + ", the last of them: " + revealedInGrimoire(seated - 1) + ")");
		}
		context.waitTicks((seated - 2) * CircleStage.REVEAL_EVERY + CircleStage.REVEAL_TICKS + 5 - firstTurned);
		if (!revealedInGrimoire(seated - 1)) {
			findings.add("everyone's character was shown, but the player's grimoire hasn't turned the token of the last of them over");
		}
		int figures = 0;
		for (int seat = 1; seat <= seated; seat++) {
			figures += countTagged("ct_ending_s" + seat + "_figure");
			// Each reveal's lights have gone back up.
			if (countTagged("ct_ending_s" + seat + "_beam") + countTagged("ct_ending_s" + seat + "_side") != 0) {
				findings.add("seat " + seat + "'s reveal is over, but its light is still there");
			}
		}
		if (figures != seated) {
			findings.add("everyone's character was shown, but only " + figures + " of " + seated + " figures stand in front of their seats");
		}
		context.takeScreenshot("34-ending-everyone");
		// The curtain call: everyone bows, and the book shuts on what was written in it.
		context.waitTicks(CircleStage.CURTAIN_OVER - CircleStage.REVEAL_TICKS + 5);
		if (countTagged("ct_book_open") != 0 || countTagged("ct_book") != 9) {
			findings.add("everything was shown, but the grimoire hasn't shut: " + countTagged("ct_book") + " pieces, "
				+ countTagged("ct_book_open") + " of them only there while it is open");
		}
		int plates = 0;
		for (int seat = 1; seat <= seated; seat++) {
			plates += countTagged("ct_ending_s" + seat + "_plate");
		}
		if (plates != seated * 2) {
			findings.add("expected a plate of its side's colour (two squares) under each of the " + seated + " figures, found " + plates + " squares");
		}
		context.takeScreenshot("35-ending-curtain");
	}

	/** The game is ended: nothing of the circle is left in the world, and none of the mod's commands was refused on the way. */
	private void endTheGame() {
		onController(c -> c.endGame(STORYTELLER));
		context.waitTicks(10);
		int left = countTagged("clocktower");
		if (left != 0) {
			findings.add("after the game ends, " + left + " circle entities are still there");
		}
		// The world has kept its own time all along, and the player sees it again.
		long worldTime = server.computeOnServer(s -> s.overworld().getOverworldClockTime());
		expectSky((int) (worldTime % 24000), "once the game is closed");
		if (worldTime >= 24000) {
			findings.add("the game's nights moved the world's own time: it is " + worldTime);
		}
		for (String failure : ClocktowerServer.commandFailures()) {
			findings.add("command failed: " + failure);
		}
	}

	/** A game is on, with its items in the player's hands, when they close the world. */
	private void leaveDuringAGame() {
		onController(c -> {
			c.newGame(STORYTELLER, "tb");
			c.sameSeatsAgain(STORYTELLER);
			c.deal(STORYTELLER);
			c.start(STORYTELLER);
		});
		context.waitTicks(10);
		if (gameItems(me)[0] == 0) {
			findings.add("a second game has started, but the player holds none of its items");
		}
	}

	/** The world opened again: its game is gone, and so are the game's items the player left with. */
	private void backWithoutTheGame() {
		context.waitTicks(10);
		int kept = gameItems(me)[0];
		if (kept != 0) {
			findings.add("back in the world after its game was gone, the player still holds " + kept + " of the game's items");
		}
	}

	/**
	 * What a player does with their own hands, done with real key presses and mouse buttons (the rest of this check
	 * goes through the server): the grimoire item and its key open and close their grimoire, a night card comes and
	 * its answer goes back, and one of the game's items thrown away comes straight back.
	 */
	private void playerInput() {
		int book = slotOf(me, "grimoire");
		if (book < 0) {
			findings.add("the game has started, but the player holds no grimoire item");
		} else {
			context.runOnClient(client -> client.player.getInventory().setSelectedSlot(book));
			context.waitTicks(3);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			if (!context.computeOnClient(client -> client.gui.screen() instanceof PlayerScreen)) {
				findings.add("a right-click with the grimoire item in hand didn't open the player's grimoire");
			}
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			if (context.computeOnClient(client -> client.gui.screen() != null)) {
				findings.add("Escape didn't close the player's grimoire");
				context.runOnClient(client -> client.setScreenAndShow(null));
			}
		}
		// Its key opens it, and the same key closes it again.
		context.getInput().pressKey(InputConstants.KEY_G);
		context.waitTicks(10);
		if (!context.computeOnClient(client -> client.gui.screen() instanceof PlayerScreen)) {
			findings.add("the grimoire's key (G) didn't open the player's grimoire");
		}
		context.getInput().pressKey(InputConstants.KEY_G);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() != null)) {
			findings.add("the grimoire's key (G) didn't close the grimoire it had opened");
			context.runOnClient(client -> client.setScreenAndShow(null));
		}

		// A night card there and back: the Storyteller's card reaches this player's game, and their answer is kept
		// with what they have been told.
		int mySeat = context.computeOnClient(client -> ClientState.state().seatId());
		int other = context.computeOnClient(client -> ClientState.state().seats().stream()
			.mapToInt(seat -> seat.id()).filter(id -> id != mySeat).findFirst().orElse(-1));
		onController(c -> c.handleAction(STORYTELLER, Action.SendMessage.to(mySeat, Action.Card.of(InfoCard.MAKE_A_CHOICE))));
		context.waitTicks(10);
		int cards = context.computeOnClient(client -> ClientState.state().nightMessages().size());
		if (cards == 0) {
			findings.add("the Storyteller's night card didn't reach the player's game");
		}
		if (!context.computeOnClient(client -> client.gui.screen() instanceof NightCardsScreen)) {
			findings.add("the Storyteller's night card didn't open on the player's screen");
		}
		context.runOnClient(client -> ClientState.send(new Action.Answer(List.of(Action.CardItem.player(other)))));
		context.waitTicks(10);
		List<String> told = context.computeOnClient(client -> ClientState.state().inbox());
		if (told.isEmpty() || !told.getLast().startsWith("You answered: ")) {
			findings.add("the player's answer to a night card isn't kept with what they were told: " + told);
		}
		if (context.computeOnClient(client -> ClientState.state().nightMessages().size()) <= cards) {
			findings.add("the player's answer to a night card isn't shown on their own card");
		}
		// They put the card away, as a player does.
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() != null)) {
			findings.add("Escape didn't close the player's night card");
			context.runOnClient(client -> client.setScreenAndShow(null));
			context.waitTicks(2);
		}

		// One of the game's items, thrown away (Q): it comes straight back, and never lies on the ground for someone else.
		int[] before = gameItems(me);
		int held = slotOf(me, "hand");
		if (held >= 0) {
			context.runOnClient(client -> client.player.getInventory().setSelectedSlot(held));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyDrop);
			context.waitTicks(10);
			int[] after = gameItems(me);
			if (after[0] != before[0] || after[1] != 0) {
				findings.add("one of the game's items was thrown away: the player carried " + before[0] + " and now carries " + after[0]
					+ ", and " + after[1] + " lie on the ground");
			}
		} else {
			findings.add("the game has started, but the player holds no raise-hand item");
		}
	}

	/**
	 * Trouble that Minecraft only writes to its log: a sound the game doesn't have (nothing plays, nobody notices),
	 * or an entity summoned with data it complains about.
	 */
	private void readLog() {
		Path log = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
		Set<String> seen = new LinkedHashSet<>();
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
