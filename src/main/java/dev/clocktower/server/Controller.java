package dev.clocktower.server;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.NightHelper;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PlayerView;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.ability.Suggestion;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import dev.clocktower.core.VoteClock;
import dev.clocktower.core.ability.AbilityPrompt;
import dev.clocktower.core.ability.AbilityResult;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.script.Script;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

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
	/** What the town is told while an execution is being shown waits for the show to reach its end: the lines, and when they are due. */
	private final List<String> heldPublic = new ArrayList<>();
	private long holdPublicUntil;


	private final Messenger messenger;
	private final Random random;
	private final BiConsumer<String, Throwable> errorLog;
	private ServerData data;
	private Session session;
	private final Set<UUID> watchers = new LinkedHashSet<>();
	/** People who turned the HUD (timer and count) off, and Storytellers who turned the night row off. */
	private final Set<UUID> hudHidden = new HashSet<>();
	private final Set<UUID> nightRowHidden = new HashSet<>();

	private final Map<UUID, String> lastState = new HashMap<>();
	private Stage stage = Stage.NONE;
	private Players players = Players.NONE;
	private VoiceGroups voice = VoiceGroups.NONE;
	private Supplier<ServerData> reloader;
	/** People who opened a grimoire while outside the game, and whether they may host. */
	private final Map<UUID, Boolean> lobby = new HashMap<>();
	/** The server's icons packed for the network (null if it has none), and who already has them. */
	private byte[] packedIcons;
	private final Set<UUID> iconsSent = new LinkedHashSet<>();
	private Path settingsFile;
	/** The world's own file: where the circle, the seats, the homes, their doors and the places are kept. */
	private Path worldFile;
	private Settings settings;
	private Stage.View lastView;
	/** Who sat in the circle of the game that closed last, in its order: offered again when the next one is set up. */
	private List<Players.Person> lastCircle = List.of();

	/**
	 * The day goes: discussion (players walk around and talk, privately or publicly), then
	 * nominations (everyone stays seated), then dusk, when the player marked for execution is executed.
	 */
	enum DayPart {
		DISCUSSION,
		NOMINATIONS
	}

	/** One running game. Package-private so {@link Snapshots} can read it. */
	static final class Session {
		final Game game;
		final AbilityRunner runner;
		UUID storyteller;
		String storytellerName;
		final Map<Integer, String> suggestions = new HashMap<>();
		/** For each true answer waiting to be sent: what may change it (the night helper). Empty: say it as it is. */
		final Map<Integer, List<String>> infoCaveats = new HashMap<>();
		/** For each true answer waiting to be sent: what goes on its night card, piece by piece (empty: words only). */
		final Map<Integer, List<Shown>> infoShown = new HashMap<>();
		/**
		 * The step of tonight's order the night helper is on ("character:3", "minion_info:-1"); null by day, and when the
		 * night's steps are all done.
		 */
		String nightStep;
		final Set<Integer> awake = new LinkedHashSet<>();
		final Map<Integer, Runnable> confirmations = new HashMap<>();
		final Map<UUID, PlayerNotes> notes = new HashMap<>();
		int nextConfirmation = 1;
		/** The latest rule warning waiting for [Do it anyway], for the grimoire screen. */
		int warningId;
		List<String> warning = List.of();
		/** The ability prompt the Storyteller has open, for the grimoire screen. */
		Snapshots.OpenPrompt openPrompt;
		/** After the game: the seats whose character the Storyteller has shown everyone, in the order they were shown. */
		final Set<Integer> revealedSeats = new LinkedHashSet<>();
		/**
		 * After the game: the seats whose reveal has begun but whose token hasn't turned over yet, and the tick at which
		 * it does (in the grimoires, and over the seat, at once).
		 */
		final Map<Integer, Long> revealsDue = new java.util.LinkedHashMap<>();
		/** Those seats: clicked, and so not to be revealed twice. */
		final Set<Integer> revealing = new LinkedHashSet<>();
		/** False while the Storyteller is disconnected; another host may then take over. */
		boolean storytellerOnline = true;
		/** The voting clock, while it runs. */
		VoteClock clock;
		/**
		 * The numbers the clock showed above each voter, kept after the vote is counted so everyone
		 * can see who voted, until the next nomination or the end of the day.
		 */
		Map<Integer, Integer> lastCount = Map.of();
		/** True after "Everyone home": players aren't kept in their seats until they're seated again. */
		boolean atHome;
		/** Who follows which seat: the Storyteller or people watching. */
		final Map<UUID, Integer> following = new HashMap<>();
		/** The timer's name in the boss bar, set by the Storyteller; null for "Discussion" / "Nominations". */
		String timerName;
		/** How long the day's timer was set for, in ticks, for the boss bar's progress. */
		int timerTotal = -1;
		/** Tonight's night-order steps the Storyteller has done ("character:3", "minion_info:-1"...). */
		final Set<String> nightDone = new LinkedHashSet<>();
		/** The night {@link #nightDone} is for. */
		int nightDoneFor = -1;
		/** Where each person was a tick ago, to see who walks through a door. */
		final Map<UUID, Players.Location> lastSeen = new HashMap<>();
		/**
		 * The place each person is inside ("home:3" is seat 3's home, "place:graveyard"); nobody listed is out in the
		 * open. A home is its seat's, by the seat's number, whoever sits there.
		 */
		final Map<UUID, String> insideOf = new HashMap<>();
		/** The private voice group a door put each person in (the place's key). */
		final Map<UUID, String> doorVoice = new HashMap<>();
		/** Until which tick a jump of this person is the mod's own teleport, not theirs. */
		final Map<UUID, Long> jumpExpected = new HashMap<>();
		/** When to look again at the voice group of someone who has just come back (their voice chat needs a moment). */
		final Map<UUID, Long> syncAgainAt = new HashMap<>();
		/** The table everyone's grimoire is laid on (one of {@link #TABLES}); null for the script's own. */
		String table;
		/** Tonight's cards and answers, by seat: what the Storyteller showed each player and what they sent back. */
		final Map<Integer, List<NightCard>> nightCards = new HashMap<>();
		/** The seats the Storyteller is showing the Grimoire to (a Spy, a Widow), until they take it away or day comes. */
		final Set<Integer> grimoireShownTo = new LinkedHashSet<>();
		/** Players whose hand is up while no vote is open: they want to speak. The Storyteller sees it. */
		final Set<Integer> wantsToSpeak = new LinkedHashSet<>();
		/** When each player last pinged someone (in server ticks), so pings can't be spammed. */
		final Map<UUID, Long> lastPing = new HashMap<>();
		/** Who died last night, in seating order, until the next night. */
		List<Integer> nightDeaths = List.of();
		/** Who came back to life last night, in seating order, until the next night. */
		List<Integer> nightRevivals = List.of();
		/** Whether last night's deaths and revivals have been shown (at dawn, at the town square, or by the Storyteller). */
		boolean nightDeathsShown = true;
		/** Whether the Storyteller has been told, in this game, that Minecraft's locator bar is on. */
		boolean locatorBarSaid;

		/** Tonight's done steps, emptied when a new night begins. */
		Set<String> nightDone() {
			if (nightDoneFor != game.night()) {
				nightDone.clear();
				nightDoneFor = game.night();
			}
			return nightDone;
		}

		/** The part of the day; null at night and before the game starts. */
		DayPart dayPart;
		/** Ticks left on the day's timer: -1 for no time limit, 0 once the time is up. */
		int timerTicks = -1;
		/** Ticks since this part of the day began. */
		int dayTicks;

		PlayerNotes notesOf(UUID player) {
			return notes.computeIfAbsent(player, k -> new PlayerNotes());
		}

		Session(Game game, AbilityRunner runner, UUID storyteller, String storytellerName) {
			this.game = game;
			this.runner = runner;
			this.storyteller = storyteller;
			this.storytellerName = storytellerName;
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

	/**
	 * Connects the world: the stage that shows the circle, and the settings file
	 * that "Build the circle here" saves to (null to never save).
	 */
	public void attachStage(Stage newStage, Path newSettingsFile) {
		this.stage = Objects.requireNonNull(newStage, "stage");
		this.settingsFile = newSettingsFile;
		stage.settingsChanged(settings);
		lastView = null;
	}

	/**
	 * Connects the world's own file. What is placed in the world (the circle, each seat, each home and its door, the
	 * public places) is kept there, with the world: it is the same for every Storyteller who runs a game in it, and
	 * another world starts with nothing placed.
	 *
	 * <p>A world without the file takes what an older version kept in the config folder, once: it is written to the
	 * world's file and taken out of the config's.
	 */
	public void attachWorld(Path newWorldFile) {
		this.worldFile = newWorldFile;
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
				Settings read = config.withWorldJson(Files.readString(worldFile, java.nio.charset.StandardCharsets.UTF_8), problems);
				problems.forEach(problem -> errorLog.accept("Clocktower: " + problem, null));
				return read;
			}
			if (config.hasWorldPart()) {
				// From before the world had its own file: this world takes it, and the config lets go of it.
				write(worldFile, config.worldJson());
				if (settingsFile != null) {
					write(settingsFile, config.configJson());
				}
			}
		} catch (IOException e) {
			errorLog.accept("Clocktower: couldn't read or write " + worldFile, e);
		}
		return config;
	}

	private static void write(Path file, String json) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, json, java.nio.charset.StandardCharsets.UTF_8);
	}

	/** Saves the settings: the world's part with the world, the rest in the config folder. */
	private void saveSettings() throws IOException {
		if (settingsFile == null) {
			return;
		}
		if (worldFile == null) {
			settings.save(settingsFile);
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
	private void runOverridable(Actor actor, java.util.function.Consumer<Boolean> command) {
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
			reply(actor, Line.Kind.FEEDBACK, "Storyteller: " + session.storytellerName + ". " + phaseText(game) + ". "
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
			reply(actor, Line.Kind.HEADER, "The circle (" + phaseText(game) + ", "
				+ (truth ? game.voteThreshold() : game.publicVoteThreshold()) + " votes to execute)");
			for (Seat seat : game.seats()) {
				boolean alive = truth ? seat.isAlive() : game.looksAlive(seat);
				boolean ghost = truth ? seat.hasGhostVote() : game.looksToHaveGhostVote(seat);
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
	 * players, who mustn't see others through walls. Following the same seat again, or seat -1, stops.
	 */
	public void follow(Actor actor, int seatId) {
		run(actor, () -> {
			requireGame();
			if (!isStoryteller(actor) && seatOf(actor.id()).isPresent()) {
				throw new GameRuleException("Players can't follow others; only the Storyteller and people watching can.");
			}
			Integer was = session.following.get(actor.id());
			if (seatId < 0 || was != null && was == seatId) {
				session.following.remove(actor.id());
				// Out of the group they followed someone into.
				Optional<UUID> theirs = session.game.findSeat(was == null ? -1 : was).flatMap(Controller::playerUuid).flatMap(voice::groupOf);
				if (theirs.isPresent() && voice.groupOf(actor.id()).equals(theirs)) {
					voice.leave(actor.id());
				}
				reply(actor, Line.Kind.FEEDBACK, "You stopped following.");
				return;
			}
			Seat seat = session.game.seat(seatId);
			session.following.put(actor.id(), seat.id());
			boolean withVoice = voice.available() && playerUuid(seat).isPresent();
			if (withVoice) {
				moveFollower(actor.id(), voice.groupOf(playerUuid(seat).get()).orElse(null));
			}
			reply(actor, Line.Kind.FEEDBACK, "You're following " + seat.name() + ". They glow for you"
				+ (withVoice ? ", and you go into any voice group they're in." : "."));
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
		if (s == null || s.game.phase() != Phase.DAY) {
			return null;
		}
		Nomination vote = s.game.currentVote().orElse(null);
		if (s.clock != null && vote != null) {
			String nominee = s.game.seat(vote.nomineeSeatId()).name();
			if (s.clock.countdownLeft() > 0) {
				return new Bar("Vote on " + nominee + " in " + s.clock.countdownLeft(), 1f, "vote");
			}
			int counted = (int) vote.raisedHands().stream().filter(vote::isLocked).count();
			int size = Math.max(1, s.clock.order().size());
			return new Bar("Vote on " + nominee + ": " + counted + " vote" + (counted == 1 ? "" : "s") + ", "
				+ s.game.currentThreshold() + " needed", 1f - Math.min(size, s.clock.index()) / (float) size, "vote");
		}
		if (s.dayPart == null || s.timerTicks <= 0) {
			return null;
		}
		String name = s.timerName != null ? s.timerName : s.dayPart == DayPart.DISCUSSION ? "Discussion" : "Nominations";
		return new Bar(name + " " + clock(secondsLeft(s)), s.timerTotal > 0 ? s.timerTicks / (float) s.timerTotal : 1f,
			s.dayPart == DayPart.DISCUSSION ? "discussion" : "nominations");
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
		Set<UUID> viewers = new LinkedHashSet<>(session == null ? Set.of() : audienceIds());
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
			String trimmed = name == null ? "" : name.strip();
			if (trimmed.length() > 40) {
				throw new GameRuleException("Keep the timer's name under 40 letters.");
			}
			session.timerName = trimmed.isEmpty() ? null : trimmed;
			reply(actor, Line.Kind.FEEDBACK, trimmed.isEmpty() ? "The timer has its usual name again." : "The timer is called \"" + trimmed + "\".");
		});
	}

	/** The Storyteller ticks a step of tonight's night order off, or back on. */
	public void markNightStep(Actor actor, String key, boolean done) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!session.game.phase().isNight()) {
				throw new GameRuleException("The night order is for the night.");
			}
			if (done) {
				// Done by the Storyteller's own hand: an answer that was waiting for that player is dropped with it.
				if (key.startsWith("character:")) {
					int seatId = Integer.parseInt(key.substring("character:".length()));
					session.suggestions.remove(seatId);
					session.infoShown.remove(seatId);
					session.infoCaveats.remove(seatId);
				}
				session.nightDone().add(key);
				asleepAgain(key);
				if (key.equals(session.nightStep)) {
					advanceNight();
				}
			} else {
				// Not done after all: the helper goes back to it.
				session.nightDone().remove(key);
				goToNightStep(key);
			}
		});
	}

	private void markNightStep(String key) {
		if (session.game.phase().isNight()) {
			session.nightDone().add(key);
			asleepAgain(key);
			if (key.equals(session.nightStep)) {
				advanceNight();
			}
		}
	}

	/**
	 * A player whose step of the night is done counts as asleep again in the Storyteller's grimoire: nobody has to be
	 * put to sleep by hand. (They are told nothing; tonight's cards stay with them.)
	 */
	private void asleepAgain(String key) {
		if (key.startsWith("character:")) {
			session.awake.remove(Integer.parseInt(key.substring("character:".length())));
		}
	}

	// ------------------------------------------------ the night helper: one step at a time

	private static String key(NightStep step) {
		return step.kind().name().toLowerCase(Locale.ROOT) + ":" + step.seatId();
	}

	/**
	 * The night helper moves on: to the first step of tonight's order that isn't done and has something in it to do
	 * (a player who wakes tonight, Minion or Demon info). The Storyteller can turn to any other step ({@link #goToNight}).
	 */
	private void advanceNight() {
		String next = null;
		if (session.game.phase().isNight()) {
			for (NightStep step : NightOrder.tonight(session.game)) {
				boolean toDo = switch (step.kind()) {
					case MINION_INFO, DEMON_INFO -> true;
					case CHARACTER -> step.seatId() >= 0 && session.runner.wakeTonight(step.seatId()).wakes();
					default -> false;
				};
				if (toDo && !session.nightDone().contains(key(step))) {
					next = key(step);
					break;
				}
			}
		}
		goToNightStep(next);
	}

	/** Whether the step the helper is on is a player's who wakes tonight. */
	private boolean currentStepWakes() {
		String key = session.nightStep;
		if (key == null || !key.startsWith("character:") || !session.game.phase().isNight()) {
			return false;
		}
		int seatId = Integer.parseInt(key.substring("character:".length()));
		return session.game.findSeat(seatId).isPresent() && session.runner.wakeTonight(seatId).wakes();
	}

	/**
	 * Makes a step the one the helper is on and readies it: a character the mod runs has its prompt open, and an
	 * answer that needs no choice is worked out ({@link #readyNightStep}). Nothing is told to anyone.
	 */
	private void goToNightStep(String key) {
		session.nightStep = key;
		session.openPrompt = null;
		if (key == null || !key.startsWith("character:") || !session.game.phase().isNight()) {
			return;
		}
		Optional<Seat> seat = session.game.findSeat(Integer.parseInt(key.substring("character:".length())));
		if (seat.isEmpty() || session.suggestions.containsKey(seat.get().id())) {
			return;
		}
		session.runner.nightPrompt(seat.get().id()).ifPresent(p -> {
			List<String> warnings = new ArrayList<>(session.runner.wakeWarnings(seat.get().id()));
			// A choice to make: only what stops their ability working. (Who reads as what comes with an answer.)
			warnings.addAll(p.needsChoice() ? NightHelper.ownState(session.game, seat.get()) : NightHelper.caveats(session.game, seat.get()));
			session.openPrompt = Snapshots.OpenPrompt.of(seat.get().id(), p, warnings);
		});
		readyNightStep();
	}

	/**
	 * Works out the answer of the step the helper is on, if its ability asks the player for no choice: so it is there,
	 * to send or to change, when the Storyteller gets to it. It waits while a suggestion is still to be applied or
	 * dismissed (the Demon's kill, say: the answer may depend on it), and leaves anything unusual (a dead player) to
	 * the Storyteller's own "Work it out".
	 */
	private void readyNightStep() {
		Snapshots.OpenPrompt p = session.openPrompt;
		if (p == null || !p.automatic() || p.needsChoice() || !session.game.phase().isNight()
			|| !("character:" + p.seatId()).equals(session.nightStep) || session.suggestions.containsKey(p.seatId())
			|| !session.runner.pendingSuggestions().isEmpty() || !session.runner.wakeWarnings(p.seatId()).isEmpty()) {
			return;
		}
		Seat seat = session.game.seat(p.seatId());
		try {
			session.runner.previewNight(seat.id()).filter(AbilityResult::hasInfo).ifPresent(result -> {
				session.openPrompt = null;
				offer(seat, result);
			});
		} catch (GameRuleException e) {
			// Left as an open prompt: the Storyteller works it out.
		}
	}

	/** Keeps a true answer for the Storyteller: to send as it is, to change, or to drop. */
	private void offer(Seat seat, AbilityResult result) {
		session.suggestions.put(seat.id(), result.suggestedInfo());
		session.infoShown.put(seat.id(), shownParts(result.answer()));
		// (The Grimoire shows everyone as they are: who might read as what is nothing to do with it.)
		boolean grimoire = result.answer().stream().anyMatch(part -> part.kind().equals("grimoire"));
		session.infoCaveats.put(seat.id(), grimoire ? NightHelper.ownState(session.game, seat) : NightHelper.caveats(session.game, seat));
	}

	/** The pieces of an answer as a night card shows them. */
	private List<Shown> shownParts(List<AbilityResult.Part> parts) {
		List<Shown> shown = new ArrayList<>();
		for (AbilityResult.Part part : parts) {
			switch (part.kind()) {
				case "player" -> session.game.findSeat(Integer.parseInt(part.value()))
					.ifPresent(s -> shown.add(new Shown("player", part.value(), s.name())));
				case "character" -> shown.add(new Shown("character", part.value(), roleName(part.value())));
				// The Grimoire itself (the Spy): sent, it opens on their screen.
				case "grimoire" -> shown.add(new Shown("grimoire", "", "The Grimoire"));
				default -> shown.add(new Shown("word", part.value(), part.value()));
			}
		}
		return shown;
	}

	private String roleName(String roleId) {
		try {
			return character(roleId).name();
		} catch (GameRuleException e) {
			return roleId;
		}
	}

	/**
	 * Works out a player's ability with the players (and the character) chosen; the answer is kept for the
	 * Storyteller, effects are suggested.
	 */
	private void workOut(Seat seat, List<Integer> targets, List<RoleDefinition> characters, boolean override) {
		AbilityResult result = session.game.phase() == Phase.DAY
			? session.runner.resolveDay(seat.id(), targets, override)
			: session.runner.resolveNight(seat.id(), targets, characters, override);
		// (Their own prompt closes; one open for the step the night helper is on stays, if this was someone else.)
		if (session.openPrompt != null && session.openPrompt.seatId() == seat.id()) {
			session.openPrompt = null;
		}
		flush();
		if (result.hasInfo()) {
			offer(seat, result);
		} else {
			markNightStep("character:" + seat.id());
		}
	}

	/** The Storyteller turns to another step of tonight's order (a click on it in the night helper). */
	public void goToNight(Actor actor, String key) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!session.game.phase().isNight()) {
				throw new GameRuleException("The night order is for the night.");
			}
			if (NightOrder.tonight(session.game).stream().noneMatch(step -> key(step).equals(key))) {
				throw new GameRuleException("That isn't a step of tonight's order.");
			}
			goToNightStep(key);
		});
	}

	/** The HUD part of someone's state: whether the bar shows, the count, and what they turned off. */
	private com.google.gson.JsonObject hudJson(UUID id) {
		com.google.gson.JsonObject o = new com.google.gson.JsonObject();
		o.addProperty("shown", !hudHidden.contains(id));
		o.addProperty("night", !nightRowHidden.contains(id));
		o.addProperty("timer", timerBar() != null);
		Distribution count = setupCount();
		if (count != null) {
			com.google.gson.JsonArray a = new com.google.gson.JsonArray();
			a.add(count.townsfolk());
			a.add(count.outsiders());
			a.add(count.minions());
			a.add(count.demons());
			o.add("count", a);
		}
		return o;
	}

	/** The Storyteller records a nomination that was made out loud. */
	public void nominate(Actor actor, String nominatorName, String nomineeName) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat nominator = seatNamed(nominatorName);
			Seat nominee = seatNamed(nomineeName);
			List<String> warnings = new ArrayList<>(session.game.nominationWarnings(nominator, nominee));
			if (session.dayPart == DayPart.NOMINATIONS && session.timerTicks == 0) {
				warnings.addFirst("The time for nominations is up.");
			}
			RuleWarning.check(warnings, override);
			session.game.nominate(nominator.id(), nominee.id(), true);
			session.lastCount = Map.of();
			if (session.dayPart == DayPart.DISCUSSION) {
				beginNominations(settings.day().nominationSeconds(), false);
			}
			afterVoteOpened();
			flush();
			stage.seatEveryone(seatViews());
			soundToEveryone(Stage.Sound.NOMINATION);
		});
	}

	/** The Storyteller records a call for a Traveller's exile. */
	public void callForExile(Actor actor, String callerName, String travellerName) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.callForExile(seatNamed(callerName).id(), seatNamed(travellerName).id(), override);
			session.lastCount = Map.of();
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
				if (raised && !seat.isAlive() && !exile) {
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

	/** Reports a problem found outside the controller (e.g. a player who isn't online). */
	public void error(Actor actor, String text) {
		run(actor, () -> reply(actor, Line.Kind.ERROR, text));
	}

	/** Runs an action sent by a grimoire screen. */
	public void handleAction(Actor actor, String json) {
		lobby.put(actor.id(), actor.canHost());
		try {
			ActionDispatcher.dispatch(this, actor, json);
		} catch (GameRuleException | DataValidationException e) {
			run(actor, () -> reply(actor, Line.Kind.ERROR, e.getMessage()));
		} catch (RuntimeException e) {
			errorLog.accept("Clocktower screen action failed for " + actor.name(), e);
			run(actor, () -> reply(actor, Line.Kind.ERROR, "That action couldn't be read; it has been logged."));
		}
	}

	// ==================================================== hosting

	public void newGame(Actor actor, String scriptKey) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to run a game (clocktower:storyteller).");
			}
			if (session != null && session.game.phase() != Phase.ENDED) {
				throw new GameRuleException(session.storytellerName + " is already running a game. It must end first.");
			}
			Game game = new Game();
			game.setNightOrderSheet(data.nightOrder());
			AbilityRunner runner = new AbilityRunner(game, random);
			Session created = new Session(game, runner, actor.id(), actor.name());


			if (scriptKey != null && !scriptKey.isBlank()) {
				Script script = data.script(scriptKey).orElseThrow(() -> unknownScript(scriptKey));
				game.useScript(script);
			}
			if (session != null) {
				rememberCircle(session.game);
				stage.clear();
				lastView = null;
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
			Game game = session.game;
			if (game.phase() != Phase.ENDED) {
				game.announce("The Storyteller has ended the game.");
			} else {
				// As the app's log has it once its reveal is closed: who won is there to read, shown or not.
				game.announceResult();
			}
			// Closing the game reveals nobody more. Who was who is the Storyteller's to show, a click at a time: whoever
			// they didn't click stays hidden, and nobody's character is written in the chat. Only they are reminded.
			String untold = untold(game);
			flush();
			takeItems();
			rememberCircle(game);
			session = null;
			voice.removeOwnGroups();
			stage.clear();
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "The game is closed." + untold);
		});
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
				game.addPlayer(person.id().toString(), person.name());
				watchers.remove(person.id());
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
		});
	}

	/** Reloads the config folder (characters, scripts, night order, settings). */
	public void reload(Actor actor) {
		if (reloader == null) {
			error(actor, "Reloading isn't available here.");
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
			if (session != null && session.clock != null) {
				session.clock.setTiming(settings.vote().moveTicks(), settings.vote().pauseTicks());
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
			watchers.remove(playerId);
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
			watchers.remove(actor.id());
			session.following.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You have joined " + session.storytellerName + "'s game of Clocktower.");
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, actor.name() + " took seat " + (seatIndex(seat) + 1) + "."));
			if (session.game.phase() != Phase.SETUP) {
				sendRecap(actor.id(), session.game.viewFor(seat.id()));
			}
		});
	}

	/** The Storyteller empties a seat: the player is out, the seat stays for someone else. */
	public void vacateSeat(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			String who = seat.name();
			session.game.vacateSeat(seat.id());
			reply(actor, Line.Kind.FEEDBACK, who + "'s seat is empty now.");
		});
	}

	/** Moves a seat to another place in the circle ({@code index} 0 is the first). */
	public void moveSeat(Actor actor, String name, int index) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.moveSeat(seatNamed(name).id(), index);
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

	/** What the reminder token of a character that isn't dealt says: its own token's words. */
	private static String drunkLabel(RoleDefinition role) {
		return java.util.stream.Stream.concat(role.reminders().stream(), role.globalReminders().stream())
			.filter(text -> text.toLowerCase(Locale.ROOT).contains("drunk")).findFirst().orElse("Is the " + role.name());
	}

	/**
	 * Puts a deal on the table: each seat's character, and for a character that isn't dealt (the Drunk) its reminder
	 * token on the Townsfolk who is secretly it. The Demon's bluffs are left to the Storyteller.
	 */
	private void handOut(Game game, Dealer.Deal deal) {
		deal.characters().forEach(game::assignCharacter);
		// Tokens of an earlier deal's Drunk go first.
		for (ReminderToken token : List.copyOf(game.reminders())) {
			if (data.registry().find(token.sourceRoleId()).map(Dealer::notDealt).orElse(false)) {
				game.removeReminder(token.id());
			}
		}
		deal.drunks().forEach((seatId, role) -> {
			game.placeReminder(role.id(), drunkLabel(role), seatId, dev.clocktower.core.TokenEffect.DRUNK);
			Seat seat = game.seat(seatId);
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, seat.name() + " (dealt the " + seat.trueRole().name() + ") is the "
				+ role.name() + ": the token beside them says so. Drag it to another Townsfolk if you would rather."));
		});
	}

	public void removePlayer(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			session.game.removePlayer(seat.id());
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " leaves the circle.");
		});
	}

	/** Deals random characters, believed characters and bluffs from the script. */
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

	public void assign(Actor actor, String name, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			RoleDefinition role = character(character);
			boolean setup = session.game.phase() == Phase.SETUP;
			if (role.neverDealt()) {
				// The Drunk is nobody's token: it is a reminder beside the Townsfolk who is secretly it.
				if (!seat.hasRole() || seat.trueRole().type() != CharacterType.TOWNSFOLK) {
					throw new GameRuleException("The " + role.name() + " isn't handed out: give " + seat.name()
						+ " a Townsfolk, then choose the " + role.name() + " again and its token goes beside them.");
				}
				for (ReminderToken token : List.copyOf(session.game.reminders())) {
					if (token.sourceRoleId().equals(role.id()) && token.effect() == dev.clocktower.core.TokenEffect.DRUNK) {
						session.game.removeReminder(token.id());
					}
				}
				session.game.placeReminder(role.id(), drunkLabel(role), seat.id(), dev.clocktower.core.TokenEffect.DRUNK);
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " keeps the " + seat.trueRole().name() + " and is the " + role.name()
					+ ": its token is beside them.");
				return;
			}
			if (setup) {
				session.game.assignCharacter(seat.id(), role);
			} else {
				// Only the grimoire changes. The player hears of it when the Storyteller shows them a "You are" card.
				session.game.changeCharacter(seat.id(), role, false);
			}
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is the " + role.name() + "." + (setup ? "" : " They haven't been told."));
		});
	}

	public void believe(Actor actor, String name, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			RoleDefinition role = character(character);
			session.game.setBelievedCharacter(seat.id(), role);
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " believes they are the " + role.name() + ".");
		});
	}

	public void setTeam(Actor actor, String name, String team) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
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
			watchers.remove(playerId);
			reply(actor, Line.Kind.FEEDBACK, name + " joins as the " + seat.trueRole().name() + " (" + seat.team().displayName() + ").");
			newcomerArrives(seat);
		});
	}

	/**
	 * Someone has just taken a seat in a game that is under way (a Traveller, a substitute): they get the game's items
	 * at once, and are taken to where the others are: their seat in the circle, or its home if everyone is at home.
	 */
	private void newcomerArrives(Seat seat) {
		UUID id = playerUuid(seat).orElse(null);
		if (id == null || session.game.phase() == Phase.SETUP || session.game.phase() == Phase.ENDED) {
			return;
		}
		stage.giveItems(id, false);
		if (!settings.circle().placed()) {
			return;
		}
		// The circle is laid with their seat in it first (whoever was sitting sits down again in it).
		flush();
		if (session.atHome) {
			Settings.Pos home = settings.circle().home(seatIndex(seat));
			if (home != null && home.yaw() != null) {
				stage.teleport(id, settings.circle().dimension(), home.x(), home.y(), home.z(), home.yaw());
				movedByTheMod(id);
			} else if (home != null) {
				stage.teleport(id, settings.circle().dimension(), home.x(), home.y(), home.z());
				movedByTheMod(id);
			}
			session.insideOf.put(id, homeGroup(seat));
			syncVoice(session, id);
		} else {
			stage.seatEveryone(List.of(seatView(seat)));
			arrivedInside(id, null);
		}
	}

	public void travellerLeaves(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.travellerLeaves(seatNamed(name).id());
		});
	}

	/** Adds an online player to the circle by name. */
	public void addOnline(Actor actor, String playerName) {
		Optional<Players.Person> person = players.named(playerName);
		if (person.isEmpty()) {
			error(actor, playerName + " isn't online.");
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
					session.game.addPlayer(person.id().toString(), person.name());
					watchers.remove(person.id());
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
			error(actor, playerName + " isn't online.");
			return;
		}
		addTraveller(actor, person.get().id(), person.get().name(), character, team);
	}

	/** Gives a seat to an online player who isn't in the game. */
	public void substituteNamed(Actor actor, String seatName, String playerName) {
		Optional<Players.Person> person = players.named(playerName);
		if (person.isEmpty()) {
			error(actor, playerName + " isn't online.");
			return;
		}
		substitute(actor, seatName, person.get().id(), person.get().name());
	}

	public void substitute(Actor actor, String seatName, UUID newPlayer, String newName) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (newPlayer.equals(session.storyteller)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			watchers.remove(newPlayer);
			Seat seat = seatNamed(seatName);
			UUID leaving = playerUuid(seat).orElse(null);
			session.game.substitutePlayer(seat.id(), newPlayer.toString(), newName);
			if (leaving != null && !leaving.equals(newPlayer)) {
				// Whoever gave up the seat is out of the game: its items go with the seat, and they are in no place of it.
				stage.takeItems(leaving);
				session.insideOf.remove(leaving);
				if (session.doorVoice.remove(leaving) != null) {
					voice.leave(leaving);
				}
			}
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

	/** True for a character whose ability has them look at the Grimoire: the Spy, the Widow. */
	static boolean seesGrimoire(Seat seat) {
		return seat.hasRole() && (seesGrimoire(seat.trueRole()) || seesGrimoire(seat.shownRole()));
	}

	private static boolean seesGrimoire(RoleDefinition role) {
		return role != null && role.ability().toLowerCase(Locale.ROOT).contains("grimoire");
	}

	/**
	 * Shows a player the Grimoire, on their screen: every seat's character, alignment and reminder tokens, as they
	 * are (it follows the Storyteller's changes while it is open). Only for a character whose ability looks at the
	 * Grimoire. It stays until the Storyteller takes it away, or day comes.
	 */
	public void showGrimoire(Actor actor, String name, boolean show) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			if (!show) {
				if (session.grimoireShownTo.remove(seat.id())) {
					reply(actor, Line.Kind.FEEDBACK, seat.name() + " no longer sees the Grimoire.");
				}
				return;
			}
			if (!seesGrimoire(seat)) {
				throw new GameRuleException(seat.name() + "'s character doesn't look at the Grimoire. (The Spy and the Widow do.)");
			}
			session.grimoireShownTo.add(seat.id());
			playerUuid(seat).ifPresent(id -> messenger.open(id, "grimoire", -1));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " sees the Grimoire, until you take it away or day comes.");
		});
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
		advanceNight();
		syncEveryDoor(session);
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
	public void prompt(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seatNamed(name);
			Optional<AbilityPrompt> prompt = game.phase().isNight()
				? session.runner.nightPrompt(seat.id())
				: game.phase() == Phase.DAY ? session.runner.dayPrompt(seat.id()) : Optional.empty();
			List<String> warnings = new ArrayList<>(game.phase().isNight() ? session.runner.wakeWarnings(seat.id()) : List.of());
			// What may change what they learn (poisoned, drunk, the Vortox, the Spy...): the night helper's reminders.
			warnings.addAll(prompt.map(AbilityPrompt::needsChoice).orElse(true) ? NightHelper.ownState(game, seat) : NightHelper.caveats(game, seat));
			if (prompt.isEmpty()) {
				RoleDefinition shown = seat.shownRole();
				String reminder = shown == null ? "" : game.phase() == Phase.FIRST_NIGHT ? shown.firstNightReminder() : shown.otherNightReminder();
				// A character the mod doesn't run: the Storyteller does, by hand. (What the night sheet says about it is on
				// its night card and in the night tabs; it isn't repeated here.)
				session.openPrompt = new Snapshots.OpenPrompt(seat.id(), seat.name() + (shown == null ? "" : " (" + shown.name() + ")"),
					"By hand", 0, 0, true, false, warnings, 0, false);
				if (game.phase().isNight()) {
					session.nightStep = "character:" + seat.id();
				}
				reply(actor, Line.Kind.STORYTELLER, seat.name() + ": by hand." + (reminder.isBlank() ? "" : " " + reminder));
				return;
			}
			AbilityPrompt p = prompt.get();
			session.openPrompt = Snapshots.OpenPrompt.of(seat.id(), p, warnings);
			String choose = !p.needsChoice() ? "No choice needed."
				: (p.maxTargets() == 0 ? "Choose" : "Choose " + (p.minTargets() == p.maxTargets() ? p.minTargets() : p.minTargets() + "-" + p.maxTargets())
				+ " player" + (p.maxTargets() == 1 ? "" : "s") + (p.allowSelf() ? "" : " (not themselves)"))
				+ (p.characters() == 0 ? "" : p.maxTargets() == 0 ? " a character" : " and a character") + ".";
			reply(actor, Line.Kind.STORYTELLER, p.label() + ": " + (p.instruction().isEmpty() ? "" : p.instruction() + ". ") + choose);
			warnings.forEach(w -> reply(actor, Line.Kind.WARNING, w));
			if (game.phase().isNight()) {
				// The night helper turns to them; an answer that needs no choice is worked out at once.
				session.nightStep = "character:" + seat.id();
				readyNightStep();
				if (!p.needsChoice() && session.suggestions.containsKey(seat.id())) {
					// Their answer is there already: nothing is left open to work out.
					session.openPrompt = null;
				}
			}

		});
	}

	/** Closes the ability prompt in the grimoire without working anything out. */
	public void closePrompt(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.openPrompt = null;
		});
	}

	/**
	 * Works out a player's ability (at night, or a day ability they announced)
	 * with the players they chose. Shows the Storyteller the true information and
	 * any suggested changes; nothing is told or changed until the Storyteller decides.
	 */
	public void act(Actor actor, String name, List<String> targetNames) {
		act(actor, name, targetNames, List.of());
	}

	/** As {@link #act(Actor, String, List)}, with the character they chose as well (a Gambler's guess, a Pit-Hag's wish). */
	public void act(Actor actor, String name, List<String> targetNames, List<String> characters) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			workOut(seat, targetNames.stream().map(n -> seatNamed(n).id()).toList(), characters.stream().map(this::character).toList(), override);
		});
	}

	public void sendInfo(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			String info = session.suggestions.remove(seat.id());
			List<Shown> shown = session.infoShown.remove(seat.id());
			session.infoCaveats.remove(seat.id());
			if (info == null) {
				throw new GameRuleException("There is no suggested information waiting for " + seat.name() + ".");
			}
			if (shown != null && shown.stream().anyMatch(piece -> piece.kind().equals("grimoire"))) {
				// What they learn is the Grimoire: it opens on their screen, until it is taken away or day comes.
				session.grimoireShownTo.add(seat.id());
				playerUuid(seat).ifPresent(id -> messenger.open(id, "grimoire", -1));
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " sees the Grimoire, until you take it away or day comes.");
			} else if (shown == null || shown.isEmpty()) {
				session.game.sendPrivate(seat.id(), info);
			} else {
				// As a night card: it opens on their screen, wakes them, and stays with tonight's cards.
				deliverCard(seat, InfoCard.YOU_LEARN, shown);
			}
			session.runner.markActed(seat.id());
			markNightStep("character:" + seat.id());
		});
	}

	public void tell(Actor actor, String name, String text) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			session.suggestions.remove(seat.id());
			session.infoShown.remove(seat.id());
			session.infoCaveats.remove(seat.id());
			session.game.sendPrivate(seat.id(), requireText(text));
			session.runner.markActed(seat.id());
			markNightStep("character:" + seat.id());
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
				seatsOfType(CharacterType.DEMON).forEach(demon -> shown.add(new Shown("player", String.valueOf(demon.id()), demon.name())));
				if (minions.size() > 1) {
					shown.add(new Shown("word", "The other Minions:", "The other Minions:"));
					minions.stream().filter(other -> other != minion).forEach(other -> shown.add(new Shown("player", String.valueOf(other.id()), other.name())));
				}
				alsoAsCard(minion, InfoCard.THIS_IS_THE_DEMON, shown);
			}
			markNightStep("minion_info:-1");
			reply(actor, Line.Kind.FEEDBACK, "Minion info sent.");
		});
	}

	public void demonInfo(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.giveDemonInfo(override);
			// What they were told in words is on their screen as night cards as well: their Minions, then the bluffs.
			List<Shown> minions = seatsOfType(CharacterType.MINION).stream().map(m -> new Shown("player", String.valueOf(m.id()), m.name())).toList();
			List<Shown> bluffs = session.game.demonBluffs().stream().map(b -> new Shown("character", b.id(), b.name())).toList();
			for (Seat demon : seatsOfType(CharacterType.DEMON)) {
				if (!minions.isEmpty()) {
					alsoAsCard(demon, InfoCard.THESE_ARE_YOUR_MINIONS, minions);
				}
				if (!bluffs.isEmpty()) {
					alsoAsCard(demon, InfoCard.NOT_IN_PLAY, bluffs);
				}
			}
			markNightStep("demon_info:-1");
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
		session.nightCards.computeIfAbsent(seat.id(), k -> new ArrayList<>()).add(new NightCard(false, card.id(), card.title(), List.copyOf(shown)));
		String detail = shown.stream().map(Shown::label).collect(Collectors.joining(", "));
		playerUuid(seat).ifPresent(id -> {
			messenger.card(id, card.title(), detail);
			messenger.open(id, "cards", -1);
		});
	}

	// --------------------------------------------------- waking

	/** Wakes a player: they see that they're awake; waking a dead player is a warning to override. */
	public void wake(Actor actor, String name) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seatNamed(name);
			List<String> warnings = new ArrayList<>(session.runner.wakeWarnings(seat.id()));
			if (!game.phase().isNight()) {
				warnings.add("It is not night.");
			}
			if (session.awake.contains(seat.id())) {
				warnings.add(seat.name() + " is already awake.");
			}
			RuleWarning.check(warnings, override);
			session.awake.add(seat.id());
			playerUuid(seat).ifPresent(id -> messenger.send(id, Line.card("Wake up", "The Storyteller is waking you.")));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is awake.");
		});
	}

	public void sleep(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			session.awake.remove(seat.id());
			playerUuid(seat).ifPresent(id -> messenger.send(id, Line.card("Close your eyes", "")));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " goes back to sleep.");
		});
	}

	/**
	 * Shows a woken player an info card: a title, plus whatever players,
	 * characters or text the Storyteller picks. It is also kept in their notes.
	 */
	public void showCard(Actor actor, String name, String cardId, List<String> players, List<String> characters, String text) {
		List<CardItem> items = new ArrayList<>();
		players.forEach(p -> items.add(new CardItem("player", p)));
		characters.forEach(c -> items.add(new CardItem("character", c)));
		if (text != null && !text.isBlank()) {
			items.add(new CardItem("word", text.strip()));
		}
		showCard(actor, name, cardId, items);
	}

	/** Something on a night card, or in an answer to one: a "player" (their name), a "character" (its id) or a "word". */
	public record CardItem(String kind, String value) {
	}

	/**
	 * A card the Storyteller showed a player tonight, or an answer the player sent back.
	 * {@code card} is the card's id ("" for an answer, or for words alone) and {@code title} what it says.
	 */
	record NightCard(boolean fromPlayer, String card, String title, List<Shown> items) {
	}

	/** One thing on a night card as it is shown: its kind, its value (a seat id, a character id, the word) and its words. */
	record Shown(String kind, String value, String label) {
	}

	/** Reads what was put on a card, in the order it was put there. */
	private List<Shown> shown(List<CardItem> items) {
		List<Shown> out = new ArrayList<>();
		for (CardItem item : items) {
			switch (item.kind()) {
				case "player" -> {
					Seat seat = seatNamed(item.value());
					out.add(new Shown("player", String.valueOf(seat.id()), seat.name()));
				}
				case "character" -> {
					RoleDefinition role = character(item.value());
					out.add(new Shown("character", role.id(), role.name()));
				}
				default -> {
					String word = item.value() == null ? "" : item.value().strip();
					if (!word.isEmpty()) {
						out.add(new Shown("word", word, word.length() > 80 ? word.substring(0, 80) : word));
					}
				}
			}
		}
		return out;
	}

	/**
	 * Shows a woken player a card with what the Storyteller put on it, in that order. The player's game opens it; it
	 * stays with them for the night (see {@link #replyToCard}), and is kept in their notes.
	 */
	public void showCard(Actor actor, String name, String cardId, List<CardItem> items) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			InfoCard card = InfoCard.byId(cardId).orElseThrow(() -> new GameRuleException("Unknown card \"" + cardId
				+ "\". Cards: " + java.util.Arrays.stream(InfoCard.values()).map(InfoCard::id).collect(Collectors.joining(", ")) + "."));
			List<Shown> shown = shown(items);
			deliverCard(seat, card, shown);
			// Shown something of the Storyteller's own instead of the answer that was waiting for them: that answer is
			// dropped, and their step of the night is done. (A card that only asks them to choose is not that.)
			if (!ASKING_CARDS.contains(card) && session.suggestions.remove(seat.id()) != null) {
				session.infoShown.remove(seat.id());
				session.infoCaveats.remove(seat.id());
				session.runner.markActed(seat.id());
				markNightStep("character:" + seat.id());
			}
			// A card that says who they are is how a player learns of a change the Storyteller made quietly: from now on
			// their own screen shows what the card said.
			if (card == InfoCard.YOU_ARE || card == InfoCard.YOUR_ALIGNMENT) {
				List<String> characters = shown.stream().filter(s -> s.kind().equals("character")).map(Shown::value).toList();
				if (card == InfoCard.YOU_ARE && characters.size() == 1) {
					session.game.tellCharacter(seat.id(), character(characters.getFirst()));
				}
				String words = shown.stream().filter(s -> s.kind().equals("word")).map(Shown::label).collect(Collectors.joining(" "));
				alignmentIn(words).ifPresent(team -> session.game.tellAlignment(seat.id(), team));
			}
		});
	}

	/** The cards that ask a player something, and tell them nothing. */
	private static final Set<InfoCard> ASKING_CARDS = java.util.EnumSet.of(InfoCard.USE_YOUR_ABILITY, InfoCard.MAKE_A_CHOICE,
		InfoCard.CHOOSE_A_PLAYER, InfoCard.CHOOSE_A_CHARACTER);

	/** Puts a card before a player: it wakes them, opens on their screen, and is kept with tonight's cards and in their notes. */
	private void deliverCard(Seat seat, InfoCard card, List<Shown> shown) {
		List<String> parts = new ArrayList<>(shown.stream().map(Shown::label).toList());
		String title = card == InfoCard.CUSTOM ? (parts.isEmpty() ? "" : parts.removeFirst()) : card.title();
		if (title.isBlank()) {
			throw new GameRuleException("A custom card needs some text.");
		}
		String detail = String.join(", ", parts);
		// Showing someone a card wakes them, if they weren't awake already.
		session.awake.add(seat.id());
		session.game.sendPrivate(seat.id(), title + (detail.isEmpty() ? "" : ": " + detail));
		session.nightCards.computeIfAbsent(seat.id(), k -> new ArrayList<>())
			.add(new NightCard(false, card == InfoCard.CUSTOM ? "" : card.id(), card == InfoCard.CUSTOM ? "" : card.title(), shown));
		// (The words are in their chat already: the card is only put on their screen.)
		playerUuid(seat).ifPresent(id -> {
			messenger.card(id, title, detail);
			messenger.open(id, "cards", -1);
		});
	}

	/**
	 * A player answers the Storyteller's card: a nod, yes or no, a player, a character, a number, a few words. The
	 * Storyteller is told at once, and it is kept with tonight's cards.
	 */
	public void replyToCard(Actor actor, List<CardItem> items) {
		run(actor, () -> {
			Seat seat = requireSeat(actor);
			List<NightCard> tonight = session.nightCards.get(seat.id());
			if (tonight == null || tonight.isEmpty()) {
				throw new GameRuleException("The Storyteller hasn't shown you a card tonight.");
			}
			List<Shown> shown = shown(items);
			if (shown.isEmpty()) {
				throw new GameRuleException("Pick something to answer with.");
			}
			if (shown.size() > 12) {
				throw new GameRuleException("That answer is too long.");
			}
			tonight.add(new NightCard(true, "", "", shown));
			String text = shown.stream().map(Shown::label).collect(Collectors.joining(", "));
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "✉ " + seat.name() + " answers: " + text)
				.button("[Card]", CMD + " st card " + seat.id(), "Open their night card").button("[TP]", CMD + " st tp " + seat.id(), "Go to them"));
			stage.sound(session.storyteller, Stage.Sound.PING);
			reply(actor, Line.Kind.FEEDBACK, "Sent to the Storyteller: " + text);
			// (Kept with what they were told tonight: the card asked, and this is what they said.)
			session.game.note(seat.id(), "You answered: " + text);
			// The players their ability asks for, answered while the night helper is on them: worked out at once. The
			// Storyteller sees the result, and still decides what is told and what is applied.
			Snapshots.OpenPrompt open = session.openPrompt;
			if (open != null && open.seatId() == seat.id() && open.automatic() && open.ask() && open.needsChoice() && session.game.phase().isNight()) {
				List<Integer> chosen = shown.stream().filter(s -> s.kind().equals("player")).map(s -> Integer.parseInt(s.value())).toList();
				// (A character on the card counts only where one is asked for.)
				List<String> characters = open.characters() == 0 ? List.of()
					: shown.stream().filter(s -> s.kind().equals("character")).map(Shown::value).toList();
				// The players it asks for, and the character if it asks for one: no fewer, no more.
				boolean players = open.maxTargets() == 0 ? chosen.isEmpty()
					: !chosen.isEmpty() && chosen.size() >= open.minTargets() && chosen.size() <= open.maxTargets();
				if (players && characters.size() == open.characters()) {
					try {
						workOut(seat, chosen, characters.stream().map(this::character).toList(), false);
					} catch (GameRuleException e) {
						// Something unusual about the choice (a dead player, themselves): the Storyteller works it out.
					}
				}
			}
		});
	}

	/**
	 * Card from typed words: each word that is a player's name becomes a player,
	 * each character id or name a character, and anything else is text.
	 */
	public void showCardFromWords(Actor actor, String name, String cardId, List<String> words) {
		List<String> players = new ArrayList<>();
		List<String> characters = new ArrayList<>();
		List<String> text = new ArrayList<>();
		for (String word : words) {
			if (session != null && session.game.seats().stream().anyMatch(s -> s.name().equalsIgnoreCase(word))) {
				players.add(word);
			} else if (isCharacter(word)) {
				characters.add(word);
			} else {
				text.add(word);
			}
		}
		showCard(actor, name, cardId, players, characters, String.join(" ", text));
	}

	private boolean isCharacter(String word) {
		try {
			character(word);
			return true;
		} catch (GameRuleException e) {
			return false;
		}
	}

	/** "Good" or "Evil" among the words the Storyteller put on a card, if either is there. */
	private static Optional<Team> alignmentIn(String text) {
		if (text == null) {
			return Optional.empty();
		}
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
	public void tellWhoTheyAre(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			tellWho(seatNamed(name));
		});
	}

	private void tellWho(Seat seat) {
		if (!seat.hasRole()) {
			throw new GameRuleException(seat.name() + " has no character yet.");
		}
		String detail = seat.trueRole().name() + ", " + seat.team().displayName();
		session.game.tellCharacter(seat.id(), seat.trueRole());
		session.game.tellAlignment(seat.id(), seat.team());
		session.game.sendPrivate(seat.id(), InfoCard.YOU_ARE.title() + ": " + detail);
		if (session.game.phase().isNight()) {
			session.nightCards.computeIfAbsent(seat.id(), k -> new ArrayList<>()).add(new NightCard(false, InfoCard.YOU_ARE.id(),
				InfoCard.YOU_ARE.title(), List.of(new Shown("word", seat.team().displayName(), seat.team().displayName()),
					new Shown("character", seat.trueRole().id(), seat.trueRole().name()))));
		}
		playerUuid(seat).ifPresent(id -> messenger.card(id, InfoCard.YOU_ARE.title(), detail));
	}

	/** Opens the night card for a player on the Storyteller's screen (the [Card] button of the night order in chat). */
	public void openCard(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			messenger.open(actor.id(), "card", seatNamed(name).id());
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
					AbilityRunner.Wake wake = step.seatId() >= 0 ? session.runner.wakeTonight(step.seatId()) : AbilityRunner.Wake.YES;
					String text = (step.seatDead() ? "☠ " : "") + step.label() + (wake.wakes() || wake.why().isEmpty() ? "" : " (" + wake.why() + ")");
					line = Line.of(Line.Kind.STORYTELLER, text);
					if (step.seatId() >= 0) {
						line = line.button("[TP]", CMD + " st tp " + step.seatId(), "Go to them")
							.button("[Card]", CMD + " st card " + step.seatId(), step.reminder().isEmpty() ? "Show them a night card" : step.reminder())
							.button("[Done]", CMD + " st done " + step.kind().name().toLowerCase(Locale.ROOT) + " " + step.seatId(), "Tick this step off");
					}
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
			if (session.wantsToSpeak.remove(seat.id())) {
				reply(actor, Line.Kind.FEEDBACK, "Your hand is down.");
				return;
			}
			session.wantsToSpeak.add(seat.id());
			reply(actor, Line.Kind.FEEDBACK, "Your hand is up: the Storyteller can see it.");
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "✋ " + seat.name() + " raised their hand.")
				.button("[TP]", CMD + " st tp " + seat.id(), "Go to them").button("[Lower]", CMD + " st lower " + seat.id(), "Lower their hand"));
			stage.sound(session.storyteller, Stage.Sound.HAND_UP);
		});
	}

	/** The Storyteller lowers a hand that was up to speak. */
	public void lowerHand(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.wantsToSpeak.remove(seatNamed(name).id());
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
	public String whisperRefusal(UUID from, UUID to, java.util.function.Predicate<UUID> seated) {
		if (session == null || session.game.phase() == Phase.SETUP || session.game.phase() == Phase.ENDED) {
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
	 * A player pings another player, or the Storyteller ({@code target} "storyteller"): the one pinged is told that
	 * they want to talk, with a sound. The Storyteller sees every ping.
	 */
	public void ping(Actor actor, String target) {
		run(actor, () -> {
			Seat from = requireSeat(actor);
			if (ticks - session.lastPing.getOrDefault(actor.id(), -1000L) < PING_COOLDOWN_TICKS) {
				throw new GameRuleException("Wait a moment before you ping again.");
			}
			if (target.equalsIgnoreCase("storyteller")) {
				session.lastPing.put(actor.id(), ticks);
				messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, from.name() + " wants to talk to you.")
					.button("[TP]", CMD + " st tp " + from.id(), "Go to them"));
				stage.sound(session.storyteller, Stage.Sound.PING);
				reply(actor, Line.Kind.FEEDBACK, "You pinged the Storyteller.");
				return;
			}
			Seat to = seatNamed(target);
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
				deliverCard(session.game.seat(card.seatId()), InfoCard.byId(card.card()).get(), shownParts(card.parts()));
				reply(actor, Line.Kind.FEEDBACK, "Done.");
				readyNightStep();
				return;
			}
			if (effect instanceof Suggestion.TellCharacter tell) {
				// After a change an ability made (a Pit-Hag's): the "You are" card, as from their menu.
				session.runner.take(suggestionId);
				tellWho(session.game.seat(tell.seatId()));
				reply(actor, Line.Kind.FEEDBACK, "Done.");
				readyNightStep();
				return;
			}
			Optional<Seat> executed = effect instanceof Suggestion.Execute execute ? session.game.findSeat(execute.seatId()) : Optional.empty();
			Optional<Seat> revived = effect instanceof Suggestion.Revive revive ? session.game.findSeat(revive.seatId()) : Optional.empty();
			boolean wasAlive = executed.map(Seat::isAlive).orElse(false);
			boolean wasOver = session.game.result().isPresent();
			boolean stepWoke = currentStepWakes();
			session.runner.apply(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Done.");
			if (stepWoke && !currentStepWakes() && session.game.phase().isNight()) {
				// What was applied puts the player the helper is on to sleep (the Demon an Exorcist chose): on to the next.
				// (Not when it ended the game: the helper keeps its place, in case the ending is taken back.)
				advanceNight();
			}
			if (executed.isPresent()) {
				// An execution an ability called for (a Townsfolk who nominated the Virgin): shown like any other.
				session.clock = null;
				ExecutionStyle shown = executionStyle(null);
				holdPublicLines(stage.executionOutcomeTicks(shown));
				flush();
				stage.execution(seatView(executed.get()), wasAlive && !executed.get().isAlive(), shown);
			}
			if (revived.isPresent() && revived.get().isAlive() && !session.game.phase().isNight()) {
				// Back to life by an ability, by day: shown at their seat, as when the Storyteller revives someone.
				// (In the night, the Professor's: the town learns of it at dawn, and sees it then.)
				flush();
				stage.revive(seatView(revived.get()), 0);
			}
			if (!wasOver && session.game.result().isPresent()) {
				// A win an ability called for (the Saint's execution, the Mayor's quiet day): the game ends as with any other.
				flush();
				gameOver();
			}
			readyNightStep();
		});
	}

	public void dismissSuggestion(Actor actor, int suggestionId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.runner.dismiss(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Dismissed.");
			readyNightStep();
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
			Optional<Seat> executing = game.phase() == Phase.DAY && !game.executedToday() ? game.aboutToDie() : Optional.empty();
			// Dusk would execute them, and they would die: a warning if something says they shouldn't (a Devil's Advocate).
			RuleWarning.check(executing.map(seat -> session.runner.executionWarnings(seat.id())).orElse(List.of()), override);
			boolean wasAlive = executing.map(Seat::isAlive).orElse(false);
			Phase before = game.phase();
			game.advancePhase();
			ExecutionStyle shown = executionStyle(null);
			if (executing.isPresent() && game.executedToday()) {
				holdPublicLines(stage.executionOutcomeTicks(shown));
			}
			session.wantsToSpeak.clear();
			session.awake.clear();
			if (!game.phase().isNight()) {
				// Day has come: the night's cards and answers go, and so does a Grimoire being shown.
				session.nightCards.clear();
				session.grimoireShownTo.clear();
			}
			session.openPrompt = null;
			// Whatever answer was still waiting is the last phase's: the night helper starts each night afresh.
			session.suggestions.clear();
			session.infoShown.clear();
			session.infoCaveats.clear();
			session.clock = null;
			session.lastCount = Map.of();
			if (game.phase() == Phase.DAY && before != Phase.DAY) {
				// Discussion has no timer of its own: the Storyteller starts one (Set time) when they want one.
				beginDiscussion(0);
			} else if (game.phase() != Phase.DAY) {
				session.dayPart = null;
				session.timerTicks = -1;
			}
			if (game.phase() == Phase.DAY && before.isNight()) {
				dawn();
			} else if (game.phase().isNight()) {
				session.nightDeaths = List.of();
				session.nightRevivals = List.of();
				session.nightDeathsShown = true;
			}
			advanceNight();
			flush();
			if (game.phase() == Phase.NIGHT && !session.atHome) {
				stage.seatEveryone(seatViews());
			}
			if (game.phase().isNight()) {
				sendNightOrder();
			}
			giveItems();
			// Night has fallen, or day has broken: homes are private at night and the public places by day, so whoever
			// is inside one already changes voice group without having to walk out and in again.
			syncEveryDoor(session);
			if (executing.isPresent() && game.executedToday()) {
				Seat seat = executing.get();
				stage.execution(seatView(seat), wasAlive && !seat.isAlive(), shown);
			}

		});
	}

	public void kill(Actor actor, String name) {
		kill(actor, name, false);
	}

	/**
	 * The Storyteller puts the shroud on a player. In the night the town doesn't see it: it learns at dawn who died.
	 * {@code quiet} (Shift held) is for putting the grimoire right: the town sees them dead at once, with no show at
	 * dawn and nothing said; only the Storyteller hears of it.
	 */
	public void kill(Actor actor, String name, boolean quiet) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seatNamed(name);
			game.kill(seat.id(), game.phase().isNight() ? DeathCause.NIGHT_KILL : DeathCause.STORYTELLER, quiet);
		});
	}

	public void revive(Actor actor, String name) {
		revive(actor, name, false);
	}

	/**
	 * The Storyteller takes the shroud off a player. In the night the town doesn't see it: it learns at dawn who came
	 * back, and sees it then. {@code quiet} (Shift held): no angel, nothing said to the town, alive at once.
	 */
	public void revive(Actor actor, String name, boolean quiet) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			boolean wasDead = !seat.isAlive();
			session.game.revive(seat.id(), quiet);
			if (wasDead && seat.isAlive() && !quiet && !session.game.phase().isNight()) {
				// The cushion changes colour first; then the show, at their seat.
				flush();
				stage.revive(seatView(seat), 0);
			}
		});
	}

	public void execute(Actor actor, String name, boolean dies) {
		execute(actor, name, dies, null);
	}

	/**
	 * Executes a player. {@code style} picks the animation (see {@link ExecutionStyle});
	 * null uses the server's setting, which is usually "random".
	 */
	public void execute(Actor actor, String name, boolean dies, String style) {
		if (style != null && !style.isBlank() && ExecutionStyle.byId(style).isEmpty()) {
			error(actor, "There is no execution style \"" + style + "\". Choose one of: " + String.join(", ", ExecutionStyle.settingValues()) + ".");
			return;
		}
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			boolean wasAlive = seat.isAlive();
			if (dies) {
				// Something says they shouldn't die of it (a Devil's Advocate, a Sailor): a warning, and theirs to decide.
				RuleWarning.check(session.runner.executionWarnings(seat.id()), override);
			}
			session.game.execute(seat.id(), dies, override);
			ExecutionStyle shown = executionStyle(style);
			holdPublicLines(stage.executionOutcomeTicks(shown));
			flush();
			stage.execution(seatView(seat), wasAlive && !seat.isAlive(), shown);
		});
	}

	/**
	 * An execution is about to be shown: what the town is told of it (that they die, that night falls) waits until
	 * the show has reached its end, so that the chat doesn't give the ending away while everyone is watching it.
	 */
	private void holdPublicLines(int showTicks) {
		if (showTicks > 0) {
			holdPublicUntil = Math.max(holdPublicUntil, ticks + showTicks);
		}
	}

	/** The style asked for, or the one in the settings ("random" picks one each time). */
	// ======================================================= deaths in the night

	/**
	 * Dawn: whoever died in the night is shown dying at their seat, and whoever came back to life is shown coming
	 * back, if the settings say so and everyone is in the circle; if they're at home, it waits for the town square.
	 * Otherwise the Storyteller shows it with a button.
	 */
	private void dawn() {
		Set<Integer> aliveAtNightfall = session.game.aliveAtNightfall();
		session.nightDeaths = session.game.seats().stream()
			.filter(seat -> !seat.isAlive() && aliveAtNightfall.contains(seat.id()))
			.map(Seat::id).toList();
		session.nightRevivals = session.game.seats().stream()
			.filter(seat -> seat.isAlive() && !aliveAtNightfall.contains(seat.id()))
			.map(Seat::id).toList();
		session.nightDeathsShown = session.nightDeaths.isEmpty() && session.nightRevivals.isEmpty();
		if (!session.nightDeathsShown && settings.nightDeaths().automatic() && !session.atHome) {
			playNightDeaths(DAWN_PAUSE_TICKS);
		}
	}

	/** A pause after dawn breaks, before the first death is shown. */
	private static final int DAWN_PAUSE_TICKS = 40;
	/** How long each death in the night takes to show, so the next one starts after it. */
	static final int NIGHT_DEATH_TICKS = 100;

	/** How long a revival takes to show, so the next one starts after it. */
	static final int REVIVAL_TICKS = Shows.REVIVE_END + 8;

	/** Plays last night's deaths one after another, and then whoever came back to life. */
	private void playNightDeaths(int delay) {
		int at = delay;
		for (int seatId : session.nightDeaths) {
			Optional<Seat> seat = session.game.findSeat(seatId);
			if (seat.isPresent() && !seat.get().isAlive()) {
				stage.nightDeath(seatView(seat.get()), NightDeathStyle.choose(settings.nightDeaths().style(), random), at);
				at += NIGHT_DEATH_TICKS;
			}
		}
		for (int seatId : session.nightRevivals) {
			Optional<Seat> seat = session.game.findSeat(seatId);
			if (seat.isPresent() && seat.get().isAlive()) {
				stage.revive(seatView(seat.get()), at);
				at += REVIVAL_TICKS;
			}
		}
		session.nightDeathsShown = true;
	}

	/** The Storyteller shows last night's deaths, and who came back to life (again). */
	public void showNightDeaths(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (session.game.phase() != Phase.DAY || session.nightDeaths.isEmpty() && session.nightRevivals.isEmpty()) {
				throw new GameRuleException("Nobody died last night.");
			}
			playNightDeaths(0);
			reply(actor, Line.Kind.FEEDBACK, session.nightDeaths.isEmpty() ? "Showing who came back to life." : "Showing last night's deaths.");
		});
	}

	private ExecutionStyle executionStyle(String asked) {
		return ExecutionStyle.choose(asked != null && !asked.isBlank() ? asked : settings.executionStyle(), random);
	}

	public void closeVote(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.clock = null;
			session.game.closeVote();
		});
	}

	public void cancelVote(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.clock = null;
			session.game.cancelVote();
		});
	}

	// ======================================================= the day

	/** The day begins with discussion, timed if {@code seconds} > 0. */
	private void beginDiscussion(int seconds) {
		session.dayPart = DayPart.DISCUSSION;
		session.timerTicks = seconds > 0 ? seconds * VoteClock.TICKS_PER_SECOND : -1;
		session.timerTotal = session.timerTicks;
		session.timerName = null;
		session.dayTicks = 0;
		session.game.announce("Talk to anyone, privately or publicly" + (seconds > 0 ? " (" + duration(seconds) + ")." : "."));
	}

	/** Nominations open: everyone is seated, and kept seated until dusk. */
	private void beginNominations(int seconds, boolean announce) {
		session.dayPart = DayPart.NOMINATIONS;
		session.timerTicks = seconds > 0 ? seconds * VoteClock.TICKS_PER_SECOND : -1;
		session.timerTotal = session.timerTicks;
		session.timerName = null;
		session.dayTicks = 0;
		if (announce) {
			session.game.announce("Nominations are open" + (seconds > 0 ? " (" + duration(seconds) + ")" : "") + ". Take your seats.");
			soundToEveryone(Stage.Sound.NOMINATIONS_OPEN);
		}
		session.atHome = false;
		stage.seatEveryone(seatViews());
		toTownSquare();
	}

	/** The Storyteller ends the discussion early. */
	public void startNominations(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (session.game.phase() != Phase.DAY) {
				throw new GameRuleException("Nominations happen during the day.");
			}
			if (session.dayPart == DayPart.NOMINATIONS) {
				throw new GameRuleException("Nominations are already open.");
			}
			beginNominations(settings.day().nominationSeconds(), true);
		});
	}

	/** Sets how long is left of this part of the day (0 = no time limit). */
	public void setDayTimer(Actor actor, int seconds) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (session.game.phase() != Phase.DAY || session.dayPart == null) {
				throw new GameRuleException("The timer is for the day.");
			}
			if (seconds < 0 || seconds > 3600) {
				throw new GameRuleException("Choose a time from 0 to 60 minutes.");
			}
			session.timerTicks = seconds == 0 ? -1 : seconds * VoteClock.TICKS_PER_SECOND;
			session.timerTotal = session.timerTicks;
			String part = session.dayPart == DayPart.DISCUSSION ? "discussion" : "nominations";
			session.game.announce(seconds == 0 ? "No time limit for " + part + "." : duration(seconds) + " left for " + part + ".");
		});
	}

	/** Runs the day's timer and keeps players seated during nominations. */
	private void tickDay(Session s) {
		if (s.dayPart == null || s.game.phase() != Phase.DAY) {
			return;
		}
		s.dayTicks++;
		if (s.timerTicks > 0) {
			s.timerTicks--;
			if (s.timerTicks == 10 * VoteClock.TICKS_PER_SECOND) {
				soundToEveryone(Stage.Sound.TIMER_WARNING);
			}
			if (s.timerTicks == 0) {
				soundToEveryone(Stage.Sound.TIME_UP);
				if (s.dayPart == DayPart.DISCUSSION) {
					s.game.announce("Time's up.");
					beginNominations(settings.day().nominationSeconds(), true);
				} else {
					s.game.announce("The time for nominations is up.");
				}
				flush();
				return;
			}
		}
		if (s.dayTicks % VoteClock.TICKS_PER_SECOND == 0) {
			if (s.dayPart == DayPart.NOMINATIONS && !s.atHome) {
				stage.keepSeated(seatViews());
			}
			Stage.View view = stageView();
			if (!view.equals(lastView)) {
				lastView = view;
				stage.show(view);
			}
		}
	}

	/** "Discussion 4:32", "Nominations 1:05", "Nominations: time's up" or "Day 2". */
	private String dayText() {
		Session s = session;
		if (s.dayPart == null) {
			return "Day " + s.game.day();
		}
		String part = s.dayPart == DayPart.DISCUSSION ? "Discussion" : "Nominations";
		if (s.timerTicks < 0) {
			return part;
		}
		return s.timerTicks == 0 ? part + ": time's up" : part + " " + clock(secondsLeft(s));
	}

	/** Whole seconds left on the day's timer (rounded up), or -1 for no limit. */
	static int secondsLeft(Session s) {
		return s.timerTicks < 0 ? -1 : (s.timerTicks + VoteClock.TICKS_PER_SECOND - 1) / VoteClock.TICKS_PER_SECOND;
	}

	static String clock(int seconds) {
		return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
	}

	private static String duration(int seconds) {
		if (seconds % 60 == 0) {
			int minutes = seconds / 60;
			return minutes + " minute" + (minutes == 1 ? "" : "s");
		}
		return clock(seconds);
	}

	/** Starts the voting clock: a countdown, then the hand goes round from the player after the nominee. */
	public void startClock(Actor actor) {
		startClock(actor, true);
	}

	/** The Storyteller marks a player for execution, or (with a blank name) clears the mark. */
	public void mark(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.markForExecution(name == null || name.isBlank() ? null : seatNamed(name).id());
		});
	}

	/**
	 * Starts the voting clock: after a countdown ({@code countdown}, the seconds in the settings), or at once.
	 */
	public void startClock(Actor actor, boolean countdown) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			if (game.currentVote().isEmpty()) {
				throw new GameRuleException("Nobody has been nominated.");
			}
			if (session.clock != null) {
				throw new GameRuleException("The clock is already running.");
			}
			Settings.Vote vote = settings.vote();
			session.clock = new VoteClock(game.votingOrder(), vote.moveTicks(), vote.pauseTicks(), countdown ? vote.countdownSeconds() : 0);
			game.announce("The vote begins. The clock hand starts at " + game.seat(game.currentVote().get().nomineeSeatId()).name()
				+ " and goes clockwise; raise your hand before it reaches you.");
			stage.seatEveryone(seatViews());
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
			if (!heldPublic.isEmpty() && ticks >= holdPublicUntil) {
				// The show has reached its end: now the chat says it too.
				List<String> due = List.copyOf(heldPublic);
				heldPublic.clear();
				if (session != null) {
					due.forEach(text -> audienceIds().forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, text))));
				}
			}
			if (stage.audienceChanged()) {
				// A show has begun or ended for someone: their computer is told, for the show's lens.
				pushStates();
			}
			Session s = session;
			if (s == null) {
				return;
			}
			if (!s.revealsDue.isEmpty()) {
				List<Integer> turned = s.revealsDue.entrySet().stream().filter(due -> due.getValue() <= ticks).map(Map.Entry::getKey).toList();
				if (!turned.isEmpty()) {
					// A token turns over: in everyone's grimoire as over its seat.
					turned.forEach(id -> {
						s.revealsDue.remove(id);
						s.revealing.remove(id);
						s.revealedSeats.add(id);
					});
					pushStates();
				}
			}
			tickDay(s);
			trackDoors(s);
			if (s.clock == null) {
				return;
			}
			Nomination vote = s.game.currentVote().orElse(null);
			if (vote == null) {
				s.clock = null;
				flush();
				return;
			}
			List<VoteClock.Event> events = s.clock.tick(seatId -> vote.raisedHands().contains(seatId));
			if (events.isEmpty()) {
				return;
			}
			for (VoteClock.Event event : events) {
				switch (event) {
					case VoteClock.Event.Countdown c -> soundToEveryone(Stage.Sound.COUNTDOWN);
					case VoteClock.Event.Moving m -> {
						if (m.index() == 0) {
							soundToEveryone(Stage.Sound.COUNTDOWN_GO);
						}
					}
					case VoteClock.Event.Locked l -> {
						s.game.lockHand(l.seatId());
						soundToEveryone(l.counted() ? Stage.Sound.VOTE_COUNTED : Stage.Sound.VOTE_NOT_COUNTED);
					}
					case VoteClock.Event.Finished f -> {
						s.lastCount = voteNumbers(vote);
						s.clock = null;
						soundToEveryone(Stage.Sound.CLOCK_DONE);
						s.game.closeVote();
					}
				}
			}
			flush();
		} catch (RuntimeException e) {
			if (session != null) {
				session.clock = null;
				messenger.send(session.storyteller, Line.of(Line.Kind.ERROR, "The voting clock stopped: " + e.getMessage()));
			}
			errorLog.accept("Clocktower voting clock failed", e);
		}
	}

	/** Moves the circle to where the Storyteller is standing, and saves it in settings.json. */
	public void setCircle(Actor actor, String dimension, double x, double y, double z) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to place the circle (clocktower:storyteller).");
			}
			applySettings(settings.withCircle(settings.circle().at(dimension, Math.floor(x) + 0.5, Math.floor(y), Math.floor(z) + 0.5)));
			reply(actor, Line.Kind.FEEDBACK, "The circle is centred here (radius "
				+ CircleStage.num(settings.circle().radiusFor(session == null ? 8 : session.game.seats().size())) + ").");
			if (session != null) {
				flush();
				stage.seatEveryone(seatViews());
			}
		});
	}

	/**
	 * Changes settings from the grimoire's settings screen, e.g. {@code {"vote": {"moveSeconds": 1}}},
	 * and saves them to settings.json. They apply at once: a clock that is counting takes the new
	 * speed from the hand's next move. During a game only its Storyteller may change them.
	 */
	public void updateSettings(Actor actor, com.google.gson.JsonObject changes) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to change Clocktower's settings (clocktower:storyteller).");
			}
			if (session != null && session.game.phase() != Phase.ENDED && !isStoryteller(actor)) {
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
			if (session != null && session.clock != null) {
				session.clock.setTiming(settings.vote().moveTicks(), settings.vote().pauseTicks());
			}
			reply(actor, Line.Kind.FEEDBACK, "Settings saved.");
		});
	}

	/** Uses new settings: saves settings.json and rebuilds what the world shows. */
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

	/** Where the actor stands, rounded to the middle of the block, in the circle's dimension. */
	private Settings.Pos standingPlace(Actor actor, String what) {
		Players.Location at = players.locationOf(actor.id())
			.orElseThrow(() -> new GameRuleException("Couldn't tell where you are standing."));
		if (!settings.circle().placed()) {
			throw new GameRuleException("Build the circle first (stand in the town square and press \"Build circle here\").");
		}
		if (!at.dimension().equals(settings.circle().dimension())) {
			throw new GameRuleException(what + " must be in the same dimension as the circle (" + settings.circle().dimension() + ").");
		}
		return new Settings.Pos(Math.floor(at.x()) + 0.5, Math.floor(at.y()), Math.floor(at.z()) + 0.5);
	}

	/** Where the actor stands, as a home spot: it keeps the way they look, for whoever is sent there. */
	private Settings.Pos homeHere(Actor actor) {
		Settings.Pos spot = standingPlace(actor, "A home");
		return players.locationOf(actor.id()).map(at -> spot.facing(at.yaw())).orElse(spot);
	}

	/** Where seats and homes are numbered: the seat's position in the circle. */
	private int seatIndex(Seat seat) {
		return session.game.seats().indexOf(seat);
	}

	/** Seat N (in the circle's order) sits where the Storyteller stands: on any map, not only on the circle. */
	public void placeSeat(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			int index = seatIndex(seat);
			applySettings(settings.withCircle(settings.circle().withSeat(index, standingPlace(actor, "A seat"))));
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (index + 1) + " is here now (" + seat.name() + " sits in it).");
			flush();
			stage.seatEveryone(seatViews());
		});
	}

	/** The home of seat N's player is where the Storyteller stands. */
	public void placeHome(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			int index = seatIndex(seat);
			applySettings(settings.withCircle(settings.circle().withHome(index, homeHere(actor))));
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (index + 1) + "'s home spot is here: whoever sits in seat " + (index + 1)
				+ " is sent here, looking the way you look now.");
		});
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
					applySettings(settings.withCircle(settings.circle().withSeat(index, clear ? null : standingPlace(actor, "A seat"))));
					reply(actor, Line.Kind.FEEDBACK, clear ? seat + " is on the circle again." : seat + " is here now.");
					flush();
					stage.seatEveryone(seatViews());
				}
				case "home" -> {
					applySettings(settings.withCircle(settings.circle().withHome(index, clear ? null : homeHere(actor))));
					reply(actor, Line.Kind.FEEDBACK, clear ? seat + " has no home spot now."
						: seat + "'s home spot is here: its player is sent here, looking the way you look now.");
				}
				case "door" -> {
					Settings.Door door = clear ? null : doorHere(actor, "A door");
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
			stage.seatEveryone(seatViews());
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
			session.atHome = true;
			stage.sendHome(seatViews());
			session.game.announce("Everyone goes home.");
			if (!homeless.isEmpty()) {
				reply(actor, Line.Kind.WARNING, "These seats have no home spot, so their players stayed put: " + String.join(", ", homeless) + ".");
			}
			// Each player is now inside their own home. At night a home is a private voice group: nobody hears anyone
			// until they walk out of their door, or the town square. By day a home is only a house.
			List<String> silent = new ArrayList<>();
			for (int i = 0; i < seats.size(); i++) {
				Seat seat = seats.get(i);
				Optional<UUID> id = playerUuid(seat);
				if (id.isEmpty()) {
					continue;
				}
				// (A player with no home spot stays where they stand, but is at home all the same: alone, as at night.)
				if (settings.circle().home(i) != null) {
					movedByTheMod(id.get());
				}
				session.insideOf.put(id.get(), homeGroup(seat));
				syncVoice(session, id.get());
				if (voice.available() && isOpen(session, homeGroup(seat)) && !session.doorVoice.containsKey(id.get())) {
					silent.add(seat.name());
				}
			}
			if (voice.available()) {
				syncAllFollowers();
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

	private static String placeKey(Settings.Place place) {
		return "place:" + place.name().toLowerCase(Locale.ROOT);
	}

	/** What a place is called: "Seat 3's home (Papa)", "Graveyard". */
	private String placeName(Session s, String key) {
		if (key.startsWith("home:")) {
			int number;
			try {
				number = Integer.parseInt(key.substring(5));
			} catch (NumberFormatException e) {
				return "A home";
			}
			List<Seat> seats = s.game.seats();
			Seat seat = number >= 1 && number <= seats.size() ? seats.get(number - 1) : null;
			return "Seat " + number + "'s home" + (seat == null || seat.isEmpty() ? "" : " (" + seat.name() + ")");
		}
		return settings.town().places().stream().filter(place -> placeKey(place).equals(key)).map(Settings.Place::name)
			.findFirst().orElse("A place");
	}

	/** A home is a private voice group at night; a public place by day. Before and after the game, nothing is. */
	static boolean isOpen(Session s, String key) {
		Phase phase = s.game.phase();
		return key.startsWith("home:") ? phase.isNight() : phase == Phase.DAY;
	}

	/** The mod is teleporting this person: their jump isn't theirs, and isn't a walk through any door. */
	private void movedByTheMod(UUID person) {
		if (session != null) {
			session.lastSeen.remove(person);
			session.jumpExpected.put(person, ticks + 20);
		}
	}

	/** Someone the mod has just teleported is now inside {@code place} (or, with null, in the open). */
	private void arrivedInside(UUID person, String place) {
		movedByTheMod(person);
		if (place == null) {
			session.insideOf.remove(person);
		} else {
			session.insideOf.put(person, place);
		}
		syncVoice(session, person);
		syncAllFollowers();
	}

	/**
	 * Every tick: who has walked through a door since the last one. Going in puts them inside that place; coming out,
	 * back in the open. Followed are the players in the game who are online, and the Storyteller. A jump too long to
	 * be a walk, that the mod didn't make itself (a command, respawning), takes them out of wherever they were.
	 */
	private void trackDoors(Session s) {
		Map<UUID, String> before = new HashMap<>(s.insideOf);
		walkThroughDoors(s);
		if (!before.equals(s.insideOf)) {
			// Who is inside what is marked on the Storyteller's grimoire: it is told as someone walks in or out.
			pushStates();
		}
	}

	private void walkThroughDoors(Session s) {
		Settings.Town town = settings.town();
		if (!s.syncAgainAt.isEmpty()) {
			for (UUID person : List.copyOf(s.syncAgainAt.keySet())) {
				if (ticks >= s.syncAgainAt.get(person)) {
					s.syncAgainAt.remove(person);
					syncVoice(s, person);
				}
			}
		}
		if (town.isEmpty() || !settings.circle().placed()) {
			return;
		}
		List<Seat> seats = s.game.seats();
		List<UUID> people = new ArrayList<>();
		seats.stream().filter(Seat::isConnected).forEach(seat -> playerUuid(seat).ifPresent(people::add));
		if (s.storytellerOnline) {
			people.add(s.storyteller);
		}
		for (UUID person : people) {
			Players.Location now = players.locationOf(person).orElse(null);
			if (now == null) {
				s.lastSeen.remove(person);
				continue;
			}
			Players.Location before = s.lastSeen.put(person, now);
			if (before == null) {
				continue;
			}
			double jump = Math.sqrt(Math.pow(now.x() - before.x(), 2) + Math.pow(now.y() - before.y(), 2) + Math.pow(now.z() - before.z(), 2));
			if (!before.dimension().equals(now.dimension()) || jump > Doors.MAX_STEP) {
				if (ticks > s.jumpExpected.getOrDefault(person, -1L) && s.insideOf.remove(person) != null) {
					syncVoice(s, person);
				}
				continue;
			}
			if (!now.dimension().equals(settings.circle().dimension())) {
				continue;
			}
			if (leftAnotherWay(s, person, before, now)) {
				s.insideOf.remove(person);
				syncVoice(s, person);
			}
			for (int i = 0; i < seats.size(); i++) {
				crossed(s, person, homeGroup(seats.get(i)), Doors.crossing(town.door(i), before, now));
			}
			for (Settings.Place place : town.places()) {
				crossed(s, person, placeKey(place), Doors.crossing(place.door(), before, now));
			}
		}
	}

	/** Further than this from a place's door (in blocks), nobody is inside it any more, however they got out. */
	static final double LEFT_BEHIND = 32;

	/**
	 * Whether someone who is inside a place has left it without walking out of its door: their eyes went into
	 * something solid on this step (a spectator flying out through a wall or the roof), or they are a long way from
	 * the door.
	 */
	private boolean leftAnotherWay(Session s, UUID person, Players.Location before, Players.Location now) {
		String place = s.insideOf.get(person);
		if (place == null) {
			return false;
		}
		Settings.Door door = doorOf(place);
		if (door != null && Math.hypot(now.x() - door.x(), now.z() - door.z()) > LEFT_BEHIND) {
			return true;
		}
		double length = Math.sqrt(Math.pow(now.x() - before.x(), 2) + Math.pow(now.y() - before.y(), 2) + Math.pow(now.z() - before.z(), 2));
		int parts = Math.max(1, (int) Math.ceil(length / 0.2));
		for (int i = 1; i <= parts; i++) {
			double t = (double) i / parts;
			if (players.solidAt(now.dimension(), before.x() + (now.x() - before.x()) * t,
				before.y() + before.eyes() + (now.y() + now.eyes() - before.y() - before.eyes()) * t,
				before.z() + (now.z() - before.z()) * t)) {
				return true;
			}
		}
		return false;
	}

	private void crossed(Session s, UUID person, String place, Doors.Crossing crossing) {
		if (crossing == Doors.Crossing.IN) {
			if (!place.equals(s.insideOf.put(person, place))) {
				syncVoice(s, person);
			}
		} else if (crossing == Doors.Crossing.OUT && place.equals(s.insideOf.get(person))) {
			s.insideOf.remove(person);
			syncVoice(s, person);
		}
	}

	/** Everyone who is inside a place, or in a group a door put them in: looked at again (night fell, day broke). */
	private void syncEveryDoor(Session s) {
		Set<UUID> people = new LinkedHashSet<>(s.insideOf.keySet());
		people.addAll(s.doorVoice.keySet());
		people.forEach(person -> syncVoice(s, person));
		if (!people.isEmpty() && voice.available()) {
			syncAllFollowers();
		}
	}

	/**
	 * Puts a person's voice where their feet are: in the private group of the place they are inside, if it is one
	 * now (a home at night, a public place by day); otherwise out of the group a door had put them in. A group the
	 * Storyteller put them in by hand is left alone.
	 */
	private void syncVoice(Session s, UUID person) {
		String inside = s.insideOf.get(person);
		String wanted = inside != null && isOpen(s, inside) ? inside : null;
		String has = s.doorVoice.get(person);
		if (Objects.equals(wanted, has)) {
			return;
		}
		if (!voice.available()) {
			s.doorVoice.remove(person);
			return;
		}
		if (wanted != null) {
			String name = placeName(s, wanted);
			if (voice.join(person, wanted, name)) {
				s.doorVoice.put(person, wanted);
				stage.actionBar(person, name + ": only those inside hear you");
			} else {
				s.doorVoice.remove(person);
			}
		} else {
			s.doorVoice.remove(person);
			voice.leave(person);
			stage.actionBar(person, "You are back in the open");
		}
	}

	/**
	 * The doorway the Storyteller stands in: the house is on the side they are looking at, and the doorway is as wide as
	 * the gap they stand in (a double door is two blocks, a gate may be more), measured to the walls on either side.
	 */
	private Settings.Door doorHere(Actor actor, String what) {
		Players.Location at = players.locationOf(actor.id())
			.orElseThrow(() -> new GameRuleException("Couldn't tell where you are standing."));
		Settings.Pos spot = standingPlace(actor, what);
		String inside = Doors.sideFacing(at.yaw());
		double[] in = Doors.towards(inside);
		// Along the doorway, to the Storyteller's left and right.
		double[] along = {-in[1], in[0]};
		int before = openBeside(at, spot, along, -1);
		int after = openBeside(at, spot, along, 1);
		if (1 + before + after > Settings.WIDEST_DOOR) {
			// Too wide to be a doorway (a street between two houses): just the block they stand in, as it would be in the open.
			before = 0;
			after = 0;
		}
		double shift = (after - before) / 2.0;
		return new Settings.Door(spot.x() + along[0] * shift, spot.y(), spot.z() + along[1] * shift, inside, 1 + before + after);
	}

	/** How far to each side of the Storyteller a doorway's wall is looked for. */
	private static final int DOOR_REACH = Settings.WIDEST_DOOR - 1;

	/**
	 * How many blocks beside the Storyteller a person could also walk through, up to the wall. With no wall within
	 * reach on that side it isn't a doorway's edge at all (they stand in the open, or on the step): none.
	 */
	private int openBeside(Players.Location at, Settings.Pos spot, double[] along, int way) {
		for (int n = 1; n <= DOOR_REACH; n++) {
			if (!players.fits(at.dimension(), spot.x() + along[0] * way * n, at.y(), spot.z() + along[1] * way * n)) {
				return n - 1;
			}
		}
		return 0;
	}

	/** A doorway of more than one block says so when it is set (a double door was seen): ", 2 wide". */
	private static String wide(Settings.Door door) {
		return door.width() > 1 ? ", " + door.width() + " wide" : "";
	}

	/** The door of seat N's home is where the Storyteller stands, with the house on the side they are looking at. */
	public void placeDoor(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			int index = seatIndex(seat);
			Settings.Door door = doorHere(actor, "A door");
			applySettings(settings.withTown(settings.town().withDoor(index, door)));
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (index + 1) + "'s door is here" + wide(door) + "; the home is to the " + door.inside()
				+ ". Whoever walks in at night is in its private voice group.");
		});
	}

	public void removeDoor(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			applySettings(settings.withTown(settings.town().withDoor(seatIndex(seat), null)));
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (seatIndex(seat) + 1) + "'s home has no door now.");
		});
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
			Settings.Door door = doorHere(actor, "A place's door");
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
			String key = placeKey(place);
			applySettings(settings.withTown(settings.town().withoutPlace(place.name())));
			// Whoever was inside it is in the open again.
			for (UUID person : List.copyOf(session.insideOf.keySet())) {
				if (key.equals(session.insideOf.get(person))) {
					session.insideOf.remove(person);
					syncVoice(session, person);
				}
			}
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

	/** The key of the home of a seat: by the seat's number in the circle (1 is the first), as its home spot and door are. */
	private String homeGroup(Seat seat) {
		return "home:" + (session.game.seats().indexOf(seat) + 1);
	}

	/** Everyone back in the circle: out of their voice groups, so they hear each other again. */
	private void toTownSquare() {
		// Nobody is inside anything any more.
		session.insideOf.clear();
		session.doorVoice.clear();
		session.game.seats().forEach(seat -> playerUuid(seat).ifPresent(this::movedByTheMod));
		if (!voice.available()) {
			return;
		}
		session.game.seats().forEach(seat -> playerUuid(seat).ifPresent(voice::leave));
		voice.leave(session.storyteller);
		session.following.keySet().forEach(voice::leave);
	}

	private void requireVoice() {
		if (!voice.available()) {
			throw new GameRuleException("Simple Voice Chat isn't running on this server.");
		}
	}

	/** The Storyteller joins the voice group a player is in, to listen in on their home. */
	public void joinVoiceGroupOf(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireVoice();
			Seat seat = seatNamed(name);
			UUID group = playerUuid(seat).flatMap(voice::groupOf)
				.orElseThrow(() -> new GameRuleException(seat.name() + " isn't in a voice group."));
			if (!voice.joinGroup(actor.id(), group)) {
				throw new GameRuleException("You aren't connected to voice chat.");
			}
			session.doorVoice.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You're in " + seat.name() + "'s voice group.");
		});
	}

	/** The Storyteller leaves whatever voice group they are in. */
	public void leaveVoiceGroup(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireVoice();
			voice.leave(actor.id());
			session.doorVoice.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You left your voice group.");
		});
	}

	/** The Storyteller lets one player into another's voice group (two players talking at night, say). */
	public void bringIntoVoiceGroup(Actor actor, String guestName, String hostName) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireVoice();
			Seat guest = seatNamed(guestName);
			Seat host = seatNamed(hostName);
			if (guest.id() == host.id()) {
				throw new GameRuleException("Choose someone else to join " + host.name() + ".");
			}
			UUID group = playerUuid(host).flatMap(voice::groupOf)
				.orElseThrow(() -> new GameRuleException(host.name() + " isn't in a voice group."));
			UUID guestId = playerUuid(guest).orElseThrow(() -> new GameRuleException(guest.name() + " isn't using voice chat."));
			if (!voice.joinGroup(guestId, group)) {
				throw new GameRuleException(guest.name() + " isn't using voice chat.");
			}
			session.doorVoice.remove(guestId);
			syncFollowersOf(guestId, group);
			reply(actor, Line.Kind.FEEDBACK, guest.name() + " is in " + host.name() + "'s voice group.");
		});
	}

	/**
	 * Voice chat says a player joined a group (or left one: {@code group} null). Whoever follows them goes with
	 * them. Called by the voice chat glue on the server thread.
	 */
	public void voiceGroupChanged(UUID player, UUID group) {
		if (session == null || !voice.available()) {
			return;
		}
		syncFollowersOf(player, group);
	}

	private void syncFollowersOf(UUID player, UUID group) {
		session.following.forEach((follower, seatId) -> {
			Optional<UUID> followed = session.game.findSeat(seatId).flatMap(Controller::playerUuid);
			if (followed.isPresent() && followed.get().equals(player) && !follower.equals(player)) {
				moveFollower(follower, group);
			}
		});
	}

	private void syncAllFollowers() {
		session.following.forEach((follower, seatId) -> session.game.findSeat(seatId).flatMap(Controller::playerUuid)
			.ifPresent(followed -> moveFollower(follower, voice.groupOf(followed).orElse(null))));
	}

	private void moveFollower(UUID follower, UUID group) {
		if (group == null) {
			voice.leave(follower);
		} else if (!voice.groupOf(follower).equals(Optional.of(group))) {
			voice.joinGroup(follower, group);
		}
	}

	/** What the game has this person inside of right now (a home, a place), if anything. */
	public Optional<String> insideOf(UUID person) {
		return session == null ? Optional.empty() : Optional.ofNullable(session.insideOf.get(person));
	}

	/**
	 * The Storyteller teleports to a player, to wake them or talk to them: to where they are if they're online,
	 * otherwise to their home, otherwise to their seat.
	 */
	public void teleportTo(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			Optional<Players.Location> at = playerUuid(seat).flatMap(players::locationOf);
			int index = session.game.seats().indexOf(seat);
			Settings.Pos home = settings.circle().home(index);
			String theirHome = homeGroup(seat);
			String inside = playerUuid(seat).map(session.insideOf::get).orElse(null);
			if (at.isPresent()) {
				// A player who is at home is visited at their home's spot; anyone else, where they are. Never on top of
				// them: in front of their seat if they sit in the circle, beside them otherwise, and looking at them.
				// Either way the Storyteller is then inside whatever the player is inside, and in its voice group.
				Players.Location them = at.get();
				boolean atHome = theirHome.equals(inside) && home != null;
				boolean onTheSpot = atHome && Math.hypot(them.x() - home.x(), them.z() - home.z()) < 1;
				if (atHome && !onTheSpot) {
					stage.teleport(actor.id(), settings.circle().dimension(), home.x(), home.y(), home.z(),
						CircleStage.yawToward(them.x() - home.x(), them.z() - home.z()));
				} else if (!atHome && stage.atSeat(seatView(seat), them.dimension(), them.x(), them.z())) {
					stage.teleportToSeat(actor.id(), seatView(seat));
				} else {
					double[] spot = besideThem(them, doorOf(inside));
					if (spot == null) {
						// Nowhere to stand around them: where they are, as a last resort.
						stage.teleport(actor.id(), them.dimension(), them.x(), them.y(), them.z());
					} else {
						stage.teleport(actor.id(), them.dimension(), spot[0], spot[1], spot[2],
							CircleStage.yawToward(them.x() - spot[0], them.z() - spot[2]));
					}
				}
				arrivedInside(actor.id(), inside);
				reply(actor, Line.Kind.FEEDBACK, atHome ? "You're at seat " + (index + 1) + "'s home, with " + seat.name() + "." : "You're with " + seat.name() + ".");
				return;
			}
			if (home != null) {
				stage.teleport(actor.id(), settings.circle().dimension(), home.x(), home.y(), home.z());
				arrivedInside(actor.id(), theirHome);
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " is offline: you're at seat " + (index + 1) + "'s home.");
				return;
			}
			if (!settings.circle().placed()) {
				throw new GameRuleException(seat.name() + " is offline and has no home, and the circle isn't built.");
			}
			stage.teleportToSeat(actor.id(), seatView(seat));
			arrivedInside(actor.id(), null);
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is offline: you're at their seat.");
		});
	}

	/** How far from a player the Storyteller lands when going to them: near enough to talk to, not on top of them. */
	static final double VISIT_DISTANCE = 1.5;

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
			if (players.fits(dimension, x, y + step, z) && players.hasFloor(dimension, x, y + step, z)) {
				return OptionalDouble.of(y + step);
			}
		}
		return OptionalDouble.empty();
	}

	/** Whether nothing solid stands between a person and a spot beside them (a wall, a closed door, a fence). */
	private boolean clearBetween(Players.Location them, double x, double y, double z) {
		double height = Math.max(them.y(), y);
		for (double part : new double[] {0.25, 0.5, 0.75}) {
			if (!players.fits(them.dimension(), them.x() + (x - them.x()) * part, height, them.z() + (z - them.z()) * part)) {
				return false;
			}
		}
		return true;
	}

	/** The door of a place someone is inside ("home:3", "place:church"), if it has one. */
	private Settings.Door doorOf(String place) {
		if (place == null) {
			return null;
		}
		List<Seat> seats = session.game.seats();
		for (int i = 0; i < seats.size(); i++) {
			if (homeGroup(seats.get(i)).equals(place)) {
				return settings.town().door(i);
			}
		}
		for (Settings.Place p : settings.town().places()) {
			if (placeKey(p).equals(place)) {
				return p.door();
			}
		}
		return null;
	}

	/** The Storyteller takes a dead player's vote token: their ghost vote counts as spent. */
	public void takeGhostVote(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.takeGhostVote(seatNamed(name).id());
		});
	}

	/** The Storyteller gives a dead player back their ghost vote. */
	public void giveGhostVote(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.giveGhostVote(seatNamed(name).id());
		});
	}

	/** Moves the circle to where the actor is standing. */
	public void setCircleHere(Actor actor) {
		Optional<Players.Location> at = players.locationOf(actor.id());
		if (at.isEmpty()) {
			error(actor, "Couldn't tell where you are standing.");
			return;
		}
		setCircle(actor, at.get().dimension(), at.get().x(), at.get().y(), at.get().z());
	}

	/** Puts every player back on their cushion. */
	public void seatEveryone(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!settings.circle().placed()) {
				throw new GameRuleException("Place the circle first: stand in the middle and press \"Build the circle here\".");
			}
			session.atHome = false;
			stage.seatEveryone(seatViews());
			toTownSquare();
			// Deaths that happened while everyone was at home are shown now everyone is back.
			if (!session.nightDeathsShown && settings.nightDeaths().automatic() && session.game.phase() == Phase.DAY) {
				playNightDeaths(DAWN_PAUSE_TICKS);
			}
		});
	}

	public void addToken(Actor actor, String name, String label, String effect) {
		addToken(actor, name, label, effect, null);
	}

	/**
	 * Places a reminder token by a player. {@code source} is the character the token belongs to
	 * (its picture comes from that character), or null/empty for a custom token (any text).
	 */
	public void addToken(Actor actor, String name, String label, String effect, String source) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			String sourceId = source == null || source.isBlank() ? "" : character(source).id();
			ReminderToken token = session.game.placeReminder(sourceId, requireText(label), seat.id(), effect(effect));
			reply(actor, Line.Kind.FEEDBACK, "Token " + token.id() + " \"" + token.label() + "\" placed on " + seat.name() + ".");
		});
	}

	public void removeToken(Actor actor, int tokenId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.removeReminder(tokenId);
			reply(actor, Line.Kind.FEEDBACK, "Token " + tokenId + " removed.");
		});
	}

	public void moveToken(Actor actor, int tokenId, String seatName) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.moveReminder(tokenId, seatNamed(seatName).id());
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

	public void confirmWin(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.game.confirmWin();
			flush();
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
			flush();
			gameOver();
		});
	}

	/**
	 * The game is over, and the grimoire is about to be opened, as in the app: everyone becomes a spectator with a
	 * stand-in in their seat, and a token lies face down over every seat. Who won isn't shown yet, nor anybody's
	 * character: the Storyteller shows the result when they choose ({@link #showResult}), and each player with a click
	 * ({@link #reveal}) or all the rest at once ({@link #revealAll}).
	 */
	private void gameOver() {
		if (session.game.result().isEmpty()) {
			return;
		}
		session.atHome = false;
		toTownSquare();
		stage.revealBegins(session.game.seats().stream().filter(Seat::hasRole).map(this::seatView).toList());
		audienceIds().forEach(id -> stage.title(id, "Grimoire reveal", "The game has ended", "gold", CircleStage.OVER_WORDS));
		messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER,
			"Reveal the game result and each player by clicking on their token in your grimoire. \"Remaining players\" shows all"
				+ " the rest. Until you have shown anything, \"Cancel\" takes the ending back."));
	}

	/**
	 * The Storyteller takes the ending back, as the app's Cancel does: only until anything of it has been shown (who
	 * won, or anyone's character). The game goes on from the phase it was in, and everyone sits down again.
	 */
	public void cancelReveal(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			if (!session.revealedSeats.isEmpty() || !session.revealing.isEmpty() || session.game.resultAnnounced()) {
				throw new GameRuleException("Part of the ending has been shown already: it can't be taken back. Close the game when you are done.");
			}
			session.game.cancelEnding();
			if (session.game.phase().isNight() && session.nightStep == null) {
				// Back in the night with the helper on no step: on the first one that is still to do.
				advanceNight();
			}
			// Everything of the ending goes from the square, everyone gets their game mode back, and the circle is laid again.
			stage.revealCancelled();
			flush();
			stage.seatEveryone(session.game.seats().stream().map(this::seatView).toList());
			reply(actor, Line.Kind.FEEDBACK, "The ending is taken back: the game goes on (" + phaseText(session.game) + ").");
		});
	}

	/** After the game: tells everyone who won, with the ending in the square and across their screens. */
	public void showResult(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			if (!session.game.announceResult()) {
				throw new GameRuleException("Everyone has been told who won already.");
			}
			flush();
			dev.clocktower.core.GameResult result = session.game.result().orElseThrow();
			boolean good = result.winner() == Team.GOOD;
			stage.gameOver(good);
			// Across everyone's screen as the app writes it over its table: the side, and "HAS WON!" under it.
			audienceIds().forEach(id -> stage.title(id, Shows.sideWord(good), Shows.HAS_WON, Shows.sideColour(good), CircleStage.RESULT_WORDS));
		});
	}

	/** After the game: shows everyone a player's character (the Storyteller clicked them in the grimoire). */
	public void reveal(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			Seat seat = seatNamed(name);
			if (!revealSeat(seat, 0)) {
				throw new GameRuleException(seat.name() + "'s character has been shown already.");
			}
		});
	}

	/** After the game: shows everyone every character that hasn't been shown yet, one after another round the circle. */
	public void revealAll(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireEnded();
			int delay = 0;
			for (Seat seat : session.game.seats()) {
				if (revealSeat(seat, delay)) {
					delay += REVEAL_GAP_TICKS;
				}
			}
			if (delay == 0) {
				throw new GameRuleException("Every character has been shown already.");
			}
		});
	}

	/**
	 * When the remaining players are revealed, each reveal starts this long after the one before: one at a time round
	 * the circle, as in the app, but slower. A figure's light lands, and it starts to act its character out, just as
	 * the one before finishes and shows its side: every emote has its moment.
	 */
	public static final int REVEAL_GAP_TICKS = Shows.EMOTE_TO;
	/** A token turns over this long after its reveal begins: when the light lands on its seat. */
	public static final int REVEAL_TURNS = Shows.REVEAL_LAND;

	private void requireEnded() {
		if (session.game.phase() != Phase.ENDED) {
			throw new GameRuleException("Characters are revealed when the game is over. (Declare a winner first.)");
		}
	}

	/**
	 * For the Storyteller who closes a game: how many players' characters were never shown to everyone, as the end of
	 * a line, or nothing.
	 */
	private String untold(Game game) {
		long hidden = game.seats().stream().filter(seat -> seat.hasRole() && !session.revealedSeats.contains(seat.id())
			&& !session.revealing.contains(seat.id())).count();
		if (hidden == 0) {
			return "";
		}
		if (game.phase() != Phase.ENDED) {
			// Closed without a winner: there was no reveal to make.
			return " Nobody's character was shown: to reveal them, use \"Reveal Grimoire\", then click their tokens.";
		}
		return " The players were not shown " + (hidden == 1 ? "one player's character" : hidden + " players' characters") + ".";
	}

	/** The character a seat secretly is as well: the one that isn't dealt (the Drunk) whose reminder token is beside it. */
	private Optional<RoleDefinition> secretCharacter(Seat seat) {
		return session.game.remindersOn(seat.id()).stream()
			.map(token -> data.registry().find(token.sourceRoleId()).orElse(null))
			.filter(role -> role != null && role.neverDealt()).findFirst();
	}

	/**
	 * Shows everyone a seat's character: in their grimoires, and with the show at the seat. Nothing is written in the
	 * chat: a reveal is what the Storyteller clicks, there to be seen, not a list to scroll back through. False if it
	 * was shown already (or is being).
	 *
	 * <p>The token turns over in the grimoires when it does over the seat: when the reveal's light lands there. So
	 * "Remaining players" turns them over one after another, as the app does, not all at once.
	 */
	private boolean revealSeat(Seat seat, int delay) {
		if (!seat.hasRole() || session.revealedSeats.contains(seat.id()) || !session.revealing.add(seat.id())) {
			return false;
		}
		session.revealsDue.put(seat.id(), (long) ticks + delay + REVEAL_TURNS);
		String shown = secretCharacter(seat).map(role -> role.name() + " (" + seat.trueRole().name() + ")").orElse(seat.trueRole().name());
		// A Drunk who believed they were the Chef is shown, and acted out, as the Drunk.
		RoleDefinition acted = secretCharacter(seat).orElse(seat.trueRole());
		stage.reveal(seatView(seat), acted.id(), shown, acted.type().name().toLowerCase(Locale.ROOT), seat.team() == Team.GOOD, delay);
		return true;
	}

	// ================================================== connections

	/** A player joined the server: they're marked connected and caught up. */
	public void playerJoined(UUID playerId, String name) {
		lastState.remove(playerId);
		stage.playerJoined(playerId);
		Actor actor = new Actor(playerId, name, false);
		run(actor, () -> {
			if (session == null) {
				return;
			}
			Game game = session.game;
			if (playerId.equals(session.storyteller)) {
				session.storytellerOnline = true;
				game.announce("The Storyteller is back.");
				reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of the current game (" + phaseText(game)
					+ "). Press G to open your grimoire.");
				giveItems();
				return;
			}
			Optional<Seat> seat = seatOf(playerId);
			if (seat.isPresent()) {
				// Back in the world: their voice chat starts in no group, and needs a moment before it can be put in one.
				session.lastSeen.remove(playerId);
				session.doorVoice.remove(playerId);
				session.syncAgainAt.put(playerId, ticks + 100);
				game.setConnected(playerId.toString(), true);
				reply(actor, Line.Kind.FEEDBACK, "Welcome back to the game (" + phaseText(game) + ").");
				if (seat.get().hasRole()) {
					sendRecap(playerId, game.viewFor(seat.get().id()));
				}
				giveItems();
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

	// ================================================== suggestions

	public List<String> seatNames() {
		return session == null ? List.of() : session.game.seats().stream().map(Seat::name).toList();
	}

	public List<String> characterNames() {
		List<RoleDefinition> roles = session != null && session.game.script().isPresent()
			? session.game.script().get().characters()
			: List.copyOf(data.registry().all());
		return roles.stream().map(RoleDefinition::id).toList();
	}

	public List<String> scriptKeys() {
		return List.copyOf(data.scripts().keySet());
	}

	/** The name of the player in a seat, for screens that send seat ids. */
	public String seatNameOf(int seatId) {
		return requireGame().seat(seatId).name();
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
		Game game = session.game;
		for (Message message : game.drainOutbox()) {
			Audience audience = message.audience();
			switch (audience.kind()) {
				case EVERYONE -> {
					if (ticks < holdPublicUntil || !heldPublic.isEmpty()) {
						heldPublic.add(message.text());
					} else {
						audienceIds().forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, message.text())));
					}
				}
				case STORYTELLER -> messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, message.text()));
				case PLAYER -> game.findSeat(audience.seatId()).ifPresent(seat -> {
					playerUuid(seat).ifPresent(id -> messenger.send(id, Line.of(Line.Kind.PRIVATE, message.text())));
					messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[to " + seat.name() + "] " + message.text()));
				});
			}
		}
		session.runner.drainNewSuggestions().forEach(s -> suggestionLines(session.storyteller, s));

		pushStates();
		Stage.View view = stageView();
		if (!view.equals(lastView)) {
			lastView = view;
			stage.show(view);
		}
	}

	// ======================================================= stage

	/**
	 * The count the clock reached with each voter it counted: the first raised hand it passed is 1,
	 * the next 2, and so on. Players whose hand was down have no number.
	 */
	static Map<Integer, Integer> voteNumbers(Nomination vote) {
		Map<Integer, Integer> numbers = new java.util.LinkedHashMap<>();
		for (int seatId : vote.lockedHands()) {
			if (vote.raisedHands().contains(seatId)) {
				numbers.put(seatId, numbers.size() + 1);
			}
		}
		return numbers;
	}

	/** The numbers above voters' heads now: the vote being counted, or the last one counted by the clock. */
	Map<Integer, Integer> shownVoteNumbers() {
		return session.game.currentVote().map(Controller::voteNumbers).orElse(session.lastCount);
	}

	private Stage.SeatView seatView(Seat seat) {
		Game game = session.game;
		Nomination vote = game.currentVote().orElse(null);
		// A hand is up for the vote, or (when there is none) because they want to speak.
		boolean raised = vote != null ? vote.raisedHands().contains(seat.id()) : session.wantsToSpeak.contains(seat.id());
		int counted = shownVoteNumbers().getOrDefault(seat.id(), 0);
		boolean marked = game.aboutToDie().map(s -> s.id() == seat.id()).orElse(false);
		// Offline players have no body to seat or move, so the stage gets no player for them.
		UUID body = seat.isConnected() ? playerUuid(seat).orElse(null) : null;
		// As the town knows it: who dies or comes back in the night shows at dawn.
		return new Stage.SeatView(seat.id(), body, seat.name(), game.looksAlive(seat), game.looksToHaveGhostVote(seat),
			marked, raised, counted);
	}

	private List<Stage.SeatView> seatViews() {
		return session.game.seats().stream().map(this::seatView).toList();
	}

	private Stage.View stageView() {
		Game game = session.game;
		Stage.ClockView clock = null;
		VoteClock c = session.clock;
		if (c != null) {
			int counted = game.currentVote().map(v -> (int) v.raisedHands().stream().filter(v::isLocked).count()).orElse(0);
			clock = new Stage.ClockView(c.fromSeat(), c.toSeat(), c.moveTicks() + c.pauseTicks(), c.moveTicks(), c.countdownLeft(), counted,
				game.currentThreshold());
		}
		String centre = switch (game.phase()) {
			case SETUP -> "";
			case FIRST_NIGHT, NIGHT -> "Night " + game.night();
			case DAY -> game.currentVote().map(v -> game.seat(v.nomineeSeatId()).name() + " is nominated").orElse(dayText());
			case ENDED -> "Game over";
		};
		Nomination vote = game.currentVote().orElse(null);
		return new Stage.View(seatViews(), clock, centre, vote == null ? -1 : vote.nominatorSeatId(),
			vote == null ? -1 : vote.nomineeSeatId());
	}

	private void soundToEveryone(Stage.Sound sound) {
		if (session != null) {
			audienceIds().forEach(id -> stage.sound(id, sound));
		}
	}

	/**
	 * Sends each person the grimoire state they may see, if it changed: the full
	 * grimoire to the Storyteller, each player's own grimoire to them, and the lobby
	 * (is a game running, who runs it) to people outside the game who opened a screen.
	 */
	private void pushStates() {
		Map<UUID, String> next = new java.util.LinkedHashMap<>();
		if (session != null) {
			Map<String, String> scripts = new java.util.LinkedHashMap<>();
			data.scripts().forEach((key, script) -> scripts.put(key, script.name()));
			com.google.gson.JsonObject grimoire = Snapshots.storyteller(session, characterPool(), scripts, settings);
			grimoire.addProperty("following", session.following.get(session.storyteller));
			if (session.game.phase() == Phase.SETUP && session.game.seats().isEmpty()) {
				// An empty circle: how many of the last game's players could be seated again, as they sat.
				grimoire.addProperty("lastCircle", lastCircleFor(session).size());
			}
			grimoire.add("hud", hudJson(session.storyteller));
			grimoire.addProperty("voice", voice.available());
			Snapshots.markNightSteps(grimoire, session.nightDone(), session.nightStep);
			next.put(session.storyteller, grimoire.toString());
			for (Seat seat : session.game.seats()) {
				playerUuid(seat).ifPresent(id -> {
					com.google.gson.JsonObject state = Snapshots.player(session, seat, session.notesOf(id), characterPool());
					state.add("hud", hudJson(id));
					// In a show (in its audience, or the one it is about): the mod shows it to them through the show's lens.
					state.addProperty("watching", stage.inAShow(seat.id()));
					next.put(id, state.toString());
				});
			}
		}
		Set<UUID> outside = new LinkedHashSet<>(lobby.keySet());
		outside.addAll(lastState.keySet());
		outside.removeAll(next.keySet());
		for (UUID id : outside) {
			com.google.gson.JsonObject state = com.google.gson.JsonParser.parseString(Snapshots.lobby(lobby.getOrDefault(id, false), session,
				watchers.contains(id), settings, session == null ? null : session.following.get(id))).getAsJsonObject();
			if (session != null) {
				state.add("hud", hudJson(id));
			}
			next.put(id, state.toString());
		}
		next.forEach((id, json) -> {
			if (!json.equals(lastState.get(id))) {
				messenger.state(id, json);
				lastState.put(id, json);
			}
		});
	}

	/** Characters to pick from: the script's, or everything the server knows. */
	/** The script's characters (or every known one), plus every Fabled and Loric, which can join any game. */
	private List<RoleDefinition> characterPool() {
		if (session == null || session.game.script().isEmpty()) {
			return List.copyOf(data.registry().all());
		}
		List<RoleDefinition> pool = new ArrayList<>(session.game.script().get().characters());
		Set<String> ids = pool.stream().map(RoleDefinition::id).collect(java.util.stream.Collectors.toSet());
		data.registry().all().stream()
			.filter(r -> r.type() == CharacterType.FABLED || r.type() == CharacterType.LORIC)
			.filter(r -> !ids.contains(r.id()))
			.forEach(pool::add);
		return pool;
	}

	private Set<UUID> audienceIds() {
		Set<UUID> ids = new LinkedHashSet<>();
		ids.add(session.storyteller);
		session.game.seats().forEach(seat -> playerUuid(seat).ifPresent(ids::add));
		ids.addAll(watchers);
		return ids;
	}

	private void broadcastOnline(String text) {
		// Only people already involved hear setup chatter; the server at large isn't spammed.
		audienceIds().forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, text)));
	}

	private void sendRecap(UUID to, PlayerView view) {
		messenger.send(to, Line.of(Line.Kind.HEADER, "Your character"));
		if (view.character() == null) {
			messenger.send(to, Line.of(Line.Kind.PRIVATE, "You haven't been given a character yet."));
			return;
		}
		messenger.send(to, Line.of(Line.Kind.PRIVATE, "You are the " + view.character().name()
			+ (view.toldTeam() != null ? " (" + view.toldTeam().displayName() + ")" : "") + ". " + view.character().ability()));
		List<Message> inbox = view.inbox();
		int from = Math.max(0, inbox.size() - 15);
		if (from > 0) {
			messenger.send(to, Line.of(Line.Kind.FEEDBACK, "(" + from + " older notes not shown)"));
		}
		// (Not the line that told them who they are when the game began: that has just been said.)
		String whoTheyAre = "You are the " + view.character().name() + ".";
		for (Message message : inbox.subList(from, inbox.size())) {
			if (!message.text().startsWith(whoTheyAre)) {
				messenger.send(to, Line.of(Line.Kind.PRIVATE, dayLabel(message) + message.text()));
			}
		}
	}

	private void afterVoteOpened() {
		// Hands that were up to speak come down: from now on a raised hand is a vote.
		session.wantsToSpeak.clear();
		flush();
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

	/** A seat by player name: exact (ignoring case), or a unique beginning of a name. */
	private Seat seatNamed(String name) {
		Game game = requireGame();
		String wanted = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
		List<Seat> exact = game.seats().stream().filter(s -> s.name().toLowerCase(Locale.ROOT).equals(wanted)).toList();
		if (exact.size() == 1) {
			return exact.getFirst();
		}
		List<Seat> prefix = game.seats().stream().filter(s -> s.name().toLowerCase(Locale.ROOT).startsWith(wanted)).toList();
		if (!wanted.isEmpty() && prefix.size() == 1) {
			return prefix.getFirst();
		}
		if (prefix.size() > 1) {
			throw new GameRuleException("\"" + name + "\" matches more than one player: "
				+ prefix.stream().map(Seat::name).collect(Collectors.joining(", ")) + ".");
		}
		throw new GameRuleException("There is no player called \"" + name + "\" in the game.");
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

	private static TokenEffect effect(String text) {
		if (text == null || text.isBlank()) {
			return TokenEffect.NONE;
		}
		return switch (text.toLowerCase(Locale.ROOT)) {
			case "none", "note" -> TokenEffect.NONE;
			case "poisoned", "poison" -> TokenEffect.POISONED;
			case "drunk" -> TokenEffect.DRUNK;
			case "protected", "protect" -> TokenEffect.PROTECTED;
			case "others_drunk" -> TokenEffect.OTHERS_DRUNK;
			default -> throw new GameRuleException("A token effect must be none, poisoned, drunk, protected or others_drunk, not \"" + text + "\".");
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

	private static String phaseText(Game game) {
		return switch (game.phase()) {
			case SETUP -> "setting up";
			case FIRST_NIGHT, NIGHT -> "night " + game.night();
			case DAY -> "day " + game.day();
			case ENDED -> "game over";
		};
	}

	private static String dayLabel(Message message) {
		return switch (message.phase()) {
			case FIRST_NIGHT -> "[night 1] ";
			case NIGHT -> "[night] ";
			case DAY -> "[day " + message.day() + "] ";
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
