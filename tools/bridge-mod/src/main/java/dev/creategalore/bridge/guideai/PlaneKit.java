package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * A plane being put together from parts: its blocks, what its copycats wear, its settings and its glue. The nose points
 * toward -z, x 0 is the middle of the body and y 0 the row under its belly. Every part here was printed, assembled and
 * flown on a test server as part of a whole plane; {@link Planes} joins them and balances the result.
 *
 * <p>How such a plane works: three Portable Engines turn a Rotation Speed Controller at -256, whose shaft runs through an
 * Analog Transmission (the throttle) to two slim blades on a Propeller Bearing. Two more engines turn Tilt Adapters, which
 * swing the wing tips and the tailplane on Swivel Bearings as far as the stick's Redstone Links ask. Nothing holds it
 * level: the pilot flies it.
 */
final class PlaneKit {
    static final String SKIN_BLOCK = "copycats:copycat_block";
    private static final String TIRE = "offroad:tire";
    /** The most blocks a Super Glue box spans on a side. */
    private static final int GLUE_REACH = 24;

    /** A Redstone Link's first item on each control; {@link #tone} is the second, so every plane can have its own. */
    static final String THROTTLE = "minecraft:redstone", ROLL_LEFT = "minecraft:stick", ROLL_RIGHT = "minecraft:feather",
            NOSE_UP = "minecraft:paper", NOSE_DOWN = "minecraft:string", LEFT_BRAKE = "minecraft:flint",
            RIGHT_BRAKE = "minecraft:iron_nugget", BOOSTERS = "minecraft:blaze_powder";
    /** The second item of every frequency (the schematic writer swaps it for each plane it prints). */
    static final String TONE = "minecraft:lime_dye";

    final Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
    /** What a copycat wears. */
    final Map<BlockPos, BlockState> skins = new HashMap<>();
    final Map<BlockPos, String> links = new LinkedHashMap<>();
    final Map<BlockPos, Float> speeds = new HashMap<>();
    /** The cockpit's saved modules, by cell. */
    final Map<BlockPos, CompoundTag> data = new HashMap<>();
    final Set<BlockPos> mounts = new java.util.LinkedHashSet<>();
    /** The sails that swing: glued to each other and to nothing else. */
    final Set<BlockPos> ailerons = new HashSet<>(), elevator = new HashSet<>();
    private int boosters;
    /** The first block this server doesn't have, if any. */
    private String missing;
    private static final Map<String, BlockState> STATES = new java.util.concurrent.ConcurrentHashMap<>();

    /** The block no server lacks that a part asked for and this one does; null when every part could be built. */
    String missing() {
        return missing;
    }

    // ---------- putting blocks ----------

    private BlockState state(String raw) {
        BlockState s = STATES.get(raw);
        if (s == null) {
            s = Models.state(raw);
            if (s == null) {
                if (missing == null) missing = raw;
                return null;
            }
            STATES.put(raw, s);
        }
        return s;
    }

    private void set(BlockPos p, BlockState s, BlockState skin) {
        if (s == null) return;
        cells.put(p, s);
        links.remove(p);
        data.remove(p);
        if (skin == null) skins.remove(p);
        else skins.put(p, skin);
    }

    void put(int x, int y, int z, String block) {
        set(new BlockPos(x, y, z), state(block), null);
    }

    void put(int x, int y, int z, String block, BlockState skin) {
        set(new BlockPos(x, y, z), state(block), skin);
    }

    /** The block at x and its mirror image at -x. */
    void both(int x, int y, int z, String block, BlockState skin) {
        BlockState s = state(block);
        set(new BlockPos(x, y, z), s, skin);
        if (x != 0 && s != null) set(new BlockPos(-x, y, z), mirrored(s), skin);
    }

    void both(int x, int y, int z, String block) {
        both(x, y, z, block, null);
    }

    void block(int x, int y, int z, BlockState skin) {
        both(x, y, z, SKIN_BLOCK, skin);
    }

    void slope(int x, int y, int z, Direction high, BlockState skin) {
        both(x, y, z, "copycats:copycat_slope[facing=" + high.getName() + ",half=bottom]", skin);
    }

