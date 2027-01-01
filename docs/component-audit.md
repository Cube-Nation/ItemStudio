# Item-Komponenten-Audit (Minecraft 26.3)

Stand: 2026-12-05. Grundlage: `DataComponents` aus der 26.3-JAR (per `javap`), Konstruktoren und Codecs der Wert-Klassen sowie der bisherige Editor-Code.

Legende:

- ✅ alle Werte über die UI bearbeitbar (beschriftet, Dropdowns statt Cycle-Buttons)
- 📘 komplex: das Hauptfenster zeigt nur eine Übersicht, bearbeitet wird im eigenen Studio
- 🟡 bearbeitbar, aber noch nicht alle Werte oder nicht komfortabel
- 🔶 nur SNBT (Fallback-Editor; Fehler überall über `SnbtProblem`: Meldung auf Englisch mit Zeile/Spalte, rote Marke im Text, Pop-out unter der Maus)

Die Spalte „Vorher“ beschreibt den Stand vor diesem Umbau.

## Text & Darstellung

| Komponente | Werte | Vorher | Jetzt |
|---|---|---|---|
| `custom_name`, `item_name` | Text-Komponente | ✅ Quick-Input (bei `custom_name` mit Kursiv-Schalter) + Text Studio | ✅ „Rename“ schreibt wahlweise `custom_name` oder `item_name` (zwei Karten über dem Text im Text Studio, `TargetCard`; das Verhalten beider steht unter der Tooltip-Vorschau; gesperrt, wenn das Spiel `item_name` bei diesem Item nicht zeigt, z. B. Tränke) |
| `lore` | Liste von Text-Komponenten | 📘 Lore Studio, Formatierung ging beim Öffnen verloren | 📘 Formatierung bleibt erhalten; 256-Zeilen-Limit, Einfügen/Duplizieren, ✎/× pro Zeile, Vorschau im Lore-Stil. „✎ Edit all…“ und „✎ Lore“ im Kopf des Inspectors: alle Zeilen in einem Text Studio, Enter = neue Lore-Zeile (`LoreText` teilt an Zeilenumbrüchen und behält Stile, Übersetzungen, Keybinds) |
| `rarity` | Enum (4) | ✅ | ✅ |
| `enchantment_glint_override` | bool | ✅ When enchanted / On / Off | ✅ |
| `item_model`, `tooltip_style` | Identifier | ✅ Suchliste (`item_model`: alle Items; `tooltip_style`: Stile der geladenen Resource Packs mit Hinweis, wenn es keine gibt oder eine Textur fehlt) | ✅ |
| `tooltip_display` | `hide_tooltip` + Liste ausgeblendeter Komponenten | 🟡 nur 8 fest verdrahtete Komponenten | ✅ alle Komponenten mit eigener Tooltip-Zeile (feste Liste aus dem Spielcode, `TOOLTIP_LINES`; nach einem Minecraft-Update prüfen), die des Items zuerst |
| `dyed_color` | RGB | ✅ | ✅ Hex, Farbwähler, Auswahl „Vanilla dye“ |
| `trim` | Pattern + Material (Registries) | 🟡 Cycle-Buttons, Weiterschalten funktionierte nur einmal | ✅ Dropdowns mit Bildern (`TrimPickerScreen`: jede Möglichkeit am getragenen Rüstungsteil), drehbare Vorschau des Items; ohne sichtbare Rüstung ein Hinweis |
| `custom_model_data` | floats / flags / strings / colors | 🔶 | 📘 Studio mit 4 Tabs, Index pro Eintrag, Farb-Swatches |
| `attack_animation`, `interact_animation` | Typ (Enum) + Dauer | 🔶 (neu in 26.x) | ✅ |
| `provides_trim_material`, `provides_pottery_pattern`, `instrument`, `jukebox_playable`, `break_sound`, `damage_type`, `note_block_sound` | ein Registry-Eintrag | 🔶 (außer `note_block_sound`) | ✅ generisches Registry-Dropdown, Muster und Trim-Material mit Bildern (`PictureList`, `TrimPickerScreen`) und dem gewählten Bild daneben; `instrument`, `jukebox_playable` und `break_sound` abspielbar im Editor (`InlineSound`) und in der Auswahl (Sound Studio); `damage_type` zeigt Wirkung und Todesnachricht (`DamageInfo`), Auswahl als Tabelle mit Filter (`DamagePickerScreen`); Sounds öffnen das Sound Studio (siehe unten) |
| Entity-Varianten (`*_variant`, `*_color`, `*_collar`) | Registry-Eintrag bzw. Enum | 🟡 nur Farben | ✅ Auswahl mit 3D-Bildern des Mobs (`MobPickerScreen`), Vorschau neben dem Feld; ebenso im Entity Studio (Varianten, Farben, Villager-Berufe) |

## Gameplay

