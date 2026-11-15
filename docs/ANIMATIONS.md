# Executions and the optional resource pack

## The execution styles

Every execution brings the player to the middle of the circle, tolls the bell three times, then shows whether they die
(soul fire) or survive (a totem flash), clears everything away and sits them back on their cushion. No extra mods are
needed.

| Style | What happens | If they survive |
|---|---|---|
| **Axe** | An iron cage drops over them; the executioner raises an axe with the tolls and strikes | The axe is stopped half way with a clang |
| **Guillotine** | A dark-oak guillotine rises from the floor; the executioner pulls the rope and the blade falls | The blade jams half way |
| **Pyre** | Logs and a stake rise around them; the executioner lights the logs with a torch | The fire won't take: steam, and it goes out |
| **Anvil** | An anvil appears high above, creeps down with each toll, then falls | It stops just above their head and floats away |
| **Judgement** | A column of light comes down from the sky with thunder | The light fades |

The style is a setting: one style, or *Random* (a different one each time). The Storyteller changes it with the
**settings gear** in the bottom-left corner of the grimoire. It's saved in `settings.json`:

```json
"execution": { "animation": true, "style": "random" }
```

`style` is `random`, `axe`, `guillotine`, `pyre`, `anvil` or `judgement`. `"animation": false` turns executions off.

The executioner (in the axe, guillotine and pyre styles) is a normal armor stand named `Executioner`, with a skull and
an axe, rope or torch, that the server poses step by step. Everything is tagged `clocktower` and `ct_exec`.

## The Clocktower Animations resource pack

With the pack and two client mods, the executioner becomes a hooded figure in a dark robe with glowing red trim, whose
head and free arm sway slowly. It does the same moves in every style, because the pack only changes how that one
armor stand is drawn.

| A player has | The executioner looks like |
|---|---|
| Nothing extra | An armor stand with a skull |
| The pack + [Entity Texture Features](https://modrinth.com/mod/entitytexturefeatures) | A charred armor stand with glowing embers |
| The pack + Entity Texture Features + [Entity Model Features](https://modrinth.com/mod/entity-model-features) | The hooded executioner |

It's each player's own choice; players with and without it play together. Other armor stands are never changed.

### Installing it

1. Install Entity Model Features and Entity Texture Features for Minecraft 26.3 (Fabric) on your client.
2. Get `clocktower-animations-<version>.zip` from `build/libs` (made by `gradlew build`).
3. Put it in your `resourcepacks` folder and switch it on in *Options → Resource Packs*.

A server owner can also offer it as the server's resource pack (`resource-pack=` in `server.properties`).

### What's in it

| File | What it does |
|---|---|
| `assets/minecraft/optifine/cem/armor_stand.properties` | Uses model 2 for armor stands named `Executioner` |
| `assets/minecraft/optifine/cem/armor_stand2.jem` | The hooded model on the armor stand's own parts, with a slow sway |
| `assets/minecraft/textures/entity/clocktower/executioner.png`, `executioner_e.png` | Its cloth, and the parts that glow |
| `assets/minecraft/optifine/random/entity/armorstand/armorstand.properties`, `armorstand2.png`, `armorstand2_e.png` | The charred armor stand used without Entity Model Features |

## How it was checked

`gradlew runWorldCheck` plays a short game in a real single-player world, runs every style (dying and surviving), and
saves screenshots to `run/worldcheck/screenshots`. `gradlew runWorldCheckPack` does the same with the pack on; it needs
the two mods' jars in `run/worldcheck-pack/mods`. The pack was seen working with Entity Model Features 3.3.12 and Entity
Texture Features 7.2.7, and with Entity Texture Features alone. The glow has only been seen in daylight.
