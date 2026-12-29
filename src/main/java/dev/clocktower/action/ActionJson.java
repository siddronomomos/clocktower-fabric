package dev.clocktower.action;

import static java.util.Map.entry;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import dev.clocktower.core.GameRuleException;
import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * An {@link Action} as it crosses the network: JSON, whose "a" says which action it is ({@code {"a":"wake","seat":3}}).
 */
public final class ActionJson {
	/** The longest an action can be: a copy of the Grimoire of a full circle is less than half of it. */
	public static final int MOST_LETTERS = 16384;
	/** NaN and infinities are written as they are: what is typed in the settings screen is sent for the server to check. */
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeSpecialFloatingPointValues().create();

	/** Every action by the name it has on the network. */
	private static final Map<String, Class<? extends Action>> TYPES = Map.ofEntries(
		// ---- everyone
		entry("state", Action.RequestState.class),
		entry("vote", Action.Vote.class),
		entry("hand", Action.ToggleHand.class),
		entry("point", Action.Point.class),
		entry("eyes", Action.OpenEyes.class),
		entry("ping", Action.Ping.class),
		entry("guess", Action.Guess.class),
		entry("mybluff", Action.MyBluff.class),
		entry("grimoire.copy", Action.CopyToMyGrimoire.class),
		entry("note.add", Action.AddNote.class),
		entry("note.move", Action.MoveNote.class),
		entry("note.remove", Action.RemoveNote.class),
		entry("watch", Action.Watch.class),
		entry("follow", Action.Follow.class),
		entry("hud.toggle", Action.ToggleHud.class),
		// ---- hosting
		entry("new", Action.NewGame.class),
		entry("end", Action.EndGame.class),
		entry("takeover", Action.TakeOver.class),
		entry("reload", Action.Reload.class),
		entry("place.centre", Action.BuildCircleHere.class),
		entry("script", Action.UseScript.class),
		entry("table", Action.SetTable.class),
		// ---- setup
		entry("add", Action.AddOnline.class),
		entry("addall", Action.AddAllOnline.class),
		entry("traveller", Action.AddTraveller.class),
		entry("substitute", Action.Substitute.class),
		entry("remove", Action.RemovePlayer.class),
		entry("deal", Action.Deal.class),
		entry("deal.chosen", Action.DealChosen.class),
		entry("seat.add", Action.AddSeat.class),
		entry("seat.claim", Action.ClaimSeat.class),
		entry("seat.vacate", Action.VacateSeat.class),
		entry("seat.move", Action.MoveSeat.class),
		entry("seat.shuffle", Action.ShuffleSeats.class),
		entry("seat.clear", Action.ClearSeats.class),
		entry("seat.again", Action.SameSeatsAgain.class),
		entry("assign", Action.Assign.class),
		entry("team", Action.SetTeam.class),
		entry("bluffs", Action.Bluffs.class),
		entry("fabled", Action.AddFabled.class),
		entry("fabled.remove", Action.RemoveFabled.class),
		entry("leave", Action.TravellerLeaves.class),
		entry("start", Action.Start.class),
		// ---- night and day
		entry("next", Action.Next.class),
		entry("prompt", Action.OpenPrompt.class),
		entry("prompt.close", Action.ClosePrompt.class),
		entry("act", Action.WorkOut.class),
		entry("sendinfo", Action.SendInfo.class),
		entry("reveal", Action.TellWhoTheyAre.class),
		entry("message.open", Action.OpenMessage.class),
		entry("night.chat", Action.NightOrderToChat.class),
		entry("hand.lower", Action.LowerHand.class),
		entry("tell", Action.Tell.class),
		entry("announce", Action.Announce.class),
		entry("wake", Action.Wake.class),
		entry("sleep", Action.Sleep.class),
		entry("message", Action.SendMessage.class),
		entry("message.answer", Action.Answer.class),
		entry("minioninfo", Action.MinionInfo.class),
		entry("demoninfo", Action.DemonInfo.class),
		entry("apply", Action.ApplySuggestion.class),
		entry("dismiss", Action.DismissSuggestion.class),
		entry("confirm", Action.Confirm.class),
		entry("warning.dismiss", Action.DismissWarning.class),
		entry("kill", Action.Kill.class),
		entry("revive", Action.Revive.class),
		entry("execute", Action.Execute.class),
		entry("nominate", Action.Nominate.class),
		entry("exile", Action.CallForExile.class),
		entry("pointing", Action.StartPointing.class),
		entry("pointing.countdown", Action.CountDownPointing.class),
		entry("pointing.freeze", Action.FreezePointing.class),
		entry("pointing.again", Action.PointAgain.class),
		entry("pointing.close", Action.ClosePointing.class),
		entry("babysits", Action.Babysits.class),
		entry("vote.secret", Action.SetVoteSecret.class),
		entry("close", Action.CloseVote.class),
		entry("clock", Action.StartClock.class),
		entry("mark", Action.Mark.class),
		entry("settings", Action.UpdateSettings.class),
		entry("nominations", Action.StartNominations.class),
		entry("timer", Action.SetDayTimer.class),
		entry("timer.name", Action.NameTimer.class),
		entry("night.done", Action.MarkNightStep.class),
		entry("night.go", Action.GoToNightStep.class),
		entry("everyone.square", Action.SeatEveryone.class),
		entry("everyone.home", Action.EveryoneHome.class),
		entry("tp", Action.TeleportTo.class),
		entry("nightdeaths.show", Action.ShowNightDeaths.class),
		entry("voice.join", Action.JoinVoiceGroup.class),
		entry("voice.leave", Action.LeaveVoiceGroup.class),
		entry("voice.bring", Action.BringIntoVoiceGroup.class),
		entry("town.set", Action.SetTownSpot.class),
		entry("place.add", Action.AddPlace.class),
		entry("place.remove", Action.RemovePlace.class),
		entry("doors.show", Action.ShowDoors.class),
		entry("place.auto", Action.SeatsOnCircle.class),
		entry("ghostvote.give", Action.GiveGhostVote.class),
		entry("ghostvote.take", Action.TakeGhostVote.class),
		entry("ghostvotes.give", Action.GiveGhostVotes.class),
		entry("cancel", Action.CancelVote.class),
		entry("token.add", Action.AddToken.class),
		entry("token.remove", Action.RemoveToken.class),
		entry("token.move", Action.MoveToken.class),
		entry("token.public", Action.SetTokenPublic.class),
		// ---- the end of the game
		entry("show.character", Action.RevealCharacter.class),
		entry("show.characters", Action.RevealAll.class),
		entry("show.result", Action.ShowResult.class),
		entry("show.cancel", Action.CancelReveal.class),
		entry("win.confirm", Action.ConfirmWin.class),
		entry("win.dismiss", Action.DismissWin.class),
		entry("win.declare", Action.DeclareWinner.class));

