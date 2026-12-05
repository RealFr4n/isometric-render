package com.isometricrender.gui;

import com.isometricrender.render.AreaSelection;
import com.isometricrender.render.WorldBlockRenderer;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.input.Mouse;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class IsometricRenderScreen extends Screen {

    private final AreaSelection selection;
    private final WorldBlockRenderer renderer;

    private static float         savedScale      = 16f;
    private static float         savedRotation   = 45f;
    private static float         savedSlant      = 30f;
    private static float         savedOffsetX    = 0f;
    private static float         savedOffsetY    = 0f;
    private static AreaSelection savedSelection  = null;
    private static String        savedResolution = "2048";

    private float scale, rotation, slant, offsetX, offsetY;
    private String resolutionText;

    private TextFieldWidget scaleField, rotationField, slantField, resolutionField;
    private String lastScaleText, lastRotationText, lastSlantText;
    private GuiSlider scaleSlider, rotationSlider, slantSlider;

    private boolean draggingPreview;
    private int lastMX, lastMY;

    private int pvX, pvY, pvW, pvH, panelX, panelW, panelTop, panelBottom;
    private int yTransformHeader, yScale, yRotation, ySlant, yPresetsLabel, yPresets, yExportLabel, yCustom;
    private int fieldH;
    private boolean compact;

    private volatile String statusMsg = "";
    private volatile long   statusTime;

    public IsometricRenderScreen(AreaSelection selection) {
        this.selection = selection;
        this.renderer  = new WorldBlockRenderer(selection);
        this.renderer.startBuild();
        scale    = clampFloat(savedScale, 1f, 80f, 16f);
        rotation = Float.isFinite(savedRotation) ? savedRotation : 45f;
        slant    = clampFloat(savedSlant, -90f, 90f, 30f);
        if (selection.sameBounds(savedSelection)) {
            offsetX = Float.isFinite(savedOffsetX) ? savedOffsetX : 0f;
            offsetY = Float.isFinite(savedOffsetY) ? savedOffsetY : 0f;
        } else {
            offsetX = 0f;
            offsetY = 0f;
        }
        resolutionText = savedResolution != null ? savedResolution : "2048";
    }

    @Override
    public void init() {
        if (resolutionField != null) {
            resolutionText = resolutionField.getText();
        }
        buttons.clear();
        draggingPreview = false;

        compact = this.height < 310;
        panelTop    = compact ? 22 : 30;
        panelBottom = compact ? Math.max(panelTop + 40, this.height - 6) : Math.max(panelTop + 40, this.height - 10);

        pvX = 10;
        pvY = panelTop;
        int minPanelW = 140;
        int maxPvW = Math.max(40, this.width - minPanelW - 35);
        pvW = Math.max(40, Math.min((int) (this.width * 0.55f) - 15, maxPvW));
        pvH = Math.max(1, this.height - (compact ? 38 : 55));

        panelX = pvX + pvW + 15;
        panelW = Math.max(80, this.width - panelX - 10);

        int labelW  = panelW >= 200 ? 56 : 48;
        int fieldW  = Math.min(50, Math.max(28, panelW / 4));
        int fieldX  = panelX + labelW;
        int sliderX = fieldX + fieldW + 6;
        int sliderW = Math.max(20, panelX + panelW - sliderX);
        fieldH = compact ? 14 : 16;
        int btnH = compact ? 16 : 20;

        yTransformHeader = compact ? panelTop + 3 : panelTop + 8;
        int y = compact ? panelTop + 14 : 55;
        int rowStep = compact ? 16 : 28;

        yScale = y;
        String scaleStr = formatNumber(scale);
        scaleField    = field(fieldX, y, fieldW, fieldH, scaleStr);
        lastScaleText = scaleStr;
        scaleSlider   = new GuiSlider(sliderX, y, sliderW, fieldH, 1, 80, scale);
        y += rowStep;

        yRotation = y;
        String rotStr = formatNumber(rotation);
        rotationField    = field(fieldX, y, fieldW, fieldH, rotStr);
        lastRotationText = rotStr;
        rotationSlider   = new GuiSlider(sliderX, y, sliderW, fieldH, 0, 360, normalizeAngle(rotation));
        y += rowStep;

        ySlant = y;
        String slantStr = formatNumber(slant);
        slantField    = field(fieldX, y, fieldW, fieldH, slantStr);
        lastSlantText = slantStr;
        slantSlider   = new GuiSlider(sliderX, y, sliderW, fieldH, -90, 90, slant);
        y += compact ? 26 : 35;

        yPresetsLabel = y - (compact ? 9 : 10);
        yPresets = y;
        int bw = (panelW - 5) / 2;
        buttons.add(new ButtonWidget(10, panelX,          y, bw, btnH, "Dimetric"));
        buttons.add(new ButtonWidget(11, panelX + bw + 5, y, panelW - bw - 5, btnH, "Isometric"));
        y += btnH + (compact ? 3 : 4);

        buttons.add(new ButtonWidget(12, panelX, y, panelW, btnH, "Reset View"));
        y += btnH + (compact ? 4 : 10);

        yExportLabel = y;
        y += compact ? 10 : 14;
        int b3w = (panelW - 10) / 3;
        buttons.add(new ButtonWidget(21, panelX,                 y, b3w, btnH, "1024"));
        buttons.add(new ButtonWidget(22, panelX + b3w + 5,       y, b3w, btnH, "2048"));
        buttons.add(new ButtonWidget(23, panelX + 2 * (b3w + 5), y, panelW - 2 * (b3w + 5), btnH, "4096"));
        y += btnH + (compact ? 3 : 5);

        yCustom = y;
        int expBtnW      = Math.min(55, Math.max(36, panelW / 3));
        int customLabelW = panelW >= 200 ? 46 : 42;
        int resFieldX    = panelX + customLabelW;
        int resFieldW    = Math.max(24, panelW - customLabelW - expBtnW - 6);
        resolutionField  = new TextFieldWidget(textRenderer, resFieldX, y + 1, resFieldW, btnH - 2);
        resolutionField.setMaxLength(5);
        resolutionField.setText(resolutionText);
        buttons.add(new ButtonWidget(24, panelX + panelW - expBtnW, y, expBtnW, btnH, "Export"));
        y += btnH + (compact ? 3 : 5);

        buttons.add(new ButtonWidget(30, panelX, y, panelW, btnH, "Copy to Clipboard"));
        int closeY = Math.max(y + btnH + (compact ? 3 : 5), this.height - (compact ? 24 : 30));
        buttons.add(new ButtonWidget(0, panelX, closeY, panelW, btnH, "Close"));
    }

    private TextFieldWidget field(int x, int y, int w, int h, String text) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, w, h);
        f.setMaxLength(7);
        f.setText(text);
        return f;
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        syncValues();

        renderer.renderPreview(pvX, pvY, pvW, pvH, scale, rotation, slant, offsetX, offsetY);

        // 1px border right around the preview; everything outside it is dimmed
        fill(0,             0,             this.width,  pvY - 1,       0xCC000000);
        fill(0,             pvY - 1,       pvX - 1,     pvY + pvH + 1, 0xCC000000);
        fill(pvX + pvW + 1, pvY - 1,       this.width,  pvY + pvH + 1, 0xCC000000);
        fill(0,             pvY + pvH + 1, this.width,  this.height,   0xCC000000);
        drawHorizontalLine(pvX - 1, pvX + pvW, pvY - 1,   0xFF666666);
        drawHorizontalLine(pvX - 1, pvX + pvW, pvY + pvH, 0xFF666666);
        drawVerticalLine(pvX - 1,   pvY - 1, pvY + pvH, 0xFF666666);
        drawVerticalLine(pvX + pvW, pvY - 1, pvY + pvH, 0xFF666666);

        // Show exact 1:1 square export crop bounds when preview is wider than tall
        if (pvW > pvH) {
            int cropMargin = (pvW - pvH) / 2;
            int leftX  = pvX + cropMargin;
            int rightX = pvX + pvW - cropMargin;
            drawVerticalLine(leftX,  pvY, pvY + pvH - 1, 0x55FFFFFF);
            drawVerticalLine(rightX, pvY, pvY + pvH - 1, 0x55FFFFFF);
        }

        drawCenteredString(textRenderer, "Isometric Render", this.width / 2, compact ? 7 : 10, 0xFFFFFF);

        fill(panelX - 5, panelTop, panelX + panelW + 5, panelBottom, 0xAA000000);
        int textOffY = Math.max(2, (fieldH - 8) / 2);
        textRenderer.draw("\u00a7e\u00a7lTransform Options", panelX, yTransformHeader, 0xFFFFFF);
        textRenderer.draw("Scale:",    panelX, yScale    + textOffY, 0xFFFFFF);
        textRenderer.draw("Rotation:", panelX, yRotation + textOffY, 0xFFFFFF);
        textRenderer.draw("Slant:",    panelX, ySlant    + textOffY, 0xFFFFFF);
        textRenderer.draw("Presets",   panelX, yPresetsLabel,        0xAAAAAA);
        textRenderer.draw("\u00a7e\u00a7lExport", panelX, yExportLabel, 0xFFFFFF);
        textRenderer.draw("Custom:",   panelX, yCustom   + (compact ? 4 : 5), 0xAAAAAA);

        scaleField.render();
        rotationField.render();
        slantField.render();
        resolutionField.render();
        scaleSlider.draw();
        rotationSlider.draw();
        slantSlider.draw();

        int footerY = this.height - (compact ? 12 : 18);
        String areaText = String.format("Area: %dx%dx%d", selection.getSizeX(), selection.getSizeY(), selection.getSizeZ());
        textRenderer.draw(areaText, pvX, footerY, 0x888888);
        String hint = "Drag=Pan | Scroll=Zoom";
        int hintX = pvX + pvW - textRenderer.getWidth(hint);
        if (hintX > pvX + textRenderer.getWidth(areaText) + 6) {
            textRenderer.draw(hint, hintX, footerY, 0x666666);
        }

        if (!statusMsg.isEmpty() && System.currentTimeMillis() - statusTime < 4000) {
            drawCenteredString(textRenderer, statusMsg, pvX + pvW / 2, pvY + 5, 0x55FF55);
        }

        super.render(mouseX, mouseY, partialTicks);
    }

    private void syncValues() {
        if (scaleSlider.isDragging()) {
            scale = scaleSlider.getValue();
            setFieldText(scaleField, formatNumber(scale));
            lastScaleText = scaleField.getText();
        } else {
            String txt = scaleField.getText();
            if (!txt.equals(lastScaleText)) {
                lastScaleText = txt;
                try {
                    float v = Float.parseFloat(txt.trim());
                    if (Float.isFinite(v) && v >= 1f && v <= 80f) {
                        scale = v;
                        scaleSlider.setValue(v);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }

        if (rotationSlider.isDragging()) {
            rotation = rotationSlider.getValue();
            setFieldText(rotationField, formatNumber(rotation));
            lastRotationText = rotationField.getText();
        } else {
            String txt = rotationField.getText();
            if (!txt.equals(lastRotationText)) {
                lastRotationText = txt;
                try {
                    float v = Float.parseFloat(txt.trim());
                    if (Float.isFinite(v) && v >= -360f && v <= 360f) {
                        rotation = v;
                        rotationSlider.setValue(normalizeAngle(v));
                    }
                } catch (NumberFormatException ignored) {}
            }
        }

        if (slantSlider.isDragging()) {
            slant = slantSlider.getValue();
            setFieldText(slantField, formatNumber(slant));
            lastSlantText = slantField.getText();
        } else {
            String txt = slantField.getText();
            if (!txt.equals(lastSlantText)) {
                lastSlantText = txt;
                try {
                    float v = Float.parseFloat(txt.trim());
                    if (Float.isFinite(v) && v >= -90f && v <= 90f) {
                        slant = v;
                        slantSlider.setValue(v);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    private void syncUnfocusedFields() {
        if (!scaleField.isFocused()) {
            String s = formatNumber(scale);
            setFieldText(scaleField, s);
            lastScaleText = s;
        }
        if (!rotationField.isFocused()) {
            String s = formatNumber(rotation);
            setFieldText(rotationField, s);
            lastRotationText = s;
        }
        if (!slantField.isFocused()) {
            String s = formatNumber(slant);
            setFieldText(slantField, s);
            lastSlantText = s;
        }
    }

    private void setFieldText(TextFieldWidget f, String text) {
        if (!text.equals(f.getText())) {
            f.setText(text);
        }
    }

    @Override
    protected void buttonClicked(ButtonWidget btn) {
        switch (btn.id) {
            case 0:  minecraft.openScreen(null); break;
            case 10: applyTransform(scale, 45, 30);      break;
            case 11: applyTransform(scale, 45, 35.264f); break;
            case 12: applyTransform(16, 45, 30); offsetX = offsetY = 0; break;
            case 21: doExport(1024,  false); break;
            case 22: doExport(2048,  false); break;
            case 23: doExport(4096,  false); break;
            case 24:
                try { doExport(clamp(Integer.parseInt(resolutionField.getText().trim()), 64, 8192), false); }
                catch (NumberFormatException e) { setStatus("\u00a7cInvalid resolution!"); }
                break;
            case 30:
                try { doExport(clamp(Integer.parseInt(resolutionField.getText().trim()), 64, 8192), true); }
                catch (NumberFormatException e) { doExport(2048, true); }
                break;
        }
    }

    private void applyTransform(float s, float r, float sl) {
        scale    = clampFloat(s, 1f, 80f, 16f);
        rotation = Float.isFinite(r) ? r : 45f;
        slant    = clampFloat(sl, -90f, 90f, 30f);

        scaleSlider.setValue(scale);
        rotationSlider.setValue(normalizeAngle(rotation));
        slantSlider.setValue(slant);

        lastScaleText    = formatNumber(scale);
        lastRotationText = formatNumber(rotation);
        lastSlantText    = formatNumber(slant);
        scaleField.setText(lastScaleText);
        rotationField.setText(lastRotationText);
        slantField.setText(lastSlantText);
    }

    private void setStatus(String m) { statusMsg = m; statusTime = System.currentTimeMillis(); }
    private int  clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private static float clampFloat(float v, float lo, float hi, float fallback) {
        if (!Float.isFinite(v)) return fallback;
        return Math.max(lo, Math.min(hi, v));
    }

    private static float normalizeAngle(float angle) {
        if (!Float.isFinite(angle)) return 0f;
        float mod = angle % 360f;
        return mod < 0f ? mod + 360f : mod;
    }

    private static String formatNumber(float value) {
        if (!Float.isFinite(value)) return "0";
        String s = String.format(Locale.ROOT, "%.3f", value);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') end--;
        if (end > 0 && s.charAt(end - 1) == '.') end--;
        String trimmed = s.substring(0, end);
        return trimmed.equals("-0") ? "0" : trimmed;
    }

    private void doExport(int res, boolean clipboard) {
        if (!renderer.isReady()) { setStatus("\u00a7cStill building, please wait..."); return; }
        BufferedImage img;
        try {
            img = renderer.renderToImage(res, scale, rotation, slant, offsetX, offsetY);
        } catch (Throwable t) {
            setStatus("\u00a7cRender failed!");
            return;
        }
        if (img == null) {
            String err = renderer.getLastError();
            setStatus("\u00a7c" + (err != null && !err.isEmpty() ? err : "Render failed!"));
            return;
        }
        if (clipboard) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                       .setContents(new TransferableImage(img), null);
                setStatus("\u00a7aCopied (" + res + "px)");
            } catch (Exception e) { setStatus("\u00a7cClipboard failed!"); }
        } else {
            File dir = new File(minecraft.gameDir, "renders");
            dir.mkdirs();
            String baseName = res + "px_" + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
            final File outFile;
            try {
                outFile = uniquePngFile(dir, baseName);
            } catch (IOException e) {
                setStatus("\u00a7cSave failed!");
                return;
            }
            setStatus("\u00a7eSaving " + outFile.getName() + "...");
            Thread writer = new Thread(() -> {
                try {
                    ImageIO.write(img, "PNG", outFile);
                    setStatus("\u00a7aSaved \u2192 renders/" + outFile.getName());
                } catch (Exception e) {
                    outFile.delete();
                    setStatus("\u00a7cSave failed!");
                }
            }, "IsometricRender-PNG-Writer");
            writer.setDaemon(true);
            writer.start();
        }
    }

    private static File uniquePngFile(File dir, String baseName) throws IOException {
        File file = new File(dir, baseName + ".png");
        int suffix = 1;
        while (!file.createNewFile()) {
            file = new File(dir, baseName + "_" + suffix + ".png");
            suffix++;
        }
        return file;
    }

    @Override
    protected void mouseClicked(int mx, int my, int btn) {
        syncValues();
        try { super.mouseClicked(mx, my, btn); } catch (Exception ignored) {}
        scaleField.mouseClicked(mx, my, btn);
        rotationField.mouseClicked(mx, my, btn);
        slantField.mouseClicked(mx, my, btn);
        resolutionField.mouseClicked(mx, my, btn);
        syncUnfocusedFields();
        if (btn != 0) return;
        if (scaleSlider.mousePressed(mx, my))    return;
        if (rotationSlider.mousePressed(mx, my)) return;
        if (slantSlider.mousePressed(mx, my))    return;
        if (mx >= pvX && mx <= pvX + pvW && my >= pvY && my <= pvY + pvH) {
            draggingPreview = true; lastMX = mx; lastMY = my;
        }
    }

    @Override
    protected void mouseReleased(int mx, int my, int st) {
        super.mouseReleased(mx, my, st);
        draggingPreview = false;
        scaleSlider.mouseReleased();
        rotationSlider.mouseReleased();
        slantSlider.mouseReleased();
    }

    @Override
    protected void mouseDragged(int mx, int my, int btn, long time) {
        if (btn != 0) return;
        scaleSlider.mouseDragged(mx);
        rotationSlider.mouseDragged(mx);
        slantSlider.mouseDragged(mx);
        if (draggingPreview && !scaleSlider.isDragging()
                            && !rotationSlider.isDragging()
                            && !slantSlider.isDragging()) {
            float blocksPerPx = pvH > 0 ? (2f * renderer.getViewHalfHeight(scale) / pvH) : 0.05f;
            offsetX += (mx - lastMX) * blocksPerPx;
            offsetY -= (my - lastMY) * blocksPerPx;
            lastMX = mx; lastMY = my;
        }
    }

    @Override
    public void handleMouse() {
        try { super.handleMouse(); } catch (Exception ignored) {}
        int scroll = Mouse.getEventDWheel();
        if (scroll != 0 && minecraft.width > 0 && minecraft.height > 0) {
            int mx = Mouse.getEventX() * this.width  / minecraft.width;
            int my = this.height - Mouse.getEventY() * this.height / minecraft.height - 1;
            if (mx >= pvX && mx <= pvX + pvW && my >= pvY && my <= pvY + pvH) {
                float next = scroll > 0 ? scale * 1.15f : scale / 1.15f;
                scale = clampFloat(next, 1f, 80f, scale);
                scaleSlider.setValue(scale);
                lastScaleText = formatNumber(scale);
                scaleField.setText(lastScaleText);
            }
        }
    }

    @Override
    protected void keyPressed(char c, int k) {
        try { super.keyPressed(c, k); } catch (Exception ignored) {}
        scaleField.keyPressed(c, k);
        rotationField.keyPressed(c, k);
        slantField.keyPressed(c, k);
        resolutionField.keyPressed(c, k);
    }

    @Override
    public void tick() {
        scaleField.tick();
        rotationField.tick();
        slantField.tick();
        resolutionField.tick();
    }

    @Override public boolean shouldPauseGame() { return false; }

    @Override
    public void removed() {
        savedScale      = clampFloat(scale, 1f, 80f, 16f);
        savedRotation   = Float.isFinite(rotation) ? rotation : 45f;
        savedSlant      = clampFloat(slant, -90f, 90f, 30f);
        savedOffsetX    = Float.isFinite(offsetX) ? offsetX : 0f;
        savedOffsetY    = Float.isFinite(offsetY) ? offsetY : 0f;
        savedSelection  = selection;
        if (resolutionField != null) {
            savedResolution = resolutionField.getText();
        }
        renderer.cleanup();
    }

    private static class TransferableImage implements Transferable {
        private final Image img;
        TransferableImage(Image img) { this.img = img; }
        public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
        public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.imageFlavor.equals(f); }
        public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(f)) throw new UnsupportedFlavorException(f);
            return img;
        }
    }
}
