package dev.creategalore.bridge.trial;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What stands where in the test world, worked out per block so it never has to be stored. The world is cut into square
 * cells: in the rows from z = 0 on, a concrete plain; in the rows before it, open water. Each cell has one test ground
 * in its middle, the same in all four directions, since a build may face any of them:
 * <ul>
 * <li>Land: a runway each way with its distance painted on it, pairs of height walls either side of the runway that get
 * taller the further out they stand, rings to fly through, two ruler towers beside the start and a corner with ramps,
 * posts and bumps for vehicles.</li>
 * <li>Water: hoops at different depths each way, gates of posts on the surface and two depth rulers beside the start.</li>
 * </ul>
 */
public final class TrialMap {
    /** Blocks between the middles of two cells, and how many cells there are along each side of a kind's rows. */
    static final int CELL = 8192, ACROSS = 32, ROWS = 16;
    /** The top block of the plain, of the water, and of the sea floor. */
    public static final int GROUND = 63, WATER = 62, FLOOR = -50;
    /** Lowest block of anything. */
    static final int BOTTOM = 0, SEA_BOTTOM = FLOOR - 3;

    /** The height walls' distance from the start and height, nearest first. */
    static final int[][] WALLS = {{110, 10}, {150, 20}, {200, 30}, {260, 40}, {330, 50}, {420, 75}, {520, 100}, {640, 150}, {780, 200},
            {940, 250}};
    /** Rings over the runway: distance and how high their middle is above the ground. */
    static final int[][] RINGS = {{180, 25}, {290, 45}, {375, 70}, {470, 100}, {580, 140}};
    /** Hoops under water: distance, how deep their middle is, how far off to the side. */
    static final int[][] HOOPS = {{70, 16, 0}, {130, 22, 0}, {190, 30, 9}, {250, 40, -9}, {310, 52, 12}, {370, 65, -12}, {430, 50, 8},
            {490, 35, -8}, {550, 22, 0}, {610, 16, 0}};

    private static final int LANE = 22, WALL_W = 72, WALL_D = 3, TOWER_AT = 60, TOWER_W = 19;
    private static final int RING_IN = 13, RING_OUT = 15, HOOP_IN = 10, HOOP_OUT = 12;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER_BLOCK = Blocks.WATER.defaultBlockState();
    private static final BlockState WHITE = Blocks.WHITE_CONCRETE.defaultBlockState(), LIGHT = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
            GRAY = Blocks.GRAY_CONCRETE.defaultBlockState(), BLACK = Blocks.BLACK_CONCRETE.defaultBlockState(),
            YELLOW = Blocks.YELLOW_CONCRETE.defaultBlockState(), ORANGE = Blocks.ORANGE_CONCRETE.defaultBlockState(),
            RED = Blocks.RED_CONCRETE.defaultBlockState(), LAMP = Blocks.SEA_LANTERN.defaultBlockState(),
            SLAB = Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
    /** One colour per band of a wall or ruler; white numbers read on every one of them. */
    private static final BlockState[] BANDS = {Blocks.GREEN_CONCRETE.defaultBlockState(), Blocks.CYAN_CONCRETE.defaultBlockState(),
            Blocks.BLUE_CONCRETE.defaultBlockState(), Blocks.PURPLE_CONCRETE.defaultBlockState(), Blocks.RED_CONCRETE.defaultBlockState(),
            Blocks.BROWN_CONCRETE.defaultBlockState()};

    /** Digits, 5 wide and 7 tall, one string per row from the top. */
    private static final String[][] DIGITS = {
            {" ### ", "#   #", "#  ##", "# # #", "##  #", "#   #", " ### "}, {"  #  ", " ##  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### "},
            {" ### ", "#   #", "    #", "   # ", "  #  ", " #   ", "#####"}, {" ### ", "#   #", "    #", "  ## ", "    #", "#   #", " ### "},
            {"   # ", "  ## ", " # # ", "#  # ", "#####", "   # ", "   # "}, {"#####", "#    ", "#### ", "    #", "    #", "#   #", " ### "},
            {" ### ", "#    ", "#    ", "#### ", "#   #", "#   #", " ### "}, {"#####", "    #", "   # ", "  #  ", "  #  ", "  #  ", "  #  "},
            {" ### ", "#   #", "#   #", " ### ", "#   #", "#   #", " ### "}, {" ### ", "#   #", "#   #", " ####", "    #", "    #", " ### "}};

    private TrialMap() {
    }

