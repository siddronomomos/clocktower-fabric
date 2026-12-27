package dev.clocktower.server;

import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Seat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Where everyone in one game is, away from the circle: who is inside which home or public place, the private voice
 * group that goes with it, who follows whom into voice groups, and where the Storyteller lands to visit someone.
 * ({@link Settings.Town} is how the town is laid out; this is who is where in it.)
 *
 * <p>A home belongs to a seat, by the seat's number ("home:3" is seat 3's), whoever sits there; a public place goes by
 * its name ("place:graveyard"). Someone is inside a place from walking in through its door ({@link Doors}), or being
 * sent or taken there, until they walk out, are teleported elsewhere, or leave it another way. At night a home is a
 * private voice group, and by day a public place is: whoever is inside hears only the others inside.
 *
 * <p>The controller keeps the game's rules and who may do what. It tells the town what happened (everyone went home,
 * night fell, someone came back), ticks it, and passes on what the town says to whoever asked.
 */
final class Town {
	/** Further than this from a place's door (in blocks), nobody is inside it any more, however they got out. */
	static final double LEFT_BEHIND = 32;
	/** How far from a player the Storyteller lands when going to them: near enough to talk to, not on top of them. */
	static final double VISIT_DISTANCE = 1.5;

	private final Game game;
	// The server's parts as they are now: each of them can change during a game.
	private final Supplier<Settings> settings;
	private final Supplier<Players> players;
	private final Supplier<VoiceGroups> voice;
	private final Supplier<Stage> stage;
	/** The server's ticks, as the controller counts them. */
	private final LongSupplier ticks;

	/** True after "Everyone home": players aren't kept in their seats until they're seated again. */
	private boolean atHome;
	/** Who follows which seat: the Storyteller or people watching. */
	private final Map<UUID, Integer> following = new HashMap<>();
	/** The place each person is inside ("home:3", "place:graveyard"); nobody listed is out in the open. */
	private final Map<UUID, String> insideOf = new HashMap<>();
	/** The private voice group a door put each person in (the place's key). */
	private final Map<UUID, String> doorVoice = new HashMap<>();
	/** Where each person was a tick ago, to see who walks through a door. */
	private final Map<UUID, Players.Location> lastSeen = new HashMap<>();
	/** Until which tick a jump of this person is the mod's own teleport, not theirs. */
	private final Map<UUID, Long> jumpExpected = new HashMap<>();
	/**
	 * Whom a show has taken while everyone is at home (their own execution, or one that was playing when everyone was sent
	 * home): as it ends they are put in their home, and are inside it again.
	 */
	private final Set<UUID> awayFromHome = new HashSet<>();
	/** When to look again at the voice group of someone who has just come back (their voice chat needs a moment). */
	private final Map<UUID, Long> syncAgainAt = new HashMap<>();

	Town(Game game, Supplier<Settings> settings, Supplier<Players> players, Supplier<VoiceGroups> voice,
	     Supplier<Stage> stage, LongSupplier ticks) {
		this.game = game;
		this.settings = settings;
		this.players = players;
		this.voice = voice;
		this.stage = stage;
		this.ticks = ticks;
	}

	// ======================================================= what the controller asks

	/** Whether everyone was sent home and hasn't been seated since. */
	boolean atHome() {
		return atHome;
	}

	/** What this person is inside right now (a home, a place), if anything. */
	Optional<String> insideOf(UUID person) {
		return Optional.ofNullable(insideOf.get(person));
	}

	/**
	 * A home is a private voice group at night; a public place by day. Before and after the game, nothing is: after it,
	 * once the town has seen it end.
	 */
	boolean isPrivate(String place) {
		Phase phase = game.publicPhase();
		return place.startsWith("home:") ? phase.isNight() : phase == Phase.DAY;
	}

	/** The seat this person follows, or null. */
	Integer following(UUID person) {
		return following.get(person);
	}

	// ======================================================= what happened

	/**
	 * Every tick: who has walked through a door since the last one. Going in puts them inside that place; coming out,
	 * back in the open. Followed are the players in the game who are online, and the Storyteller ({@code storyteller}
	 * is null while they are away). A jump too long to be a walk, that the mod didn't make itself (a command,
	 * respawning), takes them out of wherever they were.
	 *
	 * @return whether anyone is inside something else now (the Storyteller's grimoire shows who is inside what)
	 */
	boolean tick(UUID storyteller) {
		Map<UUID, String> before = new HashMap<>(insideOf);
		walkThroughDoors(storyteller);
		return !before.equals(insideOf);
	}

