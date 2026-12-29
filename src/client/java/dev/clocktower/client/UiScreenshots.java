package dev.clocktower.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.action.NumberSetting;
import dev.clocktower.mc.Talking;
import dev.clocktower.server.IconPack;
import dev.clocktower.snapshot.Snapshot;

/**
 * Development only: when Minecraft is started with {@code -Dclocktower.uitest=<folder>}
 * (the {@code runUiScreenshots} Gradle task), opens the grimoire with each sample state
 * in that folder at a few window sizes, saves a screenshot of each, and quits. A sample whose
 * file name contains "-selected" is shown with the third seat selected, and one with "-picker"
 * shows the character picker ("-picker-travellers" its Travellers tab, "-picker-fabled" the picker of the Fabled and
 * the Loric, "-picker-loric" its Loric tab), "-tokens" the reminder token picker, "-settings" the settings screen
 * ("-refused": after a Save it refused), "-menu" the right-click menu of the third seat, "-nightcard" the message to the
 * player being woken ("-begun": with what they or their side are told in it; "-many": to four players), "-mycards" a
 * player's own night cards, "-showngrimoire" the Grimoire a player was sent, "-copy" the one being made for them
 * ("-folded": with its panel away), "-choose" the table to pick a player in ("-several": more than one), "-ping" the list
 * the ping item opens, and "-closed" the grimoire with its drawer folded away.
 * The sample states are written by the tests whose names end in {@code UiSamples}. Never active otherwise.
 */
final class UiScreenshots {
	/** The last is the least there is: Minecraft makes no window's screen smaller. */
	private static final int[][] SIZES = {{1280, 720, 2}, {1280, 720, 3}, {854, 480, 2}, {640, 480, 2}};
	private static final int SETTLE_TICKS = 25;

	private final List<Path> samples;
	private int step = -1;
	private int wait = 100;
	private boolean shot;
	/** Whoever the sample being shown has talking. */
	private final List<UUID> talking = new ArrayList<>();

	private final Path iconFolder;

	private UiScreenshots(List<Path> samples, Path iconFolder) {
		this.samples = samples;
		this.iconFolder = iconFolder;
	}

	static void registerIfRequested() {
		String folder = System.getProperty("clocktower.uitest");
		if (folder == null || folder.isBlank()) {
			return;
		}
		List<Path> samples = new ArrayList<>();
		try (Stream<Path> files = Files.list(Path.of(folder))) {
			// -Dclocktower.uitest.only=town,reveal takes only the samples whose names have one of those in them.
			List<String> only = Stream.of(System.getProperty("clocktower.uitest.only", "").split(",")).map(String::strip)
				.filter(word -> !word.isEmpty()).toList();
			files.filter(p -> p.toString().endsWith(".json"))
				.filter(p -> only.isEmpty() || only.stream().anyMatch(p.getFileName().toString()::contains))
				.sorted().forEach(samples::add);
		} catch (IOException e) {
			ClocktowerMod.LOGGER.error("Clocktower UI screenshots: can't read {}", folder, e);
			return;
		}
		// A folder of extra icons, if one is given, so the screenshots show them.
		String icons = System.getProperty("clocktower.uitest.icons");
		UiScreenshots run = new UiScreenshots(samples, icons == null || icons.isBlank() ? null : Path.of(icons));
		ClientTickEvents.END_CLIENT_TICK.register(run::tick);
	}

