package dev.clocktower.grimoire;

import dev.clocktower.snapshot.Snapshot.NightMessage;
import java.util.List;

/**
 * What a player has yet to see of the night's messages. One that comes waits until they are free to look; then their cards
 * open, or, where the Grimoire is on it, the Grimoire itself. In their cards what came since they last had them open is new.
 * All of it is forgotten once the messages are gone, at dawn.
 */
public final class NightInbox {
	/** What opens for the player. */
	public sealed interface Opens {
		record Nothing() implements Opens {
		}

		/** Their night cards, at what is new. */
		record Cards() implements Opens {
		}

		/** The Grimoire that came with this message, over their cards. */
		record TheGrimoire(NightMessage message) implements Opens {
		}
	}

	private boolean waiting;
	/** The newest message something has opened for, and the newest they have had in their open cards; 0 for none. */
	private int opened;
	private int read;

	/** A message has come. */
	public void arrived() {
		waiting = true;
	}

	/** Whether one has come that nothing has opened for yet. */
	public boolean isWaiting() {
		return waiting;
	}

	/**
	 * What opens now, with these messages there tonight.
	 *
	 * @param free whether the player isn't in the middle of something: while they are, what has come waits
	 */
	public Opens next(List<NightMessage> tonight, boolean free) {
		if (tonight.isEmpty()) {
			waiting = false;
			opened = 0;
			read = 0;
		}
		if (!waiting || !free) {
			return new Opens.Nothing();
		}
		waiting = false;
		int before = opened;
		opened = tonight.getLast().id();
		return tonight.reversed().stream().filter(message -> message.id() > before && message.grimoire() != null).findFirst()
			.<Opens>map(Opens.TheGrimoire::new).orElseGet(Opens.Cards::new);
	}

	/**
	 * The player has all of tonight's messages in their open cards now.
	 *
	 * @return the last one that isn't new to them (0 if all are)
	 */
	public int read(List<NightMessage> tonight) {
		int before = read;
		read = tonight.isEmpty() ? 0 : tonight.getLast().id();
		return before;
	}
}
