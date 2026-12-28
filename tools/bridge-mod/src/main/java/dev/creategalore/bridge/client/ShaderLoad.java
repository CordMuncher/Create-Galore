package dev.creategalore.bridge.client;

/**
 * Whether Iris is loading a shader pack right now. Loading is one long step on the render thread, and from the shader
 * screen it runs inside the mouse click, so inside the game's read of its input. Minecraft holds back its keep-alive
 * answers while that read hangs, and the server drops a player whose answer is missing after 15 to 30 seconds.
 */
public final class ShaderLoad {
    // Written on the render thread, read on the network thread. A count, as one load can start another.
    private static volatile int loading;

    private ShaderLoad() {
    }

    public static void started() {
        loading = loading + 1;
    }

    public static void ended() {
        loading = loading - 1;
    }

    public static boolean running() {
        return loading > 0;
    }
}