| Komponente | Werte | Vorher | Jetzt |
|---|---|---|---|
| `damage`, `max_damage` | int | 🟡 unbeschriftet, einzeln | ✅ gemeinsam (`DurabilityForm`): Balken zum Ziehen, Damage „of max“, Werte über dem Maximum werden abgelehnt; eine Stapelgröße über 1 bleibt erhalten (geht in Creative, Befehle lehnen beides zusammen ab: `SyncHandler.wearsAndStacks`); auch per Rechtsklick auf das Item im Header (`DurabilityScreen`), in Custom Look und Durability & Stacking |
| `max_stack_size`, `repair_cost` | int | 🟡 unbeschriftet, ±-Buttons | ✅ beschriftet, Grenzen und Erklärung im Tooltip |
| `unbreakable`, `glider`, `intangible_projectile`, `waxed` | Unit | ✅ | ✅ |
| `food` | nutrition, saturation, can_always_eat | 🟡 teilweise beschriftet | ✅ + Auswahl „Saturation level“ (Stufen des Spiels mit Beispielen), Verweis auf `consumable` |
| `consumable` | Zeit, Animation, Sound, Partikel, Effektliste (5 Typen) | 🟡 Studio mit unbeschrifteten Feldern; Sound nicht editierbar; Effekte nur anlegen oder löschen; `remove_effects`/`play_sound` nicht anlegbar; Teleport-Partikel fehlten | 📘 neues Studio: alle Felder beschriftet, Effekte auswählen und bearbeiten, Reihenfolge, Duplizieren, alle 5 Typen, mehrere Statuseffekte pro Eintrag, Unendlich/Partikel/Ambient/Icon |
| `death_protection` | Effektliste | 🟡 Cycle-Button, feste 30 s / Level 1 | 📘 gleiches Effekt-Studio wie `consumable` |
| `use_cooldown` | Sekunden + Gruppe | ✅ | ✅ beschriftet |
| `use_effects` | can_sprint, interact_vibrations, speed_multiplier | 🔶 (neu) | ✅ |
| `use_remainder` | Item-Stack | 🔶 | ✅ inline: Item-Feld (Klick öffnet den Einzel-Slot, ✎ den verschachtelten Inspector) |
| `equippable` | 11 Felder | 🟡 4 von 11 Feldern, Slot als Cycle-Button | 📘 Equippable Studio mit allen 11 Feldern |
| `can_break`, `can_place_on` | Block-Prädikate | 🟡 nur hinzufügen, keine Liste, kein Entfernen | ✅ Liste mit ×, Block- und Tag-Dropdown, Zusatzbedingungen bleiben erhalten; ein einzelner Eintrag kommt vom Codec ohne Liste, die Liste beginnt leer, ohne Einträge gibt es keine Komponente (leere Liste ist ungültig) |
| `tool` | Regeln (Blöcke, Speed, Drops) + 3 Felder | 🔶 | 📘 Tool Studio (Regel-Presets, Blöcke per Tag oder Liste) |
| `repairable`, `damage_resistant`, `mob_visibility` | HolderSet (Tag oder Liste) | 🔶 | ✅ HolderSet-Editor (Tag oder Liste) direkt im Hauptfenster; Entity-Typen mit Bildern (`mob_visibility` nur Mobs, erlaubte Träger bei `equippable` nur lebende Entities), Tag-Auswahl zeigt alle Mitglieder im Tooltip, Listen scrollen (zweispaltig, ohne Seiten). `damage_resistant` und `repairable` beginnen leer; `damage_resistant` bietet nur Tags und Schadensarten an, die etwas bewirken (`DamageInfo.resistanceTags`/`resistanceTypes`: liegende Items treffen nur Feuer, Lava, Explosionen, Blitz und Kaktus, getragene Rüstung alles, was Rüstung abschwächt; Letzteres wird nur bei Rüstung angeboten, `DamageInfo.isArmor`) |
| `enchantable` | int | 🟡 | ✅ beschriftet mit Vanilla-Referenzwerten |
| `compostable`, `cooking_fuel`, `brewing_fuel` | neu in 26.x, je Wert feste Zahl oder `context_*_provider`-Referenz | 🔶 | ✅ pro Feld „Fixed value“ oder Preset-Dropdown (Vanilla-IDs als Fallback, falls die Registry nicht zum Client synchronisiert wird) |
| `villager_food` | neu in 26.x, int | 🔶 | ✅ beschriftet |
| `block_transformer` | neu in 26.x, Registry-Eintrag (nur Verweis, Vanilla hat genau axe, hoe, shovel) | 🔶 | ✅ Dropdown mit Erklärung |
| `sulfur_cube_content` | neu in 26.x, Item-Stack | 🔶 | ✅ wie `use_remainder`, plus Vorlage; Kachel „Sulfur Cube Content“ beim Schwefelwürfel-Eimer |

## Kampf

| Komponente | Werte | Vorher | Jetzt |
|---|---|---|---|
| `attribute_modifiers` | Liste | 📘 Attribute Studio: Bearbeiten löschte die Tooltip-Anzeige, ID und Anzeige nicht editierbar, Toggle-Reihen, unbeschriftete Felder | 📘 überarbeitet: Liste mit ×/Hoch/Runter/Duplizieren, Formular mit Attribut-, Operations- und Slot-Dropdown, ID mit Validierung, Tooltip-Anzeige (Standard/Versteckt/eigener Text), sofortiges Übernehmen. Kachel „Attributes“ in der Gruppe „Common“ ganz oben im Quick Setup (für jedes Item, öffnet das Studio direkt). Knopf „Use the vanilla base id“ bei Angriffsschaden/-tempo (`minecraft:base_attack_damage`/`_speed`: Waffen-Tooltip wie in Vanilla). Das Item neben dem Titel zeigt beim Überfahren den echten Tooltip mit den aktuellen Modifiern. Slot per `SlotPickerScreen` (Körper-Layout: Kopf, Haupthand/Brust/Nebenhand, Body/Beine/Sattel, Füße; Schnellwahl Either hand / Any armor / Any slot): mehrere Slots werden zu den kürzesten Gruppen (`hand`, `armor`, `any`), jede weitere Gruppe wird eine Kopie des Eintrags. Derselbe Auswähler (ein Slot) im Equippable Studio und im Wearable-Setup. Ein leerer Speicherstand entfernt die Vanilla-Attribute (Hinweis im Studio) |
| `enchantments`, `stored_enchantments` | Map | 📘 Enchantment Studio: ungültige Level wurden ignoriert, +/− griffen nur bei vorhandener Verzauberung | 📘 überarbeitet: Liste mit römischen Leveln, ⚠ bei Konflikt oder Level über Max, Auswahl „Level preset“ I–V/Max/10/255, Inkompatibilitäts-Hinweise |
| `weapon` | 2 Werte | 🟡 kaum beschriftet | ✅ |
| `attack_range` | 6 Werte | 🟡 3 von 6 Werten | ✅ alle 6, gruppiert nach Survival / Creative / Advanced |
| `minimum_attack_charge` | float | 🔶 | ✅ |
| `blocks_attacks` | 7 Felder inkl. Listen | 🔶 | 📘 Blocking Studio (Schadensreduktionen, Haltbarkeit, Sounds, Bypass) |
| `piercing_weapon`, `kinetic_weapon` | 4 bzw. 9 Felder | 🔶 | ✅ / 📘 (Kinetic Studio mit 3 Bedingungs-Tabs) |
| `charged_projectiles` | Item-Liste | 🔶 | 📘 Item-Listen-Studio (Pfeile/Feuerwerk oben in der Auswahl, Warnung bei anderen Items) |

## Tränke & Essen

| Komponente | Werte | Vorher | Jetzt |
|---|---|---|---|
| `potion_contents` | Potion, Farbe, Effekte, Name | 📘 Potion Studio, Basis-Trank und Name nicht editierbar | 📘 Basis-Trank-Dropdown, Farb-Presets + Hex, Custom Name mit Vorschau, Effekt-Editor wie Consumable |
| `potion_duration_scale` | float | 🔶 | ✅ |
| `suspicious_stew_effects` | Liste (Effekt + Dauer) | 🔶 | ✅ inline, Dauer in Sekunden |
| `ominous_bottle_amplifier` | int 0–4 | 🔶 | ✅ Auswahl Level I–V |

## Daten, Container & Sonstiges