    /** The middle of the {@code n}th test ground of a kind; numbers past the last start over. */
    static int[] middle(int n, boolean water) {
        n = Math.floorMod(n, ACROSS * ROWS);
        int column = n % ACROSS, row = n / ACROSS;
        // From the middle outwards, so the first ones lie near the world's origin.
        int x = (column % 2 == 0 ? column / 2 : -(column + 1) / 2) * CELL + CELL / 2;
        int z = (water ? -(row + 1) : row) * CELL + CELL / 2;
        return new int[] {x, z};
    }

    public static boolean water(int z) {
        return z < 0;
    }

    /** Where a coordinate lies seen from the middle of its cell. */
    private static int local(int v) {
        return Math.floorMod(v, CELL) - CELL / 2;
    }

    /** The highest y anything can stand at in this column (from GROUND or WATER up). */
    static int top(int x, int z) {
        int lx = local(x), lz = local(z), ax = Math.abs(lx), az = Math.abs(lz);
        if (water(z)) {
            boolean lane = Math.min(ax, az) <= 60 && Math.max(ax, az) <= 1000;
            return lane || tower(lx, lz) ? WATER + 16 : WATER;
        }
        if (tower(lx, lz)) return GROUND + 250;
        int top = GROUND + 1;
        if (yard(lx, lz)) top = GROUND + 24;
        for (int d = 0; d < 4; d++) {
            int a = along(d, lx, lz), c = Math.abs(across(d, lx, lz));
            if (c >= LANE && c < LANE + WALL_W) for (int[] w : WALLS) if (a >= w[0] && a < w[0] + WALL_D) top = Math.max(top, GROUND + w[1]);
            if (c <= RING_OUT) for (int[] r : RINGS) if (a >= r[0] && a < r[0] + 2) top = Math.max(top, GROUND + r[1] + RING_OUT);
        }
        return top;
    }

    static BlockState at(int x, int y, int z) {
        return water(z) ? sea(local(x), y, local(z)) : land(local(x), y, local(z));
    }

    // Directions: 0 north, 1 east, 2 south, 3 west. "Along" is the distance out from the start, "across" the distance to
    // the right of someone heading that way.

    private static int along(int d, int lx, int lz) {
        return switch (d) {
            case 0 -> -lz;
            case 1 -> lx;
            case 2 -> lz;
            default -> -lx;
        };
    }

    private static int across(int d, int lx, int lz) {
        return switch (d) {
            case 0 -> lx;
            case 1 -> lz;
            case 2 -> -lx;
            default -> -lz;
        };
    }

    private static BlockState land(int lx, int y, int lz) {
        if (y < BOTTOM) return AIR;
        if (y < GROUND) return GRAY;
        if (y == GROUND) return plain(lx, lz);
        int h = y - GROUND;
        if (tower(lx, lz)) return ruler(lx, lz, h, 250);
        if (yard(lx, lz)) return course(lx, lz, h);
        for (int d = 0; d < 4; d++) {
            int a = along(d, lx, lz), c = across(d, lx, lz), side = Math.abs(c);
            if (a < 0) continue;
            if (side >= LANE && side < LANE + WALL_W) {
                for (int i = 0; i < WALLS.length; i++) {
                    int[] w = WALLS[i];
                    if (a < w[0] || a >= w[0] + WALL_D || h > w[1]) continue;
                    // Counted from the left edge as the viewer sees it, from the front or from behind.
                    int u = c > 0 ? c - LANE : c + LANE + WALL_W - 1;
                    return wall(w[1], h, a == w[0] ? u : a == w[0] + WALL_D - 1 ? WALL_W - 1 - u : -1, BANDS[i % BANDS.length]);
                }
            }
            if (side <= RING_OUT) {
                for (int[] r : RINGS) {
                    if (a < r[0] || a >= r[0] + 2) continue;
                    BlockState s = ring(c, h - r[1], RING_IN, RING_OUT, YELLOW, BLACK);
                    if (s != null) return s;
                }
            }
        }
        return AIR;
    }

