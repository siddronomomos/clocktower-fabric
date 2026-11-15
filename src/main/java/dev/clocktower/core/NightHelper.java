package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reminds the Storyteller what may change a player's information tonight, so the true answer the mod works out
 * isn't passed on blindly. It never decides: the Storyteller chooses what each player learns.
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
		List<String> out = new ArrayList<>();
		if (!seat.hasRole()) {
			return out;
		}
		for (ReminderToken token : game.remindersOn(seat.id())) {
			if (token.effect().breaksAbility()) {
				String from = roleName(game, token.sourceRoleId()).map(name -> " (from the " + name + ")").orElse("");
				out.add(seat.name() + " is " + token.effect().name().toLowerCase(java.util.Locale.ROOT) + from
					+ ": their ability doesn't work, so you may tell them anything.");
			}
		}
		if (!seat.shownRole().id().equals(seat.trueRole().id())) {
			out.add(seat.name() + " is really the " + seat.trueRole().name() + ", not the " + seat.shownRole().name()
				+ ": their ability doesn't work, so you may tell them anything.");
		}
		alive(game, VORTOX).ifPresent(vortox -> {
			if (seat.trueRole().type() == CharacterType.TOWNSFOLK) {
				out.add("The Vortox (" + vortox.name() + ") is in play: a Townsfolk's information must be false.");
			}
		});
		alive(game, SPY).filter(spy -> spy.id() != seat.id()).ifPresent(spy ->
			out.add("The Spy (" + spy.name() + ") may register as good, and as a Townsfolk or an Outsider."));
		alive(game, RECLUSE).filter(recluse -> recluse.id() != seat.id()).ifPresent(recluse ->
			out.add("The Recluse (" + recluse.name() + ") may register as evil, and as a Minion or a Demon."));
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
