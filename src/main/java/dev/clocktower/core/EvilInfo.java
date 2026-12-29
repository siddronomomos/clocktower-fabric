package dev.clocktower.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * What the evil players learn of each other on the first night: when they do, who is told, and whom the Storyteller
 * points at. Every list is in the order of the circle, so that the order gives nobody away.
 *
 * <p>A Magician whose ability works is among the Demons to the Minions, and among the Minions to the Demon. A Marionette
 * is told nothing, and the other Minions aren't told of them. The Demon knows who the Marionette is (but not with that
 * Magician about) and who the Lunatic is, each apart from the others.
 */
public final class EvilInfo {
	/** With fewer players (not counting Travellers) the Minions and the Demon aren't told who each other are. */
	public static final int MIN_PLAYERS = 7;
	/** The Fabled with whom they are told all the same. */
	private static final String TOYMAKER = "toymaker";
	private static final String LUNATIC = "lunatic";
	/** The characters with which evil doesn't learn of each other, while they are at work or in the game. */
	private static final String POPPY_GROWER = "poppygrower";
	private static final String TOR = "tor";

	private final Game game;

	EvilInfo(Game game) {
		this.game = game;
	}

	// ======================================================= when

	/** Whether the evil players learn of each other in a game this large: with 7 players or more, or with the Toymaker. */
	public boolean isForAGameThisLarge() {
		return game.nonTravellerCount() >= MIN_PLAYERS || game.fabled().stream().anyMatch(npc -> npc.id().equals(TOYMAKER));
	}

	/** Whether all there is for the Demon is who the Marionette and the Lunatic are: in a game too small for the rest. */
	public boolean isOnlyWhoIsApart() {
		return !isForAGameThisLarge() && !apartToTheDemon().isEmpty();
	}

	/** Whether evil doesn't learn of each other in this game, by whose doing: the Poppy Grower's, Tor's, Lil' Monsta's. */
	public List<String> skippedBy() {
		List<String> by = new ArrayList<>();
		game.atWork(POPPY_GROWER).ifPresent(seat -> by.add(seat.trueRole().name()));
		game.nobodys().stream().filter(role -> role.type() == CharacterType.DEMON).forEach(role -> by.add(role.name()));
		game.fabled().stream().filter(npc -> npc.id().equals(TOR)).forEach(npc -> by.add(npc.name()));
		return by;
	}

	/**
	 * What is unusual about giving it now, at Minion info or Demon info: it isn't the first night, there are fewer than 7
	 * players, someone in play keeps evil from learning of each other, or the Demon has too few bluffs. (Said before
	 * anything is told, not after: the Storyteller sees to it first, or goes ahead.)
	 */
	public List<String> warnings(NightStep.Kind step) {
		game.requireInProgress();
		List<String> skipped = skippedBy().stream().map(who -> "Minion and Demon info is normally skipped (" + who + ").").toList();
		if (step == NightStep.Kind.DEMON_INFO && game.phase() == Phase.FIRST_NIGHT && isOnlyWhoIsApart()) {
			// Then there is nothing else in it, and nothing unusual about that.
			return skipped;
		}
		List<String> warnings = new ArrayList<>();
		if (game.phase() != Phase.FIRST_NIGHT) {
			warnings.add("Minion and Demon info is normally given on the first night.");
		}
		if (!isForAGameThisLarge()) {
			warnings.add("Minion and Demon info is normally only given with " + MIN_PLAYERS + " or more players.");
		}
		warnings.addAll(skipped);
		int bluffs = game.demonBluffs().size();
		if (step == NightStep.Kind.DEMON_INFO && bluffs < 3) {
			warnings.add(bluffs == 0 ? "No bluffs are chosen for the Demon: they would be told of none."
				: "Only " + bluffs + " of the 3 bluffs are chosen for the Demon.");
		}
		return warnings;
	}

	// ======================================================= who, and of whom

	/**
	 * Who is told: at Minion info the Minions, at Demon info the Demons, who know that they are one. (Someone changed
	 * quietly has yet to be told that first.) Nobody at any other step.
	 */
	public List<Seat> toTell(NightStep.Kind step) {
		return switch (step) {
			case MINION_INFO -> seats(seat -> isMinion(seat) && seat.shownRole().type() == CharacterType.MINION);
			case DEMON_INFO -> seats(seat -> isDemon(seat) && seat.shownRole().type() == CharacterType.DEMON);
			case CHARACTER, DUSK, DAWN -> List.of();
		};
	}

