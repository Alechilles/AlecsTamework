package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAttachment;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import java.util.Arrays;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Builds the model attachments that draw a stand-in rider on a flight model, and strips them.
 */
public final class MountedFlightRiderVisualService {
    private MountedFlightRiderVisualService() {
    }

    private static final String PLAYER_MODEL = "Characters/Player.blockymodel";
    private static final String PLAYER_MOUNT_ANCHOR_MODEL =
            "Tamework/MountedFlight/Rider/Player_MountAnchor.blockymodel";
    /** The nodes of {@link #PLAYER_MOUNT_ANCHOR_MODEL} with no geometry. The repo's tools folder has its generator. */
    private static final String PLAYER_MOUNT_ANCHOR_HIDDEN_MODEL =
            "Tamework/MountedFlight/Rider/Player_MountAnchor_Hidden.blockymodel";

    /**
     * Returns {@code baseModel} without old rider attachments and with new ones drawn from the
     * owner's player model, skin and armour, or null when the player model has no texture to draw.
     */
    @Nullable
    public static Model withRiderAttachments(@Nonnull Model baseModel,
                                             @Nonnull Model playerModel,
                                             @Nullable PlayerSkinComponent skin,
                                             @Nonnull MountedFlightEquipmentAttachmentResolver.EquipmentSnapshot equipment,
                                             boolean includeAppearanceAttachments) {
        return modelWithRiderAttachment(modelWithoutRiderAttachments(baseModel), playerModel, skin, equipment,
                includeAppearanceAttachments);
    }

    /** Returns {@code model} without the attachments that draw a rider, or the same model when it has none. */
    @Nonnull
    public static Model modelWithoutRiderAttachments(@Nonnull Model model) {
        ModelAttachment[] attachments = model.getAttachments();
        if (attachments == null || attachments.length == 0) {
            return model;
        }
        int riderStart = firstRiderBodyAttachmentIndex(attachments);
        if (riderStart >= 0) {
            return copyWithAttachments(model, Arrays.copyOf(attachments, riderStart));
        }
        int kept = 0;
        for (ModelAttachment attachment : attachments) {
            if (!isRiderAttachment(attachment)) {
                kept++;
            }
        }
        if (kept == attachments.length) {
            return model;
        }
        ModelAttachment[] filtered = new ModelAttachment[kept];
        int index = 0;
        for (ModelAttachment attachment : attachments) {
            if (!isRiderAttachment(attachment)) {
                filtered[index] = attachment;
                index++;
            }
        }
        return copyWithAttachments(model, filtered);
    }

    /**
     * Returns {@code model} with its stand-in rider drawn as nothing: the body is swapped for one
     * with the same nodes and no geometry, and the skin, cosmetic and equipment attachments that
     * follow it are dropped. The nodes stay because the rider's-eye view sits on the stand-in's
     * head node. Returns null when the model has no stand-in built on the standard player body.
     */
    @Nullable
    public static Model modelWithHiddenRider(@Nonnull Model model) {
        ModelAttachment[] attachments = model.getAttachments();
        int riderStart = attachments == null ? -1 : firstRiderBodyAttachmentIndex(attachments);
        if (riderStart < 0) {
            return null;
        }
        ModelAttachment body = attachments[riderStart];
        ModelAttachment[] kept = Arrays.copyOf(attachments, riderStart + 1);
        kept[riderStart] = new ModelAttachment(PLAYER_MOUNT_ANCHOR_HIDDEN_MODEL, body.getTexture(),
                body.getGradientSet(), body.getGradientId(), body.getWeight());
        return copyWithAttachments(model, kept);
    }

    private static int firstRiderBodyAttachmentIndex(@Nonnull ModelAttachment[] attachments) {
        for (int index = 0; index < attachments.length; index++) {
            if (isRiderBodyAttachment(attachments[index])) {
                return index;
            }
        }
        return -1;
    }

    @Nullable
    private static Model modelWithRiderAttachment(@Nonnull Model baseModel,
                                                  @Nonnull Model savedModel,
                                                  @Nullable PlayerSkinComponent skin,
                                                  @Nonnull MountedFlightEquipmentAttachmentResolver.EquipmentSnapshot equipment,
                                                  boolean includeAppearanceAttachments) {
        ModelAttachment[] riderAttachments = riderAttachments(
                savedModel,
                skin,
                equipment,
                includeAppearanceAttachments
        );
        if (riderAttachments == null) {
            return null;
        }
        ModelAttachment[] baseAttachments = baseModel.getAttachments();
        int baseCount = baseAttachments == null ? 0 : baseAttachments.length;
        ModelAttachment[] attachments = baseAttachments == null
                ? new ModelAttachment[riderAttachments.length]
                : Arrays.copyOf(baseAttachments, baseCount + riderAttachments.length);
        System.arraycopy(riderAttachments, 0, attachments, baseCount, riderAttachments.length);
        return copyWithAttachments(baseModel, attachments);
    }

