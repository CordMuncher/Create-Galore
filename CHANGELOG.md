# Changelog

Each pack version gets a section here, with **Added**, **Fixed** and **Removed** where they apply. The release
workflow copies the section for the version in `pack/pack.toml` to the top of the GitHub release, and the build
fails when that section is missing. Notes never name the pack's owner or any player: say "a player reported" or just
describe the fix (the build fails on a name it knows).

## 0.7.12

Airships hold still in the picture while you fly them.

### Added
- Create Galore Bridge 1.225.0. Update the server and every player together.

### Fixed
- With DLSS, FSR or frame generation on (Photon), parts of a moving airship, boat or other ship flickered and tore. DLSS was told that the ship's stained glass and tinted windows, controls such as steering wheels and levers, the letters on signs and the outline around the block you look at stood still in the world while the ship moved on. They now move with their ship.

### Removed
- Nothing.

## 0.7.11

Six of the book's ready-made vehicles work as their steps say.

### Added
- Create Galore Bridge 1.224.0. Update the server and every player together.
- Ask the Book: the steamer has a ladder and a trapdoor of its own out of the hold.

### Fixed
- Ask the Book: the private jet's fuel tanks took no lava by hand, so the bucket spilled over the wing. They are Platinum Fluid Vessels now, which take buckets, and the steps say so.
- Ask the Book: turning the buggy hard left put its brakes on.
- Ask the Book: the sky crane and the scout helicopter took off by themselves near sea level and would not land. They weigh a little more now and stay parked until you raise the lever. They climb about 6 blocks a second and hover up to about y 145. The Field Guide has the new numbers.
- Ask the Book: the gunship's cockpit door opened by itself high up.
- Ask the Book: nobody could climb out of the steamer's hold through its hatch.

Print a vehicle again to get its fix.

### Removed
- Plain Fluid Tanks from the private jet.

## 0.7.10

The book's submarines can be boarded, dived and left again.

### Added
- Create Galore Bridge 1.223.0. Update the server and every player together.
- Ask the Book: the submarines have ladders down the outside of the hull, so you can climb from the water to the hatch. Print one again to get them.
- Ask the Book: the build check refuses a submarine whose hatch nobody can open or climb out of, and a sea water pipe that also touches the Oxygen Diffuser. On other builds it points out iron doors and trapdoors that nothing works.

### Fixed
- Ask the Book: the hatches of the submarines opened only to redstone, and nothing on board worked them. They are copper or locometal now, and open by hand from both sides.
- Ask the Book: a pipe in the submarines burst soon after the Electrolyzer was switched on, because sea water and oxygen met in it. An Encased Fluid Pipe keeps them apart now.
- Ask the Book: a new submarine dived to 20 blocks by itself as soon as its air was on. It waits at the surface now until you set a depth.
- Ask the Book: the steps for a first dive say to shut the hatch before the air goes on. An open hatch, even at the surface, lets the sea fill the cabin. The Field Guide says so too.

### Removed
- Iron hatches from the book's submarines.

## 0.7.9

The test world for the Book's builds hands you every part and lets you climb aboard.

### Added
- Create Galore Bridge 1.222.0. Update the server and every player together.
- Test world: a build you can't get into from where you stand now has a staircase to its way in, such as a submarine's hatch. It goes away once the build is assembled. An iron hatch at the way in stands open, and a Lever to shut it is in your inventory.
- Test world: Scaffolding and a spare Physics Assembler are in your inventory.
- Ask the Book: the steps for submarines and larger boats say how to get aboard a freshly printed one, which hangs above the water until it is assembled.

### Fixed
- Test world: what the book's steps tell you to add by hand, such as the Shaft for a submarine's Electrolyzer, is in your inventory now. That goes for later answers on the same page too.
- Test world: the dock has ladders in its edge, so you can climb back up after falling into the water.
- Test world: a build drawn with empty space under it stands on the ground instead of hovering over it.
- "The underground air is calm" no longer comes up while you swim in the sea or stand under open sky. It shows only with ground overhead, and "You return to the surface" no longer follows every swim.

### Removed
- Nothing.

## 0.7.8

A fix for walls of random block textures that hung in the air near Create machines and went away when you moved.

### Added
- Create Galore Bridge 1.221.0. Update the server and every player together.

### Fixed
- Walls of random block textures near Create machines. Flywheel, which draws Create's moving parts, and Colorwheel, which does so under shader packs, copy a table of all contraptions, trains and ships to the graphics card every frame. They made too little room for it there, so about 5 kB a frame landed in memory that belonged to something else. When that was Sodium's list of see-through blocks, their corners jumped to random places and stretched across the sky. The table now has enough room. This happened only with graphics cards that support OpenGL 4.6 (all current NVIDIA cards), with any shader pack and without one. The copying is measured to stay in its place now; that it was behind every wall players saw is very likely, but still has to show in play.
- Flywheel also had its copying start before it had told the driver about the list of what to copy where. It now tells it first.

### Removed
- Nothing.

## 0.7.7

A small speed-up. Four mods asked the same questions over and over while a frame was being made, and the answers are now found once or sooner. Nothing looks or behaves differently. In a test copy of the pack at a busy base, those questions went from about 12% to 4% of the work on Minecraft's main thread, roughly 1 ms a frame by estimate. How much it gives on your machine depends on what is in view.

### Added
- Create Galore Bridge 1.220.0. Update the server and every player together.

### Fixed
- Iron's Spells: for every mob drawn, the game checked in a slow way whether you wear the Ring of Invisibility. That check is now much cheaper.
- Subtle Effects: the search for places for fireflies and biome particles looked up the season and biome at every spot first, up to four times for the same one. It now rules out spots in solid blocks, water and light first, and looks up each biome once. Fireflies appear where and as often as before.
- IrisVeil: at every draw it searched for a part of Create Simulated by name. It now finds it once.
- The Aether: looking for a worn cape no longer spreads over several processor cores, which the frame had to wait for.

### Removed
- Nothing.

## 0.7.6

Ask the Book's vehicles: thrusters that stay fed, doors you fit through, and nothing that opens by itself.

### Added
- Create Galore Bridge 1.219.0. Update the server and every player together.
- Ask the Book tells you to take the Physics Assembler out once a vehicle is assembled, and balances the vehicle as it is without it. The vehicle stays in one piece, and any Physics Assembler placed on it later takes it apart again. The Field Guide's ship page says so too.
- Ask the Book's check notices a door, trapdoor or gate that a throttle, lever, steering wheel or Redstone Link beside it opens and shuts by accident.

### Fixed
- Create Propulsion: a Solid Fuel Thruster next to a barrel of fuel burned one item and stopped. It takes the next one by itself only with its hatch open, and every thruster starts with the hatch shut. Thrusters printed from a schematic now keep the hatch as it was saved, Ask the Book prints them with it open, and it tells you to right-click a thruster placed by hand once with a Wrench. Thrusters you already have need that one click too.
- Ask the Book knows which engines never take fuel from a barrel beside them (Portable Engines, Boat Engines, burners), that a hopper doesn't feed a Blaze Burner, and that a liquid Thruster needs a pump. Its check says so when a build gets it wrong.
- Ask the Book took a one-block trapdoor in a side wall for a way in. Its check now measures whether a player fits through.
- The finished cars had such trapdoors for doors, and steering or the throttle flapped them. Ten cars now have real doors with a window, and the buggy, both vintage cars and the monster truck are open at the seats. Print a car again to get the change.
- The side panels of four finished planes (biplane, stunt plane, triplane, coal jet) flapped with the controls, and so did the gunship's left door. They are fixed panels now; the gunship keeps its right door.

### Removed
- Nothing.

## 0.7.5

### Added
- Create Galore Bridge 1.218.0. Update the server and every player together.

### Fixed
- Running thrusters no longer drag the frame rate down near their exhaust. The smoke puffs grew so big that dozens of them each filled the screen, and a shader pack lit every one of them, even those hidden behind others. The exhaust now covers the screen only a few times over; the biggest puffs are thinned out up close, and flames and smoke further away stay as they were.

### Removed
- Nothing.

## 0.7.4

Cars and other builds that run on burners start after being printed.

### Added
- Create Galore Bridge 1.217.0. Update the server and every player together.

### Fixed
- Create Propulsion: a Solid Burner or Liquid Burner placed by a Schematicannon, or printed in the Book's test world, had room for no heat at all. It burned its fuel, stayed cold, and the Stirling Engine on top never turned, so cars and other vehicles built from a schematic never started. Printed burners now heat up like ones placed by hand. Burners that were already printed are repaired by themselves, with their fuel kept, when the area they are in loads.

### Removed
- Nothing.

## 0.7.2

Turning on shaders no longer throws you off the server.

### Added
- Create Galore Bridge 1.215.0. Update the server and every player together.

### Fixed
- Turning on or changing a shader pack while on a server could end in "Timed out" and the main menu. It happened most the first time a pack loaded, when loading takes longest, and with any shader pack. The game went quiet towards the server while it loaded, and the server took the player for gone. It now keeps answering until the shaders are ready, however long that takes. The game still stands still while they load.
- Create Aeronautics: a shader load of more than 25 seconds could also leave ship movement on a slower connection until you rejoined. It stays on the fast one now.

### Removed
- Nothing.

## 0.7.1

### Added
- Create Galore Bridge 1.214.1. Update the server and every player together.

### Fixed
- The test world for the Book's builds hands you the real Field Guide. In 0.7.0 it was a plain book that couldn't be opened, so nobody could ask the Book for a change in there.

### Removed
- Nothing.

## 0.7.0

Close your eyes and try a build out before you gather a single block for it.

### Added
- Create Galore Bridge 1.214.0. Update the server and every player together.
- Ask the Book: **Imagine it** on any 3D model. Pay one diamond, close your eyes, and you stand in a test world of your own with the build finished in front of you, the way a Schematicannon leaves it. Assemble it, fuel it and drive, fly or sail it.
- Land vehicles and aircraft stand on an endless concrete plain, with walls that carry their height in huge numbers. Boats and submarines wait beside a dock on endless deep water, with rows of hoops under the surface.
- In your hands there: fuel that never runs out, a Wrench, Engineer's Goggles, Super Glue, a Water Bucket, a Thermometer and the Field Guide. The top of the screen shows your height, how fast you climb and your speed.
- Ask for a change while you're in there. Close the book when the new version is ready: your eyes close again, and it stands at the start in place of the old one.
- One diamond pays for one page of the book, for good: every version on that page can be tried as often as you like. Pages you paid for never drop out of the book.
- You can only start near your spawn point (64 blocks), with no monsters around, nothing chasing you and 15 seconds after the last blow, so it is no way out of a fight.
- Your own inventory, armor, accessories, levels, hunger and health stay home exactly as they were. Nothing goes in and nothing comes out, and leaving the game or a server crash in the middle of it costs you nothing.
- Nothing hurts in there: no damage, hunger, thirst, cold or heat. The Thermometer still shows the real cold up high, so you can tell whether a build needs a closed cabin.
- Every player gets their own test world, so several can try builds at the same time.
- Field Guide: a new page, Try a Build First.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.107

With DLSS or FSR on, mobs and chests take less work to draw, and more groundwork for future shader packs.

### Added
- Create Galore Bridge 1.213.0.
- Groundwork for future shader packs: the exhaust of Create: Propulsion's thrusters now counts as moving air. The shader packs you have now don't use it, so nothing changes with them.

### Fixed
- With DLSS, DLAA or FSR on, the motion of mobs, chests and signs was worked out corner by corner every frame, also for those standing still. It is now worked out once for each moving part, and not at all for what stands still, so a base full of animals and chests takes less processor time. They look the same.
- With shaders switched off, the Bridge kept the last few machines near you in memory until you left the world.

### Removed
- Nothing.

## 0.6.106

Ask the Book keeps your pages in order and your half-typed questions safe.

### Added
- Create Galore Bridge 1.212.0. Update the server and every player together: an older one on either side turns Ask the Book off until both match.
- Ask the Book: pin pages to the top, give them names of your own, and sort them into folders. A page started inside a folder stays in it. Your old pages are all still there.
- Pinned pages and pages in folders no longer drop out when the book reaches 50 pages (up to 50 of them are kept on top of that).

### Fixed
- Closing the book halfway through a question lost what you had typed. The question now stays on its page, the book opens there again next time, and it's still there after leaving the game. Choices picked on a card but not sent stay too, until you leave the world.
- A half-typed question no longer follows you onto another page: every page keeps its own.
- Tearing a page out of the book asks for a second click, so a slip of the mouse can't lose a page.

### Removed
- Nothing.

## 0.6.105

Mobs, chests and items take less work to draw while a shader pack is on.

### Added
- Create Galore Bridge 1.211.0.
- A switch for the fix below: `-Dcreate_galore_bridge.bulkModels=false` in the instance's Java arguments goes back to the old way. Use it if mobs, chests or items ever look broken with a shader pack on.

### Fixed
- With any shader pack loaded, Sodium wrote the models of mobs, chests and items one corner at a time instead of in one go. The Bridge brings the quick way back, so they take less processor time to draw. It matters most around a base with many animals and chests; without shaders nothing changes.
- The flying moonworm in the Twilight Forest was lit from the wrong side with a shader pack on.

### Removed
- Nothing.

## 0.6.104

More groundwork for future shader packs. With the shader packs you have now, nothing changes.

### Added
- Create Galore Bridge 1.210.0.
- More groundwork for future shader packs: a shader pack can ask the Bridge what moves the air and the water around you (propellers, thrusters, jets, fans, ships' screws, craft and trains that pass by, players and animals), so its plants and water can move with them, and how thick the smog around you is.

### Fixed
- The map of the far land's heights that the Bridge gives a shader pack could stop growing for the rest of a session when Distant Horizons lost a question. The Bridge now reads those heights itself, and much sooner.

### Removed
- Nothing.

## 0.6.103

No more walls of block textures hanging in the air.

### Added
- Create Galore Bridge 1.208.0.

### Fixed
- Giant flat sheets of block textures could hang in the air and the water they came from could vanish, now and then and mostly around a busy base, until the area was redrawn. A wrong sum in Sodium could make the graphics card read water and glass faces from the wrong place in memory after a nearby block changed. The Bridge corrects the sum, with and without shaders. If it ever steps in, the game log says so once.

### Removed
- Nothing.

## 0.6.102

Clouds that hold their shape in old worlds.

### Added
- Create Galore Bridge 1.207.0.
- More groundwork for future shader packs: the wakes the Bridge hands a shader pack now cover ships up to 120 blocks away, and a shoal of fish no longer crowds a ship's wake out.

### Fixed
- The older a world got, the faster Winds & Weather's clouds changed, until in a world played for days they changed shape several times a second. They now drift at the same calm speed at any world age, and the clouds and the mod's rain follow the same weather map, so its rain falls where its clouds show it.

### Removed
- Nothing.

## 0.6.101

Ask the Book stays in character, and the page tells you when to take it with a pinch of salt.

### Added
- Create Galore Bridge 1.206.0.
- A line at the bottom of Ask the Book: "Ask the Book is AI and can make mistakes."
- Hover over a vehicle the book shows you and its bottom left corner says its numbers are estimates, to try in your world. Vehicles on your older pages have it too.

### Fixed
- The book no longer talks about test servers, scripted pilots or whether anyone has flown a design yet. It gives a vehicle's numbers as estimates instead.

### Removed
- Nothing.

## 0.6.100

Ships, submarines and Create production halls complete the book's finished designs. They were driven, dived and run with real items on a test server; nobody has used one by hand yet, so tell us how they do.

### Added
- Create Galore Bridge 1.205.0.
- **Eight boats and four submarines from Ask the Book**, from a small launch to a brigantine and from a yellow explorer to a grand old Nautilus, plus 14 parts for ships of your own.
- **Create production halls from Ask the Book**: ore works, bakery, kiln, smokehouse, laundry, brass, alloy and press works, precision mechanisms, a storage sorter and glasshouses, in three styles, on Water Wheels or an engine.
- The book's check finds more builds that can't work: cars whose engine is too weak for their wheels, vehicles nothing steers, Redstone Links that only send or only listen, craft that drive backwards or turn left when steered right, sails that need a rudder, Physics Assemblers standing on the ground, lanterns, doors or torches that nothing holds, and machines that would drop, burn or jam items.
- The Field Guide has a page on cars and trucks: engines, wheels, steering, speed and hills.

### Changed
- The book keeps an airship's height when you have it changed: the burners are set again for the new weight.
- The book can cover a finished plane, car or ship in planks or stone, not only dye it.

### Fixed
- When the book improves a build of yours, it keeps how you set it: Tires, suspension, engine speed, link signals, filters, copycat paint and Super Glue come along into the model and its schematic. What your chests and burners hold never does.
- The book can change a setting on your build, such as a car's suspension, and lists what to set where.
- About 300 modded blocks (Copycat Wings, TFMG engines, supports, seats, ship rudders and more) kept pointing the old way when a schematic or structure was turned. They now turn with it, so ships printed facing east or west steer the right way.
- Crushing Wheels sometimes spilled ore when their dust settled between them.
- The book's camper van was printed without its side door.
- Lanterns hung in mid-air when the book gave an airship a new balloon.
- The boat speeds the book promises are close to what boats really do.
- The take-off runs the book gives are longer, as measured, and the private jet's is 100 to 150 blocks.
- The book counted a Stirling Engine nobody had set as slower than it runs.
- The book saw sails in the wrong colour when it checked its own drafts.
- The Field Guide's airship, sailing and submarine pages have the right steering and numbers.

### Removed
- The book's old laid-out submarine. The new designs replace it.

## 0.6.99

Cars, trucks, helicopters and new planes join the book's finished designs, and the book now asks when a request is wide open. The vehicles were driven and flown on a test server; nobody has taken one out by hand yet, so tell us how they handle.

### Added
- Create Galore Bridge 1.204.0.
- **Cars and trucks from Ask the Book that really drive**: a pickup, trail truck, sports car, rally car, buggy, two vintage cars, tractor, camper van, ice cream van, three long-nose trucks, a monster truck and a fire engine, in the colours you ask for. Right-click the Physics Assembler, add fuel, and drive with one lever (throttle and brakes) and a Steering Wheel.
- **A car of your own.** Describe it and the book builds its body on a tested chassis, with doors, wheel arches, lights and bumpers to pick from.
- **Five helicopters from Ask the Book**: scout, rescue, gunship, sky crane and camper. They fly about 18 blocks a second with a level cabin and hold the height you set on the lever.
- **Helicopter parts** (cockpits, cabins, an engine deck, tail booms, skids and more), so the book can put together a helicopter to your description, in your colours.
- **Eight finished planes from Ask the Book**, from a stunt plane to a private jet that levels itself, plus 24 plane parts. The book also puts a plane together from the wing, tail, fin and colours you pick, and its schematic prints complete.
- **The book asks when a request is wide open.** "Make me a plane" gets a card with a few questions and choices to click. Skip any you don't mind, or type your own answer. Say what you want from the start and the book gets straight to it.
- The book's page list and its notice say when it is waiting for your choice.
- The Field Guide's Helicopters page explains the tilting rotor head and holding height.

### Fixed
- Trucks from the book lay on their belly, lacked the engine power to move, or rolled away as soon as they had fuel.

### Removed
- The book's old helicopter layout, which was slow and flew nose down. The new designs replace it.
- The book's old laid-out planes, which tipped over at full power. The new ones replace them.

## 0.6.98

Ask the Book starts building from finished designs that were printed and flown on a test server. Nobody has flown them by hand yet, so tell us how they handle.

### Added
- Create Galore Bridge 1.203.0.
- **Eight new airships from Ask the Book**: a zeppelin, a freighter with a loading bay, a sky galleon, a flying cottage, a whale, a small skiff, a hot air balloon and a sightseeing ferry, in 32 colour versions. Ask for one, or for ideas, and the book fits it to your wishes.
- **A balloon made to measure.** The book can fit one to a cabin, cottage, ship hull or boat, so it hangs level and stops climbing at the height you want.
- **The book's schematics are complete.** A vehicle you save from the book prints with its Super Glue, lever positions, link signals and wheel suspension, so it can be assembled as it stands. Parts that turn are glued apart from the hull.
- **Painted copycats in the book's models.** The picture on the page shows the block each copycat wears, and the Schematicannon prints it dressed.
- The book's models can be up to 48 blocks long (was 32).

### Fixed
- **Ask the Book called working vehicles broken.** Its check now understands tilting helicopter rotors, planes that lift off with the nose raised or have their elevator in front, steering through Redstone Links, ship and submarine rudders, and gearing on Swivel Bearings. An engine that sits high up on a parked vehicle is mentioned, not refused.
- Ask the Book now reads the settings of a vehicle that stands in the world (engine speed, wheel suspension, what copycats wear), so its advice on your own build is closer to how it really drives.
- Ask the Book now notices fence and wall posts that stand on slopes and hang half a block in the air.
- **Assembling a big ship could leave part of it behind** where two Super Glue areas meet. It depended on where in the world the ship stood.
- **A schematic turned before printing ran everything behind a Rotation Speed Controller backwards.**
- **The Schematicannon skipped potted plants and tall Steam 'n' Rails smokestacks** without saying so. It prints them now.
- **Pre-glue glued moving parts to the hull** on schematics that bring their own glue. It now leaves those schematics as they are.
- Wheels in the book's cars were printed with no suspension, so the body lay on the ground, and an inverted Throttle Lever started at full power.

### Removed
- The book's old laid-out airships, which didn't leave the ground as drawn. The new designs replace them.

## 0.6.97

### Added
- Create Galore Bridge 1.202.0.
- **Ask the Book answers with Claude Opus 5.6** at medium effort. The price per token is the same as Opus 5.5. A server whose settings file still names Opus 5.5 moves over by itself at its next start, once; any other model in it stays, and so does Opus 5.5 if you set it back afterwards.
- Long answers have more room: the default output limit is now 64,000 tokens.

### Fixed
- **An answer could fail when the book looked something up on the web in the same step as using its own tools**, and after one such failure it stopped using the web until the server was restarted.
- **An answer cut off right after a paused web search could fail** instead of being asked again.

### Removed
- Nothing.

## 0.6.96

### Added
- Create Galore Bridge 1.201.0.

### Fixed
- **A Schematicannon printed Ask the Book's machines without their belts.** Only bare shafts arrived, because a schematic made from blocks alone doesn't say how long each belt is. The cannon now measures the belt from the blocks.
- **A Linked Throttle Lever kept sending from the spot where a vehicle was built.** Assembling the vehicle left an invisible copy of the lever behind that held its last signal, so some cars never moved. The Linked Analog Lever did the same.
- **The server could crash when a ship was removed while pieces of it were still coming loose.**
- **Smog from fan smelting got lost in a narrow flue**, and some smelted items skipped the smog pressure check.

### Removed
- Nothing.

## 0.6.95

### Added
- Create Galore Bridge 1.200.0.
- **Less work each frame with Photon and DLSS.** Water and see-through particles hidden behind something are no longer lit first and thrown away after, masks only FSR 3 uses are no longer made for DLSS, and the motion of moving things is written about a third faster. The picture stays exactly the same.

### Fixed
- **Photon lit every hidden bit of water in full.** The Bridge's additions to Photon had switched off the graphics card's own early check for what is hidden.

### Removed
- Nothing.

## 0.6.94

The game starts faster. Nothing in it changes: the same models, blocks and structures load, only sooner.

### Added
- Create Galore Bridge 1.199.0.

### Fixed
- **Launching was slowed down by two sail blocks.** For every line of a block's model file, the game checked every state the block can be in. Aeronautics Winds' cotton and canvas sails have 30,240 states and up to 7,614 lines each, so those two blocks alone took 289 million of the pack's 368 million checks, all on one processor core while everything else waited. The Bridge now looks the states up in an index. On a 4-core test machine the menu came up after 94 s instead of 115 s.
- **Every world start unpacked and read 2,900 structure files again** to find that nothing in them needed converting. The Bridge's structure cache now remembers those files, so the background work at every world start went from 15 s to 2 s.

## 0.6.93

### Added
- Create Galore Bridge 1.198.0.
- **Less work each frame with shaders on.** Ship hulls' shade under water is worked out once a frame instead of once for every terrain pass of the sun's shadows, and wakes only for shader packs that draw them. The picture stays exactly the same.
- **Groundwork for future shader packs:** the copy of the blocks around the player is read about twice as fast while you move and goes to the graphics card in far fewer pieces, with the same blocks in it.

### Fixed
- **The sea could shade a ship's deck again after switching or reloading shaders.** The Bridge could use settings it remembered for a shader program that was already gone.

### Removed
- Nothing.

## 0.6.92

A security pass over the updater and the Create Galore Bridge.

### Added
- Create Galore Bridge 1.197.0.
- **Server-wide limits for Ask the Book.** `server_daily_questions` (default 300) caps the questions all players together can ask in a day, on top of each player's own limit, and `min_permission` (default 0; 2 for operators only) sets who may ask. New servers get both lines in `field-guide-ai.properties`; on an existing server, add them there to change the defaults.

### Fixed
- **The server's update check ran the Server Setup app without checking it.** It now runs the downloaded app only when it matches the checksum the release lists, and takes only a plain version number from GitHub, so a tampered or broken download is never run.
- **Players and servers updated to the branch even when the release build failed.** The updater now installs the latest release's pack, read at the exact commit that release was built from and checked against its checksum.
- **Updates could come over plain http.** The updater refuses http:// pack addresses and redirects to http://, and caps the size of what it downloads. The Field Guide voice won't send the API key to an http:// address (except a proxy on the same computer).
- **A shader pack zip could write files outside its folder.** The Photon + DLAA patcher now refuses any zip entry that would land outside its copy (on Windows a name with backslashes could reach the mods folder), stops at 256 MB, and never follows a link when it deletes its old copy.
- **NVIDIA Reflex could load an nvapi64.dll from the game folder or PATH** on PCs without an NVIDIA card. System DLLs now load from System32 only, and the Bridge's own helper DLL is reused only when it matches the jar's copy byte for byte.
- **A shader pack's settings could make the Bridge build a huge shader.** Its attachment numbers are now checked (0 to 15).
- **Any player could unpin anyone's pinned schematic and pin nonstop.** Only the player who pinned a schematic, or an operator, can unpin it; pins are 30 seconds apart per player, and a build too big to lay out is refused before the server starts on it.
- **A client could make the server read and send schematics and book pages nonstop.** Those requests are now paced per player, and a schematic file over the size limit is never read.
- **Casing a door ignored land claims.** It is now refused wherever breaking the door would be.
- **The book could list what is in a container the player only clicked.** It now counts a container only when the click really opened it: not one a claim mod protects, not a locked one without its key.
- **The Field Guide casebook's test commands existed on every server.** They read and write files anywhere on the host, so they now exist only on a test server started with `-Dcreate_galore_bridge.casebook=true`, which `tools/book-casebook` sets.
- **A server could make a client hold memory for schematics it never asked for**, and a pinned schematic's data is now checked before it is read.
- **Installers ran unchecked.** The install scripts and the Server Setup app check the NeoForge installer and the packwiz jars against pinned checksums before running them.
- **The pack's build tools weren't pinned.** packwiz, xwin and the DLSS, Streamline and FidelityFX SDKs are pinned to exact versions and checksums, and the Bridge's build refuses a DLL that doesn't match `tools/bridge-mod/natives.sha256`.

### Removed
- Nothing.

## 0.6.91

### Added
- Create Galore Bridge 1.196.0.
- **Create: Flight Control craft print linked.** A Schematicannon now prints a Flight Control craft with every link and setting it had when the schematic was saved: thrusters to their computer and tanks, couplers and the stabilizer to the computer, the control proxy's faces, each coupler's limits and the stabilizer's mode. Links are kept relative to the block, so a turned or mirrored print is linked the same way, and the couplers' and stabilizer's axes turn with it so the craft still flies nose-first. Each thruster's Nozzle comes from the cannon's chest like a block; fuel and runtime state stay behind. A mirrored craft flies right when its nose points north or south or it has a Forward Indicator; one pointing east or west without an indicator is better turned than mirrored.
- **Ask the Book's jets print ready to fly.** The book's jet schematic carries all of its Flight Control links and settings, so a printed jet lights and flies once its tanks are filled, with no Tool Gun work; the book still gives the hand steps for a jet built block by block.
- **Field Guide:** a Flight Control page on printing a craft from a schematic.

### Fixed
- **A printed jet came out unlinked.** A player asked why a schematic couldn't simply carry a jet's links; now it does (see above).
- **The book's steps for linking a jet by hand were off.** The Tool Gun links a tank when the thruster is selected first and the tank clicked second, not the other way round, and the stabilizer stays off until its Default Enabled is set On. The steps now say so and use the names the screens show.

### Removed
- Nothing.

## 0.6.90

### Added
- Create Galore Bridge 1.195.0.
- **Wheel Mounts print with their Tires.** A Schematicannon now prints an Offroad Wheel Mount with the Tire it held when the schematic was saved, taking a Tire from its chest for each one like any other block. Only Offroad's own Tires are copied, one per mount. Ask the Book's plane schematics carry a Tire in every mount.
- **Ask the Book checks the pilot can see past the propeller.** A plane whose spinning propeller crosses too much of the pilot's view ahead is sent back with a fix (slim blades with sky between them, a smaller propeller, or the seat farther back), and so is one whose propeller tips would strike or skim the ground when parked.
- **Field Guide:** new Propellers pages on fitting a Tire to a Wheel Mount and on a nose propeller you can see past.

### Fixed
- **The pilot couldn't see out of the book's planes.** A player reported that the nose propeller, a five-wide disc of sails, filled the view ahead. It is now two slim blades with open sky between them, twelve sails on a Honey Block hub at the old height on the nose: from the pilot's back seat the spinning blades cross about a sixth of the view ahead, where the disc covered about half. The planes are laid out again for its weight (the Copycat-winged ones are now 19 wide) and were flown again in a test world.
- **Tires wouldn't go on a printed plane's Wheel Mounts.** A Tire goes on only at the mount's front, the face it faces, where the wheel hangs, and the book never said so. The book and the Field Guide now do, and the schematic carries the Tires anyway.
- **The sail-winged biplane's flying notes were a guess.** It noses up harder as it lifts than the Copycat-winged one; the book now says to bring the power back to about 60% once the wheels are off and hold the stick half forward, measured in a test world.
- **A jet's schematic looked as if it came wired.** A Schematicannon copies only what a block marks safe to copy, and Create: Flight Control's links and settings aren't, so a printed jet is linked with the Tool Gun after printing. The book now says so plainly before walking through each step.

### Removed
- The five-wide sail disc on the nose of the book's planes.

## 0.6.89

### Added
- Create Galore Bridge 1.194.0.
- **More groundwork for future shader packs: Winds & Weather's weather for the sky.** Winds & Weather draws its weather regions' clouds in place of Minecraft's, and a shader pack that draws its own clouds switches those off, so its sky knew nothing of the mod's weather. A pack can now ask the Bridge for a map of that weather far round the player, 10 kilometres across: how much cloud the mod has at each place, how dark it is and how heaped. With it a pack's own clouds can clear where the mod's weather is fair and close over its fronts and storms, so weather shows coming from afar. Shader packs that don't ask for it, Photon and the others, are not affected.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.88

### Added
- Create Galore Bridge 1.193.0.
- **Ask the Book's planes are flown by hand.** A plane the book lays out has no gyroscope: a fourth Portable Engine works Tilt Adapters that swing its ailerons and elevator on Swivel Bearings, so the pilot banks it to turn, and it loops and rolls. The book adds a Gyroscope only for a player who asks for a plane that holds itself level, and says what that costs (it fights every roll and loop).
- **One propeller on the nose, on a speed controller.** Three Portable Engines under the cockpit floor drive a Rotation Speed Controller set to -256 (no tower of cogwheels); its shaft runs through an Analog Transmission, the throttle, to a twelve-sail Propeller Bearing on the nose. In a test world the two-seater lifts off in about 20 blocks and flies level at about 16 blocks a second on 60% power.
- **Toe brakes and a real cockpit.** Each main wheel has its own brake, so the plane steers on the ground by braking one wheel, as light planes do. It is flown from a Control Stand with a Joystick Module for the stick, a Lever Module for the throttle and a Pedal Module for each brake.
- **Schematics print wired.** A model the book saves as a schematic now carries each Redstone Link's frequency, each Rotation Speed Controller's speed and each Wheel Mount's suspension, and a Schematicannon prints them set.
- **The pilot sits in the back cockpit**, as in an open-cockpit biplane, where the nose propeller doesn't fill the view; a passenger sits in front. One-seat planes lay out this way too.
- **Sail-winged biplanes.** Asked for sail wings, the book now lays out a 17-wide sail biplane that flies; one deck of sails still can't lift a plane, and the book says so and offers the biplane or Copycat Wings.
- **The plane guide loads only when it is needed.** What the book knows about plane parts (every one in the pack, from a sweep of the mods: wings, propellers, engines, servos, Tilt Adapters, wheel mounts, consoles and their modules) is a guide it reads when a plane, airship, helicopter or submarine comes up, instead of riding along with every question.

### Fixed
- **The book said two Portable Engines on one shaft fight each other.** One lit while its shaft already turns sets its own direction to match, so their stress adds up; the check now says that instead of telling the player to turn one round.
- **The plane search ruled out whole wing sizes** after a heavy tail failed on one, hiding smaller planes that fly; the two-seater is now a 13-wide biplane.
- **Field Guide flight pages** (Propellers, Thrusters and Engines, Steering and Controls, Designing Aircraft) taught the old plane; they now describe the hand-flown one, the speed controller and toe brakes.

### Removed
- The gyroscope tower and the wing-mounted propellers from the book's default plane.

## 0.6.87

### Added
- Create Galore Bridge 1.192.0.
- **Ask the Book tries any creature out as a pet.** A new check, for every mod's creatures alike, tames one with a stand-in owner and then really tries it: what its owner's right-click does with an empty hand, with Shift and with every food, taming item and item of its own mod (sit, heal, breed, ride, an inventory, armor or a collar, a mod's own switches such as a Whistle), whether it starts after its owner and stops while sitting, whether it goes for what hurts its owner, whether its babies are born tamed and whether it despawns. The book answers pet questions from that, so no creature needs notes of its own. The check runs a little each tick, so the server never stalls while it works.
- **Acorn weevils in the Field Guide** (Exploration, Creatures): Critters and Companions' acorn weevil is a pet. Acorns from oak leaves tame it, 1 try in 10; a tamed one follows, sits on an empty-hand right-click, can be patted, heals and breeds on acorns, and throws mud balls at whatever hurts its owner. The Acorn Hat is there too.

### Fixed
- **Taming odds could be far off.** The book's taming odds came from 100 tries, so a 1 in 10 chance could read 1 in 7 or 1 in 20; the items it names now get 1,000 tries.

### Removed
- Nothing.

## 0.6.86

### Added
- Create Galore Fishing 0.3.33.

### Fixed
- **A hooked fish could climb a waterfall.** A fish that swam under a waterfall (such as one pouring off a floating island) was put at the top of the fall in a single moment. Falling water and pools more than a block higher now turn a hooked fish back like a shore, and a float under a waterfall stays on the pool.
- **Chasing a hooked fish in a boat never gained on it.** Driving toward a fish put the fish back at the full line length every moment, so it kept pace with the boat. Closing on a fish now slackens the line, winding the slack in gains line, and the fish swims at its own speed through the water.

## 0.6.85

### Added
- Create Galore Fishing 0.3.32.

### Fixed
- **Goggles on a Geared or Fuel Reel Drive showed "Can wind against" for the gear it was in, not for the drive.** A small fish puts the gearbox in top gear, where the crank's limit is a quarter of the lowest gear's, so a Fuel Reel Drive read 6.0 kg while it could shift down and wind against 48 kg. The readout now shows the most the drive can wind against: the limit in its lowest gear, which the gearbox drops to before a fish can stall it. How the drives fight is unchanged.

### Removed
- Nothing.

## 0.6.84

### Added
- Create Galore Bridge 1.191.0.
- **Ask the Book lays out small jets.** Asked for a plane, the book can now pick a jet engine instead of a propeller: two Smart Vector Thrusters either side of the tail, each fed by its own Fluid Tank, run by a Flight Control Computer with an Attitude Stabilizer (Medium preset) that holds the wings and nose level, a Velocity Coupler that holds the cruising speed and an Angular Velocity Coupler that turns it flat. It is flown from a Control Stand: the Yoke Module's Turn Left and Turn Right turn it, and a latched lever on the Redstone Proxy is the throttle. The answer covers the Flight Control Tool Gun links (they are made after the plane is placed), the nozzles and fuel, and assembling with the controllers' engine stopped. A test jet built this way flies level at about 28 blocks a second, holds its heading, turns about 8 degrees a second and sinks gently with the throttle off.
- **The book's vehicle check knows Flight Control.** Smart Vector Thrusters count as thrust, a Flight Control Computer with a stabilizer holds a plane level without a gyroscope, the Velocity Coupler caps the speed, and a jet whose thrusters sit too close to the centre of weight (so holding level drives it past its speed) is named as a problem.

### Fixed
- **Planes stood on Grindstones.** The book's planes now stand on Wheel Mounts with tires and their suspension turned down, and the check rolls them the way the mounts really roll.
- **Planes were steered with a ship's Steering Wheel.** They now use a Control Stand with a Yoke Module (or a Wheel Module's Left and Right).
- **Copycat wings showed as holey metal struts** in the book's 3D models; they now show filled, and the book's planes default to copycat wings.
- **The check called every thruster on or off only;** that is true only of Solid Fuel Thrusters, and the wording now says so only for them.

## 0.6.83

### Added
- Create Galore Bridge 1.190.0.
- **Ask the Book lays out helicopters.** Asked for a helicopter, the book now names the seats, wood and seat colour, and the server lays one out and checks it, keeping the smallest that passes: a Gyroscopic Propeller Bearing rotor of Sails sized to the craft's weight (the gyro keeps its push upright, so the cabin hangs level under it), Portable Engines turning the rotor through an Analog Transmission on a Throttle Lever (the collective) and a second transmission and lever for the push, which steps up to 256 RPM and runs along the tail boom to a Swivel Bearing with a Wooden Propeller turned by the Steering Wheel, and a tail fin that stops the turn when the wheel comes back. Its answer covers setting the bearing to push air up, the glue boxes (the swivel's part gets its own), assembly and how to hover, climb and land. A test craft built this way lifts off, climbs about 4 blocks a second, hovers on half collective near the ground, flies forward at 8 blocks a second and more, and turns about 23 degrees a second.
- **Field Guide, Flight: Helicopters** covers why a rotor needs the gyroscopic bearing, sizing the rotor, which way it pushes, the collective and push levers, steering with a swivel tail propeller and a fin, keeping the rotor's sweep clear, gluing and assembling, and a helicopter that flies.

