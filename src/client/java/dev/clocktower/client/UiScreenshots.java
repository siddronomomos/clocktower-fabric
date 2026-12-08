package dev.clocktower.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import com.google.gson.JsonObject;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.mc.Talking;
import dev.clocktower.server.IconPack;

/**
 * Development only: when Minecraft is started with {@code -Dclocktower.uitest=<folder>}
 * (the {@code runUiScreenshots} Gradle task), opens the grimoire with each sample state
 * in that folder at a few window sizes, saves a screenshot of each, and quits. A sample whose
 * file name contains "-selected" is shown with the third seat selected, and one with "-picker"
 * shows the character picker ("-picker-travellers" its Travellers tab, "-picker-fabled" the picker of the Fabled and
 * the Loric, "-picker-loric" its Loric tab), "-tokens" the reminder token picker, "-settings" the settings screen,
 * "-menu" the right-click menu of the third seat, "-nightcard" the night card of the player being woken, "-mycards"
 * a player's own night cards, "-ping" the
 * list the ping item opens, and "-closed" the grimoire with its drawer folded away.
 * The sample states are written by the {@code UiSamples} test. Never active otherwise.
 */
final class UiScreenshots {
	private static final int[][] SIZES = {{1280, 720, 2}, {1280, 720, 3}, {854, 480, 2}};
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
			List<JsonObject> seats = ClientState.objects(ClientState.state(), "seats");
			for (String id : List.of(ClientState.str(ClientState.state(), "storytellerId", ""), seats.size() > 1 ? ClientState.str(seats.get(1), "uuid", "") : "",
				seats.size() > 4 ? ClientState.str(seats.get(4), "uuid", "") : "")) {
				try {
					talking.add(UUID.fromString(id));
				} catch (IllegalArgumentException e) {
					// Nobody real sits there.
				}
			}
		}
		GrimoireScreen.setDrawerOpen(!file.contains("-closed"));
		StorytellerScreen.setSeatsMode(file.contains("-seatsmode"));
		Screen screen = GrimoireScreen.forRole();
		if (screen instanceof GrimoireScreen grimoire && sample.getFileName().toString().contains("-selected")) {
			grimoire.selectedSeat = 3; // shows the buttons for a selected player
		}
		client.setScreenAndShow(screen);
		// The edge tabs: "-text", "-npcs", "-bluffs" on the left; "-scriptsheet", "-firstnight", "-othernights" (with
		// "wide" for what to do at each step) on the right.
		EdgeTabs.openLeft(file.contains("-text") ? "text" : file.contains("-npcs") ? "npcs" : file.contains("-bluffs") ? "bluffs" : "");
		if (file.contains("-closed")) {
			EdgeTabs.closeRight();
		}
		if (file.contains("-scriptsheet")) {
			EdgeTabs.openRight("characters");
		} else if (file.contains("-firstnight")) {
			EdgeTabs.openNight("first", file.contains("-firstnightwide"));
		} else if (file.contains("-othernights")) {
			EdgeTabs.openNight("other", file.contains("-othernightswide"));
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
			client.setScreenAndShow(new ShownGrimoireScreen(screen));
		} else if (file.contains("-charpick")) {
			client.setScreenAndShow(new CharactersScreen(screen));
		} else if (file.contains("-edition")) {
			client.setScreenAndShow(new EditionScreen(screen));
		}
		if (file.contains("-menu") && screen instanceof GrimoireScreen grimoire) {
			grimoire.openSeatMenu(3);
		}
		if (file.contains("-nightcard") && screen instanceof StorytellerScreen storyteller) {
			// The night card of the player the night helper is on (the Empath, in the sample); with "-exchange", of the
			// player the most cards have gone back and forth with tonight.
			List<JsonObject> waiting = ClientState.objects(ClientState.state(), "pendingInfo");
			int seat = waiting.isEmpty() ? 3 : ClientState.integer(waiting.getFirst(), "seat", 3);
			if (file.contains("-exchange")) {
				seat = ClientState.objects(ClientState.state(), "seats").stream()
					.max(Comparator.comparingInt(s -> ClientState.objects(s, "exchange").size()))
					.map(s -> ClientState.integer(s, "id", 3)).orElse(seat);
			}
			storyteller.openCard(seat);
		} else if (file.contains("-mycards")) {
			client.setScreenAndShow(NightCardScreen.forPlayer(screen));
		} else if (file.contains("-ping")) {
			PingScreen.open(client);
		} else if (sample.getFileName().toString().contains("-settings")) {
			SettingsScreen.open(screen);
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
}
