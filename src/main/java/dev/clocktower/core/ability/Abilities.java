package dev.clocktower.core.ability;

import dev.clocktower.core.BehaviourSpec;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The catalogue of built-in behaviours a role pack can give a character with
 * {@code "behaviour": {"kind": "...", ...settings}}. See docs/ABILITIES.md.
 */
public final class Abilities {
	/** Which nights a night ability acts on. */
	public enum Nights {
		FIRST, OTHER, EACH;

		boolean includes(boolean firstNight) {
			return this == EACH || (this == FIRST) == firstNight;
		}
	}

	enum ParamType { INT, BOOL, NIGHTS, CHARACTER_TYPE, TEXT }

	record Param(String name, ParamType type, String defaultValue) {
	}

	/** One kind: its settings and how to build it. */
	public record Kind(String name, String summary, List<Param> params, Function<Settings, Ability> factory) {
	}

	private static final Map<String, Kind> KINDS = new LinkedHashMap<>();

	static {
		// Information
		kind("neighbourEvil", "Learn how many of your living neighbours are evil.",
			InfoAbilities::neighbourEvil, nights("each"));
		kind("evilPairs", "Learn how many pairs of evil players sit next to each other.",
			InfoAbilities::evilPairs, nights("first"));
		kind("oneOfTwo", "Learn two players, one of whom has a character of the given type, and which character.",
			InfoAbilities::oneOfTwo, nights("first"), new Param("type", ParamType.CHARACTER_TYPE, null));
		kind("sameTeam", "Choose two players: learn whether they are on the same team.",
			InfoAbilities::sameTeam, nights("each"), new Param("once", ParamType.BOOL, "false"));
		kind("executedType", "Learn the character type of the player executed today.",
			InfoAbilities::executedType, nights("other"));
		kind("learnCharacter", "Once per game, choose a player: learn their character.",
			InfoAbilities::learnCharacter, nights("each"));
		kind("demonCheck", "Choose two players: learn whether either is the Demon (a \"Red Herring\" token counts as the Demon).",
			NightInfoAbilities::demonCheck, nights("each"));
		kind("executedCharacter", "Learn the character of the player executed today, if they died.",
			NightInfoAbilities::executedCharacter, nights("other"));
		kind("deathCharacter", "If you die tonight, you wake: choose a player and learn their character.",
			NightInfoAbilities::deathCharacter);
		kind("demonMinionDistance", "Learn how many steps the Demon is from its nearest Minion.",
			NightInfoAbilities::demonMinionDistance, nights("first"));
		kind("goodOrEvilCharacter", "Choose a player: learn their character and a character of the other alignment, one of them right.",
			NightInfoAbilities::goodOrEvilCharacter, nights("each"));
		kind("isDemon", "Choose a living player: learn whether they are the Demon.",
			NightInfoAbilities::isDemon, nights("each"));
		kind("deadEvil", "Learn how many dead players are evil.",
			NightInfoAbilities::deadEvil, nights("other"));
		kind("demonAmongTwo", "If the Demon kills you, you wake: learn two players, one of whom is the Demon.",
			NightInfoAbilities::demonAmongTwo);
		kind("demonVoted", "Learn whether a Demon voted today.",
			NightInfoAbilities::demonVoted, nights("other"));
		kind("minionNominated", "Learn whether a Minion nominated today.",
			NightInfoAbilities::minionNominated, nights("other"));
		kind("goodPlayerCharacter", "Learn a good player and their character.",
			NightInfoAbilities::goodPlayerCharacter, nights("first"));
		kind("wokeTonight", "Choose two living players (not you): learn how many of them woke tonight because of their ability.",
			NightInfoAbilities::wokeTonight, nights("each"));
		kind("charactersOfType", "Learn which characters of a type are in play.",
			NightInfoAbilities::charactersOfType, nights("first"), new Param("type", ParamType.CHARACTER_TYPE, null));
		// Effects
		kind("protect", "Choose another player: they can't die tonight.",
			ActionAbilities::protect, nights("other"), new Param("token", ParamType.TEXT, "Protected"));
		kind("poison", "Choose a player: they are poisoned tonight and tomorrow. Ends if you die.",
			ActionAbilities::poison, nights("each"));
		kind("demonKill", "Choose a player: they die. Optionally poisons their living neighbours.",
			ActionAbilities::demonKill, nights("other"), new Param("poisonNeighbours", ParamType.BOOL, "false"),
			new Param("outsiders", ParamType.INT, "0"));
		kind("killOnce", "Once per game, you may choose a player: they die, even if protected.",
			ActionAbilities::killOnce, nights("other"));
		kind("dayShot", "Once per game, during the day, publicly choose a player: if they are the Demon, they die.",
			ActionAbilities::dayShot);
		kind("nominationTrap", "The first time you are nominated, if the nominator is evil, they die.",
			ActionAbilities::nominationTrap);
		// Passive
		kind("believesTownsfolk", "You believe you are a Townsfolk, but you are drunk.",
			PassiveAbilities::believesTownsfolk);
		kind("executionLoses", "If you are executed and die, your team loses.",
			PassiveAbilities::executionLoses);
		kind("noGhostVote", "You don't get a ghost vote when you die.",
			PassiveAbilities::noGhostVote);
		kind("inheritDemon", "If the Demon dies with enough players alive, you become the Demon.",
			PassiveAbilities::inheritDemon, new Param("minAlive", ParamType.INT, "5"));
		kind("setup", "Changes the setup: adds Outsiders in place of Townsfolk (negative removes them).",
			PassiveAbilities::setup, new Param("outsiders", ParamType.INT, null));
	}

