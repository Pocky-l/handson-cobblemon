# Changelog

All notable changes to this mod are documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.2.1] - Unreleased
### Fixed
- With [Gnetum](https://modrinth.com/mod/gnetum) the screen no longer turns black when you hold up the Pokedex.
- With a shader pack, the hand that pets a vanilla animal in [Hands-On Vanilla](https://www.curseforge.com/minecraft/mc-mods/hands-on-vanilla) no longer shows through grass or anything else in front of it when both mods are installed.

## [1.2.0] - 2026-12-27
### Added
- A new option, Pet wild Pokemon (`pet_wild`). Turn it off and only Pokemon with an owner can be petted. Off in a server's config file, it is off for everyone there.

### Fixed
- With [Punchy!](https://www.curseforge.com/minecraft/mc-mods/punchy) you see one hand, not two, while you pet or feed a Pokemon, lay Poke Balls on the Healing Machine or hold the Pokedex. Punchy! lends its hands for it.
- If you switch that off in Punchy!'s menu, or use a Punchy! too old to lend its hands, only Punchy!'s hands are seen and the Pokedex opens as Cobblemon's own screen.
- With Punchy! the Pokedex in your hand lies as usual, with its screen on.
- With [First-person Model](https://www.curseforge.com/minecraft/mc-mods/first-person-model) your own body no longer covers the Pokemon you pet, and no second Pokedex shows under the one you hold up.
- If another mod keeps your hands from being drawn, the Pokedex goes on in Cobblemon's own screen.
- Emotes, parkour moves and player models of other mods are no longer bent out of shape while a player pets, feeds, heals or holds up the Pokedex.

### Changed
- Needs [Diegesis](https://www.curseforge.com/minecraft/mc-mods/diegesis) 1.0.0-beta.33 or newer.
- The server and every player need 1.2.0: a side with an older version is refused at the join with a message that says so.

## [1.1.0] - 2026-12-23
### Added
- In VR ([Vivecraft](https://www.curseforge.com/minecraft/mc-mods/vivecraft)), played standing, the Pokedex opens in the air before you: either hand carries it, both pull it bigger, and a beam or a finger presses its buttons.
- In VR you scan Pokemon through a glass pane over the Pokedex in your hand.
- In VR you stroke a Pokemon with your own hand, and an open palm held out low calls it to you.
- In VR you hold a berry, medicine, evolution stone or TM out to your own Pokemon and it takes it, without a button.
- In VR your party's Poke Balls lie in your own hand at the Healing Machine: pass it over the tray to lay them, and hold it there to get them back.
- In VR you take a Pokemon's Poke Ball off the party panel at your wrist and throw it: the Pokemon comes out where it lands, and one thrown at a wild Pokemon starts the battle.
- In VR you lift the campfire pot's lid off in your hand, stir the soup with a ladle and dip a bowl, bottle or cup to bring it out full.
- In VR the PC, the TM Machine, the pasture and the Pokedex on a lectern are worked on their screens, with a finger or a beam from your hand, and typing brings up the headset's keyboard.
- In VR the PC starts by itself when you step up to it and look at it, and shuts down when you walk away.
- Players around see a VR player's Pokedex, Poke Balls and treats in the hand where it really is, when they and the server have Vivecraft.
- The options in game have a size for the Pokedex in VR.

### Changed
- The server and every player need 1.1.0: a side with 1.0.0 is refused at the join with a message that says so.

### Fixed
- In VR the Pokedex no longer opens as an empty panel that only Escape closes.

## [1.0.0] - 2026-12-22
### Added
- Using the Pokedex raises it in both hands like a tablet: you click, scroll and search right on its two displays with the world still in view.
- The Pokedex in your hand keeps its screen on the page you left, and held up it breathes, sways and tilts gently after the mouse.
- You can walk, jump and sneak with the Pokedex up, unless you are typing in its search.
- Players around see you hold your Pokedex up in both hands, without seeing what is on its screen.
- Pet Pokemon by hand: right click one with an empty hand to stroke its head, and it sways under your hand and hops with hearts when you let go.
- Players around see you petting, and a wild Pokemon or your own clicked from a few steps away walks up to your hand.
- Cobblemon's campfire pot is a station at the fire: lift the lid, drop the ingredients in and scoop the dish out by hand.
- Dishes served in a bowl, bottle or cup cook without it, and the container is taken from your inventory when you scoop, one per serving.
- Cobblemon's TM Machine is a station: its whole screen lights up inside the lifted glass lid, and picking a move lays its disc and ingredients in.
- Cobblemon's PC is a station: your storage opens on the monitor's old desktop, with windows, a start menu and a taskbar.
- The PC has two little games drawn with your own Pokemon, Pairs and Shadows, and the lead of your party lives on its desktop.
- A Wiki on the PC opens the official [Cobblemon Wiki](https://wiki.cobblemon.com) live in an old-style browser.
- Cobblemon's Pasture is a station: its screen opens on the block's small monitor.
- A Pokedex put on a lectern is read where it lies, right on its displays.
- The Healing Machine takes your Poke Balls from your hand onto its tray, and they fly back into your hand when the heal is done.
- Berries, candies, mints and treats are fed from your palm, and your Pokemon eats them in two bites.
- Medicine is given by hand: potions are sprayed on, drinks held to the mouth and powders shaken out over the head.
- Evolution items, TMs, Ability Capsules and feathers are pressed to your Pokemon's chest by hand.
- An item given to hold through Cobblemon's wheel goes from your palm to where your Pokemon wears it, and the old one comes back.
- Options in game behind the config button in the mod list (on Fabric with [Mod Menu](https://modrinth.com/mod/modmenu)) turn off any mechanic or station.
- The mod is needed on the server and in every player's game, and a side without it is refused at the join with a clear message.
- Needs [Diegesis](https://www.curseforge.com/minecraft/mc-mods/diegesis) in every player's game, and on Fabric on the server too.
