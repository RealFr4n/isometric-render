package com.isometricrender.render;

import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.block.BlockRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class WorldBlockRenderer {

    private static final int SAVED_ATTRIB_BITS =
        GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT | GL11.GL_DEPTH_BUFFER_BIT
        | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_TEXTURE_BIT
        | GL11.GL_FOG_BIT | GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT;

    private static final int ENTITY_ATTRIB_BITS =
        GL11.GL_ENABLE_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT
        | GL11.GL_POLYGON_BIT;

    private final Minecraft mc;
    private final AreaSelection selection;

    // Display lists compiled once on first GL render
    private int dlOpaque      = -1;
    private int dlTranslucent = -1;

    // Water, stained glass, ice...: drawn last, back to front, re-sorted when the view angle changes
    private final List<BlockPos> translucentBlocks = new ArrayList<>();
    private float sortedRotation = Float.NaN, sortedSlant = Float.NaN;
    private SelectionBlockAccess view;
    private BlockRenderer blockRenderer;
    private Box selectionBox;

    private List<BlockEntity> cachedTileEntities;
    private List<Entity>      cachedEntities;
    private String lastError = "";

    // 0 = not started, 1 = waiting for the GL thread to compile, 2 = ready
    public final AtomicInteger buildState = new AtomicInteger(0);

    public WorldBlockRenderer(AreaSelection selection) {
        this.mc = Minecraft.getInstance();
        this.selection = selection;
    }

    public boolean isReady() { return buildState.get() == 2; }

    public String getLastError() { return lastError; }

    public void startBuild() {
        buildState.compareAndSet(0, 1);
    }

    public float getViewHalfHeight(float scale) {
        float safeScale = Math.max(0.001f, scale);
        float maxSz = Math.max(selection.getSizeX(), Math.max(selection.getSizeY(), selection.getSizeZ()));
        return maxSz * 1.5f / (safeScale / 16f);
    }

    // Runs on the GL thread, from renderPreview, once buildState == 1.
    private void compileDisplayLists() {
        ClientWorld world = mc.world;
        if (world == null) {
            buildState.set(0);
            return;
        }

        BlockPos min = selection.getMinPos();
        BlockPos max = selection.getMaxPos();
        int minY = Math.max(0, min.y);
        int maxY = Math.min(world.getHeight() - 1, max.y);
        Tesselator tess = Tesselator.INSTANCE;

        List<BlockEntity> tes = new ArrayList<>();
        for (Object o : world.blockEntities) {
            BlockEntity te = (BlockEntity) o;
            if (te != null && !te.isRemoved()
                    && te.x >= min.x && te.x <= max.x
                    && te.y >= minY  && te.y <= maxY
                    && te.z >= min.z && te.z <= max.z) {
                tes.add(te);
            }
        }
        cachedTileEntities = tes;

        selectionBox = Box.of(
            min.x, minY, min.z,
            max.x + 1, maxY + 1, max.z + 1);
        List<Entity> ents = new ArrayList<>();
        for (Object o : world.getEntities(null, selectionBox)) {
            Entity e = (Entity) o;
            if (e != null && !e.removed && e != mc.player) {
                ents.add(e);
            }
        }
        cachedEntities = ents;

        view = new SelectionBlockAccess(world, selection);
        blockRenderer = new BlockRenderer(view);
        translucentBlocks.clear();

        dlOpaque = GL11.glGenLists(1);
        GL11.glNewList(dlOpaque, GL11.GL_COMPILE);
        boolean started = false;
        try {
            tess.begin();
            started = true;
            for (int y = minY; y <= maxY; y++) {
                for (int x = min.x; x <= max.x; x++) {
                    for (int z = min.z; z <= max.z; z++) {
                        if (view.isAir(x, y, z)) continue;
                        Block b = view.getBlock(x, y, z);
                        // Render layer 1 is the translucent pass in 1.7.10
                        if (b.getRenderLayer() == 1) {
                            translucentBlocks.add(new BlockPos(x, y, z));
                        } else {
                            drawBlock(x, y, z);
                        }
                    }
                }
            }
        } finally {
            if (started) {
                try { tess.end(); } catch (Exception ignored) {}
            }
            GL11.glEndList();
        }

        buildState.set(2);
    }

    // Renders directly to screen using scissor+viewport. No FBO, no flash.
    public void renderPreview(int screenX, int screenY, int w, int h,
                              float scale, float rotation, float slant,
                              float offsetX, float offsetY) {
        if (w <= 0 || h <= 0 || mc.width <= 0 || mc.height <= 0) return;

        if (buildState.get() == 1) compileDisplayLists();

        int sf = new Window(mc, mc.width, mc.height).getScale();
        int px = screenX * sf;
        int py = mc.height - (screenY + h) * sf;
        int pw = Math.max(1, w * sf);
        int ph = Math.max(1, h * sf);

        GL11.glPushAttrib(SAVED_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPushMatrix();

        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(px, py, pw, ph);
            GL11.glDepthMask(true);
            GL11.glClearColor(0.08f, 0.08f, 0.08f, 1f);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glViewport(px, py, pw, ph);

            if (buildState.get() == 2) {
                setupProjection(w, h, scale, rotation, slant, offsetX, offsetY);
                renderScene(rotation, slant);
            }
        } finally {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPopMatrix();
            GL11.glPopAttrib();
            GL11.glViewport(0, 0, mc.width, mc.height);

            // Back to the state the GUI expects
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1f, 1f, 1f, 1f);
        }
    }

    public BufferedImage renderToImage(int resolution, float scale, float rotation, float slant,
                                       float offsetX, float offsetY) {
        lastError = "";
        if (!isReady() || resolution <= 0) {
            lastError = "Renderer is not ready";
            return null;
        }
        if (!GLX.useFbo()) {
            lastError = "FBOs are disabled or unsupported";
            return null;
        }
        int maxTex = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (maxTex > 0 && resolution > maxTex) {
            lastError = "Exceeds GPU max size (" + maxTex + "px)";
            return null;
        }

        RenderTarget fb = null;
        IntBuffer prevVP = BufferUtils.createIntBuffer(16);
        GL11.glGetInteger(GL11.GL_VIEWPORT, prevVP);
        GL11.glPushAttrib(SAVED_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPushMatrix();
        try {
            fb = new RenderTarget(resolution, resolution, true);
            if (fb.frameBufferId < 0) {
                lastError = "Failed to create framebuffer";
                return null;
            }
            fb.bindWrite(true);
            if (GLX.checkFramebufferStatus(GLX.GL_FRAMEBUFFER) != GLX.GL_FRAMEBUFFER_COMPLETE) {
                lastError = "Incomplete framebuffer for " + resolution + "px";
                return null;
            }
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDepthMask(true);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glViewport(0, 0, resolution, resolution);
            setupProjection(resolution, resolution, scale, rotation, slant, offsetX, offsetY);
            renderScene(rotation, slant);
            GL11.glFlush();
            GL11.glFinish();

            ByteBuffer buf = BufferUtils.createByteBuffer(resolution * resolution * 4);
            GL11.glReadPixels(0, 0, resolution, resolution, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);

            BufferedImage img = new BufferedImage(resolution, resolution, BufferedImage.TYPE_INT_ARGB);
            int[] pixels = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
            for (int y = 0; y < resolution; y++) {
                int srcRow = (resolution - 1 - y) * resolution;
                int dstRow = y * resolution;
                for (int x = 0; x < resolution; x++) {
                    int i = (srcRow + x) * 4;
                    int a = buf.get(i + 3) & 0xFF;
                    if (a == 0) {
                        pixels[dstRow + x] = 0;
                    } else if (a == 255) {
                        int r = buf.get(i)     & 0xFF;
                        int g = buf.get(i + 1) & 0xFF;
                        int b = buf.get(i + 2) & 0xFF;
                        pixels[dstRow + x] = (255 << 24) | (r << 16) | (g << 8) | b;
                    } else {
                        // Un-premultiply RGB blended over transparent black into straight-alpha ARGB
                        int r = Math.min(255, ((buf.get(i)     & 0xFF) * 255 + (a >> 1)) / a);
                        int g = Math.min(255, ((buf.get(i + 1) & 0xFF) * 255 + (a >> 1)) / a);
                        int b = Math.min(255, ((buf.get(i + 2) & 0xFF) * 255 + (a >> 1)) / a);
                        pixels[dstRow + x] = (a << 24) | (r << 16) | (g << 8) | b;
                    }
                }
            }
            return img;
        } catch (OutOfMemoryError oom) {
            lastError = "Out of memory for " + resolution + "px";
            return null;
        } catch (Throwable t) {
            lastError = "Render error";
            return null;
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPopMatrix();
            // Unbind before popAttrib: it restores the GL_BACK draw buffer, which is invalid while the FBO is bound
            if (fb != null) fb.unbindWrite();
            GL11.glPopAttrib();
            mc.getRenderTarget().bindWrite(true);
            GL11.glViewport(prevVP.get(0), prevVP.get(1), prevVP.get(2), prevVP.get(3));
            if (fb != null) fb.destroyBuffers();
        }
    }

    private void drawBlock(int x, int y, int z) {
        try { blockRenderer.tesselateInWorld(view.getBlock(x, y, z), x, y, z); }
        catch (Exception ignored) {}
    }

    private void sortTranslucent(float rotation, float slant) {
        if (translucentBlocks.isEmpty()
                || !Float.isFinite(rotation) || !Float.isFinite(slant)
                || (rotation == sortedRotation && slant == sortedSlant)) {
            return;
        }
        sortedRotation = rotation;
        sortedSlant    = slant;
        // Eye-space depth of a block for the modelview built in setupProjection; larger = nearer the viewer
        double r = Math.toRadians(rotation), sl = Math.toRadians(slant);
        double kx = -Math.sin(r) * Math.cos(sl), ky = Math.sin(sl), kz = Math.cos(r) * Math.cos(sl);
        translucentBlocks.sort(Comparator.comparingDouble(p -> p.x * kx + p.y * ky + p.z * kz));

        Tesselator tess = Tesselator.INSTANCE;
        if (dlTranslucent == -1) dlTranslucent = GL11.glGenLists(1);
        GL11.glNewList(dlTranslucent, GL11.GL_COMPILE);
        boolean started = false;
        try {
            tess.begin();
            started = true;
            for (BlockPos p : translucentBlocks) drawBlock(p.x, p.y, p.z);
        } finally {
            if (started) {
                try { tess.end(); } catch (Exception ignored) {}
            }
            GL11.glEndList();
        }
    }

    private void setupProjection(int w, int h, float scale, float rotation, float slant,
                                 float offsetX, float offsetY) {
        sortTranslucent(rotation, slant);
        BlockPos min = selection.getMinPos();
        BlockPos max = selection.getMaxPos();
        float cx    = (min.x + max.x) / 2f + 0.5f;
        float cy    = (min.y + max.y) / 2f + 0.5f;
        float cz    = (min.z + max.z) / 2f + 0.5f;
        float sx    = selection.getSizeX();
        float sy    = selection.getSizeY();
        float sz    = selection.getSizeZ();
        float view  = getViewHalfHeight(scale);
        float aspect = (float) w / Math.max(1, h);
        float halfDiag = (float) Math.sqrt(sx * sx + sy * sy + sz * sz) * 0.5f;
        float zClip = Math.max(500f, halfDiag * 2f + 64f);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(-view * aspect, view * aspect, -view, view, -zClip, zClip);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(offsetX, offsetY, 0);
        GL11.glRotatef(slant,    1, 0, 0);
        GL11.glRotatef(rotation, 0, 1, 0);
        GL11.glTranslatef(-cx, -cy, -cz);
    }

    private void renderScene(float rotation, float slant) {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
        GL11.glEnable(GL11.GL_BLEND);
        GLX.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                              GL11.GL_ONE,       GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        disableLightmapUnit();
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
        GL11.glColor4f(1f, 1f, 1f, 1f);

        mc.getTextureManager().bind(TextureAtlas.BLOCKS_LOCATION);
        if (dlOpaque != -1) GL11.glCallList(dlOpaque);

        renderTileEntities();
        renderEntities(rotation, slant);
        disableLightmapUnit();

        if (dlTranslucent != -1) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1f, 1f, 1f, 1f);
            // Entity renderers can leave blend off or change blend/lightmap state
            GL11.glEnable(GL11.GL_BLEND);
            GLX.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                                  GL11.GL_ONE,       GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            mc.getTextureManager().bind(TextureAtlas.BLOCKS_LOCATION);
            GL11.glDepthMask(false);
            GL11.glCallList(dlTranslucent);
            GL11.glDepthMask(true);
        }
    }

    private void disableLightmapUnit() {
        GLX.activeTexture(GLX.GL_TEXTURE1);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GLX.activeTexture(GLX.GL_TEXTURE0);
    }

    private void renderTileEntities() {
        if (cachedTileEntities == null || cachedTileEntities.isEmpty()) return;
        BlockEntityRenderDispatcher rd = BlockEntityRenderDispatcher.INSTANCE;
        if (rd.textureManager == null) rd.textureManager = mc.getTextureManager();
        if (rd.world == null) rd.setWorld(mc.world);

        GL11.glEnable(GL11.GL_LIGHTING);
        Lighting.turnOn();
        try {
            for (BlockEntity te : cachedTileEntities) {
                if (te == null || te.isRemoved()) continue;
                GL11.glPushAttrib(ENTITY_ATTRIB_BITS);
                GL11.glPushMatrix();
                try {
                    GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
                    GL11.glColor4f(1f, 1f, 1f, 1f);
                    rd.render(te, te.x, te.y, te.z, 0f);
                } catch (Exception ignored) {
                } finally {
                    GL11.glPopMatrix();
                    GL11.glPopAttrib();
                }
            }
        } finally {
            Lighting.turnOff();
            GL11.glDisable(GL11.GL_LIGHTING);
        }
    }

    // EntityRenderDispatcher.render(entity, partial) draws at (pos - offsetX/Y/Z). With the offsets at 0 the
    // entity renders at its world position, and our modelview T(-cx,-cy,-cz)*R puts it where the blocks are.
    private void renderEntities(float rotation, float slant) {
        if (cachedEntities == null || cachedEntities.isEmpty()) return;

        EntityRenderDispatcher rm = EntityRenderDispatcher.INSTANCE;
        if (rm.textureManager == null) rm.textureManager = mc.getTextureManager();
        if (rm.world == null) rm.setWorld(mc.world);

        double prevOffsetX = EntityRenderDispatcher.offsetX;
        double prevOffsetY = EntityRenderDispatcher.offsetY;
        double prevOffsetZ = EntityRenderDispatcher.offsetZ;
        float  prevCamYaw   = rm.cameraYaw;
        float  prevCamPitch = rm.cameraPitch;
        double prevCamX     = rm.cameraX;
        double prevCamY     = rm.cameraY;
        double prevCamZ     = rm.cameraZ;

        BlockPos min = selection.getMinPos();
        BlockPos max = selection.getMaxPos();
        double cx = (min.x + max.x) * 0.5 + 0.5;
        double cy = (min.y + max.y) * 0.5 + 0.5;
        double cz = (min.z + max.z) * 0.5 + 0.5;

        EntityRenderDispatcher.offsetX = 0;
        EntityRenderDispatcher.offsetY = 0;
        EntityRenderDispatcher.offsetZ = 0;
        rm.cameraYaw   = rotation - 180f;
        rm.cameraPitch = slant;
        rm.cameraX     = cx;
        rm.cameraY     = cy;
        rm.cameraZ     = cz;

        GL11.glEnable(GL11.GL_LIGHTING);
        Lighting.turnOn();
        try {
            for (Entity entity : cachedEntities) {
                if (entity == null || entity.removed) continue;
                if (selectionBox != null && entity.shape != null && !selectionBox.intersects(entity.shape)) {
                    continue;
                }
                GL11.glPushAttrib(ENTITY_ATTRIB_BITS);
                GL11.glPushMatrix();
                try {
                    GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
                    GL11.glColor4f(1f, 1f, 1f, 1f);
                    rm.render(entity, 0f);
                } catch (Exception ignored) {
                } finally {
                    GL11.glPopMatrix();
                    GL11.glPopAttrib();
                }
            }
        } finally {
            EntityRenderDispatcher.offsetX = prevOffsetX;
            EntityRenderDispatcher.offsetY = prevOffsetY;
            EntityRenderDispatcher.offsetZ = prevOffsetZ;
            rm.cameraYaw   = prevCamYaw;
            rm.cameraPitch = prevCamPitch;
            rm.cameraX     = prevCamX;
            rm.cameraY     = prevCamY;
            rm.cameraZ     = prevCamZ;
            Lighting.turnOff();
            GL11.glDisable(GL11.GL_LIGHTING);
        }
    }

    public void cleanup() {
        if (dlOpaque      != -1) { GL11.glDeleteLists(dlOpaque,      1); dlOpaque      = -1; }
        if (dlTranslucent != -1) { GL11.glDeleteLists(dlTranslucent, 1); dlTranslucent = -1; }
        translucentBlocks.clear();
        sortedRotation = sortedSlant = Float.NaN;
        cachedTileEntities = null;
        cachedEntities     = null;
        view               = null;
        blockRenderer      = null;
        selectionBox       = null;
        buildState.set(0);
    }
}
