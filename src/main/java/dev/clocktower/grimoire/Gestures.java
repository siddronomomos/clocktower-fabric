package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.Bag;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenWords;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the clicks and keys in a grimoire may do, decided from the state it is drawn from, whose grimoire it is and what
 * it holds: what a left click on a seat does with what its tooltip says and what it shows the mouse, also where the
 * grimoire is there to choose a player in, or a copy being made; what the menus on a player offer; what is on each line of
 * a night's order, with its menu; and what the Storyteller's keys do, with their rows in the cog's menu and their buttons
 * under the table. (While players point at each other: {@link PointingGestures}.)
 */
public final class Gestures {
	/** The last line of the Storyteller's tooltip on a seat. */
	private static final String REST = "Right-click: everything else. Middle-click: follow";
	/** A player's line for the faint purple token by a seat. */
	private static final String ADD_TOKEN = "The purple token beside it: add a reminder token";

	private Gestures() {
	}

	/**
	 * What a grimoire holds that a click on a seat reads.
	 *
	 * @param pickedUp the player picked up; null if none
	 * @param exileBy  the player whose exile call is being made, while the Storyteller is to click the Traveller; null
	 *                 if none
	 * @param picks    the players clicked for the open prompt, or for the suggestion that asks for players, in the order they
	 *                 were clicked
	 */
	public record Held(Integer pickedUp, Integer exileBy, List<Integer> picks) {
		public Held {
			picks = List.copyOf(picks);
		}
	}

	/** What a gesture does: a left click on a seat, one of the Storyteller's keys, or an entry of a menu. */
	public sealed interface Does {
		/** Sends it to the game. */
		record Send(Action action) implements Does {
		}

		/** Sends it to the game, and the player picked up is put down. */
		record SendAndPutDown(Action action) implements Does {
		}

		/** The player calls for an exile: the next click is on the Traveller they call. */
		record CallForExile(int seat) implements Does {
		}

		/** Sends that call, and the exile call being made is over. */
		record SendExileCall(Action.CallForExile action) implements Does {
		}

		/** The players clicked for the open prompt, or for the suggestion that asks for players, become these. */
		record Picks(List<Integer> seats) implements Does {
			public Picks {
				seats = List.copyOf(seats);
			}
		}

		/** Picks the player up, with their short menu. */
		record PickUp(int seat) implements Does {
		}

		/** Puts the player picked up down. */
		record PutDown() implements Does {
		}

		record Nothing() implements Does {
		}

		/** Seats mode on, or off. */
		record SeatsMode() implements Does {
		}

		record Edition() implements Does {
		}

		/**
		 * The town screen: the circle, each seat's place, home spot and door, and the public places, all in one screen
		 * and kept with the world.
		 */
		record Town() implements Does {
		}

		/** The picker of a Fabled or Loric to add. */
		record AddNpc() implements Does {
		}

		record Characters() implements Does {
		}

		/** The day's timer, to set. */
		record Timer() implements Does {
		}

		record Settings() implements Does {
		}

		/** Opens that sheet of the right edge ("characters", "first" or "other"), or closes it if it is open. */
		record Sheet(String id) implements Does {
		}

		/** A picker first: the Storyteller's, how the player died; a player's, what they guess the player is. */
		record Ask(int seat) implements Does {
		}

		/** The picker of a character to give the seat. */
		record ChangeCharacter(int seat) implements Does {
		}

		/** Asks who takes the empty seat. */
		record SeatSomeone(int seat) implements Does {
		}

		/** Asks who takes the player's seat. */
		record Substitute(int seat) implements Does {
		}

		/** The message to put together for the player. */
		record Message(int seat) implements Does {
		}

		/** The copy of the Grimoire to send the player, to change first. */
		record ShowGrimoire(int seat) implements Does {
		}

		/** The seat's character is taken off, in a copy of the Grimoire. */
		record TakeCharacterOff(int seat) implements Does {
		}

		/** The seat is turned to the other side, in a copy of the Grimoire. */
		record TurnSide(int seat) implements Does {
		}

		/** The reminder token is taken off, in a copy of the Grimoire. */
		record TakeTokenOff(int token) implements Does {
		}

		/** A private message to the player, to write. */
		record Tell(int seat) implements Does {
		}

		/** Asks who joins the player's voice group. */
		record LetIntoGroup(int seat) implements Does {
		}

		/** The picker of a reminder token to put beside the player. */
		record AddToken(int seat) implements Does {
		}

		/** The two players this character has everyone choose between (the Fiddler's contest), to click. */
		record ChooseTwo(String character) implements Does {
		}

		/** The player who babysits a Demon that is nobody's (Lil' Monsta), to click: its token goes beside them. */
		record ChooseBabysitter() implements Does {
		}
	}

	/** What a seat shows the mouse: the shroud or the vote token faintly where a click puts it, or a pointing hand. */
	public enum Offer {
		NONE, SHROUD, VOTE_TOKEN, HAND
	}

	/**
	 * A left click on a seat, the lines that end its tooltip, and what it shows the mouse.
	 *
	 * @param hints what the mouse buttons do there, as the tooltip's last lines; empty where nothing is said
	 * @param offer the hand wherever the mouse is; the shroud and the vote token only for the mouse there
	 */
	public record SeatClick(Does does, List<String> hints, Offer offer) {
		public static final SeatClick NOTHING = new SeatClick(new Does.Nothing(), List.of(), Offer.NONE);

