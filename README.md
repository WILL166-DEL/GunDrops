# GunDrops

A Fabric mod for **Minecraft 26.1.2**. Every block, mob, chest, fishing and piglin bartering drop becomes a gun from
Vic's Point Blank, with Creative Ammo. After 30 minutes of play, everyone is teleported into a deathmatch arena with a
shrinking border.

![The deathmatch arena](docs/overview.jpg)

- [Mods you need](#mods-you-need)
- [Install](#install)
- [Test it in 10 minutes](#test-it-in-10-minutes)
- [The arena](#the-arena)
- [Commands](#commands)
- [Settings](#settings)
- [Something isn't working](#something-isnt-working)

## Mods you need

GunDrops does not work on its own. The guns come from Point Blank, so you need all of these, for **Fabric 26.1.2**:

| Mod | Version | Why it is needed |
|---|---|---|
| [Fabric Loader](https://fabricmc.net/use/installer/) | 0.20.1 or newer | Loads the mods |
| [Fabric API](https://modrinth.com/mod/fabric-api/version/eWibLX0f) | Tested with 0.155.5+26.1.2 | Used by GunDrops |
| [Vic's Point Blank](https://www.curseforge.com/minecraft/mc-mods/vics-point-blank/files/8855629) | Tested with 2.2.0 | Adds the guns and ammo |
| [GeckoLib](https://modrinth.com/mod/geckolib/version/rZnYqWVd) | 5.5.2 or newer, tested with 5.5.3 | Point Blank will not start without it |

Without Point Blank the game still starts, but blocks and mobs keep their normal drops.

**Playing with friends:** everyone who joins needs Fabric Loader, Fabric API, Point Blank and GeckoLib. GunDrops itself
runs on the host or server, so only the host has to install it.

## Install

1. In this repository, open the **Actions** tab and click the newest **build** run with a green tick.
2. Under **Artifacts**, download **GunDrops-mod** and unzip it. Inside is `gundrops-<version>.jar`.
3. Put that jar in your `mods` folder, next to Fabric API, Point Blank and GeckoLib. Do not unzip the jars.
4. Remove any older GunDrops jar, then start the Fabric 26.1.2 profile.

## Test it in 10 minutes

Create a new world in **Survival** with **Allow Commands: On**. Blocks drop nothing in Creative, so stay in Survival.

| # | Do this | You should see |
|---|---|---|
| 1 | Run `/gundrops reload` | "GunDrops reloaded: 61 guns in the pool." Content packs can make it higher |
| 2 | Run `/gundrops kit` | Up to five guns with ammo in your inventory |
| 3 | Hold a gun in your main hand and press **R**, then left-click | The gun reloads and fires |
| 4 | Break some dirt | A gun and ammo drop instead of dirt |
| 5 | Kill a zombie or a cow | A gun and ammo drop |
| 6 | Run `/loot give @s loot minecraft:chests/simple_dungeon` | You get 2 to 4 guns with ammo, the same as opening a dungeon chest |
| 7 | Light some TNT | A limited number of guns drop, and the game does not freeze |
| 8 | Run `/gundrops deathmatch start` | After a few seconds of preparing, you are on a spawn pad in the arena, and the border starts closing after 20 seconds |
| 9 | Run `/gundrops deathmatch stop` | You are back where you were, in the same game mode |

**Test the deathmatch properly with a friend.** Run `/gundrops deathmatch in 60` with two players online and check that:

- a countdown bar appears, and both players are teleported when it reaches zero
- nobody can be hurt for the first 20 seconds
- the player who dies becomes a spectator, and the other one wins
- both players are sent back to where they were

## The arena

The deathmatch takes place in a floating colosseum in its own dimension, built from about 372,000 blocks.

| | |
|---|---|
| ![Volcano](docs/inferno.jpg) **Inferno:** a smoking volcano with a lava crater | ![Ice](docs/frost.jpg) **Frost:** giant ice spires |
| ![Temple](docs/jungle.jpg) **Jungle:** a ruined temple under a huge tree | ![Portal](docs/void.jpg) **Void:** a broken portal, crystals and floating rocks |
| ![Reactor](docs/reactor.jpg) **The reactor:** the border closes in on the platform below it | ![Gate](docs/gate.jpg) **The gates:** sealed, with a golden gun above each one |

- 16 spawn pads on the outer ring, so everyone starts apart
- Four gatehouses with a sniper floor and a lookout on top. Climb the ladders inside the arches
- A raised walkway with ramps, and a lava moat with eight bridges around the center
- 30 chests, refilled with guns before every match
- The arena is repaired before every match, and players cannot break it

It is built a little at a time during the last five minutes of the countdown. It takes about 10 seconds the first time.
Use a render distance of 12 or more to see all of it. Lower is fine on phones.

## Commands

You need cheats turned on, or operator rights on a server.

| Command | What it does |
|---|---|
| `/gundrops kit` | Gives you a random gun of each strength, with ammo |
| `/gundrops reload` | Loads your changes to the settings file |
| `/gundrops deathmatch time` | Shows how long until the next match |
| `/gundrops deathmatch start` | Starts a match now, even on your own |
| `/gundrops deathmatch in <seconds>` | Starts the next match after that many seconds |
| `/gundrops deathmatch stop` | Ends the match and sends everyone back |
| `/gundrops deathmatch setarena` | Holds matches on normal land where you are standing, instead of in the custom arena |
| `/gundrops deathmatch cleararena` | Goes back to the custom arena |
| `/give @s pointblank:ammocreative 64` | Gives you more Creative Ammo (a Point Blank item) |

## Settings

The settings are in `config/gundrops.json`, which is created the first time you start the game. Save the file, then run
`/gundrops reload`.

| Setting | Default | What it does |
|---|---|---|
| `blocks`, `mobs`, `chests`, `fishing`, `bartering` | on | Each has `enabled`, and a `chance` from 0 to 1. `0.2` is about 1 gun for every 5 drops |
| `keepProgressionItems` | `false` | `true` keeps logs, iron, blaze rods, ender pearls and similar drops, so the game can be finished |
| `ammo.creativeAmmoChance` | `1.0` | How often the ammo is Creative Ammo. `0` gives each gun its own ammo |
| `progression.enabled` | `false` | `true` gives stronger guns for harder blocks and tougher mobs |
| `gunBlacklist` | empty | Guns that never drop, for example `["pointblank:ak47"]` |
| `performance.maxGunsPerTick` | `16` | Most guns dropped at once, which stops TNT causing lag |
| `deathmatch.enabled` | `true` | Turns the automatic matches on or off |
| `deathmatch.minutesUntilStart` | `30` | Minutes of play before each match |
| `deathmatch.minPlayers` | `2` | Players needed before a match starts by itself |
| `deathmatch.customArena` | `true` | `false` holds matches on normal land in the Overworld |
| `deathmatch.protectArena` | `true` | `false` lets players break and place blocks in the custom arena |
| `deathmatch.arenaSize` | `200` | Width on normal land. The custom arena is always 200 blocks wide |
| `deathmatch.shrinkMinutes` | `8` | How long the border takes to close in |
| `deathmatch.dropItemsWhenEliminated` | `false` | `true` makes players drop their items when they lose |

## Something isn't working

- **Matches are not in the custom arena:** run `/gundrops deathmatch cleararena`, and check that `customArena` is `true`.
- **The game closes at startup and mentions GeckoLib:** your GeckoLib is too old. Version 5.5.1 does not work.
- **Normal items still drop:** check that you are using the Fabric 26.1.2 version of Point Blank, then run
  `/gundrops reload`. It should not say 0 guns.
- **R does not reload:** open Options > Controls > Key Binds and look for another mod using the same key. Shader mods
  often do.
- **`/gundrops` is not recognized:** cheats are off, or GunDrops is not in the `mods` folder.
- **The game crashes when you switch items:** do not hold a gun in your off-hand. Point Blank has a reported crash there.
- **Shulker boxes still drop:** this is on purpose, so you never lose what is inside.

If it still fails, open an issue and attach `logs/latest.log` from your Minecraft folder.

## For developers

GitHub builds the mod after every change, tests it on a real Minecraft server with and without Point Blank, then opens the
real game, plays a match in the arena and takes pictures of it (the **arena-screenshots** artifact). To build it yourself, install a Java 25 JDK and run `gradlew.bat assemble` on Windows or
`./gradlew assemble` on macOS and Linux. The jar appears in `build/libs`.

On Windows, `build-and-test.bat` also opens a test copy of the game with Point Blank already loaded.
