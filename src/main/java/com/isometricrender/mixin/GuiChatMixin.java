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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Mixin(ChatScreen.class)
public class GuiChatMixin {

    @Shadow
    protected TextFieldWidget chatField;

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void onKeyTyped(char typedChar, int keyCode, CallbackInfo ci) {
        if (keyCode != Keyboard.KEY_TAB || chatField == null) return;

        String text = chatField.getText();
        if (text == null) return;

        String trimmedStart = text.replaceFirst("^\\s+", "");
        String lower = trimmedStart.toLowerCase(Locale.ROOT);

        // Complete command name only once unambiguous (/iso* -> /isorender)
        // so unrelated commands like /i, /ignore, /info, /is are not hijacked
        if (trimmedStart.startsWith("/") && !trimmedStart.contains(" ")) {
            String partial = lower.substring(1);
            if (partial.length() >= 3 && "isorender".startsWith(partial)) {
                chatField.setText("/isorender ");
                ci.cancel();
                return;
            }
        }

        if (!lower.startsWith("/isorender ")) return;

        // Everything under "/isorender " is handled client-side; never leak it to server tab-complete
        ci.cancel();

        String afterCmd = trimmedStart.substring("/isorender ".length());
        String afterCmdTrimmed = afterCmd.trim();

        // Complete subcommand: /isorender [a*] -> /isorender area
        if (afterCmdTrimmed.isEmpty()) {
            chatField.setText("/isorender area ");
            return;
        }

        String[] tokens = afterCmdTrimmed.split("\\s+");
        boolean endsWithSpace = afterCmd.endsWith(" ");

        if (tokens.length == 1 && !endsWithSpace) {
            if ("area".startsWith(tokens[0].toLowerCase(Locale.ROOT))) {
                chatField.setText("/isorender area ");
            }
            return;
        }

        // Complete coordinates for /isorender area
        if (!"area".equalsIgnoreCase(tokens[0])) return;

        HitResult hit = Minecraft.getInstance().crosshairTarget;
        if (hit == null || hit.type != HitResult.Type.BLOCK) return;

        int[] coords = { hit.x, hit.y, hit.z };

        // Collect valid integer coordinate tokens already present (tokens[1..])
        List<String> validCoords = new ArrayList<>();
        for (int i = 1; i < tokens.length; i++) {
            try {
                Integer.parseInt(tokens[i]);
                validCoords.add(tokens[i]);
            } catch (NumberFormatException e) {
                break;
            }
        }
        int filled = validCoords.size();
        if (filled >= 6) return;

        // Preserve existing coordinates, append the next full set (pos1 or pos2)
        StringBuilder sb = new StringBuilder("/isorender area");
        for (String c : validCoords) {
            sb.append(" ").append(c);
        }
        int target = filled < 3 ? 3 : 6;
        for (int i = filled; i < target; i++) {
            sb.append(" ").append(coords[i % 3]);
        }
        if (target < 6) {
            sb.append(" ");
        }
        chatField.setText(sb.toString());
    }
}
