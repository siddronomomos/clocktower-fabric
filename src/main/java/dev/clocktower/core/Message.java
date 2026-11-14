package dev.clocktower.core;

/**
 * A piece of text the game produced for someone.
 *
 * @param audience who may see it
 * @param text     the text, ready to show
 * @param phase    the phase it was produced in
 * @param day      the day number at the time (0 before the first day)
 */
public record Message(Audience audience, String text, Phase phase, int day) {
}
