package dev.clocktower.client;

import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A player's own grimoire: one seat per player, their own character filled in,
 * their private guesses and notes for everyone else, the tokens the Storyteller
 * has made public, the current vote, and what the Storyteller has told them.
 *
 * <p>Click a player to guess their character; right-click for a menu (reminder tokens, clear the guess).
 * Drag a token to move it to another player; right-click or shift-click it to remove it.
 */
final class PlayerScreen extends GrimoireScreen {
	PlayerScreen() {
		super("Your grimoire");
	}

	@Override
	protected Snapshot.Role role() {
		return Snapshot.Role.PLAYER;
	}

	private static int mySeat() {
		return ClientState.state().seatId();
	}

	/** This player's own character, or null while they have none. */
	private static Snapshot.Character myCharacter() {
		Snapshot.Me me = ClientState.state().me();
		return me == null ? null : me.character();
	}

	/** Whether the bluffs tab has been opened for this player as the Demon (it opens by itself once). */
	private static boolean bluffsShownToDemon;

	@Override
	protected String selfTitle() {
		return ClientState.state().storyteller() == null ? "" : "Storyteller";
	}

	/** The top-left corner is the Storyteller's, as in the app: their picture is ringed in orange while they talk. */
	@Override
	protected UUID cornerPlayer() {
		UUID storyteller = ClientState.uuid(ClientState.state().storytellerId());
		return storyteller != null ? storyteller : super.cornerPlayer();
	}

	@Override
	protected String cornerName() {
		String storyteller = ClientState.state().storyteller();
		return storyteller == null ? super.cornerName() : storyteller;
	}

	/** The cog: the things the hotbar items do, for a player who would rather click. */
	@Override
	protected void cogMenu(CtMenu m) {
		m.add("Raise or lower my hand", () -> ClientState.act("hand"));
		m.add("Ping a player…", () -> PingScreen.open(minecraft));
		if (!ClientState.state().nightCards().isEmpty()) {
			m.add("Night cards", () -> minecraft.setScreenAndShow(NightCardScreen.forPlayer(this)));
		}
	}

	// A player's three bluff places are their own notes: nobody else sees them, the Storyteller included.

	@Override
	Snapshot.Character bluffAt(int slot) {
		List<String> mine = ClientState.state().myBluffs();
		return slot < mine.size() && mine.get(slot) != null ? Icons.characterById(mine.get(slot)) : null;
	}