### Fixed
- **The book's vehicle check let rotors climb faster than they can.** A propeller's push falls off as the craft speeds up toward the air the propeller moves, and the climb now counts that, as forward speed already did.
- **Rotor craft turned far too fast in the check** (about 300 degrees a second where a test craft turned 23): the check now counts the drag of upright fins and walls swinging sideways round the rotor.
- **A block in the sweep of a rotor** passed the check; it is struck by the blades and joins the ship to them, so the check now names it as a problem.

## 0.6.82

### Added
- Create Galore Bridge 1.189.0.
- **Ask the Book lays out submarines.** Asked for a submarine, the book now names who goes aboard, beds, barrels, a copper or iron hull and a bow window, and the server lays it out by Create Deep Seas' own rules, checks it and keeps the smallest that passes: an Electrolyzer on its own engine making oxygen from sea water for an Oxygen Diffuser (without air a build is only a boat), Ballast Tanks in the roof sized to its weight, a Pump Controller run by an Onboard Computer at the helm, a 3x3 Submarine Propeller square each side of the stern on its own engine, steered by comparators at the Steering Wheel and throttled by a Throttle Lever, a Pressurized Glass window and an iron hatch on the roof with a ladder down. A test sub built this way dives, holds its depth, surfaces, stays dry inside, runs about 5 blocks a second under water and turns about 25 degrees a second.
- **Field Guide, Ocean: Submarines** has four pages on building one that works: air, roof tanks, propeller squares level with the sub's weight, steering and the hatch.

### Fixed
- **The book's submarine checks missed what makes a sub work.** A submarine with no running Oxygen Diffuser passed, although Deep Seas treats it as a boat that floods inside and tilts under water; the check now follows the oxygen from the Ballast Vent through the pumps and Electrolyzer to the Diffuser and its lever, and catches an Electrolyzer or Diffuser with a block on top (they break themselves).
- **A 2x2 or 3x3 Submarine Propeller square driven through one block** was reported as three or eight propellers that rotation never reaches; one driven block turns the whole square, and its push now counts the way it spins (a wrenched square pushes the other way).
- **A Winds & Weather Rudder** was taken to follow any Steering Wheel on board; it follows only a wheel joined straight above it by shafts. On a submarine it spun and tipped the sub at the surface, so the check now says to steer a sub with a propeller square each side.
- **Sub checks now cover** tanks for the sub's weight (about 75 mass each) and how long the pumps take before it starts down, a sealed cabin and a hatch above the waterline, propellers still under water when surfaced, propellers pushing above or below the sub's weight (a low pair tipped a test sub 26 degrees bow up and drove it to the surface), going bow first, steering and throttle. Speed and turning were measured in a test pool and the check now matches them (speed grows with the square root of the push). A hatch trapdoor no longer makes the ladder under it the hull's weakest block.
- **Field Guide, Ocean: Submarines** said to fit a few spare tanks; extra tanks only slow the dive, so it now says to fit about the sub's mass divided by 75 and a couple spare. The Submarine Propeller page now covers 3x3 squares, one driven block and which way it pushes.

### Removed
- The check's "under water it rolls over" fault: Deep Seas pulls a submerged sub upright itself.

## 0.6.81

### Added
- Create Galore Fishing 0.3.31.

### Fixed
- **Rods broke mid-fight with the drag set below their rating.** A rod wore down whenever it was loaded past 70% of its rating, so a full-durability 9 kg Iron Rod on a 7.6 kg drag lost about 120 durability to a 20 kg fish, nearly 300 to a 40 kg one and broke outright on bigger fish; a rod worn that way also holds less, so the next fight cracked it even sooner. A rod now wears and can crack only while it is loaded past its rating, and a drag at or below the rod's rating slips before a jump or run can push the rod past it, the same way the drag already protects the line. In hand fishing and on Reel Drives alike, a rod under such a drag now only pays the 1 durability every fight costs. A drag set over the rod's rating still wears and cracks it.
- **Field Guide, Fishing: The Fight** now says a rod wears only past its rating.

### Removed
- Rod wear from loads under the rod's rating.

## 0.6.80

### Added
- Create Galore Bridge 1.188.0.
- **Ask the Book knows which creatures can be pets.** When a player asks about a creature, the server now tries taming it for real: a stand-in hands a creature made for the test (never added to the world) every food and taming item there is, a hundred times each, and the book gets which items tame it and how often, whether it sits when told, follows its owner (and whether that can be switched with a Whistle) and stays. Farm animals that Animal Husbandry looks after are named as farm animals, not pets. Asking for "pet" or "tame" finds the tameable creatures.
- **Field Guide, Exploration: Creatures** has Hedgehogs as pets and a Whistle page.

### Fixed
- **The book said a hedgehog can't be a pet.** Naturalist's hedgehog can: sweet berries or glow berries tame it (1 try in 2), it follows its owner straight away, sits and stands on an empty-hand right-click, can be patted, and a Whistle switches it between following and wandering. The book had no notes on it and answered no; it now checks taming on the server instead of going by its notes, and the guide says how to keep one.

### Removed
- Nothing.

## 0.6.79

### Added
- Create Galore Bridge 1.187.0.

### Fixed
- **No more water caustics inside a ship's hull.** With Photon (and other shader packs that draw water into their sun shadows), the sea a hull sits in still went into the shadow map, so a deck or hold floor below the waterline got water caustics and a green water tint in sunlight. The sea inside a hull is now left out of the sun's shadows the same way it is hidden from view, and stays out while the ship moves, turns or leans. The sea around the ship keeps its caustics.

### Removed
- Nothing.

## 0.6.78

### Added
- **Connected textures.** Fusion (Connected Textures) 1.3.16 with the Fusion Connected Glass and Fusion Connected Blocks resource packs, always on. Glass, the stained glasses, tinted glass and glass panes join into one sheet, so a window has a single frame round its edge instead of a frame on every block. Bookshelves, sandstone, smooth stone, quartz, purpur pillars, the polished stones (andesite, diorite, granite, deepslate, blackstone, tuff, with their slabs and stairs) and blocks of iron, gold, copper, diamond, lapis and netherite join the same way. The joins show on Create contraptions and ships too, and with shader packs. Create's framed and tiled glass already joined; glass from other mods keeps its frame on every block.
- **Field Guide, Home: Building** has a Connected Textures page.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.77

### Added
- Create Galore Bridge 1.186.0.
- **Ask the Book designs planes to suit you.** Ask for a plane and the book picks its shape for what you want and can make: one wing or two, Create sails or Copycat Wings (8m), how wide, and round or square wingtips. The server builds every part joined, geared and balanced, works out whatever was left open and checks it, or says why a choice can't fly and what would. A biplane on Copycat Wings comes out about 21 blocks across and climbs higher than a sail-winged one; a single wing only flies on Copycat Wings (about 27 across).
- **Field Guide, Flight: Designing Aircraft** has a Choosing the wings page.

### Fixed
- **The book's planes fly dead level.** A Gyroscope only pulls back at full strength at 256 RPM, and at 128 the plane still flew a few degrees banked. Its Gyroscope now has two Portable Engines of its own, stacked behind the passenger so both can be refuelled from the cockpit, geared up to 256 RPM; flown in a test world, every wing choice flew with no lean at all, and the Copycat biplane cruises near 17.5 blocks a second. The extra engine is weight, so a sail-winged biplane is now about 27 blocks across, and the book aims for a ceiling of y 105.
- **The book's plane gyroscope tower sits on the middle line.** Its step-up cogwheels were all on one side.
- **A plane's top wing beside the windscreen joins it.** The book's plane check judged the windscreen panes before they joined their neighbours, so a top wing next to them could pass and then hang loose once built.

### Removed
- Nothing.

## 0.6.76

### Added
- Create Galore Bridge 1.185.0.
- **Ask the Book checks that a flying build looks built.** Every plane, airship, blimp or balloon the book designs or reads is now checked for parts that hang loose (glued on, but with a gap all round, like a Grindstone under a top slab or a fin over a slab) and for a hull the sky shows through. Each one is named with where it is, how big the gap or hole is and what closes it.
- **Field Guide, Flight:** a Built solid page in Designing Aircraft; the Wing page gives how much each wing block lifts for its weight (a Wing lifts like a sail at four times the weight; the middle Copycat Wing lifts half again as much as a sail for the same weight); Keeping it level says a Gyroscope's strength follows its RPM.

### Fixed
- **The book's plane is solid.** The two-seat plane it lays out had a body of slabs with open sides, landing gear hanging under half slabs, a tail fin and stabiliser floating over a slab boom, wings and bare cogwheels with gaps round them, so it looked see-through and in pieces. It now has a closed wooden body and tail boom, gear set into the body, its gearing in casings at the wings' roots, and every part joined to the next. The solid body is heavier, so the wings grew: 25 blocks across with 270 sails; it lifts off in about 30 blocks and climbs to about y 113, flown in a test world.
- **The book's plane flies level.** Its Gyroscope turned at a Portable Engine's 32 RPM, where it pulls back with an eighth of its strength, so the plane flew leaning about 8 degrees. It is now geared up to 128 RPM and leans about 2.
- **Airship cabins have no slit beside the door.** A glass pane beside a door stops half way, leaving a gap the sky showed through; the door's jambs are planks now.

### Removed
- Nothing.

## 0.6.75

### Added
- Create Galore Bridge 1.184.0.
- **Ask the Book lays out small planes.** Ask for a plane (one or two seats, a wood and a colour) and the book starts from a worked layout: a biplane about 15 blocks long and 21 wide with two Portable Engines, Grindstone landing gear, a closed nose with a windscreen, one Steering Wheel and a Throttle Lever at the seat, and a lever that reverses the propellers to brake after landing. Its page gives the take-off run, lift-off speed, top speed, ceiling and stopping distance, and the Redstone Link frequencies of each control.
- **Plane checks on the ground.** The book's vehicle check now works out how a winged build stands and rolls: what it stands on, whether it tips onto its nose or tail, how many blocks it needs to take off from a field and how far it rolls after touching down, with and without its propellers reversed. Wheel mounts with no drive drag hard, so a plane on them is told its run is too long and that Grindstones roll almost freely.
- **Field Guide, Flight: Propellers** has new pages on landing gear and on stopping and seeing out of a plane.

### Fixed
- **Ask the Book shows a small plane when asked for one.** Asked for a basic two-seat plane that doesn't need a long runway, the book wired a huge three-engine biplane by hand, never got it to pass its checks and showed no model. It now starts from the laid-out plane.
- **The pilot's view is judged from the seat.** The book checked the view ahead from wherever a player could stand at the controls, even facing back over the wings, so a plane with a seat at the helm could fail for a view the pilot never has. With a seat at the helm, the view is judged from the seat.
- **Engines turn the way they face.** The book counted every Portable Engine as turning the same way, so on a plane with an engine facing each way it got one propeller's direction wrong.
- **Undriven wheel mounts are no longer a fault.** Wheel mounts that only roll (as on a plane) were reported as machines the drive never reaches.

### Removed
- Nothing.

## 0.6.74

### Added
- Create Galore Bridge 1.183.0.

### Fixed
- **The game no longer fills its memory over a long session with DLAA on.** The motion vectors that DLAA and FSR get for mobs, block entities and the hand kept every model piece they had ever seen, and some models are rebuilt while the game runs, so the list only grew: after an hour or two of play it held over 6 GB, the memory sat at 98-99%, frames dropped and Distant Horizons warned about low memory. Pieces that are no longer drawn are now forgotten after a frame, so memory stays flat. The motion vectors themselves are unchanged.

### Removed
- Nothing.

## 0.6.73

### Added
- Create Galore Fishing 0.3.30.
- **Twisted Line, a fishing line for the brass age.** Between String Line and the lines made from plastic and rubber there was nothing, so an Iron Rod and a Brass Precision reel fished on 4 kg string until oil. Twisted Line holds 8 kg, stretches 60%, is 60% visible and comes 120 m to a spool: weaker and easier for shy fish to see than Mono, but it lets an iron rod go after salmon, muskellunge, carp and other mid-sized fish. It is made from **Twisted Cord**: a heated Mixer twists 3 string with 100 mB of Fish Oil or a Honeycomb into 2 cord, and 4 cord around a stick make the spool.
- **Field Guide, Reels, Lines and Hooks** has a Twisted Line page and the new line in the list.

### Fixed
- **Mono and Clear Line hold more than the lines before them.** Mono Line now holds 10 kg (was 8) and Clear Line 12 kg (was 10), so each plastic line is stronger than Twisted Line as well as harder to see. Spools already on rods change with them.

### Removed
- Nothing.

## 0.6.72

### Added
- Create Galore Bridge 1.182.0.

### Fixed
- **Ask the Book keeps improving your own airship instead of swapping it for one of its own.** Asked to show a better version of a blimp you built, the book copied it and started changing it, but when a try came back with faults (its bigger balloon cut the drive to the propellers) it gave up and showed its own laid-out airship as your blimp improved, which looked nothing like yours. While a page is about your build, the book now has to fix the faults on your copy, a smaller change at a time, and can only lay out a new airship when you ask for a new design.
- **Ask the Book leaves your open deck open.** Asked to make an open blimp fly higher, the book counted its open helm up in the cold as a fault and walled in a cabin nobody asked for. On a build of yours, an open deck is your choice: the book keeps it open and tells you about the cold up high (Windproof Lining on your armour, or a cabin if you want one).
- **No open slots round shafts in laid-out airship cabins.** The steering shaft ran along the middle of the cabin floor as a bare shaft, which left an open slot the length of the floor, and the drive shaft left a hole in the roof where it rose to the envelope. Where a shaft passes through the floor or roof it is now an Andesite Encased Shaft, so the cabin is closed.

### Removed
- Nothing.

## 0.6.71

### Added
- Create Galore Bridge 1.181.0.
- **PatPat.** Pat any animal, mob or other player: with an empty hand, hold Shift and right-click it (change the keys under Controls, PatPat). A hand pats its head, it squishes down a little and you hear a soft pat, and on a server the players nearby see and hear it too. Its settings are under Mods, PatPat, Config.
- **Creatures keep their own Shift + right-click.** On its own, PatPat takes every Shift + right-click with an empty hand on a creature, so a tamed horse, donkey or llama could no longer open its inventory. In the pack, a creature that does something of its own on Shift + right-click does it, and is patted only when that does nothing. Every other creature is patted instead of its plain right-click: a pet dog stays standing and a villager doesn't open trades.
- **Field Guide, Creatures: Patting** says how to pat and which creatures keep their own Shift + right-click.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.70

### Added
- Create Galore Bridge 1.180.0.

### Fixed
- **Ask the Book improves your own builds as yours.** When you ask the book to improve something you built (an airship of your own shape, a boat, a base), it copies your build and changes it. From its second try on it forgot the build was yours: it was handed its instructions for designing a new airship from scratch and for building a showpiece, and it lost the list of blocks to place and break in your world. Now every try stays your build: it is told to keep your design's shape, look and layout and to change only what you asked for and what keeps it from working, the changes stay outlined on the model and listed by where they go in your world, and the materials list counts only the blocks you have to add (it counted your whole build, so it said you were short of blocks you had already placed).

### Removed
- Nothing.

## 0.6.69

### Added
- Create Galore Bridge 1.179.0.
- **Airship styles.** Ask the Book's laid-out airships come in three looks: sleek (long and slim, about three times as long as wide, with long swept fins), classic (about two and a half times as long as wide, stripped logs at the gondola's corners and lanterns) and cargo (fat, for big loads, with a boxy cabin under a slab roof). Say which you want, or the book picks from how you describe it. A sleek envelope carries more cloth for the air it holds, so it drags more: for a very fast, very high airship the book offers classic or cargo instead.
- **Airships look the part.** Swept cross fins at the tail (the upright one of envelope cloth, flat Symmetric Sail fins either side), a trim colour on the fins, a stripe along the top and the propeller blades (red on white, white on blue, orange on yellow and so on), propellers with four broad blades, closed cabins with a band of side windows, a stepped keel, overhanging eaves and lanterns under them, and open decks hung on chains with log posts at their corners.

### Fixed
- **Laid-out airships no longer all look alike.** Every one came out the same: a stubby envelope (1.6 to 2.3 times as long as wide), a plain plank box of a cabin or a raft hung up to 7 blocks down on thin posts. Envelopes now keep to their style's proportions and an open deck hangs at most 6 blocks under the belly.
- **Flying level at full speed without odd shapes.** The fine trim that keeps a laid-out airship level at full speed is now a ridge of envelope along its top (cloth drags like the rest of the envelope, so each block lifts the middle of the drag a little), instead of a deck hung far down or an envelope made taller than wide. Every laid-out airship still hangs within 1 degree at rest and 1.5 degrees at full speed.
- **The speed controller is set for the speed asked.** Laid-out airships ran their propellers at the top 128 RPM and overshot the speed asked (13.7 blocks a second for 10), which dipped them more at speed and took more engines. The setting is now just enough for the speed asked and for brisk steering.
- **Laid-out airships turn briskly.** A long envelope damps turning hard, so a layout that would turn slower than about 3.3 degrees a second now loses to one that doesn't, and a style goes a little shorter than usual when at its usual length nothing reaches the speed and height asked, hangs level and turns.
- **Field Guide, Designing Aircraft: level at full speed** now explains the ridge of envelope along the top.

### Removed
- Nothing.

## 0.6.68

### Added
- Create Galore Bridge 1.178.0.
- **Ask the Book lays out airships for you.** Ask for an airship or blimp and say what you want (a closed cabin or an open deck, how many beds and chests, how fast, how high, the wood and the envelope colour), and the server lays it out by the Field Guide's airship rules: a streamlined envelope with the gondola under it, every Portable Engine inside the gondola, one shaft up through the belly to fans along the envelope (ahead of the nose, behind the tail, or both), one Steering Wheel swinging a propeller on a Swivel Bearing under the tail, a Throttle Lever, and a Hot Air Burner (two for a big envelope). It tries envelopes from 9 to 15 wide and every place for the gondola, fins, swivel and Physics Assembler, and keeps the smallest, with the fewest engines, that reaches the speed and height asked for, hangs level (within 1 degree) and flies level at full speed (within 1.5 degrees). Up to 4 beds and 8 chests fit; with many rooms the gondola widens to 9 blocks with two rows of rooms each side. The layout says where the wheel, throttle, burner, Physics Assembler, beds, chests and engines are. The book then builds it as a 3D model you can save as a schematic, and changes it from there only where you asked for something more.
- **Field Guide, Designing Aircraft: hanging level.** A new page explains why a compact airship tips so easily (its air centres only 2 to 4 blocks above its weight, so one block of gondola tips it 5 to 10 degrees, and the tapering tail makes a bare envelope hang tail-down), the fan ahead of the nose is added as a good place to push from, a page explains flying level at full speed (the gondola drags too, so the middle of the drag sits a shade under a round envelope's axis, and an envelope a row taller than wide puts it back on the shaft), and a page says the book can lay an airship out.

### Fixed
- **Ask the Book's airships hang level.** When an airship the book checks hangs more than 1.5 degrees, it is now told how far its weight has to move, what one block of gondola slide does, how many whole blocks to slide, what to move for the rest, and how much of the tilt the envelope's own tail causes, instead of only that it hangs nose-down. Its designs kept tipping because one block of gondola tips a compact airship several degrees.
- **Airships fly level at full speed.** The book's airships flew about 5 degrees nose-down at full throttle: the fans pushed on the envelope's axis, but the gondola drags too, so the middle of the drag sits a shade lower, and on a compact airship a tenth of a block of that is a degree or two. Laid-out airships now put the middle of the drag on the fans' shaft, with an envelope a row taller than wide or an open deck hung a little lower, and the check's advice for a ship that pitches at speed names the fix for that way round (it used to say to push level with the middle of the envelope).
- **Sliding part of a model keeps its speed settings.** When the book slid part of an earlier model (a gondola toward the bow), a Rotation Speed Controller in it lost its speed setting and the model was refused. Speed settings and labels now move with their blocks, and the book is told when a slide lands on blocks already there.
- **A shaft that lets a balloon's air out is named.** A bare shaft (or another block that isn't airtight) carried through the envelope's skin is now named with where it is and that an Envelope Encased Shaft seals it, both when the air gets out completely and when it stops filling partway down. It used to be reported as "a bigger envelope would lift more", or as a gap somewhere in the envelope.
- **Open decks are allowed when asked for.** An open deck on an airship that flies above y 192 is a note (sew Windproof Lining onto your armour) instead of a fault when the player asked for an open airship, and its engines are no longer said to be better reached from a closed room: the note says Windproof Lining keeps whoever fuels them warm. The book could never finish an open blimp.
- **Steering with two side fans and a swivel.** A ship with a propeller on each side and a Swivel Bearing swung by its Steering Wheel was credited with turning by running its side propellers unevenly, though nothing aboard does that, and its wheel was reported as steering nothing. It is now judged by the swivel it really steers with.
- **Block states the book gets wrong.** When the book writes a block state the server doesn't have (such as a Portable Engine facing up), it is now told every property that block takes and its values, so the next try is right.

