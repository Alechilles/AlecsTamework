package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.npc.compat.NpcSupportTestFixture;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.role.support.EntityScope;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Tests for Interaction parameter resolution order. */
class InteractionParamResolverTest {

    @AfterEach
    void clearNpcSupport() {
        NpcSupportTestFixture.clear();
    }

    @Test
    void paramResolverUsesExpectedScopeOrder() throws Exception {
        EntityScope primary = new EntityScope();
        primary.addConst("Param", "Primary");
        EntityScope roleParameters = new EntityScope();
        roleParameters.addConst("RoleOnlyParam", "RoleParameters");
        EntityScope global = new EntityScope();
        global.addConst("Param", "Global");
        EntityScope exec = new EntityScope();
        exec.addConst("Param", "Exec");
        EntityScope sensor = new EntityScope();
        sensor.addConst("Param", "Sensor");

        InteractionParamResolver resolver = new InteractionParamResolver(roleParameters, global, exec, sensor);
        Role roleWithPrimary = newRoleWithScope(primary);
        assertEquals("Primary", resolver.getStringParam(roleWithPrimary, null, "Param"));
        assertEquals("RoleParameters", resolver.getStringParam(roleWithPrimary, null, "RoleOnlyParam"));

        Role roleWithoutPrimary = newRoleWithScope(new EntityScope());
        assertEquals("Global", resolver.getStringParam(roleWithoutPrimary, null, "Param"));

        InteractionParamResolver resolverNoGlobal = new InteractionParamResolver(null, exec, sensor);
        assertEquals("Exec", resolverNoGlobal.getStringParam(roleWithoutPrimary, null, "Param"));
    }

    @Test
    void stringArrayParamLookupCachesScalarFallbackAfterFirstMiss() throws Exception {
        CountingStringFallbackScope primary = new CountingStringFallbackScope();
        InteractionParamResolver resolver = new InteractionParamResolver(null, null, null);
        Role role = newRoleWithScope(primary);

        assertEquals("test:item", resolver.getStringArrayParam(role, null, "FeedItems")[0]);
        assertEquals("test:item", resolver.getStringArrayParam(role, null, "FeedItems")[0]);
        assertEquals(1, primary.stringArrayAttempts);
        assertEquals(2, primary.stringAttempts);
    }

    @Test
    void stringArrayParamLookupCachesMissingParamAfterFirstFailure() throws Exception {
        CountingMissingScope primary = new CountingMissingScope();
        InteractionParamResolver resolver = new InteractionParamResolver(null, null, null);
        Role role = newRoleWithScope(primary);

        assertNull(resolver.getStringArrayParam(role, null, "MissingParam"));
        assertNull(resolver.getStringArrayParam(role, null, "MissingParam"));
        assertEquals(1, primary.stringArrayAttempts);
        assertEquals(1, primary.stringAttempts);
    }

    @Test
    void stringParamLookupCachesMissingParamAfterFirstFailure() throws Exception {
        CountingMissingScope primary = new CountingMissingScope();
        InteractionParamResolver resolver = new InteractionParamResolver(null, null, null);
        Role role = newRoleWithScope(primary);

        assertNull(resolver.getStringParam(role, null, "MissingStringParam"));
        assertNull(resolver.getStringParam(role, null, "MissingStringParam"));
        assertEquals(1, primary.stringAttempts);
    }

    private static Role newRoleWithScope(EntityScope scope) throws Exception {
        return NpcSupportTestFixture.bindRoleWithSensorScope(scope);
    }

    private static final class CountingStringFallbackScope extends EntityScope {
        private int stringArrayAttempts;
        private int stringAttempts;

        private CountingStringFallbackScope() {
            super();
        }

        @Override
        public Supplier<String[]> getStringArraySupplier(String name) {
            stringArrayAttempts++;
            throw new IllegalStateException("Not a string array");
        }

        @Override
        public Supplier<String> getStringSupplier(String name) {
            stringAttempts++;
            return () -> "test:item";
        }
    }

    private static final class CountingMissingScope extends EntityScope {
        private int stringArrayAttempts;
        private int stringAttempts;

        private CountingMissingScope() {
            super();
        }

        @Override
        public Supplier<String[]> getStringArraySupplier(String name) {
            stringArrayAttempts++;
            throw new IllegalStateException("Missing symbol");
        }

        @Override
        public Supplier<String> getStringSupplier(String name) {
            stringAttempts++;
            throw new IllegalStateException("Missing symbol");
        }
    }
}
