package com.isometricrender.gui;

import net.minecraft.client.gui.GuiElement;

public class GuiSlider extends GuiElement {

    public final int x, y, width, height;
    private final float minVal, maxVal;
    private float value;
    private boolean dragging;

    public GuiSlider(int x, int y, int width, int height, float minVal, float maxVal, float value) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.minVal = minVal;
        this.maxVal = maxVal;
        this.value = clamp(value);
    }

    public void draw() {
        if (width <= 2 || height <= 2) return;

        fill(x, y, x + width, y + height, 0xFF000000);
        fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF333333);

        float frac = (maxVal == minVal) ? 0f : (value - minVal) / (maxVal - minVal);
        frac = Math.max(0f, Math.min(1f, frac));
        int innerW = width - 2;
        int fw = (int) (innerW * frac);
        if (fw > 0) {
            fill(x + 1, y + 1, x + 1 + fw, y + height - 1, 0xFF4488AA);
        }

        int hx = Math.max(x + 2, Math.min(x + width - 2, x + 1 + fw));
        fill(hx - 2, y, hx + 2, y + height, 0xFFDDDDDD);
    }

    public boolean mousePressed(int mx, int my) {
        if (mx >= x && mx <= x + width && my >= y - 2 && my <= y + height + 2) {
            dragging = true;
            updateFromMouse(mx);
            return true;
        }
        return false;
    }

    public void mouseReleased() { dragging = false; }

    public void mouseDragged(int mx) {
        if (dragging) updateFromMouse(mx);
    }

    private void updateFromMouse(int mx) {
        if (width <= 0) return;
        float frac = (float) (mx - x) / width;
        frac = Math.max(0f, Math.min(1f, frac));
        value = minVal + frac * (maxVal - minVal);
    }

    public float getValue() { return value; }

    public void setValue(float v) {
        value = clamp(v);
    }

    private float clamp(float v) {
        if (!Float.isFinite(v)) return minVal;
        return Math.max(minVal, Math.min(maxVal, v));
    }

    public boolean isDragging() { return dragging; }
}