		public SeatClick {
			hints = List.copyOf(hints);
		}
	}

	/**
	 * What a left click on this seat does in a viewer's grimoire drawn from this state, with what the grimoire holds:
	 * nothing in a copy of the Grimoire.
	 *
	 * @param viewer    whose grimoire it is, and so whose rules the click follows: the Storyteller's, a player's or an
	 *                  onlooker's
	 * @param top       whether the mouse is on the top quarter of the token, where the shroud goes
	 * @param voteToken whether it is on the vote token's place in the middle of the shroud
	 * @param shift     whether Shift is held; only the click reads it (the tooltip's words and what the seat shows are the
	 *                  same either way)
	 */
	public static SeatClick seatClick(Snapshot state, Snapshot.Role viewer, Snapshot.Seat seat, Held held, boolean top,
		boolean voteToken, boolean shift) {
		return isACopy(state) ? SeatClick.NOTHING : switch (viewer) {
			case NONE -> onlooker(state, seat);
			case PLAYER -> player(state, seat);
			case STORYTELLER -> storyteller(state, seat, held, top, voteToken, shift);
		};
	}

	/**
	 * A left click on a seat of a grimoire that is there to choose players in (whom a card is about, who gets a message),
	 * and for nothing else: any player, whoever they are; nobody in an empty seat.
	 *
	 * @param picked the players picked, in the order they were
	 */
	public static SeatClick choosing(Snapshot.Seat seat, List<Integer> picked) {
		if (seat.empty()) {
			return SeatClick.NOTHING;
		}
		List<Integer> picks = new ArrayList<>(picked);
		boolean out = picks.remove(Integer.valueOf(seat.id()));
		if (!out) {
			picks.add(seat.id());
		}
		return new SeatClick(new Does.Picks(picks), List.of(out ? "Click: unpick them" : "Click: pick them"), Offer.NONE);
	}

	/** A left click on a seat of a copy of the Grimoire the Storyteller is making: another character there. */
	public static SeatClick copyClick(Snapshot.Seat seat) {
		return seat.empty() ? SeatClick.NOTHING
			: new SeatClick(new Does.ChangeCharacter(seat.id()), List.of("Click: another character", "Right-click: everything else"), Offer.NONE);
	}

	/** A copy of the Grimoire is drawn as the Storyteller's own is, and only looked at: nothing in it changes the game. */
	private static boolean isACopy(Snapshot state) {
		return state instanceof Snapshot.GrimoireCopy;
	}

	/** Someone outside the game: an empty seat is anyone's to take; a player is followed, or no more. */
	private static SeatClick onlooker(Snapshot state, Snapshot.Seat seat) {
		if (seat.empty()) {
			return new SeatClick(new Does.Send(new Action.ClaimSeat(seat.id())), List.of("Click: take this seat"), Offer.NONE);
		}
		boolean following = Objects.equals(state.following(), seat.id());
		return new SeatClick(new Does.Send(new Action.Follow(seat.id())),
			List.of(following ? "Click: stop following" : "Click: follow (they glow for you)"), Offer.NONE);
	}

	/** A player guesses the others' characters; while they are asked to, they point at one. */
	private static SeatClick player(Snapshot state, Snapshot.Seat seat) {
		if (PointingGestures.onlyPoints(state)) {
			return PointingGestures.click(state, seat);
		}
		boolean own = seat.id() == state.seatId();
		Does does = own ? new Does.Nothing() : new Does.Ask(seat.id());
		List<String> hints;
		if (seat.revealed() != null) {
			hints = List.of("Revealed by the Storyteller");
		} else if (state.phase() == Phase.ENDED) {
			hints = List.of("Face down until the Storyteller reveals it");
		} else {
			hints = own ? List.of(ADD_TOKEN) : List.of("Click: guess their character", ADD_TOKEN);
		}
		return new SeatClick(does, hints, Offer.NONE);
	}

	private static List<String> with(List<String> first, List<String> then) {
		return Stream.concat(first.stream(), then.stream()).toList();
	}

	/**
	 * The Storyteller. Some clicks take the whole token, so that nobody is shrouded by mistake: the exile call being made;
	 * after the game the reveal; who lives through an explosion; by day, with a player picked up and no vote or prompt, the
	 * nomination (the others carry the hand); and the picks of an open prompt that takes players. Else it matters where on
	 * the token it is: a dead player's vote token, or the top quarter (the shroud); anywhere else the player is picked up, or
	 * put down.
	 */
	private static SeatClick storyteller(Snapshot state, Snapshot.Seat seat, Held held, boolean top, boolean voteToken,
		boolean shift) {
		SeatClick click = storytellers(state, seat, held, top, voteToken, shift);
		return new SeatClick(click.does(), with(PointingGestures.pointsAt(state, seat), click.hints()), click.offer());
	}

