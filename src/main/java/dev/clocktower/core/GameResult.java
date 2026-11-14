package dev.clocktower.core;

/** The end of a game: which team won and why. */
public record GameResult(Team winner, String reason) {
}
