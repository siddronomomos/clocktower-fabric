package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.PointingGestures;
import dev.clocktower.grimoire.SteadyButtons;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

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

	// ------------------------------------------------------------ pointing in the night

	/** Whether they have been shown the pointing that is on in the night. */
	private static boolean shownToPoint;
	/** Whom they point at: the second half of a double click was meant for how it was, and doesn't take their finger off again. */
	private final SteadyButtons finger = new SteadyButtons(System::currentTimeMillis);
	/** Whether this grimoire opened by itself, for them to point in: it goes again with that. */
	private boolean cameByItself;
	/** Where it goes back to then: their cards, or null for the world. */
	private Screen cameOver;

	/**
	 * Each tick: whoever is woken to point at somebody (a Minion, for Lil' Monsta) finds their grimoire open for it, once they
	 * are free: in the world, or at their cards, which come back afterwards with whatever answer they were putting together.
	 *
	 * @param busy whether a show has them: nothing is put over it
	 */
	static void tick(Minecraft client, boolean busy) {
		Snapshot state = ClientState.state();
		Screen open = client.gui.screen();
		if (open instanceof NightCardsScreen cards && cards.parent instanceof PlayerScreen grimoire) {
			// (All of tonight's are before them: once they have put these away, those it opened over don't come back.)
			grimoire.cameOver = null;
		}
		if (state.pointing() == null || !state.pointing().mine()) {
			// (Not theirs any more: they are told to close their eyes. The next one is another.)
			shownToPoint = false;
		}
		if (state.pointing() == null) {
			if (open instanceof PlayerScreen grimoire && grimoire.cameByItself) {
				client.setScreenAndShow(grimoire.cameOver);
			}
			return;
		}
		boolean asked = state.phase() != null && state.phase().isNight() && PointingGestures.points(state);
		if (!asked || shownToPoint || busy) {
			return;
		}
		if (open == null || open instanceof NightCardsScreen) {
			PlayerScreen grimoire = new PlayerScreen();
			grimoire.cameByItself = true;
			grimoire.cameOver = open;
			grimoire.settling.byItself();
			client.setScreenAndShow(grimoire);
		} else if (!(open instanceof PlayerScreen)) {
			return;
		}
		ClientState.clearCard();
		shownToPoint = true;
	}

	/** A voter's hand goes up at once: what the key does to it never changes under their finger. */
	@Override
	protected boolean spaceBarIsReady() {
		return true;
	}

	/** They have come to a world: if they are asked to point there, they haven't been shown it yet. */
	static void forget() {
		shownToPoint = false;
	}

	/** One that opened by itself goes back to what it opened over. */
	@Override
	protected void leave() {
		if (cameByItself) {
			minecraft.setScreenAndShow(cameOver);
		} else {
			super.leave();
		}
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
		if (state().pointing() == null) {
			// (While players point, that is what the hand is for.)
			m.add("Raise or lower my hand", () -> ClientState.send(new Action.ToggleHand()));
		}
		m.add("Ping a player…", () -> PingScreen.open(minecraft));
		if (!state().nightMessages().isEmpty()) {
			m.add(cards(), () -> minecraft.setScreenAndShow(new NightCardsScreen(this)));
		}
	}

	/** Whether whom they point at has stood for a moment, as it is now (the server's answer may have come since the screen was built). */
	private boolean fingerIsSteady() {
		Snapshot.Pointing pointing = state().pointing();
		finger.show(pointing == null ? List.of() : List.of("At " + pointing.fingers().get(mySeat())));
		return finger.takes(0);
	}

	/** What the Storyteller has sent them is called; it is there by day too, until the next dawn. */
	private String cards() {
		return state().phase() != null && state().phase().isNight() ? "Night cards" : "Cards";
	}

	// A player's three bluff places are their own notes: nobody else sees them, the Storyteller included.

	@Override
	Snapshot.Character bluffAt(int slot) {
		List<Snapshot.Character> mine = state().myBluffs();
		return slot < mine.size() ? mine.get(slot) : null;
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
		fingerIsSteady();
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
		if (s.eyes() != null && !s.eyes().may()) {
			text(MAY_NOT_OPEN, GOLD);
		}

		Snapshot.DayTimer day = s.dayTimer();
		if (day != null && day.part() != Snapshot.DayTimer.Part.AFTERWARDS) {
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

		// Tonight's cards from the Storyteller (and the answers sent back) can be looked at again until day comes.
		int nightCards = s.nightMessages().stream().filter(message -> message.from() == Snapshot.NightMessage.From.STORYTELLER)
			.mapToInt(message -> message.cards().size()).sum();
		if (nightCards > 0) {
			quick(cards() + " (" + nightCards + ")", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(new NightCardsScreen(this)));
		}

		// Whoever may open their eyes at night (the Wraith) does it here: how far open they are now stands out.
		if (s.eyes() != null) {
			eyes("Eyes closed", Eyes.CLOSED, null);
			eyes("Half open", Eyes.HALF, "You see who is shown something. " + MAY_WHISPER);
			eyes("Open", Eyes.OPEN, "You read what they are shown. " + MAY_WHISPER);
		}

		Snapshot.Vote vote = s.vote();
		if (vote != null) {
			boolean exile = vote.kind() == Nomination.Kind.EXILE;
			heading(exile ? "Exile vote" : "Vote");
			// (Of a secret vote nobody is told how many hands are up.)
			text(seatName(vote.nominator()) + (exile ? " calls for the exile of " : " nominated ") + seatName(vote.nominee())
				+ ". " + (vote.secret() ? "The vote is secret" : handsUp(vote.hands().size())) + ", " + s.threshold() + " needed.", WHITE);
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
				// (The two hands are in the middle of the table.)
				text("Raise or lower your hand with the two ✋ buttons by the table (or your hand item).", GREY);
				boolean dead = s.seats().stream().anyMatch(seat -> seat.id() == mySeat() && !seat.alive());
				if (dead && !exile) {
					text("You are dead: this is your one vote. It is spent if your hand is up when the clock reaches you.", GOLD);
				}
			} else {
				text("You have no vote left.", GREY);
			}
		}

		if (!PointingGestures.onlyPoints(s)) {
			gap(4);
			text("Click a player to guess their character; right-click for your own reminder tokens. Only you can see these.", GREY);
		}

		List<String> inbox = s.inbox();
		if (!inbox.isEmpty()) {
			heading("What you've been told");
			for (String line : inbox.subList(Math.max(0, inbox.size() - 8), inbox.size())) {
				text(line, PRIVATE);
			}
		}
	}

	private static final String MAY_NOT_OPEN = "You may not open your eyes.";
	private static final String MAY_WHISPER = "Meanwhile you may /msg anyone.";

	/** A button that has their eyes be that far open. What they see is in the text: it comes out with them. */
	private void eyes(String words, Eyes how, String tip) {
		Snapshot.OwnEyes now = state().eyes();
		quick(words, now.how() == how && now.may() ? CtButton.Style.PRIMARY : CtButton.Style.NORMAL, now.may() ? () -> {
			if (how != Eyes.CLOSED) {
				tabs.openLeft("text");
			}
			ClientState.send(new Action.OpenEyes(how));
		} : null, now.may() ? tip : MAY_NOT_OPEN);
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
			case Gestures.Does.Send(Action.Point(var at)) when at == null && !fingerIsSteady() -> {
			}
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

	/** While they point, or watch with open eyes, the tokens and the buttons stay where they are: what they see is in the text. */
	@Override
	protected boolean newsWaits(Snapshot s) {
		return s.pointing() != null || s.eyes() != null && s.eyes().how() != Eyes.CLOSED;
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
