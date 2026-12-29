package dev.clocktower.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.clocktower.action.NumberSetting;
import dev.clocktower.action.NumberSetting.Range;
import dev.clocktower.action.SettingsChange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Clocktower's settings, kept in two files: how big the circle is and how fast the voting clock moves in the server's
 * {@code config/clocktower/settings.json}; where the circle's centre (the town square) is, and where each seat and
 * each player's home is, in the world's own {@link #WORLD_FILE_NAME}.
 *
 * <pre>{
 *   "circle": {"placed": true, "dimension": "minecraft:overworld", "x": 0.5, "y": 64, "z": 0.5,
  *              "radius": 0, "cushion": "red", "deadCushion": "gray",
  *              "seats": [{"x": 3.5, "y": 64, "z": 0.5}, null], "homes": [{"x": 40.5, "y": 70, "z": 12.5, "yaw": 180}],
  *              "doors": [{"x": 40.5, "y": 70, "z": 9.5, "inside": "south", "width": 1}]},
  *   "places": [{"name": "Graveyard", "door": {"x": -12.5, "y": 64, "z": 30.5, "inside": "east", "width": 2}}],
 *   "vote": {"moveSeconds": 0.6, "pauseSeconds": 0.4, "countdownSeconds": 3},
 *   "day": {"discussionMinutes": 5, "nominationMinutes": 5},
 *   "execution": {"animation": true, "style": "random"},
 *   "nightDeaths": {"automatic": true, "style": "random"},
 *   "clock": {"drawn": true}
 * }</pre>
 *
  * <p>Seats go round a circle around the centre unless a seat has its own place in
  * {@code seats} (index 0 is seat 1; {@code null} means "on the circle"), so any map
  * works: benches, a hall, a table. {@code homes} are where each seat's player goes at
  * night when the Storyteller sends everyone home. {@code doors} are the doors of those homes (by seat, like the
  * homes), and {@code places} the public places with a door of their own: walking through a door puts a player in
  * that place's private voice group (homes at night, places by day; see docs/VOICECHAT.md).
  *
  * <p>{@code nightDeaths}: how the night's deaths are shown at dawn ({@link NightDeathStyle}); with
  * {@code automatic} false, only when the Storyteller presses "Show night deaths".
  * {@code clock.drawn}: the clock's hands and hub are the mod's own pixel art (players need the client mod or
  * the animation pack to see them); false uses gold and netherite blocks, which everyone sees.
  *
  * <p>{@code radius} 0 means "fit the number of players". {@code y} is the floor
 * the cushions sit on. Day times are in minutes; 0 means no time limit. Wrong values are replaced by the defaults and reported.
 */
public record Settings(Circle circle, Vote vote, Day day, boolean executionAnimation, String executionStyle,
                       NightDeaths nightDeaths, boolean drawnClock, Town town) {
	public static final String FILE_NAME = "settings.json";
	/** Where a place in the world can be, along the ground and up from it. */
	private static final Range ACROSS = new Range(-3.0e7, 3.0e7);
	private static final Range HEIGHT = new Range(-2048, 2048);
	private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	/** Writes the files, and turns a change into JSON: a NaN or an infinity as it was sent, for the checks to refuse. */
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues().create();

	/** How deaths in the night are shown at dawn: by themselves, or when the Storyteller asks; in which style. */
	public record NightDeaths(boolean automatic, String style) {
	}

	/**
	 * A place in the world: the floor a seat's cushion stands on, or where a player stands at home. A home also keeps
	 * the way its player looks on arriving ({@code yaw}: Minecraft's, 0 south, 90 west, 180 north, 270 east): the way
	 * the Storyteller looked when they set the spot. With none (a seat; a home from an older file) the player is left
	 * looking as they were.
	 */
	public record Pos(double x, double y, double z, Float yaw) {
		public Pos(double x, double y, double z) {
			this(x, y, z, null);
		}

		/** The same place, looking this way: in whole degrees, from 0 to 359. */
		public Pos facing(double degrees) {
			return new Pos(x, y, z, (float) Math.floorMod(Math.round(degrees), 360L));
		}
	}

	/** The most seats or homes kept (more than any game has). */
	public static final int MAX_PLACES = 30;
	/** The most public places (a graveyard, a church...) kept. */
	public static final int MAX_NAMED_PLACES = 20;
	public static final int MAX_PLACE_NAME = 24;
	/** The sides of a doorway a house can be on. */
	public static final List<String> SIDES = List.of("north", "east", "south", "west");

	/**
	 * A doorway: the middle of its floor, the side of it the house is on ("north", "east", "south" or "west"), and
	 * how many blocks wide it is. Whoever walks through it towards {@code inside} goes in; the other way, comes out
	 * (see {@link Doors}).
	 */
	public record Door(double x, double y, double z, String inside, int width) {
	}

	/** The widest a doorway can be, in blocks. */
	public static final int WIDEST_DOOR = 5;

	/** A public place where people can talk privately by day (a graveyard, a church...): its name and its door. */
	public record Place(String name, Door door) {
	}

	/**
	 * The doors of the town: each seat's home door (by seat index, like the homes; a missing or null entry means the
	 * home has none), and the public places.
	 */
	public record Town(List<Door> doors, List<Place> places) {
		public Town {
			doors = Collections.unmodifiableList(new ArrayList<>(doors == null ? List.of() : doors));
			places = List.copyOf(places == null ? List.of() : places);
		}

		/** The door of the home of the player in this seat, or null if it has none. */
		public Door door(int index) {
			return index >= 0 && index < doors.size() ? doors.get(index) : null;
		}

		public boolean isEmpty() {
			return places.isEmpty() && doors.stream().noneMatch(Objects::nonNull);
		}

		/** Sets a seat's home door, or removes it with null. */
		public Town withDoor(int index, Door door) {
			if (index < 0 || index >= MAX_PLACES) {
				throw new IllegalArgumentException("seat index " + index);
			}
			List<Door> copy = new ArrayList<>(doors);
			while (copy.size() <= index) {
				copy.add(null);
			}
			copy.set(index, door);
			while (!copy.isEmpty() && copy.getLast() == null) {
				copy.removeLast();
			}
			return new Town(copy, places);
		}

		public Optional<Place> place(String name) {
			return places.stream().filter(p -> p.name().equalsIgnoreCase(name == null ? "" : name.strip())).findFirst();
		}

		/** Adds a place, or moves the door of the one that has this name already. */
		public Town withPlace(Place place) {
			List<Place> copy = new ArrayList<>(places);
			copy.removeIf(p -> p.name().equalsIgnoreCase(place.name()));
			copy.add(place);
			return new Town(doors, copy);
		}

		public Town withoutPlace(String name) {
			List<Place> copy = new ArrayList<>(places);
			copy.removeIf(p -> p.name().equalsIgnoreCase(name));
			return new Town(doors, copy);
		}
	}

	/**
	 * Where the circle is. Not placed until the Storyteller builds it. {@code seats} and
	 * {@code homes} are by seat index; a missing or null entry means none (for a seat: on the circle).
	 */
	public record Circle(boolean placed, String dimension, double x, double y, double z, double radius,
	                     String cushion, String deadCushion, List<Pos> seats, List<Pos> homes) {
		public Circle {
			seats = Collections.unmodifiableList(new ArrayList<>(seats == null ? List.of() : seats));
			homes = Collections.unmodifiableList(new ArrayList<>(homes == null ? List.of() : homes));
		}

		public Circle(boolean placed, String dimension, double x, double y, double z, double radius,
		              String cushion, String deadCushion) {
			this(placed, dimension, x, y, z, radius, cushion, deadCushion, List.of(), List.of());
		}

		/** The seat's own place, or null if it sits on the circle. */
		public Pos seat(int index) {
			return index >= 0 && index < seats.size() ? seats.get(index) : null;
		}

		/** The home of the player in this seat, or null if it has none. */
		public Pos home(int index) {
			return index >= 0 && index < homes.size() ? homes.get(index) : null;
		}

		public boolean hasCustomSeats() {
			return seats.stream().anyMatch(Objects::nonNull);
		}

		public Circle withSeat(int index, Pos pos) {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, set(seats, index, pos), homes);
		}

		public Circle withHome(int index, Pos pos) {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, seats, set(homes, index, pos));
		}

		/** Every seat back on the circle. */
		public Circle withoutCustomSeats() {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, List.of(), homes);
		}

		private static List<Pos> set(List<Pos> list, int index, Pos pos) {
			if (index < 0 || index >= MAX_PLACES) {
				throw new IllegalArgumentException("seat index " + index);
			}
			List<Pos> copy = new ArrayList<>(list);
			while (copy.size() <= index) {
				copy.add(null);
			}
			copy.set(index, pos);
			while (!copy.isEmpty() && copy.getLast() == null) {
				copy.removeLast();
			}
			return copy;
		}
		/** The radius used for this many seats: the configured one, or one that fits them. */
		public double radiusFor(int seats) {
			if (radius > 0) {
				return radius;
			}
			return Math.max(3.0, seats * 1.4 / (2 * Math.PI) + 1.5);
		}

		/**
		 * Where the seat at {@code index} of {@code count} is: {x, y, z} of the floor its cushion stands on. A seat with its
		 * own place is there; the others are on the circle, clockwise from north.
		 */
		double[] place(int index, int count) {
			Pos own = seat(index);
			if (own != null) {
				return new double[] {own.x(), own.y(), own.z()};
			}
			double angle = 2 * Math.PI * index / count;
			double r = radiusFor(count);
			return new double[] {x + r * Math.sin(angle), y, z - r * Math.cos(angle)};
		}

		/** Someone this many degrees off the way a player looks, to either side, over them or before their feet, isn't whom they look at. */
		private static final double LOOKED_AT = 15;
		/** How high over a seat's floor the name of whoever sits there ends. */
		private static final double NAME = 3.1;
		/** Nobody looks at the seat they are in. */
		private static final double OWN_SEAT = 0.9;

		/**
		 * The seat of {@code count} that somebody standing or sitting there looks at: the one nearest to the way they look,
		 * at their feet or at the name over their head all the same; empty when none is near it, when they look at the floor
		 * or the sky, or are somewhere else altogether.
		 */
		OptionalInt lookedAt(Players.Location from, int count) {
			if (!placed || !dimension.equals(from.dimension())) {
				return OptionalInt.empty();
			}
			int nearest = -1;
			double least = LOOKED_AT;
			for (int i = 0; i < count; i++) {
				double[] seat = place(i, count);
				double dx = seat[0] - from.x();
				double dz = seat[2] - from.z();
				double beside = Math.abs(((CircleStage.yawToward(dx, dz) - from.yaw()) % 360 + 540) % 360 - 180);
				double far = Math.hypot(dx, dz);
				// (From their feet up to their name it is all them.)
				double eyes = from.y() + from.eyes() - seat[1];
				double over = Math.max(0, Math.max(Math.toDegrees(Math.atan2(eyes - NAME, far)) - from.pitch(), from.pitch() - Math.toDegrees(Math.atan2(eyes, far))));
				double off = Math.hypot(beside, over);
				if (far > OWN_SEAT && off <= least) {
					least = off;
					nearest = i;
				}
			}
			return nearest < 0 ? OptionalInt.empty() : OptionalInt.of(nearest);
		}

		public Circle at(String newDimension, double newX, double newY, double newZ) {
			return new Circle(true, newDimension, newX, newY, newZ, radius, cushion, deadCushion, seats, homes);
		}
	}

	/**
	 * How the voting clock moves: {@code moveSeconds} to go from one player to the next, then
	 * {@code pauseSeconds} stopped at each player. These are the defaults for new games; the
	 * Storyteller can change them during a game.
	 */
	public record Vote(double moveSeconds, double pauseSeconds, int countdownSeconds) {
		public int moveTicks() {
			return Math.max(1, (int) Math.round(moveSeconds * 20));
		}

		public int pauseTicks() {
			return Math.max(0, (int) Math.round(pauseSeconds * 20));
		}

		/** Moving plus stopping, for one player. */
		public int ticksPerPlayer() {
			return moveTicks() + pauseTicks();
		}
	}

	/**
	 * How long each part of the day lasts by default; the Storyteller can change it during the game.
	 * 0 means no time limit.
	 */
	public record Day(double discussionMinutes, double nominationMinutes) {
		public int discussionSeconds() {
			return (int) Math.round(discussionMinutes * 60);
		}

		public int nominationSeconds() {
			return (int) Math.round(nominationMinutes * 60);
		}
	}

	public static Settings defaults() {
		return new Settings(new Circle(false, "minecraft:overworld", 0.5, 64, 0.5, 0, "red", "gray"),
			new Vote(0.6, 0.4, 3), new Day(5, 5), true, ExecutionStyle.RANDOM, new NightDeaths(true, NightDeathStyle.RANDOM), true,
			new Town(List.of(), List.of()));
	}

	public Settings withCircle(Circle newCircle) {
		return new Settings(newCircle, vote, day, executionAnimation, executionStyle, nightDeaths, drawnClock, town);
	}

	public Settings withTown(Town newTown) {
		return new Settings(circle, vote, day, executionAnimation, executionStyle, nightDeaths, drawnClock, newTown);
	}

	/** Reads settings, falling back to the default for anything missing or wrong (listed in {@code problems}). */
	public static Settings parse(String json, List<String> problems) {
		return parse(json, defaults(), problems);
	}

	/** Reads settings, falling back to {@code d}'s for anything missing or wrong (listed in {@code problems}). */
	private static Settings parse(String json, Settings d, List<String> problems) {
		JsonObject root;
		try {
			root = JsonParser.parseString(json).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			problems.add(FILE_NAME + " couldn't be read (" + e.getMessage() + "); using the defaults.");
			return d;
		}
		JsonObject c = object(root, "circle");
		JsonObject v = object(root, "vote");
		JsonObject e = object(root, "execution");
		JsonObject dy = object(root, "day");
		JsonObject nd = object(root, "nightDeaths");
		JsonObject ck = object(root, "clock");
		Circle dc = d.circle();
		Circle circle = new Circle(
			bool(c, "placed", dc.placed()),
			block(c, "dimension", dc.dimension(), problems),
			number(c, "x", dc.x(), ACROSS, problems),
			number(c, "y", dc.y(), HEIGHT, problems),
			number(c, "z", dc.z(), ACROSS, problems),
			number(c, NumberSetting.RADIUS, dc.radius(), problems),
			colour(c, "cushion", dc.cushion(), problems),
				colour(c, "deadCushion", dc.deadCushion(), problems),
				places(c, "seats", problems),
				places(c, "homes", problems));
		// Older files have one "secondsPerPlayer": 60% of it moving, the rest stopped.
		double legacy = v.has("secondsPerPlayer") && !v.has("moveSeconds")
			? number(v, "secondsPerPlayer", 1.0, new Range(0.25, 20), problems) : -1;
		Vote vote = new Vote(
			legacy > 0 ? legacy * 0.6 : number(v, NumberSetting.MOVE_SECONDS, d.vote().moveSeconds(), problems),
			legacy > 0 ? legacy * 0.4 : number(v, NumberSetting.PAUSE_SECONDS, d.vote().pauseSeconds(), problems),
			(int) number(v, NumberSetting.COUNTDOWN_SECONDS, d.vote().countdownSeconds(), problems));
		Day day = new Day(
			number(dy, NumberSetting.DISCUSSION_MINUTES, d.day().discussionMinutes(), problems),
			number(dy, NumberSetting.NOMINATION_MINUTES, d.day().nominationMinutes(), problems));
		String style = e.has("style") ? text(e, "style") : d.executionStyle();
		if (!ExecutionStyle.settingValues().contains(style)) {
			problems.add(FILE_NAME + ": \"style\" must be one of " + String.join(", ", ExecutionStyle.settingValues())
				+ "; using " + d.executionStyle() + ".");
			style = d.executionStyle();
		}
		String deathStyle = nd.has("style") ? text(nd, "style") : d.nightDeaths().style();
		if (!NightDeathStyle.settingValues().contains(deathStyle)) {
			problems.add(FILE_NAME + ": night deaths' \"style\" must be one of " + String.join(", ", NightDeathStyle.settingValues())
				+ "; using " + d.nightDeaths().style() + ".");
			deathStyle = d.nightDeaths().style();
		}
		// The doors: each home's (in the circle, next to the homes) and the public places'.
		List<Door> doors = new ArrayList<>();
		if (c.get("doors") instanceof JsonArray array) {
			for (int i = 0; i < array.size() && i < MAX_PLACES; i++) {
				doors.add(array.get(i) == null || array.get(i).isJsonNull() ? null
					: door(array.get(i), "doors entry " + (i + 1), problems));
			}
		}
		List<Place> places = new ArrayList<>();
		if (root.get("places") instanceof JsonArray array) {
			for (int i = 0; i < array.size(); i++) {
				String what = "places entry " + (i + 1);
				if (!(array.get(i) instanceof JsonObject o)) {
					problems.add(FILE_NAME + ": " + what + " must be {\"name\": .., \"door\": {..}}; it was left out.");
					continue;
				}
				String name;
				try {
					name = o.get("name").getAsString().strip();
				} catch (RuntimeException ex) {
					name = "";
				}
				String wanted = name;
				if (name.isEmpty() || name.length() > MAX_PLACE_NAME || places.stream().anyMatch(p -> p.name().equalsIgnoreCase(wanted))) {
					problems.add(FILE_NAME + ": " + what + " needs a name of its own, up to " + MAX_PLACE_NAME + " letters; it was left out.");
					continue;
				}
				if (places.size() >= MAX_NAMED_PLACES) {
					problems.add(FILE_NAME + ": only " + MAX_NAMED_PLACES + " places are kept; " + name + " was left out.");
					continue;
				}
				Door placeDoor = o.has("door") ? door(o.get("door"), "the door of " + name, problems) : null;
				if (placeDoor == null) {
					if (!o.has("door")) {
						problems.add(FILE_NAME + ": " + name + " has no door; it was left out.");
					}
					continue;
				}
				places.add(new Place(name, placeDoor));
			}
		}
		return new Settings(circle, vote, day, bool(e, "animation", d.executionAnimation()), style,
			new NightDeaths(bool(nd, "automatic", d.nightDeaths().automatic()), deathStyle), bool(ck, "drawn", d.drawnClock()),
			new Town(doors, places));
	}

	/** Reads a door; anything wrong with it is reported and the door left out (null). */
	private static Door door(JsonElement e, String what, List<String> problems) {
		if (e instanceof JsonObject o && o.has("x") && o.has("y") && o.has("z")) {
			List<String> found = new ArrayList<>();
			double x = number(o, "x", 0, ACROSS, found);
			double y = number(o, "y", 0, HEIGHT, found);
			double z = number(o, "z", 0, ACROSS, found);
			int width = (int) Math.round(number(o, "width", 1, new Range(1, WIDEST_DOOR), found));
			String inside = o.has("inside") ? text(o, "inside") : "";
			if (found.isEmpty() && SIDES.contains(inside)) {
				return new Door(x, y, z, inside, width);
			}
		}
		problems.add(FILE_NAME + ": " + what + " must be {\"x\": .., \"y\": .., \"z\": .., \"inside\": \"north\", \"east\", \"south\" or \"west\", "
			+ "\"width\": 1 to 5}; it was left out.");
		return null;
	}

	/**
	 * These settings with a change from the settings screen: what it leaves out stays as it is. Wrong values, or a change
	 * with nothing in it, are listed in {@code problems}; the caller should then keep the old settings.
	 */
	public Settings with(SettingsChange changes, List<String> problems) {
		JsonObject given = GSON.toJsonTree(changes).getAsJsonObject();
		if (given.asMap().values().stream().allMatch(section -> section.getAsJsonObject().isEmpty())) {
			problems.add("No setting was given.");
			return this;
		}
		JsonObject root = JsonParser.parseString(toJson()).getAsJsonObject();
		// The change's names are the file's: each value goes into its section, over the value there.
		given.asMap().forEach((section, values) -> values.getAsJsonObject().asMap().forEach(root.getAsJsonObject(section)::add));
		return parse(root.toString(), this, problems);
	}

	/** Loads the file, creating it with the defaults if it doesn't exist. */
	public static Settings load(Path file, List<String> problems) {
		try {
			if (!Files.exists(file)) {
				Settings d = defaults();
				d.save(file);
				return d;
			}
			if (Files.size(file) > ServerData.MAX_FILE_BYTES) {
				problems.add(FILE_NAME + " is too large; using the defaults.");
				return defaults();
			}
			return parse(Files.readString(file, StandardCharsets.UTF_8), problems);
		} catch (IOException e) {
			problems.add("Couldn't read " + FILE_NAME + ": " + e.getMessage());
			return defaults();
		}
	}

	private void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, toJson(), StandardCharsets.UTF_8);
	}

	// ------------------------------------------------- the world's part

	/**
	 * The file in a world's save folder that holds what belongs to that world: where the circle is, each seat, each
	 * home and its door, and the public places. It is the same for every Storyteller who runs a game in that world.
	 * Everything else (timings, styles, the circle's look) is in the config folder's {@link #FILE_NAME}.
	 */
	public static final String WORLD_FILE_NAME = "clocktower-town.json";
	/** What of "circle" belongs to the world, not to the config. */
	private static final List<String> WORLD_CIRCLE_KEYS = List.of("placed", "dimension", "x", "y", "z", "seats", "homes", "doors");

	/** True if anything is placed in the world: the circle, a seat, a home, a door or a public place. */
	public boolean hasWorldPart() {
		return circle.placed() || circle.hasCustomSeats() || circle.homes().stream().anyMatch(Objects::nonNull) || !town.isEmpty();
	}

	/** These settings with nothing placed in the world. */
	public Settings withoutWorld() {
		Circle d = defaults().circle();
		return new Settings(new Circle(false, d.dimension(), d.x(), d.y(), d.z(), circle.radius(), circle.cushion(), circle.deadCushion()),
			vote, day, executionAnimation, executionStyle, nightDeaths, drawnClock, new Town(List.of(), List.of()));
	}

	/** The world's part, as the world's file has it. */
	public String worldJson() {
		JsonObject all = JsonParser.parseString(toJson()).getAsJsonObject();
		JsonObject root = new JsonObject();
		JsonObject c = new JsonObject();
		WORLD_CIRCLE_KEYS.forEach(key -> c.add(key, all.getAsJsonObject("circle").get(key)));
		root.add("circle", c);
		root.add("places", all.get("places"));
		return GSON.toJson(root);
	}

	/** Everything but the world's part, as the config folder's file has it once the world has its own. */
	public String configJson() {
		JsonObject root = JsonParser.parseString(toJson()).getAsJsonObject();
		WORLD_CIRCLE_KEYS.forEach(root.getAsJsonObject("circle")::remove);
		root.remove("places");
		return GSON.toJson(root);
	}

	/** These settings with the world's part read from a world's file. What is wrong in it is reported and left out. */
	public Settings withWorldJson(String json, List<String> problems) {
		JsonObject world;
		try {
			world = JsonParser.parseString(json).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			problems.add(WORLD_FILE_NAME + " couldn't be read (" + e.getMessage() + "); nothing is placed in this world.");
			return withoutWorld();
		}
		JsonObject root = JsonParser.parseString(withoutWorld().configJson()).getAsJsonObject();
		JsonObject c = root.getAsJsonObject("circle");
		JsonObject given = object(world, "circle");
		WORLD_CIRCLE_KEYS.forEach(key -> {
			if (given.has(key)) {
				c.add(key, given.get(key));
			}
		});
		if (world.has("places")) {
			root.add("places", world.get("places"));
		}
		List<String> found = new ArrayList<>();
		Settings read = parse(root.toString(), found);
		found.forEach(problem -> problems.add(problem.replace(FILE_NAME, WORLD_FILE_NAME)));
		return read;
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		JsonObject c = new JsonObject();
		c.addProperty("placed", circle.placed());
		c.addProperty("dimension", circle.dimension());
		c.addProperty("x", circle.x());
		c.addProperty("y", circle.y());
		c.addProperty("z", circle.z());
		c.addProperty("radius", circle.radius());
		c.addProperty("cushion", circle.cushion());
		c.addProperty("deadCushion", circle.deadCushion());
		c.add("seats", placesJson(circle.seats()));
		c.add("homes", placesJson(circle.homes()));
		JsonArray doors = new JsonArray();
		town.doors().forEach(d -> doors.add(d == null ? JsonNull.INSTANCE : doorJson(d)));
		c.add("doors", doors);
		root.add("circle", c);
		JsonArray places = new JsonArray();
		for (Place place : town.places()) {
			JsonObject o = new JsonObject();
			o.addProperty("name", place.name());
			o.add("door", doorJson(place.door()));
			places.add(o);
		}
		root.add("places", places);
		JsonObject v = new JsonObject();
		v.addProperty("moveSeconds", vote.moveSeconds());
		v.addProperty("pauseSeconds", vote.pauseSeconds());
		v.addProperty("countdownSeconds", vote.countdownSeconds());
		root.add("vote", v);
		JsonObject dy = new JsonObject();
		dy.addProperty("discussionMinutes", day.discussionMinutes());
		dy.addProperty("nominationMinutes", day.nominationMinutes());
		root.add("day", dy);
		JsonObject e = new JsonObject();
		e.addProperty("animation", executionAnimation);
		e.addProperty("style", executionStyle);
		root.add("execution", e);
		JsonObject nd = new JsonObject();
		nd.addProperty("automatic", nightDeaths.automatic());
		nd.addProperty("style", nightDeaths.style());
		root.add("nightDeaths", nd);
		JsonObject ck = new JsonObject();
		ck.addProperty("drawn", drawnClock);
		root.add("clock", ck);
		return GSON.toJson(root);
	}

	// ------------------------------------------------------------ fields

	/** A list of places; null entries are kept (an unset seat or home), anything unreadable is reported and skipped. */
	private static List<Pos> places(JsonObject o, String key, List<String> problems) {
		List<Pos> list = new ArrayList<>();
		if (!(o.get(key) instanceof JsonArray array)) {
			return list;
		}
		for (int i = 0; i < array.size() && i < MAX_PLACES; i++) {
			JsonElement e = array.get(i);
			if (e == null || e.isJsonNull()) {
				list.add(null);
				continue;
			}
			if (e instanceof JsonObject p && p.has("x") && p.has("y") && p.has("z")) {
				List<String> found = new ArrayList<>();
				double x = number(p, "x", 0, ACROSS, found);
				double y = number(p, "y", 0, HEIGHT, found);
				double z = number(p, "z", 0, ACROSS, found);
				if (found.isEmpty()) {
					Pos pos = new Pos(x, y, z);
					if (p.has("yaw")) {
						// The way a home's player looks on arriving. A wrong one is only left out: the spot stands.
						double yaw = number(p, "yaw", 0, new Range(-360, 360), found);
						if (found.isEmpty()) {
							pos = pos.facing(yaw);
						} else {
							problems.add(FILE_NAME + ": " + key + " entry " + (i + 1) + ": \"yaw\" must be a number from -360 to 360; it was left out.");
						}
					}
					list.add(pos);
					continue;
				}
			}
			problems.add(FILE_NAME + ": " + key + " entry " + (i + 1) + " must be {\"x\": .., \"y\": .., \"z\": ..} or null; it was left out.");
			list.add(null);
		}
		return list;
	}

	private static JsonObject doorJson(Door door) {
		JsonObject o = new JsonObject();
		o.addProperty("x", door.x());
		o.addProperty("y", door.y());
		o.addProperty("z", door.z());
		o.addProperty("inside", door.inside());
		o.addProperty("width", door.width());
		return o;
	}

	private static JsonArray placesJson(List<Pos> list) {
		JsonArray array = new JsonArray();
		for (Pos pos : list) {
			if (pos == null) {
				array.add(JsonNull.INSTANCE);
			} else {
				JsonObject o = new JsonObject();
				o.addProperty("x", pos.x());
				o.addProperty("y", pos.y());
				o.addProperty("z", pos.z());
				if (pos.yaw() != null) {
					o.addProperty("yaw", Math.round(pos.yaw()));
				}
				array.add(o);
			}
		}
		return array;
	}

	private static JsonObject object(JsonObject root, String key) {
		return root.get(key) instanceof JsonObject o ? o : new JsonObject();
	}

	private static String text(JsonObject o, String key) {
		try {
			return o.get(key).getAsString().trim().toLowerCase(Locale.ROOT);
		} catch (RuntimeException e) {
			return "";
		}
	}

	private static boolean bool(JsonObject o, String key, boolean fallback) {
		try {
			return o.has(key) ? o.get(key).getAsBoolean() : fallback;
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static double number(JsonObject section, NumberSetting setting, double fallback, List<String> problems) {
		return number(section, setting.key(), fallback, setting.range(), problems);
	}

	private static double number(JsonObject o, String key, double fallback, Range range, List<String> problems) {
		if (!o.has(key)) {
			return fallback;
		}
		try {
			double value = o.get(key).getAsDouble();
			if (range.holds(value)) {
				return value;
			}
		} catch (RuntimeException ignored) {
			// reported below
		}
		problems.add(FILE_NAME + ": \"" + key + "\" " + range.rule() + "; using " + NumberSetting.words(fallback) + ".");
		return fallback;
	}

	private static String block(JsonObject o, String key, String fallback, List<String> problems) {
		if (!o.has(key)) {
			return fallback;
		}
		try {
			String value = o.get(key).getAsString();
			if (BLOCK_ID.matcher(value).matches()) {
				return value;
			}
		} catch (RuntimeException ignored) {
			// reported below
		}
		problems.add(FILE_NAME + ": \"" + key + "\" must be an id like \"" + fallback + "\"; using that.");
		return fallback;
	}

	/** The sixteen colours a cushion comes in; the longer names first, so "light_blue" isn't read as "blue". */
	static final List<String> CUSHION_COLOURS = List.of("light_blue", "light_gray", "white", "orange", "magenta", "yellow", "lime",
		"pink", "gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

	/**
	 * A cushion's colour. Older files name a block ("minecraft:red_wool", from when cushions were made of blocks):
	 * its colour is taken.
	 */
	private static String colour(JsonObject o, String key, String fallback, List<String> problems) {
		if (!o.has(key)) {
			return fallback;
		}
		try {
			String value = o.get(key).getAsString().toLowerCase(Locale.ROOT).strip();
			value = value.substring(value.indexOf(':') + 1);
			for (String colour : CUSHION_COLOURS) {
				if (value.equals(colour) || value.startsWith(colour + "_")) {
					return colour;
				}
			}
		} catch (RuntimeException ignored) {
			// reported below
		}
		problems.add(FILE_NAME + ": \"" + key + "\" must be a colour (" + String.join(", ", CUSHION_COLOURS) + "); using " + fallback + ".");
		return fallback;
	}
}
