package dev.mifecompat;

import aztech.modern_industrialization.api.energy.EnergyApi;
import dev.mifecompat.command.MIFECompatCommands;
import dev.mifecompat.compat.FESourceToMIBridge;
import dev.mifecompat.compat.GPToMIBridge;
import dev.mifecompat.compat.MIToFEBridge;
import dev.technici4n.grandpower.api.ILongEnergyStorage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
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

    private static final String MODERN_INDUSTRIALIZATION = "modern_industrialization";

    // Single recursion guard for BOTH bridge directions.
    // Prevents: FE->MI bridge -> Capabilities.EnergyStorage -> MI->FE bridge -> EnergyApi.SIDED -> FE->MI bridge (loop)
    static final ThreadLocal<Boolean> IN_COMPAT = ThreadLocal.withInitial(() -> false);

    // Stats for /mifecompat status — only bridge counters; CALLS removed (AtomicLong CAS on every provider hit was hot)
    public static final AtomicLong FE_TO_MI_BRIDGES = new AtomicLong();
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

        // Bridge 2 only ever needs to answer for MI's own blocks (see its own doc below), so it's
        // registered against this narrower namespace-filtered list instead of allBlocks — every
        // Capabilities.EnergyStorage.BLOCK probe against a non-MI block (the overwhelming majority
        // in a big pack) then skips this mod's provider entirely instead of paying for a nested
        // EnergyApi.SIDED lookup + ThreadLocal guard that could only ever return null anyway.
        Block[] miBlocks = StreamSupport.stream(BuiltInRegistries.BLOCK.spliterator(), false)
                .filter(b -> MODERN_INDUSTRIALIZATION.equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace()))
                .toArray(Block[]::new);

        LOGGER.info("[MI-FE-Compat] RegisterCapabilitiesEvent received. Bridge 1: {} blocks. Bridge 2: {} MI blocks.",
                allBlocks.length, miBlocks.length);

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
                        // FE first — preferred path: FESourceToMIBridge applies the correct EU/FE
                        // conversion ratio. GP is only used as fallback for blocks that expose
                        // canExtract=true via GP but canExtract=false (or absent) via FE,
                        // e.g. CC&A accumulator.
                        var feStorage = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, direction);

                        if (feStorage != null && feStorage.canExtract()) {
                            FE_TO_MI_BRIDGES.incrementAndGet();
                            if (LOGGED_FE_BRIDGED.add(state.getBlock())) {
                                LOGGER.info("[MI-FE-Compat] [FE->MI] Bridge created for '{}' at {} dir={} " +
                                        "(canExtract={}, canReceive={})",
                                        state.getBlock().getDescriptionId(), pos, direction,
                                        feStorage.canExtract(), feStorage.canReceive());
                            }
                            return new FESourceToMIBridge(feStorage);
                        }

                        // GP fallback: for blocks like CC&A accumulator (FE.canExtract=false,
                        // GP.canExtract=true). No unit conversion needed — GP uses EU natively.
                        var gpStorage = level.getCapability(ILongEnergyStorage.BLOCK, pos, state, be, direction);
                        if (gpStorage != null && gpStorage.canExtract()) {
                            FE_TO_MI_BRIDGES.incrementAndGet();
                            if (LOGGED_FE_BRIDGED.add(state.getBlock())) {
                                LOGGER.info("[MI-FE-Compat] [GP->MI] Bridge created for '{}' at {} dir={} " +
                                        "(canExtract={}, canReceive={})",
                                        state.getBlock().getDescriptionId(), pos, direction,
                                        gpStorage.canExtract(), gpStorage.canReceive());
                            }
                            return new GPToMIBridge(gpStorage);
                        }

                        // FE block that can only receive (consumer): still bridge it so MI can
                        // push EU into it.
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
        //
        // Registered against miBlocks (not allBlocks, unlike Bridge 1): the only blocks that can
        // ever have EnergyApi.SIDED to relay here are MI's own, so there's no reason to make every
        // FE-capability probe against a non-MI block pay for this provider at all.
        // -----------------------------------------------------------------------
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, direction) -> {
                    // EnergyApi.SIDED is a BlockCapability.createSided() capability — it requires a
                    // real Direction, unlike Capabilities.EnergyStorage.BLOCK (whose direction param
                    // this lambda receives, and which can itself be null for a generic query).
                    if (direction == null) return null;
                    if (IN_COMPAT.get()) return null;
                    IN_COMPAT.set(true);
                    try {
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
                miBlocks);

        LOGGER.info("[MI-FE-Compat] Both bridges registered successfully.");
        LOGGER.info("[MI-FE-Compat]   Bridge 1: NeoForge FE blocks -> EnergyApi.SIDED (FE generators -> MI cables)");
        LOGGER.info("[MI-FE-Compat]   Bridge 2: EnergyApi.SIDED blocks -> NeoForge FE (MI machines -> FE cables)");

        registerDockingConnector(event);
    }

    // -----------------------------------------------------------------------
    // Simulated docking_connector: register Capabilities.EnergyStorage.BLOCK
    // for the block entity so our Bridge 1 can pick up the DockEnergyStorage
    // injected by DockingConnectorMixin.
    //
    // Skipped if aeroadditionbridge is present (it already registers this).
    // -----------------------------------------------------------------------
    private static void registerDockingConnector(RegisterCapabilitiesEvent event) {
        boolean aeroPresent = ModList.get().isLoaded("aeroadditionbridge");
        boolean simulatedPresent = ModList.get().isLoaded("simulated");

        if (!simulatedPresent || aeroPresent) return;

        var beType = BuiltInRegistries.BLOCK_ENTITY_TYPE.get(
                ResourceLocation.fromNamespaceAndPath("simulated", "docking_connector"));
        if (beType == null) {
            LOGGER.warn("[MI-FE-Compat] simulated:docking_connector block entity type not found — skipping.");
            return;
        }

        // FE capability for FE devices
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                beType,
                (be, direction) -> {
                    if (!(be instanceof dev.mifecompat.compat.simulated.DockingConnectorBEAccess access)) {
                        // registerBlockEntity only invokes this for a real instance of beType, so be
                        // is never null here.
                        LOGGER.warn("[MI-FE-Compat] docking_connector BE not DockingConnectorBEAccess: {}", be.getClass().getName());
                        return null;
                    }
                    var s = access.mi_fe_getEnergyStorage();
                    if (s == null) LOGGER.warn("[MI-FE-Compat] mi_fe_getEnergyStorage() null at {}", be.getBlockPos());
                    return s;
                });

        // Direct MI energy capability — bypasses Bridge1/2 chain entirely
        // so MI cables always see canExtract=true regardless of what Bridge1 picks up
        event.registerBlockEntity(
                EnergyApi.SIDED,
                beType,
                (be, direction) -> {
                    if (!(be instanceof dev.mifecompat.compat.simulated.DockingConnectorBEAccess access)) return null;
                    var storage = access.mi_fe_getEnergyStorage();
                    if (storage == null) return null;
                    return new FESourceToMIBridge(storage) {
                        @Override public boolean canExtract() { return true; }
                        @Override public boolean canReceive() { return true; }
                    };
                });

        LOGGER.info("[MI-FE-Compat] Registered FE + MI capabilities for simulated:docking_connector.");
    }
}
