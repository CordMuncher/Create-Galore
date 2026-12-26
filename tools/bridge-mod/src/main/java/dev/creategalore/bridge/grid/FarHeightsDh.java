package dev.creategalore.bridge.grid;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiChunkModifiedEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.core.api.external.methods.data.DhApiTerrainDataCache;
import com.seibel.distanthorizons.core.api.internal.SharedApi;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.level.IDhLevel;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.world.AbstractDhWorld;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the far heights ({@link FarHeights}) from Distant Horizons' terrain data on a thread of its own: the nearest
 * section (16 x 16 cells, 64 x 64 blocks) the window holds that isn't read yet, or that Distant Horizons said changed,
 * or that had nothing last time and is due again. Only loaded when Distant Horizons is there.
 */
final class FarHeightsDh {
    private static final Logger LOG = LoggerFactory.getLogger("create_galore_bridge");
    private static final int S = FarHeights.SECTIONS;
    private static final long RETRY_MS = 5000;
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private static final Object LOCK = new Object();
    /** Per section slot (its section's place modulo the window, x and z): the section it holds (absolute). */
    private static final int[] heldX = new int[S * S];
    private static final int[] heldZ = new int[S * S];
    /** 0 to read, 1 read, 2 nothing there yet (try again at retryAt). */
    private static final byte[] state = new byte[S * S];
    private static final long[] retryAt = new long[S * S];
    private static volatile String dimension = "";

    /**
     * Distant Horizons answers a question through a future it waits for without a limit. The work behind it stands in
     * line after its own building of what it draws, and now and then is left standing there for good (its task picker
     * overlooks a question that comes while it is picking, until something else is asked): the reader then waited for
     * good too, and every height it hadn't read yet stayed unknown until the game was started again. So the render
     * thread looks after it: a question that takes longer than this is broken off, which gets the line moving again
     * with the next one, and its section is tried again a little later. While Distant Horizons is busy (a world that
     * loads, a slow computer) an answer can well take longer and still come, so each one broken off doubles the time
     * the next one gets, up to the longest: else none would ever be waited for long enough.
     */
    private static final long LOST_MS = 10_000;
    private static final long LONGEST_MS = 160_000;
    private static final long RETRY_LOST_MS = 15_000;
    /** The log hears of it at most this often: while a world loads, many in a row can go unanswered. */
    private static final long SAY_LOST_MS = 60_000;
    /** Whether Distant Horizons' store can be read without asking (see fetch). */
    private static boolean direct = true;
    private static Thread reader;
    /** The question being asked: when (0 between questions) and whether it was broken off; guarded by ASKING, so an
     * interrupt always meets the question it is meant for and never the next one. */
    private static final Object ASKING = new Object();
    private static long askedAt;
    private static boolean brokenOff;
    /** How long the present question may take. */
    private static long patience = LOST_MS;