| Komponente | Vorher | Jetzt |
|---|---|---|
| `custom_data`, `bucket_entity_data` | 📘 NBT Studio: nur 6 Typen, keine Umbenennung, Arrays nicht editierbar | 📘 alle 12 Typen, Umbenennen, Live-Validierung, Arrays, SNBT pro Eintrag, Suche zeigt Eltern |
| `entity_data`, `block_entity_data` | 🔶 | 📘 Typ (`id`) per Liste (Spawn-Eier mit Ei-Icons), bei anderen Items gesperrt auf den Typ, den sie setzen; Daten im NBT Studio. `entity_data` zusätzlich im Entity Studio (siehe unten) |
| `profile` | 🟡 nur Name | ✅ Besitzer als Name oder UUID (automatisch erkannt) bzw. Online-Spieler, Skin per Base64-Wert oder Skin-URL, Resource-Pack-Textur + Modell, ganzer Skin als drehbare Figur (`SkinFigure`) |
| `written_book_content`, `writable_book_content` | 🔶 | 📘 Book Studio (Seitenliste, Seiten im Text Studio, Codec-Limits). Im Text Studio kann man blättern und Seiten anhängen (`BookPages`: eigenes Rückgängig je Seite, Apply schreibt alle geänderten Seiten). Echte Buchseite (`BookPageView`: Textur, 114 px, 14 Zeilen, Seitenanzeige, Blätterpfeile, Hover-Tooltips, Klick-Ziel); abgeschnittene Zeilen werden blass gezeigt und in der Seitenliste markiert. Enthält eine bearbeitete Seite Score oder Selector, wird `resolved` zurückgesetzt, sonst löst das Spiel sie in einem schon geöffneten Buch nicht auf; die Vorschau zeigt Platzhalter. Buch und Feder: Farb- und Stilleiste für §-Codes (Auswahl wird eingefasst), Seite neben dem Feld. Text Studio zeigt Buchseiten und Item-Tooltips (Name, Lore) in einer festen Spalte rechts statt im Preview-Tab; nur Chat bleibt unten |
| `fireworks`, `firework_explosion`, `banner_patterns`, `base_color` | 🔶 (`base_color` 🟡) | 📘 Fireworks Studio (Vorschau der Explosionen wie im Spiel nachgerechnet, mit Zeitleiste, `FireworkPreview`; Farben als Quadrate nebeneinander) / Banner Studio (jede Ebene mit Bild des Musters und des Banners bis dahin, Live-Vorschau in der Grundfarbe des Items, eigener `BannerPreviewRenderer` für beliebige Größe), `base_color` ✅ Auswahl mit Farbpunkten |
| `container` | 🔶 | 📘 Studio mit Slot-Raster (bis 256 Slots, scrollbar), Tauschen, Kopieren, Leeren. Slotzahl kommt vom gesetzten Block (`Container.getContainerSize()`: Regal 3, Krug 1, Lagerfeuer 4, Truhe 27 …), Items darüber hinaus werden markiert. Steuerung wie im Inventar: Rechtsklick-Menü (Hälfte, Anzahl 1, Auffüllen, Duplizieren, ins Inventar kopieren, Komponenten bearbeiten, Leeren; bei leeren Slots „+ Item…“ / „+ From inventory…“), Q/Entf leert, Mittelklick füllt den Stapel, Strg + Mausrad ändert die Anzahl bis zur Stapelgröße (`CountWheel`) |
| `bundle_contents` | 🔶 | 📘 Studio als Liste mit Füllstand x/64 und Warnung bei nicht erlaubten Items |
| `container_loot` | 🔶 | ✅ Loot-Tabellen-Dropdown (Truhen zuerst), Seed, Zufalls-Seed |
| `recipes` | 🔶 | ✅ Liste mit ×, Hinzufügen per Item-ID oder eigener Rezept-ID |
| `pot_decorations` | 🔶 (Vorlage war ungültig) | ✅ vier Seiten mit Scherben-Auswahl in Bildern |
| `lodestone_tracker` | 🔶 | ✅ Ziel an/aus, Dimension, X/Y/Z, „Use my position“, Lodestone nötig |
| `map_decorations` | 🔶 | ✅ Map Marker Studio: Markerliste, Details, große Karte (echtes Kartenbild, wenn geladen), Icon-Palette (aufs Feld ziehen = neuer Marker), Ziehen, Mausrad dreht, Rechtsklick-Menü, Pfeiltasten/Entf/Strg+D/R. Mehrfachauswahl: Strg/Shift+Klick (Karte und Liste), Rahmen ziehen, Strg+A; Ziehen, Drehen, Icon, Duplizieren, Entfernen und Pfeiltasten wirken auf alle. Marker, die nur auf der Server-Karte stehen (der Server übernimmt Item-Marker nur per neuem Namen und räumt bis zum Neustart nie auf), werden halb durchsichtig mit orangem Rahmen gezeigt; Rechtsklick kopiert sie aufs Item. Kartenmitte: der Server schickt sie dem Client nie (Client-Kartendaten sagen immer 0,0), daher wird sie rückwärts aus Icons mit bekannter Weltposition errechnet (eigenes Spieler-Icon, Rahmen-Icon eines geladenen Item Frames mit der Karte, vom Server übernommene Item-Marker per Abstimmung; Ergebnis muss aufs Kartenraster passen), im Einzelspieler direkt aus den Welt-Kartendaten gelesen und pro Welt/Server + Karten-ID in der Config gemerkt. Sonst Schätzung (Marker bzw. Spielerposition). Infozeile zeigt ✔ exakt / ⚠ geschätzt / ✎ selbst gesetzt mit Quelle; Menü „Map centre“ (Studio-Knopf und Rechtsklick): eigene Kartenzelle, eine Karte nach N/S/W/O, Maßstab (ohne Kartenbild), Einstellung vergessen, Marker außerhalb um ganze Kartenbreiten auf die Karte holen. Inline: kleine Karte mit denselben Gesten |
| `lock` | 🔶 | ✅ ein oder mehrere Schlüssel-Items (oder ein Tag) und exakter Name; weitere Bedingungen bleiben erhalten |
| `map_id` | 🔶 | ✅ Zahlenfeld (statt SNBT), Dropdown „Known maps“ (alle Karten, die der Client empfangen hat, mit Maßstab/Dimension/gesperrt), Kartenbild-Vorschau |
| `block_state` | 🔶 | ✅ ein Dropdown pro Eigenschaft des Blocks des Items („Default (…)“ = nicht gesetzt); unbekannte Einträge mit Entfernen-Knopf |
| `provides_banner_patterns` | 🔶 | ✅ gewählte Muster als Bilder, Popup mit Mehrfachauswahl (keine Tags in der Oberfläche) |
| `sign_text_front`, `sign_text_back` | 🔶 | ✅ vier Zeilen (Formatierung als Tags, ein Text-Studio-Knopf für alle, am Namen „Line 1“ ziehbar), Textfarbe, Leuchten; neu im Katalog. Live-Vorschau als echtes Schild (`SignPreview`: GUI-Textur der Holzart, auch hängend, Zeilenbreite 90/60 px, Farbe und Leuchtrand wie im Spiel, Klick-Ziel). „Edit all lines“ öffnet alle vier Zeilen in einem Text Studio (Formatierung, Klick-Events), Schild-Vorschau in der Seitenspalte |
| `bees` | 🔶 | ✅ Tabelle mit einer Zeile pro Biene (Nektar, `ticks_in_hive`, `min_ticks_in_hive`), Übernahme aus Spawneiern (Slot-Ansicht), die Biene selbst im Entity Studio (ohne Felder, die der Stock verwirft). Andere Entities nur, wenn sie in `#beehive_inhabitors` stehen, sonst kommen sie nie heraus |
| `debug_stick_state` | 🔶 | 🔶 bewusst SNBT (Debug-Stick-Zustand ist selten) |