	private static SeatClick storytellers(Snapshot state, Snapshot.Seat seat, Held held, boolean top, boolean voteToken,
		boolean shift) {
		int id = seat.id();
		Phase phase = phase(state);
		Integer up = held.pickedUp();
		Snapshot.Prompt prompt = state.prompt();
		if (held.exileBy() != null) {
			return new SeatClick(new Does.SendExileCall(new Action.CallForExile(held.exileBy(), id)),
				List.of("Click: " + name(state.seats(), held.exileBy()) + " calls for the exile of " + seat.name(), REST), Offer.NONE);
		}
		if (phase == Phase.ENDED) {
			// After the game a click on a player shows everyone who they were.
			Does does = seat.shownToAll() || seat.revealing() ? new Does.Nothing() : new Does.Send(new Action.RevealCharacter(id));
			return new SeatClick(does, ended(seat), Offer.NONE);
		}
		Snapshot.Picks living = explosion(state).map(waits -> waits.toCome().picks()).orElse(null);
		if (living != null && living.among().contains(id)) {
			// Who lives through it. (As many as they like: an unusual number is a warning.)
			List<Integer> picks = new ArrayList<>(held.picks());
			boolean lives = picks.remove(Integer.valueOf(id));
			if (!lives) {
				picks.add(id);
			}
			return new SeatClick(new Does.Picks(picks), List.of(lives ? "Click: they die" : "Click: they live", REST), Offer.NONE);
		}
		boolean nominates = up != null && up != id && betweenVotes(state) && prompt == null;
		if (nominates) {
			return new SeatClick(new Does.SendAndPutDown(new Action.Nominate(up, id)),
				List.of("Click: " + name(state.seats(), up) + " nominates " + seat.name(), REST), Offer.HAND);
		}
		if (prompt != null && prompt.automatic() && prompt.max() > 0 && !prompt.yesOrNo()) {
			List<Integer> picks = new ArrayList<>(held.picks());
			if (picks.remove(Integer.valueOf(id))) {
				return new SeatClick(new Does.Picks(picks), List.of("Click: unpick them", REST), Offer.NONE);
			}
			if (picks.size() < prompt.max()) {
				picks.add(id);
				return new SeatClick(new Does.Picks(picks), List.of("Click: pick them", REST), Offer.NONE);
			}
			return new SeatClick(new Does.Nothing(), List.of(REST), Offer.NONE);
		}
		// The vote token's place lies mostly in the top quarter: a click there is for the vote token, not the shroud under it.
		if (voteToken && !seat.alive() && playing(state)) {
			return new SeatClick(new Does.Send(ghostVote(seat)),
				List.of(seat.ghost() ? "Click: mark their ghost vote used" : "Click: give back their ghost vote"),
				seat.ghost() ? Offer.VOTE_TOKEN : Offer.NONE);
		}
		if (top && playing(state)) {
			// With Shift it is a correction: no show, nothing said to the town (and no question about how they died).
			Does does = !seat.alive() ? new Does.Send(new Action.Revive(id, shift))
				: shift ? new Does.Send(new Action.Kill(id, true))
				: phase == Phase.DAY ? new Does.Send(new Action.Kill(id, false)) : new Does.Ask(id);
			return new SeatClick(does, shroud(seat, phase), seat.alive() ? Offer.SHROUD : Offer.NONE);
		}
		return new SeatClick(up != null && up == id ? new Does.PutDown() : new Does.PickUp(id), menu(state, phase), Offer.NONE);
	}

	private static List<String> ended(Snapshot.Seat seat) {
		return List.of(seat.shownToAll() ? "Everyone has been shown their character"
			: seat.revealing() ? "Being revealed…" : "Click: reveal them to everyone");
	}

	private static List<String> shroud(Snapshot.Seat seat, Phase phase) {
		return List.of(seat.alive() ? (phase == Phase.DAY ? "Click: shroud (kill)" : "Click: shroud (choose how they died)")
			: "Click: remove the shroud (revive)", "Shift-click: the same, silently (no show, nothing said)", REST);
	}

	private static List<String> menu(Snapshot state, Phase phase) {
		return List.of(betweenVotes(state) ? "Click: character, alignment, nominate"
			: "Click: character and alignment" + (phase.isNight() ? ", message" : ""), REST);
	}

	/** The game's phase: setup, for a state that has none. */
	private static Phase phase(Snapshot state) {
		return Objects.requireNonNullElse(state.phase(), Phase.SETUP);
	}

	/** From the first night until the game is over: the only time the game takes a death, a revival or a ghost vote. */
	static boolean playing(Snapshot state) {
		Phase phase = phase(state);
		return phase != Phase.SETUP && phase != Phase.ENDED;
	}

	/** Whether no vote is open and nobody points: while either is, the game goes no further and takes nothing else of the kind. */
	static boolean nothingOpen(Snapshot state) {
		return state.vote() == null && state.pointing() == null;
	}

	/** By day with nothing open: the only time the game takes a nomination, a call for an exile or an execution. */
	private static boolean betweenVotes(Snapshot state) {
		return phase(state) == Phase.DAY && nothingOpen(state);
	}

	/** What is still to come of the day's execution, if anything is. */
	public static Optional<Snapshot.Suggestion> toCome(Snapshot state) {
		return state.suggestions().stream().filter(suggestion -> suggestion.toCome() != null).findFirst();
	}

	/**
	 * The explosion that waits for the Storyteller to pick who lives, if one does. An ability prompt that is open has the
	 * clicks first.
	 */
	public static Optional<Snapshot.Suggestion> explosion(Snapshot state) {
		return state.prompt() != null || state.phase() != Phase.DAY ? Optional.empty() : asksWhoLives(state).filter(waits -> waits.toCome().picks().count() > 0);
	}

