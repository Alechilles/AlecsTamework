package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.mountedflight.MountedFlightHudViewModel;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Compact flight telemetry and native-aligned control artwork shown during mounted flight. */
public final class TameworkMountedFlightHud extends CustomUIHud {
    public static final String HUD_KEY = "alecstamework:mounted_flight";
    public static final String UI_PATH = "TameworkMountedFlightHud.ui";
    public static final String CONTROLS_UI_PATH = "Hud/TameworkMountedFlightControls.ui";
    // Layer 1 is verified safe on 0.5.6; higher custom layers can crash the client.
    private static final int HUD_Z_ORDER = 1;

    private MountedFlightHudViewModel model;

    public TameworkMountedFlightHud(@Nonnull PlayerRef playerRef,
                                   @Nonnull MountedFlightHudViewModel model) {
        super(playerRef, HUD_KEY, HUD_Z_ORDER);
        this.model = model;
    }

    public void refresh(@Nonnull MountedFlightHudViewModel updatedModel) {
        this.model = updatedModel;
        UICommandBuilder commandBuilder = new UICommandBuilder();
        MountedFlightHudBinder.bind(commandBuilder, updatedModel);
        update(false, commandBuilder);
    }

    public static void removeFrom(@Nullable Player player) {
        if (player == null || player.getPlayerRef() == null) {
            return;
        }
        if (player.getHudManager() != null) {
            PlayerRef playerRef = player.getPlayerRef();
            player.getHudManager().removeCustomHud(playerRef, TameworkMountedFlightHud.HUD_KEY);
        }
    }

    @Override
    protected void build(@Nonnull UICommandBuilder commandBuilder) {
        commandBuilder.append(UI_PATH);
        commandBuilder.append(CONTROLS_UI_PATH);
        MountedFlightHudBinder.bind(commandBuilder, model);
    }
}