	private void tick(Minecraft client) {
		if (step == -1 && !(client.gui.screen() instanceof TitleScreen)) {
			return;
		}
		// Whoever a "-talking" sample has talking is heard again every tick, until its picture is taken.
		talking.forEach(Talking::heard);
		if (wait-- > 0) {
			return;
		}
		if (step >= 0 && !shot) {
			Screenshot.grab(client, false);
			shot = true;
			wait = 5;
			return;
		}
		if (step == -1 && iconFolder != null) {
			Icons.receive(IconPack.pack(IconPack.load(iconFolder, new ArrayList<>())));
		}
		step++;
		int total = samples.size() * SIZES.length;
		if (step >= total) {
			client.stop();
			return;
		}
		Path sample = samples.get(step / SIZES.length);
		int[] size = SIZES[step % SIZES.length];
		try {
			ClientState.update(Files.readString(sample, StandardCharsets.UTF_8));
		} catch (IOException e) {
			ClocktowerMod.LOGGER.error("Clocktower UI screenshots: can't read {}", sample, e);
		}
		ClientState.log("public", "Notch nominates TheOneAndOnly.");
		ClientState.log("warning", "Notch has already nominated today.");
		ClientState.log("storyteller", "A rather long Storyteller note that should be shortened instead of covering the circle.");
		client.getWindow().setWindowed(size[0], size[1]);
		client.getWindow().setGuiScale(size[2]);
		client.options.guiScale().set(size[2]);
		client.resizeGui();
		String file = sample.getFileName().toString();
		talking.clear();
		if (file.contains("-talking")) {
			// The Storyteller, and the players in the second and fifth seats.
			List<? extends Snapshot.Seat> seats = ClientState.state().seats();
			Stream.of(ClientState.state().storytellerId(), seats.size() > 1 ? seats.get(1).uuid() : null,
				seats.size() > 4 ? seats.get(4).uuid() : null).map(ClientState::uuid).filter(Objects::nonNull).forEach(talking::add);
		}
		EdgeTabs.Open tabs = EdgeTabs.Open.OWN;
		tabs.openRight(EdgeTabs.INFO);
		StorytellerScreen.setSeatsMode(file.contains("-seatsmode"));
		Screen screen = GrimoireScreen.forRole();
		if (screen instanceof GrimoireScreen grimoire && sample.getFileName().toString().contains("-selected")) {
			grimoire.selectedSeat = 3; // shows the buttons for a selected player
		}
		client.setScreenAndShow(screen);
		// The edge tabs: "-text", "-npcs", "-bluffs" on the left; "-scriptsheet", "-firstnight", "-othernights" (with
		// "wide" for what to do at each step) on the right.
		tabs.openLeft(file.contains("-text") ? "text" : file.contains("-npcs") ? "npcs" : file.contains("-bluffs") ? "bluffs" : "");
		if (file.contains("-closed")) {
			tabs.closeRight();
		}
		if (file.contains("-scriptsheet")) {
			tabs.openRight("characters");
		} else if (file.contains("-firstnight")) {
			tabs.openNight("first", file.contains("-firstnightwide"));
		} else if (file.contains("-othernights")) {
			tabs.openNight("other", file.contains("-othernightswide"));
		}
		if (screen instanceof GrimoireScreen grimoire) {
			grimoire.relayout();
		}
		if (file.contains("-cog") && screen instanceof GrimoireScreen grimoire) {
			grimoire.openCogMenu();
		}
		if (file.contains("-shortmenu") && screen instanceof StorytellerScreen storyteller) {
			storyteller.pickUp(3);
		}
		if (file.contains("-town")) {
			client.setScreenAndShow(new TownScreen(screen));
		} else if (file.contains("-showngrimoire")) {
			ClientState.state().nightMessages().stream().filter(message -> message.grimoire() != null).findFirst()
				.ifPresent(message -> client.setScreenAndShow(SentGrimoireScreen.toMe(screen, message, false)));
		} else if (file.contains("-copy")) {
			GrimoireEditScreen copy = GrimoireEditScreen.toShow(screen, wokenSeat());
			client.setScreenAndShow(copy);
			if (file.contains("-folded")) {
				copy.tabs.closeRight();
				copy.relayout();
			}
		} else if (file.contains("-choose") && !file.contains("-choosetwo")) {
			client.setScreenAndShow(file.contains("-several") ? ChoosePlayerScreen.several(screen, () -> true, List.of(2, 5), picked -> { })
				: ChoosePlayerScreen.one(screen, () -> true, picked -> { }));
		} else if (file.contains("-choosetwo")) {
			client.setScreenAndShow(ChoosePlayerScreen.two(screen, () -> true, List.of(((Snapshot.Storyteller) ClientState.state()).theDemon()), picked -> { }));
		} else if (file.contains("-charpick")) {
			client.setScreenAndShow(new CharactersScreen(screen));
		} else if (file.contains("-edition")) {
			client.setScreenAndShow(new EditionScreen(screen));
		}
		if (file.contains("-menu") && screen instanceof GrimoireScreen grimoire) {
			grimoire.openSeatMenu(3);
		}
		if (file.contains("-nightcard") && screen instanceof StorytellerScreen storyteller) {
			openMessage(client, storyteller, file);
		} else if (file.contains("-mycards")) {
			client.setScreenAndShow(new NightCardsScreen(screen));
		} else if (file.contains("-ping")) {
			PingScreen.open(client);
		} else if (sample.getFileName().toString().contains("-settings")) {
			SettingsScreen.open(screen);
			if (file.contains("-refused") && client.gui.screen() instanceof SettingsScreen settings) {
				settings.type(NumberSetting.MOVE_SECONDS, "1.5s");
				settings.type(NumberSetting.PAUSE_SECONDS, "99");
				settings.type(NumberSetting.COUNTDOWN_SECONDS, "5");
				settings.type(NumberSetting.RADIUS, "80");
				settings.save();
			}
		} else if (sample.getFileName().toString().contains("-tokens") && screen instanceof StorytellerScreen storyteller) {
			storyteller.pickToken(3);
		} else if (sample.getFileName().toString().contains("-tokens") && screen instanceof PlayerScreen player) {
			player.pickToken(3);
		} else if (file.contains("-picker") && screen instanceof StorytellerScreen storyteller) {
			// The pickers as the Storyteller opens them: a seat's character, or a Fabled or Loric to add.
			if (file.contains("-fabled") || file.contains("-loric")) {
				storyteller.pickFabled();
			} else {
				storyteller.pickCharacter("Character for Papa", id -> { });
			}
			if (client.gui.screen() instanceof PickerScreen picker) {
				picker.openTab(file.contains("-travellers") ? PickerScreen.TRAVELLERS : file.contains("-loric") ? PickerScreen.LORIC : picker.tab());
			}
		}
		ClocktowerMod.LOGGER.info("Clocktower UI screenshot {}: {} at {}x{} scale {}", step, sample.getFileName(),
			size[0], size[1], size[2]);
		shot = false;
		wait = SETTLE_TICKS;
	}

