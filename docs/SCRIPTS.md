# Scripts, role packs and night orders

Three kinds of JSON file control which characters a game uses and the order they wake in. All three are checked when
loaded. A broken file is refused as a whole and every problem in it is listed, so it can be fixed in one go.

| File | What it is | Where it lives on a server |
|---|---|---|
| **Role pack** | Full definitions of characters the server knows about | `config/clocktower/packs/*.json` |
| **Night order** | The default order characters wake in | `config/clocktower/night_order.json` |
| **Script** | The characters (and optional rules) for one game | `config/clocktower/scripts/*.json` |
| **Official data** | The published character list, jinxes and night sheet | In the mod; newer copies go in `config/clocktower/botc/` |

Files are read when the server starts and on `/clocktower reload` (or *Reload config files* in the grimoire). A
script's key is its file name without `.json`, keeping only letters and digits: `scripts/My-Town.json` has the key
`mytown`. Scripts are chosen in the grimoire with *Choose script…*. Files over 1 MB are skipped. Broken files are listed in the server log and in the reply to the reload; the other files still load.

## Scripts

A script is the JSON the script tool exports: a list where each entry is one of these.

```json
[
  { "id": "_meta", "name": "My Script", "author": "Sam",
    "firstNight": ["dusk", "minioninfo", "demoninfo", "empath", "dawn"],
    "otherNight": ["dusk", "empath", "dawn"],
    "bootlegger": ["An extra rule for this script."] },
  "empath",
  { "id": "chef" },
  { "id": "wayfarer", "name": "Wayfarer", "team": "traveller", "ability": "...",
    "otherNight": 12, "otherNightReminder": "...", "reminders": ["Visited"],
    "jinxes": [{ "id": "empath", "reason": "..." }] }
]
```

- **A plain id** (`"empath"`) or **an id object** (`{"id": "chef"}`) names a character from a loaded role
  pack. IDs ignore case, spaces, underscores and hyphens, so `Fortune_Teller` and `fortuneteller` match.
- **A full definition** (anything with `name`, `team` or `ability`) defines a custom character just for this script.
  If it reuses the id of a role pack character, the script's version replaces it for this script and you get a warning.
- **`_meta`** (optional, at most one):
  - `name` and `author`
  - `bootlegger`: the script's own rules. The Storyteller is shown them when the script is chosen and again when the
    game starts; telling the players is up to them.
  - `firstNight` / `otherNight`: a night order just for this script. If the lists leave out `dusk`, `dawn`,
    `minioninfo` or `demoninfo`, those are added (with a warning). A night the script doesn't list uses the server's
    night order.
  - `logo`, `background`, `almanac` and `hideTitle` are accepted and ignored.

### Character definition fields

| Field | Required | Meaning |
|---|---|---|
| `id` | yes | Unique id |
| `name` | yes | Display name |
| `team` | yes | `townsfolk`, `outsider`, `minion`, `demon`, `traveller` (or `traveler`), `fabled`, `loric` |
| `ability` | recommended | Ability text shown to the player (a warning if missing) |
| `firstNight`, `otherNight` | no | Fallback night-order number when the character isn't on the night order list; 0 = doesn't wake |
| `firstNightReminder`, `otherNightReminder` | no | Prompts for the Storyteller |
| `reminders`, `remindersGlobal` | no | Reminder token labels. The global ones can be placed also when the character isn't in play |
| `setup` | no | `true` if the character changes the setup |
| `jinxes` | no | `[{"id": "other", "reason": "..."}]` special rules with another character |
| `special` | no | What the character brings to the game's own tools (below) |
| `behaviour` | no | The ability the mod works out for the character, of those in [ABILITIES.md](ABILITIES.md). Without one, the Storyteller runs it by hand |
| `image`, `edition`, `flavor` | no | Accepted and ignored |

### Special features

`special` is a list, as in the official data: `[{"type": "signal", "name": "card", "value": "…", "time": "night"}]`.
The mod uses these:

