package com.serenova.mirrorlingo;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

/** 轻量诊断日志：内存环形缓冲 + 应用私有文件，可一键导出到「下载」目录。 */
public final class Logx {

    private static final String TAG = "ScreenTranslate";
    private static final int MAX = 400;
    private static final Deque<String> BUFFER = new ArrayDeque<>();
    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
    private static File file;
    private static Context app;

    private Logx() {}

    public static synchronized void init(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        file = new File(app.getFilesDir(), "runtime.log");
        i("app", "启动 v" + versionName(app));
    }

    private static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static synchronized void i(String tag, String msg) {
        append("I/" + tag + " " + msg);
    }

    public static synchronized void w(String tag, String msg) {
        append("W/" + tag + " " + msg);
    }

    public static synchronized void e(String tag, String msg, Throwable t) {
        StringBuilder sb = new StringBuilder("E/").append(tag).append(' ').append(msg);
        if (t != null) {
            sb.append(": ").append(t.getClass().getSimpleName());
            if (t.getMessage() != null) sb.append(' ').append(t.getMessage());
            StackTraceElement[] st = t.getStackTrace();
            for (int i = 0; i < Math.min(st.length, 6); i++) {
                sb.append("\n    at ").append(st[i].toString());
            }
        }
        append(sb.toString());
    }

    private static void append(String line) {
        String s = TIME.format(new Date()) + " " + line;
        BUFFER.addLast(s);
        while (BUFFER.size() > MAX) BUFFER.removeFirst();
        Log.i(TAG, s);
        if (file != null) {
            try {
                FileWriter w = new FileWriter(file, true);
                w.write(s);
                w.write('\n');
                w.close();
            } catch (Exception ignored) {}
        }
    }

    public static synchronized String dump() {
        StringBuilder sb = new StringBuilder();
        for (String s : BUFFER) sb.append(s).append('\n');
        return sb.toString();
    }

    /** 导出到系统「下载」目录，方便用户把文件发回来。 */
    public static String export(Context c) throws Exception {
        String fromFile = readFile();
        String mem = dump();
        String text = "===== 文件日志 =====\n" + fromFile + "\n===== 本次运行 =====\n" + mem;
        String name = "镜译-诊断日志.txt";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("无法创建下载文件");
            OutputStream os = c.getContentResolver().openOutputStream(uri);
            os.write(text.getBytes("UTF-8"));
            os.flush();
            os.close();
            v.clear();
            v.put(MediaStore.Downloads.IS_PENDING, 0);
            c.getContentResolver().update(uri, v, null, null);
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File f = new File(dir, name);
            FileWriter w = new FileWriter(f, false);
            w.write(text);
            w.close();
        }
        return name;
    }

    /** 兜底读取私有日志文件（进程重启后内存缓冲丢失时用）。 */
    public static String readFile() {
        if (file == null || !file.exists()) return "";
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static void installCrashHandler() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                e("crash", "线程 " + t.getName() + " 未捕获异常", e);
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }
}
