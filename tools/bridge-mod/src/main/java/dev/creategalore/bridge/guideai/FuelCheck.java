package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import dev.creategalore.bridge.ThrusterHatchSchematics;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Whether a vehicle's thrusters and engines get the fuel that stands beside them. A Solid Fuel Thruster holds one item. With
 * its hatch open (a right-click with a Wrench, shut when placed) it takes the next from a container at its intake, the one
 * cell on the side it pushes toward, opposite the flame; a funnel, chute or hopper there feeds it with the hatch shut
 * too. A liquid Thruster has its inlet on the same side and draws nothing by itself: a pump has to push the fuel in.
 * Portable Engines, Boat Engines and burners never draw from a container.
 */
final class FuelCheck {
    private static final String THRUSTER = ThrusterHatchSchematics.THRUSTER.toString();

    private FuelCheck() {
    }

    static boolean isSolidThruster(BlockState s) {
        return s != null && id(s).equals(THRUSTER);
    }

    /** The one cell a Create Propulsion thruster takes fuel from. */
    static BlockPos intake(BlockPos p, BlockState s) {
        return p.relative(s.getValue(BlockStateProperties.FACING));
    }

    /** A block that holds items and hands them to machines. */
    static boolean isStore(BlockState s) {
        if (s == null) return false;
        String id = id(s);
        return !id.contains("ender_chest") && List.of("barrel", "chest", "vault", "crate", "shulker_box").stream().anyMatch(id::contains);
    }

    /** A block that puts items into the machine beside it. */
    static boolean isFeeder(BlockState s) {
        if (s == null) return false;
        String id = id(s);
        return id.contains("funnel") || id.contains("chute") || id.endsWith(":hopper");
    }

    /** Opens the hatch of every Solid Fuel Thruster with a container at its intake: how the model's schematic prints it. */
    static void openHatches(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        cells.forEach((p, s) -> {
            if (!isSolidThruster(s) || !isStore(cells.get(intake(p, s)))) return;
            CompoundTag open = new CompoundTag();
            open.putBoolean(ThrusterHatchSchematics.HATCH, true);
            wiring.add(Wiring.data(p, open));
        });
    }

    /** Adds what stops its fuel arriving; {@code stays}: it stays out for long (a ship), so fuel has to last under way. */
    static void check(Map<BlockPos, BlockState> blocks, boolean stays, List<String> faults, List<String> notes) {
        List<String> open = new ArrayList<>(), shut = new ArrayList<>(), unknown = new ArrayList<>(), alone = new ArrayList<>();
        Set<BlockPos> misplaced = new HashSet<>();
        Map<String, String> beside = new TreeMap<>();
        for (BlockPos p : blocks.keySet().stream().sorted().toList()) {
            BlockState s = blocks.get(p);
            String id = id(s);
            if (isSolidThruster(s)) {
                BlockPos in = intake(p, s);
                BlockState at = blocks.get(in);
                if (isStore(at)) {
                    String pair = xyz(p) + " from the " + name(at) + " at " + xyz(in);
                    (!BlockData.known() ? unknown : BlockData.at(p).getBoolean(ThrusterHatchSchematics.HATCH) ? open : shut).add(pair);
                } else if (!isFeeder(at)) {
                    alone.add(xyz(p));
                    for (Direction d : Direction.values()) {
                        BlockPos q = p.relative(d);
                        if (!isStore(blocks.get(q)) || feedsAnother(blocks, q) || !misplaced.add(q)) continue;
                        faults.add("the Solid Fuel Thruster at " + xyz(p) + " takes nothing from the " + name(blocks.get(q)) + " at " + xyz(q)
                                + ": its only intake is the side it pushes toward, opposite its flame. Put the container at " + xyz(in)
                                + ", or move it off the thruster if it is only cargo");
                    }
                }
            } else if (id.equals("createpropulsion:thruster") || id.equals("createpropulsion:liquid_vector_thruster")) piped(blocks, p, s, faults);
            else if (id.startsWith("simulated:") && id.endsWith("_portable_engine") || id.equals("create_high_seas:boat_engine")
                    || id.equals("createpropulsion:solid_burner")) {
                boolean fed = false;
                List<String> stores = new ArrayList<>();
                for (Direction d : Direction.values()) {
                    BlockState q = blocks.get(p.relative(d));
                    fed |= isFeeder(q);
                    if (isStore(q)) stores.add(name(q) + " at " + xyz(p.relative(d)));
                }
                if (!fed && !stores.isEmpty()) beside.put(name(s) + " at " + xyz(p), String.join(", ", stores));
            }
        }
        if (!shut.isEmpty()) faults.add("hatch shut, so it takes nothing by itself: the Solid Fuel Thruster at " + String.join("; at ", shut)
                + ". Right-click each of these thrusters once with a Wrench to open its hatch (again shuts it)");
        if (!unknown.isEmpty()) notes.add("a Solid Fuel Thruster feeds itself only with its hatch open (one right-click with a Wrench, again "
                + "shuts it; it is shut when placed): " + String.join("; ", unknown));
        if (!open.isEmpty()) notes.add("these Solid Fuel Thrusters have their hatch open and feed themselves, one item at a time: "
                + String.join("; ", open) + ". Tell the player to fill the containers with Coal Blocks (each lasts about 13 minutes of "
                + "thrust), that the schematic prints the hatches open, and that a thruster placed by hand starts shut and needs one "
                + "right-click with a Wrench (a second one shuts it)");
        if (!alone.isEmpty()) notes.add("nothing refills the Solid Fuel Thruster at " + String.join(", at ", alone) + ": it holds one item, not a "
                + "stack (a Coal Block lasts about 13 minutes of thrust, a Coal about 3), and takes the next by hand only once that is burnt. "
                + (stays ? "On a ship that flies for long put a Barrel at its intake (the cell on the side it pushes toward), where the crew can "
                + "fill it; the server opens the hatch in the schematic. On a build of the player's own, offer that"
                : "Tell the player, so they plan the trip around it"));
        beside.forEach((engine, stores) -> notes.add("the " + stores + " touches the " + engine + " but doesn't feed it: it takes fuel only by hand "
                + "or from a funnel, chute or hopper pointing into it (it holds a stack). Never tell the player it refuels itself from there"));
    }

