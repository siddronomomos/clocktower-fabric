# Character icons and reminder tokens

The grimoire shows a small pixel-art icon for every character. They are part of the mod's assets, so they work on any
server and you can change any of them.

## Character icons

`src/main/resources/assets/clocktower/textures/character/`:

| File | Size | Used for |
|---|---|---|
| `<id>_g.png` | 16×16 | Good (blue): a good player, in the Storyteller's grimoire and your own seat |
| `<id>_e.png` | 16×16 | Evil (red): an evil player, the same way |
| `<id>_n.png` | 16×16 | Neutral (silver, or the emblem's own colours): your guesses about others, Fabled and Loric |
| `<id>_g_x2.png` etc. | 32×32 | The same with more detail. The grimoire picks whichever stays sharp at the player's GUI scale |

`<id>` is the character's id: lower case, letters and digits only (`fortuneteller`). There are icons for every official
character. A character without icons of its own uses its type's
(`_townsfolk_g.png`, `_minion_e_x2.png` ...), then `_custom_n.png`.

## Reminder tokens

Every reminder token belongs to a character and shows **that character's icon**, in its usual colours (blue for
Townsfolk and Outsiders, red for Minions and Demons). The tokens sit on the inner side of their player's seat, towards
the middle of the circle, like tokens laid in a grimoire. Hover one to see its text and which character it belongs to.

*Add token…* shows the tokens of the characters that matter:

- **The Storyteller:** the characters in play (every player's true and believed character, and the Fabled and Loric).
- **A player:** the characters in their own grimoire (their own, and the ones they've guessed). Their tokens are
  private.

**Other…** lists the tokens of every other character on the script (the Demon's bluffs among them). **Custom…** adds a
token with any text. It belongs to no character, so it shows as a text note under the seat. Like any token, it can be
dragged to another seat or removed, and the Storyteller can make it public.

A token the Storyteller makes public shows its character's icon to every player, as the physical token would on the
table.

## Changing them

- **For everyone on your copy of the mod:** replace the PNG files above and rebuild (`gradlew build`). Keep the sizes:
  16×16 (and 32×32 for `_x2`).
- **Without rebuilding, for one player:** a resource pack with the same paths, e.g.
  `assets/clocktower/textures/character/imp_e.png`, in that player's resource packs. Any size works there.
- **For homebrew characters on one server:** put `<id>_g.png` etc. in the server's `config/clocktower/icons/`. The server
  sends them to players, and they're used for characters the mod has no icon for. At most 64×64 pixels and 16 KB each,
  2,000 icons and 1 MB in total; anything else is skipped and the server log says how many.

## Where the icons come from

The official characters' icons are redrawn from The Pandemonium Institute's emblems, published for community tools in
the `resources/characters` folder of the [botc-release](https://github.com/ThePandemoniumInstitute/botc-release)
repository, under TPI's [Community Created Content Policy](https://bloodontheclocktower.com/pages/community-created-content-policy).

Each is drawn like a vanilla item texture: flat colours (red, blue or the emblem's own hue, with its pale details as
crisp lines), lit from the top-left, with a dark outline all round.
