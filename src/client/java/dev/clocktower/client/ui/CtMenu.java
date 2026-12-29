package dev.clocktower.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A right-click menu: a title, then rows to click. It opens at the mouse, stays on the screen, and goes
 * into a second column when it is too tall. Clicking a row runs it and closes the menu; clicking
 * anywhere else just closes it.
 *
 * <p>A menu can also have pages, as the app's game menu has: each {@link #page} begins one, the page shown has its
 * title in a bar along the top, and a row of tabs along the bottom switches between them (a click on a tab keeps the
 * menu open). A row may show the key that does the same thing, at its right.
 */
public final class CtMenu {
	private static final int ROW = 11;
	private static final int PAD = 4;
	private static final int TAB_H = 13;

	/** A row: a heading (no action) or something to do, on a page, with the key that does it too (or null). */
	private record Entry(String label, Runnable action, int colour, String key, int page) {
		boolean heading() {
			return action == null;
		}
	}

	/** A page: its title, and the symbol on its tab. */
	private record Page(String title, String symbol) {
	}

	private final String title;
	private final List<Entry> entries = new ArrayList<>();
	private final List<Page> pages = new ArrayList<>();
	private int shown;
	private int x;
	private int y;
	private int columnW;
	private int rowsPerColumn;

	public CtMenu(String title) {
		this.title = title;
	}

	private int currentPage() {
		return Math.max(0, pages.size() - 1);
	}

	public CtMenu add(String label, Runnable action) {
		return add(label, null, action);
	}

	/** A row with the key that does the same thing, shown at its right. */
	public CtMenu add(String label, String key, Runnable action) {
		entries.add(new Entry(label, action, Ui.TEXT, key, currentPage()));
		return this;
	}

	/** A row for something drastic (kill, execute, remove), in red. */
	public CtMenu danger(String label, Runnable action) {
		entries.add(new Entry(label, action, 0xFFFF8070, null, currentPage()));
		return this;
	}

	/** A small heading between groups of rows. */
	public CtMenu heading(String label) {
		entries.add(new Entry(label, null, Ui.GOLD, null, currentPage()));
		return this;
	}

	/** Begins a page: the rows added after it are on it. {@code symbol} is what its tab shows. */
	public CtMenu page(String pageTitle, String symbol) {
		pages.add(new Page(pageTitle, symbol));
		return this;
	}

	/** Which page is shown when the menu opens (0 for the first). */
	public CtMenu show(int page) {
		shown = Math.clamp(page, 0, Math.max(0, pages.size() - 1));
		return this;
	}

	public int shownPage() {
		return shown;
	}

	public boolean isEmpty() {
		return entries.stream().allMatch(Entry::heading);
	}

	/** The rows of the page shown (all of them, for a menu without pages). */
	private List<Entry> visible() {
		return pages.isEmpty() ? entries : entries.stream().filter(e -> e.page() == shown).toList();
	}

	private static int keyWidth(String key) {
		return key == null ? 0 : Ui.font().width(key) + 6;
	}

	/** Places the menu at the mouse, kept inside the screen. */
	public CtMenu openAt(int mx, int my, int screenW, int screenH) {
		int widest = Ui.font().width(title);
		for (Page p : pages) {
			widest = Math.max(widest, Ui.font().width(p.title()));
		}
		// As wide as the widest row of any page, so switching pages doesn't move the menu.
		for (Entry e : entries) {
			widest = Math.max(widest, Ui.font().width(e.label()) + (e.heading() ? 0 : 6) + (e.key() == null ? 0 : keyWidth(e.key()) + 6));
		}
		rowsPerColumn = Math.max(1, (screenH - 2 * PAD - ROW - 8 - (pages.isEmpty() ? 0 : TAB_H)) / ROW);
		// (In one column it has all the room it needs for its words; two of them have half the screen each.)
		boolean oneColumn = !pages.isEmpty() || entries.size() <= rowsPerColumn;
		columnW = Math.min(widest + 2 * PAD, oneColumn ? screenW - 4 : Math.max(80, screenW / 2 - 8));
		columnW = Math.max(columnW, pages.size() * 24);
		if (!pages.isEmpty()) {
			// One column, as tall as the longest page, so switching pages doesn't move the tabs.
			int longest = 1;
			for (int p = 0; p < pages.size(); p++) {
				int page = p;
				longest = Math.max(longest, (int) entries.stream().filter(e -> e.page() == page).count());
			}
			rowsPerColumn = longest;
		}
		int w = width();
		int h = height();
		x = Math.max(2, Math.min(mx, screenW - w - 2));
		y = Math.max(2, Math.min(my, screenH - h - 2));
		return this;
	}

	/** How wide and tall the menu is, once it has been opened somewhere. */
	public int width() {
		return columns() * columnW;
	}

	public int height() {
		if (!pages.isEmpty()) {
			return PAD + ROW + 2 + rowsPerColumn * ROW + PAD + TAB_H;
		}
		int rows = columns() == 1 ? entries.size() : rowsPerColumn;
		return PAD + ROW + 2 + rows * ROW + PAD;
	}

