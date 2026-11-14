package dev.clocktower.client;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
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
	private final Consumer<String> onDone;
	private EditBox box;

	TextScreen(Screen parent, String title, String hint, String initial, Consumer<String> onDone) {
		super(Component.literal(title));
		this.parent = parent;
		this.hint = hint;
		this.initial = initial == null ? "" : initial;
		this.onDone = onDone;
	}

	@Override
	protected void init() {
		box = new EditBox(font, width / 2 - 150, height / 2 - 10, 300, 20, Component.literal(hint));
		box.setMaxLength(256);
		box.setHint(Component.literal(hint));
		box.setValue(initial);
		addRenderableWidget(box);
		setInitialFocus(box);
		addRenderableWidget(Button.builder(Component.literal("OK"), b -> done()).bounds(width / 2 - 102, height / 2 + 16, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> minecraft.setScreenAndShow(parent))
			.bounds(width / 2 + 2, height / 2 + 16, 100, 20).build());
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
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xC0080810);
		g.centeredText(font, title, width / 2, height / 2 - 30, 0xFFFFD060);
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
