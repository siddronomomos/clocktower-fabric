package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * A death in the night, shown at dawn at the dead player's seat in one of the {@link NightDeathStyle styles}. Everyone
 * watches it from a camera inside the circle; everything it summoned is gone {@link #NIGHT_END} ticks after it began,
 * and the player is back in their seat. Each style is a class of its own: it writes its scene, and says where that is
 * seen from. One is made for each death.
 */
abstract class NightDeath extends Show {
	/** When a death in the night has finished and its props are gone (less than {@link #EVERY}). */
	static final int NIGHT_END = 92;

	/** One death in the night starts this long after the one before: once that has ended, and a moment has passed. */
	static final int EVERY = NIGHT_END + 8;

	/** A pause after dawn breaks (or after the town is back in the square), before the first of last night's shows. */
	static final int DAWN_PAUSE = 40;

	/**
	 * Last night, at the seats: each death in its style, one after another, then each player who came back to life,
	 * after a pause or at once (see {@link Stage#lastNight}).
	 */
	static void lastNight(CircleStage stage, List<Stage.Died> deaths, List<SeatView> revivals, boolean afterAPause) {
		int at = afterAPause ? DAWN_PAUSE : 0;
		for (Stage.Died died : deaths) {
			of(stage, died.style(), at).play(died.seat());
			at += EVERY;
		}
		for (SeatView seat : revivals) {
			new Revival(stage, at).play(seat);
			at += Revival.EVERY;
		}
	}

	/** Every prop of a death in the night has this tag, plus one for that death. */
	static final String NIGHT = "ct_night";

	/** The tick at which the player is seen to die: their seat keeps its look until then. */
	private final int kills;

	/** A death in the night in a style, yet to be played: it begins {@code delay} ticks from now. */
	static NightDeath of(CircleStage stage, NightDeathStyle style, int delay) {
		return switch (style) {
			case REAPER -> new ReaperDeath(stage, delay);
			case CROWS -> new CrowsDeath(stage, delay);
			case GHOST -> new GhostDeath(stage, delay);
			case CLOCK -> new ClockTowerDeath(stage, delay);
		};
	}

	NightDeath(CircleStage stage, int delay, int kills) {
		super(stage, delay);
		this.kills = kills;
	}

	/** Where the death is seen from, by its seat. */
	abstract Camera camera(Spot s);

	/** What happens at the seat: all it puts there carries {@code tag}, and the player's stand-in is {@code body}. */
	abstract void scene(Spot s, SeatView seat, String tag, String body);

	/** Shows the death at the player's seat. */
	void play(SeatView seat) {
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = NIGHT + "_" + seat.seatId();
		String body = tag + "_body";
		List<String> start = new ArrayList<>(watched(seat, camera(s), NIGHT_END, kills));
		// The voting clock and the words over the middle are out of the picture, and the name over the seat.
		start.addAll(clock(false));
		start.add(seatLabel(seat, false));
		at(0, start);
		scene(s, seat, tag, body);
		vanish(NIGHT_END - 4, body);
		over(NIGHT_END, tag, seat);
	}

	/** The player's stand-in sits in their seat as the day breaks, and acts out their last moments there (the pack's doing: its {@code clip}). */
	List<String> seated(Spot s, SeatView seat, String clip, String tag, String body) {
		return List.of(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, clip, NIGHT, tag, body),
			"ride @e[tag=" + body + ",limit=1] mount " + seatOf(seat));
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
