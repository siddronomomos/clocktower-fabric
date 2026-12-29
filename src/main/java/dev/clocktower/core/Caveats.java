package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What the night helper writes in gold over an answer: what may change a player's information tonight, so the true
 * answer the mod works out isn't passed on blindly. It never decides: the Storyteller chooses what each player learns.
 * A reminder is a few words, not a rule: the Storyteller knows what poisoned means.
 *
 * <p>It looks at the player's own state (poisoned, drunk, the Marionette) and at characters in play that bend
 * information, named and no more: the Vortox, the Spy, the Recluse and Legion; for the Grimoire, the Magician and the
 * Poppy Grower at work, and the Alchemist. It knows the official characters by their ids.
 */
public final class Caveats {
	static final String VORTOX = "vortox";
	static final String SPY = "spy";
	static final String RECLUSE = "recluse";
	private static final String LEGION = "legion";
	private static final String POPPY_GROWER = "poppygrower";

	private Caveats() {
	}

	/** What may change this player's information; empty if nothing does, and the true answer is what to say. */
	public static List<String> of(Game game, Seat seat) {
		List<String> out = ownState(game, seat);
		if (!seat.hasRole()) {
			return out;
		}
		if (game.characterOf(seat).type() == CharacterType.TOWNSFOLK && alive(game, VORTOX).isPresent()) {
			out.add("Vortox");
		}
		// (Who may register as something they aren't.)
		for (String id : List.of(SPY, RECLUSE, LEGION)) {
			alive(game, id).filter(other -> other.id() != seat.id()).ifPresent(other -> out.add(other.trueRole().name()));
		}
		return out;
	}

	/**
	 * What may change what a player who looks at the Grimoire sees of it: their own state, and by the official jinxes the
	 * Magician and the Poppy Grower at work, and being the Alchemist themself.
	 */
	public static List<String> ofTheGrimoire(Game game, Seat seat) {
		List<String> out = ownState(game, seat);
		if (seat.hasRole() && game.characterOf(seat).id().equals(CharacterIds.ALCHEMIST)) {
			out.add(game.characterOf(seat).name());
		}
		for (String id : List.of(CharacterIds.MAGICIAN, POPPY_GROWER)) {
			game.atWork(id).ifPresent(owner -> out.add(owner.trueRole().name()));
		}
		return out;
	}

	/**
	 * Who, at work, changes how the Minions choose Lil' Monsta's babysitter, by the official jinxes: with the Magician the
	 * Storyteller chooses, and with the Poppy Grower the Minions wake one by one.
	 */
	public static List<String> ofTheMinionsTogether(Game game) {
		return Stream.of(CharacterIds.MAGICIAN, POPPY_GROWER).flatMap(id -> game.atWork(id).stream()).map(owner -> owner.trueRole().name()).toList();
	}

	/** The same in so many words, for a Storyteller about to have the Minions choose together. */
	public static List<String> warningsOfTheMinionsTogether(Game game) {
		List<String> warnings = new ArrayList<>();
		game.atWork(CharacterIds.MAGICIAN).ifPresent(owner -> warnings.add("With a " + owner.trueRole().name() + " you normally choose who babysits."));
		game.atWork(POPPY_GROWER).ifPresent(owner -> warnings.add("With a " + owner.trueRole().name() + " the Minions normally wake one by one."));
		return warnings;
	}

	/**
	 * What of the player's own state stops their ability working: poisoned, drunk, without one, or really the Marionette. (For an
	 * ability that only does something; who reads as what matters to one that learns something.)
	 */
	public static List<String> ownState(Game game, Seat seat) {
		List<String> out = new ArrayList<>();
		if (!seat.hasRole()) {
			return out;
		}
		for (ReminderToken token : game.reminders()) {
			// A token beside them, or one beside somebody else that makes everyone else drunk (the Minstrel's).
			boolean theirs = token.seatId() == seat.id();
			if (theirs ? token.effect().breaksAbility() && game.doesWhatItSays(token) : token.effect() == TokenEffect.OTHERS_DRUNK && !seat.isTraveller()) {
				String effect = theirs ? token.effect().name().toLowerCase(Locale.ROOT).replace('_', ' ') : "drunk";
				// (Whose token it is, unless that says the same again: the Drunk's "Drunk".)
				String from = roleName(game, token.sourceRoleId()).filter(name -> !name.equalsIgnoreCase(effect)).map(name -> " (" + name + ")").orElse("");
				out.add(Character.toUpperCase(effect.charAt(0)) + effect.substring(1) + from);
			}
		}
		return out;
	}

	/** A character's name, from the script or the circle. */
	private static Optional<String> roleName(Game game, String roleId) {
		if (roleId.isBlank()) {
			return Optional.empty();
		}
		Optional<String> onScript = game.script().flatMap(sc -> sc.find(roleId)).map(RoleDefinition::name);
		if (onScript.isPresent()) {
			return onScript;
		}
		return game.seats().stream().filter(Seat::hasRole).map(Seat::trueRole).filter(r -> r.id().equals(roleId))
			.map(RoleDefinition::name).findFirst();
	}

	/** The living player with this (true) character, if any. */
	private static Optional<Seat> alive(Game game, String roleId) {
		return game.seats().stream().filter(s -> s.isAlive() && s.hasRole() && s.trueRole().id().equals(roleId)).findFirst();
	}
}
