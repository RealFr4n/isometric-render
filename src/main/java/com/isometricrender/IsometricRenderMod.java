package com.isometricrender;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screen.Screen;

public class IsometricRenderMod implements ClientModInitializer {

    private static Screen pendingScreen;

    @Override
    public void onInitializeClient() {}

    public static void openGuiNextTick(Screen screen) {
        pendingScreen = screen;
    }

    public static Screen getPendingScreen() {
        Screen screen = pendingScreen;
        pendingScreen = null;
        return screen;
    }

    public static boolean hasPendingScreen() {
        return pendingScreen != null;
    }
}
