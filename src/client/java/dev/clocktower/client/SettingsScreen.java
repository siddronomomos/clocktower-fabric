package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The server's settings (config/clocktower/settings.json), for the Storyteller or a host to change
 * in game: the voting clock, the day's timers, executions, deaths in the night, and the circle. Saving
 * sends them to the server, which checks them, saves the file and applies them at once.
 */
final class SettingsScreen extends Screen {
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
	private final List<JsonObject> deathStyles;
	private final List<Label> labels = new ArrayList<>();
	private final List<Runnable> collect = new ArrayList<>();
	private String style;
	private boolean animation;
	private String deathStyle;
	private boolean deathsAutomatic;
	private boolean drawnClock;
	/** Sizes, smaller on short screens so everything fits. */
	private int row;
	private int fieldH;
	private int headingGap;
	private int sectionGap;
	private int top;
	private int buttonsY;

	SettingsScreen(Screen parent, JsonObject settings, List<JsonObject> styles, List<JsonObject> deathStyles) {
		super(Component.literal("Clocktower settings"));
		this.parent = parent;
		this.settings = settings == null ? new JsonObject() : settings;
		this.styles = styles;
		this.deathStyles = deathStyles;
		this.style = ClientState.str(section("execution"), "style", "random");
		this.animation = flag("execution", "animation");
		this.deathStyle = ClientState.str(section("nightDeaths"), "style", "random");
		this.deathsAutomatic = flag("nightDeaths", "automatic");
		this.drawnClock = flag("clock", "drawn");
	}

	private JsonObject section(String name) {
		JsonObject o = ClientState.obj(settings, name);
		return o == null ? new JsonObject() : o;
	}

	/** A true/false setting; true when it's missing (all of them default to on). */
	private boolean flag(String section, String key) {
		return !section(section).has(key) || ClientState.bool(section(section), key);
	}

	@Override
	protected void init() {
		labels.clear();
		collect.clear();
		boolean compact = height < 300;
		row = compact ? 20 : 22;
		fieldH = compact ? 18 : 20;
		headingGap = compact ? 10 : 12;
		sectionGap = compact ? 2 : 4;
		JsonObject changes = new JsonObject();
		int columnW = Math.min(200, (width - 30) / 2);
		int left = width / 2 - columnW - 5;
		int right = width / 2 + 5;
		top = Math.max(22, height / 2 - 104);

		// Left: the voting clock, the day, and the clock's look.
		int y = heading("Voting clock", left, top);
		y = number(changes, "vote", "moveSeconds", "Move to a player (s)", left, y, columnW);
		y = number(changes, "vote", "pauseSeconds", "Stop at a player (s)", left, y, columnW);
		y = number(changes, "vote", "countdownSeconds", "Countdown (s)", left, y, columnW);
		y = heading("Day (minutes, 0 = no limit)", left, y + sectionGap);
		y = number(changes, "day", "discussionMinutes", "Discussion", left, y, columnW);
		y = number(changes, "day", "nominationMinutes", "Nominations", left, y, columnW);
		y = heading("Clock in the world", left, y + sectionGap);
		int leftEnd = choice("Hands and hub", left, y, columnW, () -> drawnClock ? "Drawn" : "Blocks",
			() -> drawnClock ? "The mod's pixel-art hands and hub. Players need the Clocktower mod or the animation pack to see them."
				: "Gold and netherite blocks, which every player sees.",
			() -> drawnClock = !drawnClock);

		// Right: executions, deaths in the night, and the circle.
		y = heading("Executions", right, top);
		y = choice("Animation", right, y, columnW, () -> animation ? "On" : "Off", () -> "", () -> animation = !animation);
		y = choice("Style", right, y, columnW, () -> label(styles, style), () -> description(styles, style),
			() -> style = next(styles, style));
		y = heading("Deaths in the night", right, y + sectionGap);
		y = choice("Shown", right, y, columnW, () -> deathsAutomatic ? "At dawn" : "By button",
			() -> deathsAutomatic ? "At dawn, at each dead player's seat (or at the town square if everyone is at home)."
				: "Only when you press \"Show night deaths\".",
			() -> deathsAutomatic = !deathsAutomatic);
		y = choice("Style", right, y, columnW, () -> label(deathStyles, deathStyle), () -> description(deathStyles, deathStyle),
			() -> deathStyle = next(deathStyles, deathStyle));
		y = heading("Circle", right, y + sectionGap);
		y = number(changes, "circle", "radius", "Radius (0 = fit)", right, y, columnW);
		y = text(changes, "circle", "cushion", "Cushion colour", right, y, columnW);
		y = text(changes, "circle", "deadCushion", "Dead cushion colour", right, y, columnW);

		buttonsY = Math.min(height - 16 - fieldH, Math.max(leftEnd, y) + sectionGap + 2);
		addRenderableWidget(new CtButton(width / 2 - 102, buttonsY, 100, fieldH, "Save", () -> {
			collect.forEach(Runnable::run);
			sectionOf(changes, "execution").addProperty("animation", animation);
			sectionOf(changes, "execution").addProperty("style", style);
			sectionOf(changes, "nightDeaths").addProperty("automatic", deathsAutomatic);
			sectionOf(changes, "nightDeaths").addProperty("style", deathStyle);
			sectionOf(changes, "clock").addProperty("drawn", drawnClock);
			ClientState.act("settings", "changes", changes);
			minecraft.setScreenAndShow(parent);
		}).style(CtButton.Style.PRIMARY));
		addRenderableWidget(new CtButton(width / 2 + 2, buttonsY, 100, fieldH, "Cancel", () -> minecraft.setScreenAndShow(parent)));
	}

