package dev.clocktower.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.screens.Screen;
import dev.clocktower.core.CharacterType;
import dev.clocktower.snapshot.Snapshot;

/**
 * A grid of choices (characters, cards, scripts...). Picking one returns to the grimoire. Choices that say which
 * {@link Option#tab tab} they belong to are sorted into tabs along the top: a list of characters keeps the
 * Travellers, the Fabled and the Loric each in a tab of their own, apart from the characters players are dealt.
 */
final class PickerScreen extends BoxScreen {
	/** The tabs of a list of characters, in the order they are shown. */
	static final String CHARACTERS = "Characters";
	static final String TRAVELLERS = "Travellers";
	static final String FABLED = "Fabled";
	static final String LORIC = "Loric";
	private static final List<String> TAB_ORDER = List.of(CHARACTERS, TRAVELLERS, FABLED, LORIC);

	/**
	 * @param character   the character this option stands for (to draw its icon), or null
	 * @param tokenSource for a reminder token: the character it belongs to (its icon is shown), else null
	 * @param tab         the tab this option is listed under, or null: it is listed under every tab
	 */
	record Option(String id, String label, String tooltip, Snapshot.Character character, String tokenSource, String tab) {
		Option(String id, String label, String tooltip) {
			this(id, label, tooltip, null, null, null);
		}

		Option(String id, String label, String tooltip, Snapshot.Character character) {
			this(id, label, tooltip, character, null, null);
		}

		Option(String id, String label, String tooltip, Snapshot.Character character, String tokenSource) {
			this(id, label, tooltip, character, tokenSource, null);
		}

		/** A character to choose from a list of characters: it goes in the tab of its kind. */
		static Option character(Snapshot.Character character, String tooltip) {
			return new Option(character.id(), character.name(), tooltip, character, null, tabOf(character.type()));
		}

		boolean hasPicture() {
			return character != null || tokenSource != null;
		}
	}

	/** The tab a character of this type is listed under. */
	static String tabOf(CharacterType type) {
		return type == null ? CHARACTERS : switch (type) {
			case TRAVELLER -> TRAVELLERS;
			case FABLED -> FABLED;
			case LORIC -> LORIC;
			default -> CHARACTERS;
		};
	}

	private static boolean isNpc(Snapshot.Character character) {
		return character.type() == CharacterType.FABLED || character.type() == CharacterType.LORIC;
	}

	private static List<Option> characters(Snapshot state, Predicate<Snapshot.Character> which) {
		return state.characters().stream().filter(which).map(c -> Option.character(c, c.type().displayName() + ": " + c.ability())).toList();
	}

	/** Every character there is: the script's, the Fabled and the Loric. */
	static List<Option> characters(Snapshot state) {
		return characters(state, any -> true);
	}

	/** The characters a player can have; the Travellers are in a tab of their own, apart from the characters that are dealt. */
	static List<Option> playersCharacters(Snapshot state) {
		return characters(state, character -> !isNpc(character));
	}

	/** The Fabled in one tab and the Loric in another: they are added to the game. */
	static List<Option> npcs(Snapshot state) {
		return characters(state, PickerScreen::isNpc);
	}

	/** How many bluffs the Demon is shown. */
	static final int BLUFFS = 3;

	/** Chooses the bluff for one of the Demon's places, counted from 0; {@code then} gets all of them, with it. */
	static PickerScreen bluff(Screen parent, Snapshot state, List<Snapshot.Character> now, int place, Consumer<List<Snapshot.Character>> then) {
		int at = Math.min(place, now.size());
		List<Snapshot.Character> others = new ArrayList<>(now);
		if (at < others.size()) {
			others.remove(at);
		}
		return new PickerScreen(parent, "Demon bluff " + (at + 1) + " of " + BLUFFS, bluffs(state, others), picked -> {
			List<Snapshot.Character> with = new ArrayList<>(others);
			with.add(at, picked.character());
			then.accept(with);
		});
	}

	/**
	 * The good characters a bluff is chosen from, without those chosen already. The ones not in play come first; the
	 * ones in play are kept apart, in a tab of their own: still there to choose, but never by mistake.
	 */
	private static List<Option> bluffs(Snapshot state, List<Snapshot.Character> chosen) {
		return state.characters().stream().filter(c -> (c.type() == CharacterType.TOWNSFOLK || c.type() == CharacterType.OUTSIDER) && !chosen.contains(c))
			.sorted(Comparator.comparing(c -> state.inPlay().contains(c.id())))
			.map(c -> new Option(c.id(), c.name(), c.ability(), c, null, state.inPlay().contains(c.id()) ? "In play" : "Not in play")).toList();
	}

	private record PlacedIcon(Option option, int x, int y) {
	}

	private final List<PlacedIcon> icons = new ArrayList<>();

	private final List<Option> options;
	private final Consumer<Option> onPick;
	/** The tabs these options are sorted into: none, unless they belong to two or more. */
	private final List<String> tabs;
	private String tab;
	private int scroll;
	/** How far the list can be scrolled, so it never scrolls away into nothing. */
	private int maxScroll;

