package com.local.colorflowsolver;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Array;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes2.dex */
public class OverlayService extends AccessibilityService {
    private static final int MAX_IMAGE_EDGE = 1600;
    private static final int MAX_BATCH_TAPS = 5;
    private static final long LEVEL_SETTLE_MS = 3000L;
    private static final long LEVEL_PINCH_DURATION_MS = 350L;
    private static final long ARROW_TAP_DURATION_MS = 35L;
    private static final long POST_TAP_SCAN_DELAY_MS = 200L;
    private static final String SOLVER_URL = "file:///android_asset/solver.html";
    private static final String TAG = "ArrowGameSolver";
    private LinearLayout bar;
    private boolean bombLevel;
    private boolean busy;
    private boolean closed;
    private DisplayManager displays;
    private Button drag;
    private Geometry geometry;
    private boolean gestureInFlight;
    private boolean levelZoomInProgress;
    private boolean awaitingLevelOpen;
    private long lastCaptureStarted;
    private long levelSettleUntil;
    private long lastProgressAt;
    private int levelPinchesRemaining;
    private int stallPanStep;
    private AlertDialog levelPicker;
    private Button levels;
    private int levelsCleared;
    private Marks marks;
    private boolean performDrag;
    private long progressDeadline;
    private boolean ready;
    private int recoveredClears;
    private int resultWindowId;
    private boolean singleTapsOnly;
    private Button solve;
    private int ticket;
    private WebView web;
    private WindowManager windows;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int levelLimit = 999;
    private String bombPlanNotice = "";
    private int windowId = -1;
    private String windowPackage = "";
    private final Runnable timeout = new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda5
        @Override // java.lang.Runnable
        public final void run() {
            OverlayService.this.lambda$new$0();
        }
    };
    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() { // from class: com.local.colorflowsolver.OverlayService.1
        @Override // android.hardware.display.DisplayManager.DisplayListener
        public void onDisplayAdded(int id) {
        }

        @Override // android.hardware.display.DisplayManager.DisplayListener
        public void onDisplayRemoved(int id) {
            if (id != 0) {
                return;
            }
            if (!OverlayService.this.performDrag) {
                OverlayService.this.clear();
            } else {
                OverlayService.this.restartRun();
            }
        }

        @Override // android.hardware.display.DisplayManager.DisplayListener
        public void onDisplayChanged(int id) {
            if (id == 0 && OverlayService.this.geometry != null && !OverlayService.this.geometry.equals(OverlayService.this.displayGeometry())) {
                if (!OverlayService.this.performDrag) {
                    OverlayService.this.clear();
                } else {
                    OverlayService.this.restartRun();
                }
            }
        }
    };

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$0() {
        fail(this.ticket, "Board scan timed out.");
    }

    /* JADX INFO: Access modifiers changed from: private */
    static final class Geometry {
        private final int height;
        private final int rotation;
        private final int width;

        private Geometry(int width, int height, int rotation) {
            this.width = width;
            this.height = height;
            this.rotation = rotation;
        }

        @Override
        public final boolean equals(Object o) {
            if (!(o instanceof Geometry other)) return false;
            return width == other.width && height == other.height && rotation == other.rotation;
        }

        @Override
        public final int hashCode() {
            int result = Integer.hashCode(width);
            result = 31 * result + Integer.hashCode(height);
            return 31 * result + Integer.hashCode(rotation);
        }

        public int height() {
            return this.height;
        }

        public int rotation() {
            return this.rotation;
        }

        public final String toString() {
            return "Geometry[width=" + width + ", height=" + height + ", rotation=" + rotation + "]";
        }

        public int width() {
            return this.width;
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    protected void onServiceConnected() {
        if (this.bar != null) {
            return;
        }
        this.windows = (WindowManager) getSystemService(WindowManager.class);
        this.displays = (DisplayManager) getSystemService(DisplayManager.class);
        this.marks = new Marks();
        WindowManager.LayoutParams markerWindow = overlayParams(-1, -1, 16);
        markerWindow.gravity = 51;
        markerWindow.setFitInsetsTypes(0);
        markerWindow.layoutInDisplayCutoutMode = 3;
        this.windows.addView(this.marks, markerWindow);
        this.bar = new LinearLayout(this);
        this.bar.setBackgroundColor(-585817814);
        this.drag = button("Start", new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda11
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$onServiceConnected$1();
            }
        });
        this.drag.setEnabled(false);
        this.bar.addView(this.drag);
        this.solve = button("Solve", new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda12
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$onServiceConnected$2();
            }
        });
        this.solve.setEnabled(false);
        this.bar.addView(this.solve);
        this.levels = button("Levels " + this.levelLimit, new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda13
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.chooseLevelLimit();
            }
        });
        this.bar.addView(this.levels);
        this.bar.addView(button("Clear", new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda14
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.clear();
            }
        }));
        this.bar.addView(button("Stop", new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda15
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$onServiceConnected$3();
            }
        }));
        WindowManager.LayoutParams controls = overlayParams(-2, -2, 0);
        controls.gravity = 53;
        controls.y = dp(48.0f);
        this.windows.addView(this.bar, controls);
        this.displays.registerDisplayListener(this.displayListener, this.main);
        createSolver();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onServiceConnected$1() {
        capture(true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onServiceConnected$2() {
        capture(false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onServiceConnected$3() {
        clear();
        this.bar.setVisibility(8);
        disableSelf();
    }

    private WindowManager.LayoutParams overlayParams(int width, int height, int flags) {
        return new WindowManager.LayoutParams(width, height, 2032, flags | 8 | 256, -3);
    }

    private Button button(String label, final Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12.0f);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8.0f), 0, dp(8.0f), 0);
        button.setOnClickListener(new View.OnClickListener() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda1
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                action.run();
            }
        });
        return button;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void chooseLevelLimit() {
        if (this.busy || this.levelPicker != null) {
            return;
        }
        ContextThemeWrapper theme = new ContextThemeWrapper(this, android.R.style.Theme_Material_Light_Dialog_Alert);
        final EditText input = new EditText(theme);
        input.setInputType(2);
        input.setSingleLine(true);
        input.setText(Integer.toString(this.levelLimit));
        input.selectAll();
        final CheckBox singleTaps = new CheckBox(theme);
        singleTaps.setText("Single taps on every level");
        singleTaps.setChecked(this.singleTapsOnly);
        LinearLayout settings = new LinearLayout(theme);
        settings.setOrientation(1);
        settings.setPadding(dp(20.0f), 0, dp(20.0f), 0);
        settings.addView(input);
        settings.addView(singleTaps);
        final AlertDialog dialog = new AlertDialog.Builder(theme).setTitle("Levels to clear").setView(settings).setNegativeButton("Cancel", (DialogInterface.OnClickListener) null).setPositiveButton("Set", (DialogInterface.OnClickListener) null).create();
        this.levelPicker = dialog;
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda2
            @Override // android.content.DialogInterface.OnDismissListener
            public final void onDismiss(DialogInterface dialogInterface) {
                OverlayService.this.lambda$chooseLevelLimit$5(dialogInterface);
            }
        });
        dialog.getWindow().setType(2032);
        dialog.getWindow().setSoftInputMode(5);
        dialog.show();
        input.requestFocus();
        dialog.getButton(-1).setOnClickListener(new View.OnClickListener() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda3
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                OverlayService.this.lambda$chooseLevelLimit$6(input, singleTaps, dialog, view);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$chooseLevelLimit$5(DialogInterface ignored) {
        this.levelPicker = null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$chooseLevelLimit$6(EditText input, CheckBox singleTaps, AlertDialog dialog, View view) {
        try {
            int count = Integer.parseInt(input.getText().toString());
            if (count < 1) {
                throw new NumberFormatException();
            }
            this.levelLimit = count;
            this.singleTapsOnly = singleTaps.isChecked();
            updateControls();
            dialog.dismiss();
        } catch (NumberFormatException e) {
            input.setError("Enter a positive whole number");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public Geometry displayGeometry() {
        Display display = this.displays.getDisplay(0);
        if (display == null) {
            return null;
        }
        Point size = new Point();
        display.getRealSize(size);
        return new Geometry(size.x, size.y, display.getRotation());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void createSolver() {
        try {
            this.web = new WebView(this);
            this.web.getSettings().setJavaScriptEnabled(true);
            this.web.getSettings().setAllowFileAccess(false);
            this.web.getSettings().setAllowContentAccess(false);
            this.web.getSettings().setBlockNetworkLoads(true);
            this.web.addJavascriptInterface(new Bridge(), "NativeResult");
            this.web.setWebViewClient(new AnonymousClass2());
            this.web.loadUrl(SOLVER_URL);
        } catch (RuntimeException e) {
            destroySolver();
            showMessage("Puzzle solver needs a working Android System WebView.");
        }
    }

    /* renamed from: com.local.colorflowsolver.OverlayService$2, reason: invalid class name */
    class AnonymousClass2 extends WebViewClient {
        AnonymousClass2() {
        }

        @Override // android.webkit.WebViewClient
        public void onPageFinished(final WebView view, String url) {
            if (view != OverlayService.this.web || !OverlayService.SOLVER_URL.equals(url)) {
                return;
            }
            view.evaluateJavascript("typeof runCapture === 'function' && typeof scanBoard === 'function'", new ValueCallback() { // from class: com.local.colorflowsolver.OverlayService$2$$ExternalSyntheticLambda0
                @Override // android.webkit.ValueCallback
                public final void onReceiveValue(Object obj) {
                    OverlayService.AnonymousClass2.this.lambda$onPageFinished$0(view, (String) obj);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onPageFinished$0(WebView view, String result) {
            if (OverlayService.this.closed || view != OverlayService.this.web) {
                return;
            }
            OverlayService.this.ready = "true".equals(result);
            OverlayService.this.updateControls();
            if (!OverlayService.this.ready) {
                OverlayService.this.showMessage("Could not load the puzzle solver.");
            }
        }

        @Override // android.webkit.WebViewClient
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return true;
        }

        @Override // android.webkit.WebViewClient
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (view == OverlayService.this.web && !OverlayService.this.closed) {
                OverlayService.this.ready = false;
                if (OverlayService.this.performDrag) {
                    OverlayService.this.restartRun();
                } else {
                    OverlayService.this.clear();
                }
                OverlayService.this.destroySolver();
                OverlayService.this.createSolver();
                OverlayService.this.showMessage("Puzzle solver restarted.");
                return true;
            }
            return true;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void destroySolver() {
        if (this.web == null) {
            return;
        }
        this.web.removeJavascriptInterface("NativeResult");
        this.web.destroy();
        this.web = null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void clear() {
        this.ticket++;
        this.busy = false;
        this.performDrag = false;
        this.gestureInFlight = false;
        this.levelZoomInProgress = false;
        this.awaitingLevelOpen = false;
        this.levelSettleUntil = 0L;
        this.levelPinchesRemaining = 0;
        this.stallPanStep = 0;
        this.geometry = null;
        this.main.removeCallbacks(this.timeout);
        if (this.marks != null) {
            this.marks.points = null;
            this.marks.invalidate();
        }
        if (this.bar != null) {
            this.bar.setVisibility(0);
        }
        updateControls();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateControls() {
        StringBuilder sb;
        String str;
        boolean enabled = (!this.ready || this.busy || this.closed) ? false : true;
        if (this.solve != null) {
            this.solve.setEnabled(enabled);
        }
        if (this.drag != null) {
            this.drag.setEnabled(enabled);
        }
        if (this.levels != null) {
            this.levels.setEnabled((this.busy || this.closed) ? false : true);
            Button button = this.levels;
            if (this.busy && this.performDrag) {
                sb = new StringBuilder().append(this.levelsCleared);
                str = "/";
            } else {
                sb = new StringBuilder();
                str = "Levels ";
            }
            button.setText(sb.append(str).append(this.levelLimit).toString());
        }
    }

    private void capture(boolean moveCollector) {
        if (!this.ready || this.busy || this.closed) {
            return;
        }
        if (!hasForegroundApp()) {
            showMessage("Open an arrow game first.");
            return;
        }
        clear();
        this.geometry = displayGeometry();
        if (this.geometry == null) {
            showMessage("Display unavailable.");
            return;
        }
        this.busy = true;
        this.performDrag = moveCollector;
        this.levelsCleared = 0;
        this.recoveredClears = 0;
        this.bombLevel = false;
        this.bombPlanNotice = "";
        this.levelSettleUntil = 0L;
        this.awaitingLevelOpen = moveCollector;
        this.lastProgressAt = SystemClock.uptimeMillis();
        this.levelPinchesRemaining = moveCollector ? 2 : 0;
        this.stallPanStep = 0;
        updateControls();
        this.progressDeadline = SystemClock.uptimeMillis() + 30000;
        queueCapture(this.ticket, 0L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void queueCapture(final int request, long delay) {
        final Geometry expected = this.geometry;
        this.main.removeCallbacks(this.timeout);
        this.main.postDelayed(this.timeout, 30000L);
        this.main.postDelayed(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda6
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$queueCapture$8(request, expected);
            }
        }, delay);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$queueCapture$8(final int request, final Geometry expected) {
        if (isCurrent(request)) {
            this.bar.setVisibility(4);
            long screenshotSpacing = this.performDrag ? (this.lastCaptureStarted + 350) - SystemClock.uptimeMillis() : 0L;
            this.main.postDelayed(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda9
                @Override // java.lang.Runnable
                public final void run() {
                    OverlayService.this.lambda$queueCapture$7(request, expected);
                }
            }, Math.max(150L, screenshotSpacing));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void waitForProgress(int request, String reason, boolean stalled) {
        if (stalled && this.performDrag) {
            long sinceProgress = SystemClock.uptimeMillis() - this.lastProgressAt;
            if (sinceProgress >= 7000L && startStallPan(request)) {
                return;
            }
            if (sinceProgress < 7000L) {
                queueCapture(request, Math.min(750L, 7000L - sinceProgress));
                return;
            }
        }
        if (SystemClock.uptimeMillis() < this.progressDeadline) {
            queueCapture(request, 750L);
        } else {
            fail(request, reason);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* renamed from: takeCapture, reason: merged with bridge method [inline-methods] */
    public void lambda$queueCapture$7(int request, Geometry expected) {
        if (isCurrent(request)) {
            if (this.performDrag && this.levelZoomInProgress) {
                queueCapture(request, 100L);
                return;
            }
            long settleDelay = this.levelSettleUntil - SystemClock.uptimeMillis();
            if (this.performDrag && settleDelay > 0L) {
                queueCapture(request, settleDelay);
                return;
            }
            this.lastCaptureStarted = SystemClock.uptimeMillis();
            if (this.performDrag && waitForGameWindow(request)) {
                return;
            }
            int capturedWindow = this.windowId;
            try {
                takeScreenshot(0, getMainExecutor(), new AnonymousClass3(request, expected, capturedWindow));
            } catch (RuntimeException e) {
                fail(request, "Screen capture unavailable. Re-enable Arrow Game Solver in Accessibility settings.");
            }
        }
    }

    /* renamed from: com.local.colorflowsolver.OverlayService$3, reason: invalid class name */
    class AnonymousClass3 implements AccessibilityService.TakeScreenshotCallback {
        final /* synthetic */ int val$capturedWindow;
        final /* synthetic */ Geometry val$expected;
        final /* synthetic */ int val$request;

        AnonymousClass3(int i, Geometry geometry, int i2) {
            this.val$request = i;
            this.val$expected = geometry;
            this.val$capturedWindow = i2;
        }

        @Override // android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
        public void onSuccess(final AccessibilityService.ScreenshotResult screenshot) {
            if (OverlayService.this.isCurrent(this.val$request)) {
                ExecutorService executorService = OverlayService.this.worker;
                final int i = this.val$request;
                final Geometry geometry = this.val$expected;
                final int i2 = this.val$capturedWindow;
                executorService.execute(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$3$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        OverlayService.AnonymousClass3.this.lambda$onSuccess$0(i, geometry, i2, screenshot);
                    }
                });
                return;
            }
            screenshot.getHardwareBuffer().close();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onSuccess$0(int request, Geometry expected, int capturedWindow, AccessibilityService.ScreenshotResult screenshot) {
            OverlayService.this.convertScreenshot(request, expected, capturedWindow, screenshot);
        }

        @Override // android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
        public void onFailure(int errorCode) {
            if (OverlayService.this.performDrag && errorCode == 3) {
                OverlayService.this.waitForProgress(this.val$request, "Screen capture is busy. Autoplay stopped.", false);
            } else {
                OverlayService.this.fail(this.val$request, OverlayService.this.screenshotError(errorCode));
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String screenshotError(int code) {
        switch (code) {
            case 2:
                return "Re-enable Arrow Game Solver in Accessibility settings.";
            case 3:
                return "Wait a moment and tap Solve again.";
            case 4:
            case 5:
            default:
                return "Screen capture unavailable (" + code + "). Try again.";
            case 6:
                return "This screen blocks screenshots.";
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void convertScreenshot(final int request, Geometry expected, final int capturedWindow, AccessibilityService.ScreenshotResult screenshot) {
        HardwareBuffer buffer;
        Bitmap hardware = null;
        Bitmap software = null;
        Bitmap scaled = null;
        try {
            try {
                buffer = screenshot.getHardwareBuffer();
                try {
                    hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
                } catch (Throwable th) {
                    if (buffer != null) {
                        try {
                            buffer.close();
                        } catch (Throwable th2) {
                            th.addSuppressed(th2);
                        }
                    }
                    throw th;
                }
            } catch (Throwable th3) {
                if (0 != 0 && 0 != 0) {
                    scaled.recycle();
                }
                if (0 != 0) {
                    software.recycle();
                }
                if (0 != 0) {
                    hardware.recycle();
                }
                throw th3;
            }
        } catch (RuntimeException e) {
            this.main.post(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda8
                @Override // java.lang.Runnable
                public final void run() {
                    OverlayService.this.lambda$convertScreenshot$11(request);
                }
            });
            if (0 != 0 && 0 != 0) {
                scaled.recycle();
            }
            if (0 != 0) {
                software.recycle();
            }
            if (0 == 0) {
                return;
            }
        }
        if (hardware == null) {
            throw new IllegalStateException("Missing screenshot bitmap");
        }
        int width = hardware.getWidth();
        int height = hardware.getHeight();
        if (width == expected.width() && height == expected.height()) {
            Bitmap software2 = hardware.copy(Bitmap.Config.ARGB_8888, false);
            if (software2 == null) {
                throw new IllegalStateException("Could not copy screenshot bitmap");
            }
            float scale = Math.min(1.0f, 1600.0f / Math.max(width, height));
            Bitmap scaled2 = scale == 1.0f ? software2 : Bitmap.createScaledBitmap(software2, Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)), true);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!scaled2.compress(Bitmap.CompressFormat.PNG, 100, bytes)) {
                throw new IllegalStateException("Could not encode screenshot");
            }
            final String image = "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), 2);
            this.main.post(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda7
                @Override // java.lang.Runnable
                public final void run() {
                    OverlayService.this.lambda$convertScreenshot$10(request, capturedWindow, image);
                }
            });
            if (buffer != null) {
                buffer.close();
            }
            if (scaled2 != null && scaled2 != software2) {
                scaled2.recycle();
            }
            if (software2 != null) {
                software2.recycle();
            }
            if (hardware == null) {
                return;
            }
            hardware.recycle();
            return;
        }
        this.main.post(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$convertScreenshot$9(request);
            }
        });
        if (buffer != null) {
            buffer.close();
        }
        if (0 != 0 && 0 != 0) {
            scaled.recycle();
        }
        if (0 != 0) {
            software.recycle();
        }
        if (hardware != null) {
            hardware.recycle();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$convertScreenshot$9(int request) {
        fail(request, "Screenshot size changed. Tap Solve again.");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$convertScreenshot$10(int request, int capturedWindow, String image) {
        if (isCurrent(request)) {
            if (capturedWindow != this.windowId) {
                waitForProgress(request, "Waiting for the game window to settle.", false);
                return;
            }
            this.resultWindowId = capturedWindow;
            this.bar.setVisibility(0);
            Log.d(TAG, "Screenshot ready for recognition.");
            this.web.evaluateJavascript("runCapture(" + JSONObject.quote(image) + "," + request + "," + this.performDrag + "," + (this.levelLimit - this.recoveredClears) + "," + (this.singleTapsOnly || this.bombLevel) + "," + this.awaitingLevelOpen + ")", null);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$convertScreenshot$11(int request) {
        fail(request, "Could not read the screenshot.");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean isCurrent(int request) {
        if (this.closed || !this.busy || request != this.ticket) {
            return false;
        }
        if (this.geometry.equals(displayGeometry())) {
            return true;
        }
        if (this.performDrag) {
            restartRun();
        } else {
            clear();
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void fail(int request, String message) {
        if (this.closed || request != this.ticket || !this.busy) {
            return;
        }
        if (this.performDrag && this.levelsCleared < this.levelLimit) {
            Log.w(TAG, message + " Retrying autoplay.");
            restartRun();
        } else {
            clear();
            showMessage(message);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void restartRun() {
        int request = this.ticket + 1;
        this.ticket = request;
        this.recoveredClears = this.levelsCleared;
        this.gestureInFlight = false;
        this.levelZoomInProgress = false;
        this.bar.setVisibility(0);
        this.main.removeCallbacks(this.timeout);
        resumeWhenReady(request);
    }

    private void resumeWhenReady(final int request) {
        this.main.postDelayed(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$$ExternalSyntheticLambda10
            @Override // java.lang.Runnable
            public final void run() {
                OverlayService.this.lambda$resumeWhenReady$12(request);
            }
        }, 1500L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$resumeWhenReady$12(int request) {
        if (this.closed || !this.busy || !this.performDrag || request != this.ticket) {
            return;
        }
        Geometry visibleDisplay = displayGeometry();
        if (!this.ready || visibleDisplay == null || !hasForegroundApp()) {
            resumeWhenReady(request);
            return;
        }
        this.geometry = visibleDisplay;
        this.progressDeadline = SystemClock.uptimeMillis() + 30000;
        queueCapture(request, 0L);
    }

    private boolean hasForegroundApp() {
        return this.windowPackage != null
                && !this.windowPackage.isEmpty()
                && !this.windowPackage.equals(getPackageName())
                && !this.windowPackage.equals("com.android.systemui");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void showMessage(String message) {
        Log.w(TAG, message);
        Toast.makeText(this, message, 0).show();
    }

    public final class Bridge {
        public Bridge() {
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$finish$0(int request, String json) {
            OverlayService.this.applyResult(request, json);
        }

        @JavascriptInterface
        public void finish(final int request, final String json) {
            OverlayService.this.main.post(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$Bridge$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    OverlayService.Bridge.this.lambda$finish$0(request, json);
                }
            });
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void applyResult(final int request, String json) {
        if (isCurrent(request)) {
            if (this.resultWindowId != this.windowId) {
                waitForProgress(request, "Waiting for the game window to settle.", false);
                return;
            }
            if (this.performDrag && waitForGameWindow(request)) {
                return;
            }
            Log.d(TAG, "Recognition result received.");
            try {
                JSONObject result = new JSONObject(json);
                this.bombLevel |= result.optBoolean("bombLevel");
                if (result.has("error")) {
                    fail(request, result.getString("error"));
                    return;
                }
                if (this.performDrag && this.awaitingLevelOpen && result.optBoolean("levelOpened")) {
                    this.awaitingLevelOpen = false;
                    this.levelSettleUntil = SystemClock.uptimeMillis() + LEVEL_SETTLE_MS;
                    this.lastProgressAt = this.levelSettleUntil;
                    this.progressDeadline = SystemClock.uptimeMillis() + 30000L;
                    pinchInDuringSettle(request);
                    return;
                }
                if (result.optBoolean("wait")) {
                    String reason = result.optString("reason", "Could not verify the board.");
                    if (this.performDrag && result.optBoolean("bombPlanBlocked") && !reason.equals(this.bombPlanNotice)) {
                        this.bombPlanNotice = reason;
                        showMessage(reason);
                    }
                    if (this.performDrag && result.optBoolean("rulerPending") && SystemClock.uptimeMillis() < this.progressDeadline) {
                        queueCapture(request, 90L);
                        return;
                    } else if (this.performDrag) {
                        waitForProgress(request, reason, result.optBoolean("stalled"));
                        return;
                    } else {
                        fail(request, reason);
                        return;
                    }
                }
                if (this.performDrag && result.has("finished")) {
                    int finished = this.recoveredClears + result.getInt("finished");
                    clear();
                    showMessage(finished == 1 ? "Cleared 1 level." : "Cleared " + finished + " levels.");
                    return;
                }
                String kind = result.optString("kind");
                if (this.performDrag && "next".equals(kind)) {
                    this.levelsCleared = this.recoveredClears + result.getInt("levelsCleared");
                    updateControls();
                }
                JSONArray points = result.getJSONArray("points");
                int maximumPoints = (this.performDrag && "batch".equals(kind)) ? MAX_BATCH_TAPS : 1;
                if (points.length() < 1 || points.length() > maximumPoints) {
                    throw new IllegalArgumentException();
                }
                int i = 2;
                float[][] path = (float[][]) Array.newInstance((Class<?>) Float.TYPE, points.length(), 2);
                int i2 = 0;
                while (i2 < path.length) {
                    JSONArray point = points.getJSONArray(i2);
                    int axis = 0;
                    while (axis < i) {
                        int i3 = i2;
                        float value = (float) point.getDouble(axis);
                        if (value <= 0.0f || value >= 1.0f) {
                            throw new IllegalArgumentException();
                        }
                        path[i3][axis] = value;
                        axis++;
                        i2 = i3;
                        i = 2;
                    }
                    i2++;
                    i = 2;
                }
                if (!this.performDrag) {
                    this.marks.radius = dp(11.0f);
                    this.marks.points = path;
                    this.marks.invalidate();
                    this.main.removeCallbacks(this.timeout);
                    this.busy = false;
                    updateControls();
                    return;
                }
                this.gestureInFlight = true;
                tapArrow(request, path, 0, kind);
            } catch (Exception e) {
                fail(request, "Could not verify a move.");
            }
        }
    }

    private boolean startStallPan(int request) {
        if (this.stallPanStep >= 3 || !isCurrent(request)) {
            return false;
        }
        if (waitForGameWindow(request)) {
            return true;
        }
        float[] offsets = {-0.25f, 0.50f, -0.25f};
        float offset = offsets[this.stallPanStep];
        float startX = (0.5f - offset * 0.5f) * this.geometry.width();
        float endX = startX + offset * this.geometry.width();
        GestureDescription.Builder swipe = new GestureDescription.Builder();
        for (int finger : new int[]{-1, 1}) {
            float y = this.geometry.height() * (0.53f + finger * 0.045f);
            Path path = new Path();
            path.moveTo(startX, y);
            path.lineTo(endX, y);
            swipe.addStroke(new GestureDescription.StrokeDescription(path, 0L, 1000L));
        }
        this.gestureInFlight = true;
        dispatchMove(request, swipe.build(), "stall-pan", null, -1);
        return true;
    }

    private void pinchInDuringSettle(int request) {
        if (!isCurrent(request) || !this.performDrag || this.levelZoomInProgress) {
            return;
        }
        long remaining = this.levelSettleUntil - SystemClock.uptimeMillis();
        if (this.levelPinchesRemaining <= 0 || remaining <= LEVEL_PINCH_DURATION_MS + 150L) {
            queueCapture(request, Math.max(0L, remaining));
            return;
        }
        if (waitForGameWindow(request)) {
            return;
        }
        float centerX = this.geometry.width() * 0.5f;
        float centerY = this.geometry.height() * 0.53f;
        float spread = Math.min(this.geometry.width(), this.geometry.height());
        float start = spread * 0.18f;
        float end = spread * 0.08f;
        GestureDescription.Builder pinch = new GestureDescription.Builder();
        for (int direction : new int[]{-1, 1}) {
            Path finger = new Path();
            finger.moveTo(centerX + direction * start, centerY);
            finger.lineTo(centerX + direction * end, centerY);
            pinch.addStroke(new GestureDescription.StrokeDescription(finger, 0L, LEVEL_PINCH_DURATION_MS));
        }
        this.levelPinchesRemaining--;
        this.levelZoomInProgress = true;
        if (!dispatchGesture(pinch.build(), new AnonymousClass4(request, "level-zoom", -1, null), this.main)) {
            this.levelZoomInProgress = false;
            queueCapture(request, Math.max(0L, this.levelSettleUntil - SystemClock.uptimeMillis()));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void tapArrow(int request, float[][] points, int index, String kind) {
        if ("batch".equals(kind)) {
            int[] origin = new int[2];
            this.bar.getLocationOnScreen(origin);
            RectF controls = new RectF(origin[0] - 2, origin[1] - 2,
                    origin[0] + this.bar.getWidth() + 2, origin[1] + this.bar.getHeight() + 2);
            GestureDescription.Builder batch = new GestureDescription.Builder();
            for (float[] point : points) {
                float x = point[0] * this.geometry.width();
                float y = point[1] * this.geometry.height();
                if (controls.contains(x, y)) {
                    fail(request, "Controls overlap the arrow.");
                    return;
                }
                Path path = new Path();
                path.moveTo(x, y);
                batch.addStroke(new GestureDescription.StrokeDescription(path, 0L, ARROW_TAP_DURATION_MS));
            }
            dispatchMove(request, batch.build(), kind, points, -1);
            return;
        }
        float[] point = points[index];
        int[] origin = new int[2];
        this.bar.getLocationOnScreen(origin);
        RectF controls = new RectF(origin[0] - 2, origin[1] - 2, origin[0] + this.bar.getWidth() + 2, origin[1] + this.bar.getHeight() + 2);
        float x = point[0] * this.geometry.width();
        float y = point[1] * this.geometry.height();
        if (controls.contains(x, y)) {
            fail(request, "Controls overlap the arrow.");
            return;
        }
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, ARROW_TAP_DURATION_MS)).build();
        dispatchMove(request, gesture, kind, points, index);
    }

    /* renamed from: com.local.colorflowsolver.OverlayService$4, reason: invalid class name */
    class AnonymousClass4 extends AccessibilityService.GestureResultCallback {
        final /* synthetic */ int val$index;
        final /* synthetic */ String val$kind;
        final /* synthetic */ float[][] val$points;
        final /* synthetic */ int val$request;

        AnonymousClass4(int i, String str, int i2, float[][] fArr) {
            this.val$request = i;
            this.val$kind = str;
            this.val$index = i2;
            this.val$points = fArr;
        }

        @Override // android.accessibilityservice.AccessibilityService.GestureResultCallback
        public void onCompleted(GestureDescription gesture) {
            if (OverlayService.this.isCurrent(this.val$request)) {
                OverlayService.this.gestureInFlight = false;
                if ("level-zoom".equals(this.val$kind)) {
                    OverlayService.this.levelZoomInProgress = false;
                    long remaining = OverlayService.this.levelSettleUntil - SystemClock.uptimeMillis();
                    if (OverlayService.this.levelPinchesRemaining > 0 &&
                            remaining > LEVEL_PINCH_DURATION_MS + 150L) {
                        OverlayService.this.main.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                OverlayService.this.pinchInDuringSettle(AnonymousClass4.this.val$request);
                            }
                        }, 80L);
                    } else {
                        OverlayService.this.queueCapture(this.val$request, Math.max(0L, remaining));
                    }
                    return;
                }
                if ("next".equals(this.val$kind)) {
                    OverlayService.this.awaitingLevelOpen = true;
                    OverlayService.this.levelPinchesRemaining = 2;
                    OverlayService.this.stallPanStep = 0;
                    OverlayService.this.bombLevel = false;
                    OverlayService.this.levelSettleUntil = 0L;
                    OverlayService.this.lastProgressAt = SystemClock.uptimeMillis();
                }
                if ("stall-pan".equals(this.val$kind)) {
                    OverlayService.this.stallPanStep = (OverlayService.this.stallPanStep + 1) % 3;
                    OverlayService.this.lastProgressAt = SystemClock.uptimeMillis();
                    OverlayService.this.progressDeadline = OverlayService.this.lastProgressAt + 23000L;
                    OverlayService.this.queueCapture(this.val$request, 350L);
                    return;
                }
                if (!"level-zoom".equals(this.val$kind) && !"grid".equals(this.val$kind) &&
                        !"ruler".equals(this.val$kind) && !"next".equals(this.val$kind)) {
                    OverlayService.this.lastProgressAt = SystemClock.uptimeMillis();
                    OverlayService.this.progressDeadline = OverlayService.this.lastProgressAt + 23000L;
                }
                OverlayService.this.progressDeadline = SystemClock.uptimeMillis() + 23000;
                if ("batch".equals(this.val$kind)) {
                    for (int batchIndex = 0; batchIndex < this.val$points.length; batchIndex++) {
                        OverlayService.this.web.evaluateJavascript(
                                "confirmBatchTap(" + this.val$request + "," + batchIndex + ")", null);
                    }
                    OverlayService.this.queueCapture(this.val$request, POST_TAP_SCAN_DELAY_MS);
                    return;
                }
                final int next = this.val$index + 1;
                if (this.val$points == null || next >= this.val$points.length) {
                    long delay = "ruler".equals(this.val$kind) ? 0L
                            : "grid".equals(this.val$kind) ? 800L : POST_TAP_SCAN_DELAY_MS;
                    OverlayService.this.queueCapture(this.val$request, delay);
                    return;
                }
                final int boardWindow2 = OverlayService.this.windowId;
                Handler handler2 = OverlayService.this.main;
                final int i3 = this.val$request;
                final float[][] fArr = this.val$points;
                final String str = this.val$kind;
                handler2.postDelayed(new Runnable() { // from class: com.local.colorflowsolver.OverlayService$4$$ExternalSyntheticLambda1
                    @Override // java.lang.Runnable
                    public final void run() {
                        OverlayService.AnonymousClass4.this.lambda$onCompleted$1(i3, boardWindow2, fArr, next, str);
                    }
                }, 90L);
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public /* synthetic */ void lambda$onCompleted$1(int request, int boardWindow, float[][] points, int next, String kind) {
            if (!OverlayService.this.isCurrent(request) || OverlayService.this.waitForGameWindow(request)) {
                return;
            }
            if (OverlayService.this.windowId == boardWindow) {
                OverlayService.this.tapArrow(request, points, next, kind);
            } else {
                OverlayService.this.queueCapture(request, 0L);
            }
        }

        @Override // android.accessibilityservice.AccessibilityService.GestureResultCallback
        public void onCancelled(GestureDescription gesture) {
            if (OverlayService.this.isCurrent(this.val$request)) {
                OverlayService.this.gestureInFlight = false;
                if ("level-zoom".equals(this.val$kind)) {
                    OverlayService.this.levelZoomInProgress = false;
                    long remaining = OverlayService.this.levelSettleUntil - SystemClock.uptimeMillis();
                    if (OverlayService.this.levelPinchesRemaining > 0 &&
                            remaining > LEVEL_PINCH_DURATION_MS + 150L) {
                        OverlayService.this.main.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                OverlayService.this.pinchInDuringSettle(AnonymousClass4.this.val$request);
                            }
                        }, 100L);
                    } else {
                        OverlayService.this.queueCapture(this.val$request, Math.max(0L, remaining));
                    }
                    return;
                }
                OverlayService.this.queueCapture(this.val$request, 250L);
            }
        }
    }

    private void dispatchMove(int request, GestureDescription gesture, String kind, float[][] points, int index) {
        if (!dispatchGesture(gesture, new AnonymousClass4(request, kind, index, points), this.main)) {
            fail(request, "Android rejected the gesture.");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean waitForGameWindow(int request) {
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.isActive() && window.getType() != 4) {
                if (window.getId() == this.windowId) {
                    return false;
                }
                if (window.getType() == 3) {
                    this.progressDeadline = SystemClock.uptimeMillis() + 23000;
                    this.bar.setVisibility(0);
                    queueCapture(request, 350L);
                    return true;
                }
            }
        }
        return false;
    }

    private final class Marks extends View {
        private final int[] origin;
        private final Paint paint;
        private float[][] points;
        private float radius;

        Marks() {
            super(OverlayService.this);
            this.paint = new Paint(1);
            this.origin = new int[2];
            setImportantForAccessibility(2);
            this.paint.setStyle(Paint.Style.STROKE);
        }

        @Override // android.view.View
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (this.points == null || OverlayService.this.geometry == null || !OverlayService.this.geometry.equals(OverlayService.this.displayGeometry())) {
                return;
            }
            getLocationOnScreen(this.origin);
            Path path = new Path();
            for (int i = 0; i < this.points.length; i++) {
                float x = MarkerCoordinates.localPixel(this.points[i][0], OverlayService.this.geometry.width(), this.origin[0]);
                float y = MarkerCoordinates.localPixel(this.points[i][1], OverlayService.this.geometry.height(), this.origin[1]);
                if (i == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }
            }
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeWidth(OverlayService.this.dp(7.0f));
            this.paint.setColor(-16777216);
            canvas.drawPath(path, this.paint);
            this.paint.setStrokeWidth(OverlayService.this.dp(4.0f));
            this.paint.setColor(-12976250);
            canvas.drawPath(path, this.paint);
            int[] iArr = {0, this.points.length - 1};
            for (int i2 = 0; i2 < 2; i2++) {
                int end = iArr[i2];
                float x2 = MarkerCoordinates.localPixel(this.points[end][0], OverlayService.this.geometry.width(), this.origin[0]);
                float y2 = MarkerCoordinates.localPixel(this.points[end][1], OverlayService.this.geometry.height(), this.origin[1]);
                float f = this.radius;
                if (end == 0) {
                    f *= 0.65f;
                }
                canvas.drawCircle(x2, y2, f, this.paint);
            }
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null) {
            return;
        }
        String name = event.getPackageName().toString();
        if (name.equals(getPackageName())) {
            return;
        }
        if (this.performDrag && name.equals("com.android.systemui")) {
            return;
        }
        boolean changedPackage = !name.equals(this.windowPackage);
        if (changedPackage || this.windowId != event.getWindowId()) {
            this.windowPackage = name;
            this.windowId = event.getWindowId();
            if (this.performDrag) {
                if (changedPackage) {
                    restartRun();
                    return;
                }
                return;
            }
            clear();
        }
    }

    @Override // android.accessibilityservice.AccessibilityService
    public void onInterrupt() {
        if (!this.performDrag) {
            clear();
        }
    }

    @Override // android.app.Service
    public void onDestroy() {
        this.closed = true;
        if (this.levelPicker != null) {
            this.levelPicker.dismiss();
        }
        this.main.removeCallbacksAndMessages(null);
        if (this.displays != null) {
            this.displays.unregisterDisplayListener(this.displayListener);
        }
        if (this.bar != null && this.bar.isAttachedToWindow()) {
            this.windows.removeViewImmediate(this.bar);
        }
        if (this.marks != null && this.marks.isAttachedToWindow()) {
            this.windows.removeViewImmediate(this.marks);
        }
        destroySolver();
        this.worker.shutdown();
        super.onDestroy();
    }
}
