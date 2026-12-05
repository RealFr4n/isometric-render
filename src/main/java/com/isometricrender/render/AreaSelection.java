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

    private void requireComplete() {
        if (!isComplete()) {
            throw new IllegalStateException("AreaSelection requires both pos1 and pos2 to be set");
        }
    }

    public BlockPos getMinPos() {
        requireComplete();
        return new BlockPos(
            Math.min(pos1.x, pos2.x),
            Math.min(pos1.y, pos2.y),
            Math.min(pos1.z, pos2.z));
    }

    public BlockPos getMaxPos() {
        requireComplete();
        return new BlockPos(
            Math.max(pos1.x, pos2.x),
            Math.max(pos1.y, pos2.y),
            Math.max(pos1.z, pos2.z));
    }

    public int getSizeX() {
        requireComplete();
        return (int) Math.min(Integer.MAX_VALUE, Math.abs((long) pos2.x - (long) pos1.x) + 1L);
    }

    public int getSizeY() {
        requireComplete();
        return (int) Math.min(Integer.MAX_VALUE, Math.abs((long) pos2.y - (long) pos1.y) + 1L);
    }

    public int getSizeZ() {
        requireComplete();
        return (int) Math.min(Integer.MAX_VALUE, Math.abs((long) pos2.z - (long) pos1.z) + 1L);
    }

    public long getVolume() {
        requireComplete();
        long sx = Math.abs((long) pos2.x - (long) pos1.x) + 1L;
        long sy = Math.abs((long) pos2.y - (long) pos1.y) + 1L;
        long sz = Math.abs((long) pos2.z - (long) pos1.z) + 1L;
        if (sx > Long.MAX_VALUE / sy) return Long.MAX_VALUE;
        long xy = sx * sy;
        if (xy > Long.MAX_VALUE / sz) return Long.MAX_VALUE;
        return xy * sz;
    }

    public boolean sameBounds(AreaSelection other) {
        if (other == null || !isComplete() || !other.isComplete()) return false;
        BlockPos aMin = getMinPos(), aMax = getMaxPos();
        BlockPos bMin = other.getMinPos(), bMax = other.getMaxPos();
        return aMin.x == bMin.x && aMin.y == bMin.y && aMin.z == bMin.z
            && aMax.x == bMax.x && aMax.y == bMax.y && aMax.z == bMax.z;
    }
}
