package dev.clocktower.server;

import java.util.ArrayList;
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
	CRUCIFIXION("Crucifixion", "A cross rises behind them; the executioner nails them to it, a nail with each toll."),
	/** A sealed booth of iron and glass; the executioner opens a canister's valve, and it fills with gas. */
	GAS_CHAMBER("Gas chamber", "A chamber of iron and glass rises with them in it; the executioner opens the valve, and it fills with gas."),
	/** Tied to a post before a wall; three riflemen make ready, aim, and fire. */
	FIRING_SQUAD("Firing squad", "They are tied to a post before a wall; three riflemen make ready, aim, and fire."),
	/** Strapped into a chair under an iron cap; the executioner throws the great switch. */
	ELECTROCUTION("Electrocution", "They are strapped into a chair under an iron cap; the lamps light one by one, and the executioner throws the switch."),
	/** Hoisted on a rope over a sharpened stake, higher with each toll; the executioner lets go. */
	IMPALEMENT("Impalement", "They are hoisted on a rope over a sharpened stake, higher with each toll; then the executioner lets go."),
	/** In a cauldron over a fire that grows with each toll, until the water boils. */
	BOILING("Boiling", "They stand in a cauldron over a fire that grows with each toll, until the water boils."),
	/** Laid in an open grave; the executioner shovels the earth in, a spadeful with each toll. */
	BURIAL("Burial", "They lie in an open grave under their own headstone; the executioner shovels the earth in, a spadeful with each toll.");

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
		List<String> ids = new ArrayList<>();
		ids.add(RANDOM);
		for (ExecutionStyle style : values()) {
			ids.add(style.id());
		}
		return ids;
	}
}
