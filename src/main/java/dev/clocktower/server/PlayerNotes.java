package dev.clocktower.server;

import dev.clocktower.core.GameRuleException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One player's private notes in their own grimoire: which character they think
 * each player is, and reminder tokens next to seats (a character's token, or a
 * custom one with any text). Only that player ever sees them (not even the
 * Storyteller), and they are kept on the server so they survive a disconnect.
 */
public final class PlayerNotes {
	/**
	 * A reminder token next to a seat in this player's grimoire.
	 *
	 * @param source the character it belongs to (its icon is shown), or "" for a custom token
	 */
	public record Note(int id, int seatId, String label, String source) {
	}

	public static final int MAX_NOTES = 200;
	public static final int MAX_LABEL = 40;

	/** How many bluff tokens a player's grimoire has room for, like the Demon's three. */
	public static final int BLUFFS = 3;

	private final Map<Integer, String> guesses = new LinkedHashMap<>();
	private final String[] bluffs = new String[BLUFFS];
	private final List<Note> notes = new ArrayList<>();
	private int nextId = 1;

	/** Marks which character this player thinks a seat has, or clears it with null. */
	public void guess(int seatId, String characterId) {
		if (characterId == null || characterId.isBlank()) {
			guesses.remove(seatId);
		} else {
			guesses.put(seatId, characterId);
		}
	}

	public Note add(int seatId, String label) {
		return add(seatId, label, "");
	}

	/** Adds a token; {@code source} is the character it belongs to, or "" for a custom one. */
	public Note add(int seatId, String label, String source) {
		String text = label == null ? "" : label.strip();
		if (text.isEmpty()) {
			throw new GameRuleException("A note needs some text.");
		}
		if (notes.size() >= MAX_NOTES) {
			throw new GameRuleException("You have too many notes; remove some first.");
		}
		Note note = new Note(nextId++, seatId, text.length() > MAX_LABEL ? text.substring(0, MAX_LABEL) : text,
			source == null ? "" : source);
		notes.add(note);
		return note;
	}

	public void move(int noteId, int seatId) {
		for (int i = 0; i < notes.size(); i++) {
			if (notes.get(i).id() == noteId) {
				notes.set(i, new Note(noteId, seatId, notes.get(i).label(), notes.get(i).source()));
				return;
			}
		}
		throw new GameRuleException("There is no note " + noteId + ".");
	}

	public void remove(int noteId) {
		if (!notes.removeIf(n -> n.id() == noteId)) {
			throw new GameRuleException("There is no note " + noteId + ".");
		}
	}

	/**
	 * Puts a character in one of the player's three bluff places (or empties it with null): characters they were
	 * shown as not in play, or mean to claim. Only they see them.
	 */
	public void bluff(int slot, String characterId) {
		if (slot < 0 || slot >= BLUFFS) {
			throw new GameRuleException("There are " + BLUFFS + " bluff places.");
		}
		bluffs[slot] = characterId == null || characterId.isBlank() ? null : characterId;
	}

	/** The three bluff places, in order; an empty one is null. */
	public List<String> bluffs() {
		return Collections.unmodifiableList(Arrays.asList(bluffs));
	}

	public Map<Integer, String> guesses() {
		return Collections.unmodifiableMap(guesses);
	}

	public List<Note> notes() {
		return Collections.unmodifiableList(notes);
	}
}
