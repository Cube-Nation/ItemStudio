<img src="src/main/resources/assets/itemstudio/icon.png" alt="Item Studio icon" width="96">

# Item Studio

A client-side Fabric mod for Minecraft 26.3 that lets you inspect and edit items and write rich text, all in game. It works on any server and doesn't need a plugin.

![Item inspector with Quick Setup](docs/screenshots/inspector.png)

## Features

- **Item inspector:** lists every data component of an item. Each component has its own editor, and you can switch to raw SNBT with live validation at any time. Click the item id to turn it into another item and keep your changes.
- **Quick setup:** common changes in a few clicks, such as the name, lore, unbreakable, glint, model and rarity.
- **Studios** for the components that are hard to write by hand:
  - text: Text, Lore, Book
  - gear: Enchantments, Attributes, Equippable, Tool, Blocks attacks, Kinetic weapon
  - effects and visuals: Consumable, Potion, Fireworks, Banner, Custom model data, Map markers
  - other: Sound, item lists and containers
- **Text Studio:** a WYSIWYG rich-text editor with colors, gradients, shadows and fonts. It also handles hover and click events, sprites, keybinds, scores, selectors, translations and player heads. It exports to `/tellraw`, `/title`, JSON, SNBT, MiniMessage, `&` codes or `§` codes. Book pages, lore and signs show a live preview next to the editor.
- **Sound Studio:** search every sound, including those from resource packs, and listen before you pick one. It shows the waveform of each variant; click in it to jump, or try another pitch.
- **Map Marker Studio:** place markers on the real map picture by dragging icons onto it, then move, rotate or duplicate several at once.
- **Item library:** save items in folders (one per project, event or kit) that stay across sessions and servers. A bookshelf button left of every inventory (Creative or OP) opens it as a popup, the editors have it as a tab, and there is a full-screen view. Load a whole row into your hotbar (pointing at the arrow shows it there first), save your hotbar, inventory or a chest as a folder, search everything (name, id, lore, box contents, your own search words, folder), go back to earlier versions of an item, undo, and share folders or single items as text or as a file (the import button also reads `/give` commands). Minecraft's nine saved hotbars are a folder too: see, edit and rearrange them, copy any row onto one of their numbers. One that gets replaced is kept in the folder "Replaced hotbars" for 30 days and can be put back with one click. New players get a small "Start here" folder that explains the basics.
- **Inventory tools:** extra controls in every inventory (see [Inventory controls](#inventory-controls)) and a trash can that keeps recently deleted items.
- **Chat button:** opens Text Studio from the chat and puts the result into the input line.
- **Copy and paste:** copy `/give` commands, or copy components from one item and paste them onto another.

## Screenshots

| Text Studio | Lore with tooltip preview |
| --- | --- |
| ![Text Studio](docs/screenshots/text_studio.png) | ![Lore Studio](docs/screenshots/lore_studio.png) |
| **Quick setup: weapon** | **Sign text with sign preview** |
| ![Quick setup for a weapon](docs/screenshots/quick_setup_weapon.png) | ![Sign text](docs/screenshots/sign_studio.png) |
| **Book Studio** | **Banner Studio** |
| ![Book Studio](docs/screenshots/book_studio.png) | ![Banner Studio](docs/screenshots/banner_studio.png) |
| **Sound Studio** | **Map Marker Studio** |
| ![Sound Studio](docs/screenshots/sound_studio.png) | ![Map Marker Studio](docs/screenshots/map_studio.png) |
| **Item library** | **Container with the library below** |
| ![Item library](docs/screenshots/item_library.png) | ![Container Studio with the library tab](docs/screenshots/library_tab.png) |
| **Library popup in the inventory** | **Settings** |
| ![Item library popup](docs/screenshots/library_popup.png) | ![Settings](docs/screenshots/settings.png) |

## Usage

| Key | Action |
| --- | --- |
| `I` over an inventory slot | Inspect that item |
| `I` in the world | Inspect the item in your main hand, or open Text Studio if your hand is empty. Opens on release, so shortcuts of other mods such as `I` + `R` keep working |
| Unbound (set it in Controls) | Open Text Studio directly |

### Inventory controls

These work in every inventory screen (your inventory, the creative inventory, chests and other containers) and in the slots of the mod's own screens, which also show your armor and off hand. Copying and changing counts needs Creative mode; deleting works in Creative or with OP. The mouse button next to the inventory lists them in game. Right-click it, the trash can or the bookshelf for settings or to hide that button. The trash can, Ctrl + wheel, the middle click copies and the item id search can each be turned off in the settings (for example if another mod already uses Ctrl + wheel), and the three buttons can be limited to Creative.

| Input | Action |
| --- | --- |
| `Delete` over a slot (rebindable) | Delete the stack; hold it and move over slots to delete several |
| Ctrl + middle click | Put one copy of the item on the cursor |
| Shift + middle click | Copy a full stack into the other inventory |
| Ctrl + Shift + middle click | Copy one item into the other inventory |
| Ctrl + mouse wheel | Change the count of a stack (up to its stack size), also in chests; can be limited to your own inventory in the settings, in case it presses buttons in a server's chest menus |
| Item on the trash can | Delete it (right click: one item) |
| Right click the controls, trash can or bookshelf button | Menu: settings, hide the button, clear the deleted items, full-screen library |
| Click the trash can | Show recently deleted items (kept until you quit the game): click one to take it, click with an item to put it in or swap, Shift click to put one into your inventory |
| Bookshelf button (Creative or OP) | Open the item library; drop an item on it to save it |
| `L` over a slot (rebindable) | Save the item under the mouse to the library (open folder, else Unsorted) |
| Unbound (set it in Controls) | Open the item library |
| In the library | Click: pick an item up (in the same folder and out of Unsorted it moves, elsewhere it is copied), **Shift** + click: copy it to where you need it, right-click: edit and more, **Ctrl** + mouse wheel: change the count, green arrow: load the row into your hotbar, blue arrow: save your hotbar into the empty row, right-click on an arrow or click on the row number: menu (replace the row with your hotbar, copy it to a vanilla hotbar, …), drag the number: swap rows or move them to a folder, **Ctrl + Z** / **Ctrl + Y**: undo, redo |

How changes reach the server:
- **Creative mode:** the whole item is sent with the creative slot packet.
- **Survival with OP:** each changed component is sent with `/item modify` (can be turned off in the settings).
- **Otherwise:** the inspector is read-only, but you can still copy everything.

The settings are in [Mod Menu](https://modrinth.com/mod/modmenu), if you have it installed.

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API
- Java 25
- Mod Menu (optional)

## Building from source

Run `./gradlew build`; the jar ends up in `build/libs/`. Notes for contributors are in [AGENTS.md](AGENTS.md).

## Related

CNEditSuite is a separate set of server plugins for Paper. It edits entities, blocks, spawners and items through in-game menus and doesn't need a mod. Item Studio does not depend on it.

## License

[CC0 1.0](LICENSE)
