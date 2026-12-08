package dev.clocktower.server;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Team;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Character icons: small PNG files a server owner puts in
 * {@code config/clocktower/icons}, sent to players' clients so the grimoire can
 * draw them, in place of the mod's own.
 *
 * <p>File names are the icon's key plus {@code .png}:
 * <ul>
 *   <li>{@code <character id>_g}, {@code _e}, {@code _n}: good, evil and neutral versions</li>
 *   <li>{@code _<type>_g} etc. ({@code _townsfolk_g}, {@code _demon_e}, {@code _fabled_n}, {@code _custom_n} ...):
 *       used for characters with no icon of their own</li>
 * </ul>
 *
 * <p>Everything is checked on both sides (size, count, that it really is a small
 * PNG), because the client must not trust what a server sends.
 */
public final class IconPack {
	public static final int MAX_ICONS = 2000;
	public static final int MAX_ICON_BYTES = 16 * 1024;
	public static final int MAX_SIDE = 64;
	/** The packed icons must fit in one network message. */
	public static final int MAX_PACKED_BYTES = 1_000_000;
	private static final Pattern KEY = Pattern.compile("[a-z0-9_]{1,64}");
	private static final byte[] PNG_HEADER = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

	private IconPack() {
	}

	/** Reads every usable icon in a folder; unusable files are described in {@code problems}. */
	public static Map<String, byte[]> load(Path dir, List<String> problems) {
		Map<String, byte[]> icons = new LinkedHashMap<>();
		if (!Files.isDirectory(dir)) {
			return icons;
		}
		List<Path> files;
		try (Stream<Path> list = Files.list(dir)) {
			files = list.filter(Files::isRegularFile)
				.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().toList();
		} catch (IOException e) {
			problems.add("Couldn't list " + dir + ": " + e.getMessage());
			return icons;
		}
		int bad = 0;
		String firstBad = null;
		int total = 0;
		for (Path file : files) {
			String name = file.getFileName().toString();
			String key = name.substring(0, name.length() - 4).toLowerCase(Locale.ROOT);
			try {
				byte[] bytes = Files.size(file) > MAX_ICON_BYTES ? null : Files.readAllBytes(file);
				if (bytes == null || !KEY.matcher(key).matches() || !isSmallPng(bytes)) {
					bad++;
					firstBad = firstBad == null ? name : firstBad;
					continue;
				}
				if (icons.size() >= MAX_ICONS || total + bytes.length + key.length() + 8 > MAX_PACKED_BYTES) {
					problems.add("icons/: only the first " + icons.size() + " icons are used; there are too many or they are too big together.");
					break;
				}
				total += bytes.length + key.length() + 8;
				icons.put(key, bytes);
			} catch (IOException e) {
				bad++;
				firstBad = firstBad == null ? name : firstBad;
			}
		}
		if (bad > 0) {
			problems.add("icons/: " + bad + " file" + (bad == 1 ? " was" : "s were") + " skipped (e.g. " + firstBad
				+ "). Icons must be PNG files of at most " + MAX_SIDE + "x" + MAX_SIDE + " pixels and " + MAX_ICON_BYTES / 1024
				+ " KB, named with letters, digits and underscores.");
		}
		return icons;
	}

	/** True for a PNG of at most {@link #MAX_SIDE} pixels a side and {@link #MAX_ICON_BYTES} bytes. */
	public static boolean isSmallPng(byte[] bytes) {
		if (bytes == null || bytes.length < 33 || bytes.length > MAX_ICON_BYTES) {
			return false;
		}
		for (int i = 0; i < PNG_HEADER.length; i++) {
			if (bytes[i] != PNG_HEADER[i]) {
				return false;
			}
		}
		// The first chunk is IHDR: 4 bytes length, "IHDR", then width and height (big-endian).
		if (bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
			return false;
		}
		int width = intAt(bytes, 16);
		int height = intAt(bytes, 20);
		return width >= 1 && height >= 1 && width <= MAX_SIDE && height <= MAX_SIDE;
	}

	private static int intAt(byte[] bytes, int at) {
		return ((bytes[at] & 0xFF) << 24) | ((bytes[at + 1] & 0xFF) << 16) | ((bytes[at + 2] & 0xFF) << 8) | (bytes[at + 3] & 0xFF);
	}

	/** Packs icons into one block of bytes for the network. */
	public static byte[] pack(Map<String, byte[]> icons) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			out.writeInt(icons.size());
			for (Map.Entry<String, byte[]> icon : icons.entrySet()) {
				out.writeUTF(icon.getKey());
				out.writeInt(icon.getValue().length);
				out.write(icon.getValue());
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return bytes.toByteArray();
	}

	/**
	 * Unpacks what {@link #pack} made, keeping only valid icons. Never throws:
	 * anything malformed ends the reading and what was read so far is returned.
	 */
	public static Map<String, byte[]> unpack(byte[] packed) {
		Map<String, byte[]> icons = new LinkedHashMap<>();
		if (packed == null || packed.length > MAX_PACKED_BYTES) {
			return icons;
		}
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(packed))) {
			int count = in.readInt();
			if (count < 0 || count > MAX_ICONS) {
				return icons;
			}
			for (int i = 0; i < count; i++) {
				String key = in.readUTF();
				int length = in.readInt();
				if (length < 0 || length > MAX_ICON_BYTES) {
					return icons;
				}
				byte[] bytes = in.readNBytes(length);
				if (bytes.length == length && KEY.matcher(key).matches() && isSmallPng(bytes)) {
					icons.put(key, bytes);
				}
			}
		} catch (IOException e) {
			// A truncated block: keep what was read.
		}
		return icons;
	}

	/**
	 * The icon keys to try for a character, best first: its own icon in the wanted
	 * alignment, its own in any alignment, then the fallbacks for its type.
	 *
	 * @param type the character type, or null
	 * @param team the alignment, or null for neutral
	 */
	public static List<String> candidates(String characterId, CharacterType type, Team team) {
		String wanted = team == Team.GOOD ? "g" : team == Team.EVIL ? "e" : "n";
		List<String> keys = new ArrayList<>();
		for (String base : new String[] {characterId, type == null ? null : "_" + type.name().toLowerCase(Locale.ROOT), "_custom"}) {
			if (base == null || base.isEmpty()) {
				continue;
			}
			keys.add(base + "_" + wanted);
			for (String other : new String[] {"n", "g", "e"}) {
				if (!other.equals(wanted)) {
					keys.add(base + "_" + other);
				}
			}
		}
		return keys;
	}
}
