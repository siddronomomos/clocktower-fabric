package dev.clocktower.core;

import java.util.List;

/**
 * An action the rules normally wouldn't allow, but the Storyteller may still
 * choose to do (e.g. a second nomination of the same player in a day). Nothing
 * has changed; calling the same action again with {@code override = true}
 * carries it out.
 */
public class RuleWarning extends GameRuleException {
	private final List<String> warnings;

	public RuleWarning(List<String> warnings) {
		super(String.join(" ", warnings));
		this.warnings = List.copyOf(warnings);
	}

	public List<String> warnings() {
		return warnings;
	}

	/** Throws if there are warnings and they haven't been overridden. */
	public static void check(List<String> warnings, boolean override) {
		if (!warnings.isEmpty() && !override) {
			throw new RuleWarning(warnings);
		}
	}
}
