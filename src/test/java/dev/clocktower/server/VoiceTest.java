package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Simple Voice Chat groups: everyone home, the town square, following, and the Storyteller's buttons. */
class VoiceTest {
	/** Voice chat in memory: who is connected, and who is in which group. */
	static final class FakeVoice implements VoiceGroups {
		final Set<UUID> connected = new HashSet<>();
		final Map<UUID, UUID> groupOf = new HashMap<>();
		final Map<String, UUID> ownGroups = new HashMap<>();
		final Map<UUID, String> names = new HashMap<>();
		boolean removed;

		@Override
		public boolean available() {
			return true;
		}

		@Override
		public boolean uses(UUID player) {
			return connected.contains(player);
		}

		@Override
		public boolean join(UUID player, String key, String name) {
			if (!connected.contains(player)) {
				return false;
			}
			UUID group = ownGroups.computeIfAbsent(key, k -> UUID.randomUUID());
			names.put(group, name);
			groupOf.put(player, group);
			return true;
		}

		@Override
		public boolean joinGroup(UUID player, UUID group) {
			if (!connected.contains(player)) {
				return false;
			}
			groupOf.put(player, group);
			return true;
		}

		@Override
		public void leave(UUID player) {
			groupOf.remove(player);
		}

		@Override
		public Optional<UUID> groupOf(UUID player) {
			return Optional.ofNullable(groupOf.get(player));
		}

		@Override
		public void removeOwnGroups() {
			removed = true;
			groupOf.values().removeIf(ownGroups::containsValue);
			ownGroups.clear();
		}

		String groupName(UUID player) {
			UUID group = groupOf.get(player);
			return group == null ? null : names.get(group);
		}
	}

