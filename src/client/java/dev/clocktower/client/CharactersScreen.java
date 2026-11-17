package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Choosing the characters to deal (key 5 in the Storyteller's grimoire, before the game): the script's characters in
 * a row for each type, with how many are chosen and how many a game of this size has. A row that doesn't fit gets
 * arrows. <i>Assign</i> deals the chosen characters to the players at random (nobody is told yet); <i>Shuffle</i>
 * picks a random set of the right numbers; <i>Sort</i> puts each row in the order of the alphabet, or back in the
 * script's own.
 *
 * <p>The Drunk is chosen like any Outsider but is never dealt: one more Townsfolk is, and one of the Townsfolk gets
 * the Drunk's reminder token. So with the Drunk chosen, the Townsfolk row asks for one more.
 */
final class CharactersScreen extends Screen {
	private static final String[][] TYPES = {{"townsfolk", "Townsfolk"}, {"outsider", "Outsiders"}, {"minion", "Minions"}, {"demon", "Demons"}};
	private static final int LABEL_W = 62;

	private record Tile(JsonObject character, int x, int y, int size) {
	}

	private record Arrow(String type, int step, int x, int y) {
	}

	private final Screen parent;
	private final Set<String> chosen = new LinkedHashSet<>();
	private final Map<String, Integer> page = new HashMap<>();
	private final List<Tile> tiles = new ArrayList<>();
	private final List<Arrow> arrows = new ArrayList<>();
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

	private int needed(String type) {
		int usual = ClientState.integer(ClientState.obj(ClientState.state(), "distribution"), type, 0);
		return "townsfolk".equals(type) ? usual + notDealtChosen() : usual;
	}

	@Override
	protected void init() {
		Icons.refresh();
		int by = height - 24;
		int bw = Math.min(118, (width - 20) / 4 - 4);
		int x = width / 2 - (4 * bw + 12) / 2;
		assign = new CtButton(x, by, bw, 20, "", this::assign).style(CtButton.Style.PRIMARY);
		addRenderableWidget(assign);
		addRenderableWidget(new CtButton(x + bw + 4, by, bw, 20, "Shuffle", this::shuffle).tooltip("Chooses a random set of the right numbers"));
		addRenderableWidget(new CtButton(x + 2 * (bw + 4), by, bw, 20, sorted ? "Script order" : "Sort", () -> {
			sorted = !sorted;
			rebuildWidgets();
		}).tooltip("Each row in the order of the alphabet, or in the script's own"));
		addRenderableWidget(new CtButton(x + 3 * (bw + 4), by, bw, 20, "Back", this::onClose));
		refreshAssign();
	}

	private void refreshAssign() {
		int n = chosen.size() - notDealtChosen();
		assign.setLabel("Assign " + n + " character" + (n == 1 ? "" : "s"));
		assign.active = n > 0 && n == players();
	}

	private void assign() {
		ClientState.act("deal.chosen", "characters", new ArrayList<>(chosen));
		onClose();
	}

	/** A random set: the usual number of each type for this many players. Setup-changing characters are left to you. */
	private void shuffle() {
		chosen.clear();
		Random random = new Random();
		for (String[] type : TYPES) {
			List<JsonObject> list = ofType(type[0]);
			Collections.shuffle(list, random);
			list.stream().limit(needed(type[0])).forEach(c -> chosen.add(ClientState.str(c, "id", "")));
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
		g.fill(0, 0, width, height, 0xD0080810);
		int n = players();
		g.centeredText(font, "Select the characters for " + n + " player" + (n == 1 ? "" : "s"), width / 2, 8, Ui.GOLD);
		tiles.clear();
		arrows.clear();
		int top = 24;
		int rowH = Math.max(30, (height - top - 30) / TYPES.length);
		int tile = Math.clamp(rowH - 8, 24, 44);
		int left = Math.max(8, (width - 720) / 2);
		int room = Math.min(width - 16, 720) - LABEL_W - 28;
		int perRow = Math.max(1, room / (tile + 4));
		for (int t = 0; t < TYPES.length; t++) {
			String type = TYPES[t][0];
			List<JsonObject> list = ofType(type);
			int y = top + t * rowH;
			int have = chosenOf(type);
			int want = needed(type);
			int colour = GrimoireScreen.typeColor(type) | 0xFF404040;
			g.text(font, TYPES[t][1], left, y + tile / 2 - 9, colour, false);
			g.text(font, have + " / " + want, left, y + tile / 2 + 2, have == want ? 0xFF9FE0A0 : Ui.TEXT, false);
			int pages = Math.max(1, (list.size() + perRow - 1) / perRow);
			int at = Math.clamp(page.getOrDefault(type, 0), 0, pages - 1);
			page.put(type, at);
			int x0 = left + LABEL_W + 14;
			if (pages > 1) {
				// Only a row that doesn't fit has arrows.
				arrow(g, type, -1, left + LABEL_W, y + tile / 2 - 6, at > 0, mx, my);
				arrow(g, type, 1, x0 + perRow * (tile + 4), y + tile / 2 - 6, at < pages - 1, mx, my);
			}
			for (int i = at * perRow; i < Math.min(list.size(), (at + 1) * perRow); i++) {
				JsonObject character = list.get(i);
				int x = x0 + (i - at * perRow) * (tile + 4);
				boolean picked = chosen.contains(ClientState.str(character, "id", ""));
				boolean hover = Ui.inside(mx, my, x, y, tile, tile);
				Ui.sprite(g, "seat", x, y, tile, tile, picked ? 0xFFFFFFFF : hover ? 0xFFA0A0A0 : 0xFF6A6A6A);
				if (picked) {
					Ui.sprite(g, "seat_rim", x, y, tile, tile, Ui.GOLD);
				}
				int icon = Icons.crispSize((int) (tile * 0.56));
				Icons.draw(g, character, Icons.usualTeam(character), x + (tile - icon) / 2, y + (tile - 7 - icon) / 2 + 1, icon, picked ? 0xFFFFFFFF : 0xFF909090);
				g.fill(x + 2, y + tile - 8, x + tile - 2, y + tile - 2, 0xC0241A10);
				Ui.centred(g, Ui.fit(ClientState.str(character, "name", "?"), (int) ((tile - 6) / 0.5f)), x + tile / 2, y + tile - 6, 0.5f,
					picked ? Ui.TEXT : 0xFFA09888, false);
				tiles.add(new Tile(character, x, y, tile));
			}
		}
		super.extractRenderState(g, mx, my, delta);
		for (Tile tile1 : tiles) {
			if (Ui.inside(mx, my, tile1.x(), tile1.y(), tile1.size(), tile1.size())) {
				tooltip(g, tile1.character(), mx, my);
			}
		}
	}

	private void arrow(GuiGraphicsExtractor g, String type, int step, int x, int y, boolean active, int mx, int my) {
		boolean hover = active && Ui.inside(mx, my, x, y, 12, 12);
		Ui.sprite(g, !active ? "button_disabled" : hover ? "button_hover" : "button", x, y, 12, 12);
		g.centeredText(font, step < 0 ? "◀" : "▶", x + 6, y + 2, active ? Ui.WHITE : Ui.TEXT_DIM);
		if (active) {
			arrows.add(new Arrow(type, step, x, y));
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
		for (Arrow arrow : arrows) {
			if (Ui.inside(event.x(), event.y(), arrow.x(), arrow.y(), 12, 12)) {
				page.merge(arrow.type(), arrow.step(), Integer::sum);
				return true;
			}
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