### Removed
- Nothing.

## 0.6.67

### Added
- Create Galore Bridge 1.177.0.

### Fixed
- **The map no longer fills up with airships that are long gone.** Create - Xaero's Map keeps a picture of a ship that leaves view while standing still, and let it go only when a player came within 48 blocks of that spot, which almost never happens for a ship high in the air. Flyover airships that stalled at the edge of the loaded area, and ships removed out of view, stayed on the minimap and world map for good, dozens along every route. The server now tells each player's map which ships were removed (also while the player was away) and which are passing flyovers, and the map drops their pictures; a parked ship that is still there keeps its picture as before. Pictures saved before this version are cleared once per world, so a parked ship of your own shows again the next time it is in view.

### Removed
- Nothing.

## 0.6.66

### Added
- Create Galore Bridge 1.176.0.
- **Groundwork for future shader packs: how big and heavy a ship is in the water.** For a ship that moves through water, the Bridge now also tells a shader pack how deep its hull goes, how much water it pushes aside, and whether its bow and stern come to a point, so a pack can draw a bigger wake behind a big laden ship than behind a small boat, shaped to the hull. The Bridge works this out once for each ship (again every two seconds, or when the ship sinks deeper or rises), a little each frame, not anew every frame.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.65

### Added
- Create Galore Bridge 1.175.0.
- **Groundwork for future shader packs: what moves through the water.** The Bridge now tells a shader pack where boats, ships, swimming players and mobs move through water, how fast and how big they are, so a pack can draw the wake each one drags behind it.
- **Groundwork for future shader packs: the height of the land far out.** With Distant Horizons installed, the Bridge reads the height of the ground for about a kilometre around the camera from Distant Horizons' own terrain data, on a thread of its own, and hands it to a shader pack. A pack can then cast sun shadows past the range of the game's shadow map, such as a mountain shading the valley beside it. Each part of the land is read once and kept until Distant Horizons reports that it changed.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.64

### Added
- Create Galore Bridge 1.174.0.
- **Groundwork for future shader packs: block textures in the block grid.** Next to each block's shape, colour and light, the grid now also tells a shader pack where each side of a block finds its texture in the game's block atlas, and how the texture lies on that side, with the block's tint (grass, leaves and water take their colour). A pack that traces rays through the grid can then draw what a ray hits with its real texture instead of one flat colour per block.

### Fixed
- **The block grid starts over after a resource reload.** Switching a resource pack (or pressing F3+T) stitches the block textures anew, and the grid kept colours and texture places from before. It now notices the new block atlas and refills itself, which takes a few frames.
- **The Bridge no longer sets up its wear screen without an accessory mod.** Without Curios or Accessories installed, it still registered the screen and its key for a menu that never exists. The pack always has one of them, so players never saw this.

### Removed
- Nothing.

## 0.6.63

### Added
- Create Galore Bridge 1.173.0.

### Fixed
- **Standing on a turning airship no longer drops you into the crawl.** The pose check asked whether a player had room to stand against the ship as it was one tick earlier, with the player's whole box, so on any quick turn a rail beside you or the deck tilting under your feet counted as "no room" and you went into the crawl animation until you shook loose. The check now uses the ship where it is and the middle of the player only. A real low roof on a ship still makes you crouch or crawl, and crouching under a slab on a ship now works like it does on land.
- **The other player no longer vanishes from a flying ship.** While someone stands on a ship, the server sends their spot on the ship and the game turns it into a world position at the end of that player's tick, but Entity Culling skips most of the tick for anyone you can't see at that moment. The other player then stayed behind where you last saw them while the ship flew on: rubber banding, or gone for good, and you couldn't hit them either. Anyone standing on a ship now always gets their full tick, so they stay where they really are. Seated players were never affected.

### Removed
- Nothing.

## 0.6.62

### Added
- Create Galore Bridge 1.172.0.
- **Ask the Book designs aircraft from real design principles.** Its airships were boxy envelopes with engines on plank platforms off the sides. It now works from lift, weight, push and drag: a streamlined envelope (round in section, about two to three times as long as wide, tapering to the tail) sized to the load, a compact gondola close under the belly, every engine inside the gondola where the crew can refuel it, shafts carrying the power up through the envelope, propellers pushing in line with the envelope's middle (a big fan behind the tail or a pair at its widest point), tail fins, and one wheel and throttle at the helm. Hot air balloons and planes get the same treatment, and when what a player asks for can't fly with what they can make yet, the book says so with the numbers and builds the nearest design that does.
- **A new Field Guide page, Designing Aircraft**, with those principles and their numbers: how much an envelope block drags, how much air a load needs, why dead weight costs about four times its own drag, where to push, and a hauling blimp that cruises at about 9 blocks a second with its four engines in the gondola.
- The book's 3D models can draw streamlined bodies (an envelope, fuselage or hull in one entry).

### Fixed
- **The book no longer counts an engine as reachable because a funnel sits beside it.** Fuel has to reach the engine by hand or along a funnel, chute or hopper line from somewhere the crew can stand; a funnel fed from nothing no longer passes.
- **A hot air balloon without propellers is a balloon, not a broken airship.** The book refused any balloon that nothing pushed, so a starter balloon grew into a small steered airship; now it explains that the balloon climbs, sinks and drifts with the wind, and what would push it.
- The book can call a swivelling fin of Symmetric Sails a rudder, and a Propeller Bearing's sails a fan, in its labels.

### Removed
- The Field Guide's old sky base example, whose engines sat in pods outside the envelope; the new hauling blimp replaces it.

## 0.6.61

### Added
- Create Galore Fishing 0.3.29.

### Fixed
- **A server crash after a fish broke the line on a Reel Drive.** With autocast on, the drive cast the rod again with no line on it, and when a fish took the hook the strike stopped the whole server. A drive now never casts a rod that can't be cast (no line, no reel, or bait with no hook): its window's status says **Can't cast** and its goggles name the missing part. A poor rig is still cast, a bare hook with no bait or float too, so an empty bait slot no longer stops a drive. A line that is already out is let go as soon as the rod holding it can't be cast any more (another rod switched into the hand, or a part taken off), the same as letting go of the rod.

### Removed
- Nothing.

## 0.6.60

### Added
- Create Galore Fishing 0.3.28.
- **Rod Holders and Reel Drives show line out of the total.** Engineer's Goggles on a rod machine read "Line out: 40 / 120 m", the line out against all the line the rod holds, so a long run shows at a glance how close it is to the spool. The figure turns gold from 85% of the line. With the line in it reads "Line in: 0 / 120 m".

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.59

### Added
- Create Galore Bridge 1.171.0.
- **An Alloy Forge page in JEI.** The Alloy Forge makes Alloyed's steel tools, armor and horse armor from any steel, including TFMG's, but JEI never listed its recipes (Alloyed only shows them in EMI), so steel armor looked like it could only come from a Mechanical Crafter, and the horse armor looked like it had no recipe at all. JEI now has an Alloy Forge page with the grid, the fuel and the time each recipe takes, and the Field Guide's Alloyed entry has a page on steel tools and armor.
- A recipe reach check for test servers: the Data Check tool (1.1.0) also writes every loaded recipe and loot table item, and `tools/reachability.py` lists items no one can make any more because the pack turned off the only recipes for them or for one of their ingredients.

### Fixed
- **Productive Bees productivity upgrades can be made again.** All four Productivity Upgrades, the Inactive Dragon Egg and the Heated Centrifuge need Draconic Chunks, and the only source of Draconic Dust, the Draconic comb, had been switched off along with the combs that skip progression. The Draconic comb gives Draconic Dust again. Draconic Bees still only live on the End's main island.
- **Aquaculture's fish mounts can be made again.** They needed Aquaculture's iron hook, which went away when the pack's fishing mod took over hooks. Six buttons of one wood around a Medium Hook make a mount now.

### Removed
- Nothing.

## 0.6.58

### Added
- Create Galore Bridge 1.170.0.
- **The Farm Magnifying Glass shows why a sick animal got sick.** The moment a tamed animal falls ill, the reasons it could have are kept with it, and the glass shows them until it is well again: a sick animal nearby, crowding (how many animals within 4 blocks, and which kinds), happiness under 50, days unfed, or darkness. It also says how long ago it happened, and when it happened as an unloaded farm ran again after some days away (a farm that isn't loaded rolls once for all the days it missed, the moment it runs again).

### Fixed
- **Barns lit by daylight no longer count as dark at night.** Animal Husbandry checks each tamed animal's care once a day, at the time of day it was tamed (a skipped night moves it). It read the light at that moment, so an animal in a roofed barn lit only through its open sides counted as kept dark when its check fell at night: a chance to fall sick and 5 happiness lost every day, only for some animals in the barn. The check now reads the sky as it is by day, so a barn counts as dark only when it is dim by day too. A torch-lit barn stays fine.
- The Field Guide's animal pages say that a sick animal passes it on to those within 4 blocks, that sick animals sometimes recover by themselves, and what the glass shows for a sick one.

### Removed
- Nothing.

## 0.6.57

### Added
- Create Galore Fishing 0.3.27.
- **Cats and ocelots eat any raw fish.** Every raw fish in the pack now tames, heals and breeds cats and ocelots: Tide's fish (the lava and End ones too), Hybrid Aquatic's, Alex's Caves', Better End's, Cataclysm's lionfish and tropical fish, along with the fish that already worked. The raw fillets, fish steaks and fish meat a Cleaning Table or Fish Cleaner cuts count as well, as do Farmer's Delight's raw slices. A fish of 3 kg or more is too big for them, just as it is too big to cook whole: clean it and feed them the cuts. Pufferfish, blowfish and cooked fish are still refused. The Field Guide's What Fish Are For entry has a page on it.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.56

### Added
- Create Galore Bridge 1.169.0.
- **Engineer's Goggles read Filter Frames.** Look at a Filter Frame with goggles on to see the pressure under its stack: green **Normal** (open air below, or a sealed room the filters keep up with), yellow **Pressure** (a sealed room at least a quarter full of smog, or the stack filtering flat out) and red **Overpressure** (a sealed room 60% full, or smog under a stack whose top is closed). Red is the warning that a smoky machine in that room can run out of room for its smog and blow. The readout also shows how full of smog the room is, whether it is filling up or clearing, and how many units a second the stack filters out of its total; sneak to see the room's size. The Field Guide's Pressure and Sealed Casings entry has two new pages on it.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.55

### Added
- Create Galore Fishing 0.3.26.

### Fixed
- **Fish labels under Photon.** 0.6.39 fixed the Cleaning Table and trophy mount labels under Complementary, but under Photon the dark backing still covered the letters. The labels are now drawn with the on-screen display, pinned over their block at the same size, so no shader pack changes them: the fish's name and the cleaning progress (or the trophy's size, weight and length) read the same with any shaders or none. They hide with the rest of the display (F1).

### Removed
- Nothing.

## 0.6.54

### Added
- Create Galore Bridge 1.168.0.

### Fixed
- **Mods no longer tell you to update them.** Every mod in the pack stays on the version the pack was tested with, and a mod updated on its own can break the others, so none of them may offer an update in game any more. Gone: the "Version x is available, get it on CurseForge" chat line from Create - Xaero's Map, the update screen Create: Deep Seas opened over the title menu, Create Dupe Fix's join message, Iris's chat line and shader screen notice, the "update available" text Euphoria Patches wrote into the shader pack, Distant Horizons' offer to replace its own jar, the outdated flags in Xaero's Minimap and World Map, and the update star on the Mods button. The pack's own updater still brings new pack versions as before.

### Removed
- Nothing.

## 0.6.53

### Added
- Create Galore Bridge 1.167.0.
- **More groundwork for future shader packs: see-through pixels in block faces.** The copy of the blocks around you now also says which pixels of a block's cut-out faces are clear: a trapdoor's windows, a grate's slots, a ladder's gaps. A shader pack that traces light through the copy can let light shine through them. Shader packs that don't ask for it, Photon and the others, are not affected.

### Fixed
- **Groundwork for future shader packs: block numbers after switching shader packs.** After switching from one shader pack to another without restarting the game, the copy of the blocks around you kept the first pack's block numbers, so the new pack could take its lights for other blocks and light them in the wrong colour (a placed torch white instead of orange, a soul lantern dim teal instead of blue). The copy now takes the new pack's numbers as soon as it switches.

### Removed
- Nothing.

## 0.6.52

### Added
- Create Galore Bridge 1.166.0.

### Fixed
- **Groundwork for future shader packs: particles drawn where the pack asks.** A shader pack can say in its settings whether the world's particles are drawn before its lighting, after it, or split by kind. Iris on NeoForge read that setting but never acted on it, so flames, lava drips and sparks were always drawn with the solid world, before the lighting and before your hand. A pack that lights particles after its lighting pass then showed fire over your hand. The pack's own choice is now followed. Shader packs that don't name an order (Photon) or name the split one (Complementary, Solas, Rethinking Voxels, Bliss) are not affected.

### Removed
- Nothing.

## 0.6.51

### Added
- Create Galore Bridge 1.165.0.

### Fixed
- **Groundwork for future shader packs: block shapes as they are drawn.** The copy of the blocks around you now gives each block the shape its model draws instead of the box you click: a fence's two rails rather than a solid post-high panel on each arm, a closed gate's bars rather than a solid board, with up to twelve pieces per block. A shader pack that traces light through the copy can now let light through fence rails and gates. Shader packs that don't ask for the copy, Photon and the others, are not affected.

### Removed
- Nothing.

## 0.6.50

### Added
- Create Galore Bridge 1.164.0.
- **More groundwork for future shader packs: a copy of the blocks around you.** A shader pack can ask the Bridge for the blocks around the player, read from the game's own block data rather than from what the camera sees: each block's shape, colour and light, and its sky light. The copy follows as chunks load and blocks change, so a pack can trace light through the world exactly. Shader packs that don't ask for it, Photon and the others, are not affected.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.49

### Added
- Create Galore Bridge 1.163.0.

### Fixed
- **Going through a portal no longer freezes the game for good.** Sometimes, stepping into the Nether (or any other dimension) left the game hanging on the old world until it had to be closed. Sound Physics clears every playing sound when you leave a world, and its sound thread keeps updating sounds at the same time. Before it frees a sound, it checks every other sound while still holding the first one, so the two threads could each hold one sound and wait forever for the other's. A thread that already holds a sound now reads the others without waiting for them. The freeze catcher's log caught it.

### Removed
- Nothing.

## 0.6.48

### Added
- Create Galore Bridge 1.162.0.

### Fixed
- **The Upscaling & Display screen no longer offers a shader pack's own TAA when it has none.** A pack now says whether it has anti-aliasing of its own. Without it, its own choice shows as Off and TAA is greyed out. Photon's copy is made again at startup to say it has TAA.

### Removed
- Nothing.

## 0.6.47

### Added
- Create Galore Bridge 1.161.0.
- **Groundwork for future shader packs.** The Upscaling & Display screen works with any shader pack made for DLSS and FSR, not only Photon v1.3a + DLAA, and names the pack in use. Each pack says what it supports (DLSS, FSR, frame generation, Ray Reconstruction, the render resolution, its own TAAU, turning anti-aliasing off): whatever the pack in use doesn't support is greyed out, and hovering it says so. Your setting is kept, so it comes back with a pack that supports it. A pack can also leave its render resolution to the screen instead of having an option of its own. A pack that supports Ray Reconstruction keeps its own settings for it, as Photon does.
- **Anti-aliasing: TAA, TAAU and Off.** The shader pack's own anti-aliasing is now two choices, its TAA at full resolution and its TAAU from the render resolution, plus Off for no anti-aliasing. Photon has all three.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.46

### Added
- Create Galore Bridge 1.160.0.
- **Ask the Book tells where things are on a ship by its parts.** A ship's blocks sit at coordinates far from where it floats, so the book now names spots by the ship's parts and ends, and gives the world position of a block when that helps.
- Two new Ask the Book casebook cases: a materials list with envelopes, a chest and shafts, and a label that names more than one part.

### Fixed
- **Ask the Book counts materials right.** Envelopes cost half a white wool each (2 wool and 2 sticks make 4), not two; a chest takes any planks rather than oak; shafts held as shafts count as shafts, not as Andesite Floor to cut.
- **Ask the Book's recipe paths start from real raw materials.** They start from raw ore and plain Minecraft or Create ingredients the player holds, rather than an odd modded ore, and a station the player has already used (its advancement done) counts as run.
- **Ask the Book's airship checks read clearer.** The bow is the end the Steering Wheel stands toward; a tilted balloon says to move the lift over the weight; drag is given as the push needed at that speed; propellers that don't turn are flagged before steering is judged; a wheel that steers by comparators no longer reads as driving nothing; a label like "propeller throttle" is checked against the part it names last.
- **Field Guide details.** The Hot Air Burner burns no fuel, redstone alone runs it. The Steering Wheel page says which way its side comparators face. The Rotation Speed Controller page says its large cogwheel lies across its shaft. The Ask the Book notes match.

### Removed
- Nothing.

## 0.6.45

