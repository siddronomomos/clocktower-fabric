# Playing and running a game

Everything happens in chat. Most Storyteller steps are **clickable**: the mod prints `[buttons]` and night-sheet lines
you can click instead of typing.

All commands start with `/clocktower`. Tab completion suggests players, characters and scripts.

## Players

| Command | What it does |
|---|---|
| `/clocktower` | What's going on, with buttons |
| `/clocktower me` | Your character, your ability and everything the Storyteller has told you |
| `/clocktower circle` | Everyone in the circle: alive or dead, ghost votes, Travellers |
| `/clocktower nominate <player>` | Nominate someone for execution (once per day, if you're alive) |
| `/clocktower exile <traveller>` | Call for a Traveller's exile (anyone, alive or dead) |
| `/clocktower vote yes` / `vote no` | Raise or lower your hand in the current vote (hands are public) |
| `/clocktower ability <players>` | Publicly use a day ability, e.g. a once-per-game shot |
| `/clocktower watch` | Not playing? Hear the public announcements |

Private information ("[Only you]", purple) is only ever sent to you, plus a copy to the Storyteller.

## Storyteller

The Storyteller commands are under `/clocktower st`. They need the `clocktower:storyteller` permission (op level 2 by
default), and only the game's own Storyteller can use them.

### Setting up

1. `/clocktower st new tb` starts a game on the *Trouble Brewing* script. `/clocktower st scripts` lists
   all scripts.
2. Add players with `/clocktower st add <player>`, or add everyone online with `/clocktower st addall`.
3. Deal characters:
   - `/clocktower st deal` deals random characters with the right numbers for the player count (including
     setup-changing characters). It also picks a believed Townsfolk for drunk characters and three Demon bluffs.
   - Or set things by hand:
     - `/clocktower st assign <player> <character>`
     - `/clocktower st believe <player> <character>`
     - `/clocktower st team <player> good|evil`
     - `/clocktower st bluffs <c1> <c2> <c3>`
   - `/clocktower st fabled <character>` adds a Fabled.
   - `/clocktower st traveller <player> <character> good|evil` adds a Traveller, before or during the game.
4. `/clocktower st grimoire` lets you check everything.
5. `/clocktower st start` begins night 1. Every player is privately told their character.

### At night

The night sheet appears automatically. Click a line to see that player's prompt, then enter their choice:

- `/clocktower st prompt <player>` shows what to ask them.
- `/clocktower st act <player> [chosen players…]` resolves it. Poison, protection and kills happen automatically.
  For information you get two buttons: **[Send "…"]** sends the true answer, and **[Send something else]** sends text
  you choose (for poisoned or drunk players, or anything else).
- `/clocktower st sendinfo <player>` sends the suggested information.
- `/clocktower st tell <player> <text>` sends any private message.
- `/clocktower st minioninfo` and `/clocktower st demoninfo` send the first-night evil info (7+ players).
- `/clocktower st next` moves to dawn. Deaths are announced then.

### By day

- Players nominate and vote themselves.
- `/clocktower st close` counts the vote; `/clocktower st cancel` abandons it.
- `/clocktower st next` ends the day: whoever is about to die is executed, and night falls.
- Other controls:
  - `kill`, `revive` and `execute <player> [survives]`
  - `token add <player> <label> [poisoned|drunk|protected]` and `token remove <id>`
  - `announce <text>`
  - `leave <traveller>`
  - `substitute <seat> <player>`

### Ending

- When a win condition is met you're asked privately. Click **[Confirm win]** or **[Dismiss]**
  (`/clocktower st win confirm|dismiss`).
- `/clocktower st win declare good|evil [reason]` ends the game at once.
- `/clocktower st end` closes the game. Everyone sees the full grimoire when a game ends.

### Other

- `/clocktower st reload` re-reads `config/clocktower` and lists any broken files. Running games keep what they had.
- `/clocktower st takeover` lets another host take over if the Storyteller has gone offline.

## If someone disconnects

- **A player:** the game carries on and their seat, character and votes are kept. When they rejoin, they're shown their
  character and all their private information again.
- **The Storyteller:** players are told, and the game waits. The Storyteller picks up where they left off when they
  rejoin, or another host can use `takeover`.
- **The server restarts:** a game in progress is **not** saved yet.
