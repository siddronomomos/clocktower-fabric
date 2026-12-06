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
	/**
	 * An ability prompt the Storyteller has open in their grimoire.
	 *
	 * @param characters how many characters are chosen as well as the players (0 or 1)
	 * @param ask        whether the choice is asked of the player; false where the Storyteller enters it themself
	 */
	public record OpenPrompt(int seatId, String label, String instruction, int minTargets, int maxTargets,
	                         boolean allowSelf, boolean automatic, List<String> warnings, int characters, boolean ask) {
		/** A prompt of the mod's own, for an ability it runs. */
		static OpenPrompt of(int seatId, dev.clocktower.core.ability.AbilityPrompt p, List<String> warnings) {
			return new OpenPrompt(seatId, p.label(), p.instruction(), p.minTargets(), p.maxTargets(), p.allowSelf(), true, warnings,
				p.characters(), !p.byStoryteller());
		}

		/** Whether there is anything to choose: players, or a character. */
		boolean needsChoice() {
			return maxTargets > 0 || characters > 0;
		}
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
			game.seats().forEach(seat -> {
				JsonObject o = publicSeat(game, seat);
				addRevealed(o, session, seat);
				seats.add(o);
			});
			root.add("seats", seats);
			root.addProperty("following", following);
		}
		return root.toString();
	}

	static JsonObject storyteller(Controller.Session session, List<RoleDefinition> pool, java.util.Map<String, String> scripts,
	                              Settings settings) {
		Game game = session.game;
		JsonObject root = common("storyteller", game, pool);
		root.addProperty("table", session.table);
		JsonArray tables = new JsonArray();
		Controller.TABLES.forEach(tables::add);
		root.add("tables", tables);
		// The public places with a door of their own (a graveyard, a church...).
		JsonArray places = new JsonArray();
		settings.town().places().forEach(place -> places.add(place.name()));
		root.add("places", places);
		root.add("town", town(settings));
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
			JsonObject s = grimoireSeat(session, seat);
			s.addProperty("awake", session.awake.contains(seat.id()));
			s.add("exchange", nightCards(session, seat.id()));
			// After the game: whether the Storyteller has shown everyone this player's character yet.
			s.addProperty("shownToAll", session.revealedSeats.contains(seat.id()));
			// ...or is about to: its reveal has begun, and its token turns over in a moment.
			s.addProperty("revealing", session.revealing.contains(seat.id()));
			// A character whose ability has them look at the Grimoire (the Spy, the Widow) can be shown it.
			s.addProperty("seesGrimoire", Controller.seesGrimoire(seat));
			s.addProperty("grimoireShown", session.grimoireShownTo.contains(seat.id()));
			// Their home: the spot they are sent to, and its door (walking through it at night is its private voice group).
			int index = game.seats().indexOf(seat);
			s.addProperty("home", settings.circle().home(index) != null);
			s.addProperty("door", settings.town().door(index) != null);
			String inside = Controller.playerUuid(seat).map(session.insideOf::get).orElse(null);
			s.addProperty("inside", inside);
			// ...and whether that place is private right now (a home at night, a public place by day): then the
			// Storyteller's grimoire marks it on their picture.
			s.addProperty("private", inside != null && Controller.isOpen(session, inside));
			seats.add(s);
		}
		root.add("seats", seats);
		root.add("bluffs", characters(game.demonBluffs()));
		// How many of each type a game of this size has, for choosing the characters to deal.
		JsonObject needed = new JsonObject();
		try {
			dev.clocktower.core.Distribution d = dev.clocktower.core.Distribution.forPlayerCount(game.nonTravellerCount());
			needed.addProperty("townsfolk", d.townsfolk());
			needed.addProperty("outsider", d.outsiders());
			needed.addProperty("minion", d.minions());
			needed.addProperty("demon", d.demons());
		} catch (dev.clocktower.core.GameRuleException e) {
			// Too few or too many players for the table of numbers: nothing to suggest.
		}
		root.add("distribution", needed);
		// The characters that change those numbers when they are in play (the Baron: two more Outsiders, in place of
		// two Townsfolk), for the screen that chooses the characters to deal.
		JsonObject changes = new JsonObject();
		if (game.phase() == Phase.SETUP) {
			for (RoleDefinition role : pool) {
				int outsiders = outsidersAdded(role);
				if (outsiders != 0) {
					changes.addProperty(role.id(), outsiders);
				}
			}
		}
		root.add("setupChanges", changes);
		root.add("vote", vote(session, null));

		addSettings(root, settings);
		root.add("voteCounts", voteCounts(session));
		root.add("dayTimer", dayTimer(session));
		// Last night's deaths, and who came back to life, for the "Show night deaths" button.
		JsonArray deaths = new JsonArray();
		JsonArray revivals = new JsonArray();
		if (game.phase() == Phase.DAY) {
			session.nightDeaths.forEach(id -> game.findSeat(id).ifPresent(seat -> deaths.add(seat.name())));
			session.nightRevivals.forEach(id -> game.findSeat(id).ifPresent(seat -> revivals.add(seat.name())));
		}
		root.add("nightDeaths", deaths);
		root.add("nightRevivals", revivals);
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
			// One that ends the game is never the space bar's: it takes a click.
			o.addProperty("ends", suggestion.effect() instanceof Suggestion.DeclareWin);
			suggestions.add(o);
		}
		root.add("suggestions", suggestions);

		JsonArray info = new JsonArray();
		session.suggestions.forEach((seatId, text) -> {
			JsonObject o = new JsonObject();
			o.addProperty("seat", seatId);
			o.addProperty("text", text);
			// The answer in a few words (a number, yes or no, names), and piece by piece as it goes on a night card.
			List<Controller.Shown> shown = session.infoShown.getOrDefault(seatId, List.of());
			o.addProperty("brief", shown.isEmpty() ? text : String.join(", ", shown.stream().map(Controller.Shown::label).toList()));
			JsonArray parts = new JsonArray();
			for (Controller.Shown piece : shown) {
				JsonObject part = new JsonObject();
				part.addProperty("kind", piece.kind());
				part.addProperty("value", piece.value());
				part.addProperty("label", piece.label());
				parts.add(part);
			}
			o.add("parts", parts);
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
			o.addProperty("characters", p.characters());
			o.addProperty("ask", p.ask());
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
			// Whether everyone has been told: until the Storyteller shows the result, only they know it.
			o.addProperty("announced", game.resultAnnounced());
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

	/**
	 * What is placed in the world, for the Town screen: the circle, each seat's own place, home spot and door (by the
	 * seat's number), and the public places.
	 */
	private static JsonObject town(Settings settings) {
		Settings.Circle circle = settings.circle();
		Settings.Town town = settings.town();
		JsonObject o = new JsonObject();
		o.addProperty("placed", circle.placed());
		o.addProperty("dimension", circle.dimension());
		o.add("centre", spot(circle.x(), circle.y(), circle.z()));
		JsonArray seats = new JsonArray();
		int rows = Math.max(circle.seats().size(), Math.max(circle.homes().size(), town.doors().size()));
		for (int i = 0; i < rows; i++) {
			JsonObject row = new JsonObject();
			Settings.Pos seat = circle.seat(i);
			Settings.Pos home = circle.home(i);
			Settings.Door door = town.door(i);
			row.add("seat", seat == null ? JsonNull.INSTANCE : spot(seat.x(), seat.y(), seat.z()));
			row.add("home", home == null ? JsonNull.INSTANCE : home(home));
			row.add("door", door == null ? JsonNull.INSTANCE : door(door));
			seats.add(row);
		}
		o.add("seats", seats);
		JsonArray places = new JsonArray();
		for (Settings.Place place : town.places()) {
			JsonObject p = door(place.door());
			p.addProperty("name", place.name());
			places.add(p);
		}
		o.add("places", places);
		return o;
	}

	private static JsonObject spot(double x, double y, double z) {
		JsonObject o = new JsonObject();
		o.addProperty("at", (int) Math.floor(x) + " " + (int) Math.floor(y) + " " + (int) Math.floor(z));
		return o;
	}

	/** A home spot, and (where it keeps one) the way its player looks on arriving, in a word. */
	private static JsonObject home(Settings.Pos home) {
		JsonObject o = spot(home.x(), home.y(), home.z());
		if (home.yaw() != null) {
			o.addProperty("looks", compass(home.yaw()));
		}
		return o;
	}

	/** A yaw in a word, to the nearest of eight: Minecraft's 0 is south, 90 west, 180 north, 270 east. */
	static String compass(float yaw) {
		String[] words = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
		return words[Math.floorMod(Math.round(yaw / 45f), 8)];
	}

	private static JsonObject door(Settings.Door door) {
		JsonObject o = spot(door.x(), door.y(), door.z());
		o.addProperty("inside", door.inside());
		o.addProperty("width", door.width());
		return o;
	}

	/**
	 * After the game, a seat whose character the Storyteller has shown to everyone carries it: the character, the
	 * alignment, and (for the Drunk) the character whose reminder token made them it.
	 */
	private static void addRevealed(JsonObject o, Controller.Session session, Seat seat) {
		if (!session.revealedSeats.contains(seat.id()) || !seat.hasRole()) {
			return;
		}
		JsonObject revealed = new JsonObject();
		revealed.add("char", character(seat.trueRole()));
		revealed.addProperty("team", seat.team() == null ? null : seat.team().name().toLowerCase(Locale.ROOT));
		JsonArray tokens = new JsonArray();
		session.game.remindersOn(seat.id()).forEach(t -> tokens.add(t.label()));
		revealed.add("tokens", tokens);
		o.add("revealed", revealed);
	}

	/** A seat as the Grimoire has it: who sits there, their character and alignment, and the reminder tokens beside them. */
	private static JsonObject grimoireSeat(Controller.Session session, Seat seat) {
		JsonObject s = publicSeat(session.game, seat);
		// The Grimoire has it as it is, whatever the town has been told so far.
		s.addProperty("alive", seat.isAlive());
		s.addProperty("ghost", seat.hasGhostVote());
		s.add("char", seat.hasRole() ? character(seat.trueRole()) : JsonNull.INSTANCE);
		boolean misled = seat.hasRole() && !seat.shownRole().id().equals(seat.trueRole().id());
		s.add("believes", misled ? character(seat.shownRole()) : JsonNull.INSTANCE);
		s.addProperty("team", seat.team() == null ? null : seat.team().name().toLowerCase(Locale.ROOT));
		// What the player thinks their alignment is: it lags behind when the Storyteller changed it and hasn't told them.
		s.addProperty("thinksTeam", !seat.hasRole() || seat.knownTeam() == null ? null : seat.knownTeam().name().toLowerCase(Locale.ROOT));
		s.addProperty("hand", session.wantsToSpeak.contains(seat.id()));
		JsonArray tokens = new JsonArray();
		session.game.remindersOn(seat.id()).forEach(t -> tokens.add(token(t)));
		s.add("tokens", tokens);
		return s;
	}

	/**
	 * The Grimoire as the Storyteller shows it to a player whose character looks at it (the Spy, the Widow): every
	 * seat with its character, alignment and reminder tokens. The Demon's bluffs aren't part of the Grimoire, and
	 * nothing of the Storyteller's own work (prompts, suggestions, cards) is in it. The list of characters and the
	 * night order are left out: the player's own state has them.
	 */
	static JsonObject shownGrimoire(Controller.Session session) {
		JsonObject root = common("storyteller", session.game, List.of());
		root.remove("characters");
		root.remove("nightOrder");
		root.addProperty("shown", true);
		root.addProperty("table", session.table);
		JsonArray seats = new JsonArray();
		session.game.seats().forEach(seat -> seats.add(grimoireSeat(session, seat)));
		root.add("seats", seats);
		root.add("bluffs", new JsonArray());
		root.add("vote", vote(session, null));
		root.add("voteCounts", voteCounts(session));
		root.add("dayTimer", dayTimer(session));
		return root;
	}

	static JsonObject player(Controller.Session session, Seat seat, PlayerNotes notes, List<RoleDefinition> pool) {
		Game game = session.game;
		PlayerView view = game.viewFor(seat.id());
		JsonObject root = common("player", game, pool);
		root.addProperty("table", session.table);
		root.addProperty("seatId", view.seatId());
		// Who runs the game: their picture is in the corner of every player's grimoire, as in the app.
		root.addProperty("storyteller", session.storytellerName);
		root.addProperty("storytellerId", session.storyteller.toString());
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
			o.addProperty("empty", game.seat(s.seatId()).isEmpty());
			addRevealed(o, session, game.seat(s.seatId()));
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
		// Their own three bluff places (character ids; an empty place is null). Nobody else sees them.
		JsonArray bluffs = new JsonArray();
		notes.bluffs().forEach(id -> bluffs.add(id == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(id)));
		root.add("myBluffs", bluffs);
		root.add("vote", vote(session, seat));
		root.add("voteCounts", voteCounts(session));
		root.add("dayTimer", dayTimer(session));
		// Tonight's cards from the Storyteller, and what this player answered.
		root.add("nightCards", nightCards(session, seat.id()));
		if (session.grimoireShownTo.contains(seat.id())) {
			// The Storyteller is showing them the Grimoire (a Spy, a Widow).
			root.add("grimoire", shownGrimoire(session));
		}

		JsonArray inbox = new JsonArray();
		List<Message> messages = view.inbox();
		for (Message message : messages.subList(Math.max(0, messages.size() - INBOX_LIMIT), messages.size())) {
			inbox.add(message.text());
		}
		root.add("inbox", inbox);
		// Who won is the Storyteller's to show: a player's screen has it once they have.
		game.result().filter(result -> game.resultAnnounced()).ifPresent(result -> {
			JsonObject o = new JsonObject();
			o.addProperty("team", result.winner().name().toLowerCase(Locale.ROOT));
			o.addProperty("reason", result.reason());
			root.add("result", o);
		});
		return root;
	}

	// ------------------------------------------------------------ parts

	/**
	 * The order the script's characters wake in on the first night, or on the others: every character of the script
	 * that wakes (in play or not) with what the night sheet says to do, between dusk and dawn. Who is in play is not
	 * said here: the Storyteller's grimoire marks that itself from its seats.
	 */
	private static JsonArray nightOrder(Game game, List<RoleDefinition> pool, boolean first) {
		dev.clocktower.core.NightOrderSheet sheet = game.nightOrderSheet();
		List<String> order = sheet.forNight(first);
		int dawn = order.indexOf(dev.clocktower.core.NightOrderSheet.DAWN);
		record Entry(double slot, double tie, JsonObject json) {
		}
		List<Entry> entries = new java.util.ArrayList<>();
		for (int slot = 0; slot < order.size(); slot++) {
			String[] marker = switch (order.get(slot)) {
				case dev.clocktower.core.NightOrderSheet.DUSK -> new String[] {"dusk", "Dusk", "Everyone closes their eyes."};
				case dev.clocktower.core.NightOrderSheet.DAWN -> new String[] {"dawn", "Dawn", "Wait a few seconds, then call for eyes open."};
				case dev.clocktower.core.NightOrderSheet.MINION_INFO -> first ? new String[] {"minion_info", "Minion info",
					"With 7 or more players, wake the Minions together. Show them who the Demon is and each other."} : null;
				case dev.clocktower.core.NightOrderSheet.DEMON_INFO -> first ? new String[] {"demon_info", "Demon info",
					"With 7 or more players, wake the Demon. Show them their Minions and three good characters not in play."} : null;
				default -> null;
			};
			if (marker != null) {
				JsonObject o = new JsonObject();
				o.addProperty("kind", marker[0]);
				o.addProperty("name", marker[1]);
				o.addProperty("reminder", marker[2]);
				entries.add(new Entry(slot, 0, o));
			}
		}
		java.util.Set<String> seen = new java.util.HashSet<>();
		List<RoleDefinition> waking = new java.util.ArrayList<>(game.fabled());
		// Travellers come and go: only the ones at the table are on the list.
		java.util.Set<String> seated = new java.util.HashSet<>();
		game.seats().stream().filter(Seat::hasRole).forEach(seat -> seated.add(seat.trueRole().id()));
		pool.stream().filter(r -> r.type() != dev.clocktower.core.CharacterType.FABLED && r.type() != dev.clocktower.core.CharacterType.LORIC)
			.filter(r -> r.type() != dev.clocktower.core.CharacterType.TRAVELLER || seated.contains(r.id()))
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
			JsonObject o = new JsonObject();
			o.addProperty("kind", "character");
			o.addProperty("id", role.id());
			o.addProperty("name", role.name());
			o.addProperty("type", role.type().name().toLowerCase(Locale.ROOT));
			o.addProperty("reminder", first ? role.firstNightReminder() : role.otherNightReminder());
			// A character the sheet doesn't list wakes just before dawn, in the order of its own night number.
			entries.add(slot >= 0 ? new Entry(slot, 0, o) : new Entry(dawn - 0.5, fallback, o));
		}
		entries.sort(java.util.Comparator.comparingDouble(Entry::slot).thenComparingDouble(Entry::tie));
		JsonArray out = new JsonArray();
		entries.forEach(e -> out.add(e.json()));
		return out;
	}

	/** Tonight's cards and answers for a seat, oldest first: who it is from, the card, and what is on it in order. */
	private static JsonArray nightCards(Controller.Session session, int seatId) {
		JsonArray out = new JsonArray();
		for (Controller.NightCard card : session.nightCards.getOrDefault(seatId, List.of())) {
			JsonObject o = new JsonObject();
			o.addProperty("from", card.fromPlayer() ? "player" : "storyteller");
			o.addProperty("card", card.card());
			o.addProperty("title", card.title());
			JsonArray items = new JsonArray();
			for (Controller.Shown shown : card.items()) {
				JsonObject item = new JsonObject();
				item.addProperty("k", shown.kind());
				item.addProperty("v", shown.value());
				item.addProperty("label", shown.label());
				items.add(item);
			}
			o.add("items", items);
			out.add(o);
		}
		return out;
	}

	private static JsonObject common(String role, Game game, List<RoleDefinition> pool) {
		JsonObject root = new JsonObject();
		root.addProperty("role", role);
		root.addProperty("phase", game.phase().name().toLowerCase(Locale.ROOT));
		root.addProperty("day", game.day());
		root.addProperty("night", game.night());
		// The votes the open vote needs (an exile counts every player, an execution the living). For the Storyteller,
		// as it is; for a player, by what the town knows (the night's deaths come out at dawn).
		root.addProperty("threshold", "storyteller".equals(role) ? game.currentThreshold() : game.publicCurrentThreshold());
		root.add("characters", characters(pool));
		// Public to everyone: the script's name, the Fabled and Loric in play, and the order the script's characters
		// wake in (the night tabs of the grimoire).
		root.addProperty("script", game.script().map(sc -> sc.name()).orElse(null));
		root.add("fabled", characters(game.fabled()));
		JsonObject order = new JsonObject();
		order.add("first", nightOrder(game, pool, true));
		order.add("other", nightOrder(game, pool, false));
		root.add("nightOrder", order);
		root.add("aboutToDie", game.aboutToDie().map(s -> (com.google.gson.JsonElement) new com.google.gson.JsonPrimitive(s.id()))
			.orElse(JsonNull.INSTANCE));
		return root;
	}

	/** A seat as everyone knows it: who dies or comes back to life in the night shows at dawn. */
	private static JsonObject publicSeat(Game game, Seat seat) {
		JsonObject o = new JsonObject();
		o.addProperty("id", seat.id());
		o.addProperty("name", seat.name());
		o.addProperty("alive", game.looksAlive(seat));
		o.addProperty("ghost", game.looksToHaveGhostVote(seat));
		o.addProperty("connected", seat.isConnected());
		o.addProperty("traveller", seat.isTraveller() ? seat.trueRole().name() : null);
		// The player's Minecraft UUID, for their face in the grimoire. Public: everyone sees who's playing.
		o.addProperty("uuid", seat.playerId());
		// A seat nobody sits in yet: anyone may take it.
		o.addProperty("empty", seat.isEmpty());
		return o;
	}

	/** Ticks off the night sheet's steps the Storyteller has done tonight, gives each its key, and marks the one the night helper is on. */
	static void markNightSteps(JsonObject grimoire, java.util.Set<String> done, String current) {
		JsonElement sheet = grimoire.get("nightSheet");
		if (sheet == null || !sheet.isJsonArray()) {
			return;
		}
		for (JsonElement e : sheet.getAsJsonArray()) {
			JsonObject step = e.getAsJsonObject();
			String key = step.get("kind").getAsString() + ":" + step.get("seat").getAsInt();
			step.addProperty("key", key);
			step.addProperty("done", done.contains(key));
			step.addProperty("current", key.equals(current));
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

	/** How many more Outsiders (in place of as many Townsfolk) a game has with this character in play; fewer, below 0. */
	private static int outsidersAdded(RoleDefinition role) {
		if (role.behaviour() == null) {
			return 0;
		}
		try {
			dev.clocktower.core.Distribution usual = new dev.clocktower.core.Distribution(9, 4, 3, 1);
			return dev.clocktower.core.ability.Abilities.create(role.behaviour()).adjustDistribution(usual).outsiders() - usual.outsiders();
		} catch (RuntimeException e) {
			return 0;
		}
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
		if (role.neverDealt()) {
			// The Drunk: chosen for a game, but never dealt. It is a reminder token beside a Townsfolk.
			o.addProperty("notDealt", true);
		}
		return o;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}
}