    /** The plain's surface: a grid of 16 blocks, the four runways and the distance painted across them. */
    private static BlockState plain(int lx, int lz) {
        int ax = Math.abs(lx), az = Math.abs(lz);
        if (ax <= 40 && az <= 40) return ax == 40 || az == 40 ? WHITE : (ax + az) % 16 == 0 && (ax == 0 || az == 0) ? WHITE : LIGHT;
        for (int d = 0; d < 4; d++) {
            int a = along(d, lx, lz), c = across(d, lx, lz);
            if (a <= 40 || Math.abs(c) > 11) continue;
            if (Math.abs(c) == 11) return WHITE;
            int mark = a / 50 * 50, up = a - mark;
            if (up >= 1 && up <= 16) {
                String text = Integer.toString(mark);
                int w = width(text);
                return up >= 2 && up <= 15 && ink(text, c + w / 2, (15 - up) / 2) ? WHITE : GRAY;
            }
            return Math.abs(c) == 0 && a % 12 < 7 ? WHITE : GRAY;
        }
        if (Math.floorMod(lx, 128) == 0 || Math.floorMod(lz, 128) == 0) return WHITE;
        return Math.floorMod(lx, 16) == 0 || Math.floorMod(lz, 16) == 0 ? GRAY : LIGHT;
    }

    /** A block of a height wall {@code height} tall; {@code u} counts from the viewer's left on its two faces, -1 between them. */
    private static BlockState wall(int height, int h, int u, BlockState colour) {
        if (h == height) return u < 0 || u / 4 % 2 == 0 ? WHITE : BLACK;
        if (u < 0) return colour;
        String text = Integer.toString(height);
        int scale = Math.max(1, Math.min((height - 3) / 7, (WALL_W - 4) / width(text)));
        int left = (WALL_W - width(text) * scale) / 2, top = height - 2;
        if (h <= top && h > top - 7 * scale && ink(text, Math.floorDiv(u - left, scale), (top - h) / scale)) return WHITE;
        if (h > top - 7 * scale - 2) return colour;
        // Below the big number the wall is a ruler: a line every ten blocks with its height beside it, a dashed one every five.
        if (h % 10 == 0) return WHITE;
        if (h % 10 == 5) return u % 4 < 2 ? LIGHT : colour;
        String mark = Integer.toString((h / 10 + 1) * 10);
        int down = (h / 10 + 1) * 10 - 2 - h, w = width(mark);
        return ink(mark, u - 2, down) || ink(mark, u - (WALL_W - 2 - w), down) ? WHITE : colour;
    }

    /** Whether a column belongs to one of the two rulers beside the start (north-east and south-west of it). */
    private static boolean tower(int lx, int lz) {
        int ax = Math.abs(lx), az = Math.abs(lz);
        return lx > 0 == lz < 0 && ax >= TOWER_AT && ax < TOWER_AT + TOWER_W && az >= TOWER_AT && az < TOWER_AT + TOWER_W;
    }

    /** A square, hollow tower with a band of colour and its number for every ten blocks, read from all four sides. */
    private static BlockState ruler(int lx, int lz, int h, int height) {
        int x = lx > 0 ? lx - TOWER_AT : lx + TOWER_AT + TOWER_W - 1, z = lz > 0 ? lz - TOWER_AT : lz + TOWER_AT + TOWER_W - 1;
        int last = TOWER_W - 1;
        if (h > height) return AIR;
        if (x != 0 && z != 0 && x != last && z != last) return h == height ? WHITE : AIR;
        int band = (h - 1) / 10, mark = (band + 1) * 10, down = mark - 2 - h;
        if (h == mark) return h % 50 == 0 ? BLACK : WHITE;
        // From the viewer's left on each side: south face reads west to east, north the other way, and so on.
        int u = z == last ? x : z == 0 ? last - x : x == 0 ? z : last - z;
        String text = Integer.toString(mark);
        return ink(text, u - (TOWER_W - width(text)) / 2, down) ? WHITE : BANDS[band % BANDS.length];
    }

    /** The two corners with something to drive over (north-west: ramps, south-east: posts and bumps). */
    private static boolean yard(int lx, int lz) {
        return lx > 0 == lz > 0 && Math.abs(lx) >= 28 && Math.abs(lx) <= 104 && Math.abs(lz) >= 44 && Math.abs(lz) <= 104 && lx != 0;
    }

    private static BlockState course(int lx, int lz, int h) {
        int x = Math.abs(lx) - 28, z = Math.abs(lz) - 44;
        if (lx < 0) {
            // Three ramps up and down again: a quarter, a half and a whole block of climb per block.
            int lane = x / 24;
            if (lane > 2 || x % 24 >= 12) return AIR;
            int quarters = lane == 0 ? 1 : lane == 1 ? 2 : 4, run = Math.min(z, 60 - z), rise = Math.min(run * quarters, 25 * quarters);
            int full = rise / 4;
            if (rise < 0) return AIR;
            BlockState body = lane == 0 ? Blocks.GREEN_CONCRETE.defaultBlockState() : lane == 1 ? YELLOW : RED;
            if (h <= full) return x % 24 == 0 || x % 24 == 11 ? BLACK : body;
            return h == full + 1 && rise % 4 >= 2 ? SLAB : AIR;
        }
        if (x < 40) {
            // Posts to weave through, 14 blocks apart.
            boolean post = z % 14 < 2 && (z / 14 % 2 == 0 ? x >= 8 && x < 10 : x >= 24 && x < 26);
            return post && h <= 6 ? h % 2 == 0 ? WHITE : RED : AIR;
        }
        // A bumpy strip.
        if (x >= 48 && x < 60 && h == 1) return z % 5 == 0 ? SLAB : AIR;
        return AIR;
    }

