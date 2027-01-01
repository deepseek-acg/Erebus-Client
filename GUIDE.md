# How to use Erebus

This guide starts with what you need first. If you only read one page, read the first three sections.

- [The one thing to know](#the-one-thing-to-know)
- [Install it](#install-it)
- [Your first five minutes](#your-first-five-minutes)
- [Turn these on before you fight](#turn-these-on-before-you-fight)
- [Pick modules for what you play](#pick-modules-for-what-you-play)
- [Switch kits with module sets](#switch-kits-with-module-sets)
- [The map](#the-map)
- [The HUD](#the-hud)
- [Make it yours](#make-it-yours)
- [When something doesn't work](#when-something-doesnt-work)

## The one thing to know

**Everything starts off.** That means every module, and also every switch inside each module. So using a module takes
two steps:

1. Turn the module on.
2. Turn on what you want it to do, in its settings.

Skip step 2 and some modules do nothing. Storage ESP won't show chests until **Chests** is on, and Auto MLG won't save
you until you pick something for it to use. The tables below say what to turn on for each module.

Sliders and other numbers already start on tested values, so you can leave them alone.

> Only use Erebus on servers that allow clients like it. No setting makes a module safe from every anticheat.

## Install it

You need Minecraft **26.4**, **Java 25** and **Fabric Loader** 0.20.1 or newer.

1. Download [Fabric API](https://modrinth.com/mod/fabric-api) for 26.4 (0.169.4+26.4).
2. Download `erebus-<version>.jar` from the
   [latest release](https://github.com/deepseek-acg/Erebus-Client/releases/latest).
3. Put both files in your `mods` folder and start the game with Fabric.

To update, replace the old Erebus jar with the new one. Your settings stay.

## Your first five minutes

1. **Press Right Shift** to open the menu.
2. **Open HUD** with the bottom right button of the first panel, and turn on **Notifications** and **Module list**.
   Notifications shows what modules tell you. Module list shows what is on, and with **Suffixes** on in its settings,
   often what a module is waiting for.
3. **Open a category**, such as Combat. Its modules appear in a panel beside it.
4. **Click a module** to turn it on. It is filled green while it is on.
5. **Right-click it**, or click its three dots, to open its settings.
6. **Give it a key.** Click the **Keybind** button at the end of its settings and press a key. Right-click the button to
   clear it.

The gear at the top opens everything else: messages, HUD, theme, client settings, sharing, the terminal and the map.
Where this guide says the HUD page or the Client page, those are the **HUD** and **Client settings** panels there.

| To do this | Do this |
| --- | --- |
| Open or close the menu | Right Shift to open, Escape to close |
| Close it with Right Shift too | Gear, then **Client settings**, then turn on **Menu key closes menu** |
| Find a module | Start typing in the menu. Initials work: "ca" finds Crystal Aura |
| Keep a module at hand | Middle-click it. The star at the bottom opens your favorites |
| Move or fold a panel | Drag it by its title, or press the arrow in its title |
| Open the map | M |
| Change these keys | The gear, **Client settings**, Keybinds |

**Try things in singleplayer first.** Most combat modules only go for players. Turn on **Target mobs** in the module to
practice on a zombie, and turn it off again afterwards.

## Turn these on before you fight

These protect you and your friends, and they start off like everything else.

- **Friends.** Open **Friends** in the first panel, type a name and press Enter. No module will attack that player.
- **Teammates.** This takes two places. On the Client page under **Friends and teams**, turn on how teammates are
  recognized: **Leather color**, **Armor trims** or **Scoreboard teams**. Then turn on **Ignore teammates** in
  the modules that have it.
- **Anti suicide** in Crystal Aura, Anchor Aura and Safe Anchor. Without it, they can kill you with their own blast.
- **Protect friends** in Crystal Aura, Anchor Aura and Safe Anchor. Without it, a blast aimed at someone else can still
  hurt a friend beside them.
- **Protect loot** in the same three. After a kill, it keeps their blasts away from the dropped items until you've picked
  them up.
- **Weapon only** in Trigger Bot, so it doesn't hit people with a block or food in your hand.
- **Swap back** in any module that has it, so you get your own item back afterwards.
- **Ignore bots** in Trigger Bot, Aim Assist and Silent Aura, so they skip a server's NPCs.

## Pick modules for what you play

You don't need all of these. Start with one or two, get used to them, then add more.

"Turn on" lists the switches worth turning on first. Some settings only appear once the one they belong to is on.

### Everyday

| Module | What it does | Turn on |
| --- | --- | --- |
| Auto Sprint | Keeps you sprinting | Works as it is. **Swim** also covers water |
| Auto Totem | Keeps a totem in your offhand | Works as it is. **Swap back**, **Pop alerts** |
| Fullbright | Lights up caves and nights | Works as it is |
| Player ESP | Shows players through walls | **Box** on Box or Corners, **Name tags**, **Health**, **Distance** |
| Auto Tool | Switches to the best tool as you mine | **Swap back**, **Save tools** |
| Inventory Manager | Puts your inventory back in a saved order at the press of a key | Press **Save** under a layout in the menu, then give it a key |
| Auto Mend | Repairs your gear with XP bottles while you hold right click | **Only looking down**, **Look down**, **Switch to bottles**, **Stop when repaired** |
| Freecam | Flies your camera while you stay put | **Freeze player**, **Disable on damage**, **Hide hand** |
| Trajectories | Shows where your arrow or pearl will land | **Impact marker**, **Entity hits**, **Through walls** |
| Fast Place | Places blocks faster while you hold right click | **Blocks only** |

### Sword and axe fights

| Module | What it does | Turn on |
| --- | --- | --- |
| Trigger Bot | Hits when your crosshair is on someone | **Weapon only**, **Wait for crit**, **Hit back first**, **Ignore teammates**, **Ignore bots** |
| Aim Assist | Helps your aim while you move the mouse | **Weapons only**, **Sticky target**, **Flick to release**, **Pause while eating**, **Ignore teammates**, **Ignore bots**. For bows, **Projectile aim** |
| W Tap | Resets your sprint for more knockback | **Only in trades** |
| Velocity | Takes less knockback | **Jump when you land**, **Players only**. Leave **Mode** on Jump reset: Packet is easy for anticheats to notice |
| Hit Select | Holds back clicks that wouldn't count | **Skip hurt targets**, **Always allow crits**, **Buffer click**, **Players only** |
| Auto P-Crit | Crits on your way down after you're hit | **Weapon only** |
| Shield Breaker | Disables a shield with your axe | **Swap back**, **Only facing you** |
| Auto Clicker | Clicks while you hold left click | **Preemptive**, **Pause for Trigger Bot** |
| Spear Swap | Reaches further with a spear from your hotbar | **With Auto Mace** if you use Auto Mace |
| Silent Aura | Attacks all around you without moving your screen | **Players** (it attacks nobody without it), **Ignore teammates**, **Ignore bots**, **Ignore behind walls**, **Wait for crit** |

Silent Aura already aims and clicks, so use it instead of Trigger Bot and Aim Assist, not with them.

### Crystals and anchors

| Module | What it does | Turn on |
| --- | --- | --- |
| Crystal Aura | Places and blows up crystals after you hit someone | **Anti suicide**, **Require weapon**, **Wait for your hit**, **Pause on use key**, **Yield to mouse**, **Anti weakness**, **Crystal optimizer**, **Wait out hurt time**, **Swap back**. Set **Place obsidian** to After a hit |
| Anchor Aura | The same with respawn anchors | **Anti suicide**, **Wait for your hit**, **Look back**, **Swap back**. Set **Shield** to Always |
| Safe Anchor | One anchor per key press, shielded | **Anti suicide**, **Use existing**, **Look back**, **Swap back**. Set **Shield** to Always |
| Anti Crystal | Blocks enemy crystals with obsidian or your shield | **Only armed opponents**, **Take over when lethal**, **Face danger**, **Swap back**, **Look back** |
| Anti D-Tap | Switches to a hotbar totem before a crystal hits | **Keep it stocked**, **Only when they aim at it**, **Take over** |
| Auto Pearl | Pearls you to your opponent, around walls. With a mace, lands on them and smashes | **Skip if in reach**, **Avoid crystals**, **Swap on the hit**, **Swap back** |
| Auto Hit Crystal | Hits and crystals someone after you pearl to them | **Wait for charge**, **Swap back** |
| Pearl Catch | Teleports you straight up with a pearl and a wind charge | **Swap back** |
| CPvP Tweaks | Drops a regear shulker, or throws a Turtle Master potion | **Auto Regear**, **Turtle Master** |

- **Safe Anchor, Auto Pearl and Pearl Catch** do one thing each time you turn them on, so give them a key.
- **Crystal Aura's Speed** has presets from Gentle to Max. Normal is a good start.
- **Spam while held** in Safe Anchor keeps placing anchors while you hold its key. Those have no shield and ignore Anti
  suicide, so they can kill you. **Finish every anchor** sets off the ones your crosshair slips off as you fall into the
  crater.
- Respawn anchors don't explode in the Nether.

### Mace

| Module | What it does | Turn on |
| --- | --- | --- |
| Auto Mace | Smashes at the end of a fall | **Aim**, **Flick to release**, **Auto switch**, **Swap on the hit**, **Swap back**. For elytra dives also **Elytra mace**, **Auto unequip**, **Re-equip**, **Re-glide** |
| Auto Stun Slam | Breaks a shield with an axe, then smashes. You aim | **Spear reach**, **Axe alone**, **Swap back** |
| Shield Nuker | Wears a raised shield down with fast smashes | **Swap back** |
| Auto Shield | Raises your shield when someone dives at you | **Any faller**, **Gliders**, **Fast approaches**, **Face attacker**, **Hotbar shield**, **Swap back** |
| Wind Jump | Jumps with your wind charge to go higher | **Below only**, **Own charges only** |
| Auto Pearl | Pearls onto your opponent and smashes them on the way down | **Swap on the hit**, **Swap back**. Give it a key |
| Attribute Swap | Uses another hotbar item for one hit, such as a Lunge spear | Set **Only while holding** to a key |

To smash and then crystal, turn on Auto Mace, Crystal Aura and CPvP Tweaks, and use a mace without Wind Burst. Auto Mace
throws them up with the hit, keeps your chestplate on, and Crystal Aura takes over. If an elytra dive doesn't throw them
high enough, CPvP Tweaks hits them again with your sword first. If it doesn't all fit in your hotbar, save a mace layout
with your elytra on and a crystal layout with your chestplate in Inventory Manager, and switch with a key.

### Healing and traps

| Module | What it does | Turn on |
| --- | --- | --- |
| Auto Pot | Throws healing and buff potions at your feet | **Heal**, **Buffs**, then the buffs you use (**Strength**, **Speed**, **Fire Resistance**), **Look back**, **Swap back**. To refill your hotbar, set **Refill** to When needed and turn on **Safe refill** |
| Auto Web | Webs your opponent at a good moment | **They rush you**, **You run**, **Under your mace**, **Keep view**, **Swap back** |
| Auto Lava | Pours lava on them and picks it back up | **Webbed**, **After your hit**, **They rush you**, **Pick back up**, **Keep view**, **Swap back** |
| Anti Fire | Puts you out with a water bucket | **Lava to obsidian**, **Not while ahead**, **Not mid combo**, **Look back**, **Swap back** |
| Auto Drain | Scoops up lava and water put down near you | **Lava**, **Water**, **Look back**, **Swap back** |
| Anti Web | Gets you out of cobwebs | **Water bucket**, **Pick water back up**, **Ender pearl** |

### Falling and bridging

| Module | What it does | Turn on |
| --- | --- | --- |
| Auto MLG | Saves you from fall damage | **Always save lethal falls**, then each item you carry: **Water bucket**, **Powder snow**, **Slime block**, **Hay and honey**, **Wind charge**, **Ender pearl**. Also **Pick water back up**, **Look back**, **Swap back** |
| Block Clutch | Places blocks under you when you're knocked off | **Let go of movement**, **Look back**, **Swap back**. Set **Bridge guard** to Always, and **Own falls** to Void to catch your own jumps too |
| Scaffold | Crouches at the edge for you as you bridge backwards | **Place**, so it places the blocks as well |
| Anti Void | Pearls you out of the void when nothing else can | **Swap back** |

### Blatant

Blatant modules are open cheats for servers with no anticheat. The Blatant page and panel open with a warning, turning any of them
on asks you to confirm first, and entering a new server turns them all off again. Turn them on only where the server
allows it.

| Module | What it does | Turn on |
| --- | --- | --- |
| HardLock | Locks your aim onto an opponent and holds it there, even with your mouse untouched | **Range**, **Priority**, **Target mobs**, **Through walls**, **Ignore invisible**, **Ignore bots**, **Ignore creative**, **Ignore teammates**, **Friends** |
| Flight | Flies freely at your own speeds | **Horizontal speed**, **Vertical speed** |
| NoFall | Stops fall damage | Works as it is |
| Speed | Runs at the speed you set | **Speed** |
| HighJump | Jumps higher | **Height** |

### Finding bases

| Module | What it does | Turn on |
| --- | --- | --- |
| Storage ESP | Shows storage and other signs of a base | The kinds to look for (**Chests**, **Barrels**, **Shulker boxes** and so on), **Outlines**, **Tracers**, **Alerts**, **Cluster alerts** |
| Player Blocks | Shows blocks that players placed | The kinds to show, **Building materials**, **Skip structures** |
| Light Finder | Finds torches and lit areas underground | The kinds of light, **Show lights**, **Alerts**, **Ignore structures** |
| Activity Radar | Shows machines, chests and mining around you | The kinds of activity (**Machines**, **People**, **Building**, **Global events**), **Markers**, **Labels** |
| Old Chunks | Marks chunks made in older versions, which can lead to old bases | **Show old** |
| Logout Spots | Marks where players logged out | Works as it is. **Tracers** |
| Seed Cracker | Works out the world seed from structures as you travel | All the structure kinds, **Crack automatically**, **Chat messages** |
| X-Ray | Hides everything but ores and storage | The ores you want, **Storage**, **Hide water and lava**, **Fullbright** |

On a server with anti-xray, X-Ray dims buried ores that are probably fake. Ones that touch a cave are real.

### BedWars

| Module | What it does | Turn on |
| --- | --- | --- |
| Bedwars Intel | Tracks every team, bed and player. Press **I** in a match to open it | Works as it is |
| Bed ESP | Shows beds through walls in their team's color | **Box** on Box or Corners, **Labels** |
| Anti Fireball | Hits fireballs back | **Near misses**, **Aim at thrower**, **Return view** |
| Auto Burrow | Walls you in while you dig through a bed defense | Works as it is |

Block Clutch, Scaffold and Anti Void, from [Falling and bridging](#falling-and-bridging), are useful here too.

### 1.8 combat servers

Click the gear, then **Legacy mode**. It shows only the combat modules that suit 1.8 fighting, and the same button
brings you back. It doesn't change the Minecraft version you play on.

| Module | What it does | Turn on |
| --- | --- | --- |
| Auto Clicker | Times each hit for when they can be hurt again | **Weapon only**, **Time the hit**, **Skip wasted clicks**, **Ignore teammates**, **Ignore bots** |
| Sprint Reset | Resets your sprint after each hit | Works as it is |
| Auto Block | Blocks with your sword between hits, where the server allows it | **Only in trades** |
| Auto Rod | Throws a rod or snowball to start a combo. You aim | **Start combos**, **Extend combos**, **Fishing rods**, **Snowballs** |
| Auto Heal | Heals when there's a gap in the fight | **Golden heads**, **Golden apples**, **Splash potions**, **Drinkable potions** |

Use Auto Clicker and Sprint Reset together. In testing, Auto Clicker alone was no better than normal clicking.

## Switch kits with module sets

A module set is a group of modules you switch to all at once, such as one for crystals and one for the mace.

1. Open **Module Sets** in the first panel. There is already a set for Crystal, Sword, Axe, UHC, Pot, Neth Pot, SMP, Mace
   and 1.8.
2. Click one to switch to it.
3. To make your own, turn on the modules you like, open **Edit sets** and press **New set from modules on**.

- **Give a set a key**, or set **Cycle key** to step through them in game. Both are under **Edit sets**.
- **Auto detect** switches by itself when you're handed a new kit.
- A set only turns modules on and off. It doesn't change their settings, so set each module up once first.

## The map

Turn on the **Map** module, then press **M**. It records the places you go from then on.

- **Drag** to move, **scroll** to zoom, **Space** to go back to yourself.
- **Right-click** anywhere to add a waypoint or copy the coordinates.
- **To mark things on it**, turn on what you want in the Map module: **Bases**, **Stashes**, **Structures**, **Players**,
  **Waypoints**. **Show in world** also draws them in front of you as you play.
- **For a minimap**, turn on **Minimap** on the HUD page.
- **Predicted structures.** Once the seed is known, **Show predicted** marks where villages, strongholds and more should
  be. The seed comes from Seed Cracker, or type it in **Known seed** there. This is only right on servers with normal
  world generation.

**Flying by itself.** The **Elytra Fly** module flies you to a spot on the map. It needs the Map module on, an elytra on
your back and fireworks in your hotbar.

1. In its settings, turn on **Take off for me**, **Use fireworks**, **Over the hills**, **Land at the end** and
   **Moving the mouse takes over**. The last one lets you take control back by flicking the mouse.
2. Right-click the map and pick **Fly here**. For longer routes, use the map's **Route** tab.

## The HUD

- **Turn elements on** one by one on the HUD page, or use a layout preset: PvP, Travel, Base or All.
- **Pick what each one shows.** Click it to see its settings. Server info stays empty until you turn on **FPS**, **Ping** or
  **Speed**, and Supplies until you pick items.
- **Background** puts a dark box behind an element so it is easier to read.
- **Move and resize** with **Open HUD editor**: drag an element to move it, scroll over it to change its size.
- **Keep HUD elements apart**, on the Client page, stops them from covering each other or your hotbar.

## Make it yours

- **Theme** has four presets and lets you change every color. Animations, blur, shadows, the menu backdrop and Erebus's own
  font are switches there.
- **Change menu**, on the Client page and in every menu, shows five menus to choose from. They all have the same
  modules and settings.
- **Menu colors**, on the Client page, can give the menu your theme's colors.
- **Advanced mode**, on the Client page, shows about 340 more settings for fine-tuning. You don't need them. While it is
  off they use tested values. When you turn it on, the switches among them start off too, so go through the modules you
  use.
- **Timing jitter**, on the Client page, adds small random changes to every module's timing. It is worth turning on.
- **Share settings** gives your setup to a friend as one line of text, or takes theirs. Pick the parts first, such as
  **Modules** and **HUD**. You see what an import changes before it happens, and your old settings are backed up.
- **Macro Editor** builds your own key macros without code: a trigger, then steps such as attack, wait or turn a module on.
  **ELI5 mode** turns it into simple blocks that snap together.
- **Terminal** lets you type instead of click. Type `help` to start.

Your settings are saved in `config/erebus` in your Minecraft folder. Copy that folder to keep a backup.

## Play on a phone

For MJLauncher (MojoLauncher) and similar launchers.

1. **Open the pause screen** and tap **Erebus** at the top left.
2. Tap the gear, **Client settings**, **Phone and touch**, and turn on **Touch mode**. Now you can hold a finger on something
   for a right-click and drag to scroll.
3. **Make your fighting modules favorites**: open a module's settings and turn on **Favorite**.
4. **Open the Quick panel** from the pause screen. It has a big button for each favorite.
5. To open it faster, tap **Quick panel** under **Keybinds**, pick a key with no dot, and add a launcher button that presses
   that key.
6. If a module needs a key held down, turn on **Tap to hold**. One tap holds it, the next lets go.

If a module does nothing while you hold attack, turn on **Input test** and hold the button. The attack line should say
**held yes**.

## When something doesn't work

| Problem | Try this |
| --- | --- |
| A module is on but does nothing | Look for a switch in its settings that is still off. The Module list often says what it is waiting for; turn on **Suffixes** in the element's settings to see it |
| It ignores a zombie in singleplayer | Turn on **Target mobs** |
| You don't see any messages | Turn on **Notifications** on the HUD page. Older messages are on the Messages page |
| A combat module stops now and then | They take turns using your mouse and hotbar, and pause in menus and in Freecam. Your own clicks and slot changes can also stop one |
| It attacked a teammate | Turn on the rules under **Friends and teams** on the Client page, and **Ignore teammates** in the module |
| It turned your camera when you didn't want it | Turn on **Yield to mouse** or **Flick to release** where the module has it, or lower its turn speed |
| An anticheat flags you | Turn off the module you added last. Keep **Velocity** on Jump reset, use slower speeds, and be most careful with Silent Aura |
| You want to undo your changes | In the Terminal, `reset <module>` puts one module back to how it started |
| You want to start over | Close the game and rename the `config/erebus` folder. Rename it back to get your setup again |

For how each module works in detail, see the [README](README.md).
