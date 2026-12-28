package dev.creategalore.bridge.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.creategalore.bridge.guideai.Models;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * The book's 3D models: real blocks drawn as a small hologram on the page, which the player turns by dragging and
 * zooms with the wheel. Each block is drawn from its own model, faces hidden behind a neighbour are skipped, blocks
 * with moving parts (Create's shafts, cogs, water wheels, press heads, mixer whisks) also get their block entity
 * renderer as in the world, chests and other entity-drawn blocks are drawn as their item, and water and lava flow
 * as in the world (stained glass where they can't be drawn). Labels sit beside the model with a line to their spot,
 * so they never cover it; middle-drag moves the model in its box. Parts that move as Create contraptions (what a
 * bearing turns, a piston pushes, a pulley lowers or a gantry carries) play their motion over and over, with their
 * Super Glue areas outlined while the mouse is over the model.
 */
final class ModelView {
    private static final int CANVAS = 0xFFE6DABA, FRAME = 0xFF8A7250, INK = 0xFF2B2014, FADED = 0xFF6E5E48, PAPER = 0xEEF9EED2;
    private static final Direction[] SIDES = Direction.values();
    /** The angle a model is first seen from: from the front, a little to the right and above. */
    static final float YAW = -35, PITCH = 28;

    private record Label(String text, float x, float y, float z) {
    }

    /** A run of cells the book changed on a build copied from the world: added or replaced, or taken out. */
    private record Change(int x, int y, int z, int x2, int y2, int z2, boolean removed) {
    }

    private static final int ADDED = 0xFF2FA12F, REMOVED = 0xFFD03A2A, GLUE = 0xFFA8C23A;

    /**
     * A moving part as the server worked it out: turning round the axis through its bearing's centre, or sliding a
     * number of blocks one way and back, taking {@code seconds} for its motion at the speed it is driven.
     */
    private record Mover(boolean turn, Direction.Axis axis, float px, float py, float pz, float degrees, int dx, int dy, int dz,
                         int blocks, float seconds, List<int[]> glue, int[] rope, int ropeEnd) {
        /** Seconds spent resting at each end of a motion that goes there and back. */
        static final float REST = 0.8f;

        /** How far along the part is at {@code t} seconds: degrees turned, or blocks travelled. */
        float at(float t) {
            float run = Math.max(0.4f, seconds);
            if (turn && Math.abs(degrees) >= 360) return degrees * ((t % run) / run);
            float cycle = 2 * run + 2 * REST, c = t % cycle;
            float f = c < run ? c / run : c < run + REST ? 1 : c < 2 * run + REST ? 1 - (c - run - REST) / run : 0;
            return (turn ? degrees : blocks) * f;
        }
    }

    private final List<Mover> moving = new ArrayList<>();
    /** Which moving part each cell rides on, 1 and up, or 0 for a cell that stays put; null when nothing moves. */
    private byte[] group;
    /** True while the moving parts play; the player can stop them to look at the build at rest. */
    private boolean playing = true;
    /** True while a frame is drawn with its parts moved apart: blocks then only hide faces of blocks on the same part. */
    private boolean apart;
    private final long start = System.currentTimeMillis();
    /** How far from the model's centre its moving parts reach anywhere in their motion, to fit them in the box. */
    private float reach;

    final String title, caption;
    private final int sx, sy, sz;
    private final BlockState[] cells;
    private final List<Label> labels = new ArrayList<>();
    private final List<Change> changes = new ArrayList<>();
    /** What its schematic carries besides the blocks: settings, what each copycat wears, glue. */
    private dev.creategalore.bridge.guideai.ModelSchematic schematic;
    private final Map<BlockState, Boolean> hasQuads = new HashMap<>(), hasWorldQuads = new HashMap<>();
    /**
     * Block entities for the blocks whose moving parts are drawn by a block entity renderer (Create's shafts, cogs, water
     * wheels, press heads, mixer whisks, fan blades, belts), set in a small world of their own so their renderers draw
     * them as they look placed; null where a block has none. Made on the first draw.
     */
    private BlockEntity[] movers;
    private boolean moversMade;
    /**
     * What a block's own saved data gives its model, by cell: the block a copycat wears. Null where a block has no such
     * data, and for the whole model when none has.
     */
    private ModelData[] worn;
    /** The faces of those blocks, kept after the first draw: a copycat cuts its faces out of the block it wears each time it is asked. */
    private final Map<Integer, List<Faces>> wornFaces = new HashMap<>();

    /** A block's faces of one kind of texture (solid, see-through), by the side they lie on; the last list is for the rest. */
    private record Faces(RenderType type, List<List<BakedQuad>> sides) {
    }
    /** The model's blocks in a small world of their own (Create's), so water and lava flow and look as placed; null without it. */
    private net.minecraft.world.level.BlockAndTintGetter world;
    /**
     * Create draws its shafts, cogs and other turning parts from their block entities, and its models hand out their
     * shapes only when asked for a "virtual" block (the way Ponder scenes draw them); ask the same way.
     */
    private static final ModelData DATA = virtualData();
    /** What a block's model gets in a real world: Create's kinetic models then leave their turning parts to the renderer. */
    private static final ModelData WORLD = ModelData.EMPTY;

    private static ModelData virtualData() {
        try {
            return Ponder.data();
        } catch (LinkageError e) {
            return ModelData.EMPTY;
        }
    }

    /** Kept apart so Ponder's classes are only touched when it is there (it comes inside Create). */
    private static final class Ponder {
        static ModelData data() {
            return net.createmod.ponder.render.VirtualRenderHelper.VIRTUAL_DATA;
        }
    }
    float yaw = YAW, pitch = PITCH, zoom = 1, panX, panY;

    private ModelView(String title, String caption, int sx, int sy, int sz) {
        this.title = title;
        this.caption = caption;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.cells = new BlockState[sx * sy * sz];
    }

    static boolean isModel(String json) {
        return json.startsWith("{\"type\":\"model\"");
    }

    /** The model in the book's JSON; a block this game doesn't know is left out rather than failing the page. */
    static ModelView parse(String json) {
        try {
            return parse(JsonParser.parseString(json).getAsJsonObject());
        } catch (RuntimeException e) {
            return new ModelView("", "(a model that couldn't be read)", 1, 1, 1);
        }
    }

    static ModelView parse(JsonObject o) {
        JsonArray size = o.getAsJsonArray("size");
        int sx = clamp(size.get(0).getAsInt()), sy = clamp(size.get(1).getAsInt()), sz = clamp(size.get(2).getAsInt());
        ModelView m = new ModelView(str(o, "title"), str(o, "caption"), sx, sy, sz);
        Map<String, BlockState> parsed = new HashMap<>();
        if (o.has("palette") && o.get("palette").isJsonArray()) {
            dev.creategalore.bridge.guideai.ModelSchematic.runs(o, (p, state) -> {
                if (p.getX() < sx && p.getY() < sy && p.getZ() < sz) m.cells[m.index(p.getX(), p.getY(), p.getZ())] = state.isAir() ? null : state;
            });
        } else for (JsonElement e : o.getAsJsonArray("blocks")) {
            try {
                JsonObject b = e.getAsJsonObject();
                BlockState state = parsed.computeIfAbsent(str(b, "state"), ModelView::state);
                if (state == null) continue;
                for (int x = b.get("x").getAsInt(); x <= Math.min(sx - 1, b.get("x2").getAsInt()); x++)
                    for (int y = b.get("y").getAsInt(); y <= Math.min(sy - 1, b.get("y2").getAsInt()); y++)
                        for (int z = b.get("z").getAsInt(); z <= Math.min(sz - 1, b.get("z2").getAsInt()); z++)
                            if (x >= 0 && y >= 0 && z >= 0) m.cells[m.index(x, y, z)] = state.isAir() ? null : state;
            } catch (RuntimeException ignored) {
                // skip the entry
            }
        }
        if (o.has("changes") && o.get("changes").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("changes")) {
                try {
                    JsonArray r = e.getAsJsonArray();
                    m.changes.add(new Change(r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt(), r.get(3).getAsInt(),
                            r.get(4).getAsInt(), r.get(5).getAsInt(), r.get(6).getAsInt() == 1));
                } catch (RuntimeException ignored) {
                    // skip the run
                }
            }
        }
        m.schematic = new dev.creategalore.bridge.guideai.ModelSchematic(o, m::at);
        if (o.has("moving") && o.get("moving").isJsonArray()) m.moving(o.getAsJsonArray("moving"));
        if (o.has("labels") && o.get("labels").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("labels")) {
                try {
                    JsonObject l = e.getAsJsonObject();
                    m.labels.add(new Label(str(l, "text"), l.get("x").getAsInt() + 0.5f, l.get("y").getAsInt() + 0.5f,
                            l.get("z").getAsInt() + 0.5f));
                } catch (RuntimeException ignored) {
                    // skip the label
                }
            }
        }
        return m;
    }

    private void moving(JsonArray in) {
        for (JsonElement e : in) {
            if (moving.size() >= 120) break;
            try {
                JsonObject p = e.getAsJsonObject();
                boolean turn = str(p, "kind").equals("turn");
                Direction.Axis axis = turn ? Direction.Axis.byName(str(p, "axis")) : null;
                if (turn && axis == null) continue;
                JsonArray pivot = turn ? p.getAsJsonArray("pivot") : null, step = turn ? null : p.getAsJsonArray("step");
                List<int[]> glue = new ArrayList<>();
                if (p.has("glue")) for (JsonElement g : p.getAsJsonArray("glue")) {
                    JsonArray b = g.getAsJsonArray();
                    glue.add(new int[] {b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(), b.get(3).getAsInt(), b.get(4).getAsInt(),
                            b.get(5).getAsInt()});
                }
                Mover mv = new Mover(turn, axis, turn ? pivot.get(0).getAsInt() + 0.5f : 0, turn ? pivot.get(1).getAsInt() + 0.5f : 0,
                        turn ? pivot.get(2).getAsInt() + 0.5f : 0, turn ? p.get("degrees").getAsFloat() : 0, turn ? 0 : step.get(0).getAsInt(),
                        turn ? 0 : step.get(1).getAsInt(), turn ? 0 : step.get(2).getAsInt(), turn ? 0 : p.get("blocks").getAsInt(),
                        p.get("seconds").getAsFloat(), glue, rope(p), ropeEnd(p));
                moving.add(mv);
                if (group == null) group = new byte[cells.length];
                float cx = sx / 2f, cy = sy / 2f, cz = sz / 2f;
                for (JsonElement r : p.getAsJsonArray("cells")) {
                    JsonArray a = r.getAsJsonArray();
                    for (int x = Math.max(0, a.get(0).getAsInt()); x <= Math.min(sx - 1, a.get(3).getAsInt()); x++) {
                        int y = a.get(1).getAsInt(), z = a.get(2).getAsInt();
                        if (y < 0 || z < 0 || y >= sy || z >= sz || group[index(x, y, z)] != 0) continue;
                        group[index(x, y, z)] = (byte) moving.size();
                        for (int corner = 0; corner < 8; corner++) {
                            float qx = x + (corner & 1), qy = y + (corner >> 1 & 1), qz = z + (corner >> 2 & 1);
                            float far = turn ? (float) Math.sqrt(sq(qx - mv.px) + sq(qy - mv.py) + sq(qz - mv.pz))
                                    + (float) Math.sqrt(sq(mv.px - cx) + sq(mv.py - cy) + sq(mv.pz - cz))
                                    : (float) Math.sqrt(sq(qx + mv.dx * mv.blocks - cx) + sq(qy + mv.dy * mv.blocks - cy) + sq(qz + mv.dz * mv.blocks - cz));
                            reach = Math.max(reach, far);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // a moving part that can't be read stays still
            }
        }
    }

    /** A pulley's cell, for its rope; null for other movers. */
    private static int[] rope(JsonObject p) {
        if (!p.has("rope")) return null;
        JsonArray r = p.getAsJsonArray("rope");
        return new int[] {r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt()};
    }

    /** The top of a pulley's load at rest (one above its highest cell under the pulley), where the rope ends. */
    private static int ropeEnd(JsonObject p) {
        int[] r = rope(p);
        if (r == null) return 0;
        int top = Integer.MIN_VALUE;
        for (JsonElement e : p.getAsJsonArray("cells")) {
            JsonArray a = e.getAsJsonArray();
            if (a.get(0).getAsInt() <= r[0] && a.get(3).getAsInt() >= r[0] && a.get(2).getAsInt() == r[2]) top = Math.max(top, a.get(1).getAsInt() + 1);
        }
        return top == Integer.MIN_VALUE ? r[1] : top;
    }

    /** A pulley's rope from its block down to its load, wherever the load is now. */
    private void ropeLine(PoseStack pose, MultiBufferSource.BufferSource buffers, Mover mv, float along) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float x = mv.rope[0] + 0.5f, z = mv.rope[2] + 0.5f, top = mv.rope[1], bottom = mv.ropeEnd + mv.dy * along;
        if (bottom >= top) return;
        var last = pose.last();
        lines.addVertex(last, x, top, z).setColor(0x5A, 0x46, 0x30, 255).setNormal(last, 0, -1, 0);
        lines.addVertex(last, x, bottom, z).setColor(0x5A, 0x46, 0x30, 255).setNormal(last, 0, -1, 0);
        buffers.endBatch(RenderType.lines());
    }

    private static float sq(float v) {
        return v * v;
    }

    /** Moving parts play unless stopped. */
    boolean moves() {
        return !moving.isEmpty();
    }

    private int groupOf(int x, int y, int z) {
        return group == null ? 0 : group[index(x, y, z)];
    }

    /** A neighbour as far as hiding faces goes: while parts are moved apart, only blocks on the same part count. */
    private BlockState near(int x, int y, int z, int own) {
        BlockState s = at(x, y, z);
        if (s == null || !apart) return s;
        return groupOf(x, y, z) == own ? s : null;
    }

    private static BlockState state(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (Exception e) {
            return null;
        }
    }

    /** A fluid block has no model; where the fluid can't be drawn as in the world, show it as glass of its colour. */
    private static BlockState glassFor(BlockState s) {
        if (s.getFluidState().is(FluidTags.LAVA)) return Blocks.ORANGE_STAINED_GLASS.defaultBlockState();
        if (s.getFluidState().is(FluidTags.WATER)) return Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        return Blocks.WHITE_STAINED_GLASS.defaultBlockState();
    }

    private static boolean pureFluid(BlockState s) {
        return !s.getFluidState().isEmpty() && s.getRenderShape() == RenderShape.INVISIBLE;
    }

    private static int clamp(int v) {
        return Math.max(1, Math.min(Models.MAX_SIZE, v));
    }

    private int index(int x, int y, int z) {
        return (y * sz + z) * sx + x;
    }

    private BlockState at(net.minecraft.core.BlockPos p) {
        return at(p.getX(), p.getY(), p.getZ());
    }

    private BlockState at(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz ? null : cells[index(x, y, z)];
    }

    /** Whether this is a craft the player assembles and drives, sails or flies: every one has a Physics Assembler. */
    private boolean vehicle() {
        if (vehicle == null) {
            vehicle = false;
            for (BlockState s : cells) {
                if (s != null && BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals("simulated:physics_assembler")) {
                    vehicle = true;
                    break;
                }
            }
        }
        return vehicle;
    }

    private Boolean vehicle;

    // ---------- on the page ----------

    /** Height of the box the model turns in, for a page this wide. */
    static int boxHeight(int width) {
        return Math.max(80, Math.min(170, width * 3 / 5));
    }

    int screenHeight(Font font, int width) {
        int h = boxHeight(width) + 6;
        if (!title.isEmpty()) h += font.lineHeight + 2;
        if (!caption.isEmpty()) h += font.split(Component.literal(caption), width).size() * font.lineHeight + 2;
        return h;
    }

    /** Where the box was last painted, for dragging and zooming: x, y, w, h. */
    final int[] box = new int[4];

    /** Paints title, the turning model in its box, and the caption; with hint, says what the mouse can do. */
    void paint(GuiGraphics g, Font font, int left, int top, int width, String hint) {
        int y = top;
        if (!title.isEmpty()) {
            g.drawString(font, title, left + (width - font.width(title)) / 2, y, INK, false);
            y += font.lineHeight + 2;
        }
        int bw = width - 4, bh = boxHeight(width), bx = left + 2, by = y + 2;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, FRAME);
        g.fill(bx, by, bx + bw, by + bh, CANVAS);
        box[0] = bx;
        box[1] = by;
        box[2] = bw;
        box[3] = bh;
        draw(g, font, bx, by, bw, bh, yaw, pitch, zoom, panX, panY);
        glueShown = hint != null;
        // The buttons and the hint stand above the note.
        if (hint != null && vehicle()) bh -= vehicleNote(g, font, bx, by, bw, bh);
        int buttonW = schematicButton(g, font, bx, by, bw, bh, hint != null);
        buttonW += moveButton(g, font, bx + buttonW + (buttonW > 0 ? 4 : 0), by, bw - buttonW, bh, hint != null);
        tryButton(g, font, bx, by, bw, hint != null);
        if (hint != null) {
            List<FormattedCharSequence> lines = font.split(Component.literal(hint), Math.max(60, bw - buttonW - 16));
            int hw = 0;
            for (FormattedCharSequence l : lines) hw = Math.max(hw, font.width(l));
            hw += 6;
            int hh = lines.size() * 10;
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(bx + bw - hw - 2, by + bh - hh - 2, bx + bw - 2, by + bh - 2, PAPER);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), bx + bw - hw + 1, by + bh - hh - 1 + i * 10, FADED, false);
            g.pose().popPose();
        }
        y = by + box[3] + 4;
        if (!caption.isEmpty()) {
            for (FormattedCharSequence s : font.split(Component.literal(caption), width)) {
                g.drawString(font, s, left + (width - font.width(s)) / 2, y, FADED, false);
                y += font.lineHeight;
            }
        }
    }

    /** Along the bottom left of a vehicle's box while the mouse is over it: its numbers are estimates. Returns its height. */
    private static int vehicleNote(GuiGraphics g, Font font, int bx, int by, int bw, int bh) {
        List<FormattedCharSequence> lines = font.split(Component.literal("Numbers are estimates."), bw - 10);
        int w = 0, h = lines.size() * 10 + 1, y = by + bh - h - 2;
        for (FormattedCharSequence l : lines) w = Math.max(w, font.width(l));
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(bx + 2, y, bx + w + 8, y + h, PAPER);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), bx + 5, y + 1 + i * 10, FADED, false);
        g.pose().popPose();
        return h + 1;
    }

    // ---------- saving as a Create schematic ----------

    /** Where the schematic button was last painted (x, y, w, h); w is 0 while it isn't shown. */
    private final int[] saveButton = new int[4];
    /** What the button says for a while after a save (the file name), and until when. */
    private String saved;
    private long savedUntil;

    /**
     * "Save as schematic" in the box's bottom left corner while the mouse is over the model, and the file name for a
     * while after a save; its width, or 0 when not shown.
     */
    private int schematicButton(GuiGraphics g, Font font, int bx, int by, int bw, int bh, boolean over) {
        boolean justSaved = saved != null && System.currentTimeMillis() < savedUntil;
        saveButton[2] = 0;
        if (!over && !justSaved) return 0;
        String text = justSaved ? "Saved: " + saved : "Save as schematic";
        int w = Math.min(bw - 8, font.width(text) + 8), x = bx + 2, y = by + bh - 14;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x, y, x + w, y + 12, FRAME);
        g.fill(x + 1, y + 1, x + w - 1, y + 11, justSaved ? 0xFFDCEBC8 : PAPER);
        g.drawString(font, font.plainSubstrByWidth(text, w - 6), x + 4, y + 2, INK, false);
        g.pose().popPose();
        if (!justSaved) {
            saveButton[0] = x;
            saveButton[1] = y;
            saveButton[2] = w;
            saveButton[3] = 12;
        }
        return w;
    }

    // ---------- trying it out ----------

    /** Where the button to try the build out was last painted (x, y, w, h); w is 0 while it isn't shown. */
    private final int[] tryButton = new int[4];
    /** What that button says, set by the page before each paint; null for none. */
    String tryLabel;
    /** Why the server said no, shown under the button for a while, and until when. */
    private String refused;
    private long refusedUntil;

    /** Top right of the box while the mouse is over the model: closes the player's eyes and stands them beside this build. */
    private void tryButton(GuiGraphics g, Font font, int bx, int by, int bw, boolean over) {
        tryButton[2] = 0;
        boolean said = refused != null && System.currentTimeMillis() < refusedUntil;
        if (tryLabel == null || !over && !said) return;
        int w = Math.min(bw - 4, font.width(tryLabel) + 10), x = bx + bw - w - 2, y = by + 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x, y, x + w, y + 14, FRAME);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, 0xFFDCEBC8);
        g.drawString(font, font.plainSubstrByWidth(tryLabel, w - 6), x + 5, y + 3, INK, false);
        if (said) {
            List<FormattedCharSequence> lines = font.split(Component.literal(refused), Math.min(bw - 12, 200));
            int lw = 0, ly = y + 16;
            for (FormattedCharSequence l : lines) lw = Math.max(lw, font.width(l));
            g.fill(bx + bw - lw - 10, ly, bx + bw - 2, ly + lines.size() * 10 + 4, PAPER);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), bx + bw - lw - 6, ly + 3 + i * 10, 0xFF9A2A1A, false);
        }
        g.pose().popPose();
        tryButton[0] = x;
        tryButton[1] = y;
        tryButton[2] = w;
        tryButton[3] = 14;
    }

    boolean overTryButton(double mx, double my) {
        return tryButton[2] > 0 && mx >= tryButton[0] && mx < tryButton[0] + tryButton[2] && my >= tryButton[1] && my < tryButton[1] + tryButton[3];
    }

    void refused(String why) {
        refused = why;
        refusedUntil = System.currentTimeMillis() + 7000;
    }

    /** Where the play/stop button was last painted (x, y, w, h); w is 0 while it isn't shown. */
    private final int[] playButton = new int[4];
    private boolean glueShown;

    /** "Stop" or "Move" beside the schematic button for a model with moving parts; its width plus a gap, or 0. */
    private int moveButton(GuiGraphics g, Font font, int x, int by, int room, int bh, boolean over) {
        playButton[2] = 0;
        if (!over || moving.isEmpty()) return 0;
        String text = playing ? "Stop moving" : "Move";
        int w = Math.min(room - 8, font.width(text) + 8), y = by + bh - 14;
        if (w < 20) return 0;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x, y, x + w, y + 12, FRAME);
        g.fill(x + 1, y + 1, x + w - 1, y + 11, PAPER);
        g.drawString(font, font.plainSubstrByWidth(text, w - 6), x + 4, y + 2, INK, false);
        g.pose().popPose();
        playButton[0] = x;
        playButton[1] = y;
        playButton[2] = w;
        playButton[3] = 12;
        return w + 4;
    }

    boolean overMoveButton(double mx, double my) {
        return playButton[2] > 0 && mx >= playButton[0] && mx < playButton[0] + playButton[2] && my >= playButton[1]
                && my < playButton[1] + playButton[3];
    }

    void togglePlaying() {
        playing = !playing;
    }

    boolean overSchematicButton(double mx, double my) {
        return saveButton[2] > 0 && mx >= saveButton[0] && mx < saveButton[0] + saveButton[2] && my >= saveButton[1]
                && my < saveButton[1] + saveButton[3];
    }

    void showSaved(String fileName) {
        saved = fileName;
        savedUntil = System.currentTimeMillis() + 5000;
    }

    /** The model as a structure file, or null for one with nothing in it: see ModelSchematic. */
    net.minecraft.nbt.CompoundTag structure() {
        return schematic == null ? null : schematic.structure(sx, sy, sz, this::at);
    }

    void turn(double dx, double dy) {
        yaw += (float) dx * 0.9f;
        pitch = Math.max(-89, Math.min(89, pitch + (float) dy * 0.9f));
    }

    void pan(double dx, double dy) {
        panX += (float) dx;
        panY += (float) dy;
    }

    void zoom(double steps) {
        zoom = Math.max(0.5f, Math.min(4f, zoom * (float) Math.pow(1.15, steps)));
    }

    void draw(GuiGraphics g, Font font, int x, int y, int w, int h, float yaw, float pitch, float zoom) {
        draw(g, font, x, y, w, h, yaw, pitch, zoom, 0, 0);
    }

    /**
     * Draws the model in the box (x, y, w, h) at this angle, moved by (panX, panY). With labels and room for them, the
     * model keeps to the middle and the labels stand in columns either side, each with a line to its spot.
     */
    void draw(GuiGraphics g, Font font, int x, int y, int w, int h, float yaw, float pitch, float zoom, float panX, float panY) {
        Minecraft mc = Minecraft.getInstance();
        g.flush();
        g.enableScissor(x, y, x + w, y + h);
        PoseStack pose = g.pose();
        pose.pushPose();
        int gutter = labels.isEmpty() || w < 150 ? 0 : Math.min(w / 4, labelWidth(font) + 10);
        float radius = Math.max(0.5f * (float) Math.sqrt(sx * sx + sy * sy + sz * sz), reach);
        float scale = Math.min(w - 2 * gutter, h) / (2 * radius) * 0.95f * zoom;
        pose.translate(x + w / 2f + panX, y + h / 2f + panY, 50 + radius * scale);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-sx / 2f, -sy / 2f, -sz / 2f);
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        RandomSource random = RandomSource.create();
        if (!moversMade) {
            moversMade = true;
            makeMovers(mc);
        }
        apart = playing && !moving.isEmpty();
        float t = (System.currentTimeMillis() - start) / 1000f;
        for (int part = 0; part <= (apart ? moving.size() : 0); part++) {
            Mover mv = part == 0 ? null : moving.get(part - 1);
            float along = mv == null ? 0 : mv.at(t);
            // A pulley's rope stays with the pulley, so it is drawn before the load moves.
            if (mv != null && mv.rope != null) ropeLine(pose, buffers, mv, along);
            if (mv != null) {
                pose.pushPose();
                if (mv.turn) {
                    pose.translate(mv.px, mv.py, mv.pz);
                    pose.mulPose((mv.axis == Direction.Axis.X ? Axis.XP : mv.axis == Direction.Axis.Y ? Axis.YP : Axis.ZP).rotationDegrees(along));
                    pose.translate(-mv.px, -mv.py, -mv.pz);
                } else {
                    pose.translate(mv.dx * along, mv.dy * along, mv.dz * along);
                }
            }
            drawCells(mc, blocks, pose, buffers, random, part);
            if (mv != null) {
                if (glueShown) glue(pose, buffers, mv);
                pose.popPose();
            }
        }
        if (!apart) for (Mover mv : moving) {
            if (glueShown) glue(pose, buffers, mv);
            if (mv.rope != null) ropeLine(pose, buffers, mv, 0);
        }
        g.flush();
        if (!changes.isEmpty()) outlineChanges(pose, buffers);
        // Where each label's cell lands on screen, while the model's transform is still in place.
        List<float[]> spots = new ArrayList<>();
        for (Label l : labels) {
            Vector3f v = pose.last().pose().transformPosition(new Vector3f(l.x, l.y, l.z));
            spots.add(new float[] {v.x, v.y});
        }
        pose.popPose();
        // The model is drawn in front of the page; later page parts and tooltips must draw over it, not behind it.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        if (gutter == 0) {
            for (int i = 0; i < labels.size(); i++) {
                float[] p = spots.get(i);
                int px = Math.round(p[0]), py = Math.round(p[1]), tw = font.width(labels.get(i).text);
                int lx = Math.min(px + 5, x + w - tw - 3), ly = py - 4;
                g.fill(px - 1, py - 1, px + 2, py + 2, INK);
                g.fill(lx - 2, ly - 2, lx + tw + 2, ly + font.lineHeight, PAPER);
                g.drawString(font, labels.get(i).text, lx, ly, INK, false);
            }
        } else {
            sideLabels(g, font, spots, x, y, w, h, gutter, x + w / 2f + panX);
        }
        if (!changes.isEmpty() || glueShown && moving.stream().anyMatch(mv -> !mv.glue.isEmpty())) legend(g, font, x + 3, y + 3);
        g.disableScissor();
    }

    /** The cells of one moving part (or, for 0, every cell that stays put; every cell while nothing is moved apart). */
    private void drawCells(Minecraft mc, BlockRenderDispatcher blocks, PoseStack pose, MultiBufferSource.BufferSource buffers,
                           RandomSource random, int part) {
        for (int by = 0; by < sy; by++)
            for (int bz = 0; bz < sz; bz++)
                for (int bx = 0; bx < sx; bx++) {
                    BlockState state = cells[index(bx, by, bz)];
                    if (state == null || apart && groupOf(bx, by, bz) != part || hidden(bx, by, bz)) continue;
                    if (!state.getFluidState().isEmpty() && !fluid(mc, state, bx, by, bz, pose, buffers) && pureFluid(state)) {
                        state = glassFor(state);
                    }
                    if (pureFluid(state)) continue;
                    pose.pushPose();
                    pose.translate(bx, by, bz);
                    try {
                        BlockEntity mover = movers == null ? null : movers[index(bx, by, bz)];
                        if (mover != null && !drawMover(mc, mover, state, bx, by, bz, pose, buffers, random)) movers[index(bx, by, bz)] = null;
                        if (movers == null || movers[index(bx, by, bz)] == null) block(mc, blocks, state, bx, by, bz, pose, buffers, random);
                    } catch (RuntimeException ignored) {
                        // a block whose model can't be drawn out of the world is left out
                    }
                    pose.popPose();
                }
        // Each part's blocks go out with its own transform before the next part changes it.
        buffers.endBatch();
    }

    /** A moving part's Super Glue areas, as Create outlines glue: a box a little outside the blocks. */
    private void glue(PoseStack pose, MultiBufferSource.BufferSource buffers, Mover mv) {
        if (mv.glue.isEmpty()) return;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float r = (GLUE >> 16 & 255) / 255f, gr = (GLUE >> 8 & 255) / 255f, b = (GLUE & 255) / 255f;
        for (int[] box : mv.glue)
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, lines, box[0] - 0.06, box[1] - 0.06, box[2] - 0.06,
                    box[3] + 1.06, box[4] + 1.06, box[5] + 1.06, r, gr, b, 1f);
        buffers.endBatch(RenderType.lines());
    }

    /**
     * Green boxes round the blocks the book adds or replaces on a build copied from the world, red ones round the
     * blocks to take out, a little outside the block so the box isn't hidden in its faces.
     */
    private void outlineChanges(PoseStack pose, MultiBufferSource.BufferSource buffers) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (Change c : changes) {
            int color = c.removed ? REMOVED : ADDED;
            float r = (color >> 16 & 255) / 255f, gr = (color >> 8 & 255) / 255f, b = (color & 255) / 255f;
            for (int bx = c.x; bx <= c.x2; bx++)
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, lines, bx - 0.03, c.y - 0.03, c.z - 0.03,
                        bx + 1.03, c.y2 + 1.03, c.z2 + 1.03, r, gr, b, 1f);
        }
        buffers.endBatch(RenderType.lines());
    }

    /** What the outlines mean, in the box's corner. */
    private void legend(GuiGraphics g, Font font, int x, int y) {
        boolean anyRemoved = changes.stream().anyMatch(Change::removed), anyAdded = changes.stream().anyMatch(c -> !c.removed);
        int at = x;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        if (anyAdded) at = legendItem(g, font, at, y, ADDED, "new or changed");
        if (anyRemoved) at = legendItem(g, font, at, y, REMOVED, "take out");
        if (glueShown && moving.stream().anyMatch(mv -> !mv.glue.isEmpty())) legendItem(g, font, at, y, GLUE, "Super Glue");
        g.pose().popPose();
    }

    private static int legendItem(GuiGraphics g, Font font, int x, int y, int color, String text) {
        int w = font.width(text) + 14;
        g.fill(x, y, x + w, y + 11, PAPER);
        g.renderOutline(x + 2, y + 2, 7, 7, color);
        g.drawString(font, text, x + 12, y + 2, INK, false);
        return x + w + 3;
    }

    private int labelWidth(Font font) {
        int most = 0;
        for (Label l : labels) most = Math.max(most, font.width(l.text));
        return most;
    }

    /**
     * Labels in a column on the side their spot is on, top to bottom in the order of their spots, never overlapping,
     * each joined to its spot by a thin line.
     */
    private void sideLabels(GuiGraphics g, Font font, List<float[]> spots, int x, int y, int w, int h, int gutter, float middle) {
        record Placed(int index, List<FormattedCharSequence> lines, float spotY) {
        }
        List<Placed> left = new ArrayList<>(), right = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            List<FormattedCharSequence> lines = font.split(Component.literal(labels.get(i).text), gutter - 6);
            (spots.get(i)[0] < middle ? left : right).add(new Placed(i, lines, spots.get(i)[1]));
        }
        for (List<Placed> side : List.of(left, right)) {
            boolean onLeft = side == left;
            side.sort((a, b) -> Float.compare(a.spotY, b.spotY));
            int total = 0;
            for (Placed p : side) total += p.lines.size() * font.lineHeight + 4;
            int top = y + 3, room = h - 6;
            int[] tops = new int[side.size()];
            int next = top;
            for (int i = 0; i < side.size(); i++) {
                int lh = side.get(i).lines.size() * font.lineHeight + 4;
                // As near its spot as the labels above it and the room left below allow.
                int want = Math.round(side.get(i).spotY) - lh / 2;
                int below = 0;
                for (int j = i + 1; j < side.size(); j++) below += side.get(j).lines.size() * font.lineHeight + 4;
                int maxTop = total > room ? next : top + room - below - lh;
                tops[i] = Math.max(next, Math.min(maxTop, want));
                next = tops[i] + lh;
            }
            for (int i = 0; i < side.size(); i++) {
                Placed p = side.get(i);
                float[] spot = spots.get(p.index);
                int tw = 0;
                for (FormattedCharSequence line : p.lines) tw = Math.max(tw, font.width(line));
                int lx = onLeft ? x + 3 : x + w - tw - 3, ly = tops[i] + 2;
                int ax = onLeft ? lx + tw + 2 : lx - 2, ay = ly + font.lineHeight / 2;
                line(g, ax, ay, Math.round(spot[0]), Math.round(spot[1]), FADED);
                g.fill(Math.round(spot[0]) - 1, Math.round(spot[1]) - 1, Math.round(spot[0]) + 2, Math.round(spot[1]) + 2, INK);
                g.fill(lx - 2, ly - 2, lx + tw + 2, ly + p.lines.size() * font.lineHeight, PAPER);
                for (int k = 0; k < p.lines.size(); k++) g.drawString(font, p.lines.get(k), lx, ly + k * font.lineHeight, INK, false);
            }
        }
    }

    /** A one-pixel line. */
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sxs = x0 < x1 ? 1 : -1, sys = y0 < y1 ? 1 : -1, err = dx + dy;
        for (int n = 0; n < 2000; n++) {
            g.fill(x0, y0, x0 + 1, y0 + 1, color);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x0 += sxs;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sys;
            }
        }
    }

    /** True when every side touches a solid full block, so nothing of this block can be seen. */
    private boolean hidden(int x, int y, int z) {
        int own = groupOf(x, y, z);
        for (Direction d : SIDES) if (!occludes(near(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ(), own), cells[index(x, y, z)], d)) return false;
        return true;
    }

    private static boolean occludes(BlockState neighbour, BlockState self, Direction towards) {
        if (neighbour == null) return false;
        return neighbour.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || self.skipRendering(neighbour, towards);
    }

    /**
     * A block with moving parts, drawn the way the world draws it: its model as a placed block shows it (Create's casings
     * and frames) and its block entity renderer for the rest. False when the renderer fails, so it is drawn plainly from
     * then on.
     */
    private boolean drawMover(Minecraft mc, BlockEntity mover, BlockState state, int x, int y, int z, PoseStack pose,
                              MultiBufferSource buffers, RandomSource random) {
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        if (hasWorldQuads.computeIfAbsent(state, s -> anyQuads(model, s, WORLD))) modelQuads(mc, model, state, x, y, z, pose, buffers, random, WORLD);
        try {
            var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(mover);
            if (renderer == null) return false;
            renderer.render(mover, 0, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            return true;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private void makeMovers(Minecraft mc) {
        if (mc.level == null) return;
        try {
            Movers.Made made = Movers.make(mc, cells, sx, sy, sz, schematic);
            world = made.world();
            movers = made.movers();
            worn = made.worn();
        } catch (RuntimeException | LinkageError e) {
            world = null;
            movers = null;
            worn = null;
        }
    }

    /**
     * Water or lava drawn the way the world draws it, flowing towards lower levels, with its animated texture. The
     * fluid renderer writes positions within a 16-block section, so the pose moves to that section's corner. False when it can't.
     */
    private boolean fluid(Minecraft mc, BlockState state, int x, int y, int z, PoseStack pose, MultiBufferSource buffers) {
        if (world == null || fluidFailed) return false;
        try {
            // The fluid renderer writes positions within the block's 16-block section; move to that section's corner.
            pose.pushPose();
            pose.translate(x & ~15, y & ~15, z & ~15);
            VertexConsumer out = new PoseConsumer(buffers.getBuffer(net.minecraft.client.renderer.Sheets.translucentCullBlockSheet()), pose.last());
            try {
                mc.getBlockRenderer().renderLiquid(new BlockPos(x, y, z), world, out, state, state.getFluidState());
            } finally {
                pose.popPose();
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            fluidFailed = true;
            return false;
        }
    }

    private boolean fluidFailed;

    /** Passes the fluid renderer's vertices through the model's transform, lit fully, in the entity vertex format. */
    private record PoseConsumer(VertexConsumer out, PoseStack.Pose pose) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            out.addVertex(pose, x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            out.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setOverlay(OverlayTexture.NO_OVERLAY);
            out.setLight(LightTexture.FULL_BRIGHT);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(pose, x, y, z);
            return this;
        }
    }

    /** Kept apart so Create's classes are only touched when it is there. */
    private static final class Movers {
        record Made(net.minecraft.world.level.BlockAndTintGetter world, BlockEntity[] movers, ModelData[] worn) {
        }

        static Made make(Minecraft mc, BlockState[] cells, int sx, int sy, int sz, dev.creategalore.bridge.guideai.ModelSchematic saved) {
            // Not handed to Flywheel: Create's renderers then draw the moving parts themselves, as they do with Flywheel off.
            var world = new com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld(mc.level, 0, sy, net.minecraft.core.Vec3i.ZERO, () -> {
            }) {
                @Override
                public boolean supportsVisualization() {
                    return false;
                }
            };
            BlockEntity[] out = new BlockEntity[cells.length], dressed = new BlockEntity[cells.length];
            boolean any = false;
            for (int y = 0; y < sy; y++)
                for (int z = 0; z < sz; z++)
                    for (int x = 0; x < sx; x++) {
                        BlockState s = cells[(y * sz + z) * sx + x];
                        if (s != null) world.setBlock(new BlockPos(x, y, z), s, 0);
                    }
            for (int y = 0; y < sy; y++)
                for (int z = 0; z < sz; z++)
                    for (int x = 0; x < sx; x++) {
                        int i = (y * sz + z) * sx + x;
                        BlockState s = cells[i];
                        // Entity-drawn blocks (chests and the like) already draw through their item renderer, where their
                        // item is drawn by it too. A belt's item is the Belt Connector, an ordinary item, and the belt has no
                        // block model, so only its block entity renderer draws it.
                        if (s == null || !(s.getBlock() instanceof EntityBlock eb) || s.getRenderShape() != RenderShape.MODEL
                                && !(s.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED && !itemDrawsIt(mc, s)))
                            continue;
                        net.minecraft.nbt.CompoundTag data = saved == null ? null : saved.data(new BlockPos(x, y, z));
                        try {
                            BlockEntity be = eb.newBlockEntity(new BlockPos(x, y, z), s);
                            if (be == null) continue;
                            boolean drawn = mc.getBlockEntityRenderDispatcher().getRenderer(be) != null;
                            if (!drawn && data == null) continue;
                            be.setLevel(world);
                            // With what the schematic sets on it: a Wheel Mount shows its Tire, a copycat the block it wears.
                            if (data != null) load(be, data, mc);
                            world.setBlockEntity(be);
                            if (drawn) {
                                out[i] = be;
                                any = true;
                            }
                            if (data != null) dressed[i] = be;
                        } catch (RuntimeException | LinkageError e) {
                            // drawn plainly
                        }
                    }
            return new Made(world, any ? out : null, worn(mc, world, dressed));
        }

        private static void load(BlockEntity be, net.minecraft.nbt.CompoundTag data, Minecraft mc) {
            try {
                be.loadWithComponents(data.copy(), mc.level.registryAccess());
            } catch (RuntimeException | LinkageError e) {
                // it shows as a new one
            }
        }

        /** What each block with saved data hands its model, once all of them stand (a copycat hides the faces its neighbours cover). */
        private static ModelData[] worn(Minecraft mc, net.minecraft.world.level.BlockAndTintGetter world, BlockEntity[] dressed) {
            ModelData[] out = null;
            for (int i = 0; i < dressed.length; i++) {
                if (dressed[i] == null) continue;
                try {
                    ModelData own = dressed[i].getModelData();
                    if (own == ModelData.EMPTY || own.getProperties().isEmpty()) continue;
                    BlockState s = dressed[i].getBlockState();
                    if (out == null) out = new ModelData[dressed.length];
                    out[i] = mc.getBlockRenderer().getBlockModel(s).getModelData(world, dressed[i].getBlockPos(), s, own);
                } catch (RuntimeException | LinkageError e) {
                    // drawn as a new one
                }
            }
            return out;
        }

        /** Whether the block's item is drawn by the entity renderer, which then draws the block for the view as well. */
        private static boolean itemDrawsIt(Minecraft mc, BlockState s) {
            ItemStack item = new ItemStack(s.getBlock());
            return !item.isEmpty() && mc.getItemRenderer().getModel(item, null, null, 0).isCustomRenderer();
        }
    }

    /**
     * A model has no block entities, so a Copycat Wing would show as Create's bare copycat frame, struts and holes, which is
     * not what a finished plane looks like: the wing is drawn with white wool, the look the book tells the player to give it.
     */
    private static ModelData dataFor(BlockState state) {
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("copycat_wing")) return DATA;
        try {
            return Copycats.wool(DATA);
        } catch (LinkageError e) {
            return DATA;
        }
    }

    /** Kept apart so Create's copycat model class is only touched for a copycat. */
    private static final class Copycats {
        static ModelData wool(ModelData base) {
            return base.derive().with(com.simibubi.create.content.decoration.copycat.CopycatModel.MATERIAL_PROPERTY,
                    net.minecraft.world.level.block.Blocks.WHITE_WOOL.defaultBlockState()).build();
        }
    }

    private void block(Minecraft mc, BlockRenderDispatcher blocks, BlockState state, int x, int y, int z, PoseStack pose,
                       MultiBufferSource buffers, RandomSource random) {
        BakedModel model = blocks.getBlockModel(state);
        if (worn != null && worn[index(x, y, z)] != null) {
            wornQuads(mc, model, state, x, y, z, pose, buffers, random);
            return;
        }
        ModelData data = dataFor(state);
        if (hasQuads.computeIfAbsent(state, s -> anyQuads(model, s, data))) {
            modelQuads(mc, model, state, x, y, z, pose, buffers, random, data);
        } else if (state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED) {
            // Chests, beds and the like are drawn by their item renderer.
            blocks.renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, DATA, null);
        } else {
            ItemStack item = new ItemStack(state.getBlock());
            if (item.isEmpty()) return;
            pose.translate(0.5f, 0.5f, 0.5f);
            mc.getItemRenderer().renderStatic(item, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose,
                    buffers, null, 0);
        }
    }

    /** A block with data of its own (a dressed copycat): the same faces as {@link #modelQuads}, worked out once. */
    private void wornQuads(Minecraft mc, BakedModel model, BlockState state, int x, int y, int z, PoseStack pose,
                           MultiBufferSource buffers, RandomSource random) {
        int i = index(x, y, z);
        List<Faces> faces = wornFaces.get(i);
        if (faces == null) {
            faces = new ArrayList<>();
            random.setSeed(42);
            for (RenderType type : model.getRenderTypes(state, random, worn[i])) {
                List<List<BakedQuad>> sides = new ArrayList<>();
                for (int side = 0; side <= SIDES.length; side++) {
                    random.setSeed(42);
                    sides.add(List.copyOf(model.getQuads(state, side < SIDES.length ? SIDES[side] : null, random, worn[i], type)));
                }
                faces.add(new Faces(type, sides));
            }
            wornFaces.put(i, faces);
        }
        BlockPos at = new BlockPos(x, y, z);
        for (Faces f : faces) {
            VertexConsumer out = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(f.type, false));
            for (int side = 0; side <= SIDES.length; side++) {
                if (f.sides.get(side).isEmpty()) continue;
                if (side < SIDES.length && occludes(near(x + SIDES[side].getStepX(), y + SIDES[side].getStepY(), z + SIDES[side].getStepZ(),
                        groupOf(x, y, z)), state, SIDES[side])) continue;
                for (BakedQuad quad : f.sides.get(side)) quad(mc, state, quad, world, at, pose, out);
            }
        }
    }

    private void modelQuads(Minecraft mc, BakedModel model, BlockState state, int x, int y, int z, PoseStack pose,
                            MultiBufferSource buffers, RandomSource random, ModelData data) {
        random.setSeed(42);
        for (RenderType type : model.getRenderTypes(state, random, data)) {
            VertexConsumer out = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(type, false));
            for (Direction side : SIDES) {
                if (occludes(near(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ(), groupOf(x, y, z)), state, side)) continue;
                quads(mc, model, state, side, type, random, pose, out, data);
            }
            quads(mc, model, state, null, type, random, pose, out, data);
        }
    }

    private static boolean anyQuads(BakedModel model, BlockState state, ModelData data) {
        RandomSource random = RandomSource.create(42);
        for (RenderType type : model.getRenderTypes(state, random, data)) {
            for (Direction side : SIDES) if (!model.getQuads(state, side, random, data, type).isEmpty()) return true;
            if (!model.getQuads(state, null, random, data, type).isEmpty()) return true;
        }
        return false;
    }

    private static void quads(Minecraft mc, BakedModel model, BlockState state, Direction side, RenderType type, RandomSource random,
                              PoseStack pose, VertexConsumer out, ModelData data) {
        random.setSeed(42);
        for (BakedQuad quad : model.getQuads(state, side, random, data, type)) quad(mc, state, quad, null, null, pose, out);
    }

    /** One face, in its colour; {@code world} and {@code at} when the colour depends on the block's own data (what a copycat wears). */
    private static void quad(Minecraft mc, BlockState state, BakedQuad quad, net.minecraft.world.level.BlockAndTintGetter world, BlockPos at,
                             PoseStack pose, VertexConsumer out) {
        int tint = -1;
        if (quad.isTinted()) {
            try {
                tint = mc.getBlockColors().getColor(state, world, at, quad.getTintIndex());
            } catch (RuntimeException e) {
                tint = -1;
            }
        }
        float r = (tint >> 16 & 255) / 255f, gr = (tint >> 8 & 255) / 255f, b = (tint & 255) / 255f;
        out.putBulkData(pose.last(), quad, r, gr, b, 1f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }
}