## Weitere Fixes aus dem Audit

- Neue Komponenten ohne Vorlage landeten beim Hinzufügen leer im SNBT-Modus. Jetzt gibt es gültige Vorlagen für rund 50 weitere Komponenten.
- Cycle-Buttons in `trim` und `death_protection` aktualisierten sich nicht, weil der Editor nach einer Änderung nicht neu aufgebaut wurde. Module können jetzt `commitAndRebuild` nutzen.
- „Repair…“ in der Library markiert im NBT Studio, welche Einträge ein Item unlesbar machen (`NbtFaults`: lässt Einträge weg, bis es lesbar ist).
- Klick auf die Item-ID im Kopf des Inspectors wechselt das Item (`ItemComponentInspectorScreen.withItem`: geänderte Komponenten bleiben, der Rest kommt vom neuen Item; in Survival mit OP über `set_item`).
- Der Item-Inspector hat einen verschachtelten Modus („Save to parent“), um Items in Containern, Bundles usw. komplett zu bearbeiten.
- Neue gemeinsame Bausteine: `FormBuilder` (Beschriftung + Tooltip + Validierung je Feld), `PickerScreen`/Dropdown mit Suche, `Choices` (Enums, Registries, Tags).
- Cancel und Escape fragen in jedem Studio, im Inspektor und in Text Studio nach, wenn etwas geändert wurde (`Unsaved`: der Knopf wird 4 Sekunden zu „Discard?“, noch einmal drücken verwirft): Studios liefern dafür `result()`, nach dem Speichern `close()` statt `onClose()`.

## Quick Setup (Startseite im Inspector, Tab „✦ Quick Setup“ oben links neben „+ Add Component“)

Kacheln für häufige Ziele. Jede schreibt alle nötigen Komponenten auf einmal und zeigt eine Live-Vorschau mit Tooltip. Code: `ItemSetup`, `SetupKit`, `GearSetups`, `FoodSetups`, `SpecialSetups`, `ItemSetups`, `SetupTile`, `ItemSetupScreen`.

- **Gear**
  - Weapon, Tool, Shield und Spear öffnen dasselbe Formular „Weapon & Tool Setup“ (`HandItemSetup`) mit passender Vorauswahl. „Based on“ übernimmt jede Vanilla-Waffe, jedes Werkzeug oder den Schild; darunter die Fähigkeiten als Reiter, die gewählte hängt am rechten Bereich und wird dort an- und ausgeschaltet: Hit (`attribute_modifiers`, `weapon`, `minimum_attack_charge`), Stab (`piercing_weapon` samt Stich-Animation), Charge (`kinetic_weapon`), Block (`blocks_attacks`), Mine (`tool`, `block_transformer`, `can_break`; Spitzhacke, Axt, Schaufel, Hacke, Schwert, Schere), Reach (`attack_range`, Attribut `block_interaction_range`), Durability & repair. Geschrieben wird nur, was sich ändert; andere Modifikatoren bleiben
  - Wearable (`equippable` + Rüstungsattribute, Materialvorlagen)
- **Food & Drink**
  - Edible (`food` + `consumable` + `use_remainder`, sechs Vorlagen)
  - Edible und Drinkable setzen auch Tempo/Sprinten beim Benutzen (`use_effects`) und Abklingzeit (`use_cooldown`), Shield und Spear nur `use_effects` (`WhileUsing`): Blocken und Aufladen lösen im Spiel keine Abklingzeit aus
  - Drinkable (Effekte entweder sichtbar über `potion_contents` oder versteckt über `consumable`, fünf Vorlagen)
- **Special Items**
  - Totem
  - Custom Look (`item_name`, `lore`, `rarity`, Glint, `item_model`, `tooltip_style`, `tooltip_display`)
  - Durability & Stacking
  - Glider
  - Usable as… (Brennstoff, Braustoff, Kompost, Dorfbewohner-Futter)
  - Music Disc
