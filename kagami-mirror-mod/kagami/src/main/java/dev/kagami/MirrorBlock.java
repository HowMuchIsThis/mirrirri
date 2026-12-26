package dev.kagami;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class MirrorBlock extends Block {
    /** この鏡を見たときに反射が繰り返される回数 */
    public final int reflections;

    public MirrorBlock(BlockBehaviour.Properties properties, int reflections) {
        super(properties);
        this.reflections = reflections;
    }
}
