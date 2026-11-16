package dev.clocktower.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A grid of choices (characters, cards, scripts...). Picking one returns to the grimoire. Choices that say which
 * {@link Option#tab tab} they belong to are sorted into tabs along the top: a list of characters keeps the
 * Travellers, the Fabled and the Loric each in a tab of their own, apart from the characters players are dealt.
 */
final class PickerScreen extends Screen {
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
	record Option(String id, String label, String tooltip, com.google.gson.JsonObject character, String tokenSource, String tab) {
		Option(String id, String label, String tooltip) {
			this(id, label, tooltip, null, null, null);
		}

		Option(String id, String label, String tooltip, com.google.gson.JsonObject character) {
			this(id, label, tooltip, character, null, null);
		}

		Option(String id, String label, String tooltip, com.google.gson.JsonObject character, String tokenSource) {
			this(id, label, tooltip, character, tokenSource, null);
		}

		/** A character to choose from a list of characters: it goes in the tab of its kind. */
		static Option character(com.google.gson.JsonObject character, String tooltip) {
			return new Option(ClientState.str(character, "id", ""), ClientState.str(character, "name", ""), tooltip, character, null,
				tabOf(ClientState.str(character, "type", "")));
		}

		boolean hasPicture() {
			return character != null || tokenSource != null;
		}
	}

	/** The tab a character of this type is listed under. */
	static String tabOf(String type) {
		return switch (type) {
			case "traveller" -> TRAVELLERS;
			case "fabled" -> FABLED;
			case "loric" -> LORIC;
			default -> CHARACTERS;
		};
	}

	private record PlacedIcon(Option option, int x, int y) {
	}

	private final java.util.List<PlacedIcon> icons = new java.util.ArrayList<>();

	private final Screen parent;
	private final List<Option> options;
	private final Consumer<Option> onPick;
	/** The tabs these options are sorted into: none, unless they belong to two or more. */
	private final List<String> tabs;
	private String tab;
	private int scroll;
	/** How far the list can be scrolled, so it never scrolls away into nothing. */
	private int maxScroll;

	PickerScreen(Screen parent, String title, List<Option> options, Consumer<Option> onPick) {
		super(Component.literal(title));
		this.parent = parent;
		this.options = options;
		this.onPick = onPick;
		List<String> named = new java.util.ArrayList<>(TAB_ORDER.stream().filter(t -> options.stream().anyMatch(o -> t.equals(o.tab()))).toList());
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

	@Override
	protected void init() {
		icons.clear();
		Icons.refresh();
		int columns = Math.max(1, Math.min(4, (width - 40) / 124));
		int buttonW = 120;
		int left = (width - columns * (buttonW + 4)) / 2;
		// The tabs, in a row under the title: the open one stands out, and each says how many it holds.
		int listTop = 30;
		if (!tabs.isEmpty()) {
			int tabW = Math.min(110, (width - 20) / tabs.size() - 4);
			int tabsLeft = (width - tabs.size() * (tabW + 4) + 4) / 2;
			for (int i = 0; i < tabs.size(); i++) {
				String name = tabs.get(i);
				long count = options.stream().filter(o -> name.equals(o.tab())).count();
				CtButton button = new CtButton(tabsLeft + i * (tabW + 4), 26, tabW, 18, name + " (" + count + ")", () -> openTab(name));
				addRenderableWidget(name.equals(tab) ? button.style(CtButton.Style.PRIMARY) : button);
			}
			listTop = 50;
		}
		List<Option> options = shown();
		int rows = (options.size() + columns - 1) / columns;
		maxScroll = Math.max(0, rows * 22 - (height - 32 - listTop));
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
				minecraft.setScreenAndShow(parent);
				onPick.accept(option);
			}).tooltip(tip);
			b.visible = y > listTop - 10 && y < height - 30;
			addRenderableWidget(b);
			if (hasIcon && b.visible) {
				icons.add(new PlacedIcon(option, x + 2, y + 2));
			}
		}
		addRenderableWidget(new CtButton(width / 2 - 50, height - 26, 100, 20, "Back", () -> minecraft.setScreenAndShow(parent)));
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (int) (scrollY * 22), 0, maxScroll);
		rebuildWidgets();
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xC0080810);
		g.centeredText(font, Ui.fit(title.getString(), width - 20), width / 2, 12, Ui.GOLD);
		super.extractRenderState(g, mx, my, delta);
		for (PlacedIcon icon : icons) {
			Option o = icon.option();
			if (o.tokenSource() != null) {
				Icons.drawToken(g, o.tokenSource(), icon.x(), icon.y(), Icons.SIZE, 0xFFFFFFFF);
			} else {
				Icons.draw(g, o.character(), Icons.usualTeam(o.character()), icon.x(), icon.y(), Icons.SIZE, 0xFFFFFFFF);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.setScreenAndShow(parent);
	}
}