- Kacheln aus Gear, Food & Drink und Special Items, die zur Art des Items passen (`ItemSetup.isKindOf`: Essen, Getränke, Schwerter, Äxte, Werkzeuge, Rüstung, Schild, Speer, Totem, Elytren), stehen oben unter „For this item“ statt in ihrer Gruppe.
- Zurück vom Komponenten-Editor ins Setup: Der Editor verknüpfter Komponenten hat einen Knopf „✦ Edible Setup…“ (`ItemSetup.linkedComponents`, `ItemSetups.linkedTo`), wenn das Item schon so etwas ist: `food`/`consumable`/`use_remainder`/`potion_contents`, `weapon`/`attribute_modifiers`, `tool`/`can_break`, `equippable`, Speer-Komponenten. `consumable` ohne Essen oder Getränk bietet beide an, `max_damage` und `max_stack_size` immer „Durability & Stacking“. Begriffe: Ein **Setup** bearbeitet mehrere Komponenten zusammen, ein **Studio** eine einzelne.
- Direkte Querverweise zwischen Komponenten, die sich beeinflussen, aber kein gemeinsames Setup haben (`RelatedComponents`): „→ item_name“ springt hin, „+ item_name“ fügt sie hinzu. Fehlt etwas, ohne das die Komponente nichts bewirkt (`RelatedComponents.missing`: `unbreakable`/`break_sound` ohne `max_damage`, `use_remainder`/`use_cooldown`/Suppen- und Omen-Effekte ohne `consumable`), steht eine orange Zeile „+ max_damage (needed)“ darüber.
- Tooltip-Vorschau (Text Studio, Setups) über `TooltipPane`: bricht wie das Spiel nicht um, verkleinert breite Tooltips bis auf drei Viertel; Rest mit Mausrad, Shift + Mausrad oder Ziehen.
- Setups behalten, was das Item schon hat (Test `-Pshots=setups`): Glider lässt Aussehen, Haltbarkeit und Reparatur einer Brustrüstung stehen, Tool eigene Regeln und eigenes `can_break`, Drinkable die Farbe normaler Tränke. Shield und Spear warnen, wenn der Rechtsklick schon belegt ist. Custom Look enthält `custom_model_data`.
- **Sign Setup** (`SignSetup`, nur bei Schildern): Vorder- und Rückseite nebeneinander (`ItemSetup.sideBySide`, gleiche Felder wie im Komponenten-Editor, `SignTextEditor`), Seite kopieren (fragt vor dem Überschreiben), `waxed`. Ersetzt die Kacheln „Sign Front“ und „Sign Back“.
- **For this item** (oben, nur passende Items; Code: `ItemShortcuts`): öffnet direkt den Editor der Komponente, die das Item ausmacht. Erscheint auch, wenn das Item die Komponente schon hat.
  - Spielerkopf `profile`, Buch und Feder `writable_book_content`, beschriebenes Buch `written_book_content`
  - Rakete `fireworks`, Feuerwerksstern `firework_explosion`, Tränke und getränkter Pfeil `potion_contents`, Eintopf `suspicious_stew_effects`, unheilvolle Flasche `ominous_bottle_amplifier`
  - Banner/Schild `banner_patterns`, Lederrüstung/Wolfsrüstung `dyed_color`, Rüstung `trim`
  - Karte `map_decorations`, Kompass `lodestone_tracker`, verzaubertes Buch `stored_enchantments`, Eimer mit Mob `bucket_entity_data`
  - Krug `pot_decorations`, Wissensbuch `recipes`
  - Blöcke werden über den Code des Spiels gefiltert, nicht über Item-Listen: eine Probe-Block-Entity pro Item zeigt, welche Komponenten der gesetzte Block liest. `container` (Container-Blöcke, Krug, Bücherregal, Lagerfeuer, Regal), `container_loot` (RandomizableContainer), `lock` (BaseContainerBlockEntity), `sign_text_front`/`_back` (SignBlock, auch hängende Schilder), `block_state` (alle Block-Items mit Eigenschaften, steht als letzte Kachel)
  - Bündel `bundle_contents`, Armbrust `charged_projectiles`, Karte `map_id`, Spielerkopf `note_block_sound`, Schild `base_color`, Gemälde `painting_variant` (Popup `PaintingPickerScreen` mit Bildern, Suche nach Titel, Künstler und Größe)
  - Eimer: Axolotl `axolotl_variant`, Tropenfisch `tropical_fish_pattern`/`_base_color`/`_pattern_color`, Lachs `salmon_size` (auch auf den Spawn-Eiern)
  - Spawn-Eier: alle Varianten, Farben, Halsbänder und Stimmen des Mobs (`cat/variant`, `wolf/collar`, `cow/sound_variant` …), Kissen `cushion/color`
  - Nur wenn als Standard vorhanden: Ziegenhorn `instrument`, Schallplatte `jukebox_playable`, Bannervorlage `provides_banner_patterns`, Scherbe `provides_pottery_pattern`, Trim-Material `provides_trim_material`
  - Neue Katalog-Vorlagen mit gültigen Startwerten für die Varianten-Kacheln
  - Spawn-Eier („Spawned Mob“), Rüstungsständer, Rahmen, Boote/Minecarts („Vehicle“) und andere platzierte Entities wie Gemälde und Kissen („Placed Entity“) öffnen direkt das Entity Studio; immer nur die Kachel, die zum Item passt.
  - Mob-Eimer („Bucket Mob“) öffnen das Entity Studio mit nur den Werten, die das Spiel beim Ausschütten übernimmt (KI, Leuchten, Gesundheit, …).
  - Kacheln wie Attribute oder Verzauberungen zeigen „✔ Edit“ nur, wenn die Komponente wirklich Inhalt hat.
- Unbekannte Konsum-Effekte (z. B. `play_sound`) bleiben beim Bearbeiten erhalten.
- Weggelassen wurde „Unendliches Essen“ über `use_remainder`, weil die Vorlage sich selbst enthalten müsste.

## Sound Studio (`ui/sound/SoundStudioScreen`)

Ersetzt jede Sound-Auswahl (alle Listen aus `Choices.sounds()`, erkannt am Typ `Choices.SoundList`; dazu der Knopf „♪ Sound Studio…“ bei `note_block_sound`): `break_sound`, Verbrauchs- und Anlege-Sounds, Block-/Lanzen-Sounds, Quick Setup.

- Links alle Sounds der Registry plus Sounds, die nur Ressourcenpakete definieren; „Use typed ID“ für beliebige IDs.
- Rechts die Dateien des Sounds als Varianten (verschachtelte Event-Verweise aufgelöst, Accessor `WeighedSoundEventsAccessor`), mit Gewicht, Lautstärke und Tonhöhe aus der `sounds.json`. Passen nicht alle Varianten in die Zeile, blättern `<` und `>` seitenweise.
- Wellenform (Spitzen pro 1/200 s), Länge, Mono/Stereo, Abtastrate; Klicken oder Ziehen springt, Abspielmarke und Zeit unter dem Mauszeiger.
- Wiedergabe direkt über OpenAL (`SoundPreviewPlayer`), weil die Sound-Engine nur von vorn abspielen kann: ⏮, −1 s, ▶/⏸, +1 s; Leertaste, ←/→ (Shift: 5 s), Pos1. Tonhöhe 0,5–2 nur als Vorschau, mit der Länge bei dieser Tonhöhe. Lautstärke: Wert aus der sounds.json mal „Master“.
- Dekodieren im Hintergrund (`SoundClips`, Minecrafts `JOrbisAudioStream`), Cache bis ca. 40 Mio. Samples. Fehlt die Datei auf dem Client, kommt ein Hinweis statt Wellenform.

## Entity Studio (`ui/EntityDataStudioScreen`, Paket `entity`)

- Zusätzliche Spawn-Eier (`SpawnEggs`, Einstellung „All spawn eggs“) am Ende des Creative-Tabs für jede beschwörbare Entity ohne eigenes Ei: Hühner-Eier mit anderem `entity_data` und `item_name`, funktionieren also auch ohne die Mod. Displays haben einen Startinhalt. Was ein Ei wirklich spawnt, steht klein in der Ecke (`SpawnEggPictureMixin`, auch bei selbst geänderten Eiern); die ID der Entity zeigt der Tooltip unter dem Namen (nicht als Lore gespeichert); die Suche findet sie über die Entity-ID (`block_display`), nicht als „chicken“.
- Auswahl der Entity („Spawns“, `MobPickerScreen.allTypes`): jede Entity als drehbares 3D-Bild, gezeichnet wird nur das Sichtbare; was das Spiel nicht zeichnet (Marker, Interaction, Blitz, Magierzähne …), zeigt sein Icon.
- Eigene Felder für Block-, Item- und Text-Displays (Tabs Display: Inhalt, Texthintergrund, Deckkraft; Transform: Ausrichtung zum Spieler, Größe, Drehung, Versatz – Blöcke wachsen und drehen sich um ihre Mitte; Effects: Licht, Leuchtfarbe, Schatten, Sichtweite, weiche Bewegung), Interaction und gezündetes TNT. Text Displays können alles aus Text Studio außer Klick und Hover; Score und Selector löst der Server beim Spawnen auf.

