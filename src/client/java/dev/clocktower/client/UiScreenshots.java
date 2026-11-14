package dev.clocktower.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Development only: when Minecraft is started with {@code -Dclocktower.uitest=<folder>}
 * (the {@code runUiScreenshots} Gradle task), opens the grimoire with each sample state
 * in that folder at a few window sizes, saves a screenshot of each, and quits. A sample whose
 * file name contains "-selected" is shown with the third seat selected.
 * The sample states are written by the {@code UiSamples} test. Never active otherwise.
 */
final class UiScreenshots {
	private static final int[][] SIZES = {{1280, 720, 2}, {1280, 720, 3}, {854, 480, 2}};
	private static final int SETTLE_TICKS = 25;

	private final List<Path> samples;
	private int step = -1;
	private int wait = 100;
	private boolean shot;

	private UiScreenshots(List<Path> samples) {
		this.samples = samples;
	}

	static void registerIfRequested() {
		String folder = System.getProperty("clocktower.uitest");
		if (folder == null || folder.isBlank()) {
			return;
		}
		List<Path> samples = new ArrayList<>();
		try (Stream<Path> files = Files.list(Path.of(folder))) {
			files.filter(p -> p.toString().endsWith(".json")).sorted().forEach(samples::add);
		} catch (IOException e) {
			dev.clocktower.ClocktowerMod.LOGGER.error("Clocktower UI screenshots: can't read {}", folder, e);
			return;
		}
		UiScreenshots run = new UiScreenshots(samples);
		ClientTickEvents.END_CLIENT_TICK.register(run::tick);
	}

	private void tick(Minecraft client) {
		if (step == -1 && !(client.gui.screen() instanceof TitleScreen)) {
			return;
		}
		if (wait-- > 0) {
			return;
		}
		if (step >= 0 && !shot) {
			Screenshot.grab(client, false);
			shot = true;
			wait = 5;
			return;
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
			dev.clocktower.ClocktowerMod.LOGGER.error("Clocktower UI screenshots: can't read {}", sample, e);
		}
		ClientState.log("public", "Notch nominates TheOneAndOnly.");
		ClientState.log("warning", "Notch has already nominated today.");
		ClientState.log("storyteller", "A rather long Storyteller note that should be shortened instead of covering the circle.");
		client.getWindow().setWindowed(size[0], size[1]);
		client.getWindow().setGuiScale(size[2]);
		client.options.guiScale().set(size[2]);
		client.resizeGui();
		net.minecraft.client.gui.screens.Screen screen = GrimoireScreen.forRole();
		if (screen instanceof GrimoireScreen grimoire && sample.getFileName().toString().contains("-selected")) {
			grimoire.selectedSeat = 3; // shows the buttons for a selected player
		}
		client.setScreenAndShow(screen);
		dev.clocktower.ClocktowerMod.LOGGER.info("Clocktower UI screenshot {}: {} at {}x{} scale {}", step, sample.getFileName(),
			size[0], size[1], size[2]);
		shot = false;
		wait = SETTLE_TICKS;
	}
}
