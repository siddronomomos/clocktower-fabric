package dev.clocktower.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The order characters wake in at night: the Storyteller's night sheet for one
 * night (who wakes, in what order), and the order a script's characters wake in.
 *
 * <p>Order comes from a {@link NightOrderSheet}. A character on the
 * sheet wakes at its place there. A character not on the sheet but with its own
 * night-order number wakes just before dawn, ordered by that number. On the
 * Storyteller's night sheet, characters that tie (the same character held twice,
 * or the same number) wake with the Fabled and Loric and the ones that are nobody's first, then in seat order.
 *
 * <p>Characters are woken as the character the player <em>believes</em> they are
 * (so a player misled about their character is still woken and given an
 * ability prompt). Their true character is the Storyteller's to remember: it gets
 * no step. Dead players are kept in the list but flagged, because some abilities
 * still work after death and that is the Storyteller's call.
 */
public final class NightOrder {
	/**
	 * A line of a script's night order: a character that wakes, or a marker (dusk, the Minion and Demon info, dawn),
	 * which has no id or type.
	 */
	public record Entry(NightStep.Kind kind, String id, String name, CharacterType type, String reminder) {
	}

	/**
	 * A line and its sort key: {@code slot} is the place on the sheet; characters not on the sheet
	 * share dawn's slot with {@code beforeDawn} set, ordered by {@code fallback}. Lines with the
	 * same key keep the order they were added in.
	 */
	private record Ranked<T>(int slot, boolean beforeDawn, double fallback, T line) {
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

	private static List<NightStep> build(Game game, boolean firstNight) {
		NightOrderSheet sheet = game.nightOrderSheet();
		List<String> order = sheet.forNight(firstNight);
		int dawnSlot = order.indexOf(NightOrderSheet.DAWN);
		// (In a small game the Demon still learns who the Marionette or the Lunatic is.)
		boolean minionInfo = firstNight && game.evilInfo().isForAGameThisLarge();
		boolean demonInfo = minionInfo || firstNight && game.evilInfo().isOnlyWhoIsApart();

		List<Ranked<Pending>> ranked = new ArrayList<>();
		for (int slot = 0; slot < order.size(); slot++) {
			boolean given = order.get(slot).equals(NightOrderSheet.MINION_INFO) ? minionInfo : demonInfo;
			Entry marker = marker(order.get(slot), given, false);
			if (marker != null) {
				ranked.add(new Ranked<>(slot, false, 0,
					new Pending(marker.kind(), marker.name(), order.get(slot), -1, false, marker.reminder())));
			}
		}

		for (RoleDefinition role : Stream.concat(game.fabled().stream(), game.nobodys().stream()).toList()) {
			addCharacter(ranked, sheet, firstNight, dawnSlot, role,
				new Pending(NightStep.Kind.CHARACTER, role.name(), role.id(), -1, false, reminder(role, firstNight)));
		}

		// In circle order, so that the same character held twice wakes in seat order.
		for (Seat seat : game.seats()) {
			if (!seat.hasRole() || seat.isExiled()) {
				continue;
			}
			RoleDefinition role = seat.shownRole();
			addCharacter(ranked, sheet, firstNight, dawnSlot, role, new Pending(NightStep.Kind.CHARACTER,
				role.name() + " (" + seat.name() + ")", role.id(), seat.id(), !seat.isAlive(), reminder(role, firstNight)));
		}

		List<NightStep> steps = new ArrayList<>(ranked.size());
		for (Pending p : inOrder(ranked)) {
			steps.add(new NightStep(steps.size(), p.kind(), p.label(), p.roleId(), p.seatId(), p.seatDead(), p.reminder()));
		}
		return List.copyOf(steps);
	}

	/**
	 * The order these characters wake in on the first night or on the others, by this sheet: each character once (the
	 * first time it is given), with the markers in their places. Characters with the same number keep the order they
	 * are given in. The Minion and Demon info are on every first night's list, and their words say when they are given.
	 */
	public static List<Entry> forCharacters(NightOrderSheet sheet, List<RoleDefinition> characters, boolean firstNight) {
		List<String> order = sheet.forNight(firstNight);
		int dawnSlot = order.indexOf(NightOrderSheet.DAWN);
		List<Ranked<Entry>> ranked = new ArrayList<>();
		for (int slot = 0; slot < order.size(); slot++) {
			Entry marker = marker(order.get(slot), firstNight, true);
			if (marker != null) {
				ranked.add(new Ranked<>(slot, false, 0, marker));
			}
		}
		Set<String> seen = new HashSet<>();
		for (RoleDefinition role : characters) {
			if (seen.add(role.id())) {
				addCharacter(ranked, sheet, firstNight, dawnSlot, role,
					new Entry(NightStep.Kind.CHARACTER, role.id(), role.name(), role.type(), reminder(role, firstNight)));
			}
		}
		return inOrder(ranked);
	}

	/**
	 * The marker with this id, or null for a character's id. Without {@code evilInfo} there is no Minion or Demon info;
	 * on a script's list ({@code scriptWide}) their words say how many players they need.
	 */
	private static Entry marker(String id, boolean evilInfo, boolean scriptWide) {
		String wake = scriptWide ? "With " + EvilInfo.MIN_PLAYERS + " or more players, wake" : "Wake";
		return switch (id) {
			case NightOrderSheet.DUSK -> new Entry(NightStep.Kind.DUSK, null, "Dusk", null, "Everyone closes their eyes.");
			case NightOrderSheet.DAWN -> new Entry(NightStep.Kind.DAWN, null, "Dawn", null,
				"Wait a few seconds, then call for eyes open.");
			case NightOrderSheet.MINION_INFO -> evilInfo ? new Entry(NightStep.Kind.MINION_INFO, null, "Minion info", null,
				wake + " the Minions together. Show them who the Demon is and each other.") : null;
			case NightOrderSheet.DEMON_INFO -> evilInfo ? new Entry(NightStep.Kind.DEMON_INFO, null, "Demon info", null,
				wake + " the Demon. Show them their Minions and three good characters not in play.") : null;
			default -> null;
		};
	}

	/**
	 * Puts a character's line at its place on the sheet or, if the sheet leaves it out but it has a night-order number
	 * of its own, just before dawn.
	 */
	private static <T> void addCharacter(List<Ranked<T>> out, NightOrderSheet sheet, boolean firstNight, int dawnSlot,
	                                     RoleDefinition role, T line) {
		int slot = sheet.indexOf(role.id(), firstNight);
		if (slot >= 0) {
			out.add(new Ranked<>(slot, false, 0, line));
			return;
		}
		double fallback = firstNight ? role.firstNight() : role.otherNight();
		if (fallback > 0) {
			out.add(new Ranked<>(dawnSlot, true, fallback, line));
		}
	}

	private static String reminder(RoleDefinition role, boolean firstNight) {
		return firstNight ? role.firstNightReminder() : role.otherNightReminder();
	}

	private static <T> List<T> inOrder(List<Ranked<T>> ranked) {
		ranked.sort(Comparator.<Ranked<T>>comparingInt(Ranked::slot)
			.thenComparing(r -> !r.beforeDawn())
			.thenComparingDouble(Ranked::fallback));
		return ranked.stream().map(Ranked::line).toList();
	}
}