Formular für `entity_data` mit Tabs pro Bereich und 3D-Vorschau rechts (Drehen und Kippen per Ziehen um die Körpermitte, Doppelklick setzt zurück; „Glowing“ zeigt die Umrandung in der richtigen Farbe, eigener Shader in `EntityOutline`; liest die Maustaste auch direkt über SDL, falls andere Mods die Zieh-Ereignisse abfangen). Bei Spawn-Eiern wählt „Spawns“ den Typ. Felder stehen als Tabelle in `EntityFields`; ob ein Feld passt, entscheidet eine Probe-Entity des Typs (`EntityProbe`), die auch die echten Standardwerte liefert. Gespeichert werden nur Werte, die vom Standard abweichen; Auswahlfelder haben „Default“ (Schlüssel entfernt, das Spiel entscheidet beim Spawnen).

- Allgemein: Name (Text Studio), Name immer sichtbar, Leuchten, Lautlos, Ohne Schwerkraft, Unverwundbar, Brennt optisch, Tags, Team, Blickrichtung (Mobs, Displays, Mannequin)
- Living: Ausrüstung (Popup `EquipmentScreen`: Slots wie ein Körper angeordnet, auf kleinen Bildschirmen zwei Reihen, nur Slots, die der Typ nutzt; Inventar-Steuerung, verschachtelter Inspector; bei Mobs Drop-Chance mit Presets pro Slot oder für alle Slots zusammen, beim Rüstungsständer Sperre pro Slot), Effekte (Potion Studio im Modus „nur Effekte“), Gesundheit, Basiswerte Größe, Max. Gesundheit, Tempo, Rückstoßresistenz, Angriffsschaden (Standardwerte aus den Attributen des Typs, `EntityProbe.attribute`)
- Mob: Ohne KI, Despawnt nie, Hebt Items auf und Linkshänder (Default/Nein/Ja, weil das Spiel würfelt), eigene Drops (`DeathLootTable`), Alter (Baby bleibt/wächst, Erwachsen; nur bei Typen, die es speichern)
- Rüstungsständer: Unsichtbar, Klein, Arme, Ohne Bodenplatte, Marker, Slots sperren (alle Slots), Pose als Vorlage und im Pose Studio (`PoseScreen`: Körperteil wählen, X/Y/Z-Regler mit Live-Vorschau, Spiegeln, Arme an/aus)
- Rahmen: Item (Item-Feld), Drehung, Unsichtbar, Fixiert, Drop-Chance
- Mannequin: Profil (gleiches Formular wie Spielerkopf, `ProfileForm`; ein neuer Besitzer ersetzt auch einen eingefügten Skin), Skin-Teile, Haupthand, Pose, Unbeweglich, Beschreibung. Der Skin lädt auch in der Vorschau (Mixin `ClientMannequinMixin`, weil Vorschau-Entities nie ticken)
- Minecart: Block im Wagen (über den Codec des Spiels gespeichert, 26.3 heißt der Schlüssel `id` statt `Name`), Blockhöhe, TNT-Zündzeit und Sprengkraft; Minecarts und Boote mit Truhe oder Trichter: Items oder Loot-Tabelle
- Tiere: Tame (Pferdeartige), Truhe mit Inhalt (Esel, Maultier, Lamas), Sitzen (Wolf, Katze, Papagei), Besitzer (auch Nautilus; beim Wolf mit 40 Leben), Kaulquappe bleibt Kaulquappe
- Weitere Mobs: Kupfergolem (Oxidation, Wachs), Enderman (Block), Phantom (Größe), Ghast (Sprengkraft), Bogged (geschoren), Piglins und Hoglins (keine Verwandlung, Jagd), Ozelot (zutraulich), Vindicator (Johnny), Endkristall (Bodenplatte)
- Werte, die andere brauchen, schreibt das Studio mit: Slime-Größe mit leerer Attributliste und passendem Leben, Villager-Beruf mit `Xp:1`
- Noch offen: Villager-Trades (`Offers`, eigenes Studio), weitere Attribute, Locator Bar, Area Effect Cloud, Posen (halten oft nur ohne KI)
- Varianten: Wolf, Katze, Schwein, Kuh, Huhn, Frosch, Zombie-Nautilus, Schaf, Pferd, Lama, Papagei, Axolotl, Kaninchen, Fuchs, Mooshroom, Panda, Schleim/Magmawürfel, Creeper, Dorfbewohner, Shulker, Ziege, Schneegolem, Eisengolem, Lachs (Größe), Tropenfisch (Muster und beide Farben), Gemälde, Kissen. Damit hat jede Varianten-Komponente ein Feld (Test `checkLooks` in `EntityFieldsTest`); ist nur die Komponente gesetzt, zeigt das Feld ihren Wert mit „(from item)“ und die Auswahl beginnt mit der eigenen Zeile „Keep from item: …“.
- Varianten-Komponenten auf passenden Items haben oben einen breiten Knopf „Open Entity Studio…“. `entity_data` wird nach den Komponenten angewendet und gewinnt; setzt es einen anderen Wert, entfernt ein gelber Knopf ihn dort (`ItemLook`)
- Regressionstest nach Minecraft-Updates: `EntityFieldsTest` (`runClientGameTest -Pshots=fields`) setzt jedes Feld auf jedem Typ, lädt und speichert die Entity und meldet Werte, die nicht zurückkommen.
- Beim Speichern entfernt: `Pos`, `Motion`, `UUID`, `Passengers`; bei Rahmen/Gemälde `block_pos`/`Facing`/`facing`, beim Rüstungsständer `Rotation` (sonst wird die Entity verschoben oder gar nicht platziert).

## Slots (`SlotScreen`, `SlotBoard`, `ItemPalette`)

Alle Stellen mit Itemstacks bedienen sich gleich, wie das Kreativ-Inventar: Container/Bündel/Projektile (`ItemListStudioScreen`), Ausrüstung, Einzel-Items (`ItemSlotScreen` über `FormBuilder.item`: `use_remainder`, `sulfur_cube_content`, Rahmen-Item, „Leaves behind“ in den Food-Setups (jetzt ganzer Stack statt nur ID), Hover-Item im Text Studio).

- Unten Reiter „Inventory“ (Kopie nehmen, Ablegen schreibt ins echte Inventar, nur Kreativ/OP; daneben Rüstung und Nebenhand, bei wenig Breite als Reihe darunter; Rüstungsslots fassen ein Item) und „Search“ (Inhalt des Kreativ-Suchtabs, Tränke und Bücher inklusive).
- Klick nehmen/ablegen/tauschen, Rechtsklick Hälfte/eins, Shift-Klick auf die andere Seite (Ausrüstung: zuerst der passende Slot, `SlotBoard.quickKey`), Mittelklick voller Stapel, Strg + Mausrad Anzahl (bis zur Stapelgröße, `max_stack_size` nur im Editor), Q/Entf leeren, Klick außerhalb des Fensters legt das Item am Cursor dorthin zurück, wo es herkam. „?“ oben zeigt die Steuerung.
- Aus dem Inventar genommene Items lassen einen Schatten im Slot: in ein Feld = Kopie, auf einen anderen Inventar-Slot = verschieben, zurück auf den Schatten = zurücklegen.
- Mülleimer neben der Suche zerstört das Item am Cursor (aus dem Inventar auch dort); mit leerem Cursor öffnet er ein Popup „Recently destroyed“ zum Zurückholen (bis Minecraft geschlossen wird).
- Rechts: Item, Anzahl, „✎ Components…“ (verschachtelter Inspector, beliebig tief), Clear.
- Test: `-Pshots=slots`.

