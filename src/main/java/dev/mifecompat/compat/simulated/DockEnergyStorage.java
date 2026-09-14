package dev.mifecompat.compat.simulated;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * FE energy buffer for DockingConnectorBlockEntity.
 *
 * Always acts as a storage (canExtract = canReceive = true).
 * When two connectors are docked, both share one buffer owned by the primary
 * (the connector with the lower BlockPos). The secondary delegates all reads
 * and writes to the primary's instance.
 */
public class DockEnergyStorage implements IEnergyStorage {

    private static final int CAPACITY = 50_000;

    private final BlockEntity blockEntity;
    private int energy;

    private BlockPos connectedPos;
    private DockEnergyStorage connectedStorage;
    private boolean isPrimary;

    public DockEnergyStorage(BlockEntity blockEntity) {
        this.blockEntity = blockEntity;
    }

    public void connect(BlockPos otherPos, DockEnergyStorage other) {
        this.connectedPos    = otherPos;
        this.connectedStorage = other;
        this.isPrimary = blockEntity.getBlockPos().compareTo(otherPos) < 0;
        invalidate();
    }

    public void disconnect() {
        this.connectedPos     = null;
        this.connectedStorage = null;
        this.isPrimary        = false;
        invalidate();
    }

    private void invalidate() {
        var level = blockEntity.getLevel();
        if (level != null && !level.isClientSide()) {
            level.invalidateCapabilities(blockEntity.getBlockPos());
        }
    }

    /** Returns the instance that actually holds the energy int. */
    private DockEnergyStorage owner() {
        return (connectedStorage != null && !isPrimary) ? connectedStorage : this;
    }

    // ---- IEnergyStorage ----

    @Override public boolean canExtract() { return true; }
    @Override public boolean canReceive() { return true; }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        var o = owner();
        int accepted = Math.min(CAPACITY - o.energy, maxReceive);
        if (!simulate) {
            o.energy += accepted;
        }
        return accepted;
    }

    @Override
    public int extractEnergy(int maxExtract, boolean simulate) {
        var o = owner();
        int extracted = Math.min(o.energy, maxExtract);
        if (!simulate) {
            o.energy -= extracted;
        }
        return extracted;
    }

    @Override
    public int getEnergyStored()    { return owner().energy; }

    @Override
    public int getMaxEnergyStored() { return CAPACITY; }

    public DockEnergyStorage getConnectedStorage() { return connectedStorage; }
}
