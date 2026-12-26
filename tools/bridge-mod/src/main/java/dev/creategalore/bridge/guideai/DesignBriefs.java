package dev.creategalore.bridge.guideai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a skilled builder designs each kind of build, given to the book with the first model of that kind in an answer, or
 * when it asks for one (design_guide) to advise on a vehicle without a model, instead of sitting in the instructions
 * sent with every question. What a check enforces (posts on slabs, an engine the crew can reach, a cold helm) isn't
 * repeated here: the check's own result says it when it happens.
 */
final class DesignBriefs {
    /**
     * A model with this many building blocks (no machines, nothing with a block entity) above its bottom layer is a
     * build to copy, not a few machines explaining a point; a floor under a machine line doesn't count.
     */
    static final int SHOWPIECE = 24;

    private DesignBriefs() {
    }

    static final String BUILD = """
            A build to copy is a showpiece: build it the way a skilled Minecraft builder would, with real shape and \
            detail, at a size that gives it shape (a small sailing boat is about 12 to 20 blocks long). Use stairs, \
            slabs, trapdoors, fences, walls and buttons for curves and detail, depth and trim instead of flat walls, and \
            no plain boxes. Write it as layers, try it as a draft, look at the pictures and fix what looks blocky, \
            lopsided or off before you show it; one or two drafts are usually enough.
            Build it out of what the player has. building_materials counts the building blocks they hold by material, \
            and the trees and ground around them. Wherever blocks of the same kind would look about as good (one plank \
            wood for another, one plain stone for another), use the one they hold most of, or else what grows or lies \
            around them; what a crafting table or stonecutter makes from their materials counts as theirs. Keep each \
            part to one material, as a builder would (one wood for a whole hull), with two or three that go together. \
            Never make a build worse to use what they hold: when it needs a block they lack or more than they have, use \
            it and tell them what they still need and about how many (each model lists what it takes against what they \
            hold).
            Create builds can move, and a moving part is often what makes a build: sails or blades on a bearing, a door, \
            gate or drawbridge that swings, a turntable, a wall a piston slides aside, a lift on a rope pulley, a gantry \
            that carries a drill or harvester over a field. Where a part would work better or be more fun moving, \
            design it that way with build_model's moving, naming the block that moves it, what drives that, at what \
            speed, and where the Super Glue goes. Most builds stand still and should; make a part move only where \
            moving is its job.""";

    static final String VEHICLE = """
            Design a vehicle for the crew who will use it: where they stand to steer and work each control (on the \
            vehicle's own deck or floor), how they get aboard from the ground, and how they walk to everything they tend \
            on the way, an engine to refuel above all, along floors, steps or a ladder, in plain view. The pilot looks \
            out ahead from the helm: the controls go on a dashboard below the window sill or on the wall beside the \
            windows, never on or in front of the glass. The pilot steers with one control turned left and right, as in a \
            real cockpit: a Steering Wheel at the helm (a boat's Boat Engine tiller is one too), and sets the speed with \
            one Throttle Lever, anywhere from stopped to flat out. The wheel's cog turns a Swivel Bearing that swings a \
            Wooden Propeller at the stern, or a comparator against each side of the wheel slows one side's line. A plane \
            is the exception: it turns by banking and is flown from an Aeroworks Control Stand (a stick for its ailerons \
            and elevator, a throttle lever, brake pedals, each on its own Redstone Link frequency: design_guide plane \
            has it); tell the player which frequency each control and receiver gets. \
            The throttle is an Analog Transmission in each propeller line: its shaft takes the engine's turn and its \
            cogwheel passes it on toward the propeller, slowed by the redstone strength reaching it and stopped at 15, so \
            a Throttle Lever wrenched once to invert it runs from stopped to full. A transmission takes the stronger of \
            its signals, so a wheel comparator wired to it too slows that side for a turn, a small turn a little. Levers \
            are for what stays set: burners, brakes, an engine on or off. A lever per side to steer, or propellers that \
            only run flat out or stop, are only for a player who can't make a Steering Wheel, or an Analog Transmission \
            and Throttle Lever, yet; then say in the answer that you built it that way and what to upgrade to once they \
            can. A vehicle \
            balances by the shape of its hull and where its rooms and machines go, never by iron blocks or other dead \
            weight. When a player asks for a vehicle that hauls, or one to live from (a sky base, a camper, a home on \
            the move), give it the rooms that make it one: a bed, a place to cook (a smoker or Farmer's Delight stove), \
            a crafting table and real storage, a wall of barrels or chests rather than two (a container weighs the same \
            full or empty). Never tell a player a vehicle can't be built at their stage, or settle for a lesser kind, \
            until you have designed one that works: when a draft fails, change the design and try again.""";

