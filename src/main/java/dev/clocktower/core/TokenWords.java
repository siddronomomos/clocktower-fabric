package dev.clocktower.core;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** What the words on a reminder token tell the mod. */
public final class TokenWords {
	/** Words that say a player died of something: "Dead", "Killed"... */
	private static final Pattern DEATH = Pattern.compile("(?i)\\b(dead|died|dies|killed|death)\\b");
	/** The word of a token that only notes a death by day: "Died Today" (the Undertaker's, the Godfather's, the Zombuul's). */
	private static final Pattern BY_DAY = Pattern.compile("(?i)\\btoday\\b");
	/** The Angel's "Protected" says who the Angel looks after: it stops no death. */
	private static final String ANGEL = "angel";
	/** Whose "Has Ability" lies beside a dead player who keeps their own. (The Pixie's says that the Pixie has another's.) */
	private static final Set<String> OF_THE_DEAD = Set.of("vigormortis", "bonecollector", "banshee");

	private TokenWords() {
	}

	/**
	 * What a token with these words does when the Storyteller places it; {@link TokenEffect#NONE} if it is only a note.
	 *
	 * @param source the id of the character it belongs to; empty for a custom one
	 */
	public static TokenEffect effect(String words, String source) {
		return switch (words.toLowerCase(Locale.ROOT)) {
			case "poisoned" -> TokenEffect.POISONED;
			// ("Is The Drunk" is the Drunk's own; "Drunk 3", "Drunk 2", "Drunk 1" are the Courtier's count down.)
			case "drunk", "is the drunk", "drunk 3", "drunk 2", "drunk 1" -> TokenEffect.DRUNK;
			case "is the marionette" -> TokenEffect.MARIONETTE;
			case "protected", "safe" -> source.equals(ANGEL) ? TokenEffect.NONE : TokenEffect.PROTECTED;
			// (The Preacher's is what the Preacher did to someone; every other character's says that its own is used up.)
			case "no ability" -> source.equals(CharacterIds.PREACHER) ? TokenEffect.NO_ABILITY : TokenEffect.NONE;
			case "has ability" -> OF_THE_DEAD.contains(source) ? TokenEffect.KEEPS_ABILITY : TokenEffect.NONE;
			// The Minstrel's: everyone else is drunk while it lies there.
			case "everyone is drunk" -> TokenEffect.OTHERS_DRUNK;
			default -> TokenEffect.NONE;
		};
	}

	/** Whether a token with these words says how a player died in the night. */
	public static boolean sayDeath(String words) {
		return DEATH.matcher(words).find() && !BY_DAY.matcher(words).find();
	}
}