	/**
	 * The game began, night fell or day broke: homes are private at night and the public places by day, so whoever is
	 * inside one, or in a group a door put them in, changes voice group without having to walk out and in again.
	 */
	void phaseChanged() {
		Set<UUID> people = new LinkedHashSet<>(insideOf.keySet());
		people.addAll(doorVoice.keySet());
		people.forEach(this::syncVoice);
		if (!people.isEmpty() && voice.get().available()) {
			syncAllFollowers();
		}
	}

	/**
	 * Everyone was sent home: each player is inside their own home now. One whose seat has no home spot stays where they
	 * stand, but is at home all the same: alone, as at night. At night a home is a private voice group: nobody hears
	 * anyone until they walk out of their door, or the town square. By day a home is only a house.
	 *
	 * @return at night, the players no voice group can take, as they aren't using voice chat (the Storyteller knows that
	 *         night has fallen before the town does: the others may still be watching the day's execution)
	 */
	List<String> everyoneHome() {
		atHome = true;
		List<Seat> seats = game.seats();
		List<String> silent = new ArrayList<>();
		for (int i = 0; i < seats.size(); i++) {
			Seat seat = seats.get(i);
			Optional<UUID> id = Controller.playerUuid(seat);
			if (id.isEmpty()) {
				continue;
			}
			if (settings.get().circle().home(i) != null) {
				movedByTheMod(id.get());
			}
			insideOf.put(id.get(), homeOf(seat));
			syncVoice(id.get());
			if (voice.get().available() && game.phase().isNight() && !voice.get().uses(id.get())) {
				silent.add(seat.name());
			}
		}
		if (voice.get().available()) {
			syncAllFollowers();
		}
		return silent;
	}

	/**
	 * Everyone is back in the circle: out of every home and place, and out of their voice groups, so they hear each
	 * other again.
	 */
	void toTownSquare(UUID storyteller) {
		atHome = false;
		insideOf.clear();
		doorVoice.clear();
		game.seats().forEach(seat -> Controller.playerUuid(seat).ifPresent(this::movedByTheMod));
		VoiceGroups groups = voice.get();
		if (!groups.available()) {
			return;
		}
		game.seats().forEach(seat -> Controller.playerUuid(seat).ifPresent(groups::leave));
		groups.leave(storyteller);
		following.keySet().forEach(groups::leave);
	}

	/**
	 * Someone has just taken a seat in a game under way (a Traveller, a substitute, someone taking an empty seat), and
	 * the circle is built: they go where the others are, the seat's home if everyone is at home, otherwise the seat
	 * itself ({@code view}).
	 */
	void arrives(UUID person, Seat seat, Stage.SeatView view) {
		if (atHome) {
			Settings.Circle circle = settings.get().circle();
			Settings.Pos home = circle.home(game.seats().indexOf(seat));
			if (home != null) {
				if (home.yaw() == null) {
					stage.get().teleport(person, circle.dimension(), home.x(), home.y(), home.z());
				} else {
					stage.get().teleport(person, circle.dimension(), home.x(), home.y(), home.z(), home.yaw());
				}
				movedByTheMod(person);
			}
			insideOf.put(person, homeOf(seat));
			syncVoice(person);
		} else {
			stage.get().seatEveryone(List.of(view));
			arrivedInside(person, null);
		}
	}

	/** Someone stops following whoever they followed, and is out of the voice group that following put them in. */
	void stopFollowing(UUID person) {
		Integer was = following.remove(person);
		if (was == null) {
			return;
		}
		// (Someone who took the very seat they followed is in a group of their own, if any: they stay in it.)
		Optional<UUID> theirs = game.findSeat(was).flatMap(Controller::playerUuid).filter(followed -> !followed.equals(person))
			.flatMap(voice.get()::groupOf);
		if (theirs.isPresent() && voice.get().groupOf(person).equals(theirs)) {
			voice.get().leave(person);
		}
	}

	/**
	 * Someone is out of the game (their seat emptied or given to someone else, a Traveller who left): they are in no
	 * place of it, and where they were last seen is forgotten, as the town no longer watches them walk.
	 */
	void leftTheGame(UUID person) {
		insideOf.remove(person);
		lastSeen.remove(person);
		awayFromHome.remove(person);
		if (doorVoice.remove(person) != null) {
			voice.get().leave(person);
		}
	}