	PickerScreen(Screen parent, String title, List<Option> options, Consumer<Option> onPick) {
		super(parent, title);
		this.options = options;
		this.onPick = onPick;
		List<String> named = new ArrayList<>(TAB_ORDER.stream().filter(t -> options.stream().anyMatch(o -> t.equals(o.tab()))).toList());
		options.stream().map(Option::tab).filter(t -> t != null && !named.contains(t)).forEach(named::add);
		this.tabs = named.size() > 1 ? List.copyOf(named) : List.of();
		this.tab = tabs.isEmpty() ? null : tabs.getFirst();
	}

	/** The tab that is open, or null when this list has no tabs. */
	String tab() {
		return tab;
	}

	/** Opens a tab (for the screenshots; a click on the tab does the same). */
	void openTab(String name) {
		if (name != null && tabs.contains(name)) {
			tab = name;
			scroll = 0;
			rebuildWidgets();
		}
	}

	private List<Option> shown() {
		return tab == null ? options : options.stream().filter(o -> o.tab() == null || tab.equals(o.tab())).toList();
	}

	/** A list of nothing but characters is laid out as tokens to pick from, with the tabs along the bottom. */
	private boolean tokens() {
		return !options.isEmpty() && options.stream().allMatch(o -> o.character() != null && o.tokenSource() == null);
	}

	/** The box the list is in, over the grimoire as in the app: x, y, w, h. */
	private int[] box;

