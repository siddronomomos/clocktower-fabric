package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Choosing the characters to deal (key 5 in the Storyteller's grimoire, before the game), in a box over the grimoire
 * as in the app: the script's characters in rows for each type (wrapping, each row in the middle), with how many are
 * chosen and how many a game of this size has beside them; a chosen one glows in its team's colour. <i>Pass out</i>
 * deals the chosen characters to the players at random (nobody is told yet); <i>Shuffle</i> picks a random set of the
 * right numbers; <i>Sort</i> puts each row in the order of the alphabet, or back in the script's own; <i>Clear</i>
 * chooses none. A click beside the box closes it.
 *
 * <p>The Drunk is chosen like any Outsider but is never dealt: one more Townsfolk is, and one of the Townsfolk gets
 * the Drunk's reminder token. So with the Drunk chosen, the Townsfolk row asks for one more.
 */
final class CharactersScreen extends Screen {
	private static final String[][] TYPES = {{"townsfolk", "Townsfolk"}, {"outsider", "Outsiders"}, {"minion", "Minions"}, {"demon", "Demons"}};

	private record Tile(JsonObject character, int x, int y, int size) {
	}

	private final Screen parent;
	private final Set<String> chosen = new LinkedHashSet<>();
	private final List<Tile> tiles = new ArrayList<>();
	private boolean sorted;
	private CtButton assign;

	CharactersScreen(Screen parent) {
		super(Component.literal("Characters"));
		this.parent = parent;
		// What is on the table already is what is chosen to begin with.
		for (JsonObject seat : ClientState.objects(ClientState.state(), "seats")) {
			JsonObject character = ClientState.obj(seat, "char");
			if (character != null && !"traveller".equals(ClientState.str(character, "type", ""))) {
				chosen.add(ClientState.str(character, "id", ""));
			}
			// A character that isn't dealt (the Drunk) is on the table as its reminder token.
			for (JsonObject token : ClientState.objects(seat, "tokens")) {
				String source = ClientState.str(token, "source", "");
				if (notDealt(source)) {
					chosen.add(source);
				}
			}
		}
	}

	private static boolean notDealt(String id) {
		return ClientState.objects(ClientState.state(), "characters").stream()
			.anyMatch(c -> id.equals(ClientState.str(c, "id", "")) && ClientState.bool(c, "notDealt"));
	}

	/** How many of the chosen characters aren't dealt: each needs one more Townsfolk in its place. */
	private int notDealtChosen() {
		return (int) ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> ClientState.bool(c, "notDealt") && chosen.contains(ClientState.str(c, "id", ""))).count();
	}

	private static int players() {
		return (int) ClientState.objects(ClientState.state(), "seats").stream()
			.filter(s -> !"traveller".equals(ClientState.str(ClientState.obj(s, "char"), "type", ""))).count();
	}

	private List<JsonObject> ofType(String type) {
		List<JsonObject> list = new ArrayList<>(ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> type.equals(ClientState.str(c, "type", ""))).toList());
		if (sorted) {
			list.sort(Comparator.comparing(c -> ClientState.str(c, "name", "")));
		}
		return list;
	}

	private int chosenOf(String type) {
		return (int) ofType(type).stream().filter(c -> chosen.contains(ClientState.str(c, "id", ""))).count();
	}

	/**
	 * How many more Outsiders, in place of as many Townsfolk, the chosen characters make the game have (the Baron:
	 * two more; fewer, below 0).
	 */
	private int outsiderShift() {
		JsonObject changes = ClientState.obj(ClientState.state(), "setupChanges");
		int shift = 0;
		if (changes != null) {
			for (String id : chosen) {
				shift += ClientState.integer(changes, id, 0);
			}
		}
		return shift;
	}

	/** How many of a type the game needs, with what the chosen characters change. */
	private int needed(String type) {
		JsonObject usual = ClientState.obj(ClientState.state(), "distribution");
		int townsfolk = ClientState.integer(usual, "townsfolk", 0);
		int outsiders = ClientState.integer(usual, "outsider", 0);
		int changed = Math.clamp(outsiders + outsiderShift(), 0, townsfolk + outsiders);
		return switch (type) {
			case "townsfolk" -> townsfolk + outsiders - changed + notDealtChosen();
			case "outsider" -> changed;
			default -> ClientState.integer(usual, type, 0);
		};
	}

	/**
	 * The box, as the app's: the title along its top, the types' counts down its left side, the characters of each type
	 * in rows that wrap, and the buttons along its bottom.
	 */
	private record Box(int x, int y, int w, int h, int tile, int perRow, int gridX, int top) {
	}

	private static final int COUNTS_W = 50;
	private static final int FOOTER = 24;

	private Box box() {
		int w = Math.min(width - 16, 470);
		int perRowRoom = w - COUNTS_W - 14;
		int tile = 36;
		int perRow = 1;
		int gridH = 0;
		for (; tile >= 18; tile -= 2) {
			perRow = Math.max(1, (perRowRoom + 4) / (tile + 4));
			gridH = 0;
			for (String[] type : TYPES) {
				int count = ofType(type[0]).size();
				gridH += Math.max(1, (count + perRow - 1) / perRow) * (tile + 4) + 4;
			}
			if (gridH + 21 + FOOTER + 8 <= height - 12) {
				break;
			}
		}
		int h = Math.min(height - 8, gridH + 21 + FOOTER + 6);
		int x = (width - w) / 2;
		int y = (height - h) / 2;
		// The rows are in the middle of the room right of the counts.
		int gridW = Math.min(perRow, maxRow()) * (tile + 4) - 4;
		int gridX = x + COUNTS_W + 8 + (perRowRoom - gridW) / 2;
		return new Box(x, y, w, h, tile, perRow, gridX, y + 21);
	}

	/** The most characters any type has. */
	private int maxRow() {
		int most = 1;
		for (String[] type : TYPES) {
			most = Math.max(most, ofType(type[0]).size());
		}
		return most;
	}

	@Override
	protected void init() {
		Icons.refresh();
		Box b = box();
		int by = b.y() + b.h() - FOOTER + 2;
		int gap = 3;
		int bw = (b.w() - 12 - 3 * gap) / 4;
		int x = b.x() + 6;
		assign = new CtButton(x, by, bw + 30, 18, "", this::assign).style(CtButton.Style.PRIMARY);
		addRenderableWidget(assign);
		int rest = (b.w() - 12 - (bw + 30) - 3 * gap) / 3;
		x += bw + 30 + gap;
		addRenderableWidget(new CtButton(x, by, rest, 18, "Shuffle", this::shuffle).tooltip("Chooses a random set of the right numbers"));
		x += rest + gap;
		addRenderableWidget(new CtButton(x, by, rest, 18, sorted ? "Script order" : "Sort", () -> {
			sorted = !sorted;
			rebuildWidgets();
		}).tooltip("Each row in the order of the alphabet, or in the script's own"));
		x += rest + gap;
		addRenderableWidget(new CtButton(x, by, rest, 18, "Clear", () -> {
			chosen.clear();
			refreshAssign();
		}).tooltip("Chooses none"));
		refreshAssign();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (!Ui.backdrop(g, parent, width, height, delta)) {
			super.extractBackground(g, mx, my, delta);
		}
	}

	private void refreshAssign() {
		int n = chosen.size() - notDealtChosen();
		assign.setLabel("Pass out " + n + " character" + (n == 1 ? "" : "s"));
		assign.active = n > 0 && n == players();
	}

	private void assign() {
		ClientState.act("deal.chosen", "characters", new ArrayList<>(chosen));
		onClose();
	}

	/**
	 * A random set: the number of each type for this many players. The Demon and the Minions are drawn first, because
	 * one of them may change how many Outsiders there are (the Baron).
	 */
	private void shuffle() {
		chosen.clear();
		Random random = new Random();
		for (String type : List.of("demon", "minion", "outsider", "townsfolk")) {
			List<JsonObject> list = ofType(type);
			Collections.shuffle(list, random);
			list.stream().limit(needed(type)).forEach(c -> chosen.add(ClientState.str(c, "id", "")));
		}
		// The Drunk came up: one more Townsfolk goes in its place.
		List<JsonObject> townsfolk = ofType("townsfolk");
		Collections.shuffle(townsfolk, random);
		for (JsonObject c : townsfolk) {
			if (chosenOf("townsfolk") >= needed("townsfolk")) {
				break;
			}
			chosen.add(ClientState.str(c, "id", ""));
		}
		refreshAssign();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int n = players();
		Box b = box();
		Ui.box(g, b.x(), b.y(), b.w(), b.h(), "Select the characters for " + n + " player" + (n == 1 ? "" : "s"));
		tiles.clear();
		int tile = b.tile();
		int y = b.top();
		for (String[] typeRow : TYPES) {
			String type = typeRow[0];
			List<JsonObject> list = ofType(type);
			int rows = Math.max(1, (list.size() + b.perRow() - 1) / b.perRow());
			int have = chosenOf(type);
			int want = needed(type);
			// The type's count beside its rows, in its colour: green once there are as many as the game needs.
			int countsY = y + (rows * (tile + 4) - 4) / 2 - 8;
			Ui.centred(g, typeRow[1], b.x() + 6 + COUNTS_W / 2, countsY, 0.75f, GrimoireScreen.typeColor(type) | 0xFF404040, false);
			Ui.centred(g, have + " / " + want, b.x() + 6 + COUNTS_W / 2, countsY + 8, 1f, have == want ? 0xFF9FE0A0 : Ui.TEXT, false);
			for (int i = 0; i < list.size(); i++) {
				JsonObject character = list.get(i);
				int row = i / b.perRow();
				int inRow = Math.min(b.perRow(), list.size() - row * b.perRow());
				// Each row in the middle, as the app's.
				int rowX = b.gridX() + (Math.min(b.perRow(), maxRow()) - inRow) * (tile + 4) / 2;
				int x = rowX + (i % b.perRow()) * (tile + 4);
				int ty = y + row * (tile + 4);
				boolean picked = chosen.contains(ClientState.str(character, "id", ""));
				boolean hover = Ui.inside(mx, my, x, ty, tile, tile);
				int glow = GrimoireScreen.typeColor(type) | 0xFF303030;
				if (picked) {
					// A glow in the team's colour round a chosen token.
					g.fill(x - 2, ty - 2, x + tile + 2, ty + tile + 2, (glow & 0x00FFFFFF) | 0x90000000);
				}
				Ui.sprite(g, "seat", x, ty, tile, tile, picked ? 0xFFFFFFFF : hover ? 0xFFC0C0C0 : 0xFF8A8A8A);
				if (picked) {
					Ui.sprite(g, "seat_rim", x, ty, tile, tile, glow);
				}
				int icon = Icons.crispSize((int) (tile * 0.56));
				Icons.draw(g, character, Icons.usualTeam(character), x + (tile - icon) / 2, ty + (tile - 7 - icon) / 2 + 1, icon, picked ? 0xFFFFFFFF : 0xFFB0B0B0);
				// The name across the token's foot: all of it, on two lines where it has two words and one is too few
				// (a token too small for two lines under its picture has it on one, cut short).
				int room = (int) ((tile - 2) / 0.5f);
				List<String> name = tile >= 28 ? Ui.nameLines(ClientState.str(character, "name", "?"), room)
					: List.of(Ui.fit(ClientState.str(character, "name", "?"), room));
				int band = ty + tile - 3 - name.size() * 5;
				g.fill(x + 1, band, x + tile - 1, ty + tile - 2, 0xC0241A10);
				for (int line = 0; line < name.size(); line++) {
					Ui.centred(g, name.get(line), x + tile / 2, band + 2 + line * 5, 0.5f, picked ? Ui.TEXT : 0xFFB8B0A0, false);
				}
				tiles.add(new Tile(character, x, ty, tile));
			}
			y += rows * (tile + 4) + 4;
		}
		super.extractRenderState(g, mx, my, delta);
		for (Tile tile1 : tiles) {
			if (Ui.inside(mx, my, tile1.x(), tile1.y(), tile1.size(), tile1.size())) {
				tooltip(g, tile1.character(), mx, my);
			}
		}
	}

	private void tooltip(GuiGraphicsExtractor g, JsonObject character, int mx, int my) {
		List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>(font.split(Component.literal(ClientState.str(character, "name", "?")), 200));
		lines.addAll(font.split(Component.literal(ClientState.str(character, "ability", "")), 200));
		if (ClientState.bool(character, "notDealt")) {
			lines.addAll(font.split(Component.literal("Nobody is dealt this token: choose one more Townsfolk. One of the Townsfolk gets its reminder token."), 200));
		}
		int w = 0;
		for (net.minecraft.util.FormattedCharSequence line : lines) {
			w = Math.max(w, font.width(line));
		}
		int h = lines.size() * 10;
		int x = Math.max(4, Math.min(mx + 10, width - w - 8));
		int y = Math.max(4, Math.min(my + 10, height - h - 6));
		Ui.sprite(g, "menu", x - 4, y - 4, w + 8, h + 7);
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), x, y + i * 10, i == 0 ? Ui.WHITE : 0xFFC8C0B0);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		Box b = box();
		if (!Ui.inside(event.x(), event.y(), b.x(), b.y(), b.w(), b.h())) {
			// A click beside the box closes it, as in the app.
			onClose();
			return true;
		}
		for (Tile tile : tiles) {
			if (Ui.inside(event.x(), event.y(), tile.x(), tile.y(), tile.size(), tile.size())) {
				String id = ClientState.str(tile.character(), "id", "");
				if (!chosen.remove(id)) {
					chosen.add(id);
				}
				refreshAssign();
				return true;
			}
		}
		return false;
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
