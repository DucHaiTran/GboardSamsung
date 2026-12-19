package dev.jason.gboardpatches.extension.secondtoolbar;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persistent Second Toolbar Row mounted inside Gboard's vertical KeyboardHolder
 * (above or below {@code keyboard_header_view_holder}) so user-chosen Gboard toolbar buttons
 * stay accessible even while the primary toolbar turns into candidate suggestions during typing.
 */
public final class GboardSecondToolbarRuntime {
    static final String TOOLBAR_TAG = "gboard-second-toolbar-row";
    private static final String COLLAPSE_TAG = "gboard-second-toolbar-collapse";
    static final String SURFACE_TAG = "gboard-second-toolbar-surface.keyboard-header-area";
    static final String BUTTONS_CONTAINER_TAG = "gboard-second-toolbar-buttons";
    private static final String HEADER_HOLDER_ENTRY_NAME = "keyboard_header_view_holder";
    private static final String HEADER_AREA_TAG_MARKER = ".keyboard-header-area";
    private static final String ACCESS_POINT_ICON_TAG_MARKER = ".icon.for-access-point-icon";
    private static final int DEFAULT_BAR_HEIGHT_DP = 44;
    private static final int MIN_BASE_BAR_HEIGHT_DP = 36;
    private static final int MAX_BASE_BAR_HEIGHT_DP = 56;
    private static final int MIN_CUSTOM_BAR_HEIGHT_DP = 14;
    private static final int MAX_CUSTOM_BAR_HEIGHT_DP = 72;
    private static final float FALLBACK_ICON_TO_BAR_HEIGHT_RATIO = 0.50f;
    private static final int MIN_FALLBACK_ICON_SIZE_DP = 20;
    private static final int MAX_FALLBACK_ICON_SIZE_DP = 24;
    private static final int MIN_OFFICIAL_ICON_SIZE_DP = 16;
    private static final int MAX_OFFICIAL_ICON_SIZE_DP = 32;
    private static final int MIN_CUSTOM_ICON_SIZE_DP = 10;
    private static final int MAX_CUSTOM_ICON_SIZE_DP = 44;
    private static final int SCROLL_BUTTON_WIDTH_DP = 51;
    private static final int EVEN_DISTRIBUTE_MAX_BUTTONS = 7;
    private static final int MAX_ATTACH_RETRIES = 3;
    private static final long RETRY_DELAY_MS = 140L;
    private static final long[] BUTTON_REFRESH_STEP_DELAYS_MS = {150L, 250L, 500L, 900L};

    private static final Object LOCK = new Object();
    private static final Object CALLBACK_TOKEN = new Object();
    private static volatile Handler mainHandler;
    private static volatile ToolbarHost toolbarHost;
    private static volatile int cachedHeaderHolderId;
    private static volatile HeaderAlignment cachedHeaderAlignment;
    private static volatile int cachedOfficialIconSizePx;
    private static volatile float cachedOfficialIconDensity = -1f;
    private static volatile Integer cachedIconTintColor;
    private static volatile int cachedIconTintUiMode = -1;
    private static long sessionGeneration;
    private static WeakReference<InputMethodService> activeService = new WeakReference<>(null);
    private static WeakReference<EditorInfo> activeEditor = new WeakReference<>(null);
    private static WeakReference<View> activeBar = new WeakReference<>(null);
    private static WeakReference<View> activeHeaderHolder = new WeakReference<>(null);
    private static ToolbarState activeState;
    private static String activeButtonSignature = "";
    private static WeakReference<View> observedHeaderHolder = new WeakReference<>(null);
    private static View.OnLayoutChangeListener headerLayoutListener;

    public interface ToolbarHost {
        ToolbarState loadState(Context context);

        boolean triggerButton(InputMethodService service, String token);

        /** Gboard's icon for an access point, or null when the catalog has not got it. */
        default Drawable findIcon(Context context, String token) {
            return null;
        }

        default void maybeSyncCatalog(Context context) {
        }

        default void setEnabled(Context context, boolean enabled) {
        }
    }

    public static final class ToolbarButton {
        public final String token;
        public final String label;
        public final Drawable icon;
        public final boolean disabled;

        public ToolbarButton(String token, String label, Drawable icon, boolean disabled) {
            this.token = token != null ? token.trim() : "";
            String cleanLabel = label != null ? label.trim() : "";
            this.label = cleanLabel.isEmpty() ? this.token : cleanLabel;
            this.icon = icon;
            this.disabled = disabled;
        }
    }

    public static final class ToolbarState {
        public final boolean enabled;
        public final boolean positionAbove;
        public final String alignment;
        public final int iconScalePercent;
        public final int rowHeightPercent;
        public final boolean catalogReady;
        public final int expectedButtonCount;
        public final List<ToolbarButton> buttons;

        public ToolbarState(
                boolean enabled,
                boolean positionAbove,
                boolean catalogReady,
                List<ToolbarButton> buttons) {
            this(
                    enabled,
                    positionAbove,
                    GboardSecondToolbarConfig.DEFAULT_ALIGNMENT,
                    GboardSecondToolbarConfig.DEFAULT_ICON_SCALE_PERCENT,
                    GboardSecondToolbarConfig.DEFAULT_ROW_HEIGHT_PERCENT,
                    catalogReady,
                    buttons);
        }

        public ToolbarState(
                boolean enabled,
                boolean positionAbove,
                String alignment,
                int iconScalePercent,
                int rowHeightPercent,
                boolean catalogReady,
                List<ToolbarButton> buttons) {
            this(
                    enabled,
                    positionAbove,
                    alignment,
                    iconScalePercent,
                    rowHeightPercent,
                    catalogReady,
                    buttons == null ? 0 : buttons.size(),
                    buttons);
        }

