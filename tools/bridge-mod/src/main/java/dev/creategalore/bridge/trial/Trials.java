package dev.creategalore.bridge.trial;

import cn.mlus.thirst.foundation.common.capability.ModAttachment;
import com.momosoftworks.coldsweat.api.util.Temperature;
import com.mojang.logging.LogUtils;
import dev.creategalore.bridge.CreateGaloreBridge;
import dev.creategalore.bridge.PlayerRateLimit;
import dev.creategalore.bridge.guideai.GuideAi;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;
import org.slf4j.Logger;

/**
 * Trying out a build the Book drew before gathering a single block for it. For one diamond per conversation the player
 * closes their eyes and stands in a test world of their own ({@link TrialLevels}, {@link TrialMap}) beside the build as
 * a Schematicannon would leave it, with fuel for it in their hands. When the Book answers with a new version there, the
 * eyes close again and the new one stands at the start.
 *
 * <p>The player in there is another body ({@link BodySwap}); the real one waits as saved data, and is what the game
 * writes to disk, so nothing can be carried in or out and nothing that goes wrong inside can cost anything. Going in
 * asks for what sleeping asks for, and being near where they would wake up, so it is no way out of a fight.
 */
public final class Trials {
    private static final Logger LOG = LogUtils.getLogger();
    /** Blocks from the player's spawn point within which they can start. */
    static final int NEAR_SPAWN = 64;
    /** Ticks since the last hurt or blow after which a fight is over. */
    private static final int FIGHT_TICKS = 15 * 20;
    /** Ticks the eyes take to close before anything moves, and the longest a test ground may take to be ready. */
    private static final int CLOSE_TICKS = 25, READY_TICKS = 30 * 20;
    private static final PlayerRateLimit ACTS = new PlayerRateLimit(6, 1);
    private static final TicketType<ChunkPos> TICKET = TicketType.create("create_galore_trial", Comparator.comparingLong(ChunkPos::toLong), 200);

