package dev.clocktower.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * What the Storyteller shows this player, over the world: a short notice for a few seconds ("Close your eyes"), and a
 * line while a night card is waiting to be opened (the card itself is a screen: see {@link NightCardScreen}).
 */
final class CardOverlay {
	private static final long SHOW_MILLIS = 8000;

	private CardOverlay() {
	}

	static void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Font hintFont = Minecraft.getInstance().font;
		if (ClientState.unreadCards() && Minecraft.getInstance().gui.screen() == null) {
			// A night card is waiting: one line, until they open it.
			String hint = "✉ The Storyteller sent you a night card: open your grimoire";
			int hintW = hintFont.width(hint) + 12;
			g.fill((g.guiWidth() - hintW) / 2, 30, (g.guiWidth() + hintW) / 2, 44, 0xE0281A30);
			g.centeredText(hintFont, hint, g.guiWidth() / 2, 33, 0xFFF0E0FF);
		}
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
