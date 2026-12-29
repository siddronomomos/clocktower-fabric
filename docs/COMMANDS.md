# Commands

The game is run from the grimoire screens (press **G**, see [GRIMOIRE.md](GRIMOIRE.md)). Only a few chat commands
remain. Most are for players who don't have the Clocktower mod on their client.

| Command | Who | What it does |
|---|---|---|
| `/clocktower` | Everyone | Opens your grimoire. Without the client mod, it says what's going on instead |
| `/clocktower me` | Players | Your character and what the Storyteller has told you |
| `/clocktower circle` | Everyone | Who is in the circle, who is alive, and how many votes are needed |
| `/clocktower vote yes` / `no` | Players | Raises or lowers your hand in the current vote |
| `/clocktower point <seat>` / `none` | Players | Points at a player, or at nobody, while the Storyteller has players point at each other |
| `/clocktower eyes open` / `half` / `closed` | The Wraith | Opens, half opens or closes your eyes at night |
| `/clocktower watch` | Anyone outside the game | Starts or stops hearing the game's public announcements |
| `/clocktower hud` | Everyone | Hides or shows the timer at the top of the screen and the setup count (the **Y** key does the same) |
| `/clocktower hud night` | The Storyteller | Hides or shows the night row under the count (the **J** key) |
| `/clocktower reload` | Storytellers, the server console | Rereads `config/clocktower` (characters, scripts, night order, settings) |

The Storyteller needs the client mod: every Storyteller action is in the grimoire, not in chat.

## Permissions

| Node | Default | Allows |
|---|---|---|
| `clocktower:play` | Everyone | Using `/clocktower`, playing and watching |
| `clocktower:storyteller` | Operators (level 2) | Starting and running games, taking one over, reloading |

These work with any permission mod that supports the Fabric Permission API, and fall back to vanilla operator levels.
