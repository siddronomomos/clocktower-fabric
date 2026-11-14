package dev.clocktower.core;

import java.util.List;

/**
 * Thrown when imported data (a night sheet, a script) is malformed. Lists every
 * problem found, not just the first, so the file can be fixed in one go.
 */
public class DataValidationException extends RuntimeException {
	private final List<String> problems;

	public DataValidationException(String what, List<String> problems) {
		super(what + " has " + problems.size() + " problem" + (problems.size() == 1 ? "" : "s") + ":\n - "
			+ String.join("\n - ", problems));
		this.problems = List.copyOf(problems);
	}

	public List<String> problems() {
		return problems;
	}
}
