package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.core.RoleDefinition;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The grimoire's reveal at the end of a game needs three things to agree: the characters the mod knows, what each one's
 * figure holds and sounds like while it acts its character out ({@link RevealEmotes}), and the animation pack's clip
 * for each (in resourcepack/clocktower-animations). And the tokens over the seats need every picture of the mod's
 * token font to be where the mod thinks it is. (How it all looks is checked by "gradlew runWorldCheckPack".)
 */
class RevealTest {
	private static final Path CEM = Path.of("resourcepack", "clocktower-animations", "assets", "minecraft", "optifine", "cem");
	private static final Path ASSETS = Path.of("src", "main", "resources", "assets", "clocktower");
	/** The types of character that sit in a seat, and so are revealed. */
	private static final List<String> SEATED = List.of("townsfolk", "outsider", "minion", "demon", "traveller");

	/** A server's folder with nothing in it: the official characters that come with the mod. */
	@TempDir
	Path config;

	/** Every character that can sit in a seat, with its type. */
	private Map<String, String> characters() {
		Map<String, String> out = new TreeMap<>();
		for (RoleDefinition role : ServerData.load(config).registry().all()) {
			String type = role.type().name().toLowerCase(Locale.ROOT);
			if (SEATED.contains(type)) {
				out.put(role.id(), type);
			}
		}
		return out;
	}

	/** The pack's reveal clips: what follows {@link Ending#REVEAL_CLIP} in the name, and the number of its model. */
	private static Map<String, Integer> clips(String kind) throws IOException {
		Properties rules = new Properties();
		try (var in = Files.newBufferedReader(CEM.resolve(kind + ".properties"))) {
			rules.load(in);
		}
		Map<String, Integer> clips = new TreeMap<>();
		for (int rule = 1; rules.containsKey("name." + rule); rule++) {
			String name = rules.getProperty("name." + rule);
			if (name.startsWith(Ending.REVEAL_CLIP)) {
				clips.put(name.substring(Ending.REVEAL_CLIP.length()), Integer.valueOf(rules.getProperty("models." + rule)));
			}
		}
		return clips;
	}

	private static JsonObject animation(Path file) throws IOException {
		JsonObject jem = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		for (JsonElement m : jem.getAsJsonArray("models")) {
			JsonObject part = m.getAsJsonObject();
			if (part.has("animations")) {
				return part.getAsJsonArray("animations").get(0).getAsJsonObject();
			}
		}
		throw new AssertionError(file + " has no animation");
	}

	@Test
	void everyCharacterHasAnEmoteOfItsOwnInTheWorldAndInThePack() throws IOException {
		Map<String, String> characters = characters();
		assertTrue(characters.size() >= 156, "the official characters: " + characters.size());
		Map<String, Integer> clips = clips("player");
		assertEquals(clips, clips("player_slim"), "slim skins have their own model, with every clip");
		for (var character : characters.entrySet()) {
			String id = character.getKey();
			assertTrue(RevealEmotes.has(id), id + " has no emote of its own in the world (what it holds, its sounds)");
			assertEquals(Ending.REVEAL_CLIP + id, Ending.revealClip(id, character.getValue()));
			assertTrue(clips.containsKey(id), "the pack has no clip for " + id);
			assertFalse(RevealEmotes.of(id, character.getValue()).cues().isEmpty(), id + " makes no sound");
		}
		// Anyone the mod has no emote for (a homebrew script's character) acts as its type does.
		Set<String> expected = new TreeSet<>(characters.keySet());
		for (String type : SEATED) {
			assertTrue(RevealEmotes.types().contains(type), type);
			assertTrue(clips.containsKey("_" + type), "the pack has no clip for any " + type);
			expected.add("_" + type);
		}
		assertEquals(expected, clips.keySet(), "and the pack has no clip left over from a character that is gone");
		assertEquals(characters.keySet(), new TreeSet<>(RevealEmotes.roles()), "nor the mod an emote");
		// No two characters hold and sound alike: each emote is its own.
		Set<String> seen = new HashSet<>();
		for (String id : characters.keySet()) {
			RevealEmotes.Emote emote = RevealEmotes.of(id, characters.get(id));
			assertTrue(seen.add(emote.equipment() + emote.cues()), id + " is the same in the world as another character");
		}
	}

	@Test
	void everyEmoteEndsInTheFlourishOfItsFiguresSide() throws IOException {
		Set<String> moves = new HashSet<>();
		for (var clip : clips("player").entrySet()) {
			for (String kind : List.of("player", "player_slim")) {
				JsonObject a = animation(CEM.resolve(kind + clip.getValue() + ".jem"));
				// The side is read from the figure itself: the mod gives an evil one less health (which nothing shows).
				assertEquals("if(health<" + Ending.EVIL_BELOW_HEALTH + ",1,0)", a.get("var.evil").getAsString(), clip.getKey());
				assertEquals("1-var.evil", a.get("var.good").getAsString(), clip.getKey());
				// The good open their arms, and put a hand to their heart; the evil rub their hands, and fold their arms.
				for (String part : List.of("var.gu", "var.gh")) {
					assertTrue(a.get(part).getAsString().startsWith("var.good*"), clip.getKey() + " " + part);
				}
				for (String part : List.of("var.er", "var.ef")) {
					assertTrue(a.get(part).getAsString().startsWith("var.evil*"), clip.getKey() + " " + part);
				}
				for (String arm : List.of("right_arm.rx", "left_arm.rx")) {
					String value = a.get(arm).getAsString();
					assertTrue(value.contains("var.gu") && value.contains("var.er") && value.contains("var.ef"), clip.getKey() + " " + arm);
				}
				assertTrue(a.get("right_arm.rx").getAsString().contains("var.gh"), "the right hand goes to the heart: " + clip.getKey());
				// The body bows and leans from the hips, and the legs stay under it.
				assertEquals("var.t", a.get("body.rx").getAsString());
				assertEquals("var.s", a.get("body.rz").getAsString());
				assertTrue(a.has("right_leg.rx") && a.has("left_leg.rx") && a.has("head.rx") && a.has("head.ry"), clip.getKey());
			}
			// What a clip does before the flourish is its own: no two characters act alike.
			JsonObject a = animation(CEM.resolve("player" + clip.getValue() + ".jem"));
			StringBuilder own = new StringBuilder();
			for (String key : List.of("var.t", "var.s", "var.k", "var.y", "head.rx", "head.ry", "head.rz", "right_arm.rx", "right_arm.ry", "right_arm.rz",
				"left_arm.rx", "left_arm.ry", "left_arm.rz", "right_leg.rx", "left_leg.rx")) {
				own.append(a.get(key).getAsString()).append('|');
			}
			a.entrySet().stream().filter(e -> e.getKey().matches("var\\.e\\d+")).forEach(e -> own.append(e.getValue().getAsString()).append('|'));
			assertTrue(moves.add(own.toString()), clip.getKey() + " acts exactly as another character does");
		}
	}

