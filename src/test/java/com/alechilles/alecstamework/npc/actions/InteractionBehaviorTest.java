package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.config.assets.TwInteractionConfig;
import com.alechilles.alecstamework.npc.compat.NpcSupportTestFixture;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.ItemsInHandRequirement;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.NpcHealthPercentRequirement;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.ParamRequirement;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.npc.role.support.EntityScope;
import com.hypixel.hytale.server.npc.util.expression.StdScope;
import com.hypixel.hytale.codec.ExtraInfo;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.bson.BsonDocument;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests for Interaction behavior. */
class InteractionBehaviorTest {

    @AfterEach
    void clearNpcSupport() {
        NpcSupportTestFixture.clear();
    }
    @Test
    void roleParamResolutionUsesFirstScopeWithValue() throws Exception {
        ActionTameworkInteract interact = newInteract();
        EntityScope primary = new EntityScope();
        EntityScope secondary = new EntityScope();
        primary.addConst("TestParam", "Primary");
        secondary.addConst("TestParam", "Secondary");

        InteractionContextSnapshot ctx = InteractionContextSnapshot.from(null, new StdScope[] { primary, secondary });
        String result = interact.getRoleStringParam(null, ctx, "TestParam");
        assertEquals("Primary", result);
    }

    @Test
    void roleParamResolutionFallsBackToLaterScopes() throws Exception {
        ActionTameworkInteract interact = newInteract();
        EntityScope primary = new EntityScope();
        EntityScope secondary = new EntityScope();
        secondary.addConst("TestParam", "Secondary");

        InteractionContextSnapshot ctx = InteractionContextSnapshot.from(null, new StdScope[] { primary, secondary });
        String result = interact.getRoleStringParam(null, ctx, "TestParam");
        assertEquals("Secondary", result);
    }

    @Test
    void cooldownResolutionPrefersEntryOverride() throws Exception {
        ActionTameworkInteract interact = newInteract();
        TwInteractionConfig config = newInteractionConfig();
        TwInteractionConfig.Cooldowns cooldowns = new TwInteractionConfig.Cooldowns();

        Field cooldownsField = TwInteractionConfig.class.getDeclaredField("cooldowns");
        cooldownsField.setAccessible(true);
        cooldownsField.set(config, cooldowns);

        Field interactionSeconds = TwInteractionConfig.Cooldowns.class.getDeclaredField("interactionSeconds");
        interactionSeconds.setAccessible(true);
        interactionSeconds.set(cooldowns, 10);

        TwInteractionConfig.CustomInteraction entry = new TwInteractionConfig.CustomInteraction();
        Field entryCooldown = TwInteractionConfig.InteractionEntry.class.getDeclaredField("cooldownSeconds");
        entryCooldown.setAccessible(true);
        entryCooldown.set(entry, 3);

        InteractionCooldowns cooldownsHelper = new InteractionCooldowns(
                interact,
                "TameworkInteract_Cooldown"
        );
        int result = cooldownsHelper.resolveCooldownSeconds(config, entry);
        assertEquals(3, result);

        entryCooldown.set(entry, null);
        int fallback = cooldownsHelper.resolveCooldownSeconds(config, entry);
        assertEquals(10, fallback);
    }

    @Test
    void setRoleEffectForwardsVisualChangeFlagWhileLegacyRoleSwapsRemainFalse() throws Exception {
        CapturingRoleChangeEffects roleChanges = new CapturingRoleChangeEffects();
        TameworkInteractEffects effects = newEffects(roleChanges);
        TwInteractionConfig.SetRoleEffect visualSwap = TwInteractionConfig.SET_ROLE_EFFECT_CODEC.decode(
                BsonDocument.parse("{\"Role\":\"Tamed_Wyvern_Mini_Fire\",\"ChangeAppearance\":true}"),
                new ExtraInfo()
        );
        TwInteractionConfig.SetRoleEffect legacySwap = TwInteractionConfig.SET_ROLE_EFFECT_CODEC.decode(
                BsonDocument.parse("{\"Role\":\"Tamed_Wyvern_Mini_Fire\"}"),
                new ExtraInfo()
        );

        assertTrue(invokeApplySetRole(effects, visualSwap));
        assertTrue(roleChanges.changeAppearance);
        assertTrue(invokeApplySetRole(effects, legacySwap));
        assertFalse(roleChanges.changeAppearance);
        assertEquals(2, roleChanges.calls);
    }

