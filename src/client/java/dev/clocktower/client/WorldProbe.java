package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.mc.ClocktowerServer;
import dev.clocktower.server.Actor;
import dev.clocktower.server.CircleStage;
import dev.clocktower.server.Controller;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Development only: a check's hands and eyes in a running single-player world. It runs the check's own commands, acts
 * on the controller as the Storyteller, takes pictures, and writes down whatever isn't as it should be. What is played
 * there, and what is expected of it, is the check's own ({@link WorldCheck}).
 */
abstract class WorldProbe {
	static final Actor STORYTELLER = new Actor(UUID.randomUUID(), "Storyteller", true);

	/** What wasn't as it should be, in the words the report gives it in. */
	final List<String> findings = new ArrayList<>();
	/** The client under test; and the world's server, once there is a world. */
	ClientGameTestContext context;
	TestServerContext server;

	/** Switches on a resource pack from the resourcepacks folder and waits for it to load. */
	void enablePack(String id) {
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
	void command(String command) {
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

	/** Acts on the game's controller, on the server's own thread. */
	void onController(Consumer<Controller> action) {
		server.runOnServer(s -> action.accept(ClocktowerServer.controller()));
	}

	/** Brings a dead player back without the revival show, so the next show isn't played over it. */
	void quietRevive(int seat) {
		onController(c -> {
			c.handleAction(STORYTELLER, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(false, null))));
			c.revive(STORYTELLER, seat);
			c.handleAction(STORYTELLER, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(true, null))));
		});
	}

	/** The player has the first seat, north of the centre: face south and look slightly down. */
	void lookAtCentre(Actor who) {
		server.runCommand("rotate " + who.id() + " 0 18");
	}

	/** A screenshot, with the chat cleared out of the way first. */
	void shot(String name) {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTicks(2);
		context.takeScreenshot(name);
	}

	/**
	 * Films a show: a screenshot at each moment (ticks from now, rising), named after it, then waits until {@code end}.
	 */
	void film(String name, int end, int... moments) {
		filmFrom(name, 0, end, moments);
	}

	/** As {@link #film}, when {@code already} ticks have gone by: the moments and {@code end} still count from the start. */
	void filmFrom(String name, int already, int end, int... moments) {
		int now = already;
		for (int moment : moments) {
			// shot() itself takes two ticks.
			context.waitTicks(Math.max(1, moment - 2 - now));
			shot(name + "-" + moment);
			now = Math.max(now + 3, moment);
		}
		context.waitTicks(Math.max(1, end - now));
	}

	/** A film's moments, each so many ticks later. */
	static int[] shifted(int[] moments, int by) {
		int[] out = new int[moments.length];
		for (int i = 0; i < moments.length; i++) {
			out[i] = moments[i] + by;
		}
		return out;
	}

	/** How many entities in the world carry this tag. */
	int countTagged(String tag) {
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

	/** What the game has this player inside of (their home, a place), or null. */
	String insideOf(Actor who) {
		return server.computeOnServer(s -> ClocktowerServer.controller().insideOf(who.id()).orElse(null));
	}

	/** The hotbar slot this player holds one of the game's items in ("grimoire", "hand", "ping"), or -1. */
	int slotOf(Actor who, String item) {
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
	int[] gameItems(Actor who) {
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
				if (e instanceof ItemEntity item && !ClocktowerServer.gameItem(item.getItem()).isEmpty()) {
					lying++;
				}
			}
			return new int[] {carried, lying};
		});
	}

	/** Whether this player's own grimoire has been shown a seat's character (at the end of the game). */
	boolean revealedInGrimoire(int seatId) {
		return context.computeOnClient(client -> ClientState.ownState().seats().stream()
			.anyMatch(seat -> seat.id() == seatId && seat.revealed() != null));
	}

	/** Whether this player's own grimoire says who won (at the end of the game). */
	boolean resultInGrimoire() {
		return context.computeOnClient(client -> ClientState.ownState().result() != null);
	}

	/** The circle's own entities are all there, and no more: counted {@code when}, for so many seats. */
	void expectCircle(String when, int seats) {
		int found = countTagged("clocktower");
		// For each seat a cushion (which is the seat), a label, a vote number and the parts of its chair; then the clock's
		// two hands, its hub and the text over it.
		int wanted = seats * (3 + CircleStage.CHAIR_PARTS) + 4;
		if (found != wanted) {
			findings.add(when + ": expected " + wanted + " circle entities, found " + found);
		}
	}

	/** Nothing a show tagged is left in the world, now that it is over. */
	void expectNone(String tag, String what) {
		int left = countTagged(tag);
		if (left != 0) {
			findings.add("after " + what + ", " + left + " of its props or figures were still there");
		}
	}

	/** The sun stands at this time of day in the player's own sky (6000 is noon, 18000 midnight). */
	void expectSky(int hour, String when) {
		long seen = context.computeOnClient(client -> client.level.getOverworldClockTime() % 24000);
		if (Math.abs(seen - hour) > 5) {
			findings.add(when + " the sun should stand at " + hour + " in the player's sky, but it stands at " + seen);
		}
	}

	/** The player rides their seat, or (with {@code seated} false) does not. */
	void expectSeated(Actor who, boolean seated, String what) {
		boolean riding = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p != null && p.getVehicle() != null && p.getVehicle().entityTags().contains("ct_seat");
		});
		if (riding != seated) {
			findings.add("the player was not " + what);
		}
	}

	/** The player is in this game mode ("adventure", "spectator"). */
	void expectMode(Actor who, String mode, String when) {
		String actual = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? "offline" : p.gameMode.getGameModeForPlayer().getName();
		});
		if (!mode.equals(actual)) {
			findings.add(who.name() + " should be in " + mode + " mode " + when + ", but is in " + actual);
		}
	}

	/** The player stands (or sits) about there. */
	void expectNear(Actor who, double x, double y, double z, String what) {
		double[] at = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? new double[] {Double.NaN, 0, 0} : new double[] {p.getX(), p.getY(), p.getZ()};
		});
		if (!(Math.abs(at[0] - x) < 0.6 && Math.abs(at[1] - y) < 1.2 && Math.abs(at[2] - z) < 0.6)) {
			findings.add("the player was not " + what + ": expected about " + x + " " + y + " " + z + ", was "
				+ String.format(Locale.ROOT, "%.2f %.2f %.2f", at[0], at[1], at[2]));
		}
	}

	/** The player looks about this way (Minecraft's yaw, in degrees), and level. */
	void expectFacing(Actor who, double yaw, String what) {
		double[] at = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			return p == null ? new double[] {Double.NaN, 0} : new double[] {p.getYRot(), p.getXRot()};
		});
		double off = Math.abs(((at[0] - yaw) % 360 + 540) % 360 - 180);
		if (!(off < 3 && Math.abs(at[1]) < 3)) {
			findings.add("the player was not " + what + ": expected yaw " + yaw + " and level, was "
				+ String.format(Locale.ROOT, "yaw %.1f, pitch %.1f", at[0], at[1]));
		}
	}

	/**
	 * Whether a show has turned this player to look at a point, from their eyes, give or take two degrees. (A
	 * "tp ... facing" aims from the feet unless it is anchored at the eyes, and then they look well over the show.)
	 */
	void expectLookingAt(Actor who, double x, double y, double z, String when) {
		String off = server.computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayer(who.id());
			if (p == null) {
				return "offline";
			}
			Vec3 wanted = new Vec3(x, y, z).subtract(p.getEyePosition()).normalize();
			double degrees = Math.toDegrees(Math.acos(Math.clamp(p.getLookAngle().dot(wanted), -1, 1)));
			return degrees <= 2 ? null : String.format(Locale.ROOT, "%.1f degrees away (pitch %.1f)", degrees, p.getXRot());
		});
		if (off != null) {
			findings.add(who.name() + " should look at the show " + when + ", but their view is " + off);
		}
	}
}
