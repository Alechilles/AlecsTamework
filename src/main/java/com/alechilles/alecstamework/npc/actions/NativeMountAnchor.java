package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.Tamework;
import com.hypixel.hytale.server.npc.role.Role;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Resolves the model node shared by native and mounted-glide rides. */
final class NativeMountAnchor {
    private static final Set<String> WARNED_ROLES = ConcurrentHashMap.newKeySet();

    private NativeMountAnchor() {
    }

    static String resolve(ActionTameworkInteract owner, Role role) {
        String nodeName = owner.getRoleStringParam(role, "MountAnchorNodeName");
        if (owner.getRoleNumberParam(role, "MountAnchorX", 0.0) != 0.0
                || owner.getRoleNumberParam(role, "MountAnchorY", 0.0) != 0.0
                || owner.getRoleNumberParam(role, "MountAnchorZ", 0.0) != 0.0) {
            Tamework instance = Tamework.getInstance();
            if (instance != null && instance.getLogger() != null && WARNED_ROLES.add(role.getRoleName())) {
                instance.getLogger().at(Level.WARNING).log(
                        "Tamework role=%s uses numeric MountAnchorX/Y/Z offsets; use MountAnchorNodeName instead. "
                                + "Mounting with the named model node.",
                        role.getRoleName());
            }
        }
        return nodeName == null || nodeName.isBlank() ? "Mount-Attachment" : nodeName;
    }
}
