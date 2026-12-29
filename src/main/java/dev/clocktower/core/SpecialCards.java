package dev.clocktower.core;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * What only the players of one character are shown, or answer with: the cards and answers a script gives a character of its
 * own ({@link SpecialFeature}); and the signs a few of the official characters have.
 */
public final class SpecialCards {
	private static final String PREFIX = "special:";
	/** The official characters who are shown a sign no other is. (The data doesn't say so; the app has them.) */
	private static final Map<String, List<String>> SIGNS = Map.of("shugenja", List.of("Clockwise", "Anticlockwise"),
		"general", List.of("Neutral"));

	private SpecialCards() {
	}

	/** A card one character brings: its id, which says whose it is ({@link #characterOf}), and its words. */
	public record Card(String id, String title) {
	}

	/** The cards that only this player's character is shown, now. */
	public static List<Card> cards(Game game, Seat seat) {
		return characters(seat).flatMap(role -> of(role, now(game))).toList();
	}

	/** The signs, in words, that only this player's character is shown. */
	public static List<String> signs(Seat seat) {
		return characters(seat).flatMap(role -> SIGNS.getOrDefault(role.id(), List.of()).stream()).toList();
	}

	/**
	 * What only this player's character answers with, in this phase on this day: as the character they believe they are.
	 * (The phase is the town's: they aren't to see by it that night has fallen before the show that ends the day is over.)
	 */
	public static List<String> answers(Seat seat, Phase phase, int day) {
		return Stream.ofNullable(seat.shownRole()).flatMap(role -> role.specials().stream()).filter(at(phase, day))
			.filter(special -> special.kind() == SpecialFeature.Kind.ANSWER).map(SpecialFeature::value).toList();
	}

	/** Whose card this id is; empty for a card everyone is shown. */
	public static Optional<String> characterOf(String cardId) {
		String[] parts = cardId.split(":");
		return cardId.startsWith(PREFIX) && parts.length == 3 ? Optional.of(parts[1]) : Optional.empty();
	}

	/** The card with this id, if this character has it. */
	public static Optional<Card> find(String cardId, RoleDefinition role) {
		return of(role, any -> true).filter(card -> card.id().equals(cardId)).findFirst();
	}

	private static Stream<Card> of(RoleDefinition role, Predicate<SpecialFeature> which) {
		List<SpecialFeature> specials = role.specials();
		return IntStream.range(0, specials.size())
			.filter(i -> specials.get(i).kind() == SpecialFeature.Kind.CARD && which.test(specials.get(i)))
			.mapToObj(i -> new Card(PREFIX + role.id() + ":" + i, specials.get(i).value()));
	}

	private static Predicate<SpecialFeature> now(Game game) {
		return at(game.phase(), game.day());
	}

	/** Whether a feature can be used in this phase, on this day: only while the game is being played. */
	private static Predicate<SpecialFeature> at(Phase phase, int day) {
		boolean played = phase != Phase.SETUP && phase != Phase.ENDED;
		return special -> played && special.time().isNow(phase, day);
	}

	/** The character a player has, and the one they believe they have where that is another. */
	private static Stream<RoleDefinition> characters(Seat seat) {
		return Stream.of(seat.trueRole(), seat.shownRole()).filter(Objects::nonNull).distinct();
	}
}
