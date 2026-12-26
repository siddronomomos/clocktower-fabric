package dev.clocktower.server;

import dev.clocktower.core.Game;
import dev.clocktower.core.Phase;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The sky over everyone in one game: midnight while it is night in the game, noon by day and for its ending. When the
 * game goes from one to the other the sun goes down, or comes up, in {@link #TURN} ticks.
 *
 * <p>Only the people of the game see it. The world keeps its own time: nothing in it (mobs, beds, crops) goes by this
 * sky, and whoever leaves the game has the world's own back.
 */
final class Sky {
	/** The ticks of one day and night. */
	static final int DAY = 24000;
	static final int NOON = 6000;
	static final int MIDNIGHT = 18000;
	/** How long the sun takes: half way through the dawn it is broad daylight, as the shows of the night's deaths begin. */
	static final int TURN = 2 * NightDeath.DAWN_PAUSE;
	/** How often a sky that stands still is sent again: Minecraft sends the world's own now and then (on a respawn, say). */
	static final int AGAIN = 20;

	private final Game game;
	private final Supplier<Stage> stage;
	private final Supplier<Players> players;
	private final Messenger messenger;
	/** Who sees this sky now. */
	private final Set<UUID> under = new LinkedHashSet<>();
	/** Where the sun last set out from, and where it was going, in ticks of the overworld's clock. */
	private double from;
	private long to;
	/** The ticks since it set out: from {@link #TURN} on, it stands still. */
	private int ticks;

	Sky(Game game, Supplier<Stage> stage, Supplier<Players> players, Messenger messenger) {
		this.game = game;
		this.stage = stage;
		this.players = players;
		this.messenger = messenger;
	}

	/** Every tick, with the people in the game now. Until it starts they see the world's own sky. */
	void tick(Collection<UUID> people) {
		List.copyOf(under).stream().filter(person -> !people.contains(person)).forEach(this::giveBack);
		if (game.publicPhase() == Phase.SETUP) {
			to = players.get().worldTime();
			from = to;
			return;
		}
		// The sun stays up while the town still watches the day's execution.
		boolean watching = game.seats().stream().anyMatch(seat -> stage.get().inAShow(seat.id()));
		int wanted = game.publicPhase().isNight() && !watching ? MIDNIGHT : NOON;
		if (Math.floorMod(to, DAY) != wanted) {
			setOut(wanted);
		}
		double now = at(ticks);
		boolean toAll = ticks <= TURN || ticks % AGAIN == 0;
		for (UUID person : people) {
			if (under.add(person) || toAll) {
				messenger.sky(person, now, at(ticks + 1) - now);
			}
		}
		ticks++;
	}

	/** The game is closed: everyone has the world's own sky back. */
	void close() {
		List.copyOf(under).forEach(this::giveBack);
	}

	private void giveBack(UUID person) {
		under.remove(person);
		messenger.worldSky(person);
	}

	/** From where it is now, on to the next noon or midnight; back to it when that one has only just passed. */
	private void setOut(int wanted) {
		from = at(ticks);
		long here = (long) from;
		int ahead = Math.floorMod(wanted - here, DAY);
		to = here + (ahead > DAY * 3 / 4 ? ahead - DAY : ahead);
		ticks = 0;
	}

	/** Where the sun is so many ticks after it set out: it starts slowly and comes to rest slowly. */
	private double at(int ticks) {
		double way = Math.min(1, (double) ticks / TURN);
		return from + (to - from) * way * way * (3 - 2 * way);
	}
}
