package dev.kagami.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kagami.MirrorBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/** ブロックの種類ごとの「形」と「テクスチャ」をGPUへ登録する */
final class BlockLibrary {
    static final int MAX_STATES = 4096;
    static final int MAX_LAYERS = 1024;

    private final Map<BlockState, Integer> ids = new HashMap<>();
    private final Map<String, Integer> layers = new HashMap<>();
    private final int infoTex;
    private final int arrayTex;
    private int nextId = 1;
    private int nextLayer = 1;

    BlockLibrary() {
        infoTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, infoTex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, 4, MAX_STATES, 0, GL_RGBA, GL_FLOAT, (FloatBuffer) null);
        nearest(GL_TEXTURE_2D);

        arrayTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, arrayTex);
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 16, 16, MAX_LAYERS, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        nearest(GL_TEXTURE_2D_ARRAY);

        ByteBuffer white = BufferUtils.createByteBuffer(16 * 16 * 4);
        while (white.hasRemaining()) white.put((byte) 255);
        white.flip();
        glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, 0, 16, 16, 1, GL_RGBA, GL_UNSIGNED_BYTE, white);
    }

    static void nearest(int target) {
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, 0);
    }

    int infoTexture() { return infoTex; }

    int arrayTexture() { return arrayTex; }

    void delete() {
        glDeleteTextures(infoTex);
        glDeleteTextures(arrayTex);
    }

    /** 0 は「映すものが何もない」 */
    int idOf(Level level, BlockPos pos, BlockState state) {
        Integer known = ids.get(state);
        if (known != null) return known;
        int id = create(level, pos, state);
        ids.put(state, id);
        return id;
    }

    private int create(Level level, BlockPos pos, BlockState state) {
        if (state.isAir() || nextId >= MAX_STATES) return 0;
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();

        float[] box = {0, 0, 0, 1, 1, 1};
        int kind = 0;
        int mirror = 0;
        int top = 0, side = 0, bottom = 0;
        int rgb = 0xFFFFFF;
        boolean tintTopOnly = false;

        if (state.getBlock() instanceof MirrorBlock m) {
            mirror = m.reflections;
        } else if (state.getBlock() == Blocks.WATER) {
            kind = 2;
            box[4] = 0.875f;
            top = side = bottom = layer("minecraft:block/water_still");
            rgb = 0x3F76E4;
        } else if (state.getBlock() == Blocks.LAVA) {
            kind = 3;
            box[4] = 0.875f;
            top = side = bottom = layer("minecraft:block/lava_still");
        } else {
            if (state.getRenderShape() == RenderShape.INVISIBLE) return 0;
            VoxelShape shape = state.getShape(level, pos);
            if (shape.isEmpty()) return 0;
            AABB b = shape.bounds();
            box = new float[]{(float) b.minX, (float) b.minY, (float) b.minZ,
                    (float) b.maxX, (float) Math.min(b.maxY, 1.0), (float) b.maxZ};

            Map<String, String> textures = modelTextures(state);
            String cross = first(textures, "cross", "plant", "crop");
            if (cross != null) {
                kind = 1;
                side = layer(cross);
            } else {
                top = layer(first(textures, "up", "top", "end", "all", "texture", "particle"));
                side = layer(first(textures, "side", "north", "front", "all", "texture", "particle"));
                bottom = layer(first(textures, "down", "bottom", "end", "all", "texture", "particle"));
            }
            if (state.getLightEmission() >= 14) kind = kind == 1 ? 1 : 3;

            if (name.equals("grass_block")) {
                rgb = 0x91BD59;
                tintTopOnly = true;
            } else if (name.equals("short_grass") || name.equals("tall_grass") || name.contains("fern")) {
                rgb = 0x91BD59;
            } else if (name.equals("vine") || (name.endsWith("_leaves") && !name.startsWith("cherry")
                    && !name.startsWith("azalea") && !name.startsWith("flowering") && !name.startsWith("pale"))) {
                rgb = 0x77AB2F;
            }
            if (top == 0 && side == 0 && bottom == 0) rgb = state.getMapColor(level, pos).col;
        }

        int id = nextId++;
        FloatBuffer info = BufferUtils.createFloatBuffer(16);
        info.put(box[0]).put(box[1]).put(box[2]).put(kind);
        info.put(box[3]).put(box[4]).put(box[5]).put(mirror);
        info.put(top).put(side).put(bottom).put(0);
        info.put((rgb >> 16 & 255) / 255f).put((rgb >> 8 & 255) / 255f).put((rgb & 255) / 255f).put(tintTopOnly ? 1 : 0);
        info.flip();
        glBindTexture(GL_TEXTURE_2D, infoTex);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, id, 4, 1, GL_RGBA, GL_FLOAT, info);
        return id;
    }

    private static String first(Map<String, String> map, String... keys) {
        for (String key : keys) {
            String v = map.get(key);
            for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) v = map.get(v.substring(1));
            if (v != null && !v.startsWith("#")) return v;
        }
        return null;
    }

    private static JsonObject readJson(Identifier id) throws Exception {
        var resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) return null;
        try (Reader reader = new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Map<String, String> modelTextures(BlockState state) {
        Map<String, String> result = new HashMap<>();
        try {
            Identifier block = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            JsonObject states = readJson(Identifier.fromNamespaceAndPath(block.getNamespace(), "blockstates/" + block.getPath() + ".json"));
            if (states == null) return result;
            JsonElement variant;
            if (states.has("variants")) {
                variant = states.getAsJsonObject("variants").entrySet().iterator().next().getValue();
            } else {
                variant = states.getAsJsonArray("multipart").get(0).getAsJsonObject().get("apply");
            }
            if (variant.isJsonArray()) variant = variant.getAsJsonArray().get(0);
            String model = variant.getAsJsonObject().get("model").getAsString();

            for (int depth = 0; depth < 10 && model != null; depth++) {
                Identifier m = Identifier.parse(model);
                JsonObject json = readJson(Identifier.fromNamespaceAndPath(m.getNamespace(), "models/" + m.getPath() + ".json"));
                if (json == null) break;
                if (json.has("textures")) {
                    for (var e : json.getAsJsonObject("textures").entrySet()) {
                        JsonElement v = e.getValue();
                        String text = v.isJsonObject() ? v.getAsJsonObject().get("sprite").getAsString() : v.getAsString();
                        result.putIfAbsent(e.getKey(), text);
                    }
                }
                model = json.has("parent") ? json.get("parent").getAsString() : null;
            }
        } catch (Exception e) {
            KagamiClient.LOGGER.warn("モデルを読めませんでした: {}", state, e);
        }
        return result;
    }

    private int layer(String texture) {
        if (texture == null) return 0;
        Integer known = layers.get(texture);
        if (known != null) return known;
        int index = 0;
        try {
            Identifier t = Identifier.parse(texture);
            var resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath(t.getNamespace(), "textures/" + t.getPath() + ".png"));
            if (resource.isPresent() && nextLayer < MAX_LAYERS) {
                BufferedImage image;
                try (InputStream in = resource.get().open()) {
                    image = ImageIO.read(in);
                }
                int w = image.getWidth();
                ByteBuffer pixels = BufferUtils.createByteBuffer(16 * 16 * 4);
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        // アニメーションする縦長の画像は、いちばん上のコマを使う
                        int argb = image.getRGB(x * w / 16, Math.min(y * w / 16, image.getHeight() - 1));
                        pixels.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
                    }
                }
                pixels.flip();
                index = nextLayer++;
                glBindTexture(GL_TEXTURE_2D_ARRAY, arrayTex);
                glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, index, 16, 16, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            }
        } catch (Exception e) {
            KagamiClient.LOGGER.warn("テクスチャを読めませんでした: {}", texture, e);
        }
        layers.put(texture, index);
        return index;
    }
}
