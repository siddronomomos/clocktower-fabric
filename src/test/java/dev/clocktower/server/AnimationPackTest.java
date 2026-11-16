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
import java.util.List;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The optional resource pack in resourcepack/clocktower-animations must keep matching what the mod
 * does: it recognises the executioner by the name the mod gives it, and its model must use the
 * armor stand's part names and stay inside its texture. (How it looks is checked by "gradlew runWorldCheckPack".)
 */
class AnimationPackTest {
	private static final Path PACK = Path.of("resourcepack", "clocktower-animations");
	private static final Path CEM = PACK.resolve("assets/minecraft/optifine/cem");

	private static Properties properties(Path file) throws IOException {
		Properties p = new Properties();
		try (var in = Files.newBufferedReader(file)) {
			p.load(in);
		}
		return p;
	}

	@Test
	void thePackPicksTheExecutionerByTheNameTheModUses() throws IOException {
		Properties model = properties(CEM.resolve("armor_stand.properties"));
		assertEquals(CircleStage.EXECUTIONER_NAME, model.getProperty("name.1"));
		assertEquals("2", model.getProperty("models.1"), "which means armor_stand2.jem");
		assertTrue(Files.exists(CEM.resolve("armor_stand2.jem")));
		assertFalse(Files.exists(CEM.resolve("armor_stand.jem")), "other armor stands must keep their normal model");

		// Minecraft 26.3 calls the armor stand's texture armorstand.png; the fallback must use that name.
		Path random = PACK.resolve("assets/minecraft/optifine/random/entity/armorstand");
		Properties texture = properties(random.resolve("armorstand.properties"));
		assertEquals(CircleStage.EXECUTIONER_NAME, texture.getProperty("name.1"));
		assertEquals("2", texture.getProperty("textures.1"));
		assertTrue(Files.exists(random.resolve("armorstand2.png")));
		assertTrue(Files.exists(random.resolve("armorstand2_e.png")));

		// The figures of the deaths in the night, by the names the mod gives them.
		assertEquals(CircleStage.REAPER_NAME, model.getProperty("name.2"));
		assertEquals("3", model.getProperty("models.2"));
		// The angel of the revivals.
		assertEquals(CircleStage.ANGEL_NAME, model.getProperty("name.3"));
		assertEquals("4", model.getProperty("models.3"));
		assertEquals(CircleStage.ANGEL_NAME, texture.getProperty("name.4"));
		assertEquals("5", texture.getProperty("textures.4"));
		assertTrue(Files.exists(CEM.resolve("armor_stand4.jem")));
		assertTrue(Files.exists(random.resolve("armorstand5.png")));
		assertTrue(Files.exists(random.resolve("armorstand5_e.png")));
		// Crows are small armor stands, which have their own model.
		Properties small = properties(CEM.resolve("armor_stand_small.properties"));
		assertEquals(CircleStage.CROW_NAME, small.getProperty("name.1"));
		assertEquals("2", small.getProperty("models.1"));
		assertTrue(Files.exists(CEM.resolve("armor_stand_small2.jem")));
		assertFalse(Files.exists(CEM.resolve("armor_stand_small.jem")), "other small armor stands keep their model");
		assertEquals(CircleStage.REAPER_NAME, texture.getProperty("name.2"));
		assertEquals("3", texture.getProperty("textures.2"));
		assertEquals(CircleStage.CROW_NAME, texture.getProperty("name.3"));
		assertEquals("4", texture.getProperty("textures.3"));
		assertTrue(Files.exists(CEM.resolve("armor_stand3.jem")));
		for (String n : List.of("3", "4")) {
			assertTrue(Files.exists(random.resolve("armorstand" + n + ".png")));
			assertTrue(Files.exists(random.resolve("armorstand" + n + "_e.png")));
		}
	}

	@Test
	void theModelsUseTheArmorStandsPartsAndStayInsideTheirTextures() throws IOException {
		checkModel("armor_stand2.jem", 6); // the executioner: hood, hood tip, torso, robe and two sleeves
		checkModel("armor_stand3.jem", 7); // the reaper: hood, hood tip, torso, robe, cape and two sleeves
		checkModel("armor_stand4.jem", 6); // the angel: head, halo, torso, robe and two sleeves
		checkModel("armor_stand_small2.jem", 8); // the crow: head, beak, body, tail, two feet and two wings
	}

	private static void checkModel(String file, int expectedBoxes) throws IOException {
		JsonObject jem = JsonParser.parseString(Files.readString(CEM.resolve(file))).getAsJsonObject();
		String texture = jem.get("texture").getAsString();
		Path textureFile = PACK.resolve("assets/minecraft").resolve(texture);
		assertTrue(Files.exists(textureFile), texture);
		BufferedImage image = ImageIO.read(textureFile.toFile());
		JsonArray size = jem.getAsJsonArray("textureSize");
		assertEquals(image.getWidth(), size.get(0).getAsInt());
		assertEquals(image.getHeight(), size.get(1).getAsInt());
		String name = textureFile.getFileName().toString();
		assertTrue(Files.exists(textureFile.resolveSibling(name.replace(".png", "_e.png"))), "the glowing layer for Entity Texture Features");

		// Every part of the vanilla armor stand is listed (so none of its sticks show through), once each.
		List<String> parts = jem.getAsJsonArray("models").asList().stream().map(m -> m.getAsJsonObject().get("part").getAsString()).sorted().toList();
		assertEquals(List.of("base", "body", "head", "headwear", "left", "left_arm", "left_leg", "right", "right_arm", "right_leg", "waist"), parts);

		int boxes = 0;
		for (JsonElement m : jem.getAsJsonArray("models")) {
			for (JsonElement b : m.getAsJsonObject().getAsJsonArray("boxes")) {
				JsonObject box = b.getAsJsonObject();
				JsonArray c = box.getAsJsonArray("coordinates");
				int w = (int) c.get(3).getAsDouble();
				int h = (int) c.get(4).getAsDouble();
				int d = (int) c.get(5).getAsDouble();
				int u = box.getAsJsonArray("textureOffset").get(0).getAsInt();
				int v = box.getAsJsonArray("textureOffset").get(1).getAsInt();
				assertTrue(u + 2 * (w + d) <= image.getWidth() && v + d + h <= image.getHeight(), "box at " + u + "," + v + " leaves the texture");
				// The middle of the box's front face is painted (the hood's front is open, so try its side too).
				int front = image.getRGB(u + d + w / 2, v + d + h / 2);
				int side = image.getRGB(u + d / 2, v + d + h / 2);
				assertTrue((front >>> 24) != 0 || (side >>> 24) != 0, "box at " + u + "," + v + " has nothing painted");
				boxes++;
			}
		}
		assertEquals(expectedBoxes, boxes, file);
	}

	@Test
	void thePackDescribesItselfForMinecraft26() throws IOException {
		JsonObject meta = JsonParser.parseString(Files.readString(PACK.resolve("pack.mcmeta"))).getAsJsonObject().getAsJsonObject("pack");
		assertEquals(97, meta.get("min_format").getAsInt());
		assertTrue(meta.get("description").getAsString().contains("EMF"));
		assertTrue(Files.exists(PACK.resolve("pack.png")));
	}
}
