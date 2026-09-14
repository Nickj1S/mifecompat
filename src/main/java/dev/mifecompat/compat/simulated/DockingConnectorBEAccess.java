package dev.mifecompat.compat.simulated;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public interface DockingConnectorBEAccess {
    DockEnergyStorage mi_fe_getEnergyStorage();
    BlockPos mi_fe_getOtherConnectorPosition();
    Level getLevel();
    BlockPos getBlockPos();
}
