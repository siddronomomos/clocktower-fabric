package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What the night helper writes in gold over an answer: what may change a player's information tonight, so the true
 * answer the mod works out isn't passed on blindly. It never decides: the Storyteller chooses what each player learns.
 * A reminder is a few words, not a rule: the Storyteller knows what poisoned means.
 *
 * <p>It looks at the player's own state (poisoned, drunk, the Marionette) and at characters in play that bend
 * information: the Vortox, the Spy, the Recluse and Legion, named and no more. Who else is really what is the
 * Storyteller's to remember. It knows the official characters by their ids.
 */
public final class Caveats {
	static final String VORTOX = "vortox";
	static final String SPY = "spy";
	static final String RECLUSE = "recluse";
	private static final String LEGION = "legion";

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
	 * What of the player's own state stops their ability working: poisoned, drunk, or really the Marionette. (For an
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
			if (theirs ? token.effect().breaksAbility() : token.effect() == TokenEffect.OTHERS_DRUNK && !seat.isTraveller()) {
				String effect = theirs ? token.effect().name().toLowerCase(Locale.ROOT) : "drunk";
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