	/** The explosion that waits, whether or not there is anyone to pick: with three or fewer left everyone lives. */
	public static Optional<Snapshot.Suggestion> asksWhoLives(Snapshot state) {
		return state.suggestions().stream().filter(suggestion -> suggestion.toCome() != null && suggestion.toCome().picks() != null).findFirst();
	}

	/** Whether a player would die of the explosion that waits, with these picked to live. */
	public static boolean wouldDie(Snapshot state, Snapshot.Seat seat, List<Integer> living) {
		return seat.alive() && !living.contains(seat.id()) && explosion(state).filter(waits -> waits.toCome().picks().among().contains(seat.id())).isPresent();
	}

	/** A call for an exile also needs a Traveller in the circle who hasn't been exiled. */
	private static boolean canCallForExile(Snapshot state) {
		return betweenVotes(state) && state.seats().stream().anyMatch(seat -> seat.traveller() != null && !seat.exiled());
	}

	/** A Traveller leaves a game that is being played, but not while the open vote is on them or was called by them. */
	private static boolean canLeave(Snapshot state, Snapshot.Seat seat) {
		Snapshot.Vote vote = state.vote();
		return seat.traveller() != null && playing(state)
			&& (vote == null || vote.nominee() != seat.id() && vote.nominator() != seat.id());
	}

	/** Dawn comes at night, and dusk by day, with nothing open; neither while a win waits for the Storyteller. */
	private static boolean canMoveOn(Snapshot state) {
		return (phase(state).isNight() || phase(state) == Phase.DAY) && nothingOpen(state) && state.pendingWin() == null;
	}

	/** Whether the circle is built in the world: without one there is no town square, and no seat to sit in. */
	private static boolean circleBuilt(Snapshot state) {
		return state.town() != null && state.town().placed();
	}

	/** A player is visited where they are; offline, at their home, or at their seat once the circle is built. */
	private static boolean canVisit(Snapshot state, Snapshot.Seat seat) {
		return seat.connected() || seat.home() || circleBuilt(state);
	}

	/** A dead player's ghost vote marked used, or given back. */
	private static Action ghostVote(Snapshot.Seat seat) {
		return seat.ghost() ? new Action.TakeGhostVote(seat.id()) : new Action.GiveGhostVote(seat.id());
	}

	/**
	 * An entry of a menu.
	 *
	 * @param words   what it says
	 * @param does    what a click on it does; null for a heading
	 * @param drastic whether it is something drastic (kill, execute, remove): it is in red
	 */
	public record Entry(String words, Does does, boolean drastic) {
		private static Entry heading(String words) {
			return new Entry(words, null, false);
		}

		static Entry of(String words, Does does) {
			return new Entry(words, does, false);
		}

		static Entry sends(String words, Action action) {
			return of(words, new Does.Send(action));
		}

		private static Entry red(String words, Does does) {
			return new Entry(words, does, true);
		}
	}

	/**
	 * The menu of a right click on this seat in a viewer's grimoire drawn from this state: only what the game may take
	 * just now, as far as the state can tell; nothing in a copy of the Grimoire.
	 *
	 * @param viewer whose grimoire it is: the Storyteller's, a player's or an onlooker's
	 */
	public static List<Entry> seatMenu(Snapshot state, Snapshot.Role viewer, Snapshot.Seat seat) {
		return isACopy(state) ? List.of() : switch (viewer) {
			// Nobody to follow in an empty seat: it is there to be taken.
			case NONE -> List.of(seat.empty() ? Entry.sends("Take this seat", new Action.ClaimSeat(seat.id()))
				: follow(state, seat));
			case PLAYER -> playersMenu(state, seat);
			case STORYTELLER -> seat.empty() ? emptySeatsMenu(state, seat) : storytellersMenu(state, seat);
		};
	}

	/** The menu of a right click on a seat of a copy they are making: what whoever it is for will see there. */
	public static List<Entry> copyMenu(Snapshot.Seat seat) {
		if (seat.empty()) {
			return List.of();
		}
		int id = seat.id();
		List<Entry> menu = new ArrayList<>();
		menu.add(changeCharacter(id));
		if (seat.character() != null) {
			menu.add(Entry.of("No character", new Does.TakeCharacterOff(id)));
			menu.add(Entry.of("Make " + otherSide(seat), new Does.TurnSide(id)));
		}
		// (Every token has its row: on a small table not all of them are drawn.)
		addPart(menu, "Reminder tokens", seat.tokens().stream()
			.map(token -> Entry.of("Take off " + token.label(), new Does.TakeTokenOff(token.id()))).toList());
		menu.add(Entry.of("Add a reminder token…", new Does.AddToken(id)));
		return menu;
	}

	/** A player's own guesses and reminder tokens. */
	private static List<Entry> playersMenu(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		List<Entry> menu = new ArrayList<>();
		if (id != state.seatId()) {
			menu.add(Entry.of("Guess their character…", new Does.Ask(id)));
			if (state.guesses().get(id) != null) {
				menu.add(Entry.sends("Clear guess", new Action.Guess(id, null)));
			}
		}
		// (The same as the faint purple token on the inner side of theirs.)
		menu.add(Entry.of("Add a reminder token…", new Does.AddToken(id)));
		return menu;
	}

