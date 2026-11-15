package dev.clocktower.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A grid of choices (characters, cards, scripts...). Picking one returns to the grimoire. */
final class PickerScreen extends Screen {
	/**
	 * @param character   the character this option stands for (to draw its icon), or null
	 * @param tokenSource for a reminder token: the character it belongs to (its icon is shown), else null
	 */
	record Option(String id, String label, String tooltip, com.google.gson.JsonObject character, String tokenSource) {
		Option(String id, String label, String tooltip) {
			this(id, label, tooltip, null, null);
		}

		Option(String id, String label, String tooltip, com.google.gson.JsonObject character) {
			this(id, label, tooltip, character, null);
		}

		boolean hasPicture() {
			return character != null || tokenSource != null;
		}
	}

	private record PlacedIcon(Option option, int x, int y) {
	}

	private final java.util.List<PlacedIcon> icons = new java.util.ArrayList<>();

	private final Screen parent;
	private final List<Option> options;
	private final Consumer<Option> onPick;
	private int scroll;

	PickerScreen(Screen parent, String title, List<Option> options, Consumer<Option> onPick) {
		super(Component.literal(title));
		this.parent = parent;
		this.options = options;
		this.onPick = onPick;
	}

	@Override
	protected void init() {
		icons.clear();
		Icons.refresh();
		int columns = Math.max(1, Math.min(4, (width - 40) / 124));
		int buttonW = 120;
		int left = (width - columns * (buttonW + 4)) / 2;
		int top = 30 - scroll;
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
			b.visible = y > 20 && y < height - 30;
			addRenderableWidget(b);
			if (hasIcon && b.visible) {
				icons.add(new PlacedIcon(option, x + 2, y + 2));
			}
		}
		addRenderableWidget(new CtButton(width / 2 - 50, height - 26, 100, 20, "Back", () -> minecraft.setScreenAndShow(parent)));
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.max(0, scroll - (int) (scrollY * 22));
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
