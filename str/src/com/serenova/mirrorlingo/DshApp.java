package com.serenova.mirrorlingo;

import android.app.Application;

public class DshApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Logx.init(this);
        Logx.installCrashHandler();
        Logx.i("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + " / Android " + android.os.Build.VERSION.RELEASE
                + " (API " + android.os.Build.VERSION.SDK_INT + ")");
        // 先把 OCR 原生库加载一遍，失败要能看到原因而不是静默闪退
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Class.forName("com.googlecode.tesseract.android.TessBaseAPI");
                    Logx.i("native", "tesseract 原生库加载成功");
                } catch (Throwable t) {
                    Logx.e("native", "tesseract 原生库加载失败", t);
                }
            }
        }, "native-preload").start();
    }
}
