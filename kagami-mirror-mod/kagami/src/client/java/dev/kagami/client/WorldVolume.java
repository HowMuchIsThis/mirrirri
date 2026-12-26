package dev.kagami.client;

import dev.kagami.MirrorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * 周囲のブロックを3Dテクスチャにする。画面の外や背後も含めて全部読むので、
 * どこを向いていても反射が黒くならない。重くならないよう数フレームに分けて読む。
 */
final class WorldVolume {
    static final int SX = 96, SY = 64, SZ = 96;
    private static final int TOTAL = SX * SY * SZ;
    private static final int PER_FRAME = 24000;

    private final ShortBuffer voxels = BufferUtils.createShortBuffer(TOTAL);
    private final ByteBuffer light = BufferUtils.createByteBuffer(TOTAL);
    private final BlockPos.MutableBlockPos cursorPos = new BlockPos.MutableBlockPos();
    final int voxelTex;
    final int lightTex;

    /** いまGPUに載っているデータの原点 */
    int originX, originY, originZ;
    boolean ready;
    List<BlockPos> mirrors = new ArrayList<>();

    private int nextX, nextY, nextZ;
    private int cursor = -1;
    private List<BlockPos> found = new ArrayList<>();

    WorldVolume() {
        voxelTex = create(GL_R16UI, GL_RED_INTEGER, GL_UNSIGNED_SHORT);
        lightTex = create(GL_R8, GL_RED, GL_UNSIGNED_BYTE);
    }

    private static int create(int internal, int format, int type) {
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, tex);
        glTexImage3D(GL_TEXTURE_3D, 0, internal, SX, SY, SZ, 0, format, type, (ByteBuffer) null);
        BlockLibrary.nearest(GL_TEXTURE_3D);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        return tex;
    }

    void delete() {
        glDeleteTextures(voxelTex);
        glDeleteTextures(lightTex);
    }

    void update(Level level, Vec3 camera, BlockLibrary library) {
        if (cursor < 0) {
            nextX = (int) Math.floor(camera.x) - SX / 2;
            nextY = (int) Math.floor(camera.y) - SY / 2;
            nextZ = (int) Math.floor(camera.z) - SZ / 2;
            cursor = 0;
            found = new ArrayList<>();
        }
        int end = Math.min(cursor + PER_FRAME, TOTAL);
        for (; cursor < end; cursor++) {
            int x = nextX + cursor % SX;
            int y = nextY + (cursor / SX) % SY;
            int z = nextZ + cursor / (SX * SY);
            cursorPos.set(x, y, z);
            int id = 0;
            int brightness = 15;
            if (level.hasChunk(x >> 4, z >> 4)) {
                BlockState state = level.getBlockState(cursorPos);
                if (!state.isAir()) {
                    id = library.idOf(level, cursorPos, state);
                    if (state.getBlock() instanceof MirrorBlock) found.add(cursorPos.immutable());
                }
                brightness = level.getMaxLocalRawBrightness(cursorPos);
            }
            voxels.put(cursor, (short) id);
            light.put(cursor, (byte) brightness);
        }
        if (cursor >= TOTAL) {
            glBindTexture(GL_TEXTURE_3D, voxelTex);
            glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, SX, SY, SZ, GL_RED_INTEGER, GL_UNSIGNED_SHORT, voxels);
            glBindTexture(GL_TEXTURE_3D, lightTex);
            glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, SX, SY, SZ, GL_RED, GL_UNSIGNED_BYTE, light);
            originX = nextX;
            originY = nextY;
            originZ = nextZ;
            mirrors = found;
            ready = true;
            cursor = -1;
        }
    }
}
