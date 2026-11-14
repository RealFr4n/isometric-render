package com.isometricrender.render;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import net.minecraft.world.biome.Biome;

// The world with everything outside the selection turned to air, so faces on the selection's edges are drawn.
class SelectionBlockAccess implements WorldView {

    private final WorldView world;
    private final BlockPos min, max;

    SelectionBlockAccess(WorldView world, AreaSelection selection) {
        this.world = world;
        this.min   = selection.getMinPos();
        this.max   = selection.getMaxPos();
    }

    private boolean inside(int x, int y, int z) {
        return x >= min.x && x <= max.x
            && y >= min.y && y <= max.y
            && z >= min.z && z <= max.z;
    }

    @Override public Block getBlock(int x, int y, int z)                { return inside(x, y, z) ? world.getBlock(x, y, z) : Blocks.AIR; }
    @Override public BlockEntity getBlockEntity(int x, int y, int z)    { return inside(x, y, z) ? world.getBlockEntity(x, y, z) : null; }
    @Override public int getLightColor(int x, int y, int z, int light)  { return inside(x, y, z) ? world.getLightColor(x, y, z, light) : 0xF000F0; }
    @Override public int getBlockMetadata(int x, int y, int z)          { return inside(x, y, z) ? world.getBlockMetadata(x, y, z) : 0; }
    @Override public boolean isAir(int x, int y, int z)                 { return !inside(x, y, z) || world.isAir(x, y, z); }
    @Override public Biome getBiome(int x, int z)                       { return world.getBiome(x, z); }
    @Override public int getHeight()                                    { return world.getHeight(); }
    @Override public boolean isEmpty()                                  { return world.isEmpty(); }
    @Override public int getDirectSignal(int x, int y, int z, int side) { return inside(x, y, z) ? world.getDirectSignal(x, y, z, side) : 0; }
}