    private static BlockState sea(int lx, int y, int lz) {
        if (y < SEA_BOTTOM) return AIR;
        if (y < FLOOR) return GRAY;
        if (y == FLOOR) {
            boolean gx = Math.floorMod(lx, 16) == 0, gz = Math.floorMod(lz, 16) == 0;
            return gx && gz ? LAMP : gx || gz ? GRAY : LIGHT;
        }
        int depth = WATER - y + 1;
        BlockState empty = y <= WATER ? WATER_BLOCK : AIR;
        if (tower(lx, lz)) return gauge(lx, lz, depth, empty);
        for (int d = 0; d < 4; d++) {
            int a = along(d, lx, lz), c = across(d, lx, lz);
            if (a < 40) continue;
            for (int[] r : HOOPS) {
                if (a < r[0] || a >= r[0] + 2 || Math.abs(c - r[2]) > HOOP_OUT) continue;
                BlockState s = ring(c - r[2], r[1] - depth, HOOP_IN, HOOP_OUT, ORANGE, LAMP);
                if (s != null) return s;
            }
            if (a >= 100 && a <= 900 && a % 100 == 0) {
                BlockState s = gate(c - (a % 200 == 0 ? 14 : a == 100 ? 0 : -14), depth, Integer.toString(a));
                if (s != null) return s;
            }
        }
        return empty;
    }

    /** Two posts on the water with the distance on a board outside each; read heading out. */
    private static BlockState gate(int c, int depth, String text) {
        int up = 1 - depth, side = Math.abs(c);
        if (up < -4 || up > 14) return null;
        if (side == 16 || side == 17) return up == 14 ? LAMP : up / 2 % 2 == 0 ? RED : WHITE;
        int w = width(text), u = c > 0 ? c - 19 : c + 19 + w - 1;
        if (side < 18 || side > 19 + w || up < 4 || up > 12) return null;
        return up >= 5 && up <= 11 && ink(text, u, 11 - up) ? WHITE : BLACK;
    }

    /** A tower that reads downwards: a lit line every ten blocks of depth with its number under it. */
    private static BlockState gauge(int lx, int lz, int depth, BlockState empty) {
        int x = lx > 0 ? lx - TOWER_AT : lx + TOWER_AT + TOWER_W - 1, z = lz > 0 ? lz - TOWER_AT : lz + TOWER_AT + TOWER_W - 1;
        int last = TOWER_W - 1;
        if (depth < -7) return empty;
        if (x != 0 && z != 0 && x != last && z != last) return depth == -7 ? WHITE : empty;
        if (depth <= 0) return WHITE;
        if (depth % 10 == 0) return LAMP;
        int band = depth / 10, mark = band * 10, down = depth - mark - 2;
        int u = z == last ? x : z == 0 ? last - x : x == 0 ? z : last - z;
        String text = Integer.toString(mark);
        return mark > 0 && ink(text, u - (TOWER_W - width(text)) / 2, down) ? WHITE : BANDS[band % BANDS.length];
    }

    /** A block of a ring round (0, 0), or null inside and outside it. */
    private static BlockState ring(int dx, int dy, int in, int out, BlockState colour, BlockState every) {
        double r = Math.sqrt(dx * dx + dy * dy);
        if (r < in || r > out) return null;
        double turn = (Math.toDegrees(Math.atan2(dy, dx)) + 360) % 45;
        return turn < 12 ? every : colour;
    }

    private static int width(String text) {
        return text.length() * 6 - 1;
    }

    /** Whether the text has ink {@code u} from its left and {@code v} from its top. */
    private static boolean ink(String text, int u, int v) {
        if (u < 0 || v < 0 || v >= 7 || u >= width(text)) return false;
        return u % 6 < 5 && DIGITS[text.charAt(u / 6) - '0'][v].charAt(u % 6) == '#';
    }
}
