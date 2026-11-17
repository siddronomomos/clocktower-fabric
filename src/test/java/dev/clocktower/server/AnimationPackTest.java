package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The resource pack in resourcepack/clocktower-animations must keep matching what the mod does. Every figure of a
 * show is a body model (a mannequin, which Minecraft draws with the player model): the pack recognises each by the
 * name the mod gives it, and has a clip (a player model with an animation) for every part a figure plays. (How it
 * looks is checked by "gradlew runWorldCheckPack".)
 */
class AnimationPackTest {
	private static final Path PACK = Path.of("resourcepack", "clocktower-animations");
	private static final Path CEM = PACK.resolve("assets/minecraft/optifine/cem");
	private static final Path MOD = Path.of("src", "main", "resources", "assets", "clocktower");

	private static Properties properties(Path file) throws IOException {
		Properties p = new Properties();
		try (var in = Files.newBufferedReader(file)) {
			p.load(in);
		}
		return p;
	}

	@Test
	void theFiguresSkinsAreInTheModAndGlow() throws IOException {
		for (String figure : List.of("executioner", "reaper", "angel")) {
			Path skin = MOD.resolve("textures/entity/figure/" + figure + ".png");
			assertTrue(Files.exists(skin), skin.toString());
			BufferedImage image = ImageIO.read(skin.toFile());
			assertEquals(64, image.getWidth());
			assertEquals(64, image.getHeight());
			// The glowing layer for Entity Texture Features: something in it, but not everything.
			BufferedImage glow = ImageIO.read(skin.resolveSibling(figure + "_e.png").toFile());
			int glowing = 0;
			for (int y = 0; y < 64; y++) {
				for (int x = 0; x < 64; x++) {
					glowing += (glow.getRGB(x, y) >>> 24) != 0 ? 1 : 0;
				}
			}
			assertTrue(glowing > 10 && glowing < 600, figure + " glows in " + glowing + " pixels");
		}
		// The charred bones of the pyre and the lightning: a skin only, with no part in the pack.
		assertTrue(Files.exists(MOD.resolve("textures/entity/figure/bones.png")));
		// The reaper's scythe is an item of the mod.
		for (String file : List.of("items/show_scythe.json", "models/item/show_scythe.json", "textures/item/show_scythe.png")) {
			assertTrue(Files.exists(MOD.resolve(file)), file);
		}
	}

	/** The pieces hung on a part of a model, and the pieces hung on those. */
	private static void collect(JsonObject part, List<JsonObject> into) {
		if (!part.has("submodels")) {
			return;
		}
		for (JsonElement s : part.getAsJsonArray("submodels")) {
			into.add(s.getAsJsonObject());
			collect(s.getAsJsonObject(), into);
		}
	}

	@Test
	void theCrowsAreTheGreyParrotsTheModNames() throws IOException {
		// Minecraft 26.3 calls the grey parrot's texture parrot_grey.png; the pack's rule must use that name.
		Path parrots = PACK.resolve("assets/minecraft/optifine/random/entity/parrot");
		Properties rule = properties(parrots.resolve("parrot_grey.properties"));
		assertEquals(CircleStage.CROW_NAME, rule.getProperty("name.1"));
		assertEquals("2", rule.getProperty("textures.1"));
		BufferedImage crow = ImageIO.read(parrots.resolve("parrot_grey2.png").toFile());
		assertEquals(32, crow.getWidth());
		assertEquals(32, crow.getHeight());
		assertFalse(Files.exists(parrots.resolve("parrot_grey.png")), "other grey parrots keep their colours");
	}

	/** The one animation of a model file (they are all on its head part). */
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
	void theModHasItsOwnLogo() throws IOException {
		// The icon in the list of mods: the mod's own drawing (not the template's placeholder), square, in colour,
		// and drawn as pixel art (each of its 32 by 32 pixels a square).
		BufferedImage logo = ImageIO.read(MOD.resolve("icon.png").toFile());
		assertEquals(256, logo.getWidth());
		assertEquals(256, logo.getHeight());
		java.util.Set<Integer> colours = new java.util.HashSet<>();
		for (int y = 0; y < 256; y++) {
			for (int x = 0; x < 256; x++) {
				colours.add(logo.getRGB(x, y));
				assertEquals(logo.getRGB(x / 8 * 8, y / 8 * 8), logo.getRGB(x, y), "pixel " + x + "," + y);
			}
		}
		assertTrue(colours.size() > 12, "a picture, not a placeholder: " + colours.size() + " colours");
	}

	@Test
	void thePackDescribesItselfForMinecraft26() throws IOException {
		JsonObject meta = JsonParser.parseString(Files.readString(PACK.resolve("pack.mcmeta"))).getAsJsonObject().getAsJsonObject("pack");
		assertEquals(97, meta.get("min_format").getAsInt());
		assertTrue(meta.get("description").getAsString().contains("EMF"));
		assertTrue(Files.exists(PACK.resolve("pack.png")));
	}
}
