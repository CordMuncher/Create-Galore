# Boats, ships and submarines: findings

Workshop of 26 December 2026. Nothing in the Book has been changed; everything here is a proposal.

**How sure each claim is**

- **[game]** built and driven on a test server with the pack's own mods (flat sea, 63 deep), measured every second
- **[check]** built with the Book's build_model and passed or judged by its own check, not driven
- **[code]** read in the mod's code, not measured
- **[est]** my estimate or opinion

## In short

- Twelve finished designs: eight boats and ships, four submarines. All twelve were driven. They float within 3 degrees of level, answer the helm, and none flooded or lost a block. [game]
- On its first dive, with empty tanks, today's submarine starts to sink after 2 min 15 s. The new ones take about 30 s. [game]
- Today's submarine as the Book prints it can't be driven at all until the player sets seven Redstone Links by hand. [game]
- The Book has no plan for any boat that isn't a small motor boat: no sails, no screw ship, no working rudder. It recommends a rudder that makes ships spin. [game]
- The most useful things to add are, in this order: the presets, a hull tool that turns a few numbers into a curved hull, the 15 ready parts, and the check fixes.

Pictures: `renders/fleet.png` (all twelve), `renders/variations.png` (other colours), `renders/parts.png`, `before-after/`.

## 1. What the Book has today

| Kind | Today |
|---|---|
| Boats | One short paragraph ("a real hull: a keel, a bow that narrows...") and the physics check. No layout, no parts. The model draws every hull block by block. |
| Submarines | A layout tool. It always makes the same 9 x 6 x 17 box in copper or iron; only crew, beds, barrels, hull metal and a bow window can be chosen. |
| Steering for ships | Boat Engine tiller, two propellers, or the Winds & Weather Rudder. |
| Sails, screws, paddle wheels, wheelhouses, funnels | Nothing. |
| Check | Good on floating depth, balance, flooding and tiller reach. Wrong on sails, screws under water, rudders and dive time (section 7). |

## 2. What was tried and failed

| Tried | What happened | What works instead |
|---|---|---|
| Winds & Weather Rudder under a Steering Wheel | Ship spins at 50 degrees/s and tumbles [game] | High Seas Rudder blocks glued under a Swivel Bearing, turned by the wheel through a row of cogwheels |
| Fore-and-aft sails with no High Seas Rudder block on board | Ship sails backwards [game] | One High Seas Rudder block at the stern |
| One 3 x 3 screw at 32 RPM on the steamer | 4.3 blocks/s; the Book promised 7.2 [game] | Two engines geared up to 64 RPM: 8.2 blocks/s |
| Submarine tanks on the engine's own pump speed | 0.4 % a second, over 2 minutes to start sinking [game] | Pump geared to 128 RPM and a Ballast Vent touching a tank: 1.8 % a second |
| A second pump beside the first | No faster [game] | The vent touching the tanks is what lifts the limit |
| Low ballast tanks and skids on the round submarine | Nose 15 to 27 degrees down at speed [game] | Tanks high, propellers level with the middle of the wet hull |
| Copycat Blocks for the hull (0.01 weight) | The cabin cruiser floats 0.3 deep, the engine jumps out of the water, speed swings between 1 and 16 blocks/s and the nose drops 13 degrees [game] | Ordinary planks. The trick that helps cars harms boats |
| Heavy tiers amidships, tall transoms in front of the engine | Helmsman can't see or reach the engine [check] | Open notch in the transom, bow below 1.62 above the helmsman's floor |
| Stairs and slabs in a submarine's own hull | Water gets in [check] | One full layer first, stairs only on the outside of it |

## 3. Lessons for the Book's instructions

Short enough to go in the design guide the Book reads when it is asked for a boat or submarine (not in the text it always carries).

**Any boat**

