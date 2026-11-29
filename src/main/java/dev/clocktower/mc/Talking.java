package dev.clocktower.mc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is talking, as this computer hears it: every voice Simple Voice Chat plays here, and this player's own
 * microphone. The grimoire rings a talker's picture in orange, as the app does, and the world shows it too.
 *
 * <p>It is what this player hears, and no more: someone talking in a home across the town, out of earshot, isn't
 * heard here and shows nothing. It is only ever filled on a computer that plays the game with Simple Voice Chat.
 */
public final class Talking {
	private Talking() {
	}

	/**
	 * Voice comes in pieces a fiftieth of a second long. Someone is talking while a piece of theirs came this recently
	 * (milliseconds): long enough to bridge the gaps between words.
	 */
	static final long HOLD = 280;
	/** When they stop, their ring fades for this long. */
	static final long FADE = 240;
	/** This player's own microphone is kept under a name of its own: the voice chat doesn't say whose it is. */
	private static final UUID SELF = new UUID(0, 0);

	/** For each voice: when it began (this stretch of talking), and when it was last heard. */
	private static final Map<UUID, long[]> HEARD = new ConcurrentHashMap<>();

	/** A piece of someone's voice was played here. */
	public static void heard(UUID who) {
		heard(who, System.currentTimeMillis());
	}

	/** This player's own microphone sent a piece of their voice. */
	public static void heardSelf() {
		heard(SELF, System.currentTimeMillis());
	}

	static void heard(UUID who, long now) {
		if (who != null) {
			HEARD.compute(who, (id, was) -> was == null || now - was[1] > HOLD + FADE ? new long[] {now, now} : new long[] {was[0], now});
		}
	}

	/**
	 * How plainly someone's talking shows: 1 while they talk, less and less once they stop, 0 when they are silent.
	 *
	 * @param self true to ask about this player's own microphone
	 */
	public static float level(UUID who, boolean self) {
		return level(self ? SELF : who, System.currentTimeMillis());
	}

	static float level(UUID who, long now) {
		long[] times = who == null ? null : HEARD.get(who);
		if (times == null) {
			return 0;
		}
		long silent = now - times[1];
		if (silent <= HOLD) {
			return 1;
		}
		if (silent >= HOLD + FADE) {
			HEARD.remove(who, times);
			return 0;
		}
		return 1 - (silent - HOLD) / (float) FADE;
	}

	/** Everyone else who is talking now (or just stopped), whoever began first at the top: not this player. */
	public static List<UUID> others() {
		return others(System.currentTimeMillis());
	}

	static List<UUID> others(long now) {
		List<Map.Entry<UUID, long[]>> talking = new ArrayList<>();
		for (Map.Entry<UUID, long[]> entry : HEARD.entrySet()) {
			if (!entry.getKey().equals(SELF) && now - entry.getValue()[1] < HOLD + FADE) {
				talking.add(entry);
			}
		}
		talking.sort(Comparator.<Map.Entry<UUID, long[]>>comparingLong(e -> e.getValue()[0]).thenComparing(Map.Entry::getKey));
		return talking.stream().map(Map.Entry::getKey).toList();
	}

	/** Nobody is talking any more (the player left the world). */
	public static void clear() {
		HEARD.clear();
	}
}
