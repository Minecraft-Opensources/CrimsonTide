# Blood Moon

A server-side Fabric mod for Minecraft **26.4.1**. Players who group up risk a blood moon: more mobs, stronger mobs and rare ones with better loot. Players join with a vanilla client.

## Install (server)
1. Install [Fabric Loader](https://fabricmc.net/use/server/) 0.20.1 or newer and Java 25.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the jar from [Releases](../../releases) in `mods/`.

## How it works
At each nightfall, every group of players within 96 blocks of each other rolls once:

| Players | Chance | Extra spawns | Health and melee damage | Rare mob chance |
|---|---|---|---|---|
| 1-2 | never | | | |
| 3-4 | 15% | 2 per player per wave | +25% | 5% |
| 5-7 | 25% | 3 per player per wave | +50% | 10% |
| 8+ | 35% | 4 per player per wave | +100% | 15% |

- A wave comes every 10 seconds, up to 8 extra mobs per player and 80 per blood moon. Extra mobs follow vanilla spawn rules, so light still protects a base.
- Zombies, skeletons, spiders and creepers are affected.
- After a blood moon, its players get 2 quiet nights. A server restart ends active blood moons and resets this.
- Nobody inside the area can sleep.

| Rare mob | Extra | Its hits | Drops when a player kills it |
|---|---|---|---|
| Elite | Speed, Strength | | Emeralds |
| Champion | also Resistance | Poison, Slowness | Diamonds, sometimes a golden apple |
| Nightlord (once per moon) | 4x health, boss bar | Darkness, Wither | Diamonds, netherite scrap, enchanted golden apple |

## Commands
- `/bloodmoon status`
- `/bloodmoon start` and `/bloodmoon stop` (operators)

## Config
`config/bloodmoon.json` is created on first start. Restart the server after editing.

## Build and release
`./gradlew build` (Java 25) runs the unit and in-game tests. To release, set `version` in `gradle.properties`, then push a matching tag such as `v1.0.0`.

## License
MIT
