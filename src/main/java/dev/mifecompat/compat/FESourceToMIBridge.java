package dev.mifecompat.compat;

import aztech.modern_industrialization.api.energy.CableTier;
import aztech.modern_industrialization.api.energy.MIEnergyStorage;
import aztech.modern_industrialization.config.MIServerConfig;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * Wraps a standard NeoForge IEnergyStorage as an MIEnergyStorage.
 * Allows MI cables to connect to FE generators (extract) and FE consumers (receive).
 *
 * The ratio is cached at bridge creation time. Bridges themselves are cached by
 * NeoForge's BlockCapabilityCache, so creation is rare (once per connected block).
 */
public class FESourceToMIBridge implements MIEnergyStorage {

    private final IEnergyStorage fe;
    // Cached once at construction — BlockCapabilityCache ensures bridges are
    // created rarely (only on cache misses), so this is always fresh in practice.
    private final long ratio;
    // Pre-computed to avoid repeating this division in every transfer call
    private final long maxFEfromEU;

    public FESourceToMIBridge(IEnergyStorage fe) {
        this.fe = fe;
        this.ratio = MIServerConfig.INSTANCE.forgeEnergyPerEu.getAsInt();
        this.maxFEfromEU = (long) Integer.MAX_VALUE / Math.max(ratio, 1);
    }

    @Override
    public boolean canConnect(CableTier cableTier) {
        return true;
    }

    @Override
    public boolean canExtract() {
        return fe.canExtract();
    }

    @Override
    public long extract(long maxEU, boolean simulate) {
        if (!fe.canExtract()) return 0;
        long maxFE = Math.min(maxEU, maxFEfromEU) * ratio;
        if (ratio > 1) {
            long sim = fe.extractEnergy((int) maxFE, true);
            maxFE = (sim / ratio) * ratio;
            if (maxFE == 0) return 0;
            if (simulate) return maxFE / ratio;
        }
        return fe.extractEnergy((int) maxFE, simulate) / ratio;
    }

    @Override
    public boolean canReceive() {
        // If this block can extract (it's a source), don't expose it as a receiver to MI.
        // Prevents MI from pushing energy back into source blocks (e.g. docking_connector when docked).
        return fe.canReceive() && !fe.canExtract();
    }

    @Override
    public long receive(long maxEU, boolean simulate) {
        if (!canReceive()) return 0;
        long maxFE = Math.min(maxEU, maxFEfromEU) * ratio;
        if (ratio > 1) {
            long sim = fe.receiveEnergy((int) maxFE, true);
            maxFE = (sim / ratio) * ratio;
            if (maxFE == 0) return 0;
            if (simulate) return maxFE / ratio;
        }
        return fe.receiveEnergy((int) maxFE, simulate) / ratio;
    }

    @Override
    public long getAmount() {
        return ratio == 0 ? 0 : fe.getEnergyStored() / ratio;
    }

    @Override
    public long getCapacity() {
        return ratio == 0 ? 0 : fe.getMaxEnergyStored() / ratio;
    }
}
