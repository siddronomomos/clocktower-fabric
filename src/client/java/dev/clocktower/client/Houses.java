package dev.clocktower.client;

import dev.clocktower.client.ui.Ui;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Where the players are, for the Storyteller's grimoire (nobody else is told): inside a home, or a public place. In words,
 * and as a little house on the edge of a player's picture.
 */
final class Houses {
	/** A small house: 'r' its roof, 'w' its wall, 'd' its door. */
	private static final String[] HOUSE = {
		"....r....",
		"...rrr...",
		"..rrrrr..",
		".rrrrrrr.",
		"rrrrrrrrr",
		".wwwwwww.",
		".wwdddww.",
		".wwdddww.",
		".wwdddww.",
	};
	/** A house with a window of 8 by 8 under its roof ('o': filled in by whoever draws it): for a face, or a letter. */
	private static final String[] HOUSE_WITH_WINDOW = {
		"....rrrr....",
		"..rrrrrrrr..",
		"rrrrrrrrrrrr",
		".wwwwwwwwww.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".woooooooow.",
		".wwwwwwwwww.",
	};
	private static final int HOUSE_EDGE = Ui.EDGE;
	private static final int HOUSE_DARK = 0xFF1C1826;
	/** At home: quiet. */
	private static final int HOME_ROOF = 0xFF9494BE;
	private static final int HOME_WALL = 0xFF64648C;
	/** In someone else's home, or a public place: that is what the Storyteller looks for. */
	private static final int AWAY_ROOF = Ui.GOLD;
	private static final int AWAY_WALL = 0xFF9A7420;

	private Houses() {
	}

	/**
	 * The house of a player who is somewhere private (a home at night, a public place by day), with its middle there. At
	 * home it is a quiet one. In someone else's home it is a gold one with that player's face under its roof; in a public
	 * place, with the place's first letter.
	 *
	 * @param large whether there is room for more than a small one: that says only that they aren't at home, and the
	 *              tooltip says where they are
	 */
	static void draw(GuiGraphicsExtractor g, Snapshot state, Snapshot.Seat seat, int middleX, int middleY, boolean large) {
		String inside = seat.inside();
		if (inside == null || !seat.isPrivate()) {
			return;
		}
		if (isTheirOwn(state, seat)) {
			pixels(g, HOUSE, middleX - 4, middleY - 4, HOME_ROOF, HOME_WALL);
			return;
		}
		Snapshot.Seat host = homeSeat(state, inside);
		boolean nobodys = inside.startsWith("home:") && (host == null || host.empty());
		if (!large || nobodys) {
			pixels(g, HOUSE, middleX - 4, middleY - 4, AWAY_ROOF, AWAY_WALL);
			return;
		}
		int x = middleX - 6;
		int y = middleY - 6;
		pixels(g, HOUSE_WITH_WINDOW, x, y, AWAY_ROOF, AWAY_WALL);
		if (host == null || !Faces.draw(g, host, x + 2, y + 4, 8, Ui.WHITE)) {
			// In the window: a public place's first letter (or the host's, where they have no face to show).
			String name = host == null ? placeName(state, inside) : host.name();
			String letter = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
			g.centeredText(Ui.font(), letter, x + 6, y + 4, Ui.WHITE);
		}
	}

	/** Rows of pixels, one screen pixel each, with a dark edge round them: 'r' and 'w' in the two colours, 'd' and 'o' dark. */
	private static void pixels(GuiGraphicsExtractor g, String[] rows, int x, int y, int roof, int wall) {
		for (int pass = 0; pass < 2; pass++) {
			for (int row = 0; row < rows.length; row++) {
				String line = rows[row];
				for (int start = 0; start < line.length(); ) {
					char c = line.charAt(start);
					int end = start + 1;
					while (end < line.length() && line.charAt(end) == c) {
						end++;
					}
					if (c != '.' && pass == 0) {
						g.fill(x + start - 1, y + row - 1, x + end + 1, y + row + 2, HOUSE_EDGE);
					} else if (c != '.') {
						g.fill(x + start, y + row, x + end, y + row + 1, c == 'r' ? roof : c == 'w' ? wall : HOUSE_DARK);
					}
					start = end;
				}
			}
		}
	}

	/** The seat whose home this is ("home:3" is the third seat's), or null: a public place, or no such seat. */
	private static Snapshot.Seat homeSeat(Snapshot state, String place) {
		if (!place.startsWith("home:")) {
			return null;
		}
		List<? extends Snapshot.Seat> seats = state.seats();
		int number = Integer.parseInt(place.substring(5));
		return number >= 1 && number <= seats.size() ? seats.get(number - 1) : null;
	}

	private static boolean isTheirOwn(Snapshot state, Snapshot.Seat seat) {
		return seat.inside().equals("home:" + (state.seats().indexOf(seat) + 1));
	}

	/** A place as it is called: "seat 3's home", or a public place by the name the Storyteller gave it. */
	static String placeName(Snapshot state, String key) {
		if (key.startsWith("home:")) {
			return "seat " + key.substring(5) + "'s home";
		}
		String wanted = key.substring(key.indexOf(':') + 1);
		return state.places().stream().filter(name -> name.equalsIgnoreCase(wanted)).findFirst().orElse(wanted);
	}

	/**
	 * Where a player is, in a few words, while it is somewhere private: "At home", "Inside Kat's home", "Inside
	 * Graveyard". Null otherwise.
	 */
	static String whereabouts(Snapshot state, Snapshot.Seat seat) {
		String inside = seat.inside();
		if (inside == null || !seat.isPrivate()) {
			return null;
		}
		if (isTheirOwn(state, seat)) {
			return "At home";
		}
		Snapshot.Seat host = homeSeat(state, inside);
		return host != null && !host.empty() ? "Inside " + host.name() + "'s home" : "Inside " + placeName(state, inside);
	}
}
