package dev.clocktower.core.ability;

import java.util.List;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Random;

/**
 * Everything an ability needs while it runs. Abilities never change the game
 * directly: they {@linkplain #suggest suggest} changes, which the Storyteller
 * applies or not.
 *
 * @param game   the game
 * @param owner  the seat whose ability this is
 * @param role   the character providing the ability
 * @param broken true if the ability doesn't work (poisoned, drunk, or the player only believes
 *               they have this character); abilities make no suggestions then
 * @param runner the runner, for per-game ability state
 */
public record AbilityContext(Game game, Seat owner, RoleDefinition role, boolean broken, AbilityRunner runner) {
	public String label() {
		return role.name() + " (" + owner.name() + ")";
	}

	public Random random() {
		return runner.random();
	}

	public boolean used() {
		return runner.isUsed(owner, role);
	}

	public void markUsed() {
		runner.markUsed(owner, role);
	}

	public Optional<Seat> executedToday() {
		return runner.executedToday();
	}

	/** Suggests a change for the Storyteller to apply. */
	public Suggestion suggest(String text, Suggestion.Effect effect) {
		return runner.suggest(text, effect);
	}

	public Suggestion suggestToken(String label, Seat target, TokenEffect effect, Expiry expiry) {
		String until = switch (expiry) {
			case DAWN -> " (until dawn)";
			case DUSK -> " (until dusk)";
			case DUSK_LATER -> " (until dusk tomorrow)";
			case NEVER -> "";
		};
		return suggest("Place \"" + label + "\" on " + target.name() + until,
			new Suggestion.PlaceToken(role.id(), label, target.id(), effect, expiry, owner.id(), 1));
	}

	/**
	 * Suggests a token that lasts until dusk so many days after today (counting from the day that is on, or the one
	 * before the night that is on): 1 is tomorrow's dusk; a Courtier's 3, chosen at night, is three nights and three days.
	 */
	public Suggestion suggestTokenForDays(String label, Seat target, TokenEffect effect, int days) {
		return suggest("Place \"" + label + "\" on " + target.name() + (days == 1 ? " (until dusk tomorrow)" : " (for " + days + " days)"),
			new Suggestion.PlaceToken(role.id(), label, target.id(), effect, Expiry.DUSK_LATER, owner.id(), days));
	}

	public Suggestion suggestKill(Seat target, DeathCause cause, String why) {
		return suggestKill(target, cause, why, false);
	}

	private Suggestion suggestKill(Seat target, DeathCause cause, String why, boolean byDemon) {
		return suggest("Kill " + target.name() + (why == null || why.isBlank() ? "" : " (" + why + ")"),
			new Suggestion.Kill(target.id(), cause, byDemon));
	}

	/**
	 * Suggests a kill, flagged with whatever stands in its way (a token that protects them, a Soldier, a Tea Lady
	 * beside them): suggested all the same, for the Storyteller decides.
	 *
	 * @param byDemon true if it is the Demon's own kill
	 * @return the words it was flagged with; none if they would simply die
	 */
	public List<String> suggestKillUnlessSpared(Seat target, DeathCause cause, boolean byDemon) {
		return suggestKillUnlessSpared(target, cause, byDemon, null);
	}

	/** As {@link #suggestKillUnlessSpared(Seat, DeathCause, boolean)}, with a word for whose doing it is ("Grandmother") first. */
	public List<String> suggestKillUnlessSpared(Seat target, DeathCause cause, boolean byDemon, String why) {
		List<String> spared = spares(target, cause, byDemon);
		List<String> words = new ArrayList<>();
		if (why != null && !why.isBlank()) {
			words.add(why);
		}
		if (!spared.isEmpty()) {
			words.add(String.join(", ", spared) + "!");
		}
		Suggestion kill = suggestKill(target, cause, String.join("; ", words), byDemon);
		// What to do instead, if they are to live (a Fool's "No Ability" token): one or the other.
		List<Suggestion> either = new ArrayList<>(List.of(kill));
		either.addAll(runner.insteadOfDying(target, cause, byDemon));
		if (either.size() > 1) {
			runner.eitherOr(either);
		}
		return spared;
	}

	/**
	 * Suggests a player's death in the night as {@link #suggestKillUnlessSpared(Seat, DeathCause, boolean)} does, and
	 * gives the words for it: "Ann would die.", or "Ann would die, but: Soldier."
	 */
	public String suggestNightKill(Seat target, boolean byDemon) {
		List<String> spared = suggestKillUnlessSpared(target, DeathCause.NIGHT_KILL, byDemon);
		return target.name() + " would die" + (spared.isEmpty() ? "." : ", but: " + String.join(", ", spared) + ".");
	}

	/**
	 * Suggests one of these, as alternatives (which one is the Storyteller's choice): the later ones begin "Or", and
	 * applying one takes the others away.
	 */
	public void suggestEither(List<String> texts, List<Suggestion.Effect> effects) {
		List<Suggestion> group = new ArrayList<>();
		for (int i = 0; i < texts.size(); i++) {
			group.add(suggest(i == 0 ? texts.get(i) : "Or " + texts.get(i), effects.get(i)));
		}
		if (group.size() > 1) {
			runner.eitherOr(group);
		}
	}

	/** True while the Demon's own kill is being applied: the death this ability hears of is the Demon's doing. */
	public boolean killedByDemon() {
		return runner.demonKilling();
	}

	/** True if this player took over from a Demon who died tonight: they don't act until the next night. */
	public boolean becameDemonTonight() {
		return runner.becameDemonTonight(owner);
	}

