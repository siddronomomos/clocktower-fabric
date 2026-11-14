package dev.clocktower.core.script;

import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.RoleDefinition;
import java.util.List;
import java.util.Optional;

/**
 * An imported script: the characters a game may use, plus its own rules.
 *
 * @param name            script name ("Untitled script" if it had none)
 * @param author          author, or empty
 * @param characters      every character on the script, in script order
 * @param jinxes          jinxes that apply (both characters are on the script)
 * @param extraRules      custom rules the script adds ("bootlegger" rules)
 * @param firstNightOrder the script's own first-night order, or null to use the server's
 * @param otherNightOrder the script's own other-nights order, or null to use the server's
 * @param warnings        things worth knowing that didn't stop the import
 */
public record Script(
	String name,
	String author,
	List<RoleDefinition> characters,
	List<Jinx> jinxes,
	List<String> extraRules,
	List<String> firstNightOrder,
	List<String> otherNightOrder,
	List<String> warnings
) {
	public Script {
		characters = List.copyOf(characters);
		jinxes = List.copyOf(jinxes);
		extraRules = List.copyOf(extraRules);
		firstNightOrder = firstNightOrder == null ? null : List.copyOf(firstNightOrder);
		otherNightOrder = otherNightOrder == null ? null : List.copyOf(otherNightOrder);
		warnings = List.copyOf(warnings);
	}

	public Optional<RoleDefinition> find(String id) {
		String normalized = CharacterIds.normalize(id);
		return characters.stream().filter(c -> c.id().equals(normalized)).findFirst();
	}

	public boolean contains(String id) {
		return find(id).isPresent();
	}

	public List<RoleDefinition> charactersOfType(CharacterType type) {
		return characters.stream().filter(c -> c.type() == type).toList();
	}

	/**
	 * The night order for a game on this script: the script's own lists where it
	 * has them, otherwise {@code serverDefault}'s.
	 */
	public NightOrderSheet nightOrderSheet(NightOrderSheet serverDefault) {
		return new NightOrderSheet(
			firstNightOrder != null ? firstNightOrder : serverDefault.firstNight(),
			otherNightOrder != null ? otherNightOrder : serverDefault.otherNight());
	}
}
