package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * A player's own grimoire: one seat per player, their own character filled in,
 * their private guesses and notes for everyone else, the tokens that are public,
 * the current vote, and what the Storyteller has told them.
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

	private int mySeat() {
		return state().seatId();
	}

	/** This player's own character, or null while they have none. */
	private Snapshot.Character myCharacter() {
		Snapshot.Me me = state().me();
		return me == null ? null : me.character();
	}

	/** Whether the bluffs tab has been opened for this player as the Demon (it opens by itself once). */
	private static boolean bluffsShownToDemon;

	@Override
	protected String selfTitle() {
		return state().storyteller() == null ? "" : "Storyteller";
	}

	/** The top-left corner is the Storyteller's, as in the app: their picture is ringed in orange while they talk. */
	@Override
	protected UUID cornerPlayer() {
		UUID storyteller = ClientState.uuid(state().storytellerId());
		return storyteller != null ? storyteller : super.cornerPlayer();
	}

	@Override
	protected String cornerName() {
		String storyteller = state().storyteller();
		return storyteller == null ? super.cornerName() : storyteller;
	}

	/** The cog: the things the hotbar items do, for a player who would rather click. */
	@Override
	protected void cogMenu(CtMenu m) {
		m.add("Raise or lower my hand", () -> ClientState.send(new Action.ToggleHand()));
		m.add("Ping a player…", () -> PingScreen.open(minecraft));
		if (!state().nightMessages().isEmpty()) {
			m.add(cards(), () -> minecraft.setScreenAndShow(new NightCardsScreen(this)));
		}
	}

	/** What the Storyteller has sent them is called; it is there by day too, until the next dawn. */
	private String cards() {
		return state().phase() != null && state().phase().isNight() ? "Night cards" : "Cards";
	}

	// A player's three bluff places are their own notes: nobody else sees them, the Storyteller included.

	@Override
	Snapshot.Character bluffAt(int slot) {
		List<String> mine = state().myBluffs();
		return slot < mine.size() && mine.get(slot) != null ? Icons.characterById(mine.get(slot)) : null;
	}

	@Override
	void bluffClicked(int slot, boolean clear) {
		if (clear) {
			ClientState.send(new Action.MyBluff(slot, null));
			return;
		}
		minecraft.setScreenAndShow(new PickerScreen(this, "Bluff " + (slot + 1) + " of 3", PickerScreen.characters(state()),
			o -> ClientState.send(new Action.MyBluff(slot, o.id()))));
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
			tabs.openLeft("bluffs");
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
			text(capital(result.team().displayName()) + " won.", WHITE);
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
		int nightCards = s.nightMessages().stream().filter(message -> message.from() == Snapshot.NightMessage.From.STORYTELLER)
			.mapToInt(message -> message.cards().size()).sum();
		if (nightCards > 0) {
			quick(cards() + " (" + nightCards + ")", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(new NightCardsScreen(this)));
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
				centre("✋ Down", up ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.send(new Action.Vote(false)));
				centre("✋ Up", up ? CtButton.Style.PRIMARY : CtButton.Style.NORMAL, () -> ClientState.send(new Action.Vote(true)));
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
		minecraft.setScreenAndShow(new PickerScreen(this, "What is " + seatName(seat) + "?", PickerScreen.playersCharacters(state()),
			o -> ClientState.send(new Action.Guess(seat, o.id()))));
	}

	@Override
	protected SeatLook look(Snapshot.Seat seat) {
		return SeatLook.inTheirOwn(state(), seat);
	}

	/** Who won, once the Storyteller has shown it (until then this grimoire isn't told). */
	@Override
	protected Team shownResult() {
		Snapshot.Result result = state().result();
		return result == null ? null : result.team();
	}

	/**
	 * Chooses a reminder token for your own grimoire: those of the characters in it (yours and the
	 * ones you've guessed), then "Other…" for every other character on the script, then "Custom…"
	 * for any text. Only you see them.
	 */
	void pickToken(int seat) {
		Snapshot s = state();
		List<Snapshot.Character> inMyGrimoire = Stream.concat(Stream.ofNullable(myCharacter()),
			s.seats().stream().filter(at -> at.id() != mySeat()).map(at -> look(at).character())).filter(Objects::nonNull).toList();
		TokenPicker.open(this, "Token for " + seatName(seat), inMyGrimoire, s.characters(),
			(source, label) -> ClientState.send(new Action.AddNote(seat, label, source)));
	}

	@Override
	protected void perform(Gestures.Does does) {
		switch (does) {
			case Gestures.Does.Ask(var seat) -> pickGuess(seat);
			case Gestures.Does.AddToken(var seat) -> pickToken(seat);
			default -> super.perform(does);
		}
	}

	/** A player's own reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean changesTokens() {
		return true;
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
	protected void chipMoved(SeatLook.Chip chip, int toSeat) {
		ClientState.send(new Action.MoveNote(chip.id(), toSeat));
	}

	@Override
	protected void chipAltClicked(SeatLook.Chip chip, boolean shift) {
		ClientState.send(new Action.RemoveNote(chip.id()));
	}
}