	private int[] box() {
		if (tokens()) {
			int columns = Math.max(1, Math.min(Math.min((width - 28) / CELL_W, 10), Math.max(1, longestTab())));
			int rows = (longestTab() + columns - 1) / columns;
			int w = Math.max(columns * CELL_W + 16, Math.min(width - 16, 220));
			int h = Math.min(height - 12, 21 + rows * CELL_H + (tabs.isEmpty() ? 0 : 22) + 28);
			return new int[] {(width - w) / 2, (height - h) / 2, w, h};
		}
		int columns = Math.max(1, Math.min(Math.min(4, (width - 40) / 124), Math.max(1, longestTab())));
		int rows = (longestTab() + columns - 1) / columns;
		int w = Math.max(columns * 124 + 12, Math.min(width - 16, 220));
		int h = Math.min(height - 12, 21 + (tabs.isEmpty() ? 0 : 22) + rows * 22 + 28);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	/** The most options any tab holds (all of them, without tabs), so the box keeps its size from tab to tab. */
	private int longestTab() {
		if (tabs.isEmpty()) {
			return options.size();
		}
		int most = 0;
		for (String name : tabs) {
			most = Math.max(most, (int) options.stream().filter(o -> o.tab() == null || name.equals(o.tab())).count());
		}
		return most;
	}

	@Override
	protected void init() {
		icons.clear();
		Icons.refresh();
		box = box();
		if (tokens()) {
			initTokens();
			return;
		}
		int columns = Math.max(1, Math.min(4, (box[2] - 12) / 124));
		int buttonW = 120;
		int left = box[0] + (box[2] - columns * (buttonW + 4) + 4) / 2;
		// The tabs, in a row under the title: the open one stands out, and each says how many it holds.
		int listTop = box[1] + 21;
		if (!tabs.isEmpty()) {
			int tabW = Math.min(110, (box[2] - 12) / tabs.size() - 4);
			int tabsLeft = box[0] + (box[2] - tabs.size() * (tabW + 4) + 4) / 2;
			for (int i = 0; i < tabs.size(); i++) {
				String name = tabs.get(i);
				long count = options.stream().filter(o -> name.equals(o.tab())).count();
				CtButton button = new CtButton(tabsLeft + i * (tabW + 4), listTop, tabW, 18, name + " (" + count + ")", () -> openTab(name));
				addRenderableWidget(name.equals(tab) ? button.style(CtButton.Style.PRIMARY) : button);
			}
			listTop += 22;
		}
		int listBottom = box[1] + box[3] - 28;
		List<Option> options = shown();
		int rows = (options.size() + columns - 1) / columns;
		maxScroll = Math.max(0, rows * 22 - (listBottom - listTop));
		scroll = Math.min(scroll, maxScroll);
		int top = listTop - scroll;
		for (int i = 0; i < options.size(); i++) {
			Option option = options.get(i);
			int x = left + (i % columns) * (buttonW + 4);
			int y = top + (i / columns) * 22;
			// With an icon at the left, the centred label must stay clear of it.
			boolean hasIcon = option.hasPicture();
			int labelW = buttonW - (hasIcon ? 2 * (Icons.SIZE + 4) : 8);
			boolean fits = font.width(option.label()) <= labelW;
			String shown = fits ? option.label() : font.plainSubstrByWidth(option.label(), labelW - font.width("…")) + "…";
			String tip = fits ? option.tooltip() : option.tooltip() == null || option.tooltip().isEmpty() ? option.label()
				: option.label() + ": " + option.tooltip();
			CtButton b = new CtButton(x, y, buttonW, 20, shown, () -> {
				onClose();
				onPick.accept(option);
			}).tooltip(tip);
			b.visible = y > listTop - 10 && y + 20 <= listBottom + 2;
			addRenderableWidget(b);
			if (hasIcon && b.visible) {
				icons.add(new PlacedIcon(option, x + 2, y + 2));
			}
		}
		addRenderableWidget(new CtButton(box[0] + box[2] / 2 - 50, box[1] + box[3] - 24, 100, 18, "Back", this::onClose));
	}

	private static final int TOKEN = 36;
	/** (Names under the tokens get 50 of it: the rest keeps two names side by side apart.) */
	private static final int CELL_W = 54;
	/** (Room under each token for a name on two lines.) */
	private static final int CELL_H = 54;

	/** The characters as tokens in a grid; the tabs (if there are any) in a row under them, then Back. */
	private void initTokens() {
		int listTop = box[1] + 21;
		int bottom = box[1] + box[3] - (tabs.isEmpty() ? 28 : 50);
		List<Option> options = shown();
		int columns = Math.max(1, Math.min((box[2] - 16) / CELL_W, 10));
		int rows = (options.size() + columns - 1) / columns;
		maxScroll = Math.max(0, rows * CELL_H - (bottom - listTop));
		scroll = Math.min(scroll, maxScroll);
		int left = box[0] + (box[2] - Math.min(columns, Math.max(1, options.size())) * CELL_W) / 2;
		for (int i = 0; i < options.size(); i++) {
			Option option = options.get(i);
			int x = left + (i % columns) * CELL_W;
			int y = listTop - scroll + (i / columns) * CELL_H;
			TokenButton b = new TokenButton(x, y, option);
			b.visible = y >= listTop - 4 && y + CELL_H <= bottom + 6;
			addRenderableWidget(b);
		}
		if (!tabs.isEmpty()) {
			int tabW = Math.min(150, (box[2] - 12) / tabs.size() - 4);
			int tabsLeft = box[0] + (box[2] - tabs.size() * (tabW + 4) + 4) / 2;
			for (int i = 0; i < tabs.size(); i++) {
				String name = tabs.get(i);
				long count = this.options.stream().filter(o -> name.equals(o.tab())).count();
				CtButton button = new CtButton(tabsLeft + i * (tabW + 4), box[1] + box[3] - 46, tabW, 18, name + " (" + count + ")", () -> openTab(name));
				addRenderableWidget(name.equals(tab) ? button.style(CtButton.Style.PRIMARY) : button);
			}
		}
		addRenderableWidget(new CtButton(box[0] + box[2] / 2 - 50, box[1] + box[3] - 24, 100, 18, "Back", this::onClose));
	}

	/** A character to pick, as its token: the square tile with its icon, and its name under it. */
	private final class TokenButton extends ClickButton {
		private final Option option;

		TokenButton(int x, int y, Option option) {
			super(x, y, CELL_W - 2, CELL_H - 2, option.label(), () -> {
				onClose();
				onPick.accept(option);
			});
			this.option = option;
			tip(option.tooltip() == null || option.tooltip().isEmpty() ? option.label() : option.label() + ": " + option.tooltip());
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			int x = getX() + (getWidth() - TOKEN) / 2;
			int y = getY();
			Ui.sprite(g, "seat", x, y, TOKEN, TOKEN);
			if (isHoveredOrFocused()) {
				Ui.sprite(g, "seat_rim", x, y, TOKEN, TOKEN, Ui.GOLD);
			}
			int icon = Icons.crispSize((int) (TOKEN * 0.66));
			Icons.draw(g, option.character(), Icons.usualTeam(option.character()), x + (TOKEN - icon) / 2, y + (TOKEN - icon) / 2, icon, Ui.WHITE);
			// (All of the name: on two lines where it has two words and one line is too short for them.)
			List<String> name = Ui.nameLines(option.label(), (int) ((getWidth() - 2) / 0.75f));
			for (int line = 0; line < name.size(); line++) {
				Ui.centred(g, name.get(line), getX() + getWidth() / 2, y + TOKEN + 2 + line * 7, 0.75f, isHoveredOrFocused() ? Ui.WHITE : Ui.TEXT, false);
			}
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (int) (scrollY * 22), 0, maxScroll);
		rebuildWidgets();
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int[] b = box == null ? box() : box;
		Ui.box(g, b[0], b[1], b[2], b[3], title.getString());
		super.extractRenderState(g, mx, my, delta);
		for (PlacedIcon icon : icons) {
			Option o = icon.option();
			if (o.tokenSource() != null) {
				Icons.drawToken(g, o.tokenSource(), icon.x(), icon.y(), Icons.SIZE, Ui.WHITE);
			} else {
				Icons.draw(g, o.character(), Icons.usualTeam(o.character()), icon.x(), icon.y(), Icons.SIZE, Ui.WHITE);
			}
		}
		if (scroll < maxScroll) {
			// (A row that doesn't fit isn't shown at all here, so nothing is cut off to hint at the rest: it is said beside Back.)
			Ui.moreBeside(g, b[0] + b[2] - 8, b[1] + b[3] - 18, b[2] / 2 - 62);
		}
	}
}
