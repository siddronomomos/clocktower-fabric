package dev.clocktower.core;

import dev.clocktower.core.script.Jinx;
import dev.clocktower.core.script.Script;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The state of one game, and every rule-checked action the Storyteller and
 * players can take.
 *
 * <h2>Guarantees</h2>
 * <ul>
 *   <li>Each action checks all of its rules before changing anything. If it throws
 *       {@link GameRuleException}, nothing has changed.</li>
 *   <li>Information is never handed out directly. Everything the game says goes
 *       through {@link #drainOutbox()} with an {@link Audience}. A player's own view
 *       of themselves is {@link #viewFor(int)}; what the whole town sees is
 *       {@link #townView()}: the night's deaths and revivals come out at dawn, how an
 *       execution ends (or a blast) once they have watched it ({@link #townWatches}), and the end of
 *       the game as they see it ({@link #townHasSeen}, {@link #publicResult}).</li>
 *   <li>Win conditions are checked immediately after every death and execution,
 *       once ability hooks ({@link GameListener}) have run. A win is only
 *       <em>proposed</em> to the Storyteller; the game ends when they confirm it
 *       ({@link #confirmWin()}) and carries on if they dismiss it.</li>
 * </ul>
 *
 * <p>Not thread-safe: call it from the Minecraft server thread only.
 */
public final class Game {
	/** Most people that can sit in the circle, including Travellers. */
	public static final int MAX_SEATS = 20;

	private static final String VIZIER = "vizier";
	private static final String BUTLER = "butler";

	/** Good's win when no Demon is alive. */
	private static final GameResult DEMON_IS_DEAD = new GameResult(Team.GOOD, "The Demon is dead.");

	private final List<Seat> seats = new ArrayList<>();
	private int nextSeatId = 1;
	private Phase phase = Phase.SETUP;
	private int day;
	private int night;
	private GameResult result;
	private boolean resultAnnounced;
	/** Whether the Storyteller has shown something of the ending: until then it can be taken back. */
	private boolean endingStands;
	private EndingSeen seen = EndingSeen.NOTHING;
	private GameResult pendingWin;
	private NightOrderSheet defaultNightOrder = NightOrderSheet.standard();
	private Script script;
	private Function<String, Optional<RoleDefinition>> known = id -> Optional.empty();

	private final List<RoleDefinition> demonBluffs = new ArrayList<>();
	private final List<RoleDefinition> fabled = new ArrayList<>();
	private final List<RoleDefinition> nobodys = new ArrayList<>();
	/** Whether a player has been the Demon, by their own character, since the game began. */
	private boolean hasHadADemon;
	private final List<ReminderToken> tokens = new ArrayList<>();
	private int nextTokenId = 1;

	private final List<GameListener> listeners = new ArrayList<>();
	private final List<Message> outbox = new ArrayList<>();
	private final List<Message> log = new ArrayList<>();

	// Day state, reset at each dawn.
	private final List<Nomination> nominationsToday = new ArrayList<>();
	private final Set<Integer> nominatedToday = new HashSet<>();
	private final Set<Integer> nominatorsToday = new HashSet<>();
	private final Set<Integer> exileCalledToday = new HashSet<>();
	private Nomination currentVote;
	private Integer aboutToDieSeatId;
	/** Whether only the Storyteller knows who is about to die, or that nobody is: a secret vote has been counted today. Until dusk. */
	private boolean markIsSecret;
	/** The dead who have spent their ghost vote in a secret vote today: the town sees it go at the end of the day. */
	private final Set<Integer> spentInSecret = new HashSet<>();
	private int highestVoteCount;
	private boolean executedToday;
	private int nextNominationId = 1;

	/** Players pointing at players now, by day or in the night; null while they aren't. */
	private Pointing pointing;

	// Deaths during a night are announced together at dawn.
	private final List<Integer> diedTonight = new ArrayList<>();
	// Who the town took to be alive when the night began: what happens in the night is theirs to learn at dawn.
	private final Set<Integer> aliveAtNightfall = new LinkedHashSet<>();
	// The ghost vote the town saw on someone who came back to life tonight, until dawn tells them.
	private final Map<Integer, Boolean> ghostBeforeRevival = new HashMap<>();

	// Who is dead to everyone's eyes but alive: an ability let them live on, until they die again.
	private final Set<Integer> lookingDead = new HashSet<>();

	// ---------------------------------------------------------------- setup

	/** Seats a new player at the end of the circle. Setup only. */
	public Seat addPlayer(String playerId, String name) {
		return addPlayer(playerId, name, true);
	}

	/** Seats a new player, who may be away ({@link #setConnected}). Setup only. */
	public Seat addPlayer(String playerId, String name, boolean isHere) {
		requirePhase(Phase.SETUP);
		checkNewPlayer(playerId, name);
		Seat seat = new Seat(nextSeatId++, playerId, name);
		seat.setConnected(isHere);
		seats.add(seat);
		return seat;
	}

	/** Adds a seat with nobody in it yet, at the end of the circle: someone takes it later. Setup only. */
	public Seat addEmptySeat() {
		requirePhase(Phase.SETUP);
		int id = nextSeatId++;
		Seat seat = new Seat(id, Seat.EMPTY_PREFIX + id, "Seat " + id);
		seat.setConnected(false);
		seats.add(seat);
		nameEmptySeats();
		return seat;
	}

	/**
	 * An empty seat is called by its place in the circle: the third is "Seat 3", whatever was added, moved or taken
	 * away before it. (That is the number the town's homes and doors go by, too.)
	 */
	private void nameEmptySeats() {
		for (int i = 0; i < seats.size(); i++) {
			Seat seat = seats.get(i);
			if (seat.isEmpty()) {
				seat.rebind(seat.playerId(), "Seat " + (i + 1));
			}
		}
	}

	/** Someone takes an empty seat (and whatever character is waiting on it). */
	public void claimSeat(int seatId, String playerId, String name) {
		Seat seat = seat(seatId);
		if (!seat.isEmpty()) {
			throw new GameRuleException(seat.name() + " already sits there.");
		}
		checkNewPerson(playerId, name);
		seat.rebind(playerId, name);
		seat.setConnected(true);
		circleChanged();
		if (phase != Phase.SETUP) {
			announce(name + " takes an empty seat.");
		}
	}

	/** Empties a seat: the player leaves it, the seat (and its character) stays for someone else to take. */
	public void vacateSeat(int seatId) {
		Seat seat = seat(seatId);
		if (seat.isEmpty()) {
			throw new GameRuleException(seat.name() + " is empty already.");
		}
		String who = seat.name();
		seat.rebind(Seat.EMPTY_PREFIX + seat.id(), "Seat " + seat.id());
		seat.setConnected(false);
		nameEmptySeats();
		circleChanged();
		if (phase != Phase.SETUP) {
			announce(who + " leaves their seat.");
		}
	}

	/** Moves a seat to another place in the circle (0 is the first). Setup only. */
	public void moveSeat(int seatId, int toIndex) {
		requirePhase(Phase.SETUP);
		Seat seat = seat(seatId);
		seats.remove(seat);
		seats.add(Math.clamp(toIndex, 0, seats.size()), seat);
		nameEmptySeats();
	}

	/** Seats everyone in a new, random order. Setup only. */
	public void shuffleSeats(Random random) {
		requirePhase(Phase.SETUP);
		Collections.shuffle(seats, random);
		nameEmptySeats();
	}

	/** Takes away the seats nobody sits in. Setup only. */
	public void removeEmptySeats() {
		requirePhase(Phase.SETUP);
		for (Seat seat : List.copyOf(seats)) {
			if (seat.isEmpty()) {
				removePlayer(seat.id());
			}
		}
	}

	/** Takes away every seat. Setup only. */
	public void removeAllSeats() {
		requirePhase(Phase.SETUP);
		seats.clear();
		tokens.clear();
		nobodys.clear();
	}

	/** Removes a player before the game starts. */
	public void removePlayer(int seatId) {
		requirePhase(Phase.SETUP);
		Seat seat = seat(seatId);
		seats.remove(seat);
		tokens.removeIf(t -> t.seatId() == seatId);
		nameEmptySeats();
	}

	/** Gives a seat its character. Setup only; use {@link #changeCharacter} once the game has started. */
	public void assignCharacter(int seatId, RoleDefinition role) {
		requirePhase(Phase.SETUP);
		Seat seat = seat(seatId);
		requireSeatable(role);
		seat.setRoles(role, role);
		nobodys.remove(role);
		seat.setTeam(characterOf(seat).type().defaultTeam());
		tellTeamIfUnusual(seat);
	}

	/**
	 * Changes a player's alignment. During a game, {@code tellPlayer} says whether they hear of it at once. If not,
	 * only the Storyteller's grimoire changes: the player goes on thinking what they did until they are told
	 * ({@link #tellAlignment}).
	 */
	public void setTeam(int seatId, Team team, boolean tellPlayer) {
		requireNotEnded();
		Objects.requireNonNull(team, "team");
		Seat seat = seat(seatId);
		seat.setTeam(team);
		if (phase == Phase.SETUP || tellPlayer) {
			tellTeamIfUnusual(seat);
		}
		if (tellPlayer && phase != Phase.SETUP) {
			sendPrivate(seatId, "You are now " + team.displayName() + ".");
		}
	}

	/** The Storyteller has told a player an alignment (truly or not): it is what their own screen shows from now on. */
	public void tellAlignment(int seatId, Team said) {
		requireNotEnded();
		seat(seatId).setToldTeam(Objects.requireNonNull(said, "said"));
	}

	/** The Storyteller has told a player which character they are (truly or not): it is what their own screen shows. */
	public void tellCharacter(int seatId, RoleDefinition said) {
		requireNotEnded();
		Seat seat = seat(seatId);
		requireRole(seat);
		requireSeatable(said);
		seat.setShownRole(said);
	}

	/** The three good characters shown to the Demon as safe bluffs. */
	public void setDemonBluffs(List<RoleDefinition> bluffs) {
		setDemonBluffs(bluffs, false);
	}

	/**
	 * Sets the bluffs. Unusual choices (more than 3, evil characters, characters
	 * in play, repeats) are warnings the Storyteller can override.
	 */
	public void setDemonBluffs(List<RoleDefinition> bluffs, boolean override) {
		requireNotEnded();
		List<String> warnings = new ArrayList<>();
		if (bluffs.size() > 3) {
			warnings.add("The Demon is normally shown at most 3 bluffs, not " + bluffs.size() + ".");
		}
		Set<String> inPlay = charactersInPlay();
		for (RoleDefinition bluff : bluffs) {
			if (bluff.type() != CharacterType.TOWNSFOLK && bluff.type() != CharacterType.OUTSIDER) {
				warnings.add(bluff.name() + " is not a good character; bluffs are normally good.");
			}
			// (With the Pope a character in play may be a bluff as well.)
			if (inPlay.contains(bluff.id()) && fabled.stream().noneMatch(npc -> npc.has(SpecialFeature.Kind.MORE_THAN_ONE_GOOD))) {
				warnings.add(bluff.name() + " is in play.");
			}
		}
		if (bluffs.stream().map(RoleDefinition::id).distinct().count() != bluffs.size()) {
			warnings.add("The same character is shown twice.");
		}
		RuleWarning.check(warnings, override);
		demonBluffs.clear();
		demonBluffs.addAll(bluffs);
	}

	/**
	 * Sets the default order characters wake in (normally the server's night
	 * order file). A script's own night order still takes precedence where it has
	 * one. Can be changed between nights.
	 */
	public void setNightOrderSheet(NightOrderSheet sheet) {
		requireNotEnded();
		defaultNightOrder = Objects.requireNonNull(sheet, "sheet");
	}

	/** The night order in effect: the script's lists where it has them, otherwise the default. */
	public NightOrderSheet nightOrderSheet() {
		return script == null ? defaultNightOrder : script.nightOrderSheet(defaultNightOrder);
	}

	/**
	 * Plays this game on a script. Its Fabled and Loric characters join the game,
	 * and its night order (if it has one) is used. Setup only.
	 */
	public void useScript(Script script) {
		requirePhase(Phase.SETUP);
		Objects.requireNonNull(script, "script");
		if (this.script != null) {
			// The Fabled and Loric the earlier script brought go with it, and their tokens with them.
			List<String> gone = fabled.stream().map(RoleDefinition::id).filter(this.script::contains).toList();
			fabled.removeIf(f -> gone.contains(f.id()));
			tokens.removeIf(t -> gone.contains(t.sourceRoleId()) && !script.contains(t.sourceRoleId()));
		}
		nobodys.removeIf(role -> !script.contains(role.id()));
		this.script = script;
		for (RoleDefinition role : script.characters()) {
			boolean storytellerSide = role.type() == CharacterType.FABLED || role.type() == CharacterType.LORIC;
			if (storytellerSide && fabled.stream().noneMatch(f -> f.id().equals(role.id()))) {
				fabled.add(role);
			}
		}
	}

	public Optional<Script> script() {
		return Optional.ofNullable(script);
	}

	/**
	 * Tells the game how to find any character the server has, by id. A reminder token's character is looked up there
	 * when the script doesn't have it, or the game has no script.
	 */
	public void setKnownCharacters(Function<String, Optional<RoleDefinition>> known) {
		this.known = Objects.requireNonNull(known, "known");
	}

	/** Adds a Fabled or Loric character to the game. */
	public void addFabled(RoleDefinition role) {
		requireNotEnded();
		if (role.type() != CharacterType.FABLED && role.type() != CharacterType.LORIC) {
			throw new GameRuleException(role.name() + " is not a Fabled or Loric character.");
		}
		if (fabled.stream().anyMatch(f -> f.id().equals(role.id()))) {
			throw new GameRuleException(role.name() + " is already in play.");
		}
		fabled.add(role);
		if (phase != Phase.SETUP) {
			announce("The Storyteller adds the " + role.name() + ".");
		}
	}

	/**
	 * Takes a character that no player has out of the game, with its tokens: a Fabled or Loric character, which everyone
	 * is told; or one that is nobody's ({@link #nobodys}), which only the Storyteller knows of.
	 */
	public void removeFabled(String roleId) {
		requireNotEnded();
		RoleDefinition role = Stream.concat(fabled.stream(), nobodys.stream()).filter(r -> r.id().equals(roleId)).findFirst()
			.orElseThrow(() -> new GameRuleException("That character isn't in play."));
		remindersOf(role.id()).forEach(token -> removeReminder(token.id()));
		nobodys.remove(role);
		boolean everyoneSawIt = fabled.remove(role);
		if (everyoneSawIt && phase != Phase.SETUP) {
			announce("The Storyteller removes the " + role.name() + ".");
		}
	}

	/**
	 * Checks the setup and starts the first night. Every player learns the
	 * character they believe they have.
	 *
	 * @return warnings for the Storyteller, such as character counts that don't
	 *         match the usual numbers (fine when a setup-changing character is in play)
	 */
	public List<String> start() {
		List<String> warnings = startWarnings();
		phase = Phase.FIRST_NIGHT;
		night = 1;
		noteADemon();
		nightBegins();
		announce("The game begins. Night 1 falls.");
		tokens.forEach(this::sayWhereItIs);
		for (Seat seat : seats) {
			tellTeamIfUnusual(seat);
			tellCharacter(seat, "You are the ");
		}
		warnings.forEach(this::tellStoryteller);
		activeJinxes().forEach(j -> tellStoryteller("Jinx in play (" + nameOf(j.characterId()) + " + " + nameOf(j.otherId()) + "): " + j.reason()));
		if (script != null) {
			script.extraRules().forEach(rule -> tellStoryteller("A rule of this script: " + rule));
		}
		notifyListeners(l -> l.onPhaseChange(this, phase));
		return warnings;
	}

	/**
	 * What is unusual about the setup as it stands (the wrong number of a type, a character twice, one that isn't on
	 * the script), for the Storyteller to see before the game starts; nothing changes. A setup the game can't start
	 * with at all (an empty seat, a player with no character) is refused, as {@link #start} refuses it.
	 */
	public List<String> startWarnings() {
		requirePhase(Phase.SETUP);
		for (Seat seat : seats) {
			if (seat.isEmpty()) {
				throw new GameRuleException(seat.name() + " is empty: wait for someone to take it, or remove it.");
			}
			if (!seat.hasRole()) {
				throw new GameRuleException(seat.name() + " has not been given a character.");
			}
			if (seat.team() == null) {
				throw new GameRuleException(seat.name() + " is a Traveller and needs an alignment.");
			}
		}
		int players = nonTravellerCount();
		Distribution expected = Distribution.forPlayerCount(players);
		for (GameListener listener : List.copyOf(listeners)) {
			try {
				expected = Objects.requireNonNull(listener.adjustDistribution(this, expected));
			} catch (RuntimeException e) {
				tellStoryteller("A setup rule failed and was skipped: " + e.getMessage());
			}
		}
		List<String> warnings = new ArrayList<>();
		Map<CharacterType, Integer> actual = new EnumMap<>(CharacterType.class);
		seats.stream().filter(s -> !s.isTraveller())
			.forEach(s -> actual.merge(characterOf(s).type(), 1, Integer::sum));
		for (RoleDefinition role : nobodys) {
			// It is there, and so is the one more that was dealt in its place.
			actual.merge(role.type(), 1, Integer::sum);
			role.dealtInItsPlace().ifPresent(type -> actual.merge(type, -1, Integer::sum));
		}
		for (CharacterType type : List.of(CharacterType.TOWNSFOLK, CharacterType.OUTSIDER, CharacterType.MINION, CharacterType.DEMON)) {
			int have = actual.getOrDefault(type, 0);
			int want = expected.countOf(type);
			if (have != want) {
				warnings.add("Expected " + want + " " + type.displayName(want) + " for " + players + " players, found " + have
					+ ". This is fine only if a character in play changes the setup.");
			}
		}
		seats.stream().filter(seat -> !canRepeat(seat.trueRole())).collect(Collectors.groupingBy(s -> s.trueRole().id(), Collectors.counting()))
			.forEach((id, count) -> {
				if (count > 1) {
					warnings.add("The character '" + id + "' is held by " + count + " players.");
				}
			});
		if (script != null) {
			for (Seat seat : seats) {
				if (!script.contains(seat.trueRole().id())) {
					warnings.add(seat.name() + "'s character " + seat.trueRole().name() + " is not on the script \""
						+ script.name() + "\".");
				}
				boolean misled = !seat.shownRole().id().equals(seat.trueRole().id());
				if (misled && !script.contains(seat.shownRole().id())) {
					warnings.add(seat.name() + " believes they are the " + seat.shownRole().name()
						+ ", which is not on the script \"" + script.name() + "\".");
				}
			}
			for (RoleDefinition bluff : demonBluffs) {
				if (!script.contains(bluff.id())) {
					warnings.add("The bluff " + bluff.name() + " is not on the script \"" + script.name() + "\".");
				}
			}
		}
		return List.copyOf(warnings);
	}

	/** Whether a character can be in this game more than once, with who else is in it ({@link Bag#canRepeat}). */
	private boolean canRepeat(RoleDefinition role) {
		return Bag.canRepeat(role, Stream.concat(seats.stream().filter(Seat::hasRole).map(this::characterOf), fabled.stream()).toList());
	}

	// ---------------------------------------------------------- players

	/** A Traveller joins (before or during the game). Their character is public; their alignment is not. */
	public Seat addTraveller(String playerId, String name, RoleDefinition role, Team team) {
		requireNotEnded();
		checkNewPlayer(playerId, name);
		if (role.type() != CharacterType.TRAVELLER) {
			throw new GameRuleException(role.name() + " is not a Traveller.");
		}
		Objects.requireNonNull(team, "team");
		Seat seat = new Seat(nextSeatId++, playerId, name);
		seat.setRoles(role, role);
		seat.setTeam(team);
		tellTeamIfUnusual(seat);
		seats.add(seat);
		aliveAtNightfall.add(seat.id());
		circleChanged();
		if (phase != Phase.SETUP) {
			announce(name + " joins as the " + role.name() + " (a Traveller).");
			tellCharacter(seat, "You are the ");
		}
		return seat;
	}

	/** A Traveller leaves the game. They don't die; they are simply no longer in the circle. */
	public void travellerLeaves(int seatId) {
		requireNotEnded();
		Seat seat = seat(seatId);
		if (!seat.isTraveller()) {
			throw new GameRuleException(seat.name() + " is not a Traveller. Other players can't leave mid-game; "
				+ "give their seat to a substitute instead.");
		}
		if (currentVote != null && (currentVote.nomineeSeatId() == seatId || currentVote.nominatorSeatId() == seatId)) {
			throw new GameRuleException("Finish or cancel the current vote first.");
		}
		if (currentVote != null) {
			currentVote.lower(seatId);
		}
		seats.remove(seat);
		// The tokens beside them go with them, and those of their character, unless somebody else has it too.
		String theirs = seat.trueRole().id();
		boolean isAnothers = seats.stream().anyMatch(other -> other.hasRole() && other.trueRole().id().equals(theirs));
		tokens.removeIf(t -> t.seatId() == seatId || !isAnothers && t.sourceRoleId().equals(theirs));
		nameEmptySeats();
		if (Objects.equals(aboutToDieSeatId, seatId)) {
			aboutToDieSeatId = null;
		}
		circleChanged();
		announce(seat.name() + " the " + seat.trueRole().name() + " leaves the game.");
	}

	/** Hands a seat to a different person (a substitute), keeping its character and state. */
	public void substitutePlayer(int seatId, String newPlayerId, String newName) {
		Seat seat = seat(seatId);
		checkNewPerson(newPlayerId, newName);
		String oldName = seat.name();
		seat.rebind(newPlayerId, newName);
		seat.setConnected(true);
		circleChanged();
		if (phase != Phase.SETUP) {
			announce(newName + " takes over " + oldName + "'s seat.");
		}
	}

	/**
	 * Records a disconnect or reconnect. This never changes the game itself:
	 * the seat, character and votes are kept, and the player's private messages
	 * are still in their inbox when they return.
	 *
	 * @return false if that person isn't in the game
	 */
	public boolean setConnected(String playerId, boolean connected) {
		Optional<Seat> found = seatOfPlayer(playerId);
		if (found.isEmpty()) {
			return false;
		}
		Seat seat = found.get();
		if (seat.isConnected() != connected) {
			seat.setConnected(connected);
			tellStoryteller(seat.name() + (connected ? " reconnected." : " disconnected."));
		}
		return true;
	}

	// ------------------------------------------------------ characters

	/** Changes a player's character mid-game. Their alignment is unchanged; use {@link #setTeam} for that. */
	public void changeCharacter(int seatId, RoleDefinition role, boolean tellPlayer) {
		requireInProgress();
		Seat seat = seat(seatId);
		requireSeatable(role);
		nobodys.remove(role);
		if (tellPlayer) {
			seat.setRoles(role, role);
			tellTeamIfUnusual(seat);
			tellCharacter(seat, "You are now the ");
			tellStoryteller(seat.name() + " is now the " + role.name() + ".");
		} else {
			// Only the grimoire changes: the player goes on believing what they did, until the Storyteller tells them.
			seat.setRoles(role, seat.shownRole() == null ? role : seat.shownRole());
			tellStoryteller(seat.name() + " is now the " + role.name() + ". They haven't been told.");
		}
		noteADemon();
	}

	/** Who the evil players are told of on the first night, as the circle stands now. */
	public EvilInfo evilInfo() {
		return new EvilInfo(this);
	}

	// -------------------------------------------------------- reminders

	/**
	 * The character a seat truly is, for the setup's numbers, for true information (an Undertaker, a Ravenkeeper), for what
	 * the evil players learn of each other and for the reveal after the game: its own, or the one whose "Is the ..." token
	 * sits beside it. The Drunk's player holds a Townsfolk, but they are the Drunk, an Outsider; a Philosopher who gained
	 * the Dreamer's ability holds the Dreamer, and is the Philosopher. The token's character is looked up on the script,
	 * then among the characters the server has ({@link #setKnownCharacters}).
	 */
	public RoleDefinition characterOf(Seat seat) {
		return named(seat).stream().filter(Named::holds).findFirst().map(Named::role).orElse(seat.trueRole());
	}

	/**
	 * A token beside a player that says who they really are.
	 *
	 * @param holds whether that can be, with the character they hold: a token stays where it lies when that one changes
	 */
	private record Named(ReminderToken token, RoleDefinition role, boolean holds) {
	}

	/** The tokens beside a player that say who they really are: the ones the player isn't to know of first. */
	private List<Named> named(Seat seat) {
		return remindersOn(seat.id()).stream().flatMap(token -> character(token.sourceRoleId()).filter(role -> role.isNamedBy(token.label()))
			.map(role -> new Named(token, role, seat.hasRole() && canBeSecretly(role, seat.trueRole().type()))).stream())
			.sorted(Comparator.comparing(named -> !isKeptFromThem(named.role()))).toList();
	}

	/** The character with this id: the script's, or else the server's; empty for "", a custom token's. */
	public Optional<RoleDefinition> character(String roleId) {
		return roleId.isEmpty() ? Optional.empty() : script().flatMap(s -> s.find(roleId)).or(() -> known.apply(roleId));
	}

	private String nameOf(String roleId) {
		return character(roleId).map(RoleDefinition::name).orElse(roleId);
	}

	/**
	 * Whether someone who holds a character of this type can really be this one. (A token stays where it lies when the
	 * character beside it changes: the Philosopher who was swapped with the Demon is no Philosopher any more.)
	 */
	public static boolean canBeSecretly(RoleDefinition really, CharacterType held) {
		boolean good = held == CharacterType.TOWNSFOLK || held == CharacterType.OUTSIDER;
		return switch (really.id()) {
			case "philosopher", CharacterIds.MARIONETTE -> good;
			case CharacterIds.ALCHEMIST -> held == CharacterType.MINION;
			default -> really.neverDealt() ? held == CharacterType.TOWNSFOLK : held != CharacterType.DEMON;
		};
	}

	/** Whether a player who really is this character isn't to know it: the Drunk, the Marionette. */
	private static boolean isKeptFromThem(RoleDefinition really) {
		return really.neverDealt() || really.id().equals(CharacterIds.MARIONETTE);
	}

	/**
	 * Whether a player given this character keeps the one they hold, with its token beside them, as they aren't to know:
	 * the Drunk always, the Marionette where they hold a good character.
	 */
	public boolean isGivenAsAToken(RoleDefinition role, Seat seat) {
		return role.neverDealt() || role.id().equals(CharacterIds.MARIONETTE) && seat.hasRole() && canBeSecretly(role, seat.trueRole().type());
	}

	/** A token beside a player that says they are really someone else, whether or not that can still be; what it says. */
	public Optional<String> tokenNamingThem(int seatId) {
		return named(seat(seatId)).stream().map(named -> named.token().label()).findFirst();
	}

	/** Whether a player is really someone else than they think, by a token beside them, and isn't to be told. */
	public boolean isSecretlySomeoneElse(Seat seat) {
		return seat.hasRole() && !characterOf(seat).id().equals(seat.trueRole().id()) && isKeptFromThem(characterOf(seat));
	}

	/**
	 * The side a player may be told they are on: theirs. But with the side of someone they aren't to know they are (an evil
	 * Marionette), it is the one that goes with the character they hold. A Drunk who has turned evil may know it.
	 */
	public Team sideToTell(Seat seat) {
		return isSecretlySomeoneElse(seat) && seat.team() == characterOf(seat).type().defaultTeam() ? seat.trueRole().type().defaultTeam()
			: seat.team();
	}

	/**
	 * The player whose ability of this character works, if there is one: whoever holds it, though they are really the
	 * Philosopher, but not when they are poisoned or drunk, or only think they are it. They are alive, or dead with their
	 * ability (one of the Vigormortis's Minions). (A Magician has none while a Vizier is in play, by their official jinx.)
	 */
	public Optional<Seat> atWork(String roleId) {
		return seats.stream().filter(seat -> isAtWork(seat, roleId)).findFirst();
	}

	/** Whether this is a player whose ability of this character works (see {@link #atWork}): there can be two. */
	boolean isAtWork(Seat seat, String roleId) {
		return (seat.isAlive() || hasEffect(seat.id(), TokenEffect.KEEPS_ABILITY)) && seat.hasRole() && seat.trueRole().id().equals(roleId) && !abilityIsBroken(seat.id())
			&& !(roleId.equals(CharacterIds.MAGICIAN) && seats.stream().anyMatch(other -> other.hasRole() && other.trueRole().id().equals(VIZIER)));
	}

	/**
	 * The characters in play, by id: the ones the players have, the ones they believe they have, and the one that is
	 * never dealt, by its token ({@link #characterOf}). With the Drunk's token beside the Chef, both are in play: the
	 * Drunk is, and somebody claims the Chef. Then the ones that are nobody's ({@link #nobodys}).
	 */
	public Set<String> charactersInPlay() {
		return Stream.concat(seats.stream().flatMap(seat -> Stream.of(seat.trueRole(), seat.shownRole(), characterOf(seat))), nobodys.stream())
			.filter(Objects::nonNull).map(RoleDefinition::id).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** Puts the characters in the game that no player has: chosen for it, but dealt to nobody (Lil' Monsta). Setup only. */
	public void setNobodys(List<RoleDefinition> characters) {
		requirePhase(Phase.SETUP);
		nobodys.clear();
		nobodys.addAll(characters);
	}

	/** The characters in the game that no player has. */
	public List<RoleDefinition> nobodys() {
		return List.copyOf(nobodys);
	}

	/** Whether a character is in the game and nobody's. */
	public boolean isNobodys(String roleId) {
		return nobodys.stream().anyMatch(role -> role.id().equals(roleId));
	}

	/**
	 * Puts the reminder token of a character a player isn't to know they are (the Drunk, the Marionette) beside a seat,
	 * saying what that character's own token says. The token breaks their ability, and they keep the character they hold.
	 * Any other token of that character goes, however it was placed: there is one at a time, unless the character can be
	 * in the game more than once.
	 */
	public ReminderToken makeSecretly(int seatId, RoleDefinition role) {
		// The new token goes down first: if it is refused, the old one is still there.
		boolean alone = !canRepeat(role);
		ReminderToken token = placeSecretly(seatId, role);
		if (alone) {
			tokens.stream().filter(older -> older.id() != token.id() && older.sourceRoleId().equals(role.id())).map(ReminderToken::id).toList()
				.forEach(this::removeReminder);
		}
		return token;
	}

	private ReminderToken placeSecretly(int seatId, RoleDefinition role) {
		String label = secretLabel(role);
		return placeReminder(role.id(), label, seatId, role.neverDealt() ? TokenEffect.DRUNK : TokenWords.effect(label, role.id()));
	}

	/**
	 * New characters have been dealt, and these players aren't to know who they are: each gets a token of that character
	 * (see {@link #makeSecretly}). Every token of an earlier deal that says who a player really is, or that they are the
	 * Demon now, goes first.
	 */
	public void dealSecretly(Map<Integer, RoleDefinition> who) {
		requirePhase(Phase.SETUP);
		Stream.concat(seats.stream().flatMap(seat -> named(seat).stream()).map(Named::token), tokens.stream().filter(this::marksTheDemon))
			.map(ReminderToken::id).toList().forEach(this::removeReminder);
		who.forEach(this::placeSecretly);
	}

	/**
	 * Takes off the tokens that say a player is really someone else, as they are about to become another character for good
	 * (a Pit-Hag's doing). A Philosopher's own, laid down just before their new character, stays.
	 *
	 * @return what the tokens said
	 */
	public List<String> forgetWhoTheyWere(int seatId) {
		Seat seat = seat(seatId);
		// (Also one that says nothing just now: beside a Demon, it would speak again beside a Townsfolk.)
		List<ReminderToken> off = named(seat).stream().filter(named -> !seat.hasRole() || !named.role().id().equals(seat.trueRole().id()))
			.map(Named::token).toList();
		tokens.removeAll(off);
		return off.stream().map(ReminderToken::label).toList();
	}

	/**
	 * What the token of a character a player isn't to know they are says: its own token that names them, or "Is the" and
	 * its name.
	 */
	private static String secretLabel(RoleDefinition role) {
		return Stream.concat(role.reminders().stream(), role.globalReminders().stream())
			.filter(text -> text.toLowerCase(Locale.ROOT).contains(role.name().toLowerCase(Locale.ROOT))).findFirst()
			.orElse("Is the " + role.name());
	}

	/**
	 * Does something with a player's tokens. Where that makes them really someone of the other side (the Marionette's token
	 * put down, or taken off), they go over to it with it, quietly.
	 */
	private void withTheirSide(int seatId, Runnable change) {
		Seat seat = findSeat(seatId).filter(Seat::hasRole).orElse(null);
		Team before = seat == null ? null : characterOf(seat).type().defaultTeam();
		change.run();
		if (before != null && before == seat.team()) {
			Team now = characterOf(seat).type().defaultTeam();
			seat.setTeam(now == null ? before : now);
		}
	}

	/** Places a private reminder token (only the Storyteller sees it). */
	public ReminderToken placeReminder(String sourceRoleId, String label, int seatId, TokenEffect effect) {
		requireNotEnded();
		seat(seatId);
		if (label == null || label.isBlank()) {
			throw new GameRuleException("A reminder token needs a label.");
		}
		String source = sourceRoleId == null ? "" : sourceRoleId;
		boolean isPublic = character(source).filter(role -> role.has(SpecialFeature.Kind.PUBLIC_TOKENS)).isPresent();
		ReminderToken token = new ReminderToken(nextTokenId++, label, source, seatId, effect == null ? TokenEffect.NONE : effect, isPublic);
		if (marksTheDemon(token)) {
			// There is one babysitter at a time.
			tokens.removeIf(older -> older.sourceRoleId().equals(source) && marksTheDemon(older));
		}
		withTheirSide(seatId, () -> tokens.add(token));
		sayWhereItIs(token);
		noteTheDemon(token);
		return token;
	}

	/** Whoever a token makes the Demon is it from now on: abilities hear of it, one who is dead is a dead Demon, and one who is alive is not. */
	private void noteTheDemon(ReminderToken token) {
		if (phase == Phase.SETUP || !marksTheDemon(token)) {
			return;
		}
		notifyListeners(l -> l.onDemonMarked(this, token));
		if (reallyAlive(seat(token.seatId()))) {
			dismissDemonIsDead();
		} else {
			checkWin();
		}
	}

	/** Tells everyone where a token lies that they can all see. */
	private void sayWhereItIs(ReminderToken token) {
		if (token.isPublic() && phase != Phase.SETUP) {
			announce("The Storyteller places a \"" + token.label() + "\" token by " + seat(token.seatId()).name() + ".");
		}
	}

	public void removeReminder(int tokenId) {
		ReminderToken token = token(tokenId);
		withTheirSide(token.seatId(), () -> tokens.remove(token));
		if (phase != Phase.SETUP && marksTheDemon(token)) {
			notifyListeners(l -> l.onDemonUnmarked(this, token));
		}
	}

	/** Moves a reminder token next to another seat (dragging it in the grimoire). */
	public ReminderToken moveReminder(int tokenId, int seatId) {
		seat(seatId);
		int from = token(tokenId).seatId();
		withTheirSide(from, () -> withTheirSide(seatId, () -> replaceToken(tokenId,
			t -> new ReminderToken(t.id(), t.label(), t.sourceRoleId(), seatId, t.effect(), t.isPublic()))));
		ReminderToken token = token(tokenId);
		if (from != seatId) {
			sayWhereItIs(token);
			noteTheDemon(token);
		}
		return token;
	}

	private ReminderToken token(int tokenId) {
		return tokens.stream().filter(token -> token.id() == tokenId).findFirst()
			.orElseThrow(() -> new GameRuleException("There is no reminder token " + tokenId + "."));
	}

	/**
	 * Makes a token public (shown in every player's grimoire) or private again.
	 * Only the Storyteller decides this.
	 */
	public ReminderToken setReminderPublic(int tokenId, boolean isPublic) {
		ReminderToken token = replaceToken(tokenId,
			t -> new ReminderToken(t.id(), t.label(), t.sourceRoleId(), t.seatId(), t.effect(), isPublic));
		sayWhereItIs(token);
		return token;
	}

	private ReminderToken replaceToken(int tokenId, UnaryOperator<ReminderToken> change) {
		for (int i = 0; i < tokens.size(); i++) {
			if (tokens.get(i).id() == tokenId) {
				ReminderToken updated = change.apply(tokens.get(i));
				tokens.set(i, updated);
				return updated;
			}
		}
		throw new GameRuleException("There is no reminder token " + tokenId + ".");
	}

	private List<ReminderToken> remindersOf(String roleId) {
		return tokens.stream().filter(t -> t.sourceRoleId().equals(roleId)).toList();
	}

	public List<ReminderToken> remindersOn(int seatId) {
		return tokens.stream().filter(t -> t.seatId() == seatId).toList();
	}

	public boolean hasEffect(int seatId, TokenEffect effect) {
		return tokens.stream().anyMatch(t -> t.seatId() == seatId && t.effect() == effect);
	}

	/**
	 * True if the seat's ability doesn't work: by a token beside it (they are poisoned or drunk, the Preacher chose them, or
	 * they are really the Marionette), or by one that makes everyone else drunk (the Minstrel's; Travellers stay sober).
	 */
	public boolean abilityIsBroken(int seatId) {
		return isBroken(seatId, this::doesWhatItSays);
	}

	private boolean isBroken(int seatId, Predicate<ReminderToken> doesWhatItSays) {
		return tokens.stream().anyMatch(t -> t.seatId() == seatId ? t.effect().breaksAbility() && doesWhatItSays.test(t)
			: t.effect() == TokenEffect.OTHERS_DRUNK && !findSeat(seatId).map(Seat::isTraveller).orElse(true));
	}

	/**
	 * Whether a token that breaks an ability does so now. The Preacher's: only while the Preacher's own ability works. (One
	 * beside a Preacher asks nobody: it would be asked about itself.)
	 */
	public boolean doesWhatItSays(ReminderToken token) {
		return token.effect() != TokenEffect.NO_ABILITY
			|| findSeat(token.seatId()).filter(seat -> seat.hasRole() && seat.trueRole().id().equals(token.sourceRoleId())).isPresent()
			|| hasItsAbility(token.sourceRoleId());
	}

	/** Whether the town takes a player to be alive: whoever has died in the night is, until dawn. */
	public boolean seemsAlive(Seat seat) {
		return townView().seat(seat.id()).map(TownView.PublicSeat::alive).orElse(seat.isAlive());
	}

	/**
	 * Whether a player's ability works as far as they can tell: nothing breaks it, and they are alive, or dead with their
	 * ability. Whoever has been killed in the night isn't to learn of it by their ability before dawn.
	 */
	public boolean worksAsFarAsTheyKnow(Seat seat) {
		return !isBroken(seat.id(), this::seemsToDoWhatItSays) && (seemsAlive(seat) || hasEffect(seat.id(), TokenEffect.KEEPS_ABILITY));
	}

	/**
	 * The same, as far as whoever it lies beside can tell: whom the Preacher chose isn't to learn by it that the Preacher is
	 * drunk or poisoned, nor before everyone does that they have died, or come back to life.
	 */
	private boolean seemsToDoWhatItSays(ReminderToken token) {
		List<Seat> givers = seats.stream().filter(seat -> seat.hasRole() && seat.trueRole().id().equals(token.sourceRoleId())).toList();
		return token.effect() != TokenEffect.NO_ABILITY || givers.isEmpty() || givers.stream().anyMatch(this::seemsAlive);
	}

	// ---------------------------------------------------------- phases

	/**
	 * Night to day (dawn), or day to night (dusk, executing whoever is about to die unless today had its execution).
	 *
	 * @return what the dawn told the town, or what the dusk did
	 */
	public PhaseChange advancePhase() {
		if (pendingWin != null) {
			throw new GameRuleException("A win is waiting for the Storyteller: confirm it or dismiss it first.");
		}
		return switch (phase) {
			case SETUP -> throw new GameRuleException("Start the game first.");
			case FIRST_NIGHT, NIGHT -> dawn();
			case DAY -> dusk();
			case ENDED -> throw new GameRuleException("The game is over.");
		};
	}

	private PhaseChange.Dawn dawn() {
		requireNobodyPointing();
		// Told at dawn: whoever the town saw alive at nightfall and is dead now, and whoever it saw dead and is alive.
		List<Seat> died = diedTonight.stream().map(this::findSeat).flatMap(Optional::stream)
			.filter(seat -> !seat.isAlive() && aliveAtNightfall.contains(seat.id())).toList();
		List<Seat> returned = seats.stream().filter(seat -> seat.isAlive() && !aliveAtNightfall.contains(seat.id())).toList();
		diedTonight.clear();
		phase = Phase.DAY;
		day++;
		nominationsToday.clear();
		nominatedToday.clear();
		nominatorsToday.clear();
		exileCalledToday.clear();
		currentVote = null;
		aboutToDieSeatId = null;
		highestVoteCount = 0;
		executedToday = false;
		announce("Day " + day + " begins.");
		announce(died.isEmpty() ? "Nobody died last night." : names(died) + " died last night.");
		if (!returned.isEmpty()) {
			announce(names(returned) + (returned.size() == 1 ? " has" : " have") + " come back to life.");
		}
		notifyListeners(l -> l.onPhaseChange(this, phase));
		return new PhaseChange.Dawn(died, returned);
	}

	/** Night begins: the town's picture of who is alive stays as it is now until dawn. */
	private void nightBegins() {
		aliveAtNightfall.clear();
		seats.stream().filter(Seat::isAlive).forEach(seat -> aliveAtNightfall.add(seat.id()));
		ghostBeforeRevival.clear();
		spentInSecret.clear();
		markIsSecret = false;
	}

	/**
	 * What the whole town sees of the game by now. While they watch how somebody dies ({@link #townWatches}) the game is to
	 * them as it was before it: who is alive, the votes needed, the mark, the public tokens, and whether it is day or
	 * night. (Who comes or goes meanwhile does so at once.)
	 */
	public TownView townView() {
		if (!watching) {
			return viewToShow();
		}
		return view(lastSeen.phase(), lastSeen.day(), lastSeen.night(), lastSeen.aboutToDie(), seats.stream().map(this::seatAsLastSeen).toList(),
			lastSeen.tokens());
	}

	/** The vote that is open, as the town sees it: of a secret one, that there is one. */
	private TownView.Vote voteToShow() {
		if (currentVote == null) {
			return null;
		}
		boolean secret = currentVote.isSecret();
		return new TownView.Vote(currentVote.kind(), currentVote.nominatorSeatId(), currentVote.nomineeSeatId(), secret,
			secret ? List.of() : List.copyOf(currentVote.raisedHands()), secret ? List.of() : List.copyOf(currentVote.lockedHands()), secret ? 0 : votesCounted());
	}

	/** What the town is to see of the game, once they have seen all that is being shown to them. */
	private TownView viewToShow() {
		return view(phaseToShow(), day, night, markIsSecret ? null : aboutToDieSeatId, seats.stream().map(this::seatToShow).toList(),
			tokens.stream().filter(ReminderToken::isPublic).toList());
	}

	/** The town's view of these, less what lay beside a seat that has gone. */
	private TownView view(Phase phase, int day, int night, Integer aboutToDie, List<TownView.PublicSeat> circle, List<ReminderToken> beside) {
		return new TownView(phase, day, night, exileOpen() ? exileThreshold() : TownView.votesToExecute(circle), voteToShow(),
			aboutToDie != null && findSeat(aboutToDie).isPresent() ? aboutToDie : null, circle,
			beside.stream().filter(token -> findSeat(token.seatId()).isPresent()).toList());
	}

	/** A seat as the town is to be shown it: who dies or comes back to life in the night shows at dawn. */
	private TownView.PublicSeat seatToShow(Seat seat) {
		return new TownView.PublicSeat(seat.id(), seat.name(), looksAlive(seat), looksToHaveGhostVote(seat),
			seat.isTraveller() ? seat.trueRole().name() : null, seat.isConnected());
	}

	/** A seat to a town that still watches how somebody dies: as alive or dead as it was before it. */
	private TownView.PublicSeat seatAsLastSeen(Seat seat) {
		TownView.PublicSeat now = seatToShow(seat);
		return lastSeen.seat(seat.id()).map(was -> new TownView.PublicSeat(now.seatId(), now.name(), was.alive(),
			was.hasGhostVote(), now.travellerCharacter(), now.connected())).orElse(now);
	}

	/**
	 * Whether the town takes this player to be alive. By day that is simply whether they are; in the night nobody
	 * sees who dies or comes back (it is told at dawn), unless the Storyteller changed it quietly, to put the
	 * grimoire right.
	 */
	private boolean looksAlive(Seat seat) {
		return isAsAtNightfall() ? aliveAtNightfall.contains(seat.id()) : seat.isAlive();
	}

	/**
	 * Whether the town still takes everyone to be as they were at nightfall: until dawn, or as long as an ending in the
	 * night can be taken back, and the night can go on.
	 */
	private boolean isAsAtNightfall() {
		return (phase == Phase.ENDED && !endingStands ? endedFrom : phaseToShow()).isNight();
	}

	/** The ghost vote the town sees on a player it takes to be dead. */
	private boolean looksToHaveGhostVote(Seat seat) {
		if (isAsAtNightfall() && !aliveAtNightfall.contains(seat.id())) {
			// Came back to life tonight (and perhaps died again): as it was before, until dawn.
			return ghostBeforeRevival.getOrDefault(seat.id(), seat.hasGhostVote());
		}
		return seat.hasGhostVote() || spentInSecret.contains(seat.id());
	}

	/** Whom dusk would execute: by day, whoever is about to die, unless today has had its execution. */
	public Optional<Seat> duskWouldExecute() {
		return phase == Phase.DAY && !executedToday ? aboutToDie() : Optional.empty();
	}

	private PhaseChange.Dusk dusk() {
		requireNothingOpen();
		Optional<Seat> condemned = duskWouldExecute();
		ExecutionResult executed = null;
		if (condemned.isPresent()) {
			executed = execute(condemned.get().id(), true);
		} else if (!executedToday) {
			announce("Nobody was executed today.");
		}
		if (phase == Phase.ENDED || pendingWin != null || executed != null && asksListeners(l -> l.dayGoesOn(this))) {
			// Stay in the day until the Storyteller confirms or dismisses the win, or has seen to what comes of the execution.
			return new PhaseChange.Dusk(executed, false);
		}
		phase = Phase.NIGHT;
		night++;
		nightBegins();
		announce("Night " + night + " falls.");
		notifyListeners(l -> l.onPhaseChange(this, phase));
		return new PhaseChange.Dusk(executed, true);
	}

	// ---------------------------------------------------------- death

	/** Kills a living player. At night the death is announced at dawn; by day, at once. */
	public void kill(int seatId, DeathCause cause) {
		kill(seatId, cause, false);
	}

	/**
	 * Kills a living player. {@code quiet}: the Storyteller is putting the grimoire right, so the town is told
	 * nothing, now or at dawn.
	 */
	public void kill(int seatId, DeathCause cause, boolean quiet) {
		requireInProgress();
		Seat seat = seat(seatId);
		if (!seat.isAlive()) {
			throw new GameRuleException(seat.name() + " is already dead.");
		}
		boolean isShown = keptUntilShown(cause);
		die(seat, Objects.requireNonNull(cause, "cause"), phase.isNight() ? null : seat.name() + (isShown ? " dies." : " has died."), quiet);
	}

	/** By day the town is shown somebody they pointed at die, and is told only then: the game stays to it as it was until it has. */
	private boolean keptUntilShown(DeathCause cause) {
		if (cause != DeathCause.EXPLOSION || phase != Phase.DAY) {
			return false;
		}
		keepTheTownsPicture();
		return true;
	}

	/** Brings a dead player back to life. They regain their ghost vote for when they next die. */
	public void revive(int seatId) {
		revive(seatId, false);
	}

	/** Brings a dead player back to life; {@code quiet} tells the town nothing. */
	public void revive(int seatId, boolean quiet) {
		requireInProgress();
		Seat seat = seat(seatId);
		if (seat.isAlive()) {
			throw new GameRuleException(seat.name() + " is not dead.");
		}
		if (phase.isNight() && !aliveAtNightfall.contains(seatId)) {
			ghostBeforeRevival.putIfAbsent(seatId, seat.hasGhostVote());
		}
		if (!phase.isNight() && !quiet) {
			keepTheTownsPicture();
		}
		seat.setAlive(true);
		seat.setGhostVote(true);
		spentInSecret.remove(seatId);
		diedTonight.remove(Integer.valueOf(seatId));
		if (quiet) {
			// Put right in the grimoire: alive as far as the town knows, at once.
			aliveAtNightfall.add(seatId);
			ghostBeforeRevival.remove(seatId);
		}
		if (!phase.isNight() && !quiet) {
			announce(seat.name() + " has come back to life.");
		}
		tellStoryteller(seat.name() + " was revived" + (quiet ? " (quietly)." : "."));
	}

	/**
	 * The Storyteller marks a player for execution themself, or (with null) clears the mark: the count of a vote
	 * marks by the rules, and this is for when the Storyteller decides otherwise. After a secret vote it is theirs alone
	 * to know, as what that vote did is.
	 */
	public void markForExecution(Integer seatId) {
		requireInProgress();
		if (seatId == null) {
			if (aboutToDieSeatId != null) {
				aboutToDieSeatId = null;
				tellOfTheMark("Nobody is marked for execution now.");
			}
			return;
		}
		Seat seat = seat(seatId);
		aboutToDieSeatId = seat.id();
		tellOfTheMark(seat.name() + " is marked for execution.");
	}

	private void tellOfTheMark(String text) {
		if (markIsSecret) {
			tellStoryteller(text);
		} else {
			announce(text);
		}
	}

	/** Takes away a dead player's ghost vote (for abilities that remove it). */
	public void removeGhostVote(int seatId) {
		requireInProgress();
		seat(seatId).setGhostVote(false);
	}

	/** The Storyteller marks a dead player's ghost vote spent (a vote token goes on their shroud). Public. */
	public void takeGhostVote(int seatId) {
		requireInProgress();
		Seat seat = seat(seatId);
		if (seat.isAlive()) {
			throw new GameRuleException(seat.name() + " is alive; only dead players have a ghost vote.");
		}
		if (!seat.hasGhostVote()) {
			throw new GameRuleException(seat.name() + " has no ghost vote left.");
		}
		seat.setGhostVote(false);
		announce(seat.name() + " has no ghost vote any more.");
	}

	/** The Storyteller gives a dead player back the ghost vote they spent. Public. */
	public void giveGhostVote(int seatId) {
		requireInProgress();
		Seat seat = seat(seatId);
		if (seat.isAlive()) {
			throw new GameRuleException(seat.name() + " is alive; only dead players have a ghost vote.");
		}
		if (seat.hasGhostVote()) {
			throw new GameRuleException(seat.name() + " still has their ghost vote.");
		}
		seat.setGhostVote(true);
		// (One spent in a secret vote is still theirs as far as the town knows.)
		if (spentInSecret.remove(seatId)) {
			tellStoryteller(seat.name() + " has their ghost vote back.");
		} else {
			announce(seat.name() + " has their ghost vote back.");
		}
	}

	/** The Storyteller gives every dead player who has spent it their ghost vote back (the Ferryman's doing). Public. */
	public void giveGhostVotes() {
		requireInProgress();
		List<Seat> spent = seats.stream().filter(seat -> !seat.isAlive() && !seat.hasGhostVote()).toList();
		if (spent.isEmpty()) {
			throw new GameRuleException("Nobody has spent their ghost vote.");
		}
		spent.forEach(seat -> seat.setGhostVote(true));
		List<Seat> seen = spent.stream().filter(seat -> !spentInSecret.remove(seat.id())).toList();
		if (seen.size() < spent.size()) {
			tellStoryteller("The dead have their ghost votes back: " + names(spent) + ".");
		}
		if (!seen.isEmpty()) {
			announce("The dead have their ghost votes back: " + names(seen) + ".");
		}
	}

	/**
	 * The nearest living player on each side of a seat, skipping dead players.
	 * Returns one seat if only one other player is alive, none if nobody else is.
	 */
	public List<Seat> livingNeighbours(int seatId) {
		Seat seat = seat(seatId);
		int index = seats.indexOf(seat);
		int n = seats.size();
		List<Seat> result = new ArrayList<>(2);
		for (int step = 1; step < n; step++) {
			Seat left = seats.get(Math.floorMod(index - step, n));
			if (left.isAlive()) {
				result.add(left);
				break;
			}
		}
		for (int step = 1; step < n; step++) {
			Seat right = seats.get((index + step) % n);
			if (right.isAlive()) {
				if (!result.contains(right)) {
					result.add(right);
				}
				break;
			}
		}
		return List.copyOf(result);
	}

	/**
	 * Executes a player. Only one execution happens per day, and nominations
	 * close afterwards. Executing a dead player is allowed; they stay dead.
	 *
	 * @param dies false if an ability means the executed player survives
	 * @return how it ended for them
	 */
	public ExecutionResult execute(int seatId, boolean dies) {
		return execute(seatId, dies, false);
	}

	/** Executes a player; a second execution in a day is a warning the Storyteller can override. */
	public ExecutionResult execute(int seatId, boolean dies, boolean override) {
		requirePhase(Phase.DAY);
		requireNothingOpen();
		Seat seat = seat(seatId);
		RuleWarning.check(executedToday ? List.of("There has already been an execution today.") : List.of(), override);
		keepTheTownsPicture();
		executedToday = true;
		aboutToDieSeatId = null;
		announce(seat.name() + " is executed.");
		boolean forGood = dies && onlyLooksDead(seat);
		if (forGood) {
			// Dead to everyone's eyes already, and executed again: this time they die, before abilities hear of it.
			diesForGood(seat);
		}
		notifyListeners(l -> l.onExecution(this, seat, dies));
		if (phase == Phase.ENDED) {
			return new ExecutionResult(seat, seat.isAlive() ? ExecutionResult.Outcome.SPARED : ExecutionResult.Outcome.ALREADY_DEAD);
		}
		ExecutionResult.Outcome outcome;
		if (forGood) {
			// A death, though nothing shows: the town saw them die before.
			notifyListeners(l -> l.onDeath(this, seat, DeathCause.EXECUTION));
			outcome = ExecutionResult.Outcome.ALREADY_DEAD;
		} else if (!seat.isAlive()) {
			tellStoryteller(seat.name() + " was already dead.");
			outcome = ExecutionResult.Outcome.ALREADY_DEAD;
		} else if (dies) {
			die(seat, DeathCause.EXECUTION, seat.name() + " dies.", false);
			outcome = ExecutionResult.Outcome.DIED;
		} else {
			announce(seat.name() + " does not die.");
			outcome = ExecutionResult.Outcome.SPARED;
		}
		checkWin();
		return new ExecutionResult(seat, outcome);
	}

	private void die(Seat seat, DeathCause cause, String publicNotice, boolean quiet) {
		if (quiet) {
			// Nothing for the town: no notice now, and not among those who "died last night" at dawn.
			aliveAtNightfall.remove(seat.id());
		} else if (publicNotice == null) {
			diedTonight.add(seat.id());
		} else {
			announce(publicNotice);
		}
		falls(seat, cause, quiet);
		notifyListeners(l -> l.onDeath(this, seat, cause));
		checkWin();
	}

	/** Somebody falls dead. Who hears of it, and whether somebody has won, is the caller's to see to. */
	private void falls(Seat seat, DeathCause cause, boolean quiet) {
		seat.setAlive(false);
		seat.setGhostVote(true);
		// They were alive to die: whatever they looked like before is over.
		lookingDead.remove(seat.id());
		tellStoryteller(seat.name() + " died (" + cause.name().toLowerCase(Locale.ROOT).replace('_', ' ') + (quiet ? ", quietly)." : ")."));
	}

	/** Whoever died at the same moment, while abilities hear of one after another of them: a blast's. */
	private List<Seat> atOnce = List.of();

	/** How many were alive as this player died, they and whoever died at the same moment with them; the Travellers don't count. */
	public long aliveAsTheyDied(Seat dead) {
		return Stream.concat(seats.stream().filter(Seat::isAlive), atOnce.contains(dead) ? atOnce.stream() : Stream.of(dead)).filter(seat -> !seat.isTraveller()).count();
	}

	/**
	 * A blast: everyone alive but these dies at once (one who only looks dead, for good). The town is told in one line, once
	 * it has seen it. Abilities hear of each death once everyone has fallen, of the Demon's first; and the win is checked
	 * once, when it is over.
	 *
	 * @param living who lives, by seat
	 * @return who died, clockwise as they sit
	 */
	public List<Seat> blast(Set<Integer> living) {
		requirePhase(Phase.DAY);
		requireNothingOpen();
		if (watching) {
			// (There is one earlier picture of the game for the town: what it is being shown now it would only learn with this.)
			throw new GameRuleException("Everyone is still watching how the execution ends.");
		}
		living.forEach(this::seat);
		List<Seat> dying = seats.stream().filter(seat -> reallyAlive(seat) && !living.contains(seat.id())).toList();
		List<Seat> seenToDie = dying.stream().filter(Seat::isAlive).toList();
		keepTheTownsPicture();
		announce("An explosion! " + (seenToDie.isEmpty() ? "Nobody else dies." : namesInWords(seenToDie) + (seenToDie.size() == 1 ? " dies." : " die.")));
		dying.forEach(seat -> {
			if (seat.isAlive()) {
				falls(seat, DeathCause.EXPLOSION, false);
			} else {
				diesForGood(seat);
			}
		});
		atOnce = dying;
		Stream.concat(dying.stream().filter(this::isTheDemon), dying.stream().filter(seat -> !isTheDemon(seat))).toList()
			.forEach(seat -> notifyListeners(l -> l.onDeath(this, seat, DeathCause.EXPLOSION)));
		atOnce = List.of();
		checkWin();
		return dying;
	}

	/** True for a player who is dead to everyone's eyes but alive: the win conditions count them as alive. */
	public boolean onlyLooksDead(Seat seat) {
		return !seat.isAlive() && lookingDead.contains(seat.id());
	}

	/**
	 * A player who has just died lives on, dead to everyone's eyes only (an ability the Storyteller applied). A win
	 * waiting because the Demon died is dismissed.
	 */
	public void livesOn(int seatId) {
		lookingDead.add(seatId);
		dismissDemonIsDead();
		tellStoryteller(seat(seatId).name() + " lives on, dead to everyone's eyes only.");
	}

	/**
	 * A player who only looks dead dies, this time for good: nothing shows (unless everyone has pointed at them for it),
	 * abilities hear of the death, and the win is checked.
	 */
	public void killForGood(int seatId, DeathCause cause) {
		Seat seat = seat(seatId);
		if (!onlyLooksDead(seat)) {
			throw new GameRuleException(seat.name() + " doesn't only look dead.");
		}
		if (keptUntilShown(cause)) {
			announce(seat.name() + " dies.");
		}
		diesForGood(seat);
		notifyListeners(l -> l.onDeath(this, seat, cause));
		checkWin();
	}

	private void diesForGood(Seat seat) {
		lookingDead.remove(seat.id());
		tellStoryteller(seat.name() + " dies, this time for good.");
	}

	// ------------------------------------------------------ nominations

	/** A living player nominates someone for execution. Each player nominates and is nominated at most once per day. */
	public Nomination nominate(int nominatorSeatId, int nomineeSeatId) {
		return nominate(nominatorSeatId, nomineeSeatId, false);
	}

	/**
	 * Records a nomination (the Storyteller enters what was said). Breaking the
	 * usual limits is a warning the Storyteller can override.
	 */
	public Nomination nominate(int nominatorSeatId, int nomineeSeatId, boolean override) {
		requirePhase(Phase.DAY);
		requireNothingOpen();
		Seat nominator = seat(nominatorSeatId);
		Seat nominee = seat(nomineeSeatId);
		RuleWarning.check(nominationWarnings(nominator, nominee), override);
		Nomination nomination = new Nomination(nextNominationId++, Nomination.Kind.EXECUTION, nominatorSeatId, nomineeSeatId, day);
		nomination.setSecret(votesAreSecret());
		nominatorsToday.add(nominatorSeatId);
		nominatedToday.add(nomineeSeatId);
		nominationsToday.add(nomination);
		currentVote = nomination;
		announce(nominator.name() + " nominates " + nominee.name() + "." + (nomination.isSecret() ? " The vote is secret." : ""));
		notifyListeners(l -> l.onNomination(this, nomination));
		return nomination;
	}

	/**
	 * Whether votes for an execution are secret of themselves: while a character that has them so is at work (the Organ
	 * Grinder). By their official jinx the Organ Grinder and an Alchemist with that ability are both drunk, when both would
	 * be at work.
	 */
	private boolean votesAreSecret() {
		List<Seat> grinding = seats.stream().filter(seat -> seat.hasRole() && hidesVotes(seat.trueRole()) && isAtWork(seat, seat.trueRole().id())).toList();
		boolean bothDrunk = grinding.stream().map(seat -> characterOf(seat).id().equals(CharacterIds.ALCHEMIST)).distinct().count() == 2;
		return !grinding.isEmpty() && !bothDrunk || fabled.stream().anyMatch(this::hidesVotes);
	}

	private boolean hidesVotes(RoleDefinition role) {
		return role.specials().stream().anyMatch(special -> special.kind() == SpecialFeature.Kind.HIDDEN_VOTE && special.time().isNow(phase, day));
	}

	/** The character in the game that has votes be secret, whether or not it is at work: the Storyteller may switch it, for each vote. */
	public Optional<RoleDefinition> votesHiddenBy() {
		return Stream.concat(seats.stream().filter(Seat::hasRole).map(Seat::trueRole), fabled.stream()).filter(this::hidesVotes).findFirst();
	}

	/**
	 * The Storyteller has the vote that is open be secret, or not, whatever the characters say: until the clock has reached
	 * anyone. Every hand comes down, so that none that went up in secret is seen, and none that was seen counts in secret.
	 */
	public void setVoteSecret(boolean secret) {
		Nomination vote = requireVoteInProgress();
		if (vote.kind() == Nomination.Kind.EXILE) {
			throw new GameRuleException("An exile is never secret.");
		}
		if (!vote.lockedHands().isEmpty()) {
			throw new GameRuleException("The vote is being counted already.");
		}
		if (vote.isSecret() != secret) {
			vote.setSecret(secret);
			List.copyOf(vote.raisedHands()).forEach(vote::lower);
			announce("The vote is " + (secret ? "secret" : "open") + " now: raise your hands again.");
		}
	}

	/** Anyone, alive or dead, may call for a Traveller's exile, once per Traveller per day. */
	public Nomination callForExile(int callerSeatId, int travellerSeatId) {
		return callForExile(callerSeatId, travellerSeatId, false);
	}

	/** Records a call for exile; a second call for the same Traveller in a day is a warning to override. */
	public Nomination callForExile(int callerSeatId, int travellerSeatId, boolean override) {
		requirePhase(Phase.DAY);
		requireNothingOpen();
		Seat caller = seat(callerSeatId);
		Seat traveller = seat(travellerSeatId);
		if (!traveller.isTraveller()) {
			throw new GameRuleException(traveller.name() + " is not a Traveller, so they can't be exiled.");
		}
		if (traveller.isExiled()) {
			throw new GameRuleException(traveller.name() + " has already been exiled.");
		}
		RuleWarning.check(exileCalledToday.contains(travellerSeatId)
			? List.of("Someone has already called for " + traveller.name() + "'s exile today.") : List.of(), override);
		Nomination call = new Nomination(nextNominationId++, Nomination.Kind.EXILE, callerSeatId, travellerSeatId, day);
		exileCalledToday.add(travellerSeatId);
		nominationsToday.add(call);
		currentVote = call;
		announce(caller.name() + " calls for the exile of " + traveller.name() + ".");
		return call;
	}

	/**
	 * Raises or lowers a hand in the current vote. Dead players need their ghost
	 * vote to vote on an execution; anyone may vote on an exile.
	 */
	public void setHand(int voterSeatId, boolean raised) {
		Nomination vote = requireVoteInProgress();
		Seat voter = seat(voterSeatId);
		if (vote.isLocked(voterSeatId)) {
			throw new GameRuleException("The clock hand has passed " + voter.name() + ", so their vote is locked in.");
		}
		if (raised) {
			if (vote.kind() == Nomination.Kind.EXECUTION && !voter.canVoteForExecution()) {
				throw new GameRuleException(voter.name() + " is dead and has already used their ghost vote.");
			}
			vote.raise(voterSeatId);
		} else {
			vote.lower(voterSeatId);
		}
	}

	/**
	 * The clock hand reaches a voter: their hand as it is now is final.
	 *
	 * @return true if their hand is raised, so their vote counts
	 */
	public boolean lockHand(int voterSeatId) {
		Nomination vote = requireVoteInProgress();
		seat(voterSeatId);
		vote.lock(voterSeatId);
		return vote.raisedHands().contains(voterSeatId);
	}

	/**
	 * The order hands are counted in: clockwise, starting with the player after
	 * the nominee and ending with the nominee.
	 */
	public List<Integer> votingOrder() {
		Nomination vote = requireVoteInProgress();
		int start = seats.indexOf(seat(vote.nomineeSeatId()));
		List<Integer> order = new ArrayList<>(seats.size());
		for (int i = 1; i <= seats.size(); i++) {
			order.add(seats.get((start + i) % seats.size()).id());
		}
		return order;
	}

	/** Votes needed for an execution: half the living players, rounded up. */
	public int voteThreshold() {
		int living = (int) seats.stream().filter(Seat::isAlive).count();
		return (living + 1) / 2;
	}

	/** Votes needed to exile a Traveller: half of all the players, the dead ones too, rounded up. */
	public int exileThreshold() {
		return (seats.size() + 1) / 2;
	}

	/** Votes the vote that is open needs (an exile's, or an execution's); with none open, an execution's. */
	public int currentThreshold() {
		return exileOpen() ? exileThreshold() : voteThreshold();
	}

	private boolean exileOpen() {
		return currentVote != null && currentVote.kind() == Nomination.Kind.EXILE;
	}

	/**
	 * What a raised hand counts for: one vote, or as many as the tokens beside its player make of it (the Bureaucrat's
	 * three, the Thief's one fewer; with both, three fewer). Each does so while its character's ability works. A Butler's may
	 * count for nothing ({@link #masterWhoDidnt}). An exile is no matter of abilities: there every hand is one vote.
	 */
	private int votesOf(Nomination vote, int voterSeatId) {
		if (vote.kind() == Nomination.Kind.EXILE) {
			return 1;
		}
		if (masterWhoDidnt(vote, voterSeatId).isPresent()) {
			return 0;
		}
		return remindersOn(voterSeatId).stream().map(ReminderToken::sourceRoleId).distinct().filter(this::hasItsAbility)
			.map(this::character).flatMap(Optional::stream).flatMap(role -> role.specials().stream())
			.filter(special -> special.kind() == SpecialFeature.Kind.VOTE_COUNTS_AS)
			.mapToInt(special -> Integer.parseInt(special.value())).reduce(1, (votes, times) -> votes * times);
	}

	/**
	 * In a secret vote a Butler can't see whether their master votes: by the Butler's official jinx with the Organ Grinder
	 * they may raise their hand, and it counts only if their master's is up too. The master whose hand isn't.
	 */
	private Optional<Seat> masterWhoDidnt(Nomination vote, int voterSeatId) {
		if (!vote.isSecret() || !isAtWork(seat(voterSeatId), BUTLER)) {
			return Optional.empty();
		}
		return tokens.stream().filter(token -> token.sourceRoleId().equals(BUTLER)).map(token -> seat(token.seatId()))
			.filter(master -> !vote.raisedHands().contains(master.id())).findFirst();
	}

	/**
	 * Whether the tokens of a character do what they say: not once every player with it is dead, drunk or poisoned. (With
	 * nobody who has it they do: a Fabled's or a Loric's, and one the Storyteller has put down of their own accord.)
	 */
	private boolean hasItsAbility(String roleId) {
		return atWork(roleId).isPresent() || seats.stream().noneMatch(seat -> seat.hasRole() && seat.trueRole().id().equals(roleId));
	}

	/**
	 * What the open vote has come to with each voter the clock has counted, in the order it passed them: 1, 2, 3 ..., or
	 * more or fewer at a time where a token beside them says so.
	 */
	public Map<Integer, Integer> runningCount() {
		Nomination vote = requireVoteInProgress();
		Map<Integer, Integer> count = new LinkedHashMap<>();
		int votes = 0;
		for (int voter : vote.lockedHands()) {
			if (vote.raisedHands().contains(voter)) {
				votes += votesOf(vote, voter);
				count.put(voter, votes);
			}
		}
		return count;
	}

	/** The votes the clock has counted so far in the open vote. */
	public int votesCounted() {
		return runningCount().values().stream().reduce(0, (before, now) -> now);
	}

	/** Counts the current vote and applies the result. */
	public VoteResult closeVote() {
		Nomination vote = requireVoteInProgress();
		Seat nominee = seat(vote.nomineeSeatId());
		int threshold = currentThreshold();
		int votes = vote.raisedHands().stream().mapToInt(voter -> votesOf(vote, voter)).sum();
		VoteResult.Outcome outcome;

		currentVote = null;
		vote.close(votes, threshold, voter -> isTheDemon(seat(voter)));

		if (vote.kind() == Nomination.Kind.EXECUTION) {
			for (int voterId : vote.raisedHands()) {
				Seat voter = seat(voterId);
				if (!voter.isAlive()) {
					voter.setGhostVote(false);
					if (vote.isSecret()) {
						spentInSecret.add(voterId);
					}
				}
			}
			if (votes < threshold || votes < highestVoteCount) {
				outcome = VoteResult.Outcome.NOT_ENOUGH;
			} else if (votes == highestVoteCount) {
				outcome = VoteResult.Outcome.TIED;
				aboutToDieSeatId = null;
			} else {
				outcome = VoteResult.Outcome.ABOUT_TO_DIE;
				aboutToDieSeatId = nominee.id();
				highestVoteCount = votes;
			}
			sayHowItWent(vote.isSecret(), nominee.name() + " received " + votes + " vote" + (votes == 1 ? "" : "s") + " (" + threshold + " needed).",
				switch (outcome) {
					case ABOUT_TO_DIE -> nominee.name() + " is about to die.";
					case TIED -> "That ties the highest vote today, so nobody is about to die.";
					default -> aboutToDie().map(s -> s.name() + " is still about to die.").orElse("Nobody is about to die.");
				});
			vote.raisedHands().forEach(voter -> masterWhoDidnt(vote, voter)
				.ifPresent(master -> tellStoryteller(seat(voter).name() + "'s vote doesn't count: " + master.name() + " didn't vote.")));
		} else {
			if (votes >= threshold) {
				outcome = VoteResult.Outcome.EXILED;
				nominee.setExiled(true);
				announce(nominee.name() + " received " + votes + " votes (" + threshold + " needed) and is exiled.");
				if (nominee.isAlive()) {
					die(nominee, DeathCause.EXILE, nominee.name() + " dies.", false);
				}
			} else {
				outcome = VoteResult.Outcome.NOT_ENOUGH;
				announce(nominee.name() + " received " + votes + " vote" + (votes == 1 ? "" : "s") + " (" + threshold
					+ " needed) and is not exiled.");
			}
		}
		return new VoteResult(vote, votes, threshold, outcome);
	}

	/**
	 * Says what a vote for an execution came to, and who is about to die now. Of a secret vote the town hears only that it is
	 * over; and from then on, whatever votes follow, not who is about to die: how a vote they see went against the others
	 * would tell them what the secret one had come to.
	 */
	private void sayHowItWent(boolean secret, String count, String mark) {
		markIsSecret |= secret;
		if (!markIsSecret) {
			announce(count + " " + mark);
			return;
		}
		announce((secret ? "The vote is over." : count) + " Who is about to die is secret until dusk.");
		tellStoryteller(secret ? count + " " + mark : mark);
	}

	/** The Storyteller abandons the current vote without counting it. */
	public void cancelVote() {
		Nomination vote = requireVoteInProgress();
		int threshold = currentThreshold();
		currentVote = null;
		// (Nobody has voted in it.)
		vote.close(0, threshold, voter -> false);
		announce("The vote is cancelled.");
	}

	// ------------------------------------------------------- pointing

	/**
	 * Players start pointing at players, as this character has them do: the Minions, those who learn of each other on the
	 * first night (Lil' Monsta's), or else everyone; the dead too. They may point at anyone, at the dead too (a Zombuul only
	 * looks it), and at themselves.
	 *
	 * @param between the two they are to choose between (the Fiddler's); none given: anyone
	 */
	public Pointing startPointing(RoleDefinition by, Set<Integer> between) {
		requireInProgress();
		requireNothingOpen();
		SpecialFeature feature = by.specials().stream().filter(special -> special.kind() == SpecialFeature.Kind.POINTING && special.time().isNow(phase, day))
			.findFirst().orElseThrow(() -> new GameRuleException("Nobody points for the " + by.name() + " now."));
		Pointing.Decides what = Pointing.Decides.of(by.id());
		if (what.isBetweenTwo() != (between.size() == 2) || !what.isBetweenTwo() && !between.isEmpty()) {
			throw new GameRuleException(what.isBetweenTwo() ? "Choose two players." : "They may point at anyone.");
		}
		between.forEach(this::seat);
		Pointing begun = new Pointing(by.id(), what, feature.value().equals(SpecialFeature.THE_MINIONS), between);
		followsTheCircle(begun);
		pointing = begun;
		notifyListeners(l -> l.onPointed(this, begun, Pointing.Moment.BEGUN));
		return begun;
	}

	/**
	 * Who points, and whom they may point at, are those who are in the circle now, in its order (whichever of two the
	 * Storyteller picked first). Whether somebody was pointed at who is gone.
	 */
	private boolean followsTheCircle(Pointing now) {
		List<Seat> here = seats.stream().filter(seat -> !seat.isEmpty()).toList();
		List<Seat> minions = now.isTheMinions() ? evilInfo().toTell(NightStep.Kind.MINION_INFO) : here;
		return now.isBy(here.stream().filter(minions::contains).map(Seat::id).toList(), here.stream().map(Seat::id).toList());
	}

	/**
	 * Somebody has come into the circle, or has left it: whoever comes while players point does so too. Once it is frozen it
	 * stands as it is; unless somebody was pointed at who is gone, and then they may point again.
	 */
	private void circleChanged() {
		Pointing now = pointing;
		if (now != null && followsTheCircle(now) && now.isFrozen()) {
			now.thaw();
			notifyListeners(l -> l.onPointed(this, now, Pointing.Moment.AGAIN));
		}
	}

	/** A player points at another, or at themselves; with null, at nobody. */
	public void point(int fromSeatId, Integer atSeatId) {
		Pointing now = requirePointing();
		Seat from = seat(fromSeatId);
		if (!now.pointers().contains(fromSeatId)) {
			// (In the same words as when nobody is: that somebody is awake is not for them to know.)
			throw nobodyPoints();
		}
		if (now.isFrozen()) {
			throw new GameRuleException("It is frozen: nobody can change their mind now.");
		}
		if (atSeatId != null && !now.among().contains(atSeatId)) {
			throw new GameRuleException("You can't point at " + seat(atSeatId).name() + ".");
		}
		now.point(from.id(), atSeatId);
	}

	/** Nobody can change their mind any more. */
	public void freezePointing() {
		Pointing now = requirePointing();
		if (now.isFrozen()) {
			throw new GameRuleException("It is frozen already.");
		}
		now.freeze();
		notifyListeners(l -> l.onPointed(this, now, Pointing.Moment.FROZEN));
	}

	/** They may change their mind again, from whom they point at now. */
	public void pointAgain() {
		Pointing now = requirePointing();
		if (!now.isFrozen()) {
			throw new GameRuleException("It isn't frozen.");
		}
		now.thaw();
		notifyListeners(l -> l.onPointed(this, now, Pointing.Moment.AGAIN));
	}

	/** The pointing is over: everyone's hand comes down. */
	public void closePointing() {
		Pointing was = requirePointing();
		pointing = null;
		notifyListeners(l -> l.onPointed(this, was, Pointing.Moment.OVER));
	}

	/** Players pointing at players, while they do. */
	public Optional<Pointing> currentPointing() {
		return Optional.ofNullable(pointing);
	}

	private Pointing requirePointing() {
		if (pointing == null) {
			throw nobodyPoints();
		}
		return pointing;
	}

	private static GameRuleException nobodyPoints() {
		return new GameRuleException("Nobody is asked to point now.");
	}

	private void requireNobodyPointing() {
		if (pointing != null) {
			throw new GameRuleException("Finish or cancel the pointing first.");
		}
	}

	// ------------------------------------------------------------ win

	/**
	 * Checks the standard win conditions: good wins when no Demon is alive any more ({@link #hasLostItsDemon}); evil
	 * wins when only two players (not counting Travellers) are alive, also when it is an ability alone that keeps good from
	 * winning (the last two are the Evil Twin and their twin). If one is met and no win is already waiting, it is proposed
	 * to the Storyteller.
	 * Runs after deaths and executions.
	 */
	private void checkWin() {
		if (result != null) {
			return;
		}
		if (pendingWin == null) {
			long living = seats.stream().filter(s -> reallyAlive(s) && !s.isTraveller()).count();
			boolean noDemon = !demonAlive() && hasLostItsDemon();
			if (noDemon && !asksListeners(l -> l.playsOnWithoutDemon(this))) {
				propose(DEMON_IS_DEAD);
			} else if (living <= 2 && !(noDemon && asksListeners(l -> l.isAnExtraDay(this)))) {
				propose(new GameResult(Team.EVIL, "Only two players are left alive."));
			}
		}
	}

	/** The living Demon, where there is exactly one: one who only looks dead counts. */
	public Optional<Seat> theOneDemon() {
		List<Seat> demons = seats.stream().filter(seat -> reallyAlive(seat) && isTheDemon(seat)).toList();
		return demons.size() == 1 ? Optional.of(demons.getFirst()) : Optional.empty();
	}

	/** Whether a Demon is alive: one who only looks dead counts. */
	public boolean demonAlive() {
		return seats.stream().anyMatch(s -> reallyAlive(s) && isTheDemon(s));
	}

	/**
	 * With no Demon alive: whether there was one. They died, or became someone else. (Lil' Monsta isn't gone between one
	 * babysitter and the next. And a game that hasn't had a Demon has lost none: the Atheist's.)
	 */
	private boolean hasLostItsDemon() {
		return seats.stream().anyMatch(this::isTheDemon) || hasHadADemon && nobodys.isEmpty();
	}

	private void noteADemon() {
		hasHadADemon |= seats.stream().anyMatch(seat -> seat.hasRole() && seat.trueRole().type() == CharacterType.DEMON);
	}

	/** Whether this Demon's death left none alive. (Of several who died at the same moment, it is the last that abilities hear of.) */
	public boolean wasTheLastDemon(Seat dead) {
		return isTheDemon(dead) && !demonAlive() && atOnce.stream().filter(this::isTheDemon).reduce((one, next) -> next).filter(last -> last != dead).isEmpty();
	}

	/** Whether a player is the Demon: by their character, or by the token of a Demon that is nobody's (Lil' Monsta's babysitter). */
	public boolean isTheDemon(Seat seat) {
		return seat.hasRole() && seat.trueRole().type() == CharacterType.DEMON || remindersOn(seat.id()).stream().anyMatch(this::marksTheDemon);
	}

	private boolean marksTheDemon(ReminderToken token) {
		return character(token.sourceRoleId()).filter(role -> role.marksTheDemon(token.label())).isPresent();
	}

	/** Alive, or dead only to everyone's eyes (see {@link #onlyLooksDead}). */
	public boolean reallyAlive(Seat seat) {
		return seat.isAlive() || onlyLooksDead(seat);
	}

	/** Whether any listener says so. One that fails is reported and counts as a no. */
	private boolean asksListeners(Predicate<GameListener> question) {
		for (GameListener listener : List.copyOf(listeners)) {
			try {
				if (question.test(listener)) {
					return true;
				}
			} catch (RuntimeException e) {
				tellStoryteller("An ability hook failed and was skipped: " + e.getMessage());
			}
		}
		return false;
	}

	/** The win waiting for the Storyteller to confirm or dismiss, if any. */
	public Optional<GameResult> pendingWin() {
		return Optional.ofNullable(pendingWin);
	}

	/** The Storyteller confirms the waiting win and the game ends. */
	public GameResult confirmWin() {
		requireInProgress();
		if (pendingWin == null) {
			throw new GameRuleException("No win is waiting to be confirmed.");
		}
		return end(pendingWin);
	}

	/**
	 * The Storyteller rejects the waiting win (e.g. an ability prevents it) and the
	 * game carries on. Win conditions are checked again at the next death or execution.
	 */
	public void dismissWin() {
		requireInProgress();
		if (pendingWin == null) {
			throw new GameRuleException("No win is waiting to be dismissed.");
		}
		tellStoryteller("Win dismissed (" + capitalize(pendingWin.winner().displayName()) + ": " + pendingWin.reason()
			+ "). The game continues.");
		pendingWin = null;
	}

	/**
	 * Dismisses the win waiting because the Demon died, if it is that one: something the Storyteller applied says the
	 * game goes on. A win for two left alive stays.
	 */
	public void dismissDemonIsDead() {
		if (DEMON_IS_DEAD.equals(pendingWin)) {
			dismissWin();
		}
	}

	/** The Storyteller ends the game at once with the winner they choose. */
	public GameResult declareWinner(Team team, String reason) {
		requireInProgress();
		return end(new GameResult(Objects.requireNonNull(team, "team"),
			reason == null || reason.isBlank() ? "Declared by the Storyteller." : reason));
	}

	private void propose(GameResult win) {
		pendingWin = win;
		tellStoryteller("Win condition met: " + capitalize(win.winner().displayName()) + " wins. " + win.reason()
			+ " Confirm to end the game, or dismiss if an ability changes this.");
	}

	/**
	 * The phase the game was in when it ended: where it goes on from if the ending is taken back, and where it still is
	 * for a town that hasn't seen it end.
	 */
	private Phase endedFrom;

	/**
	 * The game has ended. Only the Storyteller knows it yet: the town is told as it sees it ({@link #townHasSeen}), and
	 * who won is the Storyteller's to show, when they choose ({@link #announceResult()}).
	 */
	private GameResult end(GameResult win) {
		if (currentVote != null) {
			cancelVote();
		}
		if (pointing != null) {
			// (It is called off, whatever it had come to: should the ending be taken back, that is still to come.)
			pointing.thaw();
			closePointing();
		}
		endedFrom = phase;
		result = win;
		resultAnnounced = false;
		endingStands = false;
		pendingWin = null;
		phase = Phase.ENDED;
		return result;
	}

	/**
	 * How the town saw the game before something it hasn't seen the end of yet: an execution, a blast, a death the players
	 * pointed for, a revival that waits for one of those to be over (the first of them); null when there is nothing of the
	 * kind.
	 */
	private TownView lastSeen;
	/** Whether the town is still being shown it. */
	private boolean watching;

	/** Somebody dies, or comes back to life, in a way the town may be shown: until then, this is how the game is to them. */
	private void keepTheTownsPicture() {
		if (lastSeen == null) {
			lastSeen = viewToShow();
		}
	}

	/**
	 * Whether the town is being shown an execution now (or a blast, or the death they pointed for), and is still to see how
	 * it ends. Until they have, the game stays to them as it was before it ({@link #townView}), and what everyone is told
	 * waits ({@link #drainOutbox}): neither their screens nor the chat run ahead of the show. The Storyteller knows at once.
	 *
	 * @return whether there is news for the town: they watched one until now
	 */
	public boolean townWatches(boolean showing) {
		boolean was = watching;
		watching = showing && lastSeen != null;
		if (!watching) {
			lastSeen = null;
		}
		return was && !watching;
	}

	/** Whether the town still watches something whose end it hasn't seen. */
	public boolean townIsWatching() {
		return watching;
	}

	/**
	 * The town has seen this much of the end of the game by now, or all there is of it, if that is less: each part of it
	 * is said to everyone when they first see it. What they have seen, they have seen.
	 *
	 * @return whether any of it is new to them
	 */
	public boolean townHasSeen(EndingSeen shown) {
		EndingSeen all = phase != Phase.ENDED ? EndingSeen.NOTHING : resultAnnounced ? EndingSeen.WINNER : EndingSeen.BEGUN;
		EndingSeen now = shown.compareTo(all) < 0 ? shown : all;
		if (now.compareTo(seen) <= 0) {
			return false;
		}
		if (seen == EndingSeen.NOTHING) {
			announce("The game has ended.");
		}
		if (now == EndingSeen.WINNER) {
			announce("The " + capitalize(result.winner().displayName()) + " team has won!");
		}
		seen = now;
		return true;
	}

	/** The phase the town takes the game to be in ({@link #townView}). */
	public Phase publicPhase() {
		return watching ? lastSeen.phase() : phaseToShow();
	}

	/** The phase the town is to be shown: the one the game ended from, until they have seen it end. */
	private Phase phaseToShow() {
		return phase == Phase.ENDED && seen == EndingSeen.NOTHING ? endedFrom : phase;
	}

	/** Who won, once the town has seen it. */
	public Optional<GameResult> publicResult() {
		return seen == EndingSeen.WINNER ? result() : Optional.empty();
	}

	/**
	 * The Storyteller shows everyone who won: the town is told as it sees it ({@link #townHasSeen}). False if it has been
	 * shown already.
	 */
	public boolean announceResult() {
		if (result == null) {
			throw new GameRuleException("The game isn't over.");
		}
		if (resultAnnounced) {
			return false;
		}
		resultAnnounced = true;
		letTheEndingStand();
		return true;
	}

	/** The Storyteller shows something of the ending, who won or who somebody was: from now on it can't be taken back. */
	public void letTheEndingStand() {
		endingStands = true;
	}

	/**
	 * The Storyteller takes the ending back (a wrong click): the game goes on from the phase it was in, and the town is
	 * told so if it has seen it end. Only while nothing of it has been shown ({@link #letTheEndingStand}).
	 */
	public void cancelEnding() {
		if (phase != Phase.ENDED) {
			throw new GameRuleException("The game hasn't ended.");
		}
		if (endingStands) {
			throw new GameRuleException("You have already chosen to show part of the ending: it can't be taken back. Close the game when you are done.");
		}
		phase = endedFrom;
		endedFrom = null;
		result = null;
		if (seen != EndingSeen.NOTHING) {
			seen = EndingSeen.NOTHING;
			announce("The game goes on.");
		}
	}

	/** Whether the Storyteller has shown everyone who won. */
	public boolean resultAnnounced() {
		return resultAnnounced;
	}

	// -------------------------------------------------------- messages

	/** Sends private information to one player. */
	public void sendPrivate(int seatId, String text) {
		Seat seat = seat(seatId);
		Message message = new Message(Audience.player(seatId), text, phaseToShow(), day);
		seat.receive(message);
		emit(message);
	}

	/**
	 * Keeps a line with what a player has been told, without telling anyone anything: something of their own that
	 * belongs in that list (what they answered the Storyteller's card with).
	 */
	public void note(int seatId, String text) {
		seat(seatId).receive(new Message(Audience.player(seatId), text, phaseToShow(), day));
	}

	public void announce(String text) {
		emit(new Message(Audience.everyone(), text, phase, day));
	}

	public void tellStoryteller(String text) {
		emit(new Message(Audience.storyteller(), text, phase, day));
	}

	/**
	 * Returns and clears the messages to be delivered now, in the order they were said. What everyone is told stays while
	 * the town watches how somebody dies ({@link #townWatches}).
	 */
	public List<Message> drainOutbox() {
		List<Message> due = new ArrayList<>();
		List<Message> waiting = new ArrayList<>();
		for (Message message : outbox) {
			(watching && message.audience().kind() == Audience.Kind.EVERYONE ? waiting : due).add(message);
		}
		outbox.clear();
		outbox.addAll(waiting);
		return due;
	}

	/** Every message so far, for the Storyteller's game log. */
	public List<Message> log() {
		return Collections.unmodifiableList(log);
	}

	/** One player's own view of themselves. */
	public PlayerView viewFor(int seatId) {
		Seat seat = seat(seatId);
		// Nobody is told who they are before the game starts: neither their character nor their side.
		boolean told = phase != Phase.SETUP;
		return new PlayerView(told ? seat.shownRole() : null, told ? toldTeam(seat) : null, List.copyOf(seat.inbox()));
	}

	// ------------------------------------------------------- listeners

	public void addListener(GameListener listener) {
		listeners.add(Objects.requireNonNull(listener, "listener"));
	}

	private void notifyListeners(Consumer<GameListener> call) {
		for (GameListener listener : List.copyOf(listeners)) {
			if (phase == Phase.ENDED) {
				return;
			}
			try {
				call.accept(listener);
			} catch (RuntimeException e) {
				tellStoryteller("An ability hook failed and was skipped: " + e.getMessage());
			}
		}
	}

	// --------------------------------------------------------- queries

	public Phase phase() {
		return phase;
	}

	public int day() {
		return day;
	}

	public int night() {
		return night;
	}

	public Optional<GameResult> result() {
		return Optional.ofNullable(result);
	}

	/** Everyone in the circle, in clockwise order. */
	public List<Seat> seats() {
		return Collections.unmodifiableList(seats);
	}

	public Seat seat(int seatId) {
		return findSeat(seatId).orElseThrow(() -> new GameRuleException("There is no seat " + seatId + "."));
	}

	public Optional<Seat> findSeat(int seatId) {
		return seats.stream().filter(s -> s.id() == seatId).findFirst();
	}

	public Optional<Seat> seatOfPlayer(String playerId) {
		return seats.stream().filter(s -> s.playerId().equals(playerId)).findFirst();
	}

	/** Players who aren't Travellers. This is the count the setup numbers use. */
	public int nonTravellerCount() {
		return (int) seats.stream().filter(s -> !s.isTraveller()).count();
	}

	/** The script's jinxes whose two characters are both in play (seated or Fabled/Loric). */
	public List<Jinx> activeJinxes() {
		if (script == null) {
			return List.of();
		}
		Set<String> inPlay = charactersInPlay();
		fabled.forEach(f -> inPlay.add(f.id()));
		return script.jinxes().stream()
			.filter(j -> inPlay.contains(j.characterId()) && inPlay.contains(j.otherId()))
			.toList();
	}

	public List<RoleDefinition> demonBluffs() {
		return List.copyOf(demonBluffs);
	}

	public List<RoleDefinition> fabled() {
		return List.copyOf(fabled);
	}

	public List<ReminderToken> reminders() {
		return List.copyOf(tokens);
	}

	/** The seats that died since the night began (empty by day). */
	public List<Integer> diedTonight() {
		return List.copyOf(diedTonight);
	}

	public List<Nomination> nominationsToday() {
		return List.copyOf(nominationsToday);
	}

	public Optional<Nomination> currentVote() {
		return Optional.ofNullable(currentVote);
	}

	/** Whether who is about to die is the Storyteller's alone to know until dusk: a secret vote has been counted today. */
	public boolean markIsSecret() {
		return markIsSecret;
	}

	public Optional<Seat> aboutToDie() {
		return aboutToDieSeatId == null ? Optional.empty() : findSeat(aboutToDieSeatId);
	}

	public boolean executedToday() {
		return executedToday;
	}

	// ---------------------------------------------------------- helpers

	/** Checks a person joining in a new seat. */
	private void checkNewPlayer(String playerId, String name) {
		checkNewPerson(playerId, name);
		if (seats.size() >= MAX_SEATS) {
			throw new GameRuleException("The circle is full (" + MAX_SEATS + " seats).");
		}
	}

	/** Checks a person who isn't in the game yet, whether or not they take a new seat. */
	private void checkNewPerson(String playerId, String name) {
		if (playerId == null || playerId.isBlank()) {
			throw new GameRuleException("A player needs an id.");
		}
		if (name == null || name.isBlank()) {
			throw new GameRuleException("A player needs a name.");
		}
		if (seatOfPlayer(playerId).isPresent()) {
			throw new GameRuleException(name + " is already in the game.");
		}
	}

	private void tellCharacter(Seat seat, String prefix) {
		StringBuilder text = new StringBuilder(prefix).append(seat.shownRole().name()).append('.');
		Team told = toldTeam(seat);
		if (told != null) {
			text.append(" You are ").append(told.displayName()).append('.');
		}
		if (!seat.shownRole().ability().isEmpty()) {
			text.append(' ').append(seat.shownRole().ability());
		}
		sendPrivate(seat.id(), text.toString());
	}

	/**
	 * The alignment a player is explicitly told: always for Travellers, otherwise
	 * only when it differs from what their true character normally is.
	 */
	private static Team toldTeam(Seat seat) {
		return seat.hasRole() ? seat.toldTeam() : null;
	}

	/**
	 * A player hears their alignment in so many words when it isn't the one their character normally has, and always
	 * when they are a Traveller; but not a Marionette, who isn't to know ({@link #sideToTell}). Called whenever they are
	 * told who they are.
	 */
	private void tellTeamIfUnusual(Seat seat) {
		Team side = seat.hasRole() ? sideToTell(seat) : null;
		boolean unusual = seat.hasRole() && (seat.isTraveller() || side != seat.trueRole().type().defaultTeam());
		seat.setToldTeam(unusual ? side : null);
	}

	/** "Ann", "Ann and Bob", "Ann, Bob and Cat". */
	private static String namesInWords(List<Seat> list) {
		String last = list.getLast().name();
		return list.size() == 1 ? last : names(list.subList(0, list.size() - 1)) + " and " + last;
	}

	private static String names(List<Seat> list) {
		return list.stream().map(Seat::name).collect(Collectors.joining(", "));
	}

	private void emit(Message message) {
		outbox.add(message);
		log.add(message);
	}

	private void requirePhase(Phase required) {
		if (phase != required) {
			throw new GameRuleException(switch (required) {
				case SETUP -> "That can only be done before the game starts.";
				case DAY -> "That can only be done during the day.";
				default -> "That can't be done now (it is " + phase.name().toLowerCase().replace('_', ' ') + ").";
			});
		}
	}

	/** Refuses what is only for a game being played: it has started, and isn't over. */
	public void requireInProgress() {
		if (phase == Phase.SETUP) {
			throw new GameRuleException("The game hasn't started yet.");
		}
		requireNotEnded();
	}

	private void requireNotEnded() {
		if (phase == Phase.ENDED) {
			throw new GameRuleException("The game is over.");
		}
	}

	/** Why a nomination would break the usual rules (empty if it doesn't). */
	public List<String> nominationWarnings(Seat nominator, Seat nominee) {
		List<String> warnings = new ArrayList<>();
		if (executedToday) {
			warnings.add("There has already been an execution today, so nominations are normally closed.");
		}
		if (!nominator.isAlive()) {
			warnings.add(nominator.name() + " is dead; dead players normally can't nominate.");
		}
		if (nominatorsToday.contains(nominator.id())) {
			warnings.add(nominator.name() + " has already nominated today.");
		}
		if (nominatedToday.contains(nominee.id())) {
			warnings.add(nominee.name() + " has already been nominated today.");
		}
		return warnings;
	}

	/** Refuses what can't be done while a vote is open or players point. */
	private void requireNothingOpen() {
		if (currentVote != null) {
			throw new GameRuleException("Close or cancel the current vote first.");
		}
		requireNobodyPointing();
	}

	private Nomination requireVoteInProgress() {
		if (currentVote == null) {
			throw new GameRuleException("No vote is in progress.");
		}
		return currentVote;
	}

	private static void requireRole(Seat seat) {
		if (!seat.hasRole()) {
			throw new GameRuleException(seat.name() + " has not been given a character.");
		}
	}

	/** Refuses a character no player can have: a Fabled or Loric. */
	public static void requireSeatable(RoleDefinition role) {
		Objects.requireNonNull(role, "role");
		if (!role.type().isSeatable()) {
			throw new GameRuleException(role.name() + " is a " + role.type().name().toLowerCase()
				+ " character and can't be given to a player.");
		}
	}

	private static String capitalize(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
