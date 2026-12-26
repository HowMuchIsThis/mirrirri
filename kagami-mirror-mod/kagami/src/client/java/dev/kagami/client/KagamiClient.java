package dev.kagami.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class KagamiClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("kagami");
    private static final MirrorRenderer RENDERER = new MirrorRenderer();
    private static boolean failed;

    /** 近くに鏡があるか（視点の揺れを止める判断に使う） */
    public static boolean mirrorsNearby() {
        return !failed && RENDERER.hasMirrors();
    }

    @Override
    public void onInitializeClient() {
        LevelRenderEvents.END_MAIN.register(context -> {
            if (failed) return;
            try {
                var camera = context.levelState().cameraRenderState;
                RENDERER.render(camera.pos, camera.projectionMatrix, camera.viewRotationMatrix);
            } catch (Throwable t) {
                failed = true;
                LOGGER.error("鏡の描画に失敗したため停止しました", t);
            }
        });
    }
}
