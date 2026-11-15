package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The server's settings (config/clocktower/settings.json), for the Storyteller or a host to change
 * in game: the voting clock, the day's timers, executions and the circle's cushions. Saving sends
 * them to the server, which checks them, saves the file and applies them at once.
 */
final class SettingsScreen extends Screen {
	private static final int ROW = 22;
	private static final int FIELD_W = 44;
	private static final int BLOCK_W = 96;
	private static final int GOLD = 0xFFFFD060;
	private static final int GREY = 0xFFA0A0A0;

	/** A label drawn on the screen. */
	private record Label(String text, int x, int y, int color) {
	}

	private final Screen parent;
	private final JsonObject settings;
	private final List<JsonObject> styles;
	private final List<Label> labels = new ArrayList<>();
	private final List<Runnable> collect = new ArrayList<>();
	private String style;
	private boolean animation;

	SettingsScreen(Screen parent, JsonObject settings, List<JsonObject> styles) {
		super(Component.literal("Clocktower settings"));
		this.parent = parent;
		this.settings = settings == null ? new JsonObject() : settings;
		this.styles = styles;
		this.style = ClientState.str(section("execution"), "style", "random");
		this.animation = !section("execution").has("animation") || ClientState.bool(section("execution"), "animation");
	}

	private JsonObject section(String name) {
		JsonObject o = ClientState.obj(settings, name);
		return o == null ? new JsonObject() : o;
	}

	@Override
	protected void init() {
		labels.clear();
		collect.clear();
		JsonObject changes = new JsonObject();
		int columnW = Math.min(200, (width - 30) / 2);
		int left = width / 2 - columnW - 5;
		int right = width / 2 + 5;
		int top = Math.max(26, height / 2 - 100);

		// Left: the voting clock and the day.
		int y = top;
		heading("Voting clock", left, y);
		y += 12;
		y = number(changes, "vote", "moveSeconds", "Move to a player (s)", left, y, columnW);
		y = number(changes, "vote", "pauseSeconds", "Stop at a player (s)", left, y, columnW);
		y = number(changes, "vote", "countdownSeconds", "Countdown (s)", left, y, columnW);
		y += 4;
		heading("Day (minutes, 0 = no limit)", left, y);
		y += 12;
		y = number(changes, "day", "discussionMinutes", "Discussion", left, y, columnW);
		number(changes, "day", "nominationMinutes", "Nominations", left, y, columnW);

		// Right: executions and the circle.
		y = top;
		heading("Executions", right, y);
		y += 12;
		labels.add(new Label("Animation", right, y + 6, 0xFFE0E0E0));
		CtButton[] animationButton = new CtButton[1];
		animationButton[0] = new CtButton(right + columnW - BLOCK_W, y, BLOCK_W, 20, animation ? "On" : "Off", () -> {
			animation = !animation;
			animationButton[0].setLabel(animation ? "On" : "Off");
		});
		addRenderableWidget(animationButton[0]);
		y += ROW;
		labels.add(new Label("Style", right, y + 6, 0xFFE0E0E0));
		CtButton[] styleButton = new CtButton[1];
		styleButton[0] = new CtButton(right + columnW - BLOCK_W, y, BLOCK_W, 20, styleLabel(), () -> {
			style = nextStyle();
			styleButton[0].setLabel(styleLabel());
			styleButton[0].setTooltip(Tooltip.create(Component.literal(styleDescription())));
		}).tooltip(styleDescription());
		addRenderableWidget(styleButton[0]);
		y += ROW + 4;
		heading("Circle", right, y);
		y += 12;
		y = number(changes, "circle", "radius", "Radius (0 = fit)", right, y, columnW);
		y = text(changes, "circle", "cushion", "Cushion", right, y, columnW);
		text(changes, "circle", "deadCushion", "Dead cushion", right, y, columnW);

		int buttonsY = Math.min(height - 36, top + 7 * ROW + 40);
		addRenderableWidget(new CtButton(width / 2 - 102, buttonsY, 100, 20, "Save", () -> {
			collect.forEach(Runnable::run);
			JsonObject execution = changes.has("execution") ? changes.getAsJsonObject("execution") : new JsonObject();
			execution.addProperty("animation", animation);
			execution.addProperty("style", style);
			changes.add("execution", execution);
			ClientState.act("settings", "changes", changes);
			minecraft.setScreenAndShow(parent);
		}).style(CtButton.Style.PRIMARY));
		addRenderableWidget(new CtButton(width / 2 + 2, buttonsY, 100, 20, "Cancel", () -> minecraft.setScreenAndShow(parent)));
	}

