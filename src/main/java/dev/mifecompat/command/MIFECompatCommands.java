package dev.mifecompat.command;

import aztech.modern_industrialization.api.energy.EnergyApi;
import aztech.modern_industrialization.config.MIServerConfig;
import com.mojang.brigadier.context.CommandContext;
import dev.mifecompat.MIFECompat;
import dev.technici4n.grandpower.api.ILongEnergyStorage;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public class MIFECompatCommands {

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("mifecompat")
                        .requires(src -> src.hasPermission(0))
                        .then(Commands.literal("status").executes(MIFECompatCommands::status))
                        .then(Commands.literal("check").executes(MIFECompatCommands::checkAround))
                        .then(Commands.literal("scan").executes(MIFECompatCommands::scanArea))
        );
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        var src = ctx.getSource();
        int ratio = MIServerConfig.INSTANCE.forgeEnergyPerEu.getAsInt();

        send(src, "=== MI-FE-Compat Status (1 EU = " + ratio + " FE) ===");

        // Bridge 1: FE -> MI
        long bridges1 = MIFECompat.FE_TO_MI_BRIDGES.get();
        send(src, "[Bridge 1] NeoForge FE -> MI energy (FE generators -> MI cables)");
        send(src, "  Bridges created: " + bridges1);
        if (bridges1 == 0)
            send(src, "  [!] No FE blocks bridged yet. Place an FE generator next to an MI cable.");
        else
            send(src, "  [OK] Working. MI cables receive energy from FE generators.");

        send(src, "");

        // Bridge 2: MI -> FE
        long bridges2 = MIFECompat.MI_TO_FE_BRIDGES.get();
        send(src, "[Bridge 2] MI energy -> NeoForge FE (MI machines <- FE cables)");
        send(src, "  Bridges created: " + bridges2);
        if (bridges2 == 0)
            send(src, "  [!] No MI blocks bridged yet. Connect an FE cable (Mekanism/PowerGrid) to an MI machine.");
        else
            send(src, "  [OK] Working. FE cables can push/pull from MI machines.");

        return 1;
    }

    /** Check all 6 adjacent blocks — shows all 4 energy capability types. */
    private static int checkAround(CommandContext<CommandSourceStack> ctx) {
        var src = ctx.getSource();
        var level = src.getLevel();
        var origin = BlockPos.containing(src.getPosition());

        send(src, "=== Energy capabilities on 6 adjacent blocks ===");
        send(src, "  [FE]=NeoForge IEnergyStorage  [GP]=GrandPower  [MI]=MI EnergyApi.SIDED");

        boolean anyFound = false;
        for (Direction dir : Direction.values()) {
            BlockPos pos = origin.relative(dir);
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            var be = level.getBlockEntity(pos);

            var feStorage = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, dir.getOpposite());
            var gpStorage = level.getCapability(ILongEnergyStorage.BLOCK, pos, state, be, dir.getOpposite());
            var miStorage = level.getCapability(EnergyApi.SIDED, pos, state, be, dir.getOpposite());

            String label = state.getBlock().getDescriptionId();
            String caps = (feStorage != null ? " [FE ext=" + feStorage.canExtract() + " recv=" + feStorage.canReceive() + "]" : " [no FE]")
                        + (gpStorage != null ? " [GP ext=" + gpStorage.canExtract() + " recv=" + gpStorage.canReceive() + "]" : " [no GP]")
                        + (miStorage != null ? " [MI ext=" + miStorage.canExtract() + " recv=" + miStorage.canReceive() + "]" : " [no MI]");

            send(src, "  " + dir.getName() + ": " + label);
            send(src, "    " + caps);
            anyFound = true;
        }

        if (!anyFound)
            send(src, "  No non-air blocks adjacent to you.");
        return 1;
    }

    /** Scan 5-block radius — find all energy-capable blocks. */
    private static int scanArea(CommandContext<CommandSourceStack> ctx) {
        var src = ctx.getSource();
        var level = src.getLevel();
        var origin = BlockPos.containing(src.getPosition());
        int radius = 5;

        send(src, "=== Scanning " + radius + "-block radius ===");

        java.util.Set<String> seen = new java.util.HashSet<>();
        int count = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    pos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    var state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    var be = level.getBlockEntity(pos);

                    boolean hasFE = false, hasGP = false, hasMI = false;
                    for (Direction dir : Direction.values()) {
                        if (!hasFE && level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, dir) != null) hasFE = true;
                        if (!hasGP && level.getCapability(ILongEnergyStorage.BLOCK, pos, state, be, dir) != null) hasGP = true;
                        if (!hasMI && level.getCapability(EnergyApi.SIDED, pos, state, be, dir) != null) hasMI = true;
                    }

                    if (!hasFE && !hasGP && !hasMI) continue;

                    String key = state.getBlock().getDescriptionId() + hasFE + hasGP + hasMI;
                    if (!seen.add(key)) continue; // skip duplicate block types

                    count++;
                    String line = pos + " " + state.getBlock().getDescriptionId()
                            + (hasFE ? " [FE]" : "") + (hasGP ? " [GP]" : "") + (hasMI ? " [MI]" : "");
                    send(src, "  " + line);
                }
            }
        }

        if (count == 0) {
            send(src, "  No energy-capable blocks found within " + radius + " blocks.");
            send(src, "  [FE] = NeoForge FE    [GP] = GrandPower    [MI] = MI energy");
        } else {
            send(src, "Found " + count + " unique energy block type(s).");
            send(src, "  For FE cables->MI: MI blocks need [FE] label (provided by our Bridge 2).");
            send(src, "  For MI cables->FE: FE blocks need [MI] label (Bridge 1 or MI native).");
        }
        return 1;
    }

    private static void send(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }
}
