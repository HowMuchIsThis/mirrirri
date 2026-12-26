package dev.kagami.client;

import static org.lwjgl.opengl.GL33C.*;

/** 描画前のOpenGLの状態を覚えて、後で元に戻す（本体の描画を壊さないため） */
final class GlState {
    private static final int UNITS = 4;
    private static final int[] TARGETS = {GL_TEXTURE_2D, GL_TEXTURE_3D, GL_TEXTURE_2D_ARRAY};
    private static final int[] BINDINGS = {GL_TEXTURE_BINDING_2D, GL_TEXTURE_BINDING_3D, GL_TEXTURE_BINDING_2D_ARRAY};
    private static final int[] CAPS = {GL_DEPTH_TEST, GL_BLEND, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_POLYGON_OFFSET_FILL};
    private static final int[] UNPACK = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_PIXELS,
            GL_UNPACK_SKIP_ROWS, GL_UNPACK_IMAGE_HEIGHT, GL_UNPACK_SKIP_IMAGES};

    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private final int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
    private final int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int depthFunc = glGetInteger(GL_DEPTH_FUNC);
    private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
    private final int[] viewport = new int[4];
    private final int[] colorMask = new int[4];
    private final int[][] textures = new int[UNITS][TARGETS.length];
    private final int[] samplers = new int[UNITS];
    private final boolean[] caps = new boolean[CAPS.length];
    private final int[] unpack = new int[UNPACK.length];

    GlState() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);
        for (int u = 0; u < UNITS; u++) {
            glActiveTexture(GL_TEXTURE0 + u);
            for (int t = 0; t < TARGETS.length; t++) textures[u][t] = glGetInteger(BINDINGS[t]);
            samplers[u] = glGetInteger(GL_SAMPLER_BINDING);
            glBindSampler(u, 0);
        }
        glActiveTexture(GL_TEXTURE0);
        for (int i = 0; i < CAPS.length; i++) caps[i] = glIsEnabled(CAPS[i]);
        for (int i = 0; i < UNPACK.length; i++) {
            unpack[i] = glGetInteger(UNPACK[i]);
            glPixelStorei(UNPACK[i], i == 0 ? 1 : 0);
        }
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
    }

    void restore() {
        for (int u = 0; u < UNITS; u++) {
            glActiveTexture(GL_TEXTURE0 + u);
            for (int t = 0; t < TARGETS.length; t++) glBindTexture(TARGETS[t], textures[u][t]);
            glBindSampler(u, samplers[u]);
        }
        glActiveTexture(activeTexture);
        for (int i = 0; i < CAPS.length; i++) {
            if (caps[i]) glEnable(CAPS[i]);
            else glDisable(CAPS[i]);
        }
        for (int i = 0; i < UNPACK.length; i++) glPixelStorei(UNPACK[i], unpack[i]);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        glUseProgram(program);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glColorMask(colorMask[0] != 0, colorMask[1] != 0, colorMask[2] != 0, colorMask[3] != 0);
        glDepthFunc(depthFunc);
        glDepthMask(depthMask);
    }
}
