<p align="center"><img src="unity-utility/src/main/resources/assets/unityutility/icon.png" width="112" alt="Unity Client logo"></p>

# Unity Client

[![Total release downloads](https://img.shields.io/github/downloads/unitys6/Unity-client/total?style=flat-square&label=total%20downloads&color=4895ef)](https://github.com/unitys6/Unity-client/releases)

Maintained by [@unitys6](https://github.com/unitys6)

A Fabric mod for **Minecraft Java Edition 1.21.11** built with **Java 21**. Press **Right Shift** to open the ClickGUI.

[Download JAR](https://github.com/unitys6/Unity-client/releases/download/v2.6.1-beta.3/unity-client-2.6.1-beta.3%2B1.21.11.jar) · [Official Discord server](https://discord.gg/KUkHRTR3X4) · [Releases](https://github.com/unitys6/Unity-client/releases) · [Source](unity-utility/src/) · [Installation and module guide](unity-utility/README.md) · [Changelog](unity-utility/CHANGELOG.md) · [License](LICENSE)

## What you can do

- Choose a starter design or import a schematic in **Base Builder**. Preview placement and track progress. **Auto Build (Untested)** may move unnaturally.
- See recent sounds and follow movement paths with **Sound Debug**.
- Arrange the HUD, switch between two ClickGUI layouts, and share settings offline with a **UNITY-** code.

Use Unity only where server rules allow its features.

## Installation

**Cloud configs** · Right Shift → Configs → Online. Preview Performance, Equipment or Quiet HUD before applying. These presets are download-only.

Remove the previous Unity JAR before updating.

Install [Fabric Loader](https://fabricmc.net/use/) 0.18 or newer for Minecraft 1.21.11. Download the Unity Client 2.6.1-beta.3 JAR from Releases, place it in your Minecraft profile’s `mods` folder, and launch the Fabric profile with Java 21.

## Screenshots

| ClickGUI | Active Modules (ArrayList) |
| --- | --- |
| [![Render settings](docs/showcase/ClickGUI.png)](docs/showcase/ClickGUI.png) | [![Active modules on the right of the HUD](docs/showcase/ArrayList.png)](docs/showcase/ArrayList.png) |
| **Base Builder** | **World modules** |
| [![Builder design picker](docs/showcase/Base-Builder.png)](docs/showcase/Base-Builder.png) | [![World tools](docs/showcase/World.png)](docs/showcase/World.png) |

## Build from source

With JDK 21 installed, run `./gradlew :unity-utility:build` from this directory. On Windows, use `gradlew.bat :unity-utility:build`. The JAR goes in `unity-utility/build/libs/`.

## License

Unity Client's original code is licensed under the [GNU General Public License version 3 only](LICENSE). The [Geist font and Lucide icon notices](unity-utility/src/main/resources/assets/unityutility/licenses/) are also included in the JAR. The Gradle wrapper retains its own license.
