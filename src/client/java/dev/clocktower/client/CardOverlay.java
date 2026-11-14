package dev.clocktower.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the info card the Storyteller is showing this player, in the middle of the screen. */
final class CardOverlay {
	private static final long SHOW_MILLIS = 8000;

	private CardOverlay() {
	}

	static void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		ClientState.Card card = ClientState.card();
		if (card == null) {
			return;
		}
		if (System.currentTimeMillis() - card.shownAt() > SHOW_MILLIS) {
			ClientState.clearCard();
			return;
		}
		Font font = Minecraft.getInstance().font;
		int width = Math.max(160, Math.max(font.width(card.title()), font.width(card.detail())) + 24);
		int height = card.detail().isEmpty() ? 28 : 42;
		int x = (g.guiWidth() - width) / 2;
		int y = g.guiHeight() / 4;
		g.fill(x, y, x + width, y + height, 0xE0281A30);
		g.outline(x, y, width, height, 0xFFB48CFF);
		g.centeredText(font, card.title(), g.guiWidth() / 2, y + 8, 0xFFF0E0FF);
		if (!card.detail().isEmpty()) {
			g.centeredText(font, card.detail(), g.guiWidth() / 2, y + 24, 0xFFD8C8F0);
		}
	}
}
