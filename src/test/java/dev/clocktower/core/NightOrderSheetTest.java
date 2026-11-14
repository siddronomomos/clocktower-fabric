package dev.clocktower.core;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class NightOrderSheetTest {
	@Test
	void parsesTheFirstNightOtherNightFormat() {
		NightOrderSheet sheet = NightOrderSheet.parse("""
			{
			  "firstNight": ["dusk", "beekeeper", "minioninfo", "demoninfo", "Lamp_Lighter", "dawn", "bellfounder"],
			  "otherNight": ["dusk", "imp", "dawn"]
			}""");
		assertEquals(List.of("dusk", "beekeeper", "minioninfo", "demoninfo", "empath", "dawn", "bellfounder"),
			sheet.firstNight());
		assertEquals(4, sheet.indexOf("empath", true));
		assertEquals(4, sheet.indexOf("Lamp Lighter", true), "ids are compared ignoring case, spaces and underscores");
		assertEquals(-1, sheet.indexOf("empath", false));
	}

	@Test
	void missingListFallsBackToTheStandardOne() {
		NightOrderSheet sheet = NightOrderSheet.parse("""
			{"firstNight": ["dusk", "minioninfo", "demoninfo", "dawn"]}""");
		assertEquals(NightOrderSheet.standard().otherNight(), sheet.otherNight());
	}

	@Test
	void reportsEveryProblemAtOnce() {
		DataValidationException e = assertThrows(DataValidationException.class, () -> NightOrderSheet.parse("""
			{
			  "firstNight": ["beekeeper", "beekeeper", "", "dawn"],
			  "otherNight": ["dusk", "minioninfo", "imp"]
			}"""));
		assertEquals(List.of(
			"\"firstNight\" lists \"beekeeper\" more than once.",
			"\"firstNight\" entry 3 is empty.",
			"\"firstNight\" must start with \"dusk\".",
			"\"firstNight\" must contain \"minioninfo\".",
			"\"firstNight\" must contain \"demoninfo\".",
			"\"otherNight\" must contain \"dawn\".",
			"\"otherNight\" can't contain \"minioninfo\": evil info is only given on the first night."
		), e.problems());
		assertTrue(e.getMessage().startsWith("The night order has 7 problems:"));
	}

	@Test
	void rejectsWrongShapes() {
		assertProblem("[1, 2, 3]", "It must be a JSON object");
		assertProblem("{\"firstNight\": \"dusk\"}", "\"firstNight\" must be a list of character ids.");
		assertProblem("{\"firstNight\": [\"dusk\", 7, \"minioninfo\", \"demoninfo\", \"dawn\"]}", "\"firstNight\" entry 2 is not a text id: 7");
		assertProblem("{\"firstNight\": [\"dusk\", ", "It is not valid JSON");
	}

	/**
	 * Loads the real night order used on this PC's test server, if it's there
	 * (it isn't part of the mod or the repository).
	 */
	@Test
	void localServerNightOrderFileIsValid() throws IOException {
		Path file = Path.of("run", "config", "clocktower", "night_order.json");
		assumeTrue(Files.exists(file), "no local night order file at " + file.toAbsolutePath());
		NightOrderSheet sheet = NightOrderSheet.parse(Files.readString(file));
		assertTrue(sheet.firstNight().size() > 4);
		assertTrue(sheet.otherNight().size() > 2);
	}

	private static void assertProblem(String json, String expectedStart) {
		DataValidationException e = assertThrows(DataValidationException.class, () -> NightOrderSheet.parse(json));
		assertTrue(e.problems().stream().anyMatch(p -> p.startsWith(expectedStart)), e.problems()::toString);
	}
}