    /** The state seen in a mirror across the middle of the plane. */
    private static BlockState mirrored(BlockState s) {
        for (Property<?> p : s.getProperties()) {
            if (!p.getName().equals("facing") || !(s.getValue(p) instanceof Direction f)) continue;
            Direction to;
            // A vertical slope's facing names its full corner: north the north-west one, then clockwise.
            if (id(s).equals("copycats:copycat_vertical_slope")) to = switch (f) {
                case NORTH -> Direction.EAST;
                case EAST -> Direction.NORTH;
                case SOUTH -> Direction.WEST;
                case WEST -> Direction.SOUTH;
                default -> f;
            };
            else to = f.getAxis() == Direction.Axis.X ? f.getOpposite() : f;
            @SuppressWarnings("unchecked") Property<Direction> d = (Property<Direction>) p;
            return s.setValue(d, to);
        }
        return s;
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    // ---------- the parts ----------

    private void link(int x, int y, int z, Direction side, String frequency) {
        put(x, y, z, "create:redstone_link[facing=" + side.getName() + ",powered=false,receiver=true]");
        links.put(new BlockPos(x, y, z), frequency);
    }

    void engine(int x, int y, int z, Direction shaft, String colour) {
        put(x, y, z, "simulated:" + colour + "_portable_engine[facing=" + shaft.getName() + ",lit=false]");
    }

    /**
     * Two slim blades, seven wide and two deep: twelve sails that leave most of their circle open, so the pilot sees past
     * them. The Honey Block on the bearing holds the second row on once the bearing spins.
     */
    void propeller(int y, int z, String blade, String tip, BlockState hub) {
        for (int k = 1; k <= 2; k++) {
            for (int x = 1; x <= 3; x++) both(x, y, z - k, "create:" + (x == 3 ? tip : blade) + "_sail[facing=north]");
            if (k == 1) put(0, y, z - k, "minecraft:honey_block");
            else put(0, y, z - k, SKIN_BLOCK, hub);
        }
        put(0, y, z, "aeronautics:propeller_bearing[facing=north]");
    }

    /**
     * What turns it, in the chin behind the bearing at z: three engines (6144 stress, what twelve sails take at 256 RPM),
     * the speed controller and the throttle. The transmission passes full speed with no signal and stops the propeller at 15.
     */
    void drive(int y, int z, String colour) {
        put(0, y, z + 1, "create:andesite_encased_cogwheel[axis=z,top_shaft=true,bottom_shaft=true]");
        put(0, y - 1, z + 1, "simulated:analog_transmission[axis=z,powered=false]");
        link(0, y - 2, z + 1, Direction.DOWN, THROTTLE);
        put(0, y - 1, z + 2, "create:andesite_encased_large_cogwheel[axis=z,top_shaft=true,bottom_shaft=true]");
        put(0, y - 2, z + 2, "create:rotation_speed_controller[axis=x]");
        speeds.put(new BlockPos(0, y - 2, z + 2), -256f);
        engine(1, y - 2, z + 2, Direction.WEST, colour);
        put(-1, y - 2, z + 2, "create:gearbox[axis=y]");
        engine(-1, y - 2, z + 1, Direction.SOUTH, colour);
        engine(-1, y - 2, z + 3, Direction.NORTH, colour);
    }

    /**
     * A Tilt Adapter in a shaft running aft, hidden in the body: a copycat block either side of it passes on the signal of
     * the Redstone Link under that block (a full copycat block carries redstone, whatever it wears).
     */
    private void adapter(int y, int z, String left, String right, BlockState skin) {
        put(0, y, z, "createpropulsion:tilt_adapter[axis=z,axis_along_first=false,facing=south]");
        for (int s : new int[] {-1, 1}) {
            put(s, y, z, SKIN_BLOCK, skin);
            link(s, y - 1, z, Direction.DOWN, s < 0 ? left : right);
        }
    }

    /**
     * What swings the wing tips and the tail: an engine and a Tilt Adapter ahead of the wing's gearbox at (0, wingY, wingZ),
     * and an engine at (0, tailY, tailZ) with a Tilt Adapter behind it. {@code flip} for a tail whose extra cogwheel turns
     * it the other way.
     */
    void controls(int wingY, int wingZ, int tailY, int tailZ, String colour, BlockState skin, boolean flip) {
        put(0, wingY, wingZ, "create:gearbox[axis=y]");
        engine(0, wingY, wingZ - 2, Direction.SOUTH, colour);
        engine(0, tailY, tailZ, Direction.SOUTH, colour);
        adapter(wingY, wingZ - 1, ROLL_RIGHT, ROLL_LEFT, skin);
        adapter(tailY, tailZ + 1, flip ? NOSE_DOWN : NOSE_UP, flip ? NOSE_UP : NOSE_DOWN, skin);
    }

    /** A trapdoor in the body's side, to fuel the engine behind it. */
    void hatch(int x, int y, int z, BlockState skin) {
        put(x, y, z, "copycats:copycat_trapdoor[facing=" + (x > 0 ? "west" : "east") + ",half=bottom,open=true]", skin);
    }

    void shaft(int y, int from, int to, String colour) {
        for (int z = from; z < to; z++) put(0, y, z, "aeronautics:" + colour + "_envelope_encased_shaft[axis=z]");
    }

    /** What a wing or tail is made of. */
    record Paint(BlockState skin, String sail, String stripe, String spar) {
    }

    /**
     * A wing seen from above, one string a row from the front, the first letter at x 1, mirrored: W a 12m Copycat Wing, =
     * the shaft that turns the tip, c its cogwheel, b the Swivel Bearing the tip swings on, a and A the moving tip.
     */
    void wing(int y, int front, List<String> rows, Paint paint) {
        for (int i = 0; i < rows.size(); i++)
            for (int j = 0; j < rows.get(i).length(); j++) {
                int x = j + 1, z = front + i;
                switch (rows.get(i).charAt(j)) {
                    case 'W' -> both(x, y, z, "createpropulsion:copycat_wing_12[facing=up]", paint.skin());
                    case '=' -> both(x, y, z, "aeronautics:" + paint.spar() + "_envelope_encased_shaft[axis=x]");
                    case 'c' -> both(x, y, z, "create:cogwheel[axis=x]");
                    case 'b' -> both(x, y, z, "simulated:swivel_bearing[assembled=false,facing=east,powered=false]");
                    case 'a' -> flap(x, y, z, paint.sail(), ailerons);
                    case 'A' -> flap(x, y, z, paint.stripe(), ailerons);
                    default -> {
                    }
                }
            }
    }

    private void flap(int x, int y, int z, String colour, Set<BlockPos> strip) {
        both(x, y, z, "simulated:" + colour + "_symmetric_sail[axis=y]");
        strip.add(new BlockPos(x, y, z));
        strip.add(new BlockPos(-x, y, z));
    }

    /** A tailplane that moves in one piece behind the gearbox at (0, y, z); each row's half-width, front to back. */
    void tailplane(int y, int z, int[] rows, Paint paint) {
        put(0, y, z, "create:gearbox[axis=y]");
        put(1, y, z, "create:cogwheel[axis=x]");
        put(1, y, z + 1, "simulated:swivel_bearing[assembled=false,facing=west,powered=false]");
        for (int i = 0; i < rows.length; i++)
            for (int x = 0; x <= rows[i]; x++) {
                String colour = x == rows[i] ? paint.stripe() : paint.sail();
                for (int s : x == 0 ? new int[] {1} : new int[] {1, -1}) {
                    if (i == 0 && s * x == 1) continue;
                    put(s * x, y, z + 1 + i, "simulated:" + colour + "_symmetric_sail[axis=y]");
                    elevator.add(new BlockPos(s * x, y, z + 1 + i));
                }
            }
    }

    /**
     * A tail in two halves that move together, with the body between them: the gearbox at (0, y, z) hands its turn to a
     * shaft across the body one row up. Rows as in {@link #wing}, the first letter at x 2.
     */
    void splitTail(int y, int z, List<String> rows, Paint paint) {
        int up = y + 1;
        put(0, y, z, "create:gearbox[axis=y]");
        put(1, y, z, "create:cogwheel[axis=x]");
        put(0, up, z, "aeronautics:" + paint.spar() + "_envelope_encased_shaft[axis=x]");
        both(1, up, z, "create:cogwheel[axis=x]");
        both(1, up, z + 1, "simulated:swivel_bearing[assembled=false,facing=east,powered=false]");
        for (int i = 0; i < rows.size(); i++)
            for (int j = 0; j < rows.get(i).length(); j++) {
                char c = rows.get(i).charAt(j);
                if (c == 'a' || c == 'A') flap(j + 2, up, z + i, c == 'a' ? paint.sail() : paint.stripe(), elevator);
            }
    }

    /** A Solid Fuel Thruster in a dark pod under each wing root, both lit by the button on the throttle. */
    void boosters(int x, int y, int z, BlockState skin) {
        for (int s : new int[] {1, -1}) {
            put(s * x, y, z - 1, "copycats:copycat_slope[facing=south,half=top]", skin);
            put(s * x, y, z, SKIN_BLOCK, skin);
            put(s * x, y, z + 1, "createpropulsion:solid_fuel_thruster[facing=north]");
            link(s * (x + 1), y, z + 1, s > 0 ? Direction.EAST : Direction.WEST, BOOSTERS);
            boosters++;
        }
    }

    /** Main wheels at the bottom of a leg either side, each with the Redstone Link that brakes it. */
    void wheels(int z, BlockState leg, BlockState body) {
        for (int s : new int[] {1, -1}) {
            put(2 * s, -1, z, "offroad:wheel_mount[facing=" + (s > 0 ? "east" : "west") + "]");
            mounts.add(new BlockPos(2 * s, -1, z));
            put(2 * s, 0, z, "copycats:copycat_fence", leg);
            put(2 * s, 1, z, SKIN_BLOCK, body);
            link(2 * s, -1, z + 1, Direction.SOUTH, s > 0 ? RIGHT_BRAKE : LEFT_BRAKE);
        }
    }

    /** A second wing over the cockpit on struts, a row and a half ahead of the lower one, whose spar is at row z. */
    void upperWing(int z, BlockState skin, BlockState strut, BlockState body) {
        int[] half = {6, 8, 8, 7};
        for (int i = 0; i < half.length; i++)
            for (int x = 0; x <= half[i]; x++) both(x, 7, z - 5 + i, "createpropulsion:copycat_wing[facing=up]", skin);
        for (int y = 4; y <= 6; y++) both(1, y, z - 4, "copycats:copycat_fence", strut);
        for (int y = 2; y <= 6; y++) both(4, y, z - 2, "copycats:copycat_fence", strut);
        block(4, 1, z - 2, body);
        // The inner struts stand on full blocks, not on the body's sloped shoulders.
        block(1, 3, z - 4, body);
        both(1, 7, z - 4, "copycats:copycat_layer[facing=up,layers=5]", skin);
        both(4, 7, z - 2, "copycats:copycat_layer[facing=up,layers=5]", skin);
    }

    /**
     * Skin over the works of rows from to to: strings from y top down, one letter for x 0, 1, 2 and so on, mirrored. Only
     * empty cells are filled. # a full block, / a slope that falls outward (a roof), v the same upside down (a belly), F and
     * B a slope that rises toward the back or the front, f and b those upside down, q an upright slope with its front outer
     * corner cut away.
     */
    void hull(int from, int to, int top, IntFunction<BlockState> skin, String... rows) {
        for (int z = from; z <= to; z++)
            for (int i = 0; i < rows.length; i++)
                for (int x = 0; x < rows[i].length(); x++) {
                    String shape = switch (rows[i].charAt(x)) {
                        case '#' -> SKIN_BLOCK;
                        case '/' -> x == 0 ? SKIN_BLOCK : "copycats:copycat_slope[facing=west,half=bottom]";
                        case 'v' -> x == 0 ? SKIN_BLOCK : "copycats:copycat_slope[facing=west,half=top]";
                        case 'F' -> "copycats:copycat_slope[facing=south,half=bottom]";
                        case 'B' -> "copycats:copycat_slope[facing=north,half=bottom]";
                        case 'f' -> "copycats:copycat_slope[facing=south,half=top]";
                        case 'b' -> "copycats:copycat_slope[facing=north,half=top]";
                        case 'q' -> "copycats:copycat_vertical_slope[facing=west]";
                        default -> null;
                    };
                    BlockState s = shape == null ? null : state(shape);
                    if (s == null) continue;
                    BlockPos right = new BlockPos(x, top - i, z), left = new BlockPos(-x, top - i, z);
                    if (!cells.containsKey(right)) set(right, s, skin.apply(z));
                    if (x > 0 && !cells.containsKey(left)) set(left, mirrored(s), skin.apply(z));
                }
    }

    void hull(int from, int to, int top, BlockState skin, String... rows) {
        hull(from, to, top, z -> skin, rows);
    }

    /** The boarding ladder on the left side, and the Physics Assembler on the right one, both beside the cockpit. */
    void boarding(int z, BlockState skin) {
        for (int y = 0; y <= 2; y++) put(-2, y, z, "copycats:copycat_ladder[facing=west]", skin);
        put(2, 2, z, "simulated:physics_assembler[face=wall,facing=east]");
    }

    /**
     * A finished cockpit: the Control Stand with its stick (the mouse, or WASD), throttle lever (R up, V down, it stays
     * where it is left) and brake pedals (Z and C), each on its frequency; {@code boosters} adds their button (B) to the
     * lever. Create's printer builds the modules in and charges for them.
     */
    void cockpit(int x, int y, int z, boolean boosters) {
        String mouse = ",spring_back:1b,analog_active:1b,analog_source:\"mouse.%s\"", pedal = ",spring_back:1b,travel:\"negative\"";
        String button = boosters ? ",Heads:{head:{Type:\"aeroworks:button\",CustomName:\"Boosters\",Values:{},Config:{channels:{"
                + channel("press", BOOSTERS, null, "b", null, ",latch:1b") + "}}}}" : "";
        // The lever sends 15 at rest, which holds the transmission shut, and less the further it is pushed.
        String modules = String.join(",",
                module(0, "joystick", "Stick", channel("x", ROLL_RIGHT, ROLL_LEFT, "d", "a", String.format(Locale.ROOT, mouse, "x")) + ","
                        + channel("y", NOSE_UP, NOSE_DOWN, "s", "w", String.format(Locale.ROOT, mouse, "y")), ""),
                module(1, "lever", "Throttle", channel("lever", null, THROTTLE, "v", "r",
                        ",latch:1b,travel:\"negative\",tuning:{output_min:15,output_max:0}"), button),
                module(3, "pedal", "Left brake", channel("pedal", null, LEFT_BRAKE, null, "z", pedal), ""),
                module(4, "pedal", "Right brake", channel("pedal", null, RIGHT_BRAKE, null, "c", pedal), ""));
        put(x, y, z, "aeroworks:control_stand[facing=north]");
        try {
            data.put(new BlockPos(x, y, z), TagParser.parseTag("{Modules:[" + modules + "]}"));
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("cockpit modules", e);
        }
    }

    private static String module(int socket, String type, String name, String channels, String more) {
        return "{Socket:" + socket + ",Type:\"aeroworks:" + type + "\",CustomName:\"" + name + "\",Values:{},Config:{channels:{"
                + channels + "}}" + more + "}";
    }

    private static String channel(String name, String positive, String negative, String plusKey, String minusKey, String more) {
        return name + ":{frequency_items:[" + pair(positive) + "," + pair(negative) + "],positive_key:\"" + key(plusKey)
                + "\",negative_key:\"" + key(minusKey) + "\"" + more + "}";
    }

    private static String key(String k) {
        return k == null ? "" : "key.keyboard." + k;
    }

    private static String pair(String item) {
        return item == null ? "{},{}" : "{id:\"" + item + "\",count:1},{id:\"" + TONE + "\",count:1}";
    }

    // ---------- the numbers ----------

    /**
     * How it will fly, by Sable's rules: weight, where the lift sits against the weight ({@code offset}, blocks behind it),
     * how far behind the weight the air holds its tail ({@code steadiness}), the speed at which it holds its height by
     * itself, its push against its weight, how far the full stick tips it into the wind (degrees) and how fast it rolls at
     * that speed (degrees a second).
     */
    record Figures(double mass, double centre, double lift, double offset, double steadiness, double speed, double thrust,
                   double push, double pitch, double roll) {
    }

    /** Sable's gravity, and the air at the height most planes fly (y 69) against sea level's. */
    private static final double GRAVITY = 11, AIR = 0.976;
    /** The push of a propeller of twelve sails at 256 RPM (0.2 x sails^1.5 x RPM), and of one Solid Fuel Thruster. */
    private static final double PROPELLER = 0.2 * Math.pow(12, 1.5) * 256, THRUSTER = 230;
    /** The sine of the 45 degrees a Tilt Adapter turns a surface, at full stick. */
    private static final double FULL_STICK = 0.707;

    private static double mass(Map.Entry<BlockPos, BlockState> e) {
        return VehicleCheck.mass(EmptyBlockGetter.INSTANCE, e.getKey(), e.getValue());
    }

    /** Where its weight sits, nose to tail (z). */
    double centre() {
        double m = 0, mz = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            double k = mass(e);
            m += k;
            mz += k * (e.getKey().getZ() + 0.5);
        }
        return m == 0 ? 0 : mz / m;
    }

