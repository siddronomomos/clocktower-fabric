package dev.clocktower.server;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.EndingSeen;
import dev.clocktower.core.ExecutionResult;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameResult;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.PlayerView;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.ability.Suggestion;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TownView;
import dev.clocktower.core.TokenWords;
import dev.clocktower.core.VoteClock;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.script.Script;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.Shown;

/**
 * Runs the server's game: one game at a time, with one Storyteller.
 *
 * <p>Every command goes through {@link #run}, which turns refusals into an
 * error line for whoever asked and catches anything unexpected, so a bug can't
 * crash the server. After every command, the game's messages are delivered:
 * public ones to everyone in the game (players, the Storyteller and watchers),
 * private ones only to their player (with a copy to the Storyteller), and
 * Storyteller ones only to the Storyteller.
 *
 * <p>Not thread-safe: call it from the server thread only.
 */
public final class Controller {
	public static final String CMD = "/clocktower";
	/** Server ticks since this controller started (for cooldowns). */
	private long ticks;

	private final Messenger messenger;
	private final Random random;
	private final BiConsumer<String, Throwable> errorLog;
	private ServerData data;
	private Session session;
	private final Set<UUID> watchers = new LinkedHashSet<>();
	/** People who turned the HUD (timer and count) off, and Storytellers who turned the night row off. */
	private final Set<UUID> hudHidden = new HashSet<>();
	private final Set<UUID> nightRowHidden = new HashSet<>();

	private final Map<UUID, Snapshot> lastState = new HashMap<>();
	private Stage stage = new EmptyStage();
	private Players players = Players.NONE;
	private VoiceGroups voice = VoiceGroups.NONE;
	private Supplier<ServerData> reloader;
	/** People who opened a grimoire while outside the game, and whether they may host. */
	private final Map<UUID, Boolean> lobby = new HashMap<>();
	/** The server's icons packed for the network (null if it has none), and who already has them. */
	private byte[] packedIcons;
	private final Set<UUID> iconsSent = new LinkedHashSet<>();
	/** The config folder's settings file; null while no files are attached: nothing is saved then. */
	private Path settingsFile;
	/** The world's own file: where the circle, the seats, the homes, their doors and the places are kept. */
	private Path worldFile;
	private Settings settings;
	private Stage.View lastView;
	/** Who sat in the circle of the game that closed last, in its order: offered again when the next one is set up. */
	private List<Players.Person> lastCircle = List.of();

	/** Something to do, once it may be done. */
	private record Waiting(BooleanSupplier ready, Runnable then) {
	}

	/** One running game. Package-private so {@link Snapshots} can read it. */
	static final class Session {
		final Game game;
		final AbilityRunner runner;
		UUID storyteller;
		String storytellerName;
		/** Tonight's steps, the prompt the Storyteller has open, the answers waiting, who is awake, tonight's cards. */
		final NightHelper nightHelper;
		final Map<Integer, Runnable> confirmations = new HashMap<>();
		final Map<UUID, PlayerNotes> notes = new HashMap<>();
		int nextConfirmation = 1;
		/** The latest rule warning waiting for [Do it anyway], for the grimoire screen. */
		int warningId;
		List<String> warning = List.of();
		/** After the game: the seats whose character the Storyteller has shown everyone, in the order they were shown. */
		final Set<Integer> revealedSeats = new LinkedHashSet<>();
		/**
		 * After the game: the seats whose reveal has begun but whose token hasn't turned over yet (clicked, and so not to
		 * be revealed twice). The stage says when each turns, in the grimoires as over its seat ({@link Stage#tokensTurned}).
		 */
		final Set<Integer> revealing = new LinkedHashSet<>();
		/** False while the Storyteller is disconnected; another host may then take over. */
		boolean storytellerOnline = true;
		/** Who is inside which home or place, who follows whom, and the voice groups that go with them. */
		final Town town;
		/** The part of the day and its timer, the voting clock, and the hands raised to speak. */
		final Day day;
		/** The sun over the people of the game: up by day, down at night. */
		final Sky sky;
		/** The table everyone's grimoire is laid on (one of {@link #TABLES}); null for the script's own. */
		String table;
		/** When each player last pinged someone (in server ticks), so pings can't be spammed. */
		final Map<UUID, Long> lastPing = new HashMap<>();
		/** Who died last night, in seating order, until the next night. */
		List<Integer> nightDeaths = List.of();
		/** Who came back to life last night, in seating order, until the next night. */
		List<Integer> nightRevivals = List.of();
		/** Whether last night's deaths and revivals have been shown (at dawn, at the town square, or by the Storyteller). */
		boolean nightDeathsShown = true;
		/** What is still to be done, as soon as each may be ({@link #onceSeen}, {@link #putBefore}). */
		final List<Waiting> waiting = new ArrayList<>();
		/** Whether the Storyteller has been told, in this game, that Minecraft's locator bar is on. */
		boolean locatorBarSaid;

		PlayerNotes notesOf(UUID player) {
			return notes.computeIfAbsent(player, k -> new PlayerNotes());
		}

		Session(Game game, AbilityRunner runner, UUID storyteller, String storytellerName, Town town, NightHelper nightHelper,
			Day day, Sky sky) {
			this.game = game;
			this.runner = runner;
			this.storyteller = storyteller;
			this.storytellerName = storytellerName;
			this.town = town;
			this.nightHelper = nightHelper;
			this.day = day;
			this.sky = sky;
		}
	}

	public Controller(ServerData data, Messenger messenger, Random random, BiConsumer<String, Throwable> errorLog) {
		this.data = Objects.requireNonNull(data, "data");
		this.messenger = Objects.requireNonNull(messenger, "messenger");
		this.random = Objects.requireNonNull(random, "random");
		this.errorLog = Objects.requireNonNull(errorLog, "errorLog");
		this.settings = data.settings();
		this.packedIcons = data.icons().isEmpty() ? null : IconPack.pack(data.icons());
	}

	/** Connects the world: the stage that shows the circle. */
	public void attachStage(Stage newStage) {
		this.stage = Objects.requireNonNull(newStage, "stage");
		stage.settingsChanged(settings);
		lastView = null;
	}

	/**
	 * Connects the two files the settings are kept in, together: the config folder's, and the world's own. What is
	 * placed in the world (the circle, each seat, each home and its door, the public places) is kept in the world's
	 * file, with the world: it is the same for every Storyteller who runs a game in it, and another world starts with
	 * nothing placed. Everything else is kept in the config folder's file.
	 *
	 * <p>A world without the file takes what an older version kept in the config folder, once: it is written to the
	 * world's file and taken out of the config's.
	 */
	public void attachFiles(Path newSettingsFile, Path newWorldFile) {
		this.settingsFile = Objects.requireNonNull(newSettingsFile, "settingsFile");
		this.worldFile = Objects.requireNonNull(newWorldFile, "worldFile");
		settings = withWorldPart(settings);
		stage.settingsChanged(settings);
		lastView = null;
	}

	/** The config's settings with this world's part: from the world's file, or (once) from the config itself. */
	private Settings withWorldPart(Settings config) {
		if (worldFile == null) {
			return config;
		}
		try {
			if (Files.exists(worldFile)) {
				if (Files.size(worldFile) > ServerData.MAX_FILE_BYTES) {
					errorLog.accept("Clocktower: " + Settings.WORLD_FILE_NAME + " is too large; nothing is placed in this world.", null);
					return config.withoutWorld();
				}
				List<String> problems = new ArrayList<>();
				Settings read = config.withWorldJson(Files.readString(worldFile, StandardCharsets.UTF_8), problems);
				problems.forEach(problem -> errorLog.accept("Clocktower: " + problem, null));
				return read;
			}
			if (config.hasWorldPart()) {
				// From before the world had its own file: this world takes it, and the config lets go of it.
				write(worldFile, config.worldJson());
				write(settingsFile, config.configJson());
			}
		} catch (IOException e) {
			errorLog.accept("Clocktower: couldn't read or write " + worldFile, e);
		}
		return config;
	}

