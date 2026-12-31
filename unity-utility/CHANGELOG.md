# Changelog

## 2.6.1-beta.3

### Cloud configs
Press Right Shift and open **Configs → Online**. Pick a preset, review the changes and press **Apply**. Use **Go back** to undo.

- **Performance** shows FPS and ping.
- **Equipment** shows armor and active effects.
- **Quiet HUD** hides all four widgets.

These are read-only presets. Unity doesn't upload your configs or Minecraft username.

### World tools
- **Ore Sim** predicts original ore locations using Seed Compare and a full world seed. Use it where permitted. Mined blocks and custom terrain can differ.
- **Legacy** is experimental. It approximates 1.20.1 ore placement on 1.21.11 terrain.

### Updating
Replace the previous Unity JAR in your mods folder. Use Minecraft 1.21.11, Fabric Loader 0.18 or newer and Java 21.


## 2.6.0

Removed Anti-Cheat Lab, its test scenarios and its progress overlay.

**New**
- Speed Mine adds an adjustable pause between blocks and a private singleplayer mining speed bonus.
- Activity Watch reports Tab changes, optional visible rank hints and paired sounds without triggering auto-leave.
- Player Finder excludes loose objects such as stasis pearls from live player estimates.
- Sound Debug adds sound types, colours, icons, adjustable ripples, height and volume filters and duplicate suppression.
- Added height differences to Player Detection, a ceiling for Light Debug, data-only storage, young geodes and seed-checked sideways rock markers.
- The menu and logo watermark use a faceted four-point star behind UNITY.
- **Focus View** clears space around the crosshair, dims nearby red squares and hides the HUD inside the menu.
- **Glide Trails** adds two fading wing trails during third-person elytra flight.
- **Base Builder** builds whole bases by itself, the way you would: it walks, looks, jumps, sneaks, picks the block from your hotbar or opens your inventory for it, and presses the use button. It sends nothing itself, so everything goes through Minecraft's own checks and the server's.
  - Four designs come with it: a starter hut, a bunker, a storage room and a watchtower. Your own `.litematic`, `.schem` and `.nbt` files work as well: drop them onto the window.
  - The **Builder** page shows the design in 3D. Drag it round, scroll to come nearer, look inside layer by layer. It lists every block you need and have, how many are placed and left, and how long it still takes.
  - Turn, mirror and move the design, set the speed from 1 to 10 blocks a second, pause, resume and cancel.
  - It finds a good place to stand, goes up on a few helper blocks where it's too high and takes them away again, leans over edges, opens doors to get out and closes them again, and tries something that didn't work from somewhere else instead of again and again.
  - A block only counts once the server has confirmed it. Out of blocks, it pauses and says which, and goes on once you have some. After a restart it still knows how far it was, and goes on when you press Start.
- **Build Progress:** a small box that's only there while something is being built.
- **Base Mode: "Best".** The whole base finding setup in one, ready to go: every finder on, as far out as the server sends the land, with a line to every chest, base block, spawner and player, plus Fullbright, Logout Spots and Base Debug. You have it right away, also when you come from an older version; what you've changed yourself stays. "Clean" is the calmer look from before, and the Lines Off key still puts every line away.
- **Configs:** a page for your whole setup in one file. Save it, load it with a click, share it as a code that starts with `UNITY-` or as a file you drop onto the window, and go back if you don't like it. Six are ready to go: Base Finding, PvP, Looks, Most FPS, Streamer and Start fresh. `.config save`, `load` and `undo` work in the chat.

**Changed**
- **Automatic modules go on behind menus:** walking, flying, digging, building, eating, totems, armor and refilling keep going in the pause menu, Unity's menu and the HUD editor. If your inventory has to be opened for something, the menu comes back afterwards. They wait while you type and while you have a chest or your inventory open.
- **Hidden health:** where the server keeps other players' health to itself, Player ESP, NameTags and Target HUD work it out: from every hit the server confirms, the weapon with its Sharpness, critical hits, Strength, their armor and its enchantments, crystals and anchors, golden apples and totems. A "~" in front of the number says that it's worked out.
- **Lines** to finds are solid from the crosshair to the block. They used to fade out near you, so from above you hardly saw them.

**Fixed**
- **Elytra Finder** lands on End ships now and walks to the elytra. 2.5.2 said so already, but it still came down on the island below: it took the ground under a ship for a place near it. Now it climbs up beside the ship and lands on top.
- **Elytra Finder and the autopilot** walk outside first when there's a roof overhead. After the first ship they used to stop inside it, because there was no room to take off.
- **Auto RTP** notices short teleports. If the server put you down less than 200 blocks away, it thought nothing had happened, didn't look around and teleported again.
- **Player Finder, Sus Chunk and DeepScan in the Nether:** nylium that dies back to netherrack isn't somebody changing blocks. It does that by itself all over new land, and set off "Somebody around here" where nobody was.