    /** A question Distant Horizons didn't answer. */
    private static final class LostException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        LostException(long waited) {
            super("no answer in " + waited / 1000 + " s", null, false, false);
        }
    }

    private FarHeightsDh() {
    }

    /** Once a frame, on the render thread. */
    static void watch() {
        synchronized (ASKING) {
            if (askedAt != 0 && !brokenOff && System.currentTimeMillis() - askedAt > patience) {
                brokenOff = true;
                reader.interrupt();
            }
        }
    }

    static void start() {
        DhApi.events.bind(DhApiChunkModifiedEvent.class, new DhApiChunkModifiedEvent() {
            @Override
            public void onChunkModified(DhApiEventParam<DhApiChunkModifiedEvent.EventParam> event) {
                DhApiChunkModifiedEvent.EventParam p = event.value;
                if (p == null || p.levelWrapper == null || !dimension.equals(p.levelWrapper.getDimensionName())) {
                    return;
                }
                // A section is 4 x 4 chunks.
                int sx = Math.floorDiv(p.chunkX, 4);
                int sz = Math.floorDiv(p.chunkZ, 4);
                int slot = (sz & (S - 1)) * S + (sx & (S - 1));
                synchronized (LOCK) {
                    if (heldX[slot] == sx && heldZ[slot] == sz) {
                        state[slot] = 0;
                    }
                }
            }
        });
        Thread thread = new Thread(FarHeightsDh::run, "Create Galore far heights");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        reader = thread; // the render thread's, as watch() is
        thread.start();
    }

    private static void run() {
        int generation = -1;
        int[] cx = new int[256];
        int[] cz = new int[256];
        int[] w = new int[256];
        int reading = -1; // the slot of the section being read
        long said = 0; // when the log last heard of an answer that didn't come
        while (true) {
            try {
                IDhApiWorldProxy world = DhApi.Delayed.worldProxy;
                IDhApiTerrainDataRepo repo = DhApi.Delayed.terrainRepo;
                if (FarHeights.level == null || world == null || repo == null || !world.worldLoaded()) {
                    Thread.sleep(1000);
                    continue;
                }
                IDhApiLevelWrapper level = world.getSinglePlayerLevel();
                if (level == null) {
                    Thread.sleep(1000);
                    continue;
                }
                int gen = FarHeights.generation;
                if (gen != generation) {
                    generation = gen;
                    synchronized (LOCK) {
                        java.util.Arrays.fill(state, (byte) 0);
                        java.util.Arrays.fill(heldX, Integer.MIN_VALUE);
                    }
                    dimension = level.getDimensionName();
                }
                // The nearest section of the window that needs reading.
                int sx0 = Math.floorDiv(FarHeights.lowX, FarHeights.STEP);
                int sz0 = Math.floorDiv(FarHeights.lowZ, FarHeights.STEP);
                long now = System.currentTimeMillis();
                int best = -1;
                int bestDist = Integer.MAX_VALUE;
                synchronized (LOCK) {
                    for (int j = 0; j < S; j++) {
                        for (int i = 0; i < S; i++) {
                            int sx = sx0 + i;
                            int sz = sz0 + j;
                            int slot = (sz & (S - 1)) * S + (sx & (S - 1));
                            boolean held = heldX[slot] == sx && heldZ[slot] == sz;
                            boolean need = !held || state[slot] == 0 || (state[slot] == 2 && now >= retryAt[slot]);
                            if (!need) {
                                continue;
                            }
                            int di = i - S / 2;
                            int dj = j - S / 2;
                            int dist = di * di + dj * dj;
                            if (dist < bestDist) {
                                bestDist = dist;
                                best = j * S + i;
                            }
                        }
                    }
                }
                if (best < 0) {
                    Thread.sleep(200);
                    continue;
                }
                int sx = sx0 + best % S;
                int sz = sz0 + best / S;
                int slot = (sz & (S - 1)) * S + (sx & (S - 1));
                synchronized (LOCK) {
                    heldX[slot] = sx;
                    heldZ[slot] = sz;
                    state[slot] = 1; // a change while it's read sets it back to 0
                }
                reading = slot;
                int n = 0;
                // A cache of its own for each section (one of Distant Horizons' data sources, 64 x 64 blocks), so a
                // section read again after a change never gets the copy from before it.
                IDhApiTerrainDataCache cache = repo.createSoftCache();
                try {
                    fetch(level, sx, sz, cache);
                    for (int j = 0; j < FarHeights.STEP; j++) {
                        for (int i = 0; i < FarHeights.STEP; i++) {
                            int cellX = sx * FarHeights.STEP + i;
                            int cellZ = sz * FarHeights.STEP + j;
                            int bx = cellX * FarHeights.CELL;
                            int bz = cellZ * FarHeights.CELL;
                            int top = Math.max(top(repo, level, bx + 1, bz + 1, cache),
                                    top(repo, level, bx + 3, bz + 3, cache));
                            if (top == UNKNOWN) {
                                continue;
                            }
                            cx[n] = cellX;
                            cz[n] = cellZ;
                            w[n] = FarHeights.word(cellX, cellZ, top);
                            n++;
                        }
                    }
                } finally {
                    cache.close();
                }
                if (n == 0) {
                    synchronized (LOCK) {
                        if (state[slot] == 1) {
                            state[slot] = 2;
                            retryAt[slot] = System.currentTimeMillis() + RETRY_MS;
                        }
                    }
                } else {
                    FarHeights.put(generation, cx, cz, w, n);
                }
                Thread.sleep(1); // leave Distant Horizons its own threads' time
            } catch (InterruptedException e) {
                // watch() only interrupts a question, so this is somebody else's; there is nothing to stop for.
            } catch (LostException e) {
                long lostAt = System.currentTimeMillis();
                if (lostAt - said > SAY_LOST_MS) {
                    said = lostAt;
                    LOG.info("Far heights: Distant Horizons gave {} for a section; going on, and trying it again soon", e.getMessage());
                }
                again(reading);
            } catch (RuntimeException e) {
                LOG.warn("Far heights: reading Distant Horizons' terrain failed ({}); trying again shortly", e.toString());
                again(reading);
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException ie) {
                    // Then it tries again at once.
                }
            }
        }
    }

    /** A section that couldn't be read (its slot, -1 for none yet) is due again in a little while. */
    private static void again(int slot) {
        if (slot >= 0) {
            synchronized (LOCK) {
                state[slot] = 2;
                retryAt[slot] = System.currentTimeMillis() + RETRY_LOST_MS;
            }
        }
    }

    /**
     * Reads a section from Distant Horizons' store here, on this thread, and puts it where the questions about its
     * columns look first. Asked for through the API, it would be read by Distant Horizons' own threads, which take it
     * up only once everything they still have to build for drawing is done: minutes on a slow computer, and with every
     * way the camera moves again. This part isn't API, so a version of Distant Horizons that has it otherwise is asked
     * the long way round (and looked after by watch()).
     */
    private static void fetch(IDhApiLevelWrapper level, int sx, int sz, IDhApiTerrainDataCache cache) {
        if (!direct) {
            return;
        }
        try {
            AbstractDhWorld world = SharedApi.getAbstractDhWorld();
            IDhLevel in = world == null ? null : world.getLevel((ILevelWrapper) level);
            if (in == null) {
                return;
            }
            long place = DhSectionPos.encode(DhSectionPos.SECTION_MINIMUM_DETAIL_LEVEL, sx, sz);
            FullDataSourceV2 data = in.getFullDataProvider().get(place);
            if (data != null) {
                ((DhApiTerrainDataCache) cache).add(place, data);
            }
        } catch (LinkageError | ClassCastException e) {
            direct = false;
            LOG.warn("Far heights: this Distant Horizons keeps its terrain another way ({}); asking for it instead, which is slower",
                    e.toString());
        }
    }

    /** The top of the ground in one column (the highest block that isn't air or a liquid), or UNKNOWN. */
    private static int top(IDhApiTerrainDataRepo repo, IDhApiLevelWrapper level, int x, int z, IDhApiTerrainDataCache cache) {
        synchronized (ASKING) {
            askedAt = System.currentTimeMillis();
            brokenOff = false;
        }
        DhApiResult<DhApiTerrainDataPoint[]> result;
        boolean lost;
        long waited;
        try {
            result = repo.getColumnDataAtBlockPos(level, x, z, cache);
        } finally {
            synchronized (ASKING) {
                askedAt = 0;
                lost = brokenOff;
                waited = patience;
                patience = lost ? Math.min(patience * 2, LONGEST_MS) : LOST_MS;
                if (lost) {
                    Thread.interrupted(); // the answer may have come just before it: none is left for later
                }
            }
        }
        if (lost) {
            throw new LostException(waited);
        }
        if (result == null || !result.success || result.payload == null || result.payload.length == 0) {
            return UNKNOWN;
        }
        int top = level.getMinHeight();
        for (DhApiTerrainDataPoint p : result.payload) {
            if (p == null || p.blockStateWrapper == null || p.blockStateWrapper.isAir() || p.blockStateWrapper.isLiquid()) {
                continue;
            }
            top = Math.max(top, p.topYBlockPos);
        }
        return top;
    }
}