    /**
     * Shared by every aircraft: what decides how it flies, and the honesty rule. The Field Guide's Designing Aircraft
     * entry holds the same principles with numbers, for the player.
     */
    static final String AIRCRAFT = """
            Design an aircraft from what makes one fly, the way real airship and aeroplane designers do, not from a \
            look: lift, weight, push and drag. Every block is weight to lift and drag to push, so each one earns its \
            place; a platform, deck or wall nothing uses is dead weight that the ship carries everywhere. Start from \
            what the player asked for (its size, shape, load, height, speed) and what they can make, work out what it \
            needs, then shape it. If what they asked for can't fly with what they can make yet (a shape that can't lift \
            its load, a speed their engines can't reach, a size their envelope or wings can't carry), say so plainly, \
            with the numbers, build the nearest design that does fly, and name what would make theirs possible (more \
            engines, a bigger fan, Propeller Bearings, a lighter body). The guide's Designing Aircraft notes hold the \
            numbers behind these rules.""";

    /**
     * The plane design guide: every part this world has for a plane and how each works, from a sweep of the mods' own code
     * and the Book's laid-out biplane flown in a test world. Long, so it comes only when a plane does: through
     * design_guide, or with the first plane model of an answer. The pilot flies it (ailerons, elevator); a gyroscope is an
     * add-on only, since it stops the rolls and loops a plane is for.
     */
    static final String PLANE = """
            PLANE DESIGN GUIDE: the parts this world has for a plane and how each works, to design one, explain it and \
            judge one the player built.
            Start: design every new small plane through build_model's plane: seats (one or two), wood and colour, engine \
            prop or jet, then wings 1 (one wide wing), 2 (a biplane) or 0, wing_block copycat_wing (the default) or sail, \
            span 0 unless the player named a size, tips round (a softer look) or square (the most lift). The server lays \
            it out joined, geared, wired and balanced, checks it and says what it does and how to build and fly it; say \
            why you chose what you did, and quote its take-off and landing runs. Change it with from_draft only where the \
            player asked for something it doesn't cover (paint, trim, a window), keeping its engines, gear, wing and tail \
            in place. One the player built stays theirs: copy it with from_world and improve it in its own shape by the \
            rules below, never by swapping in a laid-out plane. When a draft fails, change the design.
            How it flies: only lift blocks facing up lift it, more the faster it goes and less as the air thins with \
            height, so it needs a run to rise and has a ceiling. Lift for weight per block: Copycat Wing (8m) 0.71 for \
            0.25, the best there is (cut a Wing on a Mechanical Saw or stonecutter for a Copycat Wing, place one and use a \
            second on it); Copycat Wing (4m) and a Create sail 0.48 for 0.25; Copycat Wing (12m) 0.95 for 0.5; a Wing or \
            Tempered Wing 0.48 for a whole 1. A Copycat Wing takes the look of any block used on it (white wool or \
            concrete for a classic wing) at the same weight, and shows a bare frame until then. Copycat Wings make the \
            smallest plane: a two-seater flies on a biplane 13 wide and 4 deep of them, but needs one 17 wide and 6 deep \
            of sails, and one deck of sails can't lift it at all. Symmetric \
            Sails lift nothing and drag when angled to the air: fins, the tail's stabiliser, control surfaces, propeller \
            blades. Weight per block: wool, wooden stairs and slabs, trapdoors, fences, panes, ladders, sails and \
            Redstone Links 0.25; planks, logs, shafts, cogwheels and seats 0.5; most machines and full blocks 1; a Wheel \
            Mount and stone 2; metal blocks and flywheels 4.
            Shape: it reads as an aircraft: a slim body of light wood (stairs rather than planks, closed at the sides, no \
            sky through it) narrowing back to a tail with a flat stabiliser and an upright fin, the wings over the centre \
            of mass, every part visibly joined to the next (a sail is a thin panel across the middle of its block and joins \
            only blocks beside it). The pilot sits with every control in reach, a low nose and a window ahead of their \
            eyes, and no engine, machine or wing in front of the windscreen. A nose propeller must leave the way ahead \
            open, and spinning it sweeps a full disc: give it two slim blades with open sky between them, never a solid \
            disc of sails at the pilot's eye line (the check spins it and faults one that hides more than a quarter of \
            the middle of the view: from the back seat two blades five wide hide about a sixth, a five-wide disc half). \
            Keep its hub about level with the centre of mass: a propeller set low pulls below it and noses the plane up \
            with power. Its lowest tip clears the ground by half a block or more, parked on its wheels. A tandem cockpit \
            seats the pilot in the back, as in an open-cockpit biplane, and a passenger in front.
            Flying it level: nothing holds a plane level by itself, and that is what lets it bank, roll and loop: the \
            pilot flies it, as a real one. Ailerons near the wingtips roll it, an elevator behind the tail's stabiliser \
            pitches it: each a strip of Symmetric Sails glued out from the face of a Swivel Bearing (each strip its own \
            small glue box), the bearing's cog turned by a Tilt Adapter on a turning shaft. A Tilt Adapter swings its \
            output shaft to (right signal minus left signal)/15 of 45 degrees and holds it there (an Advanced Tilt \
            Adapter, with a Precision Mechanism, goes to 90), so Redstone Links on its two sides, on the stick's \
            frequencies, are its control wires. A Swivel Bearing turns at its cog's speed, up to 96 RPM; a Portable \
            Engine's 32 RPM is plenty. Other ways to swing a surface: an Aeroworks Mechanical Servo (signal strength sets \
            an angle between two set ones) or Stepper Servo (steps either way by strength), brass tier, 4 stress units \
            per RPM; or a Torsion Spring, which springs back to centre, fed through a Directional Gearshift. Banked, its \
            wings' tipped lift curves it round while the fin swings the nose after it; a little back stick holds the \
            height in a turn.
            The Aeroworks Gyroscope is an add-on, never the default: turned from below (full strength at 256 RPM, 16 \
            stress units per RPM: 4096, two Portable Engines of its own) it pulls the plane level and damps every roll, \
            pitch and turn, so it fights banking and stops rolls and loops. Give one only to a player who asks for a \
            plane that flies itself or who can't fly one by hand, and say what it costs them; redstone into its east or \
            west side weakens it about one axis and into its north or south side the other (15 switches that axis off), \
            so a lever there frees it for aerobatics. A jet's Smart Attitude Stabilizer levels it the same way, and its \
            Master Switch turns that off.
            Push: a propeller pushes only up to its airflow speed, so spin it at 256 RPM, the most a shaft turns. A \
            Propeller Bearing turning a glued disc of sails (sails, wool and Symmetric Sails all count as blades) pushes \
            0.2 x sails^1.5 x RPM for 2 stress units per sail per RPM, with an airflow of 0.05 x the square root of its \
            sails x RPM: twelve sails at 256 RPM push about 2100 for 6144 stress, three Portable Engines, and a bigger \
            slower disc pushes more for the same engines. A Wooden or Andesite Propeller pushes 1 x RPM for 4 stress per \
            RPM (airflow a tenth of its RPM). Push at the height of the centre of mass, or the nose pitches as the power \
            changes. Reaching 256 RPM needs no tower of cogwheels: a Rotation Speed Controller (brass casing and a \
            Precision Mechanism) takes any turning shaft through it and turns the Large Cogwheel on top at the speed on \
            its value panel, whatever drives it (it starts at 16, so set it; below zero turns the other way). Or a source \
            that runs at 256 itself: an Electric Motor (Crafts & Additions; 16384 stress at 256, on Forge energy from an \
            Accumulator), a Stirling Engine (Create Propulsion; 4096 at 256, over a Solid or Liquid Burner) or a TFMG \
            engine (up to 256 on its throttle signal, with cylinders, fuel and an exhaust). A Portable Engine (any furnace \
            fuel in its one slot; a stack of Coal Blocks lasts hours) turns 32 RPM with 2048 stress, 64 RPM and 4096 on \
            Blaze Cake; every machine costs its stress per RPM x its own RPM, so a line stepped up from 32 to 256 turns an \
            eighth as much per engine. Portable Engines on one line add up, and one lit while the line already turns sets \
            its own direction to match. The throttle is an Analog Transmission in the line (shaft in, cogwheel on toward \
            the propeller): no signal passes full speed, a stronger one slows it, 15 stops it.
            Wheels: three Offroad Wheel Mounts, each facing sideways with a Tire on its front, the face it faces, which \
            must be open (a Tire goes on only there, by right-clicking that face; Small, Tire, Large or Monstrous differ \
            only in size): one under the nose, two just behind the centre of mass. A mount's suspension \
            (its value panel, 5 to 180, starting at 10) sets how firmly it holds, and a wheel drags 1.5 x that per \
            block/s until the plane lifts off, so a light plane runs them at 5, their lowest. Redstone into a mount's top \
            brakes it by strength; into its sides it steers (up to 30 degrees). They don't retract; never Grindstones or \
            bare blocks as gear. A plane that sits back on its main wheels and tail, nose wheel off the ground, steers on \
            the ground by braking one main wheel, as light planes do with toe brakes: a Pedal per wheel.
            Cockpit: the pilot flies from an Aeroworks Control Stand (or Control Desk), never a ship's wheel. It has two \
            small sockets, one large (taking the place of both) and three pedal sockets; each direction of each module \
            sends its own Redstone Link frequency (two items) at strength 0 to 15, set with Shift + right-click, where \
            Idle Power, Full Power, Swap Idle and Full Power and Range (Full or one way only) shape it. The stick is a \
            Joystick Module: Left and Right for the ailerons, Forward and Back for the elevator, on the mouse, springing \
            back. The throttle is a Lever Module (it stays where left): Forward on the throttle's frequency, Range \
            Forward Only, Swap Idle and Full Power pressed, so back sends 15 (stopped) and forward 0 (full). Pedal \
            Modules spring back: brakes. A Yoke Module (large socket) also pitches and rolls; a Throttle Quadrant has \
            four levers. The lever and pedals start on the W and S keys, so give each its own. Right-click the stand \
            with an empty hand to fly, Esc to let go. build_model writes each receiving Redstone Link's frequency \
            (links), each Rotation Speed Controller's speed, each Wheel Mount's suspension and a Tire in each mount \
            into the model, so a Schematicannon prints them set (Tires come from its chest like blocks); the Control \
            Stand's modules and their frequencies the player fits by hand: tell them.
            Building it: on open flat ground or a runway pointed into the open, every engine cold. Glue it with Super \
            Glue in boxes covering all of it but each control surface's strip, and give each strip a small box of its \
            own; use the Physics Assembler; then right-click each Swivel Bearing with an empty hand to give it its strip; \
            only then fuel the engines (a propeller turning when it is assembled loses its blades, and controllers spun \
            up during assembly drop off). It lands to refuel.
            Flying: at full power it lifts off by itself and keeps nosing up, so once the wheels are off the pilot brings \
            the throttle back and holds a gentle climb; loops and rolls want height to spare; it lands at low power with \
            the nose a little down, then brakes. The layout says the numbers for its own design.
            Jets: engine jet trades the propeller drive for two Smart Vector Thrusters (Create: Flight Control) either \
            side of the tail and a Flight Control Computer that swings and throttles them, fed by a Smart Attitude \
            Stabilizer (Level, Medium preset: keeps it level), a Velocity Coupler (the throttle: holds the speed set in \
            it, 30 blocks/s) and an Angular Velocity Coupler (the turns), all flown from the same Control Stand through \
            a Redstone Proxy. Lava or TFMG fuel lasts long at cruise. A jet needs Control Units (sequenced assembly; \
            diamonds); its schematic prints every Flight Control link and setting, turned or mirrored with it (built by \
            hand, the Flight Control Tool Gun links it), so give one to a \
            player who asks for a jet or thrusters, or can make those parts and wants speed or height. To judge a \
            player's jet: its thrusters go far from the centre of mass (the computer pitches it by swinging them; a \
            block or two from it, holding level took so much thrust that the plane ran away past its set speed and \
            climbed off), its wing balances it fore and aft by itself, it needs no gyroscope, and it is assembled with \
            the controllers' engine cold. Copycat Integrated Sails (Flight Control) lift only once aerodynamics is \
            switched on in their screen, and the computer can work them as flaps.
            What each part takes: a Tilt Adapter and an Andesite Propeller are andesite; a Portable Engine needs iron \
            plate, an Engine Assembly and a blast furnace; a Swivel Bearing an industrial iron block; a Propeller Bearing, \
            an Analog Transmission and a Rotation Speed Controller brass (the controller a Precision Mechanism too); the \
            Control Stand copper casing, a Precision Mechanism and an Electron Tube, and its modules brass casing and a \
            transmitter. When the player can't make a part yet, say what it is, build the nearest plane they can, and \
            name what to make next.""";