## 2.5.2

**New**
- **Sus Chunk: "Foreign rock".** Dirt, stone and cobbled deepslate deep in the deepslate turn a chunk red, because none of it forms down there. Nobody has to be home for that.
- **Sus Chunk: "Tunnels and holes".** Tunnels, stairs, square rooms and filled-in holes well under the ground count now, as long as they can't be a cave and no trial chamber or other structure is there.
- **Auto RTP** also stops, and **Base Hunter** goes to have a look, where Player Finder says that somebody hidden keeps the land loaded. "Look for hidden players" switches that off for Base Hunter.

**Changed**
- **Sus Chunk:** the red squares lie flat on the ground of their chunk instead of all at one height. They fade out with the land at the end of your view, so none hangs in the sky. "Where they lie" has the one height as well, and "How deep" puts them into the ground.
- **Player Finder** notices somebody who sits deep underground from the animals around them: those have lower numbers than everything that was loaded for you. It was so careful about that before that it hardly ever said anything.

**Fixed**
- **Elytra Finder** and the autopilot come down from above on ships and other places that float, instead of circling below them until they fall.
- **Encase** also takes its own step away when a wall stands between.
- Servers that fill hidden ground in with patches of rock no longer cover the map in "filled-in holes".
- Rock that turns into water or lava from one moment to the next is the server showing what was there, not somebody mining.
- **Player Finder** draws no lines to places more than 1000 blocks away.

## 2.5.1

**Changed**
- **Sus Chunk:** strong, plain red squares, one for each chunk. All of them lie at one height, the top of the sea, and show through everything. Nothing else is drawn with them: no names, no lines, no boxes. All of that can be switched on again, and "Squares lie" puts them into the ground.
- **Bunny Debug** starts without bunnies. "Bunnies" brings them back. F8 records as before.
- **New Chunks** outlines in light blue, so red ground only ever means a sus chunk.
- **World Finds** leaves places alone that are red already.

**Fixed**
- **Encase** finishes whole rooms: it jumps for what's too high, and if that isn't enough it puts down a block to stand on and takes it away again.

## 2.5.0

The client is called **Unity Client** now, with a star over its name. The file has a new name as well: take the old one out of your `mods` folder. Settings stay.

**New**
- **Bunny Debug:** a giant bunny hops on every sus chunk and stares at you. It also records what the server sends: F8 starts, F8 again saves a file you can send on, to work out what your server gives away. Coordinates are in it. Chat, names, signs and the server's address aren't.
- **Player Finder** also goes by the numbers of mobs. A server numbers every animal and monster as it loads them, so one with a number from before you came was loaded for somebody else: a player, however deep down, or a chunk loader. The frame shows where they can be, and moving around makes it smaller.
- **Sus Chunk** is plain red: one flat square for each chunk, for block entities, for what only grows while somebody lives there, and for turned deepslate. Of everything that grew around a base only the middle turns red. The squares lie 20 blocks in the ground and show through it. "Look" has the old glowing sheets.
- **Elytra HUD** draws a line of light with arrows to where you fly.
- **Hands with fingers:** Real Hands draws hands that close around a sword, a bow, a knife or anything else, and an empty hand as well. Seven gloves, or bare in the colour of your skin. "Blocky" is Minecraft's own arm.
- **Auto Rockets** makes rockets for your elytra by itself: it cuts sugar cane nearby and leaves the roots, takes gunpowder out of chests, and crafts the paper and the rockets. It makes a crafting table from four planks if there's none, and takes it along again.
- **Encase** builds a shell around the block you look at, or a room around a spawner for a mob farm, with the blocks you hold. It walks around by itself, and what's missing is outlined.
- **Farm Boost:** where dozens of the same mobs, items, TNT or minecarts are in one place, only some of them are drawn. They're all still there. On from the start.
- **Sus Chunk** has a new clue: blocks only players bring that the server names for a part of a chunk without showing them.
- **Elytra Finder** flies straight from End ship to End ship once the seed is known, typed into Seed Finder or worked out by it.

**Fixed**
- **Trail Follower** said that a trail ends when it had only flown past a bend, or when the land ahead hadn't loaded yet. Now it waits for the land and goes back to where the old chunks go on.
- **Player Finder** took the noise of your own teleport for somebody else, which could also stop Auto RTP for nothing.
- **Block ESP** marked made-up ores on servers that fake air in the rock as well.