### Added
- Create Galore Bridge 1.159.0.
- **Ask the Book gives its aircraft a real throttle.** Its blimps and planes ran their propellers flat out or not at all, from a lever or clutch, so they lurched between full speed and nothing. It now designs one Throttle Lever at the helm that sets an Analog Transmission in each propeller line, anywhere from stopped to flat out in 16 steps (measured in game: a transmission turns its cogwheel at (15 - signal)/16 of its shaft's speed and stops it at 15, and Redstone Links carry the signal strength). The wheel's comparators can feed the same transmissions, so a small turn slows one side a little instead of cutting it. Its vehicle check names the throttle, and treats propellers with none, or only some behind it, as a fault when the player can make an Analog Transmission and a Throttle Lever.
- **Ask the Book says when it falls back to levers.** For a player who can't make a Steering Wheel or the throttle parts yet, it may still steer by a lever per side or run the engines on and off, but it now says so in the answer and names the upgrade for later.
- **Ask the Book judges an assembled ship as a whole.** It already read ships and balloons parked or flying as Sable vehicles. Now its vehicle check covers every block of the ship even when a trace or a box reads only part of it, so a big balloon read in part no longer looks like it leaks. Asked how to upgrade a parked lever-steered balloon, it reads the ship and lays out the wheel and throttle refit.
- Seven new Ask the Book casebook cases for the throttle and for upgrading an assembled balloon. A question case can now assemble its build into a ship.

### Fixed
- **The Field Guide's flying examples have a throttle.** Steering and Controls has a page on the Analog Transmission and one on flying with one throttle, and the sky base and the biplane set their speed with a Throttle Lever. Their wheels now slow one side through the transmissions instead of cutting a clutch. The Ask the Book notes match.

### Removed
- Nothing.

## 0.6.44

### Added
- Create Galore Bridge 1.158.0.
- **Ask the Book steers its airships with one wheel.** Its blimps, balloons and planes used to turn by running one side's propellers harder, worked from a lever for each side, which is awkward to fly. It now designs them with one Steering Wheel at the helm: the wheel's cog turns a Swivel Bearing under a Wooden Propeller at the stern, or a comparator against each side of the wheel cuts that side's propeller line through a Clutch (Redstone Links carry it out to pods). Its vehicle check names how a design is steered, treats a lever for each side as a fault when the player can already make a Steering Wheel and comparators, and only notes it for a player who can't yet. A Steering Wheel wired to nothing is a fault too. Measured in game: 45 degrees of wheel on a stern Wooden Propeller turns an 11 by 15 blimp about 11 degrees a second.
- Six new Ask the Book casebook cases for steering.

### Fixed
- **The Field Guide's flying examples steer with a wheel.** The sky base and the biplane in Balloons and Lift and Propellers steered with levers; they now use a Steering Wheel with a comparator at each side. Steering and Controls says what a Steering Wheel's comparators read and has a page on steering with one wheel, and Building a Ship says how fast a swivelled stern propeller turns a blimp. The Ask the Book notes match.

### Removed
- Nothing.

## 0.6.43

### Added
- Create Galore Bridge 1.157.0.
- **Pre-glue on the Schematicannon.** A new switch at the end of the cannon's placement settings (the Super Glue button) glues every block the cannon prints to the printed blocks it touches, so a printed ship, train car or piston build moves as one piece without gluing it by hand. The cannon takes Super Glue from its input chests like any other material: one use for each glue box it makes. A box grows over the build as the blocks land, up to 16 blocks a side, so a 40 by 14 hull with a deck took 15 uses. Without glue the cannon waits on Super Glue as on a missing block, even with Skip Missing on, since a half-glued build would come apart. The ground under the build and any block that isn't in the schematic (a tree, a stray block, the cannon) stay out of the glue. Blocks touching only at a corner, or floating free, aren't glued, as by hand. While Pre-glue is on, glue boxes saved in the schematic itself aren't printed (or paid for). New Field Guide page *Printing it glued* under *Building a Ship*.

### Fixed
- **A Schematicannon waiting on a missing block resumes after a restart.** One that was waiting for a block when its chunk unloaded or the server stopped never printed again, even once the block was brought and Play pressed: it stayed on "Searching". It now picks the print up again.

### Removed
- Nothing.

## 0.6.42

### Added
- Create Galore Bridge 1.156.0.

### Fixed
- **Hot air burner flame under shader packs.** Under Photon a lit Hot Air Burner showed no flame above it, only a see-through, flame-shaped hole off to the side that let far-away Distant Horizons terrain show through. Aeronautics drew the flame past the shader pack, so Photon painted over its colour but kept its depth, and with Photon's render scale below 100% the hole also landed at the wrong place and size. With a shader pack on, the flame is now drawn through the pack as fire, with the same shape, colours and flicker as without shaders, so it sits on the burner, is solid, and glows in packs that light up fire.

### Removed
- Nothing.

## 0.6.41

### Added
- Create Galore Bridge 1.155.0.
- **Water Pumps clean polluted water.** Sulfur smog and acid rain turn the top of the water they touch into Polluted Water, which drifts with the wind and kills crops and plants beside it. Iron, Gold and Diamond Water Pumps set in water, with a Filter Frame on top and a redstone signal, find the polluted water around them and pull each patch across the surface toward themselves, one block at a time, until it reaches the pump and comes out clean with a burst of bubbles. The pump's metal sets its reach (25, 50 or 100 blocks every way, 4, 8 or 16 patches at once), the frame's metal how fast it pulls (1, 2 or 4 blocks a second). The frame never needs filter material. Right-click a pump to see what it reaches or what it is missing. Crafted from a Create Mechanical Pump, each tier from the one before; new Field Guide page *Cleaning Polluted Water*.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.40

### Added
- Create Galore Fishing 0.3.25.

### Fixed
- **A rod set into a Geared or Fuel Reel Drive puts its bait in the drive's bait slot**, so the window shows it and it can be topped up or taken out. Each cast takes up to 16 onto the hook and what is left comes back with the line. Taking the rod out puts up to 16 back on it; the rest stays in the slot. Before, bait already on the rod was hidden and the slot read empty.
- **The goggles no longer name the fish on a rod machine's line or give its weight.** They say "Fish on!"; what it is shows only when it comes up in the water.

### Removed
- Nothing.

## 0.6.39

### Added
- Create Galore Fishing 0.3.24.

### Fixed
- **Fish labels under shader packs.** The label over a fish on a Cleaning Table, and over a mounted trophy fish, showed as dark empty bars under shader packs such as Photon and Complementary: the dark backing was drawn over the letters. Both labels are now drawn the way a mob's name tag is, so the fish's name and the cleaning progress (or the trophy's size, weight and length) read the same with or without shaders.

### Removed
- Nothing.

## 0.6.38

### Added
- Create Galore Fishing 0.3.23.
- **Small fish say how heavy their size class is.** Fish under 3 kg keep only their size class so they stack, which left a barrel of fish from a Reel Drive or Rod Holder (or from the rod) reading just "Common size". Their tooltip now gives the weights that class spans for that species, for example *Red Snapper: Common size, 432 g to 3.00 kg* or *Young, 72 g to 432 g*. They still stack. Fish of 3 kg or more, and every trophy, show their own weight and length as before.

### Fixed
- **The Field Guide's catch pages say what a stacked fish shows.** The landing page and the Ask the Book notes describe the weight span on small fish.

## 0.6.37

### Added
- Create Galore Fishing 0.3.22.
- **Sea creatures in Aquarium Tanks.** Right-click a tank with a full Creature Net to let what it holds in: starfish, crabs, shrimp, sea urchins, Hybrid Aquatic's fish, axolotls and any other water fish. They live in the tank as themselves, with their own colours and size: starfish, crabs and urchins keep to the sand floor (crabs scuttle, starfish creep), the rest swim. An empty net takes one back out.

### Fixed
- **The Creature Net catches every water fish.** It used to skip the fishing mod's own fish (bass, trout, anchovies and the rest), pufferfish, Aquaculture's fish, koi and a few others. Lava fish stay out, since a net can only let its catch go in water.
- **Starfish into the aquarium.** The net did catch starfish, but the tank only took fish buckets and fresh catches, so a netted starfish (or crab) had no way in.
## 0.6.36

### Added
- Create Galore Bridge 1.154.0.

### Fixed
- **A Schematic handed to another player shows and places its build.** Create kept a Schematic's build only as a file: the server read it from the uploads of the player who made it, but every other player's game looked for a file of that name in their own schematics folder. Without one, the Schematic placed and showed nothing for them (or their own, different build of the same name). Now the server keeps a copy of the build the moment the Schematic is written, at a Schematic Table or with a Schematic and Quill, and sends it to whoever holds the Schematic, so it shows, places, prints and pins the same for every player.
- **A Schematic keeps its build.** Saving another schematic under the same name, or Create clearing old uploads, used to change or empty every Schematic already made from that file, Schematicannon prints and pins included. Each Schematic now keeps the build it was written with. Schematics made before this update keep theirs from the first time someone holds and places one.
- The Field Guide's Welcome entry (Building from a model) says a Schematic carries its build.

### Removed
- Nothing.

## 0.6.35

### Added
- Create Galore Fishing 0.3.21.
- **Reel drives swing their catch over.** A catch still drops straight into a chest, hopper, funnel or belt under the machine. Anything else, the rod now turns with the fish hanging from it, holds it over where it goes, lets it drop and turns back. On a ship it turns with the deck.
- **Drops from higher up.** In the column of blocks right beside the machine (touching a side, no gap), the rod drops into any block at its height that takes items, or up to 5 blocks lower into a belt, an upward funnel on any storage, a hopper, or a barrel with its lid facing up, which opens to catch the fish.
- **The swing follows the top gear.** A Geared or Fuel drive set to its highest top gear swings a half turn in half a second; set to its lowest, eight times slower.
- **Fish in Attribute Filters.** A fish as the reference offers "too big to cook whole" or "small enough to cook whole", its weight as "or more" and "or less" (a 6 kg fish gives 6.00 kg or more, 6.00 kg or less) and its size class, so funnels and arms can sort a fish line.

### Fixed
- **Fuel Reel Drive fuel follows how hard it pulls.** In a fight it burns from 40% of the full rate against a fish that barely pulls to the full rate at 10 kg on the line, whatever gear it is in (the gearbox shifting down used to make big fish cheap). Waiting burns a tenth, winding in an empty line a quarter.

### Removed
- Nothing.

## 0.6.34

### Added
- Create Galore Fishing 0.3.20.

### Fixed
- **A hooked fish no longer whips round you sideways.** Going round the angler was free: the further out the fish, the faster it went, so a long line made it circle like a pendulum at tens of metres a second and end up behind you in seconds. Now sideways is swimming like any other way: a fish never goes faster than it can swim, all directions together, and what it spends taking line it can't spend going sideways. Its speed comes from its kind and its size (a bigger fish of a kind is a bit faster), more on a run and less as it tires. It still turns and sweeps off to the side on a run, just at a real pace.
- **A boat can follow a hooked fish.** Moving sideways in a boat (or on foot) swings the line instead of dragging the fish along with you.

### Removed
- Nothing.

## 0.6.33

### Added
- Create Galore Fishing 0.3.19.
- **The Reel Drive window has its own look.** The controls sit on a dark deck, like Create's machine screens, as stone push buttons with etched symbols: power, autocast, cast now and reports along the top, a two-way switch for the mode (a float for Cast and wait, two arrows for Cast and retrieve), and the cast distance and top gear in readout windows with - and + either side. A switch that is on stays pressed in, and every button names itself when hovered. The bait and fuel slots sit in raised plates, with the fuel left under the fuel.
- **A status readout in the window**: Off, Line out, No bait, Ready or Casting.

### Fixed
- **Cast now is always in the window**, and does exactly one cast. In Cast and wait it waits for a bite, lands the fish and stops; in Cast and retrieve it throws out and winds back once, fish or not, and stops. With autocast on it casts straight away instead of waiting out the pause.
- **Switching a drive on no longer casts by itself** with autocast off. Only Cast now does.

### Removed
- Nothing.

## 0.6.32

### Added
- Create Galore Fishing 0.3.18.
- **Rod Holder drives have a window.** Sneak and use a Reel Drive with an empty hand to open it. Bait (and the Fuel Reel Drive's fuel) can be put in or taken out at any time. The window also has everything the value boxes on the back do (mode, cast distance with steps of 1, or 5 with Shift, and top gear), so a funnel or anything else covering them blocks nothing.
- **An On/Off switch.** A drive switched off doesn't cast, reel or burn fuel, even with fuel in.
- **Autocast can be turned off.** With autocast off, a geared drive reels in and then waits; the window's Cast button casts it once.
- **Lost-fish reports.** A Reports switch in the window (off by default, so a bank of machines stays quiet) puts a chat line to the rod's owner when a machine loses a fish, with the machine, its position, what broke and why.
- **The Engineer's Goggles name a mounted lure** instead of reading "No bait", and show when a drive is switched off or has autocast off.

### Fixed
- **The value box glyphs and readouts on the back of a Reel Drive no longer flicker or vanish**, with or without shaders. They sat a fraction of a pixel from the drive's face and fought it for depth.
- **A Rod Holder holds the rod the right way round.** It was turned backwards in the holder.
- **The line on a hanging fish starts at the rod tip**, also on a ship, instead of a point in the air beside it.
- **Taking a rod out of a holder while it reels hands control to the player.** The rod no longer keeps reeling in the hand while the use button is still held; let go and press again to reel. Holding the button on a holder also no longer puts the rod in and takes it straight back out.

### Removed
- **Sneak-use with an empty hand no longer empties a drive's bait and fuel into the inventory.** It opens the window, where they can be taken out.

## 0.6.31

### Added
- Create Galore Bridge 1.153.0.
- **A stutter log for tracking down stutter on any PC.** `logs/create-galore-stutters.log` in the instance folder gets an entry for every frame of 100 ms or more, and for every choppy stretch where many short hitches come back to back (5 or more in a second, or a third of a second lost to them) even when no single frame is that long. Each entry says what the game was doing during it (a call tree of the render thread), whether it was working or waiting, garbage collection, the busiest threads, memory and CPU load, and on Windows whether it ran on a fast or efficiency core, the CPU clocks and page faults. A line a minute gives the frame rate, 1% low and worst frame, so a bad stretch can be compared to normal play. `logs/create-galore-native-memory.log` gets a line a minute of how much memory the game holds outside Java. Both cost next to nothing.
- **A chat line for a really bad stutter.** A freeze of 2 seconds or more, or 5 seconds or more of choppy play under 15 frames per second, puts one grey line in chat (only on that player's screen) that says to send the stutter log. It stays quiet for the first minute in a world, while the window is in the background, and says it at most once every 10 minutes. The Field Guide's Performance and Shaders entry explains both.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.30

### Added
- Create Galore Bridge 1.152.0.
- **The Farm Magnifying Glass shows when an animal next eats and drinks** (for example "Food: next meal in 3 days", "Water: Thirsty").

### Fixed
- **Farm animals eat and drink less.** A meal (one item from a trough or the hand, two for a Glutton) now keeps a tamed cow, pig, sheep, goat or chicken fed for two and a half days, and a drink (one of a trough's 16 water levels) keeps it watered as long. Each animal eats 2 items and drinks 2 water levels every 5 days, so one trough of water lasts 8 animals 5 days. Hunger for happiness and sickness counts from when that meal runs out. A farm left behind while the player is away eats at the same pace.

### Removed
- Nothing.

## 0.6.29

### Added
- **The Field Guide explains the Attribute Filter's modes.** The Moving Items entry and Ask the Book now say that Allow-List (Any) passes an item with any one of the filter's attributes, and Allow-List (All) only one with all of them. A filter for "smeltable but not smokable" needs Allow-List (All). In Any mode raw meat passes as smeltable, so a Mechanical Arm sorting onto a bulk smelting belt sent it to be burnt.

### Fixed
- Nothing.

### Removed
- Nothing.

## 0.6.28

### Added
- Create Galore Bridge 1.151.0.

### Fixed
- **Enchanted items no longer strobe with Photon + DLAA.** The enchantment glint on a held, worn or dropped enchanted item flickered on and off, in bands and patches, with DLAA or DLSS on and Normal Mapping off. The glint is drawn only where its depth matches the item's to the last bit, and the motion vector code the pack adds to Photon made the graphics driver round the item's position a hair differently from the glint's. Every program that draws or takes an overlay now computes its position the same way, so the glint sits exactly on the item again and moving machines keep their motion vectors. The block breaking cracks follow the same rule.

### Removed
- Nothing.

## 0.6.27

### Added
- Create Galore Bridge 1.150.0.
- **Ask the Book weighs all of Create's drive parts the player can make.** With every question the book now learns which drive parts the player can make right now, beyond shafts and cogwheels: Gearbox, Encased Chain Drive, Clutch, Gearshift, Adjustable Chain Gearshift, Rotation Speed Controller and Sequenced Gearshift, each with what it is for. It also learns which ones they can't make yet. When a design needs a different speed, its build check lists every way the player has to get there: cog steps, a Rotation Speed Controller set to the speed needed, or a chain gearshift for up to twice the speed. A design that already works on a few cog steps keeps them, and the check only points out that a controller would also do the job. Parts a player can't make yet are never offered (a Rotation Speed Controller needs a Precision Mechanism, brass parts need brass from a heated basin).
- Ask the Book's 3D models can set a Rotation Speed Controller's speed, so the book works the build out at the speed it tells the player to set.

### Fixed
- **Ask the Book understands the Rotation Speed Controller and the Adjustable Chain Gearshift.** Its rotation check followed only cogs, shafts, belts and chain drives, so a speed controller's cogwheel ran at the incoming speed and a powered chain gearshift changed nothing. Every tip for a too-slow machine also said only "a large cogwheel driving a small one doubles the speed". That is why the book kept chaining cogs even in the Brass Age. Now the cogwheel on a controller turns at the set speed (16 RPM as placed), a powered chain gearshift doubles the speed down its row, and a machine behind a controller set too low gets the speed to set it to. On a placed build, the check reads the speed set on each controller's panel.

### Removed
- Nothing.

## 0.6.26

### Added
- Create Galore Bridge 1.149.0.

### Fixed
- **No more thin streak pinned on screen near lit hot air burners with Photon at Ultra.** A lit Aeronautics burner draws its flame with its own shader. With a shader pack's block entity shadows on (Photon's Block Entity Shadows, part of its Ultra preset), the flame was also drawn for the sun's shadow map, but under Iris it landed in the screen's own depth instead, at the place where the sun sees it. That left a thin, dashed streak of one fixed colour that stayed put as the camera turned, moved as the player walked and drifted slowly with the sun, over sky and ground alike. A flame casts no shadow, so the shadow map now skips it. The flame looks the same as before and block entity shadows stay on.
- A heated balloon's heat shimmer was also drawn while the shadow map was made, into the screen instead, and could leave the rest of the shadow map drawn at the wrong size. The shadow map skips it now; the shimmer on screen is unchanged.
- Create Flight Control's Attitude Display hologram and HUD Projector are drawn only where the block itself is seen. With block entity shadows on, the shadow map pass also set where they go, so a display out of view could put its small ship copy or HUD at a fixed spot on screen.

### Removed
- Nothing.

## 0.6.25

### Added
- Create Galore Bridge 1.148.0.

### Fixed
- **A Mechanical Arm sorts by the funnels on the belts it drops onto.** When one of an arm's outputs is a belt block with a Brass Belt Funnel on it, the arm only drops items that funnel's filter passes there. Only that one belt block counts, not the rest of the belt, and a tunnel next to the funnel changes nothing. Before it picks an item up, the arm checks every output and leaves items that no output takes where they are. So an arm can take from one belt and send each item to the belt whose funnel is set to it. Before, the arm dropped anything on any belt and ignored the funnel. A belt block with no funnel still takes anything. The Field Guide's Moving Items entry has a new page on sorting with an arm.

### Removed
- Nothing.

## 0.6.24

### Added
- Create Galore Bridge 1.147.0.

### Fixed
- **A pinned schematic shows as one clean see-through copy of the build.** It used to draw every face of every block at once, so the walls, floor and furniture stacked into a jumble of layers, and its bottom flickered against the ground it stood on. Now only the faces nearest to you show, like a pane of glass shaped as the build, and nothing fights the ground. A spot holding the wrong block is only tinted red (the faint copy inside it flickered against it). With a shader pack the copy is drawn a little stronger so the blocks still read.
- **Schematics look right with a shader pack on.** The preview of a held Schematic (and the off-hand trace) drew as a flat white or glowing shape, as if every block were a lamp. They now come through the shader pack like any other block, lit by daylight or moonlight like the ground around them. Without a shader pack nothing changes.

## 0.6.23

### Added
- Create Galore Bridge 1.146.0.

### Fixed
- **Distant Horizons' far terrain tilts with the camera when you get hurt.** Without a shader pack, the hit's tilt together with view bobbing kept Separate Sable Render Distance from passing the frame's view on to Distant Horizons, so for the half second of a hit the far terrain was drawn with the held item's view instead: no tilt, no bobbing and a field of view of 70. It hung still over the rest of the world like an overlay, and at any other field of view it looked zoomed in too. It now always gets the view the world renders with.

## 0.6.22

### Added
- Create Galore Bridge 1.145.0.
- Create Galore Lag Watch 1.2.0: when the server crashes but its window stays open, it says `SERVER CRASHED` in the console and `logs/lagwatch.log` and closes the process after 30 s (`closeAfterCrashSeconds` under `[freeze]`, 0 leaves it open).

### Fixed
- **The server no longer crashes when a ship is removed while Create Deep Seas wakes it up.** A ship that is broken up, emptied or flies out of the world is marked removed during a tick and taken out at the next one. Create Deep Seas wakes every ship with sails or a rudder every 5 s, and when it reached one in that moment, Sable threw "Body has been removed" and the server crashed. The save on the way down hit the same ship and failed as well, so nothing since the last autosave was saved and the window stayed open, looking frozen. Now nudging, waking, teleporting or reading the speed of a ship that is being removed does nothing (it reads as standing still), for every mod that does it, and the ship saves normally.

### Removed
- Nothing.

## 0.6.21

### Added
- Create Galore Bridge 1.144.0.

### Fixed
- **Hostile Skies airships no longer get stuck in the sky after a restart.** When the server starts, Hostile Skies gave each airship raid one minute to find its ship. A ship nobody was near in that minute (away from spawn, or the player joined later) was dropped: it stayed in the world with its crew aboard, but nothing steered it any more, so it drifted until its engine ran dry and then hung in place for good, never patrolling or leaving. Now the raid waits for its ship to load, however long that takes, and carries on with its patrol and departure as usual. A ship already stranded this way stays as it is: its helm is no longer chained, so it can be boarded and flown.

## 0.6.20

### Added
- Create Galore Bridge 1.143.0.

### Fixed
- **Ask the Book no longer designs vehicles you can't see out of.** Its usability check now looks from the helm the way the pilot does: lines of sight fan out ahead through the cabin's windows, once through the whole build and once through its walls, glass, stairs, slabs and other shell blocks alone. When controls, Redstone Links, levers, machines or fittings take more than a quarter of the view out ahead, or the helm has no window or opening ahead at all, the design fails the check, and the book is told to put the controls on a dashboard below the window sill or on the wall beside it. Its vehicle design notes say the same from the start.

## 0.6.19

### Added
- Create Galore Bridge 1.142.0.
- Ask the Book's casebook replays how an answer ends (`loop` cases, no model needed) and has the andesite build question for the answer eval.

### Fixed
- **Ask the Book no longer answers a big build question with nothing.** When the book spent its whole page working out a design before writing a word, the player got "found nothing to say" and "ran out of page". Now it takes that turn back and tries again, thinking less and building in parts, and the next time with its tools closed, so it writes the answer in words. If every try still comes up empty, it says to ask for one part of the build at a time. A blank answer, or a half-written "let me build that" line, can't reach the page any more.
- **Ask the Book knows crafting-table recipes can be automated.** Its recipe lookups now say which Create machines also run a crafting recipe on this server: a Mechanical Mixer for shapeless recipes (Diorite + Cobblestone into Andesite, for one), a Mechanical Press for a square of one item, and Mechanical Crafters. It had said Diorite + Cobblestone only works at a crafting table. The build checks count those machines too.

## 0.6.18

### Added
- **Field Guide: what to do when a graphics setting won't run**, on the Performance and Shaders page: the DLSS files, DirectX 12 on other drivers, what DLSS frame generation needs from Windows and the NVIDIA Control Panel, and which lines of the game log to look at.
- Create Galore Bridge 1.141.0.

### Fixed
- **The Upscaling & Display tooltips are short now**, like a game's graphics menu: what a setting does and what it trades, in a line or two. Options marked with a red * say they haven't been tested on that hardware yet but should work. The status beside a setting that can't run still says why when you hover it. No setting works differently.

## 0.6.17

### Added
- **GPU cost meter.** **F10** (Controls, Miscellaneous: GPU cost meter) shows what each part of a frame costs the graphics card, with any shader pack: the average frame rate, the 1% low of the last 10 seconds, the CPU and GPU time of a frame and how busy the GPU is, then the milliseconds of every shader pass (each composite and shadow composite pass by its program name, the shadow map, the gbuffer phases, the final pass and DLSS or FSR), largest first, twice a second. A shader pack can group its programs into named effects with `shaders/cost_meter.properties`. While it is on, `logs/create-galore-cost.log` gets the same numbers every second, plus a line for every frame that took over 2.5 times as long as usual or over 50 ms, with that frame's CPU and GPU time and its three biggest passes. It reads the GPU's timers a few frames late, so it never makes the game wait, and costs nothing while it is off.
- Create Galore Bridge 1.140.0.

## 0.6.16

### Added
- **DLSS Dynamic frame generation.** Where NVIDIA's Streamline says the card and driver run NVIDIA's Dynamic Multi Frame Generation (RTX 50 with driver 595.41 or newer), the Display tab's **Frame generation** also offers **DLSS Dynamic**. It leaves the game's own frame rate alone and changes how many frames it adds, scene by scene, to fill the monitor's refresh rate. DLSS 2x, 3x and 4x keep a fixed multiplier and feel steadier; Dynamic keeps input delay lower while the game runs fast. It hasn't been tried on an RTX 50 card yet, so it carries a red *.
- Create Galore Bridge 1.139.0.

### Fixed
- The frame generation status no longer calls FSR frame generation experimental while it runs.

## 0.6.15

### Added
- **DLSS frame generation 3x and 4x.** On cards where NVIDIA's Streamline says DLSS Frame Generation can make more than one frame between two the game draws (RTX 50), the Display tab's **Frame generation** also offers **DLSS 3x** and **DLSS 4x**: two or three frames of its own for each one the game draws. They work like DLSS (2x), which was tested, but haven't been tried on an RTX 50 card yet, so they carry a red *. Where Streamline allows only one, the list stays as it was.
- Create Galore Bridge 1.138.0.

### Fixed
- **The held item no longer flashes with DLSS or FSR a couple of seconds after you stop walking**, at a field of view above 70. As view bobbing settled, part of the hand's motion was worked out at the world's field of view and part at the hand's own, which threw a frame's motion off by hundreds of pixels. Photon v1.3a + DLAA is made again (patch 15) with every point of the hand moving in the hand's own view.
- **Mobs with Fresh Animations no longer twitch when they blink** or look around with DLSS or FSR. Their eyes are model parts that hide and show, and every part after them was matched to the wrong place in the frame before. Motion is now matched part by part.
- The log now says when DLSS or FSR 3 was held back because the game closed while starting it.

### Removed
- **AMD FSR frame generation is no longer experimental.** The motion glitches fixed above were what it handled worst.

## 0.6.14

### Fixed
- **Ask the Book checks its answer before you read it.** Before a page is done, the server reads what the answer points to: every item it names, every recipe it shows and every model it places. An item that doesn't exist, a recipe that isn't there or a model number it never made goes back to the book once, with what is wrong, and it writes the page again with those fixed. A model it drew but never placed on the page is caught the same way.
- **Ask the Book keeps track of where its answer stands.** In place of a count of rounds left, the book is told how many models it has tried, how many faults the latest still has, which ones are placed on the page and how many rounds of tools are left, so it finishes the model it is working on rather than handing over one with faults.

### Added
- Create Galore Bridge 1.137.0.

## 0.6.13

### Added
- **NVIDIA DLSS Ray Reconstruction with Photon (experimental).** Where NVIDIA's own runtime says the card runs it (RTX cards; elsewhere it is greyed out with NVIDIA's reason), the Upscaling tab's new **Ray Reconstruction** setting runs NVIDIA's DLSS Ray Reconstruction in DLSS's place with **Photon v1.3a + DLAA**. It denoises, anti-aliases and upscales in one pass, so it also cleans up Photon's reflections and soft shadows: water reflects like glass instead of grainy dots, shadows stay sharp and still, and a torch's reflection on metal stays crisp. Distant blocks and leaves are marginally softer than with DLSS. On an RTX 4080 SUPER at 1440p it costs 0.8 ms a frame over DLSS at Performance and 1.7 ms at Quality, so Ray Reconstruction at Performance runs at about 93% of DLSS Quality's frame rate. It runs beside DLSS frame generation too. **RR preset** picks its model: F (Ray Reconstruction 4.5) unless you pick another to compare. It shows its worth most at Photon's highest settings, with every lighting effect on.
- **Photon's own settings for Ray Reconstruction.** Turning Ray Reconstruction on sets Photon to its Ultra profile the first time, and to the changes you made in Photon's menu under it after that. Turning it off brings back your own Photon settings. A message says so each time; the render resolution stays as you set it. Photon's menu stays yours to change under it, but whatever you set, soft shadows and reflections are left grainy for Ray Reconstruction to clean up and rough blocks such as metals get blurry reflections they don't have with it off, so Photon at a given profile looks different with it than without.
- **Find on this PC copies nvngx_dlssd.dll too**, the NVIDIA DLL Ray Reconstruction needs, from where the NVIDIA app keeps it. It also needs NVIDIA driver 580 or newer.
- Field Guide (Performance and Shaders): Ray Reconstruction.
- Create Galore Bridge 1.136.0.

## 0.6.12

### Fixed
- **Ask the Book follows the item along a sequenced assembly line.** For a line that makes something step by step, such as Precision Mechanisms, the book now rides the item along the belts the way Create moves it: along each belt, and onto the next belt where one ends against another. It checks that the item passes under a machine for every step, in the recipe's order, and that the line brings it back round as many times as the recipe loops. A line that misses a step or lets the item fall off after one pass is not shown, unless the answer says the player puts it back by hand. It also tells the player which way the belts have to run and which item each deployer holds.
- **Recipe lookups show a sequenced assembly's steps.** Asking the book how something like a Precision Mechanism is made now lists what it starts from, each step in order with what is added (a Cogwheel, then a Large Cogwheel, then an Iron Nugget), how many times round, and what comes out. Before, the book only saw the recipe's name and filled in the steps from memory.
- The book's recipe checks no longer rebuild the list of every recipe for each model, so a big model no longer stalls the server for a few seconds.

### Added
- Create Galore Bridge 1.135.0.

## 0.6.11

### Fixed
- **Ask the Book proves a machine line makes what it is for.** A model of a machine line now says what it makes, and the book checks it holds the machines of a recipe for that item. A sequenced assembly line, such as one for Precision Mechanisms, needs something to carry the item from step to step, and the book won't show one without it. A line that holds none of the machines for its product is refused, and one whose product isn't made by a machine is never claimed to make it.
- **Ask the Book no longer designs a line that needs its own product to build.** A part that can only be made from the very thing the line makes, such as a Mechanical Arm on a line meant to make the first Precision Mechanism, now stops the model, whatever the player holds, unless they already have that part.
- **A block of redstone powering a burner or bearing on a vehicle is no longer called dead weight.**
- The book's model results are now grouped into whether the build works, whether a player can use it, and whether this player can build it now.

### Added
- Create Galore Bridge 1.134.0.

## 0.6.10

### Fixed
- **Ask the Book starts from what it can see of you.** Every question now comes with a short snapshot of the player who asks: where they are and what it is like there, what they are looking at, how far along they are in each mod, what they hold, what they have crafted and placed, and the builds around them. The book no longer has to decide whether to look before answering, so it gets fewer things wrong about where you are or what you have, and it answers simple questions with fewer steps.
- **Shorter, clearer instructions for the book.** Its standing instructions went from about 15,400 characters to 5,500. They now cover four steps: look, design every suggestion as a model and check it, fix every problem the check finds, then answer. The detailed advice on designing builds, vehicles, planes, airships and boats now comes with the first model of that kind in an answer, as a design brief, instead of being sent with every question. A broad question ("what should I do next?") gets the one or two things that matter, and a model only when you ask how to build something.

### Added
- An answer eval for the book's developers: `tools/book-casebook/standin.sh` turns a test server into the asking player of a question case (their inventory, progress, world and where they look), so the book's answers can be tried and graded against each case before a change ships.
- Create Galore Bridge 1.133.0.

## 0.6.9

### Fixed
- **Half-built Create items are no longer food.** Delightful Creators let you eat anything in the middle of a sequenced assembly, so an Incomplete Precision Mechanism, a half-laid track, a half-made circuit, shell or rocket part, even an iron ingot or a Cataclysm weapon partway through an upgrade showed hunger and saturation in its tooltip and could be eaten (238 assemblies in the pack). Now a half-built item is food only when the assembly ends in food: half-made sandwiches, pies, cookies and the like can still be snacked on, at 3 hunger as before.

### Added
- Create Galore Bridge 1.132.0.

## 0.6.8

### Added
- **A casebook for Ask the Book.** Every way the book has gone wrong so far is now kept as a case with the verdict its checks should give: machines that never turn, output that goes nowhere, a blimp nobody aboard can fly, fans that do finish their items, creatures that are real. `tools/book-casebook/run.sh` replays them all on a test server (no API key needed), so a change to the book is checked against every past failure before it ships, and a fix that breaks an older one shows up as a failure. Three known faults are kept as open cases until the work that fixes them lands, and ten question cases describe what a good answer does, for grading answers later.
- A size budget for the instructions the book sends with every question, checked on every build. They had grown about sixfold in a week as each wrong answer got one more sentence; from now on a fix goes into a check, what the book knows about the player or a design brief instead.
- Create Galore Bridge 1.131.0.

## 0.6.7

### Added
- **The Field Guide Pendant: the Field Guide worn as a necklace.** The book made small on a brass chain, worn in one of the three necklace slots of the Accessories screen. While it is worn, **I** opens the Field Guide and **Shift + I** opens Ask the Book, anywhere in the world with nothing in your hands (change them under Options > Controls > Field Guide). A worn pendant has no slot to glow green in when the book answers, so the notice that slides in shows the pendant and the key in front of the page's title instead. It hangs on the chest, over armor too, and right-click with it in hand opens the guide like the book. Crafted in the Brass Age: a Field Guide, two Brass Sheets, a Chain and a Precision Mechanism.
- Field Guide, Start Here: a Field Guide Pendant entry (keys, the answer notice, the recipe), and Welcome and Accessories point to it.
- Create Galore Bridge 1.130.0.

## 0.6.6

### Fixed
- **Ask the Book's 3D models show their belts.** A player asked for a compact precision mechanism line and got a model whose text talked about a five-block belt that wasn't there. The book's model view never drew belts: a belt has no block model and no item of its own (it is laid with a Belt Connector), so only Create's belt renderer draws it, and the view skipped it. Every belt in every book model was invisible until now. The view now draws belts with Create's own renderer, pulleys included.
- **Ask the Book no longer designs a machine out of the thing it makes.** The same line used a Mechanical Arm to carry pieces back to the start, but an arm takes a Precision Mechanism to craft, so the player could never build it to make their first mechanism. The book's models now go through each part's recipes against what the player has: a part they have never had that, by every recipe, needs something only a sequenced assembly line makes (such as a Precision Mechanism) that they have never had either, stops the model, and the book builds a version without it (by hand, or with belts alone) and shows the way to the first one. A build the player asks for to make later on is still allowed.
- A model's caption and labels can no longer name a belt, deployer, funnel, arm, depot, basin, mixer, spout, fan, saw or drill the model doesn't have.

### Added
- Create Galore Bridge 1.129.0.

## 0.6.5

### Added
- **Cased doors and trapdoors.** Right-click any door or trapdoor (every wood, iron, copper, Create's and other mods') with Andesite, Brass or Copper Casing to case it, as with a shaft or a belt. Shut, a cased door or trapdoor stops smog like a wall; open, smog gets through as usual (every plain trapdoor lets smog through even shut, and doors leak too). A cased one only opens with redstone (a button, lever, pressure plate or circuit), not by hand, and villagers and mobs can't open or break through it. A wrench takes the casing off and gives the same door back; sneaking with the wrench picks it all up, and breaking it drops the casing and the door. Each casing has its own look: Create's casing frame with a riveted porthole you can see through. Sneaking with casing in hand still places the casing block.
- Field Guide (Pressure and Sealed Casings): cased doors and trapdoors, and a cased door into a sealed smelter.
- Create Galore Bridge 1.128.0.

## 0.6.4

### Fixed
- **Ask the Book no longer says back-to-back fans can't finish their items.** A player's bulk smoking and blasting line, with two fans side by side over each belt, has always worked, but the book told them it didn't: it timed each fan's air on its own (about 6 seconds over one segment at 4 RPM, against the 7.6 seconds smoking takes). An item on a belt keeps its progress from one fan's air into the next fan's air of the same kind, across a gap and onto the next belt as well, and only a different kind of air starts it over. The book now follows each belt line the way items ride it and adds up the time in each kind of air, so two smoking fans over a 4 RPM belt give 12.1 seconds and come out done. It also says when two kinds of air hit one segment (they start each other over, so nothing is processed there) and how far along an item in the air is right now.

### Added
- Field Guide, Encased Fans: an On a Belt page with how long an item needs in the air (7.5 seconds, longer for bigger stacks), how long each belt segment gives at a given speed, and how fans of one kind along a belt add up.
- Create Galore Bridge 1.127.0.

## 0.6.3

### Added
- **Ask the Book designs vehicles for the crew, not only for the physics.** A player's airship from the book passed every check and still couldn't be used: its fence rigging stood on half slabs and joined nothing, the door sat two blocks above the ground once it landed, the Portable Engines out in the side pods couldn't be reached to refuel, and the Physics Assembler was sealed inside the keel. The book's vehicle check now moves through a design the way a player does (walking, a 1.25-block jump, drops, ladders, opening doors, a 4.5-block reach with nothing in the way) and refuses a design until:
  - every engine that burns fuel (Portable Engine, Boat Engine, Blaze Burner, Solid Burner, Solid Fuel Thruster) can be reached from a spot the crew walks to from the helm and back, or is fed by a funnel, chute or hopper;
  - the Physics Assembler is open to a floor a player stands on;
  - a ship that lands can be boarded from the ground under its lowest blocks (steps or a ladder up to a high door);
  - on anything that climbs above y 192, the helm is in a closed cabin. This uses Cold Sweat Altitude's own shelter test, because the open air up there freezes a player in under a minute. Between y 128 and 192 it gets a note instead, and so does refuelling out in the open at height.
- On every model the book builds, a fence or wall post that stands on a bottom slab, a trapdoor's edge or anything else without a full face under its middle (or ends under one) is a fault: it floats half a block off and joins nothing.
- The book is told how to build for this: engines in an engine room turning the propellers through shafts, or pods reached along a railed catwalk or ladder; steps or a ladder to the door; a closed cabin round the helm; posts on full blocks or top slabs. A test airship built that way passes every check.
- Create Galore Bridge 1.126.0.

## 0.6.2

### Fixed
- **The updater, the server kit and the Server Setup app use the repository's new address.** The repository moved to github.com/CordMuncher/Create-Galore. The old address still forwards for now, but forwarding stops working if anyone later takes the old account name, so the client updater (pack.toml), the server's update check at start, install-server.sh/.bat and the Server Setup app now read releases and the pack from the new address directly. README and docs links point there too. An instance or server set up before this keeps its updater and keeps working through the forward; to move it to the new address, put the three jars from this release's **Create-Galore-Updater.zip** in the instance's `minecraft` folder, or run this release's Server Setup app (or install-server) on the server folder.

## 0.6.1

### Added
- **NVIDIA's Streamline decides where DLSS frame generation can be picked.** At every start on DirectX 12 the game asks Streamline, NVIDIA's own frame generation runtime, whether DLSS Frame Generation runs on this card, also when FSR is the one that loads. Where it says yes, the Display tab offers DLSS. Where it says no, the setting's status gives Streamline's reason (hover it), and FSR loads in its place, so FSR turns on without another restart.
- Create Galore Bridge 1.125.0.

### Removed
- **The graphics card name check for DLSS frame generation.** The Display tab offered DLSS frame generation only when the card's name read RTX 40 or 50 (or RTX Ada or Blackwell), so every new card generation would have needed a Bridge update. Streamline reads what the card supports itself.

## 0.6.0

**DLSS Frame Generation is ready, so the pack moves to 0.6.** On an NVIDIA RTX 40 or 50 card, the Display tab's **Frame generation: DLSS** is no longer experimental: it shows a frame of its own between every two the game renders, so the screen gets about 43% more frames (234 a second against 164 without it on an RTX 4080 SUPER at 1440p, the game rendering 117), for about 3 ms more input delay. Going in and out of full screen, resizing, minimising and turning it on and off all hold with it. AMD's FSR frame generation, for other cards, stays experimental. A fresh install on Windows now starts with Perfect Presentation on DirectX 12, which frame generation runs in.

### Added
- **DLSS frame generation is no longer experimental.** The setting, its status line and the Field Guide stop calling it that; FSR frame generation still says experimental.
- **The NVIDIA app's frame generation model works here.** NVIDIA app, Graphics, Global Settings, **DLSS Override - Model Presets**, Frame Generation changes the model DLSS frame generation uses, even though NVIDIA's overlay reads "FG OVR N/A". On an RTX 4080 SUPER, Preset C drew about 6% more frames with a little less input delay, and Preset B ran like NVIDIA's own pick. The Field Guide says how.
- **FSR frame generation (experimental).** The Display tab's **Frame generation** setting has **Off**, **DLSS** and **FSR**. FSR is AMD FSR 3.1 frame generation: like DLSS Frame Generation it shows a frame of its own between every two the game renders, so motion looks about twice as smooth, for a little more input delay, and it is built from the same inputs (the world without the HUD, the HUD on its own, depth and motion), so the hotbar, chat and crosshair stay sharp. It runs on any graphics card Perfect Presentation's DirectX 12 runs on, NVIDIA RTX 20 and 30 series included, and works best from about 60 fps without it. It runs beside DLSS or FSR anti-aliasing, either one. Picking it turns on Perfect Presentation and DirectX 12; Reflex stays as set. The Bridge ships AMD's FidelityFX SDK 2.0.0 frame generation DLLs for it, and the game checks AMD's signature on them before loading them.
- **Frame generation turns on and off at once.** Whenever DirectX 12 starts, the game loads the frame generation picked last (before any is picked: DLSS on an RTX 40 or 50 card that has nvngx_dlssg.dll, else FSR), so turning it off, or on again, takes effect as the settings screen closes, without a restart. Switching between DLSS and FSR still needs one; the screen says so beside the setting.
- **Find on this PC copies nvngx_dlssg.dll too.** The Upscaling tab's button copies the newest nvngx_dlss.dll and the newest nvngx_dlssg.dll (DLSS Frame Generation's model) from where the NVIDIA app keeps them into the DLSS folder, once, when pressed. You can also put your own in with **Open DLSS folder**. On an RTX 40 or 50 card the tab shows its version beside the one it was tested with (310.9.16).
- **A fresh install on Windows starts with Perfect Presentation on, on DirectX 12.** Borderless fullscreen at exclusive fullscreen speed and instant Alt-Tab without touching a setting, and frame generation is one setting away. It starts from the second launch: the first one turns off NeoForge's early loading screen, which Perfect Presentation can't run with. An install from before keeps its settings, whatever they are. Neither is called experimental any more; where DirectX 12 can't start (an Intel card's OpenGL driver can't share textures with it), the game runs on DirectX 11, and where Perfect Presentation can't start, on a normal window, and the screen says so.
- Field Guide (Performance and Shaders): FSR frame generation and turning it on and off; Perfect Presentation and DirectX 12.
- Create Galore Bridge 1.124.0.

### Fixed
- **F11 out of full screen could look as if nothing happened.** With Perfect Presentation, a game that started in full screen with a window size as big as the screen (a launcher's window size set to the screen's resolution) came back from full screen as a window exactly the screen's size, its title bar above the top of the screen, so it still looked like full screen. A window that doesn't fit the screen now comes back fitted to the screen's work area, title bar showing. Changing the full screen resolution while in full screen no longer replaces the window's own size with the screen's either.
- **Distant Horizons' far terrain could stay drawn over the world, upside down, after going in or out of full screen or resizing the window with a shader pack on** (a shader reload cleared it). On a resize Iris gave Distant Horizons' terrain the world's new depth buffer, so the far terrain was drawn into the world's depth; it now gets its own back on the next frame, as the Window Resize Fix mod does.
- **With FSR frame generation, Max Framerate counted rendered frames**, so a 120 fps cap showed about 200 frames a second on screen, more than a 120 Hz screen shows. It now counts the frames on screen, as with DLSS: a 120 cap renders 60 and shows 120.
- **Frame generation was still on when the window changed size going in or out of full screen.** Minecraft shows one more frame while it changes the window, and that frame went out with a generated one, against NVIDIA's advice to have frame generation off around window changes. That frame now goes out on its own.
- **The Upscaling tab's status line was cut off after "preset"** once Find on this PC had been pressed. It now keeps its whole text where the screen has room.
- **Find on this PC's message was hard to follow.** It now says what happened to each file in a sentence, such as "DLSS 310.9.16: already up to date. Frame generation 310.9.16: copied from NVIDIA's folder."

### Removed
- **The game no longer copies nvngx_dlssg.dll from NVIDIA's folder at every start.** DLSS Frame Generation uses only the copy in the DLSS folder, like DLSS uses nvngx_dlss.dll, so an NVIDIA app update can't swap the model under it.

## 0.5.14

### Fixed
- **The game could stop while loading mods, with Hybrid Aquatic named in the error.** Now and then a start ended in "Mod loading issue for: hybrid_aquatic" with an `ArrayIndexOutOfBoundsException` in `Object2IntOpenHashMap.rehash`, and the next start loaded fine. Every kind of entity numbers its synced data (health, variant, size and so on) in one list the whole game shares, and NeoForge builds several mods at once while it loads them. Hybrid Aquatic sets up all its fish and sharks while it is built, so when another mod set up its own entities at the same moment, two threads wrote to the list together and broke it as it grew. The same thing can also leave the list so tangled that loading hangs forever with the processor busy, or quietly give two entities' data the same number. Entities now take turns on that list. On a test server with the whole pack, 16 threads filling one list together 300 times broke it in 41 rounds (the same error as the crash) and lost entries in 2 more, and a second try hung for good; with the fix, two runs of 300 rounds came through clean, and Hybrid Aquatic's sharks and orcas spawn as before.
- **A start that failed to load its mods wiped the resource pack list and every mod key binding from options.txt.** On a failed start the game still saved its options, while the mods' key bindings and resource packs had never been added, so the next good start came up without Fresh Animations, the pack's menu art or any changed mod keys. A failed start now leaves options.txt as it was. Checked on a test client with a mod that fails on purpose: before the fix the error screen alone emptied the resource pack list and dropped all 24 of the pack's mod key bindings; with it the file stayed byte for byte the same.

### Added
- Create Galore Bridge 1.123.0.

## 0.5.13

### Added
- **Ask the Book revises its designs instead of redrawing them.** Every change to a model used to mean writing the whole build out again, layer by layer, so fixing a blimp meant rewriting hundreds of rows for each one-block fix, and a long design ran out of room before its faults were fixed. The book can now start a model from any it built earlier for the same answer and write only what changes; slide a whole part (the balloon a block back, the gondola toward the bow) in one step; draw an envelope, dome or rounded hull as one rounded shell, or a hollow box, in a single entry; and repaint the blocks already in a box (a stripe round an envelope). Checked on a test server: a hauling blimp was written in one go with its rounded envelope, and moving its second engines took a 700-byte change that fixed both faults, where the same model written out in full is about ten times that.
- Trim and list fixes name the way in the model's own axes too ("slide the balloon toward the stern (-z)"), so the book can make the change without guessing which end is which.
- Create Galore Bridge 1.121.0.

## 0.5.12

### Fixed
- **Water and stained glass vanished from shader shadows whenever a ship was in view.** With any Sable ship on screen, shader packs got no water or stained glass in their shadow map: no light caustics under water, no coloured light through stained glass, and the water's depth for light was missing. Aeronautics' levitite is drawn with tessellation in the shadow pass right before the translucent terrain, and that left Iris drawing Sodium's water and glass as tessellation patches, which the graphics driver refuses. Each terrain draw now starts without that setting, and on a test machine water and glass landed in the shadow map with a ship in view.

### Added
- Create Galore Bridge 1.120.0.

## 0.5.11

### Fixed
- **Ask the Book gave up on bigger vehicle designs and left the player its faults to fix.** Asked for a brass age blimp that can haul, the book handed over a plan in words with "two faults I didn't get fixed" (a second Portable Engine in each pod facing into the back of the first and doing nothing, and a rounded envelope Super Glue wouldn't take) plus a stern-down trim it never levelled, and no 3D model. It had run out of rounds: a question got 8 rounds of looking things up and drafting, and a vehicle takes a draft and a fix per round, several times over. Once the book starts building a model it now gets up to 20 rounds, it is told that fixing what its checks find is its own work and never the player's, and with rounds running short it spends them fixing the design, simplifying it if need be, rather than looking more up.
- **The book's checks now name those faults and their fixes exactly.** An engine whose front meets nothing that takes rotation is a fault, with the facing that would connect it or how to move it. Each propeller drive line is weighed against the engines really on it (a Portable Engine gives 2048 stress units at any gearing), so a line that would stall says how many engines it is short. Two Portable Engines on one line that would turn it opposite ways (as two engines facing each other do as placed, which breaks the line) get the instruction to flip one's Rotation Direction setting, and then their stress adds up. Checked on a test server: two engines facing each other on one shaft popped one off; with one set to the other direction the line held 4096 stress units.
- **Corner steps in the book's vehicles are filled so Super Glue takes them.** Where blocks of a vehicle model meet only along an edge or at a corner (a rounded envelope, cogwheels meshing across a gap), the book fills the step on the inner side of the curve with the block around it, so the outline stays and the whole vehicle glues as one piece. Steps above a burner are left open.
- **An airship that hangs nose or stern down is told how far to slide its balloon** (or the gondola under it) to level it, and the same for a list to one side.
- **A vehicle's bow is the way its propellers push**, so an airship with wide engine pods or a plane wider than it is long gets its trim, turning and roll worked out along the right line.

### Added
- Create Galore Bridge 1.119.0.

## 0.5.10

### Added
- **Frame generation (experimental, NVIDIA RTX 40 and 50 series only).** The display settings' Display tab has a **Frame generation** setting: **Off** or **DLSS**. NVIDIA DLSS Frame Generation shows a frame of its own between every two the game renders, so motion looks about twice as smooth, for a little more input delay. It is built from the world without the HUD, the HUD on its own, depth and motion, so the hotbar, chat and crosshair stay sharp. On an RTX 4080 Super at 1440p with DLSS at full resolution and Reflex, uncapped, the game rendered 118 fps where it renders 165 without it (making the extra frames costs the card time) and the screen showed twice that, about 43% more frames than without; from input to the rendered frame being done took 12.4 ms against 9.6 ms (median). It needs Windows 10 2004 or newer with Hardware-accelerated GPU scheduling on, Vertical sync in the NVIDIA Control Panel at "Use the 3D application setting", and DLSS or FSR anti-aliasing running (Upscaling tab, with a shader pack made for it). Picking it turns on Perfect Presentation, DirectX 12 and NVIDIA Reflex, which NVIDIA requires with it; restart once. It pauses in menus, while the game is paused, for a moment after a shader reload or a resize, and while the window is minimised or hidden. The screen says beside the setting whether it runs, and why not when it can't. On other graphics cards the setting is greyed out. Known: the chat's command suggestion list can smear for a frame as it appears.
- The Bridge ships NVIDIA Streamline 2.14.16 for it. NVIDIA's frame generation model, nvngx_dlssg.dll, isn't in the pack: the game copies the newest one from the folder where NVIDIA's software keeps it (C:\ProgramData\NVIDIA\NGX\models\dlssg) into create-galore-dlss at every start.
- Field Guide (Performance and Shaders): frame generation.
- Create Galore Bridge 1.118.0.

### Fixed
- **GPU pacing On waited too little on DirectX 12.** Frames queue about 1 ms less on DirectX 12 than on 11, so On's target was longer than the queue and it rarely waited. On DirectX 12, On now lets a frame queue half a frame, at least 3 ms: on an RTX 4080 Super at 1440p, 8.9 ms from input to the frame being done instead of 9.6 ms, at the same frame rate. It still helps with frame generation on (11.9 ms against Reflex's 12.4 ms).

## 0.5.9

### Added
- **DirectX 12 for Perfect Presentation (experimental).** The display settings' Display tab has a **DirectX** setting: **11** (the default) or **12 (experimental)**, which Perfect Presentation shows the game through. DirectX 12 is not recommended as the default yet: on an RTX 4080 Super at 1440p it ran at the same frame rate as DirectX 11 (within 0-3%) with marginally lower input delay (0.5 to 1.0 ms), the picture identical pixel for pixel, and Reflex, GPU pacing and G-SYNC working on both. Picking 12 turns Perfect Presentation on; restart once. Where DirectX 12 can't start (it needs an OpenGL driver that can share textures with DirectX 12: NVIDIA's can, Intel's can't, AMD's is untested), the game runs on DirectX 11 and the screen says so beside the setting.
- Field Guide (Performance and Shaders): the DirectX setting.
- Create Galore Bridge 1.115.0.

### Fixed
- **The DLAA... button is now Upscaling & Display...**, with the tabs Upscaling and Display: besides DLAA it holds AMD FSR 3.1, the render resolution, Perfect Presentation, DirectX, NVIDIA Reflex, GPU pacing and the frame counter, which the old name hid.

## 0.5.8

### Added
- **GPU pacing: shorter input delay when playing uncapped, on any graphics card.** In the display settings (the **DLAA...** button, Display tab): Off, On or Lowest. Without a frame cap the processor gets ahead of the graphics card and each frame waits in a queue on the card while the mouse input in it ages; NVIDIA Reflex's driver can't see that queue, as the game draws with OpenGL. The game now waits just before drawing each frame, so the frame reaches the card about when the card is ready, and reads the mouse again right before it draws. **On** keeps a short queue that costs no frames; **Lowest** keeps it as short as the frames' timing allows, for about 6% fewer frames. Measured on an RTX 4080 at 1440p with DLAA, from the game reading input to the card finishing the frame (median): with Perfect Presentation 11.9 ms off, 9.8 ms On, 8.4 ms Lowest (Reflex alone 10.5 ms); without it 14.4 ms off, 10.5 ms On, 8.2 ms Lowest, at the same frame rate with On.
- **A frame counter.** Display tab: Off, Basic (the frame rate, small, in a corner) or Detailed (also the frame time, the 1% and 0.1% lows of the last 10 seconds and a graph of the last frames, yellow and red for long frames). Pick the corner; in the top right it moves under the status effect icons. **Dim for OLED** makes it see-through and moves it a pixel every two minutes so it can't burn in. It stays the same size at any GUI scale, and F3 and F1 hide it.
- **The display settings have two tabs**, Anti-aliasing and Display, so everything fits on screen at 1440p with the automatic GUI scale.
- Field Guide (Performance and Shaders): GPU pacing, the frame counter and Max Framerate's input delay.
- Create Galore Bridge 1.112.0.

### Fixed
- **Max Framerate added input delay.** The game's own limiter waited after each frame, so the input read for the next frame had already aged by that wait. The cap now waits at the start of the frame, before the game reads the mouse, on any graphics card, as Reflex's own cap does: at a 60 fps cap on an RTX 4080 with Perfect Presentation, 8.8 ms from input to the card finishing the frame (Reflex's cap 8.9 ms), where the game's limiter took 29 ms.

## 0.5.7

### Added
- **Groundwork for possible future shaders.** Some behind-the-scenes improvements to how the Bridge works with shader packs. Nothing changes in game with the shader packs the pack ships with.
- Create Galore Bridge 1.111.0.

## 0.5.6

### Fixed
- **Taking off the Charm of Shrinking could leave a player small.** A player on a server took the charm off in the wear screen and stayed half size. Artifacts puts a wearable's effects (size, speed, health, attack and so on) on the player and takes them off only when the accessory mods tell it the item left its slot; when that news goes missing, the effect stays for good, even through a restart. The pack now checks every player once a second and at login, and takes off any Artifacts effect whose item they no longer wear anywhere (accessory slots, armor or hands), and the server log says when it does, so the missing step can be traced. A player who is stuck small now goes back to full size as soon as they join. Checked on a test server: an effect left behind with nothing worn was gone within a second, and the charm, Power Glove, Feral Claws, Bunny Hoppers, Crystal Heart and Novelty Drinking Hat kept all their effects while worn, in the wear screen's Curios slots and when put on with a right-click. Every normal way of taking the charm off in the wear screen (drag, shift-click, number keys, Q, after a relog, after a restart, hidden or shown) already worked there, also as seen by a second player.

### Added
- Create Galore Bridge 1.110.0.

## 0.5.5

### Fixed
- **Ask the Book's starter brass mixer never filled its output chest.** A player built the book's "Starter brass mixer, chest to chest": the brass out chest sat beside the Blaze Burner, one block down from the basin's side, and stayed empty while the brass piled up in the basin. A basin only pushes its results into the spot one block down beside it when that spot takes items the way a belt does (a depot, belt or chute, or a funnel facing up and set to insert, on top of a chest) and the block beside the basin itself is open; a chest, barrel or hopper there gets nothing. The book now works out where every basin and millstone in its builds sends its results, by Create's own rule, and won't show a build whose output can't work: a chest a basin can't reach, a funnel set to pull instead of insert, a solid block closing the side, or a millstone next to chests with no hopper, chute or funnel pulling from it (a millstone never pushes). It also tells a player whose own build has the problem what to change and how many finished items are waiting in the machine. Checked on a test server with the same layout: the brass stayed in the basin; with the chest one block lower and a funnel on it (placed while sneaking) the brass went into the chest, and with a depot in that spot onto the depot.
- **Mixers too slow to work.** A Mechanical Mixer needs at least 30 RPM and stands still below that (a test mixer at 16 RPM never started; at 64 RPM it made brass). The book now sees the speed each machine in a model gets and won't show a mixer driven straight off a water wheel (8 RPM) without gearing it up; with a motor it says to set the motor faster.
- Field Guide (Processing): the basin output page now says exactly which blocks take a basin's results and where they go, and that a chest needs a funnel on top.

### Added
- Create Galore Bridge 1.109.0.

## 0.5.4

### Fixed
- **Ask the Book's balloons crawled.** Asked for a balloon that can fly anywhere, hang and haul, it geared its propellers only to 64 RPM, gave it an envelope more than twice as big as its load needed, flew it at 1.2 blocks a second and said it couldn't make a faster one. Every envelope block drags, so a too-big envelope costs speed, and propellers push only up to their airflow, so slow ones never get going. The book's checks now say how much push an airship needs to cruise at a useful 8 blocks a second, how many geared-up Wooden Propellers or Propeller Bearing fans give it, and when the envelope is bigger than the load needs, and the book keeps redesigning until it gets there.
- **Airships that tip nose up at speed.** Propellers mounted below the envelope push the bottom on while the air holds the top back, so a balloon with low propellers flew pitched about 30° nose up. The check now works out that tilt and says to mount the propellers level with the middle of the envelope.
- **Sails on a Propeller Bearing counted as wings** in Ask the Book's checks, so a fan of sails was judged as if it lifted the ship and made it slide sideways. They now count only as the bearing's propeller.
- **Better-looking airships, and a real base when asked.** Ask the Book now builds a rounded envelope wider and longer than the gondola, hangs the gondola under it on rigging, puts the engines in enclosed pods level with the envelope's middle with the fans at their back ends (never propellers on bare shafts), and sets the seat, throttle and steering levers together at a helm. Asked for something that hauls or to live from, it gives the gondola a bed, a place to cook, a crafting table and a wall of storage rather than two chests (a container weighs the same full or empty).
- Field Guide (Propellers): a new page on big fans: a Propeller Bearing with 13 sails at 128 RPM pushes more than four Wooden Propellers at 256 RPM, and two Portable Engines on one shaft turn one. Field Guide (Balloons and Lift): new pages on speed and drag, and a worked example of a sky base that flies (tested: about 9 blocks a second, up to about y 210).
- Create Galore Bridge 1.108.0.

## 0.5.3

### Added
- **The game now writes down what it was stuck on when it hangs.** A player's game stopped responding for good while entering the Nether, and the log just stopped, with nothing that named the cause (the server was fine). When the game stops drawing for 10 s, the Create Galore Bridge now writes what every part of the game is doing to `logs/create-galore-client-freeze.log` in the instance folder, again at 20, 40 and 80 s, and notes when the game moves again. It also names any two parts of the game that are waiting on each other. It writes only while the game is hung and costs nothing otherwise. Checked on a test client with a staged 25 s hang: the file names the hang and the code it was stuck in. If the game hangs, send that file.
- Create Galore Bridge 1.107.0.

## 0.5.2

### Added
- **NVIDIA Reflex (experimental).** The DLAA... screen has a new setting, NVIDIA Reflex: Off, On or On + Boost. With it on, the NVIDIA driver starts each frame as late as it can while keeping the graphics card busy, and the game reads the mouse again just before it draws, to shorten the time from moving the mouse to seeing it. Boost also keeps the card's clocks up, for a little less delay where the processor holds the frame rate back. With a Max Framerate set, Reflex keeps that cap instead of the game's own limiter, and that is where it helps most, so give it a cap the card can hold. Reflex has no OpenGL version, so it runs on Perfect Presentation's DirectX device: picking it turns Perfect Presentation on, a notice says to restart the game, and one restart is enough (the screen also turns off NeoForge's early loading screen, which Perfect Presentation needs; before, turning it on took two restarts). Beside the setting the screen says what Reflex is doing: running with the driver confirming low latency mode, waiting for the restart, or why it can't run (it needs Windows and an NVIDIA card, GTX 900 or newer). Turning Perfect Presentation off turns Reflex off with it, and if the game ever closes while Reflex starts, Reflex stays off until Try again on the same screen. Measured on an RTX 4080 at 1440p with DLAA (from the game reading input to the graphics card finishing the frame): at a 60 fps cap 8.7 ms with Reflex against 29 ms with the game's own limiter; uncapped 1.3 to 2.3 ms less, all from the later mouse read (the driver can't see the OpenGL rendering, so its own wait only paces a capped frame rate). Perfect Presentation alone already lowers it (14.3 ms instead of 18.8 at the same spot). In play the camera feels clearly more direct with it on. Also checked in a test game without an NVIDIA card: the setting saves and loads, picking On switches Perfect Presentation on, and Reflex says why it can't run instead of starting.
- Field Guide (Performance and Shaders): a page on NVIDIA Reflex; Perfect Presentation now takes one restart.
- Create Galore Bridge 1.106.0.

## 0.5.1

### Fixed
- **DLSS and FSR settings only worked with Photon.** The DLAA... screen, its status line and the render resolution assumed the shader pack was Photon v1.3a + DLAA. They now work with any shader pack made for DLAA (one that carries `shaders/create_galore_dlss.properties`): the screen and its messages speak of "the shader pack" instead of Photon, the status line says when the pack in use isn't made for DLAA, changing a setting reloads any such pack, and the render resolution sets that pack's own upscaling options (Photon's are still TAAU and TAAU Render Scale). This readies the Bridge for a shader pack of the pack's own. Checked in a test game with Photon v1.3a + DLAA and with a second pack made for DLAA: picking Performance turned on Photon's TAAU at 50%, picking Quality turned on the other pack's upscaling at 67%, and the screen read both back. The comment at the top of `config/create_galore_bridge-display.properties` no longer calls DLAA experimental, as the settings screen hasn't since 0.5.0.

### Added
- Create Galore Bridge 1.104.0.

## 0.5.0

**DLSS and FSR for Photon are ready, so the pack moves to 0.5.** Pick the shader pack **Photon v1.3a + DLAA** (the pack makes it from Photon + Clrwl at startup) and open the **DLAA...** button beside the shader list. NVIDIA DLSS (DLAA at full resolution, or Quality, Balanced, Performance, Ultra Performance or a custom 25 to 100% render resolution, presets K, L and M) or AMD FSR 3.1 takes over from Photon's own anti-aliasing. Everything that moves by itself hands it motion vectors (waving plants and leaves, ships, Create's machines and contraptions, mobs, dropped items and the item in your hand), so moving things stay sharp instead of smearing, and leaves, fences and distant mobs stop shimmering. It came together over 0.4.80 to 0.4.84 and has since been played on an RTX 4080 desktop and an RTX 3070 laptop; FSR 3.1 has only been tried on NVIDIA cards so far. The settings screen, the README and the Field Guide no longer call it experimental. This release fixes the two problems that play turned up.

### Fixed
- **Create's shafts and cogwheels vanishing at some angles below full render resolution.** With DLSS, FSR or Photon's own upscaling at less than 100%, machines in plain view could disappear depending on where you looked. Colorwheel (which draws Create's machines under shaders) skips a machine that a depth check says nearer blocks hide, and that check read the depth picture as if it covered the whole screen, while Photon draws the smaller frame into one corner of it; so each machine was checked against whatever showed further up and to the right, often a nearer block or tree. The check now reads the corner Photon draws into. Checked in a test scene, a row of shafts and cogwheels under a stone overhang just ahead: at 50% render resolution the upper row (five shafts and two cogwheels) was gone; with the fix every one of them shows at 50% and 33%, as at full resolution.
- **The item in your hand flickering while you stand on a sailing boat (with a shader pack).** Sable gives each ship a daylight level and lights the held item and everything aboard by it. It measured that level at the middle of the ship, which on many boats sits at the waterline, where the top block of water is one step darker than open sky, so as the boat bobbed the level flipped back and forth and the item in your hand dimmed and brightened. The level now also counts the daylight just over the ship and only follows a one- or two-step change once it has held for a second; sailing into a cave or diving still darkens it at once. Checked on a test boat heaving 0.8 blocks: the level flipped 6 times in 420 frames before and stayed at full daylight after.

### Added
- Create Galore Bridge 1.103.0.

## 0.4.88

### Fixed
- **Ask the Book gave up on early propeller planes.** Asked for an early plane, it worked out that a Portable Engine's 32 RPM gives Wooden Propellers too little airflow (2.4 blocks a second) and said a propeller plane couldn't be built yet. It can: geared up to 256 RPM the same propellers blow 25.6 blocks a second. The book's checks now say how to get there (three cog steps up from 32 RPM, one engine turning two propellers) and how much sail wing a plane wants for its weight, and the book keeps redesigning until a plane flies instead of settling for less.
- **Better-looking planes from Ask the Book.** It now designs planes that read as aircraft: a body narrowing to a tail with a flat stabiliser and an upright fin, long slim wings (or stacked biplane wings on struts), the engine in the nose or on the wings, landing gear, and a cockpit with the seat and every lever grouped in reach like a dashboard, never scattered over the wings. Wings and tail are Create sails, a quarter of the weight of Wing blocks.
- **Propellers turning against each other.** Through a gearbox, a propeller beside the input turns the other way from one straight through it, so half of a plane's propellers can push backwards. Ask the Book's models worked out those turns wrong and now get them right, and its check names the propellers that push against the others and says to reverse them with a wrench.
- **Planes that rolled over and spiraled down.** A plane with no Gyroscope has nothing holding its wings level, and one that passed the book's check rolled into a spiral on a test flight. The check now asks for a Gyroscope, which a Portable Engine's own 32 RPM can turn for a small plane.
- **Fences on ships weighed as much as full blocks.** A fence placed by its item (which can join diagonally) weighed 1 on a ship instead of a fence's 0.25, so fence-railed decks and plane bodies were four times too heavy there. It now weighs what a fence does.
- Field Guide (Propellers): new pages on spinning propellers fast enough to fly, gearing up, propellers turning against each other through gearboxes, sail wings, and a worked example of a biplane that flies (tested: takes off at about 15 blocks a second, cruises near 16). Field Guide (Propulsion): Keeping it level now says a Portable Engine's speed holds a small plane.
- Create Galore Bridge 1.102.0.

## 0.4.87

### Fixed
- **Sea showing inside a ship when you stand in a cabin or hold.** Looking out of a cabin through a doorway, the sea's surface could show on the deck or the floor of the next room, only from some angles, with or without shader packs. 0.4.63 fixed this for a player standing outside the hull; from inside, the pack still left it to Sable, whose check gives up where a line of sight leaves the hull through a doorway (doors and walls well above the waterline aren't part of the shape it checks) and comes back in. The pack's check now covers a player inside the hull too. A player inside a submerged submarine keeps Sable's check, since Create Deep Seas' underwater fog in there depends on it.
- **Rain splashing on hidden water above a ship's deck.** On a deck that sits below the waterline (a laden boat), rain splashed on the sea's surface the hull keeps out, a little above the deck, so the drops showed where the hidden water was even from angles where the water itself didn't. Elsewhere on ships the splashes could float up to a block over the deck or sink into a roof. Rain now splashes on the ship's own deck and roof, unless the world has something over the ship there or open sea really covers it.

### Added
- Create Galore Bridge 1.101.0.

## 0.4.86

### Fixed
- **Ask the Book now sees what is in barrels and chests aboard ships.** The book counts the storage a player has opened within 50 blocks as theirs, but storage on an assembled ship (or any other Sable vehicle) never counted: the ship keeps its blocks in a space of its own far out in the world, and the book measured the 50 blocks to there. It now measures to where the ship is right now, so a barrel on deck counts while the ship sails or turns, and the book says it's aboard a ship and in which direction. Storage opened before the ship was assembled stays counted once it's aboard, and again when the ship is taken apart. Checked on a test server: a barrel of diamonds opened on a platform, then assembled into a ship, and a barrel of emeralds opened on the ship both showed up, and kept showing up after the ship was moved 30 blocks and turned; the old version found neither once they were aboard. Barrels that went aboard before this update need opening once more.
- Create Galore Bridge 1.100.0.

## 0.4.85

### Fixed
- **Another exploring freeze: lava hardening along a seam.** Deep underground, world generation leaves water and lava side by side. When water flows onto such a seam, the first lava block turns to stone or obsidian, that wakes the next lava block along the seam, and so on, all in the same moment. A long seam carried this past the edge of the loaded world into chunks that were still being generated, and the server waited for each of them (a 3.9 s freeze while exploring new land). Lava next to a chunk that isn't loaded yet now waits for its next tick (a second and a half) and hardens then, the way it would have, and the seam carries on once that chunk is ready. Checked on a test server: a 192-block lava seam running out of the loaded area made the server load 7 chunks on the spot before; now it loads none, stops at the edge, and finishes hardening by itself once those chunks load.
- Create Galore Bridge 1.99.0.

## 0.4.84

### Fixed
- **Crash when changing the DLSS preset or render resolution with Perfect Presentation on.** A player switched the preset from K to L and the render resolution at the same moment, and the game closed: NVIDIA's DirectX driver crashed while DLSS's textures from the old size were freed. With Perfect Presentation on, DLSS shared Perfect Presentation's DirectX device, and every earlier test of a new render size had run with Perfect Presentation off. DLSS now always runs on a DirectX device of its own, lets go of its textures before they are freed, and waits for the graphics card to finish with them. Should the game still close while DLSS restarts, DLSS stays off until **Try again** on the settings screen, as it already did for a crash while starting. The crash didn't happen every time, so a crash log is welcome if it ever comes back.

### Added
- **Dropdowns on the DLAA settings screen.** Anti-aliasing, DLSS preset and Render resolution each open a list of every option, so one click picks any of them (they used to step through the options one click at a time). Hovering an option says what it does.
- Field Guide (Performance): presets L and M also keep Photon's underwater light shafts and the specks in the water clean, where K and FSR smear them a little.
- Create Galore Bridge 1.98.0.

## 0.4.83

### Added
- **Find on this PC** on the DLAA settings screen. DLSS needs `nvngx_dlss.dll`, which isn't part of the pack. The NVIDIA app keeps the DLSS versions it downloads (for DLSS Override or a game's update) in `C:\ProgramData\NVIDIA\NGX\models\dlss`, and this button copies the newest one from there into the pack's DLSS folder, so NVIDIA removing or updating theirs later changes nothing. It looks only in that folder, and only when pressed. If there's none, it says so, and **Get from NVIDIA** and **Open DLSS folder** work as before. A DLL the game is already using is swapped for the newer one at the next start. Closing the screen after it found one reloads the shaders, so DLSS starts without a restart.
- Create Galore Bridge 1.97.0.

## 0.4.82

### Added
- **Upscaling for Photon v1.3a + DLAA (experimental, optional, not widely tested yet).** The DLAA settings screen has a new **Render resolution** choice: Native (100%), Quality (67%), Balanced (58%), Performance (50%), Ultra Performance (33%), or Custom, with a slider from 25% to 100% of the window's width and height. Below native, Photon renders the scene at that size and NVIDIA DLSS or AMD FSR 3.1 make the window-sized picture from it, for more frames. Native is DLAA as before. With the anti-aliasing set to Off, Photon's own upscaler (TAAU) does it.
- On a test PC with an RTX 4080 Super at 2560x1440:
  - **DLSS at Quality** looked the same as full resolution and ran about as fast as Photon's own TAA at full resolution (5.28 against 5.21 ms a frame in a forest view), 15 to 20% faster than DLAA.
  - **DLSS at Performance** looked like a slightly softer 1440p, 25 to 31% faster than DLAA. Reflections and shadows under moving things take a moment longer to settle.
  - **FSR 3.1** holds up at Quality, with only glass and fine particles a little unsteady. Below that it stays smooth but never quite resolves (far leaves crawl, particles trail), so cards without DLSS do best at Quality.
  - **Photon's own upscaler** is soft and smeary at these sizes.
- **DLSS presets for upscaling.** K stays the default at every render resolution. L (made for Ultra Performance) and M (made for Performance) are worth trying from Balanced down; at Performance, L was the sharpest of the three. L and M are made for RTX 40 and 50 cards: RTX 20 and 30 cards lack FP8, so they cost more there, and the settings screen says to stay on K if the frame rate drops.
- Create Galore Bridge 1.96.0.

### Fixed
- The DLAA copy of Photon no longer logs "#endif without #if" whenever Photon's upscaler is on (a stray line at the end of one of Photon's files).

## 0.4.81

### Fixed
- **Aeronautics levitite keeps its look with Photon v1.3a + DLAA.** The DLAA copy of Photon gives its programs one more vertex input (where a mob or block entity was last frame, for its motion vectors), and IrisVeil, which builds the shader pack version of levitite's own crystal shader, refuses any input it doesn't know ("Unsupported Levitite shaderpack vertex input"). So with that pack picked, levitite was drawn without its shader pack version. Levitite and the other Veil-drawn blocks now get that input as "not known", so their motion vectors are the camera's alone. Checked on a test client: all three levitite programs (block, translucent and shadow) build again under the DLAA pack. Photon and the other shader packs were never affected.
- Create Galore Bridge 1.95.1.

## 0.4.80

### Added
- **DLAA for Photon (experimental, optional, not widely tested yet).** At launch the pack now makes a second copy of Photon, **Photon v1.3a + DLAA** (built from Photon + Clrwl, so contraptions stay shaded right). Pick it under Shader Packs and Photon's own anti-aliasing (TAA) is replaced by NVIDIA DLAA (DLSS at full resolution) or AMD FSR 3.1 at full resolution: a much sharper picture with far less shimmer and smearing on leaves, fences, water and anything that moves, including mobs, the held item, Create contraptions, trains and ships. It doesn't upscale, so the frame rate stays about the same (it costs about 1.2 ms a frame on an RTX 4080 at 1440p). On a test PC with an RTX 4080 Super, DLAA cut the frame-to-frame shimmer 7 to 15 times against Photon's TAA. Only Photon is supported; the other shader packs are unchanged.
- **Display settings screen.** The **DLAA...** button at the top of the shader pack menu (also Mods, Create Galore Bridge, Config) picks the anti-aliasing (Auto: NVIDIA DLAA on an RTX card, else FSR 3.1; NVIDIA DLAA; AMD FSR 3.1 native; Off) and the DLSS preset (Default, which is K, or K, J, L, M, or any other letter: one DLSS has no preset for runs as default), shows what runs right now and why DLAA is off when it is, and also turns Perfect Presentation and the 10-bit window on and off. Changing the anti-aliasing or preset reloads the shaders.
- **Bring your own DLSS.** DLSS needs `nvngx_dlss.dll`, which isn't part of the pack. The settings screen links NVIDIA's own copy (Get it from NVIDIA), opens the folder it goes in (Open DLSS folder), and shows the version it found next to the one this was tested with (310.9.16). FSR 3.1 needs nothing and runs on any graphics card with OpenGL 4.5.
- When DLAA can't run (no NVIDIA RTX card for DLSS, no `nvngx_dlss.dll`, a Photon option it doesn't cover such as Photon's own upscaler), a notice says why once and Photon keeps its own anti-aliasing. If the game closes while DLSS or FSR is starting, that one stays off from the next launch until you press Try again on the settings screen. The log says which graphics card, engine and preset DLAA uses, and why it is off, on lines starting with `DLAA:`.
- Create Galore Bridge 1.95.0.

## 0.4.79

### Fixed
- **Farm animals no longer starve beside full troughs.** A player's tamed animals kept going hungry, unhappy and sick in a farm with wheat in troughs everywhere, in the barn and out in the field. Animal Husbandry counts an animal's days on the world clock, but the animal only runs while its chunk is simulated: a farm left behind (a trip, another dimension, the far end of a big base) stood still, and the moment it ran again every animal counted all the missed days at once, unfed for each, losing 10 happiness a day and rolling for sickness from starving, before it could take a step to the trough beside it. Now an animal coming back eats one meal for each missed day except today from the troughs it can reach (nearest first, two for a Glutton), then walks over for today's. When its troughs run out partway, the days it went without still count.
- **Hungry animals find the trough they can reach.** The trough search took the first trough in a square around the animal, not the nearest, and only managed paths 16 blocks long, so a trough 17 blocks off was never reached and the animal kept searching every other tick. It now walks to the nearest trough with its food it can get to within 20 blocks (4 up or down, paths up to 24 blocks), leaves a trough it can't reach for 30 s while it tries the next, and gives up a walk that takes over 30 s, so a crowd at one trough sends it to another.
- **The Farm Magnifying Glass says when no trough in reach has an animal's food**, and what it eats (wheat for cows, sheep and goats, carrots or potatoes for pigs, seeds for chickens).
- Checked on a test server with a barn and a fenced field, 30 tamed animals and 21 troughs, left alone for three 4-day trips: before, every animal ended sick at happiness 0 with the troughs still mostly full; now cows, sheep, goats and pigs came back each time fed, at happiness 77 to 100, and the troughs went down by what they ate. Cows 17 and 19 blocks from a lone trough never ate before and now walk to it.
- The Field Guide's animal page says how troughs work.
- Create Galore Bridge 1.94.0.

## 0.4.78

### Fixed
- **Ask the Book no longer stops answering on a page.** A player asked a follow-up on a page and the book only said it could not answer. The API refused the question because a piece of the book's earlier reasoning on that page no longer matched the page. Now the API leaves out reasoning that no longer matches and answers anyway, the book asks once more without its earlier reasoning if the API still refuses, and the server log names what no longer matched. A tool's answer can also no longer change the record of the call that asked for it. Checked on a test server against a stand-in API: a first question and a follow-up on the same page, a page whose reasoning was left out, and a refused page that answered on the second try.
- Create Galore Bridge 1.93.0.

## 0.4.77

### Added
- **Ask the Book knows every creature in the world.** It can now look up any creature from any mod: what it is called and which mod adds it, whether it flies, swims, is hostile or a boss, the main colours of its skin, its health, attack and size, the biomes it spawns in and what it drops, and which creatures are around you right now (even one that just flew off screen). Ask about something by how it looks ("a big green dragon that breathes fire") and it finds what fits, and it no longer tells you a creature you saw doesn't exist.
- **The Field Guide describes the Naga.** The Mowzie's Mobs page now says what the Naga is (a big green winged sea serpent that looks like a dragon), where and when it flies, how it fights, how to bring it down and what it drops, and that the Twilight Forest's Naga is another creature.

### Fixed
- **Ask the Book no longer denies the Naga.** A player asked how to kill the big green fire breathing dragons flying around and was told they must mean the Ender Dragon or dragonflies. They were Mowzie's Mobs Nagas, which the book only knew by name. Checked on a test server with Nagas flying above a player: looking around finds them 26 blocks off and 5 up, "naga" gives both Nagas (Mowzie's flying one with 30 health and its Naga Fang, and the Twilight Forest boss), and "big green flying" lists the Naga among the large green flyers.
- Create Galore Bridge 1.92.0.

