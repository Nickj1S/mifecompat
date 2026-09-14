package dev.mifecompat.compat.simulated;

import net.minecraft.core.BlockPos;

public interface DockingConnectorBEAccess {
    DockEnergyStorage mi_fe_getEnergyStorage();
    BlockPos getBlockPos();
}