1. Draw the hull from its lines first (length, half width, depth, bow, stern), then the deck, then the machinery, then the house. A bow should narrow over 4 to 6 blocks: 1, 3, 5, 7 wide. [est, from what looked right]
2. Show the player three colours: a dark or red bottom up to the waterline, one main colour, one pale line at the rail. [est]
3. How deep it sits: each outside hull block under water lifts 10.5, each dry inside cell lifts 16.5, and one unit of mass weighs 11. [code, matches the runs]
4. A Boat Engine gives full push when the water is no more than 0.16 below the bottom of its cell, and none at 1.66 below. So put the engine's cell at the waterline. [code, matches the runs]
5. The helmsman stands level with the bottom of the engine's cell, 1.75 blocks ahead of it, and sees from 1.62 above that. Everything ahead at that height must be open or glass. [code]
6. A Boat Engine pushes in proportion to mass, so a big boat is nearly as fast as a small one: 65 mass made 17.6 blocks/s, 282 mass made 16.3. The narrowboat makes 8.9 because its engine sits almost a block above the water. [game]
7. Keep the weight low: with the centre of mass 1 block above the engine's push, the trawler and the sloop lift the bow 10 to 12 degrees at full throttle; the long narrowboat stays flat. [game]
8. Ships over about 400 mass: a screw in the stern and a wheel, not a Boat Engine. [est]
9. Water wheels at the side or stern are only for show. [game]

**Sails**

10. Expect 3.5 to 7 blocks/s downwind and about 4 across. The Book promises 14. [game]
11. 6 to 13 canvas blocks are enough; more sail adds nothing. [code, matches the runs]
12. Square sails pull best with the wind behind, a third as well with it from the side, not at all past 120 degrees. Jib and mainsail pull best from the side and stop at 140. [code]
13. Offer a small Boat Engine as well: into the wind the longship makes 1 block/s. [game]

**Rudder and wheel**

14. Wheel and Throttle Lever must face the pilot, who looks to the bow. For a bow to the north that is `facing=south`. [game]
15. The row of cogwheels between wheel and rudder must have an odd number, or the ship turns the wrong way. [game]
16. After printing the player glues the rudder blade and right-clicks the Swivel Bearing once. The Book has to say so. [game]

**Submarines**

17. Hull: one layer of full blocks everywhere. Best block found: TFMG Rebar Concrete, rated 234 m, 16 colours, with stairs and slabs. Copper 85, planks 44, sea lanterns and plain glass 28. [check]
18. One Ballast Tank for each 75 mass. On the surface the sea comes to the middle of the tanks, so tanks at roof height keep the hull low, and lower tanks let it ride higher. [game]
19. A vent must touch a tank, and the pump should run at 128 RPM. [game]
20. Propellers level with the middle of everything under water, tower included, or it pitches at speed. A long hull forgives more. [game]
21. A Submarine Propeller stops pushing at 0.3 blocks/s for each RPM: 9.6 at 32 RPM, 19.2 at 64. [code, matches the runs]
22. Slowing one propeller turns best (17 to 28 degrees/s). A rudder looks right on a U-boat but turns 9. [game]
23. Every ship and submarine needs link frequencies of its own. Two prints on the same ones drive each other from up to 256 blocks away. [game]
24. Save an inverted Throttle Lever at `State: 15` in its block data. Without it the ship leaves as soon as it is fuelled. With it the steamer and all four submarines lay still after fuelling, then drove and stopped from the lever as before. [game]
25. Link the throttle with a normal Throttle Lever and a separate Redstone Link beside it, not a Linked Throttle Lever or Linked Analog Lever. The linked ones leave an invisible copy where the ship was built, and it goes on sending (bug 16). The separate pair left nothing behind on any of the five. [game]

## 4. Presets and variations

