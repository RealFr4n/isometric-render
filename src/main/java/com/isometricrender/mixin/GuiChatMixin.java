package com.isometricrender.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.world.HitResult;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatScreen.class)
public class GuiChatMixin {

    @Shadow
    protected TextFieldWidget chatField;

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void onKeyTyped(char typedChar, int keyCode, CallbackInfo ci) {
        if (keyCode != Keyboard.KEY_TAB || chatField == null) return;

        String text = chatField.getText();
        if (text == null) return;

        // Complete command name: /is* -> /isorender
        if (text.startsWith("/") && !text.contains(" ")) {
            String partial = text.substring(1).toLowerCase();
            if (partial.length() > 0 && "isorender".startsWith(partial)) {
                chatField.setText("/isorender ");
                ci.cancel();
                return;
            }
        }

        if (!text.startsWith("/isorender ")) return;

        String afterCmd = text.substring("/isorender ".length());
        String[] parts = afterCmd.split(" ", -1);

        // Complete subcommand: /isorender [a*] -> /isorender area
        if (parts.length <= 1) {
            String partial = parts.length == 1 ? parts[0].toLowerCase() : "";
            if ("area".startsWith(partial)) {
                chatField.setText("/isorender area ");
                ci.cancel();
            }
            return;
        }

        // Complete coordinates for /isorender area
        if (!"area".equals(parts[0])) return;

        HitResult hit = Minecraft.getInstance().crosshairTarget;
        if (hit == null || hit.type != HitResult.Type.BLOCK) return;

        int[] coords = { hit.x, hit.y, hit.z };

        // Count valid coordinate tokens already present (parts[1..])
        int filled = 0;
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].isEmpty()) break;
            try { Integer.parseInt(parts[i]); filled++; }
            catch (NumberFormatException e) { break; }
        }
        if (filled >= 6) return;

        // Preserve existing coordinates, append the next full set (pos1 or pos2)
        StringBuilder sb = new StringBuilder("/isorender area");
        for (int i = 1; i <= filled && i < parts.length; i++) {
            if (!parts[i].isEmpty()) sb.append(" ").append(parts[i]);
        }
        int target = filled < 3 ? 3 : 6;
        for (int i = filled; i < target; i++) {
            sb.append(" ").append(coords[i % 3]);
        }
        sb.append(" ");
        chatField.setText(sb.toString());
        ci.cancel();
    }
}
