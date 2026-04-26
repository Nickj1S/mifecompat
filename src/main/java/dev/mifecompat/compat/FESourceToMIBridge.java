package dev.mifecompat.compat;

import aztech.modern_industrialization.api.energy.CableTier;
import aztech.modern_industrialization.api.energy.MIEnergyStorage;
import aztech.modern_industrialization.config.MIServerConfig;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * Wraps a standard NeoForge IEnergyStorage as an MIEnergyStorage.
 * Allows MI cables to connect to FE generators (extract) and FE consumers (receive).
 * The EU/FE conversion ratio is read from MI's own forgeEnergyPerEu config so they stay in sync.
 */
public class FESourceToMIBridge implements MIEnergyStorage {

    private final IEnergyStorage fe;

    public FESourceToMIBridge(IEnergyStorage fe) {
        this.fe = fe;
    }

    @Override
    public boolean canConnect(CableTier cableTier) {
        return true;
    }

    // ---- Extract (FE generator -> MI cable) ----

    @Override
    public boolean canExtract() {
        return fe.canExtract();
    }

    @Override
    public long extract(long maxEU, boolean simulate) {
        if (!fe.canExtract()) return 0;
        long ratio = ratio();
        // Convert EU -> FE, capped at Integer.MAX_VALUE (NeoForge FE uses int)
        long maxFE = Math.min(maxEU, (long) Integer.MAX_VALUE / ratio) * ratio;
        if (ratio > 1) {
            // Round down to a multiple of ratio that the FE storage can actually give
            long sim = fe.extractEnergy((int) maxFE, true);
            maxFE = (sim / ratio) * ratio;
            if (maxFE == 0) return 0;
        }
        return fe.extractEnergy((int) maxFE, simulate) / ratio;
    }

    // ---- Receive (MI cable -> FE consumer) ----

    @Override
    public boolean canReceive() {
        return fe.canReceive();
    }

    @Override
    public long receive(long maxEU, boolean simulate) {
        if (!fe.canReceive()) return 0;
        long ratio = ratio();
        long maxFE = Math.min(maxEU, (long) Integer.MAX_VALUE / ratio) * ratio;
        if (ratio > 1) {
            long sim = fe.receiveEnergy((int) maxFE, true);
            maxFE = (sim / ratio) * ratio;
            if (maxFE == 0) return 0;
        }
        return fe.receiveEnergy((int) maxFE, simulate) / ratio;
    }

    // ---- Storage state ----

    @Override
    public long getAmount() {
        long ratio = ratio();
        return ratio == 0 ? 0 : fe.getEnergyStored() / ratio;
    }

    @Override
    public long getCapacity() {
        long ratio = ratio();
        return ratio == 0 ? 0 : fe.getMaxEnergyStored() / ratio;
    }

    private static long ratio() {
        return MIServerConfig.INSTANCE.forgeEnergyPerEu.getAsInt();
    }
}
