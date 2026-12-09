package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.protocol.Phobia;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAttachment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Covers what the rider's own client is sent while the rider's-eye view hides the stand-in rider. */
class MountedFlightRiderOwnModelSystemTest {
    private static final String RIDER_BODY = "Tamework/MountedFlight/Rider/Player_MountAnchor.blockymodel";
    private static final String HIDDEN_RIDER_BODY =
            "Tamework/MountedFlight/Rider/Player_MountAnchor_Hidden.blockymodel";

    @Test
    void riderViewSendsTheCopyOnceAndAgainAfterEveryNewSharedModel() {
        assertEquals(MountedFlightRiderOwnModelSystem.Send.OWN_COPY,
                MountedFlightRiderOwnModelSystem.decide(true, false, true));
        assertEquals(MountedFlightRiderOwnModelSystem.Send.NOTHING,
                MountedFlightRiderOwnModelSystem.decide(true, true, false));
        assertEquals(MountedFlightRiderOwnModelSystem.Send.OWN_COPY,
                MountedFlightRiderOwnModelSystem.decide(true, true, true),
                "an armour change resends the shared model, which would show the stand-in again");
    }

    @Test
    void leavingRiderViewSendsTheSharedModelOnlyWhileTheCopyIsStillHeld() {
        assertEquals(MountedFlightRiderOwnModelSystem.Send.SHARED_MODEL,
                MountedFlightRiderOwnModelSystem.decide(false, true, false));
        assertEquals(MountedFlightRiderOwnModelSystem.Send.NOTHING,
                MountedFlightRiderOwnModelSystem.decide(false, true, true));
        assertEquals(MountedFlightRiderOwnModelSystem.Send.NOTHING,
                MountedFlightRiderOwnModelSystem.decide(false, false, false));
    }

    @Test
    void hiddenRiderKeepsTheMountsOwnAttachmentsAndSwapsTheBodyForOneThatDrawsNothing() {
        Model mount = model(
                attachment("Dragon/Saddle.blockymodel", "Dragon/Saddle.png"),
                attachment(RIDER_BODY, "Characters/Skin.png"),
                attachment("Cosmetics/Hat.blockymodel", "Cosmetics/Hat.png"),
                attachment("Items/Armor/Chest.blockymodel", "Items/Armor/Chest.png"));

        Model hidden = MountedFlightRiderVisualService.modelWithHiddenRider(mount);

        assertNotNull(hidden);
        ModelAttachment[] attachments = hidden.getAttachments();
        assertEquals(2, attachments.length);
        assertEquals("Dragon/Saddle.blockymodel", attachments[0].getModel());
        assertEquals(HIDDEN_RIDER_BODY, attachments[1].getModel());
        assertEquals("Characters/Skin.png", attachments[1].getTexture());
        assertEquals(4, mount.getAttachments().length, "the shared model must stay as it was");
    }

    @Test
    void modelWithoutAStandInHasNoHiddenCopy() {
        assertNull(MountedFlightRiderVisualService.modelWithHiddenRider(
                model(attachment("Dragon/Saddle.blockymodel", "Dragon/Saddle.png"))));
        assertNull(MountedFlightRiderVisualService.modelWithHiddenRider(model()));
    }

    private static ModelAttachment attachment(String model, String texture) {
        return new ModelAttachment(model, texture, null, null, 1.0);
    }

    private static Model model(ModelAttachment... attachments) {
        return new Model(
                "Flight_Model",
                1.0f,
                null,
                null,
                attachments.length == 0 ? null : attachments,
                null,
                "Dragon/Dragon.blockymodel",
                "Dragon/Dragon.png",
                null,
                null,
                0.0f,
                0.0f,
                0.0f,
                0.0f,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Phobia.None,
                null
        );
    }
}
