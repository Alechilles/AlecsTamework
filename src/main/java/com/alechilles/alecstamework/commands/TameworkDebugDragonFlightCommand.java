package com.alechilles.alecstamework.commands;

import com.alechilles.alecstamework.mountedflight.MountedFlightActivator;
import com.alechilles.alecstamework.mountedflight.MountedFlightMountLifecycleService;
import com.alechilles.alecstamework.debug.PlayerInputDebugProbe;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nonnull;

/**
 * Ends or reports the caller's flight and toggles the input probe, for runtime testing.
 */
public final class TameworkDebugDragonFlightCommand extends AbstractPlayerCommand {
    private static final MountedFlightActivator ACTIVATOR = new MountedFlightActivator();
    private static final MountedFlightMountLifecycleService MOUNT_LIFECYCLE =
            new MountedFlightMountLifecycleService();

    public TameworkDebugDragonFlightCommand() {
        super("dragon-flight", "server.tamework.commands.debugDragonFlight.description");
        setAllowsExtraArguments(true);
    }

    @Override
    protected void execute(@Nonnull CommandContext commandContext,
                           @Nonnull Store<EntityStore> store,
                           @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef,
                           @Nonnull World world) {
        UUID playerUuid = playerRef.getUuid();
        if (playerUuid == null) {
            commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.player.uuid.is.not.available"));
            return;
        }
        String[] args = getArgs(commandContext.getInputString());
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if ("inputprobe".equals(action) || "inputlog".equals(action)) {
            String probeAction = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "toggle";
            sendInputProbeResult(commandContext, playerUuid, probeAction);
            return;
        }
        if ("status".equals(action)) {
            sendStatus(commandContext, store, ref, playerUuid);
            return;
        }
        if (isOff(action)) {
            String message = MOUNT_LIFECYCLE.hasMountSession(store, ref)
                    ? MOUNT_LIFECYCLE.end(store, ref, playerUuid,
                            MountedFlightMountLifecycleService.EndReason.COMMAND).message()
                    : ACTIVATOR.disable(store, ref, playerUuid).message();
            commandContext.sender().sendMessage(localizedResult(message));
            return;
        }
        commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.usage.tw.debugdragonflight.on.configid.off.toggle"));
    }

    private static void sendStatus(@Nonnull CommandContext commandContext,
                                   @Nonnull Store<EntityStore> store,
                                   @Nonnull Ref<EntityStore> ref,
                                   @Nonnull UUID playerUuid) {
        MountedFlightActivator.Status status = ACTIVATOR.status(store, ref);
        long inputAge = status.lastInputAtMs() == 0L ? -1L : System.currentTimeMillis() - status.lastInputAtMs();
        commandContext.sender().sendMessage(Message.join(Message.translation("server.tamework.commands.debugDragonFlight.statusHeading"), Message.raw(String.format(
                " active=%s config=%s mode=%s velocity=%.2f/%.2f/%.2f inputAgeMs=%s inputLog=%s",
                status.active(),
                status.configId().isBlank() ? "<default>" : status.configId(),
                status.mode(),
                status.velocityX(),
                status.velocityY(),
                status.velocityZ(),
                inputAge < 0L ? "<none>" : Long.toString(inputAge),
                PlayerInputDebugProbe.isEnabled(playerUuid)
        ))));
    }

    private static void sendInputProbeResult(@Nonnull CommandContext commandContext,
                                             @Nonnull UUID playerUuid,
                                             @Nonnull String action) {
        if ("status".equals(action)) {
            commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.input.probe.active").param("0", String.valueOf(PlayerInputDebugProbe.isEnabled(playerUuid))));
            return;
        }
        if (isOff(action)) {
            PlayerInputDebugProbe.disable(playerUuid);
            commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.input.probe.disabled"));
            return;
        }
        if ("toggle".equals(action) && PlayerInputDebugProbe.isEnabled(playerUuid)) {
            PlayerInputDebugProbe.disable(playerUuid);
            commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.input.probe.disabled"));
            return;
        }
        if ("toggle".equals(action) || "on".equals(action) || "enable".equals(action) || "start".equals(action)) {
            PlayerInputDebugProbe.enable(playerUuid);
            commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.input.probe.enabled"));
            return;
        }
        commandContext.sender().sendMessage(Message.translation("server.tamework.commands.debugDragonFlight.usage.tw.debugdragonflight.inputprobe.on.off.toggle"));
    }

    /** Translates the result text of ending a flight without changing its diagnostic contract. */
    private static Message localizedResult(String text) {
        String key = switch (text) {
            case "Mounted-flight mount cleanup already in progress." -> "tamework.commands.debugDragonFlight.result.mounted.flight.mount.cleanup.already.in.progress";
            case "Mounted flight disabled." -> "tamework.commands.debugDragonFlight.result.mounted.flight.disabled";
            default -> "tamework.commands.debugDragonFlight.result.unavailable";
        };
        return Message.translation("server." + key);
    }

    private static boolean isOff(@Nonnull String value) {
        return "off".equals(value) || "disable".equals(value) || "stop".equals(value)
                || "reset".equals(value) || "restore".equals(value);
    }

    @Nonnull
    static String[] getArgs(String input) {
        return TameworkCommandInput.argumentsAfter(input, "dragon-flight");
    }
}
