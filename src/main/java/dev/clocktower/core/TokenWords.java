package dev.clocktower.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** What the words on a reminder token tell the mod. */
public final class TokenWords {
	/** Words that say how someone died: "Dead", "Killed", "Died today"... */
	private static final Pattern DEATH = Pattern.compile("(?i)\\b(dead|died|dies|kill|killed|death)\\b");

	private TokenWords() {
	}

	/** What a token with these words does when the Storyteller places it; {@link TokenEffect#NONE} if it is only a note. */
	public static TokenEffect effect(String words) {
		return switch (words.toLowerCase(Locale.ROOT)) {
			case "poisoned" -> TokenEffect.POISONED;
			// ("Is The Drunk" is the Drunk's own; "Drunk 3", "Drunk 2", "Drunk 1" are the Courtier's count down.)
			case "drunk", "is the drunk", "drunk 3", "drunk 2", "drunk 1" -> TokenEffect.DRUNK;
			case "protected", "safe" -> TokenEffect.PROTECTED;
			// The Minstrel's: everyone else is drunk while it lies there.
			case "everyone is drunk" -> TokenEffect.OTHERS_DRUNK;
			default -> TokenEffect.NONE;
		};
	}

	/** Whether a token with these words says how someone died. */
	public static boolean sayDeath(String words) {
		return DEATH.matcher(words).find();
	}
}
