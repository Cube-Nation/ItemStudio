# Item Studio — Agent Guide

Client-side Fabric mod for Minecraft 26.3 (Java 25, Fabric Loom, Mojang mappings): item component inspector,
studios for complex components, and Text Studio for rich text. No server plugin; it must work on any server.
Display name Item Studio (by Cube-Nation); mod id `itemstudio`, package `de.cubenation.itemstudio` (earlier names: CNStudio, CNEditClient; `fabric.mod.json` "breaks" the old mod ids so old jars are refused).

## Layout

| Path | What |
| --- | --- |
| `src/client/java/de/cubenation/itemstudio/` | Entry point `ItemStudio`, `ModConfig` (config `itemstudio.json`), `SyncHandler` (creative packet / `/item modify`), `MiniMessageParser`, `ComponentCodecHelper` |
| `.../editor/` | Inline editor modules per data component (`EditorModules` registry, `*Modules` groups) |
| `.../ui/` | Screens: `ItemComponentInspectorScreen`, `TextStudioScreen`, all `*StudioScreen`s, shared widgets (`StyledButton`, `FormBuilder`, …) |
| `.../mixin/` | Accessors and small mixins; methods use the `itemstudio$` prefix (config `src/client/resources/itemstudio.client.mixins.json`) |
| `src/main/resources/` | `fabric.mod.json`, `assets/itemstudio/`: `icon.png` (mod icon: a 32×32 pixel drawing scaled to 512×512, also shown in the README), `lang/en_us.json` (legacy keys only), `textures/gui/sprites/` (`trash_can.png`, `controls.png`) |
| `src/gametest/` | Client game test that takes the screenshots (see below) |
| `docs/component-audit.md` | Status of every data component editor; keep it in sync when an editor or studio changes |
| `docs/screenshots/` | README images, generated — don't edit by hand |

## Rules

- **Fields are named like in the game:** labels of component values follow the field name of the data format (`can_always_eat` → "Can always eat"), so that they are found in the wiki and in SNBT; the tooltip explains them. Other names only where the value shown differs (Level = amplifier + 1) or the field name says nothing (`value`).
- **UI text is English, written directly in code.** No new lang keys; there is no German translation.
- **Prefer general solutions** over special cases for one component or one screen.
- **Layouts look good from a 480×270 GUI** (1080p at auto GUI scale) up to large screens. **At 427×240** (default window;
  1440p and 4K fullscreen at auto GUI scale) they only have to be usable: nothing overlaps, every button can be reached. Cut
  texts, scrolling and missing extras are fine there; no polishing for that size. Compute the right-hand
  buttons first and give the rest to flexible elements; shorten labels or switch to icons (with the full text in the
  tooltip) instead of letting widgets overlap. `StyledButton` already cuts labels that don't fit with "…".
- **Studios extend `StudioScreen`** (panel, title, columns, Save & Close/Cancel, scrolling `Column`s) and use `RowList` for
  lists with selection, "×" and dragging (`firstMovable`, only where the order matters); popups over another screen extend `PopupScreen`. Colors come from `StudioColors` (static
  import); only define a color in a screen if nothing else uses it.
- **Consistent buttons:** primary action and Cancel/Close top right in every screen.
- **Cancel and Escape ask before changes are lost** (`Unsaved`: the button turns into "Discard?", a second press closes): a studio returns in `result()` what Save writes and calls `close()` after saving, not `onClose()`.
- **Item stacks always go through slots:** `SlotScreen`/`SlotBoard` (inventory-style controls, inventory and search
  palette) for several stacks, `FormBuilder.item(...)` for a single one. No item dropdowns for stacks.
- **Tooltips:** no "Click: …" line on something that only reacts to a click, just say what it does. Only list the click together with
  other inputs (right-click, drag, keys). A single unusual input (right-click only) is listed.
- **Mouse buttons:** 26.3 numbers them like SDL (left 1, middle 2, right 3); compare with `InputConstants.MOUSE_BUTTON_*`.
- **Keys:** `KeyEvent.key()` is the place of a key on a US keyboard, `shortcutKey()` the letter on the user's one. Letters:
  `shortcutKey()` with `InputConstants.KEYCODE_*` (the build checks this) or `isCopy()`, `isSelectAll()` …; keys the player can set:
  `KeyMapping.matches(event)`, named in tooltips with `HelpText.key(...)`. Only keys without a letter (Escape, Delete, arrows) use `key()`.
- Java strings: don't produce literal newlines via shell heredocs; use `\n`. Source files contain real Unicode
  characters (✎, ★, …) as well as `\uXXXX` escapes.
- Commit and push only when the user asks.

## Commands (Windows)

