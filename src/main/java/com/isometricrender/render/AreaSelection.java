package com.isometricrender.render;

import net.minecraft.util.math.BlockPos;

public class AreaSelection {

    private BlockPos pos1, pos2;

    public AreaSelection() {}

    public AreaSelection(BlockPos pos1, BlockPos pos2) {
        this.pos1 = pos1;
        this.pos2 = pos2;
    }

    public void setPos1(BlockPos pos) { this.pos1 = pos; }
    public void setPos2(BlockPos pos) { this.pos2 = pos; }

    public boolean isComplete() { return pos1 != null && pos2 != null; }

    public BlockPos getMinPos() {
        return new BlockPos(
            Math.min(pos1.x, pos2.x),
            Math.min(pos1.y, pos2.y),
            Math.min(pos1.z, pos2.z));
    }

    public BlockPos getMaxPos() {
        return new BlockPos(
            Math.max(pos1.x, pos2.x),
            Math.max(pos1.y, pos2.y),
            Math.max(pos1.z, pos2.z));
    }

    public int getSizeX() { return Math.abs(pos2.x - pos1.x) + 1; }
    public int getSizeY() { return Math.abs(pos2.y - pos1.y) + 1; }
    public int getSizeZ() { return Math.abs(pos2.z - pos1.z) + 1; }
}
