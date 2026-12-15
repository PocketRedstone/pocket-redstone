![Pocket Redstone](assets/banner.png)

# Pocket Redstone

**Controller-first Minecraft for handheld PCs.** Play Java Edition on a Legion Go, Steam Deck, ROG Ally or any controller without reaching for a keyboard or mouse. That includes chatting, running server commands, sorting chests, and using your other mods.

Pocket Redstone is a Fabric mod built on [Controlify](https://github.com/isXander/Controlify) by isXander. It keeps everything Controlify does and adds the parts a handheld player runs into every session.

## Features

### Works out of the box
- Picks your handheld's built-in controller by itself. Handhelds often show the same controller to the game several times; Pocket Redstone keeps the best one and hides the copies.
- No mapping screen and no setup. If several controllers are connected, gamepads come first.

### Chat and server commands
- **Flower keyboard:** the left stick picks a petal and the face buttons type its four characters. Start sends.
- **One suggestion strip:** server suggestions (commands, item names, players) and word suggestions show in the same place. Flick the right stick to pick one, or press Y for the first.
- **Read chat (RB):** scroll back through chat with the right stick and open its clickable links, such as server menus, teleports and websites.
- **Command wheel:** press LB in chat to pin a command. Hold d-pad up in game to open a wheel of your pinned and most used commands, kept separately for each server. A pinned command that ends in a space opens chat with it typed, ready for the last word.
- **Command list (View):** lists every command the server offers. D-pad up and down go through your chat history.

### Menus
- LT and RT page up and down through long lists.
- A on a world or server plays or joins straight away, and Y edits a world.
- Sliders speed up the longer you hold a direction.
- The keyboard starts on numbers when you type a server address.

### In game
- **Hotbar:** tap RB for the next slot, or hold RB for a hotbar wheel. Either stick picks.
- **Action wheel (d-pad right):** two new pages.
  - *Mod Keys* lists every key from your other mods that has no controller button, so you can use them without setting anything up.
  - *Hands-free* keeps attacking or using for you, for farms and long mining runs. It stops when you press the trigger or open a menu.
- **Zoom-aware look speed:** when a zoom mod narrows your view, the right stick slows down to match, so aiming stays steady.

### Inventories
| Control | What it does |
| --- | --- |
| Left stick | Hops from slot to slot. View switches to a free cursor. |
| Hold A and move | Spreads the stack you're holding evenly across the slots you pass |
| Hold X and move | Places one item in each slot you pass |
| Tap A twice | Gathers every matching item into the stack you're holding |
| Hold Y and move | Moves every slot you pass to the other inventory |

### Other mods
- **[Xaero's World Map](https://modrinth.com/mod/xaeros-world-map):** open it from the Mod Keys page. The right stick pans and the triggers zoom.
- **[ShulkerBoxTooltip](https://modrinth.com/mod/shulkerboxtooltip):** box contents show when you hover over a shulker box. Hold R3 (click the right stick) to see the full grid.
- Everything Controlify supports, including Sodium, Iris and Simple Voice Chat.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3.
2. Add [Fabric API](https://modrinth.com/mod/fabric-api) and [YetAnotherConfigLib](https://modrinth.com/mod/yacl) to your `mods` folder.
3. Download Pocket Redstone from [Releases](https://github.com/PocketRedstone/pocket-redstone/releases) and put it in your `mods` folder.
4. If you have Controlify installed, remove it. Pocket Redstone replaces it, and mods that support Controlify work with Pocket Redstone too.

Your Controlify settings carry over.

## Devices

Pocket Redstone is developed and tested on a Lenovo Legion Go. Other handhelds and controllers that Controlify supports, including the Steam Deck, ROG Ally, MSI Claw, Xbox, PlayStation and Switch controllers, should work too. If something doesn't, please [open an issue](https://github.com/PocketRedstone/pocket-redstone/issues) and say which device you use.

For the settings and features Pocket Redstone shares with Controlify, see the [Controlify documentation](https://controlify.isxander.dev).

## Building from source

You need JDK 25.

```sh
CI_SINGLE_BUILD=26.3 ./gradlew build
```

The jar is written to `versions/26.3/build/libs`. To run the in-game tests (they open a Minecraft window for a few minutes):

```sh
CI_SINGLE_BUILD=26.3 ./gradlew :26.3:runClientGameTest
```

## Credits and licence

Pocket Redstone is a fork of [Controlify](https://github.com/isXander/Controlify) by [isXander](https://github.com/isXander), who wrote the controller engine it is built on. Please report Pocket Redstone problems [here](https://github.com/PocketRedstone/pocket-redstone/issues), not to Controlify.

Pocket Redstone is licensed under the [GNU LGPL v3.0 or later](LICENSE), the same licence as Controlify.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
