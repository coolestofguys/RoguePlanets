# Changelog

## 1.2.3

Made for Starsector 0.98.5a-RC9.

### Fixed
- A crash with Exotica Technologies (and possibly other mods that react to every dialog window) when one of this mod's story conversations opened, such as the Pathfinder Envoy's hail.

### Updating from 1.2.x or 1.0.x
Save-compatible: delete the old `RoguePlanets` folder from your mods folder, then put the new one in its place. A save that crashed this way loads and plays normally after updating.

## 1.2.2

Made for Starsector 0.98.5a-RC9.

### Added
- Support for TASC (Terraforming & Station Construction): most of this mod's world types can now be terraformed, and the rest are recognised properly. Without TASC, nothing changes.

### Fixed
- A crash when entering a system with a certain beacon in it, after loading a save.

### Changed
- One story ending's ship reward was far too generous. It's now a smaller ship, and in Survival Mode it arrives badly damaged.

### Updating from 1.2.x or 1.0.x
Save-compatible: delete the old `RoguePlanets` folder from your mods folder, then put the new one in its place. A save that crashed near the beacon loads and plays normally after updating.

## 1.2.1

Made for Starsector 0.98.5a-RC9.

### New
- One of the gates never finished.
- Diamond Rain, a new market condition for ice giants.

### Changed
- Condition tooltips now follow the base game's layout: description first, then one effect per line, with synergies in their own section showing whether they're working and which industries they need.
- Condition descriptions rewritten: shorter, plainer and more in keeping with the game's own.
- Protoplanetary Disk no longer adds ore and transplutonic ore. Instead, the dust shrouds the colony's orbital station: anyone attacking it fights with shorter weapon range and much shorter sight range.
- Chrono-Spatial Dilation now also speeds up population growth, scaling with colony size.
- Small story text fixes.

### Fixed
- A story guard attacked on sight if you were already hostile to its faction, which closed off one way through.

### Updating from 1.2.0 or 1.0.x
Save-compatible: delete the old `RoguePlanets` folder from your mods folder, then put the new one in its place.

Carries over into an existing save:
- Everything above, including the new story, which can start in an existing save.
- Diamond Rain is scattered across unclaimed ice giants the first time you load.

## 1.2.0

Made for Starsector 0.98.5a-RC9.

### New
- Tar worlds, and a few other new kinds of world for you to find.
- Two new market conditions.
- More things to find out on the frontier and in hyperspace. Some of them have a story to tell, and some will want to talk to you.
- Survival Mode support: in a Survival game, the mod's own shops, salvage and rewards follow Survival's prices and drop rates. Normal games are unchanged.

### Changed
- Nocturnal worlds are now always Cold, never have Mild Climate, and can no longer roll the richest tier of a resource. Their description was updated to match.
- Eden worlds: Fragile Biosphere now limits the colony to exactly one industry of your choice. The colony screen simply won't let you add a second.
- New looks for Chthonian worlds and Hydrocarbon Giants.
- A certain ship can now be put in storage and stays there. Whatever it is part of waits until you take it back out.

### Fixed
- Sub-Brown Dwarf, Halite, Chthonian and Snowball worlds sometimes showed "No description yet" when you hovered over them.
- Eden worlds named the wrong industry, refunded a random amount and built the industry anyway.
- The strange events tied to a certain ship never happened, and its odd jobs were no longer offered. Both now work as intended, and only while that ship is in your fleet.
- Two fleets showed their faction's name twice.

### Updating from 1.0.x
Save-compatible: delete the old `RoguePlanets` folder from your mods folder, then put the new one in its place.

Carries over into an existing save:
- All the fixes, the new descriptions and the new looks.
- The Eden change. A colony that already has more than one industry keeps them, but can't add another.
- Survival Mode support, if your save is a Survival game.
- One of the two new market conditions, scattered across unclaimed worlds the first time you load.
- The new things to find out there. They can turn up in an existing save.
- If you have a certain ship with you, its strange events start happening now. They were meant to all along.

New game only:
- Tar worlds and the other new kinds of world.
- The other new market condition.
- The Nocturnal changes. Nocturnal worlds already in your sector keep the conditions they spawned with.

## 1.0.1

- New: the in-game codex now has entries for the mod's market conditions and planet types. Each one stays locked until you find it: survey a world that has it, dock at a colony that has it, or visit a world of that type.
- Changed: a few of the stranger things that happen out there are now rarer, no longer grow more frequent over time, and stop once their story has run its course.
- Save-compatible with 1.0.0: just replace the mod folder.

## 1.0.0 (first public release)

- Six new planet types spawn across the frontier: Nocturnal, Halite, Chthonian, Sub-Brown Dwarf, Snowball and Sundered.
- A few one-of-a-kind worlds per sector.
- Over thirty new market conditions, many of them industry synergies.
- Something else, for those who explore far enough.
- Compatible with Starsector 0.98.5a. Requires a new game.
