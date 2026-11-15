package dev.clocktower.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.clocktower.core.Game;
import dev.clocktower.core.Message;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PlayerView;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.ability.Suggestion;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * The grimoire state sent to each person's screen, as JSON.
 *
 * <ul>
 *   <li>{@link #storyteller}: everything, for the Storyteller's grimoire.</li>
 *   <li>{@link #player}: only what that player may know. It is built from
 *       {@link Game#viewFor} (so other players' characters, true characters and
 *       private tokens are never included) plus the player's own notes.</li>
 * </ul>
 */
public final class Snapshots {
	/** An ability prompt the Storyteller has open in their grimoire. */
	public record OpenPrompt(int seatId, String label, String instruction, int minTargets, int maxTargets,
	                         boolean allowSelf, boolean automatic, List<String> warnings) {
	}

	private static final int INBOX_LIMIT = 30;

	private Snapshots() {
	}

	/**
	 * What someone outside the game sees: whether a game is running, who runs it and how far along
	 * it is (all public), whether they are watching, and whether they may host.
	 *
	 * @param session the running game, or null
	 */
	static String lobby(boolean canHost, Controller.Session session, boolean watching, Settings settings, Integer following) {
		JsonObject root = new JsonObject();
		root.addProperty("role", "none");
		root.addProperty("canHost", canHost);
		if (canHost) {
			addSettings(root, settings);
		}
		root.addProperty("watching", watching);
		if (session != null) {
			Game game = session.game;
			JsonObject g = new JsonObject();
			g.addProperty("storyteller", session.storytellerName);
			g.addProperty("storytellerOnline", session.storytellerOnline);
			g.addProperty("phase", game.phase().name().toLowerCase(Locale.ROOT));
			g.addProperty("day", game.day());
			g.addProperty("night", game.night());
			g.addProperty("players", game.seats().size());
			g.addProperty("script", game.script().map(sc -> sc.name()).orElse(null));
			root.add("game", g);
			// Who sits where is public: people watching can follow a player from here.
			JsonArray seats = new JsonArray();
			game.seats().forEach(seat -> seats.add(publicSeat(seat)));
			root.add("seats", seats);
			root.addProperty("following", following);
		}
		return root.toString();
	}

	static JsonObject storyteller(Controller.Session session, List<RoleDefinition> pool, java.util.Map<String, String> scripts,
	                              Settings settings) {
		Game game = session.game;
		JsonObject root = common("storyteller", game, pool);
		JsonArray scriptList = new JsonArray();
		scripts.forEach((key, name) -> {
			JsonObject o = new JsonObject();
			o.addProperty("key", key);
			o.addProperty("name", name);
			scriptList.add(o);
		});
		root.add("scripts", scriptList);
		JsonArray seats = new JsonArray();
		for (Seat seat : game.seats()) {
			JsonObject s = publicSeat(seat);
			s.add("char", seat.hasRole() ? character(seat.trueRole()) : JsonNull.INSTANCE);
			boolean misled = seat.hasRole() && !seat.shownRole().id().equals(seat.trueRole().id());
			s.add("believes", misled ? character(seat.shownRole()) : JsonNull.INSTANCE);
			s.addProperty("team", seat.team() == null ? null : seat.team().name().toLowerCase(Locale.ROOT));
			s.addProperty("awake", session.awake.contains(seat.id()));
			JsonArray tokens = new JsonArray();
			game.remindersOn(seat.id()).forEach(t -> tokens.add(token(t)));
			s.add("tokens", tokens);
			seats.add(s);
		}
		root.add("seats", seats);
		root.add("bluffs", characters(game.demonBluffs()));
		root.add("fabled", characters(game.fabled()));
		root.addProperty("script", game.script().map(sc -> sc.name()).orElse(null));
		root.add("vote", vote(session, null));

		addSettings(root, settings);
		root.add("voteCounts", voteCounts(session));
		root.add("dayTimer", dayTimer(session));
		// Last night's deaths, for the "Show night deaths" button.
		JsonArray deaths = new JsonArray();
		if (game.phase() == Phase.DAY) {
			session.nightDeaths.forEach(id -> game.findSeat(id).ifPresent(seat -> deaths.add(seat.name())));
		}
		root.add("nightDeaths", deaths);
		root.addProperty("nightDeathsShown", session.nightDeathsShown);

		JsonArray sheet = new JsonArray();
		if (game.phase().isNight()) {
			for (NightStep step : NightOrder.tonight(game)) {
				JsonObject st = new JsonObject();
				st.addProperty("kind", step.kind().name().toLowerCase(Locale.ROOT));
				st.addProperty("label", step.label());
				st.addProperty("seat", step.seatId());
				st.addProperty("dead", step.seatDead());
				st.addProperty("reminder", step.reminder());
				// The night helper: does this player wake tonight, and if not, why not (greyed in the grimoire).
				AbilityRunner.Wake wake = step.kind() == NightStep.Kind.CHARACTER && step.seatId() >= 0
					? session.runner.wakeTonight(step.seatId()) : AbilityRunner.Wake.YES;
				st.addProperty("wakes", wake.wakes());
				st.addProperty("why", wake.why());
				sheet.add(st);
			}
		}
		root.add("nightSheet", sheet);

		JsonArray suggestions = new JsonArray();
		for (Suggestion suggestion : session.runner.pendingSuggestions()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", suggestion.id());
			o.addProperty("text", suggestion.text());
			suggestions.add(o);
		}
		root.add("suggestions", suggestions);

		JsonArray info = new JsonArray();
		session.suggestions.forEach((seatId, text) -> {
			JsonObject o = new JsonObject();
			o.addProperty("seat", seatId);
			o.addProperty("text", text);
			o.add("caveats", strings(session.infoCaveats.getOrDefault(seatId, List.of())));
			info.add(o);
		});
		root.add("pendingInfo", info);

		if (session.openPrompt != null) {
			OpenPrompt p = session.openPrompt;
			JsonObject o = new JsonObject();
			o.addProperty("seat", p.seatId());
			o.addProperty("label", p.label());
			o.addProperty("instruction", p.instruction());
			o.addProperty("min", p.minTargets());
			o.addProperty("max", p.maxTargets());
			o.addProperty("allowSelf", p.allowSelf());
			o.addProperty("automatic", p.automatic());
			o.add("warnings", strings(p.warnings()));
			root.add("prompt", o);
		}
		if (!session.warning.isEmpty()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", session.warningId);
			o.add("lines", strings(session.warning));
			root.add("warning", o);
		}
		game.pendingWin().ifPresent(win -> {
			JsonObject o = new JsonObject();
			o.addProperty("team", win.winner().name().toLowerCase(Locale.ROOT));
			o.addProperty("reason", win.reason());
			root.add("pendingWin", o);
		});
		game.result().ifPresent(result -> {
			JsonObject o = new JsonObject();
			o.addProperty("team", result.winner().name().toLowerCase(Locale.ROOT));
			o.addProperty("reason", result.reason());
			root.add("result", o);
		});
		JsonArray cards = new JsonArray();
		for (InfoCard card : InfoCard.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", card.id());
			o.addProperty("title", card == InfoCard.CUSTOM ? "Custom text" : card.title());
			cards.add(o);
		}
		root.add("cards", cards);
		return root;
	}

	static JsonObject player(Controller.Session session, Seat seat, PlayerNotes notes, List<RoleDefinition> pool) {
		Game game = session.game;
		PlayerView view = game.viewFor(seat.id());
		JsonObject root = common("player", game, pool);
		root.addProperty("seatId", view.seatId());
		JsonObject me = new JsonObject();
		me.add("char", view.character() == null || game.phase() == Phase.SETUP ? JsonNull.INSTANCE : character(view.character()));
		me.addProperty("team", view.toldTeam() == null ? null : view.toldTeam().name().toLowerCase(Locale.ROOT));
		root.add("me", me);

		JsonArray seats = new JsonArray();
		for (PlayerView.PublicSeat s : view.circle()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", s.seatId());
			o.addProperty("name", s.name());
			o.addProperty("alive", s.alive());
			o.addProperty("ghost", s.hasGhostVote());
			o.addProperty("connected", s.connected());
			o.addProperty("traveller", s.travellerCharacter());
			o.addProperty("uuid", game.seat(s.seatId()).playerId());
			seats.add(o);
		}
		root.add("seats", seats);

		JsonArray publicTokens = new JsonArray();
		// Without the source character: a public "Poisoned" token mustn't reveal who placed it.
		// A public token is on the table for everyone, icon and all, so its character is part of it.
		view.publicTokens().forEach(t -> publicTokens.add(token(t)));
		root.add("publicTokens", publicTokens);

		JsonObject guesses = new JsonObject();
		notes.guesses().forEach((seatId, characterId) -> guesses.addProperty(String.valueOf(seatId), characterId));
		root.add("guesses", guesses);
		JsonArray noteArray = new JsonArray();
		for (PlayerNotes.Note note : notes.notes()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", note.id());
			o.addProperty("seat", note.seatId());
			o.addProperty("label", note.label());
			o.addProperty("source", note.source());
			noteArray.add(o);
		}
		root.add("notes", noteArray);
		root.add("vote", vote(session, seat));
		root.add("voteCounts", voteCounts(session));
		root.add("dayTimer", dayTimer(session));

		JsonArray inbox = new JsonArray();
		List<Message> messages = view.inbox();
		for (Message message : messages.subList(Math.max(0, messages.size() - INBOX_LIMIT), messages.size())) {
			inbox.add(message.text());
		}
		root.add("inbox", inbox);
		game.result().ifPresent(result -> {
			JsonObject o = new JsonObject();
			o.addProperty("team", result.winner().name().toLowerCase(Locale.ROOT));
			o.addProperty("reason", result.reason());
			root.add("result", o);
		});
		return root;
	}

	// ------------------------------------------------------------ parts

	private static JsonObject common(String role, Game game, List<RoleDefinition> pool) {
		JsonObject root = new JsonObject();
		root.addProperty("role", role);
		root.addProperty("phase", game.phase().name().toLowerCase(Locale.ROOT));
		root.addProperty("day", game.day());
		root.addProperty("night", game.night());
		root.addProperty("threshold", game.voteThreshold());
		root.add("characters", characters(pool));
		root.add("aboutToDie", game.aboutToDie().map(s -> (com.google.gson.JsonElement) new com.google.gson.JsonPrimitive(s.id()))
			.orElse(JsonNull.INSTANCE));
		return root;
	}

	private static JsonObject publicSeat(Seat seat) {
		JsonObject o = new JsonObject();
		o.addProperty("id", seat.id());
		o.addProperty("name", seat.name());
		o.addProperty("alive", seat.isAlive());
		o.addProperty("ghost", seat.hasGhostVote());
		o.addProperty("connected", seat.isConnected());
		o.addProperty("traveller", seat.isTraveller() ? seat.trueRole().name() : null);
		// The player's Minecraft UUID, for their face in the grimoire. Public: everyone sees who's playing.
		o.addProperty("uuid", seat.playerId());
		return o;
	}

	/** Ticks off the night sheet's steps the Storyteller has done tonight, and gives each its key. */
	static void markNightSteps(JsonObject grimoire, java.util.Set<String> done) {
		JsonElement sheet = grimoire.get("nightSheet");
		if (sheet == null || !sheet.isJsonArray()) {
			return;
		}
		for (JsonElement e : sheet.getAsJsonArray()) {
			JsonObject step = e.getAsJsonObject();
			String key = step.get("kind").getAsString() + ":" + step.get("seat").getAsInt();
			step.addProperty("key", key);
			step.addProperty("done", done.contains(key));
		}
	}

	/** The server's settings (settings.json) and the execution styles, for the settings screen. Hosts only. */
	private static void addSettings(JsonObject root, Settings settings) {
		root.add("settings", com.google.gson.JsonParser.parseString(settings.toJson()));
		JsonArray styles = new JsonArray();
		for (ExecutionStyle style : ExecutionStyle.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", style.id());
			o.addProperty("label", style.label());
			o.addProperty("description", style.description());
			styles.add(o);
		}
		root.add("executionStyles", styles);
		JsonArray deathStyles = new JsonArray();
		for (NightDeathStyle style : NightDeathStyle.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("id", style.id());
			o.addProperty("label", style.label());
			o.addProperty("description", style.description());
			deathStyles.add(o);
		}
		root.add("nightDeathStyles", deathStyles);
	}

	/**
	 * The number above each voter the clock counted ({"3": 1, "5": 2}): the vote being counted, or
	 * the last one, until the next nomination. Public, like raised hands.
	 */
	private static JsonObject voteCounts(Controller.Session session) {
		JsonObject o = new JsonObject();
		Map<Integer, Integer> numbers = session.game.currentVote().map(Controller::voteNumbers).orElse(session.lastCount);
		numbers.forEach((seat, n) -> o.addProperty(String.valueOf(seat), n));
		return o;
	}

	/** The part of the day and its timer: {"part": "discussion", "seconds": 272} (-1 seconds: no limit). */
	private static com.google.gson.JsonElement dayTimer(Controller.Session session) {
		if (session.dayPart == null || session.game.phase() != dev.clocktower.core.Phase.DAY) {
			return JsonNull.INSTANCE;
		}
		JsonObject o = new JsonObject();
		o.addProperty("part", session.dayPart.name().toLowerCase(Locale.ROOT));
		o.addProperty("seconds", Controller.secondsLeft(session));
		return o;
	}

	/**
	 * The current vote: who nominated whom, raised hands, hands the clock has
	 * locked in, and the clock itself so screens can draw its hand.
	 */
	private static com.google.gson.JsonElement vote(Controller.Session session, Seat viewer) {
		Game game = session.game;
		Nomination vote = game.currentVote().orElse(null);
		if (vote == null) {
			return JsonNull.INSTANCE;
		}
		JsonObject o = new JsonObject();
		o.addProperty("kind", vote.kind().name().toLowerCase(Locale.ROOT));
		o.addProperty("nominator", vote.nominatorSeatId());
		o.addProperty("nominee", vote.nomineeSeatId());
		JsonArray hands = new JsonArray();
		vote.raisedHands().forEach(hands::add);
		o.add("hands", hands);
		JsonArray locked = new JsonArray();
		vote.lockedHands().forEach(locked::add);
		o.add("locked", locked);
		dev.clocktower.core.VoteClock clock = session.clock;
		if (clock != null) {
			JsonObject c = new JsonObject();
			c.addProperty("countdown", clock.countdownLeft());
			c.addProperty("from", clock.fromSeat());
			c.addProperty("to", clock.toSeat());
			c.addProperty("ticks", clock.moveTicks() + clock.pauseTicks());
			c.addProperty("move", clock.moveTicks());
			JsonArray order = new JsonArray();
			clock.order().forEach(order::add);
			c.add("order", order);
			o.add("clock", c);
		}
		if (viewer != null) {
			o.addProperty("myHand", vote.raisedHands().contains(viewer.id()));
			o.addProperty("canVote", (vote.kind() == Nomination.Kind.EXILE || viewer.canVoteForExecution())
				&& !vote.isLocked(viewer.id()));
			o.addProperty("myVoteLocked", vote.isLocked(viewer.id()));
		}
		return o;
	}

	/** A reminder token: its label, seat, whether it's public, and the character it belongs to ("" for a custom token). */
	private static JsonObject token(ReminderToken t) {
		JsonObject o = new JsonObject();
		o.addProperty("id", t.id());
		o.addProperty("label", t.label());
		o.addProperty("seat", t.seatId());
		o.addProperty("public", t.isPublic());
		o.addProperty("source", t.sourceRoleId());
		return o;
	}

	private static JsonArray characters(List<RoleDefinition> roles) {
		JsonArray array = new JsonArray();
		roles.forEach(r -> array.add(character(r)));
		return array;
	}

	static JsonObject character(RoleDefinition role) {
		JsonObject o = new JsonObject();
		o.addProperty("id", role.id());
		o.addProperty("name", role.name());
		o.addProperty("type", role.type().name().toLowerCase(Locale.ROOT));
		o.addProperty("ability", role.ability());
		JsonArray reminders = new JsonArray();
		role.reminders().forEach(reminders::add);
		role.globalReminders().forEach(reminders::add);
		o.add("reminders", reminders);
		return o;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}
}
