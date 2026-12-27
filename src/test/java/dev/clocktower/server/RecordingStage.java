package dev.clocktower.server;

import dev.clocktower.core.EndingSeen;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The stage the tests hand the controller: everything it is handed reaches the stage it plays on (a circle in the
 * world, or no world at all), and it keeps what the tests read back. On a circle its commands go to a
 * {@link Commands}, which it ticks with the circle.
 */
final class RecordingStage implements Stage {
	final List<Scene> scenes = new ArrayList<>();
	/** The sounds it played, one for each person who heard one. */
	final List<Sound> sounds = new ArrayList<>();
	/** The lines it showed over people's hotbars, in order. */
	final List<String> actionBars = new ArrayList<>();
	/** Where it last teleported each person: a test moves them there when it chooses, as a command can land late. */
	final Map<UUID, Players.Location> sentTo = new HashMap<>();
	private final Stage stage;
	private final Commands commands;

	/** With no world: nothing is shown, as before a world is attached. */
	RecordingStage() {
		this(new EmptyStage(), new Commands());
	}

	/** On a circle with these settings, whose commands go to {@code commands}. */
	RecordingStage(Settings settings, Commands commands) {
		this(new CircleStage(settings, commands), commands);
	}

	/** On {@code stage}, whose commands (if it runs any) go to {@code commands}. */
	RecordingStage(Stage stage, Commands commands) {
		this.stage = stage;
		this.commands = commands;
	}

	@Override
	public void show(View view) {
		stage.show(view);
	}

	@Override
	public void seatEveryone(List<SeatView> seats) {
		stage.seatEveryone(seats);
	}

	@Override
	public void sendHome(List<SeatView> seats) {
		stage.sendHome(seats);
	}

	@Override
	public void keepSeated(List<SeatView> seats) {
		stage.keepSeated(seats);
	}

	@Override
	public void play(Scene scene) {
		scenes.add(scene);
		stage.play(scene);
	}

	@Override
	public boolean executionUnseen() {
		return stage.executionUnseen();
	}

	@Override
	public EndingSeen endingSeen() {
		return stage.endingSeen();
	}

	@Override
	public void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
		stage.revealBegins(seats, audience);
	}

	@Override
	public void gameOver(boolean goodWon, Collection<UUID> audience) {
		stage.gameOver(goodWon, audience);
	}

	@Override
	public void reveal(List<Reveal> reveals) {
		stage.reveal(reveals);
	}

	@Override
	public List<Integer> tokensTurned() {
		return stage.tokensTurned();
	}

	@Override
	public void actionBar(UUID who, String text) {
		actionBars.add(text);
		stage.actionBar(who, text);
	}

	@Override
	public void showDoor(String dimension, Settings.Door door, String name) {
		stage.showDoor(dimension, door, name);
	}

	@Override
	public void teleport(UUID who, String dimension, double x, double y, double z) {
		sentTo.put(who, new Players.Location(dimension, x, y, z));
		stage.teleport(who, dimension, x, y, z);
	}

	@Override
	public void teleport(UUID who, String dimension, double x, double y, double z, float yaw) {
		sentTo.put(who, new Players.Location(dimension, x, y, z, yaw));
		stage.teleport(who, dimension, x, y, z, yaw);
	}

	@Override
	public void teleportToSeat(UUID who, SeatView seat) {
		stage.teleportToSeat(who, seat);
	}

	@Override
	public boolean atSeat(SeatView seat, String dimension, double x, double z) {
		return stage.atSeat(seat, dimension, x, z);
	}

	@Override
	public void giveItems(UUID player, boolean storyteller) {
		stage.giveItems(player, storyteller);
	}

	@Override
	public void takeItems(UUID player) {
		stage.takeItems(player);
	}

	@Override
	public boolean inAShow(int seatId) {
		return stage.inAShow(seatId);
	}

	@Override
	public boolean takenByAShow(int seatId) {
		return stage.takenByAShow(seatId);
	}

	@Override
	public boolean audienceChanged() {
		return stage.audienceChanged();
	}

	@Override
	public void clear() {
		stage.clear();
	}

	@Override
	public void playerJoined(UUID player) {
		stage.playerJoined(player);
	}

	@Override
	public void sound(UUID player, Sound sound) {
		sounds.add(sound);
		stage.sound(player, sound);
	}

	/** The record ticks first: what the circle runs in this tick is noted as run in it. */
	@Override
	public void tick() {
		commands.tick();
		stage.tick();
	}

	@Override
	public void settingsChanged(Settings settings) {
		stage.settingsChanged(settings);
	}
}
