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
            full or empty). \
            Fuel: a container beside an engine doesn't feed it. Portable Engines, Boat Engines and Solid Burners hold a stack \
            and are filled by hand or by a funnel, chute or hopper pointing into them. A Solid Fuel Thruster holds one item (a \
            Coal Block, about 13 minutes) and takes the next by itself only from a container at its intake, the cell on the side \
            it pushes toward (opposite the flame), and only with its hatch open: put a Barrel there, in the crew's reach. The \
            server prints the hatch open; placed by hand it starts shut, so tell the player to right-click each thruster once \
            with a Wrench. A liquid Thruster draws nothing from a tank: pipe the fuel into that same side through a turning \
            Mechanical Pump. \
            Way in: a player is 1.8 high and 0.6 wide. A door two high, a gap two high left open or a Fence Gate with nothing \
            above it lets them in, with steps or a ladder up to it; a trapdoor in a wall doesn't, open or shut (in a floor or a \
            roof, over a ladder, it is a fine hatch). No hand opens iron ones: take copper, wood or locometal, or put a button \
            on each side. Doors, trapdoors and gates follow any redstone signal beside them or in \
            the block they stand on, so keep a cell between them and every lever, throttle, comparator and link receiver that \
            is there for something else. \
            Physics Assembler: a click does nothing. The player holds right-click on it, pushes the mouse forward until its \
            lever is all the way over, and lets go. It is only a tool: once the vehicle is assembled, tell them to break it and keep it: the \
            vehicle stays whole, and any Physics Assembler placed on it later takes it apart or puts it together again. The \
            server balances every vehicle as it is without it, so nothing may be held on by it alone. \
            Never tell a player a vehicle can't be built at their stage, or settle for a lesser kind, \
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
     * The plane design guide: the finished planes, the parts the server puts planes together from, and what was measured
     * flying them, to pick one, change one, explain it and judge one the player built. Long, so it comes only when a plane
     * does: through design_guide, or with the first plane model of an answer. The pilot flies it; a gyroscope is an add-on
     * only, since it stops the rolls and loops a plane is for.
     */
    static final String PLANE = """
            PLANE DESIGN GUIDE
            Which way to go. The player's own plane stays theirs: copy it with from_world and improve it in its own shape by \
            the rules below. For a new one, start from a finished plane when its kind is what they asked for, or put one \
            together through build_model's plane when they want their own mix of wing, tail and colours. Adapt either to the \
            request: their colours first (body, trim and one bright accent), then from_draft for a window, a name, a chest. \
            Asked only for ideas, name three or four finished ones that differ. Never place wings block by block: a plane \
            flies on balance the server works out. Parts are for the player's own plane, or for a kind neither way gives.
            Finished planes and their parts go in with build_model's prefabs; the list with names, measured numbers and \
            colours follows this guide. A finished plane is already balanced: repaint it freely, but a block swapped for a \
            heavier one, or a wing moved, changes how it flies.
            build_model's plane: seats 1 or 2 (two sit in tandem, the pilot behind); wing sport (large moving tips, the \
            all-rounder), clipped (short, square, quick), round (the widest, gentle), swept (fast looks) or thin (slim, for a \
            biplane), and 'biplane' after its name puts a second wing on struts above: off the ground in a few blocks, slower to roll; tail \
            low (all-round), wide, small, split (two halves beside the fin) or arrow (swept halves); fin round, tall, swept or \
            square; boosters two Solid Fuel Thrusters under the wing, lit by a button; body and trim a full block each \
            (red_concrete, spruce_planks, white_wool), accent a dye for seat, stripes and tips. The server slides the wing \
            and tail until it balances and says how it will fly. More seats, a cabin or a jet: a finished plane.
            They come complete: cockpit fitted, keys and signals set, skins on, Tires in, glue on. The Schematicannon takes the \
            modules, skins and Tires from its chest like blocks. A copycat weighs next to nothing whatever it wears \
            (block or slab 0.01, layer 0.125, slope 0.5), so the plane looks solid and flies light; never swap skins for real \
            blocks.
            Tell the player, in this order: print on open flat ground with a clear run ahead; use the Physics Assembler (on \
            the cockpit's side); right-click each Swivel Bearing and the propeller's bearing with an empty hand; fuel the \
            engines last (any furnace fuel, a stack of coal blocks lasts hours; a Solid Fuel Thruster takes one coal block). Right-click the Control Stand with an empty \
            hand to fly: the mouse or WASD is the stick, R opens and V closes the throttle, Z and C brake the wheels, B lights \
            boosters, Esc lets go. Full throttle, pull back gently at about 20 blocks/s; bank and hold the stick back to turn; \
            loops and rolls only with 60 blocks of air below (a roll loses 30 to 35); land at low power on the main wheels.
            How a plane flies here: a wing's lift grows with speed and fades with height, and doesn't change with its angle, \
            so there is no stall. The speed at which it holds itself up is weight x 11 / (0.98 x lift). Aim it at 23 to 28 \
            blocks/s: a plane with too much wing holds itself up at 15, rears up at full power and tips over. If it climbs by \
            itself give it less wing or less throttle; if it won't loop give it more push (twice its weight), not more wing. \
            Lift sits within a third of a block of the centre of weight, and wing and tail together must resist about 3 blocks \
            behind it: less and it wanders, more and it won't pitch. The propeller's line is level with the centre of weight; \
            above it, power pushes the nose down.
            Lift and weight per block, facing up: Copycat Wing (12m) 0.95, (8m) 0.71, (4m) 0.48, a sail or Wing 0.48, each \
            weighing 0.25. A wing block pushes the way it faces: on edge as a fin it drags the plane round (120 degrees in one \
            climb). Symmetric Sails lift nothing and resist: fins, tails, moving tips, propeller blades. Weights: \
            wool, wooden slabs and stairs, fences, ladders, sails, links and encased envelope shafts 0.25; planks, cogwheels, \
            shafts and seats 0.5; most machines 1; a Wheel Mount and stone 2; metal blocks 4.
            Push: a Propeller Bearing gives 0.2 x sails^1.5 x RPM for 2 stress per sail per RPM and fades toward its airflow, \
            0.05 x the root of its sails x RPM. Twelve sails at 256 RPM push 2128 for 6144 stress, three Portable Engines, and \
            carry up to about 100 weight in loops. It pushes the same way whichever way it faces: keep the Rotation Speed \
            Controller at -256. Two slim blades, seven wide and two deep, leave the pilot's view open; hub blocks two deep need \
            a Honey Block between them. A copycat in the hub counts as the block it wears: in wool it is one sail more, and \
            engines at their limit stall, so give it concrete. A Solid Fuel Thruster pushes about 230 at any speed, full on or off, about 13 minutes \
            on the one coal block it holds. The throttle is an Analog Transmission: 15 stops it, no signal is full power, so a plane without \
            its cockpit set runs away when fuelled.
            Controls: each moving surface is a strip of Symmetric Sails on the face of a Swivel Bearing, glued to itself and to \
            nothing else; a fixed Symmetric Sail touching it sticks to it and it stops moving. A Tilt Adapter in a turning \
            shaft swings to 45 degrees times (one side's signal minus the other's)/15. One gearbox and one adapter work both \
            wing tips, opposite ways. Whole moving tips roll three times faster than a strip behind the wing; a tailplane that \
            moves in one piece beats a small elevator. A Redstone Link under a planks block or a full Copycat Block beside the \
            adapter works through it, so it all hides in the body (glass, slabs, slopes and stairs pass no signal).
            Cockpit: an Aeroworks Control Stand with a Joystick Module and a Lever Module in its two small sockets (the large \
            socket blocks both) and two Pedal Modules. Built by hand, Shift + right-click it to set each direction's two \
            frequency items, the same as on its receiver; the lever on a propeller plane sends 15 at rest and 0 pushed fully, \
            on thrusters 0 at rest. The pilot of two sits behind, and nothing solid stands ahead of their eyes (1.3 above the \
            seat's floor).
            Wheels: two Wheel Mounts just ahead of the centre of weight with a skid under the tail, or two just behind it and \
            small ones at the nose, suspension 5 (a wheel drags 1.5 x that per block/s). A signal into a mount's top or back \
            link brakes it, and braking one steers on the ground. The Physics Assembler goes on a wall, never on the ground: \
            there it takes hold of the ground's block and nothing else.
            Looks: keep it short (18 to 21 long); round the nose and slope the canopy; taper or sweep the wing; step the fin \
            backwards; trim on the nose and one band near the tail, the accent on tips; hide engines and shafts inside, with a \
            hatch to fuel each engine from the ground.
            The Aeroworks Gyroscope is never on a plane unless the player asks for one that flies itself: it stops rolls and \
            loops. Offer the private jet for that: its Flight Control Computer holds speed and keeps it level, the stick turns \
            it flat, the throttle is its height, and it burns lava.
            What parts take: Tilt Adapters are andesite; a Portable Engine needs iron plate, an Engine Assembly and a blast \
            furnace; a Swivel Bearing an industrial iron block; the Propeller Bearing, Analog Transmission and Rotation Speed \
            Controller brass; the Control Stand copper casing, a Precision Mechanism and an Electron Tube, its modules brass \
            casing and a transmitter; the private jet Control Units (diamonds) and platinum. A plane is a brass-age build: when the player \
            can't make a part yet, show the plane anyway and say what to make first.""";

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
            A ship pushed by Solid Fuel Thrusters needs a Barrel at each one's intake (the cell on the side it pushes toward) and its \
            hatch open, or each burns one item and stops. \
            Lift: the lift lever beside the wheel and each burner share a link; the burner's highest setting is chosen so the top \
            notch stops at the wished height and every notch below is a lower one. No shaft straight above a burner; it needs no \
            fuel, and the balloon fills in 20 to 30 seconds. Keep the Physics Assembler on the deck: under the bottom layer it glues \
            the ship to the ground. Chains, not Rope, carry a gondola in a printed ship. Flying it: fuel the engines, raise the \
            lift lever, wait, then push the throttle up in two steps, since slamming it dips the nose. \
            A hot air balloon is the simple early aircraft: a pear of envelope over a basket with a burner in its mouth; it climbs, \
            sinks and drifts, and a small motor on the basket gives it a slow push. Say what it can't do.""";

    /**
     * The helicopter guide: how to pick, recolour and put together the finished helicopters and their parts (data files,
     * flown on a test server), what makes one fly, and what a changed one must keep. The numbers were measured in flight.
     */
    static final String HELICOPTER = """
            HELICOPTER DESIGN GUIDE. These rules go before the general vehicle ones: a helicopter here is flown with a \
            Lectern Controller (W, A, S, D) and one Throttle Lever for height, not a Steering Wheel.
            Start: a new helicopter starts from a finished design or from parts, both listed below, put into the model \
            with build_model's prefabs. Every one flies as it comes. Pick from what the \
            player says: scout when they only want a helicopter (half the materials of the big ones), \
            rescue to carry people, camper to live in, crane for a working machine, gunship for its looks. Make it \
            theirs: paint it (choose colours that suit what they said), then change it with from_draft where they want \
            something it lacks (a chest, a window, a stripe). When none of them is what they describe, put one together \
            from parts, or shape your own hull round engine-deck, height-hold, rotor-28 and tail. A helicopter the \
            player built stays theirs: copy it with from_world and improve it in its own shape by the rules below, never \
            by swapping in a design.
            Parts: all helicopter parts share one zero, the cabin floor under the mast, nose toward -z. Give every part \
            the same x, y and z and they meet; x 7, y 1, z 11 in a model 15 x 10 x 29 fits them all, the finished \
            designs too. One paint line suits every part: one dye, wood or block id for each group (main=blue, \
            trim=minecraft:dark_oak_planks). Doors, seats and boilers only come in dyes, so with a wood or block for a \
            group change those by name (create:red_seat=create:brown_seat). A heavy block such as brass also replaces a \
            few real ones and adds up to 20 in weight. Each helicopter needs one cockpit, a body, engine-deck, \
            height-hold, rotor-28, a boom, tail and something to stand on, written in that order (a later part covers an \
            earlier one). Four sets that flew: cabin (cabin-section at z - 4, z + 1 and z, cockpit-glazed, tail-cone, \
            cowl, engine-deck, height-hold, rotor-28, boom-round, tail, skids: 17 blocks/s, climbs 5.6); bush \
            (cabin-section at z + 1 and z, cockpit-bubble, tail-cone, engine-deck, height-hold, rotor-28, boom-lattice, \
            tail, skids: 17.4, climbs 7.1); slim (body-slim, cockpit-tandem, cowl, engine-deck, height-hold, rotor-28, \
            boom-round, tail, skids-slim, stub-wings: 18, climbs 4.4); crane (spine, cockpit-bubble at z - 1, \
            crane-legs, cargo-pod, engine-deck, height-hold, rotor-28, boom-round, tail: 18, climbs 7.8). Bush and crane may come out under 175: see Weight.
            How it flies: six Portable Engines turn one Rotation Speed Controller at 128 RPM, and that one line drives \
            everything. A Gyroscopic Propeller Bearing turns the main rotor and keeps the cabin hanging level under it. \
            The bearing stands on a small head on a Swivel Bearing: W and S tilt the head 22.5 degrees forward or back, \
            the bearing cancels the first 12, and the rest pulls the craft along while the cabin stays level. Two tail \
            rotors push against each other all the time and A or D stops one, which turns it. The Throttle Lever asks \
            for a height, 8 blocks a notch from y 80 to y 200; an Altitude Sensor takes the present height off that and \
            the rest is the lift, so it climbs there and stays. It sinks about 28 blocks while it picks up speed and \
            climbs back: tell the player to leave that much room under them. All of them stay within 3 degrees of level \
            and turn 11 to 22 degrees a second, slowest at full speed.
            When you change one or judge one:
            Weight: about 178 climbs 6 blocks/s, 200 climbs 4.5, 230 climbs 2 and does 10 instead of 18, 282 never \
            leaves the ground. Below 175 the rotor lifts it near sea level with the lever at zero, so it takes off alone \
            and can't land: bring a light one to 178 by putting real metal blocks (1 each) in place of dressed copycats \
            round the mast. A dressed Copycat Block or Copycat Slab weighs 0.01 whatever it wears, a slope layer \
            0.125 for each layer, other copycat shapes 0.5, wool 0.25, planks and logs 0.5, metal and stone 1 or more. \
            So the skin is copycats and only what must work is real.
            Balance: the centre of mass belongs 0.15 to 0.5 blocks behind the mast. 0.3 ahead of it one did 21 blocks/s \
            but sank 35; 0.75 behind, another did 15.6 with its nose 5 degrees up. So what you add ahead of the mast \
            needs its like behind it. Shift it by changing a floor plate from the real block to a Copycat Block wearing \
            the same block, or back: it looks the same. Never dead weight.
            Keep empty: the rotor's disc and the row under it (a blade that touches a block tears the tail off), and the \
            cells round the head above the roof, which swing when it tilts.
            The line: the gearshift that sets the lift rides on the head, after the Swivel Bearing. Before it, every \
            change of lift would make the swivel forget its angle limit and tip the rotor over. The tilt is a plain Tilt \
            Adapter through a chain pair that halves it; an Advanced Tilt Adapter loses its angles when it is printed. \
            No Redstone Link, dust or lever beside the Gyroscope: it takes a signal on its side as an order to lean. \
            Rotors don't twist the cabin here, so the tail rotors are only for turning. A rotor pushes 0.2 x sails^1.5 x \
            RPM for 2 stress units per sail per RPM.
            The crew: every engine has an open face the player can reach from the cabin, the ground or a roof they can \
            climb to, and so has the Swivel Bearing, which takes one empty-handed click after assembly.
            Looks: five shapes, each with its own outline from the side: nose, cabin, engine cowl, boom, tail. Slope the \
            nose, the roof edges, the belly and the cowl with copycat slopes. Three colours: main, a trim band, a dark \
            belly, and one bright accent on the blade tips. Cover the machinery completely or show all of it on purpose. \
            Four slim blades, not a disc.
            Tell the player, in their words, the steps that matter: print it on open, flat ground; use the Physics \
            Assembler; click the Swivel Bearing by the mast once with an empty hand; fuel all six engines last; raise \
            the lever a notch at a time; right-click the Lectern Controller from the seat beside it, W and S forward and \
            back, A and D to turn; come down a notch at a time, and make the first flight a low one over open ground. \
            For speed, climb and height quote the figures of the design or set you started from: the check reads climb \
            and ceiling too high for these.
            What it takes: brass for the bearing's Gyroscopic Mechanism and the speed controller, a Precision Mechanism, \
            an industrial iron block for the Swivel Bearing, Copycats, and six Portable Engines. A player who only lacks \
            a part or two still gets the helicopter, with what to make first (set for_later). One without brass yet: \
            offer a hot air balloon now, and say what to make next for the helicopter.""";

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
            said (ask nothing), then from_draft for what it lacks. Each drives as it comes. \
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
            y 2 (x 1 and 5, z 5, 6 and 8; the doors fill row 7, and x 0 and 6 stay empty there from y 1 up), a windscreen of Copycat Slopes wearing glass at y 2, z 9, facing north; a roof at y \
            3, z 5 to 8, sloped off at the edges; and a hood of Copycat Layers 1 high at y 2, z 10 to 15. That is a start to \
            change, not the answer: move the cabin, raise the tail, open the top, stretch the bed. A model of another length \
            takes its axles from the drive-axle, steer-axle and axle-rear parts, with a cockpit part; long-nose-cab wants \
            two driven rear axles behind it.
            What drives it: push = 1.75 x RPM x driven wheels. Drag = 1.5 x suspension x wheels + 0.09 x weight + 0.2 \
            for each wool or envelope block. Top speed is push / drag in blocks a second. Push / weight of 2.7 or more \
            climbs hills; under 2.2 it stalls on one. A driven Wheel Mount takes 16 stress units per RPM, so each \
            driven wheel needs a Stirling Engine of its own, on its own Solid Burner: two for a car, four over 160 \
            weight. Write its speed with it: createpropulsion:stirling_engine[facing=east]{DualRowValue:2} is 128 RPM, \
            3 is 192 for a light car (up to 100 weight) meant to be fast, a minus turns it the other way, and left out \
            it runs at 256. Suspension 5 in every mount: at 0 the body lies on the ground, and 10 costs two fifths of \
            the speed. A mount you write gets 5 and a standard Tire by itself; for a large one, or on a car of the \
            player's set otherwise, write \
            offroad:wheel_mount[facing=west]{ScrollValue:5,CurrentStack:{id:"offroad:large_tire"}}.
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
            door-and-ladder: a real door two high, set one block in, with the ladder's column in front of it open.
            Looks: a car is 6 or 7 wheel diameters long; the cabin is a block narrower on each side than the body; the body \
            is flush with the tires and arched over them. One paint, one dark trim (sills, bumper, grille), one accent in a \
            stripe or a roof. Slope the nose, the windscreen and the roof edges with copycat slopes, slope layers and \
            vertical slopes; give the hood a line, the back a lip. A real front (grille, two headlights, a bumper) and red \
            lamps behind. Look at the pictures from the side: hood, cabin and tail should read as three shapes.
            Tell the player, in their words, the steps listed with the design or the chassis (fuel through the wheel \
            openings, brakes at one end of the lever, the wheel stays where it is left), and about how fast it goes \
            and how tightly it turns. What it takes: andesite, iron, copper and zinc; dried kelp for \
            the tires; a Blast Furnace for each burner; brass only for the Throttle Lever.""";

    static final String BOAT = """
            When a player asks for a boat or for ideas, start from the finished design below that fits, paint it their \
            way and make it theirs; the parts go on a hull you draw yourself or on the player's own: send the hull \
            first, then put the parts in with from_draft, where each replaces the hull cells it stands in. A boat has a \
            real hull. Draw its lines first (a keel, a bow that narrows over 4 to 6 blocks, 1, 3, 5, then 7 wide, sides that \
            curve with stairs and slabs), then the deck with its rail, the machinery, and the cabin or wheelhouse last, \
            sized to what it carries. Three colours read best: a dark or red bottom up to the waterline, one main \
            colour, one pale line at the rail. Floating: each outside hull block under water lifts 10.5, each dry cell \
            inside the hull 16.5, and one unit of mass weighs 11, which gives the waterline before you build. Keep the \
            weight low and on the centre line. A Boat Engine is throttle, tiller and propeller in one, and enough up to \
            about 400 mass. It gives full thrust while the water stands within 0.2 of a block of the bottom of its cell \
            and none 1.7 below that, so its cell goes in the layer the water reaches, one block behind the transom. The \
            helmsman stands level with the bottom of that cell, two blocks ahead of it, eyes 1.6 higher: what lies ahead \
            at that height is open or glass. It pushes in proportion to mass: 65 mass made 17.6 blocks/s, 282 made 16.4. \
            A tall boat lifts its bow 10 to 12 degrees at full throttle, a long low one stays flat. A heavier ship takes \
            a screw in the stern (Submarine Propellers in a 3x3 square, wholly under water, from Portable Engines in the \
            hold) with a wheel and rudder. A Submarine Propeller stops pushing at 0.3 blocks/s for each RPM: 9.6 at 32 \
            RPM, 19 at 64. The rudder that works here is a Steering Wheel, an odd number of encased cogwheels in a row \
            under the deck, a Swivel Bearing facing down outside the stern, and High Seas Rudder blocks glued to it and \
            to each other, never to the hull; the player right-clicks the bearing once after assembling, and it turns \
            the ship 4 to 14 degrees/s. Never a Winds & Weather Rudder: it spins a ship round and tips it. Paddle and \
            water wheels are for the look; they push nothing. Sails: tell the player to expect 3.5 to 7 blocks/s with \
            the wind behind, about 4 across it and 1 into it, and offer a small Boat Engine as well. 6 to 13 canvas \
            blocks pull as hard as any number. Square sails pull best with the wind behind, a third of that from the \
            side, nothing past 120 degrees off it. A mainsail and jib pull best from the side and stop at 140, and need \
            one High Seas Rudder block aboard, or they drive the ship backwards.""";

    static final String SUBMARINE = """
            When a player asks for a submarine or for ideas, start from the finished design below that fits: they dive, \
            hold depth, surface and stay dry as they come. Paint it their way and make it theirs with from_draft (beds, \
            barrels, a workshop on its free floor), keeping its machinery, tanks and propellers in place. One the player \
            built stays theirs: copy it with from_world and improve it in its own shape by the rules below; the parts \
            can go into it, or into a hull you draw first, with from_draft. The rules, to explain a design, to draw one \
            of your own and to judge one the player built. \
            It is a submarine only while an Oxygen Diffuser runs (a lever beside it, oxygen piped in from an \
            Electrolyzer that has a Shaft in its module slot, turns, and is switched on, fed sea water by a pump from a \
            Ballast Vent); otherwise Deep Seas treats it as a boat, which floods inside and tilts under water. Nothing \
            goes on top of an Electrolyzer or a Diffuser: they break themselves. Hull: one layer of full blocks \
            everywhere, machines and shut trapdoors seal too; a slab, stair, pane or fence in the hull lets the sea in, \
            so shape it with slabs and stairs only outside that layer. TFMG Rebar Concrete holds to 234 m and comes in \
            every dye with stairs and slabs; iron holds to 101 m, copper to 85, planks to 44, plain glass and Sea \
            Lanterns to 28; windows are Copper or Iron Pressurized Glass. Ballast Tanks push through the centre of mass \
            toward a climb or sink rate, each driving about 75 mass, so it needs its mass over 75 of them and no more, \
            since every tank is 8000 mB to pump before it dives; surfaced, the sea comes to the middle of the tanks, so \
            they go high in the hull and the propellers stay under. A Pump Controller on its own engine at 128 RPM, \
            piped to the tanks and to a Ballast Vent that touches a tank, fills and empties them: the first dive then \
            starts after 30 seconds, and without a vent touching the tanks after two minutes. An Onboard Computer at the \
            helm runs it to hold the depth the pilot sets. Submarine Propellers in a 2x2 or 3x3 square push as one from \
            any one driven block (16 or 81 times a single one), along their axis by the way they spin: a wrench reverses \
            them. Put them level with the middle of everything under water, tower included, or it pitches at speed; they \
            stop pushing at 0.3 blocks/s for each RPM. Steer with a square each side slowed one side at a time by \
            comparators at the Steering Wheel, through Analog Transmissions with the Throttle Lever: 17 to 27 degrees/s. \
            A High Seas Rudder glued under a Swivel Bearing at the stern looks right on a patrol boat but turns only 9; \
            never a Winds & Weather Rudder, which spins and tips it at the surface. Printed over open water it hangs in the air \
            until it is assembled, its hatch many blocks up, so tell the player how to get in: print it beside a dock or a \
            shore, a block of water between, and stack Scaffolding up to the hatch a block clear of the hull (touching, it \
            catches the hull as it drops and lays it over). The hatch is a copper trapdoor (iron ones open to no hand) on top \
            of a tower, above the waterline when surfaced, facing as the ladder under it does, or no one climbs out over its \
            rim. It is shut before the Electrolyzer goes on and whenever the air is on: open, even above the water, it lets \
            the sea fill the cabin. A Copycat Ladder clad in hull material (a plain one gives way at 21 m) leads up outside \
            from the middle of the hull, since it floats about 3 blocks higher until the air is on. Every engine is reached \
            from inside.""";

    /**
     * Create machines that move items: what a belt line stands or falls by, and the halls build_model lays out. Handed over
     * by design_guide, or with the first model of a question whose funnels meet belts. Every number was run with real items.
     */
    static final String MACHINE = """
            Start a new machine from build_model's hall: name a design, or design line with your own stations, and \
            the server lays out the belts, drive, funnel filters and a building in a style (foundry brick, mill \
            timber, brassworks deepslate; add saw or gable for the roof, as in mill saw); then change it with \
            from_draft only where the player asked for something else. drive is water (Water Wheels behind it, for \
            early on) or engine (a Portable Engine, which takes a sequenced assembly line to make). Designs: \
            smelt_and_cook (one mixed store in, one out: ores blasted, food smoked), kiln, smokehouse, laundry, \
            ore_works (crush and wash), bakery, brass_works, alloy_works, press_works, storage_sorter, mechanisms \
            (precision mechanisms), glasshouse_wheat, _carrots, _potatoes, _beetroots. A line starts with load, \
            crush, mix or heat_mix, goes through wash, blast, smoke, haunt, press, sort and buffer in any order and \
            ends in store; crush and each air take 8 blocks, the rest 4, 28 at most. takes says what a funnel lets \
            through: item ids, #tags or what can be done with the item (smeltable, smokable, washable ...), with ! \
            for not; in sort each entry is one store. amount is how many at once, 0 the usual. A machine the player \
            built stays theirs: improve it by the rules below, and set its Brass Funnels with filters, whose takes \
            and amount read the same.
            Belts: a funnel feeds a belt only from on top of it (a belt funnel over the belt, its back to the \
            store); one level beside the belt drops the items on the floor. pushing puts items on the belt, pulling \
            takes them off. A belt runs into another belt or a basin by itself, but into a store only through a \
            funnel over its last block. Along x a belt runs east at negative speed, along z south at positive. A \
            belt is 20 blocks at most.
            Amounts: a Brass Funnel hands out up to 64 at once, an Andesite Funnel one at a time (150 a minute). \
            Fans treat 16 as fast as 1 and 64 four times slower, about 7.6 s for 16, so set funnels that feed a fan \
            to 16 and keep them in the air that long: blow along the belt, not across it (across treats one block), \
            six blocks at 16 RPM. A fan reaches 3 blocks plus one for every 15 RPM. A press does 13 a minute at 32 \
            RPM and a mixer 17, faster with more RPM; a second press behind the first on one belt adds nothing, \
            since the belt waits until the first has done the batch. Crushing wheels are fastest fed 64 at once, so \
            put a store between them and a fan.
            Air: lava blasts, a campfire smokes, water washes, soul fire haunts; bars hold lava and water back and \
            let the air through. Blasting burns up everything it can't smelt, so a filter lets only smeltable \
            !smokable near it; the other airs leave what they can't treat alone, so they can follow each other. \
            Smelting here gives off smoke that blows up when it gathers: give the tunnel a chamber three blocks \
            high, a flue open to the sky and Filter Frames in its foot, eight of iron for a full belt.
            Stores: a sorter needs a way out for what fits no filter, or it jams. A basin needs a store and hopper \
            of its own for each ingredient, or the first fills it. A harvester only cuts the way it faces, and two \
            Portable Storage Interfaces meet with one free block between them, not touching.
            House a machine: a floor, bays between posts, windows onto the moving parts, its engine reached from \
            outside.""";

    /** The kinds design_guide hands over. */
    static final List<String> KINDS = List.of("plane", "airship", "helicopter", "submarine", "boat", "land", "machine");

    /** The design_guide tool: one kind's guide, asked for when a question is about one (it is long, so not sent always). */
    static com.google.gson.JsonObject definition() {
        com.google.gson.JsonObject props = new com.google.gson.JsonObject();
        com.google.gson.JsonObject kind = WorldTools.prop("string", "Kind.");
        com.google.gson.JsonArray kinds = new com.google.gson.JsonArray();
        KINDS.forEach(kinds::add);
        kind.add("enum", kinds);
        props.add("kind", kind);
        return WorldTools.tool("design_guide", "How to design one kind of build here: its parts, their numbers, what "
                + "each takes. Read it before you design, judge or advise on a plane, "
                + "airship, helicopter, submarine, boat, car or Create production line.", props);
    }

    /** design_guide: the briefs for a kind not yet given in this answer, marking them given. */
    static String guide(String kind, Set<String> given) {
        String k = kind == null ? "" : kind.strip().toLowerCase(java.util.Locale.ROOT);
        if (!KINDS.contains(k)) return "No design guide for '" + kind + "': kind is one of " + String.join(", ", KINDS) + ".";
        List<String> kinds = new ArrayList<>(k.equals("machine") ? List.of() : List.of("vehicle"));
        if (!List.of("submarine", "boat", "land", "machine").contains(k)) kinds.add("aircraft");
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
            case "machine" -> MACHINE;
            default -> BOAT;
        };
    }

    static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> WINDMILL_SAILS =
            net.minecraft.tags.BlockTags.create(net.minecraft.resources.ResourceLocation.parse("create:windmill_sails"));

    /** The briefs for the kinds of build this model is, not counting those already given in this answer. */
    static List<String> forModel(Map<BlockPos, BlockState> cells, Set<String> given) {
        boolean envelope = false, wing = false, prop = false, water = false, wheels = false, sub = false, rotor = false, line = false;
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
            // Its screw alone doesn't make a ship a submarine: a steamer has one too.
            if (id.equals("create_submarine:ballast_tank") || id.equals("create_submarine:oxygene_diffuser")
                    || id.equals("create_submarine:command_sub")) sub = true;
            if (id.equals("offroad:wheel_mount")) wheels = true;
            if (s.getBlock() instanceof com.simibubi.create.content.logistics.funnel.BeltFunnelBlock) line = true;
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
        if (line && !kinds.contains("vehicle")) kinds.add("machine");
        List<String> out = new ArrayList<>();
        for (String k : kinds) if (given.add(k)) out.add(brief(k));
        return out;
    }
}
