package com.dsh.biliguard;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.io.File;

/** 横屏大倒计时：放在桌上当钟用，轻触退出 */
public class CountdownActivity extends Activity {

    private BigView view;
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(GuardService.PREFS, MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        // 铺到刘海区域（API 28+），避免上下留黑边
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                java.lang.reflect.Field f = WindowManager.LayoutParams.class
                        .getField("layoutInDisplayCutoutMode");
                f.setInt(lp, 1);   // SHORT_EDGES
                getWindow().setAttributes(lp);
            }
        } catch (Throwable ignore) { }
        hideBars();
        view = new BigView();
        setContentView(view);
    }

    private void hideBars() {
        try {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } catch (Throwable ignore) { }
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hideBars();
    }

    @Override protected void onResume() {
        super.onResume();
        prefs.edit().putBoolean("bigTimerOn", true).apply();
        view.start();
    }

    @Override protected void onPause() {
        super.onPause();
        prefs.edit().putBoolean("bigTimerOn", false).apply();
        view.stop();
    }

    private class BigView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Handler h = new Handler(Looper.getMainLooper());
        private Bitmap bg;
        private final RectF rect = new RectF();

        BigView() {
            super(CountdownActivity.this);
            loadBg();
        }

        void loadBg() {
            try {
                File f = new File(getFilesDir(), "bg.jpg");
                if (f.exists()) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    o.inSampleSize = Math.max(1, Math.max(o.outWidth / 1600, o.outHeight / 900));
                    o.inJustDecodeBounds = false;
                    bg = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                }
            } catch (Throwable ignore) { }
        }

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidate();
                h.postDelayed(this, 500);
            }
        };

        void start() { h.postDelayed(tick, 300); }
        void stop() { h.removeCallbacksAndMessages(null); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) finish();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth();
            int hh = getHeight();

            if (bg != null) {
                // 铺满并居中裁切
                float scale = Math.max((float) w / bg.getWidth(), (float) hh / bg.getHeight());
                float dw = bg.getWidth() * scale, dh = bg.getHeight() * scale;
                rect.set((w - dw) / 2f, (hh - dh) / 2f, (w + dw) / 2f, (hh + dh) / 2f);
                c.drawBitmap(bg, null, rect, p);
                p.setColor(0x66000000);
                c.drawRect(0, 0, w, hh, p);
            } else {
                p.setShader(new LinearGradient(0, 0, w, hh,
                        0xFF11161D, 0xFF1E2A38, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, hh, p);
                p.setShader(null);
            }

            long endAt = prefs.getLong("studyEndAt", 0L);
            boolean on = prefs.getBoolean("studyOn", false);
            int phase = prefs.getInt("studyPhase", 1);
            long leftSec = Math.max(0L, endAt - System.currentTimeMillis()) / 1000L;
            String mm = String.valueOf(leftSec / 60);
            String ss = String.format("%02d", leftSec % 60);

            // 等宽字体：每个数字同宽，秒数跳动时不再左右抖
            p.setTypeface(Typeface.create("monospace", Typeface.BOLD));
            p.setFakeBoldText(false);
            p.setColor(Color.WHITE);

            float size = Math.min(hh * 0.50f, w * 0.26f);
            p.setTextSize(size);
            float pad = size * 0.06f;
            float need = p.measureText(mm) + p.measureText(":") + p.measureText(ss) + pad * 2f;
            if (need > w * 0.88f) {
                size = size * (w * 0.88f) / need;
                p.setTextSize(size);
                pad = size * 0.06f;
            }

            float cx = w / 2f;
            float cy = hh * 0.62f;
            float colonW = p.measureText(":");

            // 冒号固定在屏幕水平中心
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(":", cx, cy, p);

            // 分钟靠冒号右对齐，秒数靠冒号左对齐
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(mm, cx - colonW / 2f - pad - p.measureText(mm), cy, p);
            c.drawText(ss, cx + colonW / 2f + pad, cy, p);

            p.setTypeface(Typeface.DEFAULT);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(hh * 0.065f);
            p.setColor(phase == 1 ? 0xFF9FE6C6 : 0xFFF3C27A);
            String label = !on ? "没有进行中的学习" : (phase == 1 ? "学习中" : "休息中");
            c.drawText(label, w / 2f, hh * 0.23f, p);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(hh * 0.035f);
            p.setColor(0x88FFFFFF);
            c.drawText("轻触屏幕退出", w / 2f, hh * 0.92f, p);
        }
    }
}
