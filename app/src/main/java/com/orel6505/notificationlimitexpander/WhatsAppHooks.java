package com.orel6505.notificationlimitexpander;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Raises the number of chats WhatsApp posts notifications for.
 *
 * <p>With more than 7 unread chats, WhatsApp keeps only as many as remote config value
 * {@link #CHAT_LIMIT_CONFIG} allows (default 7). Class names change with every release, so the
 * config reader is located at runtime from the code that updates message notifications.
 */
final class WhatsAppHooks {
    static final String PACKAGE = "com.whatsapp";

    private static final int CHAT_LIMIT_CONFIG = 24996;
    private static final String UPDATER_LOG =
            "UpdateMessageNotificationRunnable/postSummaryNotification uid=";

    /**
     * Android drops new notifications once an app has 50, and WhatsApp's summaries and status
     * notifications count towards that. Leaving room ensures the newest chat is not the one lost.
     */
    private static final int CHAT_LIMIT = 50;

    private final MainModule module;

    WhatsAppHooks(MainModule module) {
        this.module = module;
    }

    void install(ClassLoader loader, String apkPath) throws ReflectiveOperationException {
        Method updater;
        Set<Method> getters = new LinkedHashSet<>();
        System.loadLibrary("dexkit");
        try (DexKitBridge bridge = DexKitBridge.create(apkPath)) {
            MethodDataList updaters = bridge.findMethod(FindMethod.create().matcher(
                    MethodMatcher.create()
                            .usingEqStrings(UPDATER_LOG)
                            .usingNumbers(CHAT_LIMIT_CONFIG)));
            if (updaters.size() != 1) {
                throw new NoSuchMethodException("Expected 1 notification updater, found " + updaters.size());
            }
            updater = updaters.get(0).getMethodInstance(loader);
            for (MethodData call : updaters.get(0).getInvokes()) {
                // Obfuscated app classes only: (int) -> int instance methods.
                if (call.getClassName().startsWith("android.")
                        || !"int".equals(call.getReturnTypeName())
                        || !List.of("int").equals(call.getParamTypeNames())) {
                    continue;
                }
                getters.add(call.getMethodInstance(loader));
            }
        }

        // The config class is the one with static readers shaped (?, Self, Integer, int) -> int.
        int hooked = 0;
        Set<Class<?>> seen = new LinkedHashSet<>();
        for (Method getter : getters) {
            Class<?> config = getter.getDeclaringClass();
            boolean isConfig = false;
            for (Method reader : config.getDeclaredMethods()) {
                if (!isConfigReader(reader, config)) continue;
                isConfig = true;
                if (seen.contains(config)) continue;
                reader.setAccessible(true);
                hookReader(reader);
                hooked++;
            }
            seen.add(config);
            // Precompiled callers may contain inlined copies of the reader.
            if (isConfig) module.deoptimize(getter);
        }
        if (hooked == 0) throw new NoSuchMethodException("WhatsApp config reader not found");
        module.deoptimize(updater);
        module.info("Active: WhatsApp chat limit 7 -> " + CHAT_LIMIT
                + " (" + hooked + " config readers)");
    }

    private static boolean isConfigReader(Method m, Class<?> config) {
        Class<?>[] p = m.getParameterTypes();
        return Modifier.isStatic(m.getModifiers())
                && m.getReturnType() == int.class
                && p.length == 4
                && p[1] == config
                && p[2] == Integer.class
                && p[3] == int.class;
    }

    private void hookReader(Method reader) {
        module.hook(reader).intercept(chain -> {
            Object result = chain.proceed();
            if ((int) chain.getArg(3) == CHAT_LIMIT_CONFIG && (int) result < CHAT_LIMIT) {
                return CHAT_LIMIT;
            }
            return result;
        });
    }
}
