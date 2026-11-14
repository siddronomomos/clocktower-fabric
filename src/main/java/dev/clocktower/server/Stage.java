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

	/** One seat as the whole table can see it. Nothing secret. */
	record SeatView(int seatId, UUID player, String name, boolean alive, boolean ghostVote, boolean marked,
	                boolean handRaised, boolean voteCounted) {
	}

	/**
	 * The voting clock: the hand moves from one seat to the next over {@code ticks}.
	 * {@code countdown} is the second shown before it starts (0 once it moves).
	 */
	record ClockView(int fromSeat, int toSeat, int ticks, int countdown, int counted, int needed) {
	}

	/** Everything the stage shows. {@code clock} is null when no clock is running. */
	record View(List<SeatView> seats, ClockView clock, String centre) {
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

	/**
	 * Called every second while players must stay seated (during nominations): anyone who
	 * has stood up is put back on their cushion.
	 */
	default void keepSeated(List<SeatView> seats) {
	}

	/** Play the execution at the circle's centre. */
	default void execution(SeatView seat, boolean dies) {
	}

	/** The game ended: remove the circle's labels and the clock. */
	default void clear() {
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