    @Test
    void tameRoleChangeAlwaysForwardsFalseForAppearance() throws Exception {
        CapturingRoleChangeEffects roleChanges = new CapturingRoleChangeEffects(false);
        TameworkInteractEffects effects = newEffects(roleChanges);
        TwInteractionConfig.TameInteraction tame = new TwInteractionConfig.TameInteraction();
        setField(tame, "role", "Tamed_Wyvern_Mini_Fire");

        assertFalse(effects.applyTameRoleChange(tame, null, null, null, null));
        assertFalse(roleChanges.changeAppearance);
        assertEquals(1, roleChanges.calls);
    }

    @Test
    void paramMatchTypeAnyVsAll() throws Exception {
        ActionTameworkInteract interact = newInteract();
        EntityScope scope = new EntityScope();
        scope.addConst("Mood", "Happy");
        Role role = newRoleWithScope(scope);

        ParamRequirement any = new ParamRequirement();
        setField(any, "name", "Mood");
        setField(any, "match", TwInteractionConfig.MatchType.Any);
        setField(any, "values", new String[] { "Sad", "Happy" });

        ParamRequirement all = new ParamRequirement();
        setField(all, "name", "Mood");
        setField(all, "match", TwInteractionConfig.MatchType.All);
        setField(all, "values", new String[] { "Sad", "Happy" });

        assertTrue(interact.matchesParamRequirement(any, role));
        assertFalse(interact.matchesParamRequirement(all, role));
    }

    @Test
    void paramRequirementFallsBackToGlobalScopeWhenRoleScopeMissing() throws Exception {
        EntityScope globalScope = new EntityScope();
        globalScope.addConst("IsPettable", true);

        InteractionParamResolver resolver = new InteractionParamResolver(globalScope, null, null);
        InteractionParamAccess paramAccess = new InteractionParamAccess(
                resolver,
                false,
                null,
                null,
                null,
                "LovedItems",
                "IsHarvestable",
                "IsMountable"
        );
        InteractionParamMatcher matcher = new InteractionParamMatcher(paramAccess);

        ParamRequirement requirement = new ParamRequirement();
        setField(requirement, "name", "IsPettable");
        setField(requirement, "operator", TwInteractionConfig.ParamOperator.Equals);
        setField(requirement, "match", TwInteractionConfig.MatchType.Any);
        setField(requirement, "values", new String[] { "true" });

        assertTrue(matcher.matchesParamRequirement(requirement, null));
    }

    @Test
    void playerHandEmptyRequirementTreatsMissingHeldItemAsEmpty() throws Exception {
        ActionTameworkInteract interact = newInteract();
        InteractionContextSnapshot ctx = InteractionContextSnapshot.from(null, new StdScope[0]);

        assertTrue(interact.isPlayerHandEmpty(ctx));
    }

    @Test
    void playerHandEmptyRequirementFailsWhenHeldItemIdPresent() throws Exception {
        ActionTameworkInteract interact = newInteract();
        InteractionContextSnapshot ctx = newContextSnapshotWithHeldItemId("Item_Test");

        assertFalse(interact.isPlayerHandEmpty(ctx));
    }

    @Test
    void itemsInHandNoneOfOperatorRejectsMatchingHeldItem() throws Exception {
        InteractionItemRequirementResolver resolver =
                new InteractionItemRequirementResolver(new InteractionParamResolver(null, null, null));
        ItemsInHandRequirement requirement = new ItemsInHandRequirement();
        setField(requirement, "items", new String[] { "Item_Carrot" });
        setField(requirement, "operator", TwInteractionConfig.ItemsMatchOperator.NoneOf);

        InteractionContextSnapshot ctx = newContextSnapshotWithHeldItemId("Item_Carrot");
        assertFalse(resolver.matchesItemsInHand(requirement, null, ctx));
    }

    @Test
    void itemsInHandNoneOfOperatorAcceptsDifferentHeldItem() throws Exception {
        InteractionItemRequirementResolver resolver =
                new InteractionItemRequirementResolver(new InteractionParamResolver(null, null, null));
        ItemsInHandRequirement requirement = new ItemsInHandRequirement();
        setField(requirement, "items", new String[] { "Item_Carrot" });
        setField(requirement, "operator", TwInteractionConfig.ItemsMatchOperator.NoneOf);

        InteractionContextSnapshot ctx = newContextSnapshotWithHeldItemId("Item_Lettuce");
        assertTrue(resolver.matchesItemsInHand(requirement, null, ctx));
    }

