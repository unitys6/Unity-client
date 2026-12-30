# Unity Client

A client mod for anarchy servers, for Minecraft 1.21.11 on Fabric. Press **Right Shift** in game for the window. If Unity's Donut Util is installed too, it keeps Right Shift and this one opens with **Right Ctrl**. You can change the key in Minecraft's Controls.

This is a separate mod from Donut Util, with its own jar. ESP and similar features are banned on many servers, DonutSMP included, so use it only where the rules allow it.


## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.18 or newer for Minecraft 1.21.11. It needs Java 21, which Minecraft's launcher already includes.
2. Put `unity-client-2.6.1-beta.1+1.21.11.jar` in your `mods` folder. The Fabric API parts it needs are built in.

## The window

Turn on **Render → GUI Switch** for the dropdown layout. Click GUI Switch again in the Render list to restore the original panel. No shortcut is required. Left-click to toggle a module and right-click for settings. Choose **Halo** under Custom Crosshair for a pink ring that refills with the actual attack cooldown. A full ring means full strength.

Two optional effects are in **Render**. **Focus View** keeps find labels away from the crosshair, shows up to three by default, fades nearby Sus Chunk squares and hides Unity’s HUD while the menu is open. Players and personal marks have separate priority. **Glide Trails** draws two fading lines behind your elytra in third person. You can adjust the colour, width and length. Both start off.

