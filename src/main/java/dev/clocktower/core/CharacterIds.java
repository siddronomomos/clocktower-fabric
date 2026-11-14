package dev.clocktower.core;

import java.util.Locale;

/**
 * Character ids are compared in a normalised form, so the same character
 * written as {@code "fortune_teller"}, {@code "Fortune Teller"} or
 * {@code "fortuneteller"} is recognised as one id.
 */
public final class CharacterIds {
	private CharacterIds() {
	}

	/** Lower case, keeping only letters and digits. */
	public static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		StringBuilder out = new StringBuilder(raw.length());
		for (char c : raw.toLowerCase(Locale.ROOT).toCharArray()) {
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
				out.append(c);
			}
		}
		return out.toString();
	}
}
