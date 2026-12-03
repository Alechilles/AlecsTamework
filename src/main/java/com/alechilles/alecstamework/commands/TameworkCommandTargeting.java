package com.alechilles.alecstamework.commands;

import com.alechilles.alecstamework.math.TameworkRotationUtil;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.math.vector.Rotation3f;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Tamework command targeting. */
final class TameworkCommandTargeting {
    private static final double MAX_DISTANCE = 6.0;
    private static final double MIN_DOT = 0.7; // ~45 degrees

    private TameworkCommandTargeting() {
    }

    // Finds the closest NPC in the player's view cone within MAX_DISTANCE.
    static Candidate findTargetNpc(Store<EntityStore> store, Ref<EntityStore> playerRef) {
        if (store == null || playerRef == null || !playerRef.isValid()) {
            return null;
        }
        TransformComponent transform = store.getComponent(playerRef, TransformComponent.getComponentType());
        if (transform == null) {
            return null;
        }

        Vector3d playerPos = new Vector3d(transform.getPosition());
        Rotation3f rotation = TameworkRotationUtil.copyOrDefault(transform.getRotation());
        HeadRotation headRotation = store.getComponent(playerRef, HeadRotation.getComponentType());
        Rotation3f headRot = headRotation != null ? headRotation.getRotation() : rotation;

        // Forward vector uses head rotation so targeting matches the camera.
        Vector3d forwardDir = TameworkRotationUtil.directionFrom(headRot).normalize();

        BestCandidate best = new BestCandidate();

        // Scan NPCs and score by view alignment and distance.
        store.forEachChunk(Query.any(), (ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commandBuffer) -> {
            int size = chunk.size();
            for (int i = 0; i < size; i++) {
                NPCComponent npc = chunk.getComponent(i, NPCComponent.getComponentType());
                if (npc == null) {
                    continue;
                }
                TransformComponent npcTransform = chunk.getComponent(i, TransformComponent.getComponentType());
                if (npcTransform == null) {
                    continue;
                }
                Vector3d npcPos = npcTransform.getPosition();
                Vector3d toNpc = new Vector3d(npcPos).sub(playerPos);
                double dist = toNpc.length();
                if (dist <= 0.1 || dist > MAX_DISTANCE) {
                    continue;
                }
                Vector3d dir = new Vector3d(toNpc).normalize();
                double dot = forwardDir.dot(dir);
                if (dot < MIN_DOT) {
                    continue;
                }
                // Favor NPCs that are both close and centered in view.
                double score = dot / dist;
                if (score > best.score) {
                    best.score = score;
                    best.ref = chunk.getReferenceTo(i);
                    UUIDComponent uuid = chunk.getComponent(i, UUIDComponent.getComponentType());
                    best.npcUuid = uuid == null ? null : uuid.getUuid();
                }
            }
        });

        if (best.ref == null || best.npcUuid == null) {
            return null;
        }
        return new Candidate(best.ref, best.npcUuid);
    }

    // Finds all NPCs within radius blocks around the player.
    static List<Candidate> findNearbyNpcs(Store<EntityStore> store,
                                          Ref<EntityStore> playerRef,
                                          double radius) {
        List<Candidate> results = new ArrayList<>();
        if (store == null || playerRef == null || !playerRef.isValid()) {
            return results;
        }
        if (!Double.isFinite(radius) || radius <= 0.0) {
            return results;
        }
        TransformComponent transform = store.getComponent(playerRef, TransformComponent.getComponentType());
        if (transform == null) {
            return results;
        }

        Vector3d playerPos = new Vector3d(transform.getPosition());
        double radiusSq = radius * radius;

        store.forEachChunk(Query.any(), (ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commandBuffer) -> {
            int size = chunk.size();
            for (int i = 0; i < size; i++) {
                if (chunk.getComponent(i, NPCComponent.getComponentType()) == null) {
                    continue;
                }
                UUIDComponent uuid = chunk.getComponent(i, UUIDComponent.getComponentType());
                UUID npcUuid = uuid == null ? null : uuid.getUuid();
                if (npcUuid == null) {
                    continue;
                }
                TransformComponent npcTransform = chunk.getComponent(i, TransformComponent.getComponentType());
                if (npcTransform == null) {
                    continue;
                }
                Vector3d npcPos = npcTransform.getPosition();
                double dx = npcPos.x - playerPos.x;
                double dy = npcPos.y - playerPos.y;
                double dz = npcPos.z - playerPos.z;
                double distanceSq = (dx * dx) + (dy * dy) + (dz * dz);
                if (distanceSq > radiusSq) {
                    continue;
                }
                Ref<EntityStore> npcRef = chunk.getReferenceTo(i);
                if (npcRef == null || !npcRef.isValid()) {
                    continue;
                }
                results.add(new Candidate(npcRef, npcUuid));
            }
        });
        return results;
    }

    /**
     * The entity's UUID from its UUIDComponent, or null when it has none. In 0.8 an NPC's UUID
     * lives only there. Call on the world thread that owns {@code store}.
     */
    static UUID npcUuid(Store<EntityStore> store, Ref<EntityStore> ref) {
        UUIDComponent uuid = store.getComponent(ref, UUIDComponent.getComponentType());
        return uuid == null ? null : uuid.getUuid();
    }

    static final class Candidate {
        final Ref<EntityStore> ref;
        final UUID npcUuid;

        Candidate(Ref<EntityStore> ref, UUID npcUuid) {
            this.ref = ref;
            this.npcUuid = npcUuid;
        }
    }

    private static final class BestCandidate {
        private Ref<EntityStore> ref;
        private UUID npcUuid;
        private double score = -1.0;
    }
}
