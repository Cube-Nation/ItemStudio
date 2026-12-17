# CNStudio

A client-side Fabric mod for Minecraft 26.3 that lets you inspect and edit items and write rich text, all in game. It works on any server and doesn't need a plugin.

## Features

- **Item inspector:** lists every data component of an item. Each component has its own editor, and you can switch to raw SNBT with live validation at any time.
- **Quick setup:** common changes in a few clicks, such as the name, lore, unbreakable, glint, model and rarity.
- **Studios** for the components that are hard to write by hand:
  - text: Text, Lore, Book
  - gear: Enchantments, Attributes, Equippable, Tool, Blocks attacks, Kinetic weapon
  - effects and visuals: Consumable, Potion, Fireworks, Banner, Custom model data, Map markers
  - other: Sound, item lists and containers
- **Text Studio:** a WYSIWYG rich-text editor with colors, gradients, shadows and fonts. It also handles hover and click events, sprites, keybinds, scores, selectors, translations and player heads. It exports to `/tellraw`, `/title`, JSON, SNBT, MiniMessage, `&` codes or `§` codes. Book pages, lore and signs show a live preview next to the editor.
- **Chat button:** opens Text Studio from the chat and puts the result into the input line.
- **Copy and paste:** copy `/give` commands, or copy components from one item and paste them onto another.

## Usage

| Key | Action |
| --- | --- |
| `I` over an inventory slot | Inspect that item |
| `I` in the world | Inspect the item in your main hand, or open Text Studio if your hand is empty |
| Unbound (set it in Controls) | Open Text Studio directly |

How changes reach the server:
- **Creative mode:** the whole item is sent with the creative slot packet.
- **Survival with OP:** you can turn on sending each changed component with `/item modify` in the settings.
- **Otherwise:** the inspector is read-only, but you can still copy everything.

The settings are in [Mod Menu](https://modrinth.com/mod/modmenu), if you have it installed.

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API
- Java 25
- Mod Menu (optional)

## Building

```sh
./gradlew build
```

The jar ends up in `build/libs/`. `./gradlew runClient` starts a development client.

## Related

CNEditSuite is a separate set of server plugins for Paper. It edits entities, blocks, spawners and items through in-game menus and doesn't need a mod. CNStudio does not depend on it.

## License

[CC0 1.0](LICENSE)
