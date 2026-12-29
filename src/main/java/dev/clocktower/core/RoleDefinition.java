package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Everything the engine needs to know about a character, independent of any
 * player holding it: the data a script provides (night order, reminders, text).
 *
 * @param id                 stable identifier, normalised by {@link CharacterIds#normalize}, e.g. {@code "washerwoman"}
 * @param name               display name
 * @param type               character type
 * @param ability            ability text shown to the player who holds it
 * @param firstNight         fallback first-night order number, used only when the character isn't on the
 *                           game's {@link NightOrderSheet}; 0 means it does not wake
 * @param otherNight         the same for other nights
 * @param firstNightReminder Storyteller prompt for the first night (may be empty)
 * @param otherNightReminder Storyteller prompt for other nights (may be empty)
 * @param reminders          reminder token labels this character uses
 * @param globalReminders    reminder tokens that stay available even when this character isn't in play
 * @param setup              true if this character changes the setup (e.g. adds Outsiders)
 * @param behaviour          the built-in behaviour that runs this ability, or null if the Storyteller runs it by hand
 * @param specials           what it brings to the game's own tools, in the data's order (the Spy: the Grimoire)
 */
public record RoleDefinition(
	String id,
	String name,
	CharacterType type,
	String ability,
	double firstNight,
	double otherNight,
	String firstNightReminder,
	String otherNightReminder,
	List<String> reminders,
	List<String> globalReminders,
	boolean setup,
	BehaviourSpec behaviour,
	List<SpecialFeature> specials
) implements Featured {
	private static final String BELIEVES_TOWNSFOLK = CharacterIds.normalize("believesTownsfolk");

	/** Whether a player can be this character while they hold another, by its reminder token beside them. */
	public boolean isAToken() {
		return neverDealt() || has(SpecialFeature.Kind.TAKES_THE_PLACE) && !globalReminders.isEmpty();
	}

	/**
	 * Whether a token of this character with these words says that the player beside it is really this character, whatever
	 * they hold: "Is The Philosopher", and any token of one who believes they are a Townsfolk (the Drunk).
	 */
	public boolean isNamedBy(String words) {
		return isAToken() && (neverDealt() || globalReminders.getFirst().equalsIgnoreCase(words));
	}

	/**
	 * The words of this character's token that says that the player beside it is the Demon now, whatever they hold: "Is The
	 * Demon", of a Demon that no player is (Lil' Monsta). Any other character has none.
	 */
	public Optional<String> demonToken() {
		return type == CharacterType.DEMON && has(SpecialFeature.Kind.NOT_IN_THE_BAG) ? globalReminders.stream().findFirst() : Optional.empty();
	}

	/** Whether a token of this character with these words is its {@link #demonToken}. */
	public boolean marksTheDemon(String words) {
		return demonToken().filter(words::equalsIgnoreCase).isPresent();
	}

	/**
	 * True for a character that is never handed out as a token (the Drunk): it believes it is a Townsfolk, so a
	 * Townsfolk is dealt in its place and its reminder token sits beside whoever is secretly it.
	 */
	public boolean neverDealt() {
		return behaviour != null && behaviour.kind().equals(BELIEVES_TOWNSFOLK);
	}

	public RoleDefinition {
		String rawId = id;
		id = CharacterIds.normalize(id);
		if (id.isEmpty()) {
			throw new IllegalArgumentException("Character id '" + rawId + "' has no letters or digits");
		}
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("Character '" + id + "' needs a name");
		}
		Objects.requireNonNull(type, "Character '" + id + "' needs a type");
		if (firstNight < 0 || otherNight < 0 || Double.isNaN(firstNight) || Double.isNaN(otherNight)) {
			throw new IllegalArgumentException("Character '" + id + "' has a negative or invalid night order");
		}
		ability = ability == null ? "" : ability;
		firstNightReminder = firstNightReminder == null ? "" : firstNightReminder;
		otherNightReminder = otherNightReminder == null ? "" : otherNightReminder;
		reminders = reminders == null ? List.of() : List.copyOf(reminders);
		globalReminders = globalReminders == null ? List.of() : List.copyOf(globalReminders);
		specials = specials == null ? List.of() : List.copyOf(specials);
		if (behaviour != null && behaviour.kind().equals(BELIEVES_TOWNSFOLK)
			&& specials.stream().noneMatch(special -> special.kind() == SpecialFeature.Kind.NOT_IN_THE_BAG)) {
			// Nobody can be handed it, whether its data says so or not.
			specials = Stream.concat(specials.stream(),
				Stream.of(new SpecialFeature(SpecialFeature.Kind.NOT_IN_THE_BAG, "", SpecialFeature.Time.ANY))).toList();
		}
	}

	public static Builder builder(String id, String name, CharacterType type) {
		return new Builder(id, name, type);
	}

	public static final class Builder {
		private final String id;
		private final String name;
		private final CharacterType type;
		private String ability = "";
		private double firstNight;
		private double otherNight;
		private String firstNightReminder = "";
		private String otherNightReminder = "";
		private final List<String> reminders = new ArrayList<>();
		private final List<String> globalReminders = new ArrayList<>();
		private boolean setup;
		private BehaviourSpec behaviour;
		private final List<SpecialFeature> specials = new ArrayList<>();

		private Builder(String id, String name, CharacterType type) {
			this.id = id;
			this.name = name;
			this.type = type;
		}

		public Builder ability(String ability) {
			this.ability = ability;
			return this;
		}

		public Builder firstNight(double order, String reminder) {
			this.firstNight = order;
			this.firstNightReminder = reminder;
			return this;
		}

		public Builder otherNight(double order, String reminder) {
			this.otherNight = order;
			this.otherNightReminder = reminder;
			return this;
		}

		public Builder reminders(String... labels) {
			this.reminders.addAll(List.of(labels));
			return this;
		}

		public Builder globalReminders(String... labels) {
			this.globalReminders.addAll(List.of(labels));
			return this;
		}

		public Builder setup(boolean setup) {
			this.setup = setup;
			return this;
		}

		public Builder behaviour(String kind, String... params) {
			this.behaviour = BehaviourSpec.of(kind, params);
			return this;
		}

		public Builder specials(List<SpecialFeature> specials) {
			this.specials.addAll(specials);
			return this;
		}

		public RoleDefinition build() {
			return new RoleDefinition(id, name, type, ability, firstNight, otherNight,
				firstNightReminder, otherNightReminder, reminders, globalReminders, setup, behaviour, specials);
		}
	}
}