	/**
	 * Where the middle of a picture's drawing is, from where Minecraft puts its letter, as {@link Tokens} must have it
	 * (in blocks, at size 1: how far to move it right and up for the drawing to be dead centre on its text display's
	 * spot).
	 *
	 * <p>Minecraft draws a one-letter line from {@code 1 - advance / 2} pixels across, where the letter's advance is
	 * its picture's width up to its last column that isn't empty, scaled and rounded, plus one; it starts the line 9
	 * pixels above the display's spot, and draws the picture's top {@code 7 - ascent} below that. A pixel of text is
	 * 0.025 of a block. (Filmed and measured in the game: every icon sat within a hundredth of a pixel of the middle of
	 * its token, at two sizes.)
	 */
	private static double[] middle(BufferedImage image, int height, int ascent) {
		int left = Integer.MAX_VALUE;
		int right = -1;
		int top = Integer.MAX_VALUE;
		int bottom = -1;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				if ((image.getRGB(x, y) >>> 24) != 0) {
					left = Math.min(left, x);
					right = Math.max(right, x);
					top = Math.min(top, y);
					bottom = Math.max(bottom, y);
				}
			}
		}
		assertTrue(right >= 0, "the picture is empty");
		double scale = (double) height / image.getHeight();
		int advance = (int) (0.5 + (right + 1) * scale) + 1;
		double across = 1 - advance / 2.0 + (left + right + 1) * scale / 2;
		double down = 7 - ascent + (top + bottom + 1) * scale / 2;
		return new double[] {-across * 0.025, (down - 9) * 0.025};
	}

	@Test
	void everyPictureOfATokenIsDeadCentreOnIt() throws IOException {
		// The font the tokens are written in: a letter a picture.
		JsonObject font = JsonParser.parseString(Files.readString(ASSETS.resolve("font/token.json"))).getAsJsonObject();
		Map<String, Tokens.Letter> letters = Tokens.all();
		assertEquals(font.getAsJsonArray("providers").size(), letters.size(), "the mod knows every picture of the font, and no other");
		Set<String> used = new HashSet<>();
		for (JsonElement p : font.getAsJsonArray("providers")) {
			JsonObject provider = p.getAsJsonObject();
			String file = provider.get("file").getAsString();
			assertEquals("bitmap", provider.get("type").getAsString());
			String letter = provider.getAsJsonArray("chars").get(0).getAsString();
			assertEquals(1, letter.length(), file);
			assertTrue(letter.charAt(0) >= 0xE000 && letter.charAt(0) <= 0xF8FF, file + ": a letter no keyboard types and no other font draws");
			assertTrue(used.add(letter), file + " shares its letter");
			Tokens.Letter known = letters.get(file);
			assertNotNull(known, file);
			assertEquals(String.format(Locale.ROOT, "\\u%04x", (int) letter.charAt(0)), known.text(), file);
			// The picture is in the mod, and the mod has its middle right: an icon that is drawn again has to be measured
			// again (tokens.json has to say what this works out), or it would sit off the middle of its token.
			assertTrue(file.startsWith("clocktower:"), file);
			Path picture = ASSETS.resolve("textures").resolve(file.substring("clocktower:".length()));
			assertTrue(Files.exists(picture), picture.toString());
			double[] middle = middle(ImageIO.read(picture.toFile()), provider.get("height").getAsInt(), provider.get("ascent").getAsInt());
			assertEquals(middle[0], known.x(), 2e-5, file + ": its drawing isn't in the middle of its token, side to side");
			assertEquals(middle[1], known.y(), 2e-5, file + ": its drawing isn't in the middle of its token, up and down");
		}
		assertNotNull(Tokens.face());
		assertNotNull(Tokens.mark());
		// Every character has a picture to show: its own or its type's, in its own colours and in each side's.
		for (var character : characters().entrySet()) {
			for (String tint : List.of("n", "g", "e")) {
				assertNotNull(Tokens.icon(character.getKey(), character.getValue(), tint), character.getKey() + " " + tint);
			}
		}
		assertNotNull(Tokens.icon("somebodys_homebrew", "minion", "e"));
		assertNotNull(Tokens.icon("somebodys_homebrew", "something_new", "n"));
		assertNotEquals(Tokens.icon("imp", "demon", "g").text(), Tokens.icon("imp", "demon", "e").text());
	}
}