        public ToolbarState(
                boolean enabled,
                boolean positionAbove,
                String alignment,
                int iconScalePercent,
                int rowHeightPercent,
                boolean catalogReady,
                int expectedButtonCount,
                List<ToolbarButton> buttons) {
            this.enabled = enabled;
            this.positionAbove = positionAbove;
            this.alignment = GboardSecondToolbarConfig.sanitizeAlignment(alignment);
            this.iconScalePercent =
                    GboardSecondToolbarConfig.sanitizeIconScalePercent(iconScalePercent);
            this.rowHeightPercent =
                    GboardSecondToolbarConfig.sanitizeRowHeightPercent(rowHeightPercent);
            this.catalogReady = catalogReady;
            this.buttons = buttons == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(buttons));
            this.expectedButtonCount = Math.max(this.buttons.size(), expectedButtonCount);
        }
    }

    private GboardSecondToolbarRuntime() {
    }

    public static void setToolbarHost(ToolbarHost host) {
        toolbarHost = host;
    }

    public static void onInputViewStarted(Object receiver) {
        runSafely(() -> {
            long generation;
            InputMethodService service;
            EditorInfo editor;
            synchronized (LOCK) {
                sessionGeneration++;
                generation = sessionGeneration;
                if (receiver instanceof InputMethodService ims) {
                    service = ims;
                    editor = ims.getCurrentInputEditorInfo();
                    activeService = new WeakReference<>(ims);
                    activeEditor = new WeakReference<>(editor);
                } else {
                    service = null;
                    editor = null;
                    activeService.clear();
                    activeEditor.clear();
                }
            }
            if (service == null || editor == null) {
                detach(generation);
                return;
            }
            cancelPendingCallbacks();
            if (Looper.myLooper() == Looper.getMainLooper()) {
                attachIfReady(service, editor, generation, 0);
            } else {
                postToMain(() -> attachIfReady(service, editor, generation, 0), 0L);
            }
        });
    }

    public static void onSessionEnded() {
        runSafely(() -> {
            long generation;
            synchronized (LOCK) {
                sessionGeneration++;
                generation = sessionGeneration;
                activeService.clear();
                activeEditor.clear();
            }
            cancelPendingCallbacks();
            detach(generation);
        });
    }

    /**
     * Instantly toggles the Second Toolbar Row on the currently visible keyboard without
     * requiring the user to close or reopen Gboard.
     */
    public static boolean toggleLive() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return toggleLiveOnMain();
        }
        postToMain(GboardSecondToolbarRuntime::toggleLiveOnMain, 0L);
        return true;
    }

    private static boolean toggleLiveOnMain() {
        try {
            InputMethodService service;
            EditorInfo editor;
            long generation;
            synchronized (LOCK) {
                service = activeService.get();
                editor = activeEditor.get();
                sessionGeneration++;
                generation = sessionGeneration;
            }
            cancelPendingCallbacks();
            if (service == null || editor == null
                    || service.getCurrentInputEditorInfo() != editor) {
                return false;
            }
            ToolbarHost host = toolbarHost;
            if (host == null) {
                return false;
            }
            if (isAttached()) {
                host.setEnabled(service, false);
                detachNow();
                return true;
            }
            ToolbarState currentState = host.loadState(service);
            if (currentState != null && currentState.enabled && currentState.buttons.isEmpty()
                    && currentState.catalogReady) {
                // Already enabled with an empty button list: allow turning OFF instead of getting stuck.
                host.setEnabled(service, false);
                detachNow();
                return true;
            }
            host.setEnabled(service, true);
            attachIfReady(service, editor, generation, 0);
            return isAttached();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isAttached() {
        View current;
        synchronized (LOCK) {
            current = activeBar.get();
        }
        return current != null && current.getParent() != null;
    }

    static void attachIfReady(
            InputMethodService service,
            EditorInfo editor,
            long expectedGeneration,
            int attempt) {
        try {
            if (!isSessionStillValid(service, editor, expectedGeneration)) {
                return;
            }
            ToolbarHost host = toolbarHost;
            if (host == null) {
                detachNow();
                return;
            }
            SurfaceWatcher.watch(service);
            HeaderKeys.install(service);
            ToolbarState state = host.loadState(service);
            if (state == null || !state.enabled) {
                detachNow();
                // Still allow throttled catalog sync once per process so the editor has a catalog.
                host.maybeSyncCatalog(service);
                return;
            }
            host.maybeSyncCatalog(service);
            if (state.buttons.isEmpty()) {
                if ((!state.catalogReady || state.expectedButtonCount > 0)
                        && attempt < MAX_ATTACH_RETRIES) {
                    scheduleRetry(service, editor, expectedGeneration, attempt + 1);
                } else {
                    detachNow();
                }
                return;
            }
            HeaderMountTarget target = resolveHeaderMountTarget(service);
            if (target == null) {
                if (attempt < MAX_ATTACH_RETRIES) {
                    scheduleRetry(service, editor, expectedGeneration, attempt + 1);
                } else {
                    detachNow();
                }
                return;
            }
            detachNow();
            removeTaggedChildren(target.keyboardHolder);
            HeaderMetrics metrics = measureHeaderMetrics(
                    target.keyboardHolder.getContext(),
                    target.headerHolder,
                    state.iconScalePercent,
                    state.rowHeightPercent);
            View bar = buildToolbarView(
                    target.keyboardHolder.getContext(),
                    service,
                    editor,
                    expectedGeneration,
                    state,
                    metrics,
                    host);
            int headerIndex = target.keyboardHolder.indexOfChild(target.headerHolder);
            if (headerIndex < 0) {
                headerIndex = 0;
            }
            int insertIndex = state.positionAbove ? headerIndex : headerIndex + 1;
            insertIndex = Math.max(0, Math.min(insertIndex, target.keyboardHolder.getChildCount()));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    metrics.barHeightPx);
            target.keyboardHolder.addView(bar, insertIndex, params);
            String signature = buttonStateSignature(state);
            synchronized (LOCK) {
                activeBar = new WeakReference<>(bar);
                activeHeaderHolder = new WeakReference<>(target.headerHolder);
                activeState = state;
                activeButtonSignature = signature;
            }
            syncHeaderAppearance(bar, target.headerHolder, state);
            if (state.positionAbove) {
                final View holderToHide = target.headerHolder;
                // After the first appearance sync, which still reads Gboard's own icons.
                postToMain(() -> {
                    if (isSessionStillValid(service, editor, expectedGeneration)
                            && bar.getParent() == target.keyboardHolder) {
                        hidePrimaryAccessPoints(holderToHide);
                    }
                }, 0L);
            }
            HeaderKeys.setRowShown(true);
            installHeaderLayoutObserver(bar, target.headerHolder, service, editor, expectedGeneration, state);
            postToMain(() -> {
                if (isSessionStillValid(service, editor, expectedGeneration)
                        && bar.getParent() == target.keyboardHolder) {
                    ToolbarState current = currentActiveState();
                    boolean fullySynced = syncHeaderAppearance(
                            bar, target.headerHolder, current != null ? current : state);
                    if (!fullySynced) {
                        postToMain(() -> {
                            if (isSessionStillValid(service, editor, expectedGeneration)
                                    && bar.getParent() == target.keyboardHolder) {
                                ToolbarState latest = currentActiveState();
                                syncHeaderAppearance(
                                        bar, target.headerHolder, latest != null ? latest : state);
                            }
                        }, 120L);
                    }
                }
            }, 0L);
            if (needsButtonRefresh(state)) {
                scheduleButtonRefresh(service, editor, expectedGeneration, 0);
            }
        } catch (Throwable ignored) {
            detachNow();
        }
    }

    static boolean needsButtonRefresh(ToolbarState state) {
        if (state == null || !state.enabled) {
            return false;
        }
        if (!state.catalogReady || state.buttons.size() < state.expectedButtonCount) {
            return true;
        }
        for (ToolbarButton button : state.buttons) {
            if (button.disabled) {
                return true;
            }
        }
        return false;
    }

    static String buttonStateSignature(ToolbarState state) {
        if (state == null || state.buttons.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(state.buttons.size() * 28);
        for (ToolbarButton button : state.buttons) {
            sb.append(button.token)
                    .append(':')
                    .append(button.disabled ? '0' : '1')
                    .append(':')
                    .append(button.icon != null ? 'i' : 't')
                    .append(':')
                    .append(button.label)
                    .append('|');
        }
        return sb.toString();
    }

    private static ToolbarState currentActiveState() {
        synchronized (LOCK) {
            return activeState;
        }
    }

    private static void scheduleButtonRefresh(
            InputMethodService service,
            EditorInfo editor,
            long expectedGeneration,
            int stepIndex) {
        if (stepIndex < 0 || stepIndex >= BUTTON_REFRESH_STEP_DELAYS_MS.length) {
            return;
        }
        long delayMs = BUTTON_REFRESH_STEP_DELAYS_MS[stepIndex];
        postToMain(() -> {
            if (!isSessionStillValid(service, editor, expectedGeneration)) {
                return;
            }
            ToolbarState current = currentActiveState();
            if (!needsButtonRefresh(current)) {
                return;
            }
            ToolbarState latest = refreshMountedToolbarIfChanged(
                    service, editor, expectedGeneration);
            if (latest != null
                    && needsButtonRefresh(latest)
                    && stepIndex + 1 < BUTTON_REFRESH_STEP_DELAYS_MS.length) {
                scheduleButtonRefresh(service, editor, expectedGeneration, stepIndex + 1);
            }
        }, delayMs);
    }

    private static ToolbarState refreshMountedToolbarIfChanged(
            InputMethodService service,
            EditorInfo editor,
            long expectedGeneration) {
        if (!isSessionStillValid(service, editor, expectedGeneration)) {
            return null;
        }
        View bar;
        View headerHolder;
        ToolbarState previousState;
        String previousSignature;
        synchronized (LOCK) {
            bar = activeBar.get();
            headerHolder = activeHeaderHolder.get();
            previousState = activeState;
            previousSignature = activeButtonSignature;
        }
        if (bar == null || bar.getParent() == null || previousState == null) {
            return null;
        }
        ToolbarHost host = toolbarHost;
        if (host == null) {
            return null;
        }
        ToolbarState nextState;
        try {
            nextState = host.loadState(service);
        } catch (Throwable ignored) {
            return previousState;
        }
        if (nextState == null || !nextState.enabled) {
            detachNow();
            return null;
        }
        try {
            host.maybeSyncCatalog(service);
        } catch (Throwable ignored) {
        }
        if (nextState.buttons.isEmpty()) {
            return previousState;
        }
        if (nextState.positionAbove != previousState.positionAbove) {
            attachIfReady(service, editor, expectedGeneration, 0);
            // attachIfReady already replaces the bar and schedules its own refresh if needed.
            return null;
        }
        if (!isSessionStillValid(service, editor, expectedGeneration)) {
            return null;
        }
        String nextSignature = buttonStateSignature(nextState);
        boolean styleChanged = !nextState.alignment.equals(previousState.alignment)
                || nextState.iconScalePercent != previousState.iconScalePercent
                || nextState.rowHeightPercent != previousState.rowHeightPercent;
        synchronized (LOCK) {
            if (sessionGeneration != expectedGeneration || activeBar.get() != bar) {
                return null;
            }
            activeState = nextState;
            activeButtonSignature = nextSignature;
        }
        if (!nextSignature.equals(previousSignature)) {
            updateMountedToolbarButtons(
                    bar,
                    headerHolder,
                    service,
                    editor,
                    expectedGeneration,
                    nextState,
                    host);
        } else if (styleChanged && headerHolder != null) {
            syncHeaderAppearance(bar, headerHolder, nextState);
        }
        return nextState;
    }

    private static void updateMountedToolbarButtons(
            View bar,
            View headerHolder,
            InputMethodService service,
            EditorInfo expectedEditor,
            long expectedGeneration,
            ToolbarState nextState,
            ToolbarHost host) {
        if (bar == null || bar.getParent() == null || nextState == null) {
            return;
        }
        View surface = bar.findViewWithTag(SURFACE_TAG);
        View container = bar.findViewWithTag(BUTTONS_CONTAINER_TAG);
        if (!(container instanceof LinearLayout buttonsRow)) {
            return;
        }
        HorizontalScrollView scrollView =
                surface instanceof HorizontalScrollView hsv ? hsv : null;
        HeaderMetrics metrics = measureHeaderMetrics(
                bar.getContext(),
                headerHolder,
                nextState.iconScalePercent,
                nextState.rowHeightPercent);
        populateButtonsRow(
                bar.getContext(),
                scrollView,
                buttonsRow,
                service,
                expectedEditor,
                expectedGeneration,
                nextState,
                metrics,
                host);
        if (headerHolder != null) {
            syncHeaderAppearance(bar, headerHolder, nextState);
        } else {
            applyHeaderMetrics(bar, metrics);
        }
    }

    private static void installHeaderLayoutObserver(
            View bar,
            View headerHolder,
            InputMethodService service,
            EditorInfo editor,
            long expectedGeneration,
            ToolbarState state) {
        detachHeaderLayoutObserver();
        if (headerHolder == null) {
            return;
        }
        View.OnLayoutChangeListener listener = (v, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> runSafely(() -> {
            int newW = right - left;
            int oldW = oldRight - oldLeft;
            int newH = bottom - top;
            int oldH = oldBottom - oldTop;
            if ((newW == oldW && newH == oldH) || newW <= 0) {
                return;
            }
            if (!isSessionStillValid(service, editor, expectedGeneration)
                    || bar.getParent() == null) {
                detachHeaderLayoutObserver();
                return;
            }
            ToolbarState current = currentActiveState();
            if (needsButtonRefresh(current)) {
                ToolbarState refreshed = refreshMountedToolbarIfChanged(
                        service, editor, expectedGeneration);
                if (refreshed != null) {
                    current = refreshed;
                }
            }
            if (bar.getParent() != null) {
                syncHeaderAppearance(bar, v, current != null ? current : state);
            }
        });
        headerHolder.addOnLayoutChangeListener(listener);
        synchronized (LOCK) {
            observedHeaderHolder = new WeakReference<>(headerHolder);
            headerLayoutListener = listener;
        }
    }

    private static void detachHeaderLayoutObserver() {
        View holder;
        View.OnLayoutChangeListener listener;
        synchronized (LOCK) {
            holder = observedHeaderHolder.get();
            listener = headerLayoutListener;
            observedHeaderHolder.clear();
            headerLayoutListener = null;
        }
        if (holder != null && listener != null) {
            try {
                holder.removeOnLayoutChangeListener(listener);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void scheduleRetry(
            InputMethodService service,
            EditorInfo editor,
            long expectedGeneration,
            int nextAttempt) {
        long delayMs = nextAttempt == 1 ? 0L : RETRY_DELAY_MS * nextAttempt;
        postToMain(() -> attachIfReady(service, editor, expectedGeneration, nextAttempt), delayMs);
    }

    private static void detach(long expectedGeneration) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            detachIfGenerationMatches(expectedGeneration);
        } else {
            postToMain(() -> detachIfGenerationMatches(expectedGeneration), 0L);
        }
    }

    private static void detachIfGenerationMatches(long expectedGeneration) {
        synchronized (LOCK) {
            if (sessionGeneration != expectedGeneration) {
                return;
            }
        }
        detachNow();
    }

    private static void detachNow() {
        cancelPendingCallbacks();
        restorePrimaryAccessPoints();
        HeaderKeys.setRowShown(false);
        detachHeaderLayoutObserver();
        View current;
        synchronized (LOCK) {
            current = activeBar.get();
            activeBar.clear();
            activeHeaderHolder.clear();
            activeState = null;
            activeButtonSignature = "";
        }
        if (current != null) {
            ViewParent parent = current.getParent();
            if (parent instanceof ViewGroup group) {
                group.removeView(current);
                group.requestLayout();
            }
        }
    }

    static HeaderMountTarget resolveHeaderMountTarget(InputMethodService service) {
        if (service == null) {
            return null;
        }
        try {
            Dialog dialog = service.getWindow();
            if (dialog == null) {
                return null;
            }
            Window window = dialog.getWindow();
            if (window == null) {
                return null;
            }
            View decorView = window.getDecorView();
            if (decorView == null) {
                return null;
            }
            HeaderMountTarget shown = resolveShownMountTarget(decorView);
            if (shown != null) {
                return shown;
            }
            View root = decorView.findViewById(android.R.id.inputArea);
            if (root == null) {
                root = decorView;
            }
            return toMountTarget(findHeaderHolder(root));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static HeaderMountTarget toMountTarget(View headerHolder) {
        if (headerHolder == null
                || !(headerHolder.getParent() instanceof LinearLayout keyboardHolder)
                || keyboardHolder.getOrientation() != LinearLayout.VERTICAL) {
            return null;
        }
        return new HeaderMountTarget(keyboardHolder, headerHolder);
    }

    /**
     * The keyboard the user sees right now. The floating keyboard has its own header holder,
     * outside the input area: Gboard puts it either in an overlay of the IME window or in a popup
     * window, while the docked holders stay behind, GONE. Null before the first layout.
     */
    private static HeaderMountTarget resolveShownMountTarget(View imeDecorView) {
        HeaderMountTarget inImeWindow = shownMountTarget(imeDecorView);
        if (inImeWindow != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return inImeWindow;
        }
        for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
            if (root == null || root == imeDecorView || !root.isShown()) {
                continue;
            }
            // Activities (e.g. Gboard's settings with its keyboard preview) are not the keyboard.
            if (root.getLayoutParams() instanceof WindowManager.LayoutParams params
                    && params.type <= WindowManager.LayoutParams.LAST_APPLICATION_WINDOW) {
                continue;
            }
            HeaderMountTarget target = shownMountTarget(root);
            if (target != null) {
                return target;
            }
        }
        return null;
    }

    private static HeaderMountTarget shownMountTarget(View root) {
        HeaderMountTarget target = toMountTarget(findHeaderHolderRecursive(root, true, 0));
        // A holder with only the header (no keys below it) is not a keyboard.
        return target != null && target.headerHolder.isShown()
                && target.headerHolder.getWidth() > 0
                && target.keyboardHolder.getHeight() > target.headerHolder.getHeight() * 3
                ? target
                : null;
    }

    /**
     * Follows the keyboard when it moves between the docked and the floating holder.
     * Gboard switches without starting a new input view, so nothing else would re-mount the row.
     */
    private static final class SurfaceWatcher {
        private static final long[] SETTLE_DELAYS_MS = {32L, 250L, 700L};

        private static ViewTreeObserver decorObserver;
        private static WeakReference<View> mountedHolder = new WeakReference<>(null);
        private static ViewTreeObserver mountedObserver;
        private static final Runnable CHECK = () -> runSafely(SurfaceWatcher::check);
        private static final ViewTreeObserver.OnGlobalLayoutListener LAYOUT_LISTENER =
                SurfaceWatcher::scheduleChecks;
        private static final View.OnAttachStateChangeListener ATTACH_LISTENER =
                new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View view) {
                        scheduleChecks();
                    }

                    @Override
                    public void onViewDetachedFromWindow(View view) {
                        scheduleChecks();
                    }
                };

        private SurfaceWatcher() {
        }

        static void watch(InputMethodService service) {
            try {
                Dialog dialog = service.getWindow();
                Window window = dialog != null ? dialog.getWindow() : null;
                if (window == null) {
                    return;
                }
                ViewTreeObserver observer = window.getDecorView().getViewTreeObserver();
                if (observer != decorObserver || !observer.isAlive()) {
                    if (decorObserver != null && decorObserver.isAlive()) {
                        decorObserver.removeOnGlobalLayoutListener(LAYOUT_LISTENER);
                    }
                    observer.addOnGlobalLayoutListener(LAYOUT_LISTENER);
                    decorObserver = observer;
                }
                remember(resolveHeaderMountTarget(service));
                scheduleChecks();
            } catch (Throwable ignored) {
            }
        }

        private static void remember(HeaderMountTarget target) {
            View previous = mountedHolder.get();
            View holder = target != null ? target.headerHolder : null;
            if (previous != holder) {
                if (previous != null) {
                    previous.removeOnAttachStateChangeListener(ATTACH_LISTENER);
                }
                if (holder != null) {
                    holder.addOnAttachStateChangeListener(ATTACH_LISTENER);
                }
                mountedHolder = new WeakReference<>(holder);
            }
            mountedObserver = holder != null ? holder.getViewTreeObserver() : null;
        }

        private static void scheduleChecks() {
            Handler handler = mainHandler();
            if (handler == null) {
                return;
            }
            handler.removeCallbacks(CHECK);
            for (long delayMs : SETTLE_DELAYS_MS) {
                handler.postDelayed(CHECK, delayMs);
            }
        }

        private static void check() {
            InputMethodService service;
            EditorInfo editor;
            long generation;
            synchronized (LOCK) {
                service = activeService.get();
                editor = activeEditor.get();
                generation = sessionGeneration;
            }
            if (service == null || editor == null) {
                return;
            }
            HeaderMountTarget target = resolveHeaderMountTarget(service);
            if (target == null || !target.headerHolder.isShown()) {
                return; // between two surfaces
            }
            if (target.headerHolder == mountedHolder.get()
                    && target.headerHolder.getViewTreeObserver() == mountedObserver) {
                return;
            }
            attachIfReady(service, editor, generation, 0);
        }
    }

    private static View findHeaderHolder(View root) {
        if (root == null) {
            return null;
        }
        int cachedId = cachedHeaderHolderId;
        if (cachedId != 0) {
            View found = root.findViewById(cachedId);
            if (found != null && found.getVisibility() == View.VISIBLE && isHeaderHolderView(found)) {
                return found;
            }
        }
        View visibleMatch = findHeaderHolderRecursive(root, true, 0);
        if (visibleMatch != null) {
            return visibleMatch;
        }
        if (cachedId != 0) {
            View found = root.findViewById(cachedId);
            if (found != null && isHeaderHolderView(found)) {
                return found;
            }
            cachedHeaderHolderId = 0;
        }
        return findHeaderHolderRecursive(root, false, 0);
    }

    private static View findHeaderHolderRecursive(View current, boolean requireVisible, int depth) {
        if (current == null || depth > 40) {
            return null;
        }
        if (requireVisible && current.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (isHeaderHolderView(current)) {
            cachedHeaderHolderId = current.getId();
            return current;
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                View found = findHeaderHolderRecursive(
                        group.getChildAt(index), requireVisible, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean isHeaderHolderView(View view) {
        if (view == null || view.getId() == View.NO_ID) {
            return false;
        }
        try {
            return HEADER_HOLDER_ENTRY_NAME.equals(
                    view.getResources().getResourceEntryName(view.getId()));
        } catch (Resources.NotFoundException ignored) {
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static HeaderMetrics measureHeaderMetrics(Context context, View headerHolder) {
        return measureHeaderMetrics(
                context,
                headerHolder,
                GboardSecondToolbarConfig.DEFAULT_ICON_SCALE_PERCENT,
                GboardSecondToolbarConfig.DEFAULT_ROW_HEIGHT_PERCENT);
    }

    static HeaderMetrics measureHeaderMetrics(
            Context context, View headerHolder, int iconScalePercent, int rowHeightPercent) {
        int baseBarHeightPx = dp(context, DEFAULT_BAR_HEIGHT_DP);
        if (headerHolder != null) {
            int measuredBarHeight = headerHolder.getHeight();
            if (measuredBarHeight <= 0 && headerHolder.getLayoutParams() != null) {
                measuredBarHeight = headerHolder.getLayoutParams().height;
            }
            if (measuredBarHeight > 0) {
                baseBarHeightPx = clamp(
                        measuredBarHeight,
                        dp(context, MIN_BASE_BAR_HEIGHT_DP),
                        dp(context, MAX_BASE_BAR_HEIGHT_DP));
            }
        }
        int baseIconSizePx = resolveBaseIconSizePx(context, headerHolder, baseBarHeightPx);

        int safeRowPct = GboardSecondToolbarConfig.sanitizeRowHeightPercent(rowHeightPercent);
        int safeIconPct = GboardSecondToolbarConfig.sanitizeIconScalePercent(iconScalePercent);
        int iconSizePx = clamp(
                Math.round(baseIconSizePx * (safeIconPct / 100f)),
                dp(context, MIN_CUSTOM_ICON_SIZE_DP),
                dp(context, MAX_CUSTOM_ICON_SIZE_DP));
        // 0% = flush to icon (no extra vertical padding), 100% = native header height, >100% = taller.
        int tightBarHeightPx = Math.max(dp(context, MIN_CUSTOM_BAR_HEIGHT_DP), iconSizePx);
        int referenceBarHeightPx = Math.max(tightBarHeightPx, baseBarHeightPx);
        int rawBarHeightPx;
        if (safeRowPct <= GboardSecondToolbarConfig.DEFAULT_ROW_HEIGHT_PERCENT) {
            rawBarHeightPx = Math.round(
                    tightBarHeightPx
                            + (referenceBarHeightPx - tightBarHeightPx) * (safeRowPct / 100f));
        } else {
            rawBarHeightPx = Math.round(referenceBarHeightPx * (safeRowPct / 100f));
        }
        int barHeightPx = clamp(
                rawBarHeightPx,
                tightBarHeightPx,
                Math.max(tightBarHeightPx, dp(context, MAX_CUSTOM_BAR_HEIGHT_DP)));
        return new HeaderMetrics(barHeightPx, iconSizePx);
    }

    private static int resolveBaseIconSizePx(Context context, View headerHolder, int baseBarHeightPx) {
        float density = context != null ? context.getResources().getDisplayMetrics().density : 1f;
        if (headerHolder != null) {
            int measuredIcon = findOfficialIconSizePx(headerHolder, context);
            if (measuredIcon > 0) {
                int clamped = clamp(
                        measuredIcon,
                        dp(context, MIN_OFFICIAL_ICON_SIZE_DP),
                        dp(context, MAX_OFFICIAL_ICON_SIZE_DP));
                cachedOfficialIconSizePx = clamped;
                cachedOfficialIconDensity = density;
                return clamped;
            }
        }
        if (cachedOfficialIconSizePx > 0 && Math.abs(cachedOfficialIconDensity - density) < 0.01f) {
            return cachedOfficialIconSizePx;
        }
        return clamp(
                Math.round(baseBarHeightPx * FALLBACK_ICON_TO_BAR_HEIGHT_RATIO),
                dp(context, MIN_FALLBACK_ICON_SIZE_DP),
                dp(context, MAX_FALLBACK_ICON_SIZE_DP));
    }

    private static int findOfficialIconSizePx(View root, Context context) {
        int minPx = dp(context, MIN_OFFICIAL_ICON_SIZE_DP);
        int maxPx = dp(context, 34);
        int regularAp = findIconSizeRecursive(root, minPx, maxPx, true, true, 0);
        if (regularAp > 0) {
            return regularAp;
        }
        int anyAp = findIconSizeRecursive(root, minPx, maxPx, true, false, 0);
        if (anyAp > 0) {
            return anyAp;
        }
        return findIconSizeRecursive(root, minPx, maxPx, false, false, 0);
    }

    private static int findIconSizeRecursive(
            View current,
            int minPx,
            int maxPx,
            boolean requireAccessPointTag,
            boolean excludeEntryIcon,
            int depth) {
        if (current == null || depth > 14 || current.getVisibility() != View.VISIBLE) {
            return 0;
        }
        if (current instanceof ImageView imageView && imageView.getDrawable() != null) {
            Object tag = imageView.getTag();
            String tagStr = tag instanceof String s ? s : "";
            boolean hasApTag = tagStr.contains(ACCESS_POINT_ICON_TAG_MARKER);
            boolean isEntry = tagStr.contains(".entry");
            if ((!requireAccessPointTag || hasApTag) && (!excludeEntryIcon || !isEntry)) {
                int visualSize = measureImageViewVisualSizePx(imageView);
                if (visualSize >= minPx && visualSize <= maxPx) {
                    return visualSize;
                }
            }
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                int found = findIconSizeRecursive(
                        group.getChildAt(index),
                        minPx,
                        maxPx,
                        requireAccessPointTag,
                        excludeEntryIcon,
                        depth + 1);
                if (found > 0) {
                    return found;
                }
            }
        }
        return 0;
    }

    private static int measureImageViewVisualSizePx(ImageView imageView) {
        int contentHeight = imageView.getHeight()
                - imageView.getPaddingTop()
                - imageView.getPaddingBottom();
        if (contentHeight <= 0 && imageView.getLayoutParams() != null) {
            int lpHeight = imageView.getLayoutParams().height;
            if (lpHeight > 0) {
                contentHeight = lpHeight
                        - imageView.getPaddingTop()
                        - imageView.getPaddingBottom();
            }
        }
        int contentWidth = imageView.getWidth()
                - imageView.getPaddingLeft()
                - imageView.getPaddingRight();
        if (contentWidth <= 0 && imageView.getLayoutParams() != null) {
            int lpWidth = imageView.getLayoutParams().width;
            if (lpWidth > 0) {
                contentWidth = lpWidth
                        - imageView.getPaddingLeft()
                        - imageView.getPaddingRight();
            }
        }
        int contentSize;
        if (contentHeight > 0 && contentWidth > 0) {
            contentSize = Math.min(contentHeight, contentWidth);
        } else {
            contentSize = Math.max(contentHeight, contentWidth);
        }
        if (contentSize <= 0) {
            return 0;
        }
        ImageView.ScaleType scaleType = imageView.getScaleType();
        if (scaleType == ImageView.ScaleType.CENTER_INSIDE
                || scaleType == ImageView.ScaleType.CENTER) {
            Drawable drawable = imageView.getDrawable();
            if (drawable != null) {
                int intrinsicH = drawable.getIntrinsicHeight();
                int intrinsicW = drawable.getIntrinsicWidth();
                int intrinsicMax = Math.max(intrinsicH, intrinsicW);
                if (intrinsicMax > 0 && intrinsicMax < contentSize) {
                    return intrinsicMax;
                }
            }
        }
        return contentSize;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static boolean syncHeaderAppearance(View toolbarView, View headerHolder, int iconSizePx) {
        if (toolbarView == null || headerHolder == null) {
            return false;
        }
        syncHeaderBackground(toolbarView, headerHolder);
        boolean alignedLive = syncHeaderAlignment(
                toolbarView, headerHolder, iconSizePx, GboardSecondToolbarConfig.DEFAULT_ALIGNMENT);
        boolean tintedLive = syncHeaderIconTint(toolbarView, headerHolder);
        return alignedLive && tintedLive && headerHolder.getWidth() > 0;
    }

    static boolean syncHeaderAppearance(View toolbarView, View headerHolder, ToolbarState state) {
        if (toolbarView == null || headerHolder == null) {
            return false;
        }
        int iconScale = state != null
                ? state.iconScalePercent
                : GboardSecondToolbarConfig.DEFAULT_ICON_SCALE_PERCENT;
        int rowHeightScale = state != null
                ? state.rowHeightPercent
                : GboardSecondToolbarConfig.DEFAULT_ROW_HEIGHT_PERCENT;
        String alignmentMode = state != null
                ? state.alignment
                : GboardSecondToolbarConfig.DEFAULT_ALIGNMENT;
        HeaderMetrics metrics = measureHeaderMetrics(
                toolbarView.getContext(), headerHolder, iconScale, rowHeightScale);
        applyHeaderMetrics(toolbarView, metrics);
        syncHeaderBackground(toolbarView, headerHolder);
        boolean alignedLive = syncHeaderAlignment(
                toolbarView, headerHolder, metrics.iconSizePx, alignmentMode);
        boolean tintedLive = syncHeaderIconTint(toolbarView, headerHolder);
        return alignedLive && tintedLive && headerHolder.getWidth() > 0;
    }

    static void applyHeaderMetrics(View toolbarView, HeaderMetrics metrics) {
        if (toolbarView == null || metrics == null) {
            return;
        }
        Context context = toolbarView.getContext();
        ViewGroup.LayoutParams barLp = toolbarView.getLayoutParams();
        if (barLp != null && barLp.height != metrics.barHeightPx) {
            barLp.height = metrics.barHeightPx;
            toolbarView.setLayoutParams(barLp);
        }
        View container = toolbarView.findViewWithTag(BUTTONS_CONTAINER_TAG);
        if (!(container instanceof ViewGroup buttonsRow)) {
            return;
        }
        int buttonHeight = resolveButtonHeightPx(context, metrics.barHeightPx);
        boolean changed = false;
        for (int index = 0; index < buttonsRow.getChildCount(); index++) {
            View item = buttonsRow.getChildAt(index);
            ViewGroup.LayoutParams itemLp = item.getLayoutParams();
            if (itemLp != null && itemLp.height != buttonHeight) {
                itemLp.height = buttonHeight;
                item.setLayoutParams(itemLp);
                changed = true;
            }
            if (item instanceof ViewGroup itemGroup && itemGroup.getChildCount() > 0) {
                View content = itemGroup.getChildAt(0);
                if (content instanceof ImageView iconView) {
                    ViewGroup.LayoutParams iconLp = iconView.getLayoutParams();
                    if (iconLp != null
                            && (iconLp.width != metrics.iconSizePx
                            || iconLp.height != metrics.iconSizePx)) {
                        iconLp.width = metrics.iconSizePx;
                        iconLp.height = metrics.iconSizePx;
                        iconView.setLayoutParams(iconLp);
                        changed = true;
                    }
                }
            }
        }
        if (changed) {
            buttonsRow.requestLayout();
        }
    }

    private static int resolveButtonHeightPx(Context context, int barHeightPx) {
        return Math.max(dp(context, MIN_CUSTOM_BAR_HEIGHT_DP), barHeightPx);
    }

    private static int resolveRippleRadiusPx(Context context, int buttonHeightPx) {
        return Math.min(dp(context, 18), Math.max(dp(context, 8), buttonHeightPx / 2));
    }

    static void syncHeaderBackground(View toolbarView, View headerHolder) {
        if (toolbarView == null || headerHolder == null) {
            return;
        }
        Resources resources = toolbarView.getResources();
        Drawable holderBackground = cloneDrawable(headerHolder.getBackground(), resources);
        toolbarView.setBackground(holderBackground);

        View surfaceView = toolbarView.findViewWithTag(SURFACE_TAG);
        if (surfaceView != null) {
            Drawable headerAreaSource = findHeaderAreaBackground(headerHolder);
            Drawable headerAreaBackground = cloneDrawable(headerAreaSource, resources);
            if (headerAreaBackground == null && headerAreaSource != null) {
                Integer fallbackColor = extractSolidColor(headerAreaSource);
                if (fallbackColor != null) {
                    ColorDrawable solid = new ColorDrawable(fallbackColor.intValue());
                    solid.setAlpha(headerAreaSource.getAlpha());
                    headerAreaBackground = solid;
                }
            }
            surfaceView.setBackground(headerAreaBackground);
        }
    }

    static boolean syncHeaderAlignment(View toolbarView, View headerHolder, int iconSizePx) {
        return syncHeaderAlignment(
                toolbarView, headerHolder, iconSizePx, GboardSecondToolbarConfig.DEFAULT_ALIGNMENT);
    }

    static boolean syncHeaderAlignment(
            View toolbarView, View headerHolder, int iconSizePx, String alignmentMode) {
        if (toolbarView == null || headerHolder == null) {
            return false;
        }
        String mode = GboardSecondToolbarConfig.sanitizeAlignment(alignmentMode);
        HeaderAlignment live = measureHeaderAlignment(headerHolder);
        HeaderAlignment effective = live;
        if (live != null) {
            cachedHeaderAlignment = live;
        } else {
            HeaderAlignment cached = cachedHeaderAlignment;
            int headerWidth = headerHolder.getWidth();
            if (cached != null && headerWidth > 0 && cached.headerWidthPx == headerWidth) {
                effective = cached;
            }
        }
        if (effective != null) {
            applyHeaderAlignment(toolbarView, effective, iconSizePx, mode);
        } else if (!GboardSecondToolbarConfig.ALIGNMENT_LEFT.equals(mode)) {
            int headerWidth = headerHolder.getWidth();
            int fallbackStep = Math.max(
                    dp(toolbarView.getContext(), SCROLL_BUTTON_WIDTH_DP),
                    iconSizePx + dp(toolbarView.getContext(), 24));
            applyHeaderAlignment(
                    toolbarView,
                    new HeaderAlignment(headerWidth, fallbackStep * 0.5f, fallbackStep),
                    iconSizePx,
                    mode);
        }
        return live != null;
    }

    static HeaderAlignment measureHeaderAlignment(View headerHolder) {
        if (headerHolder == null) {
            return null;
        }
        int headerWidth = headerHolder.getWidth();
        if (headerWidth <= 0) {
            return null;
        }
        Context context = headerHolder.getContext();
        List<Float> rawCenters = new ArrayList<>();
        collectOfficialIconCenters(headerHolder, headerHolder, rawCenters, 0);
        if (rawCenters.size() < 2) {
            return null;
        }
        Collections.sort(rawCenters);
        float minDedupeDistance = dp(context, 16);
        List<Float> centers = new ArrayList<>(rawCenters.size());
        for (float centerX : rawCenters) {
            if (centers.isEmpty()
                    || centerX - centers.get(centers.size() - 1) >= minDedupeDistance) {
                centers.add(centerX);
            }
        }
        if (centers.size() < 2) {
            return null;
        }
        float minStep = dp(context, 32);
        float maxStep = dp(context, 96);
        List<Float> deltas = new ArrayList<>(centers.size() - 1);
        for (int index = 0; index < centers.size() - 1; index++) {
            float delta = centers.get(index + 1) - centers.get(index);
            if (delta >= minStep && delta <= maxStep) {
                deltas.add(delta);
            }
        }
        if (deltas.isEmpty()) {
            return null;
        }
        Collections.sort(deltas);
        float medianStep = deltas.get(deltas.size() / 2);
        int stepPx = Math.max(dp(context, 36), Math.round(medianStep));
        float firstCenterX = centers.get(0);
        // If slot 0 (e.g. the leftmost menu icon) wasn't matched as an ImageView, extrapolate
        // back to column 0 using the exact official pitch so columns still line up 1-to-1.
        while (firstCenterX - stepPx >= stepPx * 0.25f) {
            firstCenterX -= stepPx;
        }
        if (firstCenterX < dp(context, 12) || firstCenterX >= headerWidth) {
            return null;
        }
        return new HeaderAlignment(headerWidth, firstCenterX, stepPx);
    }

    private static void collectOfficialIconCenters(
            View current, View headerHolder, List<Float> outCenters, int depth) {
        if (current == null || depth > 14 || current.getVisibility() != View.VISIBLE) {
            return;
        }
        if (current instanceof ImageView imageView
                && imageView.getDrawable() != null
                && imageView.getWidth() > 0
                && imageView.getHeight() > 0) {
            Object tag = imageView.getTag();
            String tagStr = tag instanceof String s ? s : "";
            if (tagStr.contains(".icon") && !tagStr.contains(".background-icon")) {
                Float centerX = centerXRelativeTo(imageView, headerHolder);
                if (centerX != null && centerX > 0f && centerX < headerHolder.getWidth()) {
                    outCenters.add(centerX);
                }
            }
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                collectOfficialIconCenters(group.getChildAt(index), headerHolder, outCenters, depth + 1);
            }
        }
    }

    private static Float centerXRelativeTo(View view, View ancestor) {
        if (view == null || ancestor == null) {
            return null;
        }
        float x = view.getWidth() * 0.5f;
        View current = view;
        int guard = 0;
        while (current != null && current != ancestor && guard++ < 24) {
            if (current.getVisibility() != View.VISIBLE) {
                return null;
            }
            x += current.getLeft() + current.getTranslationX();
            ViewParent parent = current.getParent();
            current = parent instanceof View parentView ? parentView : null;
        }
        return current == ancestor ? Float.valueOf(x) : null;
    }

    static void applyHeaderAlignment(
            View toolbarView, HeaderAlignment alignment, int iconSizePx) {
        applyHeaderAlignment(
                toolbarView, alignment, iconSizePx, GboardSecondToolbarConfig.DEFAULT_ALIGNMENT);
    }

    static void applyHeaderAlignment(
            View toolbarView, HeaderAlignment alignment, int iconSizePx, String alignmentMode) {
        if (toolbarView == null || alignment == null) {
            return;
        }
        View surface = toolbarView.findViewWithTag(SURFACE_TAG);
        View container = toolbarView.findViewWithTag(BUTTONS_CONTAINER_TAG);
        if (!(container instanceof LinearLayout buttonsRow) || buttonsRow.getChildCount() == 0) {
            return;
        }
        String mode = GboardSecondToolbarConfig.sanitizeAlignment(alignmentMode);
        Context context = toolbarView.getContext();
        int visibleButtons = GboardSecondToolbarConfig.readVisibleButtons(context);
        int fixedWidth = alignment.headerWidthPx > 0
                ? alignment.headerWidthPx
                : (surface != null ? surface.getWidth() : 0);
        if (visibleButtons > 0 && fixedWidth > 0) {
            // The user's count, not the main toolbar's pitch: that many fill the width.
            int step = Math.max(dp(context, 24), fixedWidth / visibleButtons);
            alignment = new HeaderAlignment(fixedWidth, step * 0.5f, step);
            if (GboardSecondToolbarConfig.ALIGNMENT_EVEN.equals(mode)) {
                mode = GboardSecondToolbarConfig.ALIGNMENT_LEFT;
            }
        }
        int stepPx = alignment.stepPx;
        int childCount = buttonsRow.getChildCount();
        int viewportWidth = alignment.headerWidthPx > 0
                ? alignment.headerWidthPx
                : (surface != null ? surface.getWidth() : 0);
        boolean changed = false;

        if (GboardSecondToolbarConfig.ALIGNMENT_CENTER.equals(mode)) {
            boolean fits = viewportWidth <= 0
                    ? childCount <= EVEN_DISTRIBUTE_MAX_BUTTONS
                    : childCount * stepPx <= viewportWidth;
            if (surface instanceof HorizontalScrollView scrollView
                    && scrollView.isFillViewport() != fits) {
                scrollView.setFillViewport(fits);
                changed = true;
            }
            int targetGravity = fits
                    ? Gravity.CENTER
                    : (Gravity.CENTER_VERTICAL | Gravity.START);
            buttonsRow.setGravity(targetGravity);
            int padH = fits ? 0 : dp(context, 4);
            if (buttonsRow.getPaddingStart() != padH || buttonsRow.getPaddingEnd() != padH) {
                buttonsRow.setPaddingRelative(padH, 0, padH, 0);
                changed = true;
            }
            for (int index = 0; index < childCount; index++) {
                View child = buttonsRow.getChildAt(index);
                if (child.getPaddingStart() != 0 || child.getPaddingEnd() != 0) {
                    child.setPaddingRelative(0, 0, 0, 0);
                    changed = true;
                }
                if (updateButtonWidth(child, stepPx)) {
                    changed = true;
                }
            }
            if (changed) {
                buttonsRow.requestLayout();
            }
            return;
        }

        if (GboardSecondToolbarConfig.ALIGNMENT_EVEN.equals(mode)) {
            int padH = dp(context, 4);
            int minSlotWidth = Math.max(dp(context, 44), iconSizePx + dp(context, 16));
            boolean fits = viewportWidth <= 0
                    ? childCount <= EVEN_DISTRIBUTE_MAX_BUTTONS
                    : childCount * minSlotWidth + padH * 2 <= viewportWidth;
            if (surface instanceof HorizontalScrollView scrollView
                    && scrollView.isFillViewport() != fits) {
                scrollView.setFillViewport(fits);
                changed = true;
            }
            buttonsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            if (buttonsRow.getPaddingStart() != padH || buttonsRow.getPaddingEnd() != padH) {
                buttonsRow.setPaddingRelative(padH, 0, padH, 0);
                changed = true;
            }
            for (int index = 0; index < childCount; index++) {
                View child = buttonsRow.getChildAt(index);
                if (child.getPaddingStart() != 0 || child.getPaddingEnd() != 0) {
                    child.setPaddingRelative(0, 0, 0, 0);
                    changed = true;
                }
                if (fits) {
                    if (updateButtonWeight(child, 1f)) {
                        changed = true;
                    }
                } else if (updateButtonWidth(child, stepPx)) {
                    changed = true;
                }
            }
            if (changed) {
                buttonsRow.requestLayout();
            }
            return;
        }

        // ALIGNMENT_LEFT: match primary toolbar columns 1-to-1.
        if (surface instanceof HorizontalScrollView scrollView && scrollView.isFillViewport()) {
            scrollView.setFillViewport(false);
            changed = true;
        }
        buttonsRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        int startOffset = Math.round(alignment.firstCenterX - stepPx * 0.5f);
        if (startOffset >= 0) {
            if (buttonsRow.getPaddingStart() != startOffset
                    || buttonsRow.getPaddingEnd() != startOffset) {
                buttonsRow.setPaddingRelative(startOffset, 0, startOffset, 0);
                changed = true;
            }
            for (int index = 0; index < childCount; index++) {
                View child = buttonsRow.getChildAt(index);
                if (child.getPaddingStart() != 0 || child.getPaddingEnd() != 0) {
                    child.setPaddingRelative(0, 0, 0, 0);
                    changed = true;
                }
                if (updateButtonWidth(child, stepPx)) {
                    changed = true;
                }
            }
        } else {
            int maxShift = Math.max(0, (stepPx - iconSizePx - dp(context, 4)) / 2);
            int shift = Math.min(-startOffset, maxShift);
            if (buttonsRow.getPaddingStart() != 0 || buttonsRow.getPaddingEnd() != 0) {
                buttonsRow.setPaddingRelative(0, 0, 0, 0);
                changed = true;
            }
            for (int index = 0; index < childCount; index++) {
                View child = buttonsRow.getChildAt(index);
                if (index == 0) {
                    if (child.getPaddingStart() != 0 || child.getPaddingEnd() != shift) {
                        child.setPaddingRelative(0, 0, shift, 0);
                        changed = true;
                    }
                    if (updateButtonWidth(child, stepPx - shift)) {
                        changed = true;
                    }
                } else {
                    if (child.getPaddingStart() != 0 || child.getPaddingEnd() != 0) {
                        child.setPaddingRelative(0, 0, 0, 0);
                        changed = true;
                    }
                    if (updateButtonWidth(child, stepPx)) {
                        changed = true;
                    }
                }
            }
        }
        if (changed) {
            buttonsRow.requestLayout();
        }
    }

    private static boolean updateButtonWeight(View child, float weight) {
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams linearLp) {
            if (linearLp.width != 0 || linearLp.weight != weight) {
                linearLp.width = 0;
                linearLp.weight = weight;
                child.setLayoutParams(linearLp);
                return true;
            }
        }
        return false;
    }

    private static boolean updateButtonWidth(View child, int widthPx) {
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams linearLp) {
            if (linearLp.width != widthPx || linearLp.weight != 0f) {
                linearLp.width = widthPx;
                linearLp.weight = 0f;
                child.setLayoutParams(linearLp);
                return true;
            }
        } else if (lp != null && lp.width != widthPx) {
            lp.width = widthPx;
            child.setLayoutParams(lp);
            return true;
        }
        return false;
    }

    static boolean syncHeaderIconTint(View toolbarView, View headerHolder) {
        if (toolbarView == null || headerHolder == null) {
            return false;
        }
        int uiMode = nightUiMode(toolbarView.getContext());
        Integer liveTint = extractOfficialIconTint(headerHolder);
        Integer effectiveTint = liveTint;
        if (liveTint != null) {
            cachedIconTintColor = liveTint;
            cachedIconTintUiMode = uiMode;
        } else if (cachedIconTintUiMode == uiMode) {
            effectiveTint = cachedIconTintColor;
        }
        if (effectiveTint != null) {
            applyToolbarIconTint(toolbarView, effectiveTint.intValue());
        }
        return liveTint != null;
    }

    private static int nightUiMode(Context context) {
        if (context == null) {
            return Configuration.UI_MODE_NIGHT_UNDEFINED;
        }
        return context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }

    static Integer extractOfficialIconTint(View headerHolder) {
        if (headerHolder == null) {
            return null;
        }
        ImageView preferred = findOfficialAccessPointIconView(headerHolder, true, 0);
        if (preferred != null) {
            Integer color = extractImageViewTintColor(preferred);
            if (color != null) {
                return color;
            }
        }
        ImageView fallback = findOfficialAccessPointIconView(headerHolder, false, 0);
        if (fallback != null && fallback != preferred) {
            return extractImageViewTintColor(fallback);
        }
        return null;
    }

    private static ImageView findOfficialAccessPointIconView(
            View current, boolean excludeEntryIcon, int depth) {
        if (current == null || depth > 14 || current.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (current instanceof ImageView imageView && imageView.getDrawable() != null) {
            Object tag = imageView.getTag();
            String tagStr = tag instanceof String s ? s : "";
            if (tagStr.contains(ACCESS_POINT_ICON_TAG_MARKER)
                    && (!excludeEntryIcon
                    || (!tagStr.contains(".entry")
                    && imageView.isEnabled()
                    && imageView.getAlpha() >= 0.85f))) {
                return imageView;
            }
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                ImageView found = findOfficialAccessPointIconView(
                        group.getChildAt(index), excludeEntryIcon, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    static Integer extractImageViewTintColor(ImageView imageView) {
        if (imageView == null) {
            return null;
        }
        ColorStateList tintList = imageView.getImageTintList();
        if (tintList != null) {
            int color = tintList.getColorForState(
                    imageView.getDrawableState(), tintList.getDefaultColor());
            if (Color.alpha(color) >= 32) {
                return Integer.valueOf(color);
            }
        }
        ColorFilter filter = imageView.getColorFilter();
        Drawable drawable = imageView.getDrawable();
        if (filter == null && drawable != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            filter = drawable.getColorFilter();
        }
        if (filter != null) {
            Integer filtered = extractColorFromFilter(filter);
            if (filtered != null) {
                return filtered;
            }
        }
        if (drawable != null) {
            Integer direct = extractSolidColor(drawable);
            if (direct != null && Color.alpha(direct.intValue()) >= 32) {
                return direct;
            }
            return sampleDrawableForegroundColor(drawable);
        }
        return null;
    }

    private static Integer extractColorFromFilter(ColorFilter filter) {
        if (filter == null) {
            return null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && filter instanceof BlendModeColorFilter bmcf) {
            int color = bmcf.getColor();
            if (Color.alpha(color) >= 32) {
                return Integer.valueOf(color);
            }
        }
        Bitmap probe = null;
        try {
            probe = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(probe);
            Paint paint = new Paint();
            paint.setColor(Color.WHITE);
            paint.setColorFilter(filter);
            canvas.drawRect(0f, 0f, 1f, 1f, paint);
            int pixel = probe.getPixel(0, 0);
            return Color.alpha(pixel) >= 32 ? Integer.valueOf(pixel) : null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (probe != null) {
                probe.recycle();
            }
        }
    }

    private static Integer sampleDrawableForegroundColor(Drawable drawable) {
        if (drawable == null) {
            return null;
        }
        final int size = 24;
        Bitmap bitmap = null;
        // Clone before setting bounds whenever possible so we never invalidate Gboard's live header.
        Drawable sampleTarget = drawable;
        boolean cloned = false;
        try {
            Drawable.ConstantState cs = drawable.getConstantState();
            if (cs != null) {
                Drawable copy = cs.newDrawable();
                if (copy != null) {
                    sampleTarget = copy.mutate();
                    sampleTarget.setAlpha(drawable.getAlpha());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                            && drawable.getColorFilter() != null) {
                        sampleTarget.setColorFilter(drawable.getColorFilter());
                    }
                    cloned = true;
                }
            }
        } catch (Throwable ignored) {
        }
        Rect savedBounds = cloned ? null : new Rect(drawable.getBounds());
        try {
            bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            sampleTarget.setBounds(0, 0, size, size);
            sampleTarget.draw(canvas);
            int maxAlpha = 0;
            int[] pixels = new int[size * size];
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
            for (int pixel : pixels) {
                int alpha = Color.alpha(pixel);
                if (alpha > maxAlpha) {
                    maxAlpha = alpha;
                }
            }
            if (maxAlpha < 32) {
                return null;
            }
            int threshold = Math.max(32, Math.round(maxAlpha * 0.75f));
            long rSum = 0;
            long gSum = 0;
            long bSum = 0;
            long aSum = 0;
            int count = 0;
            for (int pixel : pixels) {
                int alpha = Color.alpha(pixel);
                if (alpha >= threshold) {
                    rSum += Color.red(pixel);
                    gSum += Color.green(pixel);
                    bSum += Color.blue(pixel);
                    aSum += alpha;
                    count++;
                }
            }
            if (count == 0) {
                return null;
            }
            return Integer.valueOf(Color.argb(
                    (int) (aSum / count),
                    (int) (rSum / count),
                    (int) (gSum / count),
                    (int) (bSum / count)));
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (savedBounds != null) {
                try {
                    drawable.setBounds(savedBounds);
                } catch (Throwable ignored) {
                }
            }
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static Integer extractSolidColor(Drawable source) {
        Drawable current = source;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof ColorDrawable colorDrawable) {
                return Integer.valueOf(colorDrawable.getColor());
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && current instanceof GradientDrawable gradient) {
                ColorStateList colors = gradient.getColor();
                if (colors != null) {
                    return Integer.valueOf(colors.getColorForState(
                            gradient.getState(), colors.getDefaultColor()));
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    && current instanceof DrawableWrapper wrapper) {
                current = wrapper.getDrawable();
                continue;
            }
            break;
        }
        return null;
    }

    private static void applyToolbarIconTint(View toolbarView, int tintColor) {
        View container = toolbarView.findViewWithTag(BUTTONS_CONTAINER_TAG);
        if (!(container instanceof ViewGroup buttonsRow)) {
            return;
        }
        int rippleColor = (tintColor & 0x00FFFFFF) | 0x26000000;
        ColorStateList rippleColors = ColorStateList.valueOf(rippleColor);
        int rippleRadius = dp(toolbarView.getContext(), 18);
        for (int index = 0; index < buttonsRow.getChildCount(); index++) {
            View item = buttonsRow.getChildAt(index);
            Drawable bg = item.getBackground();
            if (bg instanceof RippleDrawable ripple) {
                ripple.setColor(rippleColors);
            } else {
                item.setBackground(circleRipple(rippleColor, rippleRadius));
            }
            if (item instanceof ViewGroup itemGroup && itemGroup.getChildCount() > 0) {
                View content = itemGroup.getChildAt(0);
                if (content instanceof ImageView iconView) {
                    Drawable drawable = iconView.getDrawable();
                    if (drawable != null) {
                        drawable.mutate().setColorFilter(tintColor, PorterDuff.Mode.SRC_IN);
                        iconView.invalidate();
                    }
                } else if (content instanceof TextView textView) {
                    if (textView.getCurrentTextColor() != tintColor) {
                        textView.setTextColor(tintColor);
                    }
                }
            }
        }
    }

    static Drawable findHeaderAreaBackground(View headerHolder) {
        if (headerHolder == null) {
            return null;
        }
        Drawable tagged = findHeaderAreaBackgroundRecursive(headerHolder, true, 0);
        if (tagged != null) {
            return tagged;
        }
        return findHeaderAreaBackgroundRecursive(headerHolder, false, 0);
    }

    private static Drawable findHeaderAreaBackgroundRecursive(
            View current, boolean requireHeaderAreaTag, int depth) {
        if (current == null || depth > 10 || current.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (depth > 0) {
            Drawable bg = current.getBackground();
            if (bg != null && !(bg instanceof RippleDrawable)) {
                Object tag = current.getTag();
                String tagStr = tag instanceof String s ? s : "";
                if (requireHeaderAreaTag) {
                    if (tagStr.contains(HEADER_AREA_TAG_MARKER)) {
                        return bg;
                    }
                } else if (!(current instanceof ImageView)
                        && !(current instanceof TextView)
                        && !tagStr.contains(".for-access-point")) {
                    return bg;
                }
            }
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                Drawable found = findHeaderAreaBackgroundRecursive(
                        group.getChildAt(index), requireHeaderAreaTag, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Drawable cloneDrawable(Drawable source, Resources resources) {
        if (source == null) {
            return null;
        }
        try {
            Drawable copy = null;
            Drawable.ConstantState state = source.getConstantState();
            if (state != null) {
                copy = state.newDrawable(resources);
            } else if (source instanceof ColorDrawable colorDrawable) {
                copy = new ColorDrawable(colorDrawable.getColor());
            }
            if (copy == null) {
                return null;
            }
            copy = copy.mutate();
            int sourceAlpha = source.getAlpha();
            if (copy.getAlpha() != sourceAlpha) {
                copy.setAlpha(sourceAlpha);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                ColorFilter filter = source.getColorFilter();
                if (filter != null) {
                    copy.setColorFilter(filter);
                }
            }
            return copy;
        } catch (Throwable ignored) {
            if (source instanceof ColorDrawable colorDrawable) {
                ColorDrawable copy = new ColorDrawable(colorDrawable.getColor());
                copy.setAlpha(source.getAlpha());
                return copy;
            }
            return null;
        }
    }

    private static View buildToolbarView(
            Context context,
            InputMethodService service,
            EditorInfo expectedEditor,
            long expectedGeneration,
            ToolbarState state,
            HeaderMetrics metrics,
            ToolbarHost host) {
        LinearLayout outer = new LinearLayout(context);
        outer.setTag(TOOLBAR_TAG);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setBackgroundColor(Color.TRANSPARENT);

        HorizontalScrollView scrollView = new HorizontalScrollView(context);
        scrollView.setTag(SURFACE_TAG);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout buttonsRow = new LinearLayout(context);
        buttonsRow.setTag(BUTTONS_CONTAINER_TAG);
        buttonsRow.setOrientation(LinearLayout.HORIZONTAL);

        populateButtonsRow(
                context,
                scrollView,
                buttonsRow,
                service,
                expectedEditor,
                expectedGeneration,
                state,
                metrics,
                host);

        scrollView.addView(
                buttonsRow,
                new HorizontalScrollView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                1f);
        outer.addView(scrollView, scrollParams);

        // The 4-squares menu leaves the primary row while this row is shown (its slot holds the
        // show/hide key) and is pinned here, on the same side it had down there.
        View menu = HeaderKeys.buildMenuProxy(context, service, metrics);
        if (menu != null) {
            int width = Math.max(dp(context, 40), metrics.iconSizePx + dp(context, 16));
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(
                    width, ViewGroup.LayoutParams.MATCH_PARENT);
            if (HeaderKeys.menuOnRight()) {
                outer.addView(menu, menuParams);
            } else {
                outer.addView(menu, 0, menuParams);
            }
        }

        return outer;
    }

    private static void populateButtonsRow(
            Context context,
            HorizontalScrollView scrollView,
            LinearLayout buttonsRow,
            InputMethodService service,
            EditorInfo expectedEditor,
            long expectedGeneration,
            ToolbarState state,
            HeaderMetrics metrics,
            ToolbarHost host) {
        Palette palette = Palette.from(context);
        boolean centerMode = GboardSecondToolbarConfig.ALIGNMENT_CENTER.equals(state.alignment);
        boolean evenMode = GboardSecondToolbarConfig.ALIGNMENT_EVEN.equals(state.alignment);
        boolean fitsDefault = state.buttons.size() <= EVEN_DISTRIBUTE_MAX_BUTTONS;
        boolean fillViewport = (centerMode || evenMode) && fitsDefault;
        if (scrollView != null) {
            scrollView.setFillViewport(fillViewport);
        }
        buttonsRow.removeAllViews();
        buttonsRow.setGravity(centerMode && fitsDefault
                ? Gravity.CENTER
                : (Gravity.CENTER_VERTICAL | Gravity.START));
        int horizontalPad = (centerMode && fitsDefault) ? 0 : dp(context, 4);
        buttonsRow.setPadding(horizontalPad, 0, horizontalPad, 0);

        int iconSize = metrics.iconSizePx;
        int buttonHeight = resolveButtonHeightPx(context, metrics.barHeightPx);
        int rippleRadius = resolveRippleRadiusPx(context, buttonHeight);
        int buttonWidth = Math.max(dp(context, SCROLL_BUTTON_WIDTH_DP), iconSize + dp(context, 24));
        boolean distributeEvenly = evenMode && fitsDefault;

        for (ToolbarButton button : state.buttons) {
            View itemView = buildButtonView(
                    context,
                    palette,
                    button,
                    iconSize,
                    rippleRadius,
                    service,
                    expectedEditor,
                    expectedGeneration,
                    host);
            LinearLayout.LayoutParams itemParams = distributeEvenly
                    ? new LinearLayout.LayoutParams(0, buttonHeight, 1f)
                    : new LinearLayout.LayoutParams(buttonWidth, buttonHeight);
            buttonsRow.addView(itemView, itemParams);
        }
    }

    private static View buildButtonView(
            Context context,
            Palette palette,
            ToolbarButton button,
            int iconSizePx,
            int rippleRadiusPx,
            InputMethodService service,
            EditorInfo expectedEditor,
            long expectedGeneration,
            ToolbarHost host) {
        FrameLayout container = new FrameLayout(context);
        container.setTag(button.token);
        container.setContentDescription(button.label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            container.setTooltipText(button.label);
        }
        container.setClickable(!button.disabled);
        container.setEnabled(!button.disabled);
        container.setFocusable(false);
        container.setAlpha(button.disabled ? 0.38f : 1f);
        container.setBackground(circleRipple(palette.ripple, rippleRadiusPx));

        if (button.icon != null) {
            ImageView iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Drawable tinted = button.icon.mutate();
            tinted.setColorFilter(palette.iconTint, PorterDuff.Mode.SRC_IN);
            iconView.setImageDrawable(tinted);
            FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                    iconSizePx, iconSizePx, Gravity.CENTER);
            container.addView(iconView, iconParams);
        } else {
            TextView fallback = new TextView(context);
            fallback.setText(shortFallbackLabel(button.label));
            fallback.setSingleLine(true);
            fallback.setEllipsize(TextUtils.TruncateAt.END);
            fallback.setGravity(Gravity.CENTER);
            fallback.setTextColor(palette.iconTint);
            fallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            fallback.setTypeface(Typeface.DEFAULT_BOLD);
            FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER);
            container.addView(fallback, labelParams);
        }

        container.setOnClickListener(view -> {
            try {
                if (button.disabled) {
                    return;
                }
                if (!isSessionStillValid(service, expectedEditor, expectedGeneration)) {
                    ViewParent parent = view.getParent();
                    while (parent instanceof View parentView) {
                        if (TOOLBAR_TAG.equals(parentView.getTag())) {
                            if (parentView.getParent() instanceof ViewGroup group) {
                                group.removeView(parentView);
                            }
                            break;
                        }
                        parent = parentView.getParent();
                    }
                    return;
                }
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                host.triggerButton(service, button.token);
            } catch (Throwable ignored) {
            }
        });

        if (!button.disabled && dev.jason.gboardpatches.extension.editingaccesspoints
                .TextEditExtraAction.repeatable(button.token)) {
            GboardRepeatPress.install(container, () -> {
                if (isSessionStillValid(service, expectedEditor, expectedGeneration)) {
                    host.triggerButton(service, button.token);
                }
            });
        } else {
            container.setOnLongClickListener(view -> {
                try {
                    Toast.makeText(context, button.label, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
                return true;
            });
        }

        return container;
    }

    // ---- Hiding the primary toolbar while the second row sits above it -------------------
    // Gboard's primary header switches between AccessPointsBar (idle) and the suggestion strip
    // (typing). With the second row on top, the idle AccessPointsBar would repeat the same
    // buttons, so it is kept INVISIBLE: the primary row then reads as an empty suggestion strip
    // and keeps its height. Gboard only ever sets VISIBLE or GONE, so INVISIBLE here always
    // means "Gboard wants it visible" and is turned back into VISIBLE when the row goes away.

    private static final String ACCESS_POINTS_BAR_SUFFIX = ".AccessPointsBar";
    private static final float OFFSCREEN_SHIFT = 100000f;
    private static final java.util.Map<View, Float> SAVED_SHIFT = new java.util.WeakHashMap<>();
    private static final java.util.Set<String> SELECTED_LABELS = new java.util.HashSet<>();
    private static final java.util.Map<View, Drawable> PLAIN_BACKGROUNDS =
            new java.util.WeakHashMap<>();
    private static WeakReference<View> hiddenPrimaryHolder = new WeakReference<>(null);
    private static ViewTreeObserver.OnPreDrawListener primaryHider;

    private static void hidePrimaryAccessPoints(View headerHolder) {
        restorePrimaryAccessPoints();
        if (headerHolder == null) {
            return;
        }
        ViewTreeObserver.OnPreDrawListener listener = () -> {
            try {
                SELECTED_LABELS.clear();
                forceAccessPointsBars(headerHolder, true, 0);
                mirrorSelection();
            } catch (Throwable ignored) {
            }
            return true;
        };
        forceAccessPointsBars(headerHolder, true, 0);
        headerHolder.getViewTreeObserver().addOnPreDrawListener(listener);
        hiddenPrimaryHolder = new WeakReference<>(headerHolder);
        primaryHider = listener;
    }

    private static void restorePrimaryAccessPoints() {
        View holder = hiddenPrimaryHolder.get();
        ViewTreeObserver.OnPreDrawListener listener = primaryHider;
        hiddenPrimaryHolder.clear();
        primaryHider = null;
        if (holder == null) {
            return;
        }
        try {
            if (listener != null) {
                holder.getViewTreeObserver().removeOnPreDrawListener(listener);
            }
            forceAccessPointsBars(holder, false, 0);
            holder.requestLayout();
        } catch (Throwable ignored) {
        }
    }

    private static void forceAccessPointsBars(View current, boolean hide, int depth) {
        if (current == null || depth > 12) {
            return;
        }
        if (current.getClass().getName().endsWith(ACCESS_POINTS_BAR_SUFFIX)) {
            // Moved off-screen instead of changing its visibility: Gboard keeps deciding on its
            // own whether the toolbar or the suggestion strip shows, so nothing is ever turned
            // back on over the suggestions when the second row goes away.
            if (hide && isCustomizing(current)) {
                // "Hold and drag to customize": the user is arranging this toolbar, so it stays
                // in place above the keyboard together with the second row.
                hide = false;
            }
            if (hide) {
                if (current.getTranslationX() != OFFSCREEN_SHIFT) {
                    SAVED_SHIFT.put(current, current.getTranslationX());
                    current.setTranslationX(OFFSCREEN_SHIFT);
                }
            } else if (current.getTranslationX() == OFFSCREEN_SHIFT) {
                Float saved = SAVED_SHIFT.remove(current);
                current.setTranslationX(saved != null ? saved : 0f);
            }
            if (hide) {
                collectSelectedLabels(current, SELECTED_LABELS, 0);
            }
            return;
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                forceAccessPointsBars(group.getChildAt(index), hide, depth + 1);
            }
        }
    }

    private static java.lang.reflect.Field customizeOwnerField;
    private static java.lang.reflect.Field customizeFlagField;
    private static boolean customizeLookupFailed;
    private static boolean lastCustomizing;

    /** Gboard 18.5.4: AccessPointsBar.o (mzb) .c is true while its buttons can be dragged. */
    private static boolean isCustomizing(View bar) {
        if (customizeLookupFailed) {
            return false;
        }
        try {
            if (customizeOwnerField == null) {
                java.lang.reflect.Field owner = bar.getClass().getDeclaredField("o");
                owner.setAccessible(true);
                java.lang.reflect.Field flag = owner.getType().getDeclaredField("c");
                flag.setAccessible(true);
                if (flag.getType() != boolean.class) {
                    throw new NoSuchFieldException("c is not boolean");
                }
                customizeOwnerField = owner;
                customizeFlagField = flag;
            }
            Object owner = customizeOwnerField.get(bar);
            boolean customizing = owner != null && customizeFlagField.getBoolean(owner);
            if (customizing != lastCustomizing) {
                lastCustomizing = customizing;
                dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime.log("toolbar customize=" + customizing);
            }
            return customizing;
        } catch (Throwable error) {
            customizeLookupFailed = true;
            dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime.log("toolbar customize lookup failed " + error);
            return false;
        }
    }

    /** Labels of Gboard's toolbar buttons that are lit up (e.g. Translate while translating). */
    private static void collectSelectedLabels(View current, java.util.Set<String> out, int depth) {
        if (current == null || depth > 8) {
            return;
        }
        CharSequence description = current.getContentDescription();
        if (description != null && description.length() > 0) {
            if (current.isSelected() || current.isActivated() || hasSelectedChild(current, 0)) {
                out.add(description.toString().trim());
            }
            return;
        }
        if (current instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                collectSelectedLabels(group.getChildAt(index), out, depth + 1);
            }
        }
    }

    private static boolean hasSelectedChild(View current, int depth) {
        if (!(current instanceof ViewGroup group) || depth > 4) {
            return false;
        }
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child.isSelected() || child.isActivated() || hasSelectedChild(child, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /** Lights up the second row's copy of every button Gboard shows as selected. */
    private static void mirrorSelection() {
        View bar = activeBar.get();
        if (!(bar instanceof ViewGroup root)) {
            return;
        }
        View row = root.findViewWithTag(BUTTONS_CONTAINER_TAG);
        if (!(row instanceof ViewGroup buttons)) {
            return;
        }
        for (int index = 0; index < buttons.getChildCount(); index++) {
            View item = buttons.getChildAt(index);
            CharSequence label = item.getContentDescription();
            boolean selected = label != null
                    && SELECTED_LABELS.contains(label.toString().trim());
            if (selected == PLAIN_BACKGROUNDS.containsKey(item)) {
                continue;
            }
            Context context = item.getContext();
            Palette palette = Palette.from(context);
            ImageView icon = item instanceof ViewGroup group && group.getChildCount() > 0
                    && group.getChildAt(0) instanceof ImageView image ? image : null;
            if (selected) {
                PLAIN_BACKGROUNDS.put(item, item.getBackground());
                android.graphics.drawable.GradientDrawable pill =
                        new android.graphics.drawable.GradientDrawable();
                pill.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                pill.setCornerRadius(dp(context, 20));
                pill.setColor(palette.iconTint);
                android.graphics.drawable.InsetDrawable inset =
                        new android.graphics.drawable.InsetDrawable(pill, dp(context, 2),
                                dp(context, 4), dp(context, 2), dp(context, 4));
                item.setBackground(inset);
                if (icon != null && icon.getDrawable() != null) {
                    icon.getDrawable().setColorFilter(
                            contrastOn(palette.iconTint), PorterDuff.Mode.SRC_IN);
                    icon.invalidate();
                }
            } else {
                item.setBackground(PLAIN_BACKGROUNDS.remove(item));
                if (icon != null && icon.getDrawable() != null) {
                    icon.getDrawable().setColorFilter(palette.iconTint, PorterDuff.Mode.SRC_IN);
                    icon.invalidate();
                }
            }
        }
    }

    private static int contrastOn(int color) {
        double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color)
                + 0.114 * Color.blue(color)) / 255.0;
        return luminance > 0.5 ? 0xFF1F1F1F : 0xFFFFFFFF;
    }

    private static String shortFallbackLabel(String label) {
        if (label == null || label.isEmpty()) {
            return "?";
        }
        int end = label.offsetByCodePoints(0, Math.min(2, label.codePointCount(0, label.length())));
        return label.substring(0, end);
    }

    private static boolean isSessionStillValid(
            InputMethodService expectedService,
            EditorInfo expectedEditor,
            long expectedGeneration) {
        synchronized (LOCK) {
            if (sessionGeneration != expectedGeneration
                    || activeService.get() != expectedService
                    || activeEditor.get() != expectedEditor) {
                return false;
            }
        }
        return expectedService != null
                && expectedService.getCurrentInputEditorInfo() == expectedEditor;
    }

    private static void removeTaggedChildren(ViewGroup container) {
        if (container == null) {
            return;
        }
        for (int index = container.getChildCount() - 1; index >= 0; index--) {
            if (TOOLBAR_TAG.equals(container.getChildAt(index).getTag())) {
                container.removeViewAt(index);
            }
        }
    }

    static void resetForTests() {
        detachNow();
        synchronized (LOCK) {
            sessionGeneration = 0L;
            activeService.clear();
            activeEditor.clear();
            activeBar.clear();
            activeHeaderHolder.clear();
            activeState = null;
            activeButtonSignature = "";
        }
        cachedHeaderHolderId = 0;
        cachedHeaderAlignment = null;
        cachedOfficialIconSizePx = 0;
        cachedOfficialIconDensity = -1f;
        cachedIconTintColor = null;
        cachedIconTintUiMode = -1;
        toolbarHost = null;
    }

    private static Handler mainHandler() {
        Handler handler = mainHandler;
        if (handler != null) {
            return handler;
        }
        Looper looper = Looper.getMainLooper();
        if (looper == null) {
            return null;
        }
        Handler created = new Handler(looper);
        mainHandler = created;
        return created;
    }

    private static void cancelPendingCallbacks() {
        try {
            Handler handler = mainHandler;
            if (handler != null) {
                handler.removeCallbacksAndMessages(CALLBACK_TOKEN);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void postToMain(Runnable action, long delayMs) {
        if (action == null) {
            return;
        }
        try {
            Handler handler = mainHandler();
            if (handler == null) {
                return;
            }
            Message message = Message.obtain(handler, () -> runSafely(action));
            message.obj = CALLBACK_TOKEN;
            if (delayMs <= 0L) {
                handler.sendMessage(message);
            } else {
                handler.sendMessageAtTime(message, SystemClock.uptimeMillis() + delayMs);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (Throwable ignored) {
        }
    }

    private static int dp(Context context, int value) {
        return dpFloat(context, value);
    }

    private static int dpFloat(Context context, float value) {
        if (context == null) {
            return Math.round(value);
        }
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()));
    }

    private static Drawable circleRipple(int rippleColor, int radiusPx) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    static final class HeaderMetrics {
        final int barHeightPx;
        final int iconSizePx;

        HeaderMetrics(int barHeightPx, int iconSizePx) {
            this.barHeightPx = barHeightPx;
            this.iconSizePx = iconSizePx;
        }
    }

    static final class HeaderAlignment {
        final int headerWidthPx;
        final float firstCenterX;
        final int stepPx;

        HeaderAlignment(int headerWidthPx, float firstCenterX, int stepPx) {
            this.headerWidthPx = headerWidthPx;
            this.firstCenterX = firstCenterX;
            this.stepPx = stepPx;
        }
    }

    static final class HeaderMountTarget {
        final LinearLayout keyboardHolder;
        final View headerHolder;

        HeaderMountTarget(LinearLayout keyboardHolder, View headerHolder) {
            this.keyboardHolder = keyboardHolder;
            this.headerHolder = headerHolder;
        }
    }

    /**
     * SwiftKey-style keys around the primary header row.
     *
     * <p>A show/hide key is inserted into Gboard's own header row, right next to the 4-squares
     * menu key (left or right, whichever side the menu sits on, so the micro/menu swap option
     * keeps working). While the second row is shown, the menu key is GONE and the show/hide key
     * takes its slot; the menu then lives at the same side of the second row. With the second
     * row hidden, the menu key is back and the show/hide key sits beside it.
     */
    static final class HeaderKeys {
        private static final String MENU_ENTRY_NAME = "key_pos_header_access_points_menu";
        private static final String TOGGLE_TAG = "gboard-second-toolbar-header-toggle";
        private static final String VOICE_LANG_TAG = "gboard-second-toolbar-voice-language";
        private static final String BALANCE_TAG = "gboard-second-toolbar-header-balance";
        private static final String VOICE_ENTRY_NAME = "key_pos_header_voice";
        private static final int MAX_INSTALL_RETRIES = 6;

        private static WeakReference<View> holderRef = new WeakReference<>(null);
        private static WeakReference<View> menuRef = new WeakReference<>(null);
        private static ViewTreeObserver.OnPreDrawListener listener;
        private static ViewTreeObserver listenerObserver;
        private static final java.util.Map<View, Boolean> HIDDEN_MENUS =
                new java.util.WeakHashMap<>();
        private static final java.util.Map<View, Boolean> MENU_ON_RIGHT =
                new java.util.WeakHashMap<>();
        private static volatile boolean rowShown;
        private static volatile boolean lastMenuOnRight;
        private static WeakReference<InputMethodService> serviceRef = new WeakReference<>(null);

        private HeaderKeys() {
        }

        static void install(InputMethodService service) {
            install(service, 0);
        }

        private static void install(InputMethodService service, int attempt) {
            try {
                if (service == null) {
                    return;
                }
                serviceRef = new WeakReference<>(service);
                boolean wanted = GboardSecondToolbarLifecycleRuntime.isToolbarToggleEnabled(service);
                HeaderMountTarget target = resolveHeaderMountTarget(service);
                if (target == null) {
                    if (wanted && attempt < MAX_INSTALL_RETRIES) {
                        postToMain(() -> install(service, attempt + 1), RETRY_DELAY_MS);
                    }
                    return;
                }
                View holder = target.headerHolder;
                if (!wanted) {
                    uninstall();
                    return;
                }
                // A popup gets a new observer every time it is shown; the old listener is dead then.
                if (holderRef.get() == holder && listener != null
                        && listenerObserver == holder.getViewTreeObserver()) {
                    holder.invalidate();
                    return;
                }
                uninstall();
                ViewTreeObserver.OnPreDrawListener created = () -> {
                    try {
                        return !enforce(holder);
                    } catch (Throwable ignored) {
                        return true;
                    }
                };
                listenerObserver = holder.getViewTreeObserver();
                listenerObserver.addOnPreDrawListener(created);
                holderRef = new WeakReference<>(holder);
                listener = created;
                holder.invalidate();
            } catch (Throwable ignored) {
            }
        }

        private static void uninstall() {
            View holder = holderRef.get();
            ViewTreeObserver.OnPreDrawListener current = listener;
            holderRef.clear();
            menuRef.clear();
            listener = null;
            listenerObserver = null;
            if (holder == null) {
                return;
            }
            try {
                if (current != null) {
                    holder.getViewTreeObserver().removeOnPreDrawListener(current);
                }
                removeToggles(holder, 0);
                for (View menu : new ArrayList<>(HIDDEN_MENUS.keySet())) {
                    if (menu != null && menu.getVisibility() == View.GONE) {
                        menu.setVisibility(View.VISIBLE);
                    }
                }
                HIDDEN_MENUS.clear();
                holder.requestLayout();
            } catch (Throwable ignored) {
            }
        }

        static void setRowShown(boolean shown) {
            rowShown = shown;
            View holder = holderRef.get();
            if (holder != null) {
                holder.invalidate();
                holder.requestLayout();
            }
        }

        static boolean menuOnRight() {
            return lastMenuOnRight;
        }

        /** True when it changed the views, so the frame is redrawn with the final layout. */
        private static boolean enforce(View holder) {
            boolean changed = false;
            List<View> menus = new ArrayList<>();
            collectMenus(holder, menus, 0);
            for (View menu : menus) {
                if (!(menu.getParent() instanceof ViewGroup scope)) {
                    continue;
                }
                LinearLayout container = findHeaderStrip(scope);
                if (container == null) {
                    continue;
                }
                Boolean onRight = MENU_ON_RIGHT.get(menu);
                if (menu.getVisibility() == View.VISIBLE && menu.getWidth() > 0
                        && scope.getWidth() > 0) {
                    onRight = menu.getLeft() > scope.getWidth() / 2;
                    MENU_ON_RIGHT.put(menu, onRight);
                }
                if (onRight == null) {
                    continue; // not laid out yet
                }
                if (scope.isShown()) {
                    menuRef = new WeakReference<>(menu);
                    lastMenuOnRight = onRight;
                }
                View toggle = findTagged(container);
                if (toggle == null) {
                    int width = menu.getWidth() > 0 ? menu.getWidth() : dp(holder.getContext(), 48);
                    toggle = buildToggle(holder.getContext());
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            width, ViewGroup.LayoutParams.MATCH_PARENT);
                    if (onRight) {
                        container.addView(toggle, params);
                    } else {
                        container.addView(toggle, 0, params);
                    }
                    changed = true;
                }
                setChevron(toggle, !rowShown);
                changed |= enforceVoiceLanguageKey(holder, container, toggle, onRight);
                // The menu lives on the second row. With that row hidden, only voice typing
                // (where it cannot be reached otherwise) keeps it down here.
                boolean hideMenu = rowShown || !isVoiceActive(holder);
                if (hideMenu && menu.getVisibility() == View.VISIBLE) {
                    menu.setVisibility(View.GONE);
                    HIDDEN_MENUS.put(menu, Boolean.TRUE);
                    changed = true;
                } else if (!hideMenu && HIDDEN_MENUS.containsKey(menu)) {
                    HIDDEN_MENUS.remove(menu);
                    if (menu.getVisibility() == View.GONE) {
                        menu.setVisibility(View.VISIBLE);
                        changed = true;
                    }
                }
                changed |= enforceBalance(holder, container, scope, onRight);
                syncMenuProxy(menu);
                if (scope.isShown()) {
                    centreReference = headerRow(holder, container, scope);
                }
            }
            centreVoiceStatus(holder, centreReference);
            return changed;
        }

        private static View centreReference;
        /** Gboard 18.5.4's voice status text ("Speak now", "Listening…"). */
        private static final int STATUS_TEXT_ID = 0x7f0b2a3a;
        private static WeakReference<View> statusRef = new WeakReference<>(null);
        private static long statusSearchedAt;
        private static int statusLoggedShift = Integer.MIN_VALUE;

        /**
         * Gboard pads the voice status text to make up for the key on the right of the header
         * only, so the keys this patch adds on the left push it off centre. A translation puts
         * it on the keyboard's centre line without another layout pass.
         */
        private static View findShownStatus(View current, int depth) {
            if (current == null || depth > 30 || current.getVisibility() != View.VISIBLE) {
                return null;
            }
            if (current.getId() == STATUS_TEXT_ID && current instanceof TextView
                    && current.getClass().getName().endsWith("AutoCenterScaleTextView")) {
                return current.isShown() ? current : null;
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    View found = findShownStatus(group.getChildAt(index), depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static void centreVoiceStatus(View holder, View reference) {
            try {
                View status = statusRef.get();
                long now = android.os.SystemClock.uptimeMillis();
                // Gboard keeps one status view per keyboard view; only the shown one counts.
                if ((status == null || !status.isShown()) && now - statusSearchedAt > 150L) {
                    statusSearchedAt = now;
                    View found = findShownStatus(holder.getRootView(), 0);
                    if (found != null || status == null || !status.isAttachedToWindow()) {
                        status = found;
                        statusRef = new WeakReference<>(status);
                    }
                }
                if (status == null || reference == null || !status.isShown()
                        || status.getWidth() <= 0 || reference.getWidth() <= 0) {
                    return;
                }
                if (status.getParent() instanceof ViewGroup parent && parent.getClipToPadding()) {
                    parent.setClipToPadding(false);
                }
                int[] location = new int[2];
                status.getLocationOnScreen(location);
                float shift = status.getTranslationX();
                float textCentre = location[0] - shift + (status.getPaddingLeft()
                        + status.getWidth() - status.getPaddingRight()) / 2f;
                reference.getLocationOnScreen(location);
                float target = location[0] + reference.getWidth() / 2f;
                int wanted = Math.round(target - textCentre);
                if (Math.abs(wanted - shift) < 1f) {
                    return;
                }
                status.setTranslationX(wanted);
                if (wanted != statusLoggedShift) {
                    statusLoggedShift = wanted;
                    dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime
                            .log("voice status shift " + Math.round(shift) + "->" + wanted
                                    + " text=" + describeView(status) + " centre="
                                    + Math.round(textCentre) + " target=" + Math.round(target));
                }
            } catch (Throwable ignored) {
            }
        }

        /**
         * Gboard's header is symmetric: [menu] suggestions [mic], with the mic outside the strip
         * this runtime edits. The ^/v key and the language pill make the left side wider, so a
         * slot goes on the narrower side of the suggestions, sized from where they really are on
         * screen: their centre is moved onto the header's centre. Left of the mic, outside voice
         * typing (which shows its own key there), the slot holds the key chosen in the settings,
         * right next to the mic.
         */
        private static boolean enforceBalance(View holder, LinearLayout container, View scope,
                boolean menuOnRight) {
            View switcher = null;
            for (int index = 0; index < container.getChildCount(); index++) {
                View child = container.getChildAt(index);
                if (child instanceof ViewGroup group && findAccessPointsBar(group, 0) != null) {
                    switcher = child;
                    break;
                }
            }
            View reference = headerRow(holder, container, scope);
            if (switcher instanceof ViewGroup switcherGroup) {
                logAccessPointsBar(findAccessPointsBar(switcherGroup, 0));
            }
            if (switcher == null || switcher.getWidth() <= 0 || reference.getWidth() <= 0) {
                return false;
            }
            Context context = holder.getContext();
            View balance = findTagged(container, BALANCE_TAG);
            int current = 0;
            if (balance != null && balance.getVisibility() != View.GONE) {
                int width = balance.getLayoutParams() != null ? balance.getLayoutParams().width : 0;
                current = container.indexOfChild(balance) > container.indexOfChild(switcher)
                        ? width : -width;
            }
            if (!switcher.isShown() || !reference.isShown()) {
                return false;
            }
            // Layout positions, not screen ones: while the keyboard hides, every view is at 0 on
            // screen, and the slot would grow each pass until the toolbar is pushed out of sight.
            View root = holder.getRootView();
            float switcherCentre = layoutLeft(switcher, root) + switcher.getWidth() / 2f;
            float headerCentre = layoutLeft(reference, root) + reference.getWidth() / 2f;
            int wanted = balanceWidth(current, switcherCentre, headerCentre,
                    reference.getWidth() / 2);
            if (Math.abs(wanted) < dp(context, 4)) {
                wanted = 0;
            }
            long now = android.os.SystemClock.uptimeMillis();
            boolean changed = false;
            if (Math.abs(wanted - current) > 2) {
                // A layout that never settles would cancel every frame: give up for a while.
                if (now - balanceBurstStart > 1000L) {
                    balanceBurstStart = now;
                    balanceBurstCount = 0;
                }
                if (balanceBurstCount < 6) {
                    balanceBurstCount++;
                    logHeader(container, scope, switcher, current, wanted);
                    changed = placeBalance(context, container, switcher, balance, wanted);
                    balance = findTagged(container, BALANCE_TAG);
                    current = wanted;
                }
            }
            if (balance == null) {
                return changed;
            }
            dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceExtrasSettings.refresh(
                    context, false);
            // The key goes beside the mic: after the suggestions, or before them when the mic
            // and the menu have swapped sides.
            boolean besideMic = menuOnRight ? current < 0 : current > 0;
            String token = besideMic && !isVoiceActive(holder)
                    ? dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceExtrasSettings
                            .balanceKey()
                    : dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceExtrasSettings
                            .BALANCE_KEY_NONE;
            changed |= setBalanceKey(balance, token, current > 0);
            return changed;
        }

        /** Signed slot width that puts the suggestions' centre on the header's, never wider than limit. */
        static int balanceWidth(int current, float switcherCentre, float headerCentre, int limit) {
            int wanted = current + Math.round(2f * (switcherCentre - headerCentre));
            int bound = Math.max(0, limit);
            return Math.max(-bound, Math.min(bound, wanted));
        }

        /** Left of view in root from layout positions (scroll counted, translation not). */
        private static int layoutLeft(View view, View root) {
            int left = 0;
            View current = view;
            while (current != null && current != root) {
                left += current.getLeft();
                if (current.getParent() instanceof View parent) {
                    left -= parent.getScrollX();
                    current = parent;
                } else {
                    current = null;
                }
            }
            return left;
        }

        private static String lastBarLog = "";

        /** Diagnostics: how many main toolbar buttons Gboard was allowed and how many show. */
        private static void logAccessPointsBar(View bar) {
            if (!(bar instanceof ViewGroup group) || bar.getWidth() <= 0) {
                return;
            }
            try {
                int max = -1;
                int count = -1;
                try {
                    java.lang.reflect.Field field = bar.getClass().getDeclaredField("m");
                    field.setAccessible(true);
                    max = field.getInt(bar);
                    field = bar.getClass().getDeclaredField("d");
                    field.setAccessible(true);
                    count = field.getInt(bar);
                } catch (Throwable ignored) {
                }
                StringBuilder children = new StringBuilder();
                int shown = 0;
                for (int index = 0; index < group.getChildCount(); index++) {
                    View child = group.getChildAt(index);
                    if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0) {
                        shown++;
                    }
                    children.append(child.getVisibility() == View.VISIBLE ? "" : "/")
                            .append(child.getWidth()).append(' ');
                }
                String line = "toolbar bar width=" + bar.getWidth() + " max=" + max + " items="
                        + count + " shown=" + shown + " [" + children.toString().trim() + "]";
                if (!line.equals(lastBarLog)) {
                    lastBarLog = line;
                    dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime
                            .log(line);
                }
            } catch (Throwable ignored) {
            }
        }

        /** The row holding both the strip and the mic: its centre is the header's centre. */
        private static View headerRow(View holder, View container, View scope) {
            View mic = micRef.get();
            long now = android.os.SystemClock.uptimeMillis();
            if ((mic == null || !mic.isShown()) && now - micSearchedAt > 500L) {
                micSearchedAt = now;
                mic = findShownEntry(holder.getRootView(), VOICE_ENTRY_NAME, 0);
                micRef = new WeakReference<>(mic);
            }
            if (mic != null && mic.isShown()) {
                for (android.view.ViewParent parent = container.getParent();
                        parent instanceof View row; parent = row.getParent()) {
                    for (android.view.ViewParent up = mic.getParent(); up instanceof View view;
                            up = view.getParent()) {
                        if (view == row) {
                            return row;
                        }
                    }
                }
            }
            if (scope.getWidth() >= container.getWidth()) {
                return scope;
            }
            return container.getParent() instanceof View parent ? parent : container;
        }

        private static WeakReference<View> micRef = new WeakReference<>(null);
        private static long micSearchedAt;
        private static long balanceBurstStart;
        private static int balanceBurstCount;

        /** Signed width: positive after the suggestions, negative before them, 0 for none. */
        private static boolean placeBalance(Context context, LinearLayout container, View switcher,
                View balance, int signedWidth) {
            if (signedWidth == 0) {
                if (balance != null && balance.getVisibility() != View.GONE) {
                    balance.setVisibility(View.GONE);
                    return true;
                }
                return false;
            }
            boolean after = signedWidth > 0;
            int width = Math.abs(signedWidth);
            if (balance == null) {
                balance = buildBalanceSlot(context);
                int index = container.indexOfChild(switcher) + (after ? 1 : 0);
                container.addView(balance, index,
                        new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT));
                return true;
            }
            int index = container.indexOfChild(balance);
            int switcherIndex = container.indexOfChild(switcher);
            if (index != (after ? switcherIndex + 1 : switcherIndex - 1)) {
                ViewGroup.LayoutParams params = balance.getLayoutParams();
                container.removeView(balance);
                container.addView(balance, container.indexOfChild(switcher) + (after ? 1 : 0),
                        params);
            }
            ViewGroup.LayoutParams params = balance.getLayoutParams();
            params.width = width;
            balance.setLayoutParams(params);
            balance.setVisibility(View.VISIBLE);
            return true;
        }

        private static String lastHeaderLog = "";

        private static void logHeader(LinearLayout container, View scope, View switcher,
                int current, int wanted) {
            try {
                StringBuilder out = new StringBuilder("header balance ")
                        .append(current).append("->").append(wanted)
                        .append(" scope=").append(describeView(scope)).append(" strip=")
                        .append(describeView(container)).append(" [");
                if (scope instanceof ViewGroup group) {
                    for (int index = 0; index < group.getChildCount(); index++) {
                        out.append(describeView(group.getChildAt(index))).append(' ');
                    }
                }
                out.append("] strip[");
                for (int index = 0; index < container.getChildCount(); index++) {
                    View child = container.getChildAt(index);
                    out.append(child == switcher ? "*" : "").append(describeView(child)).append(' ');
                }
                String line = out.append(']').toString();
                if (!line.equals(lastHeaderLog)) {
                    lastHeaderLog = line;
                    dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime
                            .log(line);
                }
            } catch (Throwable ignored) {
            }
        }

        private static String describeView(View view) {
            String name = view.getClass().getSimpleName();
            try {
                if (view.getId() != View.NO_ID) {
                    name = view.getResources().getResourceEntryName(view.getId());
                }
            } catch (Throwable ignored) {
            }
            if (view.getTag() instanceof String tag) {
                name = tag;
            }
            int[] location = new int[2];
            view.getLocationOnScreen(location);
            String visibility = view.getVisibility() == View.VISIBLE ? ""
                    : view.getVisibility() == View.GONE ? "/gone" : "/invisible";
            return name + visibility + "@" + location[0] + "+" + view.getWidth();
        }

        private static View buildBalanceSlot(Context context) {
            FrameLayout slot = new FrameLayout(context);
            slot.setTag(BALANCE_TAG);
            slot.setFocusable(false);
            slot.setClickable(false);
            return slot;
        }

        private static final java.util.Map<View, String> BALANCE_TOKENS =
                new java.util.WeakHashMap<>();

        /** Puts the chosen key in the slot, beside the mic, or empties it; true when changed. */
        private static boolean setBalanceKey(View slot, String token, boolean towardsEnd) {
            String shown = BALANCE_TOKENS.get(slot);
            boolean none = token == null || dev.jason.gboardpatches.extension.advancedvoice
                    .GboardVoiceExtrasSettings.BALANCE_KEY_NONE.equals(token);
            String wanted = none ? "" : token;
            if (wanted.equals(shown) || !(slot instanceof FrameLayout frame)) {
                return false;
            }
            Context context = frame.getContext();
            Drawable icon = none ? null : balanceIcon(context, token);
            if (!none && icon == null) {
                return false; // catalog not ready yet; try again on a later frame
            }
            BALANCE_TOKENS.put(slot, wanted);
            frame.removeAllViews();
            if (none) {
                return true;
            }
            Palette palette = Palette.from(context);
            icon.setColorFilter(palette.iconTint, PorterDuff.Mode.SRC_IN);
            FrameLayout key = new FrameLayout(context);
            key.setClickable(true);
            key.setFocusable(false);
            key.setContentDescription(token);
            key.setBackground(circleRipple(palette.ripple, dp(context, 20)));
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImageDrawable(icon);
            int size = dp(context, 22);
            key.addView(image, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            key.setOnClickListener(view -> {
                try {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    InputMethodService service = serviceRef.get();
                    ToolbarHost host = toolbarHost;
                    if (service != null && host != null) {
                        host.triggerButton(service, token);
                    }
                } catch (Throwable ignored) {
                }
            });
            if (dev.jason.gboardpatches.extension.editingaccesspoints.TextEditExtraAction
                    .repeatable(token)) {
                GboardRepeatPress.install(key, () -> {
                    InputMethodService service = serviceRef.get();
                    ToolbarHost host = toolbarHost;
                    if (service != null && host != null) {
                        host.triggerButton(service, token);
                    }
                });
            }
            frame.addView(key, new FrameLayout.LayoutParams(dp(context, 48),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (towardsEnd ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL));
            return true;
        }

        /** The icon the second row shows for this button, so both rows match. */
        private static Drawable balanceIcon(Context context, String token) {
            Drawable source = null;
            ToolbarState state = currentActiveState();
            if (state != null) {
                for (ToolbarButton button : state.buttons) {
                    if (token.equals(button.token) && button.icon != null) {
                        source = button.icon;
                        break;
                    }
                }
            }
            if (source == null) {
                ToolbarHost host = toolbarHost;
                InputMethodService service = serviceRef.get();
                if (host != null) {
                    try {
                        source = host.findIcon(service != null ? service : context, token);
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (source != null) {
                Drawable.ConstantState constant = source.getConstantState();
                return constant != null
                        ? constant.newDrawable(context.getResources()).mutate()
                        : source.mutate();
            }
            try {
                android.graphics.drawable.Icon drawn = dev.jason.gboardpatches.extension
                        .editingaccesspoints.GboardEditingAccessPointIcons
                        .createIcon(context, token);
                Drawable loaded = drawn != null ? drawn.loadDrawable(context) : null;
                return loaded != null ? loaded.mutate() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        /** SwiftKey-style "VI" pill beside ^/v, on the side facing the keyboard centre. */
        private static boolean enforceVoiceLanguageKey(View holder, LinearLayout container,
                View toggle, boolean onRight) {
            dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceExtrasSettings.refresh(
                    holder.getContext(), false);
            View pill = findTagged(container, VOICE_LANG_TAG);
            if (!dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceLanguageRuntime.active()) {
                if (pill != null) {
                    container.removeView(pill);
                    return true;
                }
                return false;
            }
            boolean changed = false;
            int toggleIndex = container.indexOfChild(toggle);
            int wanted = onRight ? toggleIndex - 1 : toggleIndex + 1;
            if (pill == null || container.indexOfChild(pill) != wanted) {
                ViewGroup.LayoutParams params = pill != null ? pill.getLayoutParams()
                        : new LinearLayout.LayoutParams(
                                dp(holder.getContext(), 46), ViewGroup.LayoutParams.MATCH_PARENT);
                if (pill != null) {
                    container.removeView(pill);
                } else {
                    pill = buildVoiceLanguageKey(holder.getContext());
                }
                toggleIndex = container.indexOfChild(toggle);
                container.addView(pill, onRight ? toggleIndex : toggleIndex + 1, params);
                changed = true;
            }
            if (pill instanceof ViewGroup group && group.getChildCount() > 0
                    && group.getChildAt(0) instanceof android.widget.TextView label) {
                String badge = dev.jason.gboardpatches.extension.advancedvoice
                        .GboardVoiceLanguageRuntime.badge();
                if (!badge.contentEquals(label.getText())) {
                    label.setText(badge);
                    group.setContentDescription("Voice input language " + badge);
                }
            }
            return changed;
        }

        private static View buildVoiceLanguageKey(Context context) {
            Palette palette = Palette.from(context);
            FrameLayout container = new FrameLayout(context);
            container.setTag(VOICE_LANG_TAG);
            container.setClickable(true);
            container.setFocusable(false);
            container.setBackground(circleRipple(palette.ripple, dp(context, 20)));
            android.widget.TextView label = new android.widget.TextView(context);
            label.setText(dev.jason.gboardpatches.extension.advancedvoice
                    .GboardVoiceLanguageRuntime.badge());
            label.setTextColor(palette.iconTint);
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
            label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            label.setGravity(Gravity.CENTER);
            label.setIncludeFontPadding(false);
            label.setSingleLine(true);
            android.graphics.drawable.GradientDrawable outline =
                    new android.graphics.drawable.GradientDrawable();
            outline.setCornerRadius(dp(context, 12));
            outline.setStroke(Math.max(2, Math.round(
                    1.5f * context.getResources().getDisplayMetrics().density)), palette.iconTint);
            outline.setColor(0);
            label.setBackground(outline);
            label.setPadding(dp(context, 7), dp(context, 4), dp(context, 7), dp(context, 4));
            container.addView(label, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER));
            container.setOnClickListener(view -> {
                try {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    dev.jason.gboardpatches.extension.advancedvoice.GboardVoiceLanguageRuntime.next();
                    label.setText(dev.jason.gboardpatches.extension.advancedvoice
                            .GboardVoiceLanguageRuntime.badge());
                    View holder = holderRef.get();
                    if (holder != null) {
                        voiceCheckedAt = 0L;
                        if (isVoiceActive(holder)) {
                            restartVoice(holder);
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
            return container;
        }

        /** Voice typing reads its language when it starts: stop and start it again. */
        private static void restartVoice(View holder) {
            View mic = findShownEntry(holder.getRootView(), VOICE_ENTRY_NAME, 0);
            InputMethodService service = serviceRef.get();
            if (mic == null || service == null) {
                return;
            }
            GboardSecondToolbarLifecycleRuntime.triggerHeaderSoftKey(service, mic);
            postToMain(() -> {
                try {
                    View again = findShownEntry(holder.getRootView(), VOICE_ENTRY_NAME, 0);
                    InputMethodService current = serviceRef.get();
                    if (again != null && current != null) {
                        GboardSecondToolbarLifecycleRuntime.triggerHeaderSoftKey(current, again);
                    }
                } catch (Throwable ignored) {
                }
            }, 450L);
        }

        private static View findShownEntry(View current, String entryName, int depth) {
            if (current == null || depth > 30 || current.getVisibility() != View.VISIBLE) {
                return null;
            }
            if (current.getId() != View.NO_ID) {
                try {
                    if (entryName.equals(
                            current.getResources().getResourceEntryName(current.getId()))
                            && current.isShown()) {
                        return current;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    View found = findShownEntry(group.getChildAt(index), entryName, depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static void setChevron(View toggle, boolean up) {
            if (toggle instanceof ViewGroup group && group.getChildCount() > 0
                    && group.getChildAt(0) instanceof ImageView image
                    && image.getDrawable() instanceof ChevronDrawable chevron
                    && chevron.up != up) {
                chevron.up = up;
                chevron.invalidateSelf();
                group.setContentDescription(up ? "Show toolbar" : "Hide toolbar");
            }
        }

        private static long voiceCheckedAt;
        private static boolean voiceActive;

        /** Gboard shows its pulsating mic circle only while voice typing listens. */
        private static boolean isVoiceActive(View holder) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - voiceCheckedAt < 250L) {
                return voiceActive;
            }
            voiceCheckedAt = now;
            voiceActive = findShownVoiceView(holder.getRootView(), 0);
            return voiceActive;
        }

        private static boolean findShownVoiceView(View current, int depth) {
            if (current == null || depth > 30 || current.getVisibility() != View.VISIBLE) {
                return false;
            }
            if (current.getClass().getName().endsWith("VoiceSolidPulsatingAnimationView")) {
                return current.isShown();
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    if (findShownVoiceView(group.getChildAt(index), depth + 1)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static void collectMenus(View current, List<View> out, int depth) {
            if (current == null || depth > 16) {
                return;
            }
            if (current.getId() != View.NO_ID) {
                try {
                    if (MENU_ENTRY_NAME.equals(
                            current.getResources().getResourceEntryName(current.getId()))) {
                        out.add(current);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    collectMenus(group.getChildAt(index), out, depth + 1);
                }
            }
        }

        /** The LinearLayout between menu and mic that holds the toolbar / suggestion switcher. */
        private static LinearLayout findHeaderStrip(ViewGroup scope) {
            View bar = findAccessPointsBar(scope, 0);
            if (bar == null || !(bar.getParent() instanceof View switcher)
                    || !(switcher.getParent() instanceof LinearLayout strip)) {
                return null;
            }
            return strip;
        }

        private static View findAccessPointsBar(View current, int depth) {
            if (current == null || depth > 4) {
                return null;
            }
            if (current.getClass().getName().endsWith(ACCESS_POINTS_BAR_SUFFIX)) {
                return current;
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    View found = findAccessPointsBar(group.getChildAt(index), depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static View findTagged(ViewGroup container) {
            return findTagged(container, TOGGLE_TAG);
        }

        private static View findTagged(ViewGroup container, String tag) {
            for (int index = 0; index < container.getChildCount(); index++) {
                View child = container.getChildAt(index);
                if (tag.equals(child.getTag())) {
                    return child;
                }
            }
            return null;
        }

        private static void removeToggles(View current, int depth) {
            if (!(current instanceof ViewGroup group) || depth > 16) {
                return;
            }
            for (int index = group.getChildCount() - 1; index >= 0; index--) {
                View child = group.getChildAt(index);
                if (TOGGLE_TAG.equals(child.getTag()) || VOICE_LANG_TAG.equals(child.getTag())
                        || BALANCE_TAG.equals(child.getTag())) {
                    group.removeViewAt(index);
                } else {
                    removeToggles(child, depth + 1);
                }
            }
        }

        private static View buildToggle(Context context) {
            Palette palette = Palette.from(context);
            FrameLayout container = new FrameLayout(context);
            container.setTag(TOGGLE_TAG);
            container.setClickable(true);
            container.setFocusable(false);
            container.setContentDescription("Show or hide the toolbar");
            container.setBackground(circleRipple(palette.ripple, dp(context, 20)));
            ImageView iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImageDrawable(new ChevronDrawable(palette.iconTint, dp(context, 2), true));
            int size = dp(context, 24);
            container.addView(iconView, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            container.setOnClickListener(view -> {
                try {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    toggleLive();
                } catch (Throwable ignored) {
                }
            });
            return container;
        }

        /** The second row's copy of the 4-squares key: Gboard's icon, Gboard's PRESS action. */
        static View buildMenuProxy(Context context, InputMethodService service,
                HeaderMetrics metrics) {
            View menu = menuRef.get();
            if (menu == null) {
                View holder = holderRef.get();
                List<View> menus = new ArrayList<>();
                collectMenus(holder, menus, 0);
                for (View candidate : menus) {
                    if (candidate.getParent() instanceof View scope && scope.isShown()) {
                        menu = candidate;
                        break;
                    }
                }
                if (menu == null && !menus.isEmpty()) {
                    menu = menus.get(0);
                }
                if (menu == null) {
                    return null;
                }
                menuRef = new WeakReference<>(menu);
                Boolean onRight = MENU_ON_RIGHT.get(menu);
                if (onRight == null && menu.getParent() instanceof View scope
                        && menu.getWidth() > 0 && scope.getWidth() > 0) {
                    onRight = menu.getLeft() > scope.getWidth() / 2;
                }
                if (onRight != null) {
                    lastMenuOnRight = onRight; // else not laid out yet: keep the known side
                }
            }
            Drawable icon = findIcon(menu, 0);
            if (icon == null) {
                return null;
            }
            ImageView source = findImageView(menu, 0);
            Palette palette = Palette.from(context);
            FrameLayout container = new FrameLayout(context);
            container.setTag("gboard-second-toolbar-menu");
            container.setClickable(true);
            container.setFocusable(false);
            container.setContentDescription(menu.getContentDescription());
            int buttonHeight = resolveButtonHeightPx(context, metrics.barHeightPx);
            container.setBackground(circleRipple(
                    palette.ripple, resolveRippleRadiusPx(context, buttonHeight)));
            ImageView iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setColorFilter(palette.iconTint, PorterDuff.Mode.SRC_IN);
            iconView.setImageDrawable(icon);
            container.addView(iconView, new FrameLayout.LayoutParams(
                    metrics.iconSizePx, metrics.iconSizePx, Gravity.CENTER));
            menuProxyIcon = new WeakReference<>(iconView);
            menuProxySource = source != null ? source.getDrawable() : null;
            final View realMenu = menu;
            container.setOnClickListener(view -> {
                try {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    InputMethodService current = serviceRef.get();
                    GboardSecondToolbarLifecycleRuntime.triggerHeaderSoftKey(
                            current != null ? current : service, realMenu);
                } catch (Throwable ignored) {
                }
            });
            return container;
        }

        private static WeakReference<ImageView> menuProxyIcon = new WeakReference<>(null);
        private static Drawable menuProxySource;

        /**
         * Gboard swaps its menu key between the 4 squares and an X while the menu is open. The
         * copy on the second row follows it, so a row built while the menu was open does not
         * keep the X.
         */
        static void syncMenuProxy(View menu) {
            ImageView proxy = menuProxyIcon.get();
            if (proxy == null || menu == null) {
                return;
            }
            ImageView source = findImageView(menu, 0);
            Drawable live = source != null ? source.getDrawable() : null;
            if (live == null || live == menuProxySource) {
                return;
            }
            Drawable.ConstantState state = live.getConstantState();
            if (state == null) {
                return;
            }
            menuProxySource = live;
            Drawable copy = state.newDrawable().mutate();
            copy.setColorFilter(Palette.from(proxy.getContext()).iconTint, PorterDuff.Mode.SRC_IN);
            proxy.setImageDrawable(copy);
        }

        private static ImageView findImageView(View current, int depth) {
            if (current == null || depth > 6) {
                return null;
            }
            if (current instanceof ImageView image && image.getDrawable() != null) {
                return image;
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    ImageView found = findImageView(group.getChildAt(index), depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static Drawable findIcon(View current, int depth) {
            if (current == null || depth > 6) {
                return null;
            }
            if (current instanceof ImageView image && image.getDrawable() != null) {
                Drawable.ConstantState state = image.getDrawable().getConstantState();
                return state != null ? state.newDrawable().mutate() : null;
            }
            if (current instanceof ViewGroup group) {
                for (int index = 0; index < group.getChildCount(); index++) {
                    Drawable found = findIcon(group.getChildAt(index), depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }
    }

    /** SwiftKey-style ^ / v chevron for the show/hide toolbar key. */
    static final class ChevronDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        boolean up;

        ChevronDrawable(int color, int strokePx, boolean up) {
            this.up = up;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokePx);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            float left = b.left + w * 0.22f;
            float right = b.left + w * 0.78f;
            float mid = b.left + w * 0.5f;
            float top = b.top + h * 0.36f;
            float bottom = b.top + h * 0.64f;
            path.reset();
            if (up) {
                path.moveTo(left, bottom);
                path.lineTo(mid, top);
                path.lineTo(right, bottom);
            } else {
                path.moveTo(left, top);
                path.lineTo(mid, bottom);
                path.lineTo(right, top);
            }
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return -1;
        }

        @Override
        public int getIntrinsicHeight() {
            return -1;
        }
    }

    private static final class Palette {
        final int iconTint;
        final int ripple;

        private Palette(int iconTint, int ripple) {
            this.iconTint = iconTint;
            this.ripple = ripple;
        }

        static Palette from(Context context) {
            int uiMode = nightUiMode(context);
            Integer cachedTint = cachedIconTintColor;
            if (cachedTint != null && cachedIconTintUiMode == uiMode) {
                int tint = cachedTint.intValue();
                return new Palette(tint, (tint & 0x00FFFFFF) | 0x26000000);
            }
            boolean night = uiMode == Configuration.UI_MODE_NIGHT_YES;
            if (night) {
                return new Palette(0xFFE8EAED, 0x33FFFFFF);
            }
            return new Palette(0xFF444746, 0x22000000);
        }
    }
}