## 2.4.1

**Fixed**
- **Trial chambers** were still marked as bases by Base Blocks on servers that send plain rock but still list the chests, barrels, dispensers and hoppers in it. They're left out there as well now, also when only part of the chamber has been sent. Storage ESP leaves them out too, so its lines don't lead there. "Trial chambers too" brings them back.
- **Base Hunter** and **Elytra Finder** went in circles: they came down at every corner of their route and took off again. Now they fly straight on into the next stretch.
- **Taking off** works when a window opens in that very moment, and after touching the ground too early it takes off again rather than walking the rest.
- **Filled-in holes:** pillars of sunken ruins and short tails of dirt aren't marked any more.

**New**
- **Goes on behind windows:** finding bases, flying, walking, digging and eating go on while the menu, the HUD editor, the chat or the pause menu is open. In chests and your inventory they wait. The switch is in the settings.
- **Long ways:** Base Hunter flies far and straight through new land, then bends off somewhere else. "Way length" says how far. "Route" has the old patches.
- **Eleven more pets:** Tung Tung Tung Sahur, Tralalero Tralala, Ballerina Cappuccina, a capybara, a robot, a ghost and a UFO, all home-made, and Minecraft's creeper, enderman, iron golem and warden. Stroke them and see.

## 2.4.0

- **Base Mode:** one switch for every module that finds bases, with looks that go together. Switching it off brings back what you had.
- **Crystal Macro** and **Anchor Macro** rebuilt. They say what's in the way when they can't go on.
- **Player ESP** draws a health bar beside a player. Where the server sends a made-up number, it takes the one below the names or in the tab list. Without that either, the bar is grey: nobody can tell then.
- **Fake Stats** covers the whole sidebar: title, name, ping, money, kills, team, keys and the line below. "All at once" fills everything in.
- **Netherite Finder** shows areas and what digging uncovers when a server hides ancient debris.
- **Filled-in holes** and **grown amethyst** count as signs that somebody was here.

## 2.2.0

**No more bases that aren't any**
- **Trial chambers:** everything a chamber brings is left out up to five chunks around it, also when only its pots, vaults or spawners were sent.
- **The End:** a straight ledge in an island is no sign of a base any more. Bedrock, gateways and ores a server makes up there don't count either.
- **Hole ESP** waits until all the chunks around have arrived, and leaves out ground the server holds back.

**Finding bases by itself**
- **Auto RTP** and **Base Hunter** search in patches, in every direction, and no longer one way.
- **Auto RTP** skips a place that looks like one it already searched, such as the other side of the same big jungle.
- When something turns up, **Auto RTP** digs down to it until it's certain, then logs out and tells you. Base Hunter can do the same. "When it finds one" chooses what happens.

**Combat**
- **Auto Totem** opens the inventory, takes the totem out and closes it again. "Direct" is the old way.
- **Crystal Macro**, **Anchor Macro:** hold right click and it places, charges and hits where you look. Neither sets one off that would kill you, unless you hold a totem.
- **Quick Throw:** a key each for a pearl, a wind charge and experience.
- **Blast Damage:** what the crystal or anchor you look at would take from you and from whoever is next to it.

**Tidier**
- 15 modules hardly anybody needs are gone from the menu, and the cards are much smaller. "Large cards" in the settings brings the old size back.
- Low Shield and "No dip when you hit" are part of **View Model**, and Inspect is part of **Knives**. Your settings move along.
- **Light Debug** also shows lamps and torches when a server sends their blocks without their light, and says so when no light comes at all.

## 2.1.1

**Fixed**
- "Loading terrain" could stay for half a minute when a server moved you to another area while Freecam was on. Minecraft waits until the place you stand in has been drawn, and the camera was still looking elsewhere. Now it comes back to you, and Freecam and Freelook switch off.

**New**
- **Clear View** can take the white clouds off explosions, so you see what's going on between crystals.

## 2.1.0

**Whole bases at a glance**
- **Base Blocks:** every block of a base lights up through the ground, with a line to each and a glass box around the whole base. The label counts the blocks, says what kinds there are and what lies on the floor. On from the start. Villages, trial chambers and other structures are left out.
- **Lines Off:** one key puts every tracer, arrow and beam in the client away, and the same key brings them back. Boxes and labels can go with them if you like.