    @Nonnull
    private static Model copyWithAttachments(@Nonnull Model baseModel,
                                             @Nullable ModelAttachment[] attachments) {
        return new Model(
                baseModel.getModelAssetId(),
                baseModel.getScale(),
                baseModel.getRandomAttachmentIds(),
                baseModel.getConditionalAttachmentIds(),
                attachments,
                baseModel.getBoundingBox(),
                baseModel.getModel(),
                baseModel.getTexture(),
                baseModel.getGradientSet(),
                baseModel.getGradientId(),
                baseModel.getEyeHeight(),
                baseModel.getCrouchOffset(),
                baseModel.getSittingOffset(),
                baseModel.getSleepingOffset(),
                baseModel.getAnimationSetMap(),
                baseModel.getCamera(),
                baseModel.getLight(),
                baseModel.getParticles(),
                baseModel.getTrails(),
                baseModel.getBlockCollisionEffects(),
                baseModel.getPhysicsValues(),
                baseModel.getDetailBoxes(),
                baseModel.getPhobia(),
                baseModel.getPhobiaModelAssetId()
        );
    }

    @Nullable
    private static ModelAttachment[] riderAttachments(@Nonnull Model savedModel,
                                                      @Nullable PlayerSkinComponent skin,
                                                      @Nonnull MountedFlightEquipmentAttachmentResolver.EquipmentSnapshot equipment,
                                                      boolean includeAppearanceAttachments) {
        String model = savedModel.getModel();
        String texture = savedModel.getTexture();
        if (model == null || model.isBlank() || texture == null || texture.isBlank()) {
            return null;
        }
        String riderModel = riderAttachmentModel(model);
        MountedFlightPlayerSkinAttachmentResolver.ResolvedAppearance skinAppearance =
                MountedFlightPlayerSkinAttachmentResolver.resolve(
                        skin == null ? null : skin.getPlayerSkin(),
                        riderModel,
                        texture,
                        savedModel.getGradientSet(),
                        savedModel.getGradientId(),
                        equipment.hiddenCosmetics()
        );
        if (skinAppearance != null) {
            if (!includeAppearanceAttachments) {
                return new ModelAttachment[]{skinAppearance.body()};
            }
            return withBody(
                    skinAppearance.body(),
                    skinAppearance.attachments(),
                    equipment.attachments()
            );
        }
        ModelAttachment body = new ModelAttachment(
                riderModel, texture, savedModel.getGradientSet(), savedModel.getGradientId(), 1.0
        );
        if (!includeAppearanceAttachments) {
            return new ModelAttachment[]{body};
        }
        ModelAttachment[] appearanceAttachments = riderSafeAttachments(savedModel.getAttachments());
        if (appearanceAttachments == null || appearanceAttachments.length == 0) {
            return withBody(
                    body,
                    new ModelAttachment[0],
                    equipment.attachments()
            );
        }
        return withBody(
                body,
                appearanceAttachments,
                equipment.attachments()
        );
    }

    @Nullable
    private static ModelAttachment[] riderSafeAttachments(@Nullable ModelAttachment[] attachments) {
        if (attachments == null || attachments.length == 0) {
            return attachments;
        }
        ModelAttachment[] safeAttachments = new ModelAttachment[attachments.length];
        for (int index = 0; index < attachments.length; index++) {
            ModelAttachment attachment = attachments[index];
            safeAttachments[index] = new ModelAttachment(
                    MountedFlightRiderModelVariantService.resolveForRider(attachment.getModel()),
                    attachment.getTexture(),
                    attachment.getGradientSet(),
                    attachment.getGradientId(),
                    attachment.getWeight()
            );
        }
        return safeAttachments;
    }

    @Nonnull
    private static ModelAttachment[] withBody(@Nonnull ModelAttachment body,
                                              @Nonnull ModelAttachment[] appearanceAttachments,
                                              @Nonnull ModelAttachment[] equipmentAttachments) {
        ModelAttachment[] attachments = new ModelAttachment[
                appearanceAttachments.length + equipmentAttachments.length + 1
        ];
        attachments[0] = body;
        System.arraycopy(appearanceAttachments, 0, attachments, 1, appearanceAttachments.length);
        int equipmentStart = appearanceAttachments.length + 1;
        System.arraycopy(
                equipmentAttachments,
                0,
                attachments,
                equipmentStart,
                equipmentAttachments.length
        );
        return attachments;
    }

    @Nonnull
    private static String riderAttachmentModel(@Nonnull String savedModelPath) {
        if (PLAYER_MODEL.equals(savedModelPath)) {
            return PLAYER_MOUNT_ANCHOR_MODEL;
        }
        return savedModelPath;
    }

    private static boolean isRiderAttachment(@Nullable ModelAttachment attachment) {
        if (attachment == null || attachment.getModel() == null) {
            return false;
        }
        String model = attachment.getModel();
        return isRiderBodyAttachment(attachment)
                || MountedFlightRiderModelVariantService.isGeneratedVariant(model);
    }

    private static boolean isRiderBodyAttachment(@Nullable ModelAttachment attachment) {
        return attachment != null && PLAYER_MOUNT_ANCHOR_MODEL.equals(attachment.getModel());
    }

}
