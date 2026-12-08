package dev.clocktower.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PlayerView;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.VoteClock;
import dev.clocktower.core.ability.Abilities;
import dev.clocktower.core.ability.AbilityPrompt;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.ability.Suggestion;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The state sent to each person's screens: a {@link Snapshot}.
 *
 * <ul>
 *   <li>{@link #storyteller}: everything, for the Storyteller's grimoire.</li>
 *   <li>{@link #player}: only what that player may know. It is built from
 *       {@link Game#viewFor} (so other players' characters, true characters and
 *       private tokens are never included) plus the player's own notes.</li>
 * </ul>
 */
public final class Snapshots {
	private static final int INBOX_LIMIT = 30;

	private Snapshots() {
	}

	/**
	 * What someone outside the game sees: whether a game is running, who runs it and how far along
	 * it is (all public), whether they are watching, and whether they may host.
	 *
	 * @param session   the running game, or null
	 * @param following the seat they follow, or null
	 * @param hud       what their HUD shows, or null outside a game
	 */
	static Snapshot.Lobby lobby(boolean canHost, Controller.Session session, boolean watching, Settings settings,
	                            Integer following, Snapshot.Hud hud) {
		Snapshot.RunningGame running = null;
		List<Snapshot.PublicSeat> seats = List.of();
		if (session != null) {
			Game game = session.game;
			running = new Snapshot.RunningGame(session.storytellerName, session.storytellerOnline, game.phase(), game.day(),
				game.night(), game.seats().size(), scriptName(game));
			// Who sits where is public: people watching can follow a player from here.
			seats = game.seats().stream().map(seat -> publicSeat(session, seat)).toList();
		}
		// The server's settings and the ways of showing deaths, for the settings screen: hosts only.
		return new Snapshot.Lobby(canHost, watching, canHost ? settingsJson(settings) : null,
			canHost ? executionStyles() : List.of(), canHost ? nightDeathStyles() : List.of(), running, seats, following, hud);
	}

	/**
	 * @param lastCircle in an empty circle, how many of the last game's players could be seated again; else null
	 * @param hud        what their HUD shows
	 * @param voice      whether Simple Voice Chat is there
	 */
	static Snapshot.Storyteller storyteller(Controller.Session session, List<RoleDefinition> pool, Map<String, String> scripts,
	                                        Settings settings, Integer lastCircle, Snapshot.Hud hud, boolean voice) {
		Game game = session.game;
		List<Snapshot.StorytellerSeat> seats = game.seats().stream().map(seat -> storytellerSeat(session, settings, seat))
			.toList();
		List<Snapshot.ScriptChoice> scriptChoices = new ArrayList<>();
		scripts.forEach((key, name) -> scriptChoices.add(new Snapshot.ScriptChoice(key, name)));
		// Last night's deaths, and who came back to life, for the "Show night deaths" button.
		List<String> deaths = new ArrayList<>();
		List<String> revivals = new ArrayList<>();
		if (game.phase() == Phase.DAY) {
			session.nightDeaths.forEach(id -> game.findSeat(id).ifPresent(seat -> deaths.add(seat.name())));
			session.nightRevivals.forEach(id -> game.findSeat(id).ifPresent(seat -> revivals.add(seat.name())));
		}
		return new Snapshot.Storyteller(game.phase(), game.day(), game.night(), game.currentThreshold(), characters(pool),
			scriptName(game), characters(game.fabled()), nightOrder(game, pool), aboutToDie(game), session.table,
			Controller.TABLES, settings.town().places().stream().map(Settings.Place::name).toList(), town(settings),
			scriptChoices, seats, characters(game.demonBluffs()), distribution(game), setupChanges(game, pool),
			vote(session, null), settingsJson(settings), executionStyles(), nightDeathStyles(), voteCounts(session),
			dayTimer(session), deaths, revivals, session.nightDeathsShown, nightSheet(session), suggestions(session),
			pendingInfo(session), session.openPrompt, warning(session),
			game.pendingWin().map(win -> new Snapshot.Result(win.winner(), win.reason(), false)).orElse(null),
			game.result().map(result -> new Snapshot.Result(result.winner(), result.reason(), game.resultAnnounced())).orElse(null),
			infoCards(), session.town.following(session.storyteller), lastCircle, hud, voice);
	}

	/**
	 * The Grimoire as the Storyteller shows it to a player whose character looks at it (the Spy, the Widow): every
	 * seat with its character, alignment and reminder tokens, and the vote, which the Grimoire shows too.
	 */
	static Snapshot.ShownGrimoire shownGrimoire(Controller.Session session) {
		Game game = session.game;
		return new Snapshot.ShownGrimoire(game.phase(), game.day(), game.night(), game.currentThreshold(), List.of(),
			scriptName(game), characters(game.fabled()), null, aboutToDie(game), session.table,
			game.seats().stream().map(seat -> grimoireSeat(session, seat)).toList(), vote(session, null), voteCounts(session),
			dayTimer(session));
	}

	/**
	 * @param hud      what their HUD shows
	 * @param watching whether they are in a show now: the mod shows it to them through the show's lens
	 */
	static Snapshot.Player player(Controller.Session session, Seat seat, PlayerNotes notes, List<RoleDefinition> pool,
	                              Snapshot.Hud hud, boolean watching) {
		Game game = session.game;
		PlayerView view = game.viewFor(seat.id());
		List<Snapshot.PublicSeat> seats = new ArrayList<>();
		for (PlayerView.PublicSeat s : view.circle()) {
			Seat at = game.seat(s.seatId());
			seats.add(new Snapshot.PublicSeat(s.seatId(), s.name(), s.alive(), s.hasGhostVote(), s.connected(),
				s.travellerCharacter(), at.playerId(), at.isEmpty(), revealed(session, at)));
		}
		Snapshot.Me me = new Snapshot.Me(view.character() == null || game.phase() == Phase.SETUP ? null : character(view.character()),
			view.toldTeam());
		List<Snapshot.Note> playerNotes = notes.notes().stream()
			.map(note -> new Snapshot.Note(note.id(), note.seatId(), note.label(), note.source())).toList();
		List<Message> messages = view.inbox();
		List<String> inbox = messages.subList(Math.max(0, messages.size() - INBOX_LIMIT), messages.size()).stream()
			.map(Message::text).toList();
		// Who won is the Storyteller's to show: a player's screen has it once they have.
		Snapshot.Result result = game.result().filter(r -> game.resultAnnounced())
			.map(r -> new Snapshot.Result(r.winner(), r.reason(), true)).orElse(null);
		// A public token is on the table for everyone, icon and all, so its character is part of it.
		return new Snapshot.Player(game.phase(), game.day(), game.night(), game.publicCurrentThreshold(), characters(pool),
			scriptName(game), characters(game.fabled()), nightOrder(game, pool), aboutToDie(game), session.table, view.seatId(),
			session.storytellerName, session.storyteller.toString(), me, seats, tokens(view.publicTokens()), notes.guesses(),
			playerNotes, notes.bluffs(), vote(session, seat), voteCounts(session), dayTimer(session),
			session.nightCards.getOrDefault(seat.id(), List.of()),
			session.grimoireShownTo.contains(seat.id()) ? shownGrimoire(session) : null, inbox,
			result, hud, watching);
	}

	// ------------------------------------------------------------ seats

	/** A seat as everyone knows it: who dies or comes back to life in the night shows at dawn. */
	private static Snapshot.PublicSeat publicSeat(Controller.Session session, Seat seat) {
		Game game = session.game;
		return new Snapshot.PublicSeat(seat.id(), seat.name(), game.looksAlive(seat), game.looksToHaveGhostVote(seat),
			seat.isConnected(), traveller(seat), seat.playerId(), seat.isEmpty(), revealed(session, seat));
	}

	/** A seat as the Grimoire has it, as it is, whatever the town has been told so far. */
	private static Snapshot.GrimoireSeat grimoireSeat(Controller.Session session, Seat seat) {
		boolean misled = seat.hasRole() && !seat.shownRole().id().equals(seat.trueRole().id());
		return new Snapshot.GrimoireSeat(seat.id(), seat.name(), seat.isAlive(), seat.hasGhostVote(), seat.isConnected(),
			traveller(seat), seat.playerId(), seat.isEmpty(), seat.hasRole() ? character(seat.trueRole()) : null,
			misled ? character(seat.shownRole()) : null, seat.team(), seat.hasRole() ? seat.knownTeam() : null,
			session.wantsToSpeak.contains(seat.id()), tokens(session.game.remindersOn(seat.id())));
	}

	/** A seat in the Storyteller's grimoire: the Grimoire's, with their home and where they are, and tonight's cards. */
	private static Snapshot.StorytellerSeat storytellerSeat(Controller.Session session, Settings settings, Seat seat) {
		Snapshot.GrimoireSeat g = grimoireSeat(session, seat);
		int index = session.game.seats().indexOf(seat);
		String inside = Controller.playerUuid(seat).flatMap(session.town::insideOf).orElse(null);
		return new Snapshot.StorytellerSeat(g.id(), g.name(), g.alive(), g.ghost(), g.connected(), g.traveller(), g.uuid(),
			g.empty(), g.character(), g.believes(), g.team(), g.thinksTeam(), g.hand(), g.tokens(),
			session.awake.contains(seat.id()), session.nightCards.getOrDefault(seat.id(), List.of()), session.revealedSeats.contains(seat.id()),
			session.revealing.contains(seat.id()), Controller.seesGrimoire(seat), session.grimoireShownTo.contains(seat.id()),
			settings.circle().home(index) != null, settings.town().door(index) != null, inside,
			inside != null && session.town.isPrivate(inside));
	}

	/** A Traveller's character, which is public; null for anyone else. */
	private static String traveller(Seat seat) {
		return seat.isTraveller() ? seat.trueRole().name() : null;
	}

	/**
	 * After the game, a seat whose character the Storyteller has shown to everyone carries it: the character, the
	 * alignment, and (for the Drunk) the character whose reminder token made them it.
	 */
	private static Snapshot.Revealed revealed(Controller.Session session, Seat seat) {
		if (!session.revealedSeats.contains(seat.id()) || !seat.hasRole()) {
			return null;
		}
		return new Snapshot.Revealed(character(seat.trueRole()), seat.team(),
			session.game.remindersOn(seat.id()).stream().map(ReminderToken::label).toList());
	}

	// ------------------------------------------------------------ the town

	/**
	 * What is placed in the world, for the Town screen: the circle, each seat's own place, home spot and door (by the
	 * seat's number), and the public places.
	 */
	private static Snapshot.Town town(Settings settings) {
		Settings.Circle circle = settings.circle();
		Settings.Town town = settings.town();
		List<Snapshot.TownRow> rows = new ArrayList<>();
		int count = Math.max(circle.seats().size(), Math.max(circle.homes().size(), town.doors().size()));
		for (int i = 0; i < count; i++) {
			Settings.Pos seat = circle.seat(i);
			Settings.Pos home = circle.home(i);
			Settings.Door door = town.door(i);
			rows.add(new Snapshot.TownRow(seat == null ? null : new Snapshot.Spot(at(seat.x(), seat.y(), seat.z())),
				home == null ? null : new Snapshot.Home(at(home.x(), home.y(), home.z()), home.yaw() == null ? null : compass(home.yaw())),
				door == null ? null : new Snapshot.Door(at(door.x(), door.y(), door.z()), door.inside(), door.width())));
		}
		List<Snapshot.Place> places = town.places().stream().map(place -> {
			Settings.Door door = place.door();
			return new Snapshot.Place(at(door.x(), door.y(), door.z()), door.inside(), door.width(), place.name());
		}).toList();
		return new Snapshot.Town(circle.placed(), circle.dimension(), new Snapshot.Spot(at(circle.x(), circle.y(), circle.z())),
			rows, places);
	}

	private static String at(double x, double y, double z) {
		return (int) Math.floor(x) + " " + (int) Math.floor(y) + " " + (int) Math.floor(z);
	}

	/** A yaw in a word, to the nearest of eight: Minecraft's 0 is south, 90 west, 180 north, 270 east. */
	static String compass(float yaw) {
		String[] words = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
		return words[Math.floorMod(Math.round(yaw / 45f), 8)];
	}

	// ------------------------------------------------------------ the night

	/**
	 * The order the script's characters wake in on the first night and on the others: every character of the script
	 * that wakes (in play or not) with what the night sheet says to do, between dusk and dawn. Who is in play is not
	 * said here: the Storyteller's grimoire marks that itself from its seats.
	 */
	private static Snapshot.NightOrder nightOrder(Game game, List<RoleDefinition> pool) {
		return new Snapshot.NightOrder(nightOrder(game, pool, true), nightOrder(game, pool, false));
	}

	private static List<Snapshot.NightOrderEntry> nightOrder(Game game, List<RoleDefinition> pool, boolean first) {
		NightOrderSheet sheet = game.nightOrderSheet();
		List<String> order = sheet.forNight(first);
		int dawn = order.indexOf(NightOrderSheet.DAWN);
		record Entry(double slot, double tie, Snapshot.NightOrderEntry entry) {
		}
		List<Entry> entries = new ArrayList<>();
		for (int slot = 0; slot < order.size(); slot++) {
			Snapshot.NightOrderEntry marker = switch (order.get(slot)) {
				case NightOrderSheet.DUSK -> marker(NightStep.Kind.DUSK, "Dusk", "Everyone closes their eyes.");
				case NightOrderSheet.DAWN -> marker(NightStep.Kind.DAWN, "Dawn", "Wait a few seconds, then call for eyes open.");
				case NightOrderSheet.MINION_INFO -> first ? marker(NightStep.Kind.MINION_INFO, "Minion info",
					"With 7 or more players, wake the Minions together. Show them who the Demon is and each other.") : null;
				case NightOrderSheet.DEMON_INFO -> first ? marker(NightStep.Kind.DEMON_INFO, "Demon info",
					"With 7 or more players, wake the Demon. Show them their Minions and three good characters not in play.") : null;
				default -> null;
			};
			if (marker != null) {
				entries.add(new Entry(slot, 0, marker));
			}
		}
		Set<String> seen = new HashSet<>();
		List<RoleDefinition> waking = new ArrayList<>(game.fabled());
		// Travellers come and go: only the ones at the table are on the list.
		Set<String> seated = new HashSet<>();
		game.seats().stream().filter(Seat::hasRole).forEach(seat -> seated.add(seat.trueRole().id()));
		pool.stream().filter(r -> r.type() != CharacterType.FABLED && r.type() != CharacterType.LORIC)
			.filter(r -> r.type() != CharacterType.TRAVELLER || seated.contains(r.id()))
			.forEach(waking::add);
		for (RoleDefinition role : waking) {
			if (!seen.add(role.id())) {
				continue;
			}
			int slot = sheet.indexOf(role.id(), first);
			double fallback = first ? role.firstNight() : role.otherNight();
			if (slot < 0 && fallback <= 0) {
				continue;
			}
			Snapshot.NightOrderEntry entry = new Snapshot.NightOrderEntry(NightStep.Kind.CHARACTER, role.id(), role.name(),
				role.type(), first ? role.firstNightReminder() : role.otherNightReminder());
			// A character the sheet doesn't list wakes just before dawn, in the order of its own night number.
			entries.add(slot >= 0 ? new Entry(slot, 0, entry) : new Entry(dawn - 0.5, fallback, entry));
		}
		entries.sort(Comparator.comparingDouble(Entry::slot).thenComparingDouble(Entry::tie));
		return entries.stream().map(Entry::entry).toList();
	}

	private static Snapshot.NightOrderEntry marker(NightStep.Kind kind, String name, String reminder) {
		return new Snapshot.NightOrderEntry(kind, null, name, null, reminder);
	}

	/**
	 * Tonight's order for the night helper, step by step: whether each step's player wakes tonight (if not, why not:
	 * greyed in the grimoire), which the Storyteller has done, and the one the helper is on.
	 */
	private static List<Snapshot.SheetStep> nightSheet(Controller.Session session) {
		Set<String> done = session.nightDone();
		if (!session.game.phase().isNight()) {
			return List.of();
		}
		List<Snapshot.SheetStep> sheet = new ArrayList<>();
		for (NightStep step : NightOrder.tonight(session.game)) {
			AbilityRunner.Wake wake = step.kind() == NightStep.Kind.CHARACTER && step.seatId() >= 0
				? session.runner.wakeTonight(step.seatId()) : AbilityRunner.Wake.YES;
			String key = Controller.key(step);
			sheet.add(new Snapshot.SheetStep(step.kind(), step.label(), step.seatId(), step.seatDead(), step.reminder(),
				wake.wakes(), wake.why(), key, done.contains(key), key.equals(session.nightStep)));
		}
		return sheet;
	}

	// ------------------------------------------------------------ the Storyteller's work

	/** What the mod suggests the Storyteller does now. */
	private static List<Snapshot.Suggestion> suggestions(Controller.Session session) {
		return session.runner.pendingSuggestions().stream()
			.map(s -> new Snapshot.Suggestion(s.id(), s.text(), s.effect() instanceof Suggestion.DeclareWin)).toList();
	}

	/** The information worked out for each player, in a few words and piece by piece, as it goes on a night card. */
	private static List<Snapshot.PendingInfo> pendingInfo(Controller.Session session) {
		List<Snapshot.PendingInfo> info = new ArrayList<>();
		session.suggestions.forEach((seatId, text) -> {
			List<Snapshot.Shown> shown = session.infoShown.getOrDefault(seatId, List.of());
			String brief = shown.isEmpty() ? text : String.join(", ", shown.stream().map(Snapshot.Shown::label).toList());
			info.add(new Snapshot.PendingInfo(seatId, text, brief, shown, session.infoCaveats.getOrDefault(seatId, List.of())));
		});
		return info;
	}

	/** The prompt the Storyteller has open for an ability the mod runs. */
	static Snapshot.Prompt prompt(int seatId, AbilityPrompt p, List<String> warnings) {
		return new Snapshot.Prompt(seatId, p.label(), p.instruction(), p.minTargets(), p.maxTargets(), p.allowSelf(), true,
			p.characters(), !p.byStoryteller(), warnings);
	}

	private static Snapshot.Warning warning(Controller.Session session) {
		return session.warning.isEmpty() ? null : new Snapshot.Warning(session.warningId, session.warning);
	}

	private static List<Snapshot.InfoCard> infoCards() {
		return Arrays.stream(InfoCard.values())
			.map(card -> new Snapshot.InfoCard(card.id(), card == InfoCard.CUSTOM ? "Custom text" : card.title())).toList();
	}

	/** How many of each type a game of this size has, for choosing the characters to deal. */
	private static Snapshot.Counts distribution(Game game) {
		try {
			Distribution d = Distribution.forPlayerCount(game.nonTravellerCount());
			return new Snapshot.Counts(d.townsfolk(), d.outsiders(), d.minions(), d.demons());
		} catch (GameRuleException e) {
			// Too few or too many players for the table of numbers: nothing to suggest.
			return null;
		}
	}

	/**
	 * The characters that change those numbers when they are in play (the Baron: two more Outsiders, in place of two
	 * Townsfolk), for the screen that chooses the characters to deal.
	 */
	private static Map<String, Integer> setupChanges(Game game, List<RoleDefinition> pool) {
		Map<String, Integer> changes = new LinkedHashMap<>();
		if (game.phase() == Phase.SETUP) {
			for (RoleDefinition role : pool) {
				int outsiders = outsidersAdded(role);
				if (outsiders != 0) {
					changes.put(role.id(), outsiders);
				}
			}
		}
		return changes;
	}

	/** How many more Outsiders (in place of as many Townsfolk) a game has with this character in play; fewer, below 0. */
	private static int outsidersAdded(RoleDefinition role) {
		if (role.behaviour() == null) {
			return 0;
		}
		Distribution usual = new Distribution(9, 4, 3, 1);
		return Abilities.create(role.behaviour()).adjustDistribution(usual).outsiders() - usual.outsiders();
	}

	/** The server's settings (settings.json), for the settings screen. */
	private static JsonObject settingsJson(Settings settings) {
		return JsonParser.parseString(settings.toJson()).getAsJsonObject();
	}

	private static List<Snapshot.Style> executionStyles() {
		return Arrays.stream(ExecutionStyle.values())
			.map(style -> new Snapshot.Style(style.id(), style.label(), style.description())).toList();
	}

	private static List<Snapshot.Style> nightDeathStyles() {
		return Arrays.stream(NightDeathStyle.values())
			.map(style -> new Snapshot.Style(style.id(), style.label(), style.description())).toList();
	}

	// ------------------------------------------------------------ the day

	/**
	 * The current vote: who nominated whom, raised hands, hands the clock has locked in, and the clock itself so
	 * screens can draw its hand; for a player, their own hand too.
	 *
	 * @param viewer the player it is for, or null
	 */
	private static Snapshot.Vote vote(Controller.Session session, Seat viewer) {
		Nomination vote = session.game.currentVote().orElse(null);
		if (vote == null) {
			return null;
		}
		VoteClock clock = session.clock;
		Snapshot.Clock hand = clock == null ? null : new Snapshot.Clock(clock.countdownLeft(), clock.fromSeat(),
			clock.toSeat(), clock.moveTicks() + clock.pauseTicks(), clock.moveTicks(), clock.order());
		boolean myHand = viewer != null && vote.raisedHands().contains(viewer.id());
		boolean canVote = viewer != null && (vote.kind() == Nomination.Kind.EXILE || viewer.canVoteForExecution())
			&& !vote.isLocked(viewer.id());
		boolean myVoteLocked = viewer != null && vote.isLocked(viewer.id());
		return new Snapshot.Vote(vote.kind(), vote.nominatorSeatId(), vote.nomineeSeatId(), List.copyOf(vote.raisedHands()),
			List.copyOf(vote.lockedHands()), hand, myHand, canVote, myVoteLocked);
	}

	/**
	 * The number above each voter the clock counted: the vote being counted, or the last one, until the next
	 * nomination. Public, like raised hands.
	 */
	private static Map<Integer, Integer> voteCounts(Controller.Session session) {
		return session.game.currentVote().map(Controller::voteNumbers).orElse(session.lastCount);
	}

	/** The part of the day and its timer (-1 seconds: no limit); null outside the day. */
	private static Snapshot.DayTimer dayTimer(Controller.Session session) {
		if (session.dayPart == null || session.game.phase() != Phase.DAY) {
			return null;
		}
		Snapshot.DayTimer.Part part = switch (session.dayPart) {
			case DISCUSSION -> Snapshot.DayTimer.Part.DISCUSSION;
			case NOMINATIONS -> Snapshot.DayTimer.Part.NOMINATIONS;
		};
		return new Snapshot.DayTimer(part, Controller.secondsLeft(session));
	}

	// ------------------------------------------------------------ parts

	private static String scriptName(Game game) {
		return game.script().map(script -> script.name()).orElse(null);
	}

	private static Integer aboutToDie(Game game) {
		return game.aboutToDie().map(Seat::id).orElse(null);
	}

	/** Reminder tokens: their label, seat, whether they're public, and the character they belong to. */
	private static List<Snapshot.Token> tokens(List<ReminderToken> tokens) {
		return tokens.stream().map(t -> new Snapshot.Token(t.id(), t.label(), t.seatId(), t.isPublic(), t.sourceRoleId()))
			.toList();
	}

	private static List<Snapshot.Character> characters(List<RoleDefinition> roles) {
		return roles.stream().map(Snapshots::character).toList();
	}

	static Snapshot.Character character(RoleDefinition role) {
		List<String> reminders = new ArrayList<>(role.reminders());
		reminders.addAll(role.globalReminders());
		return new Snapshot.Character(role.id(), role.name(), role.type(), role.ability(), reminders, role.neverDealt());
	}
}