**Players**
- **Player Finder:** a red area of nine chunks, with a beam and a line in your chat, where somebody you can't see is most likely to be. It goes by mining and building underground, sounds, and players the server hides from one moment to the next, and says how sure it is. Auto RTP can stop at one.
- **Sound Debug:** every sound the server sends, right where it was made and through walls too. It says what it was and who made it, or that nobody in view did, joins steps and digging into paths, and tells machines by their beat. Most sounds only reach you from 16 blocks away, broken blocks from 64.
- **Player ESP:** red boxes with health and distance on every player the server shows.

**Looks**
- **Real Hands:** your own arms hold every item, and draw bows and crossbows with both.
- **Inspect:** press H to show off the item you're holding, in four ways.
- **Custom Totems** and **Custom Pearls:** seven styles for the item, and light to match when a totem pops or a pearl lands. Flying pearls draw a ribbon behind them.
- **Glass Skin:** you and your armour made of clear glass with shining edges.
- **Custom Skins:** wear any player's skin by their name, or a PNG of your own. Only you see it.
- **Shaders:** soft shade in corners, shadows of the sun and light that bright walls throw onto what's beside them.
- **Custom Sky** has shooting stars, and planets if you turn them up.
- **Mirror Ground:** flat ground looks wet and mirrors the land, the sky and what stands on it.
- **Glowing Outline:** a gradient glow around your own player in third person.
- **Hitbox:** players' and mobs' hitboxes, in another colour once you're in reach. **Low Shield:** the shield out of your view.
- **Freecam** can circle the block it looks at: press O.

**Servers that only send shapes (ChunkVeil)**
- **Small rooms are found as well**, not only large halls: by their dead straight edges, put together over all the chunks they run through. Unity compares each with the pieces trial chambers and ancient cities are built from, taken from your own game, so those aren't marked. "Likely base" is a clear room; "Possible base" is one that's less clear. In about 17,000 chunks of untouched ground it marked nothing.
- **What the server showed you once is kept.** Such servers send the real blocks while you can see them and take them back later. The blocks stay on your map now, marked "As last seen", and open space is always as it is now.
- A server set to hide the open space too sends nothing at all about a base until it's in sight, so there it can't be found from afar.

**Fixed**
- Grass that dies under stone, copper that ages, or sculk that hears a bat no longer counts as somebody building where the ground is hidden.
- Chests the server lists without sending them could be missed when it sent a chunk again, if a module happened to look at that very moment.

## 2.0.0

**Your own look**
- **Knives:** your swords become a karambit, a butterfly knife or a bayonet, held in your own hand. With skins, wear, your own picture on the blade, tricks when you take it out or press a key, cuts instead of Minecraft's swing, and a counter for kills.
- **Emotes:** hold B for a wheel of twelve: wave, salute, bow, clap, cheer, shrug, facepalm, dab, dance, floss, sit and meditate.
- **Walk Style:** run like a ninja, waddle like a penguin, march, sneak on tiptoe, moonwalk and more, with another one for sprinting.
- **Cape:** cloth that swings, flies up when you run and spreads when you fall. Ten designs, eleven emblems, any colour, or your own picture or GIF.
- **Wings:** angel, dragon, butterfly, fairy, energy or crystal. They fold, beat and glide with you.
- **Pet:** somebody who follows you around. Fourteen kinds, from a cat to a tiny dragon and a small you, with every coat Minecraft has. It walks or flies along, sits down beside you, and likes to be stroked.

All of these are only on your screen. Nothing about them is sent, so other players see you as usual.

**Servers that only send shapes**
- Some servers send the same rock for every block underground and leave the air as it is, as ChunkVeil does. Unity now knows this kind of hiding, says so on the Underground page, and no longer takes water running through such ground for somebody placing blocks.
- **Large halls are found by their walls.** A hall full of chests looks like a jumble there, because the chests come as rock too, but its walls are still dead flat, and caves bend. Unity puts flat walls together over all the chunks they run through and marks the place as "Likely base", with a box around the hall. In about 17,000 chunks of untouched ground, trial chambers and ancient cities included, it marked nothing. What's inside can't be known from this, and small bases without a large wall stay hidden.

**Light Debug shows the caves**
- The caves, tunnels and rooms that light reaches show through the ground in their real shape: gold where the light is likely somebody's, blue-green where it's lava and the like. Light only gets through open space, so this works even where the server doesn't send the blocks, as long as it still sends the light.
- The Cave Map, the Radar's caves and the Underground Map draw them too, in the same colours.
- **Fixed:** in hidden ground it could show one light twice, hidden lava looked like somebody's torch, and lights more than 96 blocks below you were left out.
- **Fixed:** Deep Scan could miss a hidden light when the light of a chunk came later than its blocks.

