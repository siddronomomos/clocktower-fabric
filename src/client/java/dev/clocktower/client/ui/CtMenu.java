package dev.clocktower.client.ui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A right-click menu: a title, then rows to click. It opens at the mouse, stays on the screen, and goes
 * into a second column when it is too tall. Clicking a row runs it and closes the menu; clicking
 * anywhere else just closes it.
 */
public final class CtMenu {
	private static final int ROW = 11;
	private static final int PAD = 4;

	/** A row: a heading (no action) or something to do. */
	private record Entry(String label, Runnable action, int colour) {
		boolean heading() {
			return action == null;
		}
	}

	private final String title;
	private final List<Entry> entries = new ArrayList<>();
	private int x;
	private int y;
	private int columnW;
	private int rowsPerColumn;

	public CtMenu(String title) {
		this.title = title;
	}

	public CtMenu add(String label, Runnable action) {
		entries.add(new Entry(label, action, Ui.TEXT));
		return this;
	}

	/** A row for something drastic (kill, execute, remove), in red. */
	public CtMenu danger(String label, Runnable action) {
		entries.add(new Entry(label, action, 0xFFFF8070));
		return this;
	}

	/** A small heading between groups of rows. */
	public CtMenu heading(String label) {
		entries.add(new Entry(label, null, Ui.GOLD));
		return this;
	}

	public boolean isEmpty() {
		return entries.stream().allMatch(Entry::heading);
	}

	/** Places the menu at the mouse, kept inside the screen. */
	public CtMenu openAt(int mx, int my, int screenW, int screenH) {
		int widest = Ui.font().width(title);
		for (Entry e : entries) {
			widest = Math.max(widest, Ui.font().width(e.label()) + (e.heading() ? 0 : 6));
		}
		columnW = Math.min(widest + 2 * PAD, Math.max(80, screenW / 2 - 8));
		rowsPerColumn = Math.max(1, (screenH - 2 * PAD - ROW - 8) / ROW);
		int columns = (entries.size() + rowsPerColumn - 1) / rowsPerColumn;
		int w = width(columns);
		int h = height(columns);
		x = Math.max(2, Math.min(mx, screenW - w - 2));
		y = Math.max(2, Math.min(my, screenH - h - 2));
		return this;
	}

	/** How wide and tall the menu is, once it has been opened somewhere. */
	public int width() {
		return width(columns());
	}

	public int height() {
		return height(columns());
	}

	private int columns() {
		return Math.max(1, (entries.size() + rowsPerColumn - 1) / rowsPerColumn);
	}

	private int width(int columns) {
		return columns * columnW;
	}

	private int height(int columns) {
		int rows = columns == 1 ? entries.size() : rowsPerColumn;
		return PAD + ROW + 2 + rows * ROW + PAD;
	}

	public void draw(GuiGraphicsExtractor g, int mx, int my) {
		int columns = columns();
		int w = width(columns);
		int h = height(columns);
		Ui.sprite(g, "menu", x, y, w, h);
		g.text(Ui.font(), Ui.fit(title, w - 2 * PAD), x + PAD, y + PAD, Ui.GOLD, false);
		g.fill(x + PAD, y + PAD + ROW - 1, x + w - PAD, y + PAD + ROW, 0xFF6A5030);
		int hovered = entryAt(mx, my);
		for (int i = 0; i < entries.size(); i++) {
			Entry e = entries.get(i);
			int ex = x + (i / rowsPerColumn) * columnW;
			int ey = y + PAD + ROW + 2 + (i % rowsPerColumn) * ROW;
			if (i == hovered) {
				Ui.sprite(g, "menu_row", ex + 2, ey - 1, columnW - 4, ROW);
			}
			String text = Ui.fit(e.label(), columnW - 2 * PAD - (e.heading() ? 0 : 6));
			int colour = e.heading() ? Ui.GOLD : i == hovered ? Ui.WHITE : e.colour();
			g.text(Ui.font(), text, ex + PAD + (e.heading() ? 0 : 6), ey + 1, colour, i == hovered);
		}
	}

	private int entryAt(double mx, double my) {
		int columns = columns();
		if (!Ui.inside(mx, my, x, y, width(columns), height(columns))) {
			return -1;
		}
		int column = (int) ((mx - x) / columnW);
		int row = (int) Math.floor((my - (y + PAD + ROW + 2) + 1) / ROW);
		if (row < 0 || row >= rowsPerColumn) {
			return -1;
		}
		int i = column * rowsPerColumn + row;
		return i >= 0 && i < entries.size() && !entries.get(i).heading() ? i : -1;
	}

	public boolean contains(double mx, double my) {
		int columns = columns();
		return Ui.inside(mx, my, x, y, width(columns), height(columns));
	}

	/** Runs the row under the mouse, if any. The caller closes the menu afterwards either way. */
	public void click(double mx, double my) {
		int i = entryAt(mx, my);
		if (i >= 0) {
			entries.get(i).action().run();
		}
	}
}
