package dev.clocktower.server;

/**
 * Whether one step of someone's walk went through a doorway, and which way; and the doorway someone stands in.
 *
 * <p>A {@link Settings.Door door} is the middle of a doorway's floor, the side of it the house is on, and its width.
 * The doorway stands across the way in: walking through it towards the house is going in, the other way coming out.
 * A house is taken to have no other way in or out, so whoever has gone in is inside until they come out.
 */
public final class Doors {
	/** What a step did at a door. */
	public enum Crossing {
		NONE, IN, OUT
	}

	/** A step longer than this (in blocks) is a teleport, not a walk: it is never a crossing. */
	public static final double MAX_STEP = 6;
	/**
	 * How far past the middle of the doorway someone must be to have gone in, or come out. Standing in the doorway
	 * and shuffling about doesn't flip them in and out.
	 */
	private static final double PAST = 0.25;
	/** How far beyond the doorway's width a crossing still counts (a player is 0.6 wide). */
	private static final double SLACK = 0.3;

	private Doors() {
	}

	/** What the step from {@code from} to {@code to} did at this door. */
	public static Crossing crossing(Settings.Door door, Players.Location from, Players.Location to) {
		if (door == null || !from.dimension().equals(to.dimension())) {
			return Crossing.NONE;
		}
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		if (dx * dx + dy * dy + dz * dz > MAX_STEP * MAX_STEP) {
			return Crossing.NONE;
		}
		double[] in = towards(door.inside());
		// How far into the house each end of the step is (negative: outside).
		double before = (from.x() - door.x()) * in[0] + (from.z() - door.z()) * in[1];
		double after = (to.x() - door.x()) * in[0] + (to.z() - door.z()) * in[1];
		Crossing crossing;
		double line;
		if (before < PAST && after >= PAST) {
			crossing = Crossing.IN;
			line = PAST;
		} else if (before >= -PAST && after < -PAST) {
			crossing = Crossing.OUT;
			line = -PAST;
		} else {
			return Crossing.NONE;
		}
		// Where the step met that line: it must be within the doorway, not round the side of the house or over it.
		double t = after == before ? 0 : (line - before) / (after - before);
		double x = from.x() + t * dx;
		double y = from.y() + t * dy;
		double z = from.z() + t * dz;
		double along = (x - door.x()) * -in[1] + (z - door.z()) * in[0];
		if (Math.abs(along) > door.width() / 2.0 + SLACK || y < door.y() - 1.5 || y > door.y() + 3) {
			return Crossing.NONE;
		}
		return crossing;
	}

	/**
	 * The doorway someone stands in: the house is on the side they are looking at, and the doorway is as wide as the gap
	 * they stand in (a double door is two blocks, a gate may be more), measured to the walls on either side.
	 */
	static Settings.Door doorway(Players players, Players.Location at) {
		Settings.Pos spot = at.blockMiddle();
		String inside = sideFacing(at.yaw());
		double[] in = towards(inside);
		// Along the doorway, to their left and right.
		double[] along = {-in[1], in[0]};
		int before = openBeside(players, at, spot, along, -1);
		int after = openBeside(players, at, spot, along, 1);
		if (1 + before + after > Settings.WIDEST_DOOR) {
			// Too wide to be a doorway (a street between two houses): just the block they stand in, as it would be in the open.
			before = 0;
			after = 0;
		}
		double shift = (after - before) / 2.0;
		return new Settings.Door(spot.x() + along[0] * shift, spot.y(), spot.z() + along[1] * shift, inside, 1 + before + after);
	}

	/** How far to each side of someone in a doorway its wall is looked for. */
	private static final int DOOR_REACH = Settings.WIDEST_DOOR - 1;

	/**
	 * How many blocks beside someone a person could also walk through, up to the wall. With no wall within reach on that
	 * side it isn't a doorway's edge at all (they stand in the open, or on the step): none.
	 */
	private static int openBeside(Players players, Players.Location at, Settings.Pos spot, double[] along, int way) {
		for (int n = 1; n <= DOOR_REACH; n++) {
			if (!players.fits(at.dimension(), spot.x() + along[0] * way * n, at.y(), spot.z() + along[1] * way * n)) {
				return n - 1;
			}
		}
		return 0;
	}

	/** The way into the house, as a step along x and z, for a side ("north" is towards smaller z). */
	static double[] towards(String side) {
		return switch (side) {
			case "north" -> new double[] {0, -1};
			case "south" -> new double[] {0, 1};
			case "east" -> new double[] {1, 0};
			default -> new double[] {-1, 0};
		};
	}

	/** The side someone looking along this yaw faces: in Minecraft 0 is south, 90 west, 180 north, 270 east. */
	public static String sideFacing(float yaw) {
		return switch (Math.floorMod(Math.round(yaw / 90f), 4)) {
			case 0 -> "south";
			case 1 -> "west";
			case 2 -> "north";
			default -> "east";
		};
	}
}