	private void heading(String text, int x, int y) {
		labels.add(new Label(text, x, y, GOLD));
	}

	/** A number field; its value goes into {@code changes} when saving. */
	private int number(JsonObject changes, String section, String key, String label, int x, int y, int columnW) {
		EditBox box = field(label, x, y, columnW, CircleNumber.format(section(section), key));
		collect.add(() -> {
			String text = box.getValue().trim().replace(',', '.');
			if (!text.isEmpty()) {
				try {
					sectionOf(changes, section).addProperty(key, Double.parseDouble(text));
				} catch (NumberFormatException ignored) {
					// left out: the server keeps the old value
				}
			}
		});
		return y + ROW;
	}

	/** A text field (a block id); its value goes into {@code changes} when saving. */
	private int text(JsonObject changes, String section, String key, String label, int x, int y, int columnW) {
		// Shown without "minecraft:", which is added back when saving.
		EditBox box = field(label, x, y, columnW, ClientState.str(section(section), key, "").replaceFirst("^minecraft:", ""));
		box.setMaxLength(64);
		collect.add(() -> {
			String text = box.getValue().trim().toLowerCase(Locale.ROOT);
			if (!text.isEmpty()) {
				sectionOf(changes, section).addProperty(key, text.contains(":") ? text : "minecraft:" + text);
			}
		});
		return y + ROW;
	}

	private EditBox field(String label, int x, int y, int columnW, String value) {
		boolean wide = !value.matches("[0-9.]*");
		int w = wide ? BLOCK_W : FIELD_W;
		labels.add(new Label(fitLabel(label, columnW - w - 6), x, y + 6, 0xFFE0E0E0));
		EditBox box = new EditBox(font, x + columnW - w, y, w, 20, Component.literal(label));
		box.setValue(value);
		addRenderableWidget(box);
		return box;
	}

	private String fitLabel(String label, int maxWidth) {
		return font.width(label) <= maxWidth ? label : font.plainSubstrByWidth(label, maxWidth - font.width("…")) + "…";
	}

	private static JsonObject sectionOf(JsonObject changes, String name) {
		if (!changes.has(name)) {
			changes.add(name, new JsonObject());
		}
		return changes.getAsJsonObject(name);
	}

	private String styleLabel() {
		for (JsonObject s : styles) {
			if (style.equals(ClientState.str(s, "id", ""))) {
				return ClientState.str(s, "label", style);
			}
		}
		return "Random";
	}

	private String styleDescription() {
		for (JsonObject s : styles) {
			if (style.equals(ClientState.str(s, "id", ""))) {
				return ClientState.str(s, "description", "");
			}
		}
		return "A different style each time.";
	}

	/** Random, then each style in turn. */
	private String nextStyle() {
		List<String> ids = new ArrayList<>();
		ids.add("random");
		styles.forEach(s -> ids.add(ClientState.str(s, "id", "")));
		int at = ids.indexOf(style);
		return ids.get((at + 1) % ids.size());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xD0080810);
		int columnW = Math.min(200, (width - 30) / 2);
		int top = Math.max(26, height / 2 - 100);
		int buttonsY = Math.min(height - 36, top + 7 * ROW + 40);
		Ui.panel(g, width / 2 - columnW - 15, top - 22, 2 * columnW + 30, buttonsY + 28 - (top - 22));
		g.centeredText(font, title, width / 2, Math.max(8, height / 2 - 118), GOLD);
		for (Label label : labels) {
			g.text(font, label.text(), label.x(), label.y(), label.color());
		}
		g.centeredText(font, "Saved to config/clocktower/settings.json. Applies at once.", width / 2, height - 10, GREY);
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

	/** Opens the settings for the current state, if it has them (Storytellers and hosts). */
	static void open(Screen parent) {
		JsonObject state = ClientState.state();
		net.minecraft.client.Minecraft.getInstance().setScreenAndShow(new SettingsScreen(parent, ClientState.obj(state, "settings"),
			ClientState.objects(state, "executionStyles")));
	}

	/** Numbers without trailing zeros: 0.6, 1, 2.5. */
	static final class CircleNumber {
		private CircleNumber() {
		}

		static String format(JsonObject o, String key) {
			double value;
			try {
				value = o.get(key).getAsDouble();
			} catch (RuntimeException e) {
				return "";
			}
			String s = String.format(Locale.ROOT, "%.2f", value);
			return s.replaceAll("0+$", "").replaceAll("\\.$", "");
		}
	}
}
