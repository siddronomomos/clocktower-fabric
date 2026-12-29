# Character icons and reminder tokens

The grimoire shows a small pixel-art icon for every character. They are part of the mod's assets, so they work on any
server and you can change any of them.

## Character icons

`src/main/resources/assets/clocktower/textures/character/`:

| File | Size | Used for |
|---|---|---|
| `<id>_g.png` | 16×16 | Good (blue): a good player, in the Storyteller's grimoire, on your own seat, and in a copy of the Grimoire or what came with one |
| `<id>_e.png` | 16×16 | Evil (red): an evil player, the same way |
| `<id>_n.png` | 16×16 | Neutral (a dark outline): your own guesses about others, Fabled and Loric |

`<id>` is the character's id: lower case, letters and digits only (`fortuneteller`). There are icons for every official
character. The Fabled and the Loric take no side, so they have only the `_n` file. A character without icons of
its own (one from a server's own pack or script) uses its type's (`_townsfolk_g.png`, `_minion_e.png` ...), then
`_custom_n.png`.

Every icon is **16×16 pixel art, and only that**: there are no larger versions. Where a screen shows an icon bigger
(on a seat token, in a tooltip), the same 16×16 pixels are drawn larger, at a size where they all stay square.

## Reminder tokens

Every reminder token belongs to a character and shows **that character's icon**, in its usual colours (blue for
Townsfolk and Outsiders, red for Minions and Demons). (But for the note a player gets of eyes they have noticed: it is
nobody's, and shows an open eye.) The tokens sit on the inner side of their player's seat, towards the middle of the
circle, like tokens laid in a grimoire. Hover one to see its text and which character it belongs to.

The faint purple **+** beside a player (see [GRIMOIRE.md](GRIMOIRE.md)) shows the tokens of the characters that matter:

- **The Storyteller:** the characters in play (every player's true and believed character, and the Fabled and Loric).
- **A player:** the characters in their own grimoire (their own, and the ones they've guessed). Their tokens are
  private.

**Other…** lists the tokens of every other character on the script (the Demon's bluffs among them). **Custom…** adds a
token with any text. It belongs to no character, so it shows as a text note under the seat. Like any token, it can be
dragged to another seat or removed, and the Storyteller can make it public.

A token the Storyteller makes public shows its character's icon to every player, as the physical token would on the
table.

## Changing them

- **For everyone on your copy of the mod:** replace the PNG files above and rebuild (`gradlew build`). Keep them 16×16.
- **Without rebuilding, for one player:** a resource pack with the same paths, e.g.
  `assets/clocktower/textures/character/imp_e.png`, in that player's resource packs. Any size works there.
- **For homebrew characters on one server:** put `<id>_g.png` etc. in the server's `config/clocktower/icons/`. The server
  sends them to players, and they're used for characters the mod has no icon for. At most 64×64 pixels and 16 KB each,
  2,000 icons and 1 MB in total; anything else is skipped and the server log says how many.

## The hand-designed icons

Every official character's icon is drawn by hand, as original pixel art in the spirit of a pixel-art role sheet:
**one object per character, in its natural colours, with a crisp one-pixel outline** (a pink heart for the Empath, a
flask of green poison for the Poisoner, a gold cross for the Monk).

- **The object is usually the one on the character's official emblem** (a wheelchair for the Savant, a rose for the
  Godfather, an anchor for the Sailor), drawn afresh. Where that object can't be told at 16 pixels, the icon shows
  something plainer for the same character: a mortarboard for the Professor instead of an atom, three Zs for the
  Dreamer instead of a wisp of cloud, a brain for the Cerenovus. Tools lie at the angle of a Minecraft item (the
  Undertaker's shovel, the Tinker's wrench, the Assassin's dagger), and an object with a middle is the same on both
  sides of it.
- **The alignment is the outline's colour:** blue for good, red for evil, near-black for neutral. The object itself
  looks the same in all three. Where the outline would melt into an object of its
  own colour (the red outline of an evil Imp's red trident, the blue one round a good Fortune Teller's blue crystal
  ball), that stretch of outline is drawn in a dark shade of the same colour, so the shape keeps its edge. (Where the
  dark shade would itself vanish against a darker part of the object, the plain colour stays.)
- **Thin lines are ink:** a line in the outline's own colour, with no outline of its own, for the few things an
  outlined shape would draw far too thick: the big wheel of the Savant's chair, the steam over the
  Barista's cup, the wire of the Moonchild's earring, the chains of the Devil's Advocate's scales, the legs of the
  Widow's spider, the Marionette's strings.
- **181 characters**, which is all of them: Trouble Brewing, Sects & Violets and Bad Moon Rising (22 + 25 + 25) with
  the five Travellers of each, the 71 characters of the Carousel, the 12 Fabled and the 11 Loric. Only the ten icons
  of a *type* (`_townsfolk`, `_minion`, `_fabled` ...), used by characters that have no icon of their own, are still
  the redrawn emblems described below.

## The type icons

The type icons (and, before they were drawn by hand, every character's icon) are redrawn from The Pandemonium
Institute's emblems, published for community tools in
the `resources/characters` folder of the [botc-release](https://github.com/ThePandemoniumInstitute/botc-release)
repository, under TPI's [Community Created Content Policy](https://bloodontheclocktower.com/pages/community-created-content-policy).

Each is drawn like a vanilla item texture: flat colours (red, blue or the emblem's own hue, with its pale details as
crisp lines), lit from the top-left, with a dark outline all round.
