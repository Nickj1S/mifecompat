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

    public MIToFEBridge(MIEnergyStorage mi) {
        this.mi = mi;
    }

    // ---- Receive: FE cable pushes FE into MI machine ----

    @Override
    public boolean canReceive() {
        return mi.canReceive();
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        if (!mi.canReceive()) return 0;
        long ratio = ratio();
        // Convert FE -> EU (divide), then back to FE (multiply) for the returned amount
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
        long ratio = ratio();
        long maxEU = maxExtract / ratio;
        if (maxEU == 0) return 0;
        long extractedEU = mi.extract(maxEU, simulate);
        return (int) Math.min(extractedEU * ratio, Integer.MAX_VALUE);
    }

    // ---- Storage state ----

    @Override
    public int getEnergyStored() {
        long ratio = ratio();
        return (int) Math.min(mi.getAmount() * ratio, Integer.MAX_VALUE);
    }

    @Override
    public int getMaxEnergyStored() {
        long ratio = ratio();
        return (int) Math.min(mi.getCapacity() * ratio, Integer.MAX_VALUE);
    }

    private static long ratio() {
        return MIServerConfig.INSTANCE.forgeEnergyPerEu.getAsInt();
    }
}
