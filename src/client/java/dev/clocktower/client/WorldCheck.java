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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Development only ({@code gradlew runWorldCheck}): plays a short game in a real
 * single-player world, through the real controller, and checks what the circle does there.
 *
 * <p>It checks that every command the circle runs is accepted by the game, that the cushions,
 * labels and clock hand exist, that the player is seated and put back when they stand up during
 * nominations, and it saves screenshots of each stage to {@code run/worldcheck/screenshots}.
 * The other six players are stand-ins who aren't online, so this doesn't replace a real
 * multiplayer test. Never runs in normal play: Fabric only calls it with {@code -Dfabric.client.gametest}.
 */
public final class WorldCheck implements FabricClientGameTest {
	private static final Actor STORYTELLER = new Actor(UUID.randomUUID(), "Storyteller", true);
	private final List<String> findings = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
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
			server.runCommand("gamemode adventure @a");
			server.runCommand("tp @a " + x + " " + y + " " + z);
			context.waitTicks(20);

			// A seven-player game: the real player and six stand-ins who are "offline".
			Actor me = server.computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				return new Actor(p.getUUID(), p.getScoreboardName(), false);
			});
			List<Actor> bots = new ArrayList<>();
			for (int i = 1; i <= 6; i++) {
				bots.add(new Actor(UUID.randomUUID(), "Bot" + i, false));
			}
			onController(server, c -> {
				c.newGame(STORYTELLER, "tb");
				c.addPlayer(STORYTELLER, me.id(), me.name());
				for (Actor bot : bots) {
					c.addPlayer(STORYTELLER, bot.id(), bot.name());
					c.playerLeft(bot.id());
				}
				c.deal(STORYTELLER);
				c.setCircle(STORYTELLER, "minecraft:overworld", x, y, z);
				c.start(STORYTELLER);
			});
			context.waitTicks(30);
			expect(server, "after the game starts", 7);
			expectSeated(server, me, true, "seated when the game starts");
			lookAtCentre(server, me, x, y, z);
			context.waitTicks(10);
			shot(context, "1-night-seated");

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
			onController(server, c -> c.closeVote(STORYTELLER));
			context.waitTicks(20);
			shot(context, "3-marked-for-execution-and-dead");

			// Nominations keep players seated: stand up and expect to be sat down again.
			server.runCommand("ride " + me.id() + " dismount");
			context.waitTicks(5);
			server.runCommand("tp " + me.id() + " " + x + " " + y + " " + z);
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

			// Dusk: the marked player is executed at the centre.
			onController(server, c -> c.next(STORYTELLER));
			context.waitTicks(45);
			shot(context, "6-execution-cage");
			context.waitTicks(55);
			shot(context, "7-execution-fire");
			context.waitTicks(70);

			// From above, at night (nobody is kept seated then).
			server.runCommand("gamemode spectator @a");
			server.runCommand("tp @a " + (x + 0.5) + " " + (y + 11) + " " + (z + 0.5) + " 180 90");
			context.waitTicks(30);
			shot(context, "8-from-above");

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
		report();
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

	/** Checks the circle's entities: a cushion, a seat and a label per player, plus the hand, hub and centre text. */
	private void expect(TestServerContext server, String when, int seats) {
		int found = server.computeOnServer(s -> count(s.overworld().getAllEntities()));
		int wanted = seats * 3 + 3;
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
	private static void lookAtCentre(TestServerContext server, Actor who, int x, int y, int z) {
		server.runCommand("rotate " + who.id() + " 0 18");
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
