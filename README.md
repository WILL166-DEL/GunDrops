# GunDrops (Fabric, Minecraft 26.1.2)

Every block, mob, chest, fishing and bartering drop becomes a gun from Vic's Point Blank, with Creative Ammo.

## Get the jar from GitHub
1. Open the **Actions** tab and pick the newest **build** run with a green tick.
2. Under **Artifacts**, download **GunDrops-mod** and unzip it. Inside is `gundrops-<version>.jar`.

A new build starts after every change. To start one by hand: **Actions > build > Run workflow**.

## What GitHub checks
- **Build the mod**: compiles against the real Minecraft 26.1.2.
- **Test in Minecraft**: starts a real server and rolls real loot, once without Point Blank and once with it.

## Install
Put these in your `mods` folder: GunDrops, Fabric API, Vic's Point Blank 2.2.0 and GeckoLib 5.5.2 or newer
(5.5.1 is too old for Point Blank), all for Fabric 26.1.2.
Needs Fabric Loader 0.20.1 or newer.

## Build on your own PC
Install a Java 25 JDK, then run `gradlew.bat assemble`. The jar appears in `build/libs`.
`build-and-test.bat` also opens a test copy of the game with Point Blank loaded.

## Commands (cheats on)
- `/gundrops kit` gives five random guns, one per tier, with ammo
- `/gundrops reload` re-reads `config/gundrops.json`