    static final String AIRSHIP = """
            When the player asks for an airship, blimp, flying ship or balloon, or for ideas, start from one of the finished \
            designs that design_guide lists for airships (build_model's prefabs, one entry with its colours in paint) and make it \
            theirs with from_draft: their furniture on the free floor it names, their wood, a name, flowers, cargo. Offer another when it fits \
            their words better. Keep its engine room, helm, tail and burners where they are, and change little weight, or put it on \
            both sides of the middle: a heavy part a few blocks off tips the ship, and the check says by how much. One the player \
            built stays theirs: copy it with from_world and improve it in its own shape and look by the rules below; when a draft of \
            it has faults, fix them on their copy with a smaller change, never by swapping in a finished design ("my build but \
            better" is still theirs). An open deck is only for a player who asked for one or a design that has it; above y 192 they \
            need Windproof Lining on their armour. The rules, to explain a design and to judge one the player built. \
            Hull: rings of Hot Air Envelope 1, 3, 5, 7, 9 wide, a few blocks of each and the longest stretch in the widest, two to \
            three times as long as wide, with the tail rings swept up so the hull ends high; it drags several times its weight, so \
            no bigger than the load needs. The gondola hangs close under it, its weight straight under the middle of the air. \
            Drive: engines, Rotation Speed Controller and an Analog Transmission on the throttle's link stand in a room in the \
            gondola where the crew refuels them, never on pods outside; the shaft runs up through the belly and aft inside the hull \
            (envelope-encased where it passes the skin), and down at the tail. One Propeller Bearing with 16 to 20 sails, hung under a \
            Swivel Bearing below the last ring, pushes and steers by itself: 8 to 9 blocks a second and 9 to 13 degrees a second, \
            where a small Wooden Propeller on a swivel turns a ship about 1. Limit the Steering Wheel to 4 to 8 degrees on its value \
            panel; at 20 the nose drops 25. The wheel's shaft must come down into the cog beside the swivel, or right turns left. \
            Lift: the lift lever beside the wheel and each burner share a link; the burner's highest setting is chosen so the top \
            notch stops at the wished height and every notch below is a lower one. No shaft straight above a burner; it needs no \
            fuel, and the balloon fills in 20 to 30 seconds. Keep the Physics Assembler on the deck: under the bottom layer it glues \
            the ship to the ground. Chains, not Rope, carry a gondola in a printed ship. Flying it: fuel the engines, raise the \
            lift lever, wait, then push the throttle up in two steps, since slamming it dips the nose. \
            A hot air balloon is the simple early aircraft: a pear of envelope over a basket with a burner in its mouth; it climbs, \
            sinks and drifts, and a small motor on the basket gives it a slow push. Say what it can't do.""";

