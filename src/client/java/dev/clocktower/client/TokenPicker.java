package dev.clocktower.client;

import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Chooses a reminder token. Every token belongs to a character and shows its icon.
 *
 * <p>First come the tokens of the characters that matter here: for the Storyteller, the
 * characters in play; for a player, the ones in their own grimoire. Then:
 * <ul>
 *   <li><b>Other…</b>: the tokens of every other character on the script;</li>
 *   <li><b>Custom…</b>: a token with any text, belonging to no character.</li>
 * </ul>
 */
final class TokenPicker {
	/** What was picked: the character it belongs to ("" for a custom token) and its text. */
	interface Picked {
		void token(String source, String label);
	}

	private static final String OTHER = "__other";
	private static final String CUSTOM = "__custom";

	private TokenPicker() {
	}

	/**
	 * @param here   the characters whose tokens are shown first
	 * @param others every character, to list under "Other…" (those in {@code here} are left out)
	 */
	static void open(Screen parent, String title, List<Snapshot.Character> here, List<Snapshot.Character> others, Picked onPick) {
		List<PickerScreen.Option> options = new ArrayList<>(tokens(here, Set.of()));
		Set<String> hereIds = new LinkedHashSet<>();
		here.forEach(c -> hereIds.add(c.id()));
		List<PickerScreen.Option> rest = tokens(others, hereIds);
		if (!rest.isEmpty()) {
			options.add(new PickerScreen.Option(OTHER, "Other…", "Tokens of characters not listed here"));
		}
		options.add(new PickerScreen.Option(CUSTOM, "Custom…", "A token with any text, belonging to no character"));
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.setScreenAndShow(new PickerScreen(parent, title, options, o -> {
			switch (o.id()) {
				case OTHER -> minecraft.setScreenAndShow(new PickerScreen(parent, title + ": other characters", rest,
					picked -> pick(picked, onPick)));
				case CUSTOM -> minecraft.setScreenAndShow(new TextScreen(parent, "Custom token", "Its text", "",
					text -> onPick.token("", text)));
				default -> pick(o, onPick);
			}
		}));
	}

	/**
	 * Chooses one for the Grimoire: first come the tokens of the characters in play (every seat's true and believed
	 * character, and the Fabled and Loric), and under "Other…" the bluffs' before the rest of the script's.
	 */
	static void ofTheGrimoire(Screen parent, String title, Snapshot state, Picked onPick) {
		open(parent, title, List.copyOf(Gestures.charactersInPlay(state)), Stream.concat(state.bluffs().stream(), state.characters().stream()).toList(),
			onPick);
	}

	private static void pick(PickerScreen.Option option, Picked onPick) {
		int bar = option.id().indexOf('|');
		onPick.token(option.id().substring(0, bar), option.id().substring(bar + 1));
	}

	/** Each character's reminder tokens (once each), skipping characters in {@code skip}. */
	private static List<PickerScreen.Option> tokens(List<Snapshot.Character> characters, Set<String> skip) {
		Set<String> seen = new LinkedHashSet<>();
		List<PickerScreen.Option> options = new ArrayList<>();
		for (Snapshot.Character owner : characters) {
			String source = owner.id();
			if (source.isEmpty() || skip.contains(source)) {
				continue;
			}
			for (String label : owner.reminders()) {
				if (seen.add(source + "|" + label)) {
					options.add(new PickerScreen.Option(source + "|" + label, label,
						"From the " + (owner.name() == null ? source : owner.name()), null, source));
				}
			}
		}
		return options;
	}
}
