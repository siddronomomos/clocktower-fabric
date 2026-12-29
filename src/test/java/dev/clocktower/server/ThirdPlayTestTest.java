package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the third play-test asked for: the Demon's bluffs are never chosen by the mod, the Drunk is a reminder token
 * on a Townsfolk and nobody's own token, a Fabled or Loric can be taken out again, the Grimoire is shown on screen and
 * only to a character that looks at it, and the town (seats, homes, doors, places) is kept with the world.
 */
class ThirdPlayTestTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Commands commands = new Commands();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private Players.Location hostAt = new Players.Location("minecraft:overworld", 0.5, 64, 0.5, 0);

	@TempDir
	Path folder;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = controller(folder.resolve("config"), folder.resolve("world"));
	}

	/** A server: its config folder, and the world it has open. */
	private Controller controller(Path config, Path world) {
		Controller c = new Controller(ServerData.load(config), chat, new Random(1), (m, e) -> {
			if (e != null) {
				fail(m, e);
			}
		});
		c.attachStage(new RecordingStage(c.settings(), commands));
		c.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(hostAt) : Optional.empty();
			}
		}, null);
		c.attachFiles(config.resolve(Settings.FILE_NAME), world.resolve(Settings.WORLD_FILE_NAME));
		return c;
	}

	private void game(String script, int count) {
		controller.newGame(host, script);
		players.clear();
		for (int i = 1; i <= count; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
		}
	}

	/** A new game with these characters in seats 1, 2, ... (Player1, Player2, ...), given once everyone sits there. */
	private void game(String script, String... characters) {
		game(script, characters.length);
		for (int i = 1; i <= characters.length; i++) {
			controller.assign(host, chat.seat(p(i).name()), characters[i - 1]);
		}
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private Snapshot state() {
		return chat.lastState(host.id());
	}

	private static Snapshot.Seat seat(Snapshot state, int id) {
		for (var seat : state.seats()) {
			if (seat.id() == id) {
				return seat;
			}
		}
		throw new AssertionError("no seat " + id);
	}

	private String lastError() {
		return chat.texts(host.id(), Line.Kind.ERROR).getLast();
	}

	// ------------------------------------------------------------ bluffs and the Drunk

	@Test
	void dealingNeverChoosesTheDemonsBluffs() {
		game("tb", 9);
		controller.handleAction(host, new Action.Deal());
		assertEquals(0, state().bluffs().size(), "a random deal leaves the bluffs to the Storyteller");
		var needed = state().distribution();
		assertEquals(5, needed.townsfolk(), "the chooser is told what nine players need");
		assertEquals(1, needed.demon());
		List<String> chosen = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "saint", "recluse", "poisoner", "imp");
		controller.handleAction(host, new Action.DealChosen(chosen));
		List<String> dealt = new ArrayList<>();
		state().seats().forEach(s -> dealt.add(s.character().id()));
		assertEquals(chosen.stream().sorted().toList(), dealt.stream().sorted().toList(), "each chosen character is dealt once");
		assertEquals(0, state().bluffs().size(), "and so does dealing the chosen characters");
		controller.start(host);
		assertEquals(0, state().bluffs().size(), "starting the game doesn't choose them either");
	}

	@Test
	void theStorytellerIsToldWhichCharactersAreInPlayForTheBluffs() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		assertEquals(Set.of("empath", "poisoner", "washerwoman", "imp", "investigator"), state().inPlay());
		controller.assign(host, chat.seat("Player1"), "drunk");
		assertEquals(Set.of("empath", "drunk", "poisoner", "washerwoman", "imp", "investigator"), state().inPlay(),
			"the Drunk, and the Empath they take themselves for");
		controller.handleAction(host, new Action.Bluffs(List.of("chef", "drunk", "empath")));
		assertEquals(List.of("Drunk is in play.", "Empath is in play."), state().warning().lines());

		// Changed quietly during the game, Player5 would still claim what they were.
		controller.start(host);
		controller.assign(host, chat.seat("Player5"), "chef");
		assertTrue(state().inPlay().containsAll(List.of("chef", "investigator")), state().inPlay().toString());
	}

	@Test
	void theDrunkIsAReminderTokenOnATownsfolkAndNobodysOwnToken() {
		game("tb", 8);
		// Eight players: 5 Townsfolk, 1 Outsider, 1 Minion, 1 Demon. The Drunk is the Outsider:
		// it isn't dealt, so six Townsfolk are, and one of them gets its token.
		List<String> sixAndTheDrunk = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "fortuneteller", "poisoner", "imp", "drunk");
		controller.handleAction(host, new Action.DealChosen(List.of("empath", "chef", "washerwoman", "investigator", "librarian", "poisoner", "imp", "drunk")));
		assertTrue(lastError().contains("7 characters were chosen to deal to 8 players") && lastError().contains("isn't dealt"), lastError());
		controller.handleAction(host, new Action.DealChosen(sixAndTheDrunk));

		int drunks = 0;
		for (var s : state().seats()) {
			assertNotEquals("drunk", s.character().id(), "nobody holds the Drunk's token");
			assertNull(s.believes());
			for (var token : s.tokens()) {
				if ("drunk".equals(token.source())) {
					drunks++;
					assertEquals("Is The Drunk", token.label());
					assertEquals(CharacterType.TOWNSFOLK, s.character().type(), "the Drunk is one of the Townsfolk");
					assertTrue(chat.received(host.id(), s.name() + " (dealt the " + s.character().name() + ") is the Drunk:"
						+ " the token beside them says so. Drag it to another Townsfolk if you would rather."), chat.texts(host.id()).toString());
				}
			}
		}
		assertEquals(1, drunks);
		// Dealing again takes the old token away with the old deal.
		controller.handleAction(host, new Action.DealChosen(sixAndTheDrunk));
		long tokens = 0;
		for (var e : state().seats()) {
			tokens += e.tokens().size();
		}
		assertEquals(1, tokens, "one Drunk, however often the characters are dealt");

		// The town has its Outsider: the counts are right when the game starts.
		chat.clear();
		controller.start(host);
		assertTrue(chat.texts(host.id()).stream().noneMatch(t -> t.startsWith("Expected ")), chat.texts(host.id()).toString());
	}

	@Test
	void choosingTheDrunkForAPlayerPutsItsTokenBesideTheirTownsfolk() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		controller.assign(host, chat.seat("Player2"), "drunk");
		assertTrue(lastError().startsWith("The Drunk isn't handed out: give Player2 a Townsfolk"), lastError());
		controller.assign(host, chat.seat("Player1"), "drunk");
		assertTrue(chat.received(host.id(), "Player1 keeps the Empath and is the Drunk: its token is beside them."),
			chat.texts(host.id()).toString());
		assertEquals("empath", seat(state(), 1).character().id(), "they keep their Townsfolk");
		assertEquals("drunk", seat(state(), 1).tokens().get(0).source());
		// Chosen for someone else, the token moves: there is one Drunk.
		controller.assign(host, chat.seat("Player3"), "drunk");
		assertEquals(0, seat(state(), 1).tokens().size());
		assertEquals(1, seat(state(), 3).tokens().size());
		// The chooser is told which characters aren't dealt.
		boolean marked = false;
		for (var character : state().characters()) {
			assertEquals(character.id().equals("drunk"), character.notDealt(), character.id());
			marked |= character.notDealt();
		}
		assertTrue(marked);
	}

	@Test
	void theDrunkADealMakesHasAnAbilityThatDoesNotWork() {
		game("tb", 6);
		controller.handleAction(host, new Action.DealChosen(List.of("empath", "chef", "washerwoman", "investigator", "poisoner", "imp", "drunk")));
		var drunk = state().seats().stream().filter(s -> !s.tokens().isEmpty()).findFirst().orElseThrow();
		controller.start(host);
		chat.clear();
		controller.workOut(host, drunk.id(), List.of(), List.of());
		assertTrue(chat.texts(host.id()).stream().anyMatch(t -> t.contains("(" + drunk.name() + "): ability not working (poisoned, drunk or misled).")),
			chat.texts(host.id()).toString());
	}

	@Test
	void theDrunkChosenForAPlayerHasAnAbilityThatDoesNotWork() {
		game("tb", "chef", "poisoner", "washerwoman", "imp", "investigator", "empath");
		controller.assign(host, chat.seat("Player1"), "drunk");
		controller.start(host);
		chat.clear();
		controller.workOut(host, chat.seat("Player1"), List.of(), List.of());
		assertTrue(chat.texts(host.id()).stream().anyMatch(t -> t.startsWith("Chef (Player1): ability not working (poisoned, drunk or misled).")),
			chat.texts(host.id()).toString());
	}

	@Test
	void theDrunksTokenPlacedByHandStopsTheirAbilityToo() {
		game("tb", "chef", "poisoner", "washerwoman", "imp", "investigator", "empath");
		controller.addToken(host, chat.seat("Player1"), "Is The Drunk", "drunk");
		controller.start(host);
		chat.clear();
		controller.workOut(host, chat.seat("Player1"), List.of(), List.of());
		assertTrue(chat.texts(host.id()).stream().anyMatch(t -> t.startsWith("Chef (Player1): ability not working (poisoned, drunk or misled).")),
			chat.texts(host.id()).toString());
		assertEquals(List.of("Drunk"), state().pendingInfo().stream().filter(answer -> answer.seat() == 1).findFirst().orElseThrow().caveats(),
			"and the answer says so in gold");
	}

	@Test
	void aDrunksTokenPlacedByHandWhenTheDrunkIsChosenForSomeoneElse() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		// The Drunk's own token, placed by hand.
		controller.addToken(host, chat.seat("Player1"), "Is The Drunk", "drunk");
		controller.assign(host, chat.seat("Player3"), "drunk");
		assertEquals(0, seat(state(), 1).tokens().size(), "there is one Drunk, however the older token got there");
		assertEquals(1, seat(state(), 3).tokens().size());
	}

	@Test
	void choosingTheDrunkLeavesAnotherDrunkennessWhereItIs() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		// Made drunk by the Storyteller's hand: a token of nobody's, with the drunk effect.
		controller.addToken(host, chat.seat("Player5"), "Drunk", null);
		controller.assign(host, chat.seat("Player1"), "drunk");
		controller.assign(host, chat.seat("Player3"), "drunk");
		assertEquals(List.of("Drunk"), seat(state(), 5).tokens().stream().map(Snapshot.Token::label).toList(),
			"only the Drunk's own token goes");
	}

	@Test
	void theDrunkCanBeChosenAgainForThePlayerWhoIsIt() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		controller.assign(host, chat.seat("Player3"), "drunk");
		controller.assign(host, chat.seat("Player3"), "drunk");
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.ERROR));
		assertEquals(1, seat(state(), 3).tokens().size());
	}

	@Test
	void theDrunksTokenInAGameWithNoScript() {
		game(null, "chef", "poisoner", "librarian", "imp", "investigator", "empath");
		controller.assign(host, chat.seat("Player1"), "drunk");
		assertEquals("Is The Drunk", seat(state(), 1).tokens().get(0).label());
		chat.clear();
		controller.start(host);
		// The count takes Player1 for the Drunk, the Outsider, and so does what the Librarian learns.
		assertTrue(chat.texts(host.id()).stream().noneMatch(t -> t.startsWith("Expected ")), chat.texts(host.id()).toString());
		controller.workOut(host, chat.seat("Player3"), List.of(), List.of());
		assertTrue(chat.texts(host.id()).stream().anyMatch(t -> t.startsWith("Librarian (Player3): true answer: One of ") && t.endsWith(" is the Drunk.")),
			chat.texts(host.id()).toString());
	}

	@Test
	void aTownsfolkWithTheDrunksTokenIsShownAsTheDrunkWhenTheGameIsOver() {
		game("tb", "chef", "poisoner", "washerwoman", "imp", "investigator", "empath");
		controller.assign(host, chat.seat("Player1"), "drunk");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		controller.next(host);
		controller.declareWinner(host, "good", null);
		for (int i = 0; i < Ending.tokensSettled(6) + 5; i++) {
			controller.tick();
		}
		commands.clear();
		controller.handleAction(host, new Action.RevealCharacter(chat.seat("Player1")));
		for (int i = 0; i < Ending.REVEAL_TICKS + 2; i++) {
			controller.tick();
		}
		String figure = commands.stream().filter(c -> c.contains("\"ct_ending_s1_figure\"") && c.contains("summon minecraft:mannequin"))
			.findFirst().orElseThrow();
		assertTrue(figure.contains("CustomName:\"ct.body.reveal.drunk\""), figure);
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_ending_s1_name") && c.contains("{text:\"Drunk (Chef)\"")),
			"the Drunk, and in brackets the Townsfolk they held");
		// In every grimoire too it is the Drunk's token that turns over, with what they held as the smaller one.
		var revealed = seat(chat.lastState(p(2).id()), 1).revealed();
		assertEquals("drunk", revealed.character().id());
		assertEquals("chef", revealed.held().id());
		assertEquals(List.of("Is The Drunk"), revealed.tokens());
		assertEquals("drunk", seat(state(), 1).character().id());
		assertEquals("chef", seat(state(), 1).believes().id());
		assertNull(seat(state(), 2).believes());
	}

	@Test
	void choosingTheDrunkWhenTheGameIsOverChangesNothing() {
		game("tb", "chef", "poisoner", "washerwoman", "imp", "investigator", "empath");
		controller.assign(host, chat.seat("Player1"), "drunk");
		controller.start(host);
		controller.next(host);
		controller.declareWinner(host, "good", null);
		controller.assign(host, chat.seat("Player3"), "drunk");
		assertEquals("The game is over.", lastError());
		assertEquals(1, seat(state(), 1).tokens().size(), "the Drunk is who they were");
		assertEquals(0, seat(state(), 3).tokens().size());
	}

	@Test
	void aNewDealWithoutTheDrunkTakesItsTokenAway() {
		game("tb", 8);
		List<String> sixAndTheDrunk = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "fortuneteller", "poisoner", "imp", "drunk");
		controller.handleAction(host, new Action.DealChosen(sixAndTheDrunk));
		assertEquals(1, state().seats().stream().mapToInt(s -> s.tokens().size()).sum());
		List<String> fiveAndTheSaint = List.of("empath", "chef", "washerwoman", "investigator", "librarian", "saint", "poisoner", "imp");
		controller.handleAction(host, new Action.DealChosen(fiveAndTheSaint));
		assertEquals(0, state().seats().stream().mapToInt(s -> s.tokens().size()).sum(), "the old deal's Drunk goes with the old deal");
	}

	@Test
	void aNewDealTakesOnlyTheDrunksTokensAway() {
		game("tb", 5);
		List<String> chosen = List.of("empath", "chef", "washerwoman", "poisoner", "imp");
		controller.handleAction(host, new Action.DealChosen(chosen));
		controller.addToken(host, chat.seat("Player1"), "Poisoned", "poisoner");
		controller.addToken(host, chat.seat("Player2"), "A note", null);
		// The Drunk's own token, placed by hand.
		controller.addToken(host, chat.seat("Player3"), "Is The Drunk", "drunk");
		controller.handleAction(host, new Action.DealChosen(chosen));
		assertEquals("Poisoned", seat(state(), 1).tokens().get(0).label(), "another character's token stays");
		assertEquals("A note", seat(state(), 2).tokens().get(0).label(), "and so does a token of nobody's");
		assertEquals(0, seat(state(), 3).tokens().size(), "the Drunk's goes, however it was placed");
	}

	@Test
	void aDrunkWithNoTokenOfItsOwnGetsOneThatSaysIsTheDrunk() throws IOException {
		// A server whose own Drunk has no reminder tokens.
		Path config = folder.resolve("own-drunk");
		Files.createDirectories(config.resolve("packs"));
		Files.writeString(config.resolve("packs/drunk.json"), """
			[{"id": "drunk", "name": "Drunk", "team": "outsider", "behaviour": {"kind": "believesTownsfolk"}}]""");
		controller = controller(config, folder.resolve("world"));
		game(null, "empath", "poisoner", "washerwoman", "imp", "investigator");
		controller.assign(host, chat.seat("Player1"), "drunk");
		assertEquals("Is the Drunk", seat(state(), 1).tokens().get(0).label());
	}

	// ------------------------------------------------------------ Fabled and Loric

	@Test
	void aBaseEditionBringsNoFabledAndOneThatIsAddedCanBeRemoved() {
		game("tb", 5);
		assertEquals(0, state().fabled().size());

		controller.endGame(host);
		game("tb", 5);
		controller.addFabled(host, "angel");
		controller.addFabled(host, "doomsayer");
		assertEquals(2, state().fabled().size());
		controller.handleAction(host, new Action.RemoveFabled("angel"));
		assertEquals(1, state().fabled().size());
		assertEquals("doomsayer", state().fabled().get(0).id());
		controller.handleAction(host, new Action.RemoveFabled("angel"));
		assertEquals("That character isn't in play.", lastError());
	}

	// ------------------------------------------------------------ showing the Grimoire

	@Test
	void theGrimoireIsShownOnScreenAndOnlyToACharacterThatLooksAtIt() {
		game("tb", "washerwoman", "spy", "chef", "imp", "empath");
		controller.handleAction(host, new Action.Bluffs(List.of("soldier", "mayor", "monk")));
		controller.start(host);
		assertTrue(seat(state(), 2).seesGrimoire(), "the Spy sees the Grimoire");
		assertFalse(seat(state(), 1).seesGrimoire(), "the Washerwoman doesn't");

		controller.handleAction(host, new Action.ShowGrimoire(1, false));
		assertTrue(lastError().contains("doesn't look at the Grimoire"), lastError());
		assertNull(chat.lastState(p(1).id()).grimoire());

		controller.addToken(host, chat.seat("Player3"), "Poisoned", null);
		controller.handleAction(host, new Action.ShowGrimoire(2, false));
		assertTrue(chat.opened.contains(p(2).id() + " grimoire -1"), "it opens on their screen: " + chat.opened);
		var shown = chat.lastState(p(2).id()).grimoire();
		assertEquals("imp", seat(shown, 4).character().id(), "every character");
		assertEquals(Team.EVIL, seat(shown, 4).team(), "every alignment");
		assertEquals("Poisoned", seat(shown, 3).tokens().get(0).label(), "every reminder token");
		// What goes over the network to them:
		JsonObject sent = JsonParser.parseString(SnapshotJson.write(chat.lastState(p(2).id()))).getAsJsonObject()
			.getAsJsonObject("grimoire");
		assertFalse(sent.has("bluffs"), "but not the Demon's bluffs");
		for (String key : List.of("suggestions", "pendingInfo", "prompt", "cards", "settings", "scripts")) {
			assertFalse(sent.has(key), "nothing of the Storyteller's own work: " + key);
		}
		assertTrue(seat(state(), 2).grimoireShown());
		assertNull(chat.lastState(p(1).id()).grimoire(), "nobody else sees it");

		// It follows the Storyteller's changes while it is shown, and goes when day comes.
		controller.addToken(host, chat.seat("Player5"), "Drunk", null);
		assertEquals(1, seat(chat.lastState(p(2).id()).grimoire(), 5).tokens().size());
		controller.next(host);
		assertNull(chat.lastState(p(2).id()).grimoire(), "day has come");

		// Taken away by hand.
		controller.handleAction(host, new Action.ShowGrimoire(2, false));
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player3"));
		assertNotNull(chat.lastState(p(2).id()).grimoire().vote(), "a vote shows in it too");
		controller.cancelVote(host);
		controller.next(host);
		assertNotNull(chat.lastState(p(2).id()).grimoire(), "shown by day, it stays when night falls");
		controller.handleAction(host, new Action.ShowGrimoire(2, true));
		assertNull(chat.lastState(p(2).id()).grimoire());
		assertEquals("Player2 no longer sees the Grimoire.", chat.texts(host.id(), Line.Kind.FEEDBACK).getLast());
	}

	// ------------------------------------------------------------ the town is the world's

	private void standAt(double x, double y, double z, float yaw) {
		hostAt = new Players.Location("minecraft:overworld", x, y, z, yaw);
	}

	@Test
	void theTownIsKeptWithTheWorldAndIsTheSameForEveryStoryteller() throws IOException {
		Path config = folder.resolve("config").resolve(Settings.FILE_NAME);
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		game("tb", 5);
		controller.setCircle(host, "minecraft:overworld", 10, 64, 10);
		// Seat 9: nobody sits there yet, but the town can be laid out for them.
		standAt(40.2, 70, 12.7, 135);
		controller.handleAction(host, new Action.SetTownSpot("home", 8, false));
		standAt(40.2, 70, 9.4, 0);
		controller.handleAction(host, new Action.SetTownSpot("door", 8, false));
		standAt(3.5, 64, 3.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("seat", 1, false));
		standAt(-12, 64, 30, 270);
		controller.handleAction(host, new Action.AddPlace("Graveyard"));

		// The Town screen is told all of it.
		var town = state().town();
		assertTrue(town.placed());
		assertEquals("10 64 10", town.centre().at());
		assertEquals(9, town.seats().size());
		var ninth = town.seats().get(8);
		assertEquals("40 70 12", ninth.home().at());
		assertEquals("north-west", ninth.home().looks(), "the way its player will look, in a word");
		assertEquals(List.of("south", "south", "south-west", "west", "north", "east", "south-east", "south"),
			List.of(0f, 22f, 23f, 90f, 180f, 270f, 315f, 359f).stream().map(Snapshots::compass).toList());
		assertEquals("south", ninth.door().inside(), "the way the Storyteller looked");
		assertNull(ninth.seat());
		assertEquals("3 64 3", town.seats().get(1).seat().at());
		assertEquals("Graveyard", town.places().get(0).name());
		assertEquals("Graveyard", state().places().get(0), "and the grimoire's menus know it by name");

		// It is written to the world's own file; the config folder keeps only what isn't the world's.
		String worldJson = Files.readString(world);
		assertTrue(worldJson.contains("\"homes\"") && worldJson.contains("\"doors\"") && worldJson.contains("Graveyard") && worldJson.contains("\"placed\": true"),
			worldJson);
		String configJson = Files.readString(config);
		assertFalse(configJson.contains("\"homes\"") || configJson.contains("\"places\"") || configJson.contains("\"placed\""), configJson);
		assertTrue(configJson.contains("\"moveSeconds\"") && configJson.contains("\"cushion\""), "timings and looks stay in the config");

		// Another Storyteller, after a restart: the same world has the same town.
		controller.endGame(host);
		Controller later = controller(folder.resolve("config"), folder.resolve("world"));
		assertTrue(later.settings().circle().placed());
		assertEquals(new Settings.Pos(40.5, 70, 12.5).facing(135), later.settings().circle().home(8), "with the way the Storyteller looked");
		assertEquals(new Settings.Door(40.5, 70, 9.5, "south", 1), later.settings().town().door(8));
		assertEquals("Graveyard", later.settings().town().places().getFirst().name());

		// Another world on the same server starts with nothing placed.
		Controller elsewhere = controller(folder.resolve("config"), folder.resolve("other-world"));
		assertFalse(elsewhere.settings().circle().placed());
		assertTrue(elsewhere.settings().town().isEmpty());
		assertNull(elsewhere.settings().circle().home(8));

		// Clearing a spot takes it out of the world's file.
		controller = later;
		game("tb", 5);
		controller.handleAction(host, new Action.SetTownSpot("door", 8, true));
		assertNull(controller.settings().town().door(8));
		assertFalse(Files.readString(world).contains("\"inside\": \"south\""));
		controller.handleAction(host, new Action.SetTownSpot("door", 40, false));
		assertTrue(lastError().startsWith("There are seats 1 to 30"), lastError());
		// So do a seat's door and a place, taken away again.
		standAt(20.5, 64, 17.5, 0);
		controller.handleAction(host, new Action.SetTownSpot("door", 0, false));
		assertEquals(new Settings.Door(20.5, 64, 17.5, "south", 1), controller.settings().town().door(0));
		controller.handleAction(host, new Action.SetTownSpot("door", 0, true));
		controller.handleAction(host, new Action.RemovePlace("graveyard"));
		assertTrue(controller.settings().town().isEmpty(), controller.settings().town().toString());
		assertFalse(Files.readString(world).contains("Graveyard"));
	}

	@Test
	void aSeatsHomeAndDoorStayWithTheSeatWhoeverSitsInIt() {
		game("tb", 5);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		standAt(40, 70, 12, 0);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.SetTownSpot("door", 0, false));
		assertEquals("Player1", state().seats().get(0).name());
		assertTrue(state().seats().get(0).home());

		// Player1 moves to the third seat: seat 1's home and door stay with seat 1, and so with Player2 who sits there now.
		controller.handleAction(host, new Action.MoveSeat(1, 2));
		var first = state().seats().get(0);
		assertEquals("Player2", first.name());
		assertTrue(first.home() && first.door());
		var moved = seat(state(), 1);
		assertFalse(moved.home() || moved.door(), "Player1 took no home with them");
		assertEquals(new Settings.Pos(40.5, 70, 12.5).facing(0), controller.settings().circle().home(0));
	}

	@Test
	void aTownFromBeforeTheWorldsFileMovesIntoItOnce() throws IOException {
		Path configDir = folder.resolve("old-config");
		Path config = configDir.resolve(Settings.FILE_NAME);
		Files.createDirectories(configDir);
		Settings old = Settings.defaults();
		old = old.withCircle(old.circle().at("minecraft:overworld", 5.5, 70, 5.5).withHome(0, new Settings.Pos(20.5, 70, 20.5)))
			.withTown(old.town().withDoor(0, new Settings.Door(20.5, 70, 18.5, "south", 1)));
		Files.writeString(config, old.toJson());

		Controller first = controller(configDir, folder.resolve("first-world"));
		assertTrue(first.settings().circle().placed(), "the world that is open takes the town the config had");
		assertEquals(new Settings.Pos(20.5, 70, 20.5), first.settings().circle().home(0));
		assertTrue(Files.readString(folder.resolve("first-world").resolve(Settings.WORLD_FILE_NAME)).contains("\"doors\""));
		assertFalse(Files.readString(config).contains("\"homes\""), "and the config lets go of it");

		Controller second = controller(configDir, folder.resolve("second-world"));
		assertFalse(second.settings().circle().placed(), "so the next world doesn't get a town from somewhere else");
	}

	@Test
	void theWorldsFileCanBeWrittenByHandWithGapsAndWhatIsWrongIsLeftOut() throws IOException {
		Path world = folder.resolve("world").resolve(Settings.WORLD_FILE_NAME);
		Files.createDirectories(world.getParent());
		Files.writeString(world, """
			{"circle": {"placed": true, "dimension": "minecraft:overworld", "x": 1.5, "y": 64, "z": 1.5,
			  "seats": [null, {"x": 4.5, "y": 65, "z": 0.5}, {"x": "far"}],
			  "homes": [{"x": 40.5, "y": 70, "z": 12.5}, {"x": 41.5, "y": 70, "z": 12.5, "yaw": -90},
			            {"x": 42.5, "y": 70, "z": 12.5, "yaw": "north"}],
			  "doors": [{"x": 40.5, "y": 70, "z": 9.5, "inside": "up", "width": 1}, null,
			            {"x": 5.5, "y": 64, "z": 2.5, "inside": "East", "width": 2}]},
			 "places": [{"name": "Church", "door": {"x": 2.5, "y": 64, "z": 8.5, "inside": "east", "width": 2}},
			            {"name": "church", "door": {"x": 4, "y": 64, "z": 4, "inside": "north"}},
			            {"name": "Well"},
			            {"name": "Mill", "door": {"x": 4, "y": 64, "z": 4, "inside": "south", "width": 9}}]}""");
		List<String> problems = new ArrayList<>();
		Settings read = Settings.defaults().withWorldJson(Files.readString(world), problems);
		assertTrue(read.circle().placed());
		// Seats and homes: a gap is a seat on the circle, or a seat without a home.
		assertNull(read.circle().seat(0));
		assertEquals(new Settings.Pos(4.5, 65, 0.5), read.circle().seat(1));
		assertNull(read.circle().seat(2), "a seat somewhere that isn't a number is left out");
		assertEquals(new Settings.Pos(40.5, 70, 12.5), read.circle().home(0));
		assertNull(read.circle().home(0).yaw(), "a home without a facing (an older file's) leaves its player looking as they were");
		assertEquals(270f, read.circle().home(1).yaw(), "the way its player looks on arriving: Minecraft's degrees, from 0 to 359");
		assertEquals(new Settings.Pos(42.5, 70, 12.5), read.circle().home(2), "a facing that isn't a number is left out; the spot stands");
		assertNull(read.circle().home(4));
		// Doors and places.
		assertNull(read.town().door(0), "a door that faces nowhere is left out");
		assertNull(read.town().door(1));
		assertEquals(new Settings.Door(5.5, 64, 2.5, "east", 2), read.town().door(2));
		assertEquals(List.of("Church"), read.town().places().stream().map(Settings.Place::name).toList(),
			"the same name twice, a place without a door and a doorway too wide are left out");
		assertEquals(2, read.town().places().getFirst().door().width());
		assertEquals(6, problems.size(), problems.toString());
		assertTrue(problems.stream().allMatch(p -> p.startsWith(Settings.WORLD_FILE_NAME)), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("seats entry 3")), problems.toString());
		assertTrue(problems.stream().anyMatch(p -> p.contains("homes entry 3") && p.contains("yaw")), problems.toString());
		assertTrue(read.worldJson().contains("\"yaw\": 270"), read.worldJson());
		assertEquals(read, Settings.defaults().withWorldJson(read.worldJson(), new ArrayList<>()), "what it writes, it reads back the same");
		assertEquals(List.of(), Settings.parse("{\"circle\": {\"placed\": true}}", new ArrayList<>()).circle().seats(), "old files have no seats");
	}

	// ------------------------------------------------------------ nobody is fetched from home to watch

	@Test
	void nobodyIsFetchedFromHomeToWatchAShowInTheSquare() {
		game("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
		controller.next(host); // day 1: a revival is shown by day
		standAt(30, 66, 30, 0);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.kill(host, chat.seat("Player2"));
		controller.handleAction(host, new Action.EveryoneHome());
		for (int i = 0; i < NightDeath.NIGHT_END + 20; i++) {
			controller.tick();
		}
		commands.clear();
		controller.revive(host, chat.seat("Player2"));
		for (int i = 0; i < 5; i++) {
			controller.tick();
		}
		assertFalse(commands.summons(Revival.REVIVE).isEmpty(), "the revival is shown in the square");
		assertTrue(commands.stream().noneMatch(c -> c.contains("gamemode spectator") && c.contains(p(1).id().toString())),
			"what happens in the square while they are at home isn't theirs to see");
		assertTrue(commands.stream().noneMatch(c -> c.contains("ct_standin")));
	}
}
