# Crimson Tide

A server-side mod for Minecraft SMPs. Players who group up risk a Crimson Tide at nightfall: more mobs, stronger mobs and rare ones with special effects and better loot. Players need no client mod.

| Platform | Folder | Releases | Install on the server |
|---|---|---|---|
| Fabric, Minecraft 26.4.1 | [`fabric/`](fabric) | tags `fabric-v*` | Put the jar and [Fabric API](https://modrinth.com/mod/fabric-api) in `mods/` |
| Horizon (beta, not yet tested in game) | [`horizon/`](horizon) | tags `horizon-v*` | Put the `.hmod` in `horizon-mods/` and set `mod.crimson_tide:true` in `horizon-mods.txt` |

## How it works
At nightfall every group of players within 96 blocks of each other rolls once:

| Players | Chance | Extra mobs per player, per wave | Health and melee damage | Rare mob chance |
|---|---|---|---|---|
| 1-2 | never | | | |
| 3-4 | 15% | 2 | +25% | 5% |
| 5-7 | 25% | 3 | +50% | 10% |
| 8+ | 35% | 4 | +100% | 15% |

Rare mobs are Elites, Champions and one Nightlord with its own boss bar. Champions and the Nightlord also hurt with effects, and all of them drop loot when a player kills them. A group gets 2 quiet nights afterwards, and nobody can sleep during a tide.

## Admin commands (operators)
- `/crimsontide config` opens a menu where every value above is editable: trigger conditions, tiers, mob types, spawning, rare mob effects and loot, and messages.
- `/crimsontide config set <key> <value>` and `/crimsontide config reset`
- `/crimsontide start`, `/crimsontide stop`, `/crimsontide status`

Settings are saved to `config/crimson_tide.properties`, the same format on both platforms.

| Setting type | Format | Example |
|---|---|---|
| Mobs | ids | `zombie,spider,husk` |
| Effects | `id` or `id:seconds` | `poison:5,slowness:3` |
| Loot | `item:min-max:chance` | `diamond:1-2:0.5` |

## Releasing
Each platform releases on its own. Set the version (`fabric/gradle.properties` or `horizon/horizon-mod.toml`), push to `main`, then push a `fabric-v1.0.0` or `horizon-v0.1.0` tag. The tag publishes the files built from that commit on `main`; it does not build again.

## License
MIT
