package dev.clocktower.client;

import dev.clocktower.core.Eyes;
import dev.clocktower.core.NightStep;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.client.mixin.BossBarsAccessor;
import dev.clocktower.client.ui.Ui;
import java.util.List;
import java.util.Locale;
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
 * And at the right edge an eye, while a player whose character does so has theirs open at night.
 *
 * <p>Y turns the timer and count off and on, J the night row (both changeable in Controls). (Not H: that is Simple Voice
 * Chat's key for hiding its icons, and one press would do both.)
 */
final class HudOverlay {
	/** How much of the screen's top each boss bar takes, with its name: Minecraft draws them one under another. */
	private static final int BOSS_BAR_HEIGHT = 19;
	/** The icons are 16x16 pixel art, drawn at their own size. */
	private static final int ICON = Icons.SIZE;

	private HudOverlay() {
	}

	static void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Snapshot state = ClientState.state();
		drawOpenEye(g, state);
		Snapshot.Hud hud = state.hud();
		if (hud == null) {
			return;
		}
		int width = g.guiWidth();
		// Under the boss bars that are on the screen: the game's own timer, and any a map or a datapack shows.
		int bars = bossBars(g.guiHeight());
		int y = bars > 0 ? BOSS_BAR_HEIGHT * bars + 2 : 3;
		if (hud.shown() && hud.count().size() == 4) {
			drawCount(g, width / 2, y, hud.count());
			y += 13;
		}
		if (ClientState.role() == Snapshot.Role.STORYTELLER && hud.night()) {
			drawNightRow(g, width / 2, y, state);
		}
	}

	/** While a player's eyes are open at night (the Wraith's), an eye at the right edge says so. */
	private static void drawOpenEye(GuiGraphicsExtractor g, Snapshot state) {
		if (state.eyes() != null && state.eyes().how() != Eyes.CLOSED) {
			Ui.sprite(g, eye(state.eyes().how()), g.guiWidth() - EYE - 4, (g.guiHeight() - EYE) / 2, EYE, EYE);
		}
	}

	private static final int EYE = 16;

	/** The picture of eyes that far open. */
	static String eye(Eyes how) {
		return how == Eyes.OPEN ? "eye_open" : "eye_half";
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
	private static void drawCount(GuiGraphicsExtractor g, int centreX, int y, List<Integer> count) {
		int[] colours = {Ui.TOWNSFOLK, Ui.OUTSIDER, Ui.MINION, Ui.DEMON};
		String separator = " : ";
		int w = 0;
		for (int i = 0; i < 4; i++) {
			w += Ui.font().width(String.valueOf(count.get(i))) + (i < 3 ? Ui.font().width(separator) : 0);
		}
		int x = centreX - w / 2;
		g.fill(x - 5, y - 2, x + w + 5, y + 10, 0x90000000);
		for (int i = 0; i < 4; i++) {
			String n = String.valueOf(count.get(i));
			g.text(Ui.font(), n, x, y, colours[i]);
			x += Ui.font().width(n);
			if (i < 3) {
				g.text(Ui.font(), separator, x, y, 0xFF9A9A9A);
				x += Ui.font().width(separator);
			}
		}
	}

	/** Tonight's night order as icons, dusk to dawn: what's done and what's still to do. */
	private static void drawNightRow(GuiGraphicsExtractor g, int centreX, int y, Snapshot state) {
		List<Snapshot.SheetStep> steps = state.nightSheet();
		if (state.phase() == null || !state.phase().isNight() || steps.isEmpty()) {
			return;
		}
		int step = ICON + 3;
		int w = steps.size() * step - 3;
		int x = centreX - w / 2;
		g.fill(x - 4, y - 2, x + w + 4, y + ICON + 2, 0x90000000);
		int next = nextStep(steps);
		for (int i = 0; i < steps.size(); i++) {
			drawStep(g, steps.get(i), x, y, i == next);
			x += step;
		}
	}

	/** The step the night helper is on; with it on none, the first that isn't done yet (not counting dusk), or -1. */
	private static int nextStep(List<Snapshot.SheetStep> steps) {
		int first = -1;
		for (int i = 0; i < steps.size(); i++) {
			Snapshot.SheetStep step = steps.get(i);
			if (step.current()) {
				return i;
			}
			if (first < 0 && step.kind() != NightStep.Kind.DUSK && !step.done() && step.wakes()) {
				first = i;
			}
		}
		return first;
	}

	private static void drawStep(GuiGraphicsExtractor g, Snapshot.SheetStep s, int x, int y, boolean next) {
		NightStep.Kind kind = s.kind();
		boolean done = s.done() || kind == NightStep.Kind.DUSK;
		boolean dark = done || !s.wakes();
		// Won't wake tonight (the night helper): greyed out.
		int tint = done ? 0xFF6A6A6A : !s.wakes() ? 0xFF404040 : s.dead() ? 0xFF8A8A8A : Ui.WHITE;
		switch (kind) {
			case DUSK -> symbol(g, "☾", x, y, 0xFF8A9AD0);
			case DAWN -> symbol(g, "☀", x, y, Ui.GOLD);
			case MINION_INFO -> letter(g, "M", x, y, dark ? 0xFF5A2A20 : 0xFFA8442E);
			case DEMON_INFO -> letter(g, "D", x, y, dark ? 0xFF4A1414 : 0xFF8E1E1E);
			case CHARACTER -> {
				Snapshot.Seat seat = seat(s);
				// (With no player, it is a Fabled's or a Loric's, or Lil' Monsta's.)
				Snapshot.Character character = seat == null ? Icons.characterById(NightStep.characterIn(s.key())) : seat.character();
				if (!Icons.draw(g, character, seat == null ? Icons.usualTeam(character) : seat.team(), x, y, ICON, tint)) {
					letter(g, initial(s.label()), x, y, done ? 0xFF303040 : 0xFF2E6FB0);
				}
			}
		}
		if (done && kind != NightStep.Kind.DUSK) {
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
		g.centeredText(Ui.font(), letter, x + ICON / 2 + 1, y + 4, Ui.WHITE);
	}

	private static String initial(String label) {
		return label.isEmpty() ? "?" : label.substring(0, 1).toUpperCase(Locale.ROOT);
	}

	/** The seat a step is for, whose true character it is. */
	private static Snapshot.Seat seat(Snapshot.SheetStep step) {
		for (Snapshot.Seat seat : ClientState.state().seats()) {
			if (seat.id() == step.seat()) {
				return seat;
			}
		}
		return null;
	}
}