	private static void write(Path file, String json) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, json, StandardCharsets.UTF_8);
	}

	/** Saves the settings: the world's part with the world, the rest in the config folder. */
	private void saveSettings() throws IOException {
		if (settingsFile == null) {
			return;
		}
		write(settingsFile, settings.configJson());
		write(worldFile, settings.worldJson());
	}

	/** Connects Simple Voice Chat's groups (when it is installed). */
	public void attachVoice(VoiceGroups newVoice) {
		this.voice = Objects.requireNonNull(newVoice, "voice");
		pushStates();
	}

	/** Connects the server: who is online and where, and how to reload the config folder. */
	public void attachServer(Players newPlayers, Supplier<ServerData> newReloader) {
		this.players = Objects.requireNonNull(newPlayers, "players");
		this.reloader = newReloader;
	}

	public Settings settings() {
		return settings;
	}

	public ServerData data() {
		return data;
	}

	/**
	 * Runs a Storyteller action that the rules might normally forbid. If it
	 * breaks a rule, nothing happens yet: the Storyteller's grimoire shows the warnings
	 * with "Do it anyway", which runs it again with the rule overridden.
	 */
	private void runOverridable(Actor actor, Consumer<Boolean> command) {
		run(actor, () -> {
			try {
				command.accept(false);
			} catch (RuleWarning warning) {
				Session current = session;
				int id = current.nextConfirmation++;
				current.confirmations.put(id, () -> command.accept(true));
				current.warningId = id;
				current.warning = warning.warnings();
				warning.warnings().forEach(w -> reply(actor, Line.Kind.WARNING, w));
				reply(actor, Line.Kind.WARNING, "Nothing has happened yet. In your grimoire, choose \"Do it anyway\" or \"Cancel\".");
			}
		});
	}

	/** The Storyteller confirms an action that broke a rule. */
	public void confirm(Actor actor, int confirmationId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Runnable action = session.confirmations.remove(confirmationId);
			if (session.warningId == confirmationId) {
				session.warning = List.of();
			}
			if (action == null) {
				throw new GameRuleException("That warning has expired; try the action again.");
			}
			action.run();
		});
	}

	/** The Storyteller closes the warning without going ahead. */
	public void dismissWarning(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.confirmations.remove(session.warningId);
			session.warning = List.of();
		});
	}

	/** Runs one command for an actor, reporting refusals and never throwing. */
	private void run(Actor actor, Runnable command) {
		try {
			command.run();
		} catch (GameRuleException | DataValidationException e) {
			reply(actor, Line.Kind.ERROR, e.getMessage());
		} catch (RuntimeException e) {
			errorLog.accept("Clocktower command failed for " + actor.name(), e);
			reply(actor, Line.Kind.ERROR, "Something went wrong running that command; it has been logged for the server owner.");
		} finally {
			flush();
		}
	}

	// ======================================================== everyone

	/** What the mod is and what's going on. */
	public void info(Actor actor) {
		run(actor, () -> {
			reply(actor, Line.Kind.HEADER, "Clocktower");
			if (session == null) {
				reply(actor, Line.Kind.FEEDBACK, "No game is running."
					+ (actor.canHost() ? " Open your grimoire (G) to start one; that needs the Clocktower mod on your client." : ""));
				return;
			}
			Game game = session.game;
			reply(actor, Line.Kind.FEEDBACK, "Storyteller: " + session.storytellerName + ". " + phaseText(actor) + ". "
				+ game.seats().size() + " players" + game.script().map(s -> ", script: " + s.name()).orElse("") + ".");
			Optional<Seat> seat = seatOf(actor.id());
			if (seat.isPresent()) {
				say(actor, Line.of(Line.Kind.FEEDBACK, "[Your character and notes]").runs(CMD + " me", "Show what you know"));
			} else if (!isStoryteller(actor)) {
				say(actor, Line.of(Line.Kind.FEEDBACK, "[Watch this game]").runs(CMD + " watch", "Hear public announcements"));
			}
		});
	}

	/** A player's own character and private information. */
	public void me(Actor actor) {
		run(actor, () -> {
			Seat seat = requireSeat(actor);
			sendRecap(actor.id(), session.game.viewFor(seat.id()));
		});
	}

	/** Who is in the circle and who's alive. */
	public void circle(Actor actor) {
		run(actor, () -> {
			Game game = requireGame();
			// The Storyteller is told how it is; everyone else what the town knows (the night's deaths come out at dawn).
			boolean truth = isStoryteller(actor);
			TownView town = game.townView();
			reply(actor, Line.Kind.HEADER, "The circle (" + phaseText(actor) + ", "
				+ (truth ? game.voteThreshold() : town.votesToExecute()) + " votes to execute)");
			for (Seat seat : game.seats()) {
				TownView.PublicSeat seen = town.seat(seat.id()).orElseThrow();
				boolean alive = truth ? seat.isAlive() : seen.alive();
				boolean ghost = truth ? seat.hasGhostVote() : seen.hasGhostVote();
				String status = alive ? "alive" : ghost ? "dead, has ghost vote" : "dead, no vote";
				String traveller = seat.isTraveller() ? ", Traveller: " + seat.trueRole().name() : "";
				String offline = seat.isConnected() ? "" : ", offline";
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " (" + status + traveller + offline + ")");
			}
		});
	}

	public void watch(Actor actor) {
		run(actor, () -> {
			if (session != null && (isStoryteller(actor) || seatOf(actor.id()).isPresent())) {
				throw new GameRuleException("You are in this game: you hear its announcements as it is.");
			}
			if (watchers.remove(actor.id())) {
				reply(actor, Line.Kind.FEEDBACK, "You stopped watching.");
			} else {
				watchers.add(actor.id());
				reply(actor, Line.Kind.FEEDBACK, "You are watching. You'll hear public announcements.");
			}
		});
	}

	/**
	 * Follows a player: their figure glows for the follower (drawn by the client mod), and later the
	 * follower moves with them into voice groups. For the Storyteller and people watching, not for
	 * players, who mustn't see others through walls. Following the same seat again, or no seat (null), stops.
	 */
	public void follow(Actor actor, Integer seatId) {
		run(actor, () -> {
			requireGame();
			if (!isStoryteller(actor) && seatOf(actor.id()).isPresent()) {
				throw new GameRuleException("Players can't follow others; only the Storyteller and people watching can.");
			}
			reply(actor, Line.Kind.FEEDBACK, session.town.follow(actor.id(), seatId == null ? -1 : seatId));
		});
	}

	// ======================================================= the HUD

	/** The boss bar: a title, how full it is (0 to 1), and what it's timing ("discussion", "nominations", "vote"). */
	public record Bar(String title, float progress, String kind) {
	}

	/**
	 * The boss bar at the top of everyone's screen, or null when no timer is running: the day's timer while it
	 * counts down (named by the Storyteller), or the voting clock while it goes round.
	 */
	public Bar timerBar() {
		Session s = session;
		return s == null ? null : s.day.bar();
	}

	/**
	 * The setup count everyone knows: how many Townsfolk, Outsiders, Minions and Demons a game of this many
	 * (non-Traveller) players has. The base count only: a Baron or a Godfather changes the real one, and that's
	 * secret. Null without a game, or with fewer than 5 or more than 15 players.
	 */
	public Distribution setupCount() {
		if (session == null) {
			return null;
		}
		int players = (int) session.game.seats().stream().filter(seat -> !seat.isTraveller()).count();
		return players < Distribution.MIN_PLAYERS || players > Distribution.MAX_PLAYERS ? null : Distribution.forPlayerCount(players);
	}

	/** Everyone who sees the HUD: the game's audience, minus those who turned it off. */
	public Set<UUID> hudViewers() {
		Set<UUID> viewers = new LinkedHashSet<>(session == null ? Set.of() : audienceIds(session));
		viewers.removeAll(hudHidden);
		return viewers;
	}

	/**
	 * Turns a part of someone's HUD on or off: "hud" (the timer and the count) for anyone, "night" (the night
	 * progress row) for the Storyteller.
	 */
	public void toggleHud(Actor actor, String part) {
		run(actor, () -> {
			Set<UUID> hidden = switch (part) {
				case "hud" -> hudHidden;
				case "night" -> nightRowHidden;
				default -> throw new GameRuleException("There is no \"" + part + "\" on the HUD: use hud or night.");
			};
			boolean nowShown = hidden.remove(actor.id());
			if (!nowShown) {
				hidden.add(actor.id());
			}
			reply(actor, Line.Kind.FEEDBACK, (part.equals("hud") ? "The timer and count are " : "The night row is ") + (nowShown ? "shown." : "hidden."));
		});
	}

	/** The Storyteller names the timer shown in the boss bar (blank for the usual name). */
	public void nameTimer(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			String named = session.day.nameTimer(name);
			reply(actor, Line.Kind.FEEDBACK, named == null ? "The timer has its usual name again." : "The timer is called \"" + named + "\".");
		});
	}

	/** The Storyteller ticks a step of tonight's night order off, or back on. */
	public void markNightStep(Actor actor, String key, boolean done) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.nightHelper.tick(key, done);
		});
	}

	/** The Storyteller turns to another step of tonight's order (a click on it in the night helper). */
	public void goToNight(Actor actor, String key) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.nightHelper.turnTo(key);
		});
	}

	/** What someone's HUD shows: whether the bar shows, the count, and what they turned off. */
	private Snapshot.Hud hud(UUID id) {
		Distribution count = setupCount();
		return new Snapshot.Hud(!hudHidden.contains(id), !nightRowHidden.contains(id), timerBar() != null,
			count == null ? List.of() : List.of(count.townsfolk(), count.outsiders(), count.minions(), count.demons()));
	}

	/** The Storyteller records a nomination that was made out loud. */
	public void nominate(Actor actor, int nominatorId, int nomineeId) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat nominator = seat(nominatorId);
			Seat nominee = seat(nomineeId);
			List<String> warnings = new ArrayList<>(session.game.nominationWarnings(nominator, nominee));
			if (session.day.nominationTimeIsUp()) {
				warnings.addFirst("The time for nominations is up.");
			}
			RuleWarning.check(warnings, override);
			session.game.nominate(nominator.id(), nominee.id(), true);
			session.day.nominated();
			afterVoteOpened();
			flush();
			everyoneToTheSquare();
			soundToEveryone(Stage.Sound.NOMINATION);
		});
	}

	/** The Storyteller records a call for a Traveller's exile. */
	public void callForExile(Actor actor, int callerId, int travellerId) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.callForExile(callerId, travellerId, override);
			session.day.exileCalled();
			afterVoteOpened();
		});
	}

	/** Raises or lowers the actor's hand in the current vote. Hands are public. */
	public void vote(Actor actor, boolean raised) {
		run(actor, () -> {
			Seat seat = requireSeat(actor);
			Game game = session.game;
			boolean before = game.currentVote().map(n -> n.raisedHands().contains(seat.id())).orElse(false);
			game.setHand(seat.id(), raised);
			if (before != raised) {
				game.announce(seat.name() + (raised ? " raises their hand." : " lowers their hand."));
				// A dead player's hand is their one vote: said as it goes up, while it can still come down.
				boolean exile = game.currentVote().map(n -> n.kind() == Nomination.Kind.EXILE).orElse(false);
				boolean alive = game.townView().seat(seat.id()).orElseThrow().alive();
				if (raised && !alive && !exile) {
					reply(actor, Line.Kind.FEEDBACK, "You are dead: this is your one vote. It is spent if your hand is up when the clock reaches you.");
				}
			}
		});
	}

	// =========================================== player grimoire

	/** A player marks which character they think a seat has (null clears it). Only they see it. */
	public void guess(Actor actor, int seatId, String characterId) {
		run(actor, () -> {
			requireSeat(actor);
			session.game.seat(seatId);
			String id = characterId == null || characterId.isBlank() ? null : character(characterId).id();
			session.notesOf(actor.id()).guess(seatId, id);
		});
	}

	/** A player puts a character in one of their own three bluff places, or empties it (null). Only they see it. */
	public void myBluff(Actor actor, int slot, String characterId) {
		run(actor, () -> {
			requireSeat(actor);
			String id = characterId == null || characterId.isBlank() ? null : character(characterId).id();
			session.notesOf(actor.id()).bluff(slot, id);
		});
	}

	public void addNote(Actor actor, int seatId, String label) {
		addNote(actor, seatId, label, null);
	}

	/** A player puts a reminder token in their own grimoire: a character's token, or a custom one (source null or empty). */
	public void addNote(Actor actor, int seatId, String label, String source) {
		run(actor, () -> {
			requireSeat(actor);
			session.game.seat(seatId);
			String sourceId = source == null || source.isBlank() ? "" : character(source).id();
			session.notesOf(actor.id()).add(seatId, label, sourceId);
		});
	}

	public void moveNote(Actor actor, int noteId, int seatId) {
		run(actor, () -> {
			requireSeat(actor);
			session.game.seat(seatId);
			session.notesOf(actor.id()).move(noteId, seatId);
		});
	}

	public void removeNote(Actor actor, int noteId) {
		run(actor, () -> {
			requireSeat(actor);
			session.notesOf(actor.id()).remove(noteId);
		});
	}

	/** A screen opened: send this person their current grimoire state even if it hasn't changed. */
	public void requestState(Actor actor) {
		lastState.remove(actor.id());
		lobby.put(actor.id(), actor.canHost());
		if (packedIcons != null && iconsSent.add(actor.id())) {
			messenger.icons(actor.id(), packedIcons);
		}
		run(actor, () -> {
		});
	}

	/** Runs an action a screen sent, as it came over the network. */
	public void handleAction(Actor actor, String json) {
		Action action;
		try {
			action = ActionDispatcher.read(json);
		} catch (GameRuleException e) {
			lobby.put(actor.id(), actor.canHost());
			run(actor, () -> reply(actor, Line.Kind.ERROR, e.getMessage()));
			return;
		}
		handleAction(actor, action);
	}

	/** Runs an action a screen sent. */
	public void handleAction(Actor actor, Action action) {
		lobby.put(actor.id(), actor.canHost());
		try {
			ActionDispatcher.dispatch(this, actor, action);
		} catch (GameRuleException | DataValidationException e) {
			run(actor, () -> reply(actor, Line.Kind.ERROR, e.getMessage()));
		} catch (RuntimeException e) {
			errorLog.accept("Clocktower screen action failed for " + actor.name(), e);
			run(actor, () -> reply(actor, Line.Kind.ERROR, "Something went wrong with that action; it has been logged for the server owner."));
		}
	}

	// ==================================================== hosting

	public void newGame(Actor actor, String scriptKey) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to run a game (clocktower:storyteller).");
			}
			if (session != null && phaseFor(actor) != Phase.ENDED) {
				throw new GameRuleException(session.storytellerName + " is already running a game. It must end first.");
			}
			Game game = new Game();
			game.setNightOrderSheet(data.nightOrder());
			// Asked at each look-up: after a reload, a running game finds the reloaded characters.
			game.setKnownCharacters(id -> data.registry().find(id));
			AbilityRunner runner = new AbilityRunner(game, random);
			Session created = new Session(game, runner, actor.id(), actor.name(),
				new Town(game, () -> settings, () -> players, () -> voice, () -> stage, () -> ticks),
				new NightHelper(game, runner, this::character), new Day(game, () -> settings),
				new Sky(game, () -> stage, () -> players, messenger));


			if (scriptKey != null && !scriptKey.isBlank()) {
				Script script = data.script(scriptKey).orElseThrow(() -> unknownScript(scriptKey));
				game.useScript(script);
			}
			if (session != null) {
				closeGame();
			}
			session = created;
			watchers.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of a new game"
				+ game.script().map(s -> " on " + s.name()).orElse("") + ".");
			game.script().ifPresent(script -> tellScriptRules(actor, script));
			reply(actor, Line.Kind.FEEDBACK, "Set up in your grimoire (G): add players, choose a script, deal characters, then start.");
			broadcastOnline(actor.name() + " is starting a game of Clocktower.");
		});
	}

	public void endGame(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			closeGame();
		});
	}

	/** Closes the game, whoever closes it: its Storyteller, or a host who starts the next game over its ending. */
	private void closeGame() {
		Session closing = session;
		Game game = closing.game;
		if (game.phase() != Phase.ENDED) {
			game.announce("The Storyteller has ended the game.");
		} else {
			// As the app's log has it once its reveal is closed: who won is there to read, shown or not.
			game.announceResult();
			game.townHasSeen(EndingSeen.WINNER);
		}
		// Closing the game reveals nobody more. Who was who is the Storyteller's to show, a click at a time: whoever
		// they didn't click stays hidden, and nobody's character is written in the chat. Only they are reminded.
		String untold = untold(game);
		flush();
		// The shows are cut as the game closes: what the town waited to hear of an execution, it hears now.
		game.townWatches(false);
		deliver();
		takeItems();
		rememberCircle(game);
		session = null;
		voice.removeOwnGroups();
		stage.clear();
		closing.sky.close();
		lastView = null;
		messenger.send(closing.storyteller, Line.of(Line.Kind.FEEDBACK, "The game is closed." + untold));
	}

	private void rememberCircle(Game game) {
		List<Players.Person> circle = new ArrayList<>();
		for (Seat seat : game.seats()) {
			playerUuid(seat).ifPresent(id -> circle.add(new Players.Person(id, seat.name())));
		}
		lastCircle = List.copyOf(circle);
	}

	/** Whoever of the last game's circle can sit in this one: all of them but the one telling the story now. */
	private List<Players.Person> lastCircleFor(Session session) {
		return lastCircle.stream().filter(p -> !p.id().equals(session.storyteller)).toList();
	}

	/**
	 * Seats whoever played the game before this one, in the order they sat in. The Storyteller's to click, in an empty
	 * circle: a second game straight after the first needs nobody added by hand, and the homes stay whose they were.
	 */
	public void sameSeatsAgain(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			List<Players.Person> again = lastCircleFor(session);
			if (again.isEmpty()) {
				throw new GameRuleException("No game was played before this one.");
			}
			if (!game.seats().isEmpty()) {
				throw new GameRuleException("The circle has seats already: clear them all to seat the last game's players again.");
			}
			Set<UUID> online = new HashSet<>();
			players.online().forEach(p -> online.add(p.id()));
			List<String> away = new ArrayList<>();
			for (Players.Person person : again) {
				newcomerArrives(game.addPlayer(person.id().toString(), person.name()));
				if (online.contains(person.id())) {
					messenger.send(person.id(), Line.of(Line.Kind.FEEDBACK,
						"You have joined " + session.storytellerName + "'s game of Clocktower."));
				} else {
					away.add(person.name());
				}
			}
			reply(actor, Line.Kind.FEEDBACK, again.size() + " player" + (again.size() == 1 ? "" : "s") + " seated as in the last game."
				+ (away.isEmpty() ? "" : " Not online: " + String.join(", ", away) + "."));
		});
	}

	/** Another host takes over a game whose Storyteller is offline. */
	public void takeOver(Actor actor) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to run a game (clocktower:storyteller).");
			}
			if (session == null) {
				throw new GameRuleException("No game is running.");
			}
			if (isStoryteller(actor)) {
				throw new GameRuleException("You are already the Storyteller.");
			}
			if (seatOf(actor.id()).isPresent()) {
				throw new GameRuleException("You are playing in this game, so you can't be its Storyteller.");
			}
			if (session.storytellerOnline) {
				throw new GameRuleException(session.storytellerName + " is online; they need to end the game or log off first.");
			}
			session.storyteller = actor.id();
			session.storytellerName = actor.name();
			session.storytellerOnline = true;
			watchers.remove(actor.id());
			session.game.announce(actor.name() + " is now the Storyteller.");
			reply(actor, Line.Kind.FEEDBACK, "You are now the Storyteller. Everything is in your grimoire.");
			if (session.game.phase() != Phase.SETUP) {
				giveItems();
			}
		});
	}

	/** Reloads the config folder (characters, scripts, night order, settings). */
	public void reload(Actor actor) {
		if (reloader == null) {
			run(actor, () -> reply(actor, Line.Kind.ERROR, "Reloading isn't available here."));
			return;
		}
		reload(actor, reloader);
	}

	public void reload(Actor actor, Supplier<ServerData> loader) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to reload Clocktower (clocktower:storyteller).");
			}
			ServerData loaded = loader.get();
			data = loaded;
			settings = withWorldPart(loaded.settings());
			// A clock that is counting votes takes the new speed from the hand's next move.
			if (session != null) {
				session.day.settingsChanged();
			}
			// Clients that already have icons get the new set at once (an empty one if the icons are gone).
			packedIcons = loaded.icons().isEmpty() ? null : IconPack.pack(loaded.icons());
			byte[] update = packedIcons != null ? packedIcons : IconPack.pack(Map.of());
			iconsSent.forEach(id -> messenger.icons(id, update));
			if (packedIcons == null) {
				iconsSent.clear();
			}
			stage.settingsChanged(settings);
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "Reloaded: " + loaded.registry().size() + " characters, "
				+ loaded.scripts().size() + " scripts. Games already running keep what they had.");
			loaded.problems().forEach(p -> reply(actor, Line.Kind.ERROR, p));
			loaded.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));
		});
	}

	// ====================================================== setup

	public void useScript(Actor actor, String key) {
		run(actor, () -> {
			requireStoryteller(actor);
			Script script = data.script(key).orElseThrow(() -> unknownScript(key));
			session.game.useScript(script);
			reply(actor, Line.Kind.FEEDBACK, "Using the script " + script.name() + ".");
			tellScriptRules(actor, script);
		});
	}

	/** A script's own rules (its "bootlegger" list): the Storyteller is shown them, to tell the players. */
	private void tellScriptRules(Actor actor, Script script) {
		script.extraRules().forEach(rule -> reply(actor, Line.Kind.STORYTELLER, "A rule of this script: " + rule));
	}

	public void addPlayer(Actor actor, UUID playerId, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (playerId.equals(session.storyteller)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			Seat seat = session.game.addPlayer(playerId.toString(), name);
			newcomerArrives(seat);
			reply(actor, Line.Kind.FEEDBACK, name + " takes seat " + (seatIndex(seat) + 1) + ".");
			messenger.send(playerId, Line.of(Line.Kind.FEEDBACK, "You have joined " + session.storytellerName + "'s game of Clocktower."));
		});
	}

	/** The tables a grimoire can be laid on: blocks of the game, drawn darkened behind the tokens. */
	public static final List<String> TABLES = List.of("dark_prismarine", "red_nether_bricks", "honeycomb_block", "purpur_block",
		"deepslate_tiles", "polished_blackstone_bricks", "mud_bricks", "warped_planks", "crimson_planks", "dark_oak_planks");

	/** Chooses the table behind everyone's grimoire; blank goes back to the script's own. */
	public void setTable(Actor actor, String table) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (table == null || table.isBlank()) {
				session.table = null;
			} else if (TABLES.contains(table)) {
				session.table = table;
			} else {
				throw new GameRuleException("There is no table called \"" + table + "\".");
			}
		});
	}

	// ---- seats, as on the table of the game: added empty, taken by whoever clicks one, moved and shuffled

	/** Adds a seat with nobody in it. Anyone on the server can then take it from their grimoire. */
	public void addSeat(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = session.game.addEmptySeat();
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " added. It is empty until someone takes it.");
		});
	}

	/**
	 * Someone takes an empty seat: anyone on the server who isn't in the game yet (not its Storyteller). After the
	 * game has started they get the seat's character too, as a substitute would.
	 */
	public void claimSeat(Actor actor, int seatId) {
		run(actor, () -> {
			requireGame();
			if (isStoryteller(actor)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			Seat seat = session.game.seat(seatId);
			session.game.claimSeat(seat.id(), actor.id().toString(), actor.name());
			reply(actor, Line.Kind.FEEDBACK, "You have joined " + session.storytellerName + "'s game of Clocktower.");
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, actor.name() + " took seat " + (seatIndex(seat) + 1) + "."));
			if (session.game.phase() != Phase.SETUP) {
				sendRecap(actor.id(), session.game.viewFor(seat.id()));
			}
			newcomerArrives(seat);
		});
	}

	/** The Storyteller empties a seat: the player is out, the seat stays for someone else. */
	public void vacateSeat(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			String who = seat.name();
			Optional<UUID> leaving = playerUuid(seat);
			session.game.vacateSeat(seat.id());
			leaving.ifPresent(this::leavesTheGame);
			reply(actor, Line.Kind.FEEDBACK, who + "'s seat is empty now.");
		});
	}

	/** Moves a seat to another place in the circle ({@code index} 0 is the first). */
	public void moveSeat(Actor actor, int seatId, int index) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.moveSeat(seatId, index);
		});
	}

	public void shuffleSeats(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.shuffleSeats(random);
			reply(actor, Line.Kind.FEEDBACK, "The seats are shuffled.");
		});
	}

	/** Takes away the empty seats, or (with {@code all}) every seat. */
	public void clearSeats(Actor actor, boolean all) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (all) {
				session.game.removeAllSeats();
			} else {
				session.game.removeEmptySeats();
			}
			reply(actor, Line.Kind.FEEDBACK, all ? "Every seat is gone." : "The empty seats are gone.");
		});
	}

	/**
	 * Deals the characters the Storyteller chose (one for each player who isn't a Traveller) to the players at
	 * random. Nobody is told anything until the game starts.
	 */
	public void dealChosen(Actor actor, List<String> characters) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Script script = game.script().orElseThrow(() -> new GameRuleException("Choose a script first."));
			if (game.phase() != Phase.SETUP) {
				throw new GameRuleException("Characters can only be dealt before the game starts.");
			}
			Dealer.Deal deal = Dealer.dealChosen(game, script, random, characters.stream().map(this::character).toList());
			handOut(game, deal);
			reply(actor, Line.Kind.FEEDBACK, deal.characters().size() + " characters dealt. Check the grimoire, change anything you like, then send them out.");
			deal.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));
		});
	}

	/**
	 * Puts a deal on the table: each seat's character, and for a character that isn't dealt (the Drunk) its reminder
	 * token on the Townsfolk who is secretly it. The Demon's bluffs are left to the Storyteller.
	 */
	private void handOut(Game game, Dealer.Deal deal) {
		deal.characters().forEach(game::assignCharacter);
		// Tokens of an earlier deal's Drunk go first.
		for (ReminderToken token : List.copyOf(game.reminders())) {
			if (data.registry().find(token.sourceRoleId()).map(RoleDefinition::neverDealt).orElse(false)) {
				game.removeReminder(token.id());
			}
		}
		deal.drunks().forEach((seatId, role) -> {
			game.makeSecretly(seatId, role);
			Seat seat = game.seat(seatId);
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, seat.name() + " (dealt the " + seat.trueRole().name() + ") is the "
				+ role.name() + ": the token beside them says so. Drag it to another Townsfolk if you would rather."));
		});
	}

	public void removePlayer(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			session.game.removePlayer(seat.id());
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " leaves the circle.");
		});
	}

	/** Deals random characters from the script. */
	public void deal(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Script script = game.script().orElseThrow(() -> new GameRuleException("Choose a script first."));
			if (game.phase() != Phase.SETUP) {
				throw new GameRuleException("Characters can only be dealt before the game starts.");
			}
			Dealer.Deal deal = Dealer.deal(game, script, random);
			handOut(game, deal);
			reply(actor, Line.Kind.FEEDBACK, "Characters dealt. Check the grimoire, change anything you like, choose the Demon's bluffs, then start.");
			deal.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));

		});
	}

	public void assign(Actor actor, int seatId, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			RoleDefinition role = character(character);
			boolean setup = session.game.phase() == Phase.SETUP;
			boolean isAToken = session.game.isGivenAsAToken(role, seat);
			// The Drunk is nobody's token: it is a reminder beside the Townsfolk who is secretly it. So is the Marionette, before
			// the game, beside someone with a good character. (Later a player may become the Marionette outright.)
			if (isAToken && (!seat.hasRole() || !Game.canBeSecretly(role, seat.trueRole().type()))
				|| setup && !isAToken && role.id().equals(CharacterIds.MARIONETTE)) {
				throw new GameRuleException("The " + role.name() + " isn't handed out: give " + seat.name()
					+ (role.neverDealt() ? " a Townsfolk" : " a good character") + ", then choose the " + role.name()
					+ " again and its token goes beside them.");
			}
			if (isAToken) {
				session.game.makeSecretly(seat.id(), role);
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " keeps the " + seat.trueRole().name() + " and is the " + role.name()
					+ ": its token is beside them." + (seat.team() == role.type().defaultTeam() ? "" : " They are " + seat.team().displayName() + "."));
				return;
			}
			if (setup) {
				session.game.assignCharacter(seat.id(), role);
			} else {
				// Only the grimoire changes. The player hears of it when the Storyteller shows them a "You are" card.
				session.game.changeCharacter(seat.id(), role, false);
			}
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is the " + role.name() + "." + (setup ? "" : " They haven't been told.")
				+ session.game.tokenNamingThem(seat.id()).map(token -> " The \"" + token + "\" token is still beside them.").orElse(""));
		});
	}

	public void setTeam(Actor actor, int seatId, String team) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			Team parsed = team(team);
			// Only the grimoire changes. The player hears of it when the Storyteller shows them a card that says so.
			session.game.setTeam(seat.id(), parsed, false);
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is " + parsed.displayName() + "."
				+ (session.game.phase() == Phase.SETUP ? "" : " They haven't been told."));
		});
	}

	public void bluffs(Actor actor, List<String> characters) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			List<RoleDefinition> roles = characters.stream().map(this::character).toList();
			session.game.setDemonBluffs(roles, override);
			reply(actor, Line.Kind.FEEDBACK, roles.isEmpty() ? "No Demon bluffs are chosen now."
				: "Demon bluffs: " + roles.stream().map(RoleDefinition::name).collect(Collectors.joining(", ")) + ".");
		});
	}

	public void addTraveller(Actor actor, UUID playerId, String name, String character, String team) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (playerId.equals(session.storyteller)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			Seat seat = session.game.addTraveller(playerId.toString(), name, character(character), team(team));
			reply(actor, Line.Kind.FEEDBACK, name + " joins as the " + seat.trueRole().name() + " (" + seat.team().displayName() + ").");
			newcomerArrives(seat);
		});
	}

	/**
	 * Someone has just taken a seat (added to the circle, claiming an empty seat, a substitute, a Traveller): a player
	 * isn't watching, and follows nobody. In a game that is under way they get the game's items at once, and are taken
	 * to where the others are: their seat in the circle, or its home if everyone is at home.
	 */
	private void newcomerArrives(Seat seat) {
		UUID id = playerUuid(seat).orElse(null);
		if (id == null) {
			return;
		}
		watchers.remove(id);
		session.town.stopFollowing(id);
		Phase phase = session.game.publicPhase();
		if (phase == Phase.SETUP || phase == Phase.ENDED) {
			return;
		}
		stage.giveItems(id, false);
		if (!settings.circle().placed()) {
			return;
		}
		// The circle is laid with their seat in it first (whoever was sitting sits down again in it).
		flush();
		session.town.arrives(id, seat, seatView(seat));
	}

	/**
	 * Someone is out of the game (their seat emptied or given to a substitute, or a Traveller who left): its items go
	 * with the seat, and they are in no place of it.
	 */
	private void leavesTheGame(UUID person) {
		stage.takeItems(person);
		session.town.leftTheGame(person);
	}

	public void travellerLeaves(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			Optional<UUID> leaving = playerUuid(seat);
			session.game.travellerLeaves(seat.id());
			leaving.ifPresent(this::leavesTheGame);
		});
	}

	/** Adds an online player to the circle by name. */
	public void addOnline(Actor actor, String playerName) {
		Optional<Players.Person> person = players.named(playerName);
		if (person.isEmpty()) {
			notOnline(actor, playerName);
			return;
		}
		addPlayer(actor, person.get().id(), person.get().name());
	}

	/** Adds everyone online who isn't the Storyteller or already seated. */
	public void addAllOnline(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			int added = 0;
			for (Players.Person person : players.online()) {
				if (!person.id().equals(session.storyteller) && seatOf(person.id()).isEmpty()) {
					newcomerArrives(session.game.addPlayer(person.id().toString(), person.name()));
					messenger.send(person.id(), Line.of(Line.Kind.FEEDBACK,
						"You have joined " + session.storytellerName + "'s game of Clocktower."));
					added++;
				}
			}
			reply(actor, Line.Kind.FEEDBACK, added == 0 ? "Nobody else is online to add."
				: added + " player" + (added == 1 ? "" : "s") + " added.");
		});
	}

	/** An online player joins as a Traveller, before or during the game. */
	public void addTravellerNamed(Actor actor, String playerName, String character, String team) {
		Optional<Players.Person> person = players.named(playerName);
		if (person.isEmpty()) {
			notOnline(actor, playerName);
			return;
		}
		addTraveller(actor, person.get().id(), person.get().name(), character, team);
	}

	/** Gives a seat to an online player who isn't in the game. */
	public void substituteNamed(Actor actor, int seatId, String playerName) {
		Optional<Players.Person> person = players.named(playerName);
		if (person.isEmpty()) {
			notOnline(actor, playerName);
			return;
		}
		substitute(actor, seatId, person.get().id(), person.get().name());
	}

	/** Refuses a name nobody online has: the Storyteller reads that, anyone else that it isn't theirs to do. */
	private void notOnline(Actor actor, String playerName) {
		run(actor, () -> {
			requireStoryteller(actor);
			throw new GameRuleException(playerName + " isn't online.");
		});
	}

	public void substitute(Actor actor, int seatId, UUID newPlayer, String newName) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (newPlayer.equals(session.storyteller)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			Seat seat = seat(seatId);
			Optional<UUID> leaving = playerUuid(seat).filter(was -> !was.equals(newPlayer));
			session.game.substitutePlayer(seat.id(), newPlayer.toString(), newName);
			leaving.ifPresent(this::leavesTheGame);
			sendRecap(newPlayer, session.game.viewFor(seat.id()));
			newcomerArrives(seat);
		});
	}

	public void addFabled(Actor actor, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			RoleDefinition role = character(character);
			session.game.addFabled(role);
			reply(actor, Line.Kind.FEEDBACK, role.name() + " is in play.");
		});
	}

	/**
	 * Shows a player the Grimoire, on their screen: every seat's character, alignment and reminder tokens, as they
	 * are (it follows the Storyteller's changes while it is open). Only for a character whose ability looks at the
	 * Grimoire. It stays until the Storyteller takes it away, or day comes.
	 */
	public void showGrimoire(Actor actor, int seatId, boolean off) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			if (off) {
				putBefore(seat, () -> {
					if (session.nightHelper.hideGrimoireFrom(seat.id())) {
						reply(actor, Line.Kind.FEEDBACK, seat.name() + " no longer sees the Grimoire.");
					}
				});
				return;
			}
			if (!NightHelper.seesGrimoire(seat)) {
				throw new GameRuleException(seat.name() + "'s character doesn't look at the Grimoire. (The Spy and the Widow do.)");
			}
			putGrimoireBefore(actor, seat);
		});
	}

	private void putGrimoireBefore(Actor actor, Seat seat) {
		putBefore(seat, () -> {
			session.nightHelper.showGrimoireTo(seat.id());
			playerUuid(seat).ifPresent(id -> messenger.open(id, "grimoire", -1));
		});
		reply(actor, Line.Kind.FEEDBACK, seat.name() + " sees the Grimoire, until you take it away or day comes.");
	}

	/** Takes a Fabled or Loric out of the game (clicking it in the NPCS tab). */
	public void removeFabled(Actor actor, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			RoleDefinition role = character(character);
			session.game.removeFabled(role.id());
			reply(actor, Line.Kind.FEEDBACK, role.name() + " is out of the game.");
		});
	}

	/** Starts the game at once: the characters go out, and the first night falls. */
	public void start(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			begin(actor);
		});
	}

	/**
	 * The grimoire's "Send characters". What is unusual about the setup is said first (the wrong number of a type, a
	 * character that isn't on the script, no circle built in this world). Nothing has happened then: the Storyteller
	 * goes ahead with "Do it anyway", or puts it right.
	 */
	public void startAsking(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			List<String> warnings = new ArrayList<>(session.game.startWarnings());
			if (!settings.circle().placed()) {
				warnings.add("No circle is built in this world, so nobody will be seated. To build it: the Town screen (3), standing in the town square.");
			}
			RuleWarning.check(warnings, override);
			begin(actor);
		});
	}

	private void begin(Actor actor) {
		session.game.start();
		session.nightHelper.advance();
		session.town.phaseChanged();
		reply(actor, Line.Kind.FEEDBACK, "The game has started.");
		flush();
		stage.seatEveryone(seatViews());
		sendNightOrder();
		giveItems();
		// Who each player is: on their screen too, not only a line in the chat.
		for (Seat seat : session.game.seats()) {
			PlayerView view = session.game.viewFor(seat.id());
			if (view.character() != null) {
				String detail = view.character().name() + (view.toldTeam() == null ? "" : ", " + view.toldTeam().displayName());
				playerUuid(seat).ifPresent(id -> messenger.card(id, InfoCard.YOU_ARE.title(), detail));
			}
		}
	}

	// ==================================================== running

	/** Shows what a player's ability asks for right now. */
	public void prompt(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			Snapshot.Prompt p = session.nightHelper.open(seat);
			if (!p.automatic()) {
				// A character the mod doesn't run: the Storyteller does, by hand.
				RoleDefinition shown = seat.shownRole();
				String reminder = shown == null ? "" : session.game.phase() == Phase.FIRST_NIGHT ? shown.firstNightReminder() : shown.otherNightReminder();
				reply(actor, Line.Kind.STORYTELLER, seat.name() + ": by hand." + (reminder.isBlank() ? "" : " " + reminder));
				return;
			}
			String choose = !p.needsChoice() ? "No choice needed."
				: (p.max() == 0 ? "Choose" : "Choose " + (p.min() == p.max() ? p.min() : p.min() + "-" + p.max())
				+ " player" + (p.max() == 1 ? "" : "s") + (p.allowSelf() ? "" : " (not themselves)"))
				+ (p.characters() == 0 ? "" : p.max() == 0 ? " a character" : " and a character") + ".";
			reply(actor, Line.Kind.STORYTELLER, p.label() + ": " + (p.instruction().isEmpty() ? "" : p.instruction() + ". ") + choose);
			p.warnings().forEach(w -> reply(actor, Line.Kind.WARNING, w));
		});
	}

	/** Closes the ability prompt in the grimoire without working anything out. */
	public void closePrompt(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.nightHelper.closePrompt();
		});
	}

	/**
	 * Works out a player's ability (at night, or a day ability they announced) with the players they chose, and the
	 * characters (a Gambler's guess, a Pit-Hag's wish). Shows the Storyteller the true information and any suggested
	 * changes; nothing is told or changed until the Storyteller decides.
	 */
	public void workOut(Actor actor, int seatId, List<Integer> targets, List<String> characters) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			session.nightHelper.workOut(seat, targets.stream().map(target -> seat(target).id()).toList(),
				characters.stream().map(this::character).toList(), override);
		});
	}

	public void sendInfo(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			NightHelper.Answer answer = session.nightHelper.answer(seat.id()).orElseThrow(() ->
				new GameRuleException("There is no suggested information waiting for " + seat.name() + "."));
			if (answer.isGrimoire()) {
				// What they learn is the Grimoire: it opens on their screen, until it is taken away or day comes.
				putGrimoireBefore(actor, seat);
			} else if (answer.shown().isEmpty()) {
				putBefore(seat, () -> session.game.sendPrivate(seat.id(), answer.text()));
			} else {
				// As a night card: it opens on their screen, wakes them, and stays with tonight's cards.
				deliverCard(seat, InfoCard.YOU_LEARN, answer.shown());
			}
			session.nightHelper.told(seat);
		});
	}

	public void tell(Actor actor, int seatId, String text) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			String told = requireText(text);
			putBefore(seat, () -> session.game.sendPrivate(seat.id(), told));
			session.nightHelper.told(seat);
		});
	}

	public void announce(Actor actor, String text) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.announce(requireText(text));
		});
	}

	public void minionInfo(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.giveMinionInfo(override);
			// What they were told in words is a night card on their screen as well: the Demon, then the other Minions.
			List<Seat> minions = seatsOfType(CharacterType.MINION);
			for (Seat minion : minions) {
				List<Shown> shown = new ArrayList<>();
				seatsOfType(CharacterType.DEMON).forEach(demon -> shown.add(Snapshots.playerPiece(demon)));
				if (minions.size() > 1) {
					shown.add(Snapshots.wordPiece("The other Minions:"));
					minions.stream().filter(other -> other != minion).forEach(other -> shown.add(Snapshots.playerPiece(other)));
				}
				alsoAsCard(minion, InfoCard.THIS_IS_THE_DEMON, shown);
			}
			session.nightHelper.given(NightStep.Kind.MINION_INFO);
			reply(actor, Line.Kind.FEEDBACK, "Minion info sent.");
		});
	}

	public void demonInfo(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.giveDemonInfo(override);
			// What they were told in words is on their screen as night cards as well: their Minions, then the bluffs.
			List<Shown> minions = seatsOfType(CharacterType.MINION).stream().map(Snapshots::playerPiece).toList();
			List<Shown> bluffs = session.game.demonBluffs().stream().map(b -> Snapshots.characterPiece(b.id(), b.name())).toList();
			for (Seat demon : seatsOfType(CharacterType.DEMON)) {
				if (!minions.isEmpty()) {
					alsoAsCard(demon, InfoCard.THESE_ARE_YOUR_MINIONS, minions);
				}
				if (!bluffs.isEmpty()) {
					alsoAsCard(demon, InfoCard.NOT_IN_PLAY, bluffs);
				}
			}
			session.nightHelper.given(NightStep.Kind.DEMON_INFO);
			reply(actor, Line.Kind.FEEDBACK, "Demon info sent.");
		});
	}

	private List<Seat> seatsOfType(CharacterType type) {
		return session.game.seats().stream().filter(s -> s.hasRole() && s.trueRole().type() == type).toList();
	}

	/**
	 * Something the game has just told a player in words, put before them as a night card as well: it opens on their
	 * screen and is kept with tonight's cards. (It isn't told a second time, and doesn't count as waking them: nobody
	 * has to put them to sleep again.)
	 */
	private void alsoAsCard(Seat seat, InfoCard card, List<Shown> shown) {
		session.nightHelper.keep(seat, card.id(), card.title(), shown);
		String detail = shown.stream().map(Shown::label).collect(Collectors.joining(", "));
		playerUuid(seat).ifPresent(id -> {
			messenger.card(id, card.title(), detail);
			messenger.open(id, "cards", -1);
		});
	}

	// --------------------------------------------------- waking

	/** Wakes a player: they see that they're awake; waking a dead player is a warning to override. */
	public void wake(Actor actor, int seatId) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seat(seatId);
			List<String> warnings = new ArrayList<>(session.runner.wakeWarnings(seat.id()));
			if (!game.phase().isNight()) {
				warnings.add("It is not night.");
			}
			if (session.nightHelper.isAwake(seat.id())) {
				warnings.add(seat.name() + " is already awake.");
			}
			RuleWarning.check(warnings, override);
			session.nightHelper.wake(seat.id());
			putBefore(seat, () -> playerUuid(seat).ifPresent(id ->
				messenger.send(id, Line.card("Wake up", "The Storyteller is waking you."))));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is awake.");
		});
	}

	public void sleep(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			session.nightHelper.sleep(seat.id());
			putBefore(seat, () -> playerUuid(seat).ifPresent(id -> messenger.send(id, Line.card("Close your eyes", ""))));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " goes back to sleep.");
		});
	}

	/** Reads what was put on a card, in the order it was put there. */
	private List<Shown> shown(List<Action.CardItem> items) {
		return items.stream().map(this::piece).flatMap(Optional::stream).toList();
	}

	/** One thing put on a card; nothing for a blank word. A screen can't put the Grimoire itself there: that is a word too. */
	private Optional<Shown> piece(Action.CardItem item) {
		return switch (item.pieceKind()) {
			case PLAYER -> {
				try {
					yield Optional.of(Snapshots.playerPiece(seat(Integer.parseInt(item.value()))));
				} catch (NumberFormatException e) {
					throw new GameRuleException("A player on a card is given by seat number.");
				}
			}
			case CHARACTER -> {
				RoleDefinition role = character(item.value());
				yield Optional.of(Snapshots.characterPiece(role.id(), role.name()));
			}
			case WORD, GRIMOIRE -> {
				String word = item.value().strip();
				yield word.isEmpty() ? Optional.empty() : Optional.of(Snapshots.wordPiece(word));
			}
		};
	}

	/**
	 * Shows a woken player a card with what the Storyteller put on it, in that order. The player's game opens it; it
	 * stays with them for the night (see {@link #replyToCard}), and is kept in their notes.
	 */
	public void showCard(Actor actor, int seatId, String cardId, List<Action.CardItem> items) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			InfoCard card = InfoCard.byId(cardId).orElseThrow(() -> new GameRuleException("Unknown card \"" + cardId
				+ "\". Cards: " + Arrays.stream(InfoCard.values()).map(InfoCard::id).collect(Collectors.joining(", ")) + "."));
			List<Shown> shown = shown(items);
			deliverCard(seat, card, shown);
			session.nightHelper.cardShown(seat, card);
			// A card that says who they are is how a player learns of a change the Storyteller made quietly: from now on
			// their own screen shows what the card said.
			if (card == InfoCard.YOU_ARE || card == InfoCard.YOUR_ALIGNMENT) {
				List<String> characters = shown.stream().filter(s -> s.kind() == PieceKind.CHARACTER).map(Shown::value).toList();
				String words = shown.stream().filter(s -> s.kind() == PieceKind.WORD).map(Shown::label).collect(Collectors.joining(" "));
				putBefore(seat, () -> {
					// (Not whoever babysits Lil' Monsta tonight: they are shown its token, and keep their own character.)
					if (card == InfoCard.YOU_ARE && characters.size() == 1 && !session.game.isNobodys(characters.getFirst())) {
						session.nightHelper.tellCharacter(seat, character(characters.getFirst()));
					}
					alignmentIn(words).ifPresent(team -> session.game.tellAlignment(seat.id(), team));
				});
			}
		});
	}

	/** Puts a card before a player: it wakes them, opens on their screen, and is kept with tonight's cards and in their notes. */
	private void deliverCard(Seat seat, InfoCard card, List<Shown> shown) {
		List<String> parts = new ArrayList<>(shown.stream().map(Shown::label).toList());
		String title = card == InfoCard.CUSTOM ? (parts.isEmpty() ? "" : parts.removeFirst()) : card.title();
		if (title.isBlank()) {
			throw new GameRuleException("A custom card needs some text.");
		}
		String detail = String.join(", ", parts);
		// Showing someone a card wakes them, if they weren't awake already.
		session.nightHelper.wake(seat.id());
		putBefore(seat, () -> {
			session.game.sendPrivate(seat.id(), title + (detail.isEmpty() ? "" : ": " + detail));
			session.nightHelper.keep(seat, card == InfoCard.CUSTOM ? "" : card.id(), card == InfoCard.CUSTOM ? "" : card.title(), shown);
			// (The words are in their chat already: the card is only put on their screen.)
			playerUuid(seat).ifPresent(id -> {
				messenger.card(id, title, detail);
				messenger.open(id, "cards", -1);
			});
		});
	}

	/**
	 * A player answers the Storyteller's card: a nod, yes or no, a player, a character, a number, a few words. The
	 * Storyteller is told at once, and it is kept with tonight's cards.
	 */
	public void replyToCard(Actor actor, List<Action.CardItem> items) {
		run(actor, () -> {
			Seat seat = requireSeat(actor);
			if (session.nightHelper.cards(seat.id()).isEmpty()) {
				throw new GameRuleException("The Storyteller hasn't shown you a card tonight.");
			}
			List<Shown> shown = shown(items);
			if (shown.isEmpty()) {
				throw new GameRuleException("Pick something to answer with.");
			}
			if (shown.size() > 12) {
				throw new GameRuleException("That answer is too long.");
			}
			String text = shown.stream().map(Shown::label).collect(Collectors.joining(", "));
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "✉ " + seat.name() + " answers: " + text)
				.button("[Card]", CMD + " st card " + seat.id(), "Open their night card").button("[TP]", CMD + " st tp " + seat.id(), "Go to them"));
			stage.sound(session.storyteller, Stage.Sound.PING);
			reply(actor, Line.Kind.FEEDBACK, "Sent to the Storyteller: " + text);
			// (Kept with what they were told tonight: the card asked, and this is what they said.)
			session.game.note(seat.id(), "You answered: " + text);
			// Kept with tonight's cards; the players their ability asks for, answered while the night helper is on them, are
			// worked out at once.
			session.nightHelper.answered(seat, shown);
		});
	}

	/** "Good" or "Evil" among the words the Storyteller put on a card, if either is there. */
	private static Optional<Team> alignmentIn(String text) {
		for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
			if (word.equals("good")) {
				return Optional.of(Team.GOOD);
			}
			if (word.equals("evil")) {
				return Optional.of(Team.EVIL);
			}
		}
		return Optional.empty();
	}

	/**
	 * Tells a player who they really are now, in one go: a "You are" card with their true character and alignment.
	 * For after a change the Storyteller made quietly.
	 */
	public void tellWhoTheyAre(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			tellWho(seat(seatId));
		});
	}

	private void tellWho(Seat seat) {
		if (!seat.hasRole()) {
			throw new GameRuleException(seat.name() + " has no character yet.");
		}
		RoleDefinition character = seat.trueRole();
		Team team = session.game.sideToTell(seat);
		String detail = character.name() + ", " + team.displayName();
		boolean night = session.game.phase().isNight();
		putBefore(seat, () -> {
			session.nightHelper.tellCharacter(seat, character);
			session.game.tellAlignment(seat.id(), team);
			session.game.sendPrivate(seat.id(), InfoCard.YOU_ARE.title() + ": " + detail);
			if (night) {
				session.nightHelper.keep(seat, InfoCard.YOU_ARE.id(), InfoCard.YOU_ARE.title(), List.of(
					Snapshots.wordPiece(team.displayName()), Snapshots.characterPiece(character.id(), character.name())));
			}
			playerUuid(seat).ifPresent(id -> {
				messenger.card(id, InfoCard.YOU_ARE.title(), detail);
				if (night) {
					// Like any card of the night, it opens on their screen. By day it is a notice only.
					messenger.open(id, "cards", -1);
				}
			});
		});
	}

	/** Opens the night card for a player on the Storyteller's screen (the [Card] button of the night order in chat). */
	public void openCard(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			messenger.open(actor.id(), "card", seat(seatId).id());
		});
	}

	// ------------------------------------------------ the night order, in chat

	/** Prints tonight's night order in the Storyteller's chat again. */
	public void nightOrderToChat(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!session.game.phase().isNight()) {
				throw new GameRuleException("The night order is for the night.");
			}
			sendNightOrder();
		});
	}

	/**
	 * Tonight's night order, in the Storyteller's chat: a line for each step, with buttons to go to that player, to
	 * open their night card, and to tick the step off. Players who won't wake tonight are said to be asleep, and why.
	 */
	private void sendNightOrder() {
		Game game = session.game;
		UUID to = session.storyteller;
		messenger.send(to, Line.of(Line.Kind.HEADER, "Night " + game.night() + ": the night order"));
		for (NightStep step : NightOrder.tonight(game)) {
			Line line;
			switch (step.kind()) {
				case MINION_INFO -> line = Line.of(Line.Kind.STORYTELLER, step.label())
					.button("[Give]", CMD + " st minioninfo", "Tell each Minion who the Demon and the other Minions are");
				case DEMON_INFO -> line = Line.of(Line.Kind.STORYTELLER, step.label())
					.button("[Give]", CMD + " st demoninfo", "Tell the Demon their Minions and three characters not in play");
				case CHARACTER -> {
					AbilityRunner.Wake wake = session.runner.wakeTonight(step);
					String text = (step.seatDead() ? "☠ " : "") + step.label() + (wake.wakes() || wake.why().isEmpty() ? "" : " (" + wake.why() + ")");
					line = Line.of(Line.Kind.STORYTELLER, text);
					if (step.seatId() >= 0) {
						line = line.button("[TP]", CMD + " st tp " + step.seatId(), "Go to them")
							.button("[Card]", CMD + " st card " + step.seatId(), step.reminder().isEmpty() ? "Show them a night card" : step.reminder());
					}
					line = line.button("[Done]", CMD + " st done " + step.key(), "Tick this step off");
				}
				default -> line = Line.of(Line.Kind.STORYTELLER, step.label());
			}
			messenger.send(to, line);
		}
	}

	// ------------------------------------------------ hands, pings and the hotbar items

	/** A player may ping again this long after their last ping. */
	static final int PING_COOLDOWN_TICKS = 100;

	/**
	 * Raises or lowers the actor's hand (the hand item). While a vote is open it is their vote. Otherwise it says they
	 * want to speak: the Storyteller is told, and their seat shows it, until a vote opens or the day ends.
	 */
	public void toggleHand(Actor actor) {
		run(actor, () -> {
			Seat seat = requireSeat(actor);
			Game game = session.game;
			Optional<Nomination> vote = game.currentVote();
			if (vote.isPresent()) {
				boolean raised = vote.get().raisedHands().contains(seat.id());
				game.setHand(seat.id(), !raised);
				game.announce(seat.name() + (raised ? " lowers their hand." : " raises their hand."));
				return;
			}
			if (!session.day.toggleHand(seat.id())) {
				reply(actor, Line.Kind.FEEDBACK, "Your hand is down.");
				return;
			}
			reply(actor, Line.Kind.FEEDBACK, "Your hand is up: the Storyteller can see it.");
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "✋ " + seat.name() + " raised their hand.")
				.button("[TP]", CMD + " st tp " + seat.id(), "Go to them").button("[Lower]", CMD + " st lower " + seat.id(), "Lower their hand"));
			stage.sound(session.storyteller, Stage.Sound.HAND_UP);
		});
	}

	/** The Storyteller lowers a hand that was up to speak. */
	public void lowerHand(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.lowerHand(seat(seatId).id());
		});
	}

	/**
	 * Whispers during a game (Minecraft's {@code /msg}): a player may only whisper to the player on either side of
	 * them, and only while both sit in their seats. The Storyteller may whisper to anyone and be whispered to by
	 * anyone, and people who aren't in the game whisper among themselves as ever.
	 *
	 * @param seated says whether a player is sitting in their seat right now
	 * @return why the whisper is refused, or null if it may go
	 */
	public String whisperRefusal(UUID from, UUID to, Predicate<UUID> seated) {
		if (session == null || session.game.phase() == Phase.SETUP || session.game.publicPhase() == Phase.ENDED) {
			return null;
		}
		if (from.equals(session.storyteller) || to.equals(session.storyteller) || from.equals(to)) {
			return null;
		}
		Optional<Seat> sender = seatOf(from);
		Optional<Seat> target = seatOf(to);
		if (sender.isEmpty() && target.isEmpty()) {
			return null;
		}
		if (sender.isEmpty() || target.isEmpty()) {
			return "During a game of Clocktower, players and people outside the game can't whisper to each other.";
		}
		List<Seat> seats = session.game.seats();
		int n = seats.size();
		int gap = Math.floorMod(seats.indexOf(sender.get()) - seats.indexOf(target.get()), n);
		if (gap != 1 && gap != n - 1) {
			Seat leftOf = seats.get(Math.floorMod(seats.indexOf(sender.get()) - 1, n));
			Seat rightOf = seats.get(Math.floorMod(seats.indexOf(sender.get()) + 1, n));
			return "You can only whisper to the players next to you: " + leftOf.name() + (leftOf == rightOf ? "" : " and " + rightOf.name()) + ".";
		}
		if (!seated.test(from)) {
			return "Sit in your seat to whisper to your neighbour.";
		}
		if (!seated.test(to)) {
			return target.get().name() + " isn't in their seat: you can only whisper while you both sit.";
		}
		return null;
	}

	/**
	 * A player pings another player, or the Storyteller ({@code seatId} null): the one pinged is told that they want to
	 * talk, with a sound. The Storyteller sees every ping.
	 */
	public void ping(Actor actor, Integer seatId) {
		run(actor, () -> {
			Seat from = requireSeat(actor);
			if (ticks - session.lastPing.getOrDefault(actor.id(), -1000L) < PING_COOLDOWN_TICKS) {
				throw new GameRuleException("Wait a moment before you ping again.");
			}
			if (seatId == null) {
				session.lastPing.put(actor.id(), ticks);
				messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, from.name() + " wants to talk to you.")
					.button("[TP]", CMD + " st tp " + from.id(), "Go to them"));
				stage.sound(session.storyteller, Stage.Sound.PING);
				reply(actor, Line.Kind.FEEDBACK, "You pinged the Storyteller.");
				return;
			}
			Seat to = seat(seatId);
			if (to.id() == from.id()) {
				throw new GameRuleException("That's you.");
			}
			UUID id = to.isConnected() ? playerUuid(to).orElse(null) : null;
			if (id == null) {
				throw new GameRuleException(to.name() + " isn't here.");
			}
			session.lastPing.put(actor.id(), ticks);
			messenger.send(id, Line.of(Line.Kind.PRIVATE, from.name() + " wants to talk to you."));
			stage.sound(id, Stage.Sound.PING);
			reply(actor, Line.Kind.FEEDBACK, "You pinged " + to.name() + ".");
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, from.name() + " pinged " + to.name() + "."));
		});
	}

	/**
	 * Someone used one of the hotbar items: "hand" raises or lowers their hand, "grimoire" opens their grimoire and
	 * "ping" the list of players to ping.
	 */
	public void useItem(Actor actor, String item) {
		switch (item) {
			case "hand" -> toggleHand(actor);
			case "grimoire" -> messenger.open(actor.id(), "", -1);
			case "ping" -> {
				if (session != null && seatOf(actor.id()).isPresent()) {
					messenger.open(actor.id(), "ping", -1);
				}
			}
			default -> {
			}
		}
	}

	/** Gives everyone in the game, and its Storyteller, the hotbar items they don't have yet. */
	private void giveItems() {
		if (session == null) {
			return;
		}
		if (session.storytellerOnline) {
			stage.giveItems(session.storyteller, true);
		}
		for (Seat seat : session.game.seats()) {
			if (seat.isConnected()) {
				playerUuid(seat).ifPresent(id -> stage.giveItems(id, false));
			}
		}
	}

	private void takeItems() {
		stage.takeItems(session.storyteller);
		for (Seat seat : session.game.seats()) {
			if (seat.isConnected()) {
				playerUuid(seat).ifPresent(stage::takeItems);
			}
		}
	}

	// ------------------------------------------------ suggestions

	public void applySuggestion(Actor actor, int suggestionId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Suggestion.Effect effect = session.runner.pendingSuggestions().stream().filter(s -> s.id() == suggestionId)
				.map(Suggestion::effect).findFirst().orElse(null);
			if (effect instanceof Suggestion.ShowCard card && InfoCard.byId(card.card()).isPresent()) {
				// What another player's ability tells this one (the Demon, who the Exorcist is): as a night card.
				session.runner.take(suggestionId);
				deliverCard(session.game.seat(card.seatId()), InfoCard.byId(card.card()).get(), session.nightHelper.shown(card.parts()));
				reply(actor, Line.Kind.FEEDBACK, "Done.");
				session.nightHelper.readyStep();
				return;
			}
			if (effect instanceof Suggestion.TellCharacter tell) {
				// After a change an ability made (a Pit-Hag's): the "You are" card, as from their menu.
				session.runner.take(suggestionId);
				tellWho(session.game.seat(tell.seatId()));
				reply(actor, Line.Kind.FEEDBACK, "Done.");
				session.nightHelper.readyStep();
				return;
			}
			Optional<Seat> revived = effect instanceof Suggestion.Revive revive ? session.game.findSeat(revive.seatId()) : Optional.empty();
			boolean wasOver = session.game.result().isPresent();
			Optional<ExecutionResult> executed = session.nightHelper.apply(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Done.");
			if (executed.isPresent()) {
				// An execution an ability called for (a Townsfolk who nominated the Virgin): shown like any other.
				session.day.stopClock();
				play(new Stage.Scene.Executed(seatView(executed.get().seat()), executed.get().died(), executionStyle(null)));
			}
			if (revived.isPresent() && !session.game.phase().isNight()) {
				// Back to life by an ability, by day: shown at their seat, as when the Storyteller revives someone.
				// (In the night, the Professor's: the town learns of it at dawn, and sees it then.)
				play(new Stage.Scene.Revived(seatView(revived.get())));
			}
			if (!wasOver && session.game.result().isPresent()) {
				// A win an ability called for (the Saint's execution, the Mayor's quiet day): the game ends as with any other.
				gameOver();
			}
			session.nightHelper.readyStep();
		});
	}

	public void dismissSuggestion(Actor actor, int suggestionId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.nightHelper.dismiss(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Dismissed.");
		});
	}

	private void suggestionLines(UUID to, Suggestion s) {
		messenger.send(to, Line.of(Line.Kind.STORYTELLER, "Suggested: " + s.text()));
	}

	/** Dawn or dusk. */
	public void next(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Game game = session.game;
			// Dusk would execute them, and they would die: a warning if something says they shouldn't (a Devil's Advocate).
			RuleWarning.check(game.duskWouldExecute().map(seat -> session.runner.executionWarnings(seat.id())).orElse(List.of()), override);
			PhaseChange change = game.advancePhase();
			ExecutionStyle shown = executionStyle(null);
			// The night helper starts each phase afresh (and at dawn, the night's cards and a Grimoire being shown go).
			session.nightHelper.newPhase(change);
			session.day.newPhase(change);
			Stage.Scene scene = switch (change) {
				case PhaseChange.Dawn told -> dawn(told);
				case PhaseChange.Dusk dusk -> {
					if (dusk.nightFell()) {
						session.nightDeaths = List.of();
						session.nightRevivals = List.of();
						session.nightDeathsShown = true;
					}
					Stage.Scene.Executed executed = dusk.executed() == null ? null
						: new Stage.Scene.Executed(seatView(dusk.executed().seat()), dusk.executed().died(), shown);
					yield new Stage.Scene.Dusk(session.town.atHome() ? List.of() : seatViews(), executed);
				}
			};
			if (scene != null) {
				play(scene);
			} else {
				flush();
			}
			if (game.phase().isNight()) {
				sendNightOrder();
			}
			giveItems();
			session.town.phaseChanged();
		});
	}

	public void kill(Actor actor, int seatId) {
		kill(actor, seatId, false);
	}

	/**
	 * The Storyteller puts the shroud on a player. In the night the town doesn't see it: it learns at dawn who died.
	 * {@code quiet} (Shift held) is for putting the grimoire right: the town sees them dead at once, with no show at
	 * dawn and nothing said; only the Storyteller hears of it.
	 */
	public void kill(Actor actor, int seatId, boolean quiet) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seat(seatId);
			game.kill(seat.id(), game.phase().isNight() ? DeathCause.NIGHT_KILL : DeathCause.STORYTELLER, quiet);
		});
	}

	public void revive(Actor actor, int seatId) {
		revive(actor, seatId, false);
	}

	/**
	 * The Storyteller takes the shroud off a player. In the night the town doesn't see it: it learns at dawn who came
	 * back, and sees it then. {@code quiet} (Shift held): no angel, nothing said to the town, alive at once.
	 */
	public void revive(Actor actor, int seatId, boolean quiet) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			session.game.revive(seat.id(), quiet);
			if (!quiet && !session.game.phase().isNight()) {
				play(new Stage.Scene.Revived(seatView(seat)));
			}
		});
	}

	public void execute(Actor actor, int seatId, boolean survives) {
		execute(actor, seatId, survives, null);
	}

	/**
	 * Executes a player. {@code style} picks the animation (see {@link ExecutionStyle});
	 * null uses the server's setting, which is usually "random".
	 */
	public void execute(Actor actor, int seatId, boolean survives, String style) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			if (style != null && !style.isBlank() && ExecutionStyle.byId(style).isEmpty()) {
				throw new GameRuleException("There is no execution style \"" + style + "\". Choose one of: " + String.join(", ", ExecutionStyle.settingValues()) + ".");
			}
			Seat seat = seat(seatId);
			if (!survives) {
				// Something says they shouldn't die of it (a Devil's Advocate, a Sailor): a warning, and theirs to decide.
				RuleWarning.check(session.runner.executionWarnings(seat.id()), override);
			}
			ExecutionResult executed = session.game.execute(seat.id(), !survives, override);
			play(new Stage.Scene.Executed(seatView(seat), executed.died(), executionStyle(style)));
		});
	}

	// ======================================================= deaths in the night

	/**
	 * Dawn: whoever died in the night is shown dying at their seat, and whoever came back to life is shown coming
	 * back, if the settings say so and everyone is in the circle; if they're at home, it waits for the town square.
	 * Otherwise the Storyteller shows it with a button.
	 *
	 * @return last night, to be shown now; null when it isn't
	 */
	private Stage.Scene.LastNight dawn(PhaseChange.Dawn told) {
		session.nightDeaths = session.game.seats().stream().filter(told.died()::contains).map(Seat::id).toList();
		session.nightRevivals = told.returned().stream().map(Seat::id).toList();
		session.nightDeathsShown = session.nightDeaths.isEmpty() && session.nightRevivals.isEmpty();
		if (!session.nightDeathsShown && settings.nightDeaths().automatic() && !session.town.atHome()) {
			return lastNight(true);
		}
		return null;
	}

	/**
	 * Last night's deaths, each in a style of its own, and then whoever came back to life, for the town to see: after a
	 * pause (dawn has just broken, or the town is back in the square), or at once. From now they count as shown.
	 */
	private Stage.Scene.LastNight lastNight(boolean afterAPause) {
		List<Stage.Died> deaths = session.nightDeaths.stream().map(session.game::findSeat).flatMap(Optional::stream)
			.filter(seat -> !seat.isAlive())
			.map(seat -> new Stage.Died(seatView(seat), NightDeathStyle.choose(settings.nightDeaths().style(), random))).toList();
		List<Stage.SeatView> revivals = session.nightRevivals.stream().map(session.game::findSeat).flatMap(Optional::stream)
			.filter(Seat::isAlive).map(this::seatView).toList();
		session.nightDeathsShown = true;
		return new Stage.Scene.LastNight(deaths, revivals, afterAPause);
	}

	/** The Storyteller shows last night's deaths, and who came back to life (again). */
	public void showNightDeaths(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (session.game.phase() != Phase.DAY || session.nightDeaths.isEmpty() && session.nightRevivals.isEmpty()) {
				throw new GameRuleException("Nobody died last night.");
			}
			reply(actor, Line.Kind.FEEDBACK, session.nightDeaths.isEmpty() ? "Showing who came back to life." : "Showing last night's deaths.");
			play(lastNight(false));
		});
	}

	/** The style asked for, or the one in the settings ("random" picks one each time). */
	private ExecutionStyle executionStyle(String asked) {
		return ExecutionStyle.choose(asked != null && !asked.isBlank() ? asked : settings.executionStyle(), random);
	}

	public void closeVote(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.closeVote();
		});
	}

	public void cancelVote(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.cancelVote();
		});
	}

	// ======================================================= the day

	/** The Storyteller ends the discussion early. */
	public void startNominations(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.startNominations();
			onceSeen(() -> soundToEveryone(Stage.Sound.NOMINATIONS_OPEN));
			everyoneToTheSquare();
		});
	}

	/** Everyone takes their seat, out of the houses and out of their voice groups. */
	private void everyoneToTheSquare() {
		stage.seatEveryone(seatViews());
		session.town.toTownSquare(session.storyteller);
	}

	/** Sets how long is left of this part of the day (0 = no time limit). */
	public void setDayTimer(Actor actor, int seconds) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.setTimer(seconds);
		});
	}

	/** Plays what the day did in a tick: the timer's bells, the seating for nominations, the clock's sounds. */
	private void playDay(List<Day.Event> events) {
		for (Day.Event event : events) {
			switch (event) {
				case Day.Event.TenSecondsLeft t -> soundToEveryone(Stage.Sound.TIMER_WARNING);
				case Day.Event.TimeUp up -> {
					soundToEveryone(Stage.Sound.TIME_UP);
					if (up.nominationsOpen()) {
						soundToEveryone(Stage.Sound.NOMINATIONS_OPEN);
						everyoneToTheSquare();
					}
					flush();
				}
				case Day.Event.Second second -> {
					if (session.day.nominationsOpen() && !session.town.atHome()) {
						stage.keepSeated(seatViews());
					}
					showStage();
				}
				case Day.Event.Countdown c -> soundToEveryone(Stage.Sound.COUNTDOWN);
				case Day.Event.HandMoves m -> {
					if (m.index() == 0) {
						soundToEveryone(Stage.Sound.COUNTDOWN_GO);
					}
				}
				case Day.Event.Locked l -> soundToEveryone(l.counted() ? Stage.Sound.VOTE_COUNTED : Stage.Sound.VOTE_NOT_COUNTED);
				case Day.Event.Counted c -> soundToEveryone(Stage.Sound.CLOCK_DONE);
				case Day.Event.Stopped s -> {
				}
			}
		}
		if (events.stream().anyMatch(Day.Event.Clock.class::isInstance)) {
			flush();
		}
	}

	/** Starts the voting clock: a countdown, then the hand goes round from the player after the nominee. */
	public void startClock(Actor actor) {
		startClock(actor, false);
	}

	/** The Storyteller marks a player for execution, or (seat null) clears the mark. */
	public void mark(Actor actor, Integer seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.markForExecution(seatId);
		});
	}

	/**
	 * Starts the voting clock: after a countdown (the seconds in the settings), or at once ({@code now}).
	 */
	public void startClock(Actor actor, boolean now) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.day.startClock(!now);
			everyoneToTheSquare();
		});
	}

	/**
	 * Called once per server tick (20 times a second): moves the voting clock and
	 * runs the stage's animations.
	 */
	public void tick() {
		try {
			ticks++;
			stage.tick();
			Session s = session;
			if (s != null && townSeesMore()) {
				flush();
			}
			if (stage.audienceChanged()) {
				// A show has begun or ended for someone: their computer is told, for the show's lens, and whatever waited
				// for its end is put before them.
				if (s != null) {
					doWhatWaited();
				}
				pushStates();
			}
			if (s == null) {
				return;
			}
			List<Integer> turned = stage.tokensTurned();
			if (!turned.isEmpty()) {
				// A token turns over: in everyone's grimoire as over its seat.
				turned.forEach(id -> {
					if (s.revealing.remove(id)) {
						s.revealedSeats.add(id);
					}
				});
				pushStates();
			}
			s.sky.tick(audienceIds(s));
			playDay(s.day.tick());
			if (s.town.tick(s.storytellerOnline ? s.storyteller : null)) {
				// Who is inside what is marked on the Storyteller's grimoire: it is told as someone walks in or out.
				pushStates();
			}
		} catch (RuntimeException e) {
			if (session != null) {
				session.day.stopClock();
				messenger.send(session.storyteller, Line.of(Line.Kind.ERROR, "The voting clock stopped: " + e.getMessage()));
			}
			errorLog.accept("Clocktower voting clock failed", e);
		}
	}

	/** Moves the circle to this spot, and saves it. */
	public void setCircle(Actor actor, String dimension, double x, double y, double z) {
		run(actor, () -> placeCircle(actor, Optional.of(new Players.Location(dimension, x, y, z))));
	}

	/** Moves the circle to {@code where} (empty when nobody can tell where the actor stands), and saves it. */
	private void placeCircle(Actor actor, Optional<Players.Location> where) {
		if (!actor.canHost()) {
			throw new GameRuleException("You don't have permission to place the circle (clocktower:storyteller).");
		}
		if (session != null && phaseFor(actor) != Phase.ENDED) {
			requireStoryteller(actor);
		}
		Players.Location at = where.orElseThrow(() -> new GameRuleException("Couldn't tell where you are standing."));
		applySettings(settings.withCircle(settings.circle().at(at.dimension(), Math.floor(at.x()) + 0.5, Math.floor(at.y()), Math.floor(at.z()) + 0.5)));
		reply(actor, Line.Kind.FEEDBACK, "The circle is centred here (radius "
			+ CircleStage.num(settings.circle().radiusFor(session == null ? 8 : session.game.seats().size())) + ").");
		if (session != null) {
			flush();
			if (!session.town.atHome()) {
				stage.seatEveryone(seatViews());
			}
		}
	}

	/**
	 * Changes settings from the grimoire's settings screen, and saves them to settings.json. They apply at once: a clock
	 * that is counting takes the new speed from the hand's next move. During a game only its Storyteller may change them.
	 */
	public void updateSettings(Actor actor, SettingsChange changes) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to change Clocktower's settings (clocktower:storyteller).");
			}
			if (session != null && phaseFor(actor) != Phase.ENDED && !isStoryteller(actor)) {
				throw new GameRuleException("Only the Storyteller (" + session.storytellerName + ") can change the settings during a game.");
			}
			List<String> problems = new ArrayList<>();
			Settings updated = settings.with(changes, problems);
			if (!problems.isEmpty()) {
				throw new GameRuleException("Nothing was changed. " + String.join(" ", problems).replace(Settings.FILE_NAME + ": ", ""));
			}
			settings = updated;
			try {
				saveSettings();
			} catch (IOException e) {
				throw new GameRuleException("The settings changed, but settings.json couldn't be saved: " + e.getMessage());
			}
			stage.settingsChanged(settings);
			lastView = null;
			if (session != null) {
				session.day.settingsChanged();
			}
			reply(actor, Line.Kind.FEEDBACK, "Settings saved.");
		});
	}

	/** Uses new settings: saves them and rebuilds what the world shows. */
	private void applySettings(Settings updated) {
		settings = updated;
		try {
			saveSettings();
		} catch (IOException e) {
			throw new GameRuleException("The change was made, but it couldn't be saved: " + e.getMessage());
		}
		stage.settingsChanged(settings);
		lastView = null;
	}

	/** Where the actor stands, once the circle is built: {@code what} is to be put there, so it has to be in the circle's dimension. */
	private Players.Location standingAt(Actor actor, String what) {
		Players.Location at = players.locationOf(actor.id())
			.orElseThrow(() -> new GameRuleException("Couldn't tell where you are standing."));
		if (!settings.circle().placed()) {
			throw new GameRuleException("Build the circle first (stand in the town square and press \"Build circle here\").");
		}
		if (!at.dimension().equals(settings.circle().dimension())) {
			throw new GameRuleException(what + " must be in the same dimension as the circle (" + settings.circle().dimension() + ").");
		}
		return at;
	}

	/** Where the actor stands, as a home spot: it keeps the way they look, for whoever is sent there. */
	private Settings.Pos homeHere(Actor actor) {
		Players.Location at = standingAt(actor, "A home");
		return at.blockMiddle().facing(at.yaw());
	}

	/** Where seats and homes are numbered: the seat's position in the circle. */
	private int seatIndex(Seat seat) {
		return session.game.seats().indexOf(seat);
	}

	/**
	 * The Town screen's buttons: seat N's own place, its player's home spot, or that home's door, set where the
	 * Storyteller stands (a door: in the doorway, looking into the house) or cleared. By the seat's number in the
	 * circle (from 0), so a town can be laid out before anyone sits down. They are kept with the world.
	 */
	public void setTownSpot(Actor actor, String what, int index, boolean clear) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (index < 0 || index >= Settings.MAX_PLACES) {
				throw new GameRuleException("There are seats 1 to " + Settings.MAX_PLACES + ".");
			}
			String seat = "Seat " + (index + 1);
			switch (what) {
				case "seat" -> {
					applySettings(settings.withCircle(settings.circle().withSeat(index, clear ? null : standingAt(actor, "A seat").blockMiddle())));
					reply(actor, Line.Kind.FEEDBACK, clear ? seat + " is on the circle again." : seat + " is here now.");
					flush();
					if (!session.town.atHome()) {
						everyoneToTheSquare();
					}
				}
				case "home" -> {
					applySettings(settings.withCircle(settings.circle().withHome(index, clear ? null : homeHere(actor))));
					reply(actor, Line.Kind.FEEDBACK, clear ? seat + " has no home spot now."
						: seat + "'s home spot is here: its player is sent here, looking the way you look now.");
				}
				case "door" -> {
					Settings.Door door = clear ? null : Doors.doorway(players, standingAt(actor, "A door"));
					applySettings(settings.withTown(settings.town().withDoor(index, door)));
					reply(actor, Line.Kind.FEEDBACK, clear ? seat + "'s home has no door now."
						: seat + "'s door is here" + wide(door) + "; the home is to the " + door.inside()
							+ ". Whoever walks in at night is in its private voice group.");
				}
				default -> throw new GameRuleException("Unknown: " + what);
			}
		});
	}

	/** Every seat goes back on the circle around the town square. */
	public void autoSeats(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			applySettings(settings.withCircle(settings.circle().withoutCustomSeats()));
			reply(actor, Line.Kind.FEEDBACK, "Every seat is on the circle again.");
			flush();
			everyoneToTheSquare();
		});
	}

	/** Sends every player to their home (they aren't kept seated until they're seated again). */
	public void everyoneHome(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			List<Seat> seats = session.game.seats();
			List<String> homeless = new ArrayList<>();
			for (int i = 0; i < seats.size(); i++) {
				if (settings.circle().home(i) == null) {
					homeless.add((i + 1) + " (" + seats.get(i).name() + ")");
				}
			}
			if (homeless.size() == seats.size()) {
				throw new GameRuleException("No seat has a home yet. Open the Town screen (3), stand where a seat's home is, and press its Home spot.");
			}
			stage.sendHome(seatViews());
			session.game.announce("Everyone goes home.");
			if (!homeless.isEmpty()) {
				reply(actor, Line.Kind.WARNING, "These seats have no home spot, so their players stayed put: " + String.join(", ", homeless) + ".");
			}
			List<String> silent = session.town.everyoneHome();
			if (voice.available()) {
				reply(actor, Line.Kind.FEEDBACK, session.game.phase().isNight()
					? "Each player is in their own home's voice group." + (silent.isEmpty() ? "" : " Not using voice chat: " + String.join(", ", silent) + ".")
					: "It is day: homes become private voice groups when night falls.");
			}
			if (!session.locatorBarSaid && players.locatorBarOn()) {
				// Minecraft's own bar of dots gives away who walks where, the Storyteller's rounds too. Theirs to turn off.
				session.locatorBarSaid = true;
				messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER,
						"Minecraft's locator bar is on: everyone sees which way the others are, and who you go to. Click to turn it off.")
					.suggests("/gamerule minecraft:locator_bar false", "Puts the command in your chat box"));
			}
		});
	}

	// ======================================================= doors

	/** A doorway of more than one block says so when it is set (a double door was seen): ", 2 wide". */
	private static String wide(Settings.Door door) {
		return door.width() > 1 ? ", " + door.width() + " wide" : "";
	}

	/** A public place (a graveyard, a church...): its door is where the Storyteller stands, looking in. */
	public void addPlace(Actor actor, String placeName) {
		run(actor, () -> {
			requireStoryteller(actor);
			String name = placeName == null ? "" : placeName.strip();
			if (name.isEmpty() || name.length() > Settings.MAX_PLACE_NAME) {
				throw new GameRuleException("A place needs a name of up to " + Settings.MAX_PLACE_NAME + " letters.");
			}
			boolean known = settings.town().place(name).isPresent();
			if (!known && settings.town().places().size() >= Settings.MAX_NAMED_PLACES) {
				throw new GameRuleException("There are " + Settings.MAX_NAMED_PLACES + " places already; remove one first.");
			}
			Settings.Door door = Doors.doorway(players, standingAt(actor, "A place's door"));
			applySettings(settings.withTown(settings.town().withPlace(new Settings.Place(name, door))));
			reply(actor, Line.Kind.FEEDBACK, (known ? name + "'s door is here now" : name + " is added: its door is here") + wide(door)
				+ ", and it is to the " + door.inside() + ". By day, whoever walks in is in its private voice group.");
		});
	}

	public void removePlace(Actor actor, String placeName) {
		run(actor, () -> {
			requireStoryteller(actor);
			Settings.Place place = settings.town().place(placeName)
				.orElseThrow(() -> new GameRuleException("There is no place called \"" + placeName + "\"."));
			applySettings(settings.withTown(settings.town().withoutPlace(place.name())));
			session.town.placeRemoved(place);
			reply(actor, Line.Kind.FEEDBACK, place.name() + " is removed.");
		});
	}

	/** Marks every door in the world for a few seconds, so the Storyteller can check them. */
	public void showDoors(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			Settings.Town town = settings.town();
			List<Seat> seats = session.game.seats();
			int shown = 0;
			for (int i = 0; i < town.doors().size(); i++) {
				if (town.door(i) != null) {
					// Every door of the world, also of a seat nobody sits in yet.
					stage.showDoor(settings.circle().dimension(), town.door(i), "Seat " + (i + 1) + "'s door");
					shown++;
				}
			}
			for (Settings.Place place : town.places()) {
				stage.showDoor(settings.circle().dimension(), place.door(), place.name());
				shown++;
			}
			if (shown == 0) {
				throw new GameRuleException("No doors are set yet. Stand in a doorway, look inside, open the Town screen and press Door for that seat.");
			}
			reply(actor, Line.Kind.FEEDBACK, shown + " door" + (shown == 1 ? " is" : "s are") + " marked for ten seconds: the name is over the doorway, \"inside\" on the side that is in.");
		});
	}

	// ======================================================= voice chat

	/** The Storyteller joins the voice group a player is in, to listen in on their home. */
	public void joinVoiceGroupOf(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			reply(actor, Line.Kind.FEEDBACK, session.town.joinGroupOf(actor.id(), seat(seatId)));
		});
	}

	/** The Storyteller leaves whatever voice group they are in. */
	public void leaveVoiceGroup(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			reply(actor, Line.Kind.FEEDBACK, session.town.leaveGroup(actor.id()));
		});
	}

	/** The Storyteller lets one player into another's voice group (two players talking at night, say). */
	public void bringIntoVoiceGroup(Actor actor, int guestId, int hostId) {
		run(actor, () -> {
			requireStoryteller(actor);
			reply(actor, Line.Kind.FEEDBACK, session.town.bringInto(seat(guestId), seat(hostId)));
		});
	}

	/**
	 * Voice chat says a player joined a group (or left one: {@code group} null). Whoever follows them goes with
	 * them. Called by the voice chat glue on the server thread.
	 */
	public void voiceGroupChanged(UUID player, UUID group) {
		if (session != null) {
			session.town.voiceGroupChanged(player, group);
		}
	}

	/** What the game has this person inside of right now (a home, a place), if anything. */
	public Optional<String> insideOf(UUID person) {
		return session == null ? Optional.empty() : session.town.insideOf(person);
	}

	// ======================================================= visiting a player

	/**
	 * The Storyteller teleports to a player, to wake them or talk to them: to where they are if they're online,
	 * otherwise to their home, otherwise to their seat.
	 */
	public void teleportTo(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			reply(actor, Line.Kind.FEEDBACK, session.town.visit(actor.id(), seat, seatView(seat)));
		});
	}

	// ======================================================= ghost votes

	/** The Storyteller marks a dead player's ghost vote spent: a vote token goes on their shroud. */
	public void takeGhostVote(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.takeGhostVote(seatId);
		});
	}

	/** The Storyteller gives a dead player back their ghost vote. */
	public void giveGhostVote(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.giveGhostVote(seatId);
		});
	}

	// ======================================================= the circle

	/** Moves the circle to where the actor is standing. */
	public void setCircleHere(Actor actor) {
		run(actor, () -> placeCircle(actor, players.locationOf(actor.id())));
	}

	/** Puts every player back on their cushion. */
	public void seatEveryone(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!settings.circle().placed()) {
				throw new GameRuleException("Place the circle first: stand in the middle and press \"Build circle here\".");
			}
			session.town.toTownSquare(session.storyteller);
			// Deaths that happened while everyone was at home are shown now everyone is back.
			boolean unseen = !session.nightDeathsShown && settings.nightDeaths().automatic() && session.game.phase() == Phase.DAY;
			play(new Stage.Scene.BackInTheSquare(seatViews(), unseen ? lastNight(true) : null));
		});
	}

	// ======================================================= reminder tokens

	/**
	 * Places a reminder token by a player; it does what its words say. {@code source} is the character the token
	 * belongs to (its picture comes from that character), or null/empty for a custom token (any text).
	 */
	public void addToken(Actor actor, int seatId, String label, String source) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seat(seatId);
			String sourceId = source == null || source.isBlank() ? "" : character(source).id();
			String words = requireText(label);
			Team before = seat.team();
			ReminderToken token = session.game.placeReminder(sourceId, words, seat.id(), TokenWords.effect(words, sourceId));
			reply(actor, Line.Kind.FEEDBACK, "Token " + token.id() + " \"" + token.label() + "\" placed on " + seat.name() + "."
				+ (seat.team() == before ? "" : " They are " + seat.team().displayName() + " now, and haven't been told."));
		});
	}

	public void removeToken(Actor actor, int tokenId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.removeReminder(tokenId);
			reply(actor, Line.Kind.FEEDBACK, "Token " + tokenId + " removed.");
		});
	}

	public void moveToken(Actor actor, int tokenId, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.moveReminder(tokenId, seatId);
		});
	}

	/** Makes a token public (every player sees it in their grimoire) or private again. */
	public void setTokenPublic(Actor actor, int tokenId, boolean isPublic) {
		run(actor, () -> {
			requireStoryteller(actor);
			ReminderToken token = session.game.setReminderPublic(tokenId, isPublic);
			reply(actor, Line.Kind.FEEDBACK, "\"" + token.label() + "\" is now " + (isPublic ? "public." : "private."));
		});
	}

	// ======================================================= the end of the game

	public void confirmWin(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.confirmWin();
			gameOver();
		});
	}

	public void dismissWin(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.dismissWin();
		});
	}

	public void declareWinner(Actor actor, String team, String reason) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.declareWinner(team(team), reason);
			gameOver();
		});
	}

	/**
	 * The game is over, and the grimoire is about to be opened, as in the app: everyone becomes a spectator with a
	 * stand-in in their seat, and a token lies face down over every seat. Who won isn't shown yet, nor anybody's
	 * character: the Storyteller shows the result when they choose ({@link #showResult}), and each player with a click
	 * ({@link #reveal}) or all the rest at once ({@link #revealAll}).
	 *
	 * <p>The Storyteller's grimoire turns to the reveal now. The town learns that the game is over as its end begins on
	 * the stage, which may still be showing them an execution ({@link #townSeesMore}).
	 */
	private void gameOver() {
		stage.revealBegins(session.game.seats().stream().filter(Seat::hasRole).map(this::seatView).toList(), audienceIds(session));
		flush();
		messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER,
			"Reveal the game result and each player by clicking on their token in your grimoire. \"Remaining players\" shows all"
				+ " the rest. Until you have shown anything, \"Cancel\" takes the ending back."));
	}

	/**
	 * The Storyteller takes the ending back, as the app's Cancel does: only until they have clicked anything of it to
	 * be shown (who won, or anyone's character). The game goes on from the phase it was in, and everyone sits down again
	 * if the town had seen it begin.
	 */
	public void cancelReveal(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			if (!session.revealedSeats.isEmpty() || !session.revealing.isEmpty() || session.game.resultAnnounced()) {
				throw new GameRuleException("You have already chosen to show part of the ending: it can't be taken back. Close the game when you are done.");
			}
			boolean seen = session.game.publicPhase() == Phase.ENDED;
			session.game.cancelEnding();
			if (seen) {
				// Everything of the ending goes from the square, everyone gets their game mode back, and the circle is laid
				// again. Whoever took a seat meanwhile gets the game's items now.
				session.town.toTownSquare(session.storyteller);
				giveItems();
			}
			play(new Stage.Scene.EndingTakenBack(seatViews()));
			reply(actor, Line.Kind.FEEDBACK, "The ending is taken back: the game goes on (" + phaseText(actor) + ").");
		});
	}

	/**
	 * After the game: shows everyone who won, in the square and across their screens. The chat and their grimoires say it
	 * when it is shown there ({@link #townSeesMore}), the Storyteller's own at once.
	 */
	public void showResult(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			if (!session.game.announceResult()) {
				throw new GameRuleException("You have already chosen to show who won.");
			}
			GameResult result = session.game.result().orElseThrow();
			stage.gameOver(result.winner() == Team.GOOD, audienceIds(session));
		});
	}

	/** After the game: shows everyone a player's character (the Storyteller clicked them in the grimoire). */
	public void reveal(Actor actor, int seatId) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			Seat seat = seat(seatId);
			if (!unrevealed(seat)) {
				throw new GameRuleException(seat.name() + "'s character has been shown already.");
			}
			revealSeats(List.of(seat));
		});
	}

	/** After the game: shows everyone every character that hasn't been shown yet, one after another round the circle. */
	public void revealAll(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			List<Seat> rest = session.game.seats().stream().filter(this::unrevealed).toList();
			if (rest.isEmpty()) {
				throw new GameRuleException("Every character has been shown already.");
			}
			revealSeats(rest);
		});
	}

	private void requireEnded() {
		if (session.game.phase() != Phase.ENDED) {
			throw new GameRuleException("Characters are revealed when the game is over. (Declare a winner first.)");
		}
	}

	/**
	 * For the Storyteller of a game that is closed: how many players' characters were never shown to everyone, as the
	 * end of a line, or nothing.
	 */
	private String untold(Game game) {
		long hidden = game.seats().stream().filter(this::unrevealed).count();
		if (hidden == 0) {
			return "";
		}
		if (game.phase() != Phase.ENDED) {
			// Closed without a winner: there was no reveal to make.
			return " Nobody's character was shown: to reveal them, use \"Reveal Grimoire\", then click their tokens.";
		}
		return " The players were not shown " + (hidden == 1 ? "one player's character" : hidden + " players' characters") + ".";
	}

	/** Whether a seat's character is still to be shown after the game: it has one, and it hasn't been shown, nor is being. */
	private boolean unrevealed(Seat seat) {
		return seat.hasRole() && !session.revealedSeats.contains(seat.id()) && !session.revealing.contains(seat.id());
	}

	/**
	 * Shows everyone these seats' characters, one after another round the circle: in their grimoires, and with the
	 * show at each seat. Nothing is written in the chat: a reveal is what the Storyteller clicks, there to be seen, not
	 * a list to scroll back through.
	 *
	 * <p>Each token turns over in the grimoires when it does over its seat, when the reveal's light lands there
	 * ({@link Stage#tokensTurned}). So "Remaining players" turns them over one after another, as the app does, not all
	 * at once.
	 */
	private void revealSeats(List<Seat> seats) {
		List<Stage.Reveal> reveals = seats.stream().map(this::revealOf).toList();
		seats.forEach(seat -> session.revealing.add(seat.id()));
		stage.reveal(reveals);
	}

	/** A seat's character as it is shown after the game. */
	private Stage.Reveal revealOf(Seat seat) {
		// A Drunk who believed they were the Chef is shown, and acted out, as the Drunk.
		RoleDefinition acted = session.game.characterOf(seat);
		String held = seat.trueRole().name();
		String shown = acted.id().equals(seat.trueRole().id()) ? held : acted.name() + " (" + held + ")";
		return new Stage.Reveal(seatView(seat), acted.id(), shown, acted.type().name().toLowerCase(Locale.ROOT), seat.team() == Team.GOOD);
	}

	// ================================================== connections

	/** Someone joined the server: one of the game's people is marked connected and caught up; anyone else keeps none of its items. */
	public void playerJoined(UUID playerId, String name) {
		lastState.remove(playerId);
		stage.playerJoined(playerId);
		Actor actor = new Actor(playerId, name, false);
		run(actor, () -> {
			Optional<Seat> seat = seatOf(playerId);
			if (isStoryteller(playerId)) {
				session.storytellerOnline = true;
				session.game.announce("The Storyteller is back.");
				reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of the current game (" + phaseText(actor)
					+ "). Press G to open your grimoire.");
			} else if (seat.isPresent()) {
				Game game = session.game;
				session.town.cameBack(playerId);
				game.setConnected(playerId.toString(), true);
				reply(actor, Line.Kind.FEEDBACK, "Welcome back to the game (" + phaseText(actor) + ").");
				if (seat.get().hasRole()) {
					sendRecap(playerId, game.viewFor(seat.get().id()));
				}
			}
			if ((isStoryteller(playerId) || seat.isPresent()) && session.game.phase() != Phase.SETUP) {
				giveItems();
			} else {
				// What they still hold is from a game that has closed, or gone on without them: it can't be thrown away.
				stage.takeItems(playerId);
			}
		});
	}

	/** A player left the server. The game carries on; their seat and information are kept. */
	public void playerLeft(UUID playerId) {
		Actor actor = new Actor(playerId, "?", false);
		run(actor, () -> {
			watchers.remove(playerId);
			lobby.remove(playerId);
			lastState.remove(playerId);
			iconsSent.remove(playerId);
			if (session == null) {
				return;
			}
			if (playerId.equals(session.storyteller)) {
				session.storytellerOnline = false;
				session.game.announce("The Storyteller has disconnected. The game waits for them, or another host can take over "
					+ "from their grimoire.");
				return;
			}
			session.game.setConnected(playerId.toString(), false);
		});
	}

	// ================================================== what commands and screens ask

	public List<String> seatNames() {
		return session == null ? List.of() : session.game.seats().stream().map(Seat::name).toList();
	}

	public List<String> scriptKeys() {
		return List.copyOf(data.scripts().keySet());
	}

	public boolean isStoryteller(UUID playerId) {
		return session != null && playerId.equals(session.storyteller);
	}

	public Optional<UUID> storyteller() {
		return session == null ? Optional.empty() : Optional.of(session.storyteller);
	}

	// ==================================================== delivery

	/** Delivers every message the game has produced to the people allowed to see it. */
	private void flush() {
		if (session == null) {
			pushStates();
			return;
		}
		townSeesMore();
		deliver();
		doWhatWaited();
		session.runner.drainNewSuggestions().forEach(s -> suggestionLines(session.storyteller, s));
		session.nightHelper.resume();

		pushStates();
		showStage();
	}

	/**
	 * Does this once the town has seen how the day's execution ended, and has been told so: at once, if it is watching
	 * none.
	 */
	private void onceSeen(Runnable then) {
		once(() -> !session.game.townIsWatching(), then);
	}

	/**
	 * Something the Storyteller puts before a player: at once, but in a night that fell with an execution, once the show
	 * of it lets them go. Before its blow it would tell them that night has fallen, and after it, cover the rest.
	 */
	private void putBefore(Seat seat, Runnable put) {
		if (!session.game.phase().isNight()) {
			put.run();
			return;
		}
		once(() -> !session.game.townIsWatching() && !stage.inAShow(seat.id()), () -> {
			if (session.game.phase() != Phase.ENDED && session.game.findSeat(seat.id()).isPresent()) {
				put.run();
			}
		});
	}

	private void once(BooleanSupplier ready, Runnable then) {
		if (ready.getAsBoolean()) {
			then.run();
		} else {
			session.waiting.add(new Waiting(ready, then));
		}
	}

	private void doWhatWaited() {
		List<Waiting> due = session.waiting.stream().filter(one -> one.ready().getAsBoolean()).toList();
		if (!due.isEmpty()) {
			session.waiting.removeAll(due);
			due.forEach(one -> one.then().run());
			deliver();
		}
	}

	/** Sends the game's messages that are due to the people allowed to see them. */
	private void deliver() {
		Game game = session.game;
		for (Message message : game.drainOutbox()) {
			Audience audience = message.audience();
			switch (audience.kind()) {
				case EVERYONE -> audienceIds(session).forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, message.text())));
				case STORYTELLER -> messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, message.text()));
				case PLAYER -> game.findSeat(audience.seatId()).ifPresent(seat -> {
					playerUuid(seat).ifPresent(id -> messenger.send(id, Line.of(Line.Kind.PRIVATE, message.text())));
					messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[to " + seat.name() + "] " + message.text()));
				});
			}
		}
	}

	/**
	 * What the stage has shown by now, the town may know: how an execution ended, and all that waited with it, once that
	 * is seen (or the show is cut); that the game is over once its end has begun, with everyone back from their homes for
	 * it; and who won once that is shown. The stage is asked every tick, and whenever anything is told.
	 *
	 * @return whether there is news for the town: {@link #flush} brings it to them
	 */
	private boolean townSeesMore() {
		Game game = session.game;
		Phase before = game.publicPhase();
		boolean more = game.townWatches(stage.executionUnseen());
		if (!game.townIsWatching()) {
			session.day.changeSeen();
			session.nightHelper.changeSeen();
		}
		more |= game.townHasSeen(stage.endingSeen());
		if (!more || game.publicPhase() == before) {
			return more;
		}
		if (game.publicPhase() == Phase.ENDED) {
			session.town.toTownSquare(session.storyteller);
		} else {
			// Night falls once the day's execution has been seen: in their homes too.
			session.town.phaseChanged();
		}
		return true;
	}

	// ======================================================= stage

	/**
	 * Plays a scene ({@link Stage#play}): the stage has it before the town is told anything of it, and then at once the
	 * town's view, changed or not, which the scene plays with.
	 */
	private void play(Stage.Scene scene) {
		stage.play(scene);
		// Handed over even if it hasn't changed.
		lastView = null;
		flush();
	}

	/** Shows the circle anew, if anything on it changed. */
	private void showStage() {
		Stage.View view = stageView();
		if (!view.equals(lastView)) {
			lastView = view;
			stage.show(view);
		}
	}

	private Stage.SeatView seatView(Seat seat) {
		return seatView(seat, session.game.townView());
	}

	/** A seat for the stage, as the town sees it. */
	private Stage.SeatView seatView(Seat seat, TownView town) {
		Game game = session.game;
		TownView.PublicSeat seen = town.seat(seat.id()).orElseThrow();
		Nomination vote = game.currentVote().orElse(null);
		// A hand is up for the vote, or (when there is none) because they want to speak.
		boolean raised = vote != null ? vote.raisedHands().contains(seat.id()) : session.day.wantsToSpeak(seat.id());
		int counted = session.day.voteNumbers().getOrDefault(seat.id(), 0);
		// Offline players have no body to seat or move, so the stage gets no player for them.
		UUID body = seat.isConnected() ? playerUuid(seat).orElse(null) : null;
		return new Stage.SeatView(seat.id(), body, seat.name(), seen.alive(), seen.hasGhostVote(),
			Objects.equals(town.aboutToDie(), seat.id()), raised, counted);
	}

	private List<Stage.SeatView> seatViews() {
		TownView town = session.game.townView();
		return session.game.seats().stream().map(seat -> seatView(seat, town)).toList();
	}

	private Stage.View stageView() {
		Game game = session.game;
		Stage.ClockView clock = null;
		VoteClock c = session.day.voteClock();
		if (c != null) {
			int counted = game.currentVote().map(v -> (int) v.raisedHands().stream().filter(v::isLocked).count()).orElse(0);
			clock = new Stage.ClockView(c.fromSeat(), c.toSeat(), c.moveTicks() + c.pauseTicks(), c.moveTicks(), c.countdownLeft(), counted,
				game.townView().votesNeeded());
		}
		String centre = switch (game.publicPhase()) {
			case SETUP -> "";
			case FIRST_NIGHT, NIGHT -> "Night " + game.night();
			case DAY -> game.currentVote().map(v -> game.seat(v.nomineeSeatId()).name() + " is nominated").orElse(session.day.text());
			case ENDED -> "Game over";
		};
		Nomination vote = game.currentVote().orElse(null);
		return new Stage.View(seatViews(), clock, centre, vote == null ? -1 : vote.nominatorSeatId(),
			vote == null ? -1 : vote.nomineeSeatId());
	}

	private void soundToEveryone(Stage.Sound sound) {
		if (session != null) {
			audienceIds(session).forEach(id -> stage.sound(id, sound));
		}
	}

	/**
	 * Sends each person the grimoire state they may see, if it changed: the full
	 * grimoire to the Storyteller, each player's own grimoire to them, and the lobby
	 * (is a game running, who runs it) to people outside the game who opened a screen.
	 */
	private void pushStates() {
		Map<UUID, Snapshot> next = new LinkedHashMap<>();
		if (session != null) {
			Map<String, String> scripts = new LinkedHashMap<>();
			data.scripts().forEach((key, script) -> scripts.put(key, script.name()));
			// An empty circle: how many of the last game's players could be seated again, as they sat.
			Integer lastCircle = session.game.phase() == Phase.SETUP && session.game.seats().isEmpty()
				? lastCircleFor(session).size() : null;
			next.put(session.storyteller, Snapshots.storyteller(session, characterPool(), scripts, settings, lastCircle,
				hud(session.storyteller), voice.available()));
			for (Seat seat : session.game.seats()) {
				playerUuid(seat).ifPresent(id -> next.put(id, Snapshots.player(session, seat, session.notesOf(id),
					characterPool(), hud(id), stage.inAShow(seat.id()))));
			}
		}
		Set<UUID> outside = new LinkedHashSet<>(lobby.keySet());
		outside.addAll(lastState.keySet());
		outside.removeAll(next.keySet());
		for (UUID id : outside) {
			next.put(id, Snapshots.lobby(lobby.getOrDefault(id, false), session, watchers.contains(id), settings,
				session == null ? null : session.town.following(id), session == null ? null : hud(id)));
		}
		next.forEach((id, state) -> {
			if (!state.equals(lastState.get(id))) {
				messenger.state(id, state);
				lastState.put(id, state);
			}
		});
	}

	/** The script's characters (or every known one), plus every Fabled and Loric, which can join any game. */
	private List<RoleDefinition> characterPool() {
		if (session == null || session.game.script().isEmpty()) {
			return List.copyOf(data.registry().all());
		}
		List<RoleDefinition> pool = new ArrayList<>(session.game.script().get().characters());
		Set<String> ids = pool.stream().map(RoleDefinition::id).collect(Collectors.toSet());
		data.registry().all().stream()
			.filter(r -> r.type() == CharacterType.FABLED || r.type() == CharacterType.LORIC)
			.filter(r -> !ids.contains(r.id()))
			.forEach(pool::add);
		return pool;
	}

	private Set<UUID> audienceIds(Session s) {
		Set<UUID> ids = new LinkedHashSet<>();
		ids.add(s.storyteller);
		s.game.seats().forEach(seat -> playerUuid(seat).ifPresent(ids::add));
		ids.addAll(watchers);
		return ids;
	}

	private void broadcastOnline(String text) {
		// Only people already involved hear setup chatter; the server at large isn't spammed.
		audienceIds(session).forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, text)));
	}

	private void sendRecap(UUID to, PlayerView view) {
		messenger.send(to, Line.of(Line.Kind.HEADER, "Your character"));
		if (view.character() == null) {
			messenger.send(to, Line.of(Line.Kind.PRIVATE, "You haven't been given a character yet."));
		} else {
			messenger.send(to, Line.of(Line.Kind.PRIVATE, "You are the " + view.character().name()
				+ (view.toldTeam() != null ? " (" + view.toldTeam().displayName() + ")" : "") + ". "
				+ view.character().ability()));
		}
		List<Message> inbox = view.inbox();
		int from = Math.max(0, inbox.size() - 15);
		if (from > 0) {
			messenger.send(to, Line.of(Line.Kind.FEEDBACK, "(" + from + " older notes not shown)"));
		}
		// (Not the line that told them who they are when the game began: that has just been said.)
		String whoTheyAre = view.character() == null ? null : "You are the " + view.character().name() + ".";
		for (Message message : inbox.subList(from, inbox.size())) {
			if (whoTheyAre == null || !message.text().startsWith(whoTheyAre)) {
				messenger.send(to, Line.of(Line.Kind.PRIVATE, dayLabel(message) + message.text()));
			}
		}
	}

	/** A vote has just been opened: the town is told, and then whoever may vote is asked for their hand. */
	private void afterVoteOpened() {
		flush();
		onceSeen(this::askForHands);
	}

	/** Whoever may vote is given the buttons for it in the chat. */
	private void askForHands() {
		Game game = session.game;
		game.currentVote().ifPresent(vote -> {
			String what = vote.kind() == Nomination.Kind.EXILE ? "exile" : "execution";
			for (Seat seat : game.seats()) {
				boolean mayVote = vote.kind() == Nomination.Kind.EXILE || seat.canVoteForExecution();
				if (mayVote) {
					playerUuid(seat).ifPresent(id -> {
						messenger.send(id, Line.of(Line.Kind.PUBLIC, "[Raise your hand]").runs(CMD + " vote yes", "Vote for " + what));
						messenger.send(id, Line.of(Line.Kind.PUBLIC, "[Lower your hand]").runs(CMD + " vote no", "Take your vote back"));
					});
				}
			}

		});
	}

	// ===================================================== helpers

	private Game requireGame() {
		if (session == null) {
			throw new GameRuleException("No game is running.");
		}
		return session.game;
	}

	private void requireStoryteller(Actor actor) {
		requireGame();
		if (!isStoryteller(actor)) {
			throw new GameRuleException("Only the Storyteller (" + session.storytellerName + ") can do that.");
		}
	}

	private boolean isStoryteller(Actor actor) {
		return isStoryteller(actor.id());
	}

	private Seat requireSeat(Actor actor) {
		requireGame();
		return seatOf(actor.id()).orElseThrow(() -> new GameRuleException("You aren't playing in this game."));
	}

	private Optional<Seat> seatOf(UUID playerId) {
		return session == null ? Optional.empty() : session.game.seatOfPlayer(playerId.toString());
	}

	static Optional<UUID> playerUuid(Seat seat) {
		try {
			return Optional.of(UUID.fromString(seat.playerId()));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	/** A seat by its id. */
	private Seat seat(int seatId) {
		return requireGame().seat(seatId);
	}

	/** A character by id or name, preferring the game's script. */
	private RoleDefinition character(String text) {
		String wanted = CharacterIds.normalize(text);
		List<RoleDefinition> pool = new ArrayList<>();
		if (session != null) {
			session.game.script().ifPresent(s -> pool.addAll(s.characters()));
		}
		pool.addAll(data.registry().all());
		return pool.stream()
			.filter(r -> r.id().equals(wanted) || CharacterIds.normalize(r.name()).equals(wanted))
			.findFirst()
			.orElseThrow(() -> new GameRuleException("Unknown character \"" + text + "\"."));
	}

	private static Team team(String text) {
		return switch (text == null ? "" : text.toLowerCase(Locale.ROOT)) {
			case "good" -> Team.GOOD;
			case "evil" -> Team.EVIL;
			default -> throw new GameRuleException("A team must be \"good\" or \"evil\", not \"" + text + "\".");
		};
	}

	private static String requireText(String text) {
		if (text == null || text.isBlank()) {
			throw new GameRuleException("Some text is needed.");
		}
		return text.strip();
	}

	private GameRuleException unknownScript(String key) {
		return new GameRuleException("There is no script called \"" + key + "\". Available: " + String.join(", ", data.scripts().keySet()) + ".");
	}

	/** The phase of the game as this person knows it: the Storyteller how it is, everyone else what the town has seen. */
	private Phase phaseFor(Actor actor) {
		return isStoryteller(actor) ? session.game.phase() : session.game.publicPhase();
	}

	/** The phase in words, as this person knows it. */
	private String phaseText(Actor actor) {
		Game game = session.game;
		return switch (phaseFor(actor)) {
			case SETUP -> "setting up";
			case FIRST_NIGHT, NIGHT -> "night " + game.night();
			case DAY -> "day " + (isStoryteller(actor) ? game.day() : game.townView().day());
			case ENDED -> "game over";
		};
	}

	/** When a player was told this, as they know it: what came while they watch the day's execution was still that day. */
	private String dayLabel(Message message) {
		TownView town = session.game.townView();
		boolean today = town.phase() == Phase.DAY && message.day() >= town.day();
		return switch (today ? Phase.DAY : message.phase()) {
			case FIRST_NIGHT -> "[night 1] ";
			case NIGHT -> "[night] ";
			case DAY -> "[day " + (today ? town.day() : message.day()) + "] ";
			default -> "";
		};
	}

	private void reply(Actor actor, Line.Kind kind, String text) {
		messenger.send(actor.id(), Line.of(kind, text));
	}

	private void say(Actor actor, Line line) {
		messenger.send(actor.id(), line);
	}
}
