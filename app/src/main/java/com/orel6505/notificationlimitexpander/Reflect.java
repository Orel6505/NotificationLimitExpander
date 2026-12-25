package com.orel6505.notificationlimitexpander;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Reflection lookups that search the class hierarchy; the find* methods return null if absent. */
final class Reflect {
    private Reflect() {}

    static Class<?> findClass(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    static Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                // Keep looking in the superclass.
            }
        }
        return null;
    }

    static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                // Keep looking in the superclass.
            }
        }
        return null;
    }

    /** All overloads declared directly in {@code cls}. */
    static List<Method> declaredMethods(Class<?> cls, String name) {
        List<Method> result = new ArrayList<>();
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name) && !m.isSynthetic()) {
                m.setAccessible(true);
                result.add(m);
            }
        }
        return result;
    }

    static Field requireField(Class<?> cls, String name) throws NoSuchFieldException {
        Field f = findField(cls, name);
        if (f == null) throw new NoSuchFieldException(cls.getName() + "#" + name);
        return f;
    }

    static Method requireMethod(Class<?> cls, String name, Class<?>... params)
            throws NoSuchMethodException {
        Method m = findMethod(cls, name, params);
        if (m == null) throw new NoSuchMethodException(cls.getName() + "#" + name);
        return m;
    }
}
