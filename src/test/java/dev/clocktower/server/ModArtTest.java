package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The character icons shipped in the mod's assets: the right sizes and names, a fallback for
 * every character type (used by a character that has no icon of its own), and reminder tokens keeping the
 * character they belong to (they show its icon).
 */
class ModArtTest {
	private static final Path ASSETS = Path.of("src", "main", "resources", "assets", "clocktower", "textures");
	private static final Path CHARACTER = ASSETS.resolve("character");

	private static BufferedImage image(Path file) throws IOException {
		BufferedImage image = ImageIO.read(file.toFile());
		assertNotNull(image, file + " is not a picture");
		return image;
	}

	@Test
	void everyIconIs16By16Pixels() throws IOException {
		List<Path> files;
		try (Stream<Path> list = Files.list(CHARACTER)) {
			files = list.filter(p -> p.toString().endsWith(".png")).toList();
		}
		assertTrue(files.size() > 100, "the icons are in the mod");
		for (Path file : files) {
			String name = file.getFileName().toString();
			// 16x16 only: no larger versions anywhere (the screens draw the same pixels bigger).
			assertTrue(name.matches("_?[a-z0-9]+_(g|e|n)[.]png"), "unexpected name " + name);
			BufferedImage image = image(file);
			assertEquals(16, image.getWidth(), name);
			assertEquals(16, image.getHeight(), name);
		}
	}

	@Test
	void everyCharacterTypeHasFallbackIcons() {
		for (String type : List.of("townsfolk", "outsider", "minion", "demon", "traveller")) {
			for (String variant : List.of("_g", "_e", "_n")) {
				assertTrue(Files.exists(CHARACTER.resolve("_" + type + variant + ".png")), "_" + type + variant);
			}
		}
		for (String type : List.of("fabled", "loric", "custom")) {
			assertTrue(Files.exists(CHARACTER.resolve("_" + type + "_n.png")), "_" + type + "_n");
		}
	}

	@Test
	void thereAreNoTokenPicturesOnlyCharacterIcons() {
		assertFalse(Files.exists(ASSETS.resolve("token")), "reminder tokens use their character's icon");
	}

	@Test
	void aTokenKeepsTheCharacterItBelongsToForItsPicture() {
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Host", true);
		Actor player = new Actor(UUID.randomUUID(), "Player1", false);
		controller.newGame(host, "tb");
		controller.addPlayer(host, player.id(), player.name());
		controller.handleAction(host, "{\"a\":\"token.add\",\"seat\":1,\"label\":\"Outsider\",\"effect\":\"none\",\"source\":\"Librarian\"}");
		controller.handleAction(host, "{\"a\":\"token.add\",\"seat\":1,\"label\":\"claims Ravenkeeper\",\"effect\":\"none\",\"source\":\"\"}");
		var tokens = chat.lastState(host.id()).getAsJsonArray("seats").get(0).getAsJsonObject().getAsJsonArray("tokens");
		JsonObject first = tokens.get(0).getAsJsonObject();
		assertEquals("librarian", first.get("source").getAsString(), "found by name, stored by id");
		assertEquals("", tokens.get(1).getAsJsonObject().get("source").getAsString(), "a custom token belongs to no character");
		controller.handleAction(host, "{\"a\":\"token.add\",\"seat\":1,\"label\":\"X\",\"effect\":\"none\",\"source\":\"nobody\"}");
		assertEquals("Unknown character \"nobody\".", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}
}
