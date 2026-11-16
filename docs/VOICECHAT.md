# Voice chat (Simple Voice Chat)

Clocktower works with [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) when it is installed on the
server (and by the players who want to talk). It's optional: without it, nothing changes.

With it, the Storyteller's buttons move people between **voice groups**:

| Button | What happens in voice chat |
|---|---|
| *Everyone home* | Each player goes into their own group, "*Name*'s home". Nobody hears anyone, as at night. |
| *Town square*, *Seat everyone*, and nominations opening | Everyone (players, the Storyteller, people following) leaves their group and talks normally again in the circle. |
| *Join their voice group* (a player's menu) | The Storyteller joins that player's group, to talk to them alone. |
| *Let someone into their group…* (a player's menu) | Puts another player into that player's group: a visit, two players talking at night. |
| *Leave my voice group* (drawer) | The Storyteller leaves the group they are in. |
| *Follow* (middle-click, or the menu) | Whoever follows a player goes into every group that player joins, and leaves it with them. People watching can follow from the lobby too. |
| The game ends | Clocktower's groups are removed. |

Clocktower's groups are **isolated** (their members hear only each other, not the players standing near them),
**hidden** from voice chat's group list, and have a random password, so only the Storyteller's buttons put people in
them. Nothing moves on its own: groups change only when the Storyteller presses a button, or when nominations open
and everyone sits down.

Players can still make their own groups from voice chat's screen during the day; *Town square* takes them out of
those too.

## For server owners

- Put `voicechat-fabric-<version>.jar` in the server's `mods` folder, next to Clocktower, and open its UDP port (see
  Simple Voice Chat's own instructions). Players install it on their clients to talk.
- Clocktower finds it by itself; the server log says "Simple Voice Chat found; homes get their own voice groups."
- Players without voice chat stay where they are in voice terms; the Storyteller is told who isn't using it.
- While a show plays about a player (their execution, death in the night or revival) they are in spectator mode for a
  few seconds. With Simple Voice Chat's own default (`spectator_interaction=false` in `voicechat-server.properties`),
  the players near them don't hear them until the show ends. Set it to `true` if the condemned should be heard.

## For developers

- The game logic is in `server/Controller` behind `server/VoiceGroups`, and is tested with a fake
  (`VoiceTest`). The Simple Voice Chat code is only in `mc/VoiceChat`, the `"voicechat"` entrypoint in
  `fabric.mod.json`; voice chat loads it, so the class is never touched without voice chat.
- The API (`de.maxhenkel.voicechat:voicechat-api`) is compile-only, from `maven.maxhenkel.de`.
- `gradlew runWorldCheckVoice` plays the world check with voice chat running. Put
  `voicechat-fabric-<version>.jar` in `run/worldcheck-voice/mods` first.