	/** The player the night helper is on, else whoever has an answer waiting, else the third seat's. */
	private static int wokenSeat() {
		return ClientState.state().nightSheet().stream().filter(step -> step.current() && step.seat() >= 0).map(Snapshot.SheetStep::seat).findFirst()
			.or(() -> ClientState.state().pendingInfo().stream().map(Snapshot.PendingInfo::seat).findFirst()).orElse(3);
	}

	/**
	 * The message to the player the night helper is on; with "-exchange", to the player the most has gone back and forth
	 * with tonight; "-begun" with what is told at Minion or Demon info in it; "-many" to four players.
	 */
	private static void openMessage(Minecraft client, StorytellerScreen storyteller, String file) {
		Snapshot state = ClientState.state();
		if (file.contains("-begun")) {
			client.setScreenAndShow(new MessageScreen(storyteller, state.evilInfo().demons().seats(), state.evilInfo().demons().cards()));
		} else if (file.contains("-many")) {
			client.setScreenAndShow(new MessageScreen(storyteller, state.seats().stream().limit(4).map(Snapshot.Seat::id).toList(), List.of()));
		} else if (file.contains("-exchange")) {
			state.seats().stream().max(Comparator.comparingInt(seat -> seat.exchange().size())).ifPresent(seat -> storyteller.openMessage(seat.id()));
		} else {
			storyteller.openMessage(wokenSeat());
		}
	}
}