| `type` | `name` | `value` | What it does |
|---|---|---|---|
| `signal` | `grimoire` | | The player can be shown the Grimoire |
| `signal` | `card` | the card's words | A card only this character is shown, in orange in the Storyteller's message |
| `signal` | `player` | the answer's words | An answer only this character has, in orange on the player's screen |
| `vote` | `multiplier` | a whole number | A vote for an execution counts this many times for whoever has one of its tokens beside them, while its ability works |
| `reminder` | `public` | | Everyone sees its tokens |
| `reveal` | `replace-character` | | The first of its `remindersGlobal` says that whoever it lies beside is truly this character (but not beside a Demon) |
| `selection` | `bag-disabled` | | It can be chosen for a game, but nobody is dealt it: one more Townsfolk is, or for a Demon one more Minion |
| `selection` | `bag-duplicate` | | It can be in a game more than once |
| `selection` | `good-duplicate`, `evil-duplicate` | | With it in the game, any good or any evil character can be there more than once |
| `ability` | `ghost-votes` | | The Storyteller can give every spent ghost vote back at once |
| `ability` | `pointing` | | The Storyteller can have everyone point at a player (with `"global": "minion"` only the Minions). What comes of it is suggested for the Boomdandy, the Fiddler and Lil' Monsta; for any other character it is the Storyteller's to say |
| `vote` | `hidden` | | Votes for an execution are secret while its ability works |
| `player` | `open-eyes` | | The player may open their eyes at night, and see what the others are shown |

For `signal`, `ability` and `player`, `time` says when: `day`, `night`, `firstDay`, `otherDay`, `firstNight` or
`otherNight`; without it, at any time of a game that is being played. Every other official feature is read and kept; the
mod does what it does another way, or not yet. Up to 50 letters are the most that reads well on a card. One that can't
be read is left out, with a note.

### What makes a script fail to import

- It isn't valid JSON, isn't a list, is empty, or has more than 300 entries.
- An id isn't in any loaded role pack and has no definition in the script.
- The same character appears twice, or there is more than one `_meta` entry.
- A definition has a missing or empty `id`, `name` or `team`, an unknown team, a negative night number, or a field of
  the wrong type (e.g. `"reminders": "Poisoned"` instead of a list), or a `behaviour` the mod doesn't know.
- The script's own night order is invalid (e.g. lists a character twice).
- The script has no Demon.

### Warnings (the script still imports)

- Unknown fields, which are ignored; and special features the mod can't read.
- A character with no ability text.
- No Minions, or fewer than 3 Townsfolk.
- A jinx with a character that isn't on the script (the jinx is ignored).
- When a game starts: a player has, or believes they have, a character that's not on the script, or a Demon bluff isn't
  on the script. The Storyteller is allowed to do this, so it's only flagged.

## Role packs

A role pack is a JSON list of full character definitions (same fields as above). Plain ids aren't allowed in a pack.
Every id must be unique across all loaded packs. Jinxes defined in packs apply to any script that has both characters.

## Night order

A night order file has a `firstNight` and an `otherNight` list. See rule #10 in [RULES-NOTES.md](RULES-NOTES.md).

```json
{ "firstNight": ["dusk", "...", "minioninfo", "...", "demoninfo", "...", "dawn", "..."],
  "otherNight": ["dusk", "...", "dawn", "..."] }
```

Unlike a script's night order, this file must already contain its markers: it must start with `dusk` and contain
`dawn`, the first night must contain `minioninfo` and `demoninfo`, and other nights must not.

## The official characters and base scripts

The mod comes with the official Blood on the Clocktower characters: a copy of the data files The Pandemonium
Institute publishes for community toolmakers at <https://release.botc.app/resources> (the
[botc-release](https://github.com/ThePandemoniumInstitute/botc-release) repository, under `resources/data/`). Their use
is subject to TPI's [Community Created Content Policy](https://bloodontheclocktower.com/pages/community-created-content-policy):
free, non-commercial, clearly community-made. So there is nothing to set up.

To use **newer files** than the mod's copies (a new character has been released, say):

1. Copy `roles.json`, `jinxes.json` and `nightsheet.json` into `config/clocktower/botc/`.
2. Restart the server, or run `/clocktower reload`.

Files in that folder replace the mod's copies as a whole. Either way, the server has:

- **Every released character**, with ability text, reminders and jinxes. The mod works out the abilities of some of
  them (see [ABILITIES.md](ABILITIES.md#the-official-characters-and-the-night-helper)); the rest you run by hand: wake
  the player, show cards and place tokens yourself, as with a custom character that has no `behaviour`.
- **Three scripts:** Trouble Brewing (`tb`), Sects & Violets (`snv`) and Bad Moon Rising (`bmr`), each with that
  edition's characters and Travellers. Choose them in the grimoire with *Choose script…*. Fabled and Loric can be added
  to any game with *Add Fabled or Loric* (key **4**).
- **The night order** from `nightsheet.json`, unless you have your own `night_order.json`, which wins.

If a character in `roles.json` has the same id as one already loaded (from `packs/`), the earlier one
is kept and the server log says which was left out.

A random deal follows the setup changes of the characters the mod runs: the Baron's two extra Outsiders, the Fang Gu's
one more, the Vigormortis's one fewer. For any other character that changes the setup (the Godfather, the Balloonist...),
adjust the deal yourself before starting.
