package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** The list the ping item opens: the other players, and the Storyteller. The one picked is told you want to talk. */
final class PingScreen {
	private static final String STORYTELLER = "storyteller";

	private PingScreen() {
	}

	static void open(Minecraft client) {
		int own = ClientState.state().seatId();
		List<PickerScreen.Option> options = new ArrayList<>();
		for (Snapshot.Seat seat : ClientState.state().seats()) {
			int id = seat.id();
			if (id != own) {
				options.add(new PickerScreen.Option(String.valueOf(id), seat.name(), "Tells them you want to talk to them"));
			}
		}
		options.add(new PickerScreen.Option(STORYTELLER, "The Storyteller", "Tells the Storyteller you want to talk to them"));
		client.setScreenAndShow(new PickerScreen(null, "Who do you want to talk to?", options, picked -> {
			if (picked.id().equals(STORYTELLER)) {
				ClientState.send(new Action.Ping(null));
			} else {
				ClientState.send(new Action.Ping(Integer.parseInt(picked.id())));
			}
		}));
	}
}
