package dev.clocktower.action;

import com.google.gson.annotations.SerializedName;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.PieceKind;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Something done in a screen, for the server to do: a record for each thing. Seats are given by id, characters by id.
 * The server checks everything again (who may do it, the rules), so a modified client can't do more than the screens.
 *
 * <p>It crosses the network as JSON, which {@link ActionJson} alone reads and writes. A part of an action must be
 * there, but a yes or no (false when left out), a list (empty) and a part marked {@link Nullable}.
 */
public sealed interface Action {
	/** A part of an action that may be left out: it reads as null. */
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.RECORD_COMPONENT)
	@interface Nullable {
	}

	// ---- everyone

	/** A screen opened: send the current state even if it hasn't changed. */
	record RequestState() implements Action {
	}

	/** The player's hand in the open vote. */
	record Vote(boolean raised) implements Action {
	}

	/** The hand item: up or down, in a vote or to speak. */
	record ToggleHand() implements Action {
	}

	/** Points at a player, while players point at players; no seat: at nobody. */
	record Point(@Nullable Integer seat) implements Action {
	}

	/** Pings a player, or the Storyteller (no seat). */
	record Ping(@Nullable Integer seat) implements Action {
	}

	/** A player's guess at a seat's character, in their own grimoire (no character clears it). */
	record Guess(int seat, @Nullable String character) implements Action {
	}

	/** A player's own bluff, in one of their three places (no character empties it). */
	record MyBluff(int slot, @Nullable String character) implements Action {
	}

	/** A player puts the Grimoire they were sent with this message into their own grimoire. */
	record CopyToMyGrimoire(int message) implements Action {
	}

	/** A reminder token in a player's own grimoire: a character's (source), or a custom one. */
	record AddNote(int seat, String label, @Nullable String source) implements Action {
	}

	record MoveNote(int id, int seat) implements Action {
	}

	record RemoveNote(int id) implements Action {
	}

	/** Starts or stops watching the game from outside it. */
	record Watch() implements Action {
	}

	/** Follows a player, who glows for the follower; no seat (or the same one again) stops. */
	record Follow(@Nullable Integer seat) implements Action {
	}

	/** Turns a part of the HUD off or on: "hud" or "night". */
	record ToggleHud(String part) implements Action {
	}

	// ---- hosting

	record NewGame(@Nullable String script) implements Action {
	}

	record EndGame() implements Action {
	}

	record TakeOver() implements Action {
	}

	record Reload() implements Action {
	}

	/** The circle is built where the Storyteller stands. */
	record BuildCircleHere() implements Action {
	}

	record UseScript(String script) implements Action {
	}

	/** How the grimoire's table is drawn (no table: the script's own). */
	record SetTable(@Nullable String table) implements Action {
	}

	// ---- setup

	/** Adds an online player to the circle, by their name. */
	record AddOnline(String player) implements Action {
	}

	record AddAllOnline() implements Action {
	}

	/** An online player joins as a Traveller. */
	record AddTraveller(String player, String character, String team) implements Action {
	}

	/** An online player who isn't in the game takes over a seat. */
	record Substitute(int seat, String player) implements Action {
	}

	record RemovePlayer(int seat) implements Action {
	}

	record Deal() implements Action {
	}

	/** Deals these characters to the players at random. */
	record DealChosen(List<String> characters) implements Action {
		public DealChosen {
			characters = list(characters);
		}
	}

	record AddSeat() implements Action {
	}

	record ClaimSeat(int seat) implements Action {
	}

	record VacateSeat(int seat) implements Action {
	}

	/** Moves a seat to another place in the circle (0 is the first). */
	record MoveSeat(int seat, int index) implements Action {
	}

	record ShuffleSeats() implements Action {
	}

	/** Takes away the empty seats, or every seat. */
	record ClearSeats(boolean all) implements Action {
	}

	record SameSeatsAgain() implements Action {
	}

	record Assign(int seat, String character) implements Action {
	}

	record SetTeam(int seat, String team) implements Action {
	}

	/** The Demon's bluffs. */
	record Bluffs(List<String> characters) implements Action {
		public Bluffs {
			characters = list(characters);
		}
	}

	record AddFabled(String character) implements Action {
	}

	record RemoveFabled(String character) implements Action {
	}

	record TravellerLeaves(int seat) implements Action {
	}

	/** "Send characters": the game starts, once what is unusual about it has been said. */
	record Start() implements Action {
	}

	// ---- night and day

	/** On to the next phase. */
	record Next() implements Action {
	}

	/** Opens what a player's ability asks for. */
	record OpenPrompt(int seat) implements Action {
	}

	record ClosePrompt() implements Action {
	}

	/** Works out a player's ability with the players (and characters) they chose. */
	record WorkOut(int seat, List<Integer> targets, List<String> characters) implements Action {
		public WorkOut {
			targets = list(targets);
			characters = list(characters);
		}
	}

	/** Sends a player the information waiting for them. */
	record SendInfo(int seat) implements Action {
	}

	/** Tells a player who they really are now, on a "You are" card. */
	record TellWhoTheyAre(int seat) implements Action {
	}

	/** Opens the message to a player on the Storyteller's screen. */
	record OpenMessage(int seat) implements Action {
	}

	record NightOrderToChat() implements Action {
	}

	/** The Storyteller lowers a hand that was up to speak. */
	record LowerHand(int seat) implements Action {
	}

	record Tell(int seat, String text) implements Action {
	}

	record Announce(String text) implements Action {
	}

	record Wake(int seat) implements Action {
	}

	record Sleep(int seat) implements Action {
	}

	/**
	 * Sends players a message, the same to each.
	 *
	 * @param grimoire the copy of the Grimoire that goes with it, as the Storyteller made it; null for one of the Grimoire
	 *                 as it is, or where none goes with it
	 */
	record SendMessage(List<Integer> seats, List<Card> cards, @Nullable Copy grimoire) implements Action {
		public SendMessage {
			seats = list(seats);
			cards = list(cards);
		}

		/** A message to one player. */
		public static SendMessage to(int seat, Card... cards) {
			return new SendMessage(List.of(seat), List.of(cards), null);
		}
	}

	/** A player answers the Storyteller. */
	record Answer(List<CardItem> items) implements Action {
		public Answer {
			items = list(items);
		}
	}

	record MinionInfo() implements Action {
	}

	record DemonInfo() implements Action {
	}

	/**
	 * Applies what the mod suggests.
	 *
	 * @param players who was picked for it, where it asks for players (who lives through an explosion)
	 */
	record ApplySuggestion(int id, List<Integer> players) implements Action {
		public ApplySuggestion(int id) {
			this(id, List.of());
		}
	}

	record DismissSuggestion(int id) implements Action {
	}

	/** "Do it anyway": goes ahead with what broke a rule. */
	record Confirm(int id) implements Action {
	}

	record DismissWarning() implements Action {
	}

	/** The shroud goes on; quietly, for putting the grimoire right. */
	record Kill(int seat, boolean quiet) implements Action {
	}

	record Revive(int seat, boolean quiet) implements Action {
	}

	/** Executes a player, in a style (none: the setting's). */
	record Execute(int seat, boolean survives, @Nullable String style) implements Action {
	}

	record Nominate(int nominator, int nominee) implements Action {
	}

	record CallForExile(int caller, int traveller) implements Action {
	}

	/**
	 * Has players point at players, as this character has them do (the Boomdandy, the Fiddler, Lil' Monsta).
	 *
	 * @param between the two they are to choose between; empty: anyone
	 */
	record StartPointing(@SerializedName("char") String character, List<Integer> between) implements Action {
	}

	/** Counts down to the freeze. */
	record CountDownPointing() implements Action {
	}

	/** Nobody can change their mind any more. */
	record FreezePointing() implements Action {
	}

	/** They may change their mind again, from whom they point at now. */
	record PointAgain() implements Action {
	}

	/** The Storyteller says who babysits the Demon that is nobody's (Lil' Monsta), whatever the Minions point at. */
	record Babysits(int seat) implements Action {
	}

	/** The pointing is over, with nothing come of it. */
	record ClosePointing() implements Action {
	}

	/** A player whose character may do so opens their eyes at night, half or all the way, or shuts them. */
	record OpenEyes(Eyes how) implements Action {
		public OpenEyes {
			Objects.requireNonNull(how);
		}
	}

	/** Has the vote that is open be secret, or not. */
	record SetVoteSecret(boolean secret) implements Action {
	}

	/** Counts the vote now. */
	record CloseVote() implements Action {
	}

	/** Starts the voting clock: after the countdown, or now. */
	record StartClock(boolean now) implements Action {
	}

	/** Marks a player for execution; no seat clears the mark. */
	record Mark(@Nullable Integer seat) implements Action {
	}

	/** Changes the settings, as the settings screen saves them. */
	record UpdateSettings(SettingsChange changes) implements Action {
	}

	record StartNominations() implements Action {
	}

	record SetDayTimer(int seconds) implements Action {
	}

	/** Names the day's timer (no name: its usual one). */
	record NameTimer(@Nullable String name) implements Action {
	}

	/** Ticks a step of tonight's order off, or back on. */
	record MarkNightStep(String key, boolean done) implements Action {
	}

	record GoToNightStep(String key) implements Action {
	}

	/** Everyone back to their seat in the town square. */
	record SeatEveryone() implements Action {
	}

	record EveryoneHome() implements Action {
	}

	record TeleportTo(int seat) implements Action {
	}

	record ShowNightDeaths() implements Action {
	}

	record JoinVoiceGroup(int seat) implements Action {
	}

	record LeaveVoiceGroup() implements Action {
	}

	/** Lets one player into another's voice group. */
	record BringIntoVoiceGroup(int seat, int to) implements Action {
	}

	/** Seat N's own place, its home spot or its door ("seat", "home", "door"), here or cleared. N counts from 0. */
	record SetTownSpot(String what, int index, boolean clear) implements Action {
	}

	/** A public place, with its door where the Storyteller stands. */
	record AddPlace(String name) implements Action {
	}

	record RemovePlace(String name) implements Action {
	}

	record ShowDoors() implements Action {
	}

	/** Every seat back on the circle. */
	record SeatsOnCircle() implements Action {
	}

	record GiveGhostVote(int seat) implements Action {
	}

	record TakeGhostVote(int seat) implements Action {
	}

	/** Every dead player who has spent their ghost vote has it back. */
	record GiveGhostVotes() implements Action {
	}

	record CancelVote() implements Action {
	}

	/** A reminder token by a player: a character's (source), or a custom one. Its words say what it does. */
	record AddToken(int seat, String label, @Nullable String source) implements Action {
	}

	record RemoveToken(int id) implements Action {
	}

	record MoveToken(int id, int seat) implements Action {
	}

	record SetTokenPublic(int id, @SerializedName("public") boolean isPublic) implements Action {
	}

	// ---- the end of the game

	/** Shows everyone a player's character. */
	record RevealCharacter(int seat) implements Action {
	}

	record RevealAll() implements Action {
	}

	record ShowResult() implements Action {
	}

	record CancelReveal() implements Action {
	}

	record ConfirmWin() implements Action {
	}

	record DismissWin() implements Action {
	}

	record DeclareWinner(String team, @Nullable String reason) implements Action {
	}

	/** A card of a message ("" for what goes with no card), with what is on it. */
	record Card(String card, List<CardItem> items) {
		public Card {
			Objects.requireNonNull(card);
			items = list(items);
		}

		public static Card of(InfoCard card, CardItem... items) {
			return new Card(card.id(), List.of(items));
		}
	}

	/**
	 * Something put on a night card, or in an answer to one: a "player" (their seat id), a "character" (its id) or a
	 * "word". Anything else is shown as a word.
	 */
	record CardItem(@SerializedName("k") String kind, @SerializedName("v") String value) {
		public CardItem {
			Objects.requireNonNull(kind);
			Objects.requireNonNull(value);
		}

		public static CardItem of(PieceKind kind, String value) {
			return new CardItem(written(kind), value);
		}

		public static CardItem player(int seat) {
			return of(PieceKind.PLAYER, String.valueOf(seat));
		}

		public static CardItem character(String id) {
			return of(PieceKind.CHARACTER, id);
		}

		public static CardItem word(String text) {
			return of(PieceKind.WORD, text);
		}

		/** The kind it names; a word where it names none. */
		public PieceKind pieceKind() {
			return Arrays.stream(PieceKind.values()).filter(known -> written(known).equals(kind)).findFirst().orElse(PieceKind.WORD);
		}

		private static String written(PieceKind kind) {
			return kind.name().toLowerCase(Locale.ROOT);
		}
	}

	/** A copy of the Grimoire as the Storyteller made it: every seat, and the Demon's bluffs. */
	record Copy(List<CopiedSeat> seats, List<String> bluffs) {
		public Copy {
			seats = list(seats);
			bluffs = list(bluffs);
		}
	}

	/**
	 * A seat of a copy of the Grimoire.
	 *
	 * @param character its character; null for none
	 * @param believes  the character they believe they are, where it is another; else null
	 * @param team      its alignment; null for none
	 */
	record CopiedSeat(int seat, String character, String believes, String team, List<CopiedToken> tokens) {
		public CopiedSeat {
			tokens = list(tokens);
		}
	}

	/** A reminder token in a copy of the Grimoire: a character's (source), or a custom one. */
	record CopiedToken(String label, String source, @SerializedName("public") boolean isPublic) {
	}

	/** A list left out reads as empty; it can't be changed. */
	private static <T> List<T> list(List<T> items) {
		return items == null ? List.of() : List.copyOf(items);
	}
}