In `schematics/`: `<name>.nbt` (place it), `<name>.model.json` (the build_model call that makes it, 4 to 24 KB) and `<name>.check.txt` (the Book's check). Pictures in `renders/`. The five `.nbt` files with a Throttle Lever are saved with it at stop, which the `.model.json` can't carry (bug 3).

**Before a player can use the files.** The test server made each ship with a command that takes every block in a box, so no glue and no Physics Assembler was needed or tried. None of the twelve files has glue saved in it, and `uboat.nbt` has no Physics Assembler. The rudder blades on the brigantine, steamer, longship and U-boat were glued by the test, and must be glued to each other and the bearing but not to the hull. The pack's Pre-glue switch on the Schematicannon could glue the hulls, but nobody has tried it on these, and it may stick the rudder blades to the hull.

| Design | Size | Mass | Speed | Turn | Notes from the drive |
|---|---|---|---|---|---|
| Launch | 5 x 3 x 16 | 65 | 17.6 | 80 | open runabout, four seats |
| Cabin cruiser | 7 x 5 x 17 | 105 | 14.5 | 62 | two bunks, stove, level at speed |
| Trawler | 7 x 11 x 21 | 282 | 16.3 | 62 | hold, tackle bench, stove, bunk; bow 11.6 degrees up at full throttle |
| Narrowboat | 7 x 7 x 27 | 366 | 8.9 | 20 to 33 | live-aboard with kitchen and flowers; flat at speed |
| Longship | 11 x 14 x 32 | 168 | 3.6 downwind | 5 to 8 | sail only; shields are Valve Handles |
| Sloop | 7 x 18 x 23 | 201 | 18.1 engine, 4.8 sail | 60 / 10 | bow 10 degrees up under engine; the sail figures are from its version with a wheel and rudder (`helm='rudder'`), whose own schematic isn't saved |
| Brigantine | 13 x 28 x 32 | 540 | 6.8 downwind, 4.1 across | 8 to 11 | two masts, level |
| Paddle steamer | 9 x 17 x 30 | 691 | 8.2 | 14 | screw drives it, wheel is for show, 623 dry cells |
| Explorer submarine | 9 x 12 x 21 | 522 | 5.1 | 27 | glass nose; 1 degree nose down deep, 9 at the surface |
| Nautilus | 11 x 11 x 31 | 758 | 4.3 | 17 | salon with round windows, wheelhouse; within 6 degrees |
| U-boat | 9 x 13 x 30 | 613 | 4.6 | 9 | rudder, helm in the tower; within 5 degrees |
| Whale | 17 x 10 x 27 | 719 | 4.4 | 20 | looks out through its mouth; within 6 degrees, leans 10 in a hard turn |

Speeds in blocks/s, turns in degrees/s, all **[game]**. Submarines were driven at the surface, sent down to 15 blocks, driven there, and in another run called back from 12 blocks: all four were up again 30 to 50 seconds later, dry.

The brigantine and the longship leave some sail trim to luck: the wind changes with the world's weather. [est]

**Variations.** Every design takes its colours, woods, sails and cloth as arguments. `renders/variations.png` shows one of each: the whale becomes an orca, the Nautilus deepslate, the brigantine gets black sails. All twelve were built with build_model, with the same check results as the originals, but not driven. Changing wood for wood changes nothing; the trawler in wood only is 69 lighter. [check]

## 5. Reusable parts

In `schematics/parts/` and `renders/parts/`. x is across the ship, the bow is at low z.

| Part | Size (x, y, z) | Joins on | Limits | Driven in |
|---|---|---|---|---|
| Outboard and transom | 5 x 3 x 6 | stern; engine cell at the waterline | notch in the transom must stay open | launch, cruiser, trawler, narrowboat |
| Rudder gear | 3 x 5 x 9, any length | wheel on deck, odd row of cogwheels under it, bearing outside the stern | glue and right-click once; wheel limit 40 | brigantine, steamer, longship, U-boat |
| Single screw | 3 x 3 x 7 | shaft straight aft through the hull | no push past 9.6 blocks/s | steamer, first version |
| Twin-engine screw | 7 x 3 x 7 | same, room 7 wide inside | no push past 19 blocks/s; two engines to fuel | steamer |
| Throttle and link | 3 x 2 x 2 | any floor within 256 blocks | the `.nbt` prints stopped; through build_model it prints at full ahead (bug 3) | steamer, submarines |
| Paddle wheel | 7 x 3 x 6 | two arms from the after deck | for show | steamer |
| House tier with gallery | 7 x 6 x 11, any size | any flat deck; tiers stack, one narrower each side | keep the tiers light | steamer |
| Funnel | 1 x 2 or more | any full block | only the lowest block smokes, the rest are its extension blocks | trawler, narrowboat, steamer |
| Square rig | 11 x 14 x 3 | mast foot on the deck | little past 90 degrees off the wind | longship, brigantine |
| Derrick | 1 x 8 x 6 | mast foot on the deck | for show | trawler |
| Air plant | 3 wide, 5 long | one pipe down to a vent in the bottom | nothing on top of Electrolyzer or Diffuser | all submarines |
| Ballast drive | 3 wide, 2 high, 4 long | pipe to the tanks, pipe to a vent in the side | needs the vent touching a tank | all submarines |
| Twin propeller drive | 9 x 4 x 7 | shaft each side through the stern | 32 RPM | all submarines |
| Submarine helm | 5 x 2 x 2 | floor behind the glass | three frequencies of its own | explorer, Nautilus, whale |
| Tower and hatch | 3 x 5 x 3 | ladder down a bulkhead | the ladder is the weakest block, 21 m | explorer |

The drives and plants ran inside the ships named; the cut-out schematics themselves were only built with build_model. [check]

## 6. Tools

All in `tools/`, Python, about one file per job.

**Worth adding to the mod**

1. **Hull from lines** (`yard/yard.py` Hull, `yard/sub.py` Body and shell). Input: half width, keel height and rail height at a few points along the length, plus block names for bottom, side, stripe and rail. Output: a closed curved hull with stairs and slabs where they fit. Every hull here came from it, from 6 to 10 numbers each. This is the piece the Book needs most: drawing curves block by block is where it struggles.
2. **Shoulders** (`sub.py`). Rounds the long edges of a straight hull with stairs and leaves vents clear.
3. **Leak finder** (`sub.py` leaks). Names the path the water takes, block by block. The check today only says that the cabin floods.
4. **Trim at speed** (`sub.py` balance). Works out the middle of the wet blocks against the propellers' height. Its sign was right for the submarines under water and its size within 4 degrees; at the surface it is 3 to 9 times too high, so use it only for diving. [game]
5. **Own link frequencies** (`yard.py` own_links). Gives each print a random pair of dye and wool.
6. **Parts and presets as data** (`yard/parts.py`, `yard/fleet.py`, `yard/variants.py`).

**Useful for us, not for the game**

7. **Sea trials** (`sea-trials/`). Places a schematic in the sea, fuels it, moves wheel, throttle, engine and dive computer, and logs depth, pitch, roll, speed, turn and flooding. Good for testing every later change to the Book's vehicles. `Links` lists every Redstone Link that is sending or listening, which shows the leftover copies of bug 16; `Cannon` shows what block data the Schematicannon keeps.
8. **Renderer** (`render/`), cutaways and comparison sheets (`yard/beforeafter.py`, `yard/sheet.py`).

## 7. Bugs found in the Book

| # | Bug | Seen | Suggested fix |
|---|---|---|---|
| 1 | The laid-out submarine prints its 7 Redstone Links with no frequency, so throttle and steering don't work | game | Set the three pairs in the layout |
| 2 | Same frequencies on every print: ships within 256 blocks drive each other | game | A random pair for each print |
| 3 | A printed Throttle Lever that is inverted starts at full ahead: the ship leaves when the engine is fuelled. build_model has no way to set the lever, so the laid-out submarine and every design here have it when built through the Book | game | Let build_model's wiring carry the lever's `State` and print 15, which is stop. Create's Schematicannon keeps the value: its own print routine returned `State: 15` |
| 4 | Speed of a ship with a screw is 50 to 70 % too high (7.2 promised, 4.3 measured; 12.2 and 8.2) because the check says water never limits a Submarine Propeller. For submarines it comes out 10 to 15 % too low | game | Multiply the push by 1 - speed / (0.3 x RPM), then set the drag again |
| 5 | First dive promised in 44 s, measured 2 min 15 s: the estimate starts with tanks a third full, but they are empty after a build. It also doesn't know that a tank takes only 324 mB/s from each pipe unless a vent touches the tanks | game | Give the first dive too, use the limit, add the vent and the faster pump to the layout |
| 6 | Sailing speed: 14 blocks/s promised, 4 to 7 measured | game | Use the hull's drag from section 3 |
| 7 | The check tells players to steer with the Winds & Weather Rudder | game | Remove that advice for boats |
| 8 | It doesn't know the High Seas Rudder on a Swivel Bearing: "nothing turns it" on three ships that do turn, "steers nothing" on the U-boat | game | Recognise wheel, cogwheels, bearing, glued rudder |
| 9 | Fore-and-aft sails without a High Seas Rudder sail backwards, unchecked | game | Add the check |
| 10 | The submarine layout claims copper's 85 m, but its weakest hull block is a Redstone Link rated 41 | check | Move the links inside |
| 11 | Decorative Valve Handles are reported as a broken drive | check | Ignore them when nothing is connected |
| 12 | An engine-driven water wheel for show is reported as two power sources on one network | check | Ignore |
| 13 | Tall funnels need Steam 'n' Rails' extension block above the first; with the plain block they turn ringed | check | Say so in the block notes |
| 14 | The Steering Wheel's angle limit and a water wheel's wood can't be set by build_model | check | Allow both |
| 15 | Removing a whole ship by command throws an error if it carries a tall funnel (Steam 'n' Rails). Breaking it by hand is fine | game | Not the Book's bug; worth knowing for ship removal tools |
| 16 | Pack bug, not the Book's: when a ship is assembled, a Linked Throttle Lever or Linked Analog Lever (Create: Connected) leaves an invisible copy where it was built, which keeps sending its last value. The steamer refitted with a Linked Throttle Lever printed at 15 never moved. The analog one leaves the same copy; whether that also holds a ship still wasn't tested | game | The land workshop's proposal: list both, and the Throttle Lever, in `data/sable/tags/block/silent_assembly_removal.json` (not run here). No design here uses either linked lever |

## 8. Proposed changes against today

| Today | Proposed | Why |
|---|---|---|
| One submarine box | Four submarine styles behind the same `submarine` option, each with colours and hull block | Same call for the Book, real shapes for the player, starts its first dive four times sooner |
| No boat layouts | A `boat` option with eight styles: launch, cruiser, trawler, narrowboat, longship, sloop, brigantine, steamer | The Book starts from something that is known to sail |
| Hull drawn block by block | A `hull` step in build_model that takes the lines | Own designs, not only presets |
| Every part drawn from memory | The 15 parts, placed by name | Rudder gear and ballast are easy to get wrong |
| One paragraph on boats | Section 3 as a boat and submarine guide, read only when asked for | Follows the rule that big references are a tool |
| Check errors 1 to 9 | Fixed first, since presets built on them would inherit them | |

A preset should stay a starting point: when the player describes their own boat, the Book uses the hull step and the parts, not the nearest preset. A player's own build is never swapped for one.

**Not known yet.** Whether Opus 5.6 at medium uses the hull step and parts well in real time: no model was asked to try. That is the test I would run next. No human has stood at any of these helms either; the tests moved the controls directly.

## 9. Before and after

In `before-after/`, same request, same angle, same distance.

1. `1-motor-boat.png`: "a small motor boat for two people with a little cabin": Opus 5.5 today, Opus 5.6 with today's tools, and the new cruiser. All three work. The gain is in the shape and the view ahead, not in speed: the Opus 5.6 boat is slightly faster.
2. `2-submarine.png`: "a submarine": today's layout and the explorer. Today's is 0.5 blocks/s faster.
3. `3-submarine-inside.png`: the same two cut open.
4. `4-submarine-styles.png`: today's box beside the Nautilus, U-boat and whale.

**No pair possible** for the longship, sloop, brigantine, paddle steamer, trawler and narrowboat. The Book has no layout for them and no saved answer to such a request exists. A fair "before" would need the live Book to be asked.
