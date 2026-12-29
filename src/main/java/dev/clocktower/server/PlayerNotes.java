package dev.clocktower.server;

import dev.clocktower.core.GameRuleException;
import dev.clocktower.snapshot.Snapshot;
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
	 * @param copied whether it came with a copy of the Grimoire: the next copy takes its place
	 */
	public record Note(int id, int seatId, String label, String source, boolean copied) {
	}

	public static final int MAX_NOTES = 200;
	public static final int MAX_LABEL = 40;

	/** How many bluff tokens a player's grimoire has room for, like the Demon's three. */
	public static final int BLUFFS = 3;

	private final Map<Integer, Snapshot.Guess> guesses = new LinkedHashMap<>();
	private final Snapshot.Character[] bluffs = new Snapshot.Character[BLUFFS];
	private final List<Note> notes = new ArrayList<>();
	private int nextId = 1;

	/** Marks which character this player thinks a seat has, or clears it with null. A guess says nothing of their side. */
	public void guess(int seatId, Snapshot.Character character) {
		if (character == null) {
			guesses.remove(seatId);
		} else {
			guesses.put(seatId, new Snapshot.Guess(character, null));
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
		Note note = new Note(nextId++, seatId, shortened(text), source == null ? "" : source, false);
		notes.add(note);
		return note;
	}

	/**
	 * Puts a copy of the Grimoire into this player's own: the character and the side of every other player who has one in
	 * it, its reminder tokens in place of those an earlier copy brought, and its bluffs if it has any. The tokens they put
	 * down themselves stay, and so does what they know of themselves.
	 *
	 * @param own the seat of whose grimoire this is
	 */
	public void take(Snapshot.GrimoireCopy copy, int own) {
		// (A public token lies on every player's table already.)
		List<Snapshot.Token> tokens = copy.seats().stream().flatMap(seat -> seat.tokens().stream()).filter(token -> !token.isPublic()).toList();
		List<Note> theirs = notes.stream().filter(note -> !note.copied()).toList();
		if (theirs.size() + tokens.size() > MAX_NOTES) {
			throw new GameRuleException("There is no room for its reminder tokens: remove some of yours first.");
		}
		copy.seats().stream().filter(seat -> seat.id() != own && seat.character() != null)
			.forEach(seat -> guesses.put(seat.id(), new Snapshot.Guess(seat.character(), seat.team())));
		notes.retainAll(theirs);
		tokens.forEach(token -> notes.add(new Note(nextId++, token.seat(), shortened(token.label()), token.source(), true)));
		for (int slot = 0; slot < BLUFFS && !copy.bluffs().isEmpty(); slot++) {
			bluff(slot, slot < copy.bluffs().size() ? copy.bluffs().get(slot) : null);
		}
	}

	private static String shortened(String label) {
		return label.length() > MAX_LABEL ? label.substring(0, MAX_LABEL) : label;
	}

	public void move(int noteId, int seatId) {
		for (int i = 0; i < notes.size(); i++) {
			if (notes.get(i).id() == noteId) {
				Note note = notes.get(i);
				notes.set(i, new Note(noteId, seatId, note.label(), note.source(), note.copied()));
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
	public void bluff(int slot, Snapshot.Character character) {
		if (slot < 0 || slot >= BLUFFS) {
			throw new GameRuleException("There are " + BLUFFS + " bluff places.");
		}
		bluffs[slot] = character;
	}

	/** The three bluff places, in order; an empty one is null. */
	public List<Snapshot.Character> bluffs() {
		return Collections.unmodifiableList(Arrays.asList(bluffs));
	}

	public Map<Integer, Snapshot.Guess> guesses() {
		return Collections.unmodifiableMap(guesses);
	}

	public List<Note> notes() {
		return Collections.unmodifiableList(notes);
	}
}
