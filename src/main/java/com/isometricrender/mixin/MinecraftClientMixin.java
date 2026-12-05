package com.isometricrender.mixin;

import com.isometricrender.IsometricRenderMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void onTick(CallbackInfo ci) {
        if (IsometricRenderMod.hasPendingScreen()) {
            Minecraft mc = (Minecraft) (Object) this;
            Screen screen = IsometricRenderMod.getPendingScreen();
            if (mc.world != null && mc.player != null) {
                mc.openScreen(screen);
            }
        }
    }
}