	private int columns() {
		return pages.isEmpty() ? Math.max(1, (entries.size() + rowsPerColumn - 1) / rowsPerColumn) : 1;
	}

	public void draw(GuiGraphicsExtractor g, int mx, int my) {
		int w = width();
		int h = height();
		Ui.sprite(g, "menu", x, y, w, h);
		if (pages.isEmpty()) {
			g.text(Ui.font(), Ui.fit(title, w - 2 * PAD), x + PAD, y + PAD, Ui.GOLD, false);
			g.fill(x + PAD, y + PAD + ROW - 1, x + w - PAD, y + PAD + ROW, 0xFF6A5030);
		} else {
			// The page's title in a bar fading from gold to purple, as the app's.
			int barTop = y + 2;
			int barH = ROW + 1;
			for (int i = 0; i < w - 4; i += 2) {
				g.fill(x + 2 + i, barTop, Math.min(x + w - 2, x + 4 + i), barTop + barH, blend(Ui.GOLD_FILL, 0xFF5A2A9A, i / (float) Math.max(1, w - 4)));
			}
			String pageTitle = pages.get(shown).title().toUpperCase(Locale.ROOT);
			Ui.centred(g, Ui.fit(pageTitle, w - 2 * PAD), x + w / 2, barTop + 2, 1f, Ui.WHITE, true);
		}
		List<Entry> rows = visible();
		int hovered = entryAt(mx, my);
		for (int i = 0; i < rows.size(); i++) {
			Entry e = rows.get(i);
			int ex = x + (i / rowsPerColumn) * columnW;
			int ey = y + PAD + ROW + 2 + (i % rowsPerColumn) * ROW;
			if (i == hovered) {
				Ui.sprite(g, "menu_row", ex + 2, ey - 1, columnW - 4, ROW);
			}
			int keyW = keyWidth(e.key());
			String text = Ui.fit(e.label(), columnW - 2 * PAD - (e.heading() ? 0 : 6) - (keyW > 0 ? keyW + 4 : 0));
			int colour = e.heading() ? Ui.GOLD : i == hovered ? Ui.WHITE : e.colour();
			g.text(Ui.font(), text, ex + PAD + (e.heading() ? 0 : 6), ey + 1, colour, i == hovered);
			if (keyW > 0) {
				// The key, as a little key cap.
				int kx = ex + columnW - PAD - keyW;
				g.fill(kx, ey, kx + keyW, ey + ROW - 2, 0xFFD8D0C0);
				g.outline(kx, ey, keyW, ROW - 2, 0xFF2A2018);
				g.text(Ui.font(), e.key(), kx + 3, ey + 1, 0xFF1A140C, false);
			}
		}
		if (!pages.isEmpty()) {
			// The tabs along the bottom.
			int tabY = y + h - TAB_H - 2;
			int tabW = (w - 4) / pages.size();
			for (int p = 0; p < pages.size(); p++) {
				int tx = x + 2 + p * tabW;
				boolean over = Ui.inside(mx, my, tx, tabY, tabW, TAB_H);
				g.fill(tx, tabY, tx + tabW - (p < pages.size() - 1 ? 1 : 0), tabY + TAB_H, p == shown ? 0xFF6A3AB0 : over ? 0xFF3A2A48 : 0xFF1E1822);
				Ui.centred(g, pages.get(p).symbol(), tx + tabW / 2, tabY + 3, 1f, p == shown || over ? Ui.WHITE : Ui.TEXT_DIM, false);
			}
		}
	}

	private static int blend(int from, int to, float t) {
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int gr = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	private int entryAt(double mx, double my) {
		if (!Ui.inside(mx, my, x, y, width(), height())) {
			return -1;
		}
		int column = (int) ((mx - x) / columnW);
		int row = (int) Math.floor((my - (y + PAD + ROW + 2) + 1) / ROW);
		if (row < 0 || row >= rowsPerColumn) {
			return -1;
		}
		List<Entry> rows = visible();
		int i = column * rowsPerColumn + row;
		return i >= 0 && i < rows.size() && !rows.get(i).heading() ? i : -1;
	}

	/** The tab under the mouse, or -1. */
	private int tabAt(double mx, double my) {
		if (pages.isEmpty()) {
			return -1;
		}
		int tabY = y + height() - TAB_H - 2;
		int tabW = (width() - 4) / pages.size();
		if (my < tabY || my >= tabY + TAB_H || mx < x + 2) {
			return -1;
		}
		int p = (int) ((mx - x - 2) / tabW);
		return p >= 0 && p < pages.size() ? p : -1;
	}

	public boolean contains(double mx, double my) {
		return Ui.inside(mx, my, x, y, width(), height());
	}

	/**
	 * Runs the row under the mouse, if any, or switches to the page whose tab is under it. True if the menu should
	 * stay open (a tab was clicked); otherwise the caller closes it.
	 */
	public boolean click(double mx, double my) {
		int tab = tabAt(mx, my);
		if (tab >= 0) {
			shown = tab;
			return true;
		}
		int i = entryAt(mx, my);
		if (i >= 0) {
			visible().get(i).action().run();
		}
		return false;
	}
}
