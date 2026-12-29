package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import dev.clocktower.snapshot.Snapshot.GrimoireSeat;
import dev.clocktower.snapshot.Snapshot.Token;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The copy of the Grimoire a player is to be sent, while the Storyteller changes it: made from their own grimoire, and
 * changed a step at a time. Each step gives a new copy; the Storyteller's grimoire stays as it is.
 */
public final class GrimoireCopies {
	private static final String MAGICIAN = "magician";

	private GrimoireCopies() {
	}

	/** The Storyteller's grimoire as it is now, to be changed before it is sent. */
	public static GrimoireCopy of(Snapshot own) {
		List<GrimoireSeat> seats = own.seats().stream().map(seat -> new GrimoireSeat(seat.id(), seat.name(), seat.alive(), seat.ghost(),
			seat.connected(), seat.traveller(), seat.uuid(), seat.empty(), seat.character(), seat.believes(), seat.team(), seat.tokens())).toList();
		return new GrimoireCopy(own.phase(), own.day(), own.night(), own.characters(), own.script(), own.fabled(), own.nightOrder(),
			own.table(), seats, own.bluffs());
	}

	/**
	 * Another character on a seat, on the side it usually is (a Traveller, who has none, on the side the seat had). Null
	 * takes the seat's off, and the side with it: the colour round an empty token would still tell whose it was.
	 */
	public static GrimoireCopy withCharacter(GrimoireCopy copy, int seat, Snapshot.Character character) {
		return with(copy, seat, was -> {
			Team usual = character == null || character.type() == null ? null : character.type().defaultTeam();
			return was.withCharacter(character, null, character == null ? null : usual == null ? was.team() : usual);
		});
	}

	/** A seat turned to the other side. */
	public static GrimoireCopy turned(GrimoireCopy copy, int seat) {
		return with(copy, seat, was -> was.withCharacter(was.character(), was.believes(), was.team() == Team.EVIL ? Team.GOOD : Team.EVIL));
	}

	/** One reminder token more beside a seat: a character's ({@code source}), or a custom one (""). */
	public static GrimoireCopy withToken(GrimoireCopy copy, int seat, String words, String source) {
		int id = 1 + copy.seats().stream().flatMap(is -> is.tokens().stream()).mapToInt(Token::id).max().orElse(0);
		return withToken(copy, new Token(id, words, seat, false, source == null ? "" : source));
	}

	/** A reminder token laid beside another seat. */
	public static GrimoireCopy withTokenMoved(GrimoireCopy copy, int token, int seat) {
		return copy.seats().stream().flatMap(is -> is.tokens().stream()).filter(is -> is.id() == token).findFirst()
			.map(moved -> withToken(withoutToken(copy, token), new Token(moved.id(), moved.label(), seat, moved.isPublic(), moved.source())))
			.orElse(copy);
	}

	public static GrimoireCopy withoutToken(GrimoireCopy copy, int token) {
		return copy.withSeats(copy.seats().stream()
			.map(seat -> seat.withTokens(seat.tokens().stream().filter(is -> is.id() != token).toList())).toList());
	}

	private static GrimoireCopy withToken(GrimoireCopy copy, Token token) {
		return with(copy, token.seat(), was -> {
			List<Token> tokens = new ArrayList<>(was.tokens());
			tokens.add(token);
			return was.withTokens(tokens);
		});
	}

	private static GrimoireCopy with(GrimoireCopy copy, int seat, UnaryOperator<GrimoireSeat> change) {
		return copy.withSeats(copy.seats().stream().map(is -> is.id() == seat ? change.apply(is) : is).toList());
	}

	/**
	 * With a Magician in it, the same without the characters a player who looks at the Grimoire isn't to see, by the
	 * official jinx: the Demon's and the Magician's. Empty without a Magician, or once theirs is taken off.
	 */
	public static Optional<GrimoireCopy> withoutDemonAndMagician(GrimoireCopy copy) {
		if (copy.seats().stream().noneMatch(GrimoireCopies::isMagician)) {
			return Optional.empty();
		}
		GrimoireCopy without = copy;
		for (GrimoireSeat seat : copy.seats()) {
			if (isMagician(seat) || seat.character() != null && seat.character().type() == CharacterType.DEMON) {
				without = withCharacter(without, seat.id(), null);
			}
		}
		return Optional.of(without);
	}

	private static boolean isMagician(GrimoireSeat seat) {
		return seat.character() != null && seat.character().id().equals(MAGICIAN);
	}

	/** The copy as it is sent. */
	public static Action.Copy toSend(GrimoireCopy copy) {
		return new Action.Copy(copy.seats().stream().map(seat -> new Action.CopiedSeat(seat.id(), id(seat.character()), id(seat.believes()),
			seat.team() == null ? null : seat.team().displayName(),
			seat.tokens().stream().map(token -> new Action.CopiedToken(token.label(), token.source(), token.isPublic())).toList())).toList(),
			copy.bluffs().stream().map(Snapshot.Character::id).toList());
	}

	private static String id(Snapshot.Character character) {
		return character == null ? null : character.id();
	}
}