	/** A player is back in the world: their voice chat starts in no group, and needs a moment before it can be put in one. */
	void cameBack(UUID person) {
		lastSeen.remove(person);
		doorVoice.remove(person);
		syncAgainAt.put(person, ticks.getAsLong() + 100);
	}

	/** A public place is gone: whoever was inside it is in the open again. */
	void placeRemoved(Settings.Place place) {
		String key = placeKey(place);
		for (UUID person : List.copyOf(insideOf.keySet())) {
			if (key.equals(insideOf.get(person))) {
				insideOf.remove(person);
				syncVoice(person);
			}
		}
	}

	/** Voice chat says a player joined a group (or left one: {@code group} null): whoever follows them goes with them. */
	void voiceGroupChanged(UUID player, UUID group) {
		if (voice.get().available()) {
			syncFollowersOf(player, group);
		}
	}

	// ======================================================= what the Storyteller and watchers do

	/**
	 * The Storyteller goes to a player, to wake them or talk to them: to where they are if they're online, otherwise
	 * to their home, otherwise to their seat ({@code view}).
	 *
	 * @return what the Storyteller is told
	 */
	String visit(UUID visitor, Seat seat, Stage.SeatView view) {
		Settings.Circle circle = settings.get().circle();
		Optional<Players.Location> at = Controller.playerUuid(seat).flatMap(players.get()::locationOf);
		int index = game.seats().indexOf(seat);
		Settings.Pos home = circle.home(index);
		String theirHome = homeOf(seat);
		String inside = Controller.playerUuid(seat).map(insideOf::get).orElse(null);
		if (at.isPresent()) {
			// A player who is at home is visited at their home's spot; anyone else, where they are. Never on top of
			// them: in front of their seat if they sit in the circle, beside them otherwise, and looking at them.
			// Either way the Storyteller is then inside whatever the player is inside, and in its voice group.
			Players.Location them = at.get();
			boolean theyAreHome = theirHome.equals(inside) && home != null;
			boolean onTheSpot = theyAreHome && Math.hypot(them.x() - home.x(), them.z() - home.z()) < 1;
			if (theyAreHome && !onTheSpot) {
				stage.get().teleport(visitor, circle.dimension(), home.x(), home.y(), home.z(),
					CircleStage.yawToward(them.x() - home.x(), them.z() - home.z()));
			} else if (!theyAreHome && stage.get().atSeat(view, them.dimension(), them.x(), them.z())) {
				stage.get().teleportToSeat(visitor, view);
			} else {
				double[] spot = besideThem(them, doorOf(inside));
				if (spot == null) {
					// Nowhere to stand around them: where they are, as a last resort.
					stage.get().teleport(visitor, them.dimension(), them.x(), them.y(), them.z());
				} else {
					stage.get().teleport(visitor, them.dimension(), spot[0], spot[1], spot[2],
						CircleStage.yawToward(them.x() - spot[0], them.z() - spot[2]));
				}
			}
			arrivedInside(visitor, inside);
			return theyAreHome ? "You're at seat " + (index + 1) + "'s home, with " + seat.name() + "." : "You're with " + seat.name() + ".";
		}
		if (home != null) {
			stage.get().teleport(visitor, circle.dimension(), home.x(), home.y(), home.z());
			arrivedInside(visitor, theirHome);
			return seat.name() + " is offline: you're at seat " + (index + 1) + "'s home.";
		}
		if (!circle.placed()) {
			throw new GameRuleException(seat.name() + " is offline and has no home, and the circle isn't built.");
		}
		stage.get().teleportToSeat(visitor, view);
		arrivedInside(visitor, null);
		return seat.name() + " is offline: you're at their seat.";
	}

	/**
	 * Someone follows a seat's player: the player's figure glows for them (drawn by the client mod), and they move with
	 * the player into voice groups. Following the same seat again, or seat -1, stops.
	 *
	 * @return what the follower is told
	 */
	String follow(UUID follower, int seatId) {
		Integer was = following.get(follower);
		if (seatId < 0 || was != null && was == seatId) {
			stopFollowing(follower);
			return "You stopped following.";
		}
		Seat seat = game.seat(seatId);
		following.put(follower, seat.id());
		boolean withVoice = voice.get().available() && Controller.playerUuid(seat).isPresent();
		if (withVoice) {
			moveFollower(follower, voice.get().groupOf(Controller.playerUuid(seat).get()).orElse(null));
		}
		return "You're following " + seat.name() + ". They glow for you" + (withVoice ? ", and you go into any voice group they're in." : ".");
	}

