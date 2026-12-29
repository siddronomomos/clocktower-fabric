package dev.clocktower.client;

import dev.clocktower.client.ui.Ui;
import java.util.List;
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
	private static final int MOST_LINES = 3;
	private static final int LINE_H = 11;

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
		int most = g.guiWidth() - 44;
		String title = Ui.fit(card.title(), most);
		List<String> detail = Ui.wrap(card.detail(), most, MOST_LINES);
		int widest = detail.stream().mapToInt(Ui.font()::width).max().orElse(0);
		int w = Math.max(160, Math.max(Ui.font().width(title), widest) + 24);
		int h = 28 + (detail.isEmpty() ? 0 : 3 + detail.size() * LINE_H);
		int x = (g.guiWidth() - w) / 2;
		int y = g.guiHeight() / 4;
		g.fill(x, y, x + w, y + h, 0xE0281A30);
		g.outline(x, y, w, h, 0xFFB48CFF);
		g.centeredText(Ui.font(), title, g.guiWidth() / 2, y + 8, 0xFFF0E0FF);
		for (int i = 0; i < detail.size(); i++) {
			g.centeredText(Ui.font(), detail.get(i), g.guiWidth() / 2, y + 24 + i * LINE_H, 0xFFD8C8F0);
		}
	}
}