## 0.4.76

### Fixed
- **Updating a server from start-server no longer crashes right after the update.** When the Server Setup app updated a server from the update question at start, it rewrote the update check's own file (create-galore-updater.jar) while that check was still running. The update itself finished, but the check then failed with "NoClassDefFoundError: FieldGuideKey" instead of starting the server, and only started it on the next try. The app now leaves the running file alone and puts the new one next to it, which start-server swaps in the next time, and the check loads all of itself before updating, so a changed file under it can't break it either. Reproduced on a test machine by rewriting the check's file while it ran: the same error before the fix, the server starting after it. Nothing on an updated server was harmed by the crash: starting again was enough.

## 0.4.75

### Fixed
- **Joining a single player world no longer crashes with "Ticking player".** Cold Sweat sets up its list of temperature effects again on your side every time you join a world, by emptying it and filling it back up. In single player the world runs in the same game and reads that same list, so for a moment it found none of its temperature effects registered, and if it saved or sent your temperature in that moment (Cold Sweat: Altitude does on your first tick), the game crashed. Temperature effects loaded from the save in that moment could also be lost. The world already sets the list up when it starts, so in single player your side now leaves it alone; joining a server works as before. A dedicated server was never affected, since the game and the server there are separate programs. Reproduced on a test client by holding that moment open: before the fix it crashed every time with the same error a player saw, after it the world loaded and played normally.
- Create Galore Bridge 1.91.0.

