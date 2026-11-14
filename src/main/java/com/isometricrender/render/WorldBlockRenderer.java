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
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class WorldBlockRenderer {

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

    private List<BlockEntity> cachedTileEntities;
    private List<Entity>      cachedEntities;

    // 0 = not started, 1 = waiting for the GL thread to compile, 2 = ready
    public final AtomicInteger buildState = new AtomicInteger(0);

    public WorldBlockRenderer(AreaSelection selection) {
        this.mc = Minecraft.getInstance();
        this.selection = selection;
    }

    public boolean isReady() { return buildState.get() == 2; }

    public void startBuild() {
        buildState.compareAndSet(0, 1);
    }

    // Runs on the GL thread, from renderPreview, once buildState == 1.
    private void compileDisplayLists() {
        ClientWorld world = mc.world;
        if (world == null) { buildState.set(2); return; }

        BlockPos min = selection.getMinPos();
        BlockPos max = selection.getMaxPos();
        Tesselator tess = Tesselator.INSTANCE;

        List<BlockEntity> tes = new ArrayList<>();
        for (Object o : world.blockEntities) {
            BlockEntity te = (BlockEntity) o;
            if (!te.isRemoved()
                    && te.x >= min.x && te.x <= max.x
                    && te.y >= min.y && te.y <= max.y
                    && te.z >= min.z && te.z <= max.z)
                tes.add(te);
        }
        cachedTileEntities = tes;

        List<Entity> ents = new ArrayList<>();
        Box aabb = Box.of(
            min.x - 2, min.y - 2, min.z - 2,
            max.x + 3, max.y + 3, max.z + 3);
        for (Object o : world.getEntities(null, aabb)) {
            Entity e = (Entity) o;
            if (e != mc.player) ents.add(e);
        }
        cachedEntities = ents;

        view = new SelectionBlockAccess(world, selection);
        blockRenderer = new BlockRenderer(view);
        translucentBlocks.clear();

        dlOpaque = GL11.glGenLists(1);
        GL11.glNewList(dlOpaque, GL11.GL_COMPILE);
        tess.begin();
        for (int y = min.y; y <= max.y; y++)
            for (int x = min.x; x <= max.x; x++)
                for (int z = min.z; z <= max.z; z++) {
                    if (view.isAir(x, y, z)) continue;
                    Block b = view.getBlock(x, y, z);
                    // Render layer 1 is the translucent pass in 1.7.10
                    if (b.getRenderLayer() == 1) translucentBlocks.add(new BlockPos(x, y, z));
                    else drawBlock(x, y, z);
                }
        tess.end();
        GL11.glEndList();

        buildState.set(2);
    }

    // Renders directly to screen using scissor+viewport. No FBO, no flash.
    // If still building, just clears the area (GUI draws progress bar on top).
    public void renderPreview(int screenX, int screenY, int w, int h,
                              float scale, float rotation, float slant,
                              float offsetX, float offsetY) {
        // Compile display lists on GL thread as soon as background scan finishes
        if (buildState.get() == 1) compileDisplayLists();

        int sf = new Window(mc, mc.width, mc.height).getScale();
        int px = screenX * sf;
        int py = mc.height - (screenY + h) * sf;
        int pw = w * sf;
        int ph = h * sf;

        GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT | GL11.GL_DEPTH_BUFFER_BIT
                        | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_TEXTURE_BIT
                        | GL11.GL_FOG_BIT | GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPushMatrix();

        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(px, py, pw, ph);
        GL11.glClearColor(0.08f, 0.08f, 0.08f, 1f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glViewport(px, py, pw, ph);

        if (buildState.get() == 2) {
            setupProjection(w, h, scale, rotation, slant, offsetX, offsetY);
            renderScene();
        }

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

    public BufferedImage renderToImage(int resolution, float scale, float rotation, float slant,
                                       float offsetX, float offsetY) {
        if (!isReady()) return null;
        RenderTarget fb = new RenderTarget(resolution, resolution, true);
        IntBuffer prevVP = BufferUtils.createIntBuffer(16);
        GL11.glGetInteger(GL11.GL_VIEWPORT, prevVP);
        GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT | GL11.GL_DEPTH_BUFFER_BIT
                        | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_TEXTURE_BIT
                        | GL11.GL_FOG_BIT | GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPushMatrix();
        try {
            fb.bindWrite(true);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glViewport(0, 0, resolution, resolution);
            setupProjection(resolution, resolution, scale, rotation, slant, offsetX, offsetY);
            renderScene();
            GL11.glFlush();
            GL11.glFinish();
            ByteBuffer buf = BufferUtils.createByteBuffer(resolution * resolution * 4);
            GL11.glReadPixels(0, 0, resolution, resolution, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            BufferedImage img = new BufferedImage(resolution, resolution, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < resolution; y++)
                for (int x = 0; x < resolution; x++) {
                    int i = (x + (resolution - 1 - y) * resolution) * 4;
                    img.setRGB(x, y, ((buf.get(i+3)&0xFF)<<24) | ((buf.get(i)&0xFF)<<16)
                                   | ((buf.get(i+1)&0xFF)<<8)  |  (buf.get(i+2)&0xFF));
                }
            return img;
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);  GL11.glPopMatrix();
            // Unbind before popAttrib: it restores the GL_BACK draw buffer, which is invalid while the FBO is bound
            fb.unbindWrite();
            GL11.glPopAttrib();
            mc.getRenderTarget().bindWrite(true);
            GL11.glViewport(prevVP.get(0), prevVP.get(1), prevVP.get(2), prevVP.get(3));
            fb.destroyBuffers();
        }
    }

    private void drawBlock(int x, int y, int z) {
        try { blockRenderer.tesselateInWorld(view.getBlock(x, y, z), x, y, z); }
        catch (Exception ignored) {}
    }

    // ponytail: whole-block sort and a full list rebuild per angle change; fine until areas hold tens of thousands of translucent blocks
    private void sortTranslucent(float rotation, float slant) {
        if (translucentBlocks.isEmpty() || (rotation == sortedRotation && slant == sortedSlant)) return;
        sortedRotation = rotation;
        sortedSlant    = slant;
        // Eye-space depth of a block for the modelview built in setupProjection; larger = nearer the viewer
        double r = Math.toRadians(rotation), sl = Math.toRadians(slant);
        double kx = -Math.sin(r) * Math.cos(sl), ky = Math.sin(sl), kz = Math.cos(r) * Math.cos(sl);
        translucentBlocks.sort(Comparator.comparingDouble(p -> p.x * kx + p.y * ky + p.z * kz));

        Tesselator tess = Tesselator.INSTANCE;
        if (dlTranslucent == -1) dlTranslucent = GL11.glGenLists(1);
        GL11.glNewList(dlTranslucent, GL11.GL_COMPILE);
        tess.begin();
        for (BlockPos p : translucentBlocks) drawBlock(p.x, p.y, p.z);
        tess.end();
        GL11.glEndList();
    }

    private void setupProjection(int w, int h, float scale, float rotation, float slant,
                                 float offsetX, float offsetY) {
        sortTranslucent(rotation, slant);
        BlockPos min = selection.getMinPos();
        BlockPos max = selection.getMaxPos();
        float cx    = (min.x + max.x) / 2f + 0.5f;
        float cy    = (min.y + max.y) / 2f + 0.5f;
        float cz    = (min.z + max.z) / 2f + 0.5f;
        float maxSz = Math.max(selection.getSizeX(), Math.max(selection.getSizeY(), selection.getSizeZ()));
        float view  = maxSz * 1.5f / (scale / 16f);
        float aspect = (float) w / h;
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(-view * aspect, view * aspect, -view, view, -500, 500);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(offsetX, offsetY, 0);
        GL11.glRotatef(slant,    1, 0, 0);
        GL11.glRotatef(rotation, 0, 1, 0);
        GL11.glTranslatef(-cx, -cy, -cz);
    }

    private void renderScene() {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
        GL11.glColor4f(1f, 1f, 1f, 1f);

        mc.getTextureManager().bind(TextureAtlas.BLOCKS_LOCATION);
        if (dlOpaque != -1) GL11.glCallList(dlOpaque);

        renderTileEntities();
        renderEntities();

        if (dlTranslucent != -1) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1f, 1f, 1f, 1f);
            // Entity renderers leave blend off and the lightmap unit on (vanilla expects its own world state),
            // which draws glass, portals, water... as solid blocks
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GLX.activeTexture(GLX.GL_TEXTURE1);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GLX.activeTexture(GLX.GL_TEXTURE0);
            mc.getTextureManager().bind(TextureAtlas.BLOCKS_LOCATION);
            GL11.glDepthMask(false);
            GL11.glCallList(dlTranslucent);
            GL11.glDepthMask(true);
        }
    }

    private void renderTileEntities() {
        if (cachedTileEntities == null || cachedTileEntities.isEmpty()) return;
        BlockEntityRenderDispatcher rd = BlockEntityRenderDispatcher.INSTANCE;
        if (rd.textureManager == null) rd.textureManager = mc.getTextureManager();
        if (rd.world == null) rd.setWorld(mc.world);
        GL11.glEnable(GL11.GL_LIGHTING);
        Lighting.turnOn();
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        for (BlockEntity te : cachedTileEntities) {
            try { rd.render(te, te.x, te.y, te.z, 0f); }
            catch (Exception ignored) {}
        }
        Lighting.turnOff();
        GL11.glDisable(GL11.GL_LIGHTING);
    }

    // EntityRenderDispatcher.render(entity, partial) draws at (pos - offsetX/Y/Z). With the offsets at 0 the
    // entity renders at its world position, and our modelview T(-cx,-cy,-cz)*R puts it where the blocks are.
    private void renderEntities() {
        if (cachedEntities == null || cachedEntities.isEmpty()) return;

        EntityRenderDispatcher rm = EntityRenderDispatcher.INSTANCE;
        if (rm.textureManager == null) rm.textureManager = mc.getTextureManager();
        if (rm.world == null) rm.setWorld(mc.world);

        EntityRenderDispatcher.offsetX = 0;
        EntityRenderDispatcher.offsetY = 0;
        EntityRenderDispatcher.offsetZ = 0;

        GL11.glEnable(GL11.GL_LIGHTING);
        Lighting.turnOn();
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240f, 240f);
        GL11.glColor4f(1f, 1f, 1f, 1f);

        for (Entity entity : cachedEntities) {
            try { rm.render(entity, 0f); }
            catch (Exception ignored) {}
        }

        // Restore the offsets to the player's actual position so the normal render pipeline
        // is not broken after we close the GUI or on the next frame
        if (mc.player != null) {
            EntityRenderDispatcher.offsetX = mc.player.x;
            EntityRenderDispatcher.offsetY = mc.player.y;
            EntityRenderDispatcher.offsetZ = mc.player.z;
        }

        Lighting.turnOff();
        GL11.glDisable(GL11.GL_LIGHTING);
    }

    public void cleanup() {
        if (dlOpaque      != -1) { GL11.glDeleteLists(dlOpaque,      1); dlOpaque      = -1; }
        if (dlTranslucent != -1) { GL11.glDeleteLists(dlTranslucent, 1); dlTranslucent = -1; }
        translucentBlocks.clear();
        sortedRotation = sortedSlant = Float.NaN;
        cachedTileEntities = null;
        cachedEntities     = null;
    }
}
