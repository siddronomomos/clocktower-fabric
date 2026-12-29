package dev.clocktower.snapshot;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.Featured;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.core.Team;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What one person's screens know of the game: the state the server sends them whenever it changes.
 *
 * <p>Each role has a record of its own, with only what that role may know: {@link Lobby} for someone outside the game,
 * {@link Player} for someone in a seat (no other player's character is in it), {@link Storyteller} for the
 * Storyteller, and {@link GrimoireCopy} for the copy of the Grimoire a player whose character looks at it is sent. The methods
 * here are every part any of them has, so that a screen drawn for several roles reads them all alike: a part a state
 * doesn't have reads as nothing (null, false, 0, -1 for a seat, an empty list). Seats are the same: see {@link Seat}.
 *
 * <p>It crosses the network as JSON, which {@link SnapshotJson} alone reads and writes. Everything a state holds is a
 * copy, so a state already sent never changes as the game goes on.
 */
public sealed interface Snapshot permits Snapshot.Lobby, Snapshot.Player, Snapshot.Storyteller, Snapshot.GrimoireCopy {
	/** Whose state it is: it picks the screen. */
	Role role();

	/** Who sits where: everyone's (the Storyteller's with what only they know); in the lobby, once a game is running. */
	List<? extends Seat> seats();

	/** The game's phase; null outside a game. */
	default Phase phase() {
		return null;
	}

	default int day() {
		return 0;
	}

	default int night() {
		return 0;
	}

	/**
	 * The votes the open vote needs (an exile counts every player, an execution the living). For the Storyteller, as
	 * it is; for a player, by what the town knows (the night's deaths come out at dawn).
	 */
	default int threshold() {
		return 0;
	}

	/** The script's characters (or every known one), plus every Fabled and Loric. */
	default List<Character> characters() {
		return List.of();
	}

	/** The script's name; null without one. */
	default String script() {
		return null;
	}

	/** The Fabled and Loric in play. Public. */
	default List<Character> fabled() {
		return List.of();
	}

	/** The order the script's characters wake in, on the first night and the others; null outside a game. */
	default NightOrder nightOrder() {
		return null;
	}

	/** The seat marked for execution today, or null. */
	default Integer aboutToDie() {
		return null;
	}

	/** The table the game is played at (its look in the grimoire); null outside a game. */
	default String table() {
		return null;
	}

	/** The open vote, or null. */
	default Vote vote() {
		return null;
	}

	/** Players pointing at players, as they see it; or null. */
	default Pointing pointing() {
		return null;
	}

	/** Whether anyone in the circle is still being shown something in the square: what would run ahead of it waits. */
	default boolean showOn() {
		return false;
	}

	/** Whether {@link #aboutToDie} is the Storyteller's alone to know until dusk. */
	default boolean markIsSecret() {
		return false;
	}

	/** The number above each voter the clock counted (seat to number): the vote being counted, or the last one. */
	default Map<Integer, Integer> voteCounts() {
		return Map.of();
	}

	/** The part of the day and its time left; null outside the day. */
	default DayTimer dayTimer() {
		return null;
	}

	/** What the HUD shows them; null outside a game. */
	default Hud hud() {
		return null;
	}

	/**
	 * In the lobby: whether they follow the game as someone watching it. For a player: whether they are in a show, now or
	 * soon (in its audience, or the one it is about).
	 */
	default boolean watching() {
		return false;
	}

	/** The seat they follow, or null. */
	default Integer following() {
		return null;
	}

	// ------------------------------------------------------------ outside the game

	/** Whether they may start a game. */
	default boolean canHost() {
		return false;
	}

	/** The running game as everyone may know it; null when none is. */
	default RunningGame game() {
		return null;
	}

	/** The server's settings, as the settings file has them; for whoever may start a game or runs one, else null. */
	default JsonObject settings() {
		return null;
	}

	/** The ways an execution can be shown, for the settings screen. */
	default List<Style> executionStyles() {
		return List.of();
	}

	/** The ways a night death can be shown, for the settings screen. */
	default List<Style> nightDeathStyles() {
		return List.of();
	}

	// ------------------------------------------------------------ the Storyteller's

	/** The tables the game can be played at. */
	default List<String> tables() {
		return List.of();
	}

	/** The public places with a door of their own (a graveyard, a church...). */
	default List<String> places() {
		return List.of();
	}

	/** What is placed in the world, for the Town screen; null if not the Storyteller's. */
	default Town town() {
		return null;
	}

	/** The scripts a game can be played with. */
	default List<ScriptChoice> scripts() {
		return List.of();
	}

	/** The Demon's bluffs. */
	default List<Character> bluffs() {
		return List.of();
	}

	/**
	 * The ids of the characters in play, for the bluffs and the token picker: those the players have or believe they have,
	 * those a token says they really are (the Drunk's), and those that are nobody's (Lil' Monsta).
	 */
	default Set<String> inPlay() {
		return Set.of();
	}

	/** In setup: the characters that change how many of each type a game has (character id to Outsiders added). */
	default Map<String, Integer> setupChanges() {
		return Map.of();
	}

	/** Last night's deaths, by name: by day, for the "Show night deaths" button. */
	default List<String> nightDeaths() {
		return List.of();
	}

	/** Last night's revivals, by name. */
	default List<String> nightRevivals() {
		return List.of();
	}

	/** Whether last night's deaths and revivals have been shown. */
	default boolean nightDeathsShown() {
		return false;
	}

	/** Tonight's order, step by step: at night only. */
	default List<SheetStep> nightSheet() {
		return List.of();
	}

	/** What the mod suggests the Storyteller does now. */
	default List<Suggestion> suggestions() {
		return List.of();
	}

	/** The information worked out for players, waiting for the Storyteller to give it: none for a player whose choice is open again. */
	default List<PendingInfo> pendingInfo() {
		return List.of();
	}

	/** The ability prompt the Storyteller has open, or null. */
	default Prompt prompt() {
		return null;
	}

	/** A rule warning waiting for the Storyteller's answer, or null. */
	default Warning warning() {
		return null;
	}

	/** A win the mod sees, waiting for the Storyteller to confirm it, or null. */
	default Result pendingWin() {
		return null;
	}

	/** Who won, once the game is over; a player has it once they have seen it. */
	default Result result() {
		return null;
	}

	/** What the evil players learn of each other; null if not the Storyteller's. */
	default EvilInfo evilInfo() {
		return null;
	}

	/** In an empty circle: how many of the last game's players could be seated again, as they sat; else null. */
	default Integer lastCircle() {
		return null;
	}

	/** Whether Simple Voice Chat is there to talk through. */
	default boolean voice() {
		return false;
	}

	// ------------------------------------------------------------ a player's

	/** Their seat; -1 if they have none. */
	default int seatId() {
		return -1;
	}

	/** The Storyteller's name, for a player; null otherwise. */
	default String storyteller() {
		return null;
	}

	/** The Storyteller's Minecraft UUID, for their face in a player's grimoire; null otherwise. */
	default String storytellerId() {
		return null;
	}

	/** A player's own character and alignment, as they have been told them; null if not a player. */
	default Me me() {
		return null;
	}

	/** The reminder tokens on the table for everyone to see. */
	default List<Token> publicTokens() {
		return List.of();
	}

	/** A player's guesses at who is what, by seat. */
	default Map<Integer, Guess> guesses() {
		return Map.of();
	}

	/** A player's notes on the seats. */
	default List<Note> notes() {
		return List.of();
	}

	/** A player's three bluff places; an empty place is null. */
	default List<Character> myBluffs() {
		return List.of();
	}

	/** Tonight's messages from the Storyteller, and what the player answered, oldest first. */
	default List<NightMessage> nightMessages() {
		return List.of();
	}

	/** What only this player's character can answer with, now: words of its own. */
	default List<String> ownAnswers() {
		return List.of();
	}

	/** A player's latest messages. */
	default List<String> inbox() {
		return List.of();
	}

	/** The eyes of a player who may open them at night; null for everyone else, and by day. */
	default OwnEyes eyes() {
		return null;
	}

	/** What this player has noticed tonight of whose eyes are open, in the words they were told it in. */
	default List<String> noticed() {
		return List.of();
	}

	// ============================================================ the states

	enum Role {
		NONE,
		STORYTELLER,
		PLAYER
	}

	/**
	 * Someone outside the game: whether a game is running, who runs it and how far along it is (all public), who sits
	 * where, whether they are watching, and whether they may start one.
	 */
	record Lobby(boolean canHost, boolean watching, JsonObject settings, List<Style> executionStyles,
	             List<Style> nightDeathStyles, RunningGame game, List<PublicSeat> seats, Integer following, Hud hud)
		implements Snapshot {
		public Lobby {
			executionStyles = copy(executionStyles);
			nightDeathStyles = copy(nightDeathStyles);
			seats = copy(seats);
			settings = settings == null ? null : settings.deepCopy();
		}

		@Override
		public Role role() {
			return Role.NONE;
		}
	}

	/** A player: only what they may know, and their own notes. */
	record Player(Phase phase, int day, int night, int threshold, List<Character> characters, String script,
	              List<Character> fabled, NightOrder nightOrder, Integer aboutToDie, String table, int seatId,
	              String storyteller, String storytellerId, Me me, List<PublicSeat> seats, List<Token> publicTokens,
	              Map<Integer, Guess> guesses, List<Note> notes, List<Character> myBluffs, Vote vote,
	              Map<Integer, Integer> voteCounts, DayTimer dayTimer, List<NightMessage> nightMessages,
	              List<String> ownAnswers, List<String> inbox, Result result, Hud hud, boolean watching, Pointing pointing, OwnEyes eyes,
	              List<String> noticed)
		implements Snapshot {
		public Player {
			characters = copy(characters);
			fabled = copy(fabled);
			seats = copy(seats);
			publicTokens = copy(publicTokens);
			guesses = copy(guesses);
			notes = copy(notes);
			myBluffs = copy(myBluffs);
			voteCounts = copy(voteCounts);
			nightMessages = copy(nightMessages);
			ownAnswers = copy(ownAnswers);
			inbox = copy(inbox);
			noticed = copy(noticed);
		}

		@Override
		public Role role() {
			return Role.PLAYER;
		}
	}

	/**
	 * The Storyteller: everything, and the mod's help in running the game.
	 *
	 * @param theDemon the seat of the living Demon, where there is exactly one; else null
	 */
	record Storyteller(Phase phase, int day, int night, int threshold, List<Character> characters, String script,
	                   List<Character> fabled, NightOrder nightOrder, Integer aboutToDie, String table,
	                   List<String> tables, List<String> places, Town town, List<ScriptChoice> scripts,
	                   List<StorytellerSeat> seats, List<Character> bluffs, Set<String> inPlay,
	                   Map<String, Integer> setupChanges, Vote vote, JsonObject settings, List<Style> executionStyles,
	                   List<Style> nightDeathStyles, Map<Integer, Integer> voteCounts, DayTimer dayTimer,
	                   List<String> nightDeaths, List<String> nightRevivals, boolean nightDeathsShown,
	                   List<SheetStep> nightSheet, List<Suggestion> suggestions, List<PendingInfo> pendingInfo,
	                   Prompt prompt, Warning warning, Result pendingWin, Result result, EvilInfo evilInfo,
	                   Integer following, Integer lastCircle, Hud hud, boolean voice, Pointing pointing, boolean showOn,
	                   boolean markIsSecret, Integer theDemon) implements Snapshot {
		public Storyteller {
			characters = copy(characters);
			fabled = copy(fabled);
			tables = copy(tables);
			places = copy(places);
			scripts = copy(scripts);
			seats = copy(seats);
			bluffs = copy(bluffs);
			inPlay = copy(inPlay);
			setupChanges = copy(setupChanges);
			settings = settings == null ? null : settings.deepCopy();
			executionStyles = copy(executionStyles);
			nightDeathStyles = copy(nightDeathStyles);
			voteCounts = copy(voteCounts);
			nightDeaths = copy(nightDeaths);
			nightRevivals = copy(nightRevivals);
			nightSheet = copy(nightSheet);
			suggestions = copy(suggestions);
			pendingInfo = copy(pendingInfo);
		}

		@Override
		public Role role() {
			return Role.STORYTELLER;
		}
	}

	/**
	 * A copy of the Grimoire, as a player whose character looks at it (the Spy, the Widow) is sent it: every seat with
	 * its character, alignment and reminder tokens, and the Demon's bluffs, as they were then, with what the Storyteller
	 * changed in them. Nothing of the Storyteller's own work (prompts, suggestions, messages) is in it. The script's
	 * characters and the night order come empty: whoever looks at it has them, and {@link #seenWith} puts them in.
	 */
	record GrimoireCopy(Phase phase, int day, int night, List<Character> characters, String script,
	                    List<Character> fabled, NightOrder nightOrder, String table, List<GrimoireSeat> seats,
	                    List<Character> bluffs) implements Snapshot {
		public GrimoireCopy {
			characters = copy(characters);
			fabled = copy(fabled);
			seats = copy(seats);
			bluffs = copy(bluffs);
		}

		/** It is drawn as the Storyteller's grimoire is. */
		@Override
		public Role role() {
			return Role.STORYTELLER;
		}

		/** This copy with what whoever looks at it has already: the script's characters and the order they wake in. */
		public GrimoireCopy seenWith(Snapshot own) {
			return new GrimoireCopy(phase, day, night, own.characters(), script, fabled, own.nightOrder(), table, seats, bluffs);
		}

		public GrimoireCopy withSeats(List<GrimoireSeat> changed) {
			return new GrimoireCopy(phase, day, night, characters, script, fabled, nightOrder, table, changed, bluffs);
		}

		public GrimoireCopy withBluffs(List<Character> changed) {
			return new GrimoireCopy(phase, day, night, characters, script, fabled, nightOrder, table, seats, changed);
		}
	}

	// ============================================================ seats

	/**
	 * A seat as a state has it. Everyone knows who sits where and whether they look alive; the Grimoire adds their
	 * character, alignment and tokens, and the Storyteller's grimoire what only the Storyteller works with. A part a
	 * seat doesn't have reads as nothing.
	 */
	sealed interface Seat permits PublicSeat, GrimoireSeat, StorytellerSeat {
		int id();

		String name();

		/** Whether they are alive: as the town knows it (the night's deaths come out at dawn), or, in the Grimoire, as it is. */
		boolean alive();

		/** Whether they still have their ghost vote; as {@link #alive}. */
		boolean ghost();

		boolean connected();

		/** A Traveller's character (public), or null. */
		String traveller();

		/** A Traveller the town has exiled. */
		default boolean exiled() {
			return false;
		}

		/** The player's Minecraft UUID, for their face; an empty seat has an id of its own here. */
		String uuid();

		/** A seat nobody sits in yet: anyone may take it. */
		boolean empty();

		/** After the game: their character, once the Storyteller has shown it to everyone; else null. */
		default Revealed revealed() {
			return null;
		}

		/** Their character; null before one is dealt, and in a seat that isn't the Grimoire's. */
		default Character character() {
			return null;
		}

		/** The character they believe they are, where it isn't the one they have (the Drunk); else null. */
		default Character believes() {
			return null;
		}

		/** Their alignment, or null. */
		default Team team() {
			return null;
		}

		/** What they think their alignment is: it lags behind when the Storyteller changed it and hasn't told them. */
		default Team thinksTeam() {
			return null;
		}

		/** The alignment they may be told they have: theirs, but not an evil Marionette's, who isn't to know who they are. */
		default Team sideToTell() {
			return null;
		}

		/** Whether their hand is up to speak. */
		default boolean hand() {
			return false;
		}

		/** The reminder tokens beside them. */
		default List<Token> tokens() {
			return List.of();
		}

		/** Whether the Storyteller has them awake. */
		default boolean awake() {
			return false;
		}

		/** Tonight's messages to and from them, oldest first. */
		default List<NightMessage> exchange() {
			return List.of();
		}

		/** After the game: whether the Storyteller has shown everyone their character yet. */
		default boolean shownToAll() {
			return false;
		}

		/** ...or is about to: its reveal has begun, and its token turns over in a moment. */
		default boolean revealing() {
			return false;
		}

		/** Whether their character looks at the Grimoire (the Spy, the Widow) and can be sent a copy of it now. */
		default boolean seesGrimoire() {
			return false;
		}

		/**
		 * What may change what they are told tonight, in a few words each: poisoned, drunk; and for someone who looks at the
		 * Grimoire, whoever keeps them from seeing all of it.
		 */
		default List<String> caveats() {
			return List.of();
		}

		/** The cards a script gives their character alone, that can be shown now, with nothing on them. */
		default List<NightCard> specialCards() {
			return List.of();
		}

		/** The signs only their character is shown, in words: the Shugenja's "Clockwise". */
		default List<String> ownSigns() {
			return List.of();
		}

		/** Whether their home has a spot set. */
		default boolean home() {
			return false;
		}

		/** Whether their home has a door set. */
		default boolean door() {
			return false;
		}

		/** The home or public place they are inside, or null. */
		default String inside() {
			return null;
		}

		/** Whether that place is private now (a home at night, a public place by day). */
		default boolean isPrivate() {
			return false;
		}

		/** How far open their eyes are at night, for whoever may open them; null for everyone else. */
		default Eyes eyes() {
			return null;
		}
	}

	/** A seat as everyone knows it. */
	record PublicSeat(int id, String name, boolean alive, boolean ghost, boolean connected, String traveller,
	                  String uuid, boolean empty, Revealed revealed) implements Seat {
	}

	/** A seat as the Grimoire has it: who sits there, their character and alignment, and their reminder tokens. */
	record GrimoireSeat(int id, String name, boolean alive, boolean ghost, boolean connected, String traveller,
	                    String uuid, boolean empty, @SerializedName("char") Character character, Character believes,
	                    Team team, List<Token> tokens) implements Seat {
		public GrimoireSeat {
			tokens = copy(tokens);
		}

		/** The same seat with another character on it, and that side. */
		public GrimoireSeat withCharacter(Character another, Character believed, Team side) {
			return new GrimoireSeat(id, name, alive, ghost, connected, traveller, uuid, empty, another, believed, side, tokens);
		}

		public GrimoireSeat withTokens(List<Token> others) {
			return new GrimoireSeat(id, name, alive, ghost, connected, traveller, uuid, empty, character, believes, team, others);
		}
	}

	/** A seat in the Storyteller's grimoire: the Grimoire's, and what only the Storyteller works with. */
	record StorytellerSeat(int id, String name, boolean alive, boolean ghost, boolean connected, String traveller,
	                       boolean exiled, String uuid, boolean empty, @SerializedName("char") Character character, Character believes,
	                       Team team, Team thinksTeam, Team sideToTell, boolean hand, List<Token> tokens, boolean awake,
	                       List<NightMessage> exchange, boolean shownToAll, boolean revealing, boolean seesGrimoire,
	                       List<String> caveats, List<NightCard> specialCards, List<String> ownSigns, boolean home, boolean door, String inside,
	                       @SerializedName("private") boolean isPrivate, Eyes eyes) implements Seat {
		public StorytellerSeat {
			tokens = copy(tokens);
			exchange = copy(exchange);
			caveats = copy(caveats);
			specialCards = copy(specialCards);
			ownSigns = copy(ownSigns);
		}
	}

	/**
	 * A character shown to everyone after the game, with its alignment and the reminder tokens beside it.
	 *
	 * @param held the character they held, where they were really another (the Drunk's Chef); else null
	 */
	record Revealed(@SerializedName("char") Character character, Character held, Team team, List<String> tokens) {
		public Revealed {
			tokens = copy(tokens);
		}
	}

	// ============================================================ parts

	/**
	 * A character: what its token, the character sheet and its almanac line show.
	 *
	 * @param reminders its reminder tokens, then its global ones
	 */
	record Character(String id, String name, CharacterType type, String ability, List<String> reminders,
	                 List<SpecialFeature> specials) implements Featured {
		public Character {
			reminders = copy(reminders);
			specials = copy(specials);
		}
	}

	/** A reminder token, and the character it belongs to ("" for a custom one). */
	record Token(int id, String label, int seat, @SerializedName("public") boolean isPublic, String source) {
	}

	/** The night tabs: the order the script's characters wake in. */
	record NightOrder(List<NightOrderEntry> first, List<NightOrderEntry> other) {
		public NightOrder {
			first = copy(first);
			other = copy(other);
		}
	}

	/**
	 * A line of the night order: a character that wakes (in play or not), or a marker (dusk, the Minion and Demon
	 * info, dawn). A marker has no id or type.
	 */
	record NightOrderEntry(NightStep.Kind kind, String id, String name, CharacterType type, String reminder) {
	}

	/**
	 * A step of tonight's order, in the night helper.
	 *
	 * @param seat    the seat that wakes, or -1 for a step with no player
	 * @param wakes   whether they wake tonight; if not, {@code why} says why (greyed in the grimoire)
	 * @param key     the step, as the Storyteller's clicks name it
	 * @param done    whether the Storyteller has done it tonight
	 * @param current whether the night helper is on it
	 * @param grimoire whether the player wakes to look at the Grimoire
	 * @param caveats for Minion and Demon info, and where the Minions choose together (Lil' Monsta's), what is out of the
	 *                ordinary in it, in a few words each
	 * @param chosen  whether what the Minions choose together has been chosen tonight, by them or for them
	 */
	record SheetStep(NightStep.Kind kind, String label, int seat, boolean dead, String reminder, boolean wakes,
	                 String why, String key, boolean done, boolean current, boolean grimoire, List<String> caveats, boolean chosen) {
		public SheetStep {
			caveats = copy(caveats);
		}
	}

	/**
	 * What the Storyteller sent a player in one go, or the player answered: its cards in order.
	 *
	 * @param id       its number among this player's messages, higher for each new one; 0 for one that isn't sent yet. (Not
	 *                 the game's: from that a player could tell how many the others have had.)
	 * @param night    the night it was sent in; 0 for by day
	 * @param grimoire the copy of the Grimoire that goes with its card "The Grimoire"; null where that isn't one of them
	 */
	record NightMessage(int id, int night, From from, List<NightCard> cards, GrimoireCopy grimoire) {
		public NightMessage {
			cards = copy(cards);
		}

		/** One the Storyteller is to send: these cards, and the copy of the Grimoire that goes with them, or null. */
		public static NightMessage unsent(List<NightCard> cards, GrimoireCopy grimoire) {
			return new NightMessage(0, 0, From.STORYTELLER, cards, grimoire);
		}

		public boolean has(InfoCard card) {
			return cards.stream().anyMatch(on -> on.is(card));
		}

		public enum From {
			PLAYER,
			STORYTELLER
		}

		/** All of it in words, as the chat says it: "This is the Demon: Kat. The other Minions: Bo, Lily". */
		public String words() {
			return sentences(cards.stream().map(NightCard::words).toList());
		}

		/** What a short notice of it says first: its first card, or the first thing on it where there is none. */
		public String title() {
			NightCard first = cards.getFirst();
			return first.title().isEmpty() ? first.items().getFirst().label() : first.title();
		}

		/** The rest of what a short notice of it says. */
		public String detail() {
			NightCard first = cards.getFirst();
			List<Shown> on = first.title().isEmpty() ? first.items().subList(1, first.items().size()) : first.items();
			List<String> rest = new ArrayList<>(List.of(NightCard.labels(on)));
			cards.stream().skip(1).map(NightCard::words).forEach(rest::add);
			return sentences(rest);
		}

		private static String sentences(List<String> parts) {
			return parts.stream().filter(part -> !part.isEmpty()).reduce((said, next) -> said + (said.endsWith("?") ? " " : ". ") + next).orElse("");
		}
	}

	/**
	 * A card of a message, with what is on it in order.
	 *
	 * @param card  the card's id: "" for what goes with no card (a nod, a number, a few words)
	 * @param title what the card says
	 */
	record NightCard(String card, String title, List<Shown> items) {
		public NightCard {
			items = copy(items);
		}

		public static NightCard of(InfoCard card, List<Shown> items) {
			return new NightCard(card.id(), card.title(), items);
		}

		/** What goes with no card. */
		public static NightCard loose(List<Shown> items) {
			return new NightCard("", "", items);
		}

		/** The same card with these on it. */
		public NightCard with(List<Shown> others) {
			return new NightCard(card, title, others);
		}

		public boolean is(InfoCard which) {
			return card.equals(which.id());
		}

		/** How much of a message it is: the card and each thing on it counted. */
		public int pieces() {
			return 1 + items.size();
		}

		/** The card in words: "You are: Good, Empath". */
		public String words() {
			String on = labels(items);
			return title.isEmpty() ? on : on.isEmpty() ? title : title + ": " + on;
		}

		private static String labels(List<Shown> items) {
			return items.stream().map(Shown::label).collect(Collectors.joining(", "));
		}
	}

	/** One thing on a night card as it is shown: what it is, its value (a seat id, a character id, the word) and how it reads. */
	record Shown(PieceKind kind, String value, String label) {
		/** Words read no longer than this on a card and in the chat. */
		public static final int WORD_LIMIT = 80;

		public static Shown player(Seat seat) {
			return player(seat.id(), seat.name());
		}

		public static Shown player(int seat, String name) {
			return new Shown(PieceKind.PLAYER, String.valueOf(seat), name);
		}

		public static Shown character(Character character) {
			return character(character.id(), character.name());
		}

		public static Shown character(String id, String name) {
			return new Shown(PieceKind.CHARACTER, id, name);
		}

		/** Words: kept whole, and cut short where they are read. */
		public static Shown word(String words) {
			return new Shown(PieceKind.WORD, words, words.length() > WORD_LIMIT ? words.substring(0, WORD_LIMIT) : words);
		}

		/** A side: "Good" or "Evil". */
		public static Shown side(Team team) {
			return word(team == Team.GOOD ? "Good" : "Evil");
		}
	}

	/** What the evil players learn of each other: at Minion info the Minions, at Demon info the Demons. */
	record EvilInfo(Told minions, Told demons) {
		/** What is given at this step of the night: to nobody, at any other. */
		public Told at(NightStep.Kind step) {
			return switch (step) {
				case MINION_INFO -> minions;
				case DEMON_INFO -> demons;
				case CHARACTER, DUSK, DAWN -> new Told(List.of(), List.of());
			};
		}
	}

	/**
	 * Who is told, by seat, and the cards they are shown. On the card of the other Minions are all of them: each Minion is
	 * shown it without themself.
	 */
	record Told(List<Integer> seats, List<NightCard> cards) {
		public Told {
			seats = copy(seats);
			cards = copy(cards);
		}

		/** What is on this card of theirs; nothing where they aren't shown it. */
		public List<Shown> on(InfoCard card) {
			return cards.stream().filter(shown -> shown.is(card)).findFirst().map(NightCard::items).orElse(List.of());
		}
	}

	/**
	 * The open vote: who nominated whom, raised hands, the hands the clock has locked in and what they came to, and the
	 * clock, so screens can draw its hand. For a player, their own hand too.
	 *
	 * @param secret   whether only the Storyteller sees the hands and the count: a player's has none of them, but their own
	 * @param hiddenBy for the Storyteller, while they may switch that: the character that has votes be secret, "" when none
	 *                 at work does; else null
	 */
	record Vote(Nomination.Kind kind, int nominator, int nominee, List<Integer> hands, List<Integer> locked, int counted,
	            Clock clock, boolean myHand, boolean canVote, boolean myVoteLocked, boolean secret, String hiddenBy) {
		public Vote {
			hands = copy(hands);
			locked = copy(locked);
		}
	}

	/**
	 * The voting clock.
	 *
	 * @param countdown the ticks left before the hand starts moving
	 * @param from      the voter the hand moves from, as an index into {@code order}
	 * @param to        the voter it moves to (or stopped at); -1 during the countdown
	 * @param ticks     the ticks from one voter to the next, pause included
	 * @param move      the ticks of that the hand moves for
	 * @param order     the seats in the order the hand reaches them
	 */
	record Clock(int countdown, int from, int to, int ticks, int move, List<Integer> order) {
		public Clock {
			order = copy(order);
		}
	}

	/**
	 * The part of the day, and its seconds left.
	 *
	 * @param seconds -1 for no limit
	 * @param still   whether they stand still now: while everyone watches an execution, or points
	 */
	record DayTimer(Part part, int seconds, boolean still) {
		public enum Part {
			DISCUSSION,
			NOMINATIONS,
			/** The day's execution has taken place, and something is still to come of it. */
			AFTERWARDS
		}
	}

	/** The HUD: whether it shows, its night row and timer, and in setup how many of each type the circle needs. */
	record Hud(boolean shown, boolean night, boolean timer, List<Integer> count) {
		public Hud {
			count = copy(count);
		}
	}

	/**
	 * Who won, and why.
	 *
	 * @param reason    for the Storyteller; "" in a player's grimoire
	 * @param announced whether the Storyteller has shown it: until they do, only they know it
	 */
	record Result(Team team, String reason, boolean announced) {
	}

	/** A player's own character (null until the game starts) and alignment, as they have been told them. */
	record Me(@SerializedName("char") Character character, Team team) {
	}

	/** A player's guess at who someone is: their character, and their side where a copy of the Grimoire told it (else null). */
	record Guess(@SerializedName("char") Character character, Team team) {
	}

	/** A player's note on a seat. */
	record Note(int id, int seat, String label, String source) {
	}

	/** The running game, as anyone may know it. */
	record RunningGame(String storyteller, boolean storytellerOnline, Phase phase, int day, int night, int players,
	                   String script) {
	}

	/** A way of showing an execution or a night death. */
	record Style(String id, String label, String description) {
	}

	/** A script a game can be played with. */
	record ScriptChoice(String key, String name) {
	}

	/**
	 * Something the mod suggests the Storyteller does.
	 *
	 * @param ends   whether it ends the game: it is never the space bar's then, but takes a click
	 * @param toCome for what is still to come of the day's execution; null for what is only applied
	 */
	record Suggestion(int id, String text, boolean ends, ToCome toCome) {
	}

	/**
	 * Something that is still to come of the day's execution: the day goes on until then, and there is a button for it under
	 * the table too.
	 *
	 * @param button the words of its button
	 * @param picks  whom the Storyteller picks for it first; null where nobody is to be picked
	 */
	record ToCome(String button, Picks picks) {
	}

	/**
	 * Players the Storyteller picks for a suggestion before they apply it: who lives through an explosion.
	 *
	 * @param count  how many it is for, not counting Travellers; 0: nobody has to be picked
	 * @param among  whom it is about, by seat: everyone who is alive
	 * @param picked who is picked to begin with
	 * @param spared what would stand in the way of a death, by seat
	 */
	record Picks(int count, List<Integer> among, List<Integer> picked, Map<Integer, String> spared) {
		public Picks {
			among = copy(among);
			picked = copy(picked);
			spared = copy(spared);
		}
	}

	/**
	 * Players pointing at players, as whoever this is for sees it.
	 *
	 * @param title     what they are asked, or what has come of it
	 * @param line      what to do, or how many point at whom
	 * @param countdown the seconds left before it is frozen; 0 while none are counted
	 * @param frozen    whether nobody can change their mind any more
	 * @param mine      whether they are one of those who point
	 * @param among     whom may be pointed at, by seat
	 * @param fingers   whom each points at, by seat
	 * @param outcome   for the Storyteller, what comes of it; null for nothing
	 */
	record Pointing(String title, String line, int countdown, boolean frozen, boolean mine, List<Integer> among, Map<Integer, Integer> fingers,
	                Outcome outcome) {
		public Pointing {
			among = copy(among);
			fingers = copy(fingers);
		}
	}

	/**
	 * The eyes of a player whose character may open them at night (the Wraith).
	 *
	 * @param may whether they may be open now: not while the ability doesn't work
	 */
	record OwnEyes(Eyes how, boolean may) {
	}

	/** What comes of a pointing: a suggestion to apply, the words of the button that does, and whether that ends the game. */
	record Outcome(int suggestion, String button, boolean ends) {
	}

	/**
	 * Information worked out for a player, waiting for the Storyteller to give it.
	 *
	 * @param brief the answer in a few words (a number, yes or no, names)
	 * @param parts the answer piece by piece, as it goes on a night card
	 */
	record PendingInfo(int seat, String text, String brief, List<Shown> parts, List<String> caveats) {
		public PendingInfo {
			parts = copy(parts);
			caveats = copy(caveats);
		}
	}

	/**
	 * An ability prompt the Storyteller has open.
	 *
	 * @param automatic  whether the mod runs the ability; false for a character the Storyteller runs by hand
	 * @param characters how many characters are chosen as well as the players (0 or 1)
	 * @param ask        whether the choice is asked of the player; false where the Storyteller enters it themself
	 * @param yesOrNo    whether it is a yes or a no: the player themself for a yes, nobody for a no
	 */
	record Prompt(int seat, String label, String instruction, int min, int max, boolean allowSelf, boolean automatic,
	              int characters, boolean ask, List<String> warnings, boolean yesOrNo) {
		public Prompt {
			warnings = copy(warnings);
		}

		/** Whether there is anything to choose: players, or a character. */
		public boolean needsChoice() {
			return max > 0 || characters > 0;
		}
	}

	/** A rule warning, waiting for the Storyteller to go ahead anyway or not. */
	record Warning(int id, List<String> lines) {
		public Warning {
			lines = copy(lines);
		}
	}

	/**
	 * What is placed in the world, for the Town screen: the circle, each seat's own place, home spot and door (by the
	 * seat's number), and the public places.
	 */
	record Town(boolean placed, String dimension, Spot centre, List<TownRow> seats, List<Place> places) {
		public Town {
			seats = copy(seats);
			places = copy(places);
		}
	}

	/** A seat's number in the town: its place in the circle, home spot and door, each null until set. */
	record TownRow(Spot seat, Home home, Door door) {
	}

	/** A block position, as "x y z". */
	record Spot(String at) {
	}

	/** A home spot, and (where it keeps one) the way its player looks on arriving, in a word; else null. */
	record Home(String at, String looks) {
	}

	/** A door: where it is, what it leads into, and how many blocks wide it is. */
	record Door(String at, String inside, int width) {
	}

	/** A public place with a door of its own. */
	record Place(String at, String inside, int width, String name) {
	}

	// ============================================================ copies

	private static <T> List<T> copy(List<T> list) {
		return list == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(list));
	}

	private static <T> Set<T> copy(Set<T> set) {
		return set == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(set));
	}

	private static <K, V> Map<K, V> copy(Map<K, V> map) {
		return map == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(map));
	}
}
