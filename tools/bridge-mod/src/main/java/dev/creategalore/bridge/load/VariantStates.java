package dev.creategalore.bridge.load;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Finds the block states a blockstate file's variant ("facing=north,lit=true") names without asking every state.
 * Vanilla checks all states of the block for each variant, which is states x variants: blocks with thousands of both
 * made up over a third of a launch's resource loading, on one thread. Here each property is read from every state once,
 * into one bit set per value, and a variant is the AND of its values' sets. The result is the same states, in the same
 * order, as the vanilla filter gives.
 */
public final class VariantStates {
    /** Below this many states the vanilla filter is as fast. */
    private static final int WORTH_IT = 32;

    private final StateDefinition<Block, BlockState> definition;
    private final List<BlockState> states;
    /** Property to (value to positions in {@link #states} that hold it); filled the first time a variant names it. */
    private final Map<Property<?>, Map<Comparable<?>, BitSet>> byValue = new HashMap<>();
    /** The states of the definition's own block, which is the vanilla filter's first test. */
    private final BitSet own;

    private VariantStates(StateDefinition<Block, BlockState> definition) {
        this.definition = definition;
        states = definition.getPossibleStates();
        own = new BitSet(states.size());
        Block block = definition.getOwner();
        for (int i = 0; i < states.size(); i++) if (states.get(i).is(block)) own.set(i);
    }

    /** The vanilla test for one variant, together with what it was made from. */
    public record Variant(StateDefinition<Block, BlockState> definition, Map<Property<?>, Comparable<?>> wanted,
            Predicate<BlockState> vanilla) implements Predicate<BlockState> {
        @Override
        public boolean test(BlockState state) {
            return vanilla.test(state);
        }

        public boolean worthIndexing() {
            return !wanted.isEmpty() && definition.getPossibleStates().size() >= WORTH_IT;
        }
    }

    /** The index for this definition: the last one made if it is the same block, else a new one. */
    public static VariantStates of(VariantStates last, StateDefinition<Block, BlockState> definition) {
        return last != null && last.definition == definition ? last : new VariantStates(definition);
    }

    /** The states the variant names, in the order the block lists them. */
    public Stream<BlockState> matching(Map<Property<?>, Comparable<?>> wanted) {
        BitSet found = (BitSet) own.clone();
        for (Map.Entry<Property<?>, Comparable<?>> want : wanted.entrySet()) {
            BitSet holding = byValue.computeIfAbsent(want.getKey(), this::index).get(want.getValue());
            if (holding == null) return Stream.empty();
            found.and(holding);
        }
        return found.stream().mapToObj(states::get);
    }

    private Map<Comparable<?>, BitSet> index(Property<?> property) {
        Map<Comparable<?>, BitSet> positions = new HashMap<>();
        for (int i = 0; i < states.size(); i++) {
            positions.computeIfAbsent(states.get(i).getValue(property), v -> new BitSet(states.size())).set(i);
        }
        return positions;
    }
}