**Better**
- Lava that runs through hidden rock is no longer taken for a lantern.
- Some HUD parts have moved to places of their own, so that fewer of them share one.

**On servers with Grim or a similar anti-cheat**
- **SafeWalk** now really sneaks for the moment at the edge. The old way threw you off the edge on such servers; it's still there as "How: Full speed".
- **Auto Armor, Replenish, Auto Eat and Auto Elytra Fly** click in the inventory only while you stand still, one click after the other. Such servers refuse clicks from anybody who walks. "While moving" brings the old way back, where the server allows it.
- **Auto Sort** makes one click at a time. "One click at a time" switches that off.
- **AutoTool** tells the server about the tool before the hit. Blocks that break at once could come back, because the server still thought you had the old one.
- **Auto Totem** says so when a server refuses the swap because you're moving, and waits until you stand still. Until then you have no totem.

## 1.9.0

**Safe and back again**
- **Auto Log** leaves the server when it gets dangerous: little health, your last totems, or falling out of the world. A totem in your hand counts as health if you like.
- **Auto Reconnect** joins again after a kick, a restart or a lost connection, waits longer each time, and can send a command such as `/survival` once it's back. It stays away after a ban, and a click stops it.
- **Trajectories** shows where pearls, arrows, tridents, potions, snowballs and wind charges will land before you throw them, how long it takes, and what they'd hit. Pearls of other players too.

**Your screen, your way**
- **Name Hider** replaces your name everywhere on your screen: chat, tab list, sidebar, name tags, signs and Unity's own windows. Your skin, your friends' names, everybody else's or any other words as well.
- **Fake Stats** puts your own numbers into the sidebar of your screen: money, kills, deaths, playtime, rank, or any other line. Nobody else sees them.
- **Main Menu:** a night sky with moving stars behind Minecraft's title screen, and your character beside the buttons. Or a picture or GIF of yours. On by itself.
- **Picture, Picture 2, Picture 3:** your own pictures and GIFs on the HUD. Drop a file onto Unity's window and it's there.
- **Custom Crosshair** has a Star of David, which can spin, and one you draw yourself.
- **Totem Skin** makes totems look like a small you.
- **Alert Sounds:** a sound of its own for bases, elytras, players nearby and everything else that's found. Your own .ogg and .wav files work too.
- **Item Preview** shows what's inside a shulker box and the picture on a map when you point at them. On by itself.

**Better**
- The HUD makes room for Minecraft's player list while you hold Tab.
- Seed Compare no longer takes rails and planks of a mineshaft for somebody's when they lie a little elsewhere than the seed says.

Name Hider, Fake Stats and Totem Skin only change your own screen. The server and other players see what's real.

## 1.8.0

**Flying**
- **Auto Elytra Fly** flies your elytra by itself and keeps the height you set, or the one you switched it on at. Turn with the mouse or A and D, or give it coordinates or a waypoint. It uses a rocket only when it needs one, goes over and around mountains, and lands before the rockets or the elytra run out. Spare elytras are put on in the air. With "Circle over finds" it stops where it passes hidden blocks or signs of players.
- **Elytra HUD** shows speed, height, angle, rockets, how long the elytra lasts and about how far you still get. On by itself.
- **Trail Follower** follows the older chunks somebody left while travelling through new land, by elytra or on foot. It says when the trail ends.

**Seeing**
- **Arrows:** curved, glowing arrows around the crosshair that point at players, bases, elytras and End ships, also behind you. On by itself. Never for storage or spawners.
- **Hole ESP:** boxes around holes that go straight down, covered ones too. On by itself.
- **Block ESP:** boxes around any blocks you pick. Look at a block and press the key to add it.
- **Sus Chunk** reads bamboo, dripstone, berry bushes and ordinary vines too, so it can tell more often how long somebody was there.

**With the world's seed** (from Seed Finder, or typed there; for worlds with this version's normal settings)
- **Seed Compare** makes every chunk again and shows what's different: everything that was ever dug or built, however old. On by itself, waiting for a seed.
- **Structure Locator** shows the nearest End ship, stronghold, bastion, trial chamber and others, with exact places. On by itself, waiting for a seed.

**Remembering**
- **Base Book** writes down every base that's found, with a picture, the coordinates and your notes. New "Bases" tab on World Intel. On by itself.
- **Chest Memory** remembers what's in the chests, barrels and shulker boxes you've opened. Look at one to see inside, or search on the new "Chests" tab and every chest that holds it lights up. On by itself.
- **Discord Alerts** sends finds to your channel with the coordinates and a picture. Paste your webhook in its settings; it's kept in a file of its own, never in a profile or the log.

