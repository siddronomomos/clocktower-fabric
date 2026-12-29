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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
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

	/** The pack's clips in the order of its rules: the name a figure is given, and the number of the model it plays. */
	private static Map<String, Integer> clips(String kind) throws IOException {
		Properties rules = properties(CEM.resolve(kind + ".properties"));
		Map<String, Integer> clips = new LinkedHashMap<>();
		for (int rule = 1; rules.containsKey("name." + rule); rule++) {
			clips.put(rules.getProperty("name." + rule), Integer.valueOf(rules.getProperty("models." + rule)));
		}
		assertEquals(clips.size() * 2, rules.size(), kind + ": a name and a model for each clip, and no other rules");
		return clips;
	}

	/** A stand-in's clip (the player's own body model), not one of the figures in the mod's skins. */
	private static boolean isStandIn(String clip) {
		return clip.startsWith("ct.body.");
	}

	@Test
	void everyFigureHasAClipForTheNameTheModGivesItWithItsModelAndAnAnimation() throws IOException {
		Map<String, Integer> all = clips("player");
		assertEquals(all, clips("player_slim"), "slim skins have their own model, with every clip");
		assertTrue(all.keySet().containsAll(List.of(CircleStage.REAPER_NAME, CircleStage.ANGEL_NAME, CircleStage.SHADOW_NAME, CircleStage.SOUL_NAME,
			CircleStage.SOUL_RETURN_NAME)), all.keySet().toString());
		assertEquals(22 + 5, all.keySet().stream().filter(name -> name.startsWith(CircleStage.EXECUTIONER_NAME + ".")).count(),
			"the executioner at each of its eleven jobs, when the condemned dies and when they are spared; and the firing squad's riflemen");
		assertEquals(22 + 5 + 5, all.keySet().stream().filter(name -> !isStandIn(name)).count(),
			"and the reaper, the angel, the shadow, and a soul leaving and coming back");
		// Every stand-in acts: in each execution either way, in each death in the night, brought back, and watching; and as
		// the clock strikes, or on a chair about to blow up.
		// (And at the grimoire's reveal, as its character: RevealTest looks at those clips.)
		assertEquals(2 * ExecutionStyle.values().length + NightDeathStyle.values().length + 2 + 2,
			all.keySet().stream().filter(AnimationPackTest::isStandIn).filter(name -> !name.startsWith(Ending.REVEAL_CLIP)).count());
		try (var files = Files.walk(PACK)) {
			List<String> stands = files.map(Path::toString).filter(f -> f.contains("armor_stand") || f.contains("armorstand")).toList();
			assertEquals(List.of(), stands, "no figure is an armor stand any more: the pack leaves them alone");
		}

		// The numbers run on from 2 without a gap: Entity Texture Features warns about one.
		List<Integer> numbers = new ArrayList<>();
		for (int i = 2; i < 2 + all.size(); i++) {
			numbers.add(i);
		}
		assertEquals(numbers, List.copyOf(all.values()));
		for (String kind : List.of("player", "player_slim")) {
			for (var clip : all.entrySet()) {
				// These are player models: a player called "Reaper" must not be made to swing a scythe.
				assertFalse(clip.getKey().matches("[A-Za-z0-9_]{1,16}"), clip.getKey() + " can't be a player's name");
				JsonObject animation = animation(CEM.resolve(kind + clip.getValue() + ".jem"));
				if (isStandIn(clip.getKey())) {
					// The clips that behead: the stand-in's head and hat stop being drawn at the stroke.
					boolean beheads = clip.getKey().equals(AxeExecution.BODY_AXE_DIES) || clip.getKey().equals(GuillotineExecution.BODY_GUILLOTINE_DIES);
					assertEquals(beheads, animation.has("head.visible") && animation.has("headwear.visible"), clip.getKey());
				} else {
					assertTrue(animation.has("right_arm.rx") && animation.has("right_leg.rx"), clip.getKey() + " moves its limbs");
				}
			}
			assertFalse(Files.exists(CEM.resolve(kind + ".jem")), "players and other mannequins keep their normal model");
		}
		JsonObject axe = animation(CEM.resolve("player" + all.get(AxeExecution.BODY_AXE_DIES) + ".jem"));
		assertEquals("age < " + Execution.AXE_CHOP, axe.get("head.visible").getAsString(), "the head goes when the server's head item appears");
		JsonObject blade = animation(CEM.resolve("player" + all.get(GuillotineExecution.BODY_GUILLOTINE_DIES) + ".jem"));
		assertEquals("age < " + GuillotineExecution.BLADE_CHOP, blade.get("head.visible").getAsString());
	}

	@Test
	void theFiguresSkinsAreInTheModAndGlow() throws IOException {
		for (String figure : List.of("executioner", "reaper", "angel", "shadow")) {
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
		assertFalse(clips("player").containsKey(Execution.BONES_NAME));
		// The reaper's scythe is an item of the mod.
		for (String file : List.of("items/show_scythe.json", "models/item/show_scythe.json", "textures/item/show_scythe.png")) {
			assertTrue(Files.exists(MOD.resolve(file)), file);
		}
	}

	@Test
	void theAngelCarriesItsHaloAndWings() throws IOException {
		for (String kind : List.of("player", "player_slim")) {
			int angel = clips(kind).get(CircleStage.ANGEL_NAME);
			JsonObject jem = JsonParser.parseString(Files.readString(CEM.resolve(kind + angel + ".jem"))).getAsJsonObject();
			List<JsonObject> pieces = new ArrayList<>();
			for (JsonElement m : jem.getAsJsonArray("models")) {
				JsonObject part = m.getAsJsonObject();
				// The angel's own body is the player model as it is: the pieces are hung on it.
				assertTrue(part.get("attach").getAsBoolean(), part.get("part").getAsString());
				assertEquals(0, part.getAsJsonArray("boxes").size());
				collect(part, pieces);
			}
			List<String> ids = pieces.stream().map(p -> p.get("id").getAsString()).sorted().toList();
			assertEquals(List.of("halo", "wing_left", "wing_left_tip", "wing_right", "wing_right_tip"), ids);
			for (JsonObject piece : pieces) {
				// Each piece has its own picture, in the pack, and stays inside it.
				String texture = piece.get("texture").getAsString();
				Path file = PACK.resolve("assets/minecraft").resolve(texture);
				assertTrue(Files.exists(file), texture);
				assertTrue(Files.exists(file.resolveSibling(file.getFileName().toString().replace(".png", "_e.png"))), "its glowing layer");
				BufferedImage image = ImageIO.read(file.toFile());
				JsonArray size = piece.getAsJsonArray("textureSize");
				assertEquals(image.getWidth(), size.get(0).getAsInt());
				assertEquals(image.getHeight(), size.get(1).getAsInt());
				JsonObject box = piece.getAsJsonArray("boxes").get(0).getAsJsonObject();
				JsonArray c = box.getAsJsonArray("coordinates");
				int w = (int) c.get(3).getAsDouble();
				int h = (int) c.get(4).getAsDouble();
				int d = (int) c.get(5).getAsDouble();
				int u = box.getAsJsonArray("textureOffset").get(0).getAsInt();
				int v = box.getAsJsonArray("textureOffset").get(1).getAsInt();
				assertTrue(u + 2 * (w + d) <= image.getWidth() && v + d + h <= image.getHeight(), piece.get("id") + " leaves the texture");
				int painted = 0;
				for (int y = v; y < v + d + h; y++) {
					for (int x = u; x < u + 2 * (w + d); x++) {
						painted += (image.getRGB(x, y) >>> 24) != 0 ? 1 : 0;
					}
				}
				assertTrue(painted > 20, piece.get("id") + " has something painted");
			}
			// The left wing is the right one turned over.
			for (JsonObject piece : pieces) {
				assertEquals(piece.get("id").getAsString().startsWith("wing_left"), piece.has("mirrorTexture"), piece.get("id").getAsString());
			}
			JsonObject animation = animation(CEM.resolve(kind + angel + ".jem"));
			for (String wing : List.of("wing_right.ry", "wing_left.ry", "wing_right_tip.ry", "wing_left_tip.ry")) {
				assertTrue(animation.has(wing), wing + " beats");
			}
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

	@Test
	void aPlayersCapeMovesWithTheBodyItHangsFrom() throws IOException {
		// Minecraft draws a cape as a model of its own (player_cape), with a body of its own that the clips don't move:
		// a stand-in bowing over the block would leave its cape standing upright behind it. So every clip worn in a
		// player's own skin (a stand-in's, a soul's) that moves the body carries the cape with it. Entity Model
		// Features knows only "root" and "cape" in that model, and doesn't move its root: the cape itself is moved.
		Map<String, Integer> all = clips("player");
		Map<String, Integer> capes = clips("player_cape");
		List<Integer> numbers = new ArrayList<>();
		for (int i = 2; i < 2 + capes.size(); i++) {
			numbers.add(i);
		}
		assertEquals(numbers, List.copyOf(capes.values()), "the numbers run on from 2 without a gap");
		assertFalse(Files.exists(CEM.resolve("player_cape.jem")), "players and other mannequins keep their normal cape");
		for (var clip : all.entrySet()) {
			boolean playersSkin = isStandIn(clip.getKey()) || clip.getKey().startsWith(CircleStage.SOUL_NAME);
			JsonObject animation = animation(CEM.resolve("player" + clip.getValue() + ".jem"));
			Map<String, String> body = new LinkedHashMap<>();
			animation.entrySet().stream().filter(e -> e.getKey().startsWith("body.")).forEach(e -> body.put(e.getKey(), e.getValue().getAsString()));
			if (!playersSkin || body.isEmpty()) {
				// The figures in the mod's skins wear no cape, and a clip that leaves the body alone leaves the cape too.
				assertFalse(capes.containsKey(clip.getKey()), clip.getKey());
				continue;
			}
			assertTrue(capes.containsKey(clip.getKey()), clip.getKey() + " moves the body, so its cape goes with it");
			JsonObject cape = animation(CEM.resolve("player_cape" + capes.get(clip.getKey()) + ".jem"));
			// Each of the body's moves, as the clip has it (from a body Minecraft leaves where it is: 0)...
			for (String move : List.of("rx", "rz", "tx", "ty", "tz")) {
				String variable = "var.cape" + Character.toUpperCase(move.charAt(0)) + move.substring(1);
				String expected = body.containsKey("body." + move) ? body.get("body." + move).replaceAll("\\bbody\\." + move + "\\b", "0") : "0";
				assertEquals(expected, cape.has(variable) ? cape.get(variable).getAsString() : null, clip.getKey() + " " + variable);
			}
			// ...carries the cape round with it: Minecraft hangs it 2 pixels behind the top of the body, where the body
			// turns, turned round to face back (so the body's turn forward is its own turn back).
			assertEquals("cape.rx-var.capeRx", cape.get("cape.rx").getAsString(), clip.getKey());
			assertEquals("cape.rz+var.capeRz", cape.get("cape.rz").getAsString(), clip.getKey());
			assertEquals("cape.tx+var.capeTx+2.0*sin(var.capeRx)*sin(var.capeRz)", cape.get("cape.tx").getAsString(), clip.getKey());
			assertEquals("cape.ty+var.capeTy-2.0*sin(var.capeRx)*cos(var.capeRz)", cape.get("cape.ty").getAsString(), clip.getKey());
			assertEquals("cape.tz+var.capeTz+2.0*cos(var.capeRx)-2.0", cape.get("cape.tz").getAsString(), clip.getKey());
			for (var move : cape.entrySet()) {
				// Nothing else: the clip's own variables as it has them, and nothing reads a body (the model has none).
				String key = move.getKey();
				assertTrue(key.startsWith("var.") || key.startsWith("cape."), clip.getKey() + " " + key);
				if (key.startsWith("var.") && !key.startsWith("var.cape")) {
					assertEquals(animation.get(key).getAsString(), move.getValue().getAsString(), clip.getKey() + " " + key);
				}
				assertFalse(move.getValue().getAsString().matches(".*\\bbody\\..*"), clip.getKey() + " " + key);
			}
		}
		assertTrue(capes.containsKey(AxeExecution.BODY_AXE_DIES) && capes.containsKey(Show.BODY_WATCH), capes.keySet().toString());
	}

	/** The one animation of a model file (they are all on one part). */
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
		Set<Integer> colours = new HashSet<>();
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
