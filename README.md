# PianoCraft (Fabric mod)

Fabric mod for Minecraft that adds sound/visual feedback to piano-driven commands and turns the playthrough into a real timed challenge with 5 goals to complete.

Designed to be played together with **[pianocraft-controller](https://github.com/Edival09/pianocraft-controller)**: the Python script that turns a MIDI piano (tested with a Yamaha P-35) into a Minecraft controller. Playing with that script running is recommended — without it, the mod alone receives no input from the piano.

## What it does

- **Sound**: every mapped key (see table below) plays a Note Block sound at the matching pitch while you play.
- **Particles**: visual effects in front of the player on Shift, Jump, hotbar 1-9, and the two mouse clicks.
- **Goal panel (HUD)**: always visible, shows 5 goals with their icon and a completion checkmark:
  - Heavy Metal — smelt your first iron ingot
  - Bis! — kill your first hostile mob
  - Perfect Timing — block a projectile with a shield
  - Practice Partner — tame an animal
  - Breaking the Silence — enter the Nether
- **Session timer** and a **victory screen** once all 5 goals are completed.
- **Resource pack included** ([`resourcepack/PianoCraft-ResourcePack.zip`](resourcepack/PianoCraft-ResourcePack.zip)): custom logo, splash text, and title panorama, plus an **original menu soundtrack composed by the author**.

## Requirements

- Minecraft **1.21.11**
- Fabric Loader **0.19.3**
- Fabric API **0.141.6+1.21.11**
- Java **21**

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 1.21.11.
2. Install [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
3. Drop the compiled mod `.jar` into your `mods` folder.
4. (Optional but recommended) Enable [`resourcepack/PianoCraft-ResourcePack.zip`](resourcepack/PianoCraft-ResourcePack.zip) from Minecraft's Resource Packs menu.
5. Connect your MIDI piano and run **[pianocraft-controller](https://github.com/Edival09/pianocraft-controller)** to actually play using the piano keys.

## Building from source

```bash
./gradlew build
```

The compiled `.jar` will be in `build/libs/`. To quickly test in a dev environment:

```bash
./gradlew runClient
```

## MIDI note -> action mapping (via pianocraft-controller)

```
Zone 1 (gameplay): 46=ESC, 48=Shift, 49=Q, 50=A, 51=W, 52=S, 53=D, 54=R, 55=Space, 56=E
Zone 2 (camera/click): 59-67=camera movement, 61=left click, 63=right click
Zone 3 (hotbar): 72=1, 74=2, 76=3, 77=4, 79=5, 81=6, 83=7, 84=8, 86=9
```

## License

The mod's source code is [MIT](LICENSE) licensed. The original menu music included in the resource pack is **not** covered by that license — all rights to it are reserved by the author (see [LICENSE](LICENSE) for details).