**Getting there**
- **Dig Down** goes to a sus chunk and digs straight down to it. It stops before lava, water or a drop, and before the tool breaks.
- **Auto RTP** can hunt: with "Hunt around" it goes through the land around each place in widening rings before the next /rtp.

Auto Elytra Fly, Trail Follower and Dig Down play for you. They steer with the ordinary keys and use ordinary rockets. Some servers ban that, and nothing here hides it from an anti-cheat.

## 1.7.0

**New modules.** Auto Eat switches on by itself once. The others are off until you want them.
- **Base Hunter:** travels around by itself in widening rings and stops where it finds a base: hidden blocks, storage packed side by side, or blocks only players place. It tells you the coordinates and walks up to it. Trial chambers, villages and other structures don't stop it. Land the server hasn't sent is where it goes next, never taken for empty.
- **Elytra Finder:** marks End ships and elytras in item frames, and says where they are. With "Travel there" it goes to the nearest one, and searches the End when it knows of none. "Take it" hits the frame and picks the elytra up. "All item frames" shows what's in every other frame too.
- **Path finding** for both: it walks round walls, up steps and through water, and keeps away from lava, fire and drops. It never digs or builds. With an elytra and rockets it can fly. Press a movement key and you're in charge again.
- **Auto Eat:** eats when you get hungry, or when you're hurt and food would bring your health back. It picks the food that helps most without going to waste, and goes back to what was in your hand. It never touches harmful food or food with a name of its own, and saves golden apples for low health.
- **Auto Armor:** wears the best armour you carry. Keeps your elytra on, and leaves cursed pieces alone.
- **Auto Fish:** casts, reels in at the bite and casts again. Stops before the rod breaks and when your inventory is full.
- **Replenish:** fills up a hotbar stack from your inventory before it runs out.

These play for you. Some servers ban that, and nothing here hides it from an anti-cheat.

- **Fixed:** skipping a version left out what that version would have switched on by itself.

## 1.6.1

- **Auto RTP stops at the first thing it detects.** It needed three hidden blocks close together and went on after one or two. One is enough now ("Stop from" raises it), up to y 64 instead of y 0 ("Ignore above") and 256 m around you ("Look within"). It also keeps looking until the moment of the next teleport, so something the server sends late still stops it. Trial chambers and other structures still don't.
- **Block Entity Debug shows names again**, one for several of a kind together, such as "Chest x6". A trial chamber gets a single "Trial chamber here" and none of its own blocks. A stash somebody put in one still shows.
- **Tents and respawn anchors are no base.** Pillager outpost tents and other camps are recognised as something the world made. An anchor counts a little as a sign of players, and no longer marks a base by itself.
- **Light Debug** shows lights near mineshafts and trial chambers too, fainter. Before it left them out, which was nearly all of them. "Also nature's" turns them off.
- **Netherite Finder** says when the server hides ancient debris, instead of just showing nothing.
- Sunken ruins no longer count as a sus chunk while the server is still sending them.

## 1.6.0

**Trial chambers are left alone**
- **Fixed:** on servers that hide the ground but still list its chests, DeepScan put boxes on trial chambers, ancient cities, strongholds and mansions. Structures are recognised by that list now, also where they reach into the chunks around them. "Also mark nature's own" in DeepScan brings those boxes back.
- **Better:** Sus Chunk counts hidden ender chests, shulker boxes, furnaces and rooms full of chests, so a base shows up where nothing else of it was sent. A storage room next to a trial chamber still counts.
- A single hidden chest that no structure explains counts for little.

**Sus Chunk finds small bases, and leaves villages alone**
- **Fixed:** blocks changing on the surface counted, so villagers farming and opening doors made a whole village suspicious. Only changes underground count now, both live ones and those since your last visit: below y 0, or the height you set in "Block changes below".
- **Fixed:** where the server hides or fakes the ground, blocks that change are its anti-x-ray at work, so they don't count at all there.
- **Fixed:** a cave cut off flat where the server stops sending ground looked dug. World Finds also waits five seconds before it marks something, as caves can arrive in pieces.
- **Fixed:** sunken ruins counted as a base while the chunk with their gravel hadn't arrived.
- "Unusual" chunks have no colour on the map any more.
- **New:** chests, barrels, furnaces and hoppers packed side by side count as a base. Three are enough where no structure is near, five right next to a trial chamber or another structure. Mansions are left out, as they have storage rooms of their own.
- **New:** when you or your Freecam are underground, the sheets show through the rock, so you don't need the menu open.

