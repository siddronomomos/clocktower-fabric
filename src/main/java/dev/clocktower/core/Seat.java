package dev.clocktower.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One place in the circle. A seat keeps its {@link #id()} for the whole game,
 * even if Travellers join or leave and the circle order shifts, so reminder
 * tokens and nominations always point at the right person.
 *
 * <p>Only {@link Game} changes a seat; everything public here is read-only.
 */
public final class Seat {
	private final int id;
	private String playerId;
	private String name;
	private RoleDefinition trueRole;
	private RoleDefinition shownRole;
	private Team team;
	/** The alignment the player has been told in so many words (null: none; their character implies it). */
	private Team toldTeam;
	private boolean alive = true;
	private boolean ghostVote = true;
	private boolean connected = true;
	private boolean exiled;
	private final List<Message> inbox = new ArrayList<>();

	Seat(int id, String playerId, String name) {
		this.id = id;
		this.playerId = playerId;
		this.name = name;
	}

	public int id() {
		return id;
	}

	/** What the "player id" of a seat nobody sits in begins with. */
	static final String EMPTY_PREFIX = "empty:";

	/** The id of the person sitting here (for Minecraft, the player's UUID as text). */
	public String playerId() {
		return playerId;
	}

	/** True for a seat that is waiting for someone to take it. */
	public boolean isEmpty() {
		return playerId.startsWith(EMPTY_PREFIX);
	}

	public String name() {
		return name;
	}

	/** The character this seat really has. Storyteller-only information. */
	public RoleDefinition trueRole() {
		return trueRole;
	}

	/**
	 * The character the player believes they have. Usually the same as
	 * {@link #trueRole()}; differs for characters that are misled about themselves.
	 */
	public RoleDefinition shownRole() {
		return shownRole;
	}

	/**
	 * The alignment the player has been told, or null if they have only their character to go by. It lags behind
	 * {@link #team()} when the Storyteller has changed their alignment and not told them yet.
	 */
	public Team toldTeam() {
		return toldTeam;
	}

	/** The alignment the player thinks they have: what they were told, else what the character they think they are implies. */
	public Team knownTeam() {
		return toldTeam != null ? toldTeam : shownRole == null ? team : shownRole.type().defaultTeam();
	}

	public Team team() {
		return team;
	}

	public boolean isAlive() {
		return alive;
	}

	/** Whether this player still has their one vote for after death. */
	public boolean hasGhostVote() {
		return ghostVote;
	}

	/** Whether this player may vote right now (alive, or dead with a ghost vote). */
	public boolean canVoteForExecution() {
		return alive || ghostVote;
	}

	public boolean isConnected() {
		return connected;
	}

	public boolean isExiled() {
		return exiled;
	}

	public boolean isTraveller() {
		return trueRole != null && trueRole.type() == CharacterType.TRAVELLER;
	}

	public boolean hasRole() {
		return trueRole != null;
	}

	/** Private information this player has received, in order. */
	public List<Message> inbox() {
		return Collections.unmodifiableList(inbox);
	}

	void rebind(String playerId, String name) {
		this.playerId = playerId;
		this.name = name;
	}

	void setRoles(RoleDefinition trueRole, RoleDefinition shownRole) {
		this.trueRole = trueRole;
		this.shownRole = shownRole;
	}

	void setShownRole(RoleDefinition shownRole) {
		this.shownRole = shownRole;
	}

	void setTeam(Team team) {
		this.team = team;
	}

	void setToldTeam(Team toldTeam) {
		this.toldTeam = toldTeam;
	}

	void setAlive(boolean alive) {
		this.alive = alive;
	}

	void setGhostVote(boolean ghostVote) {
		this.ghostVote = ghostVote;
	}

	void setConnected(boolean connected) {
		this.connected = connected;
	}

	void setExiled(boolean exiled) {
		this.exiled = exiled;
	}

	void receive(Message message) {
		inbox.add(message);
	}

	@Override
	public String toString() {
		return "Seat[" + id + " " + name + "]";
	}
}