	private Abilities() {
	}

	/** Every kind, in catalogue order. */
	public static List<Kind> kinds() {
		return List.copyOf(KINDS.values());
	}

	/** Problems with a behaviour spec; empty if it can be used. */
	public static List<String> validate(BehaviourSpec spec) {
		List<String> problems = new ArrayList<>();
		Kind kind = KINDS.get(spec.kind());
		if (kind == null) {
			problems.add("unknown behaviour kind \"" + spec.kind() + "\". Known kinds: "
				+ String.join(", ", KINDS.values().stream().map(Kind::name).toList()) + ".");
			return problems;
		}
		Map<String, Param> byName = new LinkedHashMap<>();
		kind.params().forEach(p -> byName.put(CharacterIds.normalize(p.name()), p));
		for (Map.Entry<String, String> entry : spec.params().entrySet()) {
			Param param = byName.get(entry.getKey());
			if (param == null) {
				problems.add("behaviour \"" + kind.name() + "\" has no setting \"" + entry.getKey() + "\"."
					+ (byName.isEmpty() ? "" : " Its settings: " + String.join(", ", kind.params().stream().map(Param::name).toList()) + "."));
			} else {
				String problem = checkValue(param, entry.getValue());
				if (problem != null) {
					problems.add("behaviour \"" + kind.name() + "\" setting \"" + param.name() + "\" " + problem);
				}
			}
		}
		for (Param param : kind.params()) {
			if (param.defaultValue() == null && !spec.params().containsKey(CharacterIds.normalize(param.name()))) {
				problems.add("behaviour \"" + kind.name() + "\" needs the setting \"" + param.name() + "\".");
			}
		}
		return problems;
	}

	/** Builds the behaviour. The spec must be valid. */
	public static Ability create(BehaviourSpec spec) {
		List<String> problems = validate(spec);
		if (!problems.isEmpty()) {
			throw new IllegalArgumentException(String.join(" ", problems));
		}
		Kind kind = KINDS.get(spec.kind());
		Map<String, String> values = new LinkedHashMap<>();
		kind.params().forEach(p -> values.put(CharacterIds.normalize(p.name()), p.defaultValue()));
		values.putAll(spec.params());
		return kind.factory().apply(new Settings(values));
	}

	private static String checkValue(Param param, String value) {
		return switch (param.type()) {
			case INT -> {
				try {
					Integer.parseInt(value);
					yield null;
				} catch (NumberFormatException e) {
					yield "must be a whole number, not \"" + value + "\".";
				}
			}
			case BOOL -> value.equals("true") || value.equals("false") ? null : "must be true or false, not \"" + value + "\".";
			case NIGHTS -> parseNights(value) != null ? null : "must be \"first\", \"other\" or \"each\", not \"" + value + "\".";
			case CHARACTER_TYPE -> parseType(value) != null ? null
				: "must be \"townsfolk\", \"outsider\", \"minion\" or \"demon\", not \"" + value + "\".";
			case TEXT -> value.isBlank() || value.length() > 40 ? "must be a short text." : null;
		};
	}

	static Nights parseNights(String value) {
		return switch (value.toLowerCase(Locale.ROOT)) {
			case "first" -> Nights.FIRST;
			case "other" -> Nights.OTHER;
			case "each" -> Nights.EACH;
			default -> null;
		};
	}

	static CharacterType parseType(String value) {
		return switch (value.toLowerCase(Locale.ROOT)) {
			case "townsfolk" -> CharacterType.TOWNSFOLK;
			case "outsider" -> CharacterType.OUTSIDER;
			case "minion" -> CharacterType.MINION;
			case "demon" -> CharacterType.DEMON;
			default -> null;
		};
	}

	private static Param nights(String defaultValue) {
		return new Param("nights", ParamType.NIGHTS, defaultValue);
	}

	private static void kind(String name, String summary, Function<Settings, Ability> factory, Param... params) {
		KINDS.put(CharacterIds.normalize(name), new Kind(name, summary, List.of(params), factory));
	}

	/** Settings for one behaviour, with defaults filled in. */
	public static final class Settings {
		private final Map<String, String> values;

		Settings(Map<String, String> values) {
			this.values = Map.copyOf(values);
		}

		public int integer(String name) {
			return Integer.parseInt(values.get(CharacterIds.normalize(name)));
		}

		public boolean bool(String name) {
			return Boolean.parseBoolean(values.get(CharacterIds.normalize(name)));
		}

		public Nights nights() {
			return parseNights(values.get("nights"));
		}

		public CharacterType type(String name) {
			return parseType(values.get(CharacterIds.normalize(name)));
		}

		public String text(String name) {
			return values.get(CharacterIds.normalize(name));
		}
	}
}
