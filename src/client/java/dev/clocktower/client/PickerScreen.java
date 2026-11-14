package dev.clocktower.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A grid of choices (characters, cards, scripts...). Picking one returns to the grimoire. */
final class PickerScreen extends Screen {
	record Option(String id, String label, String tooltip) {
	}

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
		int columns = Math.max(1, Math.min(4, (width - 40) / 124));
		int buttonW = 120;
		int left = (width - columns * (buttonW + 4)) / 2;
		int top = 30 - scroll;
		for (int i = 0; i < options.size(); i++) {
			Option option = options.get(i);
			int x = left + (i % columns) * (buttonW + 4);
			int y = top + (i / columns) * 22;
			boolean fits = font.width(option.label()) <= buttonW - 8;
			String shown = fits ? option.label() : font.plainSubstrByWidth(option.label(), buttonW - 8 - font.width("…")) + "…";
			String tip = fits ? option.tooltip() : option.tooltip() == null || option.tooltip().isEmpty() ? option.label()
				: option.label() + ": " + option.tooltip();
			Button b = Button.builder(Component.literal(shown), btn -> {
				minecraft.setScreenAndShow(parent);
				onPick.accept(option);
			}).bounds(x, y, buttonW, 20).build();
			if (tip != null && !tip.isEmpty()) {
				b.setTooltip(Tooltip.create(Component.literal(tip)));
			}
			b.visible = y > 20 && y < height - 30;
			addRenderableWidget(b);
		}
		addRenderableWidget(Button.builder(Component.literal("Back"), btn -> minecraft.setScreenAndShow(parent))
			.bounds(width / 2 - 50, height - 26, 100, 20).build());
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
		g.centeredText(font, title, width / 2, 12, 0xFFFFD060);
		super.extractRenderState(g, mx, my, delta);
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