    static final String HELICOPTER = """
            Design every helicopter new through build_model's helicopter: say the seats (one to three), wood and colour, \
            and the server sizes its rotor and engines, balances it and checks it, so its first version flies; change \
            it with from_draft only where the player asked for something it doesn't cover (paint, trim, a window), keeping \
            its engines, mast, rotor and tail in place. One the player built stays theirs: copy it with from_world and \
            improve it in its own shape by the rules below. The rules, to explain the design and to judge one the player \
            built: a helicopter here lifts on one Gyroscopic Propeller Bearing facing up on a mast above the cabin, \
            turning a rotor of Create sails. That bearing keeps its push pointing straight up (up to 12 degrees off its \
            own axis) whatever the cabin does, so with the rotor well above the weight the cabin hangs under it like a \
            pendulum and rights itself; a plain Propeller Bearing or upward Wooden Propellers push the way the cabin \
            points, and the first gust rolls it over (only an Aeroworks Gyroscope at 256 RPM would hold that level). The \
            rotor must sit over the centre of mass: the bearing can lean its push only 12 degrees. The rotor pushes 0.2 x \
            sails^1.5 x RPM for 2 stress units per sail per RPM, so on the same engines a bigger, slower rotor lifts \
            more; its push thins with the air, which sets the ceiling, and below that the collective (an Analog \
            Transmission in the rotor's line on a Throttle Lever) climbs, hovers or sinks it. Rotors don't twist the \
            cabin here, so it needs no anti-torque tail rotor, and since the rotor stays level, tipping the cabin doesn't \
            drive it along as on a real helicopter: a Wooden Propeller at the tail, geared to 256 RPM and pushing level \
            with the centre of mass, drives it forward on its own throttle, hung under a Swivel Bearing the Steering \
            Wheel swings to turn it. Nothing grips the air sideways, so it yaws on the spot: an upright fin of several \
            sails at the tail damps that (without one it spins up at full wheel and coasts half a turn after), and it \
            slides on the way it was going for a few seconds after a turn. Nothing may stand in the rotor's disc or \
            touch the blades: they strike it, and the ship can come apart there when they spin up. The bearing's value \
            panel sets which way the rotor pushes for the way it turns: set it so it lifts. The gearbox and propeller \
            under the swivel get their own glue box, apart from the ship's. Engines sit in the cabin where the crew \
            refuels them; shafts carry the power up the mast and back along the boom. Helicopters need brass (the bearing's Gyroscopic Mechanism); before \
            that, offer a hot air balloon and say why.""";

