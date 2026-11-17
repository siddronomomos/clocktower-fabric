package dev.clocktower.server;

import com.google.gson.JsonArray;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.script.CharacterRegistry;
import dev.clocktower.core.script.Script;
import dev.clocktower.core.script.ScriptImporter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Everything the server has loaded from the mod and from its config folder:
 * characters, the default night order and the available scripts.
 *
 * <p>Loading never throws. A broken file is skipped and described in
 * {@link #problems()}, so one bad file can't stop the server or the other files.
 *
 * <pre>
 * config/clocktower/
 *   settings.json      the circle's position and size, the voting clock's speed (created if missing)
 *   icons/*.png        extra character icons for the grimoire screens (optional)
 *   night_order.json   default night order (optional)
 *   packs/*.json       extra role packs (optional)
 *   scripts/*.json     scripts; the file name (without .json) is the script's key
 *   botc/              the official toolmaker files, to use newer ones than the mod's own copies (optional):
 *     roles.json         every released character, loaded as a role pack
 *     jinxes.json        their jinxes
 *     nightsheet.json    the night order, used when there is no night_order.json
 * </pre>
 *
 * <p>The mod comes with a copy of those three files (in {@code clocktower/botc} in its jar), used when the folder has
 * no {@code roles.json}. Either way the base editions become scripts too (see {@link ReleaseData}).
 */
public final class ServerData {
	/** Files bigger than this are refused, so a huge file can't stall the server. */
	public static final long MAX_FILE_BYTES = 1024 * 1024;
	/** The official characters, their jinxes and the night order that come with the mod (The Pandemonium Institute's). */
	private static final String BUNDLED = "/clocktower/botc/";

	private final CharacterRegistry registry;
	private final NightOrderSheet nightOrder;
	private final Map<String, Script> scripts;
	private final List<String> problems;
	private final List<String> notes;
	private final Settings settings;
	private final Map<String, byte[]> icons;

	private ServerData(CharacterRegistry registry, NightOrderSheet nightOrder, Map<String, Script> scripts,
	                   List<String> problems, List<String> notes, Settings settings, Map<String, byte[]> icons) {
		this.settings = settings;
		this.icons = Collections.unmodifiableMap(icons);
		this.registry = registry;
		this.nightOrder = nightOrder;
		this.scripts = Collections.unmodifiableMap(scripts);
		this.problems = List.copyOf(problems);
		this.notes = List.copyOf(notes);
	}

	/** Only what comes with the mod, without reading any config. */
	public static ServerData builtInOnly() {
		return load(null);
	}

	/**
	 * Loads the built-in content plus whatever is in {@code configDir}
	 * (normally {@code config/clocktower}), creating the folders if missing.
	 */
	public static ServerData load(Path configDir) {
		List<String> problems = new ArrayList<>();
		List<String> notes = new ArrayList<>();

		CharacterRegistry registry = new CharacterRegistry();

		NightOrderSheet nightOrder = NightOrderSheet.standard();
		Map<String, Script> scripts = new LinkedHashMap<>();
		Map<String, String> releaseScripts = new LinkedHashMap<>();

		if (configDir != null) {
			try {
				Files.createDirectories(configDir.resolve("packs"));
				Files.createDirectories(configDir.resolve("scripts"));
			} catch (IOException e) {
				problems.add("Couldn't create the config folders in " + configDir + ": " + e.getMessage());
			}
			for (Path pack : jsonFiles(configDir.resolve("packs"), problems)) {
				readFile(pack, problems).ifPresent(json -> {
					try {
						registry.loadPack(json, pack.getFileName().toString())
							.forEach(w -> notes.add(pack.getFileName() + ": " + w));
					} catch (DataValidationException e) {
						problems.add(e.getMessage());
					}
				});
			}
			// The official characters: the files in config/clocktower/botc if they are there, else the copies that come
			// with the mod.
			Path botc = configDir.resolve("botc");
			boolean own = Files.exists(botc.resolve("roles.json"));
			Optional<String> roles = own ? readFile(botc.resolve("roles.json"), problems) : optionalResource(BUNDLED + "roles.json");
			if (roles.isPresent()) {
				String jinxes = own
					? Files.exists(botc.resolve("jinxes.json")) ? readFile(botc.resolve("jinxes.json"), problems).orElse(null) : null
					: optionalResource(BUNDLED + "jinxes.json").orElse(null);
				JsonArray merged = ReleaseData.rolesWithJinxes(roles.get(), jinxes, problems);
				if (merged != null) {
					Set<String> before = registry.all().stream().map(RoleDefinition::id).collect(Collectors.toSet());
					try {
						registry.loadPack(merged.toString(), "botc/roles.json", true).forEach(w -> notes.add("botc/roles.json: " + w));
						Set<String> loaded = registry.all().stream().map(RoleDefinition::id)
							.filter(id -> !before.contains(id)).collect(Collectors.toSet());
						releaseScripts.putAll(ReleaseData.editionScripts(merged, loaded));
					} catch (DataValidationException e) {
						problems.add(e.getMessage());
					}
				}
			}
			Path nightOrderFile = configDir.resolve("night_order.json");
			if (!Files.exists(nightOrderFile) && Files.exists(botc.resolve("nightsheet.json"))) {
				nightOrderFile = botc.resolve("nightsheet.json");
			}
			Optional<String> sheet = Files.exists(nightOrderFile) ? readFile(nightOrderFile, problems)
				: own ? Optional.empty() : optionalResource(BUNDLED + "nightsheet.json");
			if (sheet.isPresent()) {
				try {
					nightOrder = NightOrderSheet.parse(sheet.get());
				} catch (DataValidationException e) {
					problems.add(e.getMessage() + "\n(Using each character's own night number instead.)");
				}
			} else if (!Files.exists(nightOrderFile)) {
				notes.add("No night_order.json or botc/nightsheet.json; characters wake in the order of their own night numbers.");
			}
		}

		ScriptImporter importer = new ScriptImporter(registry);
		releaseScripts.forEach((key, json) -> {
			try {
				Script script = importer.importScript(json);
				scripts.put(key, script);
				script.warnings().forEach(w -> notes.add("botc/" + key + ": " + w));
			} catch (DataValidationException e) {
				problems.add("botc/" + key + ": " + e.getMessage());
			}
		});
		if (configDir != null) {
			for (Path file : jsonFiles(configDir.resolve("scripts"), problems)) {
				String key = scriptKey(file);
				if (scripts.containsKey(key)) {
					problems.add("Script file " + file.getFileName() + " was skipped: the name \"" + key + "\" is already used.");
					continue;
				}
				readFile(file, problems).ifPresent(json -> {
					try {
						Script script = importer.importScript(json);
						scripts.put(key, script);
						script.warnings().forEach(w -> notes.add(file.getFileName() + ": " + w));
					} catch (DataValidationException e) {
						problems.add(file.getFileName() + ": " + e.getMessage());
					}
				});
			}
		}
		Settings settings = configDir == null ? Settings.defaults()
			: Settings.load(configDir.resolve(Settings.FILE_NAME), problems);
		Map<String, byte[]> icons = configDir == null ? Map.of() : IconPack.load(configDir.resolve("icons"), problems);
		if (!icons.isEmpty()) {
			notes.add(icons.size() + " character icons loaded from icons/.");
		}
		return new ServerData(registry, nightOrder, scripts, problems, notes, settings, icons);
	}

	public CharacterRegistry registry() {
		return registry;
	}

	/** The circle and voting clock settings from settings.json. */
	/** Character icons by key (see {@link IconPack}); empty if the server has none. */
	public Map<String, byte[]> icons() {
		return icons;
	}

	public Settings settings() {
		return settings;
	}

	public NightOrderSheet nightOrder() {
		return nightOrder;
	}

	/** Scripts by key: the file name without .json, keeping only letters and digits, lower case. */
	public Map<String, Script> scripts() {
		return scripts;
	}

	public Optional<Script> script(String key) {
		return Optional.ofNullable(scripts.get(CharacterIds.normalize(key)));
	}

	/** Files that couldn't be loaded, and why. */
	public List<String> problems() {
		return problems;
	}

	/** Warnings that didn't stop anything from loading. */
	public List<String> notes() {
		return notes;
	}

	static String scriptKey(Path file) {
		String name = file.getFileName().toString();
		String key = CharacterIds.normalize(name.substring(0, name.length() - ".json".length()));
		return key.isEmpty() ? "script" : key;
	}

	private static List<Path> jsonFiles(Path dir, List<String> problems) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json"))
				.filter(Files::isRegularFile)
				.sorted()
				.toList();
		} catch (IOException e) {
			problems.add("Couldn't list " + dir + ": " + e.getMessage());
			return List.of();
		}
	}

	private static Optional<String> readFile(Path file, List<String> problems) {
		try {
			long size = Files.size(file);
			if (size > MAX_FILE_BYTES) {
				problems.add(file.getFileName() + " was skipped: it is " + size / 1024 + " KB; the limit is "
					+ MAX_FILE_BYTES / 1024 + " KB.");
				return Optional.empty();
			}
			return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException e) {
			problems.add("Couldn't read " + file.getFileName() + ": " + e.getMessage());
			return Optional.empty();
		}
	}

	/** A file that comes with the mod, if it is there. */
	private static Optional<String> optionalResource(String path) {
		try (InputStream in = ServerData.class.getResourceAsStream(path)) {
			return in == null ? Optional.empty() : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (IOException e) {
			return Optional.empty();
		}
	}

	private static String readResource(String path) {
		try (InputStream in = ServerData.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("missing resource " + path);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