    @Test
    void npcHealthPercentRequirementSupportsLessThanOrEqual() throws Exception {
        NpcHealthPercentRequirement requirement = new NpcHealthPercentRequirement();
        setField(requirement, "operator", TwInteractionConfig.ParamOperator.LessThanOrEqual);
        setField(requirement, "value", 40.0);

        assertTrue(InteractionMatchHelpers.matchesNpcHealthPercentValue(35.0, requirement));
        assertTrue(InteractionMatchHelpers.matchesNpcHealthPercentValue(40.0, requirement));
        assertFalse(InteractionMatchHelpers.matchesNpcHealthPercentValue(45.0, requirement));
    }

    @Test
    void npcHealthPercentRequirementSupportsGreaterThan() throws Exception {
        NpcHealthPercentRequirement requirement = new NpcHealthPercentRequirement();
        setField(requirement, "operator", TwInteractionConfig.ParamOperator.GreaterThan);
        setField(requirement, "value", 60.0);

        assertTrue(InteractionMatchHelpers.matchesNpcHealthPercentValue(75.0, requirement));
        assertFalse(InteractionMatchHelpers.matchesNpcHealthPercentValue(60.0, requirement));
    }

    /**
     * A card button skips gesture requirements, but a skipped gesture must not satisfy an Any group that also offers a
     * real option: the card would otherwise harvest without the tool. A group of gestures only still passes.
     */
    @Test
    void cardRequestSkipsGesturesWithoutLettingThemSatisfyAnyGroup() throws Exception {
        TwInteractionConfig config = TwInteractionConfig.CODEC.decode(BsonDocument.parse("{\"Interactions\":["
                + "{\"Type\":\"Custom\",\"Requires\":{\"Any\":{\"PlayerHandEmpty\":true,"
                + "\"ItemsInHand\":[{\"Items\":[\"Item_Shears\"]}]}}},"
                + "{\"Type\":\"Custom\",\"Requires\":{\"Any\":{\"PlayerHandEmpty\":true}}}]}"),
                new ExtraInfo());
        TameworkInteractRequirements requirements = new TameworkInteractRequirements(newInteract(),
                new InteractionFeedHelper(null), null, "Harvest_Ready", true, null);
        InteractionContextSnapshot fPress = newContextSnapshotWithHeldItemId("Item_Carrot");
        InteractionContextSnapshot card = newContextSnapshotWithHeldItemId("Item_Carrot");
        card.skipGestures = true;

        TwInteractionConfig.InteractionEntry withTool = config.getInteractions()[0];
        TwInteractionConfig.InteractionEntry gestureOnly = config.getInteractions()[1];
        assertFalse(requirements.requirementsMet(null, 0, withTool, null, null, null, null, null, fPress));
        assertFalse(requirements.requirementsMet(null, 0, withTool, null, null, null, null, null, card));
        assertFalse(requirements.requirementsMet(null, 1, gestureOnly, null, null, null, null, null, fPress));
        assertTrue(requirements.requirementsMet(null, 1, gestureOnly, null, null, null, null, null, card));
    }

    @Test
    void interactionRequireOwnerResolutionUsesGlobalToggle() {
        assertTrue(TameworkInteractRequirements.resolveInteractionRequireOwner(null, true));
        assertTrue(TameworkInteractRequirements.resolveInteractionRequireOwner(Boolean.FALSE, true));
        assertFalse(TameworkInteractRequirements.resolveInteractionRequireOwner(null, false));
        assertFalse(TameworkInteractRequirements.resolveInteractionRequireOwner(Boolean.TRUE, false));
    }

