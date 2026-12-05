package com.isometricrender.command;

import com.isometricrender.IsometricRenderMod;
import com.isometricrender.gui.IsometricRenderScreen;
import com.isometricrender.render.AreaSelection;
import net.minecraft.client.Minecraft;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.util.math.BlockPos;

public class ClientCommandHandler {

    private static final long MAX_BLOCKS = 16_777_216L; // 256 x 256 x 256
    private static final int MIN_WORLD_Y = 0;
    private static final int MAX_WORLD_Y = 255;

    public static boolean handleCommand(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.world == null || message == null) return false;

        String trimmed = message.trim();
        if (trimmed.isEmpty()) return false;

        String[] parts = trimmed.split("\\s+");
        if (!parts[0].equalsIgnoreCase("/isorender")) return false;

        if (parts.length < 2) {
            send(Formatting.YELLOW + "=== Isometric Render ===");
            send(Formatting.GREEN + "/isorender area <x1> <y1> <z1> <x2> <y2> <z2>");
            send(Formatting.GRAY + "Press TAB to autocomplete coordinates from crosshair");
            return true;
        }

        if (!"area".equalsIgnoreCase(parts[1])) {
            send(Formatting.RED + "Unknown subcommand: " + parts[1]);
            return true;
        }

        if (parts.length != 8) {
            send(Formatting.RED + "Usage: /isorender area <x1> <y1> <z1> <x2> <y2> <z2>");
            return true;
        }

        try {
            int x1 = Integer.parseInt(parts[2]);
            int y1 = clampY(Integer.parseInt(parts[3]));
            int z1 = Integer.parseInt(parts[4]);
            int x2 = Integer.parseInt(parts[5]);
            int y2 = clampY(Integer.parseInt(parts[6]));
            int z2 = Integer.parseInt(parts[7]);
            BlockPos pos1 = new BlockPos(x1, y1, z1);
            BlockPos pos2 = new BlockPos(x2, y2, z2);
            AreaSelection sel = new AreaSelection(pos1, pos2);
            long volume = sel.getVolume();
            if (volume > MAX_BLOCKS) {
                send(Formatting.RED + "Selection too large (" + volume + " blocks, max " + MAX_BLOCKS + ").");
                return true;
            }
            send(Formatting.GREEN + "Opening renderer... (" + volume + " blocks)");
            IsometricRenderMod.openGuiNextTick(new IsometricRenderScreen(sel));
        } catch (NumberFormatException e) {
            send(Formatting.RED + "Invalid coordinates.");
        }

        return true;
    }

    private static int clampY(int y) {
        return Math.max(MIN_WORLD_Y, Math.min(MAX_WORLD_Y, y));
    }

    private static void send(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.gui.getChat().addMessage(new LiteralText(msg));
    }
}
