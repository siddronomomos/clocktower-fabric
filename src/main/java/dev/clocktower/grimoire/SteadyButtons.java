package dev.clocktower.grimoire;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Buttons that keep their places while what they do changes: the one that started a vote's clock cancels that vote a
 * moment later, a warning's "Do it anyway" comes up where the button was that it warns of. A button whose words have just
 * changed takes no press for a moment, as the second half of a double click was meant for what was there.
 */
public final class SteadyButtons {
	/** How long that is, in milliseconds. */
	public static final long MOMENT = 500;

	private final LongSupplier clock;
	/** What each place says, and since when; null until there has been anything. */
	private List<String> words;
	private final List<Long> since = new ArrayList<>();

	/** @param clock the time in milliseconds */
	public SteadyButtons(LongSupplier clock) {
		this.clock = clock;
	}

	/** The places say this now, in order; none while there are no buttons. (The first time they are asked, what is there has been there.) */
	public void show(List<String> now) {
		long time = clock.getAsLong();
		for (int i = 0; i < now.size(); i++) {
			boolean isNew = words != null && (i >= words.size() || !words.get(i).equals(now.get(i)));
			if (i >= since.size()) {
				since.add(isNew ? time : time - MOMENT);
			} else if (isNew) {
				since.set(i, time);
			}
		}
		words = List.copyOf(now);
	}

	/** Whether the button in this place takes a press by now. */
	public boolean takes(int place) {
		return place < since.size() && clock.getAsLong() - since.get(place) >= MOMENT;
	}
}