**Storage ESP** lights up every container in the chunks you've received, whether or not you've seen it, with thin lines to the 20 nearest. That includes ones the server listed without their block, drawn with corners only. "Light up" brings back "In view" and "Seen".

**New modules.** Storage ESP, Spawner Notifier, Player Detection, Netherite Finder, Underground Map, Auto Totem, Pearl Finder and New Chunks switch on by themselves once. The others are off until you want them.
- **Spawner Notifier:** says when a spawner turns up, with the mob and the coordinates. One message for a group.
- **Spawner Protect:** when somebody comes near, it warns you, leaves the server, or first mines the spawners in reach into your ender chest. It turns your view and works the ordinary keys. If a mined spawner doesn't reach your inventory it stops and leaves, before more are lost.
- **Player Detection:** says when a player comes near, with a list of names to ignore, and can leave the server.
- **Netherite Finder:** boxes around ancient debris. On servers that send fake ores only debris next to air or lava is marked, and where the server sends none at all it says so.
- **Block Entity Debug:** every chest, spawner, hopper and the like the server listed, or only those it hid the block of.
- **Light Debug:** where light starts underground, also without the torch that makes it. Nature's own and lights in structures are fainter.
- **Underground Map:** the Underground page's map as a small box you can put anywhere on your screen.
- **Auto Totem:** keeps a totem in your offhand, and says when you've used your last one.
- **Auto RTP:** sends /rtp again and again, and stops where the server lists hidden chests deep underground or where players have been. Block changes and structures never stop it.
- **Pearl Finder:** a column of light on other people's pearls waiting in stasis chambers, as far as the server shows them.
- **New Chunks:** outlines chunks that look freshly made. An estimate; most chunks can't be told either way.
- **Seed Finder:** works out the seed from about seven desert pyramids, jungle temples, swamp huts or igloos, then marks where the seed puts other structures. Every seed is checked against what the server sent; one that sends a made-up check can't be solved, and it says so.
- **Auto Sort:** sorts chests as you open them, or your inventory, with a key. Middle click to begin with.

Spawner Protect, Auto RTP, Auto Totem and Auto Sort play for you. Some servers ban that, and nothing here hides it from an anti-cheat.

## 1.5.0

**Fewer false alarms**
- **Fixed:** Sus Chunk marked ground nobody had touched, mostly the edges of mineshafts, villages, trial chambers and ancient cities. It knows whole structures now, also where only their edge reaches into a chunk, and adds mansions, shipwrecks, trail ruins, igloos, swamp huts and jungle temples. Out of 7455 untouched chunks 3 are marked, all three only as "Needs review".
- **Fixed:** in the Nether, any wide open cave counted as a "square-cut room", and the bedrock roof as levelled ground.
- **Fixed:** "millions of changes since your last visit". Two worlds behind one address are kept apart now, and if most of an area is different at once, it was reset or is sent another way, so it isn't held against anybody.
- **Fixed:** pistons, melon and bamboo farms, copper that ages and fields that dry out counted as somebody at work.
- A storage room, or anything built above a structure, still counts however close the structure is.

**Less clutter**
- The boxes stay. Names such as "Light without a source", "Block data without its block" and "Changed since last visit" are off. "Name clues" in DeepScan brings them back.
- "Changed since last visit" has no box any more: it was the middle of an area, often in mid-air. The Underground page still lists it.
- Large caves, cliffs and level ground have no big blue boxes and no "Very open underground" any more. They're still in the Terrain Anomaly Detector's list.
- At most 12 names on screen, never over the hotbar, the important and the near ones first. One beam for each base, lines to the three nearest places only.

**New: Spawner Highlight**, on from the start: boxes around monster spawners through walls, with the mob each one makes.

**Freecam keeps you going**
- Your body goes on with whatever you were doing when you switched Freecam on: walking, mining, sneaking, all at once. Let go of the keys and it carries on until you're back.
- That replaces the Keep Going module and its R key.

**Faster**
- **Fixed:** next to big farms the detectors slowed the game down, because every block that changed was worked out from scratch. Beside a test farm of 1440 pistons they took 491 ms of every second, and now take 31.
- **Fixed:** in big bases every block had its box drawn, however many there were. Now it's the 300 nearest.

## 1.4.1

Underground detection on servers that guard against x-ray:

