package com.orel6505.notificationlimitexpander;

import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * SystemUI only inflates the first 9 children of a group (the display limit plus one spare).
 * This raises that cutoff to match the new display limit.
 */
final class InflationHooks {
    private static final String PKG = "com.android.systemui.statusbar.notification.";
    private static final int NEW_CUTOFF = MainModule.NEW_LIMIT + 1;

    private final MainModule module;

    InflationHooks(MainModule module) {
        this.module = module;
    }

    boolean install(ClassLoader loader) throws ReflectiveOperationException {
        // Android 11+ notification pipeline.
        Class<?> coordinator = Reflect.findClass(loader,
                PKG + "collection.coordinator.PreparationCoordinator");
        boolean installed = coordinator != null
                && (raiseCutoffField(coordinator, "attach") || replaceGroupInflation(coordinator));

        // Older pipeline, still present on Android 11 and 12.
        Class<?> legacy = Reflect.findClass(loader, PKG + "DynamicChildBindController");
        if (legacy != null) {
            installed |= raiseCutoffField(legacy, "updateContentViews");
        }
        return installed;
    }

    /**
     * Sets mChildBindCutoff on construction, and again before {@code entryPoint} in case the
     * constructor call was inlined and its hook never runs.
     */
    private boolean raiseCutoffField(Class<?> cls, String entryPoint) {
        Field cutoff = Reflect.findField(cls, "mChildBindCutoff");
        if (cutoff == null) return false;

        for (Constructor<?> constructor : cls.getDeclaredConstructors()) {
            constructor.setAccessible(true);
            module.hook(constructor).intercept(chain -> {
                Object result = chain.proceed();
                raise(cutoff, chain.getThisObject());
                return result;
            });
        }
        for (Method method : Reflect.declaredMethods(cls, entryPoint)) {
            module.hook(method).intercept(chain -> {
                raise(cutoff, chain.getThisObject());
                return chain.proceed();
            });
        }
        module.info("Raising inflation cutoff in " + cls.getSimpleName());
        return true;
    }

    private void raise(Field cutoff, Object target) {
        try {
            if (cutoff.getInt(target) < NEW_CUTOFF) cutoff.setInt(target, NEW_CUTOFF);
        } catch (Throwable t) {
            module.error("Could not raise inflation cutoff", t);
        }
    }

    /**
     * Fallback for builds where R8 folded mChildBindCutoff into a literal 9: reimplements
     * PreparationCoordinator.inflateRequiredGroupViews with the higher cutoff.
     */
    private boolean replaceGroupInflation(Class<?> coordinator) throws ReflectiveOperationException {
        List<Method> groupMethods = Reflect.declaredMethods(coordinator, "inflateRequiredGroupViews");
        List<Method> notifMethods = Reflect.declaredMethods(coordinator, "inflateRequiredNotifViews");
        if (groupMethods.size() != 1 || notifMethods.size() != 1) return false;
        Method inflateGroup = groupMethods.get(0);
        Method inflateNotif = notifMethods.get(0);
        if (inflateGroup.getParameterCount() != 1 || inflateNotif.getParameterCount() != 1) {
            return false;
        }

        Class<?> groupEntry = inflateGroup.getParameterTypes()[0];
        Class<?> notifEntry = inflateNotif.getParameterTypes()[0];
        Method getSummary = Reflect.requireMethod(groupEntry, "getSummary");
        Method getChildren = Reflect.requireMethod(groupEntry, "getChildren");
        Method markSummary = Reflect.findMethod(notifEntry, "markAsGroupSummary");
        Method markChild = Reflect.findMethod(notifEntry, "markAsGroupChild");
        if (Build.VERSION.SDK_INT >= 35 && (markSummary == null || markChild == null)) {
            // Newer versions record the role here; skipping it silently could misrender rows.
            return false;
        }

        module.hook(inflateGroup).intercept(chain -> {
            Object self = chain.getThisObject();
            Object group = chain.getArg(0);
            List<?> children = (List<?>) getChildren.invoke(group);
            if (children.size() <= MainModule.STOCK_LIMIT) return chain.proceed();

            Object summary = getSummary.invoke(group);
            if (summary != null) {
                if (markSummary != null) markSummary.invoke(summary);
                inflateNotif.invoke(self, summary);
            }
            for (int i = 0; i < children.size(); i++) {
                Object child = children.get(i);
                if (markChild != null) markChild.invoke(child);
                if (i < NEW_CUTOFF) inflateNotif.invoke(self, child);
            }
            return null;
        });
        module.info("Cutoff field optimised away; replaced group inflation instead");
        return true;
    }
}
