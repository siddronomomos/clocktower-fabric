package dev.clocktower.mc;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Which failed circle commands are let pass unreported: those that only found nothing to do. */
class CommandFailuresTest {
	private static final String PLAYER = "00000000-0000-0000-0000-000000000001";

	@Test
	void aCommandThatFindsNothingToDoIsLetPass() {
		assertTrue(ClocktowerServer.isExpectedFailure("data merge entity @e[type=minecraft:text_display,tag=ct_centre,limit=1] {text:\"Day 1\"}",
			"Nothing changed. The specified properties already have these values"));
		assertTrue(ClocktowerServer.isExpectedFailure("team modify ct_marked color red", "Nothing changed. That team already has that color"),
			"a team given the colour it has already");
		assertTrue(ClocktowerServer.isExpectedFailure("kill @e[tag=ct_exec]", "No entity was found"), "a show's props, already gone");
		assertTrue(ClocktowerServer.isExpectedFailure("team add ct_marked", "A team already exists by that name"));
		assertTrue(ClocktowerServer.isExpectedFailure("execute as " + PLAYER + " run clear @s *[minecraft:custom_data~{clocktower_ui:\"grimoire\"}]",
			"No items were found on player Player1"));
		assertTrue(ClocktowerServer.isExpectedFailure("ride " + PLAYER + " dismount", "Player1 is not riding any vehicle"));
		assertTrue(ClocktowerServer.isExpectedFailure("tag " + PLAYER + " remove ct_seated", "Target does not have this tag"));
	}

	@Test
	void anyOtherFailureIsReported() {
		assertFalse(ClocktowerServer.isExpectedFailure("sumon minecraft:cushion 0 64 0", "Unknown or incomplete command. See below for error"));
		assertFalse(ClocktowerServer.isExpectedFailure("execute in minecraft:overworld run tp " + PLAYER + " 30.5 64 30.5 0 0", "No entity was found"),
			"someone who isn't there to be sent home: only a kill of the circle's own figures may find nobody");
		// What may find nothing to do is still reported when it fails in any other way.
		assertFalse(ClocktowerServer.isExpectedFailure("kill @e[tag=ct_exec]", "An unexpected error occurred while trying to execute that command"));
		assertFalse(ClocktowerServer.isExpectedFailure("team add ct_marked", "An unexpected error occurred while trying to execute that command"));
		assertFalse(ClocktowerServer.isExpectedFailure("ride " + PLAYER + " dismount", "No entity was found"), "a player who has left");
		assertFalse(ClocktowerServer.isExpectedFailure("tag " + PLAYER + " remove ct_seated", "No entity was found"), "a player who has left");
	}
}
