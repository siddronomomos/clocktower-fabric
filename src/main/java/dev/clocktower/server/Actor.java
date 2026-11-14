package dev.clocktower.server;

import java.util.UUID;

/**
 * Whoever ran a command.
 *
 * @param id      the player's UUID
 * @param name    the player's name
 * @param canHost whether they may start a game and be its Storyteller (permission {@code clocktower:storyteller})
 */
public record Actor(UUID id, String name, boolean canHost) {
}
