package dev.mifecompat.compat;

import aztech.modern_industrialization.api.energy.MIEnergyStorage;
import aztech.modern_industrialization.config.MIServerConfig;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * Wraps an MIEnergyStorage as a standard NeoForge IEnergyStorage.
 * Allows FE cables (Mekanism Universal Cable, PowerGrid Device Connector, etc.)
 * to connect to MI machines and push/pull energy.
 *
 * Direction: FE cable -> this bridge -> MI machine
 *
 * The EU/FE conversion ratio is taken from MI's own forgeEnergyPerEu config.
 */
public class MIToFEBridge implements IEnergyStorage {

    private final MIEnergyStorage mi;
    private final long ratio;
    // Pre-computed: largest EU value that won't overflow int when multiplied by ratio
    private final long maxEUfromFE;

    public MIToFEBridge(MIEnergyStorage mi) {
        this.mi = mi;
        this.ratio = Math.max(MIServerConfig.INSTANCE.forgeEnergyPerEu.getAsInt(), 1);
        this.maxEUfromFE = (long) Integer.MAX_VALUE / ratio;
    }

    // ---- Receive: FE cable pushes FE into MI machine ----

    @Override
    public boolean canReceive() {
        return mi.canReceive();
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (!mi.canReceive()) return 0;
        long maxEU = maxReceive / ratio;
        if (maxEU == 0) return 0;
        long acceptedEU = mi.receive(maxEU, simulate);
        return (int) Math.min(acceptedEU * ratio, Integer.MAX_VALUE);
    }

    // ---- Extract: FE cable pulls FE from MI machine (e.g. a generator) ----

    @Override
    public boolean canExtract() {
        return mi.canExtract();
    }

    @Override
    public int extractEnergy(int maxExtract, boolean simulate) {
        if (!mi.canExtract()) return 0;
        long maxEU = maxExtract / ratio;
        if (maxEU == 0) return 0;
        long extractedEU = mi.extract(maxEU, simulate);
        return (int) Math.min(extractedEU * ratio, Integer.MAX_VALUE);
    }

    // ---- Storage state ----

    @Override
    public int getEnergyStored() {
        return (int) Math.min(Math.min(mi.getAmount(), maxEUfromFE) * ratio, Integer.MAX_VALUE);
    }

    @Override
    public int getMaxEnergyStored() {
        return (int) Math.min(Math.min(mi.getCapacity(), maxEUfromFE) * ratio, Integer.MAX_VALUE);
    }
}
