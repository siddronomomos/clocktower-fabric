package dev.clocktower.core;

import java.util.Locale;

/**
 * Character ids are compared in a normalised form, so the same character
 * written as {@code "fortune_teller"}, {@code "Fortune Teller"} or
 * {@code "fortuneteller"} is recognised as one id.
 */
public final class CharacterIds {
	/** The Atheist: with it in the game nobody is evil. */
	public static final String ATHEIST = "atheist";
	/** The Alchemist: a Townsfolk with a Minion's ability. */
	public static final String ALCHEMIST = "alchemist";
	/** The Marionette: a good player's character is dealt in its place, beside the Demon. */
	public static final String MARIONETTE = "marionette";
	/** The Magician: to the Minions one of the Demons, and to the Demon one of the Minions. */
	static final String MAGICIAN = "magician";
	/** The Preacher and the Courtier: who take a Minion's ability. */
	public static final String PREACHER = "preacher";
	public static final String COURTIER = "courtier";
	/** Those who have players point: at whoever dies, wins, or babysits. */
	public static final String BOOMDANDY = "boomdandy";
	static final String FIDDLER = "fiddler";
	static final String LIL_MONSTA = "lilmonsta";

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
