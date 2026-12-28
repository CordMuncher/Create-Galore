package dev.creategalore.bridge.trial;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackGraph;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Create keeps every railway of every world in one list, saved with the overworld. Tracks and trains tried out in a test
 * world would stay in it for good, so they are taken out when the test ends.
 */
final class TrialTracks {
    private TrialTracks() {
    }

    /** Forgets the railways of one test world, or of all of them when given null. */
    static void forget(ResourceKey<Level> world) {
        for (Train train : List.copyOf(Create.RAILWAYS.trains.values()))
            if (train.graph != null && isIn(train.graph, world)) Create.RAILWAYS.removeTrain(train.id);
        for (TrackGraph graph : List.copyOf(Create.RAILWAYS.trackNetworks.values())) {
            if (!isIn(graph, world)) continue;
            Create.RAILWAYS.sync.graphRemoved(graph);
            Create.RAILWAYS.removeGraphAndGroup(graph);
        }
    }

    /** A test world has no way out for a track, so one end tells for the whole network. */
    private static boolean isIn(TrackGraph graph, ResourceKey<Level> world) {
        return graph.getNodes().stream().findFirst().map(n -> world == null ? TrialLevels.is(n.dimension) : n.dimension == world).orElse(false);
    }
}