## 0.4.74

### Fixed
- **Deep Seas' Pixel light style works.** The Vortex Engine's Pixel light style (`/vortex style light pixel`) never drew its own light: its shader names a variable `packed`, a word GLSL keeps for itself, so NVIDIA and Mesa drivers refused it on every start (the log showed "Couldn't load the Vortex pixel light shader") and the style quietly fell back to the soft Flood light. The pack now loads a copy of that shader with the variable renamed. Checked on the Mesa test rig: the error is gone, and the Vortex profiler now counts the test room's Sonar light in the pixel pass (0 before, 1 after). The default Flood style, the other styles, and play with a shader pack (where the Vortex lights switch themselves off) are unchanged.
- Create Galore Bridge 1.90.0.

## 0.4.73

### Fixed
- **The Field Guide's furnace numbers are right.** The Temperature entry said a lit furnace warms you about 20 °F in the open but only about 7 °F inside a room, so a summer kitchen was best indoors. Walls and a roof don't change it: measured with a player on a test server at a Mid Winter midnight, a furnace 2 blocks away added about 23 °F both on an open beach and inside a sealed stone room, and a campfire about 12 °F in both. The page now says so, and that at a Mid Summer noon a furnace 2 blocks away takes a temperate beach from 79 °F to about 102 °F, past the 100 °F where heat hurts. Getting used to the climate moved to a page of its own. The book's notes for Ask the Book say the same.

## 0.4.72

### Added
- **Ask the Book designs planes that fly.** Its vehicle check now understands wings and Create sails: they lift the way they face, more the faster the ship goes, so a winged draft gets its take-off speed, ceiling and drag from its wings. A short flight of the draft at full power and at the power that holds its height shows whether it stays level, and a failing draft gets a fix in numbers: how many blocks to move its wings toward the nose or tail, or how fast an Aeroworks Gyroscope has to turn to hold it level. Upright wings that push sideways and lift off the centre line are flagged too. The flights were checked against real ships on a test server (falling rafts within 1%, climb and speed within a few %), and on the test rig "earliest balanced create plane I can make" ends in a model that passes the checks and flies.
- The Field Guide's Thrusters and Engines entry has two new pages, Flying on wings and Keeping it level, and says the Solid Fuel Thruster is only on or off and needs about 10 clear blocks behind its flame.
- Create Galore Bridge 1.89.0.

### Fixed
- Ask the Book no longer answers "The book turned a few pages but found nothing to say" after a long design session. It is told when its last rounds of tools are coming, and if it still ends with nothing to say it is asked once more to answer with what it has, including what it could not build.

## 0.4.71

### Fixed
- **The Farm Magnifying Glass panel no longer stays floating after the animal dies.** The panel rides the animal for 5 seconds, and it was only taken down by the animal itself. If the animal died or was removed in those 5 seconds, the panel was left in the air where it had stood, for good: it is saved with the world. Now every panel takes itself down after 5 seconds, or as soon as its animal is dead or gone. Panels already left floating in a world disappear when their chunk loads. Checked on a test server with a real client: a cow killed right after inspecting left its panel behind before, and now the panel goes with it; a panel left from before the fix was gone after a restart.
- **The glass tells the truth about a sick cow's milk.** A sick cow gives no milk, but the glass still showed her milk as ready (1 / 1). It now says "none while sick", and a bull shows no milk line at all. A sick animal's status also says which day of sickness it is on, that Animal Medicine cures it, and when it has started losing health (after 4 sick days).
- Create Galore Bridge 1.88.0.

## 0.4.70

### Fixed
- **Fire on ships keeps flickering.** A campfire, fire, lava or any other animated block on a ship or other moving build froze on one frame, and only moved while the crosshair was on it or a campfire on land was in view at the same time. Sodium saves work by only animating textures it has seen drawn this frame. It sees the textures of land every frame, but ships are drawn through a different path, so it saw a ship's textures once, when the ship was built, and never again. Ships now tell it about their animated textures every frame they're drawn. Checked on a test server with a campfire on a ship and none on land: before the fix the flame stood still, after it the flame kept moving.
- Create Galore Bridge 1.87.0.

## 0.4.67

### Fixed
- **Campfires are gentler.** A lit campfire now warms you by up to 15 °F (30 °F at most from any number of them), down from 25 °F and 50 °F, so it's a cozy spot to get through a cold night rather than nearly as hot as a furnace. Furnaces, smokers, blast furnaces, fire and lava are unchanged. Checked on a test server on a temperate beach at a Mid Winter midnight: 38 °F bare, 50 °F two blocks from one campfire (58 °F before), 46 °F four blocks away, so one campfire still keeps you comfortable there; at a Mid Summer noon in the open, 78 °F becomes 90 °F next to one campfire and 101 °F next to a furnace. The Field Guide's Temperature entry has a Campfires page with these numbers.

## 0.4.66

