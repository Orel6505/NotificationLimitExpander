package com.orel6505.notificationlimitexpander;

import android.view.View;
import android.view.View.MeasureSpec;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Raises the number of rows NotificationChildrenContainer shows in an expanded group.
 *
 * <p>The limit is a compile-time constant, so changing the field does nothing. Instead, the method
 * that picks the visible count is adjusted, and the three loops that use the constant directly
 * (measure, layout, max height) are continued from row 9 after the original has handled the
 * first 8.
 */
final class ContainerHooks {
    private static final String CONTAINER =
            "com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer";
    private static final String ROW =
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow";

    private final MainModule module;

    private Field attachedChildren;
    private Field dividers;
    private Field dividerHeight;
    private Field realHeight;
    private Method isBundle;
    private Field bundleHeader;
    private Method setMeasuredDimension;

    ContainerHooks(MainModule module) {
        this.module = module;
    }

    void install(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> container = Class.forName(CONTAINER, false, loader);
        Class<?> row = Class.forName(ROW, false, loader);

        // Resolve everything before hooking, so a mismatch leaves SystemUI untouched.
        attachedChildren = Reflect.requireField(container, "mAttachedChildren");
        dividers = Reflect.requireField(container, "mDividers");
        dividerHeight = Reflect.requireField(container, "mDividerHeight");
        realHeight = Reflect.requireField(container, "mRealHeight");
        isBundle = Reflect.findMethod(container, "isBundle");
        bundleHeader = Reflect.findField(container, "mBundleHeaderView");
        setMeasuredDimension = Reflect.requireMethod(
                View.class, "setMeasuredDimension", int.class, int.class);
        Method maxVisible = Reflect.requireMethod(
                container, "getMaxAllowedVisibleChildren", boolean.class);
        Method onMeasure = container.getDeclaredMethod("onMeasure", int.class, int.class);
        Method onLayout = container.getDeclaredMethod("onLayout",
                boolean.class, int.class, int.class, int.class, int.class);
        Method maxContentHeight = Reflect.findMethod(container, "getMaxContentHeight");

        hookMeasure(onMeasure, Reflect.findMethod(row, "setSingleLineWidthIndention", int.class));
        hookLayout(onLayout);
        if (maxContentHeight != null) {
            hookMaxContentHeight(maxContentHeight, container, row);
        } else {
            module.info("getMaxContentHeight not found; swipe-to-expand may be slightly off");
        }

        module.hook(maxVisible).intercept(chain -> {
            Object result = chain.proceed();
            return Integer.valueOf(MainModule.STOCK_LIMIT).equals(result)
                    ? (Object) MainModule.NEW_LIMIT : result;
        });

        // Precompiled callers may contain an inlined copy of the method hooked above.
        for (String caller : new String[] {
                "getMaxAllowedVisibleChildren", "getIntrinsicHeight", "updateState"}) {
            for (Method m : Reflect.declaredMethods(container, caller)) {
                if (!m.equals(maxVisible)) module.deoptimize(m);
            }
        }
    }

