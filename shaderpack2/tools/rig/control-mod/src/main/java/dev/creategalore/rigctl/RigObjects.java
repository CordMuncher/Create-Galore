package dev.creategalore.rigctl;

import java.util.Map;
import java.util.TreeMap;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL45C;

/**
 * What the graphics driver holds for the game right now: every texture and buffer with its size, and how many programs,
 * shaders and targets there are. Asked before and after a pack switch it shows what a switch leaves behind.
 */
final class RigObjects {
    private static final int LAST = 200_000;
    private static final int[] BITS = {GL11C.GL_TEXTURE_RED_SIZE, GL11C.GL_TEXTURE_GREEN_SIZE, GL11C.GL_TEXTURE_BLUE_SIZE,
            GL11C.GL_TEXTURE_ALPHA_SIZE, GL30C.GL_TEXTURE_DEPTH_SIZE, GL30C.GL_TEXTURE_STENCIL_SIZE};

    private RigObjects() {}

    /** What tells a program from another without its name: how many inputs it has and what the first of them are called. */
    private static String inputs(int program) {
        int count = GL20C.glGetProgrami(program, GL20C.GL_ACTIVE_UNIFORMS);
        StringBuilder text = new StringBuilder().append(count).append(" inputs");
        for (int i = 0; i < Math.min(count, 6); i++) {
            text.append(' ').append(GL31C.glGetActiveUniformName(program, i));
        }
        return text.toString();
    }

    /** One line of sums, then a line for each kind of texture and buffer over 1 MB in all, and for each kind of program. */
    static String list() {
        long textureBytes = 0;
        long bufferBytes = 0;
        int textures = 0;
        int buffers = 0;
        int programs = 0;
        int shaders = 0;
        int targets = 0;
        Map<String, long[]> kinds = new TreeMap<>();
        for (int id = 1; id < LAST; id++) {
            if (GL11C.glIsTexture(id)) {
                textures++;
                long bytes = 0;
                for (int level = 0; level < 16; level++) {
                    long w = GL45C.glGetTextureLevelParameteri(id, level, GL11C.GL_TEXTURE_WIDTH);
                    if (w == 0) {
                        break;
                    }
                    long bits = 0;
                    for (int what : BITS) {
                        bits += GL45C.glGetTextureLevelParameteri(id, level, what);
                    }
                    bytes += w * Math.max(1, GL45C.glGetTextureLevelParameteri(id, level, GL11C.GL_TEXTURE_HEIGHT))
                            * Math.max(1, GL45C.glGetTextureLevelParameteri(id, level, GL12C.GL_TEXTURE_DEPTH)) * bits / 8;
                }
                textureBytes += bytes;
                String kind = "texture " + GL45C.glGetTextureLevelParameteri(id, 0, GL11C.GL_TEXTURE_WIDTH) + "x"
                        + GL45C.glGetTextureLevelParameteri(id, 0, GL11C.GL_TEXTURE_HEIGHT) + "x"
                        + GL45C.glGetTextureLevelParameteri(id, 0, GL12C.GL_TEXTURE_DEPTH) + " format "
                        + Integer.toHexString(GL45C.glGetTextureLevelParameteri(id, 0, GL11C.GL_TEXTURE_INTERNAL_FORMAT));
                long[] sum = kinds.computeIfAbsent(kind, k -> new long[2]);
                sum[0]++;
                sum[1] += bytes;
            }
            if (GL15C.glIsBuffer(id)) {
                buffers++;
                long bytes = GL45C.glGetNamedBufferParameteri64(id, GL15C.GL_BUFFER_SIZE);
                bufferBytes += bytes;
                if (bytes >= 1 << 16) {
                    long[] sum = kinds.computeIfAbsent("buffer of " + (bytes >> 10) + " KB", k -> new long[2]);
                    sum[0]++;
                    sum[1] += bytes;
                }
            }
            if (GL20C.glIsProgram(id)) {
                programs++;
                kinds.computeIfAbsent("program " + inputs(id), k -> new long[2])[0]++;
            }
            shaders += GL20C.glIsShader(id) ? 1 : 0;
            targets += GL30C.glIsFramebuffer(id) ? 1 : 0;
        }
        while (GL11C.glGetError() != 0) {
            // a multisampled or buffer texture doesn't answer every question
        }
        StringBuilder text = new StringBuilder("objects: " + textures + " textures " + (textureBytes >> 20) + " MB, " + buffers
                + " buffers " + (bufferBytes >> 20) + " MB, " + programs + " programs, " + shaders + " shaders, " + targets + " targets");
        for (Map.Entry<String, long[]> kind : kinds.entrySet()) {
            if (kind.getValue()[1] >= 1 << 20 || kind.getKey().startsWith("program")) {
                text.append("\nobjects: ").append(kind.getKey()).append(": ").append(kind.getValue()[0]).append(", ")
                        .append(kind.getValue()[1] >> 20).append(" MB");
            }
        }
        return text.toString();
    }
}
