package dev.clocktower.client;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/** Asks for a line of text (a note, a message to a player, a name...). */
final class TextScreen extends Screen {
	private final Screen parent;
	private final String hint;
	private final String initial;
	/** Enough for a whole grimoire. */
	static final int LONG = 2000;
	private final Consumer<String> onDone;
	private final int maxLength;
	private EditBox box;

	TextScreen(Screen parent, String title, String hint, String initial, Consumer<String> onDone) {
		this(parent, title, hint, initial, 256, onDone);
	}

	TextScreen(Screen parent, String title, String hint, String initial, int maxLength, Consumer<String> onDone) {
		super(Component.literal(title));
		this.parent = parent;
		this.hint = hint;
		this.initial = initial == null ? "" : initial;
		this.maxLength = maxLength;
		this.onDone = onDone;
	}

	@Override
	protected void init() {
		int boxWidth = maxLength > 256 ? Math.max(300, width - 40) : Math.min(300, width - 20);
		box = new EditBox(font, width / 2 - boxWidth / 2, height / 2 - 10, boxWidth, 20, Component.literal(hint));
		box.setMaxLength(maxLength);
		box.setHint(Component.literal(hint));
		box.setValue(initial);
		addRenderableWidget(box);
		setInitialFocus(box);
		addRenderableWidget(new CtButton(width / 2 - 102, height / 2 + 16, 100, 20, "OK", this::done).style(CtButton.Style.PRIMARY));
		addRenderableWidget(new CtButton(width / 2 + 2, height / 2 + 16, 100, 20, "Cancel", () -> minecraft.setScreenAndShow(parent)));
	}

	private void done() {
		String value = box.getValue().strip();
		minecraft.setScreenAndShow(parent);
		if (!value.isEmpty()) {
			onDone.accept(value);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.input() == InputConstants.KEY_RETURN || event.input() == InputConstants.KEY_NUMPADENTER) {
			done();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (!Ui.backdrop(g, parent, width, height, delta)) {
			super.extractBackground(g, mx, my, delta);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int boxWidth = maxLength > 256 ? Math.max(300, width - 40) : Math.min(300, width - 20);
		Ui.panel(g, width / 2 - boxWidth / 2 - 10, height / 2 - 42, boxWidth + 20, 88);
		g.centeredText(font, Ui.fit(title.getString(), boxWidth), width / 2, height / 2 - 30, Ui.GOLD);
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
