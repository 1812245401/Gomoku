package com.gomoku;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import java.io.IOException;
import java.io.InputStream;

/** Bound bitmap allocations before decoding an untrusted document. No URI is persisted. */
final class BoardImage {
    private BoardImage() {}

    static Bitmap read(ContentResolver resolver,Uri uri) throws IOException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) throw new IOException();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        decode(resolver,uri,bounds);
        int w = bounds.outWidth, h = bounds.outHeight;
        if (Math.min(w,h) < 150 || Math.max(w,h) > 32768)
            throw new IllegalArgumentException("截图尺寸不合适，请保留完整清晰的棋盘");
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        // Decode into writable software memory so a transparent diagram does
        // not need a second, full-size allocation just for its paper background.
        opts.inMutable = true;
        while (Math.max(w,h) > 2600*opts.inSampleSize ||
                (long)w*h > 4200000L*opts.inSampleSize*opts.inSampleSize) opts.inSampleSize*=2;
        Bitmap source = decode(resolver,uri,opts);
        if (source == null) throw new IOException();
        if (source.getWidth() > 2600 || source.getHeight() > 2600 ||
                (long)source.getWidth()*source.getHeight() > 4210000)
            throw new IOException("解码尺寸超出预期");
        if (source.hasAlpha()) {
            android.graphics.Canvas paper = new android.graphics.Canvas(source);
            paper.drawColor(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.DST_OVER);
            source.setHasAlpha(false);
        }
        Matrix matrix = new Matrix();
        if (Build.VERSION.SDK_INT>=24 && "image/jpeg".equals(bounds.outMimeType)) {
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in!=null) {
                    int orientation = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
                    switch(orientation) {
                        case 2: matrix.setScale(-1,1); break;
                        case 3: matrix.setRotate(180); break;
                        case 4: matrix.setScale(1,-1); break;
                        case 5: matrix.setRotate(90); matrix.postScale(-1,1); break;
                        case 6: matrix.setRotate(90); break;
                        case 7: matrix.setRotate(270); matrix.postScale(-1,1); break;
                        case 8: matrix.setRotate(270); break;
                    }
                }
            } catch (IOException ignored) {
                // Missing Exif data is fine for a screenshot.
            }
        }
        float scale = Math.min(1f,1840f/Math.max(source.getWidth(),source.getHeight()));
        matrix.postScale(scale,scale);
        if (matrix.isIdentity()) return source;
        Bitmap scaled = Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),matrix,true);
        // No view has ever seen the raw decode. Drop it before allocating the detector's pixel buffer.
        if (scaled != source) source.recycle();
        return scaled;
    }

    private static Bitmap decode(ContentResolver resolver,Uri uri,BitmapFactory.Options o) throws IOException {
        try (InputStream in=resolver.openInputStream(uri)) {
            if (in == null) throw new IOException();
            return BitmapFactory.decodeStream(in,null,o);
        }
    }

    static BoardScan.Result detect(Bitmap source,float[] hint) {
        int w = source.getWidth(), h = source.getHeight();
        int[] pixels = new int[w*h];
        source.getPixels(pixels,0,w,0,0,w,h);
        return new BoardScan(w,h,pixels).detect(hint);
    }
}