```powershell
./gradlew.bat build                 # compile + jar (compiler messages may be German: "Fehler")
./gradlew.bat runClient             # dev client
./gradlew.bat runClientGameTest     # screenshot test, opens a Minecraft window (~1 min)
./gradlew.bat runClientGameTest -Pshots=entity,pose   # only shots whose name contains a word, in 480×270; other GUI widths with -Psizes=800,427 (800/480/427)
./gradlew.bat runClientGameTest -Pshots=fields    # regression check after a Minecraft update (see below)
./gradlew.bat runClientGameTest -Pshots=preview   # entity preview: drag to turn, mannequin skin (needs internet)
./gradlew.bat runClientGameTest -Pshots=trim_     # trim pictures: dragging turns them, a click picks
./gradlew.bat runClientGameTest -Pshots=mob_picker # list of all entity types: frame times in the log, the scrollbar can be dragged
./gradlew.bat runClientGameTest -Pshots=pose      # Pose Studio: dragging body parts and rings on the 3D model (PoseTest)
./gradlew.bat runClientGameTest -Pshots=book_pages # book pages in Text Studio: turning, adding, Escape, Apply
./gradlew.bat runClientGameTest -Pshots=rename  # Rename as custom name or item name, inline name field keeps formatting
./gradlew.bat runClientGameTest -Pshots=discard  # Cancel and Escape ask before changes are lost; every studio in a screenshot is also checked not to ask without a change
./gradlew.bat runClientGameTest -Pshots=inspect_key  # the inspect key in the world: a tap opens, a shortcut such as I + R does not
./gradlew.bat runClientGameTest -Pshots=link_tooltip  # tooltips of the links between components and setups, a long editor scrolls inside its area
./gradlew.bat runClientGameTest -Pshots=setups  # Quick Setups (SetupsTest): applied without a change they must leave every item as it is
./gradlew.bat runClientGameTest -Pshots=defaults  # start values of all components (DefaultsTest): accepted by the game, every editor opens; compare with vanilla in build/run/clientGameTest/component-defaults-report.txt
./gradlew.bat runClientGameTest -Pshots=slots     # slot controls (shadow, trash can) and the inventory tools in a chest (Delete key, Ctrl/Shift + middle click)
./gradlew.bat runClientGameTest -Pshots=refused   # a server menu that refuses every click, answering late: nothing of the player gets lost (PendingWrites); the menu of a plugin (PluginMenu): clicks only, no Creative packets
./gradlew.bat runClientGameTest -Pshots=refused -Pmods=C:/some/folder   # any test together with other mods: all jars in the folder are loaded (e.g. Item Scroller + MaLiLib)
./gradlew.bat runClientGameTest -Pshots=library   # item library (LibraryTest): live vanilla hotbars, rows, search, versions, undo, sharing, old file format, popup in creative and a chest; library screenshots
./gradlew.bat runClientGameTest -Pshots=commands  # every command the mod writes, run on the test server (Survival with OP; see below)
./gradlew.bat runClientGameTest -Pshots=rocket_flight # real rockets fly as high and as long as the rocket studio says (RocketFlightTest)
./gradlew.bat runClientGameTest -Pshots=row_drag  # rows of numbered lists are dragged to another place (RowDragTest)
./gradlew.bat runClientGameTest -Pshots=text_formats # Text Studio: every output format is written and imported again, single cases, exotic and random texts (TextFormatsTest); lengths in the log as [text-lengths], MiniMessage with the JSON it must stand for in minimessage-exports.txt; click popover; objectives from the server, a book is filled in; pictures text_insert_*
./gradlew.bat runClientGameTest -Pshots=symbols   # emojis, symbols and emoticons (SymbolsTest): found in the font, inserted into the chat and Text Studio; all of them by group in the log as [symbols]
./gradlew.bat runClientGameTest -Pshots=search    # creative search also finds item ids without a colon
./gradlew.bat runClientGameTest -Pshots=studio_   # the studios that are not in the README (see studios() in ScreenshotTest)
./gradlew.bat updateScreenshots     # copy the README images to docs/screenshots
```

## Screenshots

`src/gametest/java/de/cubenation/itemstudio/gametest/ScreenshotTest.java` creates a test world, gives itself a sample item
and opens the main screens (Map Marker Studio in a second world with real terrain), saving a PNG of each in the wanted GUI sizes (`Profile`):

- 800×450 → `build/run/clientGameTest/screenshots/` (README images)
- 480×270 (default for single shots) and 427×240 (only usable, not pretty; with `-Psizes=427` or a run of everything) → `.../screenshots/layout/<size>/`

It is **not** part of `build` and is only run by hand after deliberate UI changes. After a UI change:
1. Take as few images as possible: only the changed screen with `-Pshots=<name>` (480×270); 427×240 only for a new screen or a very different layout. For a change in a shared widget one
   or two typical screens are enough; for wording or tooltips no image is needed if the text clearly fits. Tell the user a
   Minecraft window will open; clicking into it can break the run.
2. Look at the images for overlaps or clipped text and fix them.
3. If a README image changed visibly, take just that one with `-Psizes=800` (or `800,480` in step 1 right away), run
   `updateScreenshots` and commit it together with the UI change. A run of everything is only for big redesigns.

To show a new screen in the README, add a `show.take("name", () -> screen)` call in `shootAll` and reference
`docs/screenshots/name.png` in `README.md`. Private fields can be set by reflection (see `inspector(...)`).

## After a Minecraft update

`EntityFieldsTest` (`-Pshots=fields`) sets every Entity Studio field to a sample value on every entity type, loads and
saves the entity and checks the value comes back under the same key; it also checks that items placing entities and
mob buckets still map to an entity type. Problems are listed in `build/run/clientGameTest/entity-fields-report.txt`
(e.g. 26.3 renamed block state keys `Name` to `id`). Custom fields need a sample in `customSample` to be checked.

`CommandsTest` (`-Pshots=commands`) runs every command the mod writes on the test world's server and compares the
result: `/item modify` and `/item replace` in Survival with OP (each component added, removed and reset, each slot),
the copied `/give` with each component, and Text Studio's `/tellraw` and `/title` (e.g. 26.3 renamed `function` of an
item modifier to `type`). Run both tests after every update. New commands in the mod belong into this test.
