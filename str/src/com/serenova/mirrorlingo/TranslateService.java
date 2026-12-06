package com.serenova.mirrorlingo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 前台服务：持有截屏会话，负责抓帧、识别、翻译、展示。 */
public class TranslateService extends Service implements Overlay.Callback {

    private static final String TAG = "TranslateService";
    public static final String ACTION_START = "com.serenova.mirrorlingo.START";
    public static final String ACTION_STOP = "com.serenova.mirrorlingo.STOP";
    public static final String ACTION_TRANSLATE = "com.serenova.mirrorlingo.TRANSLATE";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";

    private static volatile boolean running;

    public static boolean isRunning() { return running; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService worker;
    private Overlay overlay;
    private Ocr ocr;
    private PpOcr ppOcr;

    private MediaProjectionManager mpm;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;

    private int capW, capH, capDpi;
    private int realW, realH;
    private Bitmap lastFrame;
    private Bitmap cleanFrame;
    private Bitmap lastCleanFrame;
    private long lastFrameAt;
    private TextUtil.Hash lastHashObj = new TextUtil.Hash();
    private boolean hasHash;
    private long lastShotAt;
    private boolean processing;
    private boolean capturePending;
    private boolean autoScan;
    private boolean paused;
    private boolean screenOn = true;
    private boolean stopped;
    private volatile boolean frameWanted;
    private volatile long hideAtNanos;
    private long captureStartedAt;
    private boolean autoCheckPending;
    private MediaProjection.Callback projectionCallback;
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener prefListener;

    private String lastText = "";
    private final LinkedHashMap<String, String> transCache =
            new LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) {
                    return size() > 400;
                }
            };
    private List<String> lastOrig = new ArrayList<>();
    private List<String> lastTrans = new ArrayList<>();
    private List<Rect> lastBoxes = new ArrayList<>();
    private int lastBaseLineH;
    private int lastBmpW, lastBmpH;

    private final Runnable autoTask = new Runnable() {
        @Override public void run() {
            if (stopped || !autoScan) return;
            if (paused) {
                main.postDelayed(this, 1500);
                return;
            }
            if (!screenOn) {
                main.postDelayed(this, 1200);
                return;
            }
            if (processing || capturePending || autoCheckPending) {
                main.postDelayed(this, 600);
                return;
            }
            autoCheckPending = true;
            main.postDelayed(autoCheck, 60);
        }
    };

    private final Runnable autoCheck = new Runnable() {
        @Override public void run() {
            autoCheckPending = false;
            if (stopped || !autoScan) return;
            Bitmap f = lastFrame;
            if (f != null) {
                // 忽略状态栏/导航栏和自家悬浮窗，避免无意义的重扫
                List<Rect> ignore = new ArrayList<>();
                int w = f.getWidth(), hgt = f.getHeight();
                ignore.add(new Rect(0, 0, w, (int) (hgt * 0.045f)));
                ignore.add(new Rect(0, (int) (hgt * 0.965f), w, hgt));
                try { overlay.collectOccluders(w, hgt, ignore); } catch (Throwable ignored) {}
                TextUtil.Hash h = TextUtil.averageHash(f, ignore);
                if (!hasHash) {
                    lastHashObj = h;
                    hasHash = true;
                    main.postDelayed(autoTask, 1000);
                    return;
                }
                if (TextUtil.hamming(h, lastHashObj) <= 4) {
                    main.postDelayed(autoTask, 1000);
                    return;
                }
                lastHashObj = h;
            }
            captureAndTranslate(false);
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) screenOn = false;
            else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                screenOn = true;
                if (autoScan && !stopped) {
                    main.removeCallbacks(autoTask);
                    main.postDelayed(autoTask, 900);
                }
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        Log.i(TAG, "onCreate");
        Logx.i("svc", "onCreate");
        worker = Executors.newSingleThreadExecutor();
        mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        ocr = new Ocr(this);
        overlay = new Overlay(this, this);
        prefListener = new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override public void onSharedPreferenceChanged(android.content.SharedPreferences p, String key) {
                if ("inplace".equals(key) && !Prefs.inPlace(TranslateService.this)) {
                    main.post(new Runnable() {
                        @Override public void run() { overlay.hideInPlace(); }
                    });
                }
            }
        };
        getSharedPreferences("screentranslate", MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(prefListener);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, f);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_TRANSLATE.equals(action)) {
            if (running) captureAndTranslate(true);
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action) || action == null) {
            int code = intent == null ? 0 : intent.getIntExtra(EXTRA_CODE, 0);
            Intent data = null;
            if (intent != null && Build.VERSION.SDK_INT >= 33) {
                data = intent.getParcelableExtra(EXTRA_DATA, Intent.class);
            } else if (intent != null) {
                data = (Intent) intent.getParcelableExtra(EXTRA_DATA);
            }
            startAsForeground();
            if (data != null) {
                startCapture(code, data);
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        startAsForeground();
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        try {
            startAsForegroundInner();
        } catch (Throwable t) {
            Logx.e("svc", "startForeground 失败", t);
            stopSelf();
        }
    }

    private void startAsForegroundInner() {
        NotificationChannel ch = new NotificationChannel("translate",
                "屏幕翻译", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2,
                new Intent(this, TranslateService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(this, "translate")
                .setContentTitle("镜译正在运行")
                .setContentText("点悬浮气泡翻译当前屏幕，长按气泡打开菜单")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentIntent(pi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "停止", stop).build());
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(101, n);
        }
    }

    private void startCapture(int code, Intent data) {
        try {
            startCaptureInner(code, data);
        } catch (Throwable t) {
            Logx.e("svc", "启动截屏异常", t);
            try { overlay.toast("启动截屏失败：" + t.getClass().getSimpleName()); } catch (Throwable ignored) {}
            stopSelf();
        }
    }

    private void startCaptureInner(int code, Intent data) {
        if (projection != null) {
            releaseCapture();
        }
        try {
            projection = mpm.getMediaProjection(code, data);
        } catch (Exception e) {
            overlay.toast("获取截屏权限失败：" + e.getMessage());
            stopSelf();
            return;
        }
        if (projection == null) {
            overlay.toast("截屏授权无效，请重新开始");
            stopSelf();
            return;
        }
        projectionCallback = new MediaProjection.Callback() {
            @Override public void onStop() {
                Log.i(TAG, "projection stopped by system/user");
                long sec = Math.max(0, (System.currentTimeMillis() - captureStartedAt) / 1000);
                Logx.w("projection", "系统停止截屏，已持续 " + sec + "s");
                if (!stopped) {
                    overlay.toast("截屏被系统停止（页面含密码/隐私内容时常见）");
                    stopSelf();
                }
            }
        };
        projection.registerCallback(projectionCallback, main);

        autoScan = Prefs.autoScan(this);
        paused = false;
        overlay.setPaused(false);
        lastHashObj = new TextUtil.Hash();
        hasHash = false;
        lastShotAt = 0;
        cleanFrame = null;
        lastCleanFrame = null;
        lastFrameAt = 0;
        lastText = "";
        captureStartedAt = System.currentTimeMillis();
        Logx.i("svc", "截屏就绪 " + capW + "x" + capH + " auto=" + autoScan
                + " engine=" + Prefs.engine(this) + " dir=" + Prefs.dir(this));
        buildDisplay();
        overlay.refreshScreenSize();
        try {
            overlay.showBubble();
        } catch (Exception e) {
            overlay.toast(e.getMessage());
            stopSelf();
            return;
        }
        running = true;
        frameWanted = true;
        overlay.setBubbleText("译");
        DeepSeek.warmUp(this);
        if (autoScan) {
            main.removeCallbacks(autoTask);
            main.postDelayed(autoTask, 1500);
        }
    }

    private void buildDisplay() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        realW = dm.widthPixels;
        realH = dm.heightPixels;
        capDpi = dm.densityDpi;
        int targetW = Math.min(realW, 1080);
        int targetH = (int) (realH * (targetW / (float) realW));
        targetW &= ~1;
        targetH &= ~1;
        capW = Math.max(2, targetW);
        capH = Math.max(2, targetH);

        if (reader != null) reader.close();
        if (display != null) display.release();

        reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override public void onImageAvailable(ImageReader r) {
                Image img = null;
                try {
                    img = r.acquireLatestImage();
                    if (img == null) return;
                    long now = System.currentTimeMillis();
                    if (!frameWanted && now - lastFrameAt < 450) return;
                    Bitmap bmp = toBitmap(img);
                    if (bmp != null) {
                        if (frameWanted) {
                            cleanFrame = bmp;
                            frameWanted = false;
                        }
                        lastFrame = bmp;
                        lastFrameAt = now;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "frame error", e);
                } finally {
                    if (img != null) try { img.close(); } catch (Exception ignored) {}
                }
            }
        }, main);

        try {
            display = projection.createVirtualDisplay("screentranslate", capW, capH, capDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, main);
        } catch (Exception e) {
            overlay.toast("创建截屏画面失败：" + e.getMessage());
            stopSelf();
        }
    }

    private Bitmap toBitmap(Image img) {
        Image.Plane plane = img.getPlanes()[0];
        ByteBuffer buf = plane.getBuffer();
        buf.rewind();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int w = img.getWidth();
        int h = img.getHeight();
        int rowPadding = rowStride - pixelStride * w;
        int bmpW = w + rowPadding / pixelStride;
        Bitmap bmp = Bitmap.createBitmap(bmpW, h, Bitmap.Config.ARGB_8888);
        bmp.copyPixelsFromBuffer(buf);
        if (bmpW != w) {
            Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, w, h);
            bmp.recycle();
            bmp = cropped;
        }
        return bmp;
    }

    // ---------------- 覆写 Overlay.Callback ----------------

    @Override public void onTranslateNow() {
        if (overlay.isMenuShowing()) {
            overlay.hideMenu();
            return;
        }
        if (paused) {
            setPaused(false);
            overlay.toast("已继续翻译");
            return;
        }
        captureAndTranslate(true);
    }

    @Override public void onTogglePause() {
        setPaused(!paused);
        overlay.toast(paused ? "已暂停翻译" : "已继续翻译");
    }

    private void setPaused(boolean p) {
        paused = p;
        overlay.setPaused(p);
        if (p) {
            main.removeCallbacks(autoTask);
            overlay.setBubbleText("‖");
        } else {
            overlay.setBubbleText(paused ? "‖" : (autoScan ? "自" : "译"));
            if (autoScan && !stopped) {
                main.removeCallbacks(autoTask);
                main.postDelayed(autoTask, 500);
            }
        }
    }

    @Override public void onAdjustFont(int delta) {
        float v = Prefs.fontScale(this) + delta * 0.1f;
        Prefs.fontScale(this, v);
        overlay.invalidateInPlace();
        overlay.toast("字体 " + Math.round(Prefs.fontScale(this) * 100) + "%");
    }

    @Override public void onClearTranslations() {
        lastText = "";
        if (lastBoxes != null) lastBoxes.clear();
        lastTrans.clear();
        lastOrig.clear();
        overlay.clearTranslations();
        overlay.toast("已清除译文");
    }

    @Override public void onAdjustAlpha(int delta) {
        float v = Prefs.boxAlpha(this) + delta * 0.1f;
        Prefs.boxAlpha(this, v);
        overlay.invalidateInPlace();
        overlay.toast("透明度 " + Math.round(Prefs.boxAlpha(this) * 100) + "%");
    }

    @Override public void onAdjustBox(int delta) {
        float v = Prefs.boxScale(this) + delta * 0.1f;
        Prefs.boxScale(this, v);
        overlay.invalidateInPlace();
        overlay.toast("框大小 " + Math.round(Prefs.boxScale(this) * 100) + "%");
    }

    @Override public void onToggleAuto() {
        autoScan = !autoScan;
        Prefs.autoScan(this, autoScan);
        if (autoScan) {
            lastHashObj = new TextUtil.Hash();
            hasHash = false;
            main.removeCallbacks(autoTask);
            main.postDelayed(autoTask, 600);
            overlay.toast("自动扫描已开启");
        } else {
            main.removeCallbacks(autoTask);
            overlay.toast("自动扫描已关闭");
        }
    }

    @Override public void onToggleInPlace() {
        boolean v = !Prefs.inPlace(this);
        Prefs.inPlace(this, v);
        if (!v) {
            overlay.hideInPlace();
        } else if (!lastBoxes.isEmpty()) {
            applyInPlace(lastBoxes, lastTrans, lastBmpW, lastBmpH);
        }
        overlay.toast(v ? "原位覆盖已开启" : "原位覆盖已关闭");
    }

    @Override public void onOpenSettings() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
    }

    @Override public void onStopService() {
        shutdown();
    }

    private void shutdown() {
        if (stopped) return;
        stopped = true;
        Logx.i("svc", "关闭翻译");
        main.removeCallbacksAndMessages(null);
        try { overlay.destroy(); } catch (Throwable t) { Logx.e("svc", "销毁悬浮窗失败", t); }
        releaseCapture();
        stopSelf();
    }

    // ---------------- 抓帧 ----------------

    private void captureAndTranslate(boolean manual) {
        if (!running || stopped) return;
        if (paused) {
            if (manual) overlay.toast("已暂停，点气泡继续");
            return;
        }
        if (processing || capturePending) return;
        startCaptureAttempt(0, manual);
    }

    private void startCaptureAttempt(final int attempt, final boolean manual) {
        capturePending = true;
        overlay.setBubbleText("…");
        // 短暂隐藏自家悬浮层，取一张干净帧（只有画面真的变化时才会走到这里）
        cleanFrame = null;
        hideAtNanos = android.os.SystemClock.elapsedRealtimeNanos();
        frameWanted = true;
        overlay.setContentHidden(true);
        overlay.setBubbleHidden(true);
        main.postDelayed(new Runnable() {
            @Override public void run() {
                Bitmap bmp = cleanFrame;
                if (bmp == null && attempt == 0) {
                    Logx.w("capture", "干净帧为空，重试");
                    startCaptureAttempt(1, manual);
                    return;
                }
                capturePending = false;
                overlay.setBubbleHidden(false);
                if (bmp == null) {
                    // 兜底：用最近一帧，宁可偶尔带旧译文，也不要卡死
                    bmp = lastFrame;
                    Logx.w("capture", "干净帧为空，退回最近一帧");
                }
                if (bmp == null) {
                    Logx.w("capture", "没有可用画面");
                    overlay.setBubbleText("译");
                    overlay.toast("没有拿到画面，请重新开始翻译");
                    if (autoScan) main.postDelayed(autoTask, 1200);
                    return;
                }
                lastCleanFrame = bmp;
                Logx.i("capture", "拿到画面 " + bmp.getWidth() + "x" + bmp.getHeight());
                final Bitmap frame = bmp;
                final java.util.List<Rect> occ = new ArrayList<>();
                analyze(frame, occ, manual);
            }
        }, 300);
    }

    private void analyze(final Bitmap bmp, final java.util.List<Rect> occ, final boolean manual) {
        if (stopped) return;
        processing = true;
        final long t0 = System.currentTimeMillis();
        final String enginePref = Prefs.engine(this);
        final String srcPref = Prefs.srcLang(this);
        final String dstPref = Prefs.dstLang(this);
        final int bmpW = bmp.getWidth();
        final int bmpH = bmp.getHeight();
        worker.execute(new Runnable() {
            @Override public void run() {
                try {
                    String ocrPref = Prefs.ocrLang(TranslateService.this);
                    List<Ocr.Line> lines = null;
                    String src = "auto".equals(srcPref) ? "en" : srcPref;
                    PpOcr.Pack ppPack = PpOcr.packForSource("auto".equals(srcPref) ? "zh" : srcPref);
                    String ocrEng = Prefs.ocrEngine(TranslateService.this);
                    boolean ppWanted;
                    if ("tess".equals(ocrEng)) ppWanted = false;
                    else if ("ppocr".equals(ocrEng)) ppWanted = true;
                    else ppWanted = PpOcr.hasPack(TranslateService.this, ppPack.code);
                    if (ppWanted) {
                        try {
                            if (ppOcr == null) ppOcr = new PpOcr();
                            ppOcr.init(TranslateService.this, ppPack.code);
                            lines = ppOcr.recognize(bmp);
                            if (lines != null && !lines.isEmpty()) {
                                StringBuilder join = new StringBuilder();
                                for (Ocr.Line l : lines) join.append(l.text).append(' ');
                                src = "auto".equals(srcPref)
                                        ? TextUtil.detectScript(join.toString()) : srcPref;
                            } else {
                                lines = null;
                            }
                        } catch (Throwable t) {
                            Logx.e("ppocr", "PP-OCR 失败，回退 Tesseract", t);
                            lines = null;
                        }
                    }
                    if (lines == null) {
                        if ("vert".equals(ocrEng)) {
                            lines = ocr.recognize(bmp, "jpn_vert+chi_sim_vert", occ, 5);
                            src = "ja";
                        } else if ("auto".equals(srcPref) && "auto".equals(ocrPref)) {
                            Ocr.AutoResult ar = ocr.recognizeAuto(bmp, occ);
                            lines = ar.lines;
                            src = ar.src;
                        } else {
                            src = "auto".equals(srcPref) ? "en" : srcPref;
                            lines = ocr.recognize(bmp, Ocr.modelFor(ocrPref, src), occ);
                        }
                    }
                    final List<Ocr.Line> found = filterBars(lines);
                    if (found.isEmpty()) {
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (stopped) return;
                                overlay.setContentHidden(false);
                                overlay.setBubbleText("译");
                                if (Prefs.showPanel(TranslateService.this) || !Prefs.inPlace(TranslateService.this)) {
                                    overlay.showError("没有识别到可翻译的文字。\n换个界面或等页面加载完再试。");
                                } else {
                                    overlay.toast("没有识别到可翻译的文字");
                                }
                                finishProcessing();
                            }
                        });
                        return;
                    }

                    StringBuilder all = new StringBuilder();
                    for (Ocr.Line l : found) all.append(l.text).append('\n');
                    String dir = src + "-" + dstPref;
                    Logx.i("ocr", "识别 " + found.size() + " 行，方向 " + dir
                            + " cjk=" + String.format(java.util.Locale.CHINA, "%.2f", TextUtil.cjkRatio(all.toString()))
                            + " 预览 " + TextUtil.truncate(all.toString().replace('\n', '|'), 70));

                    // 漫画模式：先把 OCR 行合并成对话块，再整段翻译
                    int lineN = found.size();
                    int[][] rects = new int[lineN][4];
                    String[] lineTexts = new String[lineN];
                    for (int i = 0; i < lineN; i++) {
                        Ocr.Line l = found.get(i);
                        rects[i] = new int[]{l.box.left, l.box.top, l.box.right, l.box.bottom};
                        lineTexts[i] = TextUtil.truncate(l.text, 300);
                    }
                    boolean vertMode = "vert".equals(ocrEng);
                    List<Blocks.Block> blocks = (!vertMode && Prefs.comicMode(TranslateService.this))
                            ? Blocks.group(rects, lineTexts, bmpW, bmpH)
                            : Blocks.perLine(rects, lineTexts);
                    if (blocks.size() > 30) {
                        blocks = new ArrayList<>(blocks.subList(0, 30));
                    }
                    List<String> translated = new ArrayList<>(
                            java.util.Collections.nCopies(blocks.size(), ""));
                    List<String> payload = new ArrayList<>();
                    List<Integer> missIdx = new ArrayList<>();
                    for (int i = 0; i < blocks.size(); i++) {
                        String textKey = blocks.get(i).text;
                        String hit = transCache.get(textKey);
                        if (hit != null) {
                            translated.set(i, hit);
                        } else {
                            missIdx.add(i);
                            payload.add(textKey);
                        }
                    }
                    Logx.i("blocks", "行 " + lineN + " → 块 " + blocks.size()
                            + " 缓存命中 " + (blocks.size() - payload.size()));

                    String label;
                    int color;
                    String note = null;

                    boolean hasKey = !Prefs.key(TranslateService.this).isEmpty();
                    if (payload.isEmpty()) {
                        label = "缓存";
                        color = Ui.DIM;
                        note = "全部命中缓存 · 0 请求";
                    } else {
                        DeepSeek.Result dsr = null;
                        if (Prefs.ENGINE_DS.equals(enginePref) || Prefs.ENGINE_AUTO.equals(enginePref)) {
                            dsr = DeepSeek.translate(TranslateService.this, payload, src, dstPref);
                            if (!dsr.ok) Logx.w("ds", "翻译失败：" + dsr.error);
                        }
                        if (dsr != null && dsr.ok && dsr.lines.size() == payload.size()) {
                            for (int j = 0; j < payload.size(); j++) {
                                String tr = dsr.lines.get(j);
                                translated.set(missIdx.get(j), tr);
                                transCache.put(payload.get(j), tr);
                            }
                            label = "DeepSeek";
                            color = Ui.ACCENT;
                            note = "新翻译 " + payload.size() + " 段 · 缓存 "
                                    + (blocks.size() - payload.size()) + " 段";
                        } else if (Prefs.ENGINE_OFFLINE.equals(enginePref)
                                || Prefs.ENGINE_AUTO.equals(enginePref) || !hasKey) {
                            boolean offlineOk = ("en".equals(src) && "zh".equals(dstPref))
                                    || ("zh".equals(src) && "en".equals(dstPref));
                            if (!offlineOk) {
                                throw new Exception("离线词典只支持中英互译，请切到 DeepSeek 或改语言");
                            }
                            Offline.load(TranslateService.this);
                            for (int j = 0; j < payload.size(); j++) {
                                String tr = Offline.translate(TranslateService.this, payload.get(j), dir);
                                translated.set(missIdx.get(j), tr);
                                transCache.put(payload.get(j), tr);
                            }
                            label = "离线建议";
                            if (!hasKey) {
                                color = Ui.WARN;
                                note = "未填 DeepSeek Key，先用离线建议";
                            } else if (!Prefs.ENGINE_OFFLINE.equals(enginePref)) {
                                color = Ui.WARN;
                                note = "DeepSeek 失败：" + TextUtil.truncate(dsr == null ? "未知" : dsr.error, 40) + " · 已切离线";
                            } else {
                                color = Ui.GREEN;
                                note = "离线词典逐词对照";
                            }
                        } else {
                            throw new Exception(dsr == null ? "未配置翻译引擎" : dsr.error);
                        }
                    }
                    Logx.i("engine", label + " / " + note);                    Logx.i("engine", label + " / " + note);

                    // 回填到每个对话块
                    List<String> origAll = new ArrayList<>();
                    List<String> transAll = new ArrayList<>();
                    List<Rect> boxes = new ArrayList<>();
                    java.util.List<Integer> lineHs = new ArrayList<>();
                    for (int i = 0; i < blocks.size(); i++) {
                        Blocks.Block b = blocks.get(i);
                        String value = i < translated.size() ? translated.get(i) : "";
                        if (value == null || value.trim().isEmpty()) value = b.text;
                        origAll.add(b.text);
                        transAll.add(value);
                        boxes.add(new Rect(b.l, b.t, b.r, b.b));
                        lineHs.add(b.lineHeight);
                    }

                    if (note == null) {
                        long ms = System.currentTimeMillis() - t0;
                        note = String.format(java.util.Locale.CHINA, "%d 段 · %.1fs · %s",
                                origAll.size(), ms / 1000.0,
                                DeepSeek.langName(src) + " → " + DeepSeek.langName(dstPref));
                    }
                    final List<String> fo = origAll, ft = transAll;
                    final List<Rect> fb = boxes;
                    final int flh = median(lineHs);
                    final String fl = label;
                    final int fc = color;
                    final String fn = note;
                    final String ftext = payload.toString();

                    main.post(new Runnable() {
                        @Override public void run() {
                            lastText = ftext;
                            lastOrig = fo;
                            lastTrans = ft;
                            lastBoxes = fb;
                            lastBaseLineH = flh;
                            lastBmpW = bmpW;
                            lastBmpH = bmpH;
                            renderResult(found, fo, ft, fb, bmpW, bmpH, fl, fc, fn, manual);
                        }
                    });
                } catch (final Throwable e) {
                    Log.w(TAG, "analyze failed", e);
                    Logx.e("analyze", "识别或翻译失败", e);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (stopped) return;
                            overlay.setContentHidden(false);
                            overlay.setBubbleText("译");
                            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                            if (Prefs.showPanel(TranslateService.this) || !Prefs.inPlace(TranslateService.this)) {
                                overlay.showError("识别/翻译失败：\n" + msg);
                            } else {
                                overlay.toast("翻译失败：" + TextUtil.truncate(msg, 40));
                            }
                            finishProcessing();
                        }
                    });
                }
            }
        });
    }

    /** 去掉状态栏和底部导航栏里的时间/电量等文字。 */
    private List<Ocr.Line> filterBars(List<Ocr.Line> lines) {
        if (lines.isEmpty() || realH <= 0) return lines;
        float scale = capH / (float) realH;
        int statusId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int statusPx = statusId > 0 ? getResources().getDimensionPixelSize(statusId) : Ui.dp(this, 26);
        int navId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        int navPx = navId > 0 ? getResources().getDimensionPixelSize(navId) : Ui.dp(this, 48);
        int topBmp = (int) (statusPx * scale * 0.85f);
        int bottomBmp = (int) (capH - navPx * scale * 0.7f);
        List<Ocr.Line> out = new ArrayList<>();
        for (Ocr.Line l : lines) {
            if (l.box.bottom <= topBmp) continue;
            if (l.box.top >= bottomBmp) continue;
            out.add(l);
        }
        return out;
    }

    private void renderResult(List<Ocr.Line> found, List<String> orig, List<String> trans,
                              List<Rect> boxes, int bmpW, int bmpH,
                              String label, int color, String note, boolean manual) {
        if (stopped) return;
        try {
            overlay.setContentHidden(false);
            // 底部面板默认不弹：只有在设置里打开，或关闭了原位覆盖时才需要它
            boolean wantPanel = Prefs.showPanel(this) || !Prefs.inPlace(this);
            if (!wantPanel) overlay.hidePanel();
            overlay.setBubbleText(paused ? "‖" : (autoScan ? "自" : "译"));
            if (wantPanel) {
                overlay.showResult(orig, trans, label, color, note);
            }
            if (Prefs.inPlace(this)) {
                applyInPlace(boxes, trans, bmpW, bmpH);
            }
        } catch (Throwable t) {
            Logx.e("ui", "显示结果失败", t);
        }
        hasHash = false;
        finishProcessing();
        // 等译文真正画上去之后再存调试截图
        if (Prefs.saveShot(this)) {
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    long now = System.currentTimeMillis();
                    if (now - lastShotAt < 3000) return;
                    lastShotAt = now;
                    final Bitmap f = lastFrame;
                    if (f != null) {
                        worker.execute(new Runnable() {
                            @Override public void run() { Shot.save(TranslateService.this, f); }
                        });
                    }
                }
            }, 1200);
        }
    }

    private void applyInPlace(List<Rect> boxes, List<String> trans, int bmpW, int bmpH) {
        Bitmap f = lastCleanFrame;
        if (f != null && (f.getWidth() != bmpW || f.getHeight() != bmpH)) f = null;
        overlay.showInPlace(boxes, trans, bmpW, bmpH, f,
                boxes == lastBoxes ? lastBaseLineH : 0);
    }

    private static int median(List<Integer> values) {
        if (values == null || values.isEmpty()) return 0;
        List<Integer> copy = new ArrayList<>(values);
        java.util.Collections.sort(copy);
        return copy.get(copy.size() / 2);
    }

    private void finishProcessing() {
        processing = false;
        if (stopped) return;
        if (autoScan) {
            main.removeCallbacks(autoTask);
            main.postDelayed(autoTask, 900);
        }
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (projection != null && running) {
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (projection != null && !stopped) {
                        overlay.refreshScreenSize();
                        buildDisplay();
                    }
                }
            }, 600);
        }
    }

    private void releaseCapture() {
        if (display != null) {
            try { display.release(); } catch (Exception ignored) {}
            display = null;
        }
        if (reader != null) {
            try { reader.close(); } catch (Exception ignored) {}
            reader = null;
        }
        if (projectionCallback != null) {
            try { projection.unregisterCallback(projectionCallback); } catch (Exception ignored) {}
            projectionCallback = null;
        }
        if (projection != null) {
            try { projection.stop(); } catch (Exception ignored) {}
            projection = null;
        }
        lastFrame = null;
    }

    @Override public void onDestroy() {
        stopped = true;
        running = false;
        main.removeCallbacksAndMessages(null);
        try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
        if (prefListener != null) {
            try {
                getSharedPreferences("screentranslate", MODE_PRIVATE)
                        .unregisterOnSharedPreferenceChangeListener(prefListener);
            } catch (Exception ignored) {}
        }
        overlay.destroy();
        releaseCapture();
        if (worker != null) {
            final Ocr o = ocr;
            try {
                worker.execute(new Runnable() {
                    @Override public void run() { o.close(); }
                });
            } catch (Exception ignored) {}
            worker.shutdown();
        }
        stopForeground(true);
        super.onDestroy();
        Log.i(TAG, "onDestroy");
        Logx.i("svc", "onDestroy");
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
