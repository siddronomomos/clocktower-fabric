# Voice chat (Simple Voice Chat)

Clocktower works with [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) when it is installed on the
server (and by the players who want to talk). It's optional: without it, nothing changes.

With it, places in the town are **private**: whoever is inside one talks only with the others inside it.

## Doors

A place is entered through its **door**. Walk in through the door and you are in that place's private voice group;
walk back out and you are in the open again. A house is taken to have no other way in or out.

| | A home's door | A public place's door (a graveyard, a church...) |
|---|---|---|
| **At night** | Walking in puts you in "Seat *N*'s home"; walking out takes you out | Nothing: public places are for the day |
| **By day** | Nothing: you can walk in, but a home is only a house by day | Walking in puts you in "*Graveyard*"; walking out takes you out |

- **Anyone** who walks into a home at night is in its group: its owner, a visitor, the Storyteller. So a visit at night
  is two players walking into the same house.
- When **night falls**, whoever is already inside a home is put in its group, and whoever is inside a public place is
  taken out of that one. When **day breaks**, the other way round. Nobody has to walk out and back in.
- A short line over your hotbar says when you walk into a private place ("Seat 3's home (Papa): only those inside hear you")
  and when you are out of it ("You are back in the open").
- Before the game starts and after it ends, doors do nothing.

**A home belongs to a seat**, by the seat's number, not to a player: seat 3's home is the home of whoever sits in
seat 3. Move a player to another seat (or substitute them) and they have that seat's home. Each seat's home has **two
positions**, set apart from each other:

- its **home spot**: where the player is sent by *Everyone home*, looking the way the Storyteller looked when
  setting it, and where the Storyteller lands when they *Teleport to* a player who is at home (beside the player,
  facing them, if the player is standing on it);
- its **door**: the doorway people walk through.

## Setting them

In the Storyteller's grimoire, the **Town** screen (key **3**, the setup bar, or the cog) has them all: a row for
each seat with its **Home spot** and its **Door**, and the **places** under them. Setting a spot closes the screen,
so laying a town out is: walk to the spot, **G**, **3**, click, walk on.

| In the Town screen | How |
|---|---|
| **Home spot** of a seat | Stand where its player should be sent, **looking the way they should look** when they arrive (into the room, at the door) |
| **Door** of a seat | Stand in its home's doorway and **look into the house** |
| the **×** beside a spot | Clears it |
| **Add place here…** | Stand in the place's doorway, look in, and give it a name |
| **Door here** (a place) | Moves its door to where you stand, looking in |
| **Remove** (a place) | |
| **Show the doors** | For ten seconds every door is marked in the world: its name over the doorway, and "inside" on the side that is in |

The INFO panel of a selected player says whether their home and door are set, and what they are inside right now.
The Storyteller's grimoire also marks it on the circle, as people walk in and out: a small grey house on the picture
of a player who is at home at night, a gold one with the host's face on a player who is in someone else's home, and
by day a gold one with the place's first letter on a player who is in a public place. Hovering the seat says where.
Only the Storyteller sees these.

**They are kept with the world**, in its save folder (`clocktower-town.json`), not with the Storyteller: set them once,
and every Storyteller who runs a game in that world has the same town. You can also write the file by hand (then
*Reload config files*, or `/clocktower reload`):

```json
"circle": {
  "homes": [{"x": 40.5, "y": 70, "z": 12.5, "yaw": 180}],
  "doors": [{"x": 40.5, "y": 70, "z": 9.5, "inside": "south", "width": 1}, null]
},
"places": [
  {"name": "Graveyard", "door": {"x": -12.5, "y": 64, "z": 30.5, "inside": "east", "width": 2}}
]
```

- `homes` and `doors` are by seat: the first is seat 1's. `null` (or leaving it out) means that seat has none.
- A home's `yaw` is the way its player looks when they arrive, in degrees as Minecraft's F3 screen gives them (0 is
  south, 90 west, 180 or -180 north, 270 or -90 east). It can be left out: then the player goes on looking the way
  they were (as every home did before the mod kept this).
- A door is the middle of the doorway's floor (`x`, `y`, `z`), the side the house is on (`inside`: `north`, `east`,
  `south` or `west`) and how many blocks wide the doorway is (`width`, 1 to 5). Set in-game it is measured: as wide as
  the gap you stand in, wall to wall, so a double door is 2 wide with `x` or `z` between its two blocks.
- Up to 20 places, each with a name of its own (up to 24 letters).

## The Storyteller's buttons

