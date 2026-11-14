package dev.clocktower.server;

import dev.clocktower.core.Audience;
import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DataValidationException;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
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
	public static final String ST = CMD + " st";

	private final Messenger messenger;
	private final Random random;
	private final BiConsumer<String, Throwable> errorLog;
	private ServerData data;
	private Session session;
	private final Set<UUID> watchers = new LinkedHashSet<>();

	private final Map<UUID, String> lastState = new HashMap<>();
	private Stage stage = Stage.NONE;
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
		final Set<Integer> awake = new LinkedHashSet<>();
		final Map<Integer, Runnable> confirmations = new HashMap<>();
		final Map<UUID, PlayerNotes> notes = new HashMap<>();
		int nextConfirmation = 1;
		/** The latest rule warning waiting for [Do it anyway], for the grimoire screen. */
		int warningId;
		List<String> warning = List.of();
		/** The ability prompt the Storyteller has open, for the grimoire screen. */
		Snapshots.OpenPrompt openPrompt;
		boolean winButtonsShown;
		boolean revealed;
		/** The voting clock, while it runs. */
		VoteClock clock;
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

	public Settings settings() {
		return settings;
	}

	public ServerData data() {
		return data;
	}

	/**
	 * Runs a Storyteller action that the rules might normally forbid. If it
	 * breaks a rule, nothing happens yet: the Storyteller sees the warnings and a
	 * [Do it anyway] button that runs it again with the rule overridden.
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
				say(actor, Line.of(Line.Kind.WARNING, "[Do it anyway]").runs(ST + " confirm " + id, "Override the rule and go ahead"));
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
				reply(actor, Line.Kind.FEEDBACK, "No game is running." + (actor.canHost() ? " Start one:" : ""));
				if (actor.canHost()) {
					say(actor, Line.of(Line.Kind.FEEDBACK, "[New game]").runs(ST + " new", "Become the Storyteller of a new game"));
				}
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
		run(actor, () -> {
			requireSeat(actor);
			session.game.seat(seatId);
			session.notesOf(actor.id()).add(seatId, label);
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
		run(actor, () -> {
			if (session == null) {
				messenger.state(actor.id(), Snapshots.none(actor.canHost()));
			}
		});
	}

	/** Reports a problem found outside the controller (e.g. a player who isn't online). */
	public void error(Actor actor, String text) {
		run(actor, () -> reply(actor, Line.Kind.ERROR, text));
	}

	/** Runs an action sent by a grimoire screen. */
	public void handleAction(Actor actor, String json) {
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
				throw new GameRuleException(session.storytellerName + " is already running a game. It must end first ("
					+ ST + " end).");
			}
			Game game = new Game();
			game.setNightOrderSheet(data.nightOrder());
			AbilityRunner runner = new AbilityRunner(game, random);
			Session created = new Session(game, runner, actor.id(), actor.name());
			if (scriptKey != null && !scriptKey.isBlank()) {
				Script script = data.script(scriptKey).orElseThrow(() -> unknownScript(scriptKey));
				game.useScript(script);
			}
			session = created;
			watchers.remove(actor.id());
			reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of a new game"
				+ game.script().map(s -> " on " + s.name()).orElse("") + ".");
			setupHelp(actor);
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
			stage.clear();
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "The game is closed.");
		});
	}

	/** Another host takes over a game whose Storyteller is offline. */
	public void takeOver(Actor actor, boolean storytellerOnline) {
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
			if (storytellerOnline) {
				throw new GameRuleException(session.storytellerName + " is online; they need to end the game or log off first.");
			}
			if (seatOf(actor.id()).isPresent()) {
				throw new GameRuleException("You are playing in this game, so you can't be its Storyteller.");
			}
			session.storyteller = actor.id();
			session.storytellerName = actor.name();
			session.game.announce(actor.name() + " is now the Storyteller.");
			reply(actor, Line.Kind.FEEDBACK, "You are now the Storyteller.");
			grimoireLines(actor);
		});
	}

	public void reload(Actor actor, Supplier<ServerData> loader) {
		run(actor, () -> {
			if (!actor.canHost()) {
				throw new GameRuleException("You don't have permission to reload Clocktower (clocktower:storyteller).");
			}
			ServerData loaded = loader.get();
			data = loaded;
			settings = loaded.settings();
			stage.settingsChanged(settings);
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "Reloaded: " + loaded.registry().size() + " characters, "
				+ loaded.scripts().size() + " scripts. Games already running keep what they had.");
			loaded.problems().forEach(p -> reply(actor, Line.Kind.ERROR, p));
			loaded.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));
		});
	}

	public void listScripts(Actor actor) {
		run(actor, () -> {
			reply(actor, Line.Kind.HEADER, "Scripts");
			data.scripts().forEach((key, script) -> {
				Line line = Line.of(Line.Kind.FEEDBACK, key + ": " + script.name() + " (" + script.characters().size() + " characters)");
				say(actor, session != null && isStoryteller(actor) && session.game.phase() == Phase.SETUP
					? line.runs(ST + " script " + key, "Use this script") : line);
			});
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
			Script script = game.script().orElseThrow(() -> new GameRuleException("Choose a script first (" + ST + " script <name>)."));
			if (game.phase() != Phase.SETUP) {
				throw new GameRuleException("Characters can only be dealt before the game starts.");
			}
			Dealer.Deal deal = Dealer.deal(game, script, random);
			deal.characters().forEach(game::assignCharacter);
			deal.believed().forEach(game::setBelievedCharacter);
			game.setDemonBluffs(deal.bluffs());
			reply(actor, Line.Kind.FEEDBACK, "Characters dealt. Check the grimoire, change anything you like, then start.");
			deal.notes().forEach(n -> reply(actor, Line.Kind.STORYTELLER, n));
			grimoireLines(actor);
			say(actor, Line.of(Line.Kind.FEEDBACK, "[Start the game]").runs(ST + " start", "Begin the first night"));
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

	public void substitute(Actor actor, String seatName, UUID newPlayer, String newName) {
		run(actor, () -> {
			requireStoryteller(actor);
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
			reply(actor, Line.Kind.FEEDBACK, "The game has started" + (warnings.isEmpty() ? "." : " (warnings above)."));
			flush();
			stage.seatEveryone(seatViews());
			nightSheetLines(actor);
		});
	}

	// ==================================================== running

	public void grimoire(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			grimoireLines(actor);
		});
	}

	public void nightSheet(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			nightSheetLines(actor);
		});
	}

	/** Shows what a player's ability asks for right now. */
	public void prompt(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Game game = session.game;
			Seat seat = seatNamed(name);
			Optional<AbilityPrompt> prompt = game.phase().isNight()
				? session.runner.nightPrompt(seat.id())
				: game.phase() == Phase.DAY ? session.runner.dayPrompt(seat.id()) : Optional.empty();
			List<String> warnings = game.phase().isNight() ? session.runner.wakeWarnings(seat.id()) : List.of();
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
			String act = ST + " act " + seat.name();
			Line line = Line.of(Line.Kind.STORYTELLER, "[Enter their choice]");
			say(actor, p.maxTargets() == 0 ? line.runs(act, "Work it out now") : line.suggests(act + " ", "Type the chosen players"));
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
			flush();
			if (result.hasInfo()) {
				session.suggestions.put(seat.id(), result.suggestedInfo());
				say(actor, Line.of(Line.Kind.STORYTELLER, "[Send: \"" + result.suggestedInfo() + "\"]")
					.runs(ST + " sendinfo " + seat.name(), "Send this to " + seat.name()));
				say(actor, Line.of(Line.Kind.STORYTELLER, "[Send something else]")
					.suggests(ST + " tell " + seat.name() + " ", "Type what to show them"));
			}
		});
	}

	public void sendInfo(Actor actor, String name) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			String info = session.suggestions.remove(seat.id());
			if (info == null) {
				throw new GameRuleException("There is no suggested information waiting for " + seat.name() + ".");
			}
			session.game.sendPrivate(seat.id(), info);
		});
	}

	public void tell(Actor actor, String name, String text) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			session.suggestions.remove(seat.id());
			session.game.sendPrivate(seat.id(), requireText(text));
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
			reply(actor, Line.Kind.FEEDBACK, "Minion info sent.");
		});
	}

	public void demonInfo(Actor actor) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			session.game.giveDemonInfo(override);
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

	public void listSuggestions(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			reply(actor, Line.Kind.HEADER, "Waiting suggestions");
			List<Suggestion> waiting = session.runner.pendingSuggestions();
			if (waiting.isEmpty()) {
				reply(actor, Line.Kind.FEEDBACK, "None.");
			}
			waiting.forEach(s -> suggestionLines(actor.id(), s));
		});
	}

	private void suggestionLines(UUID to, Suggestion s) {
		messenger.send(to, Line.of(Line.Kind.STORYTELLER, "Suggested: " + s.text()));
		messenger.send(to, Line.of(Line.Kind.STORYTELLER, "[Apply]").runs(ST + " apply " + s.id(), s.text()));
		messenger.send(to, Line.of(Line.Kind.STORYTELLER, "[Dismiss]").runs(ST + " dismiss " + s.id(), "Don't do this"));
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
			if (game.phase() == Phase.DAY && before != Phase.DAY) {
				beginDiscussion(settings.day().discussionSeconds());
			} else if (game.phase() != Phase.DAY) {
				session.dayPart = null;
				session.timerTicks = -1;
			}
			flush();
			if (game.phase() == Phase.NIGHT) {
				stage.seatEveryone(seatViews());
			}
			if (executing.isPresent() && game.executedToday()) {
				Seat seat = executing.get();
				stage.execution(seatView(seat), wasAlive && !seat.isAlive());
			}
			if (session.game.phase().isNight()) {
				nightSheetLines(actor);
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
			session.game.revive(seatNamed(name).id());
		});
	}

	public void execute(Actor actor, String name, boolean dies) {
		runOverridable(actor, override -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			boolean wasAlive = seat.isAlive();
			session.game.execute(seat.id(), dies, override);
			flush();
			stage.execution(seatView(seat), wasAlive && !seat.isAlive());
		});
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
		session.dayTicks = 0;
		session.game.announce("Talk to anyone, privately or publicly" + (seconds > 0 ? " (" + duration(seconds) + ")." : "."));
	}

	/** Nominations open: everyone is seated, and kept seated until dusk. */
	private void beginNominations(int seconds, boolean announce) {
		session.dayPart = DayPart.NOMINATIONS;
		session.timerTicks = seconds > 0 ? seconds * VoteClock.TICKS_PER_SECOND : -1;
		session.dayTicks = 0;
		if (announce) {
			session.game.announce("Nominations are open" + (seconds > 0 ? " (" + duration(seconds) + ")" : "") + ". Take your seats.");
			soundToEveryone(Stage.Sound.NOMINATIONS_OPEN);
		}
		stage.seatEveryone(seatViews());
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
			if (s.dayPart == DayPart.NOMINATIONS) {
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
			session.clock = new VoteClock(game.votingOrder(), vote.ticksPerPlayer(), vote.countdownSeconds());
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
			settings = settings.withCircle(settings.circle().at(dimension, Math.floor(x) + 0.5, Math.floor(y), Math.floor(z) + 0.5));
			if (settingsFile != null) {
				try {
					settings.save(settingsFile);
				} catch (IOException e) {
					throw new GameRuleException("The circle moved, but settings.json couldn't be saved: " + e.getMessage());
				}
			}
			stage.settingsChanged(settings);
			lastView = null;
			reply(actor, Line.Kind.FEEDBACK, "The circle is centred here (radius "
				+ CircleStage.num(settings.circle().radiusFor(session == null ? 8 : session.game.seats().size())) + ").");
			if (session != null) {
				flush();
				stage.seatEveryone(seatViews());
			}
		});
	}

	/** Puts every player back on their cushion. */
	public void seatEveryone(Actor actor) {
		run(actor, () -> {
			requireStoryteller(actor);
			if (!settings.circle().placed()) {
				throw new GameRuleException("Place the circle first: stand in the middle and press \"Build the circle here\".");
			}
			stage.seatEveryone(seatViews());
		});
	}

	public void addToken(Actor actor, String name, String label, String effect) {
		run(actor, () -> {
			requireStoryteller(actor);
			Seat seat = seatNamed(name);
			ReminderToken token = session.game.placeReminder("", requireText(label), seat.id(), effect(effect));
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
		Actor actor = new Actor(playerId, name, false);
		run(actor, () -> {
			if (session == null) {
				return;
			}
			Game game = session.game;
			if (playerId.equals(session.storyteller)) {
				game.announce("The Storyteller is back.");
				reply(actor, Line.Kind.FEEDBACK, "You are the Storyteller of the current game (" + phaseText(game) + ").");
				say(actor, Line.of(Line.Kind.FEEDBACK, "[Open the grimoire]").runs(ST + " grimoire", "See everything"));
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
			if (session == null) {
				return;
			}
			if (playerId.equals(session.storyteller)) {
				session.game.announce("The Storyteller has disconnected. The game waits for them, or another host can take over ("
					+ ST + " takeover).");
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
		boolean pending = game.pendingWin().isPresent();
		if (pending && !session.winButtonsShown) {
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[Confirm win]").runs(ST + " win confirm", "End the game"));
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[Dismiss]").runs(ST + " win dismiss", "The game carries on"));
		}
		session.winButtonsShown = pending;
		pushStates();
		Stage.View view = stageView();
		if (!view.equals(lastView)) {
			lastView = view;
			stage.show(view);
		}
	}

	// ======================================================= stage

	private Stage.SeatView seatView(Seat seat) {
		Game game = session.game;
		Nomination vote = game.currentVote().orElse(null);
		boolean raised = vote != null && vote.raisedHands().contains(seat.id());
		boolean counted = raised && vote.isLocked(seat.id());
		boolean marked = game.aboutToDie().map(s -> s.id() == seat.id()).orElse(false);
		return new Stage.SeatView(seat.id(), playerUuid(seat).orElse(null), seat.name(), seat.isAlive(), seat.hasGhostVote(),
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
			clock = new Stage.ClockView(c.fromSeat(), c.toSeat(), c.ticksPerVoter(), c.countdownLeft(), counted, game.voteThreshold());
		}
		String centre = switch (game.phase()) {
			case SETUP -> "";
			case FIRST_NIGHT, NIGHT -> "Night " + game.night();
			case DAY -> game.currentVote().map(v -> game.seat(v.nomineeSeatId()).name() + " is nominated").orElse(dayText());
			case ENDED -> "Game over";
		};
		return new Stage.View(seatViews(), clock, centre);
	}

	private void soundToEveryone(Stage.Sound sound) {
		if (session != null) {
			audienceIds().forEach(id -> stage.sound(id, sound));
		}
	}

	/**
	 * Sends each person the grimoire state they may see, if it changed: the full
	 * grimoire to the Storyteller, and each player's own grimoire to them.
	 */
	private void pushStates() {
		Map<UUID, String> next = new java.util.LinkedHashMap<>();
		if (session != null) {
			Map<String, String> scripts = new java.util.LinkedHashMap<>();
			data.scripts().forEach((key, script) -> scripts.put(key, script.name()));
			next.put(session.storyteller, Snapshots.storyteller(session, characterPool(), scripts).toString());
			for (Seat seat : session.game.seats()) {
				playerUuid(seat).ifPresent(id -> next.put(id,
					Snapshots.player(session, seat, session.notesOf(id), characterPool()).toString()));
			}
		}
		for (UUID gone : List.copyOf(lastState.keySet())) {
			if (!next.containsKey(gone)) {
				messenger.state(gone, Snapshots.none(false));
				lastState.remove(gone);
			}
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
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[Count the votes]").runs(ST + " close", "Close the vote"));
			messenger.send(session.storyteller, Line.of(Line.Kind.STORYTELLER, "[Cancel the vote]").runs(ST + " cancel", "Cancel without counting"));
		});
	}

	// =================================================== ST views

	private void grimoireLines(Actor actor) {
		Game game = session.game;
		reply(actor, Line.Kind.HEADER, "Grimoire (" + phaseText(game) + ")");
		for (Seat seat : game.seats()) {
			StringBuilder text = new StringBuilder(seat.name()).append(": ");
			if (!seat.hasRole()) {
				text.append("no character");
			} else {
				text.append(seat.trueRole().name());
				if (!seat.shownRole().id().equals(seat.trueRole().id())) {
					text.append(" (believes ").append(seat.shownRole().name()).append(')');
				}
				if (seat.team() != null) {
					text.append(", ").append(seat.team().displayName());
				}
			}
			text.append(seat.isAlive() ? ", alive" : seat.hasGhostVote() ? ", dead (ghost vote)" : ", dead (no vote)");
			if (!seat.isConnected()) {
				text.append(", offline");
			}
			List<ReminderToken> tokens = game.remindersOn(seat.id());
			if (!tokens.isEmpty()) {
				text.append(" | tokens: ").append(tokens.stream().map(t -> t.label() + " #" + t.id()).collect(Collectors.joining(", ")));
			}
			reply(actor, Line.Kind.STORYTELLER, text.toString());
		}
		if (!game.demonBluffs().isEmpty()) {
			reply(actor, Line.Kind.STORYTELLER, "Bluffs: " + game.demonBluffs().stream().map(RoleDefinition::name).collect(Collectors.joining(", ")));
		}
		if (!game.fabled().isEmpty()) {
			reply(actor, Line.Kind.STORYTELLER, "Fabled/Loric: " + game.fabled().stream().map(RoleDefinition::name).collect(Collectors.joining(", ")));
		}
		game.pendingWin().ifPresent(win -> {
			reply(actor, Line.Kind.STORYTELLER, "Waiting for you: " + win.winner().displayName() + " wins? " + win.reason());
			say(actor, Line.of(Line.Kind.STORYTELLER, "[Confirm win]").runs(ST + " win confirm", "End the game"));
			say(actor, Line.of(Line.Kind.STORYTELLER, "[Dismiss]").runs(ST + " win dismiss", "The game carries on"));
		});
		game.result().ifPresent(result -> reply(actor, Line.Kind.STORYTELLER,
			"Result: " + result.winner().displayName() + " won. " + result.reason()));
	}

	private void nightSheetLines(Actor actor) {
		Game game = session.game;
		if (!game.phase().isNight()) {
			throw new GameRuleException("It is not night.");
		}
		reply(actor, Line.Kind.HEADER, "Night " + game.night() + " (click a line)");
		for (NightStep step : NightOrder.tonight(game)) {
			String text = (step.seatDead() ? "[dead] " : "") + step.label();
			Line line = Line.of(Line.Kind.STORYTELLER, text);
			say(actor, switch (step.kind()) {
				case MINION_INFO -> line.runs(ST + " minioninfo", step.reminder());
				case DEMON_INFO -> line.runs(ST + " demoninfo", step.reminder());
				case DAWN -> line.runs(ST + " next", "Move to the day");
				case CHARACTER -> step.seatId() >= 0
					? line.runs(ST + " prompt " + game.seat(step.seatId()).name(), step.reminder())
					: Line.of(line.kind(), line.text() + ": " + step.reminder());
				default -> line;
			});
		}
	}

	private void setupHelp(Actor actor) {
		reply(actor, Line.Kind.FEEDBACK, "Set up: add players, choose a script, deal characters, then start.");
		say(actor, Line.of(Line.Kind.FEEDBACK, "[Add a player]").suggests(ST + " add ", "Type a player's name"));
		say(actor, Line.of(Line.Kind.FEEDBACK, "[Choose a script]").runs(ST + " scripts", "List scripts"));
		say(actor, Line.of(Line.Kind.FEEDBACK, "[Deal characters]").runs(ST + " deal", "Random characters from the script"));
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

	private void storyteller(String text) {
		if (session != null) {
			session.game.tellStoryteller(text);
		}
	}
}