	/** Nobody sits here: only what can be done with a seat. (There is nobody to follow, tell or go to.) */
	private static List<Entry> emptySeatsMenu(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		boolean setup = phase(state) == Phase.SETUP;
		List<Entry> menu = new ArrayList<>();
		menu.add(Entry.heading("Empty seat"));
		menu.add(Entry.of("Seat a player here…", new Does.SeatSomeone(id)));
		if (setup) {
			menu.add(changeCharacter(id));
		}
		menu.add(town());
		if (setup) {
			menu.add(remove(id));
		}
		return menu;
	}

	/** On a player: their character; in a game, what can be done to them tonight or today; and the rest. */
	private static List<Entry> storytellersMenu(Snapshot state, Snapshot.Seat seat) {
		Phase phase = phase(state);
		List<Entry> menu = new ArrayList<>();
		addPart(menu, "Character", characterRows(state, seat));
		addPart(menu, phase.isNight() ? "Tonight" : phase == Phase.DAY ? "Today" : "Game", gameRows(state, seat));
		addPart(menu, "Player", playerRows(state, seat));
		return menu;
	}

	/** Rows under their heading: a heading with none under it isn't there. */
	private static void addPart(List<Entry> menu, String heading, List<Entry> rows) {
		if (!rows.isEmpty()) {
			menu.add(Entry.heading(heading));
			menu.addAll(rows);
		}
	}

	/** Their character and their alignment, to change until the game is over. */
	private static List<Entry> characterRows(Snapshot state, Snapshot.Seat seat) {
		return phase(state) == Phase.ENDED ? List.of() : List.of(changeCharacter(seat.id()), changeTeam(seat));
	}

	/** What can be done to a player tonight or today. None before the game, and none after it. */
	private static List<Entry> gameRows(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		Phase phase = phase(state);
		List<Entry> rows = new ArrayList<>();
		if (phase.isNight()) {
			rows.add(seat.awake() ? Entry.sends("Put to sleep", new Action.Sleep(id)) : Entry.sends("Wake", new Action.Wake(id)));
			rows.add(Entry.sends("Their ability tonight", new Action.OpenPrompt(id)));
		}
		if (playing(state)) {
			rows.add(Entry.of("Message…", new Does.Message(id)));
		}
		if (phase == Phase.DAY) {
			rows.add(Entry.sends("Day ability…", new Action.OpenPrompt(id)));
			if (seat.character() != null) {
				PointingGestures.start(state, seat.character()).ifPresent(rows::add);
			}
			if (betweenVotes(state)) {
				rows.add(Entry.sends("Nominates themselves", new Action.Nominate(id, id)));
			}
			if (canCallForExile(state)) {
				rows.add(Entry.of("Calls for an exile…", new Does.CallForExile(id)));
			}
			// The count of a vote marks by the rules; this is for when you decide otherwise.
			rows.add(Objects.equals(state.aboutToDie(), id) ? Entry.sends("Clear the mark", new Action.Mark(null))
				: Entry.sends("Mark for execution", new Action.Mark(id)));
		}
		if (betweenVotes(state)) {
			rows.add(Entry.red("Execute (dies)", new Does.Send(new Action.Execute(id, false, null))));
			rows.add(Entry.sends("Execute (survives)", new Action.Execute(id, true, null)));
		}
		if (playing(state)) {
			if (seat.alive()) {
				rows.add(Entry.red("Kill", phase.isNight() ? new Does.Ask(id) : new Does.Send(new Action.Kill(id, false))));
			} else {
				rows.add(Entry.sends("Revive", new Action.Revive(id, false)));
				rows.add(voteToken(seat));
			}
		}
		return rows;
	}

	/** The rest: the person, their seat and their voice group. */
	private static List<Entry> playerRows(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		Phase phase = phase(state);
		List<Entry> rows = new ArrayList<>();
		rows.add(follow(state, seat));
		rows.add(Entry.of("Tell…", new Does.Tell(id)));
		addGrimoire(rows, seat);
		addTeleport(rows, state, seat);
		// The seat's place, home spot and door belong to the seat (by its number), not to who sits in it: the Town screen.
		rows.add(town());
		if (state.voice()) {
			rows.add(Entry.sends("Join their voice group", new Action.JoinVoiceGroup(id)));
			rows.add(Entry.of("Let someone into their group…", new Does.LetIntoGroup(id)));
		}
		rows.add(Entry.of("Substitute…", new Does.Substitute(id)));
		if (canLeave(state, seat)) {
			rows.add(Entry.sends("Traveller leaves", new Action.TravellerLeaves(id)));
		}
		if (phase == Phase.SETUP) {
			rows.add(remove(id));
		}
		return rows;
	}

