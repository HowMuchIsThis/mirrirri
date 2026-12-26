package dev.kagami.client.mixin;

import dev.kagami.client.KagamiClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 鏡が近くにある間は視点の揺れを止める（鏡の絵がずれないようにするため） */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = {"bobView", "bobHurt"}, at = @At("HEAD"), cancellable = true)
    private void kagami$stopBobbing(CallbackInfo ci) {
        if (KagamiClient.mirrorsNearby()) ci.cancel();
    }
}
