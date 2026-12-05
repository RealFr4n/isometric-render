package com.isometricrender.mixin;

import com.isometricrender.command.ClientCommandHandler;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;

@Mixin(LocalClientPlayerEntity.class)
public class ChatMixin {

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void onSendChatMessage(String message, CallbackInfo ci) {
        if (message != null && message.trim().toLowerCase(Locale.ROOT).startsWith("/isorender")) {
            if (ClientCommandHandler.handleCommand(message)) {
                ci.cancel();
            }
        }
    }
}
