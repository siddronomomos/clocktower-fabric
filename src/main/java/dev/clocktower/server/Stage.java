package dev.clocktower.server;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * What the game looks like in the world: the circle of cushions, who is dead or
 * marked for execution, the voting clock's hand, executions and sounds. The
 * controller tells the stage what changed and which shows to play; the stage
 * keeps the shows' time, and the controller asks it what it waits for: whether
 * the chat must wait ({@link #chatWaits}), and which tokens have turned over
 * ({@link #tokensTurned}). {@link CircleStage} turns it all into vanilla
 * commands; {@link EmptyStage}, with no world, keeps only the reveals' time.
 */
public interface Stage {
	/**
	 * One seat as the whole table can see it. Nothing secret.
	 *
	 * @param voteNumber when the voting clock counted this player's raised hand, the count it
	 *                   reached with them (1 for the first vote, 2 for the second ...); 0 otherwise
	 */
	record SeatView(int seatId, UUID player, String name, boolean alive, boolean ghostVote, boolean marked,
	                boolean handRaised, int voteNumber) {
		public boolean voteCounted() {
			return voteNumber > 0;
		}
	}

	/**
	 * The voting clock: the hand moves from one seat to the next over {@code moveTicks}, then stops
	 * there until {@code ticks} have passed. {@code countdown} is the second shown before it starts (0 once it moves).
	 */
	record ClockView(int fromSeat, int toSeat, int ticks, int moveTicks, int countdown, int counted, int needed) {
	}

	/**
	 * Everything the stage shows. {@code clock} is null when no clock is running.
	 * {@code nominator} and {@code nominee} are seat ids while a vote is open, otherwise -1:
	 * the clock's short hand points at the nominator and its long hand at the nominee.
	 */
	record View(List<SeatView> seats, ClockView clock, String centre, int nominator, int nominee) {
		public View(List<SeatView> seats, ClockView clock, String centre) {
			this(seats, clock, centre, -1, -1);
		}
	}

	/** One of last night's deaths, as the town is to see it: in the style the game chose for it. */
	record Died(SeatView seat, NightDeathStyle style) {
	}

	/**
	 * A player's character, shown to everyone after the game.
	 *
	 * @param roleId    the character's id (the one acted out: a Drunk's is the Drunk)
	 * @param character the character's name, as it is written over the seat
	 * @param type      "townsfolk", "outsider", "minion", "demon" or "traveller"
	 */
	record Reveal(SeatView seat, String roleId, String character, String type, boolean good) {
	}

	/** A sound one person hears. */
	enum Sound {
		COUNTDOWN("minecraft:block.note_block.hat", 1.0f, 0.8f),
		COUNTDOWN_GO("minecraft:block.note_block.bell", 1.0f, 1.2f),
		HAND_TICK("minecraft:block.note_block.hat", 0.6f, 1.6f),
		VOTE_COUNTED("minecraft:block.note_block.chime", 1.0f, 1.4f),
		VOTE_NOT_COUNTED("minecraft:block.note_block.basedrum", 0.5f, 1.0f),
		CLOCK_DONE("minecraft:block.bell.use", 1.0f, 1.0f),
		NOMINATION("minecraft:block.bell.use", 0.7f, 1.4f),
		NOMINATIONS_OPEN("minecraft:block.bell.use", 1.0f, 1.2f),
		TIMER_WARNING("minecraft:block.note_block.pling", 0.8f, 1.0f),
		/** Someone wants to talk to you. */
		PING("minecraft:block.note_block.bell", 1.0f, 1.6f),
		/** A hand went up (the Storyteller hears it). */
		HAND_UP("minecraft:block.note_block.chime", 0.6f, 1.0f),
		TIME_UP("minecraft:block.bell.use", 1.0f, 0.7f);

		public final String id;
		public final float volume;
		public final float pitch;

		Sound(String id, float volume, float pitch) {
			this.id = id;
			this.volume = volume;
			this.pitch = pitch;
		}
	}

	/** The view changed (seats, deaths, marks, the clock). */
	default void show(View view) {
	}

	/** Seat every player in the game on their cushion. */
	default void seatEveryone(List<SeatView> seats) {
	}

	/** Send every player to the home spot of the seat they sit in (by seat number); a seat without one: its player stays. */
	default void sendHome(List<SeatView> seats) {
	}

	/**
	 * Called every second while players must stay seated (during nominations): anyone who
	 * has stood up is put back on their cushion.
	 */
	default void keepSeated(List<SeatView> seats) {
	}

	/**
	 * Play the execution at the circle's centre, in the given style.
	 *
	 * <p>The order of the calls around it is the controller's to keep. First {@link #executionComing}, before the
	 * town is told anything of it. Then {@link #show}, with the seat as the town now sees it. Then this, in the same
	 * tick: the show draws the seat as it was again before anyone has seen the change, and keeps that look until the
	 * blow falls. (A spared player's seat is drawn without its mark, and keeps that look.) At dusk the town is seated
	 * for the night first: seating leaves alone whoever a show has already taken.
	 */
	default void execution(SeatView seat, boolean dies, ExecutionStyle style) {
	}

	/**
	 * An execution in this style is about to be shown: what the town is told of it waits until its end is seen
	 * ({@link #chatWaits}), so that the chat doesn't give the ending away while everyone is watching it. A show that is
	 * cut ({@link #clear}, {@link #revealCancelled}) has no end to see: nothing waits for it any more.
	 */
	default void executionComing(ExecutionStyle style) {
	}

	/** Whether what the town is told must wait now: an execution is being shown, and its end hasn't been seen yet. */
	default boolean chatWaits() {
		return false;
	}

	/**
	 * Shows last night at the seats: each death in its style, one after another, then each player who came back to
	 * life. After a pause ({@code afterAPause}: dawn has just broken, or the town is back in the square) or at once.
	 * At dawn it comes before {@link #show} has the seats as the town now sees them, so each keeps its old look until
	 * its show gets there; back in the square, or at the Storyteller's button, the seats already look as they are.
	 */
	default void lastNight(List<Died> deaths, List<SeatView> revivals, boolean afterAPause) {
	}

	/** Shows a player coming back to life by day, at their seat. */
	default void revive(SeatView seat) {
	}

	/**
	 * The game is over, and the grimoire is about to be opened: everyone watches what follows as a spectator, with a
	 * stand-in in each seat, and a token lies face down over each of these seats; and the {@code audience} read
	 * across their screens that the game has ended. It lasts until the game is closed ({@link #clear}). Who won, and
	 * who was who, are shown when the Storyteller says ({@link #gameOver}, {@link #reveal}).
	 */
	default void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
	}

	/** After the game: the winning side is shown over the middle of the circle, and across the audience's screens. */
	default void gameOver(boolean goodWon, Collection<UUID> audience) {
	}

	/**
	 * The ending is taken back before anything of it was shown: everything of it goes, and every other show still
	 * playing with it (the execution that ended the game), so the chat waits for none; everyone gets their game mode
	 * back, and the circle is as it was while the game was played.
	 */
	default void revealCancelled() {
	}

	/**
	 * After the game: shows everyone these characters at their seats, one after another round the circle (a single
	 * one at once). Each token turns face up when its reveal's light lands on the seat, and the stand-in there gets up, acts
	 * the character out, and shows its side. Every stage says when each token has turned ({@link #tokensTurned}),
	 * whether or not it has a circle to show it on: the grimoires turn them then.
	 */
	void reveal(List<Reveal> reveals);

	/** The seats whose token has turned over since this was last asked, in the order they turned. */
	List<Integer> tokensTurned();

	/** A short line over someone's hotbar (they walked into a private place, or out of it). */
	default void actionBar(UUID who, String text) {
	}

	/**
	 * Marks a door in the world for a few seconds, so the Storyteller can check it: its name over the doorway, and
	 * a mark on the side that is inside.
	 */
	default void showDoor(String dimension, Settings.Door door, String name) {
	}

	/** Teleports someone (the Storyteller) to a place. */
	default void teleport(UUID who, String dimension, double x, double y, double z) {
	}

	/** Teleports someone to a spot, turned to look along {@code yaw} (Minecraft's: 0 south, 90 west). */
	default void teleport(UUID who, String dimension, double x, double y, double z, float yaw) {
	}

	/**
	 * Teleports someone (the Storyteller) to a seat, wherever it is: onto the floor in front of it, inside the
	 * circle, facing whoever sits there.
	 */
	default void teleportToSeat(UUID who, SeatView seat) {
	}

	/** Whether someone at this spot is in this seat of the circle (sitting in it, or standing on it). */
	default boolean atSeat(SeatView seat, String dimension, double x, double z) {
		return false;
	}

	/**
	 * Gives someone in the game the items that are shortcuts for the mod's screens, if they don't have them: a hand to
	 * raise, the grimoire and a bell to ping someone (the Storyteller: the grimoire only). Nothing they carry is replaced.
	 */
	default void giveItems(UUID player, boolean storyteller) {
	}

	/** Takes those items back (the game ended, or they left it). */
	default void takeItems(UUID player) {
	}

	/**
	 * Whether a seat's player is in a show, now or soon: in its audience, or the one it is about. (The mod on their
	 * computer shows it to them through the show's lens.)
	 */
	default boolean inAShow(int seatId) {
		return false;
	}

	/** Whether who is in a show has changed since this was last asked: everyone is told again when it has. */
	default boolean audienceChanged() {
		return false;
	}

	/**
	 * The game ended: remove the circle's labels and the clock, and forget the tokens still to turn. Every show still
	 * playing is cut, so the chat waits for none ({@link #chatWaits}).
	 */
	default void clear() {
	}

	/** Someone joined the server (whether or not they are in the game). */
	default void playerJoined(UUID player) {
	}

	default void sound(UUID player, Sound sound) {
	}

	/** Called once every server tick: the shows' time passes. */
	default void tick() {
	}

	/** The circle moved or its settings changed: rebuild it. */
	default void settingsChanged(Settings settings) {
	}
}
