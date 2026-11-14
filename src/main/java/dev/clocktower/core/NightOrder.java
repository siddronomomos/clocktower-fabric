package dev.clocktower.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds the Storyteller's night sheet for one night: who wakes, in what order.
 *
 * <p>Order comes from the game's {@link NightOrderSheet}. A character on the
 * sheet wakes at its place there. A character not on the sheet but with its own
 * night-order number wakes just before dawn, ordered by that number. Ties (the
 * same character held twice) follow seat order.
 *
 * <p>Characters are woken as the character the player <em>believes</em> they are
 * (so a player misled about their character is still woken and given an
 * ability prompt). If the true character also wakes, it gets its own step.
 * Dead players are kept in the list but flagged, because some abilities still
 * work after death and that is the Storyteller's call.
 */
public final class NightOrder {
	/** Minion and Demon info are only given in games with this many non-Traveller players or more. */
	public static final int EVIL_INFO_MIN_PLAYERS = 7;

	/**
	 * Sort key: {@code slot} is the place on the sheet; characters not on the sheet
	 * share dawn's slot with {@code beforeDawn} set, ordered by {@code fallback}.
	 */
	private record Ranked(int slot, boolean beforeDawn, double fallback, int seatPosition, Pending step) {
	}

	private record Pending(NightStep.Kind kind, String label, String roleId, int seatId, boolean seatDead, String reminder) {
	}

	private NightOrder() {
	}

	/** The night sheet for the current night. */
	public static List<NightStep> tonight(Game game) {
		if (!game.phase().isNight()) {
			throw new GameRuleException("It is not night.");
		}
		return build(game, game.phase() == Phase.FIRST_NIGHT);
	}

	public static List<NightStep> build(Game game, boolean firstNight) {
		NightOrderSheet sheet = game.nightOrderSheet();
		List<String> order = sheet.forNight(firstNight);
		int dawnSlot = order.indexOf(NightOrderSheet.DAWN);
		boolean evilInfo = firstNight && game.nonTravellerCount() >= EVIL_INFO_MIN_PLAYERS;

		List<Ranked> ranked = new ArrayList<>();
		for (int slot = 0; slot < order.size(); slot++) {
			Pending marker = switch (order.get(slot)) {
				case NightOrderSheet.DUSK -> new Pending(NightStep.Kind.DUSK, "Dusk", NightOrderSheet.DUSK, -1, false,
					"Everyone closes their eyes.");
				case NightOrderSheet.DAWN -> new Pending(NightStep.Kind.DAWN, "Dawn", NightOrderSheet.DAWN, -1, false,
					"Wait a few seconds, then call for eyes open.");
				case NightOrderSheet.MINION_INFO -> evilInfo ? new Pending(NightStep.Kind.MINION_INFO, "Minion info",
					NightOrderSheet.MINION_INFO, -1, false, "Wake the Minions together. Show them who the Demon is and each other.") : null;
				case NightOrderSheet.DEMON_INFO -> evilInfo ? new Pending(NightStep.Kind.DEMON_INFO, "Demon info",
					NightOrderSheet.DEMON_INFO, -1, false, "Wake the Demon. Show them their Minions and three good characters not in play.") : null;
				default -> null;
			};
			if (marker != null) {
				ranked.add(new Ranked(slot, false, 0, -1, marker));
			}
		}

		for (RoleDefinition fabled : game.fabled()) {
			addCharacter(ranked, sheet, firstNight, dawnSlot, fabled, fabled.name(), -1, false, -1);
		}

		List<Seat> circle = game.seats();
		for (int position = 0; position < circle.size(); position++) {
			Seat seat = circle.get(position);
			if (!seat.hasRole() || seat.isExiled()) {
				continue;
			}
			addCharacter(ranked, sheet, firstNight, dawnSlot, seat.shownRole(),
				seat.shownRole().name() + " (" + seat.name() + ")", seat.id(), !seat.isAlive(), position);
			if (!seat.trueRole().id().equals(seat.shownRole().id())) {
				addCharacter(ranked, sheet, firstNight, dawnSlot, seat.trueRole(),
					seat.trueRole().name() + " (" + seat.name() + ", true character)", seat.id(), !seat.isAlive(), position);
			}
		}

		ranked.sort(Comparator.comparingInt(Ranked::slot)
			.thenComparing(r -> !r.beforeDawn())
			.thenComparingDouble(Ranked::fallback)
			.thenComparingInt(Ranked::seatPosition));

		List<NightStep> steps = new ArrayList<>(ranked.size());
		for (Ranked r : ranked) {
			Pending p = r.step();
			steps.add(new NightStep(steps.size(), p.kind(), p.label(), p.roleId(), p.seatId(), p.seatDead(), p.reminder()));
		}
		return List.copyOf(steps);
	}

	private static void addCharacter(List<Ranked> out, NightOrderSheet sheet, boolean firstNight, int dawnSlot,
	                                 RoleDefinition role, String label, int seatId, boolean dead, int seatPosition) {
		String reminder = firstNight ? role.firstNightReminder() : role.otherNightReminder();
		Pending step = new Pending(NightStep.Kind.CHARACTER, label, role.id(), seatId, dead, reminder);
		int slot = sheet.indexOf(role.id(), firstNight);
		if (slot >= 0) {
			out.add(new Ranked(slot, false, 0, seatPosition, step));
			return;
		}
		double fallback = firstNight ? role.firstNight() : role.otherNight();
		if (fallback > 0) {
			out.add(new Ranked(dawnSlot, true, fallback, seatPosition, step));
		}
	}
}
