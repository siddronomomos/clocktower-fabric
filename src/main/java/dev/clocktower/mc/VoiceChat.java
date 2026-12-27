package dev.clocktower.mc;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.JoinGroupEvent;
import de.maxhenkel.voicechat.api.events.LeaveGroupEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Controller;
import dev.clocktower.server.VoiceGroups;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Clocktower's plugin for Simple Voice Chat (the {@code "voicechat"} entrypoint in fabric.mod.json). Simple Voice
 * Chat creates it only when it is installed, so the mod works without voice chat and never loads this class then.
 *
 * <p>It gives the controller {@link VoiceGroups} backed by voice chat groups, and tells it when a player joins or
 * leaves a group (so whoever follows them goes too). On each player's own computer it also notes whose voice is
 * heard, so the mod can show who is talking ({@link Talking}). See docs/VOICECHAT.md.
 */
public final class VoiceChat implements VoicechatPlugin, VoiceGroups {
	private volatile VoicechatServerApi api;
	/** Clocktower's own groups, by key ("home:3"): the group's id. */
	private final Map<String, UUID> ownGroups = new HashMap<>();

	@Override
	public String getPluginId() {
		return ClocktowerMod.MOD_ID;
	}

	@Override
	public void registerEvents(EventRegistration events) {
		events.registerEvent(VoicechatServerStartedEvent.class, e -> {
			api = e.getVoicechat();
			// Told straight away, not through the server's queue: voice chat starts a moment before Minecraft says the
			// server has started, and until then the mod has no server to queue anything on (it would be dropped, and
			// voice chat never connected).
			ClocktowerServer.useVoice(this);
			ClocktowerMod.LOGGER.info("Clocktower: Simple Voice Chat found; homes get their own voice groups.");
		});
		events.registerEvent(VoicechatServerStoppedEvent.class, e -> {
			api = null;
			ownGroups.clear();
		});
		events.registerEvent(JoinGroupEvent.class, e -> changed(e.getConnection(), e.getGroup()));
		events.registerEvent(LeaveGroupEvent.class, e -> changed(e.getConnection(), null));
		// On a player's own computer: every voice that is played there, and their own microphone. The mod shows who is
		// talking from these (see Talking). A voice comes as one of three kinds: from where its speaker stands, from a
		// place, or from nowhere (a group's).
		events.registerEvent(ClientReceiveSoundEvent.EntitySound.class, VoiceChat::heard);
		events.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, VoiceChat::heard);
		events.registerEvent(ClientReceiveSoundEvent.StaticSound.class, VoiceChat::heard);
		events.registerEvent(ClientSoundEvent.class, e -> {
			if (e.getRawAudio() != null && e.getRawAudio().length > 0) {
				Talking.heardSelf();
			}
		});
	}

	/** A piece of someone's voice is played on this computer (the last piece of a stretch of talking is empty). */
	private static void heard(ClientReceiveSoundEvent event) {
		if (event.getRawAudio() != null && event.getRawAudio().length > 0) {
			Talking.heard(event.getId());
		}
	}

	/** A player joined a group (or left: {@code group} null). The controller is told on the server thread. */
	private static void changed(VoicechatConnection connection, Group group) {
		if (connection == null || connection.getPlayer() == null) {
			return;
		}
		UUID player = connection.getPlayer().getUuid();
		UUID id = group == null ? null : group.getId();
		ClocktowerServer.onServerThread(() -> {
			Controller controller = ClocktowerServer.controller();
			if (controller != null) {
				controller.voiceGroupChanged(player, id);
			}
		});
	}

	// ------------------------------------------------------------ VoiceGroups

	@Override
	public boolean available() {
		return api != null;
	}

	private VoicechatConnection connection(UUID player) {
		VoicechatServerApi current = api;
		if (current == null) {
			return null;
		}
		VoicechatConnection connection = current.getConnectionOf(player);
		return connection != null && connection.isInstalled() ? connection : null;
	}

	@Override
	public boolean uses(UUID player) {
		return connection(player) != null;
	}

	@Override
	public boolean join(UUID player, String key, String name) {
		VoicechatConnection connection = connection(player);
		if (connection == null) {
			return false;
		}
		UUID id = ownGroups.get(key);
		Group group = id == null ? null : api.getGroup(id);
		if (group == null) {
			// Isolated: its members hear only each other. Hidden, with a password nobody knows: only the
			// Storyteller's buttons put people in it. Not persistent: it goes when it's empty.
			group = api.groupBuilder()
				.setName(name)
				.setPassword(UUID.randomUUID().toString())
				.setType(Group.Type.ISOLATED)
				.setHidden(true)
				.setPersistent(false)
				.build();
			ownGroups.put(key, group.getId());
		}
		connection.setGroup(group);
		return true;
	}

	@Override
	public boolean joinGroup(UUID player, UUID groupId) {
		VoicechatConnection connection = connection(player);
		Group group = connection == null ? null : api.getGroup(groupId);
		if (group == null) {
			return false;
		}
		connection.setGroup(group);
		return true;
	}

	@Override
	public void leave(UUID player) {
		VoicechatConnection connection = connection(player);
		if (connection != null && connection.isInGroup()) {
			connection.setGroup(null);
		}
	}

	@Override
	public Optional<UUID> groupOf(UUID player) {
		VoicechatConnection connection = connection(player);
		Group group = connection == null ? null : connection.getGroup();
		return group == null ? Optional.empty() : Optional.of(group.getId());
	}

	@Override
	public void removeOwnGroups() {
		VoicechatServerApi current = api;
		if (current != null) {
			ownGroups.values().forEach(current::removeGroup);
		}
		ownGroups.clear();
	}
}