	/** The Storyteller joins the voice group a player is in, to listen in on their home. */
	String joinGroupOf(UUID listener, Seat seat) {
		requireVoice();
		UUID group = Controller.playerUuid(seat).flatMap(voice.get()::groupOf)
			.orElseThrow(() -> new GameRuleException(seat.name() + " isn't in a voice group."));
		if (!voice.get().joinGroup(listener, group)) {
			throw new GameRuleException("You aren't connected to voice chat.");
		}
		doorVoice.remove(listener);
		return "You're in " + seat.name() + "'s voice group.";
	}

	/** The Storyteller leaves whatever voice group they are in. */
	String leaveGroup(UUID person) {
		requireVoice();
		voice.get().leave(person);
		doorVoice.remove(person);
		return "You left your voice group.";
	}

	/** The Storyteller lets one player into another's voice group (two players talking at night, say). */
	String bringInto(Seat guest, Seat host) {
		requireVoice();
		if (guest.id() == host.id()) {
			throw new GameRuleException("Choose someone else to join " + host.name() + ".");
		}
		UUID group = Controller.playerUuid(host).flatMap(voice.get()::groupOf)
			.orElseThrow(() -> new GameRuleException(host.name() + " isn't in a voice group."));
		UUID guestId = Controller.playerUuid(guest).orElseThrow(() -> new GameRuleException(guest.name() + " isn't using voice chat."));
		if (!voice.get().joinGroup(guestId, group)) {
			throw new GameRuleException(guest.name() + " isn't using voice chat.");
		}
		doorVoice.remove(guestId);
		syncFollowersOf(guestId, group);
		return guest.name() + " is in " + host.name() + "'s voice group.";
	}

	// ======================================================= walking through doors

	private void walkThroughDoors(UUID storyteller) {
		Settings.Town town = settings.get().town();
		Settings.Circle circle = settings.get().circle();
		long tick = ticks.getAsLong();
		if (!syncAgainAt.isEmpty()) {
			for (UUID person : List.copyOf(syncAgainAt.keySet())) {
				if (tick >= syncAgainAt.get(person)) {
					syncAgainAt.remove(person);
					syncVoice(person);
				}
			}
		}
		if (town.isEmpty() || !circle.placed()) {
			return;
		}
		List<Seat> seats = game.seats();
		List<UUID> people = new ArrayList<>();
		seats.stream().filter(Seat::isConnected).forEach(seat -> Controller.playerUuid(seat).ifPresent(people::add));
		if (storyteller != null) {
			people.add(storyteller);
		}
		for (UUID person : people) {
			if (atHome && takenByAShow(person)) {
				// Where the show puts them is no walk of theirs.
				movedByTheMod(person);
				awayFromHome.add(person);
				continue;
			}
			if (awayFromHome.remove(person) && atHome) {
				seatOf(person).ifPresent(seat -> arrivedInside(person, homeOf(seat)));
			}
			Players.Location now = players.get().locationOf(person).orElse(null);
			if (now == null) {
				lastSeen.remove(person);
				continue;
			}
			Players.Location before = lastSeen.put(person, now);
			if (before == null) {
				continue;
			}
			if (!before.dimension().equals(now.dimension()) || distance(before, now) > Doors.MAX_STEP) {
				if (tick > jumpExpected.getOrDefault(person, -1L) && insideOf.remove(person) != null) {
					syncVoice(person);
				}
				continue;
			}
			if (!now.dimension().equals(circle.dimension())) {
				continue;
			}
			if (leftAnotherWay(person, before, now)) {
				insideOf.remove(person);
				syncVoice(person);
			}
			for (int i = 0; i < seats.size(); i++) {
				crossed(person, homeOf(seats.get(i)), Doors.crossing(town.door(i), before, now));
			}
			for (Settings.Place place : town.places()) {
				crossed(person, placeKey(place), Doors.crossing(place.door(), before, now));
			}
		}
	}

	private boolean takenByAShow(UUID person) {
		return seatOf(person).filter(seat -> stage.get().takenByAShow(seat.id())).isPresent();
	}

	private Optional<Seat> seatOf(UUID person) {
		return game.seats().stream().filter(seat -> Controller.playerUuid(seat).filter(person::equals).isPresent()).findFirst();
	}