    private static ActionTameworkInteract newInteract() throws Exception {
        Unsafe unsafe = getUnsafe();
        ActionTameworkInteract interact = (ActionTameworkInteract) unsafe.allocateInstance(ActionTameworkInteract.class);
        InteractionParamResolver resolver = new InteractionParamResolver(null, null, null);
        InteractionParamAccess paramAccess = new InteractionParamAccess(
                resolver,
                false,
                null,
                null,
                null,
                "LovedItems",
                "IsHarvestable",
                "IsMountable"
        );
        InteractionConfigResolver configResolver = new InteractionConfigResolver(
                null,
                paramAccess,
                "InteractionConfigId"
        );
        InteractionFeedHelper feedHelper = new InteractionFeedHelper(paramAccess);
        InteractionAlarmHelper alarmHelper = new InteractionAlarmHelper(interact);
        InteractionItemRequirementResolver itemRequirements = new InteractionItemRequirementResolver(resolver);
        InteractionMatchHelpers matchHelpers = new InteractionMatchHelpers(interact, paramAccess, alarmHelper);
        InteractionParamMatcher paramMatcher = new InteractionParamMatcher(paramAccess);
        InteractionOwnershipHelper ownershipHelper = new InteractionOwnershipHelper(interact);
        InteractionCooldowns cooldowns = new InteractionCooldowns(interact, "TameworkInteract_Cooldown");
        TameworkInteractRequirements requirements =
                new TameworkInteractRequirements(interact, feedHelper, alarmHelper, "Harvest_Ready", true, null);
        InteractionSelector selector =
                new InteractionSelector(interact, requirements, cooldowns, alarmHelper, "Harvest_Ready");
        InteractionDiagnostics diagnostics =
                new InteractionDiagnostics(interact, alarmHelper, "Harvest_Ready");
        InteractionExecutor executor = new InteractionExecutor(new TameworkInteractEffects(interact, null), feedHelper);
        InteractionParamAccess neutralParamAccess = new InteractionParamAccess(
                new InteractionParamResolver(null, null, null),
                false,
                null,
                null,
                null,
                "LovedItems",
                "IsHarvestable",
                "IsMountable"
        );
        setField(interact, "paramAccess", paramAccess);
        setField(interact, "configResolver", configResolver);
        setField(interact, "neutralChainParamAccess", neutralParamAccess);
        setField(interact, "neutralChainConfigResolver", new InteractionConfigResolver(
                null, neutralParamAccess, "InteractionConfigId"));
        setField(interact, "itemRequirements", itemRequirements);
        setField(interact, "matchHelpers", matchHelpers);
        setField(interact, "paramMatcher", paramMatcher);
        setField(interact, "ownershipHelper", ownershipHelper);
        setField(interact, "selector", selector);
        setField(interact, "diagnostics", diagnostics);
        setField(interact, "cooldowns", cooldowns);
        setField(interact, "executor", executor);
        return interact;
    }

    private static TwInteractionConfig newInteractionConfig() throws Exception {
        var ctor = TwInteractionConfig.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static Role newRoleWithScope(EntityScope scope) throws Exception {
        return NpcSupportTestFixture.bindRoleWithSensorScope(scope);
    }

    private static InteractionContextSnapshot newContextSnapshotWithHeldItemId(String heldItemId) throws Exception {
        return newContextSnapshot(null, heldItemId);
    }

    private static InteractionContextSnapshot newContextSnapshot(ItemStack activeItem, String heldItemId) throws Exception {
        Constructor<InteractionContextSnapshot> constructor = InteractionContextSnapshot.class.getDeclaredConstructor(
                com.hypixel.hytale.server.core.entity.entities.Player.class,
                com.hypixel.hytale.server.core.inventory.Inventory.class,
                com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer.class,
                ItemStack.class,
                String.class,
                UUID.class,
                StdScope[].class
        );
        constructor.setAccessible(true);
        return constructor.newInstance(
                null,
                null,
                null,
                activeItem,
                heldItemId,
                null,
                new StdScope[0]
        );
    }

    private static TameworkInteractEffects newEffects(InteractionRoleChangeEffects roleChanges) throws Exception {
        TameworkInteractEffects effects = (TameworkInteractEffects) getUnsafe().allocateInstance(TameworkInteractEffects.class);
        Field roleChangeEffectsField = TameworkInteractEffects.class.getDeclaredField("roleChangeEffects");
        roleChangeEffectsField.setAccessible(true);
        roleChangeEffectsField.set(effects, roleChanges);
        return effects;
    }

    private static boolean invokeApplySetRole(TameworkInteractEffects effects,
                                              TwInteractionConfig.SetRoleEffect roleEffect) throws Exception {
        Method method = TameworkInteractEffects.class.getDeclaredMethod(
                "applySetRole",
                TwInteractionConfig.SetRoleEffect.class,
                com.hypixel.hytale.component.Ref.class,
                Role.class,
                com.hypixel.hytale.component.Store.class,
                InteractionContextSnapshot.class
        );
        method.setAccessible(true);
        return (boolean) method.invoke(effects, roleEffect, null, null, null, null);
    }

    private static final class CapturingRoleChangeEffects implements InteractionRoleChangeEffects {
        private final boolean result;
        private boolean changeAppearance;
        private int calls;

        private CapturingRoleChangeEffects() {
            this(true);
        }

        private CapturingRoleChangeEffects(boolean result) {
            this.result = result;
        }

        @Override
        public boolean applySetRole(String roleId,
                                    boolean changeAppearance,
                                    com.hypixel.hytale.component.Ref<com.hypixel.hytale.server.core.universe.world.storage.EntityStore> npcRef,
                                    Role role,
                                    com.hypixel.hytale.component.Store<com.hypixel.hytale.server.core.universe.world.storage.EntityStore> store) {
            this.changeAppearance = changeAppearance;
            calls++;
            return result;
        }
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Unsafe getUnsafe() throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (Unsafe) field.get(null);
    }
}
