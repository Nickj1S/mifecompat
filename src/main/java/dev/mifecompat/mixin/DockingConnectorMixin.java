package dev.mifecompat.mixin;

import dev.mifecompat.compat.simulated.DockEnergyStorage;
import dev.mifecompat.compat.simulated.DockingConnectorBEAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Injects DockEnergyStorage relay into DockingConnectorBlockEntity (Simulated mod).
 *
 * getLevel() and getBlockPos() are NOT shadowed — they come from BlockEntity (superclass of
 * SmartBlockEntity which DockingConnectorBlockEntity extends). Shadowing inherited methods
 * fails without a refmap. Instead, they are declared in DockingConnectorBEAccess and
 * resolved at runtime through the target class's inheritance chain.
 *
 * Injection points verified against simulated-neoforge-1.21.1-1.2.1:
 *   <init>  RETURN              — create DockEnergyStorage
 *   setDock INVOKE Tank.connect — link pair when docked
 *   unDock  INVOKE Tank.disconnect — unlink when undocked
 */
@Pseudo
@Mixin(targets = "dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity", remap = false)
public abstract class DockingConnectorMixin implements DockingConnectorBEAccess {

    @Shadow public BlockPos otherConnectorPosition;

    @Unique private DockEnergyStorage mi_fe_energyStorage;

    @Unique
    private static Boolean AERO_BRIDGE_PRESENT = null;

    @Unique
    private static boolean isAeroBridgePresent() {
        if (AERO_BRIDGE_PRESENT == null) {
            AERO_BRIDGE_PRESENT = ModList.get().isLoaded("aeroadditionbridge");
        }
        return AERO_BRIDGE_PRESENT;
    }

    // ---- DockingConnectorBEAccess ----

    @Override
    public DockEnergyStorage mi_fe_getEnergyStorage() {
        return mi_fe_energyStorage;
    }

    @Override
    public BlockPos mi_fe_getOtherConnectorPosition() {
        return otherConnectorPosition;
    }

    // ---- Injections ----

    @Inject(method = "<init>", at = @At("RETURN"))
    private void mi_fe_onInit(BlockEntityType<?> type, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (isAeroBridgePresent()) return;
        this.mi_fe_energyStorage = new DockEnergyStorage((BlockEntity) (Object) this);
    }

    @Inject(
        method = "setDock",
        at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/content/blocks/docking_connector/DockingConnectorTank;connect(Lnet/minecraft/core/BlockPos;Ldev/simulated_team/simulated/content/blocks/docking_connector/DockingConnectorTank;)V"),
        remap = false
    )
    private void mi_fe_onSetDock(
            Object otherConnector, boolean locked,
            Object quaternion1, Object translation, Object quaternion2,
            CallbackInfo ci) {
        if (isAeroBridgePresent()) return;
        if (mi_fe_energyStorage == null) return;
        // Use the direct parameter to avoid level.getBlockEntity() which breaks for
        // Sable SubLevel connectors (coordinate spaces differ from the main world).
        if (!(otherConnector instanceof DockingConnectorBEAccess otherAccess)) return;
        DockEnergyStorage otherStorage = otherAccess.mi_fe_getEnergyStorage();
        if (otherStorage == null) return;
        // setDock is called only on one connector — connect both sides symmetrically
        BlockPos myPos = getBlockPos();
        BlockPos otherPos = otherAccess.getBlockPos();
        this.mi_fe_energyStorage.connect(otherPos, otherStorage);
        otherStorage.connect(myPos, this.mi_fe_energyStorage);
    }

    @Inject(
        method = "unDock",
        at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/content/blocks/docking_connector/DockingConnectorTank;disconnect()V"),
        remap = false
    )
    private void mi_fe_onUnDock(CallbackInfo ci) {
        if (isAeroBridgePresent()) return;
        if (mi_fe_energyStorage == null) return;
        // Disconnect the other side too — unDock is called only on one connector
        DockEnergyStorage other = mi_fe_energyStorage.getConnectedStorage();
        mi_fe_energyStorage.disconnect();
        if (other != null) other.disconnect();
    }
}
