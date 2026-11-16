package dev.clocktower.server;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * How an execution is shown at the centre of the circle. Every style tolls the bell
 * three times, then shows whether the player dies or survives. Only a show: the game
 * itself has already changed when it starts.
 */
public enum ExecutionStyle {
	/** They kneel at a block; the hooded executioner raises an axe and strikes. */
	AXE("Axe", "They kneel at a block; the executioner raises an axe and strikes."),
	/** A wooden guillotine rises from the ground; the executioner pulls the rope and the blade falls. */
	GUILLOTINE("Guillotine", "A guillotine rises from the floor; the executioner pulls the rope and the blade falls."),
	/** Logs gather at their feet and the executioner lights them with a torch. */
	PYRE("Pyre", "Logs gather at their feet and the executioner lights them with a torch."),
	/** An anvil falls from the sky. */
	ANVIL("Anvil", "An anvil falls from the sky."),
	/** A column of light comes down from above. */
	JUDGEMENT("Judgement", "A column of light comes down from above, with thunder."),
	/** A gallows rises from the floor; the executioner kicks the stool away. */
	HANGING("Hanging", "A gallows rises from the floor; the executioner kicks the stool from under them."),
	/** A glass tank rises around them and fills with water. */
	DROWNING("Drowning", "A glass tank rises around them and fills with water, higher with each toll."),
	/** A cross rises behind them; the executioner nails them to it. */
	CRUCIFIXION("Crucifixion", "A cross rises behind them; the executioner nails them to it, a nail with each toll.");

	private final String label;
	private final String description;

	ExecutionStyle(String label, String description) {
		this.label = label;
		this.description = description;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String label() {
		return label;
	}

	public String description() {
		return description;
	}

	/** "random" or a style's id. */
	public static final String RANDOM = "random";

	public static Optional<ExecutionStyle> byId(String id) {
		for (ExecutionStyle style : values()) {
			if (style.id().equalsIgnoreCase(id == null ? "" : id.trim())) {
				return Optional.of(style);
			}
		}
		return Optional.empty();
	}

	/** The style for "random" or a style's id; an unknown id counts as random. */
	public static ExecutionStyle choose(String setting, Random random) {
		return byId(setting).orElseGet(() -> values()[random.nextInt(values().length)]);
	}

	/** Every value settings.json accepts. */
	public static List<String> settingValues() {
		List<String> ids = new java.util.ArrayList<>();
		ids.add(RANDOM);
		for (ExecutionStyle style : values()) {
			ids.add(style.id());
		}
		return ids;
	}
}
