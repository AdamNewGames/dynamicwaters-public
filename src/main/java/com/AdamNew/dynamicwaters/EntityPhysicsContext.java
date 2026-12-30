package com.AdamNew.dynamicwaters;

import net.minecraft.world.entity.Entity;

public class EntityPhysicsContext {
    private static final ThreadLocal<Entity[]> CURRENT_ENTITY = ThreadLocal.withInitial(() -> new Entity[1]);

    public static void set(Entity entity) {
        CURRENT_ENTITY.get()[0] = entity;
    }

    public static Entity get() {
        return CURRENT_ENTITY.get()[0];
    }

    public static void clear() {
        CURRENT_ENTITY.get()[0] = null;
    }

    private static final ClassValue<Boolean> PHYSICS_OBJECT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            final String name = type.getName().toLowerCase(java.util.Locale.ROOT);
            for (String part : new String[] { "physics", "ship", "valkyrien", "eureka", "vs2", "sable", "aeronautics", "contraption" }) {
                if (name.contains(part)) return true;
            }
            return false;
        }
    };

    public static boolean isPhysicsObject(Entity entity) {
        return PHYSICS_OBJECT.get(entity.getClass());
    }
}
