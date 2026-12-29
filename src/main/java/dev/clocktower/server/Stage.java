package dev.clocktower.server;

import dev.clocktower.core.EndingSeen;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the game looks like in the world: the circle of cushions, who is dead or
 * marked for execution, the voting clock's hand, executions and sounds. The
 * controller hands the stage the town's view and the scenes the town is to
 * watch; the stage keeps their order and their time, and the controller asks it
 * what the town has seen by now: whether what comes of an execution, an explosion
 * or a pointing is still to be seen ({@link #outcomeUnseen}), how much of the end
 * of the game has been shown ({@link #endingSeen}), and which tokens have turned
 * over ({@link #tokensTurned}). {@link CircleStage} turns it all into vanilla
 * commands; {@link EmptyStage}, with no world, keeps only the reveals' time.
 */
public interface Stage {
	/**
	 * One seat as the whole table can see it. Nothing secret.
	 *
	 * @param voteNumber when the voting clock counted this player's raised hand, the count it reached with them (1 for
	 *                   the first vote, 2 for the second ...; it can be 0 or less, with a vote that takes one away);
	 *                   null otherwise
	 */
	record SeatView(int seatId, UUID player, String name, boolean alive, boolean ghostVote, boolean marked,
	                boolean handRaised, Integer voteNumber) {
		public boolean voteCounted() {
			return voteNumber != null;
		}
	}

	/**
	 * The voting clock: the hand moves from one seat to the next over {@code moveTicks}, then stops
	 * there until {@code ticks} have passed. {@code countdown} is the second shown before it starts (0 once it moves).
	 * {@code secret}: what the vote has come to isn't shown.
	 */
	record ClockView(int fromSeat, int toSeat, int ticks, int moveTicks, int countdown, int counted, int needed, boolean secret) {
	}

	/**
	 * Everything the stage shows, as the town sees it: while it is being shown how somebody dies, as it was before that
	 * ({@link #outcomeUnseen}). {@code clock} is null when no clock is running.
	 * {@code nominator} and {@code nominee} are seat ids while a vote is open, otherwise -1:
	 * the clock's short hand points at the nominator and its long hand at the nominee.
	 * {@code pointing} is null, unless players point at each other in the square: then whom each one points at, by seat.
	 */
	record View(List<SeatView> seats, ClockView clock, String centre, int nominator, int nominee, Map<Integer, Integer> pointing) {
		public View(List<SeatView> seats, ClockView clock, String centre, int nominator, int nominee) {
			this(seats, clock, centre, nominator, nominee, null);
		}

		public View(List<SeatView> seats, ClockView clock, String centre) {
			this(seats, clock, centre, -1, -1);
		}
	}

	/** A player the clock's hand comes to ({@link Scene.ClockStrikes}), and whether they die of it. */
	record Struck(SeatView seat, boolean dies) {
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

	/** The town's view (seats, deaths, marks, the clock): drawn wherever it changed. A scene just handed over plays with it. */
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

	/** Something the town is to watch, handed over whole ({@link #play}). */
	sealed interface Scene {
		/**
		 * An execution by day (the Storyteller's, or one an ability called for), at the circle's centre, in its style.
		 * {@code seat} is the condemned. How it ends is for {@code dies} alone to say, not their look: false when they are
		 * spared, or were dead already.
		 */
		record Executed(SeatView seat, boolean dies, ExecutionStyle style) implements Scene {
		}

		/**
		 * The clock's long hand comes to a player, who goes up in smoke or gets off with a fright. With a blast, a player's chair
		 * blows up first ({@code blownUp}, whatever becomes of them), and from there the hand goes all the way round, to each
		 * of {@code struck}; with none ({@code blownUp} null) it goes to the one player there is in it. It begins once every
		 * show still playing is over, and whoever is at home is back for it.
		 */
		record ClockStrikes(SeatView blownUp, List<Struck> struck) implements Scene {
		}

		/** A player comes back to life by day, at their seat ({@code seat}): once every show still playing is over. */
		record Revived(SeatView seat) implements Scene {
		}

		/**
		 * The day ends: the town sits down ({@code seated}: nobody while everyone is at home), then watches the execution
		 * the day ended with ({@code executed}: null when none). They sit down all the same when it stays day because a
		 * win waits for the Storyteller: they aren't to know that before they have seen it.
		 */
		record Dusk(List<SeatView> seated, Executed executed) implements Scene {
		}

		/**
		 * Last night at the seats: each death in its style, one after another, then each player who came back to life.
		 * After a pause ({@code afterAPause}: dawn has just broken, or the town is back in the square) or at once.
		 */
		record LastNight(List<Died> deaths, List<SeatView> revivals, boolean afterAPause) implements Scene {
		}

		/** Everyone sits down in the circle again, then watches what is left of last night ({@code lastNight}: null when nothing). */
		record BackInTheSquare(List<SeatView> seated, LastNight lastNight) implements Scene {
		}

		/**
		 * The ending is taken back before anyone was revealed and who won was shown: everything of it goes, everyone gets
		 * their game mode back, and the circle is as it was while the game was played, with everyone ({@code seated})
		 * sitting in it again. If it still waited for a show to be over, that show goes on, and nothing follows it.
		 */
		record EndingTakenBack(List<SeatView> seated) implements Scene {
		}
	}

	/**
	 * Plays a scene. The controller hands it over in the call that changed the game for it, before the town is told
	 * anything of it, and then at once the town's view ({@link #show}), changed or not. The order of the rest is the
	 * stage's to keep, all in this tick.
	 *
	 * <p>There is one show at a time: each begins once every show that is playing by now is over.
	 *
	 * <p>As it is handed over: how an execution ends, or whom the clock strikes, is unseen from now until its show gets there
	 * ({@link #outcomeUnseen}), so that neither the chat nor anyone's grimoire gives it away, and so is a revival until its
	 * show begins (the town hears of all of it together, once it has seen the last); each seat of last night's shows keeps
	 * its look until its show gets there; back in the square, everyone sits down first; an ending taken back once it had
	 * begun goes, with every show playing with it, so the town waits for none (one that hadn't begun leaves everything as it
	 * is: {@link Scene.EndingTakenBack}).
	 *
	 * <p>With the view, once it is drawn: at dusk the town sits down, then the execution begins; a revival by day draws its
	 * seat as it was again, before anyone has seen the change, and either keeps its seat's look until the show gets there
	 * (an execution's view is still the one from before it, mark and all, and so its seat tells nothing); after an ending
	 * taken back once it had begun, everyone sits down again. Seating leaves alone whoever a show has already taken.
	 */
	default void play(Scene scene) {
	}

	/**
	 * Whether something is being shown whose end hasn't been seen yet: an execution, an explosion, or the clock striking
	 * whoever was pointed at; or somebody is to be shown coming back to life once that is over. The town knows nothing of it
	 * before that, from the chat or from their screens. A show that is cut ({@link #clear}) has no end to see: nothing waits
	 * for it any more.
	 */
	default boolean outcomeUnseen() {
		return false;
	}

	/**
	 * How much of the end of the game the town may know by now ({@link #revealBegins}, {@link #gameOver}): what is still
	 * to be shown in the square isn't given away by the chat or by anyone's grimoire. A stage that shows none of it holds
	 * nothing back.
	 */
	default EndingSeen endingSeen() {
		return EndingSeen.WINNER;
	}

	/**
	 * The game is over, and the grimoire is about to be opened: everyone, brought back from their homes if they are there,
	 * watches what follows as a spectator from their own seat, with a stand-in in each, and a token lies face down over
	 * each of these seats; and the {@code audience} read across their screens that the game has ended. It lasts until the
	 * game is closed ({@link #clear}). Who won, and who was who, are shown when the Storyteller says ({@link #gameOver},
	 * {@link #reveal}).
	 *
	 * <p>While something is still to be shown, this waits until a tick before the last of it ends, and so do
	 * {@link #gameOver} and {@link #reveal} if they are asked for meanwhile: they begin in that tick, in the order they were
	 * asked for. The end of the game gives nothing of it away, and goes through nothing of it.
	 */
	default void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
	}

	/**
	 * After the game: the winning side is shown over the middle of the circle, once the grimoire lies open there, and
	 * across the audience's screens with it.
	 */
	default void gameOver(boolean goodWon, Collection<UUID> audience) {
	}

	/**
	 * After the game: shows everyone these characters at their seats, one after another round the circle, from when
	 * their tokens lie over their seats (at once, if they do already and nobody asked for before still waits). Whoever
	 * has to wait comes after those asked for before, as far apart. Each token turns face up when its reveal's light
	 * lands on the seat, and the stand-in there gets up, acts the character out, and shows its side. Every stage says when
	 * each token has turned ({@link #tokensTurned}), whether or not it has a circle to show it on: the grimoires turn them
	 * then.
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

	/** Whether a show has taken a seat's player from where they were: one that has begun, not one still to come. */
	default boolean takenByAShow(int seatId) {
		return false;
	}

	/** Whether who is in a show has changed since this was last asked: everyone is told again when it has. */
	default boolean audienceChanged() {
		return false;
	}

	/**
	 * The game ended: remove the circle's labels and the clock, and forget the tokens still to turn. Every show still
	 * playing is cut, so the town waits for none ({@link #outcomeUnseen}).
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