	private FakeMessenger chat;
	private Controller controller;
	private final FakeVoice voice = new FakeVoice();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), c -> { }));
		controller.attachVoice(voice);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
			if (i != 5) {
				voice.connected.add(p.id()); // Player5 doesn't use voice chat
			}
		}
		voice.connected.add(host.id());
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	/** Everyone home needs at least one home: give Player1 one by hand. */
	private void everyoneHome() {
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.of(new Location("minecraft:overworld", 20, 64, 20));
			}
		}, null);
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
	}

	@Test
	void theStorytellerListensInAndLetsPlayersVisitEachOther() {
		everyoneHome();
		assertTrue(chat.received(host.id(), "Each player is in their own home's voice group. Not using voice chat: Player5."));
		controller.handleAction(host, new Action.JoinVoiceGroup(2));
		assertEquals(voice.groupOf(p(2).id()), voice.groupOf(host.id()));
		assertTrue(chat.received(host.id(), "You're in Player2's voice group."));

		controller.handleAction(host, new Action.BringIntoVoiceGroup(3, 1));
		assertEquals(voice.groupOf(p(1).id()), voice.groupOf(p(3).id()), "Player3 visits Player1");

		controller.handleAction(host, new Action.BringIntoVoiceGroup(5, 1));
		assertEquals("Player5 isn't using voice chat.", chat.texts(host.id(), Line.Kind.ERROR).getLast());

		controller.handleAction(host, new Action.LeaveVoiceGroup());
		assertEquals(Optional.empty(), voice.groupOf(host.id()));

		controller.handleAction(host, new Action.SeatEveryone());
		controller.handleAction(host, new Action.JoinVoiceGroup(2));
		assertEquals("Player2 isn't in a voice group.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}

	/** The Storyteller, sending everyone home while they still watch the day's execution, is told of the night that has fallen. */
	@Test
	void everyoneSentHomeWhileTheyWatchTheDaysExecutionIsInTheirHomesGroupOnceTheyHaveSeenIt() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.handleAction(host, new Action.Mark(2));
		controller.next(host); // dusk
		everyoneHome();
		assertTrue(chat.received(host.id(), "Each player is in their own home's voice group. Not using voice chat: Player5."));
		for (int i = 0; i < Execution.AXE_CHOP; i++) {
			assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "for the town it is still day");
			controller.tick();
		}
		for (int i = 1; i <= 4; i++) {
			assertEquals("Seat " + i + "'s home (Player" + i + ")", voice.groupName(p(i).id()));
		}
	}

	/** The game ends at night, everyone at home, while the execution at dusk is still being shown: its end waits for that. The axe has fallen. */
	private void endsWhileADuskExecutionIsShown() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.handleAction(host, new Action.Mark(2));
		everyoneHome();
		controller.next(host); // dusk: Player2 is executed, the others are at home
		for (int i = 0; i < Execution.AXE_CHOP; i++) {
			assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "for the town it is still day");
			controller.tick();
		}
		assertTrue(voice.groupOf(p(1).id()).isPresent(), "alone at home, as at night");
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
	}

	@Test
	void anEndingTakenBackBeforeItBeginsLeavesEveryoneAtHome() {
		endsWhileADuskExecutionIsShown();
		Optional<UUID> home = voice.groupOf(p(1).id());
		controller.handleAction(host, new Action.CancelReveal());
		for (int i = 0; i < Execution.END; i++) {
			controller.tick();
		}
		assertTrue(home.isPresent());
		assertEquals(home, voice.groupOf(p(1).id()), "it is night, and the town never learned of it");
	}

	@Test
	void aGameThatEndsAtNightTakesEveryoneOutOfTheirHomesGroupsAsItsEndBegins() {
		endsWhileADuskExecutionIsShown();
		for (int i = Execution.AXE_CHOP; i < Execution.END - 2; i++) {
			controller.tick();
		}
		assertTrue(voice.groupOf(p(1).id()).isPresent(), "and still so while the execution is shown: nobody learns by it that the game is over");
		controller.tick();
		for (int i = 1; i <= 5; i++) {
			assertEquals(Optional.empty(), voice.groupOf(p(i).id()), "back in the square, they all hear each other: Player" + i);
		}
	}

	@Test
	void aGroupJoinedDuringTheEndingIsKeptAsWhoWonIsShown() {
		controller.next(host); // day 1
		controller.handleAction(host, new Action.DeclareWinner("evil", null));
		UUID own = UUID.randomUUID();
		voice.groupOf.put(p(1).id(), own);
		controller.handleAction(host, new Action.ShowResult());
		for (int i = 0; i < 200; i++) {
			controller.tick();
		}
		assertEquals(Optional.of(own), voice.groupOf(p(1).id()));
	}

	/** Whatever brings everyone back to their seats by day takes them out of their voice groups, each time. */
	@Test
	void everyNominationTheClockAndASeatPlacedAnewBringEveryoneOutOfTheirGroups() {
		controller.next(host); // day 1
		controller.nominate(host, chat.seat("Player1"), chat.seat("Player2"));
		controller.handleAction(host, new Action.CloseVote());
		voice.groupOf.put(p(1).id(), UUID.randomUUID());
		controller.nominate(host, chat.seat("Player3"), chat.seat("Player4"));
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "a second nomination");
		voice.groupOf.put(p(1).id(), UUID.randomUUID());
		controller.startClock(host);
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "the clock");
		voice.groupOf.put(p(1).id(), UUID.randomUUID());
		controller.handleAction(host, new Action.SetTownSpot("seat", 2, true));
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "a seat back on the circle");
	}

	@Test
	void whoeverFollowsAPlayerGoesWithThemFromGroupToGroup() {
		everyoneHome();
		controller.follow(host, 2);
		assertEquals(voice.groupOf(p(2).id()), voice.groupOf(host.id()), "into the group they're in now");

		// Player2 joins another group through the voice chat's own screen.
		UUID other = UUID.randomUUID();
		voice.joinGroup(p(2).id(), other);
		controller.voiceGroupChanged(p(2).id(), other);
		assertEquals(Optional.of(other), voice.groupOf(host.id()));

		controller.voiceGroupChanged(p(2).id(), null);
		assertEquals(Optional.empty(), voice.groupOf(host.id()), "and out of it when they leave");

		voice.joinGroup(p(2).id(), other);
		controller.voiceGroupChanged(p(2).id(), other);
		controller.follow(host, 2);
		assertEquals(Optional.empty(), voice.groupOf(host.id()), "stopping following leaves their group");
	}

	@Test
	void someoneWatchingWhoTakesASeatIsOutOfTheGroupFollowingPutThemIn() {
		Actor watcher = new Actor(UUID.randomUUID(), "Watcher", false);
		voice.connected.add(watcher.id());
		// Player2 talks with someone in a group of voice chat's own, and the watcher follows them into it.
		UUID other = UUID.randomUUID();
		voice.joinGroup(p(2).id(), other);
		controller.voiceGroupChanged(p(2).id(), other);
		controller.follow(watcher, 2);
		assertEquals(Optional.of(other), voice.groupOf(watcher.id()));

		controller.handleAction(host, new Action.VacateSeat(4));
		controller.claimSeat(watcher, 4);
		assertEquals(Optional.empty(), voice.groupOf(watcher.id()), "a player doesn't hear what another says privately");
		UUID another = UUID.randomUUID();
		voice.joinGroup(p(2).id(), another);
		controller.voiceGroupChanged(p(2).id(), another);
		assertEquals(Optional.empty(), voice.groupOf(watcher.id()), "nor goes with them any more");
	}

	@Test
	void whoeverIsTakenOutOfTheirSeatIsOutOfItsHomeAndWhoeverTakesItIsIn() {
		everyoneHome();
		controller.handleAction(host, new Action.VacateSeat(4));
		assertEquals(Optional.empty(), voice.groupOf(p(4).id()), "out of the game, out of its homes");
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		voice.connected.add(newcomer.id());
		controller.claimSeat(newcomer, 4);
		assertEquals("Seat 4's home (Newcomer)", voice.groupName(newcomer.id()), "everyone is at home, and so are they, in theirs");
	}

	@Test
	void theGameEndingRemovesClocktowersGroups() {
		everyoneHome();
		controller.endGame(host);
		assertTrue(voice.removed);
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
	}

	@Test
	void dayBreakingAndNominationsBringEveryoneOutOfTheirGroups() {
		everyoneHome(); // the first night
		assertTrue(voice.groupOf(p(1).id()).isPresent());
		controller.next(host); // day
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()), "by day a home is only a house: nobody is private in it");

		// Sent home by day, they are in no group until night falls.
		controller.handleAction(host, new Action.EveryoneHome());
		assertEquals(Optional.empty(), voice.groupOf(p(1).id()));
		assertTrue(chat.received(host.id(), "It is day: homes become private voice groups when night falls."));

		// Whatever group someone is in by day (one of voice chat's own, say), nominations bring them back to the square.
		voice.join(p(2).id(), "their own", "A chat of their own");
		controller.startNominations(host);
		assertEquals(Optional.empty(), voice.groupOf(p(2).id()), "seated for nominations, they hear each other again");
	}

	@Test
	void withoutVoiceChatTheButtonsSaySo() {
		assertTrue(chat.lastState(host.id()).voice());
		controller.attachVoice(VoiceGroups.NONE);
		assertFalse(chat.lastState(host.id()).voice(), "the grimoire hides the voice buttons");
		controller.handleAction(host, new Action.JoinVoiceGroup(2));
		assertEquals("Simple Voice Chat isn't running on this server.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
	}
}
