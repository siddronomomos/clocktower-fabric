package dev.clocktower.server;

import dev.clocktower.server.CircleStage.Playing;
import dev.clocktower.server.Stage.SeatView;

/**
 * A death in the night, shown at dawn at the dead player's seat in one of the {@link NightDeathStyle styles}. Everyone
 * watches it from a camera inside the circle; everything it summoned is gone {@link #NIGHT_END} ticks after it began,
 * and the player is back in their seat. Each style is a class of its own: it writes its scene, and says where that is
 * seen from. One is made for each death.
 */
abstract class NightDeath extends Show {
	/** When a death in the night has finished and its props are gone. */
	static final int NIGHT_END = 92;

	/** A pause after dawn breaks (or after the town is back in the square), before the first of last night's shows. */
	static final int DAWN_PAUSE = 40;

	/** Every prop of a death in the night has this tag, plus one for that death. */
	static final String NIGHT = "ct_night";

	/** The tick at which the player is seen to die: their seat keeps its look until then. */
	final int kills;

	/** A death in the night in a style, yet to be played. */
	static NightDeath of(CircleStage stage, NightDeathStyle style) {
		return switch (style) {
			case REAPER -> new ReaperDeath(stage);
			case CROWS -> new CrowsDeath(stage);
			case GHOST -> new GhostDeath(stage);
			case CLOCK -> new ClockTowerDeath(stage);
		};
	}

	NightDeath(CircleStage stage, int kills) {
		super(stage);
		this.kills = kills;
	}

	/** Where the death is seen from, by its seat. */
	abstract Camera camera(Spot s);

	/** What happens at the seat: all it puts there carries {@code tag}, and the player's stand-in is {@code body}. */
	abstract void scene(Spot s, SeatView seat, String tag, String body);

	/** Shows the death at the player's seat. */
	void play(Playing playing) {
		SeatView seat = playing.about();
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = NIGHT + "_" + seat.seatId();
		String body = tag + "_body";
		watched(playing, camera(s));
		stage.cue(kills, () -> stage.seenToBe(seat.seatId(), false));
		// The voting clock and the words over the middle are out of the picture, and the name over the seat.
		clockOutOfSight();
		at(0, seatLabel(seat, false));
		scene(s, seat, tag, body);
		stage.over(playing, tag);
	}

	/**
	 * The player's soul leaving their body: their own body model again, afloat (the pack's doing). The mod draws a
	 * figure of this name see-through on each player's computer. (A soul coming back, in a revival, has a name of its
	 * own: {@link CircleStage#SOUL_RETURN_NAME}.)
	 */
	String soul(String pos, float yaw, SeatView seat, String... tags) {
		return standIn(pos, yaw, seat, CircleStage.SOUL_NAME, tags);
	}
}