	/** The players this ability's player chose tonight (by day: on the night just over); none if they chose nobody, or haven't. */
	public List<Integer> choseTonight() {
		return runner.lastChoice(owner, role).filter(choice -> choice.night() == game.night()).map(AbilityRunner.Choice::seatIds)
			.orElse(List.of());
	}

	/** This ability's own reminder tokens with that label, wherever they lie. */
	public List<ReminderToken> tokens(String label) {
		return game.reminders().stream().filter(t -> t.sourceRoleId().equals(role.id()) && t.label().equalsIgnoreCase(label)).toList();
	}

	/** Seats this ability kept with {@link #rememberSeats}, or null if it kept none. */
	public List<Integer> recallSeats(String what) {
		return runner.recallSeats(owner, role, what);
	}

	/** Keeps seats for this ability to look at later. */
	public void rememberSeats(String what, List<Integer> seats) {
		runner.rememberSeats(owner, role, what, seats);
	}

	/** A number this ability kept with {@link #remember}, or -1. */
	public int recall(String what) {
		return runner.recall(owner, role, what);
	}

	/** Keeps a number for this ability to look at later. */
	public void remember(String what, int number) {
		runner.remember(owner, role, what, number);
	}

	/** True if this ability's player has now died for the first time in this game. */
	public boolean firstDeath() {
		return runner.deathsOf(owner) == 1;
	}

	/** True for a player who is dead to everyone's eyes but alive (a Zombuul after its first death). */
	public boolean onlyLooksDead(Seat seat) {
		return runner.onlyLooksDead(game, seat);
	}

	/** Whether this ability's own reminder token with that label lies beside a player. */
	public boolean hasToken(Seat seat, String label) {
		return game.remindersOn(seat.id()).stream().anyMatch(t -> t.sourceRoleId().equals(role.id()) && t.label().equalsIgnoreCase(label));
	}

	/**
	 * Suggests placing one token on either of these players, as alternatives: which of them is the Storyteller's
	 * choice, and applying one drops the others.
	 */
	public void suggestTokenOnOneOf(String label, List<Seat> candidates, TokenEffect effect, Expiry expiry) {
		List<Suggestion> group = new ArrayList<>();
		for (Seat candidate : candidates) {
			Suggestion placed = suggestToken(label, candidate, effect, expiry);
			group.add(group.isEmpty() ? placed : runner.reword(placed, "Or p" + placed.text().substring(1)));
		}
		runner.eitherOr(group);
	}

	/** Suggests taking a reminder token off again. */
	public Suggestion suggestRemoving(ReminderToken token) {
		return suggest("Remove \"" + token.label() + "\" from " + game.seat(token.seatId()).name(), new Suggestion.RemoveTokens(List.of(token.id())));
	}

	/** Whether anyone died during the day that is on, or has just ended. Deaths in the night don't count. */
	public boolean someoneDiedToday() {
		return !runner.diedToday().isEmpty();
	}

	/** Whether a player whose character was of this type died during the day that is on, or has just ended. */
	public boolean diedToday(CharacterType type) {
		return runner.diedToday().containsValue(type);
	}

	/** The players this ability's player chose last night (none if they chose nobody, or didn't act). */
	public List<Integer> chosenLastNight() {
		return runner.chosenLastNight(owner, role);
	}

	/** Whether the last choice this ability's player made, on whichever night, was nobody. */
	public boolean lastChoseNobody() {
		return runner.lastChoice(owner, role).map(choice -> choice.seatIds().isEmpty()).orElse(false);
	}

	/** Remembers tonight's choice, for an ability that looks back at it. */
	public void rememberChoice(List<Seat> chosen) {
		runner.rememberChoice(owner, role, chosen);
	}

	/** Why this player wouldn't simply die of a kill (see {@link Ability#spares}); empty if nothing stands in the way. */
	public List<String> spares(Seat victim, DeathCause cause, boolean byDemon) {
		return runner.spares(victim, cause, byDemon);
	}

	/** An information result: the true answer, flagged if the ability isn't working. */
	public AbilityResult info(String trueAnswer) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled). True answer: " + trueAnswer + " Tell them whatever you choose."
			: ": true answer: " + trueAnswer);
		return new AbilityResult(!broken, note, trueAnswer);
	}

	/** As {@link #info(String)}, with the answer as it goes on a night card: a number, yes or no, players, characters. */
	public AbilityResult info(String trueAnswer, AbilityResult.Part... answer) {
		return info(trueAnswer).withAnswer(List.of(answer));
	}

	/** An effect result. When broken, nothing is suggested. */
	public AbilityResult effect(String whatItWouldDo) {
		String note = label() + (broken
			? ": ability not working (poisoned, drunk or misled), so it has no effect."
			: ": " + whatItWouldDo);
		return new AbilityResult(!broken, note, null);
	}

	/** A result that is only words for the Storyteller, whether the ability works or not: a choice that does nothing. */
	public AbilityResult note(String whatWasChosen) {
		return new AbilityResult(true, label() + ": " + whatWasChosen, null);
	}

	/** The result of keeping a once-per-game ability for another night. */
	public AbilityResult notUsed() {
		return note("chose not to use their ability tonight.");
	}

	/** When a token placed by an ability should come off again (suggested to the Storyteller). */
	public enum Expiry {
		/** At the next dawn (e.g. protection for one night). */
		DAWN,
		/** At the next dusk (e.g. poison for tonight and tomorrow). */
		DUSK,
		/** At dusk on a later day, counted from the one it was suggested on (the Minstrel's drunkenness, the Courtier's). */
		DUSK_LATER,
		/** Never; the Storyteller removes it. */
		NEVER
	}
}