    Figures figures() {
        Set<BlockPos> blades = new HashSet<>();
        cells.forEach((p, s) -> {
            if (id(s).equals("aeronautics:propeller_bearing")) blades.addAll(VehicleCheck.propeller(cells, p, Direction.NORTH));
        });
        double m = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) m += mass(e);
        double centre = centre(), lift = 0, liftZ = 0, drag = 0, dragZ = 0, rollDrag = 0, tail = 0, tips = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockPos p = e.getKey();
            if (blades.contains(p) || !(e.getValue().getBlock() instanceof dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider sail)) continue;
            Direction up = sail.sable$getNormal(e.getValue()).getOpposite();
            if (up.getAxis() != Direction.Axis.Y) continue;
            double z = p.getZ() + 0.5, l = sail.sable$getLiftScalar() * (up == Direction.UP ? 1 : -1), d = sail.sable$getParallelDragScalar();
            lift += l;
            liftZ += l * z;
            drag += d;
            dragZ += d * z;
            rollDrag += d * p.getX() * p.getX();
            if (elevator.contains(p)) tail += d * (z - centre);
            if (ailerons.contains(p)) tips += d * Math.abs(p.getX());
        }
        double hold = dragZ - drag * centre, speed = lift <= 0 ? 0 : m * GRAVITY / (lift * AIR);
        double pitch = hold <= 0 ? 0 : Math.toDegrees(Math.asin(Math.min(1, FULL_STICK * Math.abs(tail) / hold)));
        double roll = rollDrag == 0 ? 0 : Math.toDegrees(speed * FULL_STICK * tips / rollDrag);
        double thrust = PROPELLER + boosters * THRUSTER;
        return new Figures(m, centre, lift, lift == 0 ? 0 : liftZ / lift - centre, drag == 0 ? 0 : dragZ / drag - centre, speed, thrust,
                thrust / (m * GRAVITY), pitch, roll);
    }

    // ---------- the finished model ----------

    /** What moves the plane's frame to a model's, whose smallest x, y and z are 0. */
    BlockPos shift() {
        int x = Integer.MAX_VALUE, y = Integer.MAX_VALUE, z = Integer.MAX_VALUE;
        for (BlockPos q : cells.keySet()) {
            x = Math.min(x, q.getX());
            y = Math.min(y, q.getY());
            z = Math.min(z, q.getZ());
        }
        return new BlockPos(-x, -y, -z);
    }

    /** What its schematic sets on its blocks, in the model's frame. */
    JsonArray wiring(BlockPos shift) {
        JsonArray a = new JsonArray();
        links.forEach((p, f) -> a.add(Wiring.link(p.offset(shift), f, TONE)));
        for (BlockPos p : mounts) a.add(Wiring.mount(p.offset(shift), Planes.SUSPENSION, TIRE));
        skins.forEach((p, s) -> a.add(Wiring.skin(p.offset(shift), s)));
        data.forEach((p, t) -> a.add(Wiring.data(p.offset(shift), t)));
        return a;
    }

    /**
     * The Super Glue: few boxes that between them hold every touching pair of blocks of the body, and those of each moving
     * strip, and never the body to a strip. Each is two corner cells, both in it.
     */
    List<int[]> glue(BlockPos shift) {
        List<Set<BlockPos>> groups = new ArrayList<>();
        Set<BlockPos> strips = new HashSet<>(ailerons), body = new HashSet<>(cells.keySet());
        strips.addAll(elevator);
        strips.retainAll(cells.keySet());
        body.removeAll(strips);
        groups.add(body);
        while (!strips.isEmpty()) {
            Set<BlockPos> g = new HashSet<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>();
            BlockPos first = strips.iterator().next();
            strips.remove(first);
            todo.add(first);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                g.add(p);
                for (Direction d : Direction.values()) if (strips.remove(p.relative(d))) todo.add(p.relative(d));
            }
            groups.add(g);
        }
        List<int[]> out = new ArrayList<>();
        for (Set<BlockPos> g : groups) boxes(g, out);
        for (int[] b : out)
            for (int i = 0; i < 6; i++) b[i] += i % 3 == 0 ? shift.getX() : i % 3 == 1 ? shift.getY() : shift.getZ();
        return out;
    }

    /** The orders a glue box is grown in, by axis. */
    private static final int[][] GROWTH = {{2, 1, 0}, {0, 1, 2}, {1, 2, 0}};

    /** Boxes over one group: again and again the one, of those grown from a few of the pairs left, that joins the most. */
    private void boxes(Set<BlockPos> group, List<int[]> out) {
        List<BlockPos[]> pairs = new ArrayList<>();
        for (BlockPos p : group)
            for (Direction d : new Direction[] {Direction.EAST, Direction.UP, Direction.SOUTH})
                if (group.contains(p.relative(d))) pairs.add(new BlockPos[] {p, p.relative(d)});
        java.util.Comparator<BlockPos> order = java.util.Comparator.<BlockPos>comparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
        pairs.sort(java.util.Comparator.<BlockPos[], BlockPos>comparing(a -> a[0], order).thenComparing(a -> a[1], order));
        while (!pairs.isEmpty()) {
            int[] best = null;
            long most = -1;
            for (int i = 0; i < pairs.size(); i += Math.max(1, pairs.size() / 40))
                for (int[] axes : GROWTH) {
                    int[] b = grown(pairs.get(i), axes, group);
                    long n = pairs.stream().filter(q -> joins(b, q)).count();
                    if (n > most) {
                        most = n;
                        best = b;
                    }
                }
            int[] box = best;
            out.add(box);
            pairs.removeIf(q -> joins(box, q));
        }
    }

    private static boolean joins(int[] b, BlockPos[] pair) {
        for (BlockPos p : pair)
            if (p.getX() < b[0] || p.getX() > b[3] || p.getY() < b[1] || p.getY() > b[4] || p.getZ() < b[2] || p.getZ() > b[5]) return false;
        return true;
    }

    /** The box over a pair, grown a row at a time while the rows added hold blocks of its group and none of another. */
    private int[] grown(BlockPos[] pair, int[] axes, Set<BlockPos> group) {
        int[] b = {pair[0].getX(), pair[0].getY(), pair[0].getZ(), pair[1].getX(), pair[1].getY(), pair[1].getZ()};
        for (int axis : axes)
            for (int side = 0; side < 2; side++)
                while (b[axis + 3] - b[axis] + 1 < GLUE_REACH) {
                    int[] row = b.clone();
                    row[axis] = row[axis + 3] = side == 0 ? b[axis] - 1 : b[axis + 3] + 1;
                    boolean any = false, other = false;
                    for (BlockPos p : BlockPos.betweenClosed(row[0], row[1], row[2], row[3], row[4], row[5]))
                        if (cells.containsKey(p)) {
                            any = true;
                            other |= !group.contains(p);
                        }
                    if (!any || other) break;
                    b[side == 0 ? axis : axis + 3] = row[axis];
                }
        return b;
    }
}
