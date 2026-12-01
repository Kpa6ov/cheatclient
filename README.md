# CheatClient

Client-side Fabric mod for Minecraft Java Edition 1.21.11. No server-side installation required.

## Requirements

- JDK 21
- Minecraft 1.21.11 with Fabric Loader
- Fabric API

## Build

```
gradlew build
```

Output: `build/libs/cheatclient-1.0.0.jar`.

## Run (dev)

```
gradlew runClient
```

## Язык интерфейса

Названия модулей, настроек и режимов остаются на английском, как в конфиге.
При наведении на модуль в ClickGUI показывается подсказка на русском с описанием
того, что он делает. Подсказки лежат в `src/main/java/com/he/cheatclient/util/Lang.java`
и ни на что, кроме отображения, не влияют.

## Controls

- RightShift: open or close the ClickGUI
- Left click a module: toggle it
- Right click a module: expand its settings
- Left drag a panel header: move the panel
- Right click a panel header: collapse it
- Left drag a slider or colour channel: set the value
- Left click a mode row: next preset, right click: previous
- Left click a bind row: press a key to assign
- `]` / `[`: next / previous config profile (rebindable in the Profiles module)

## Config profiles

`-cfg` commands are handled locally and never reach the server:

- `-cfg save <name>` snapshots every module and setting into `config/cheatclient/profiles/<name>.json`
- `-cfg load <name>` restores that snapshot; `-cfg next` / `-cfg prev` cycle through profiles
- `-cfg bind <server> <profile>` auto-loads a profile when joining that address (`-cfg unbind`, `-cfg bindings`)
- `-cfg list`, `-cfg delete <name>`, `-cfg auto on|off`, `-cfg status`

The same controls are in the Profiles module: the Profile mode row selects a profile,
Next/Previous switch it by key, and AutoLoad uses the server bindings. Profile files
contain only module state, so friends, theme and panel positions stay global.

## Features

- ClickGUI with draggable panels, per-category collapse, module search, sliders, mode
  cycling, RGBA picker, keybind capture.
- Combat: KillAura, AutoClicker, Reach, Criticals, Velocity.
- Movement: Sprint, Fly, Speed, NoFall, Step, Jesus, Spider.
- Render: PlayerESP, ChestESP, StorageESP, Tracers, Freecam, Fullbright, HUD.
- World: Scaffold, AutoTool, Nuker, FastPlace, Timer, XRay.
- Misc: AntiAFK, AutoRespawn, ChatSpammer, NameProtect, PacketLogger, Profiles.

## Module reference

| Module | Category | What it does | Key settings |
| --- | --- | --- | --- |
| KillAura | Combat | Rotates to and attacks nearby entities | Range, Trigger (Auto/Click), Profile, Rotate, Smoothness, CPS, Reaction, Sort |
| AutoClicker | Combat | Attacks the crosshair target at a set rate | CPSMin, CPSMax, Hold/Click |
| Reach | Combat | Raises block and entity interaction range | BlockReach, EntityReach |
| Criticals | Combat | Pre-attack position spoof or legit jump | Packet/Legit, Cooldown |
| Velocity | Combat | Scales incoming knockback | Horizontal, Vertical, Chance |
| Sprint | Movement | Keeps sprinting while moving | AllDirections, FoodThreshold |
| Fly | Movement | Glide or creative flight | Speed, Vertical, Glide/Vanilla |
| Speed | Movement | Multiplies ground velocity | Multiplier, Delay |
| NoFall | Movement | Spoofs onGround in move packets | MinFall |
| Step | Movement | Raises the step-height attribute | Height |
| Jesus | Movement | Holds you on liquid surfaces | Solid/Bobbing |
| Spider | Movement | Climbs while pressed against walls | ClimbSpeed |
| HUD | Render | Watermark and enabled module list | Watermark, ArrayList, Color |
| PlayerESP | Render | Boxes, health, names, distance | Range, Box, Outline, Health, Nametags, Colors |
| ChestESP | Render | Chest, barrel, shulker and item highlights | Range, per-type toggles, Items |
| StorageESP | Render | Hopper, furnace and dispenser highlights | Range, Color |
| Tracers | Render | Lines from the camera to players | Range, Color |
| Freecam | Render | Camera detached from the body | Speed |
| Fullbright | Render | Raises gamma | Gamma |
| Scaffold | Render -> World | Places blocks under or ahead of you | Delay, Rotation, Tower/Bridge |
| AutoTool | World | Switches to the best tool on attack | none |
| Nuker | World | Breaks blocks in radius | Range, Delay |
| FastPlace | World | Zeroes the item use cooldown | none |
| Timer | World | Scales the client render tick | Speed |
| XRay | World | Renders only listed blocks | Blocks (config file) |
| AntiAFK | Misc | Periodic rotation and hop | Interval |
| AutoRespawn | Misc | Skips the death screen | none |
| ChatSpammer | Misc | Sends configured messages | Messages (config file), Delay, Random |
| NameProtect | Misc | Replaces your name in entity labels | Name |
| PacketLogger | Misc | Logs packets to config/cheatclient-packets.log | Direction, ToChat |
| Profiles | Misc | Named module snapshots with per-server auto-load | Profile, Next, Previous, AutoLoad, Announce |

## Implementation notes

- Central `ModuleManager` owns module instances, key dispatch and the `Settings`
  registry. `EventBus` carries `PacketEvent`; Fabric callbacks carry tick, frame and
  world-render events.
- Config lives at `config/cheatclient.json` and stores enable state, every setting,
  ClickGUI panel positions, server bindings and the active profile label. Named
  snapshots live in `config/cheatclient/profiles/<name>.json`. List settings are
  edited in those files.
- Keybinds are per-module, stored as the `Bind` setting. RightShift is reserved
  for the GUI.
- Rotations are real (the player yaw and pitch are driven), so aim follows the target.

## Version caveats

- Dependency versions in `gradle.properties` are the closest 1.21.11 values at the
  time of writing. Verify them on https://fabricmc.net/develop before the first build.
- Mixin targets use 1.21.x Yarn names. The most likely places to need a one-line
  adjustment on a different 1.21.11 build: `ClientPlayerEntity.setVelocityClient`,
  `PlayerMoveC2SPacket.isOnGround`, `MinecraftClient.doAttack`, `GameRenderer.render`,
  `RenderTickCounter.Dynamic.beginRenderTick`, `EntityRenderDispatcher.render`,
  `AbstractBlock.AbstractBlockState.isOpaque`, and `Camera.getPos`. Each is isolated
  in its own mixin class and only that module is affected.
- Timer scales render tick only; it does not speed up the server tick.
- NameProtect covers rendered entity labels, not chat lines or the tab list.
- Scaffold supports tower and bridge placement; safe-walk is not implemented.
- `ItemStack.getMiningSpeedMultiplier`, `EntityAttributes.BLOCK_INTERACTION_RANGE`
  and `EntityAttributes.STEP_HEIGHT` are the 1.20.5+ names; older mappings differ.
