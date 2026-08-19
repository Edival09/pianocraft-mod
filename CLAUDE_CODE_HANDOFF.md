# PianoCraft — context for Claude Code

## What the project is
PianoCraft is a challenge for a YouTube video: play Minecraft using **only a MIDI piano** as the controller. The system has 3 independent parts:

1. **Python script** (`main.py` + `config.py`, already complete and working) — reads MIDI input from the piano and translates it into OS-level keyboard/mouse events via `pynput`/Quartz (macOS). Maps every MIDI note to a fixed key (see table below). Has no direct link to the Java code: it communicates with Minecraft purely by simulating system input.
2. **Resource pack** (`PianoCraft-ResourcePack.zip`, practically complete and working) — custom "PIANOCRAFT" logo, replaced menu music, custom splash text, some advancements renamed via lang overrides, custom title panorama, and an override of the `entity.player.levelup` sound with a custom jingle (`arcade_bonus.ogg`) for goal completions.
3. **Fabric mod** (`Pianocraft_v2`, **this is the part to continue/debug**) — adds sound/visual feedback (Note Block sounds on key presses) and a "challenge" system with 5 goals to complete within a time limit, with an HUD panel, timer, and victory screen.

## Version and technical setup
- **Minecraft 1.21.11**, **Fabric Loader 0.19.3**, **Yarn mappings 1.21.11+build.6** (deliberate choice: it's the last version before Minecraft switched to official, non-obfuscated Mojang mappings, which had made work much more unstable on an earlier project targeting 26.2 — see the "Background" section below)
- **Java 21** required (not 25, which was only needed for the earlier 26.2 version)
- IntelliJ project at `~/Documents/Pianocraft_v2`
- Mod ID: `pianocraft_v2`, package: `com.davide.pianocraft_v2` (main) and `com.davide.pianocraft_v2.client` (client-only)
- Mixins are **enabled** in the project but not used for anything yet
- The main file with all the logic is `Pianocraft_v2Client.java` (client entrypoint)

## MIDI note -> key mapping (from config.py, for reference)
```
Zone 1 (gameplay): 46=ESC, 48=Shift, 49=Q, 50=A, 51=W, 52=S, 53=D, 54=R, 55=Space, 56=E
Hotbar: 72=1, 74=2, 76=3, 77=4, 79=5, 81=6, 83=7, 84=8, 86=9
Mouse clicks: 61=left click, 63=right click
Mouse/camera movement (not sonified, notes 59/60/62/64/66/67): handled only by the Python script, not by the mod
```

## What the mod ALREADY does (in `Pianocraft_v2Client.java`)
- **Note Block sounds**: every mapped key above plays a `BLOCK_NOTE_BLOCK_HARP` sound at the matching pitch. All notes except the hotbar's stay on the same fixed octave (0-11) for consistency; the hotbar instead uses a real ascending natural scale (0-14) because it needs to sound "like a scale".
- **Note particles**: spawn in front of the player's eyes (not above the head), only on Shift, Space, hotbar 1-9, and the two mouse clicks — not on every key, to avoid being too invasive.
- **Internal timer**: counts game ticks since the start of the session.
- **Goal panel**: HUD always visible in the top-left, with 5 rows that in theory should show a vanilla item icon + text + a green ✔ checkmark when completed, BUT NEITHER THE CHECKMARK NOR THE TEXT ARE VISIBLE — only the vanilla image shows up (the text isn't strictly necessary if it comes to that, the important part is the checkmark).
- **The challenge's 5 goals** (based on existing vanilla advancements, IDs confirmed/corrected where necessary):
  - `minecraft:story/smelt_iron` → "Heavy Metal" (smelt your first iron ingot)
  - `minecraft:adventure/kill_a_mob` → "Bis!" (kill your first hostile mob)
  - `minecraft:adventure/ol_betsy` → "Perfect Timing" (block a projectile with a shield — **note**: the file's name is apparently "ol_betsy", not "shield_block" as you might intuitively assume)
  - `minecraft:husbandry/tame_an_animal` → "Practice Partner" (tame an animal)
  - `minecraft:story/enter_the_nether` → "Breaking the Silence" (enter the Nether)
- **Completion detection**: via `ClientAdvancementManager.Listener` (registered ONCE per session, not on every tick — recently fixed bug, see "Open issues")
- **On completing a goal**: sound + chat message (`ChatHud.addMessage`)
- **On victory (all 5 completed)**: a "Winner! / Challenge completed in: / MM:SS" screen, plus an attempt (not 100% verified) to trigger Minecraft's real end-credits screen (`CreditsScreen`, the Ender Dragon one) for a more "epic" effect

## OPEN ISSUES — this is where work needs to continue
1. **Unreliable advancement detection**: the shield goal ("Perfect Timing") never triggers, the iron ingot one sometimes does and sometimes doesn't, "Bis!" (killing a mob) worked in Creative but not in pure Survival, and the others have also failed in some cases. I just fixed one concrete suspect: the code was registering the `Listener` on every tick (20 times/second) instead of once per session — a possible cause of missed events. **Needs verification whether this fix actually solves the problem**, and if not, investigate further (possibly with more detailed debug logging, or checking whether the Listener needs to be re-registered on world change/re-entry).
2. **`CreditsScreen`** for the end screen has never been verified to actually compile — if it errors out, the exact constructor/class name needs to be looked up (probably in `net.minecraft.client.gui.screen.CreditsScreen`), or it should be removed and only the custom "Winner!" screen kept (which is already tested and working).
3. **Not implemented yet**: an on-screen visible timer (currently only tracked internally, never rendered), a 1-hour countdown with automatic death when it runs out, and more frequent rotation of the splash text (the last two would probably require a Mixin, since they modify the behavior of existing vanilla screens — Titlescreen for the splash text; the timed game-over has no specific requirement and can likely be done directly without a mixin).

## Useful background
The project started on Minecraft 26.2 (a fresh version, unobfuscated, with a huge number of APIs completely restructured compared to the well-known ones), and work there was very hard due to constant uncertainty about class names. The decision was made to move to 1.21.11 (the last "classic" version with Yarn) specifically to have more solid ground. If doubts about exact API names come up during work, the most effective method has proven to be: open the class in question in IntelliJ (Cmd+O), read the actual decompiled code, or use autocomplete to see the methods that are actually available — much more reliable than guessing.

The current goal is to fix these issues and optimize the code as much as possible, removing unnecessary parts and clutter, and making it lighter and better optimized.
Note: I'll need to use Modrinth as the launcher.
Note 2: I'm using a MacBook Air M3.
