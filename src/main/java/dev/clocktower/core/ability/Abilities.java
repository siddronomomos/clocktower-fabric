package dev.clocktower.core.ability;

import dev.clocktower.core.BehaviourSpec;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.RoleDefinition;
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

	enum ParamType { INT, BOOL, NIGHTS, CHARACTER_TYPE, TEXT, EXPIRY }

	/** A setting. A default of null: it must be given. An empty default: it may be left out, and then isn't set. */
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
		kind("executedCharacter", "Learn the character of the player executed today, if they died of it.",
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
		kind("goodPlayerCharacter", "Learn a good player and their character (with a token, the player marked with it).",
			NightInfoAbilities::goodPlayerCharacter, nights("first"), new Param("token", ParamType.TEXT, ""),
			new Param("diesIfDemonKills", ParamType.BOOL, "false"));
		kind("wokeTonight", "Choose two living players (not you): learn how many of them woke tonight because of their ability.",
			NightInfoAbilities::wokeTonight, nights("each"));
		kind("charactersOfType", "Learn which characters of a type are in play.",
			NightInfoAbilities::charactersOfType, nights("first"), new Param("type", ParamType.CHARACTER_TYPE, null),
			new Param("killIfDiedToday", ParamType.BOOL, "false"));
		kind("seeGrimoire", "See the Grimoire.",
			NightInfoAbilities::seeGrimoire, nights("each"));
		kind("countTokens", "Learn how many of your reminder tokens with a label are in the grimoire.",
			NightInfoAbilities::countTokens, nights("each"), new Param("token", ParamType.TEXT, null), new Param("onlyNight", ParamType.INT, "0"));
		// Effects
		kind("protect", "Choose another player: they can't die tonight.",
			ActionAbilities::protect, nights("other"), new Param("token", ParamType.TEXT, "Protected"), new Param("players", ParamType.INT, "1"),
			new Param("self", ParamType.BOOL, "false"), new Param("all", ParamType.BOOL, "false"), new Param("drunk", ParamType.BOOL, "false"));
		kind("drinkWith", "Choose a living player: you or they are drunk until dusk. You can't die.",
			ActionAbilities::drinkWith, nights("each"));
		kind("resurrect", "Once per game, choose a dead player: if their character is of the given type, they come back to life.",
			ActionAbilities::resurrect, nights("other"), new Param("type", ParamType.CHARACTER_TYPE, "townsfolk"));
		kind("poison", "Choose a player: they are poisoned tonight and tomorrow. Ends if you die.",
			ActionAbilities::poison, nights("each"));
		kind("demonKill", "Choose a player: they die. Optionally your 2 Townsfolk neighbours are poisoned.",
			ActionAbilities::demonKill, nights("other"), new Param("poisonNeighbours", ParamType.BOOL, "false"),
			new Param("outsiders", ParamType.INT, "0"), new Param("players", ParamType.INT, "1"), new Param("optional", ParamType.BOOL, "false"),
			new Param("threeAfterNone", ParamType.BOOL, "false"), new Param("ifNobodyDiedToday", ParamType.BOOL, "false"),
			new Param("looksDeadOnce", ParamType.BOOL, "false"), new Param("selfKillPasses", ParamType.BOOL, "false"));
		kind("drunkByChoice", "Say yes or no: whether you are drunk until dusk.",
			ActionAbilities::drunkByChoice, nights("each"));
		kind("poisonKill", "Choose a player: they are poisoned. The player poisoned before dies, then is healthy.",
			ActionAbilities::poisonKill, nights("each"));
		kind("guessCharacter", "Choose a player and guess their character: if you guess wrong, you die.",
			ActionAbilities::guessCharacter, nights("other"));
		kind("drunkCharacter", "Once per game, choose a character: whoever has it is drunk for some days.",
			ActionAbilities::drunkCharacter, nights("each"), new Param("days", ParamType.INT, "3"));
		kind("afterDeath", "After you die, a player is chosen: if good, they die that night (or they are drunk from then on, or two players swap characters).",
			ActionAbilities::afterDeath, new Param("drunk", ParamType.BOOL, "false"), new Param("swap", ParamType.BOOL, "false"));
		kind("losingChoice", "When dead, publicly choose a living player: if they are evil, your team loses.",
			ActionAbilities::losingChoice);
		kind("gainAbility", "Once per game, choose a good character: you become it. Whoever had it is drunk.",
			ActionAbilities::gainAbility, nights("each"), new Param("token", ParamType.TEXT, ""));
		kind("madness", "Choose a player and a good character: they must seem to be it tomorrow.",
			ActionAbilities::madness, nights("each"), new Param("token", ParamType.TEXT, "Mad"));
		kind("transform", "Choose a player and a character that isn't in play (or the Village Idiot): they become it.",
			ActionAbilities::transform, nights("other"));
		kind("twin", "You and a player of the other team know each other. If they are executed, your team wins; good can't win while you both live.",
			ActionAbilities::twin, new Param("token", ParamType.TEXT, "Twin"));
		kind("killOnce", "Once per game, you may choose a player: they die, even if protected.",
			ActionAbilities::killOnce, nights("other"));
		kind("dayShot", "Once per game, during the day, publicly choose a player: if they are the Demon, they die.",
			ActionAbilities::dayShot);
		kind("nominationTrap", "The first time you are nominated, if the nominator is evil (or of a given type), they die (or are executed).",
			ActionAbilities::nominationTrap, new Param("type", ParamType.CHARACTER_TYPE, ""), new Param("executed", ParamType.BOOL, "false"));
		kind("mark", "Choose a player: your reminder token is placed beside them.",
			ActionAbilities::mark, nights("each"), new Param("token", ParamType.TEXT, null), new Param("until", ParamType.EXPIRY, "dusk"),
			new Param("self", ParamType.BOOL, "false"), new Param("living", ParamType.BOOL, "false"),
			new Param("notAgain", ParamType.BOOL, "false"), new Param("savesFromExecution", ParamType.BOOL, "false"),
			new Param("stopsDemon", ParamType.BOOL, "false"), new Param("killsNominator", ParamType.BOOL, "false"),
			new Param("unlessAlive", ParamType.INT, "0"));
		kind("explodes", "If you are executed, all but so many players die, picked by the Storyteller; then everyone points at who dies next.",
			ActionAbilities::explodes, new Param("alive", ParamType.INT, "3"));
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
		kind("safeFromDemon", "The Demon can't kill you.",
			PassiveAbilities::safeFromDemon);
		kind("safeByDay", "You can't die by day.",
			PassiveAbilities::safeByDay);
		kind("noExecutionWins", "If a day ends with no execution and only so many players alive, your team wins.",
			PassiveAbilities::noExecutionWins, new Param("alive", ParamType.INT, "3"), new Param("bounce", ParamType.BOOL, "false"));
		kind("neighboursCantDie", "If both your living neighbours are good, they can't die.",
			PassiveAbilities::neighboursCantDie);
		kind("survivesOnce", "The first time you die, you don't.",
			PassiveAbilities::survivesOnce, new Param("token", ParamType.TEXT, "No Ability"));
		kind("everyoneDrunk", "When a Minion dies by execution, everyone else is drunk until dusk the next day.",
			PassiveAbilities::everyoneDrunk, new Param("type", ParamType.CHARACTER_TYPE, "minion"),
			new Param("token", ParamType.TEXT, "Everyone Is Drunk"));
		kind("extraDay", "If the Demon dies by execution, play one more day: a player executed then loses the game for their team.",
			PassiveAbilities::extraDay);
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

	/**
	 * The setup's numbers for a game with these characters in play: the usual numbers, with the Outsiders each
	 * character adds in place of as many Townsfolk (the Baron: two more). A character given twice counts twice. Only
	 * Outsiders that are there are taken away: at five players the Vigormortis takes none.
	 */
	public static Distribution setupWith(Distribution usual, List<RoleDefinition> characters) {
		return usual.withOutsiders(characters.stream().mapToInt(Abilities::outsidersAdded).sum());
	}

	/** The Outsiders each of these characters adds to the setup, by its id: only those that change it. */
	public static Map<String, Integer> outsidersAdded(List<RoleDefinition> characters) {
		Map<String, Integer> added = new LinkedHashMap<>();
		characters.stream().filter(character -> outsidersAdded(character) != 0)
			.forEach(character -> added.put(character.id(), outsidersAdded(character)));
		return added;
	}

	/** The Outsiders a character adds to the setup ({@link Ability#outsidersAdded}); none if it has no behaviour. */
	public static int outsidersAdded(RoleDefinition character) {
		return character.behaviour() == null ? 0 : create(character.behaviour()).outsidersAdded();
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
			case EXPIRY -> parseExpiry(value) != null ? null : "must be \"dawn\", \"dusk\" or \"never\", not \"" + value + "\".";
		};
	}

	static AbilityContext.Expiry parseExpiry(String value) {
		return switch (value.toLowerCase(Locale.ROOT)) {
			case "dawn" -> AbilityContext.Expiry.DAWN;
			case "dusk" -> AbilityContext.Expiry.DUSK;
			case "never" -> AbilityContext.Expiry.NEVER;
			default -> null;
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

		/** The character type, or null if this setting was left out. */
		public CharacterType type(String name) {
			return parseType(values.get(CharacterIds.normalize(name)));
		}

		public AbilityContext.Expiry expiry(String name) {
			return parseExpiry(values.get(CharacterIds.normalize(name)));
		}

		public String text(String name) {
			return values.get(CharacterIds.normalize(name));
		}
	}
}