    private void hookMeasure(Method onMeasure, Method setIndention) {
        module.hook(onMeasure).intercept(chain -> {
            Object result = chain.proceed();
            try {
                View self = (View) chain.getThisObject();
                List<?> children = children(self);
                int end = extendedEnd(self, children);
                if (end <= MainModule.STOCK_LIMIT) return result;

                int widthSpec = (int) chain.getArg(0);
                int heightSpec = (int) chain.getArg(1);
                int mode = MeasureSpec.getMode(heightSpec);
                int size = MeasureSpec.getSize(heightSpec);
                int childHeightSpec = mode == MeasureSpec.UNSPECIFIED ? heightSpec
                        : MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST);
                int divider = dividerHeight.getInt(self);
                int dividerSpec = MeasureSpec.makeMeasureSpec(divider, MeasureSpec.EXACTLY);
                List<?> dividerViews = (List<?>) dividers.get(self);

                int height = realHeight.getInt(self);
                for (int i = MainModule.STOCK_LIMIT; i < end; i++) {
                    View child = (View) children.get(i);
                    if (setIndention != null) setIndention.invoke(child, 0);
                    child.measure(widthSpec, childHeightSpec);
                    ((View) dividerViews.get(i)).measure(widthSpec, dividerSpec);
                    if (child.getVisibility() != View.GONE) {
                        height += child.getMeasuredHeight() + divider;
                    }
                }
                realHeight.setInt(self, height);
                setMeasuredDimension.invoke(self, self.getMeasuredWidth(),
                        mode == MeasureSpec.UNSPECIFIED ? height : Math.min(height, size));
            } catch (Throwable t) {
                module.error("onMeasure extension failed", t);
            }
            return result;
        });
    }

    private void hookLayout(Method onLayout) {
        module.hook(onLayout).intercept(chain -> {
            Object result = chain.proceed();
            try {
                View self = (View) chain.getThisObject();
                List<?> children = children(self);
                int end = extendedEnd(self, children);
                if (end <= MainModule.STOCK_LIMIT) return result;

                int divider = dividerHeight.getInt(self);
                List<?> dividerViews = (List<?>) dividers.get(self);
                for (int i = MainModule.STOCK_LIMIT; i < end; i++) {
                    View child = (View) children.get(i);
                    child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
                    ((View) dividerViews.get(i)).layout(0, 0, self.getWidth(), divider);
                }
            } catch (Throwable t) {
                module.error("onLayout extension failed", t);
            }
            return result;
        });
    }

    private void hookMaxContentHeight(Method method, Class<?> container, Class<?> row) {
        Method lowPriority = Reflect.findMethod(container, "showingAsLowPriority");
        Method isExpanded = Reflect.findMethod(row, "isExpanded", boolean.class);
        Method maxExpandHeight = Reflect.findMethod(row, "getMaxExpandHeight");
        Method showingLayout = Reflect.findMethod(row, "getShowingLayout");
        Method minHeight = showingLayout == null ? null : Reflect.findMethod(
                showingLayout.getReturnType(), "getMinHeight", boolean.class);
        boolean exact = isExpanded != null && maxExpandHeight != null && minHeight != null;

        module.hook(method).intercept(chain -> {
            Object result = chain.proceed();
            try {
                View self = (View) chain.getThisObject();
                List<?> children = children(self);
                int end = extendedEnd(self, children);
                if (end <= MainModule.STOCK_LIMIT
                        || (lowPriority != null && (boolean) lowPriority.invoke(self))) {
                    return result;
                }
                int height = (int) result;
                int divider = dividerHeight.getInt(self);
                for (int i = MainModule.STOCK_LIMIT; i < end; i++) {
                    View child = (View) children.get(i);
                    int childHeight;
                    if (!exact) {
                        childHeight = child.getMeasuredHeight();
                    } else if ((boolean) isExpanded.invoke(child, true)) {
                        childHeight = (int) maxExpandHeight.invoke(child);
                    } else {
                        childHeight = (int) minHeight.invoke(showingLayout.invoke(child), true);
                    }
                    height += childHeight + divider;
                }
                return height;
            } catch (Throwable t) {
                module.error("getMaxContentHeight extension failed", t);
                return result;
            }
        });
    }

    private List<?> children(View container) throws IllegalAccessException {
        return (List<?>) attachedChildren.get(container);
    }

    /** End index for the extra rows, or 0 when the original code already handled everything. */
    private int extendedEnd(View container, List<?> children)
            throws ReflectiveOperationException {
        if (children.size() <= MainModule.STOCK_LIMIT) return 0;
        // Android 17 bundles already allow 50 rows, so the original loops covered them.
        if (isBundle != null) {
            if ((boolean) isBundle.invoke(container)) return 0;
        } else if (bundleHeader != null && bundleHeader.get(container) != null) {
            return 0;
        }
        return Math.min(children.size(), MainModule.NEW_LIMIT);
    }
}