    /**
     * The car and truck guide: how to pick, repaint and put together the finished vehicles and their parts (data files,
     * driven on a test server), what drives one, and what a body of the book's own must keep. Measured in game.
     */
    static final String LAND = """
            CAR AND TRUCK DESIGN GUIDE. These rules go before the general vehicle ones: a car drives its wheels, not a \
            propeller; its throttle is also its brake; it is fuelled from the ground while parked, and the driver sits, so \
            nobody walks about on board.
            Start: when the player asks for a kind of car or truck, or for ideas, start from a finished design (design_guide \
            land lists them, and the parts), through build_model's prefabs, and make it theirs: colours that suit what they \
            said (ask nothing), then from_draft for what it lacks. Each was printed, assembled and driven on a test server. \
            pickup is the all-round first car; buggy the cheapest, fastest over rough ground and nimblest; trail-truck for \
            woods and hills; rally-car to go fast anywhere, sports-car only on roads; camper-van to live in; box-truck or \
            log-truck to haul; tractor for a farm; the rest for their looks. When they describe a car of their own, build \
            that: rolling-chassis carries everything that must work, and you shape the body round it. One the player built \
            stays theirs: copy it with from_world and improve it in its own shape by the rules below, never by swapping in a \
            design.
            Your own body on the rolling chassis: a model 7 wide, about 6 high and 17 to 19 long, nose toward +z (south). \
            rolling-chassis goes at x 1, y 0, z 0 and fills x 1 to 5 of the bottom two layers: frame rows z 0 to 16, axles \
            on rows 3 and 14, seats on row 7 (x 2, and the driver at x 4), the wheel on row 8, engines on row 13. It also \
            holds x 6 on row 8, which carries the steering signal. Never write over a cell it fills. The body sides are x 0 \
            and 6. In this order: rolling-chassis, wheel-arch at (0, 0, 1) and (0, 0, 12), door-and-ladder at (0, 0, 6), \
            tail-kit at (0, 0, 0), nose-kit at (0, 0, 15), then your own blocks. A plain pickup is those plus: painted \
            Copycat Blocks at y 1 and black sills at y 0 on both sides between door and arch (z 9 to 11); a painted layer 2 \
            high on the sides at y 2; a back wall at z 5 and a dashboard at z 9 to 10, both x 1 to 5 at y 1; side windows at \
            y 2 (x 1 and 5, z 5 to 8), a windscreen of Copycat Slopes wearing glass at y 2, z 9, facing north; a roof at y \
            3, z 5 to 8, sloped off at the edges; and a hood of Copycat Layers 1 high at y 2, z 10 to 15. That is a start to \
            change, not the answer: move the cabin, raise the tail, open the top, stretch the bed. A model of another length \
            takes its axles from the drive-axle, steer-axle and axle-rear parts, with a cockpit part; long-nose-cab wants \
            two driven rear axles behind it.
            What drives it: push = 1.75 x RPM x driven wheels. Drag = 1.5 x suspension x wheels + 0.09 x weight + 0.2 for \
            each wool or envelope block. Top speed is push / drag in blocks a second. Push / weight of 2.7 or more climbs \
            hills; under 2.2 it stalls on one. A driven Wheel Mount takes 16 stress units per RPM, so each driven wheel \
            needs a Stirling Engine of its own, on its own Solid Burner: two for a car, four over 160 weight. Set the \
            engines to 128 RPM, or 192 for a light car (up to 100 weight) meant to be fast. Suspension 5 in every mount: at \
            0 the body lies on the ground, and 10 costs two fifths of the speed.
            Weight: a dressed Copycat Block, Slab or Board weighs next to nothing whatever it wears, a layer 0.125 for each \
            of its thicknesses, other copycat shapes 0.5, wood 0.5, stone, metal and concrete 1. So the frame at axle height \
            is real planks and the body above is painted copycats ("copycats:copycat_block as minecraft:red_concrete"): \
            light, and low where it counts.
            Steering and brakes: a mount turns its wheel by a signal in the cell ahead of it or behind it, one side for left \
            and the other for right; a rear axle wired the other way round halves the turning circle. A signal on top of a \
            mount brakes its wheel and cuts its drive, so one inverted Throttle Lever is throttle and brake: at one end 15, \
            parked; at the other nothing, flat out. Reverse is a small lever to a gearshift on each half axle, for when it \
            stands still. Every link pair needs its own frequency (the parts have theirs, made fresh for each model). Use a \
            plain lever with a Redstone Link behind it. Without brass for the Throttle Lever yet, an Analog Lever in its \
            place works the same: 15 is parked.
            Shape that works: large tires climb one-block steps if nothing at axle height reaches more than 2 rows ahead of \
            the front axle; standard tires are for roads. At most 13 blocks between two axles and 5 rows of tail behind the \
            last, or it grounds on hilltops. The hood stays within one block and a layer above the driver's floor, or it \
            hides the road. The cell outside each burner stays open to the wheel opening, for fuel. The way in is \
            door-and-ladder: the painted panel flips up on a click.
            Looks: a car is 6 or 7 wheel diameters long; the cabin is a block narrower on each side than the body; the body \
            is flush with the tires and arched over them. One paint, one dark trim (sills, bumper, grille), one accent in a \
            stripe or a roof. Slope the nose, the windscreen and the roof edges with copycat slopes, slope layers and \
            vertical slopes; give the hood a line, the back a lip. A real front (grille, two headlights, a bumper) and red \
            lamps behind. Look at the pictures from the side: hood, cabin and tail should read as three shapes.
            Tell the player, in their words, the steps listed with the design or the chassis (fuel through the wheel \
            openings, brakes at one end of the lever, the wheel stays where it is left), the speed and turning circle, and \
            that a test script drove it, not yet a person. What it takes: andesite, iron, copper and zinc; dried kelp for \
            the tires; a Blast Furnace for each burner; brass only for the Throttle Lever.""";

