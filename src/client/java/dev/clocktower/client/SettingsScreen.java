package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.action.Action;
import dev.clocktower.action.NumberSetting;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The server's settings (config/clocktower/settings.json), for the Storyteller or a host to change
 * in game: the voting clock, the day's timers, executions, deaths in the night, and the circle. Saving
 * sends them to the server, which checks them, saves the file and applies them at once. A Save with a wrong number in a
 * box is refused here: nothing is sent, and the screen stays open as it is, with the wrong boxes in red.
 */
final class SettingsScreen extends Screen {
	private static final int FIELD_W = 44;
	private static final int BLOCK_W = 96;
	/** How small the note, and what is said of a wrong box, are written. */
	private static final float SMALL = 0.75f;

	/** A label drawn on the screen. */
	private record Label(String text, int x, int y, int color) {
	}

	/** A cushion's colour shown beside its button: a small square of it. */
	private record Swatch(int x, int y, Supplier<String> colour) {
	}

	/** The sixteen colours a cushion can have, and how each looks. */
	private static final String[] COLOURS = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green",
		"cyan", "light_blue", "blue", "purple", "magenta", "pink"};
	private static final int[] COLOUR_RGB = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D, 0x80C71F, 0x5E7C16,
		0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};

	private final Screen parent;
	private final JsonObject settings;
	private final List<Snapshot.Style> styles;
	private final List<Snapshot.Style> deathStyles;
	private final List<Label> labels = new ArrayList<>();
	private final List<Swatch> swatches = new ArrayList<>();
	/** The numbers' boxes: made once, and only moved when the window changes size, so what is typed in them stays. */
	private final Map<NumberSetting, EditBox> boxes = new EnumMap<>(NumberSetting.class);
	private String cushion;
	private String deadCushion;
	private String style;
	private boolean animation;
	private String deathStyle;
	private boolean deathsAutomatic;
	private boolean drawnClock;
	/** Whether the last Save was refused: from then on every box that is wrong is red, until it is put right. */
	private boolean refused;
	/** Sizes, smaller on short screens so everything fits. */
	private int row;
	private int fieldH;
	private int headingGap;
	private int sectionGap;
	private int top;
	private int buttonsY;
	/** Where the note goes (about the settings file, or a refused Save): the room left under the left column. */
	private int noteX;
	private int noteY;

	SettingsScreen(Screen parent, JsonObject settings, List<Snapshot.Style> styles, List<Snapshot.Style> deathStyles) {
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
		this.cushion = colour(ClientState.str(section("circle"), "cushion", "red"));
		this.deadCushion = colour(ClientState.str(section("circle"), "deadCushion", "gray"));
		for (NumberSetting setting : NumberSetting.values()) {
			boxes.put(setting, new EditBox(font, FIELD_W, 20, Component.literal(setting.label())));
			type(setting, CircleNumber.format(section(setting.section()), setting.key()));
		}
	}

	/** The colour's place among the sixteen (a setting written by hand may say "minecraft:red" or "red_wool"). */
	private static int colourIndex(String value) {
		String name = value.substring(value.indexOf(':') + 1).toLowerCase(Locale.ROOT).strip();
		int found = -1;
		for (int i = 0; i < COLOURS.length; i++) {
			// ("light_gray" before "gray": the longest name that fits.)
			if ((name.equals(COLOURS[i]) || name.startsWith(COLOURS[i] + "_")) && (found < 0 || COLOURS[i].length() > COLOURS[found].length())) {
				found = i;
			}
		}
		return found;
	}

	private static String colour(String value) {
		int index = colourIndex(value);
		return index < 0 ? "red" : COLOURS[index];
	}

	/** "light_gray" as it is shown: "Light gray". */
	private static String colourName(String colour) {
		String words = colour.replace('_', ' ');
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	private static String nextColour(String colour) {
		return COLOURS[(colourIndex(colour) + 1) % COLOURS.length];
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
		swatches.clear();
		boolean compact = height < 300;
		row = compact ? 20 : 22;
		fieldH = compact ? 18 : 20;
		headingGap = compact ? 10 : 12;
		sectionGap = compact ? 2 : 4;
		int columnW = Math.min(200, (width - 30) / 2);
		int left = width / 2 - columnW - 5;
		int right = width / 2 + 5;
		top = Math.max(22, height / 2 - 104);

		// Left: the voting clock, the day, and the clock's look.
		int y = heading("Voting clock", left, top);
		y = field(NumberSetting.MOVE_SECONDS, left, y, columnW);
		y = field(NumberSetting.PAUSE_SECONDS, left, y, columnW);
		y = field(NumberSetting.COUNTDOWN_SECONDS, left, y, columnW);
		y = heading("Day (minutes, 0 = no limit)", left, y + sectionGap);
		y = field(NumberSetting.DISCUSSION_MINUTES, left, y, columnW);
		y = field(NumberSetting.NOMINATION_MINUTES, left, y, columnW);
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
		y = field(NumberSetting.RADIUS, right, y, columnW);
		swatches.add(new Swatch(right + columnW - BLOCK_W - 12, y + (fieldH - 8) / 2, () -> cushion));
		y = choice("Cushions", right, y, columnW, () -> colourName(cushion), () -> "The colour of a living player's cushion. Click for the next one.",
			() -> cushion = nextColour(cushion));
		swatches.add(new Swatch(right + columnW - BLOCK_W - 12, y + (fieldH - 8) / 2, () -> deadCushion));
		y = choice("Dead cushions", right, y, columnW, () -> colourName(deadCushion), () -> "The colour of a dead player's cushion. Click for the next one.",
			() -> deadCushion = nextColour(deadCushion));

		noteX = left;
		noteY = leftEnd + 2;
		buttonsY = Math.min(height - 16 - fieldH, Math.max(leftEnd, y) + sectionGap + 2);
		addRenderableWidget(new CtButton(width / 2 - 102, buttonsY, 100, fieldH, "Save", this::save).style(CtButton.Style.PRIMARY));
		addRenderableWidget(new CtButton(width / 2 + 2, buttonsY, 100, fieldH, "Cancel", () -> minecraft.setScreenAndShow(parent)));
	}

	/** Sends the settings and closes the screen; with a wrong number in a box, does neither. */
	void save() {
		refused = boxes.keySet().stream().anyMatch(this::wrong);
		if (refused) {
			return;
		}
		ClientState.send(new Action.UpdateSettings(new SettingsChange(
			new SettingsChange.Vote(number(NumberSetting.MOVE_SECONDS), number(NumberSetting.PAUSE_SECONDS),
				number(NumberSetting.COUNTDOWN_SECONDS)),
			new SettingsChange.Day(number(NumberSetting.DISCUSSION_MINUTES), number(NumberSetting.NOMINATION_MINUTES)),
			new SettingsChange.Circle(number(NumberSetting.RADIUS), cushion, deadCushion),
			new SettingsChange.Execution(animation, style),
			new SettingsChange.NightDeaths(deathsAutomatic, deathStyle),
			new SettingsChange.Clock(drawnClock))));
		minecraft.setScreenAndShow(parent);
	}

	/** Puts a text in a setting's box. */
	void type(NumberSetting setting, String text) {
		boxes.get(setting).setValue(text);
	}

	/** The number typed in a setting's box. */
	private Double number(NumberSetting setting) {
		return SettingsChange.number(boxes.get(setting).getValue());
	}

	private boolean wrong(NumberSetting setting) {
		return !setting.takes(boxes.get(setting).getValue());
	}

	/** A heading; returns where the next row goes. */
	private int heading(String text, int x, int y) {
		labels.add(new Label(text, x, y, Ui.GOLD));
		return y + headingGap;
	}

	/** A button that steps through choices; its label and tooltip follow the current choice. */
	private int choice(String label, int x, int y, int columnW, Supplier<String> shown, Supplier<String> tip, Runnable next) {
		labels.add(new Label(label, x, y + (fieldH - 8) / 2, Ui.TEXT));
		CtButton[] button = new CtButton[1];
		button[0] = new CtButton(x + columnW - BLOCK_W, y, BLOCK_W, fieldH, shown.get(), () -> {
			next.run();
			button[0].setLabel(shown.get());
			button[0].setTooltip(tip.get().isEmpty() ? null : Tooltip.create(Component.literal(tip.get())));
		}).tooltip(tip.get());
		addRenderableWidget(button[0]);
		return y + row;
	}

	/** A number's box, at the end of its row (what is written beside it is {@link #numberRow}'s); returns where the next row goes. */
	private int field(NumberSetting setting, int x, int y, int columnW) {
		EditBox box = boxes.get(setting);
		box.setRectangle(FIELD_W, fieldH, x + columnW - FIELD_W, y);
		addRenderableWidget(box);
		return y + row;
	}

	/** What is written in a number's row: its label, beside its box. A wrong one is in red, with what it must be under its label. */
	private void numberRow(GuiGraphicsExtractor g, NumberSetting setting, boolean wrong, int columnW) {
		EditBox box = boxes.get(setting);
		int x = box.getRight() - columnW;
		int room = columnW - FIELD_W - 6;
		int middle = box.getY() + fieldH / 2;
		String label = Ui.fit(setting.label(), room);
		box.setTextColor(wrong ? GrimoireScreen.RED : EditBox.DEFAULT_TEXT_COLOR);
		if (wrong) {
			g.text(font, label, x, middle - 8, GrimoireScreen.RED);
			small(g, setting.range().rule(), x, middle + 2, room, GrimoireScreen.RED);
		} else {
			g.text(font, label, x, middle - 4, Ui.TEXT);
		}
	}

	/** The two lines under the left column: inside the box, as the grimoire's own buttons show through along the bottom. */
	private void note(GuiGraphicsExtractor g, String first, String second, int columnW, int colour) {
		small(g, first, noteX, noteY, columnW, colour);
		small(g, second, noteX, noteY + 11 * SMALL, columnW, colour);
	}

	/** Small words, and smaller still where the room is less than they need: a number in them is never cut off. */
	private void small(GuiGraphicsExtractor g, String text, float x, float y, int room, int colour) {
		float scale = Math.min(SMALL, (float) room / font.width(text));
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.text(font, text, 0, 0, colour);
		g.pose().popMatrix();
	}

	/** The label of a style ("random" or one from the list). */
	private static String label(List<Snapshot.Style> list, String id) {
		for (Snapshot.Style s : list) {
			if (id.equals(s.id())) {
				return s.label();
			}
		}
		return "Random";
	}

	private static String description(List<Snapshot.Style> list, String id) {
		for (Snapshot.Style s : list) {
			if (id.equals(s.id())) {
				return s.description();
			}
		}
		return "A different style each time.";
	}

	/** Random, then each style in turn. */
	private static String next(List<Snapshot.Style> list, String id) {
		List<String> ids = new ArrayList<>();
		ids.add("random");
		list.forEach(s -> ids.add(s.id()));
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
		// The box the other dialogs have, its title over a rule (Ui.box: what is in it begins 21 under its top).
		Ui.box(g, width / 2 - columnW - 15, top - 21, 2 * columnW + 30, buttonsY + fieldH + 8 - (top - 21), title.getString());
		for (Label label : labels) {
			g.text(font, label.text(), label.x(), label.y(), label.color());
		}
		for (Swatch swatch : swatches) {
			g.fill(swatch.x() - 1, swatch.y() - 1, swatch.x() + 9, swatch.y() + 9, 0xFF000000);
			g.fill(swatch.x(), swatch.y(), swatch.x() + 8, swatch.y() + 8, 0xFF000000 | COLOUR_RGB[colourIndex(swatch.colour().get())]);
		}
		List<NumberSetting> red = refused ? boxes.keySet().stream().filter(this::wrong).toList() : List.of();
		boxes.keySet().forEach(setting -> numberRow(g, setting, red.contains(setting), columnW));
		if (red.isEmpty()) {
			note(g, "Save writes config/clocktower/settings.json", "and applies it at once.", columnW, Ui.GREY);
		} else {
			note(g, "Nothing was saved. Change the boxes in red.", "Leave a box empty to keep its old number.", columnW, GrimoireScreen.RED);
		}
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
		Snapshot state = ClientState.state();
		Minecraft.getInstance().setScreenAndShow(new SettingsScreen(parent, state.settings(), state.executionStyles(),
			state.nightDeathStyles()));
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