	/**
	 * The menu of the player the Storyteller picks up, as in the app: their character and their alignment; by day with no
	 * vote open, nominating themselves (with no ability open, clicking another player instead makes this one nominate
	 * them); at night a message. A dead player's ghost vote can be marked used or given back. Everything else about
	 * a player is on the right-click menu ({@link #seatMenu}), where the same things have the same names.
	 */
	public static List<Entry> shortMenu(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		Phase phase = phase(state);
		List<Entry> menu = new ArrayList<>();
		if (phase.isNight()) {
			menu.add(Entry.of("Message…", new Does.Message(id)));
		}
		menu.addAll(characterRows(state, seat));
		addGrimoire(menu, seat);
		if (betweenVotes(state)) {
			menu.add(Entry.of("Nominates themselves", new Does.SendAndPutDown(new Action.Nominate(id, id))));
		}
		if (playing(state) && !seat.alive()) {
			menu.add(voteToken(seat));
		}
		return menu;
	}

	private static Entry changeCharacter(int seat) {
		return Entry.of("Change character…", new Does.ChangeCharacter(seat));
	}

	private static Entry changeTeam(Snapshot.Seat seat) {
		return Entry.sends("Make " + otherSide(seat), new Action.SetTeam(seat.id(), otherSide(seat)));
	}

	private static String otherSide(Snapshot.Seat seat) {
		return (seat.team() == Team.EVIL ? Team.GOOD : Team.EVIL).displayName();
	}

	private static Entry voteToken(Snapshot.Seat seat) {
		return Entry.sends(seat.ghost() ? "Mark ghost vote used" : "Give back ghost vote", ghostVote(seat));
	}

	private static Entry follow(Snapshot state, Snapshot.Seat seat) {
		return Entry.sends(Objects.equals(state.following(), seat.id()) ? "Stop following" : "Follow",
			new Action.Follow(seat.id()));
	}

	private static Entry town() {
		return Entry.of("Town: seats, homes, doors… (3)", new Does.Town());
	}

	private static Entry remove(int seat) {
		return Entry.red("Remove from game", new Does.SendAndPutDown(new Action.RemovePlayer(seat)));
	}

	/** Showing the Grimoire: only to a player whose character looks at it (the Spy, the Widow), when it does. */
	private static void addGrimoire(List<Entry> menu, Snapshot.Seat seat) {
		if (seat.seesGrimoire()) {
			menu.add(Entry.of("Show the Grimoire…", new Does.ShowGrimoire(seat.id())));
		}
	}

	private static void addTeleport(List<Entry> menu, Snapshot state, Snapshot.Seat seat) {
		if (canVisit(state, seat)) {
			menu.add(Entry.sends("Teleport to them", new Action.TeleportTo(seat.id())));
		}
	}

	/**
	 * A line of a night's order: a character of the script that wakes, or a marker (dusk, the Minion and Demon info,
	 * dawn).
	 *
	 * @param players the players with the character, or who believe they have it: only the Storyteller's grimoire knows
	 * @param inPlay  whether the character is in play, though it may be no player's (Lil' Monsta): only the Storyteller's
	 *                grimoire knows
	 * @param steps   tonight's steps for the line: a marker's own, or one for each player with the character; none on
	 *                another night's order, and none in a player's grimoire
	 * @param menu    what can be done for its players, or for Minion or Demon info, and its tick, with its steps; and for a
	 *                character that is nobody's, that it goes from the game
	 */
	public record NightLine(Snapshot.NightOrderEntry entry, List<Snapshot.Seat> players, boolean inPlay, List<Snapshot.SheetStep> steps,
	                        List<Entry> menu) {
		/** Whether all of it is done tonight: it is ticked. */
		public boolean done() {
			return !steps.isEmpty() && steps.stream().allMatch(step -> step.done());
		}

		/** Whether nobody on it wakes tonight: it is greyed. */
		public boolean asleep() {
			return !steps.isEmpty() && steps.stream().noneMatch(step -> step.wakes());
		}
	}

	/** The first night's order, or the other nights', line by line; no lines for a state that has none. */
	public static List<NightLine> nightLines(Snapshot state, boolean first) {
		Snapshot.NightOrder order = state.nightOrder();
		if (order == null) {
			return List.of();
		}
		boolean tonight = state.phase() == (first ? Phase.FIRST_NIGHT : Phase.NIGHT);
		List<Snapshot.SheetStep> sheet = tonight ? state.nightSheet() : List.of();
		Map<String, List<Snapshot.Seat>> inPlay = inPlay(state);
		List<NightLine> lines = new ArrayList<>();
		for (Snapshot.NightOrderEntry entry : first ? order.first() : order.other()) {
			// (A marker has no id: nobody is on its line.)
			List<Snapshot.Seat> players = inPlay.getOrDefault(entry.id(), List.of());
			// (In play too, and nobody's: Lil' Monsta. Its step has no player.)
			boolean isInPlay = !players.isEmpty() || entry.id() != null && state.inPlay().contains(entry.id());
			List<Snapshot.SheetStep> steps = sheet.stream().filter(step -> step.kind() == entry.kind()
				&& (step.kind() != NightStep.Kind.CHARACTER || players.stream().anyMatch(player -> player.id() == step.seat())
					|| isInPlay && step.key().equals(NightStep.characterKey(-1, entry.id()))))
				.toList();
			List<Entry> menu = nightMenu(state, steps);
			if (isInPlay && players.isEmpty() && state.phase() != Phase.ENDED) {
				menu.add(takenOut(entry.id()));
			}
			lines.add(new NightLine(entry, players, isInPlay, steps, menu));
		}
		return lines;
	}

