package dev.clocktower.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clocktower.client.mixin.BossBarsAccessor;
import dev.clocktower.client.ui.Ui;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The rows at the top of the screen, under the server's boss-bar timer:
 * <ol>
 *   <li><b>T : O : M : D</b>, the setup count (Townsfolk, Outsiders, Minions, Demons) for everyone in a game. It
 *       moves up to the boss bar's place when no timer is running.</li>
 *   <li>For the Storyteller at night, <b>the night's progress</b>: an icon per step of tonight's night order, from
 *       dusk on the left to dawn on the right. Done steps are dimmed and ticked, the next one has a gold frame,
 *       and the steps of dead players are greyed.</li>
 * </ol>
 * Y turns the timer and count off and on, J the night row (both changeable in Controls). (Not H: that is Simple Voice
 * Chat's key for hiding its icons, and one press would do both.)
 */
final class HudOverlay {
	/** How much of the screen's top each boss bar takes, with its name: Minecraft draws them one under another. */
	private static final int BOSS_BAR_HEIGHT = 19;
	/** The icons are 16x16 pixel art, drawn at their own size. */
	private static final int ICON = Icons.SIZE;
	private static final int TOWNSFOLK = 0xFF6AAEFF;
	private static final int OUTSIDER = 0xFF7ADCEB;
	private static final int MINION = 0xFFFF8A5A;
	private static final int DEMON = 0xFFFF3A3A;

	private HudOverlay() {
	}

	static void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		JsonObject state = ClientState.state();
		JsonObject hud = ClientState.obj(state, "hud");
		if (hud == null) {
			return;
		}
		int width = g.guiWidth();
		// Under the boss bars that are on the screen: the game's own timer, and any a map or a datapack shows.
		int bars = bossBars(g.guiHeight());
		int y = bars > 0 ? BOSS_BAR_HEIGHT * bars + 2 : 3;
		if (ClientState.bool(hud, "shown")) {
			JsonArray count = hud.has("count") && hud.get("count").isJsonArray() ? hud.getAsJsonArray("count") : null;
			if (count != null && count.size() == 4) {
				drawCount(g, width / 2, y, count);
				y += 13;
			}
		}
		if ("storyteller".equals(ClientState.role()) && ClientState.bool(hud, "night")) {
			drawNightRow(g, width / 2, y, state);
		}
	}

	/** How many boss bars Minecraft draws right now: all there are, until they would fill a third of the screen. */
	private static int bossBars(int guiHeight) {
		int all = ((BossBarsAccessor) Minecraft.getInstance().gui.hud.getBossOverlay()).clocktower$events().size();
		int drawn = 0;
		int y = 12;
		while (drawn < all) {
			drawn++;
			y += BOSS_BAR_HEIGHT;
			if (y >= guiHeight / 3) {
				break;
			}
		}
		return drawn;
	}

	/** "7 : 2 : 1 : 1" in the colours of the four character types, on a small dark plate. */
	private static void drawCount(GuiGraphicsExtractor g, int centreX, int y, JsonArray count) {
		int[] colours = {TOWNSFOLK, OUTSIDER, MINION, DEMON};
		String separator = " : ";
		int w = 0;
		for (int i = 0; i < 4; i++) {
			w += Ui.font().width(count.get(i).getAsString()) + (i < 3 ? Ui.font().width(separator) : 0);
		}
		int x = centreX - w / 2;
		g.fill(x - 5, y - 2, x + w + 5, y + 10, 0x90000000);
		for (int i = 0; i < 4; i++) {
			String n = count.get(i).getAsString();
			g.text(Ui.font(), n, x, y, colours[i]);
			x += Ui.font().width(n);
			if (i < 3) {
				g.text(Ui.font(), separator, x, y, 0xFF9A9A9A);
				x += Ui.font().width(separator);
			}
		}
	}

	/** Tonight's night order as icons, dusk to dawn: what's done and what's still to do. */
	private static void drawNightRow(GuiGraphicsExtractor g, int centreX, int y, JsonObject state) {
		String phase = ClientState.str(state, "phase", "");
		List<JsonObject> steps = ClientState.objects(state, "nightSheet");
		if (!(phase.equals("first_night") || phase.equals("night")) || steps.isEmpty()) {
			return;
		}
		int step = ICON + 3;
		int w = steps.size() * step - 3;
		int x = centreX - w / 2;
		g.fill(x - 4, y - 2, x + w + 4, y + ICON + 2, 0x90000000);
		int next = nextStep(steps);
		for (int i = 0; i < steps.size(); i++) {
			JsonObject s = steps.get(i);
			drawStep(g, s, x, y, i == next);
			x += step;
		}
	}

	/** The first step that isn't done yet (not counting dusk), or -1. */
	static int nextStep(List<JsonObject> steps) {
		for (int i = 0; i < steps.size(); i++) {
			String kind = ClientState.str(steps.get(i), "kind", "");
			boolean asleep = steps.get(i).has("wakes") && !ClientState.bool(steps.get(i), "wakes");
			if (!kind.equals("dusk") && !ClientState.bool(steps.get(i), "done") && !asleep) {
				return i;
			}
		}
		return -1;
	}

	private static void drawStep(GuiGraphicsExtractor g, JsonObject s, int x, int y, boolean next) {
		String kind = ClientState.str(s, "kind", "");
		boolean done = ClientState.bool(s, "done") || kind.equals("dusk");
		boolean dead = ClientState.bool(s, "dead");
		// Won't wake tonight (the night helper): greyed out.
		boolean asleep = s.has("wakes") && !ClientState.bool(s, "wakes");
		int tint = done ? 0xFF6A6A6A : asleep ? 0xFF404040 : dead ? 0xFF8A8A8A : 0xFFFFFFFF;
		switch (kind) {
			case "dusk" -> symbol(g, "☾", x, y, 0xFF8A9AD0);
			case "dawn" -> symbol(g, "☀", x, y, 0xFFFFD060);
			case "minion_info" -> letter(g, "M", x, y, done ? 0xFF5A2A20 : 0xFFA8442E);
			case "demon_info" -> letter(g, "D", x, y, done ? 0xFF4A1414 : 0xFF8E1E1E);
			default -> {
				JsonObject character = character(s);
				if (character == null || !Icons.draw(g, character, ClientState.str(seat(s), "team", null), x, y, ICON, tint)) {
					letter(g, initial(ClientState.str(s, "label", "?")), x, y, done ? 0xFF303040 : 0xFF2E6FB0);
				}
			}
		}
		if (done && !kind.equals("dusk")) {
			g.text(Ui.font(), "✔", x + ICON - 6, y + ICON - 7, 0xFF50E060);
		}
		if (next) {
			g.outline(x - 1, y - 1, ICON + 2, ICON + 2, Ui.GOLD);
		}
	}

	private static void symbol(GuiGraphicsExtractor g, String symbol, int x, int y, int colour) {
		g.centeredText(Ui.font(), symbol, x + ICON / 2, y + 4, colour);
	}

	private static void letter(GuiGraphicsExtractor g, String letter, int x, int y, int colour) {
		g.fill(x, y, x + ICON, y + ICON, colour);
		g.centeredText(Ui.font(), letter, x + ICON / 2 + 1, y + 4, 0xFFFFFFFF);
	}

	private static String initial(String label) {
		return label.isEmpty() ? "?" : label.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
	}

	private static JsonObject seat(JsonObject step) {
		int id = ClientState.integer(step, "seat", -1);
		for (JsonObject seat : ClientState.objects(ClientState.state(), "seats")) {
			if (ClientState.integer(seat, "id", -2) == id) {
				return seat;
			}
		}
		return null;
	}

	/** The character a step is for: the seat's true character. */
	private static JsonObject character(JsonObject step) {
		JsonObject seat = seat(step);
		return seat == null ? null : ClientState.obj(seat, "char");
	}
}