| Button | What happens |
|---|---|
| *Everyone home* (cog) | Each player is sent to the home spot of the seat they sit in, looking the way that spot keeps, and counts as inside their home: at night, alone in its group. Sent home by day, they are in no group until night falls. A player with no home spot stays where they stand but is at home all the same |
| *Recall to the town square*, *Seats on circle*, nominations opening, each nomination, the voting clock, players pointing by day, an explosion or a death they pointed for, and the end of the game as it begins in the square | Everyone is seated again; nobody is inside anything; everyone (players, the Storyteller, people following) is out of their group |
| *Teleport to them* (a player's menu, **[TP]** in the chat) | A player who is at home: you land on their home spot (beside them, facing them, if they stand on it), inside their home and in its group. Anyone else: you land beside them, looking at them (in front of their seat if they sit in the circle), inside whatever they are inside |
| *Join their voice group* (a player's menu) | You join the group that player is in, without walking there |
| *Let someone into their group…* (a player's menu) | Puts another player into that player's group, without their walking there |
| *Leave my voice group* (cog) | You leave the group you are in |
| *Follow* (middle-click, or the menu) | Whoever follows a player goes into every group that player joins, and leaves it with them. People watching can follow from the lobby too; one who takes a seat stops following, and is out of that group |
| Someone joins a game under way (a substitute, a Traveller, an empty seat taken) | Taken where the others are: their seat, or its home if everyone is at home (at night, in its group) |
| Someone leaves it (their seat emptied or given to a substitute, a Traveller who leaves) | They are inside nothing, and out of the group a door put them in |
| The game is closed | Clocktower's groups are removed |

A group you put someone in by hand (*Join*, *Let someone into*) is left alone by the doors: it lasts until you take
them out, or the town square.

## Who is talking

With Simple Voice Chat, the mod shows who is talking, the way the app does:

| Where | What you see |
|---|---|
| **In the grimoire** | An **orange ring** round the talker's picture, and their name in orange. The Storyteller's picture, in the top left corner, is ringed the same way; so is your own while you talk |
| **In the world** | A ring of **orange glints** over the talker's head. It glows, so it shows at night too |
| **At the left edge of the screen** | The **face and name** of everyone else who is talking, each in an orange ring. It is there only while someone talks. That is how you see someone behind you talk, or someone watching a show with you (a spectator has no head) |

It shows the voices **you** hear, and no others: someone talking in their home at night, out of your earshot, shows
nothing on your screen, so nothing is given away. A ring fades a quarter of a second after its talker stops. It needs
the mod on your own computer (it is your own voice chat that says whose voice it is playing), and nothing of it is
drawn while the game's interface is hidden (F1).

## What to know

- Clocktower's groups are **isolated** (their members hear only each other, not the players standing near them),
  **hidden** from voice chat's group list, and have a random password, so only doors and the Storyteller's buttons
  put people in them.
- **Teleports.** Sent somewhere by the mod (home, the town square, a show), a player is where the mod says. Any
  other jump of more than six blocks (a command, another mod, respawning) takes them out of whatever they were
  inside: walk in again.
- **Leaving another way.** Someone who is inside a place and gets out without its door is out of it all the same: a
  spectator who flies out through a wall or the roof (the moment their head is in the wall), and anyone more than 32
  blocks from the door. Going *in* through a wall isn't noticed: use the door, or *Teleport to them*.
- **Other dimensions:** doors are in the circle's dimension.
- Players can still make their own groups from voice chat's screen during the day; *Recall to the town square* takes them out of
  those too.
- Without Simple Voice Chat on the server, doors and places can still be set, and the grimoire still shows who is
  inside what, but nothing is said or heard differently.

## For server owners

- Put `voicechat-fabric-<version>.jar` in the server's `mods` folder, next to Clocktower, and open its UDP port (see
  Simple Voice Chat's own instructions). Players install it on their clients to talk.
- Clocktower finds it by itself; the server log says "Simple Voice Chat found; homes get their own voice groups."
- Players without voice chat stay where they are in voice terms; the Storyteller is told who isn't using it.
- While a show plays (an execution, an explosion, a death in the night, a revival, the end of the game) **everyone** in
  the circle watches it in spectator mode. With Simple Voice Chat's own default (`spectator_interaction=false` in
  `voicechat-server.properties`), spectators are heard only by other spectators: everyone watching still hears each
  other, but a Storyteller or visitor who isn't a spectator doesn't hear them until the show ends. Set it to `true` if
  they should be.

## For developers

- The game logic is in `server/Town` (who is inside what, and their group) and `server/Doors` (whether a step went
  through a doorway), behind `server/VoiceGroups`, and is tested with a fake (`DoorsTest`, `TownTest`, `VoiceTest`). The
  Simple Voice Chat code is only in `mc/VoiceChat`, the `"voicechat"` entrypoint in `fabric.mod.json`; voice chat
  loads it, so the class is never touched without voice chat.
- The API (`de.maxhenkel.voicechat:voicechat-api`) is compile-only, from `maven.maxhenkel.de`.
- Every world check walks the player out of their home's door and in again with the walking key held down, and
  expects the game to have them outside, then inside. `gradlew runWorldCheckVoice` plays it with voice chat running
  and expects the home's group to follow. Put `voicechat-fabric-<version>.jar` in `run/worldcheck-voice/mods` first.
