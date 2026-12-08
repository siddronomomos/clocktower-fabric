package dev.clocktower.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * How a death in the night is shown at dawn, at the dead player's seat. Several deaths play one after another.
 * Only a show: the game itself has already changed. The reaper, the ghost and the shadow on the clock tower are body
 * models (mannequins) and the crows are parrots; the animation pack makes them act (see docs/ANIMATIONS.md).
 */
public enum NightDeathStyle {
	/** A hooded reaper rises behind their seat and swings a scythe. */
	REAPER("Reaper", "A hooded reaper rises behind their seat and swings a scythe."),
	/** Crows circle above their seat, dive, and fly off. */
	CROWS("Crows", "Crows circle above their seat, dive, and fly off."),
	/** Their ghost rises from the seat in a column of pale light. */
	GHOST("Rising ghost", "Their ghost rises from the seat in a column of pale light."),
	/** A small clock tower rises behind their seat with them on top; someone pushes them off, onto the clock's hand. */
	CLOCK("Clock tower", "A small clock tower rises behind their seat with them on top; someone pushes them off, onto the clock's hand.");

	private final String label;
	private final String description;

	NightDeathStyle(String label, String description) {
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

	public static Optional<NightDeathStyle> byId(String id) {
		for (NightDeathStyle style : values()) {
			if (style.id().equalsIgnoreCase(id == null ? "" : id.trim())) {
				return Optional.of(style);
			}
		}
		return Optional.empty();
	}

	/** The style for "random" or a style's id; an unknown id counts as random. */
	public static NightDeathStyle choose(String setting, Random random) {
		return byId(setting).orElseGet(() -> values()[random.nextInt(values().length)]);
	}

	/** Every value settings.json accepts. */
	public static List<String> settingValues() {
		List<String> ids = new ArrayList<>();
		ids.add(RANDOM);
		for (NightDeathStyle style : values()) {
			ids.add(style.id());
		}
		return ids;
	}
}