	/** The menu of a line with these steps. */
	private static List<Entry> nightMenu(Snapshot state, List<Snapshot.SheetStep> steps) {
		List<Entry> menu = new ArrayList<>();
		for (Snapshot.SheetStep step : steps) {
			switch (step.kind()) {
				case CHARACTER -> state.seats().stream().filter(s -> s.id() == step.seat()).findFirst().ifPresent(seat -> {
					menu.add(Entry.heading(seat.name()));
					menu.add(Entry.of("Message…", new Does.Message(seat.id())));
					menu.add(Entry.sends("Their ability tonight", new Action.OpenPrompt(seat.id())));
					addTeleport(menu, state, seat);
				});
				case MINION_INFO, DEMON_INFO -> {
					if (step.wakes()) {
						menu.add(Entry.sends(giving(state, step.kind()), step.kind() == NightStep.Kind.MINION_INFO ? new Action.MinionInfo() : new Action.DemonInfo()));
					}
				}
				case DUSK, DAWN -> {
				}
			}
			menu.add(Entry.sends(step.done() ? "Not done yet" : "Done", new Action.MarkNightStep(step.key(), !step.done())));
		}
		return menu;
	}

	/** What giving Minion or Demon info is called in a menu, with what is out of the ordinary in it tonight: "Give Minion info: With Dan (Magician)". */
	public static String giving(Snapshot state, NightStep.Kind kind) {
		String about = state.nightSheet().stream().filter(step -> step.kind() == kind).flatMap(step -> step.caveats().stream())
			.collect(Collectors.joining(", "));
		return (kind == NightStep.Kind.MINION_INFO ? "Give Minion info" : "Give Demon info") + (about.isEmpty() ? "" : ": " + about);
	}

	/** The bag for this table, with these characters in it. */
	public static Bag bag(Snapshot state, List<String> characters) {
		Bag bag = new Bag(state.characters(), state.fabled(), state.setupChanges(), playersToDealTo(state));
		// (One that the script doesn't have any more is out of it.)
		characters.stream().filter(id -> state.characters().stream().anyMatch(character -> character.id().equals(id))).forEach(bag::add);
		return bag;
	}

	/** How many are dealt a character: every seat but a Traveller's. */
	public static int playersToDealTo(Snapshot state) {
		return (int) state.seats().stream().filter(seat -> !isATraveller(seat.character())).count();
	}

	/**
	 * The characters that are on the table before the game, by id, each as often as it is there: those the players have,
	 * and those in the game that nobody is handed (the Drunk, by its token; Lil' Monsta).
	 */
	public static List<String> charactersOnTheTable(Snapshot state) {
		List<String> table = new ArrayList<>(state.seats().stream().map(Snapshot.Seat::character)
			.filter(character -> character != null && !isATraveller(character)).map(Snapshot.Character::id).toList());
		state.characters().stream().filter(character -> character.dealtInItsPlace().isPresent() && state.inPlay().contains(character.id())
			&& !table.contains(character.id())).map(Snapshot.Character::id).toList()
			.forEach(id -> table.addAll(Collections.nCopies(Math.max(1, seatsWithATokenOf(state, id)), id)));
		return table;
	}

	/** How many players have a reminder token of this character: with the Pope there can be two Drunks. */
	private static int seatsWithATokenOf(Snapshot state, String character) {
		return (int) state.seats().stream().filter(seat -> seat.tokens().stream().anyMatch(token -> character.equals(token.source()))).count();
	}

	private static boolean isATraveller(Snapshot.Character character) {
		return character != null && character.type() == CharacterType.TRAVELLER;
	}

	/** The menu of a Fabled or a Loric in the game. */
	public static List<Entry> npcMenu(Snapshot state, Snapshot.Character npc) {
		List<Entry> menu = new ArrayList<>();
		PointingGestures.start(state, npc).ifPresent(menu::add);
		if (givesGhostVotesBack(state, npc)) {
			ghostVotesBack(state).ifPresent(menu::add);
		}
		menu.add(takenOut(npc.id()));
		return menu;
	}

	/** A character that no player has goes from the game: a Fabled, a Loric, or one that is nobody's (Lil' Monsta). */
	private static Entry takenOut(String character) {
		return Entry.red("Remove from the game", new Does.Send(new Action.RemoveFabled(character)));
	}

	/**
	 * Giving every ghost vote back at once: while a character that does so is in the game (the Ferryman), at its time, and
	 * a dead player has spent theirs.
	 */
	public static Optional<Entry> ghostVotesBack(Snapshot state) {
		return state.seats().stream().anyMatch(seat -> !seat.alive() && !seat.ghost())
			&& charactersInPlay(state).stream().anyMatch(character -> givesGhostVotesBack(state, character))
			? Optional.of(Entry.sends("Give back every ghost vote", new Action.GiveGhostVotes())) : Optional.empty();
	}

	private static boolean givesGhostVotesBack(Snapshot state, Snapshot.Character character) {
		return character.specials().stream().anyMatch(special -> special.kind() == SpecialFeature.Kind.GHOST_VOTES
			&& special.time().isNow(state.phase(), state.day()));
	}

	/** A character's reminder token, to put beside a player. */
	public record TokenOf(Snapshot.Character character, String words) {
	}

