package dev.clocktower.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.action.Action;
import dev.clocktower.core.Caveats;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightOrderSheet;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PlayerView;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.SpecialCards;
import dev.clocktower.core.Team;
import dev.clocktower.core.TownView;
import dev.clocktower.core.VoteClock;
import dev.clocktower.core.ability.Abilities;
import dev.clocktower.core.ability.BlastAndPointing;
import dev.clocktower.core.ability.Suggestion;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The state sent to each person's screens: a {@link Snapshot}.
 *
 * <ul>
 *   <li>{@link #storyteller}: everything, for the Storyteller's grimoire.</li>
 *   <li>{@link #player}: only what that player may know: their own view
 *       ({@link Game#viewFor}), what the whole town sees of the game ({@link Game#townView}), tonight's
 *       messages to them (a copy of the Grimoire may be on one: the Spy's, the Widow's) and their own notes.</li>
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
			TownView town = session.game.townView();
			running = new Snapshot.RunningGame(session.storytellerName, session.storytellerOnline, town.phase(), town.day(),
				town.night(), town.seats().size(), scriptName(session.game));
			// Who sits where is public: people watching can follow a player from here.
			seats = publicSeats(session, town);
		}
		// The server's settings and the ways of showing deaths, for the settings screen: hosts only.
		return new Snapshot.Lobby(canHost, watching, canHost ? settingsJson(settings) : null,
			canHost ? executionStyles() : List.of(), canHost ? nightDeathStyles() : List.of(), running, seats, following, hud);
	}

	/**
	 * @param lastCircle in an empty circle, how many of the last game's players could be seated again; else null
	 * @param hud        what their HUD shows
	 * @param voice      whether Simple Voice Chat is there
	 * @param showOn     whether anyone in the circle is still being shown something in the square
	 */
	static Snapshot.Storyteller storyteller(Controller.Session session, List<RoleDefinition> pool, Map<String, String> scripts,
	                                        Settings settings, Integer lastCircle, Snapshot.Hud hud, boolean voice, boolean showOn) {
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
			scriptName(game), characters(game.fabled()), nightOrder(game, pool), game.aboutToDie().map(Seat::id).orElse(null), session.table,
			Controller.TABLES, settings.town().places().stream().map(Settings.Place::name).toList(), town(settings),
			scriptChoices, seats, characters(game.demonBluffs()), game.charactersInPlay(),
			setupChanges(game, pool), vote(session, null), settingsJson(settings), executionStyles(), nightDeathStyles(),
			session.day.voteNumbers(), game.phase() == Phase.DAY ? session.day.timer() : null, deaths, revivals,
			session.nightDeathsShown, session.nightHelper.sheet(), suggestions(session), session.nightHelper.waitingAnswers(),
			session.nightHelper.prompt(), warning(session),
			game.pendingWin().map(win -> new Snapshot.Result(win.winner(), win.reason(), false)).orElse(null),
			game.result().map(result -> new Snapshot.Result(result.winner(), result.reason(), game.resultAnnounced())).orElse(null),
			session.messages.evilInfo(), session.town.following(session.storyteller), lastCircle, hud, voice, session.pointing.storytellers(), showOn,
			game.markIsSecret(), game.theOneDemon().map(Seat::id).orElse(null));
	}

	/**
	 * A copy of the Grimoire as it is now, for a player whose character looks at it (the Spy, the Widow): every seat with
	 * its character, alignment and reminder tokens, and the Demon's bluffs. In the night it says who has died in it; by day
	 * the living and the dead are as the town has seen them.
	 */
	static Snapshot.GrimoireCopy grimoireCopy(Controller.Session session) {
		Game game = session.game;
		TownView town = game.townView();
		boolean night = game.phase().isNight();
		List<Snapshot.GrimoireSeat> seats = game.seats().stream()
			.map(seat -> night ? grimoireSeat(session, seat) : grimoireSeat(session, seat, town)).toList();
		return new Snapshot.GrimoireCopy(night ? game.phase() : town.phase(), night ? game.day() : town.day(),
			night ? game.night() : town.night(), List.of(), scriptName(game), characters(game.fabled()), null, session.table,
			numbered(seats), characters(game.demonBluffs()));
	}

	/** The same, but as the Storyteller made it: the characters, sides, reminder tokens and bluffs are theirs. */
	static Snapshot.GrimoireCopy grimoireCopy(Controller.Session session, Action.Copy made, Function<String, Snapshot.Character> characters) {
		Snapshot.GrimoireCopy copy = grimoireCopy(session);
		Map<Integer, Action.CopiedSeat> seats = new HashMap<>();
		made.seats().forEach(seat -> seats.put(seat.seat(), seat));
		if (!seats.keySet().equals(copy.seats().stream().map(Snapshot.GrimoireSeat::id).collect(Collectors.toSet()))) {
			throw new GameRuleException("The circle has changed since that copy was made: open it again.");
		}
		return copy.withSeats(numbered(copy.seats().stream().map(seat -> {
			Action.CopiedSeat as = seats.get(seat.id());
			return seat.withCharacter(characters.apply(as.character()), characters.apply(as.believes()), team(as.team()))
				.withTokens(as.tokens().stream().map(token -> new Snapshot.Token(0, Snapshot.Shown.word(token.label()).label(), seat.id(),
					token.isPublic(), Optional.ofNullable(characters.apply(token.source())).map(Snapshot.Character::id).orElse(""))).toList());
		}).toList())).withBluffs(made.bluffs().stream().map(characters).filter(Objects::nonNull).toList());
	}

	/** Their tokens numbered from 1 round the circle: the game's own numbers say in what order the tokens were laid down. */
	private static List<Snapshot.GrimoireSeat> numbered(List<Snapshot.GrimoireSeat> seats) {
		int[] next = {1};
		return seats.stream().map(seat -> seat.withTokens(seat.tokens().stream()
			.map(token -> new Snapshot.Token(next[0]++, token.label(), token.seat(), token.isPublic(), token.source())).toList())).toList();
	}

	private static Team team(String word) {
		return Arrays.stream(Team.values()).filter(team -> team.name().equalsIgnoreCase(word)).findFirst().orElse(null);
	}

	/**
	 * @param hud      what their HUD shows
	 * @param watching whether they are in a show now: the mod shows it to them through the show's lens
	 */
	static Snapshot.Player player(Controller.Session session, Seat seat, PlayerNotes notes, List<RoleDefinition> pool,
	                              Snapshot.Hud hud, boolean watching) {
		Game game = session.game;
		TownView town = game.townView();
		PlayerView view = game.viewFor(seat.id());
		Snapshot.Me me = new Snapshot.Me(view.character() == null ? null : character(view.character()),
			view.toldTeam());
		List<Snapshot.Note> playerNotes = notes.notes().stream()
			.map(note -> new Snapshot.Note(note.id(), note.seatId(), note.label(), note.source())).toList();
		List<Message> messages = view.inbox();
		List<String> inbox = messages.subList(Math.max(0, messages.size() - INBOX_LIMIT), messages.size()).stream()
			.map(Message::text).toList();
		// (Not why: it may name a character the Storyteller hasn't shown.)
		Snapshot.Result result = game.publicResult().map(r -> new Snapshot.Result(r.winner(), "", true)).orElse(null);
		// A public token is on the table for everyone, icon and all, so its character is part of it.
		return new Snapshot.Player(town.phase(), town.day(), town.night(), town.votesNeeded(), characters(pool),
			scriptName(game), characters(game.fabled()), nightOrder(game, pool), town.aboutToDie(), session.table, seat.id(),
			session.storytellerName, session.storyteller.toString(), me, publicSeats(session, town, seat), publicTokens(town.tokens()), notes.guesses(),
			playerNotes, notes.bluffs(), vote(session, seat), session.day.townNumbers(), session.day.townTimer(),
			// (With the game over the night's messages are put away, as the app's are.)
			town.phase() == Phase.ENDED ? List.of() : session.messages.of(seat.id()), SpecialCards.answers(seat, town.phase(), town.day()), inbox, result,
			hud, watching, session.pointing.seenBy(seat), session.eyes.own(seat), session.eyes.noticedBy(seat));
	}

	// ------------------------------------------------------------ seats

	/** The circle as the town sees it, for the screens, with who sits in each seat and what has been revealed. */
	private static List<Snapshot.PublicSeat> publicSeats(Controller.Session session, TownView town) {
		return publicSeats(session, town, null);
	}

	/** The same for one of the players: whoever has spent their ghost vote in a secret vote knows it before the town does. */
	private static List<Snapshot.PublicSeat> publicSeats(Controller.Session session, TownView town, Seat viewer) {
		return town.seats().stream().map(s -> {
			Seat at = session.game.seat(s.seatId());
			return new Snapshot.PublicSeat(s.seatId(), s.name(), s.alive(), s.hasGhostVote() && (at != viewer || at.hasGhostVote()), s.connected(),
				s.travellerCharacter(), at.playerId(), at.isEmpty(), revealed(session, at));
		}).toList();
	}

	/** A seat as the Grimoire has it, as it is, whatever the town has been told so far. */
	private static Snapshot.GrimoireSeat grimoireSeat(Controller.Session session, Seat seat) {
		return grimoireSeat(session, seat, seat.isAlive(), seat.hasGhostVote());
	}

	/** The same, with its player as alive or dead as the town sees them. */
	private static Snapshot.GrimoireSeat grimoireSeat(Controller.Session session, Seat seat, TownView town) {
		TownView.PublicSeat seen = town.seat(seat.id()).orElseThrow();
		return grimoireSeat(session, seat, seen.alive(), seen.hasGhostVote());
	}

	private static Snapshot.GrimoireSeat grimoireSeat(Controller.Session session, Seat seat, boolean alive, boolean ghostVote) {
		// (With the game over, the one who held the Chef and was the Drunk is the Drunk.)
		boolean over = session.game.phase() == Phase.ENDED && seat.hasRole();
		RoleDefinition is = over ? session.game.characterOf(seat) : seat.trueRole();
		RoleDefinition had = over && !is.id().equals(seat.trueRole().id()) ? seat.trueRole() : seat.shownRole();
		return new Snapshot.GrimoireSeat(seat.id(), seat.name(), alive, ghostVote, seat.isConnected(),
			traveller(seat), seat.playerId(), seat.isEmpty(), seat.hasRole() ? character(is) : null,
			seat.hasRole() && !had.id().equals(is.id()) ? character(had) : null, seat.team(), tokens(session.game.remindersOn(seat.id())));
	}

	/** A seat in the Storyteller's grimoire: the Grimoire's, with their home and where they are, and tonight's cards. */
	private static Snapshot.StorytellerSeat storytellerSeat(Controller.Session session, Settings settings, Seat seat) {
		Snapshot.GrimoireSeat g = grimoireSeat(session, seat);
		boolean looksAtGrimoire = SpecialCards.looksAtGrimoire(session.game, seat);
		int index = session.game.seats().indexOf(seat);
		String inside = Controller.playerUuid(seat).flatMap(session.town::insideOf).orElse(null);
		return new Snapshot.StorytellerSeat(g.id(), g.name(), g.alive(), g.ghost(), g.connected(), g.traveller(),
			seat.isExiled(), g.uuid(), g.empty(), g.character(), g.believes(), g.team(), seat.hasRole() ? seat.knownTeam() : null,
			seat.hasRole() ? session.game.sideToTell(seat) : null,
			session.day.wantsToSpeak(seat.id()), g.tokens(), session.nightHelper.isAwake(seat.id()), session.messages.of(seat.id()),
			session.revealedSeats.contains(seat.id()), session.revealing.contains(seat.id()), looksAtGrimoire,
			looksAtGrimoire ? Caveats.ofTheGrimoire(session.game, seat) : Caveats.ownState(session.game, seat),
			SpecialCards.cards(session.game, seat).stream().map(card -> new Snapshot.NightCard(card.id(), card.title(), List.of())).toList(),
			SpecialCards.signs(seat),
			settings.circle().home(index) != null, settings.town().door(index) != null, inside,
			inside != null && session.town.isPrivate(inside), session.eyes.opensThem(seat) ? session.eyes.of(seat) : null);
	}

	/** A Traveller's character, which is public; null for anyone else. */
	private static String traveller(Seat seat) {
		return seat.isTraveller() ? seat.trueRole().name() : null;
	}

	/**
	 * After the game, a seat whose character the Storyteller has shown to everyone carries it: who they truly were, the
	 * character they held where that was another's (the Drunk's Chef), the alignment, and what the reminder tokens beside
	 * it say.
	 */
	private static Snapshot.Revealed revealed(Controller.Session session, Seat seat) {
		if (!session.revealedSeats.contains(seat.id()) || !seat.hasRole()) {
			return null;
		}
		RoleDefinition was = session.game.characterOf(seat);
		return new Snapshot.Revealed(character(was), was.id().equals(seat.trueRole().id()) ? null : character(seat.trueRole()), seat.team(),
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
	 * that wakes (in play or not) with what the night sheet says to do, and the sheet's markers in their places. Who is
	 * in play is not said here: the Storyteller's grimoire marks that itself from its seats.
	 */
	private static Snapshot.NightOrder nightOrder(Game game, List<RoleDefinition> pool) {
		List<RoleDefinition> waking = new ArrayList<>(game.fabled());
		// Travellers come and go: only the ones at the table are on the list.
		Set<String> seated = new HashSet<>();
		game.seats().stream().filter(Seat::hasRole).forEach(seat -> seated.add(seat.trueRole().id()));
		pool.stream().filter(r -> r.type() != CharacterType.FABLED && r.type() != CharacterType.LORIC)
			.filter(r -> r.type() != CharacterType.TRAVELLER || seated.contains(r.id()))
			.forEach(waking::add);
		NightOrderSheet sheet = game.nightOrderSheet();
		return new Snapshot.NightOrder(entries(NightOrder.forCharacters(sheet, waking, true)),
			entries(NightOrder.forCharacters(sheet, waking, false)));
	}

	private static List<Snapshot.NightOrderEntry> entries(List<NightOrder.Entry> night) {
		return night.stream()
			.map(entry -> new Snapshot.NightOrderEntry(entry.kind(), entry.id(), entry.name(), entry.type(), entry.reminder()))
			.toList();
	}

	// ------------------------------------------------------------ the Storyteller's work

	/** What the mod suggests the Storyteller does now. */
	private static List<Snapshot.Suggestion> suggestions(Controller.Session session) {
		return session.runner.pendingSuggestions().stream()
			.map(s -> new Snapshot.Suggestion(s.id(), s.text(), s.effect() instanceof Suggestion.DeclareWin, toCome(session, s.effect()))).toList();
	}

	/** Something that is still to come of the day's execution; null for what is only applied. */
	private static Snapshot.ToCome toCome(Controller.Session session, Suggestion.Effect effect) {
		return switch (effect) {
			case Suggestion.Explode explosion -> new Snapshot.ToCome("Explode", whoLives(session, explosion));
			case Suggestion.StartPointing _ -> new Snapshot.ToCome("Start pointing", null);
			default -> null;
		};
	}

	private static Snapshot.Picks whoLives(Controller.Session session, Suggestion.Explode explosion) {
		Game game = session.game;
		BlastAndPointing blast = session.runner.blastAndPointing();
		return new Snapshot.Picks(blast.asksWhoLives(explosion) ? explosion.alive() : 0, game.seats().stream().filter(game::reallyAlive).map(Seat::id).toList(),
			explosion.picked(), blast.sparedFromABlast());
	}

	private static Snapshot.Warning warning(Controller.Session session) {
		return session.warning.isEmpty() ? null : new Snapshot.Warning(session.warningId, session.warning);
	}

	/**
	 * The characters that change how many of each type a game has (the Baron: two more Outsiders, in place of two
	 * Townsfolk), for the screen that chooses the characters to deal.
	 */
	private static Map<String, Integer> setupChanges(Game game, List<RoleDefinition> pool) {
		return game.phase() == Phase.SETUP ? Abilities.outsidersAdded(pool) : Map.of();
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
	 * screens can draw its hand; for a player what the town may see of that, and their own hand too.
	 *
	 * @param viewer the player it is for, or null for the Storyteller
	 */
	private static Snapshot.Vote vote(Controller.Session session, Seat viewer) {
		Nomination vote = session.game.currentVote().orElse(null);
		if (vote == null) {
			return null;
		}
		VoteClock clock = session.day.voteClock();
		Snapshot.Clock hand = clock == null ? null : new Snapshot.Clock(clock.countdownLeft(), clock.fromSeat(),
			clock.toSeat(), clock.moveTicks() + clock.pauseTicks(), clock.moveTicks(), clock.order());
		if (viewer == null) {
			String hiddenBy = clock == null && vote.kind() == Nomination.Kind.EXECUTION
				? session.game.votesHiddenBy().map(RoleDefinition::name).orElse(vote.isSecret() ? "" : null) : null;
			return new Snapshot.Vote(vote.kind(), vote.nominatorSeatId(), vote.nomineeSeatId(), List.copyOf(vote.raisedHands()),
				List.copyOf(vote.lockedHands()), session.game.votesCounted(), hand, false, false, false, vote.isSecret(), hiddenBy);
		}
		TownView.Vote seen = session.game.townView().vote();
		boolean mayVote = vote.kind() == Nomination.Kind.EXILE || viewer.canVoteForExecution();
		return new Snapshot.Vote(seen.kind(), seen.nominator(), seen.nominee(), seen.hands(), seen.locked(), seen.count(), hand,
			vote.raisedHands().contains(viewer.id()), mayVote && !vote.isLocked(viewer.id()), vote.isLocked(viewer.id()), seen.secret(), null);
	}

	// ------------------------------------------------------------ parts

	private static String scriptName(Game game) {
		return game.script().map(script -> script.name()).orElse(null);
	}

	/** Reminder tokens: their label, seat, whether they're public, and the character they belong to. */
	private static List<Snapshot.Token> tokens(List<ReminderToken> tokens) {
		return tokens.stream().map(t -> new Snapshot.Token(t.id(), t.label(), t.seatId(), t.isPublic(), t.sourceRoleId()))
			.toList();
	}

	/** The tokens everyone sees, for a player: numbered 1, 2 ... (The game's own number tells how many were laid before it.) */
	private static List<Snapshot.Token> publicTokens(List<ReminderToken> tokens) {
		return IntStream.range(0, tokens.size()).mapToObj(i -> new Snapshot.Token(i + 1, tokens.get(i).label(), tokens.get(i).seatId(), true,
			tokens.get(i).sourceRoleId())).toList();
	}

	private static List<Snapshot.Character> characters(List<RoleDefinition> roles) {
		return roles.stream().map(Snapshots::character).toList();
	}

	static Snapshot.Character character(RoleDefinition role) {
		List<String> reminders = new ArrayList<>(role.reminders());
		reminders.addAll(role.globalReminders());
		return new Snapshot.Character(role.id(), role.name(), role.type(), role.ability(), reminders, role.specials());
	}
}
