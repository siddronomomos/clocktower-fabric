package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reminds the Storyteller what may change a player's information tonight, so the true answer the mod works out
 * isn't passed on blindly. It never decides: the Storyteller chooses what each player learns. A reminder is a few
 * words, not a rule: the Storyteller knows what poisoned means.
 *
 * <p>It looks at the player's own state (poisoned, drunk, or only believing they have their character) and at
 * characters in play that bend information: the Vortox (Townsfolk information must be false), the Spy (may register
 * as good) and the Recluse (may register as evil). It knows the official characters by their ids.
 */
public final class NightHelper {
	static final String VORTOX = "vortox";
	static final String SPY = "spy";
	static final String RECLUSE = "recluse";

	private NightHelper() {
	}

	/** What may change this player's information; empty if nothing does, and the true answer is what to say. */
	public static List<String> caveats(Game game, Seat seat) {
		List<String> out = ownState(game, seat);
		if (!seat.hasRole()) {
			return out;
		}
		alive(game, VORTOX).ifPresent(vortox -> {
			if (seat.trueRole().type() == CharacterType.TOWNSFOLK) {
				out.add("Vortox: must be false");
			}
		});
		alive(game, SPY).filter(spy -> spy.id() != seat.id()).ifPresent(spy ->
			out.add("Spy (" + spy.name() + ") may read as good"));
		alive(game, RECLUSE).filter(recluse -> recluse.id() != seat.id()).ifPresent(recluse ->
			out.add("Recluse (" + recluse.name() + ") may read as evil"));
		return out;
	}

	/**
	 * What of the player's own state stops their ability working: poisoned, drunk, or not the character they believe
	 * they are. (For an ability that only does something; who reads as what matters to one that learns something.)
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
				String effect = theirs ? token.effect().name().toLowerCase(java.util.Locale.ROOT) : "drunk";
				// (Whose token it is, unless that says the same again: the Drunk's "Drunk".)
				String from = roleName(game, token.sourceRoleId()).filter(name -> !name.equalsIgnoreCase(effect)).map(name -> " (" + name + ")").orElse("");
				out.add(Character.toUpperCase(effect.charAt(0)) + effect.substring(1) + from);
			}
		}
		if (!seat.shownRole().id().equals(seat.trueRole().id())) {
			out.add("Really the " + seat.trueRole().name());
		}
		return out;
	}

	/** A character's name, from the script or the circle. */
	private static Optional<String> roleName(Game game, String roleId) {
		if (roleId == null || roleId.isBlank()) {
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
