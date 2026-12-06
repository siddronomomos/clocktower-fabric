package dev.clocktower.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.clocktower.core.GameRuleException;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns an action sent by a grimoire screen into a {@link Controller} call. An
 * action is a JSON object: {@code {"a": "wake", "seat": 3}}. Seats are sent by
 * id and characters by id. The controller still checks everything (who is the
 * Storyteller, the rules, ...), so a modified client can't do more than a
 * command could.
 */
final class ActionDispatcher {
	/** Actions bigger than this are refused. */
	static final int MAX_LENGTH = 8192;

	private ActionDispatcher() {
	}

	static void dispatch(Controller c, Actor actor, String json) {
		if (json == null || json.length() > MAX_LENGTH) {
			throw new GameRuleException("That action is too large.");
		}
		JsonObject o;
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new GameRuleException("That action couldn't be read.");
			}
			o = parsed.getAsJsonObject();
		} catch (JsonParseException e) {
			throw new GameRuleException("That action couldn't be read.");
		}
		Args a = new Args(o, c);
		switch (a.str("a")) {
			// ---- everyone
			case "state" -> c.requestState(actor);
			case "vote" -> c.vote(actor, a.bool("raised"));
			case "hand" -> c.toggleHand(actor);
			case "ping" -> c.ping(actor, a.o().has("seat") ? a.seat("seat") : "storyteller");
			case "guess" -> c.guess(actor, a.integer("seat"), a.optStr("character"));
			case "mybluff" -> c.myBluff(actor, a.integer("slot"), a.optStr("character"));
			case "note.add" -> c.addNote(actor, a.integer("seat"), a.str("label"), a.optStr("source"));
			case "note.move" -> c.moveNote(actor, a.integer("id"), a.integer("seat"));
			case "note.remove" -> c.removeNote(actor, a.integer("id"));
			case "watch" -> c.watch(actor);
			case "follow" -> c.follow(actor, a.o().has("seat") ? a.integer("seat") : -1);
			case "hud.toggle" -> c.toggleHud(actor, a.str("part"));
			// ---- hosting
			case "new" -> c.newGame(actor, a.optStr("script"));
			case "end" -> c.endGame(actor);
			case "takeover" -> c.takeOver(actor);
			case "reload" -> c.reload(actor);
			case "circle.here" -> c.setCircleHere(actor);
			case "place.centre" -> c.setCircleHere(actor);
			case "script" -> c.useScript(actor, a.str("script"));
			case "table" -> c.setTable(actor, a.optStr("table"));
			// ---- setup
			case "add" -> c.addOnline(actor, a.str("player"));
			case "addall" -> c.addAllOnline(actor);
			case "traveller" -> c.addTravellerNamed(actor, a.str("player"), a.str("character"), a.str("team"));
			case "substitute" -> c.substituteNamed(actor, a.seat("seat"), a.str("player"));
			case "remove" -> c.removePlayer(actor, a.seat("seat"));
			case "deal" -> c.deal(actor);
			case "deal.chosen" -> c.dealChosen(actor, a.strings("characters"));
			case "seat.add" -> c.addSeat(actor);
			case "seat.claim" -> c.claimSeat(actor, a.integer("seat"));
			case "seat.vacate" -> c.vacateSeat(actor, a.seat("seat"));
			case "seat.move" -> c.moveSeat(actor, a.seat("seat"), a.integer("index"));
			case "seat.shuffle" -> c.shuffleSeats(actor);
			case "seat.clear" -> c.clearSeats(actor, a.bool("all"));
			case "seat.again" -> c.sameSeatsAgain(actor);
			case "assign" -> c.assign(actor, a.seat("seat"), a.str("character"));
			case "believe" -> c.believe(actor, a.seat("seat"), a.str("character"));
			case "team" -> c.setTeam(actor, a.seat("seat"), a.str("team"));
			case "bluffs" -> c.bluffs(actor, a.strings("characters"));
			case "fabled" -> c.addFabled(actor, a.str("character"));
			case "fabled.remove" -> c.removeFabled(actor, a.str("character"));
			case "grimoire.show" -> c.showGrimoire(actor, a.seat("seat"), !a.bool("off"));
			case "leave" -> c.travellerLeaves(actor, a.seat("seat"));
			case "start" -> c.startAsking(actor);
			// ---- night and day
			case "next" -> c.next(actor);
			case "prompt" -> c.prompt(actor, a.seat("seat"));
			case "prompt.close" -> c.closePrompt(actor);
			case "act" -> c.act(actor, a.seat("seat"), a.seats("targets"), a.strings("characters"));
			case "sendinfo" -> c.sendInfo(actor, a.seat("seat"));
			case "reveal" -> c.tellWhoTheyAre(actor, a.seat("seat"));
			case "card.open" -> c.openCard(actor, a.seat("seat"));
			case "night.chat" -> c.nightOrderToChat(actor);
			case "hand.lower" -> c.lowerHand(actor, a.seat("seat"));
			case "tell" -> c.tell(actor, a.seat("seat"), a.str("text"));
			case "announce" -> c.announce(actor, a.str("text"));
			case "wake" -> c.wake(actor, a.seat("seat"));
			case "sleep" -> c.sleep(actor, a.seat("seat"));
			case "card" -> {
				if (a.o().has("items")) {
					c.showCard(actor, a.seat("seat"), a.str("card"), a.cardItems("items"));
				} else {
					c.showCard(actor, a.seat("seat"), a.str("card"), a.seats("players"), a.strings("characters"), a.optStr("text"));
				}
			}
			case "card.reply" -> c.replyToCard(actor, a.cardItems("items"));
			case "cardwords" -> c.showCardFromWords(actor, a.seat("seat"), a.str("card"), a.strings("words"));
			case "minioninfo" -> c.minionInfo(actor);
			case "demoninfo" -> c.demonInfo(actor);
			case "apply" -> c.applySuggestion(actor, a.integer("id"));
			case "dismiss" -> c.dismissSuggestion(actor, a.integer("id"));
			case "confirm" -> c.confirm(actor, a.integer("id"));
			case "warning.dismiss" -> c.dismissWarning(actor);
			case "kill" -> c.kill(actor, a.seat("seat"), a.bool("quiet"));
			case "revive" -> c.revive(actor, a.seat("seat"), a.bool("quiet"));
			case "execute" -> c.execute(actor, a.seat("seat"), !a.bool("survives"), a.optStr("style"));
			case "nominate" -> c.nominate(actor, a.seat("nominator"), a.seat("nominee"));
			case "exile" -> c.callForExile(actor, a.seat("caller"), a.seat("traveller"));
			case "close" -> c.closeVote(actor);
			case "clock" -> c.startClock(actor, !a.bool("now"));
			case "mark" -> c.mark(actor, a.o().has("seat") ? a.seat("seat") : null);

			case "settings" -> c.updateSettings(actor, a.object("changes"));
			case "nominations" -> c.startNominations(actor);
			case "timer" -> c.setDayTimer(actor, a.integer("seconds"));
			case "timer.name" -> c.nameTimer(actor, a.optStr("name"));
			case "night.done" -> c.markNightStep(actor, a.str("key"), a.bool("done"));
			case "night.go" -> c.goToNight(actor, a.str("key"));
			case "seat.all" -> c.seatEveryone(actor);
			case "everyone.square" -> c.seatEveryone(actor);
			case "everyone.home" -> c.everyoneHome(actor);
			case "tp" -> c.teleportTo(actor, a.seat("seat"));
			case "nightdeaths.show" -> c.showNightDeaths(actor);
			case "voice.join" -> c.joinVoiceGroupOf(actor, a.seat("seat"));
			case "voice.leave" -> c.leaveVoiceGroup(actor);
			case "voice.bring" -> c.bringIntoVoiceGroup(actor, a.seat("seat"), a.seat("to"));
			case "town.set" -> c.setTownSpot(actor, a.str("what"), a.integer("index"), a.bool("clear"));
			case "place.seat" -> c.placeSeat(actor, a.seat("seat"));
			case "place.home" -> c.placeHome(actor, a.seat("seat"));
			case "place.door" -> c.placeDoor(actor, a.seat("seat"));
			case "place.door.remove" -> c.removeDoor(actor, a.seat("seat"));
			case "place.add" -> c.addPlace(actor, a.str("name"));
			case "place.remove" -> c.removePlace(actor, a.str("name"));
			case "doors.show" -> c.showDoors(actor);
			case "place.auto" -> c.autoSeats(actor);
			case "ghostvote.give" -> c.giveGhostVote(actor, a.seat("seat"));
			case "ghostvote.take" -> c.takeGhostVote(actor, a.seat("seat"));
			case "cancel" -> c.cancelVote(actor);
			case "token.add" -> c.addToken(actor, a.seat("seat"), a.str("label"), a.optStr("effect"), a.optStr("source"));
			case "token.remove" -> c.removeToken(actor, a.integer("id"));
			case "token.move" -> c.moveToken(actor, a.integer("id"), a.seat("seat"));
			case "token.public" -> c.setTokenPublic(actor, a.integer("id"), a.bool("public"));
			case "show.character" -> c.reveal(actor, a.seat("seat"));
			case "show.characters" -> c.revealAll(actor);
			case "show.result" -> c.showResult(actor);
			case "show.cancel" -> c.cancelReveal(actor);
			case "win.confirm" -> c.confirmWin(actor);
			case "win.dismiss" -> c.dismissWin(actor);
			case "win.declare" -> c.declareWinner(actor, a.str("team"), a.optStr("reason"));
			default -> throw new GameRuleException("Unknown action \"" + a.str("a") + "\".");
		}
	}

	/** Typed access to the action's fields. */
	private record Args(JsonObject o, Controller c) {
		String str(String key) {
			JsonElement e = o.get(key);
			if (e == null || !e.isJsonPrimitive()) {
				throw new GameRuleException("The action is missing \"" + key + "\".");
			}
			return e.getAsString();
		}

		String optStr(String key) {
			JsonElement e = o.get(key);
			return e == null || e.isJsonNull() ? null : e.getAsString();
		}

		JsonObject object(String key) {
			JsonElement e = o.get(key);
			if (e == null || !e.isJsonObject()) {
				throw new GameRuleException("The action is missing \"" + key + "\".");
			}
			return e.getAsJsonObject();
		}

		double number(String key) {
			try {
				return Double.parseDouble(str(key));
			} catch (NumberFormatException e) {
				throw new GameRuleException("\"" + key + "\" must be a number.");
			}
		}

		int integer(String key) {
			try {
				return Integer.parseInt(str(key));
			} catch (NumberFormatException e) {
				throw new GameRuleException("\"" + key + "\" must be a number.");
			}
		}

		boolean bool(String key) {
			JsonElement e = o.get(key);
			return e != null && e.isJsonPrimitive() && e.getAsBoolean();
		}

		/** A seat id, turned into the seat's name for the controller. */
		String seat(String key) {
			return c.seatNameOf(integer(key));
		}

		List<String> strings(String key) {
			JsonElement e = o.get(key);
			List<String> out = new ArrayList<>();
			if (e != null && e.isJsonArray()) {
				for (JsonElement item : e.getAsJsonArray()) {
					if (item.isJsonPrimitive()) {
						out.add(item.getAsString());
					}
				}
			}
			return out;
		}

		/** What was put on a card, in order: {@code [{"k":"player","v":3},{"k":"character","v":"imp"},{"k":"word","v":"Yes"}]}. */
		List<Controller.CardItem> cardItems(String key) {
			JsonElement e = o.get(key);
			List<Controller.CardItem> out = new ArrayList<>();
			if (e != null && e.isJsonArray()) {
				for (JsonElement item : e.getAsJsonArray()) {
					if (!item.isJsonObject() || !item.getAsJsonObject().has("k") || !item.getAsJsonObject().has("v")) {
						throw new GameRuleException("\"" + key + "\" must list things with a kind and a value.");
					}
					String kind = item.getAsJsonObject().get("k").getAsString();
					String value = item.getAsJsonObject().get("v").getAsString();
					try {
						out.add(new Controller.CardItem(kind, kind.equals("player") ? c.seatNameOf(Integer.parseInt(value)) : value));
					} catch (NumberFormatException ex) {
						throw new GameRuleException("A player on a card is given by seat number.");
					}
				}
			}
			return out;
		}

		List<String> seats(String key) {
			JsonElement e = o.get(key);
			List<String> out = new ArrayList<>();
			if (e != null && e.isJsonArray()) {
				for (JsonElement item : e.getAsJsonArray()) {
					try {
						out.add(c.seatNameOf(Integer.parseInt(item.getAsString())));
					} catch (NumberFormatException ex) {
						throw new GameRuleException("\"" + key + "\" must list seat numbers.");
					}
				}
			}
			return out;
		}
	}
}