- **Fixed:** on servers that swap buried blocks for ores, tunnels, rooms, stairs and shafts weren't looked for at all. They're found now, and so are the chests in them. On your next visit, no chunk there is called changed any more just because the server picked other ores.
- **Fixed:** plain rock sent in place of the real ground was often taken for the real ground. It's called hidden now, at whatever height the server cuts.
- **Fixed:** when a server showed the ground because you got close, up to 20 seconds passed before it was looked at. Now it takes one or two.
- **Fixed:** the server showing its ground was counted as blocks changing, so untouched chunks were called busy.
- **Fixed:** running water, falling sand, and lava turning to stone no longer count as somebody's doing. That made Sus Chunk mark chunks nobody had touched, on every server.
- **Fixed:** light was read once, often before the server had sent all of it, so a lit room in hidden ground could be missed for good. Now it's read again whenever more light arrives, which also shows a torch somebody lights later on.
- **Fixed:** a cave filling a whole section, or bubbles rising from magma, made hidden ground pass for real.
- **Fixed:** in hidden ground, natural lava could turn into "a lantern" after a block changed nearby. Light is now read as the server sent it.
- What earlier visits saw of the ground is kept when the server hides it later on.
- The Underground page says what your server sends: hidden, swapped or real ground, up to which height, how far chunks reach, and how far away players are shown.

## 1.4.0

- **Sus Chunk** (was ChunkSleuth, your settings stay): shows where bases are. Purple sheets of light over chunks that stand out, joined into one shape where they touch, boxes around what players placed, and names such as "Likely base 84". Shape, height, colours, glow and labels can all be set.
- **HUD fixed for use with other mods**: it's drawn after everything else now, so other mods' overlays can't cover it, and it stays when a mod replaces Minecraft's HUD. It's also above chat and inventories; "HUD over windows" in Settings turns that off.
- **Fixed:** the whole HUD disappeared as soon as one of F3's lines was set to always show, by you or another mod.
- **Keep Going**: press R while you hold W and you keep walking. Works for every movement key and the mouse buttons.
- **Freelook** has a key from the start: hold Left Alt.
- **Freecam** leaves your hands out of the picture. "Hands in the picture" brings them back.
- **DeepScan** says why its list of players is empty, and has a button to switch it on right there.
- The map page has a ranking of chunks, zooms towards your pointer, and shows how far the scan is.
- **Neon**, a purple theme to choose from. Midnight stays the default.

## 1.3.0

- **Look Down**: caves, sus chunks, lights, dug tunnels and base blocks show through the ground when you look down, with a card about the chunk under your crosshair. Off until you switch it on.
- **Fixed:** hidden lights right under you could be missed, because Minecraft fills in a chunk's light a moment after its blocks. The analysis waits for the light now.
- **Fixed:** on servers that hide blocks, natural lava springs were rated 50% likely to be somebody's lantern. They're told apart now by how they sit in the rock, and only get a faint mark.
- Every other module, page and setting from 1.2.0 is still there and works as before.

## 1.2.0

**Camera**
- Freecam: scroll up for faster, down for slower, 0.1x to 10x. The speed and a slider show above the hotbar.
- Freelook, Zoom, Aspect Ratio, View Model (place, size and swing of what you hold, and an inspect key) and Clear View (fire, water, pumpkin, frost and fog out of the way).

**Looks**
- Custom Sky with four moving skies, Atmosphere (hour, weather and fog for you alone), Colour Grading.
- Item Glow, a Glow mode for ESP, Enchantment Glint in your colour.
- Block Highlight, Step Tiles, Shockwave, Aura, Break Animation.

**World**
- PacketSense: what you and the server send each other, over time, by kind and by chunk.
- Predictions: where somebody probably is, went or stays, with a confidence, a radius, the reasons and a time.
- Growth clock: how long a chunk has been kept loaded at least, read from its plants and crystals.
- World Finds and World Alerts: bases, tunnels and rooms marked in the world. Region Map for servers that number theirs.
- ChunkSleuth says when it has looked at everything around you.

**Interface**
- New look for the window, cards, messages and HUD, with frosted glass and Unity's moon.
- New HUD elements: Info Bar, Watermark, Hotkeys, Effects, Online Players, Inventory View, Speed Meter, View Status.
- `.config` can rename, duplicate, export and import profiles.
- Cards of modules that came with this version say NEW.

**Changed defaults**
- Target HUD and Durability HUD start in other places, so they don't cover the Freecam speed or your off hand. Elements you've moved stay where you put them.

## 1.1.1

- Bases below a height the server hides are found more often, with fewer false hints.

## 1.1.0

- DeepScan underground: chunk sections, clues and confidence.

## 1.0.0

- First version.
