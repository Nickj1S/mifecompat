package dev.mifecompat.compat;

import aztech.modern_industrialization.api.energy.CableTier;
import aztech.modern_industrialization.api.energy.MIEnergyStorage;
import dev.technici4n.grandpower.api.ILongEnergyStorage;

/**
 * Wraps a GrandPower ILongEnergyStorage directly as MIEnergyStorage.
 * No unit conversion — both APIs use EU (long).
 * <p>
 * Used when a block exposes ILongEnergyStorage with canExtract=true
 * but its IEnergyStorage (FE) reports canExtract=false (e.g. CC&A accumulator,
 * simulated:docking_connector). This lets MI cables extract from them.
 */
public class GPToMIBridge implements MIEnergyStorage {

    private final ILongEnergyStorage gp;

    public GPToMIBridge(ILongEnergyStorage gp) {
        this.gp = gp;
    }

    @Override
    public boolean canConnect(CableTier cableTier) {
        return true;
    }

    @Override
    public boolean canExtract() {
        return gp.canExtract();
    }

    @Override
    public long extract(long maxEU, boolean simulate) {
        return gp.extract(maxEU, simulate);
    }

    @Override
    public boolean canReceive() {
        return gp.canReceive() && !gp.canExtract();
    }

    @Override
    public long receive(long maxEU, boolean simulate) {
        return gp.receive(maxEU, simulate);
    }

    @Override
    public long getAmount() {
        return gp.getAmount();
    }

    @Override
    public long getCapacity() {
        return gp.getCapacity();
    }
}