	/**
	 * Whether a step has nothing in it: nobody to tell, or a Minion alone and no Demon to show them (with Lil' Monsta, or
	 * before the Summoner makes one).
	 */
	public boolean isEmpty(NightStep.Kind step) {
		List<Seat> told = toTell(step);
		return told.isEmpty() || step == NightStep.Kind.MINION_INFO && told.size() == 1 && asDemons().isEmpty();
	}

	/** Whom the Minions are shown as the Demon; and Legion too, who are many and learn who the others are. */
	public List<Seat> asDemons() {
		return seats(seat -> isDemon(seat) || isMagician(seat));
	}

	/** Whether the Demon is many (Legion): then each is shown the others. */
	public boolean isTheDemonMany() {
		return toTell(NightStep.Kind.DEMON_INFO).size() > 1;
	}

	/** Whom the Demon is shown as their Minions. (Not a Magician whom Legion are shown among themselves: that would give them away.) */
	public List<Seat> asMinions() {
		boolean many = isTheDemonMany();
		return seats(seat -> isMinion(seat) || isMagician(seat) && !many);
	}

	/** Whom the Demon is shown one by one, with who they are: the Marionette, and the Lunatic. */
	public List<Seat> apartToTheDemon() {
		boolean magician = game.seats().stream().anyMatch(this::isMagician);
		return seats(seat -> isMarionette(seat) && !magician || isLunatic(seat));
	}

	/** What is out of the ordinary in Minion info, or in Demon info, in a few words each; nothing at any other step. */
	public List<String> about(NightStep.Kind step) {
		boolean toTheDemon = step == NightStep.Kind.DEMON_INFO;
		if (!toTheDemon && step != NightStep.Kind.MINION_INFO) {
			return List.of();
		}
		List<String> about = new ArrayList<>(skippedBy());
		List<Seat> magicians = seats(this::isMagician);
		if (!magicians.isEmpty()) {
			about.add("With " + magicians.stream().map(this::named).collect(Collectors.joining(", ")));
		}
		if (toTheDemon) {
			List<Seat> apart = apartToTheDemon();
			apart.forEach(seat -> about.add("And " + named(seat)));
			seats(seat -> isMarionette(seat) && !apart.contains(seat)).forEach(seat -> about.add("Without " + named(seat)));
		}
		CharacterType type = toTheDemon ? CharacterType.DEMON : CharacterType.MINION;
		List<Seat> told = toTell(step);
		seats(seat -> game.characterOf(seat).type() == type && !told.contains(seat)).forEach(seat -> about.add(leftOut(seat)));
		return about;
	}

	/** Someone who isn't told, and why: a Marionette, a player on the other side, one who doesn't know what they are yet. */
	private String leftOut(Seat seat) {
		return "Not " + (isMarionette(seat) ? named(seat) : seat.name() + (seat.team() == Team.GOOD ? " (good)" : " (not told yet)"));
	}

	private String named(Seat seat) {
		return seat.name() + " (" + (isMagician(seat) ? seat.trueRole() : game.characterOf(seat)).name() + ")";
	}

	private boolean isDemon(Seat seat) {
		return game.characterOf(seat).type() == CharacterType.DEMON;
	}

	/** A Minion of the evil team, whom the others may know of. */
	private boolean isMinion(Seat seat) {
		return game.characterOf(seat).type() == CharacterType.MINION && seat.team() == Team.EVIL && !isMarionette(seat);
	}

	private boolean isMarionette(Seat seat) {
		return game.characterOf(seat).id().equals(CharacterIds.MARIONETTE);
	}

	private boolean isLunatic(Seat seat) {
		return game.characterOf(seat).id().equals(LUNATIC);
	}

	private boolean isMagician(Seat seat) {
		return game.isAtWork(seat, CharacterIds.MAGICIAN);
	}

	private List<Seat> seats(Predicate<Seat> which) {
		return game.seats().stream().filter(Seat::hasRole).filter(which).toList();
	}
}
