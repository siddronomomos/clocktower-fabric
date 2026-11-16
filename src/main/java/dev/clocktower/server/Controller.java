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
	private Settings settings;
	private Stage.View lastView;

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
		final Set<Integer> awake = new LinkedHashSet<>();
		final Map<Integer, Runnable> confirmations = new HashMap<>();
		final Map<UUID, PlayerNotes> notes = new HashMap<>();
		int nextConfirmation = 1;
		/** The latest rule warning waiting for [Do it anyway], for the grimoire screen. */
		int warningId;
		List<String> warning = List.of();
		/** The ability prompt the Storyteller has open, for the grimoire screen. */
		Snapshots.OpenPrompt openPrompt;
		boolean revealed;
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
		/** Who was alive when the night began, to see at dawn who died in the night. */
		Set<Integer> aliveAtDusk = Set.of();
		/** Who died last night, in seating order, until the next night. */
		List<Integer> nightDeaths = List.of();
		/** Whether last night's deaths have been shown (at dawn, at the town square, or by the Storyteller). */
		boolean nightDeathsShown = true;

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
			reply(actor, Line.Kind.HEADER, "The circle (" + phaseText(game) + ", " + game.voteThreshold() + " votes to execute)");
			for (Seat seat : game.seats()) {
				String status = seat.isAlive() ? "alive" : seat.hasGhostVote() ? "dead, has ghost vote" : "dead, no vote";
				String traveller = seat.isTraveller() ? ", Traveller: " + seat.trueRole().name() : "";
				String offline = seat.isConnected() ? "" : ", offline";
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " (" + status + traveller + offline + ")");
			}
		});
	}

	public void watch(Actor actor) {
		run(actor, () -> {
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
				+ s.game.voteThreshold() + " needed", 1f - Math.min(size, s.clock.index()) / (float) size, "vote");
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
				session.nightDone().add(key);
			} else {
				session.nightDone().remove(key);
			}
		});
	}

	private void markNightStep(String key) {
		if (session.game.phase().isNight()) {
			session.nightDone().add(key);
		}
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
				stage.clear();
				lastView = null;
			}
			session = created;
			watchers.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of a new game"
				+ game.script().map(s -> " on " + s.name()).orElse("") + ".");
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
			}
			revealGrimoire(game);
			flush();
			session = null;
			voice.removeOwnGroups();
			stage.clear();
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "The game is closed.");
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
			settings = loaded.settings();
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
		});
	}

	public void addPlayer(Actor actor, UUID playerId, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (playerId.equals(session.storyteller)) {
				throw new GameRuleException("The Storyteller can't also play.");
			}
			Seat seat = session.game.addPlayer(playerId.toString(), name);
			watchers.remove(playerId);
			reply(actor, Line.Kind.FEEDBACK, name + " takes seat " + seat.id() + ".");
			messenger.send(playerId, Line.of(Line.Kind.FEEDBACK, "You have joined " + session.storytellerName + "'s game of Clocktower."));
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
			deal.characters().forEach(game::assignCharacter);
			deal.believed().forEach(game::setBelievedCharacter);
			game.setDemonBluffs(deal.bluffs());
			reply(actor, Line.Kind.FEEDBACK, "Characters dealt. Check the grimoire, change anything you like, then start.");
			deal.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));

		});
	}

	public void assign(Actor actor, String name, String character) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			RoleDefinition role = character(character);
			if (session.game.phase() == Phase.SETUP) {
				session.game.assignCharacter(seat.id(), role);
			} else {
				session.game.changeCharacter(seat.id(), role, true);
			}
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is the " + role.name() + ".");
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
			session.game.setTeam(seat.id(), parsed, session.game.phase() != Phase.SETUP);
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is " + parsed.displayName() + ".");
		});
	}

	public void bluffs(Actor actor, List<String> characters) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			List<RoleDefinition> roles = characters.stream().map(this::character).toList();
			session.game.setDemonBluffs(roles, override);
			reply(actor, Line.Kind.FEEDBACK, "Demon bluffs: " + roles.stream().map(RoleDefinition::name).collect(Collectors.joining(", ")) + ".");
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
		});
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
			session.game.substitutePlayer(seat.id(), newPlayer.toString(), newName);
			sendRecap(newPlayer, session.game.viewFor(seat.id()));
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

	public void start(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			List<String> warnings = session.game.start();
			session.aliveAtDusk = aliveSeats();
			reply(actor, Line.Kind.FEEDBACK, "The game has started" + (warnings.isEmpty() ? "." : " (warnings above)."));
			flush();
			stage.seatEveryone(seatViews());
		});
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
			warnings.addAll(NightHelper.caveats(game, seat));
			if (prompt.isEmpty()) {
				RoleDefinition shown = seat.shownRole();
				String reminder = shown == null ? "" : game.phase() == Phase.FIRST_NIGHT ? shown.firstNightReminder() : shown.otherNightReminder();
				session.openPrompt = new Snapshots.OpenPrompt(seat.id(), seat.name() + (shown == null ? "" : " (" + shown.name() + ")"),
					"Nothing for the mod to work out; run it by hand." + (reminder.isBlank() ? "" : " Reminder: " + reminder),
					0, 0, true, false, warnings);
				reply(actor, Line.Kind.STORYTELLER, seat.name() + " has nothing for the mod to run right now."
					+ (reminder.isBlank() ? "" : " Reminder: " + reminder));
				return;
			}
			AbilityPrompt p = prompt.get();
			session.openPrompt = new Snapshots.OpenPrompt(seat.id(), p.label(), p.instruction(), p.minTargets(), p.maxTargets(),
				p.allowSelf(), true, warnings);
			String choose = p.maxTargets() == 0 ? "No choice needed."
				: "Choose " + (p.minTargets() == p.maxTargets() ? p.minTargets() : p.minTargets() + "-" + p.maxTargets())
				+ " player" + (p.maxTargets() == 1 ? "" : "s") + (p.allowSelf() ? "" : " (not themselves)") + ".";
			reply(actor, Line.Kind.STORYTELLER, p.label() + ": " + p.instruction() + " " + choose);
			warnings.forEach(w -> reply(actor, Line.Kind.WARNING, w));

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
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			List<Integer> targets = targetNames.stream().map(n -> seatNamed(n).id()).toList();
			AbilityResult result = session.game.phase() == Phase.DAY
				? session.runner.resolveDay(seat.id(), targets, override)
				: session.runner.resolveNight(seat.id(), targets, override);
			session.openPrompt = null;
			markNightStep("character:" + seat.id());
			flush();
			if (result.hasInfo()) {
				session.suggestions.put(seat.id(), result.suggestedInfo());
				session.infoCaveats.put(seat.id(), NightHelper.caveats(session.game, seat));
				reply(actor, Line.Kind.STORYTELLER, "True information for " + seat.name() + ": " + result.suggestedInfo()
					+ " (send it, or something else, from your grimoire)");
			}
		});
	}

	public void sendInfo(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			String info = session.suggestions.remove(seat.id());
			session.infoCaveats.remove(seat.id());
			if (info == null) {
				throw new GameRuleException("There is no suggested information waiting for " + seat.name() + ".");
			}
			session.game.sendPrivate(seat.id(), info);
			markNightStep("character:" + seat.id());
		});
	}

	public void tell(Actor actor, String name, String text) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			session.suggestions.remove(seat.id());
			session.infoCaveats.remove(seat.id());
			session.game.sendPrivate(seat.id(), requireText(text));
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
			markNightStep("minion_info:-1");
			reply(actor, Line.Kind.FEEDBACK, "Minion info sent.");
		});
	}

	public void demonInfo(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.giveDemonInfo(override);
			markNightStep("demon_info:-1");
			reply(actor, Line.Kind.FEEDBACK, "Demon info sent.");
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
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			InfoCard card = InfoCard.byId(cardId).orElseThrow(() -> new GameRuleException("Unknown card \"" + cardId
				+ "\". Cards: " + java.util.Arrays.stream(InfoCard.values()).map(InfoCard::id).collect(Collectors.joining(", ")) + "."));
			List<String> parts = new ArrayList<>();
			players.forEach(p -> parts.add(seatNamed(p).name()));
			characters.forEach(c -> parts.add(character(c).name()));
			if (text != null && !text.isBlank()) {
				parts.add(text.strip());
			}
			String title = card == InfoCard.CUSTOM ? (parts.isEmpty() ? "" : parts.removeFirst()) : card.title();
			if (title.isBlank()) {
				throw new GameRuleException("A custom card needs some text.");
			}
			String detail = String.join(", ", parts);
			if (!session.awake.contains(seat.id())) {
				reply(actor, Line.Kind.WARNING, seat.name() + " isn't marked awake; the card is shown anyway.");
			}
			session.game.sendPrivate(seat.id(), title + (detail.isEmpty() ? "" : ": " + detail));
			playerUuid(seat).ifPresent(id -> messenger.send(id, Line.card(title, detail)));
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

	// ------------------------------------------------ suggestions

	public void applySuggestion(Actor actor, int suggestionId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.runner.apply(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Done.");
		});
	}

	public void dismissSuggestion(Actor actor, int suggestionId) {
		run(actor, () -> {
			requireStoryteller(actor);
			session.runner.dismiss(suggestionId);
			reply(actor, Line.Kind.FEEDBACK, "Dismissed.");
		});
	}

	private void suggestionLines(UUID to, Suggestion s) {
		messenger.send(to, Line.of(Line.Kind.STORYTELLER, "Suggested: " + s.text()));
	}

	/** Dawn or dusk. */
	public void next(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Optional<Seat> executing = game.phase() == Phase.DAY && !game.executedToday() ? game.aboutToDie() : Optional.empty();
			boolean wasAlive = executing.map(Seat::isAlive).orElse(false);
			Phase before = game.phase();
			game.advancePhase();
			session.awake.clear();
			session.openPrompt = null;
			session.clock = null;
			session.lastCount = Map.of();
			if (game.phase() == Phase.DAY && before != Phase.DAY) {
				beginDiscussion(settings.day().discussionSeconds());
			} else if (game.phase() != Phase.DAY) {
				session.dayPart = null;
				session.timerTicks = -1;
			}
			if (game.phase() == Phase.DAY && before.isNight()) {
				dawn();
			} else if (game.phase().isNight()) {
				session.aliveAtDusk = aliveSeats();
				session.nightDeaths = List.of();
				session.nightDeathsShown = true;
			}
			flush();
			if (game.phase() == Phase.NIGHT && !session.atHome) {
				stage.seatEveryone(seatViews());
			}
			if (executing.isPresent() && game.executedToday()) {
				Seat seat = executing.get();
				stage.execution(seatView(seat), wasAlive && !seat.isAlive(), executionStyle(null));
			}

		});
	}

	public void kill(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			game.kill(seatNamed(name).id(), game.phase().isNight() ? DeathCause.NIGHT_KILL : DeathCause.STORYTELLER);
		});
	}

	public void revive(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			boolean wasDead = !seat.isAlive();
			session.game.revive(seat.id());
			if (wasDead && seat.isAlive()) {
				// The cushion changes colour first; then the show, at their seat.
				flush();
				stage.revive(seatView(seat));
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
			session.game.execute(seat.id(), dies, override);
			flush();
			stage.execution(seatView(seat), wasAlive && !seat.isAlive(), executionStyle(style));
		});
	}

	/** The style asked for, or the one in the settings ("random" picks one each time). */
	// ======================================================= deaths in the night

	private Set<Integer> aliveSeats() {
		Set<Integer> alive = new LinkedHashSet<>();
		session.game.seats().stream().filter(Seat::isAlive).forEach(seat -> alive.add(seat.id()));
		return alive;
	}

	/**
	 * Dawn: whoever died in the night is shown dying at their seat, if the settings say so and everyone is in the
	 * circle; if they're at home, it waits for the town square. Otherwise the Storyteller shows it with a button.
	 */
	private void dawn() {
		session.nightDeaths = session.game.seats().stream()
			.filter(seat -> !seat.isAlive() && session.aliveAtDusk.contains(seat.id()))
			.map(Seat::id).toList();
		session.nightDeathsShown = session.nightDeaths.isEmpty();
		if (!session.nightDeathsShown && settings.nightDeaths().automatic() && !session.atHome) {
			playNightDeaths(DAWN_PAUSE_TICKS);
		}
	}

	/** A pause after dawn breaks, before the first death is shown. */
	private static final int DAWN_PAUSE_TICKS = 40;
	/** How long each death in the night takes to show, so the next one starts after it. */
	static final int NIGHT_DEATH_TICKS = 100;

	/** Plays last night's deaths one after another. */
	private void playNightDeaths(int delay) {
		int at = delay;
		for (int seatId : session.nightDeaths) {
			Optional<Seat> seat = session.game.findSeat(seatId);
			if (seat.isPresent()) {
				stage.nightDeath(seatView(seat.get()), NightDeathStyle.choose(settings.nightDeaths().style(), random), at);
				at += NIGHT_DEATH_TICKS;
			}
		}
		session.nightDeathsShown = true;
	}

	/** The Storyteller shows last night's deaths (again). */
	public void showNightDeaths(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (session.game.phase() != Phase.DAY || session.nightDeaths.isEmpty()) {
				throw new GameRuleException("Nobody died last night.");
			}
			playNightDeaths(0);
			reply(actor, Line.Kind.FEEDBACK, "Showing last night's deaths.");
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
			session.clock = new VoteClock(game.votingOrder(), vote.moveTicks(), vote.pauseTicks(), vote.countdownSeconds());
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
			stage.tick();
			Session s = session;
			if (s == null) {
				return;
			}
			tickDay(s);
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
			if (settingsFile != null) {
				try {
					settings.save(settingsFile);
				} catch (IOException e) {
					throw new GameRuleException("The settings changed, but settings.json couldn't be saved: " + e.getMessage());
				}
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
		if (settingsFile != null) {
			try {
				settings.save(settingsFile);
			} catch (IOException e) {
				throw new GameRuleException("The change was made, but settings.json couldn't be saved: " + e.getMessage());
			}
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
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (index + 1) + " (" + seat.name() + ") is here now.");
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
			applySettings(settings.withCircle(settings.circle().withHome(index, standingPlace(actor, "A home"))));
			reply(actor, Line.Kind.FEEDBACK, "Seat " + (index + 1) + "'s home (" + seat.name() + ") is here.");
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
					homeless.add(seats.get(i).name());
				}
			}
			if (homeless.size() == seats.size()) {
				throw new GameRuleException("Nobody has a home yet. Stand where a player's home is and choose \"Set home here\" for them.");
			}
			session.atHome = true;
			stage.sendHome(seatViews());
			session.game.announce("Everyone goes home.");
			if (!homeless.isEmpty()) {
				reply(actor, Line.Kind.WARNING, "No home yet, so they stayed put: " + String.join(", ", homeless) + ".");
			}
			// With voice chat, each player is alone in their home's group: nobody hears anyone until the town square.
			if (voice.available()) {
				List<String> silent = new ArrayList<>();
				for (Seat seat : seats) {
					Optional<UUID> id = playerUuid(seat);
					if (id.isEmpty() || !voice.join(id.get(), homeGroup(seat), seat.name() + "'s home")) {
						silent.add(seat.name());
					}
				}
				syncAllFollowers();
				reply(actor, Line.Kind.FEEDBACK, "Each player is in their own voice group."
					+ (silent.isEmpty() ? "" : " Not using voice chat: " + String.join(", ", silent) + "."));
			}
		});
	}

	// ======================================================= voice chat

	private static String homeGroup(Seat seat) {
		return "home:" + seat.id();
	}

	/** Everyone back in the circle: out of their voice groups, so they hear each other again. */
	private void toTownSquare() {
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
			reply(actor, Line.Kind.FEEDBACK, "You're in " + seat.name() + "'s voice group.");
		});
	}

	/** The Storyteller leaves whatever voice group they are in. */
	public void leaveVoiceGroup(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			requireVoice();
			voice.leave(actor.id());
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

	/**
	 * The Storyteller teleports to a player, to wake them or talk to them: to where they are if they're online,
	 * otherwise to their home, otherwise to their seat.
	 */
	public void teleportTo(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			Optional<Players.Location> at = playerUuid(seat).flatMap(players::locationOf);
			if (at.isPresent()) {
				stage.teleport(actor.id(), at.get().dimension(), at.get().x(), at.get().y(), at.get().z());
				reply(actor, Line.Kind.FEEDBACK, "You're with " + seat.name() + ".");
				return;
			}
			int index = session.game.seats().indexOf(seat);
			Settings.Pos home = settings.circle().home(index);
			if (home != null) {
				stage.teleport(actor.id(), settings.circle().dimension(), home.x(), home.y(), home.z());
				reply(actor, Line.Kind.FEEDBACK, seat.name() + " is offline: you're at their home.");
				return;
			}
			if (!settings.circle().placed()) {
				throw new GameRuleException(seat.name() + " is offline and has no home, and the circle isn't built.");
			}
			stage.teleportToSeat(actor.id(), seatView(seat));
			reply(actor, Line.Kind.FEEDBACK, seat.name() + " is offline: you're at their seat.");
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
			reply(actor, Line.Kind.FEEDBACK, "Token " + token.id() + " \"" + token.label() + "\" placed by " + seat.name() + ".");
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
			revealGrimoire(session.game);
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
			revealGrimoire(session.game);
		});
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
				return;
			}
			Optional<Seat> seat = seatOf(playerId);
			if (seat.isPresent()) {
				game.setConnected(playerId.toString(), true);
				reply(actor, Line.Kind.FEEDBACK, "Welcome back to the game (" + phaseText(game) + ").");
				if (seat.get().hasRole()) {
					sendRecap(playerId, game.viewFor(seat.get().id()));
				}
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
				case EVERYONE -> audienceIds().forEach(id -> messenger.send(id, Line.of(Line.Kind.PUBLIC, message.text())));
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
		boolean raised = vote != null && vote.raisedHands().contains(seat.id());
		int counted = shownVoteNumbers().getOrDefault(seat.id(), 0);
		boolean marked = game.aboutToDie().map(s -> s.id() == seat.id()).orElse(false);
		// Offline players have no body to seat or move, so the stage gets no player for them.
		UUID body = seat.isConnected() ? playerUuid(seat).orElse(null) : null;
		return new Stage.SeatView(seat.id(), body, seat.name(), seat.isAlive(), seat.hasGhostVote(),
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
				game.voteThreshold());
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
			grimoire.add("hud", hudJson(session.storyteller));
			grimoire.addProperty("voice", voice.available());
			Snapshots.markNightSteps(grimoire, session.nightDone());
			next.put(session.storyteller, grimoire.toString());
			for (Seat seat : session.game.seats()) {
				playerUuid(seat).ifPresent(id -> {
					com.google.gson.JsonObject state = Snapshots.player(session, seat, session.notesOf(id), characterPool());
					state.add("hud", hudJson(id));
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
		for (Message message : inbox.subList(from, inbox.size())) {
			messenger.send(to, Line.of(Line.Kind.PRIVATE, dayLabel(message) + message.text()));
		}
	}

	private void afterVoteOpened() {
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

	/** After a game (won or ended by the Storyteller), everyone sees who was who, once. */
	private void revealGrimoire(Game game) {
		if (session.revealed || game.phase() == Phase.SETUP || game.seats().stream().noneMatch(Seat::hasRole)) {
			return;
		}
		session.revealed = true;
		List<String> lines = new ArrayList<>();
		for (Seat seat : game.seats()) {
			if (seat.hasRole()) {
				lines.add(seat.name() + " was the " + seat.trueRole().name()
					+ (seat.shownRole().id().equals(seat.trueRole().id()) ? "" : " (believed " + seat.shownRole().name() + ")")
					+ " (" + seat.team().displayName() + ")");
			}
		}
		audienceIds().forEach(id -> {
			messenger.send(id, Line.of(Line.Kind.HEADER, "The grimoire"));
			lines.forEach(l -> messenger.send(id, Line.of(Line.Kind.PUBLIC, l)));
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

	private static Optional<UUID> playerUuid(Seat seat) {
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
			default -> throw new GameRuleException("A token effect must be none, poisoned, drunk or protected, not \"" + text + "\".");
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
