package dev.kagami.client;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.kagami.MirrorBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;

import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;

import static org.lwjgl.opengl.GL33C.*;

final class MirrorRenderer {
    private static final int FLOATS_PER_VERTEX = 7;
    private static final int MAX_FACES = 8192;
    private static final int[][] NORMALS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private final FloatBuffer vertices = BufferUtils.createFloatBuffer(MAX_FACES * 6 * FLOATS_PER_VERTEX);
    private Level level;
    private WorldVolume volume;
    private BlockLibrary library;
    private int program, vao, vbo, fbo;

    boolean hasMirrors() {
        return volume != null && !volume.mirrors.isEmpty();
    }

    void render(Vec3 camera, Matrix4fc projection, Matrix4fc viewRotation) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RenderTarget target = mc.getMainRenderTarget();
        if (!(target.getColorTexture() instanceof GlTexture color) || !(target.getDepthTexture() instanceof GlTexture depth)) {
            throw new IllegalStateException("OpenGLの描画先が取得できません");
        }

        GlState saved = new GlState();
        try {
            if (program == 0) init();
            if (level != mc.level) {
                // ワールドやディメンションが変わったら作り直す
                level = mc.level;
                if (volume != null) volume.delete();
                if (library != null) library.delete();
                library = new BlockLibrary();
                volume = new WorldVolume();
            }
            volume.update(level, camera, library);
            if (!volume.ready || volume.mirrors.isEmpty()) return;

            int faces = buildFaces(camera);
            if (faces == 0) return;
            draw(camera, new Matrix4f(projection), viewRotation, color.glId(), depth.glId(),
                    target.width, target.height, faces);
        } finally {
            saved.restore();
        }
    }

    private int buildFaces(Vec3 camera) {
        vertices.clear();
        int faces = 0;
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (BlockPos pos : volume.mirrors) {
            // 壊されたブロックはすぐに消す
            if (!(level.getBlockState(pos).getBlock() instanceof MirrorBlock mirror)) continue;
            for (int[] n : NORMALS) {
                double cx = pos.getX() + 0.5 + n[0] * 0.5 - camera.x;
                double cy = pos.getY() + 0.5 + n[1] * 0.5 - camera.y;
                double cz = pos.getZ() + 0.5 + n[2] * 0.5 - camera.z;
                if (cx * n[0] + cy * n[1] + cz * n[2] >= 0) continue; // 裏側
                next.set(pos.getX() + n[0], pos.getY() + n[1], pos.getZ() + n[2]);
                var neighbor = level.getBlockState(next);
                if (neighbor.getBlock() instanceof MirrorBlock || neighbor.isSolidRender()) continue;
                if (faces >= MAX_FACES) break;
                addFace((float) cx, (float) cy, (float) cz, n, mirror.reflections);
                faces++;
            }
        }
        vertices.flip();
        return faces;
    }

    private void addFace(float cx, float cy, float cz, int[] n, int reflections) {
        // 面内の2方向
        float ux = n[0] != 0 ? 0 : 0.5f, uy = n[0] != 0 ? 0.5f : 0, uz = 0;
        float vx = 0, vy = n[2] != 0 ? 0.5f : 0, vz = n[2] != 0 ? 0 : 0.5f;
        float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}};
        for (float[] c : corners) {
            vertices.put(cx + c[0] * ux + c[1] * vx + n[0] * 0.001f);
            vertices.put(cy + c[0] * uy + c[1] * vy + n[1] * 0.001f);
            vertices.put(cz + c[0] * uz + c[1] * vz + n[2] * 0.001f);
            vertices.put(n[0]).put(n[1]).put(n[2]).put(reflections);
        }
    }

    private void draw(Vec3 camera, Matrix4f projection, Matrix4fc viewRotation, int colorTex, int depthTex,
                      int width, int height, int faces) {
        // 深度の向き（手前が大きいか小さいか）を投影行列から判定する
        Vector4f near = projection.transform(new Vector4f(0, 0, -1, 1));
        Vector4f far = projection.transform(new Vector4f(0, 0, -100, 1));
        boolean reversed = near.z / near.w > far.z / far.w;

        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depthTex, 0);
        glViewport(0, 0, width, height);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(reversed ? GL_GEQUAL : GL_LEQUAL);
        glDepthMask(true);
        glColorMask(true, true, true, true);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_POLYGON_OFFSET_FILL);

        glUseProgram(program);
        Matrix4f viewProj = projection.mul(viewRotation);
        glUniformMatrix4fv(glGetUniformLocation(program, "uViewProj"), false, viewProj.get(new float[16]));
        glUniform3f(glGetUniformLocation(program, "uCamera"), (float) (camera.x - volume.originX),
                (float) (camera.y - volume.originY), (float) (camera.z - volume.originZ));
        glUniform3i(glGetUniformLocation(program, "uSize"), WorldVolume.SX, WorldVolume.SY, WorldVolume.SZ);
        // 高い空の明るさ（昼は15、夜は4前後）を昼夜の目安にする
        BlockPos sky = BlockPos.containing(camera.x, level.getMaxY(), camera.z);
        float day = Math.max(0f, Math.min(1f, (level.getMaxLocalRawBrightness(sky) - 4) / 11f));
        glUniform1f(glGetUniformLocation(program, "uDay"), day);

        bind(0, GL_TEXTURE_3D, volume.voxelTex, "uVoxels");
        bind(1, GL_TEXTURE_3D, volume.lightTex, "uLight");
        bind(2, GL_TEXTURE_2D, library.infoTexture(), "uInfo");
        bind(3, GL_TEXTURE_2D_ARRAY, library.arrayTexture(), "uTex");

        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, faces * 6);
    }

    private void bind(int unit, int type, int texture, String uniform) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(type, texture);
        glUniform1i(glGetUniformLocation(program, uniform), unit);
    }

    private void init() {
        int vs = compile(GL_VERTEX_SHADER, "mirror.vsh");
        int fs = compile(GL_FRAGMENT_SHADER, "mirror.fsh");
        int linked = glCreateProgram();
        glAttachShader(linked, vs);
        glAttachShader(linked, fs);
        glLinkProgram(linked);
        if (glGetProgrami(linked, GL_LINK_STATUS) == GL_FALSE) {
            throw new IllegalStateException(glGetProgramInfoLog(linked));
        }
        glDeleteShader(vs);
        glDeleteShader(fs);

        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        fbo = glGenFramebuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        int stride = FLOATS_PER_VERTEX * Float.BYTES;
        glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, stride, 3L * Float.BYTES);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, stride, 6L * Float.BYTES);
        for (int i = 0; i < 3; i++) glEnableVertexAttribArray(i);
        program = linked;
    }

    private static int compile(int type, String name) {
        try (InputStream in = MirrorRenderer.class.getResourceAsStream("/assets/kagami/shaders/" + name)) {
            int shader = glCreateShader(type);
            glShaderSource(shader, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
                throw new IllegalStateException(name + ": " + glGetShaderInfoLog(shader));
            }
            return shader;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