	@Override
	void bluffClicked(int slot, boolean clear) {
		if (clear) {
			ClientState.act("mybluff", "slot", slot, "character", null);
			return;
		}
		List<PickerScreen.Option> options = ClientState.state().characters().stream()
			.map(c -> PickerScreen.Option.character(c, c.ability())).toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Bluff " + (slot + 1) + " of 3", options,
			o -> ClientState.act("mybluff", "slot", slot, "character", o.id())));
	}

	@Override
	String bluffsNote() {
		return "Only you see these: characters you were shown as not in play, or mean to claim.";
	}

	@Override
	protected void buildPanel(Snapshot s) {
		text(centerText(), GOLD);
		Snapshot.Me me = s.me();
		Snapshot.Character character = me == null ? null : me.character();
		// The Demon is shown three bluffs: their bluffs tab opens by itself, once, so they have somewhere to put them.
		boolean demon = character != null && character.type() == CharacterType.DEMON;
		if (demon && !bluffsShownToDemon) {
			EdgeTabs.openLeft("bluffs");
		}
		bluffsShownToDemon = demon;
		heading("You");
		if (character == null) {
			text("You haven't been given a character yet.", GREY);
		} else {
			Team team = me.team();
			icon(character, team != null ? team : Icons.usualTeam(character));
			text("You are the " + character.name() + (team == null ? "" : " (" + team.displayName() + ")") + ".", WHITE);
			text(character.ability(), GREY);
		}

		Snapshot.DayTimer day = s.dayTimer();
		if (day != null) {
			boolean discussion = day.part() == Snapshot.DayTimer.Part.DISCUSSION;
			heading(discussion ? "Discussion" : "Nominations");
			text(discussion
				? "Talk to anyone, privately or publicly. Nominations open when "
					+ (ClientState.daySecondsLeft() < 0 ? "the Storyteller says." : "the time is up.")
				: "Stay in your seat. The Storyteller records nominations; vote here.", GREY);
		}

		Snapshot.Result result = s.result();
		if (result != null) {
			heading("Game over");
			text(capital(result.team().displayName()) + " won. " + result.reason(), WHITE);
		} else if (s.phase() == Phase.ENDED) {
			// Who won is the Storyteller's to show, as who was who is.
			heading("Game over");
			text("The Storyteller is opening the grimoire: who won, and who was who.", GREY);
		}

		if (s.grimoire() != null) {
			// The Storyteller is showing them the Grimoire (a Spy, a Widow): it can be opened again while they do.
			quick("See the Grimoire", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(new ShownGrimoireScreen(this)));
		}

		// Tonight's cards from the Storyteller (and the answers sent back) can be looked at again until day comes.
		int nightCards = s.nightCards().size();
		if (nightCards > 0) {
			quick("Night cards (" + nightCards + ")", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(NightCardScreen.forPlayer(this)));
		}

		Snapshot.Vote vote = s.vote();
		if (vote != null) {
			boolean exile = vote.kind() == Nomination.Kind.EXILE;
			heading(exile ? "Exile vote" : "Vote");
			text(seatName(vote.nominator()) + (exile ? " calls for the exile of " : " nominated ") + seatName(vote.nominee())
				+ ". " + handsUp(vote.hands().size()) + ", " + s.threshold() + " needed.", WHITE);
			Snapshot.Clock clock = vote.clock();
			boolean locked = vote.myVoteLocked();
			boolean canVote = !locked && vote.canVote();
			if (clock != null) {
				int countdown = clock.countdown();
				text(countdown > 0 ? "The clock starts in " + countdown + "…" : "The clock is at " + seatName(clock.to())
					+ "." + (canVote ? " Your hand counts when the clock reaches you." : ""), GOLD);
			}
			if (locked) {
				text(vote.myHand() ? "Your vote counted." : "The clock has passed you: you didn't vote.", GREY);
			} else if (canVote) {
				// The two hands in the middle of the table, as in the app: the one that is yours now stands out.
				boolean up = vote.myHand();
				centre("✋ Down", up ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.act("vote", "raised", false));
				centre("✋ Up", up ? CtButton.Style.PRIMARY : CtButton.Style.NORMAL, () -> ClientState.act("vote", "raised", true));
				text("Raise or lower your hand with the two ✋ buttons by the table (or your hand item).", GREY);
				boolean dead = s.seats().stream().anyMatch(seat -> seat.id() == mySeat() && !seat.alive());
				if (dead && !exile) {
					text("You are dead: this is your one vote. It is spent if your hand is up when the clock reaches you.", GOLD);
				}
			} else {
				text("You have no vote left.", GREY);
			}
		}

		gap(4);
		text("Click a player to guess their character; right-click for your own reminder tokens. Only you can see these.", GREY);

		List<String> inbox = s.inbox();
		if (!inbox.isEmpty()) {
			heading("What you've been told");
			for (String line : inbox.subList(Math.max(0, inbox.size() - 8), inbox.size())) {
				text(line, PRIVATE);
			}
		}
	}

	private void pickGuess(int seat) {
		List<PickerScreen.Option> options = ClientState.state().characters().stream()
			.filter(c -> c.type() != CharacterType.FABLED && c.type() != CharacterType.LORIC)
			.map(c -> PickerScreen.Option.character(c, c.ability()))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "What is " + seatName(seat) + "?", options,
			o -> ClientState.act("guess", "seat", seat, "character", o.id())));
	}

	/** The character this player guessed for a seat, from the script's list, or null. */
	private static Snapshot.Character guessCharacter(int seatId) {
		String id = ClientState.state().guesses().get(seatId);
		if (id == null) {
			return null;
		}
		for (Snapshot.Character c : ClientState.state().characters()) {
			if (id.equals(c.id())) {
				return c;
			}
		}
		return null;
	}

	/** During the reveal every token lies face down, your own too, until the Storyteller turns it over. */
	@Override
	protected boolean faceDown(Snapshot.Seat seat) {
		return revealing() && seat.revealed() == null && !seat.empty();
	}

	/** Who won, once the Storyteller has shown it (until then this grimoire isn't told). */
	@Override
	protected Team shownResult() {
		Snapshot.Result result = ClientState.state().result();
		return result == null ? null : result.team();
	}

	@Override
	protected Snapshot.Character seatCharacter(Snapshot.Seat seat) {
		int id = seat.id();
		Snapshot.Revealed revealed = seat.revealed();
		if (revealed != null) {
			// After the game: the Storyteller has shown everyone who this player was.
			return revealed.character();
		}
		return id == mySeat() ? myCharacter() : guessCharacter(id);
	}

	/** Your own icon is in your alignment's colour; guesses are neutral, since a guess says nothing about alignment. */
	@Override
	protected Team seatTeam(Snapshot.Seat seat) {
		Snapshot.Revealed revealed = seat.revealed();
		if (revealed != null) {
			return revealed.team();
		}
		if (seat.id() != mySeat()) {
			return null;
		}
		Snapshot.Me me = ClientState.state().me();
		return me.team() != null ? me.team() : Icons.usualTeam(me.character());
	}

	/**
	 * Chooses a reminder token for your own grimoire: those of the characters in it (yours and the
	 * ones you've guessed), then "Other…" for every other character on the script, then "Custom…"
	 * for any text. Only you see them.
	 */
	void pickToken(int seat) {
		Snapshot s = ClientState.state();
		List<Snapshot.Character> inMyGrimoire = new ArrayList<>();
		Snapshot.Character mine = myCharacter();
		if (mine != null) {
			inMyGrimoire.add(mine);
		}
		for (Snapshot.Seat seat2 : s.seats()) {
			Snapshot.Character guess = guessCharacter(seat2.id());
			if (guess != null) {
				inMyGrimoire.add(guess);
			}
		}
		TokenPicker.open(this, "Token for " + seatName(seat), inMyGrimoire, s.characters(),
			(source, label) -> ClientState.act("note.add", "seat", seat, "label", label, "source", source));
	}

	private static String guessName(int seatId) {
		String id = ClientState.state().guesses().get(seatId);
		if (id == null) {
			return null;
		}
		for (Snapshot.Character c : ClientState.state().characters()) {
			if (id.equals(c.id())) {
				return c.name();
			}
		}
		return id;
	}

	// ------------------------------------------------------------ circle

	@Override
	protected int seatColor(Snapshot.Seat seat) {
		int id = seat.id();
		Snapshot.Revealed revealed = seat.revealed();
		if (revealed != null) {
			return revealed.team() == Team.EVIL ? EVIL : GOOD;
		}
		if (id == mySeat()) {
			// (As the icon on it is: the alignment they were told, or else their character's usual one.)
			return seatTeam(seat) == Team.EVIL ? EVIL : GOOD;
		}
		return NEUTRAL;
	}

	@Override
	protected String seatLabel(Snapshot.Seat seat) {
		int id = seat.id();
		Snapshot.Revealed revealed = seat.revealed();
		if (revealed != null) {
			return revealedText(revealed);
		}
		if (id == mySeat()) {
			Snapshot.Character c = myCharacter();
			return c == null ? "You" : c.name();
		}
		String guess = guessName(id);
		return guess == null ? "" : guess + "?";
	}

	/** Who a revealed player was: their character, their alignment, and the reminder tokens that were beside them. */
	static String revealedText(Snapshot.Revealed revealed) {
		String text = (revealed.character() == null ? "?" : revealed.character().name()) + " ("
			+ (revealed.team() == null ? "?" : revealed.team().displayName()) + ")";
		List<String> tokens = revealed.tokens();
		return tokens.isEmpty() ? text : text + " [" + String.join(", ", tokens) + "]";
	}

	@Override
	protected List<Chip> chipsFor(Snapshot.Seat seat) {
		int id = seat.id();
		List<Chip> chips = new ArrayList<>();
		for (Snapshot.Token t : ClientState.state().publicTokens()) {
			if (t.seat() == id) {
				// A public token shows its character's icon, as the physical token would on the table.
				chips.add(new Chip("public", t.id(), id, t.label(), 0xFF8A6A1A, t.source(), true));
			}
		}
		for (Snapshot.Note n : ClientState.state().notes()) {
			if (n.seat() == id) {
				// Your own tokens: their character's icon, or text for a custom one.
				chips.add(new Chip("note", n.id(), id, n.label(), 0xFF2F5F3F, n.source(), false));
			}
		}
		return chips;
	}

	@Override
	protected void seatClicked(Snapshot.Seat seat, boolean onTop) {
		int id = seat.id();
		if (id != mySeat()) {
			pickGuess(id);
		}
	}

	@Override
	protected void seatMenu(Snapshot.Seat seat, CtMenu m) {
		int id = seat.id();
		if (id != mySeat()) {
			m.add("Guess their character…", () -> pickGuess(id));
			if (guessName(id) != null) {
				m.add("Clear guess", () -> ClientState.act("guess", "seat", id, "character", null));
			}
		}
		// (The same as the faint purple token on the inner side of theirs.)
		m.add("Add a reminder token…", () -> pickToken(id));
	}

	/** A player's own reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean canAddTokens(Snapshot.Seat seat) {
		return true;
	}

	@Override
	protected void addTokenClicked(Snapshot.Seat seat) {
		pickToken(seat.id());
	}

	@Override
	protected List<String> seatHints(Snapshot.Seat seat, boolean onTop) {
		if (seat.revealed() != null) {
			return List.of("Revealed by the Storyteller");
		}
		if (revealing()) {
			return List.of("Face down until the Storyteller reveals it");
		}
		return seat.id() == mySeat() ? List.of("The purple token beside it: add a reminder token")
			: List.of("Click: guess their character", "The purple token beside it: add a reminder token");
	}

	@Override
	protected String attention(Snapshot s) {
		Snapshot.Vote vote = s.vote();
		String v = vote == null ? "" : "v" + vote.nominator() + ">" + vote.nominee();
		return v + (s.result() != null ? "over" : "");
	}

	@Override
	protected String news(Snapshot s) {
		List<String> inbox = s.inbox();
		return inbox.isEmpty() ? "" : inbox.size() + inbox.getLast();
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
		if (chip.kind().equals("note")) {
			ClientState.act("note.move", "id", chip.id(), "seat", toSeat);
		}
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
		if (chip.kind().equals("note")) {
			ClientState.act("note.remove", "id", chip.id());
		}
	}
}
