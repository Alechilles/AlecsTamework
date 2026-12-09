package com.alechilles.alecstamework.mountedflight;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Defines when a source NPC remains under the authority of its mount lifecycle. */
final class MountedFlightSourceRecoveryPolicy {
    private MountedFlightSourceRecoveryPolicy() {
    }

    static boolean isLifecycleOwned(
            @Nullable MountedFlightMountSessionComponent session,
            @Nonnull MountedFlightSourceComponent source,
            @Nonnull String sourceUuid
    ) {
        return session != null
                && sourceUuid.equals(session.getSourceNpcUuid())
                && MountedFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())
                && MountedFlightRuntimeEpoch.isCurrent(session.getRuntimeEpoch());
    }
}
