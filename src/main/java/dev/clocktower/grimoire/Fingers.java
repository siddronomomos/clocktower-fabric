package dev.clocktower.grimoire;

import dev.clocktower.snapshot.Snapshot;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Whom the players point at, as the table shows it while they do: a finger and a name along each one's token, how many
 * point at each, and a shade over whoever can't be pointed at. While nobody is asked to point there is nothing of it.
 *
 * @param words whom each of them points at: "☞ Bob"
 * @param count how many point at each who is pointed at
 * @param among whom they may point at; empty while nobody may at anyone (they are only told to close their eyes)
 */
public record Fingers(Map<Integer, String> words, Map<Integer, Integer> count, Set<Integer> among) {
	public static final Fingers NONE = new Fingers(Map.of(), Map.of(), Set.of());
	private static final String FINGER = "☞ ";

	/** For this state. */
	public static Fingers of(Snapshot state) {
		Snapshot.Pointing pointing = state.pointing();
		if (pointing == null) {
			return NONE;
		}
		Map<Integer, String> words = new HashMap<>();
		Map<Integer, Integer> count = new HashMap<>();
		pointing.fingers().forEach((from, at) -> state.seats().stream().filter(seat -> seat.id() == at).findFirst().ifPresent(seat -> {
			words.put(from, FINGER + seat.name());
			count.merge(at, 1, Integer::sum);
		}));
		return new Fingers(words, count, Set.copyOf(pointing.among()));
	}

	/** Whether this player can't be pointed at while others can: in a contest, everyone but the two. */
	public boolean isShaded(int seat) {
		return !among.isEmpty() && !among.contains(seat);
	}

	/** Whether every one of these names fits in this much room. */
	public boolean fitIn(double room, ToIntFunction<String> width) {
		return words.values().stream().allMatch(line -> width.applyAsInt(line) <= room);
	}
}