## Inventar-Werkzeuge (`ContainerTools`, alle Inventare und Container)

- Entf (umbelegbar, „Delete item in inventories“) löscht den Stapel unter der Maus; Strg + Mitte nimmt ein Item, Shift + Mitte kopiert einen vollen Stapel ins andere Inventar, Strg + Shift + Mitte ein Item. Strg + Mausrad über einem Stapel des eigenen Inventars ändert im Kreativmodus die Anzahl (bis zur Stapelgröße), in jedem Inventar-Bildschirm.
- Mülleimer neben dem Fenster (Einstellung „Inventory trash can“: Slot, nur Icon, aus), Popup mit den zuletzt gelöschten Items (bis zum Beenden des Spiels, steht unten im Popup). Verhält sich mit Item am Cursor wie Slots: ablegen, auffüllen, tauschen (`SlotBoard.putDeleted`, für beide Popups); Shift+Klick legt sie zurück ins Inventar.
- Knopfspalte links vom Fenster (`ContainerTools.buttonX`; rechts zeigt Minecraft die Effekte, nur bei offenem Rezeptbuch weicht sie dorthin aus), von der Hotbar aufwärts: Bücherregal, Mülleimer, Steuerung (`Info`, Einstellung `controlsButton`, Icon `controls.png`). Bedienungs-Tooltips (hier, Library, Editoren, Map Marker Studio, Chat-Knopf; `StyledButton.withHelp`, `HelpText.show`) zeigen gezeichnete Tasten und Mäuse (`ui/HelpText`). Rechtsklick auf einen der Knöpfe öffnet ein Menü (`ui/PopupMenu`): Einstellungen, Knopf ausblenden, gelöschte Items leeren, Vollbild; ist die Steuerung ausgeblendet, holen die anderen beiden Menüs sie zurück.
- Im Kreativmodus öffnet die Inventartaste erst `InventoryScreen`, dessen `init()` das Kreativinventar öffnet; `AFTER_INIT` kommt dann zuletzt für den schon ersetzten Bildschirm und wird ignoriert. Über den Popups zeigt das Inventar darunter keine Tooltips (`coversMouse`).
- Kreativ oder OP (Kopieren nur Kreativ). Container-Slots werden über einen freien Inventar-Slot geleert, weil nur das eigene Inventar direkt geschrieben werden kann.
- Test: `-Pshots=slots` (in einer Kiste); im Test kommen Strg/Shift nicht bei Mausklicks an, daher ruft er den Handler direkt auf.

## Item-Bibliothek (`library/`)

- `Library`: Ordner (`Folder`, in der Datei weiter `shelves`) mit festen Plätzen in 9er-Reihen (Reihen benennbar), dazu „Unsorted“ für Items ohne Ordner, in `config/itemstudio-library.json` (registerunabhängig wie die Zwischenablage; auf einem Server Unbekanntes bleibt erhalten und wird als „?“ gezeigt). Je Item Suchwörter (nur für die Suche), Datum, Herkunft und frühere Versionen. Rückgängig über Schnappschüsse der ganzen Bibliothek (20 Schritte, nur Sitzung); deshalb Ordner immer über id/Platz ansprechen, nie Objekte festhalten. Dateien der ersten Fassung (Tags, Hotbars) werden übernommen, das Original bleibt als `itemstudio-library.v1.json`. Ohne Datei entsteht einmalig der Ordner „Start here“ (`addStart`): fünf Items mit Bedienhinweisen und eine Beispiel-Hotbar; gelöscht kommt er nicht wieder.
- „Vanilla Hotbars“ (`Library.vanilla()`, id -1, nie in der Bibliotheksdatei): Live-Ansicht der neun Hotbars aus `hotbar.nbt`, immer da und nicht löschbar. Geschrieben werden nur geänderte Plätze als Rohdaten (`HotbarAccessor`), Unbekanntes bleibt erhalten; vor der ersten Änderung je Sitzung Sicherung nach `config/itemstudio-hotbar.backup.nbt`, eine unlesbare Datei wird nicht überschrieben. Strg + Mausrad ändert in allen Ordnern außer „Replaced hotbars“ die Anzahl (`Library.countWheel`; am selben Item eine Änderung, auch mit Pausen). Rückgängig merkt sich die betroffenen Plätze und lässt inzwischen mit C + Zahl neu Gespeichertes stehen. Keine Suchwörter, Versionen und Reihennamen; Items daraus werden kopiert statt verschoben. Wird eine belegte Hotbar ersetzt (Bibliothek oder C + Zahl, `CreativeModeInventoryScreenMixin`), kommt die alte in den festen Ordner „Replaced hotbars“ (id -2, unter den Vanilla Hotbars; je Zeile „Restore“ (zeigt beim Darüberfahren die jetzige Hotbar an diesem Platz) und „×“, „Empty“ unten; Einträge älter als 30 Tage werden beim Spielstart gelöscht), sofern kein Ordner diese Reihe schon hat.
- Teilen („Export…“ im Ordner- und Itemmenü): Text (`itemstudio-folder:1:` / `itemstudio-item:1:`, gepacktes JSON) in die Zwischenablage oder als Textdatei (`ShareFile`, Dateidialog von SDL). „Import“ unter dem „+“ liest beides, dazu `/give`-Befehle und Items in Befehlsschreibweise, auch mehrere Zeilen (`Library.importAny`); Items kommen in den offenen Ordner.
- Eine Reihe laden macht die Hotbar gleich der Reihe, auch leere Plätze (wie Vanilla); Eigenes wandert in freie Inventarplätze, nur bei vollem Inventar oder wenn die Bibliothek das Item schon hat, zu den gelöschten Items des Mülleimers.
- „Copy to vanilla hotbar“ zeigt die neun Hotbars mit ihren Items, unter der Maus die neue Reihe.
- Items, die der Server nicht kennt, zeigen „?“ und den Grund im Tooltip; „Repair…“ öffnet ihre Daten im NBT Studio (`Library.repair`).
- `SaveToLibraryScreen`: Popup hinter „Save to Library…“ im Inspector; ein Klick auf einen Ordner speichert, unten legt „Create“ einen neuen an.
- `LibraryPanel`: eine selbst gezeichnete Oberfläche für alle Orte (Ordner, Suche, Menüs, Raster); der `Host` stellt Cursor und Shift+Klick-Ziel. Schmal (< 202 px) entfällt die Ordnerspalte, dann nur die Liste hinter dem Ordnernamen. Eigene Ordner zeigen ein Ordnersymbol mit zwei Buchstaben; Farbe (16 Farbstoffe), Buchstaben oder ein Item statt des Symbols im Ordnermenü (`FolderLook`). „Unsorted“ und „Vanilla Hotbars“ sind graue Ordner mit Fragezeichen bzw. Grasblock. Je eine Linie trennt sie von den eigenen Ordnern. Änderungen im Raster gelten sofort, einen Speichern-Knopf dafür gibt es bewusst nicht. Je Reihe ein Knopf: der grüne Pfeil lädt sie in die Hotbar, bei leeren Reihen speichert der blaue die Hotbar dort. Unter der Maus zeigt der grüne Pfeil (oder „Load“ im Menü) die Reihe schon in der Hotbar (`Host.previewHotbar`, geänderte Plätze grün umrandet), der blaue (oder „Replace“) die Hotbar in der Reihe; beides nur gezeichnet. Eine belegte Reihe ersetzt nur das Menü der Reihennummer; Ziehen der Nummer tauscht Reihen oder verschiebt sie in einen anderen Ordner. Ein aufgenommenes Item hinterlässt einen Schatten und wandert im selben Ordner; aus „Unsorted“ wandert es auch in eigene Ordner (dort liegt also nur Uneinsortiertes), sonst wird es kopiert. Das Menü von „Unsorted“ entfernt Items, die schon in Ordnern liegen, oder leert es ganz.
- Orte: `LibraryPopup` (jedes Inventar, Creative oder OP wie der Mülleimer; Bücherregal-Knopf links vom Fenster (wie der Mülleimer im Stil des Rezeptbuch-Knopfs, `ContainerTools.button`; bewusst frei schwebend, weil Fensterränder je nach Mod und Resource Pack verschieden sind), verdeckt nie die Hotbar; verdeckt es das Fenster, schließt es sich mit einem Item am Cursor, sobald die Maus es verlässt), Palette-Reiter „Library“ in den Editoren, `LibraryScreen` (Vollbild mit Inventar und Suche rechts), Knopf im Inspector (speichert in „Unsorted“).
- Mausrad: Strg + Rad ändert überall die Anzahl (Slots der Studios und Bibliothek, Kreativ- und Container-Inventare), nur bis zur Stapelgröße; nur das Count-Feld im Hauptmenü geht darüber hinaus und setzt `max_stack_size`. Das normale Rad scrollt immer.
- Einstellungen (`ModConfigScreen`): Tabs General, Inventories (inkl. Library), Text Studio; je Zeile fetter Name, eine kurze blasse Beschreibung (Einzelheiten im Tooltip der Zeile) und rechts nur der Schalter (`ToggleSwitch`, Werteknopf oder Knopf), scrollt bei kleinen Fenstern. Schalter: Close after apply, Edit in Survival (OP), Fit tooltips (`fitTooltips`, Tooltip-Mixins), Mülleimer, Strg + Mausrad (`inventoryCountWheel`), Mittelklick-Kopieren (`inventoryMiddleClick`), ID-Suche (`idSearch`), Library-Knopf (`libraryButton`), Chat-Knopf; Knöpfe für Steuerung, Bibliothek und Exportformate. „Item Studio enabled“ ist ein echter Hauptschalter (alle Funktionen inkl. Suche, Tooltips, Chat-Knopf). Entfernt: „Creative packet“ (im Creative wird immer das ganze Item gesendet) und „Show default components“ (der Inspector merkt sich seinen Filter).
- Tasten: „Save item to library“ (L, in Inventaren und Editoren), „Open item library“ (ohne Standardbelegung).
- Test: `-Pshots=library` (`LibraryTest`).