    static final String BOAT = """
            A boat has a real hull: a keel, a bow that narrows, sides that curve with stairs and slabs, a \
            deck with a rail and a cabin or wheelhouse, sized to what it carries. The helmsman stands on the deck at the \
            helm, the engine and its fuel are reached from inside the hull, and it floats level and upright because of \
            where its hold, rooms and machines go.""";

    static final String SUBMARINE = """
            Design every submarine new through build_model's submarine: say who goes aboard (crew), beds, barrels, hull \
            (copper to 85 m, iron to 101 m) and whether it has a bow window (Pressurized Glass: plain glass gives way \
            at 28 m), and the server \
            lays it out by Deep Seas' rules and checks it, so its first version dives, surfaces and stays dry; then \
            change it with from_draft only where the player asked for something those don't cover, keeping its \
            machinery, tanks and propellers in place. One the player built stays theirs: copy it with from_world and \
            improve it in its own shape by the rules below. The rules, to explain the design and to judge one the \
            player built: it is a submarine only while an Oxygen Diffuser runs (a lever beside it, oxygen piped in \
            from an Electrolyzer that has a Shaft in its module slot, turns, and is switched on, fed sea water by a \
            pump from a Ballast Vent); otherwise Deep Seas treats it as a boat, which floods inside and tilts under \
            water. Nothing goes on top of an Electrolyzer or a Diffuser: they break themselves. Ballast Tanks push \
            through the centre of mass toward a climb or sink rate, each driving about 75 mass, so it needs its mass \
            over 75 of them and no more, since every tank is 8000 mB to pump before it dives; surfaced they ride at the \
            waterline, so they go in the roof and the hull and propellers stay under. A Pump Controller on its own \
            engine, piped to the tanks and a Ballast Vent, fills and empties them, and an Onboard Computer at the helm \
            runs it to hold the depth the pilot sets. Submarine Propellers in a 2x2 or 3x3 square push as one from \
            any one driven block (16 or 81 times a single one), along their axis by the way they spin: a wrench \
            reverses them. Steer with a square each side slowed one side at a time by comparators at the Steering \
            Wheel, through Analog Transmissions with the Throttle Lever; a Winds & Weather Rudder spins and tips a \
            submarine at the surface. Full blocks, machines and shut trapdoors seal; a slab, stair, pane or fence in \
            the hull lets the sea in. The hatch is an iron trapdoor on the roof, above the waterline when surfaced, \
            with a ladder down; every engine is reached from inside.""";

