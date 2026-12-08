package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Team;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Character icons: loading them from config/clocktower/icons, checking them, and sending them to clients. */
class IconsTest {
	@TempDir
	Path config;

	private static byte[] png(int side) throws IOException {
		BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(side / 2, side / 2, 0xFFB52A26);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

	private Path iconFolder() throws IOException {
		Path icons = Files.createDirectories(config.resolve("icons"));
		Files.write(icons.resolve("warlock_e.png"), png(16));
		Files.write(icons.resolve("warlock_n.png"), png(16));
		Files.write(icons.resolve("_townsfolk_g.png"), png(16));
		return icons;
	}

	@Test
	void onlySmallPngFilesWithPlainNamesAreUsed() throws IOException {
		Path icons = iconFolder();
		Files.write(icons.resolve("huge_g.png"), png(128));
		Files.writeString(icons.resolve("fake_g.png"), "this is not a picture, just text pretending to be one");
		Files.write(icons.resolve("bad name!.png"), png(16));
		Files.writeString(icons.resolve("notes.txt"), "ignored");
		List<String> problems = new ArrayList<>();
		Map<String, byte[]> loaded = IconPack.load(icons, problems);
		assertEquals(List.of("_townsfolk_g", "warlock_e", "warlock_n"), loaded.keySet().stream().sorted().toList());
		assertEquals(1, problems.size());
		assertTrue(problems.getFirst().startsWith("icons/: 3 files were skipped"), problems.getFirst());
		assertEquals(Map.of(), IconPack.load(config.resolve("missing"), problems), "no folder, no icons, no error");
	}

	@Test
	void packingAndUnpackingGivesTheSameIcons() throws IOException {
		Map<String, byte[]> loaded = IconPack.load(iconFolder(), new ArrayList<>());
		Map<String, byte[]> back = IconPack.unpack(IconPack.pack(loaded));
		assertEquals(loaded.keySet(), back.keySet());
		assertArrayEquals(loaded.get("warlock_e"), back.get("warlock_e"));
	}

	@Test
	void aClientNeverTrustsWhatItIsSent() throws IOException {
		assertEquals(Map.of(), IconPack.unpack(null));
		assertEquals(Map.of(), IconPack.unpack(new byte[] {1, 2, 3}));
		assertEquals(Map.of(), IconPack.unpack(new byte[] {0x7F, 0x7F, 0x7F, 0x7F}), "a huge count is refused");
		byte[] random = new byte[5000];
		new Random(3).nextBytes(random);
		assertDoesNotThrow(() -> IconPack.unpack(random));
		// A block that carries one good icon, one that isn't a PNG and one that is too large a picture.
		Map<String, byte[]> mixed = new LinkedHashMap<>();
		mixed.put("good_g", png(16));
		mixed.put("text_g", "not a png at all, but long enough to look like one maybe".getBytes());
		mixed.put("big_g", png(100));
		mixed.put("../escape", png(16));
		assertEquals(Set.of("good_g"), IconPack.unpack(IconPack.pack(mixed)).keySet());
		// Cut off in the middle: what was read is kept, nothing is thrown.
		byte[] packed = IconPack.pack(Map.of("good_g", png(16)));
		assertEquals(Map.of(), IconPack.unpack(Arrays.copyOf(packed, packed.length - 10)));
	}

	@Test
	void theBestIconForACharacterIsTriedFirst() {
		assertEquals(List.of("imp_e", "imp_n", "imp_g", "_demon_e", "_demon_n", "_demon_g", "_custom_e", "_custom_n", "_custom_g"),
			IconPack.candidates("imp", CharacterType.DEMON, Team.EVIL));
		assertEquals("chef_n", IconPack.candidates("chef", CharacterType.TOWNSFOLK, null).getFirst(), "unknown alignment: the neutral icon");
		assertEquals("_townsfolk_g", IconPack.candidates("empath", CharacterType.TOWNSFOLK, Team.GOOD).get(3), "then the type's icon");
	}

	@Test
	void theServerLoadsIconsAndSendsThemOncePerClient() throws IOException {
		iconFolder();
		ServerData data = ServerData.load(config);
		assertEquals(3, data.icons().size());
		assertTrue(data.notes().contains("3 character icons loaded from icons/."));

		List<String> sent = new ArrayList<>();
		FakeMessenger chat = new FakeMessenger() {
			@Override
			public void icons(UUID player, byte[] packed) {
				sent.add(player + ":" + IconPack.unpack(packed).size());
			}
		};
		Controller controller = new Controller(data, chat, new Random(1), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Host", true);
		controller.requestState(host);
		controller.requestState(host);
		assertEquals(List.of(host.id() + ":3"), sent, "once, the first time their grimoire asks");

		Files.delete(config.resolve("icons").resolve("warlock_e.png"));
		controller.reload(host, () -> ServerData.load(config));
		assertEquals(host.id() + ":2", sent.getLast(), "a reload sends the new set to clients that had icons");

		controller.playerLeft(host.id());
		controller.requestState(host);
		assertEquals(3, sent.size(), "and again after they reconnect");
	}

	@Test
	void aServerWithoutIconsSendsNothing() {
		List<String> sent = new ArrayList<>();
		FakeMessenger chat = new FakeMessenger() {
			@Override
			public void icons(UUID player, byte[] packed) {
				sent.add("sent");
			}
		};
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.requestState(new Actor(UUID.randomUUID(), "Host", true));
		assertEquals(List.of(), sent);
	}
}
