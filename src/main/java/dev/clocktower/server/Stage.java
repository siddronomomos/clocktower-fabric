package dev.clocktower.server;

import java.util.List;
import java.util.UUID;

/**
 * What the game looks like in the world: the circle of cushions, who is dead or
 * marked for execution, the voting clock's hand, executions and sounds. The
 * controller tells the stage what changed; {@link CircleStage} turns that into
 * vanilla commands. Tests use a stage that only records calls.
 */
public interface Stage {
	/** A stage that shows nothing. */
	Stage NONE = new Stage() {
	};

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

	/** Play the execution at the circle's centre, in the given style. */
	default void execution(SeatView seat, boolean dies, ExecutionStyle style) {
	}

	/**
	 * How many ticks into an execution of this style its end is seen (the condemned dies, or is spared): until then
	 * the chat keeps quiet about it. 0 when no execution would be shown.
	 */
	default int executionOutcomeTicks(ExecutionStyle style) {
		return 0;
	}

	/**
	 * Show a death in the night at the player's seat, in the given style, starting {@code delayTicks} from now
	 * (several deaths play one after another).
	 */
	default void nightDeath(SeatView seat, NightDeathStyle style, int delayTicks) {
	}

	/**
	 * Show a player coming back to life, at their seat, starting {@code delayTicks} from now (at dawn it follows the
	 * night's deaths).
	 */
	default void revive(SeatView seat, int delayTicks) {
	}

	/**
	 * The game is over, and the grimoire is about to be opened: everyone watches what follows as a spectator, with a
	 * stand-in in each seat, and a token lies face down over each of these seats. It lasts until the game is closed
	 * ({@link #clear}). Who won, and who was who, are shown when the Storyteller says ({@link #gameOver},
	 * {@link #reveal}).
	 */
	default void revealBegins(List<SeatView> seats) {
	}

	/** After the game: the winning side is shown over the middle of the circle. */
	default void gameOver(boolean goodWon) {
	}

	/**
	 * The ending is taken back before anything of it was shown: everything of it goes, everyone gets their game mode
	 * back, and the circle is as it was while the game was played.
	 */
	default void revealCancelled() {
	}

	/**
	 * After the game: shows everyone a player's character at their seat, {@code delayTicks} from now. Their token
	 * turns face up, and their stand-in gets up and acts the character out, and then shows its side.
	 *
	 * @param roleId    the character's id
	 * @param character the character's name, as it is written over the seat
	 * @param type      "townsfolk", "outsider", "minion", "demon" or "traveller"
	 */
	default void reveal(SeatView seat, String roleId, String character, String type, boolean good, int delayTicks) {
	}

	/** As {@link #title(UUID, String, String, String)}, staying {@code stayTicks} (and a moment to come and go). */
	default void title(UUID who, String title, String subtitle, String colour, int stayTicks) {
		title(who, title, subtitle, colour);
	}

	/** Large words in the middle of someone's screen, with a smaller line under them. */
	default void title(UUID who, String title, String subtitle, String colour) {
	}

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

	/** The game ended: remove the circle's labels and the clock. */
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

	default void clear() {
	}

	/** Someone joined the server (whether or not they are in the game). */
	default void playerJoined(UUID player) {
	}

	default void sound(UUID player, Sound sound) {
	}

	/** Called every server tick, for animations. */
	default void tick() {
	}

	/** The circle moved or its settings changed: rebuild it. */
	default void settingsChanged(Settings settings) {
	}
}