- Categories and tools on the left, modules in the middle, the chosen module's keybind and settings on the right.
- Click a card for its settings, right-click it to switch it, and use the star to keep it on the Overview page.
- Type anywhere to search modules and settings.
- Drag the top edge to move the window, a corner to resize it. It remembers both.
- **Configs** keeps your whole setup in one file: modules, HUD, keys and theme. See [Configs](#configs).
- **Settings** has six themes, your own accent colour, sounds, and profiles for modules, HUD, keybinds and theme. Profiles can be copied to the clipboard and imported from it.

## Modules

| Category | Modules |
| --- | --- |
| Combat | Anchor Macro, Attack Timing, Auto Totem, Blast Damage, Click Statistics, CPS, Crystal Macro, Quick Throw, Target HUD |
| Movement | Auto Elytra Fly, Elytra HUD, Speed Meter, Sprint |
| Render: finding things | Arrows, Base Blocks, Block ESP, Chunk Borders, ESP, Hitbox, Lines Off, Logout Spots, NameTags, Player ESP, Storage ESP, Tracers, Trajectories, Waypoint Rendering |
| Render: camera | Clear View, Farm Boost, Freecam, Freelook, Fullbright, View Model, Zoom |
| Render: looks | Atmosphere, Aura, Block Highlight, Break Animation, Cape, China Hat, Colour Grading, Custom Crosshair, Custom Pearls, Custom Skins, Custom Sky, Custom Totems, Emotes, Enchantment Glint, Focus View, Glass Skin, Glide Trails, Glowing Outline, GUI Switch, Item Glow, Knives, Main Menu, Mirror Ground, Pet, Real Hands, Shockwave, Step Tiles, Totem Skin, Walk Style, Wings |
| World | Amethyst Finder, Base Debug, Block Entity Debug, Bunny Debug, CaveMapper, Hole ESP, Light Debug, Netherite Finder, New Chunks, Ore Sim, Pearl Finder, Seed Compare, Sound Debug, Spawner Highlight, Spawner Notifier, Sus Chunk, Terrain Anomaly Detector, World Alerts, World Finds |
| Player | Armor HUD, Auto Armor, Auto Eat, Auto Fish, Auto Log, Auto Rockets, Auto Sort, AutoTool, Base Builder, Build Progress, Durability HUD, Effects, Encase, Inventory Manager, Inventory View, Item Preview, Online Players, Replenish, Spawner Protect, Speed Mine, Totem Counter |
| Utility | Active Modules, Alert Sounds, Auto Reconnect, Block Inspector, Discord Alerts, Fake Stats, FPS, Hotkeys, Info Bar, Keystrokes, Name Hider, Picture (three of them), Ping, Portal Calculator, Screenshot Manager, View Status, Watermark, World Information |
| Exploration | Activity Watch, Auto RTP, Base Book, Base Hunter, Base Mode, Breadcrumbs, Coordinates, Death Coordinates, DeepScan, Dig Down, Direction, Elytra Finder, Player Detection, Player Finder, Player Radar, Region Map, Seed Finder, Structure Locator, Trail Follower, Underground Map |

No longer in the menu, to keep it short: Anti-AFK, Aspect Ratio, Chest Memory, Inspect, InventoryMove, Look Down, Low Shield, OreWatch, Packet Monitor, PacketSense, Rotation Diagnostics, SafeWalk, Server Health, Shaders, Velocity Test. Inspect is part of Knives now, Low Shield of View Model.

### Freecam

Give Freecam a key in the window. While you fly:

- **Scroll up** to go faster and **down** to go slower, from 0.1x to 10x. The speed and a slider show above your hotbar, and you can move them in the HUD Editor. 1x is 10 blocks a second, about as fast as flying in Creative.
- W, A, S, D fly, Space rises, Sneak sinks, and your sprint key is a boost.
- **Your body keeps doing what you were doing.** Walk, mine, use, sneak or jump while you switch Freecam on, let go of the keys, and it goes on until you come back or switch it off. A key you were holding starts to fly the camera once you've let go of it and press it again. Holding nothing, you just stand there. "Keep going" on the module's page turns this off.
- The camera itself never tells the server anything. If you lose health, you're back in your body at once.

It can only show what the server has sent, so it ends at your render distance. Some servers forbid freecam although it sends nothing.

"Circle a block" (O) takes the camera around the block it looks at. W and S come closer and go away, A and D and the mouse go around faster or by hand, and the same key ends it.

### Base Blocks and Lines Off

**Base Blocks** lights up every block of a base in the chunks you've received: storage, machines, workstations, beds, valuables, redstone, farms and lamps. Each has a line to it, and the whole base stands in a glass box with a label that counts what's there. Blocks count together when they're close, from six of them on or three different kinds. Villages, trial chambers and the like are left out unless "Structures too" is on. What the server hides can't be lit up.

**Lines Off** puts every tracer in the client away, with the arrows around the crosshair and the beams. Give it a key: one press and they're gone, another and they're back. "Put away" chooses what goes; boxes and labels can go too.

### Speed Mine

Under Player, enable **Speed Mine** to shorten the five-tick pause while holding mine. **Break pause** defaults to zero. **Solo boost** adds 50% mining speed by default in a private singleplayer world. It switches off on LAN and multiplayer. AutoTool works independently.

### Activity Watch

In Exploration, turn on **Activity Watch** for uncertain activity. A player who stays visible after leaving Tab can trigger a notice. Some servers routinely change Tab. The optional rank check only reads visible labels and cannot verify permissions.

Enable **Sound Debug** for paired sounds. Activity Watch looks for an unassigned player step and a building or interaction sound within six blocks and five seconds. Its amber marker lasts eight seconds. It cannot identify a person or trigger automatic leaving. The separate **Player Detection** module can add height differences to its notices when both heights are known.

### Player Finder and Player ESP

**Player Finder** marks the nine chunks somebody you can't see is most likely in, in red, with a beam and a line in your own chat. It goes by what the server sends all by itself: blocks being mined or placed underground, sounds, and players who are there one moment and hidden the next. It's a guess, so it says how sure it is and why, and it's never above 95%. If the server sends nothing about somebody, there's nothing to go by.

"Old mobs" goes by numbers: a server counts up with every animal and monster it loads, and sends the number along. One with a number from before you came was there already, so something else keeps its chunk loaded. That's a player, however deep down, or a chunk loader. A frame shows where they can be, with how sure that is. It gets smaller as you move around, and it only works where there are mobs.

**Player ESP** puts red boxes on every player the server shows you, with a health bar and the distance. If the server hides their health, it's worked out from the hits you see, the weapons, armor and enchantments, and has a "~" in front.

### Freelook

- **Freelook**: hold **Left Alt** to look around yourself, let go and you're back. The wheel changes how far away the camera is.

The key can be changed on the module's page.

### Configs

**Online** fetches a read-only list of official HUD presets from unitys.pages.dev when clicked. Performance shows FPS and ping. Equipment shows armor and active effects. Quiet HUD hides those four widgets. Review the changes, choose Apply, then use Go back at the bottom to undo. No files, player names, UUIDs or server details are sent. Cloudflare receives your IP address as part of the request. Local imports and exports are separate.

The Configs page saves everything as it is now under a name, and loads it again with one click. A config doesn't change by itself afterwards: press the disk beside it to save over it.

- **Ready to go:** Base Finding, PvP, Looks, Most FPS, Streamer and Start fresh. They only change what they're about, the rest stays yours.
- **Go back** at the bottom brings back everything as it was before the last one was loaded, also after a restart.
- **Only some of it:** switch off Modules, HUD, Keybinds or Theme beside "Load" and that part stays as you have it.
- **Sharing:** the copy button copies its code, a compact offline code that starts with `UNITY-`. Your friend copies that and presses Import. Older codes still work. Use the file when sending to an older client. Or give them the file from `config/unityutility/configs`: they drop it onto Unity's window. Commands you've typed (Auto RTP, Auto Reconnect) and the words Name Hider covers up are left out, both when you share one and when you add somebody else's.
- **By command:** `.config save Raid`, `.config load Raid`, `.config load pvp`, `.config undo`.

### Base Mode and Base Debug

Base Mode is one switch for everything that finds bases, already set up. Off puts your modules and settings back as they were.

- **Best** (what you start with): every finder on, seen as far as the server sends the land, with a line to every chest, base block, spawner and player. Fullbright, Logout Spots and Base Debug come on as well.
- **Clean**: the same finders with fewer lines and names.
- **Your own**: switches them on and leaves your settings alone.

Too many lines at some point? Give **Lines Off** a key: one press puts all of them away, another brings them back. Trial chambers, villages and other structures aren't marked in any of them.

In **World → Base Debug**, turn on **Compact** for a bearing, horizontal distance, score and up to two nearby clues. Unknown chunks and nearby structures stay visible. **Nearest** follows the closest mark instead of the one you aim at. Scores describe evidence, not a probability.

Base Debug says why a marked place was marked: look at it and read each sign with its points. F9 saves a report to a file, F10 says it isn't a base, and it stays quiet for good.

**Hidden activity** is on by default. When no place is marked, Base Debug can show a direction and height for recent mining near a sound or block use. Both events must be in loaded, hidden ground within eight blocks of each other and half a second to twelve seconds apart. The clue expires after 30 seconds and never creates a base or player marker. A quiet room that the server fully hides stays unknown.

### Bunny Debug

F8 records what the server sends, and F8 again saves it to a file in `config/unityutility/recordings`. It stops by itself after ten minutes or 25 MB. In it are the land as it was sent, blocks, block entities, sounds, light and mobs, all with coordinates. Chat, names, signs and the server's address stay out of it. It only listens: nothing is sent, held back or changed.

"Bunnies" puts a giant bunny on every sus chunk. Size, fur, hopping and seeing it through walls are up to you.

### Sus Chunk

Turns chunks red where a base may be: one flat square each, on the ground, seen through everything. It goes by blocks only players place, also where the server lists them and hides the block, by plants and amethyst that only grow while somebody lives near, by deepslate somebody turned, by dirt, stone and cobbled deepslate where none of it forms, and by tunnels, square rooms and filled-in holes deep down where no structure is. Click a chunk on the World Intel page for the reasons.

"Square colour" has the red and how solid it is, "How deep" puts them down into the land, and "Where they lie" can have them all at one height instead. "Names" and "Boxes and lines" show more. "Look" has the old purple sheets of light, which go by a score.

Containers packed side by side count as a base: three where no structure is near, five next to a trial chamber or another structure. Structures scatter theirs, except mansions, which are left out of this. Block changes count only underground, so a village isn't suspicious because of its villagers. While you or your Freecam are underground, the sheets show through the rock.

It goes by what the server has sent, so on servers that hide what's underground until you're close, a base can only show once you are.

### Spawner Highlight

On from the start. Boxes every monster spawner in the chunks you've received, through walls, with the mob it makes, the distance and the height. Spawners standing together share one name. Trial spawners have their own colour. Some servers list a spawner and leave out its block: those show with corners only, and "hidden by the server" beside the name.

### Spawner Protect

Choose under "Then" what happens when somebody not on your ignore list comes near: a warning, leaving the server, or "Mine and leave". For that one stand so that the spawners and an ender chest are within reach, with a pickaxe in your hotbar, on a server where mined spawners drop. It mines them one by one, puts them into the ender chest and leaves. In ordinary Minecraft spawners drop nothing: it notices after the first one, stops and leaves.

It plays for you while it does this, and many servers don't allow that. Nothing here hides it from an anti-cheat.

### Storage ESP

"Light up" decides what shows. "All" is every chosen container in the chunks you've received, seen or not. "In view" and "Seen" go by what you've had in sight. Containers the server listed without their block have corners only. "Tracers" draws thin lines to the nearest ones, 20 unless you change "Most tracers".

### Underground Map

The Underground page's map as a small box on your screen. Drag it where you want it, like the rest of the HUD. It shows what the server sent below ground, clues, sus chunks and players. What belongs to trial chambers and the like is left out, unless "Nature's own" is on.

### Auto RTP
Sends the command you set (`rtp`) and looks at what arrives. "Hunt around" also goes through the land around each place first. It stops at hidden blocks below the height you choose, or where players have been, and tells you the coordinates. "Go on" carries on. If the command opens a menu, set "Menu slot".

### Base Hunter
Switch it on where you want to start. It goes far and straight through new land, starting where you look, then bends off in another direction, and stops at a base: hidden blocks, packed storage or blocks only players place. "Way length" says how far it goes before it bends. "Route" can also be patches, which leave nothing out near the start but turn all the time. "Go on" carries on with the search. "Spacing" is how far apart its lines are; up to twice the server's view distance leaves nothing out. "Way" chooses between walking and flying. Flying works best in the open; under the Nether's roof it manages only short hops, so "Auto" walks there. Closed doors count as walls.

### Elytra Finder
Marks End ships from their shape as soon as the server sends them. The elytra's item frame shows up only when you're close. "Travel there" goes to the nearest ship and searches the outer End when it knows of none. "Stop at each" waits for you there, and "Take it" takes the elytra out of the frame. Once Seed Finder has the world's seed, typed in or worked out, it goes straight from ship to ship instead of searching.

Both travel on foot, or with an elytra and rockets if you have them. They don't dig or build, so on an island with no way off they stop and say so. Press a movement key and you're in charge again. They go on while the menu, the HUD editor or the pause menu is open, and wait in chests, in your inventory and while you type ("Goes on behind windows" in the settings). They play for you, some servers ban that, and nothing hides it from an anti-cheat.

### Pearl Finder, New Chunks and Seed Finder
Pearl Finder marks pearls that stay in place and aren't yours. New Chunks tells fresh ground from old where it can, and says nothing where it can't. Seed Finder needs about seven pyramids, temples, huts or igloos you've loaded; what it marks is calculated from the seed, and the biome still decides if it's there.

### Ore Sim

On a vanilla 1.21.11 world where you have permission, enter the full world seed in **Exploration → Seed Finder → Seed**. Turn on Seed Finder, **World → Seed Compare** and **World → Ore Sim**. Wait for Seed Compare to check at least six chunks. Diamond is selected initially.

In **World → Seed Compare → World Generation Version**, choose **Current** (1.21.11, default) or **Legacy** (experimental 1.20.1 ore placement). Legacy skips the medium diamond pass and adjusts the random seed index for later underground ore features. Terrain, caves and biomes still use 1.21.11. Switching profiles restarts comparisons. Use the setting for the chunks you are checking, as different areas can have different generation histories.

Select diamond, emerald, gold, iron, redstone, lapis, copper, coal, quartz or ancient debris. Gold includes Nether gold. The range defaults to 32 blocks and can be set from 8 to 64. Colored outlines mark up to 128 nearby predicted locations in loaded chunks.

These estimates reflect original world generation. Mining, replaced blocks, custom terrain and version changes can make them inaccurate. The End has no ore predictions.

### Seed Compare and Structure Locator

Both need the world's seed, from Seed Finder or typed in its settings, and a world made with this version's normal settings.

**Seed Compare** makes every chunk around you again, exactly as the world did, and shows what's different: blue where ground is gone, orange where something was put. That finds everything ever dug or built, however old. Sus Chunk goes by it too, so natural caves and structures stop standing out. Water, lava, trees and plants change by themselves and are left out. If the land turns out to be another one, it says the seed or the settings are wrong instead of marking everything. On servers that hide the ground, only what's really sent is compared. A seed worked out from structures alone is enough for the Nether and the End; the Overworld needs the whole seed.

**Structure Locator** shows the nearest of what you pick, with exact places: strongholds at their portal room, End cities with a ship, bastions by kind, trial chambers, mansions, villages and more. "Skip visited" moves on to the next once you've been there, and "Go there" travels to it.

### Base Book and Discord Alerts

**Base Book** writes down what World Finds, Base Hunter, Auto RTP and Seed Compare turn up, once for each place. The "Bases" tab on World Intel has the picture, the coordinates, a name and your notes. It takes a better picture once you're near and look at it. Delete one and it isn't written down again by itself.

**Discord Alerts** needs a webhook: in Discord open Edit Channel, Integrations, Webhooks, and copy its address into the module's settings. Whoever has that address can post in your channel. It's kept in `config/unityutility/discord.json`, not in profiles, and shows as dots.

### Auto Elytra Fly, Trail Follower and Dig Down

Auto Elytra Fly takes off when you have an elytra and rockets, and then keeps its height. The mouse or A and D turn it, Space and Shift change the height; use Freelook to only look around. "Fly to" takes coordinates or a waypoint. It circles while the ground ahead hasn't loaded, and lands before the last rocket or elytra is gone.

Trail Follower goes along chunks that are older than the land around them, which is what somebody leaves who travelled there before you. It works where most of the world is new. Dig Down walks to what stands out nearby and digs straight down, three blocks short of it unless you change that.

They steer with the ordinary keys and use ordinary rockets. They still play for you, some servers ban that, and nothing hides it from an anti-cheat.

### Arrows, Hole ESP and Block ESP

Arrows curve out from the crosshair to players, bases, elytras and End ships, also behind you. "Point to" chooses which. Hole ESP boxes holes that go straight down for at least eight blocks, which nature hardly ever makes. Block ESP boxes the blocks you pick; its key adds the one you're looking at.

### Auto Log and Auto Reconnect

Auto Log leaves at the health you choose, when you're down to your last totems, or when you fall out of the world. "Trust a totem" waits while there's one in your hand. It switches itself off afterwards, so that you aren't thrown out again as soon as you're back; "Then switch off" changes that. Leaving in a fight may count as combat logging on some servers.

Auto Reconnect counts down on the screen that says you've lost the connection, with a button to stop it. "Then send" is a command it sends once you're in. It doesn't come back after a ban, a full whitelist or anything else that joining again can't mend.

### Trajectories

Works out the flight the way the game does: 49 blocks away a pearl lands within half a block of the mark. The line turns red when it would hit somebody. A crossbow with Multishot gets three lines.

### Name Hider and Fake Stats

Name Hider writes something else wherever your name would be drawn. "Also hide" takes other words, such as a server's address. What you type is sent as you typed it.

Fake Stats finds the line of the sidebar by its name, such as "Money", and shows your text in the place of the value. "Other lines" takes more, as `Shards=9001, Team=Midnight`. Numbers in chat stay as they are.

Both change only your own screen.

### Knives

Your swords look like a karambit, a butterfly knife or a bayonet, in your own hand. Choose a skin or use a picture of yours, and set how worn it is. Give "Trick key" a key to show it off. Each knife counts what dies after you hit it with that knife. It still hits like the sword it is. With "Cuts" on, the knife stays up after a hit, where Minecraft would lower a sword until the next hit is at full strength; the little bar under the crosshair still shows when that is.

### Hands, totems and pearls

- **Real Hands**: hands with fingers that close around every item and pull the string of a bow or a crossbow, in seven gloves or bare. "Blocky" is Minecraft's own arm. Things sit a little higher than usual, so that the hand on them shows; "Into view" at 0 leaves them where Minecraft has them.
- **Inspect** (in Knives): H shows off what you're holding, in four ways. A knife does its trick instead.
- **Low shield** (in View Model): the shield further down, one height for carrying and one for blocking. It blocks as always.
- **Custom Totems** and **Custom Pearls**: seven styles for the item, a burst of light when a totem pops or a pearl lands, and a ribbon behind a pearl that flies. They're made from your resource pack's own picture.
- **Hitbox**: the box a hit has to land in, in another colour when it's within your reach. It shows it and changes nothing.
- **Glowing Outline**: a gradient glow around your own player in third person.
- **Mirror Ground**: flat ground looks wet and mirrors what's on your screen, and the sky's colour where nothing is.

### Skins, sky and light

- **Glass Skin**: you and your armour made of clear glass with shining edges, in first person too.
- **Custom Skins**: wear any player's skin by their name, or a PNG from `config/unityutility/pictures`. A name is looked up at Mojang, as Minecraft does it for the players around you. Only you see it: others see your real skin.
- **Custom Sky** has shooting stars, and "Planets" puts a giant with rings and a small moon into it.
- **Shaders**: soft shade in corners, shadows of the sun, and light that bright surfaces throw onto what's beside them. They're worked out from what's on your screen, so what's outside of it throws no shadow. Not a shader pack, and no Iris needed.

### Emotes and Walk Style

Hold B, point at an emote and let go. The camera turns to your face and comes back when it's over or you walk away. "Over and over" keeps short ones going. Walk Style has one way to walk and another to sprint, and "How much" mixes it with Minecraft's own.

### Cape, Wings and Pet

**Cape** hangs from your shoulders as cloth and flies up when you run or fall. Choose a design, an emblem, colours and the lower edge, or put your own picture or GIF on it. An elytra you wear goes in its place, as in Minecraft.

**Wings** come in six kinds. They fold while you stand, beat when you jump and spread when you glide. With "In place of the elytra" on, they're drawn instead of it.

**Pet** has twenty-five kinds. Cat, fox, wolf, panda, chick, frog, axolotl, copper golem, creeper, enderman, iron golem, warden and a small you walk; parrot, allay, bee, ghastling and dragon fly. The home-made ones are Tung Tung Tung Sahur, who knocks three times with his bat when you stroke him, Tralalero Tralala, Ballerina Cappuccina, a capybara, a robot, a ghost and a UFO. `art/pets.py` makes their shapes and textures. "Look" has the coats and colours Minecraft knows. Give "Stroke" a key; it also calls the pet when it's somewhere else. One that walks waits below while you fly.

None of these is sent to the server, so other players don't see them, and nothing can hit the pet.

### Your own pictures and sounds

Drop PNG, JPG or GIF files onto Unity's window and they go onto the HUD, up to three at once. They're kept in `config/unityutility/pictures`, and Main Menu, Cape and Knives can use them too. Drop .ogg or .wav files for Alert Sounds; those are in `config/unityutility/sounds`. MP3 and WebP files don't work.

### Auto Totem

Moves a totem from your inventory to your offhand whenever it's missing there. With "Only below health" it waits until you're low, and "Put back" returns what you held before.

### Base Builder

Open the menu, go to **Builder**, choose a design, look at the ground where it should stand and press *Put it here*. Move and turn the outline until it's right, then press *Start*. It needs the blocks in your inventory; the page lists them. A few dirt or cobblestone on top let it reach what's too high.

- It uses your keys, your mouse buttons and your camera, and nothing else. What you couldn't place by hand, it can't either. Press a movement key and you're in charge again.
- `.litematic`, `.schem` (WorldEdit) and `.nbt` files go into `config/unityutility/schematics`, or drop them onto the window. The old `.schematic` format isn't read.
- Have a pickaxe with you. Where a design is closed all around, it takes two blocks out of the wall to get outside, and puts them back. By hand they'd be lost, and it would ask you for two more.
- Water, lava, and blocks that only exist in creative are left for you. The page says how many.
- *Clear the space* takes blocks out that are in the way. It's off to begin with.
- It plays for you. Some servers ban that, and nothing hides it from an anti-cheat.

### Auto Eat, Auto Armor, Auto Fish and Replenish

Auto Eat is on to begin with. "Eat at" sets how hungry you get first, and "Golden apple at health" when it uses one of those; enchanted ones only if you allow it. It waits while you mine or have a screen open. Auto Fish needs a rod in your hand and water in front of you.

They press the ordinary keys and click in the ordinary inventory. They still play for you, some servers ban that, and nothing hides it from an anti-cheat.

### Auto Rockets, Encase and Farm Boost

Auto Rockets makes rockets for your elytra: it cuts sugar cane nearby and leaves the roots, takes gunpowder out of chests, and crafts the paper and the rockets. With four planks it makes a crafting table if there's none, and takes it along again. It says what's missing.

Encase builds around the block you look at: a shell, or a room around a spawner for a mob farm. It uses the blocks in your hand, puts each one against a side it can see and reach, and walks around for the rest. What's missing is outlined.

Farm Boost draws only some of a crowd: where dozens of the same mobs, items, TNT or minecarts are in one place, 16 of each kind are shown. All of them are still there. Players, bosses and anything with a name are always drawn.

### Crystal Macro, Anchor Macro and Quick Throw

Hold right click with end crystals or respawn anchors, or give the macro its own key. It puts down what's needed, one click at a time, and says what's in the way if it can't. Blast Damage shows how many hearts it would cost you and the player beside it. They're ordinary clicks at the pace you set; many servers ban macros, and nothing hides them.

### Auto Sort

Sorts chests, barrels and shulker boxes as you open them, or when you press the "Sort key", middle click to begin with. Without a chest open the key sorts your inventory. The hotbar, armour and offhand stay as they are. Containers with a name of their own aren't sorted by themselves, as server menus look the same.

Auto Totem and Auto Sort use ordinary inventory clicks. They still play for you, some servers ban that, and nothing hides it from an anti-cheat.

### Servers with Grim or a similar anti-cheat

Such a server refuses inventory clicks from anybody who walks or sprints. So Auto Armor, Replenish and food from the inventory wait until you stand still, and Auto Sort clicks at the pace of a hand. **Auto Totem can't get you a new totem while you run there**: it says so once, and tries again when you stand still. SafeWalk sneaks at the edge, because holding you there without sneaking makes such a server push you off.

`custom-grim/` in this repository is a stricter Grim to test against. It catches Auto Totem by its speed, AutoTool by switching in the very tick of the hit, Anti-AFK by its even turns, and InventoryMove. Walking by itself (Trail Follower, Base Hunter, Elytra Finder, Structure Locator and Auto RTP's Hunt), Auto Elytra Fly, Dig Down and Auto Fish set off nothing there. They still play for you, so a server's rules or somebody watching may stop them.

### Light Debug

**Maximum Y** limits lamp and light peak markers. It leaves cave shading alone. **Storage ESP** has a **Data only** filter in All mode for containers listed without their matching block. **Amethyst Finder** can show young geodes without sending growth alerts. **Seed Compare** can mark sideways deepslate within 16 blocks when the seed generates upright rock there. Enable **Turned rock** with a matching Overworld seed. A difference alone cannot establish a base.

Switch it on under World. It shows the light under the ground that the server sent you:

- **Caves**, tunnels and rooms that light reaches, in their real shape, through the ground. **Gold** is light that's likely somebody's: torches, lanterns, lamps. **Blue-green** is nature's: lava, lichen and the lights of structures. In ground that wasn't sent, daylight falling down a shaft shows in pale blue.
- **Where the light starts:** a yellow box is a light whose block was sent. Pink corners are a light whose block the server kept back. Faint ones are most likely nature's.
- **On the maps:** the Cave Map, the Radar's caves and the Underground Map draw the lit caves in the same colours, and the Cave Map says which ground wasn't sent.

Light only gets through open space, so it outlines a base even where the server doesn't send a single block of it. It can't show what's dark: a tunnel without a torch in hidden ground stays unknown, and so does everything on a server that hides the light as well. A wall is only drawn where light that's bright enough to go on stops; where it just runs out, the shape is left open. "Also nature's" off leaves only what's likely somebody's. Caves in plain sight aren't painted over.

### Sound Debug

Use **Show** to choose sources, then **Sound types** for finer control. **Type colours** and **Sound icons** apply to the history list. **Ground ripples** lays step rings flat. **Merge repeats** suppresses repeated sounds of the same type and attribution in the same block. Leave it at zero for timing machines. The volume filter applies to sound packets that include volume. Paths have separate controls. The two distance settings limit world markers. Sound Debug reads server events and cannot hear effects created only on the client.

Switch it on under World. Every sound the server sends comes with the exact place it was made at, whatever is in between, and this shows it there:

- **What it was**, in words, with rings spreading from the place: a chest opening, armour put on, "Diamond Ore broken".
- **Who made it.** Red is for things only a player does while nobody you can see is beside it. Otherwise it names the player or the mob. Your own sounds are left out unless you want them.
- **Paths:** steps, or broken blocks, that follow each other are joined into a line, with the way they lead: "Somebody walking west".
- **Machines:** a sound that comes at even intervals is a machine, and it says how often it beats.
- **A list** of the latest on the screen, each with an arrow to where it was.

It can only show what the server sends. That's most sounds within 16 blocks of you, and broken blocks, anvils and the like within 64. For a wither or a dragon far away the server only gives the direction, and then so does the label. If the sound comes from somebody the server hides, and it leaves out where, the list says "somewhere".

## Tools

- **World Intel** studies the chunks the server has sent you: a map with cave layers, ore counts by height, signs of digging and building with a score and the reasons, side-by-side comparison, and what changed since your last visit. Servers that hide ores are recognised, and it says so instead of showing false counts.
- **PacketSense** shows what the server and you send each other: how much, of which kind, for which chunk, and which packets held up the game. Search it, filter it and look back in time. It only reads; nothing is changed, held back or made up.
- **DeepScan** keeps notes on players you've seen. Every position is labelled: *Direct* (in view now), *Inferred* (a short estimate after they leave view), *Historical* (where you last saw them) or *Diagnostic* (from a feed of a server you run).
- **DeepScan, Predictions tab**: where somebody probably is, went or stays. Each one has a confidence, a circle for how far off it could be, its reasons and a time, and is never mixed with sightings.
- **DeepScan, Underground tab**: see below.
- **Waypoints** with categories, colours, import and export, and Nether coordinates worked out for you.
- **HUD Editor**: drag to move, pull the corner handle to resize, arrow keys to nudge, Shift to ignore snapping.

## DeepScan underground

A cut through the world with one box per chunk section, from the side or from above. Drag the handles on the left to choose the heights that are judged, and click a chunk for the details.

Minecraft sends a chunk as one whole column, so "partly loaded" means one of these, and they're never mixed up:

| Shown as | Meaning |
| --- | --- |
| Blocks received | Real blocks arrived |
| Open air | Air where air can be: above ground, or a large cave |
| Sent blank | Only air or plain rock where there has to be ground. The server is probably hiding it |
| Buried blocks swapped | Caves, tunnels, rooms and what touches them are real. Everything buried in between was swapped for other blocks, mostly ores |
| Only shapes sent | Caves, tunnels and rooms have their real shape. The server sent the same rock for every block, chests and water included, so what's in them isn't known. Large halls are still found by their flat walls, and small rooms by their straight edges. Blocks the server really showed you once stay on the map, marked "As last seen". ChunkVeil does this |
| Remembered | Not loaded now, shown as it was on the last visit |
| Being analysed | Received a moment ago and waiting its turn, nearest chunks first |
| Not received | Never sent. Nothing is known, and nothing is claimed |

What can be said about players is kept apart in the same way: *Confirmed player* (in your view now), *Server feed* (from a server you run), *Possible activity*, *Seen here before* and *Not enough information*. Each comes with a confidence and every reason behind it. Without a sighting it never goes above 90%.

Possible activity rests on things the server sends anyway:

- cracks from mining (sent within 32 blocks), blocks breaking, chests opening, sounds, dropped items, pearls and TNT, when nobody in view is beside them
- light that has no source among the blocks that were sent, such as a torch in a hidden room. Light stops at walls, so it can give away the room's shape too
- chests the server lists where it sent another block
- blocks only players bring that the list of a section names, though none of them is there. What a server names nearly everywhere doesn't count
- tunnels, rooms, holes in the bedrock and blocks that don't belong that deep
- blocks that changed since your last visit. If most of the area is different, the world was reset, or it's another world behind the same address. That's said once and doesn't count as anybody's doing

It only listens. It sends nothing, and it can't see players or blocks that the server keeps to itself. A clue marks where something happened, not where a player is.

On a server that leaves out everything below some height, it depends on what else is left out. The `hidden` suite tries it with bases below y 9:

| The server hides | What's found |
| --- | --- |
| Blocks only | Lit bases, and dark ones with chests |
| Blocks and the chest list | Lit bases |
| Light as well | Nothing at rest. Only shafts that reach above the line, and mining within 32 blocks |

On a server that swaps buried blocks for ores, tunnels, rooms and bases are found as on any other: the server leaves open space and what touches it as it is. Ore counts mean nothing there, and are left out. When a server shows the ground only once you're close, it's looked at within a second or two of arriving.

"What this server sends", on the right of the page, says which of these your server does, up to which height, how far its chunks reach, and how far away it has shown a player. DeepScan also says it once when it notices.

### On your own server

If the client reports hidden ground on a server you run, that's the server's choice, and the server is where to change it for yourself:

- **Paper's anti-x-ray** (`config/paper-world-defaults.yml`, `anticheat: anti-xray:`): switch it off with `enabled: false`, or set `use-permission: true` and give yourself `paper.antixray.bypass`.
- **A plugin that hides everything below some height**: look for its bypass permission, or the distance at which it shows the ground.
- **Players**: `entity-tracking-range` in `spigot.yml` sets how far away players are shown. Some anti-cheats also leave out players behind walls.
- **Chunks**: `view-distance` in `server.properties`.

## Commands

Chat lines starting with `.` stay on your computer. Tab completes them, and `.help <command>` explains one.

`.help` `.toggle` `.bind` `.config` `.waypoint` `.waypoints` `.friend` `.theme` `.hud` `.menu` `.reload`

## Player feed

DeepScan can read positions exported by a server you run, from a file or web address set in its settings:

```json
{"format": 1, "server": "play.example.net", "players": [
  {"uuid": "...", "name": "...", "x": 0, "y": 64, "z": 0, "dimension": "minecraft:overworld", "time": 1700000000000}
]}
```

`server` has to be the address you're connected to, or the feed is ignored.

## Build and test

Run these from the repository's main folder:

```
./gradlew :unity-utility:build
```

The jar is in `unity-utility/build/libs/`. Tests in a real Minecraft client (on Linux without a screen, put `xvfb-run -a` in front):

```
./gradlew :unity-utility:runClientGameTest
```

`UNITY_SUITE` picks some of them: `interface`, `arranging`, `world`, `finds`, `underground`, `hidden`, `guard`, `shown`, `down`, `packets`, `visuals`, `construction` or `pictures`. Before a release, also start the finished jar outside the development setup, which has caught a crash the other tests can't see:

```
./gradlew :unity-utility:prodClient
```

### Freecam with a hidden stash

Set `UNITY_STASH` to the absolute path of the external Spawnerbase Stash litematic (57 × 18 × 19). Run `UNITY_SUITE=maskedstash xvfb-run -a ./gradlew :unity-utility:runClientGameTest -PtestDir=maskedstash`. Add `UNITY_TOUR=1` to capture the menus during this test.

The integrated test server builds at Y −57 while the player is away. It hides blocks, block entities and light below Y 10. After returning to Survival the test checks the client view before, during and after Freecam. The separate `stash` suite sends the full room for comparison. The cutoff is a local test setting.

## How it's put together

`unity.core` has the managers; modules are found by their `@ModuleInfo` annotation, so adding one is a single class in `unity.modules`. `unity.world` does the analysis on worker threads from copies of chunks, and nothing heavy runs while a frame is drawn. `unity.rendering` draws the interface with one shader and one texture, made by `tools/build_atlas.py`.

Settings are JSON in `config/unityutility/`. A file that can't be read is kept as `.corrupt` and replaced with defaults.

Fonts: Geist (OFL). Icons: Lucide (ISC). Their licences are in the jar.
