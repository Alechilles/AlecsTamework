package com.alechilles.alecstamework.mountedflight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MountedFlightRiderModelVariantServiceTest {
    @Test
    void resolveForRiderKeepsOriginalAttachmentPathsForThirdPartyCompatibility() {
        assertEquals(
                "Items/Armors/Iron/Chest.blockymodel",
                MountedFlightRiderModelVariantService.resolveForRider(
                        "Common/Items/Armors/Iron/Chest.blockymodel"
                )
        );
        assertEquals(
                "ModdedPack/Items/DragonArmor/Chest.blockymodel",
                MountedFlightRiderModelVariantService.resolveForRider(
                        "/Common/ModdedPack/Items/DragonArmor/Chest.blockymodel"
                )
        );
    }

    @Test
    void oldGeneratedVariantPathsAreStillRecognizedForCleanup() {
        assertTrue(MountedFlightRiderModelVariantService.isGeneratedVariant(
                "Tamework/MountedFlight/Rider/Variants/Items/Armors/Iron/Chest.blockymodel"
        ));
        assertTrue(MountedFlightRiderModelVariantService.isGeneratedVariant(
                "Tamework/MountedFlight/Rider/Equipment/Items/Armors/Iron/Chest.blockymodel"
        ));
    }

}
