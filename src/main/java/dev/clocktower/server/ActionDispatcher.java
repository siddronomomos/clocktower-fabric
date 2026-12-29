package dev.clocktower.server;

import dev.clocktower.action.Action;
import dev.clocktower.action.ActionJson;
import dev.clocktower.core.GameRuleException;

/**
 * Turns an {@link Action} sent by a screen into a {@link Controller} call. The controller still checks everything (who
 * is the Storyteller, the rules, ...), so a modified client can't do more than the screens.
 */
final class ActionDispatcher {
	private ActionDispatcher() {
	}

	/** The action a screen sent, as JSON. */
	static Action read(String json) {
		if (json == null || json.length() > ActionJson.MOST_LETTERS) {
			throw new GameRuleException("That action is too large.");
		}
		return ActionJson.read(json);
	}

	static void dispatch(Controller c, Actor actor, Action action) {
		switch (action) {
			// ---- everyone
			case Action.RequestState() -> c.requestState(actor);
			case Action.Vote(var raised) -> c.vote(actor, raised);
			case Action.Point(var seat) -> c.point(actor, seat);
			case Action.ToggleHand() -> c.toggleHand(actor);
			case Action.Ping(var seat) -> c.ping(actor, seat);
			case Action.Guess(var seat, var character) -> c.guess(actor, seat, character);
			case Action.MyBluff(var slot, var character) -> c.myBluff(actor, slot, character);
			case Action.CopyToMyGrimoire(var message) -> c.copyToMyGrimoire(actor, message);
			case Action.AddNote(var seat, var label, var source) -> c.addNote(actor, seat, label, source);
			case Action.MoveNote(var id, var seat) -> c.moveNote(actor, id, seat);
			case Action.RemoveNote(var id) -> c.removeNote(actor, id);
			case Action.Watch() -> c.watch(actor);
			case Action.Follow(var seat) -> c.follow(actor, seat);
			case Action.ToggleHud(var part) -> c.toggleHud(actor, part);
			// ---- hosting
			case Action.NewGame(var script) -> c.newGame(actor, script);
			case Action.EndGame() -> c.endGame(actor);
			case Action.TakeOver() -> c.takeOver(actor);
			case Action.Reload() -> c.reload(actor);
			case Action.BuildCircleHere() -> c.setCircleHere(actor);
			case Action.UseScript(var script) -> c.useScript(actor, script);
			case Action.SetTable(var table) -> c.setTable(actor, table);
			// ---- setup
			case Action.AddOnline(var player) -> c.addOnline(actor, player);
			case Action.AddAllOnline() -> c.addAllOnline(actor);
			case Action.AddTraveller(var player, var character, var team) -> c.addTravellerNamed(actor, player, character, team);
			case Action.Substitute(var seat, var player) -> c.substituteNamed(actor, seat, player);
			case Action.RemovePlayer(var seat) -> c.removePlayer(actor, seat);
			case Action.Deal() -> c.deal(actor);
			case Action.DealChosen(var characters) -> c.dealChosen(actor, characters);
			case Action.AddSeat() -> c.addSeat(actor);
			case Action.ClaimSeat(var seat) -> c.claimSeat(actor, seat);
			case Action.VacateSeat(var seat) -> c.vacateSeat(actor, seat);
			case Action.MoveSeat(var seat, var index) -> c.moveSeat(actor, seat, index);
			case Action.ShuffleSeats() -> c.shuffleSeats(actor);
			case Action.ClearSeats(var all) -> c.clearSeats(actor, all);
			case Action.SameSeatsAgain() -> c.sameSeatsAgain(actor);
			case Action.Assign(var seat, var character) -> c.assign(actor, seat, character);
			case Action.SetTeam(var seat, var team) -> c.setTeam(actor, seat, team);
			case Action.Bluffs(var characters) -> c.bluffs(actor, characters);
			case Action.AddFabled(var character) -> c.addFabled(actor, character);
			case Action.RemoveFabled(var character) -> c.removeFabled(actor, character);
			case Action.TravellerLeaves(var seat) -> c.travellerLeaves(actor, seat);
			case Action.Start() -> c.startAsking(actor);
			// ---- night and day
			case Action.Next() -> c.next(actor);
			case Action.OpenPrompt(var seat) -> c.prompt(actor, seat);
			case Action.ClosePrompt() -> c.closePrompt(actor);
			case Action.WorkOut(var seat, var targets, var characters) -> c.workOut(actor, seat, targets, characters);
			case Action.SendInfo(var seat) -> c.sendInfo(actor, seat);
			case Action.TellWhoTheyAre(var seat) -> c.tellWhoTheyAre(actor, seat);
			case Action.OpenMessage(var seat) -> c.openMessage(actor, seat);
			case Action.NightOrderToChat() -> c.nightOrderToChat(actor);
			case Action.LowerHand(var seat) -> c.lowerHand(actor, seat);
			case Action.Tell(var seat, var text) -> c.tell(actor, seat, text);
			case Action.Announce(var text) -> c.announce(actor, text);
			case Action.Wake(var seat) -> c.wake(actor, seat);
			case Action.Sleep(var seat) -> c.sleep(actor, seat);
			case Action.SendMessage(var seats, var cards, var grimoire) -> c.sendMessage(actor, seats, cards, grimoire);
			case Action.Answer(var items) -> c.answer(actor, items);
			case Action.MinionInfo() -> c.minionInfo(actor);
			case Action.DemonInfo() -> c.demonInfo(actor);
			case Action.ApplySuggestion(var id, var players) -> c.applySuggestion(actor, id, players);
			case Action.DismissSuggestion(var id) -> c.dismissSuggestion(actor, id);
			case Action.Confirm(var id) -> c.confirm(actor, id);
			case Action.DismissWarning() -> c.dismissWarning(actor);
			case Action.Kill(var seat, var quiet) -> c.kill(actor, seat, quiet);
			case Action.Revive(var seat, var quiet) -> c.revive(actor, seat, quiet);
			case Action.Execute(var seat, var survives, var style) -> c.execute(actor, seat, survives, style);
			case Action.Nominate(var nominator, var nominee) -> c.nominate(actor, nominator, nominee);
			case Action.CallForExile(var caller, var traveller) -> c.callForExile(actor, caller, traveller);
			case Action.StartPointing(var character, var between) -> c.startPointing(actor, character, between);
			case Action.CountDownPointing() -> c.countDownPointing(actor);
			case Action.FreezePointing() -> c.freezePointing(actor);
			case Action.PointAgain() -> c.pointAgain(actor);
			case Action.ClosePointing() -> c.closePointing(actor);
			case Action.Babysits(var seat) -> c.babysits(actor, seat);
			case Action.SetVoteSecret(var secret) -> c.setVoteSecret(actor, secret);
			case Action.OpenEyes(var how) -> c.openEyes(actor, how);
			case Action.CloseVote() -> c.closeVote(actor);
			case Action.StartClock(var now) -> c.startClock(actor, now);
			case Action.Mark(var seat) -> c.mark(actor, seat);
			case Action.UpdateSettings(var changes) -> c.updateSettings(actor, changes);
			case Action.StartNominations() -> c.startNominations(actor);
			case Action.SetDayTimer(var seconds) -> c.setDayTimer(actor, seconds);
			case Action.NameTimer(var name) -> c.nameTimer(actor, name);
			case Action.MarkNightStep(var key, var done) -> c.markNightStep(actor, key, done);
			case Action.GoToNightStep(var key) -> c.goToNight(actor, key);
			case Action.SeatEveryone() -> c.seatEveryone(actor);
			case Action.EveryoneHome() -> c.everyoneHome(actor);
			case Action.TeleportTo(var seat) -> c.teleportTo(actor, seat);
			case Action.ShowNightDeaths() -> c.showNightDeaths(actor);
			case Action.JoinVoiceGroup(var seat) -> c.joinVoiceGroupOf(actor, seat);
			case Action.LeaveVoiceGroup() -> c.leaveVoiceGroup(actor);
			case Action.BringIntoVoiceGroup(var seat, var to) -> c.bringIntoVoiceGroup(actor, seat, to);
			case Action.SetTownSpot(var what, var index, var clear) -> c.setTownSpot(actor, what, index, clear);
			case Action.AddPlace(var name) -> c.addPlace(actor, name);
			case Action.RemovePlace(var name) -> c.removePlace(actor, name);
			case Action.ShowDoors() -> c.showDoors(actor);
			case Action.SeatsOnCircle() -> c.autoSeats(actor);
			case Action.GiveGhostVote(var seat) -> c.giveGhostVote(actor, seat);
			case Action.TakeGhostVote(var seat) -> c.takeGhostVote(actor, seat);
			case Action.GiveGhostVotes() -> c.giveGhostVotes(actor);
			case Action.CancelVote() -> c.cancelVote(actor);
			case Action.AddToken(var seat, var label, var source) -> c.addToken(actor, seat, label, source);
			case Action.RemoveToken(var id) -> c.removeToken(actor, id);
			case Action.MoveToken(var id, var seat) -> c.moveToken(actor, id, seat);
			case Action.SetTokenPublic(var id, var isPublic) -> c.setTokenPublic(actor, id, isPublic);
			// ---- the end of the game
			case Action.RevealCharacter(var seat) -> c.reveal(actor, seat);
			case Action.RevealAll() -> c.revealAll(actor);
			case Action.ShowResult() -> c.showResult(actor);
			case Action.CancelReveal() -> c.cancelReveal(actor);
			case Action.ConfirmWin() -> c.confirmWin(actor);
			case Action.DismissWin() -> c.dismissWin(actor);
			case Action.DeclareWinner(var team, var reason) -> c.declareWinner(actor, team, reason);
		}
	}
}