### Added
- **Ask the Book designs builds that move.** Create builds can move, and the book now suggests a moving part where moving is its job: windmill sails, a door or drawbridge on a bearing, a turntable, a wall a piston slides aside, a portcullis or lift on a rope pulley, a gantry carrying a drill or harvester. A cottage still stands still. It names the block that moves the part, what drives it and how fast, and where the Super Glue goes.
- **Moving parts move on the book's 3D models.** The part turns or slides on the model, with its glue areas drawn as green boxes and its rope drawn down from a pulley. A Move / Stop moving button sits beside Save as schematic. Saving a moving build as a schematic always saves it standing at its start, whatever point of its motion the model is showing.
- **The book works out each moving part the way Create does.** It finds what comes along (glue, chassis, blocks that hang on others, a piston's push line) and checks the part's speed and its stress. A turning part must have its whole circle clear; a part that only turns a quarter is tried both ways round. A sliding part stops at the first block in its path, and drills and saws dig theirs. A windmill needs 8 Windcatchers and reports the su it gives (Winds & Weather's 8192 su ceiling included). The book also explains how each mover is started and reversed.
- **New Contraptions pages in the Field Guide:** Builds that move, What comes along, Speed and room, Starting and steering.

### Fixed
- The book no longer counts a Mechanical Bearing as a power source when it checks a build's shafts.
- Create Galore Bridge 1.85.0.

## 0.4.65

### Fixed
- **Bubbles no longer pile up under ships.** Bubbles live as long as they are in water, and the sea under a ship's hull still counted as water, so your breath bubbles rose against the hull and stayed there, with white pop bits around them. A bubble that reaches a ship's hull, or rises into the dry air of a ship's hold, now pops there the way it does under any other block, with the usual pop and sound. Bubbles everywhere else rise and pop as before. Checked on a test client under a floating boat: before, about 50 bubbles at a time sat against the hull after a burst of bubbles; now each one pops as it arrives and none stay.
- Create Galore Bridge 1.84.0.

## 0.4.64

### Fixed
- **The line out holds still while you move.** With a rod cast and the reel left alone, the line out still went up and down as you looked round, strafed or stepped toward the rig, and grew as a lure dived. It showed the straight distance from the rod tip to the rig, and the tip swings about in front of you every time you turn your head. It now shows the line off the reel: what you cast, less what you wound back. Turning, strafing, jumping or walking toward the rig no longer changes it, and looking round no longer drags the rig toward you. Only winding, a lift of the rod or a fish taking line changes it. Checked in game: 21.0 m through looking round, strafing, stepping in and jumping; a crankbait trolled 110 m behind a boat held 25.2 m.
- Create Galore Fishing 0.3.17.

## 0.4.63

### Fixed
- **No more sea showing on a ship's deck from some angles.** The sea under a ship is hidden where it reaches into the hull, but the hidden shape leaves out railings, fences and other parts well above the water, so from spots where you looked over a railing or through a gap in it (into the motor launch's aft cockpit from the stern, along its bow deck from the bow) your line of sight left the shape and came back in, and the sea's surface drew across the dry deck in wedges, or over the whole floor. It was never real water and never got you wet. The sea is now hidden by where your line of sight meets the water: when that point is inside the hull, the water there is hidden, whatever the line of sight passed on the way. Checked on a test client with and without Complementary, from the stern and bow spots that showed it before, from inside the cabin, from around and under the boat: no water on the decks, and the sea around the boat looks as before.
- Create Galore Bridge 1.83.0.

## 0.4.62

### Added
- **Fences join diagonally** ([Diagonal Fences](https://modrinth.com/mod/diagonal-fences) by Fuzs, with Puzzles Lib). A fence you place also joins a fence one block away across a corner, as long as the corner is clear and neither post already joins straight that way. Wood fences join wood fences of any kind, and stone and metal fences join each other. It works for the vanilla fences and those from Twilight Forest, The Aether, Alex's Caves, Cataclysm, Garnished, Hybrid Aquatic, My Nether's Delight and Alloyed's steel mesh fence; Better End's, Create Deco's mesh, Supplementaries' wicker, rope and copycat fences stay straight. Sneak and right-click a fence with an empty hand to turn its corner joins off, or back on. Fences already standing in your world, in villages and in other found buildings start without corner joins, and the same click gives them. A fence still drops as the same fence item. Checked on a test server and client: corner joins are kept on a Create cart contraption and a Sable ship, and look right with Sodium and with Complementary shaders. The Field Guide's Furniture and Decor page says so.
- Ask the Book's models join fences diagonally too, like fences placed by hand, and a pinned or traced schematic accepts a placed fence whether or not it joins diagonally (the fence item now places a twin block of the fence, which used to count as the wrong block).
- Create Galore Bridge 1.82.0.

## 0.4.61

### Fixed
- **Smoother frame rate around dropped items.** Subtle Effects gave every item lying on the ground a sparkle, even cobblestone, dirt and seeds, and spawned a new sparkle for it every tick. Each sparkle is a little physics particle that also checks for nearby ships, so a pile of drops by a farm or a mining spot meant thousands of them: in a client profile from a 9950X3D they took about 6 ms of every client tick (a hitch 20 times a second) and around 15% of the render thread, at 120 to 150 FPS without shaders. Items now sparkle only when they are uncommon or rarer (golden apples, enchanted gear, music discs and the like), the ones worth noticing on the ground. Checked on a test client with 100 cobblestone drops: 766 sparkles before, none after, and the particle tick went from 0.66 ms to 0.01 ms; 100 golden apples still sparkle.

## 0.4.57

### Fixed
- **Polluted patches on the sea sit flush with the water around them.** Where smog or acid rain turns a patch of sea yellow, the game drew that patch as a sunken square with see-through gaps along its edges, with and without shader packs: the clean water next to it counted as empty, so both sank their surface toward the edge. Polluted and clean water now share one smooth surface, and the patch shows only as a yellow tint on the water. Checked in a client with Complementary Reimagined and without shaders, next to single polluted blocks and 3x3 patches.
- Create Galore Bridge 1.81.0.

## 0.4.56

### Fixed
- **No more crash when the game loses its block texture sheet while playing with shaders.** Every block is drawn from one big texture sheet. Once, in the middle of play, that sheet dropped out of the game's texture list. The next frame loaded a purple and black placeholder under its name, and with shaders on, Iris crashed on the placeholder while drawing the shadows of a Sable ship. The sheet, and the game's other model texture sheets, now can't be removed or replaced while the game runs. If one goes missing anyway, it's put back on the next frame instead of the placeholder. Mods that add textures from a background thread (Iron's Lib does this as soon as you join a world) now have that moved to the render thread, because the texture list isn't safe to change from two threads at once. Each of these cases writes a warning with the responsible mod to the log, in case it happens again. Checked on a test server with Complementary: forcing the sheet out mid-game crashed the client with the same error as before the fix, and after the fix the game kept running with its blocks drawn normally.
- Create Galore Bridge 1.80.0.

## 0.4.55

### Fixed
- **The sea-exploring freeze fix now covers chunk edges fully.** Since 0.4.52, water at the edge of the loaded world only flows once the chunks around it are loaded. That check looked 2 blocks out, but one flow reaches further: the water lands a block away, wakes the blocks around it, and woken water looks at its own neighbours. Water two or three blocks from a chunk edge could still make the server wait for an unfinished chunk (a 2.3 s freeze while sailing). The check now looks 4 blocks out. Checked on a test server over 1,200 blocks of new coast and sea on 4 seeds: no waits for unloaded chunks from water, and no freezes while moving.
- Create Galore Bridge 1.79.0.

## 0.4.54

### Fixed
- **You stay dry inside a ship's hold.** Most boat decks sit a little under the waterline (the oak and dark oak motor launch about 0.3 blocks), and the sea only stays out for a player whose eyes or feet are in the hold's air. An open door, a stair or a slab belongs to the hull, so walking through a cabin doorway or standing on a stair counted as standing in the sea for a moment, and Cold Sweat soaked you on a dry deck. The hold now also counts the middle of your body, just above your feet, and any door, stair, slab or other partial block that opens onto the hold. Checked on a test server: walking back and forth through the launch's open cabin door used to soak you within seconds, now you stay dry, and swimming next to the boat still gets you wet.
- **Logging in on a ship no longer soaks you.** For the few ticks until a ship loads after you join, you stood at its spot in the sea, and one of those ticks soaked you as much as a swim. Until the ship loads, and for 2 seconds after while its hold is being looked at, you count as on board. Checked with a server restart and two relogs on the launch's deck: no wet tick.
- Create Galore Bridge 1.78.0.

## 0.4.53

### Fixed
- **Flyover planes no longer fly into sky islands.** Aeronautics Discovery's flyover planes held their heading and height with no idea what lay ahead, so they often flew straight into a floating island or sky building, crashed, and dropped their cargo where anyone could pick it up long before they had an aircraft to chase them with. Their pilots now plan a route: they know where sky islands and other structures stand along their course (worked out while the world generates, long before those blocks exist), look ahead for anything else solid in the air, and climb over or bank around it with room to spare, then turn back onto their old heading. Pillager patrols circling mansions and outposts and the Soaring Trader use the same planner. Nothing is loaded or generated for this, so it causes no freezes, and planes still spawn anywhere. Checked on a test server against a sky volcano island from 8 directions: without the change 6 of 8 planes crashed into it, with it none even entered its outline. A narrow sky tower, a pillager plane and a plain stone wall in the sky were crashed into before and flown around after. The Field Guide's Discovery page says so.
- Create Galore Bridge 1.77.0.

## 0.4.52

### Fixed
- **No more server freezes while sailing into new terrain.** Water (and lava) flowing near the edge of the loaded world woke the blocks where it landed, and when that spot was in a chunk still being generated, the server stopped and waited for it: freezes of 2 to 7 s, one after another, while exploring by sea, and up to 28 s in testing. Chunks there start ticking a moment before their neighbours are done. Water now only flows once the chunks within two blocks of it are loaded, and tries again a quarter second later otherwise. Everywhere else it flows exactly as before, and settled water ends up the same.
- **No more freezes from chimney smoke at the edge of the loaded world.** Advanced Chimneys follows the smoke of every fire, furnace and campfire (also the ones in villages and camps) through its connected chimney blocks every few seconds, and that search read blocks in chunks that were still generating, so the server waited for them: up to 28 s in testing. The search now stops at a chunk that isn't loaded yet and carries on a few seconds later.
- Checked on a test server travelling 1,200 blocks of new coast and sea at 10 blocks a second, on the same seeds and route: in 8 runs the old version made the server wait for unloaded chunks 185 times (135 s in all, the longest 6 s and whole freezes of up to 28 s), in 6 runs the new one waited once, for 0.03 s.
- Create Galore Bridge 1.76.0.

## 0.4.51

### Added
- **Pinned schematics: build a schematic by hand, together.** A placed Create Schematic only showed while someone held it in their hand, and only for them. Sneak-right-click a placed Schematic and press the new **Pin for everyone** button (or use `/schematic pin` while holding it): the build stays standing where it was placed as faint, see-through blocks, with nothing in your hands, and every player on the server sees it, including players who never had the schematic file. Place real blocks over the faint ones: the right block (facing the right way) simply fills its spot, and a wrong block turns red. Standing next to a pinned build shows how many blocks are left and how many are wrong. **Unpin** on the same screen, or `/schematic unpin` next to it, takes it down for everyone; `/schematic list` shows every pin with who pinned it. Pins are kept with the world, so they survive a restart. The Schematicannon works exactly as before and can still print a pinned build: the faint blocks fill in as it places them. Checked on a test server with two players: one pinned a hut from the placement screen, the other saw it straight away, both saw two wrong blocks turn red and right ones fill in, the pin came back after a server restart, a Schematicannon printed it, and unpinning took it away for both; the faint blocks stay faint with Complementary shaders too. Up to 120000 blocks per pin.
- Create Galore Bridge 1.75.0.
## 0.4.50

### Fixed
- **Trolling no longer pays out line.** With a rod in hand, the line out was simply how far you were from the rig, so trolling from a boat or walking backwards kept adding metres until the reel ran empty after a hundred metres or so without a bite. The reel is closed while the rig waits, so it now comes with you: sail off or walk backwards and you drag the rig along at the line you cast, on water and on land (rod machines on ships already did this). Walking back toward it just leaves slack, and winding takes the slack in before it moves the rig. Line only leaves the spool when a hooked fish pulls past the drag, and a boat speeding off with a fish on still tows a small one and gives a big one line through the drag. Checked in game: 207 m of trolling at boat speed kept the line at 25 m the whole way, and walking 40 m backwards on sand kept it at 15.5 m. The Field Guide's casting and trolling pages say so.
- Create Galore Fishing 0.3.16.

## 0.4.49

### Added
- **Field Guide: Nether Heat.** A new Survival page on surviving the Nether's heat, with numbers measured on a test server. The Nether's air is 130 to 180 °F, lava within 7 blocks adds up to 200 °F more, and it is about 40 °F cooler while it is night in the Overworld. With no heat insulation you overheat in 15 to 45 seconds. Iron, diamond and netherite armor have no heat insulation of their own. What works before your first trip: leather armor with Rabbit Hide sewn into all 19 slots lasts about 17 minutes in 166 °F air and about 6 minutes right next to lava. Four Blue Ice and four Packed Ice around you take 166 °F down to 86 °F, and neither melts. Waterskins chilled in an Icebox help, and Fire Resistance stops heat damage. Deep inside a Soul Sand Valley it is about 85 to 100 °F. Once you're in, a Hoglin set lasts about 8 minutes on its own. The Nether page now warns you to read it first, and Ask the Book knows all of it.

### Fixed
- **Ask the Book's Nether advice.** The guide said Cold Sweat only covers the Overworld and the Aether, so the book didn't know the Nether gets hot and told players to fetch Hoglin Hide, which only comes from the Nether, and go in quick bursts. Bursts were impossible without heat gear. The Temperature pages now say Cold Sweat covers the Overworld, Nether, End, Aether and Twilight Forest. They name Rabbit Hide as the best heat insulator outside the Nether (tied with Chameleon Molt once it has turned toward heat) and suggest it instead of Hoglin armor for hot days.

## 0.4.48

### Fixed
- **Reeling through a jump now keeps the fish on.** A jumping fish could throw the hook even while you wound the whole fight, with a message saying winding keeps the line tight. Winding only made it less likely, about one jump in ten still threw the hook. Now a jump throws the hook only on a loose line: when nobody is winding or lifting the rod, or when the fish swims at you faster than the reel takes the line up (the message then says so and tells you to lift the rod as well). A hook too small for the fish's mouth can still tear out on the jolt, with its own message. Checked in game: holding the reel through fights against a sailfish jumping three times a second, the old version threw the hook and the new one never did. Landing rates go up by about one point.
- Create Galore Fishing 0.3.15.

## 0.4.47

### Fixed
- **Ask the Book's labels can name a part hidden inside a build.** A label naming a part (barrels, chest, engine, cannon...) only counted the blocks right beside where it points, so a "cargo barrels" label on a cabin roof with the barrels inside under it could be refused, though it was true. It now also counts the part anywhere straight below or above that spot (or within two blocks), so honest labels on roofs and decks stay, and a label naming a part the build doesn't have is still refused.
- Create Galore Bridge 1.74.1.

## 0.4.46

### Fixed
- **Ask the Book builds out of what you have.** When asked to design a build it never looked at what you carried, so it fell back on its own favourite look: spruce hulls with dark oak trim, even with no spruce anywhere near you. It now counts your building blocks before it plans (inventory and the chests you opened nearby), grouped by material: a wood counts its logs, planks, stairs, slabs and fences together, a stone its polished and brick forms, so 48 oak logs read as about 190 blocks of oak. It also sees which trees and ground lie open around you. Where one wood or plain stone would look as good as another, it uses the one you have most of, or what grows around you; it no longer spreads one hull across five woods just because you hold a few of each; and it never makes a build worse to fit your stock. When a design really needs something you lack (glass, a lantern, more planks than you hold) it uses it anyway and tells you what you still need and about how many. Every model it builds is measured against what you hold. Checked with a test inventory of 1 spruce plank, 150 oak planks, 48 oak logs and 96 birch planks: asked for a cozy fishing boat, the book built it in oak and birch and listed the lanterns, barrels and chain still to make.
- Create Galore Bridge 1.74.0.

## 0.4.45

### Fixed
- **Ask the Book no longer designs boats you have to hang off to steer.** It had mounted a Boat Engine backwards on a stern, so whoever took the tiller floated over the water outside the boat and dropped into the sea the moment they let go. A Boat Engine's helmsman stands two blocks out on the side the engine faces, so the book now only accepts a design with ship blocks under that spot: the engine goes at the stern facing into the boat, with deck under the driver. It tells you which way to turn an engine that faces out. Every Steering Wheel, Throttle Lever and lever on a vehicle also needs a spot on board to stand within reach of it. Checked on a test server with two real ships: with the engine facing in, the driver stood on the deck at the tiller and stayed aboard after letting go; with it facing out, the driver hung over the water and fell in, and the book's check refused that design.
- **The book's labels only name parts the build really has.** A boat model labelled a "cannon" that wasn't there. A label naming a working part (cannon, engine, tiller, rudder, sail, mast, propeller, anchor, seat, chest and so on) now has to point at that part or right next to it, or the model isn't shown.
- **Designed ships balance by their shape, not by ballast.** The book had levelled a boat by bolting an iron block to its stern. A ship the book designs may no longer carry iron, gold, copper or other metal blocks as dead weight; it has to sit level through its hull shape and where its rooms and machines go. Trimming your own ship with ballast is still up to you, and the book's tips for a boat that sits bow or stern down now point at the hull and layout.
- **The book designs for the player who will use the build.** Passing its own checks is the least a design must do, not proof that it is good: it now thinks about where you stand to steer and work each control, how you get aboard and move around, and that nothing makes you fall off.
- Create Galore Bridge 1.73.0.

## 0.4.44

### Added
- **Field Guide: shafts and pipes through a sealed wall.** The Pressure and Sealed Casings page now says how to bring power and fluid into a sealed room without letting smog out: put Andesite or Brass Casing on a shaft where it passes the wall, and Copper Casing on a fluid pipe. Gearboxes, Encased Chain Drives, clutches, gearshifts, encased cogwheels and Encased Fans seal like stone; bare shafts, cogwheels and pipes leak, and so does a shaft in a Metal Girder. Checked with smog shut in a test room: none got out past any encased block, and it poured out past a bare shaft. Ask the Book knows it too.

## 0.4.43

### Fixed
- **Looking at a ship no longer freezes the game.** Since 0.4.36, aiming at any block of an assembled ship (a Physics Assembler's lever included) dropped the game to about one frame every few seconds, for every player looking at it, with or without shaders, until the ship was taken apart. The look-up that lets Jade name smog in front of you followed the aim out to where the ship mod really keeps a ship's blocks, far outside the world, and read every block on the way each tick. It now stops at the ship you see and never looks past your reach; Jade still names smog hanging in front of a ship.
- Create Galore Bridge 1.72.0.

## 0.4.42

### Added
- **Ask the Book designs ships that sit level.** When the book designs or reads a boat, it now works out how the boat sits at rest with nobody aboard: bow down, stern down or leaning to one side, in degrees, and how much weight to move which way to level it. For an airship it works out how the ship hangs under its balloon. A boat that sits 5° or more off level, dips its low end near the water, or an airship top-heavy enough to turn over counts as a problem the book fixes before showing the design, so asking for a balanced ship gets one that sits level. Checked against 6 boats and 3 balloon ships on a test server: every one sat or hung within 0.4° of the book's figure.
- Create Galore Bridge 1.71.0.

## 0.4.41

### Fixed
- **The cast fishing line now has the same colour as the line on the rod.** It was always drawn black, while the line through the rod's guides showed the colour of the line you fitted. Now both show your line: string and mono near white, clear line pale blue, heavy line yellow, braided line green. With or without shaders.
- Create Galore Fishing 0.3.14.

## 0.4.40

### Added
- **One accessory screen.** Rings, necklaces, gloves, capes, backpacks, charms and everything else you wear now go in one Accessories screen, opened with the ring button next to your player in the inventory (in creative too) or with **G**. It shows your player with armor and off-hand on the left, the accessory slots beside them from head to feet, and your inventory below. Shift-click puts an accessory in its slot. Every mod still sees its items exactly where it expects them, so every effect works as before.
- **Limits on what a person can wear:** one hat, one pair of goggles or glasses, one mask or respirator, up to 3 necklaces, one cape, one backpack, one body piece, two hands (a pair of gloves fills both, a single glove or bracer one), one shield accessory, up to 10 rings, one belt, one quiver, one spellbook, one pair of shoes, up to 3 charms and up to 3 gadgets. No two of the same necklace, charm or gadget; at most 2 of the same ring or hand item. Hover an empty slot to see what goes there and how many of that kind you wear.
- **Show or hide each accessory on your character:** hover a worn item and click the small eye in its corner. Hidden items keep working.

### Fixed
- Accessories were split across three screens (Curios, Accessories and The Aether's), each with its own button and its own slots, so the same kind of item could be worn several times over (Aether rings plus Curios rings, two necklace slots in two screens).
- **Your worn accessories carry over.** Everything that fits the new limits just shows up in the new screen. What doesn't fit (more of a kind than the limit, look-only cosmetic slots, or slots the new screen doesn't have) goes to your inventory with a chat message; if your inventory is full nothing is dropped: it is kept for you, and a chat button (shown at every join until you use it) gives it back once you have room.
- Create Galore Bridge 1.70.0.

### Removed
- The Curios, Accessories and Aether accessory screens and their three inventory buttons (their keys open the new screen if you bound them again). Look-only cosmetic slots.

## 0.4.39

### Fixed
- **It no longer rains most of the time.** Two things added up. Winds & Weather's drizzle and light rain, which cover about 16% of the map at any moment, each switched on full rain over the whole world while any player stood under them, so with two players online that alone added 10 to 20 points. Serene Seasons' default winter starts a new rain or snow spell 0.5 to 1.5 days after the last one ends (precipitation 42% of the time), and its default summer is wetter than autumn. Now only Winds & Weather's real rain, storms and snow bring rain (drizzle and light rain stay as clouds, sandstorms no longer bring rain), and rain follows the seasons: spring about 24% of the time, summer about 16% (the driest), autumn and winter about 20%. Before, a two-player server got wet weather 35-50% of the time.
- Create Galore Bridge 1.69.0.

## 0.4.38

### Fixed
- **The Farm Magnifying Glass tells you why animals aren't breeding.** Tamed animals only mate on their own, when a healthy pair of a male and a female within 8 blocks both have happiness 80 or more. The glass showed neither the sex nor the happiness and said "Breeding: Ready" whenever there was no cooldown, so a pen of all ewes, or a crowded pen, looked ready and never bred. It now shows the animal's sex (♂ Male or ♀ Female), its happiness, and on the Breeding line what is missing: happiness 80, a tame mate of the other sex within 8 blocks (or that mate's happiness), or health. It also warns when the animal is crowded (6 or more animals within 4 blocks, which takes about 40 happiness a day, more than care gives) or hungry. The Farm Ledger's symbol at the top left also shows the sex, and females are a little smaller than males.
- **A Fertility Potion no longer goes to waste on an old pick.** The first animal you give it to waits 30 seconds for its partner, but it stayed picked after that, and a ram stayed picked after mating, so a later potion paired with it, was used up and nothing happened. The pick now ends with those 30 seconds (a pregnant ewe keeps it for her lamb).
- **The Field Guide and Ask the Book had it wrong:** they said the Farm Magnifying Glass shows if an animal is male or female. The Animals entry now says where the sex shows, what lowers happiness (crowding counts animals in the next pen too, through the fence), how to use the Fertility Potion, and what to check when a pen won't breed.
- Create Galore Bridge 1.68.0.

## 0.4.37

### Added
- **Filter frames need no upkeep.** Every Iron, Gold and Diamond Filter Frame now catches all three kinds of smog (carbon, sulfur and dust) with nothing put in it, and never fills up or runs out. Iron filters 2 units of smog a second, gold 4 and diamond 8; right-click a frame to see its rate. When smog comes faster than a stack filters, the rest waits below it, and none slips through unfiltered. Frames show filter media inside, so they never look empty. A pump moves about 1.5 units a second, so an iron frame keeps up with one pump; gold and diamond pay off in a sealed room's roof, where pressure pushes harder. Pressure now keeps working on a sealed room until it is empty.

### Fixed
- **Polluted water looks like water with shader packs.** Shader packs drew it as a bright, flat yellow block, and underwater it showed as a solid cube. Shader packs now draw it as water (see-through, with waves and reflections) with its yellow tint, and there are no faces where it meets clean water.
- Create Galore Bridge 1.67.0.

### Removed
- Filter material in filter frames. Leaves, wool, paper, dye and cartridges already in a frame are used up when the world loads, and hoppers can no longer put anything in. Leaves, wool, paper and Smog's cartridges are still the filters you craft into a respirator.

## 0.4.36

### Added
- **Jade shows smog.** Look at a gas block to see what it is (Carbon, Sulfur, Dust or Filtered Exhaust) and how thick it is: light, medium or heavy, 1 to 3 units of pollution. Gas still doesn't stop your clicks, and crouching looks through it to the block behind.

### Fixed
- **Bulk smelting and cooking make real smog.** A fan's finished items now puff out 1 carbon each right where they are, on a belt, depot or dropped (plus 1 sulfur for every 5 items blasted), for blasting over lava or a Blaze Burner and smoking over fire or a campfire. It was 1 carbon per 4 items blasted and per 8 smoked, so small batches often looked like they made none.
- Create Galore Bridge 1.66.0.

## 0.4.35

### Added
- **Ask the Book's 3D builds can be saved as Create schematics and traced in the world.** Hovering a model in the book shows a **Save as schematic** button, which writes it into your own `schematics` folder (no Litematica needed). An Empty Schematic in a Schematic Table turns it into a Schematic like any other, which you place, turn and mirror with Create's tools. Create shows a schematic only while it is in your main hand, so with a placed Schematic in your **off hand** the build now stays shown while you place blocks: each block drops out once the right one is in its spot, a wrong block gets a red outline, and a line above the hotbar counts the blocks left. Works on a dedicated server: each player saves and uploads their own copy. The Field Guide's Welcome entry explains it.
- Create Galore Bridge 1.65.0.

## 0.4.33

### Fixed
- **Boats with a slab floor no longer sit bow-down.** A boat floats on the air in its hold, but the air above a slab floor (or beside a stair, trapdoor or other partial block in the hull) gave no lift, as if the floor were a full block. That air sits in the middle and bow of most boats, while a solid stern kept all its lift, so slab-floored boats floated nose-down. It now lifts like the rest of the hold: a test boat with a slab floor went from 2.4 degrees bow-down to 1.5 at rest, and from 1.3 to 0.6 at full speed (16.6 blocks/s). A partial block counts only where its open side faces the hold and nowhere else outside, and a flooded hold or a waterlogged block still lifts nothing, so overloaded boats still sink. Ask the Book's boat check counts the same air.
- Create Galore Bridge 1.63.0.

## 0.4.31

### Fixed
- **Ask the Book talks about your build, not about how it worked it out.** After designing a boat it could say things like "it passed the ship mods' own vehicle check with no faults". It now just says what the build does and what to change, such as how it floats and how fast it goes.
- **Item names in Ask the Book answers show properly.** An item written in bold, or with its name written straight after it, showed as raw text such as "{create:attribute_filter}Attribute Filter". It now shows as the item's name, once.
- Create Galore Bridge 1.61.0.

## 0.4.30

### Fixed
- **Boats driven by a Boat Engine no longer nose-dive or rear up.** The engine pushed from its own block at the stern, always level with the world and over three times as hard as the boat's weight, so the moment a boat pitched at all the push tipped it further: a hull reaching deeper than the engine dug its bow in about 18 degrees and crawled at 2.4 blocks/s, and an engine set low on a flat hull reared the boat up onto its end within 6 seconds of full throttle. Every boat came out bow-heavy or flipped, whatever its shape. The engine now pushes through the boat's centre of mass, at the height of its submerged hull, and still steers from the propeller. A boat lifts its bow a little as it speeds up and runs slightly bow-up: a plank boat runs 2.6 degrees bow-up at 17 blocks/s, and the same boat with a two-block-deep hull runs 4 degrees bow-up while speeding up and settles at about 1 degree at 19 blocks/s. Boats built before keep working, with nothing to change.
- Create Galore Bridge 1.60.0.

## 0.4.29

### Added
- **Smog you can see, and exhaust systems to deal with it.** Pollution of the Realms, Advanced Chimneys and ForgeEndertech join the pack. Burning and crushing make real gas blocks (grey carbon, yellow sulfur, dust) that rise, fill rooms from the ceiling down and gather in a cloud over the chunk that made them; a thick cloud poisons, slows and blinds. Vents, ducts, pumps and chimneys carry it to filter frames, and an Advanced Chimneys pump runs on Create power: a shaft, cog or gearbox under it at 16 RPM or more, or an Encased Fan facing up or down.
- **Furnaces and fan bulk smelting pollute.** A furnace, smoker or blast furnace makes 1 carbon and 0.1 sulfur per coal. A fan makes no smog by blowing through lava or a Blaze Burner, only for each item it finishes: 1 carbon per 4 items blasted plus 1 sulfur per 20, and 1 carbon per 8 items smoked.
- **Pressure.** Smog shut in a room is forced up through the filter frames in its ceiling with no pump, up to 6 units a second per frame, faster the fuller the room. A sealed space that can't vent blows up the machine inside it; a full fan casing explodes.
- **Filtered Exhaust.** A filter lets out a pale, harmless haze that isn't pollution but still has to rise into the open sky before it thins away, so you can't filter into a closed room and forget it. A filter with its top closed off lets nothing through.
- **Sealed belts.** A Create belt with Andesite or Brass Casing on it carries items through a wall but stops smog, so a bulk smelter can be boxed in with a belt in, a belt out and a filter on top.
- Smog's Filter Cartridges (plain, Brass, Precision) work in filter frames. Put a hopper under a frame to take out what it catches.
- Field Guide: Pollution rewritten, Exhaust Systems (was Pollution Control) rewritten, and a new page, Pressure and Sealed Casings.
- Create Galore Bridge 1.59.0.

### Removed
- Smog's Air Scrubber, Flue, Respirator and Aerometer recipes. Pollution of the Realms' Respirator and Aerometer and Advanced Chimneys' parts take their place. Scrubbers already placed stay as decoration.
- Acid rain no longer damages builds (cobblestone, paths, hay); it still changes plants and soil.
- Pollution of the Realms' gas ignition, smog from lava meeting water, and smog from eating and feeding animals.

## 0.4.28

### Fixed
- **Ask the Book no longer designs boats that can't be glued.** Super Glue only joins blocks that touch face to face and refuses a selection where a block touches the rest only along an edge or at a corner, but the book's vehicle check counted those as joined, so it could suggest a stepped, diagonal hull. Blocks must now share a face, and the book shapes hull curves with stairs and slabs.
- **Ask the Book no longer puts a Boat Engine where nobody can take the tiller.** It now runs the engine's own test: the spot two blocks out from the side the engine faces must be clear at the engine's height and the block above (it reaches a sliver into the column on the helmsman's left; carpets, a deck and a top slab up high are fine), or the engine says there is no room to sit at the tiller. It also catches an engine set on top of a block, which can't be placed because its propeller hangs in the block below.
- Create Galore Bridge 1.58.0.

## 0.4.27

### Added
- **Glue check for ships.** Hold Super Glue or Honey Glue near a Physics Assembler (or wear Goggles and look at it) and the ship it would make is outlined before you pull the lever: blue around every block that goes aboard, red on every block inside the glue that stays behind, with a count above the hotbar. It updates about once a second, so you see each new glue box take effect.

### Fixed
- **One glue box around a ship is enough.** Blocks inside the glue used to join the ship only when a single glue box held both of two touching blocks, so wherever two boxes met side by side or overlapped the ship was cut, and big ships needed a pile of overlapping boxes that still lost parts. Now every glue box that overlaps or touches the ship's glue counts as one glue: draw one Honey Glue box (up to 48 blocks a side) around the hull, or several Super Glue boxes side by side, and every block touching the ship by a face or an edge inside it comes along. A block touching only at a corner, or floating free, still stays behind (it would fall off as its own piece), and the glue check shows it in red.
- Create Galore Bridge 1.57.0.

## 0.4.26

### Added
- **Fish Cleaner**, a Create machine for fish lines. Fish come in from a belt, chute, hopper or funnel and leave from the front. Only fish too big to use whole (3 kg or more, the ones no furnace or smoker takes) are cut up, into the same fillets, steaks, roe, bones and scraps as at the Cleaning Table; every other fish and item passes through untouched. The saw runs on rotation (two cuts a second at 32 RPM, 4 SU per RPM). Crafted from a knife, two shafts, an andesite casing and a Cleaning Table. New Field Guide page in Fishing.
- Create Galore Fishing 0.3.13.

## 0.4.25

### Fixed
- **Water and ice look right with shader packs again.** Since the Deep Seas update in 0.4.20, with Complementary, Bliss or any other shader pack the sea drew as flat grey without reflections, and ice or anything else floating on it looked like dark glass sinking into the water. Deep Seas' submarine water hiding took over texture slots the shader pack was using; it now keeps to its own slots again.
- Create Galore Bridge 1.56.0.

## 0.4.24

### Fixed
- **A line only gets weaker by fraying from teeth.** Hard and long fights and plain use no longer weaken a line: it holds or it snaps. A line behind an Iron or Steel Leader never frays. A line already frayed keeps what it has until it snaps or you replace it.
- **A snapped line no longer takes all your bait.** Only the bait on the hook goes with the leader, hook and float or lure; bait still waiting in the rod stays. The line left after a snap is unfrayed (the frayed part is what parted).
- **A warning when you cast with the drag over what your line holds.** The action bar says, in red, that the line will snap and to lower the drag.
- Create Galore Fishing 0.3.12.

## 0.4.23

### Fixed
- **No more thin sheet of water stuck to ships.** A waterlogged block built in the sea, such as a stair, slab or fence on the hull, went aboard holding its sea water, and that water could spill across the deck as a thin layer that sailed with the ship. Waterlogged blocks now go aboard dry and their water stays in the sea, and taking a ship apart in water waterlogs the blocks that land in it again. Every ship assembled before this version is cleaned once, the first time it loads: all loose water on it is removed (including water that had spread past the glue, which the 0.4.16 clean missed) and every waterlogged block on it is dried. Ships assembled from now on are never touched, so water you put on a ship later stays.
- Create Galore Bridge 1.55.0.

## 0.4.22

### Fixed
- **The Tackle Bench drag readout no longer runs under the - and + buttons.** It is now two short lines, "Drag 3.6 kg of 6.0 kg" and "Line holds 4.0 kg", both left of the buttons (red when the drag is over what the line holds).
- Create Galore Fishing 0.3.11.

## 0.4.21

The vehicle bug pass: airships, boats, submarines, trains, coasters and cars driven by a player on a dedicated server. Most of these fixes were already inside the 0.4.20 files (Bridge 1.50.0 to 1.53.0 and Deep Seas 3.4.4 landed before that release) but its notes didn't list them, so they are listed here.

### Fixed
- **A propeller on a Swivel Bearing keeps its power on a ship**, so a steering wheel can turn a powered propeller. On a ship held by Super Glue the swivel took the whole ship with it (the motor ended up on the turning side and the propeller dropped to 0 su), and the Physics Assembler left smaller glue boxes, such as the swivel's own, behind in the world.
- **You stay in your seat when you log back in.** Seats on ships, cars and coaster carts, and on any Create contraption (turning platforms, carts, gantries, train carriages), put you back down if the seat is still free. A train that drove on while you were away is found wherever it is in your dimension and you are taken back to your seat; while the game finds it you fall slowly if there is no ground under you.
- **Logging back in on a ship built since the last world save no longer drops you from the sky.** You are held in place until the ship loads, then put back on its deck (a player who logged out at y 288 used to fall to the ground).
- **Server freezes from Aeronautics Discovery.** Flyover airships no longer generate land inside the server tick when they despawn (2 to 14 s freezes), and a Soaring Trader no longer freezes the server for about 6 s looking for the structure on its map; the map joins its trades a moment later.
- **Hypertubes show their name** when you look at them.
- Create Deep Seas 3.4.0 to 3.4.4: ship checks no longer load chunks, the hull analysis of large ships no longer restarts forever, less server lag with many dry-hold ships. It adds the Vortex Engine coloured lights (off whenever a shader pack is on); if the game runs slow without shaders, switch it off with `enabled = false` in `config/create_submarine-vortex.toml`.
- Create Galore Bridge 1.54.0 (these fixes came in 1.50.0, 1.52.0, 1.52.1 and 1.53.0).

### Added
- **Field Guide pages from driving the vehicles:** Steering a propeller; the steps that make a Flight Control craft fly and steer by mouse (Default ON, Apply Thrust, Terminal on, a Redstone Proxy button on Mouse Control Switch); docking connectors pass items through Create chutes and funnels (not hoppers) and fluids through pumps; how much a Levitite block holds up (10 kpg) and what happens past it; the Aeroworks Gyroscope needs rotation (full strength at 256 RPM); which end of a Thruster takes fuel and how to feed it from a chest; submarine tanks lift about 75 mass units, pumps only push the way their arrow points (turn them with a Wrench, a Gearshift doesn't reverse them), full tanks drop a sub fast, rated depths of hull blocks, hatches and doors; a switched-on Boat Engine burns fuel even moored and empty (switch it off in its fuel screen); riding trains (sit when fast, a portal lets go of the controls), a conductor at each end for two-way schedules, and a station left in Assembly Mode blocks scheduled trains; backtank and jetpack refills and hypertube placement corrected.

## 0.4.20

### Added
- **Ask the Book checks the vehicles it designs.** Before a boat, submarine, airship or car reaches your page, the server sums the ship mods' own rules over its blocks: weight against buoyancy or lift, whether the hull rights itself when it heels, the balloon and burner, thrust from engines, propellers, thrusters and sails, the Levitite brake, top speed, turn rate, climb and ceiling. A design that would sink, capsize, fail to lift, split into loose pieces, crawl or barely turn goes back to the book to fix, and you get its real numbers. Ask about a vehicle you built and it reads the same numbers off your build. Measured on a server: a plank boat with a Boat Engine ran 16.4 blocks/s (check 17.4), a balloon ship topped out at y 200 (check about 210), and a Levitite raft with two small propellers crept at 0.07 blocks/s (check 0.09).

### Fixed
- **The book no longer says a Portable Engine can't be crafted.** Only the red one has a recipe and the other colours are dyed from it; the book now shows that recipe.
- Create Galore Bridge 1.54.0.

## 0.4.19

### Fixed
- **Fighting a fish feels like a fish, not a machine.** The tension no longer jitters tick to tick and no longer drops to nothing the moment a fish turns. A hooked fish now holds and sways as it works, drifts round you, runs off to one side, shakes its head (the line throbs), swims at you, and sulks for a moment when tired (pull in line then). The line stretches and the rod bends, so the tension builds and eases smoothly: string and mono give a lot, braid hardly any.
- **Slack line shows.** A fish swimming at you faster than you wind, or a rod let down, leaves slack: the line hangs in a curve and the HUD says "Swimming at you! Reel in the slack". The stress bars and the rod bend ease instead of flickering.
- Create Galore Fishing 0.3.10.

## 0.4.18

### Added
- **Iron Leader.** An early leader that teeth can't cut: 3 iron nuggets and a string make 2. It holds 12 kg, between line and the Steel Leader (60 kg), so saltwater fishing with pike, barracuda and other toothy fish no longer has to wait for iron wire.
- **What your line holds now is shown everywhere.** A frayed line holds less than its test. The rod's tooltip now has a "Line holds 3.5 kg (frayed)" line, a frayed spool says "Frayed 23%: holds 3.5 kg now", and the drag message, the Tackle Bench and the HUD show the drag against that number, in red when the drag is over it.
- Create Galore Fishing 0.3.9.

### Fixed
- **Line snapping on a drag that looked safe.** A String Line frayed by toothy fish held 3.55 kg, the 3.6 kg drag was over that, and nothing showed it. All the readouts now use the same number as the fight, rounded down so a drag shown as equal or lower always holds, and a drag set exactly at what the line holds no longer snaps it.

## 0.4.17

### Fixed
- **Ask the Book checks Create's real rules before it explains why a machine doesn't work.** It used to guess. Asked why a lava fan didn't smelt, it said the 16 RPM fan was too slow to reach the belt, when the air reached it fine and the belt was simply carrying items out of the air too fast. Reading a build now runs Create's own fan rules on the real machines: how far each fan's air reaches and where a block stops it, what each cell processes, which belts and depots it sweeps, and how long an item stays in the air on that belt against the 7.6 s processing needs, with the slowest belt speed that works.
- **Ask the Book knows what blocks really drop.** It rolls a block's own loot table with a bare tool, Silk Touch and each Fortune level, so it no longer guesses whether Fortune or Silk Touch plus crushing gives more ore.
- **Ask the Book judges what you can reach from the real recipe tree, not from advancements.** A new recipe tree follows an item's recipes down to raw materials and shows what you already have (inventory and nearby storage you opened), whether you ever had each part, the machines each step needs and whether you ever made one, what still has to be gathered and which dimensions you have been to. Advancements granted just for joining no longer count as progress, and the next ones in a tree are no longer called "within reach".
- **The Field Guide's Ore Doubling page compares Silk Touch with Fortune.** Per iron, gold or zinc ore, Fortune III mines about 2.2 raw ore, more than the 1.75 crushed ores from a Silk Touched stone ore block (deepslate gives 2.25); copper gets about 7.7 with Fortune III against 5.25 crushed. Crushing and Ore Doubling no longer says to crush raw ore.
- Create Galore Bridge 1.47.0.

## 0.4.16

### Fixed
- **Ships built in the water no longer leave a hole in the sea.** Assembling a ship (Physics Assembler or `/sable assemble`) left air in every spot its blocks had filled, and the water around never flowed back in, so a hull built with its planks in the water left a ship-shaped hole that stayed through restarts. A boat still sitting over that hole floated about 2 blocks too low and could lean hard to one side, with its rim under the waterline, and then sink. The sea now flows back into those spots within a few seconds of assembly, and the boat floats at its normal height where it was built. Holes left before this update stay: an operator can fill one with `/fill <from> <to> minecraft:water replace minecraft:air`, using a box from the bottom of the hole up to the water surface.
- **Water no longer gets glued into ships.** Super glue spread over a hull built in the sea glued the water inside it to the ship along with the planks, so a block-shaped lump of water sailed along under and beside the boat (and inside its hold, which then counted as flooded). The Physics Assembler and Swivel Bearing now leave plain water and lava where they are; waterlogged blocks still come along. Ships built before this update are cleaned automatically, once, the first time each one loads: the water inside their glue is removed, nothing else on the ship changes, and water you put on a ship later is never touched.
- Create Galore Bridge 1.41.0.

## 0.4.15

### Fixed
- **The reel sounds like a reel again.** Winding a reel hummed like an engine. The sounds were rebuilt by comparing them with recordings of real spinning and fly reels: winding is now a fine, fizzy whirr with a light gear whine, the drag clicks are sharp ticks, a fast run makes the drag scream as a blur of those ticks, and cranking against a slipping drag sounds like gears skipping instead of a low groan.
- Create Galore Fishing 0.3.8.

## 0.4.14

### Fixed
- **The Tackle Bench no longer flickers.** Parts of its model (the reel's side plates, the spool, the brass tin, the tackle box lid, the vise clamp and the spare blanks) had faces lying on top of each other, which flicker as you move. Every part now has a single face in each place.
- Create Galore Fishing 0.3.7.

## 0.4.13

### Fixed
- **Oceans no longer freeze over outside frozen ocean biomes.** Cold oceans were dotted with ice that made boating hard. Serene Seasons leaves oceans out of its seasons, so ice left there by earlier Winds & Weather blizzards or Cold Sweat's freezing never melted, and Cold Sweat's freezing, where it is still switched on, kept adding more. Now only frozen and deep frozen oceans freeze, and ice floating on any other ocean under open sky melts within a few minutes while someone is nearby, in any season. Lakes and rivers still freeze where it is cold enough. Player-placed ice on open ocean melts too, so use packed or blue ice for ice roads at sea.
- Create Galore Bridge 1.40.0.

## 0.4.12

### Added
- **Lost fish say why.** When a fish gets away, chat now says what broke and why, with the numbers: the drag was set over the line's test (and by how much), its teeth chewed through a line with no steel leader, the reel seized from cranking while the drag slipped, the rod was loaded past its rating, the line went slack and it shook the hook, it jumped, the hook was too small for its mouth (with a hook size that holds), it took all your line, or a part was worn through.
- **Stress bars for line, reel and rod.** The single tension bar above the hotbar is replaced by three upright bars at the right of the screen, one each for the line (against its test, with a tick where the drag slips), the reel (against its drag and crank) and the rod (against its rating). You can see which part is close to giving out and how evenly the rig is loaded. The rod-height bar sits next to the rod's.
- **Toothy fish fray the line instead of snapping it at once.** Pike, sharks, morays and other toothy fish on a line with no steel leader now wear it down a little all fight and more on every run or jump, faster the bigger the fish is for the line. A small pike barely marks it; one that pulls over three times the line's test can still bite straight through. The fraying stays on the line, as other wear does.
- Create Galore Fishing 0.3.6, and the operator tool `/cgfish pool <player>` (who would bite on that line and how big).

### Fixed
- **A line never snaps while the drag is below its test.** With the drag set under the line's test, the drag now always slips before the line breaks, through runs, jumps and winding. A line set this way breaks only when it is worn or frayed through, bitten through, or the drag is turned up past its test.
- **"It's running!" only while the fish takes line.** It showed during any run, even with the drag holding and the fish coming in.
- **Small fish no longer throw the hook while you reel them in.** A light or tired fish pulls next to nothing, and that counted as a slack line. Slack now means the fish isn't pulling and you aren't reeling, so a fish being wound in stays hooked.

## 0.4.11

### Fixed
- **Ask the Book builds sails the right way up.** In the book's 3D models, sails lay flat like shelves and Yards floated as loose stubs beside the Mast. The book now checks rigging with Winds & Weather's own rules before it shows a model: Windcatcher panels stand upright, Yards run out from the Mast and join up, and Sail Kit cloth hangs below its Yard. Every model also lists the blocks it is made of, so a block the answer says is gone can't stay behind.
- **The Field Guide's Sailing and Wind entry** no longer says only Windcatchers push ships. Windcatchers and Sail Kit cloth both catch wind on a ship, and only Windcatchers drive windmill bearings. A new page shows how a rig sits: which way a Windcatcher faces when placed, how Yards join, and where the cloth hangs.
- Create Galore Bridge 1.39.0.

## 0.4.10

### Added
- **A new look for the Tackle Bench.** The tackle on the bench is now real 3D: a rod lying on its guides with its tip over the edge, a reel on its foot, a spool of line, a small vise holding a blank with a fresh wrap, and a brass tin of floats and sinkers. The bench itself gets an andesite-cased top, andesite feet and corner brackets, and a tackle box and spare blanks on its shelf. It still fills one block with the same hitbox, so placed benches and builds around them stay as they are.
- Create Galore Fishing 0.3.5.

## 0.4.9

### Fixed
- **Dead fish floating up.** Voltaic sea grass no longer shocks fish, squid, dolphins, turtles and other sea life. Fish schools swam into its beds on the sea floor and died by the dozen, so dead fish kept floating up around you. It still shocks players, drowned and anything from land that falls in. The Field Guide (Ocean, Sea Life) now has a page on it.
- Create Galore Bridge 1.38.0.

## 0.4.8

### Added
- **Lift the rod with left click.** While your line is out, hold left click to lift the rod and let go to lower it. It flicks up when a fish is light and lifts slowly under a heavy one. A short bar next to the tension bar shows how high the rod is.
- **Strike by lifting.** A bite is hooked only by lifting the rod within the window ("Bite! Lift the rod to strike"). Reeling through a bite no longer sets the hook, and a rod already held high can't strike until it comes down.
- **Pumping.** A lift draws a hooked fish back by most of the rod's length, against the drag but not the reel's crank. Reel while the rod comes down and it winds that line in with no load on the reel: lift, wind down, lift again brings in a fish too heavy to reel. Let the rod drop without reeling and the line goes slack, which can throw the hook. A lift also twitches a lure or float toward you.
- **New reel sounds.** A smoother spinning-reel crank, sharper drag clicks, a drag scream when a fish runs fast, and a harsher grind.
- Create Galore Fishing 0.3.4.

### Fixed
- **Rods look and bend like rods.** Blanks are slimmer and bend much further under load, up to a U when you lift high over a close fish, and the tip bends toward where the line really pulls. In third person the arm comes up with the lift.
- **No rod bob.** The rod no longer drops and comes back up each time you press or let go of right click.
- Left click with the line out no longer punches or mines.

## 0.4.7

### Fixed
- **Fishing line with shaders.** With a shader pack on, the line in first person no longer runs off into the sky: it starts at the rod tip again, and the rod bends toward the fish instead of the wrong way. Without shaders and in third person nothing changes.
- **Fish weight in one unit.** Aquaculture fish no longer also show "Weight: N lbs" (it was the kilogram figure with the wrong unit); the catch line's kilograms are the weight. Small Aquaculture fish caught from now on stack again.
- Create Galore Fishing 0.3.3.

## 0.4.6

### Added
- **The Field Guide glows while an answer waits.** When the book has answered and you haven't read it yet, the Field Guide item glows green with a dot in its corner in your hotbar and inventory, and the Ask the Book ribbon in the open guide glows too. It stays lit after you rejoin and goes out once you open the answer.
- Create Galore Bridge 1.37.0.

## 0.4.5

### Fixed
- **Typing in JEI's search box no longer sorts your inventory.** Inventory Profiles Next sorts on R, and it didn't notice JEI's search box, so every R you typed there sorted the inventory (and R with T or M could move or throw everything). Its hotkeys now stay quiet while you type in JEI's search or any other text box. R still sorts when you aren't typing.
- Create Galore Bridge 1.36.0.

## 0.4.4

### Fixed
- **Asking the book to change a model it built no longer fails.** After an answer where the book had tried out a build first, the next question on that page was refused with an error. Pages that already hit the error work again.
- Create Galore Bridge 1.35.0.

## 0.4.3

### Added
- **Ask the Book improves your own builds.** Ask it to improve or fix something you built and it copies the build into a 3D model, makes its changes there and outlines them: green for blocks to add or change, red for blocks to take out. The answer says where each change goes.
- **Up to three questions at once.** Ask on one page, start another and ask there while the first is still being answered. Answers no longer pull you to the page they land on.
- **Answer notices.** When an answer lands on a page you aren't reading, or with the book closed, a notice slides in, and that page glows green under All pages until you open it.
- Create Galore Bridge 1.34.0.

## 0.4.2

### Fixed
- **A worn-through line breaks mid-fight.** Like a rod or reel, a line frayed through now parts during the fight and the fish is gone, so check your tackle before going after a big one. Leaders, hooks, floats, sinkers and lures can wear out mid-fight too, but a fish already hooked stays on.
- Create Galore Fishing 0.3.2.

## 0.4.1

### Added
- **Every fishing part wears a little.** Each fight, even an easy catch, wears every part of the rod by a small amount: the rod and reel lose 1 durability, the line frays until it wears out (about 100 easy fights), and leaders, hooks, floats, sinkers and lures each last about 200 fights. A part's tooltip shows how worn or frayed it is, a durability bar shows on worn parts, and the Tackle Bench warns when a part is close to giving out. A part that wears out is gone after the fight, with a message. Unused parts are untouched and still stack.
- Create Galore Fishing 0.3.1.

## 0.4.0

### Added
- **Moving away pulls on a hooked fish.** Walking off along the bank or sailing away tows the fish through the water: a small fish on a strong rig is dragged along, a big one takes line through the drag, and if you keep going the line holds at the end, snaps or runs out. This counts for reel drives trolling from ships too.

### Fixed
- **Reel wear follows the drag.** A reel wears from being cranked while line runs out through the drag, and only after half a second of it (time to let go of use). The higher the drag, the faster: at half the reel's drag it grinds a quarter as fast as at full drag. Letting line run out without cranking costs nothing extra.
- **An empty spool holds.** When a fish has taken every metre, the reel has nothing left to give: the fish is held at the end of the line, and the line snaps if it pulls harder than the line holds.

### Removed
- **The cap on tackle wear.** One fight can now wear a reel or rod right through, and a part that gives out mid-fight loses the fish: a reel that seizes parts the line (the hook, rig and bait go with it), a broken rod hands its parts back. The Field Guide explains how to avoid it: keep the drag below your line's test, and stop cranking while line runs out.
- Create Galore Fishing 0.3.0.

## 0.3.9

**Back up your world before updating, and update the pack on the server and every client together.** Tide 2's things convert to Create Galore Fishing when a world loads and can't be converted back.

### Added
- **Create Galore Fishing, the pack's own fishing mod.** Rods are built from parts at a new Tackle Bench: a blank (Bamboo Pole, Wooden, Iron, Steel Telescopic, Heavy Boat Rod, Netherite for lava), a reel, a line, a leader, a hook and a float, sinker or lure. The bench shows the rod's stats, the fish it suits and its weak link. Tackle is made from Create parts and TFMG steel, plastic and rubber.
- **A real fight.** Hold use to cast, strike when the float dips or the rod tip taps, then fight the fish against the drag (scroll wheel, or `]` and `[`) while the HUD shows tension and line left. Lines snap above their test, rods crack above their load, toothy fish bite through anything but a leader, a slack line lets the hook come loose, and a big fish can strip the reel. Rods, reels and lines wear, but one fight never takes more than a tenth of a reel.
- **Catch and release.** A landed fish is held up for everyone to see with a Keep or Release choice; release pays a quarter more XP and doesn't tire the spot. Fish have real weights and lengths in five size classes, heavy fish and trophies are single items carrying their weight, length, angler and day, and the Fishing Journal keeps each player's best.
- **Bait from Create.** A fan washing dirt or mud turns up worms and leeches, mixing makes maggots, heated mixing makes boilies, and chum thrown in the water (or from a dispenser) brings bites faster nearby. The Live-Bait Bucket holds baitfish and leeches for live bait, which predators prefer. The float's depth, set at the Tackle Bench, decides where the bait hangs.
- **Cleaning Table.** Cut fish with a knife (or a Deployer) into fillets, steaks, roe, bones, scraps and shark skin. Fish of 3 kg and more must be cleaned before they cook. Scraps mill into fish meal and press into fish oil, which a Blaze Burner burns.
- **Rod machines.** The Rod Holder rings and pulses redstone on a bite; the Basic, Geared and Fuel Reel Drives wind, strike and cast on Create rotation (or their own engine), and a pulling fish costs stress. They work on Aeronautics ships, towing a lure behind for trolling, so the big sea fish come to boats. Many drives in one spot share its fish, so a bank of them doesn't out-fish moving.
- **Aquarium tanks** of up to 8 blocks a side, with fish swimming at their real size, and baitfish that breed when fed fish meal.
- Every fish item is drawn as its own 3D fish, at its catch's size.
- Field Guide: the Fishing section is rewritten for all of this (tackle, the fight, landing, bait, live bait, cleaning, rod machines, trolling, aquariums), and Ask the Book's notes with it.
- Create Galore Fishing 0.2.0, Create Galore Bridge 1.33.0.

### Fixed
- **Hooked on Variety can be earned.** It asked for a plain Fishing Rod, which the pack always turns into another rod.
- The Bamboo Pole can be made from sugar cane too, so a first rod doesn't depend on finding bamboo.

### Removed
- **Tide 2 and Tide Extra Compatibility.** Everything players had from them stays, under the same ids: the fish and their mobs, the Fishing Journal and its progress, the crates, gadgets, special rods, Fish Displays (now Trophy Mounts), foods, hooks, baits and bobbers (as floats). Tide's plain rods become the matching new rods with their enchantments, name, damage and bait kept, the Angling Table becomes the Tackle Bench, and the vanilla Fishing Rod and Alloyed's Steel Fishing Rod become the Wooden and Steel rods.
- Tide's grilled tuna recipes, which never worked (the pack's tuna is Aquaculture's).
- The Enchanted Pocket Watch no longer freezes bosses from other mods (Cataclysm, Twilight Forest, Aether, Aquamirae's Captain Cornelia and Maze Mother and others), only ordinary mobs.

## 0.3.8

### Fixed
- **No more long freezes near old dungeons and ruins.** When new or saved land near a big structure (When Dungeons Arise keeps, Incendium's sanctum and others) loaded, the server could stop for 5 to 20 s: most structure files from other mods were saved by older Minecraft versions and get upgraded on the server thread the first time they are needed, and Steam 'n' Rails and Brewin' and Chewin' each ran their own full upgrade pass over every structure file again, though they only ever change their own blocks. Those two passes now skip files that hold none of their blocks, and the server upgrades all old structure files once in the background after it starts (about 3 minutes on the first start, 114 MB in `cache/create_galore`, a few seconds on later starts) and reads the upgraded copy from then on. In a test, loading the chunks around a When Dungeons Arise keep froze the server for 21.3 s before and 2.3 s after.
- **Jade no longer writes an error file when you look at some chests.** Looking at a chest the server had already turned into something else (a Lootr chest, a chest on a moving ship, a ghost block) made Jade ask for a chest inventory that wasn't there and fail with a NullPointerException. Such a chest now simply shows no inventory.
- **Ask the Book's drawings use the strict format again.** The drawing tool's colour choices were described in a way the API rejects, so it always fell back to the slower loose format.
- Create Galore Bridge 1.32.0.

## 0.3.7

### Added
- **Every snail can be your friend.** Naturalist's snails couldn't be tamed (they hide in their shell whenever someone comes near), and only Critters and Companions' snails gave Snail Slime. Naturalist's snails now turn into Critters and Companions' snails as they appear, in new and old worlds alike (also from eggs, spawn eggs or a released caught snail), keeping their name and age. So every snail can be tamed with leaves (1 try in 10) and gives a Snail Slime bottle every 5 minutes. They still drop Naturalist's snail shells and slime balls, so dyed shells and Shellstone stay craftable.
- **Every dragonfly can be tamed too.** Naturalist's dragonflies become Critters and Companions' ones the same way (tame them with a spider eye, give them armor). Frogs still eat wild ones and leave froglass, but never a tamed one.
- **Slime from every snail.** A glass bottle on Hybrid Aquatic's scalyfoot snail or the Moon's snail (Northstar) gives Snail Slime, and on Hybrid Aquatic's sea slug Sea Bunny Slime (Critters and Companions' sea bunny is switched off in the pack, so its slime and Sea Bunny Slime Blocks had no source). Each animal refills every 5 minutes, like the Critters snail.
- **Otters crack clams.** Hand a Critters and Companions clam (a river fishing treasure) to a Hybrid Aquatic otter and it breaks it open, with a pearl 1 time in 4, as the switched-off Critters otter did. Pearls and Pearl Necklaces had no other source.
- Field Guide: Exploration > Creatures has a page on which animals now match.
- Create Galore Bridge 1.31.0.

### Fixed
- **Twilight Forest animals drop what their Overworld cousins drop.** Its deer drop Naturalist's venison (the one the rest of the pack cooks with) and antlers, its boars drop fat and hide as well as porkchops, and its helmet crabs drop raw crab instead of cod. Venison jerky dries from either venison, and Naturalist's venison counts for cabbage rolls and Alex's Caves' raw meat like Twilight's.
- **Froglass can be had.** Naturalist's dragonflies were meant to leave froglass when a frog ate them, but their loot looked for an old variant number and never dropped any. Frogs now leave one of the three froglass colours.

### Removed
- Naturalist's snails no longer slow down crops next to them (that came with Naturalist's own snail, which no longer stays in the world).

## 0.3.6

### Added
- **Ask the Book builds proper builds.** Ask it to show you a boat, a cottage or a bridge and it now builds it the way a good Minecraft builder would: up to 32 blocks a side (was 16), with stairs, slabs, trapdoors and fences for curves and trim, written out layer by layer so a detailed build fits in one go. Before it shows a build it tries it as a draft and gets pictures of it (two corner views, the front and the side) to check the shape and colours, and fixes what looks off. In a test asking for "a proper boat", the old tool gave a brick box with a wool sheet for a sail; the new one gave a two-sail sloop with a curved hull, a stern cabin, a raised foredeck and a bowsprit.
- Builds and explanations are kept apart: models that explain machines still keep to the blocks that matter.
- Fences, walls, panes and bars in the book's models join their neighbours and stairs turn corners, as when you place them.
- Create Galore Bridge 1.30.0.

### Fixed
- **The book talks about the world as it is.** It no longer compares things with how a mod is set up elsewhere ("bosses have 0.7x health", "Cold Sweat is tuned gentler than its default", "three times vanilla's rate"). The Field Guide now gives the real values instead: each boss's health (the Netherite Monstrosity has 420), how many degrees each season shifts the air, and how often structures turn up per square kilometre. The book is told to do the same in its answers.
- Water and lava in large models are drawn in the right place.

## 0.3.5

### Fixed
- **Rain no longer comes and goes in short bursts.** Winds & Weather's map of weather regions scrolled faster the longer the world had existed (it multiplied its drift by the world's age instead of adding it up). After a day or two of a server running, the weather at one spot changed every few seconds, so its rain started, fell for 20 to 40 seconds and stopped, several times every few minutes. The map now moves at the steady speed it was built for: a rain spell from Winds lasts several minutes at any world age, and it rains just as often overall. Its storms, lightning, snow and puddles stop flickering the same way. On a test world aged like the server's, the weather at one spot changed 91 times in 6 minutes before (5 rain bursts) and 4 times after, and rain under a Winds rain region fell steadily for the whole 6 minutes. Normal and seasonal rain were already fixed in 0.2.20 and are unchanged.
- Create Galore Bridge 1.29.0.

## 0.3.4

### Fixed
- **Otters no longer wipe out the hermit crabs.** Hybrid Aquatic's otters live on the same sandy beaches as its hermit crabs and count every crab as food, hunting a new one each time they get hungry (about every 3 minutes). A hermit crab dies to a single bite and only a handful spawn around you, so a pair of otters kept a beach empty of them. Hermit crabs are now off the menu of every Hybrid Aquatic hunter (otters, octopuses, cuttlefish, wrasses, stingrays and the other crab eaters). Hunters still eat the other crabs, shrimp and fish, and fishing nets still catch hermit crabs. On a test server two hungry otters used to eat all 4 hermit crabs in a pen within 3 minutes; now all 4 live, while the fiddler crabs next to them still get eaten.
- Create Galore Bridge 1.28.0.

## 0.3.3

### Fixed
- **Lake ice in summer now melts instead of spreading.** Cold Sweat decided when water freezes, and it counts ice as a cold block: a few ice blocks chilled the water next to them below freezing, that water froze, and the ice crept across the lake even in Mid Summer, faster than the seasons could melt it. Water now freezes by biome and season (Serene Seasons), the same rule that decides when it snows, so ice can no longer feed itself. Ice already on a lake in a warm biome melts within a few minutes while you're nearby. Ice still cools you down as before, and blizzards still freeze lakes in winter and in cold biomes.

## 0.3.2

### Added
- **Ask the Book tries its 3D builds before showing them.** The server now places every model's blocks in a scratch copy and runs Create's own connection rules on them: which faces of each machine take a shaft, cogs meshing, belts, chain drives, water on a water wheel, and where rotation actually reaches. A model whose machines wouldn't work as placed is sent back to the book with the fault spelled out ("the shaft ends against the west face of the saw, which takes rotation only through its south face, its back"), and the book fixes it before you see it. It can still show a broken build on purpose, for example to show you what is wrong with yours.
- **3D models show flowing water and lava** the way the world draws them, with their moving texture and sloping surface, instead of tinted glass cubes.
- **Middle-drag moves a 3D model** around its frame (left-drag still turns it, scroll zooms).
- Create Galore Bridge 1.27.0.

### Fixed
- **Labels no longer cover 3D models.** They sit in columns beside the model, each joined to its block by a line.
- **Machines fed from the wrong side.** The book was told that a saw, press or drill takes its shaft at its back (the face opposite where it points), and the check above catches it when it gets that wrong.

## 0.3.1

### Added
- **Ask the Book's first question each hour costs less.** The book used to start every conversation by reading the whole Field Guide as players read it, with the key points, cross-references and repeats a person dipping into one entry needs. It now reads compact notes of the guide instead: every fact, item, recipe, number and link the guide holds, written once (about 18% shorter). When the notes are thin on something, the book reads the guide's own pages with a new lookup and can search the guide's full text. The cached copy still makes later questions within the hour cheap, as before.
- If a guide entry changes and its notes aren't updated, the server sends that section of the guide in full instead, so the book never misses anything.
- Create Galore Bridge 1.26.0.

## 0.3.0

### Fixed
- **Lakes no longer ice over in summer.** Winds & Weather places its blizzard and hail regions with no regard for biome or season, and while one hung over you it froze open water up to 32 blocks around you every 5 seconds, so a forest lake could ice over in Mid Summer. Its freezing now asks the game first: water only freezes where it would freeze anyway (Cold Sweat's temperature for that biome, season and time of day), and never next to a light. Blizzards still freeze lakes in snowy biomes and other cold places. Ice that already formed in a warm biome melts over the warm seasons as usual.
- **Fewer sky whales.** Out over the ocean, Sky Whales kept up to 3 whales around every player (its own default), and they only leave once you're 120 blocks away, so they piled up over coastal bases. Now at most one whale is near you at a time, and a new one takes a few minutes at sea to turn up. Whales already in your world drift off once you move away.
- Create Galore Bridge 1.25.0 (the ice fix on top of 0.2.24's Ask the Book update).

## 0.2.24

### Added
- **Ask the Book sees your screen.** When you ask, the book gets a description of what you are looking at: the blocks in view out to 48 blocks (through glass), water and lava surfaces, creatures and dropped items with their health, and the block or creature under your crosshair. Look at a mob or a machine and ask "what is this?".
- **The book finds your builds.** Ask "why doesn't my water wheel turn?" and the book looks up the blocks players placed near you, follows the build block by block with coordinates until it trails off, and reads what matters: rotation speed and direction, which network a part is on, stress against capacity, what the Goggles would show, and the water or lava around it (where it flows, how far it has spread, and which sources a player poured). It only searches the chunks the server simulates around you, and blocks any player placed there count, so it is intended for cooperative play.
- **It asks which build you mean** when more than one fits your question, naming each by where it is.
- **It only sees what players built.** Natural blocks, ores, loot and structures are invisible to it, so it can't be used to find diamonds. Creatures are only seen on your screen, never searched for.
- Placed blocks keep counting when they change (copper weathering, crops growing, machines switching state), when a piston pushes them, while they ride a Create contraption (they count again once it stops, also across a restart), and when they are assembled into or out of a Sable ship. Deployers, buckets, belts and the schematicannon count as placing.
- `/fieldguide builds add <from> <to>` (operators) adds builds made before this update: the box is outlined and the blocks count once you click Confirm in chat. `/fieldguide builds remove <from> <to>` takes blocks off the list.
- Create Galore Bridge 1.24.0.

### Known gaps
- Blocks placed before 0.2.24 need the operator command before the book can find them.
- Sand and gravel that fall after being placed are no longer counted where they land.

## 0.2.22

### Added
- **Ask the Book looks like the book now.** Its screen sits in the guide's own frame on a sheet of its paper, with book-style buttons, and it opens from a new speech-bubble ribbon on the guide's right edge (next to the bookmarks and search ribbons) instead of a plain button.
- **Chat layout.** Your questions sit on the right in a note with your face; the book's answers sit on the left under the guide's icon.
- **Answers you can skim.** The book now writes short sections with headings, bullets, bold words and real item icons, instead of walls of text.
- **Recipes on the page.** When the book explains how something is made, it shows the real recipe from this server: the crafting grid, or the Create machine with its inputs, outputs, chances and heat.
- **Your chests count.** The book remembers the chests, barrels and vaults you open, and counts what's in the ones within 50 blocks of you as yours. It can also tell you which chest holds something. Chests further away are left out.
- **3D models.** When the third dimension matters (how shafts and gearboxes connect, which way a block faces, the shape of a build) or you ask for it, the book builds a small model out of real blocks: drag it to turn it around, scroll over it to zoom. Create machines show as they look placed, moving parts included (water wheels, press heads, mixer whisks, fan blades), and a drawing can hold a model with notes and arrows around it. The book only builds one when it helps, since models cost more to write.
- **Save drawings and models.** Right-click any drawing or model in an answer to keep it as a page of its own in your pages list, to come back to without the conversation around it. Saved pages never drop out when your book fills up with conversations.
- Pages started before 0.2.22 keep working as they are, with a note suggesting a new page for the new features.
- Create Galore Bridge 1.22.0 (all of this on top of 0.2.21's captain fix).

### Fixed
- Labels in the book's drawings no longer run off the edge, cross the edges of boxes, or sit under arrows. The server now measures every label as the book paints it and sends the drawing back to be fixed when words would clip, and labels keep the same size on small screens.
- The Field Guide no longer reopens on the last page you read after you went back to the map. It reopens on a page only if you closed the book while reading it. This was a Modonomicon bug: it forgot that you had left the page.

## 0.2.21

### Added
- `/hostileskies resetkills <players>` (op, works from the server console) sets a player's pillager airship captain kills back to 0. Hostile Skies had no way to do this.

### Fixed
- A pillager airship captain that dies on its own (falls off, suffocates, its ship breaks up) no longer announces "Captain was killed!" as if you did it. The ship now says "The Captain died in an accident!" and still goes down.
- A captain kill only counts toward bigger airship tiers when a real player hurt the captain in its last 30 seconds, directly or with arrows and other shots. If you wounded it and it then fell to its death, the kill and the Captain's Orders are still yours. Create deployers no longer earn kills.
- Create Galore Bridge 1.21.0 (the captain fix on top of 0.2.20's rain fix).

## 0.2.20

### Fixed
- **Rain no longer stops after a second or two.** Winds & Weather copied its regional weather onto the normal rain every 3 seconds and switched rain off whenever no player stood in one of its wet regions. So rain from the normal weather cycle, the seasons or `/weather rain` was stopped almost as soon as it began, and tried again 5 minutes later. Now Winds & Weather can still bring rain and thunder while you are under one of its storms, but it never ends rain it didn't start: normal rain runs its full length again. Its own storm rain also no longer has short dry gaps, and ends a few seconds after you leave the storm. `/weather clear` still keeps the sky clear.
- Create Galore Bridge 1.20.0 (the rain fix on top of 0.2.19's Ask the Book).

## 0.2.19

### Added
- **Ask the Book.** The Field Guide can now answer questions in its own words. Press **Ask the Book** at the top right of the guide (or type `/askbook`) and ask anything about the pack. It looks at what you're holding, your inventory, what's around you, your advancements and the pack's recipes, so "what should I do next?" gets advice for where you actually are. Answers stream in with a typewriter, a quill sound you can turn off, and Minecraft-themed thinking lines. When a picture helps, it draws pixel-art diagrams on the page in the book's colours with real item icons. Each player keeps their own pages on the server.
- Works only on a home server whose owner saved their own Anthropic API key. The server asks for it at start (press K to change it, or type OFF). The key stays on the server machine, outside the server folder, and is never sent to players, written to logs, backups or the world. Setup: [docs/server-setup.md](https://github.com/CordMuncher/Create-Galore/blob/main-6fi2ef/docs/server-setup.md#the-field-guides-voice-your-own-api-key).
- Create Galore Bridge 1.19.0 (adds Ask the Book on top of 0.2.18's Tide fixes).
