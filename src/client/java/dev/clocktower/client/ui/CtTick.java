package dev.clocktower.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Something small that is on or off, in a line of words: a square, ticked while it is on, and what it is. A click switches it. */
public final class CtTick extends ClickButton {
	/** How large the square is, and how far after its left edge the words begin. */
	private static final int SQUARE = 9;
	private static final int WORDS = SQUARE + 3;
	/** The tick, as rows of pixels ('#' filled). */
	private static final String[] TICK = {
		"......#",
		".....##",
		"#...##.",
		"##.##..",
		".###...",
		"..#....",
	};

	private final String words;
	private final boolean on;
	private final float scale;

	/** @param scale how large it is written, as the words before it are */
	public CtTick(int x, int y, String words, boolean on, float scale, Runnable onPress) {
		super(x, y, (int) Math.ceil((WORDS + Ui.font().width(words)) * scale), (int) Math.ceil(SQUARE * scale), words, onPress);
		this.words = words;
		this.on = on;
		this.scale = scale;
	}

	public CtTick tooltip(String text) {
		if (text != null && !text.isEmpty()) {
			tip(text);
		}
		return this;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
		boolean lit = isHovered() && active;
		g.pose().pushMatrix();
		g.pose().translate(getX(), getY());
		g.pose().scale(scale, scale);
		g.fill(0, 0, SQUARE, SQUARE, Ui.EDGE);
		g.outline(0, 0, SQUARE, SQUARE, lit ? Ui.GOLD : 0xFF8A7450);
		for (int row = 0; on && row < TICK.length; row++) {
			for (int column = 0; column < TICK[row].length(); column++) {
				if (TICK[row].charAt(column) == '#') {
					g.fill(column + 1, row + 1, column + 2, row + 2, Ui.GOLD);
				}
			}
		}
		g.text(Ui.font(), words, WORDS, 1, lit ? Ui.GOLD : on ? Ui.TEXT : Ui.TEXT_DIM, true);
		g.pose().popMatrix();
	}
}