	/**
	 * Whether someone who is inside a place has left it without walking out of its door: their eyes went into
	 * something solid on this step (a spectator flying out through a wall or the roof), or they are a long way from
	 * the door.
	 */
	private boolean leftAnotherWay(UUID person, Players.Location before, Players.Location now) {
		String place = insideOf.get(person);
		if (place == null) {
			return false;
		}
		Settings.Door door = doorOf(place);
		if (door != null && Math.hypot(now.x() - door.x(), now.z() - door.z()) > LEFT_BEHIND) {
			return true;
		}
		int parts = Math.max(1, (int) Math.ceil(distance(before, now) / 0.2));
		for (int i = 1; i <= parts; i++) {
			double t = (double) i / parts;
			if (players.get().solidAt(now.dimension(), before.x() + (now.x() - before.x()) * t,
				before.y() + before.eyes() + (now.y() + now.eyes() - before.y() - before.eyes()) * t,
				before.z() + (now.z() - before.z()) * t)) {
				return true;
			}
		}
		return false;
	}

	/** What a step did at one place's door: going in puts them inside it; coming out of it, back in the open. */
	private void crossed(UUID person, String place, Doors.Crossing crossing) {
		if (crossing == Doors.Crossing.IN) {
			if (!place.equals(insideOf.put(person, place))) {
				syncVoice(person);
			}
		} else if (crossing == Doors.Crossing.OUT && place.equals(insideOf.get(person))) {
			insideOf.remove(person);
			syncVoice(person);
		}
	}

	private static double distance(Players.Location from, Players.Location to) {
		return Math.sqrt(Math.pow(to.x() - from.x(), 2) + Math.pow(to.y() - from.y(), 2) + Math.pow(to.z() - from.z(), 2));
	}

	/** The mod is teleporting this person: their jump isn't theirs, and isn't a walk through any door. */
	private void movedByTheMod(UUID person) {
		lastSeen.remove(person);
		jumpExpected.put(person, ticks.getAsLong() + 20);
	}

	/** Someone the mod has just teleported is now inside {@code place} (or, with null, in the open). */
	private void arrivedInside(UUID person, String place) {
		movedByTheMod(person);
		if (place == null) {
			insideOf.remove(person);
		} else {
			insideOf.put(person, place);
		}
		syncVoice(person);
		syncAllFollowers();
	}

	// ======================================================= voice

	/**
	 * Puts a person's voice where their feet are: in the private group of the place they are inside, if it is one
	 * now (a home at night, a public place by day); otherwise out of the group a door had put them in. A group the
	 * Storyteller put them in by hand is left alone.
	 */
	private void syncVoice(UUID person) {
		String inside = insideOf.get(person);
		String wanted = inside != null && isPrivate(inside) ? inside : null;
		String has = doorVoice.get(person);
		if (Objects.equals(wanted, has)) {
			return;
		}
		VoiceGroups groups = voice.get();
		if (!groups.available()) {
			doorVoice.remove(person);
			return;
		}
		if (wanted != null) {
			String name = placeName(wanted);
			if (groups.join(person, wanted, name)) {
				doorVoice.put(person, wanted);
				stage.get().actionBar(person, name + ": only those inside hear you");
			} else {
				doorVoice.remove(person);
			}
		} else {
			doorVoice.remove(person);
			groups.leave(person);
			stage.get().actionBar(person, "You are back in the open");
		}
	}

	/** Whoever follows this player goes with them into {@code group} (out of any, with null). */
	private void syncFollowersOf(UUID player, UUID group) {
		following.forEach((follower, seatId) -> {
			Optional<UUID> followed = game.findSeat(seatId).flatMap(Controller::playerUuid);
			if (followed.isPresent() && followed.get().equals(player) && !follower.equals(player)) {
				moveFollower(follower, group);
			}
		});
	}

	/** Everyone who follows someone goes into the group that player is in. */
	private void syncAllFollowers() {
		following.forEach((follower, seatId) -> game.findSeat(seatId).flatMap(Controller::playerUuid)
			.ifPresent(followed -> moveFollower(follower, voice.get().groupOf(followed).orElse(null))));
	}

	private void moveFollower(UUID follower, UUID group) {
		VoiceGroups groups = voice.get();
		if (group == null) {
			groups.leave(follower);
		} else if (!groups.groupOf(follower).equals(Optional.of(group))) {
			groups.joinGroup(follower, group);
		}
	}

