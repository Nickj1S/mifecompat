package dev.mifecompat;

import aztech.modern_industrialization.api.energy.EnergyApi;
import dev.mifecompat.command.MIFECompatCommands;
import dev.mifecompat.compat.FESourceToMIBridge;
import dev.mifecompat.compat.MIToFEBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.StreamSupport;

@Mod(MIFECompat.MOD_ID)
public class MIFECompat {
    public static final String MOD_ID = "mi_fe_compat";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    // Single recursion guard for BOTH bridge directions.
    // Prevents: FE->MI bridge -> Capabilities.EnergyStorage -> MI->FE bridge -> EnergyApi.SIDED -> FE->MI bridge (loop)
    static final ThreadLocal<Boolean> IN_COMPAT = ThreadLocal.withInitial(() -> false);

    // Stats for /mifecompat status
    public static final AtomicLong FE_TO_MI_CALLS   = new AtomicLong();
    public static final AtomicLong FE_TO_MI_BRIDGES = new AtomicLong();
    public static final AtomicLong MI_TO_FE_CALLS   = new AtomicLong();
    public static final AtomicLong MI_TO_FE_BRIDGES = new AtomicLong();

    // Per-block-type logging (each type logged only once)
    static final Set<Block> LOGGED_FE_BRIDGED = ConcurrentHashMap.newKeySet();
    static final Set<Block> LOGGED_MI_BRIDGED = ConcurrentHashMap.newKeySet();

    public MIFECompat(IEventBus modBus, ModContainer container) {
        modBus.addListener(MIFECompat::onRegisterCapabilities);
        NeoForge.EVENT_BUS.addListener(MIFECompatCommands::onRegisterCommands);
        LOGGER.info("[MI-FE-Compat] Mod loaded. Both bridge directions will be registered.");
    }

    private static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        Block[] allBlocks = StreamSupport.stream(BuiltInRegistries.BLOCK.spliterator(), false)
                .toArray(Block[]::new);

        LOGGER.info("[MI-FE-Compat] RegisterCapabilitiesEvent received. Registering for {} blocks.", allBlocks.length);

        // -----------------------------------------------------------------------
        // Bridge 1: NeoForge FE -> MI energy  (FE generators -> MI cables)
        //
        // MI already registers EnergyApi.SIDED for all blocks, wrapping GrandPower.
        // Since our mod loads AFTER MI, our provider runs second.
        // When MI's provider returns null (no GrandPower support), we try NeoForge FE.
        // -----------------------------------------------------------------------
        event.registerBlock(
                EnergyApi.SIDED,
                (level, pos, state, be, direction) -> {
                    if (IN_COMPAT.get()) return null;
                    IN_COMPAT.set(true);
                    try {
                        FE_TO_MI_CALLS.incrementAndGet();
                        var feStorage = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, direction);
                        if (feStorage == null) return null;

                        FE_TO_MI_BRIDGES.incrementAndGet();
                        if (LOGGED_FE_BRIDGED.add(state.getBlock())) {
                            LOGGER.info("[MI-FE-Compat] [FE->MI] Bridge created for '{}' at {} dir={} " +
                                    "(canExtract={}, canReceive={})",
                                    state.getBlock().getDescriptionId(), pos, direction,
                                    feStorage.canExtract(), feStorage.canReceive());
                        }
                        return new FESourceToMIBridge(feStorage);
                    } finally {
                        IN_COMPAT.set(false);
                    }
                },
                allBlocks);

        // -----------------------------------------------------------------------
        // Bridge 2: MI energy -> NeoForge FE  (MI machines -> FE cables)
        //
        // Mekanism Universal Cables and PowerGrid Device Connectors query
        // Capabilities.EnergyStorage.BLOCK on neighboring blocks.
        // MI machines only expose EnergyApi.SIDED, not NeoForge FE.
        // This bridge makes MI machines visible to FE cables.
        // -----------------------------------------------------------------------
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, direction) -> {
                    if (IN_COMPAT.get()) return null;
                    IN_COMPAT.set(true);
                    try {
                        MI_TO_FE_CALLS.incrementAndGet();
                        var miStorage = level.getCapability(EnergyApi.SIDED, pos, state, be, direction);
                        if (miStorage == null) return null;

                        MI_TO_FE_BRIDGES.incrementAndGet();
                        if (LOGGED_MI_BRIDGED.add(state.getBlock())) {
                            LOGGER.info("[MI-FE-Compat] [MI->FE] Bridge created for '{}' at {} dir={} " +
                                    "(canExtract={}, canReceive={})",
                                    state.getBlock().getDescriptionId(), pos, direction,
                                    miStorage.canExtract(), miStorage.canReceive());
                        }
                        return new MIToFEBridge(miStorage);
                    } finally {
                        IN_COMPAT.set(false);
                    }
                },
                allBlocks);

        LOGGER.info("[MI-FE-Compat] Both bridges registered successfully.");
        LOGGER.info("[MI-FE-Compat]   Bridge 1: NeoForge FE blocks -> EnergyApi.SIDED (FE generators -> MI cables)");
        LOGGER.info("[MI-FE-Compat]   Bridge 2: EnergyApi.SIDED blocks -> NeoForge FE (MI machines -> FE cables)");
    }
}
