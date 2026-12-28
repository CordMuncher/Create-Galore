package dev.creategalore.rigctl;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * The order "vertices FILE N": every buffer of vertices the game builds during the next N frames, as written, so two ways of
 * writing the same mobs can be compared corner by corner (models.py reads it). Per buffer: a line with the frame, the camera,
 * the length of a vertex, how many there are and where each element begins ("shadow=1" if it is for the shadow map), then the
 * bytes.
 */
public final class RigModels {
    private static Path file;
    private static DataOutputStream to;
    private static int left;
    private static int frame;
    private static Consumer<String> tell;

    private RigModels() {}

    static void ask(String name, int frames, Consumer<String> teller) {
        file = Path.of(name);
        left = frames + 1; // the one in hand has begun already
        frame = -1;
        tell = teller;
    }

    static boolean busy() {
        return left > 0;
    }

    static void frame() {
        if (left == 0) {
            return;
        }
        try {
            if (to == null) {
                to = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(file)));
            }
            frame++;
            if (--left == 0) {
                to.close();
                to = null;
                tell.accept("vertices " + file);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    public static void built(MeshData mesh) {
        if (to == null || mesh == null || !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) {
            return;
        }
        VertexFormat format = mesh.drawState().format();
        Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        StringBuilder line = new StringBuilder("buffer " + frame + " " + at.x + " " + at.y + " " + at.z + " " + format.getVertexSize()
                + " " + mesh.drawState().vertexCount());
        for (VertexFormatElement e : format.getElements()) {
            line.append(' ').append(format.getElementName(e)).append('=').append(format.getOffset(e));
        }
        if (shadows()) {
            line.append(" shadow=1");
        }
        ByteBuffer from = mesh.vertexBuffer().duplicate();
        byte[] bytes = new byte[from.remaining()];
        from.get(bytes);
        try {
            to.writeUTF(line.toString());
            to.writeInt(bytes.length);
            to.write(bytes);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Whether Iris draws its shadow map now (asked by name: the control mod is built without Iris). */
    private static boolean shadows() {
        try {
            return (boolean) Class.forName("net.irisshaders.iris.shadows.ShadowRenderingState")
                    .getMethod("areShadowsCurrentlyBeingRendered").invoke(null);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