	private void requireVoice() {
		if (!voice.get().available()) {
			throw new GameRuleException("Simple Voice Chat isn't running on this server.");
		}
	}

	// ======================================================= places

	private static String placeKey(Settings.Place place) {
		return "place:" + place.name().toLowerCase(Locale.ROOT);
	}

	/** The key of the home of a seat: by the seat's number in the circle (1 is the first), as its home spot and door are. */
	private String homeOf(Seat seat) {
		return "home:" + (game.seats().indexOf(seat) + 1);
	}

	/** What a place is called: "Seat 3's home (Papa)", "Graveyard". */
	private String placeName(String key) {
		if (key.startsWith("home:")) {
			int number = Integer.parseInt(key.substring(5));
			List<Seat> seats = game.seats();
			Seat seat = number >= 1 && number <= seats.size() ? seats.get(number - 1) : null;
			return "Seat " + number + "'s home" + (seat == null || seat.isEmpty() ? "" : " (" + seat.name() + ")");
		}
		return settings.get().town().places().stream().filter(place -> placeKey(place).equals(key)).map(Settings.Place::name)
			.findFirst().orElse("A place");
	}

	/** The door of a place someone is inside ("home:3", "place:church"), if it has one. */
	private Settings.Door doorOf(String place) {
		if (place == null) {
			return null;
		}
		Settings.Town town = settings.get().town();
		List<Seat> seats = game.seats();
		for (int i = 0; i < seats.size(); i++) {
			if (homeOf(seats.get(i)).equals(place)) {
				return town.door(i);
			}
		}
		for (Settings.Place p : town.places()) {
			if (placeKey(p).equals(place)) {
				return p.door();
			}
		}
		return null;
	}

	// ======================================================= where a visitor stands

	/**
	 * Where the Storyteller lands to visit someone: beside them (in front of them if there is room, otherwise further
	 * round), on ground a person fits on, with nothing solid between the two, and, when they are inside a place, on the
	 * same side of its door. Null if there is no such spot around them.
	 *
	 * <p>The spots round them are tried as they lie first, then each in the middle of its block: in a passage one
	 * block wide (a hallway behind a door) only the middle of a block has room for a person.
	 */
	private double[] besideThem(Players.Location them, Settings.Door door) {
		for (boolean middleOfBlock : new boolean[] {false, true}) {
			for (double distance : new double[] {VISIT_DISTANCE, 1.0}) {
				for (int turn : new int[] {0, 45, -45, 90, -90, 135, -135, 180}) {
					double yaw = Math.toRadians(them.yaw() + turn);
					double x = them.x() - Math.sin(yaw) * distance;
					double z = them.z() + Math.cos(yaw) * distance;
					if (middleOfBlock) {
						x = Math.floor(x) + 0.5;
						z = Math.floor(z) + 0.5;
						if (Math.hypot(x - them.x(), z - them.z()) < 0.8) {
							continue; // their own block
						}
					}
					if (door != null) {
						double[] in = Doors.towards(door.inside());
						if ((x - door.x()) * in[0] + (z - door.z()) * in[1] < 0.5) {
							// In the doorway or beyond it: the Storyteller would be outside the place they are in.
							continue;
						}
					}
					OptionalDouble y = standingHeight(them.dimension(), x, them.y(), z);
					if (y.isPresent() && clearBetween(them, x, y.getAsDouble(), z)) {
						return new double[] {x, y.getAsDouble(), z};
					}
				}
			}
		}
		return null;
	}

	/** The height someone can stand at here, within a block up or down of {@code y}: ground with room for a person over it. */
	private OptionalDouble standingHeight(String dimension, double x, double y, double z) {
		for (double step : new double[] {0, 0.5, 1, -0.5, -1}) {
			if (players.get().fits(dimension, x, y + step, z) && players.get().hasFloor(dimension, x, y + step, z)) {
				return OptionalDouble.of(y + step);
			}
		}
		return OptionalDouble.empty();
	}

	/** Whether nothing solid stands between a person and a spot beside them (a wall, a closed door, a fence). */
	private boolean clearBetween(Players.Location them, double x, double y, double z) {
		double height = Math.max(them.y(), y);
		for (double part : new double[] {0.25, 0.5, 0.75}) {
			if (!players.get().fits(them.dimension(), them.x() + (x - them.x()) * part, height, them.z() + (z - them.z()) * part)) {
				return false;
			}
		}
		return true;
	}
}