	private static final Map<Class<? extends Action>, String> NAMES = TYPES.entrySet().stream()
		.collect(Collectors.toUnmodifiableMap(Map.Entry::getValue, Map.Entry::getKey));

	private ActionJson() {
	}

	public static String write(Action action) {
		JsonObject json = new JsonObject();
		json.addProperty("a", NAMES.get(action.getClass()));
		GSON.toJsonTree(action).getAsJsonObject().asMap().forEach(json::add);
		return json.toString();
	}

	/**
	 * The action written in {@code json}.
	 *
	 * @throws GameRuleException if it isn't one, saying why in words for whoever sent it
	 */
	public static Action read(String json) {
		JsonObject object;
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw unreadable();
			}
			object = parsed.getAsJsonObject();
		} catch (JsonParseException e) {
			throw unreadable();
		}
		JsonElement name = object.get("a");
		if (name == null || !name.isJsonPrimitive()) {
			throw missing("a");
		}
		Class<? extends Action> type = TYPES.get(name.getAsString());
		if (type == null) {
			throw new GameRuleException("Unknown action \"" + name.getAsString() + "\".");
		}
		for (RecordComponent part : type.getRecordComponents()) {
			JsonElement value = object.get(key(part));
			if ((value == null || value.isJsonNull()) && !mayBeLeftOut(part)) {
				throw missing(key(part));
			}
		}
		try {
			return GSON.fromJson(object, type);
		} catch (RuntimeException e) {
			throw unreadable();
		}
	}

	private static boolean mayBeLeftOut(RecordComponent part) {
		return part.getType() == boolean.class || part.getType() == List.class || part.isAnnotationPresent(Action.Nullable.class);
	}

	/** The part's name on the network. */
	private static String key(RecordComponent part) {
		SerializedName renamed = part.getAccessor().getAnnotation(SerializedName.class);
		return renamed == null ? part.getName() : renamed.value();
	}

	private static GameRuleException missing(String key) {
		return new GameRuleException("The action is missing \"" + key + "\".");
	}

	private static GameRuleException unreadable() {
		return new GameRuleException("That action couldn't be read.");
	}
}