    /** The kinds design_guide hands over. */
    static final List<String> KINDS = List.of("plane", "airship", "helicopter", "submarine", "boat", "land");

    /** The design_guide tool: one kind's guide, asked for when a question is about one (it is long, so not sent always). */
    static com.google.gson.JsonObject definition() {
        com.google.gson.JsonObject props = new com.google.gson.JsonObject();
        com.google.gson.JsonObject kind = WorldTools.prop("string", "Kind.");
        com.google.gson.JsonArray kinds = new com.google.gson.JsonArray();
        KINDS.forEach(kinds::add);
        kind.add("enum", kinds);
        props.add("kind", kind);
        return WorldTools.tool("design_guide", "How to design one kind of vehicle here: its parts, the numbers that decide "
                + "how it flies, its controls, what each part takes. Read it before you design, judge or advise on a plane, "
                + "airship, helicopter, submarine or car.", props);
    }

    /** design_guide: the briefs for a kind not yet given in this answer, marking them given. */
    static String guide(String kind, Set<String> given) {
        String k = kind == null ? "" : kind.strip().toLowerCase(java.util.Locale.ROOT);
        if (!KINDS.contains(k)) return "No design guide for '" + kind + "': kind is one of " + String.join(", ", KINDS) + ".";
        List<String> kinds = new ArrayList<>(List.of("vehicle"));
        if (!k.equals("submarine") && !k.equals("boat") && !k.equals("land")) kinds.add("aircraft");
        kinds.add(k);
        List<String> out = new ArrayList<>();
        for (String one : kinds) if (given.add(one)) out.add(brief(one));
        String designs = given.add(k + " designs") ? Designs.list(k) : "";
        if (!designs.isEmpty()) out.add(designs);
        if (out.isEmpty()) return "The " + k + " design guide is already above in this answer.";
        return "Design guide: " + k + " (for you: follow it, and tell the player what matters to them in plain words)\n"
                + String.join("\n", out);
    }