    public static final DeferredItem<WakeUpItem> WAKE_UP = CreateGaloreBridge.ITEMS.register("wake_up",
            () -> new WakeUpItem(new net.minecraft.world.item.Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    private enum Phase {
        /** The eyes are closing; everything can still be called off. */
        CLOSING,
        /** Eyes closed; the test ground is being made. */
        BUILDING,
        /** Trying it out. */
        INSIDE,
        /** The eyes are closing to wake up at home. */
        LEAVING
    }

    private static final class Session {
        final UUID player;
        /** The conversation the diamond is for, and the build standing (or about to stand) there. */
        String chat, title;
        TrialBuild build;
        TrialKit kit;
        Phase phase = Phase.CLOSING;
        int timer = CLOSE_TICKS;
        /** The body is the empty one, in the test world. */
        boolean inside;
        ServerLevel level;
        int middleX, middleZ;
        /** A newer version from the Book, waiting for the player to close it; the same build again for a fresh start. */
        GuideAi.Offer next;

        Session(UUID player, GuideAi.Offer offer) {
            this.player = player;
            load(offer);
        }

        void load(GuideAi.Offer offer) {
            chat = offer.chat();
            title = offer.title();
            build = new TrialBuild(offer.structure());
            kit = TrialKit.of(build.blocks, offer.words());
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** The server tick each player last hurt or was hurt. */
    private static final Map<UUID, Integer> FOUGHT = new HashMap<>();

    private Trials() {
    }

    /** Whether this block belongs to the staircase put up beside a build, which must never go aboard with it. */
    public static boolean staysBehind(Level level, BlockPos pos) {
        for (Session s : SESSIONS.values()) if (s.level == level && s.build != null && s.build.ownsGangway(pos)) return true;
        return false;
    }

    public static void register(IEventBus modBus) {
        TrialNet.register(modBus);
        modBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> event.register(Registries.CHUNK_GENERATOR,
                ResourceLocation.fromNamespaceAndPath(CreateGaloreBridge.ID, "test_ground"), () -> TrialGenerator.CODEC));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerAboutToStartEvent e) -> TrialLevels.clear(e.getServer()));
        // Railways a crash left behind.
        bus.addListener((ServerStartedEvent e) -> TrialTracks.forget(null));
        bus.addListener((ServerStoppedEvent e) -> {
            SESSIONS.clear();
            FOUGHT.clear();
            TrialLevels.clear(e.getServer());
        });
        bus.addListener(Trials::tick);
        bus.addListener(Trials::commands);
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) sendState(player);
        });
        // The real player is what gets saved after this; only the test ends here.
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            FOUGHT.remove(e.getEntity().getUUID());
            Session s = SESSIONS.remove(e.getEntity().getUUID());
            if (s != null && s.level != null) tidy(s);
        });
        bus.addListener((LivingDamageEvent.Post e) -> {
            if (e.getNewDamage() <= 0) return;
            if (e.getEntity() instanceof ServerPlayer hurt) FOUGHT.put(hurt.getUUID(), hurt.server.getTickCount());
            if (e.getSource().getEntity() instanceof ServerPlayer by && (e.getEntity() instanceof Enemy || e.getEntity() instanceof Player))
                FOUGHT.put(by.getUUID(), by.server.getTickCount());
        });
        // Nothing hurts in there, and nothing kills.
        bus.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player && BodySwap.home(player) != null) e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer player) || BodySwap.home(player) == null) return;
            e.setCanceled(true);
            player.setHealth(player.getMaxHealth());
            restart(player);
        });
        // Nothing and nobody crosses between a test world and a real one; the body swap is the only way.
        bus.addListener(EventPriority.HIGHEST, (EntityTravelToDimensionEvent e) -> {
            if (TrialLevels.is(e.getDimension()) || TrialLevels.is(e.getEntity().level())) e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (EntityJoinLevelEvent e) -> {
            if (e.getEntity() instanceof Mob && TrialLevels.is(e.getLevel())) e.setCanceled(true);
        });
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("imagine")
                .then(Commands.literal("wake").executes(c -> {
                    leave(c.getSource().getPlayerOrException());
                    return 1;
                })).then(Commands.literal("restart").executes(c -> {
                    restart(c.getSource().getPlayerOrException());
                    return 1;
                })));
    }

    // ---------- what others ask ----------

    public static boolean isTrial(Level level) {
        return TrialLevels.is(level);
    }

    public static boolean isTrial(ResourceLocation dimension) {
        return TrialLevels.is(dimension);
    }

    /** Whether this player is trying a build out right now. */
    public static boolean inside(Player player) {
        return player instanceof ServerPlayer p && BodySwap.home(p) != null;
    }

    /** What the player really carries: their own inventory, or the one waiting at home while they are in the test world. */
    public static Inventory inventory(ServerPlayer player) {
        CompoundTag home = BodySwap.home(player);
        if (home == null) return player.getInventory();
        Inventory inv = new Inventory(player);
        inv.load(home.getList("Inventory", Tag.TAG_COMPOUND));
        inv.selected = Math.max(0, Math.min(8, home.getInt("SelectedItemSlot")));
        return inv;
    }

    /** For the Book: what the player is trying out, or null. */
    public static String describe(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.inside) return null;
        return "Eyes closed, trying out a build in the imagined test world: \"" + s.title + "\", standing " + (s.build.afloat
                ? "beside a dock on endless deep water with hoops under it" : "on an endless concrete plain with height walls")
                + ". Tools, endless fuel, Scaffolding and the parts your answers there tell them to add (by item name) are in their inventory; nothing there is real or can be kept, and their own things wait at home "
                + "(what is listed as theirs is what they have at home). A new build_model in this conversation is set up in front of them "
                + "as soon as they close the book.";
    }

    static void sendState(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        TrialNet.send(player, new TrialNet.State(s == null || !s.inside ? "" : s.chat, GuideAi.paid(player.getUUID())));
    }

    // ---------- the buttons ----------

    static void act(ServerPlayer player, TrialNet.Act act) {
        if (!ACTS.tryAcquire(player.getUUID())) return;
        switch (act.action()) {
            case TrialNet.TRY -> tryOut(player, act.page(), act.key());
            case TrialNet.LEAVE -> leave(player);
            case TrialNet.RESTART -> restart(player);
            default -> {
            }
        }
    }

    private static void tryOut(ServerPlayer player, String page, String key) {
        GuideAi.Offer offer = GuideAi.offer(player, page, key);
        if (offer == null) {
            refuse(player, "The book can't find that build any more.");
            return;
        }
        Session s = SESSIONS.get(player.getUUID());
        if (s != null) {
            if (!s.inside || s.phase != Phase.INSIDE) return;
            if (!offer.paid()) {
                refuse(player, "Open your eyes first: this build needs a diamond of its own, and yours are at home.");
                return;
            }
            s.next = offer;
            return;
        }
        String why = refusal(player);
        if (why == null && !offer.paid() && !player.hasInfiniteMaterials() && !player.getInventory().contains(new ItemStack(Items.DIAMOND)))
            why = "Imagining a new build costs one diamond, and you have none on you.";
        if (why != null) {
            refuse(player, why);
            return;
        }
        SESSIONS.put(player.getUUID(), new Session(player.getUUID(), offer));
        TrialNet.send(player, new TrialNet.Eyes(true));
    }

    /** Opens the player's eyes: back home, exactly as they left. */
    public static void leave(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.inside || s.phase != Phase.INSIDE) return;
        s.phase = Phase.LEAVING;
        s.timer = CLOSE_TICKS;
        TrialNet.send(player, new TrialNet.Eyes(true));
    }

    /** The same build again, new, at the start. */
    public static void restart(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.inside || s.phase != Phase.INSIDE) return;
        close(player, s);
    }

    /** The Book answered with another version of a build on this chat; it is set up once the player isn't reading. */
    public static void redesigned(ServerPlayer player, GuideAi.Offer offer) {
        Session s = SESSIONS.get(player.getUUID());
        if (s != null && s.chat.equals(offer.chat())) s.next = offer;
    }

    /** The Book answered on this chat without a new version: what it now tells the player to use, they get. */
    public static void answered(ServerPlayer player, String chat, String words) {
        Session s = SESSIONS.get(player.getUUID());
        if (s != null && s.inside && s.phase == Phase.INSIDE && s.chat.equals(chat)) s.kit.hand(player, words, s.build.blocks);
    }

    private static void close(ServerPlayer player, Session s) {
        s.phase = Phase.CLOSING;
        s.timer = CLOSE_TICKS;
        TrialNet.send(player, new TrialNet.Eyes(true));
    }

    private static void refuse(ServerPlayer player, String why) {
        TrialNet.send(player, new TrialNet.Refused(why));
    }

    /** Why the player can't close their eyes here and now, or null when they can. */
    static String refusal(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return "You can't do that now.";
        if (player.isPassenger() || player.isSleeping() || player.isFallFlying()) return "Stand still on your own feet first.";
        if (!player.onGround() || player.isInWaterOrBubble() || player.isInLava() || GuideAi.onShip(player)) return "Stand on solid ground first, not on a ship or in water.";
        if (player.isOnFire() || player.getAirSupply() < player.getMaxAirSupply() || player.getTicksFrozen() > 0)
            return "You can't let your mind wander like this. Get yourself safe first.";
        if (player.hasInfiniteMaterials()) return null;
        Integer fought = FOUGHT.get(player.getUUID());
        if (fought != null && player.server.getTickCount() - fought < FIGHT_TICKS) return "Your heart is still racing. Wait until you have been safe for a little while.";
        Vec3 at = player.position();
        ServerLevel level = player.serverLevel();
        if (!level.getEntitiesOfClass(Monster.class, new AABB(at.x - 8, at.y - 5, at.z - 8, at.x + 8, at.y + 5, at.z + 8),
                m -> m.isPreventingPlayerRest(player)).isEmpty()) return "You can't close your eyes now; there are monsters nearby.";
        if (!level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32), m -> m.getTarget() == player).isEmpty())
            return "You can't close your eyes now; something is after you.";
        BlockPos spawn = player.getRespawnPosition();
        ResourceKey<Level> where = spawn == null ? Level.OVERWORLD : player.getRespawnDimension();
        if (spawn == null) spawn = player.server.overworld().getSharedSpawnPos();
        if (level.dimension() != where || spawn.distToCenterSqr(at.x, spawn.getY() + 0.5, at.z) > NEAR_SPAWN * NEAR_SPAWN
                || Math.abs(spawn.getY() - at.y) > NEAR_SPAWN)
            return "You can only do this near your spawn point (within " + NEAR_SPAWN + " blocks of your bed).";
        return null;
    }

    // ---------- every tick ----------

    private static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Session s : List.copyOf(SESSIONS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(s.player);
            if (player == null) {
                SESSIONS.remove(s.player);
                continue;
            }
            try {
                step(server, player, s);
            } catch (RuntimeException | LinkageError e) {
                LOG.error("A build test of {} went wrong; bringing them home", player.getGameProfile().getName(), e);
                abort(player, s, "The picture slipped away. Try again.");
            }
        }
        // A second body with no test to belong to, or one that got out of its world by some way unknown: straight home.
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (BodySwap.home(player) == null) continue;
            Session s = SESSIONS.get(player.getUUID());
            if (s != null && s.inside && player.level() == s.level) continue;
            LOG.warn("{} was outside the test world in a test body; bringing them home", player.getGameProfile().getName());
            home(player, s);
        }
    }

    private static void step(MinecraftServer server, ServerPlayer player, Session s) {
        switch (s.phase) {
            case CLOSING -> {
                if (!s.inside) {
                    String why = refusal(player);
                    if (why != null) {
                        abort(player, s, why);
                        return;
                    }
                }
                if (--s.timer > 0) return;
                if (s.next != null) {
                    s.load(s.next);
                    s.next = null;
                }
                s.level = TrialLevels.of(server, s.player);
                int[] middle = TrialMap.middle(TrialLevels.Grounds.next(server), s.build.afloat);
                s.middleX = middle[0];
                s.middleZ = middle[1];
                s.phase = Phase.BUILDING;
                s.timer = READY_TICKS;
            }
            case BUILDING -> {
                ChunkPos middle = new ChunkPos(new BlockPos(s.middleX, 0, s.middleZ));
                // Renewed until the player stands there and holds the ground loaded themselves.
                s.level.getChunkSource().addRegionTicket(TICKET, middle, 6, middle);
                if (!s.inside) {
                    String why = refusal(player);
                    if (why != null) {
                        abort(player, s, why);
                        return;
                    }
                }
                for (ChunkPos c : s.build.chunks(s.middleX, s.middleZ))
                    if (s.level.getChunkSource().getChunkNow(c.x, c.z) == null || !s.level.areEntitiesLoaded(c.toLong())) {
                        if (--s.timer <= 0) abort(player, s, "The picture wouldn't come. Try again in a moment.");
                        return;
                    }
                if (s.inside) tidy(s);
                s.build.place(s.level, s.middleX, s.middleZ);
                arrive(server, player, s);
            }
            case INSIDE -> inside(server, player, s);
            case LEAVING -> {
                if (--s.timer <= 0) home(player, s);
            }
        }
    }

    /** Puts the player beside the build: into another body the first time, by a jump in the same world after that. */
    private static void arrive(MinecraftServer server, ServerPlayer player, Session s) {
        int off = s.build.standOff();
        Vec3 at = new Vec3(s.middleX + off + 0.5, (s.build.afloat ? TrialMap.WATER + 2 : TrialMap.GROUND + 1), s.middleZ + 0.5);
        float yaw = 90, pitch = 0;
        TrialLevels.spawn(s.level, BlockPos.containing(at));
        if (s.inside) {
            player.closeContainer();
            player.stopRiding();
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.connection.teleport(at.x, at.y, at.z, yaw, pitch);
        } else {
            boolean paid = GuideAi.paid(s.player).contains(s.chat) || player.hasInfiniteMaterials();
            if (!paid && !takeDiamond(player)) {
                abort(player, s, "Imagining a new build costs one diamond, and you have none on you.");
                return;
            }
            ServerPlayer body;
            try {
                body = BodySwap.enter(player, s.level, at, yaw, pitch);
            } catch (RuntimeException | LinkageError e) {
                LOG.error("{} got stuck on the way to the test world; they have to join again", player.getGameProfile().getName(), e);
                SESSIONS.remove(s.player);
                if (!paid) {
                    // Whichever body is saved now, it is the real one: with the diamond back in it, or already without it.
                    if (BodySwap.home(player.connection.player) == null) player.getInventory().placeItemBackInInventory(new ItemStack(Items.DIAMOND));
                    else GuideAi.pay(s.player, s.chat);
                }
                player.connection.disconnect(Component.literal("You woke up with a start. Join again: everything is as you left it."));
                return;
            }
            if (body == null) {
                if (!paid) player.getInventory().placeItemBackInInventory(new ItemStack(Items.DIAMOND));
                abort(player, s, "The book couldn't make sure your things stay safe, so you stay here.");
                return;
            }
            player = body;
            s.inside = true;
            if (!paid) GuideAi.pay(s.player, s.chat);
            // Behind closed eyes, the real player and the world round them go to disk together.
            server.saveEverything(true, false, false);
        }
        s.kit.give(player);
        s.phase = Phase.INSIDE;
        s.timer = 0;
        sendState(player);
        TrialNet.send(player, new TrialNet.Eyes(false));
        LOG.info("{} is trying out \"{}\"", player.getGameProfile().getName(), s.title);
    }

    private static boolean takeDiamond(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.is(Items.DIAMOND)) continue;
            stack.shrink(1);
            inv.setChanged();
            return true;
        }
        return false;
    }

    private static void inside(MinecraftServer server, ServerPlayer player, Session s) {
        s.timer++;
        if (player.getY() < s.level.getMinBuildHeight()) {
            restart(player);
            return;
        }
        if (s.next != null && !GuideAi.reading(s.player)) {
            player.displayClientMessage(Component.literal("The book redraws it. You close your eyes...").withStyle(ChatFormatting.GRAY), true);
            close(player, s);
            return;
        }
        if (s.timer % 10 != 0) return;
        s.kit.refill(player);
        s.build.clearGangway(s.level);
        comfort(player);
    }

    /**
     * Nothing in there is felt: no wounds, hunger, thirst, cold or heat. The air is still as cold as it is up there, and
     * the thermometer says so, because that tells whether a build needs a closed cabin.
     */
    private static void comfort(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5);
        player.getFoodData().setExhaustion(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.clearFire();
        player.setTicksFrozen(0);
        for (var effect : List.copyOf(player.getActiveEffects()))
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) player.removeEffect(effect.getEffect());
        if (ModList.get().isLoaded("cold_sweat")) Warmth.keep(player);
        if (ModList.get().isLoaded("thirst")) Thirst.quench(player);
        if (ModList.get().isLoaded("irons_spellbooks")) Mana.fill(player);
    }

    private static final class Warmth {
        /** Sets only the body's own temperature; that of the world round it stays as it is. */
        static void keep(ServerPlayer player) {
            if (Temperature.get(player, Temperature.Trait.CORE) != 0) Temperature.set(player, Temperature.Trait.CORE, 0);
        }
    }

    private static final class Thirst {
        static void quench(ServerPlayer player) {
            var thirst = player.getData(ModAttachment.PLAYER_THIRST.get());
            thirst.setExhaustion(0);
            if (thirst.getThirst() >= 20) return;
            thirst.setThirst(20);
            thirst.updateThirstData(player);
        }
    }

    private static final class Mana {
        /** A new body starts without mana, and that makes people slow. */
        static void fill(ServerPlayer player) {
            MagicData magic = MagicData.getPlayerMagicData(player);
            float full = (float) player.getAttributeValue(AttributeRegistry.MAX_MANA);
            if (magic.getMana() >= full) return;
            magic.setMana(full);
            PacketDistributor.sendToPlayer(player, new SyncManaPacket(magic));
        }
    }

    /** Calls a test off: before going in, nothing has happened yet; after it, the player goes home. */
    private static void abort(ServerPlayer player, Session s, String why) {
        LOG.info("The build test of {} was called off: {}", player.getGameProfile().getName(), why);
        if (s.inside || BodySwap.home(player) != null) {
            home(player, s);
        } else {
            SESSIONS.remove(s.player);
            TrialNet.send(player, new TrialNet.Eyes(false));
        }
        player.server.getPlayerList().getPlayer(s.player).displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
    }

    /** Takes away the ships and railways of the build that was there; the ground itself is simply not used again. */
    private static void tidy(Session s) {
        GuideAi.clearShips(s.level);
        TrialTracks.forget(s.level.dimension());
    }

    /** Back into the real body, where it closed its eyes. */
    private static void home(ServerPlayer player, Session s) {
        SESSIONS.remove(player.getUUID());
        CompoundTag home = BodySwap.home(player);
        if (home == null) return;
        ServerPlayer body;
        try {
            ServerLevel level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(home.getString("Dimension"))));
            ListTag pos = home.getList("Pos", Tag.TAG_DOUBLE);
            Vec3 at = new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
            if (level == null) {
                level = player.server.overworld();
                at = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
            }
            body = BodySwap.leave(player, level, room(level, at));
        } catch (RuntimeException | LinkageError e) {
            // Their real data is what is saved when they go, and joining again reads it the ordinary way.
            LOG.error("Couldn't bring {} home from the test world; they have to join again", player.getGameProfile().getName(), e);
            player.connection.disconnect(Component.literal("You woke up with a start. Join again: everything is as you left it."));
            return;
        }
        if (s != null && s.level != null) tidy(s);
        sendState(body);
        TrialNet.send(body, new TrialNet.Eyes(false));
        LOG.info("{} is back home from the test world", body.getGameProfile().getName());
    }

    /** The place itself, or the nearest one with room if something was built there meanwhile. */
    private static Vec3 room(ServerLevel level, Vec3 at) {
        level.getChunkAt(BlockPos.containing(at));
        List<Vec3> tries = new ArrayList<>();
        for (int x = -3; x <= 3; x++)
            for (int y = -3; y <= 6; y++)
                for (int z = -3; z <= 3; z++) tries.add(at.add(x, y, z));
        tries.sort(Comparator.comparingDouble(p -> p.distanceToSqr(at)));
        for (Vec3 p : tries) {
            AABB box = EntityType.PLAYER.getDimensions().makeBoundingBox(p).deflate(0.01);
            if (level.noCollision(box) && !level.containsAnyLiquid(box)) return p;
        }
        return at;
    }
}
