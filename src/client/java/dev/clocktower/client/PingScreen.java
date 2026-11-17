package dev.clocktower.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** The list the ping item opens: the other players, and the Storyteller. The one picked is told you want to talk. */
final class PingScreen {
	private static final String STORYTELLER = "storyteller";

	private PingScreen() {
	}

	static void open(Minecraft client) {
		int own = ClientState.integer(ClientState.state(), "seatId", -1);
		List<PickerScreen.Option> options = new ArrayList<>();
		for (var seat : ClientState.objects(ClientState.state(), "seats")) {
			int id = ClientState.integer(seat, "id", -1);
			if (id != own) {
				options.add(new PickerScreen.Option(String.valueOf(id), ClientState.str(seat, "name", "?"), "Tells them you want to talk to them"));
			}
		}
		options.add(new PickerScreen.Option(STORYTELLER, "The Storyteller", "Tells the Storyteller you want to talk to them"));
		client.setScreenAndShow(new PickerScreen(null, "Who do you want to talk to?", options, picked -> {
			if (picked.id().equals(STORYTELLER)) {
				ClientState.act("ping", "storyteller", true);
			} else {
				ClientState.act("ping", "seat", Integer.parseInt(picked.id()));
			}
		}));
	}
}