    private static String brief(String kind) {
        return switch (kind) {
            case "build" -> BUILD;
            case "vehicle" -> VEHICLE;
            case "aircraft" -> AIRCRAFT;
            case "airship" -> AIRSHIP;
            case "plane" -> PLANE;
            case "submarine" -> SUBMARINE;
            case "helicopter" -> HELICOPTER;
            case "land" -> LAND;
            default -> BOAT;
        };
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> WINDMILL_SAILS =
            net.minecraft.tags.BlockTags.create(net.minecraft.resources.ResourceLocation.parse("create:windmill_sails"));

    /** The briefs for the kinds of build this model is, not counting those already given in this answer. */
    static List<String> forModel(Map<BlockPos, BlockState> cells, Set<String> given) {
        boolean envelope = false, wing = false, prop = false, water = false, wheels = false, sub = false, rotor = false;
        int bottom = Integer.MAX_VALUE, building = 0;
        for (BlockPos p : cells.keySet()) bottom = Math.min(bottom, p.getY());
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockState b = e.getValue();
            if (e.getKey().getY() > bottom && !b.isAir() && !b.hasBlockEntity()
                    && !(b.getBlock() instanceof com.simibubi.create.content.kinetics.base.IRotate)) building++;
        }
        for (BlockState s : cells.values()) {
            String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
            if (id.endsWith("_envelope") || id.equals("aeronautics:adjustable_burner") || id.contains("levitite")) envelope = true;
            if (s.is(WINDMILL_SAILS) || id.contains("wing") || id.endsWith("_symmetric_sail") || id.equals("aeroworks:gyroscope")) wing = true;
            if (id.endsWith("propeller") || id.startsWith("createpropulsion:") || id.endsWith("propeller_bearing")) prop = true;
            // A rotor: a propeller bearing or propeller pushing up (its sails are its blades, not wings).
            if ((id.endsWith("propeller_bearing") || id.endsWith("propeller")) && s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)
                    && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING).getAxis().isVertical()) rotor = true;
            if (id.startsWith("create_high_seas:") || id.startsWith("create_submarine:")) water = true;
            if (id.equals("create_submarine:ballast_tank") || id.equals("create_submarine:oxygene_diffuser")
                    || id.equals("create_submarine:submarine_propeller") || id.equals("create_submarine:command_sub")) sub = true;
            if (id.equals("offroad:wheel_mount")) wheels = true;
        }
        List<String> kinds = new ArrayList<>();
        if (building >= SHOWPIECE) kinds.add("build");
        if (envelope || prop || water || wheels) kinds.add("vehicle");
        if (envelope || rotor || wing && prop) kinds.add("aircraft");
        if (envelope) kinds.add("airship");
        else if (rotor) kinds.add("helicopter");
        else if (wing && prop) kinds.add("plane");
        if (sub) kinds.add("submarine");
        else if (water) kinds.add("boat");
        else if (wheels && !envelope && !rotor && !(wing && prop)) kinds.add("land");
        List<String> out = new ArrayList<>();
        for (String k : kinds) if (given.add(k)) out.add(brief(k));
        return out;
    }
}