## Noch offen

- Paper-Server: noch nicht getestet, welche Entity-Daten für Nicht-OPs ankommen.
- Die rechten Bereiche einiger Studios scrollen nicht (z. B. Attribute-Formular, ca. 230 px hoch).
- `debug_stick_state`. `additional_trade_cost`, `creative_slot_lock` und `map_post_processing` benutzt das Spiel nur intern (nicht speicherbar, nicht in Befehlen), daher blendet der Mod sie überall aus (`ComponentCodecHelper.isInternal`). `map_color` gibt es in 26.3 nicht mehr.
- Potion Studio: der versteckte Effekt (`hidden_effect`) einer `MobEffectInstance` geht beim Bearbeiten verloren (war vorher auch so).
- Nichts davon wurde im Spiel getestet, nur kompiliert.

## Hinweis bei unpassenden Items

Viele Komponenten liest das Spiel nur bei bestimmten Items (Klasse des Items, Block, Entity oder Tag). `ItemLimits` kennt sie und
zeigt über dem Editor einen gelben Hinweis, wenn die Komponente auf dem Item nichts bewirkt. `-Pshots=fields` prüft, dass kein
Item für seine eigenen Standard-Komponenten einen Hinweis bekommt.
- Startwerte beim Hinzufügen (`ComponentCatalog`): der Wert, den das Spiel ohne die Komponente benutzt, sonst der von Vanilla-Items; keine erfundenen Beispiele. Reine Auswahl (Varianten, Farben, Trim, Schadensart, Gemälde, Lied …) beginnt mit „Choose…“ und ändert das Item erst nach der Wahl (`startsUnset`, `EditorModules.isChoice`). Was das Item von sich aus hat, kommt nach dem Entfernen mit seinem eigenen Wert zurück. Prüfung: `DefaultsTest`.
- Mehrfachauswahl (`Several`, `PickerScreen.openSeveral`, `FormBuilder.severalDropdown`): Listen werden mit Haken gewählt, „Apply“ übernimmt alles auf einmal. Schon vorhandene Einträge behalten ihre Einstellungen (`Several.merge`). Benutzt für HolderSets, `can_break`/`can_place_on`, erlaubte Entities, Rezepte, Verzauberungen, Effekte (Trank, Suppe, Consumable, Setups) und Feuerwerksfarben. Nicht für Listen, in denen die Reihenfolge oder Wiederholungen zählen (Banner-Ebenen, Tool-Regeln, Custom Model Data).
- Presets von `compostable`, `cooking_fuel`, `brewing_fuel`: nur die zum Feld passenden, mit Wert (Chance, Ticks, Items) und den Vanilla-Items, die sie benutzen; Werte stehen in `NewComponentModules.PRESETS` und müssen nach einem Update mit `data/minecraft/context_*_provider` verglichen werden.
- Listen mit Bildern oder Schadensarten scrollen, indem ihre Widgets verschoben werden (`ScrollPane.move`), nicht durch Neubau: sonst reißt das Ziehen der Scrollbar ab.
- Hörweite von Sounds (`{sound_id, range}`, Klasse `Sounds`): Feld „Range“ im Sound Studio überall, wo der Server den Sound verschickt. Ohne Wirkung und deshalb ohne Feld: `break_sound`, `hit_sound` von `kinetic_weapon` (spielt jeder Client selbst) und `note_block_sound` (speichert nur eine ID).