    /** Whether the container stands at the intake of some thruster: then it is where it should be. */
    private static boolean feedsAnother(Map<BlockPos, BlockState> blocks, BlockPos store) {
        for (Direction d : Direction.values()) {
            BlockPos q = store.relative(d);
            BlockState s = blocks.get(q);
            if (isSolidThruster(s) && intake(q, s).equals(store)) return true;
        }
        return false;
    }

    /** A liquid thruster: fuel has to come through a pipe or pump at its inlet, with a pump on the line. */
    private static void piped(Map<BlockPos, BlockState> blocks, BlockPos p, BlockState s, List<String> faults) {
        Direction ahead = s.getValue(BlockStateProperties.FACING);
        // Thrusters set together as a cube are one: any outer face of its front layer takes fuel.
        Set<BlockPos> cube = new HashSet<>(List.of(p));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(cube);
        while (!todo.isEmpty() && cube.size() < 27) {
            BlockPos a = todo.poll();
            for (Direction d : Direction.values()) if (s.equals(blocks.get(a.relative(d))) && cube.add(a.relative(d))) todo.add(a.relative(d));
        }
        if (cube.size() < 8) cube = new HashSet<>(List.of(p));
        else if (!cube.stream().min(BlockPos::compareTo).orElse(p).equals(p)) return;
        Set<BlockPos> inlets = new HashSet<>();
        for (BlockPos a : cube)
            for (Direction d : cube.size() == 1 ? new Direction[] {ahead} : Direction.values())
                if (d != ahead.getOpposite() && !cube.contains(a.relative(d))) inlets.add(a.relative(d));
        Set<BlockPos> line = new HashSet<>();
        boolean tank = false;
        for (BlockPos q : inlets) {
            BlockState t = blocks.get(q);
            if (t == null) continue;
            if (carries(id(t))) {
                line.add(q);
                todo.add(q);
            } else tank |= id(t).contains("tank");
        }
        boolean pump = false;
        while (!todo.isEmpty()) {
            BlockPos a = todo.poll();
            pump |= id(blocks.get(a)).contains("pump");
            for (Direction d : Direction.values()) {
                BlockPos q = a.relative(d);
                if (blocks.containsKey(q) && carries(id(blocks.get(q))) && line.add(q)) todo.add(q);
            }
        }
        if (pump) return;
        faults.add("the " + name(s) + " at " + xyz(p) + " gets no fuel: " + (!line.isEmpty() ? "the pipe at its inlet has no Mechanical Pump on it"
                : tank ? "a tank against it hands nothing over by itself" : "nothing is piped to its inlet") + ". Its inlet is the side it pushes toward, "
                + "opposite its flame (" + xyz(p.relative(ahead)) + "): pipe fuel there from a Fluid Tank through a turning Mechanical Pump");
    }

    private static boolean carries(String id) {
        return id.contains("pipe") || id.contains("pump") || id.contains("valve");
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static String name(BlockState s) {
        return s.getBlock().getName().getString();
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }
}
