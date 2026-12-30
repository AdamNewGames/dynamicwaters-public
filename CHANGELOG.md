# Dynamic Waters 15.1.0

Narrow mountain streams, faster Create water wheels, better waterfalls, lakes that find their way to the sea, and faster world loading. Dynamic Waters now also runs on Minecraft 26.1.2 and 1.21.11.

Available for NeoForge and Fabric on Minecraft 26.2, 26.1.2, 1.21.11 and 1.21.1, and for Forge and Fabric on 1.20.1.

## Good to know

- **A new world is recommended:** rivers take other ways in places. In an older world, rivers in new chunks may not line up with the ones you have explored.
- **No more very short mountain rivers:** rivers under 128 blocks are not made any more. To get them back, set Minimum length in the Mountain Rivers tab to No limit.
- **Lowland river tunnels:** the on/off switch is now a choice of Off, Old and New. If you had these tunnels on, set Tunnels to Old again (`lowlandRiverTunnels` in the config file, instead of `normalRiverTunnels`).

## New

- **Narrow streams:** little streams, two or three blocks wide, come down from the hills and join into the mountain rivers. They never make waterfalls. Choose Off, Few, Normal or Many in the Mountain Rivers tab.
- **Create water wheels:** with Create or Create Fly, a wheel in a river turns faster in a strong current and gives more SU for it, up to four times as much under a waterfall. By the bank it works as Create has it. A current made with the Flow Wand counts too. You can lower the limit or turn it off in the Current & Physics tab.
- **Distant Horizons:** the far view now has the rivers' valleys, not only their water, and it works with Turbo for Distant Horizons. The first drawing of the far land takes longer with rivers in it. In multiplayer, far land that Turbo draws on your own computer has no rivers.
- **Cave tunnels for lowland rivers:** the New setting gives lowland rivers the same kind of caves as mountain rivers. Tunnels are off by default for both.
- **A river biome of your own:** choose which biome rivers get in which land, for example a mod's own river biome in plains. The biome can come from any mod or data pack. It works for lowland rivers, mountain rivers and lakes: open River biome by land in the Lowland Rivers tab, or set `riverBiomes` in the config file.
- **Finding a tunnel:** `/dynamicwaters locate tunnel` shows the nearest river tunnel.

## Better rivers

- **Caves under rivers:** rivers no longer fill the caves under them with big blocks and pillars of rock. Only a rounded floor of rock stays under the water, so the caves keep their shape.
- **Where rivers begin:** a river now starts as one thin stream that grows wider on its way. Mountain rivers no longer begin at their full width, and lowland rivers no longer begin as separate puddles and patches of gravel.
- **Lowland waterfalls:** many now come down over uneven rock ledges, with ribs of rock in the water and boulders at the foot. Some stay plain.
- **Lakes with a way out:** lakes that mountain rivers run into now nearly always have a river out of them, on towards the sea.
- **More mountain river tunnels:** with tunnels on, mountain rivers go underground two to four times as often, wide rivers too.

## Faster

- **World loading:** a new world opened about a fifth sooner in our tests with Tectonic.
- **Maps and water colour:** river water no longer slows down minimaps such as Xaero's, or chunk building.
- **Searching for structures:** `/locate structure` and mods such as Explorer's Compass no longer work out the rivers round every place they look at, which could hold up a server for minutes.
- **Servers:** the current costs the server much less when there are many boats, items and fish in the rivers.

## Fixes

- **Tectonic 2 and older Larion:** creating a world no longer fails with "Failed to load registries".
- **Tectonic on Fabric:** Tectonic's own river valleys no longer stay in the terrain next to Dynamic Waters' rivers.
- **Tectonic message:** it no longer appears in the chat each time you join a world.
- **Boats:** they no longer sink when rowed up a one-block step.
- **River bed:** no more ridges of rock across the bed at one-block steps.
- **Frozen waterfalls:** waterfalls on lowland rivers stay open in cold biomes, as the River Ice option says.
- **Lakes at river heads:** no more walls of water at their edges, or dry pits in them.
- **Rivers that stopped:** mountain rivers no longer end in the middle of the land. They run on to the sea, a lake or a bigger river.
- **Villages by rivers:** village paths lie on the ground instead of hanging over the river bank, and are made of planks over water.
- **Dams in tunnels:** a dam in a river tunnel now stops the current below it too.
- **Mountain rivers on plains:** their banks slope down gently to the land around them instead of standing up as a wall.
- **Waterfalls:** no more thin rock walls standing free in front of a fall.
- **Trees and temples:** trees no longer grow in rivers that run high above the sea, and temples, huts and igloos no longer stand on waterfalls.