	/** A heading; returns where the next row goes. */
	private int heading(String text, int x, int y) {
		labels.add(new Label(text, x, y, GOLD));
		return y + headingGap;
	}

	/** A button that steps through choices; its label and tooltip follow the current choice. */
	private int choice(String label, int x, int y, int columnW, Supplier<String> shown, Supplier<String> tip, Runnable next) {
		labels.add(new Label(label, x, y + (fieldH - 8) / 2, 0xFFE0E0E0));
		CtButton[] button = new CtButton[1];
		button[0] = new CtButton(x + columnW - BLOCK_W, y, BLOCK_W, fieldH, shown.get(), () -> {
			next.run();
			button[0].setLabel(shown.get());
			button[0].setTooltip(tip.get().isEmpty() ? null : Tooltip.create(Component.literal(tip.get())));
		}).tooltip(tip.get());
		addRenderableWidget(button[0]);
		return y + row;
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
		return y + row;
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
		return y + row;
	}

	private EditBox field(String label, int x, int y, int columnW, String value) {
		boolean wide = !value.matches("[0-9.]*");
		int w = wide ? BLOCK_W : FIELD_W;
		labels.add(new Label(Ui.fit(label, columnW - w - 6), x, y + (fieldH - 8) / 2, 0xFFE0E0E0));
		EditBox box = new EditBox(font, x + columnW - w, y, w, fieldH, Component.literal(label));
		box.setValue(value);
		addRenderableWidget(box);
		return box;
	}

	private static JsonObject sectionOf(JsonObject changes, String name) {
		if (!changes.has(name)) {
			changes.add(name, new JsonObject());
		}
		return changes.getAsJsonObject(name);
	}

	/** The label of a style ("random" or one from the list). */
	private static String label(List<JsonObject> list, String id) {
		for (JsonObject s : list) {
			if (id.equals(ClientState.str(s, "id", ""))) {
				return ClientState.str(s, "label", id);
			}
		}
		return "Random";
	}

	private static String description(List<JsonObject> list, String id) {
		for (JsonObject s : list) {
			if (id.equals(ClientState.str(s, "id", ""))) {
				return ClientState.str(s, "description", "");
			}
		}
		return "A different style each time.";
	}

	/** Random, then each style in turn. */
	private static String next(List<JsonObject> list, String id) {
		List<String> ids = new ArrayList<>();
		ids.add("random");
		list.forEach(s -> ids.add(ClientState.str(s, "id", "")));
		return ids.get((ids.indexOf(id) + 1) % ids.size());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (!Ui.backdrop(g, parent, width, height, delta)) {
			super.extractBackground(g, mx, my, delta);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int columnW = Math.min(200, (width - 30) / 2);
		Ui.panel(g, width / 2 - columnW - 15, top - 20, 2 * columnW + 30, buttonsY + fieldH + 8 - (top - 20));
		g.centeredText(font, title, width / 2, top - 14, GOLD);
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
			ClientState.objects(state, "executionStyles"), ClientState.objects(state, "nightDeathStyles")));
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
