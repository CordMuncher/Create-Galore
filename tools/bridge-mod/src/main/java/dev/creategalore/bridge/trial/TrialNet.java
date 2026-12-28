package dev.creategalore.bridge.trial;

import dev.creategalore.bridge.CreateGaloreBridge;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** What the Book's screen asks about trying a build out, and what the server tells the client about it. */
public final class TrialNet {
    /** The buttons: try the model on a page, open your eyes, back to the start. */
    public static final int TRY = 0, LEAVE = 1, RESTART = 2;

    private TrialNet() {
    }

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> {
            // Optional: a client without this Bridge version still joins, its book just has no such button.
            var registrar = event.registrar("1").optional();
            registrar.playToServer(Act.TYPE, Act.CODEC, (payload, context) -> {
                if (context.player() instanceof ServerPlayer player) Trials.act(player, payload);
            });
            registrar.playToClient(Eyes.TYPE, Eyes.CODEC,
                    (payload, context) -> dev.creategalore.bridge.client.TrialClient.onEyes(payload));
            registrar.playToClient(State.TYPE, State.CODEC,
                    (payload, context) -> dev.creategalore.bridge.client.TrialClient.onState(payload));
            registrar.playToClient(Refused.TYPE, Refused.CODEC,
                    (payload, context) -> dev.creategalore.bridge.client.TrialClient.onRefused(payload));
        });
    }

    static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CreateGaloreBridge.ID, name));
    }

    /** A button: the page and the model's key (GuideAiNet.drawingKey) for TRY, empty for the others. */
    public record Act(int action, String page, String key) implements CustomPacketPayload {
        public static final Type<Act> TYPE = named("trial_act");
        static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::action,
                ByteBufCodecs.stringUtf8(64), Act::page, ByteBufCodecs.stringUtf8(128), Act::key, Act::new);

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    /** Close the eyes now, or open them once the world round the player shows. */
    public record Eyes(boolean closed) implements CustomPacketPayload {
        public static final Type<Eyes> TYPE = named("trial_eyes");
        static final StreamCodec<RegistryFriendlyByteBuf, Eyes> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Eyes::closed, Eyes::new);

        @Override
        public Type<Eyes> type() {
            return TYPE;
        }
    }

    /** The page of the build being tried ("" at home), and the chats that are paid for. */
    public record State(String page, List<String> paid) implements CustomPacketPayload {
        public static final Type<State> TYPE = named("trial_state");
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), State::page,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(4096)), State::paid, State::new);

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /** Why the button did nothing. */
    public record Refused(String why) implements CustomPacketPayload {
        public static final Type<Refused> TYPE = named("trial_refused");
        static final StreamCodec<RegistryFriendlyByteBuf, Refused> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(512), Refused::why,
                Refused::new);

        @Override
        public Type<Refused> type() {
            return TYPE;
        }
    }
}
