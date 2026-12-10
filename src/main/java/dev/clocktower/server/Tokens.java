package dev.clocktower.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The mod's tokens, in the world. The mod has a font ({@value #FONT}) whose letters are its own pictures: the square
 * token's face, the mark on its back, every character's icon in its own colours and in the good and evil sides'
 * colours, and a dead player's vote token. A line of text over a seat shows them: the tokens of the grimoire's reveal,
 * and the vote token beside "Dead".
 *
 * <p>Minecraft puts a letter where its line's width says, and counts a picture's width only as far as its drawing
 * goes: so a drawing that doesn't fill its picture would sit off the middle of the token. Each letter therefore comes
 * with how far it has to be moved for its drawing to be dead centre, measured from the pictures when the font was
 * made ({@code assets/clocktower/tokens.json}, which lists every letter of {@code font/token.json}).
 */
final class Tokens {
	/** The font's name, as text names it. */
	static final String FONT = "clocktower:token";
	private static final String FILE = "/assets/clocktower/tokens.json";
	private static final String FACE = "clocktower:gui/sprites/seat.png";
	private static final String MARK = "clocktower:item/clock_hub.png";
	private static final String VOTE_TOKEN = "clocktower:gui/sprites/vote_token.png";
	private static final String ICONS = "clocktower:character/";
	private static final Map<String, Letter> LETTERS = load();

	/**
	 * A picture of the font.
	 *
	 * @param text the letter, as a command writes it (an escape, so commands stay plain text)
	 * @param x    how far right the letter must move for its drawing to be centred, in blocks, at size 1
	 * @param y    how far up
	 */
	record Letter(String text, double x, double y) {
		/** The letter as a piece of text, as a command writes it: in the mod's font, and in {@code colour} (null: as it is painted). */
		String written(String colour) {
			return "{text:\"" + text + "\",font:\"" + FONT + "\"" + (colour == null ? "" : ",color:\"" + colour + "\"") + "}";
		}
	}

	private Tokens() {
	}

	private static Map<String, Letter> load() {
		Map<String, Letter> letters = new HashMap<>();
		try (InputStream in = Tokens.class.getResourceAsStream(FILE)) {
			if (in == null) {
				throw new IllegalStateException(FILE + " is missing from the mod");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				JsonObject all = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("letters");
				for (Map.Entry<String, JsonElement> entry : all.entrySet()) {
					JsonObject o = entry.getValue().getAsJsonObject();
					String letter = String.format(Locale.ROOT, "\\u%04x", (int) o.get("letter").getAsString().charAt(0));
					letters.put(entry.getKey(), new Letter(letter, o.get("x").getAsDouble(), o.get("y").getAsDouble()));
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return Map.copyOf(letters);
	}

	/** The square token's face. */
	static Letter face() {
		return LETTERS.get(FACE);
	}

	/** The mark on a token's back: the clock's hub. */
	static Letter mark() {
		return LETTERS.get(MARK);
	}

	/** A dead player's vote token: the purple piece that goes on their shroud once their ghost vote is spent. */
	static Letter voteToken() {
		return LETTERS.get(VOTE_TOKEN);
	}

	/**
	 * A character's icon: in its own colours ({@code tint} "n"), or the good side's ("g") or the evil side's ("e"). A
	 * character without a picture of its own (one from a homebrew script) gets its type's.
	 *
	 * @param type "townsfolk", "outsider", "minion", "demon", "traveller", or anything else
	 */
	static Letter icon(String roleId, String type, String tint) {
		Letter own = LETTERS.get(ICONS + roleId + "_" + tint + ".png");
		if (own != null) {
			return own;
		}
		Letter byType = LETTERS.get(ICONS + "_" + type + "_" + tint + ".png");
		return byType != null ? byType : LETTERS.get(ICONS + "_custom_" + tint + ".png");
	}

	/** Whether a character has a picture of its own. */
	static boolean hasIcon(String roleId) {
		return LETTERS.containsKey(ICONS + roleId + "_n.png");
	}

	/** Every picture of the font, by its file. */
	static Map<String, Letter> all() {
		return LETTERS;
	}
}