	/**
	 * What the Storyteller may answer when asked how a player died in the night ({@link Does.Ask}): the tokens of the
	 * characters in play that say so (an Imp's "Dead", a Gossip's "Dead"...), each once.
	 */
	public static List<TokenOf> deathTokens(Snapshot state) {
		return charactersInPlay(state).stream().flatMap(character -> character.reminders().stream().distinct()
			.filter(TokenWords::sayDeath).map(words -> new TokenOf(character, words))).toList();
	}

	/** Every character in play ({@link Snapshot#inPlay}), and the Fabled and Loric in the game, each once. */
	public static Collection<Snapshot.Character> charactersInPlay(Snapshot state) {
		Map<String, Snapshot.Character> inPlay = new LinkedHashMap<>();
		for (Snapshot.Seat seat : state.seats()) {
			for (Snapshot.Character character : Arrays.asList(seat.character(), seat.believes())) {
				if (character != null) {
					inPlay.putIfAbsent(character.id(), character);
				}
			}
		}
		state.characters().stream().filter(character -> state.inPlay().contains(character.id()))
			.forEach(character -> inPlay.putIfAbsent(character.id(), character));
		state.fabled().forEach(character -> inPlay.putIfAbsent(character.id(), character));
		return inPlay.values();
	}

	/** Which players have which character (the one they truly are, and the one they believe they are). */
	private static Map<String, List<Snapshot.Seat>> inPlay(Snapshot state) {
		Map<String, List<Snapshot.Seat>> out = new HashMap<>();
		for (Snapshot.Seat seat : state.seats()) {
			for (Snapshot.Character character : Arrays.asList(seat.character(), seat.believes())) {
				if (character != null) {
					out.computeIfAbsent(character.id(), k -> new ArrayList<>()).add(seat);
				}
			}
		}
		return out;
	}

	/**
	 * One of the Storyteller's keys, with its row in the cog's menu and its button under the table.
	 *
	 * @param name the key, as its row shows it
	 * @param row  the row's words
	 * @param bar  its button's words (1 to 5 have one before the game, and N whenever it is there); null for a key
	 *             without one
	 * @param does what the key does, and so its row and its button
	 */
	public record Key(String name, String row, String bar, Does does) {
	}

	/**
	 * The Storyteller's keys in a grimoire drawn from this state, in the order of their rows in the cog's menu. Before
	 * the game 1 is the seats, 2 the edition, 5 the characters; 3 the town; 4 the Fabled and Loric until the game is
	 * over; N the night or the day, by day while no vote is open, and at night, but not while a win waits; C the
	 * character sheet, O the night order; Z, by day, the day's timer; R everyone back to the town square, once the circle
	 * is built; Q the settings.
	 *
	 * @param seatsMode whether seats mode is on: the seats' button says so
	 */
	public static List<Key> keys(Snapshot state, boolean seatsMode) {
		Phase phase = phase(state);
		boolean setup = phase == Phase.SETUP;
		List<Key> keys = new ArrayList<>();
		if (setup) {
			keys.add(key("1", "Gather your players", seatsMode ? "Seats ✔" : "Seats", new Does.SeatsMode()));
			keys.add(key("2", "Select edition", "Edition", new Does.Edition()));
		}
		keys.add(key("3", "The town: seats, homes, doors…", setup ? "Town" : null, new Does.Town()));
		if (phase != Phase.ENDED) {
			keys.add(key("4", "Add Fabled or Loric", setup ? "NPCs" : null, new Does.AddNpc()));
		}
		if (setup) {
			keys.add(key("5", "Select characters", "Characters", new Does.Characters()));
		}
		if (canMoveOn(state)) {
			keys.add(new Key("N", phase == Phase.DAY ? "Go to the night" : "Go to the day",
				dawnOrDusk(state, phase), new Does.Send(new Action.Next())));
		}
		// The first night's order before and during it; every other time, the other nights'.
		String night = phase == Phase.FIRST_NIGHT || setup ? "first" : "other";
		keys.add(key("C", "Character sheet", null, new Does.Sheet("characters")));
		keys.add(key("O", "Night order sheet", null, new Does.Sheet(night)));
		if (phase == Phase.DAY) {
			keys.add(key("Z", "Set timer…", null, new Does.Timer()));
		}
		if (circleBuilt(state)) {
			keys.add(key("R", "Recall to the town square", null, new Does.Send(new Action.SeatEveryone())));
		}
		keys.add(key("Q", "Settings…", null, new Does.Settings()));
		return keys;
	}

	/**
	 * A key whose button's words, if it has one, end with the key in brackets ("Edition (2)"); a bar too narrow for them
	 * shows the key in the button's tooltip instead.
	 */
	private static Key key(String name, String row, String bar, Does does) {
		return new Key(name, row, bar == null ? null : bar + " (" + name + ")", does);
	}

	/** The words of N's button: dawn at night; by day dusk, and whom it executes. */
	private static String dawnOrDusk(Snapshot state, Phase phase) {
		if (phase.isNight()) {
			return "Dawn";
		}
		int marked = Objects.requireNonNullElse(state.aboutToDie(), -1);
		return marked >= 0 ? "Dusk: execute " + name(state.seats(), marked) : "Dusk";
	}

	static String name(List<? extends Snapshot.Seat> seats, int seat) {
		return seats.stream().filter(s -> s.id() == seat).map(Snapshot.Seat::name).findFirst().orElse("?");
	}
}
