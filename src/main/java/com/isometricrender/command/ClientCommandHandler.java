package com.isometricrender.command;

import com.isometricrender.IsometricRenderMod;
import com.isometricrender.gui.IsometricRenderScreen;
import com.isometricrender.render.AreaSelection;
import net.minecraft.client.Minecraft;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.util.math.BlockPos;

public class ClientCommandHandler {

    public static boolean handleCommand(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;

        String[] parts = message.split("\\s+");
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
            BlockPos pos1 = new BlockPos(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]));
            BlockPos pos2 = new BlockPos(Integer.parseInt(parts[5]), Integer.parseInt(parts[6]), Integer.parseInt(parts[7]));
            AreaSelection sel = new AreaSelection(pos1, pos2);
            send(Formatting.GREEN + "Opening renderer... (" + sel.getSizeX() * sel.getSizeY() * sel.getSizeZ() + " blocks)");
            IsometricRenderMod.openGuiNextTick(new IsometricRenderScreen(sel));
        } catch (NumberFormatException e) {
            send(Formatting.RED + "Invalid coordinates.");
        }

        return true;
    }

    private static void send(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.gui.getChat().addMessage(new LiteralText(msg));
    }
}
