package com.serenova.mirrorlingo;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;

/** 把当前帧存到「下载」，用于排查译文位置不准的问题。 */
public final class Shot {

    private static final String NAME = "镜译-最新截图.jpg";

    private Shot() {}

    public static void save(Context c, Bitmap bmp) {
        if (bmp == null) return;
        if (Build.VERSION.SDK_INT < 29) return;
        ContentResolver cr = c.getContentResolver();
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        try {
            Cursor cur = cr.query(collection, new String[]{MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=?", new String[]{NAME}, null);
            if (cur != null) {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    Uri old = Uri.withAppendedPath(collection, String.valueOf(id));
                    try { cr.delete(old, null, null); } catch (Exception ignored) {}
                }
                cur.close();
            }
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, NAME);
            v.put(MediaStore.Downloads.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = cr.insert(collection, v);
            if (uri == null) return;
            OutputStream os = cr.openOutputStream(uri);
            Bitmap out = bmp;
            if (bmp.getWidth() > 1000) {
                out = Bitmap.createScaledBitmap(bmp, 1000, bmp.getHeight() * 1000 / bmp.getWidth(), true);
            }
            out.compress(Bitmap.CompressFormat.JPEG, 82, os);
            os.flush();
            os.close();
            if (out != bmp) out.recycle();
            v.clear();
            v.put(MediaStore.Downloads.IS_PENDING, 0);
            cr.update(uri, v, null, null);
            Logx.i("shot", "已保存 " + NAME);
        } catch (Throwable t) {
            Logx.e("shot", "保存截图失败", t);
        }
    }
}
