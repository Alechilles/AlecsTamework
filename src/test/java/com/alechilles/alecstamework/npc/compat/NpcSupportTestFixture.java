package com.alechilles.alecstamework.npc.compat;

import com.hypixel.hytale.server.npc.instructions.ExecutionSupport;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.role.support.EntityScope;
import com.hypixel.hytale.server.npc.role.support.EntitySupport;
import com.hypixel.hytale.server.npc.util.expression.StdScope;
import java.lang.reflect.Field;
import sun.misc.Unsafe;

/** Provides a scoped Update 6 entity-support binding for role parameter tests. */
public final class NpcSupportTestFixture {
    private NpcSupportTestFixture() {
    }

    public static Role bindRoleWithSensorScope(StdScope scope) throws ReflectiveOperationException {
        Role role = (Role) unsafe().allocateInstance(Role.class);
        EntitySupport entitySupport = new EntitySupport();
        setField(EntitySupport.class, entitySupport, "sensorScope", entityScope(scope));
        ExecutionSupport support = new ExecutionSupport();
        setField(ExecutionSupport.class, support, "entitySupport", entitySupport);
        NpcSupportAccess.pushBound(role, support);
        return role;
    }

    /**
     * Hytale 0.8 types the sensor scope as {@link EntityScope}. A plain test scope becomes the parent
     * of an empty entity scope, so every lookup still reaches the test's own symbols and overrides.
     */
    private static EntityScope entityScope(StdScope scope) throws ReflectiveOperationException {
        if (scope instanceof EntityScope entityScope) {
            return entityScope;
        }
        EntityScope entityScope = new EntityScope();
        setField(StdScope.class, entityScope, "parent", scope);
        return entityScope;
    }

    public static void clear() {
        NpcSupportAccess.restoreBound(null);
    }

    private static void setField(Class<?> owner,
                                 Object target,
                                 String name,
                                 Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Unsafe unsafe() throws ReflectiveOperationException {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (Unsafe) field.get(null);
    }
}
