package com.dsh.biliguard;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * 屏幕小宠物。两种样式：
 *   STYLE_BLOB —— 旧版薄荷绿圆脸
 *   STYLE_CHAR —— 蓝发小角色（会跳、会趴、无聊、高兴、生气，戳它有反应）
 */
public class PetView extends View {

    public static final int STYLE_BLOB = 0;
    public static final int STYLE_CHAR = 1;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler h = new Handler(Looper.getMainLooper());
    private Bitmap charBmp;

    private int style = STYLE_CHAR;
    private String mood = "idle";       // idle / happy / bored / angry / lie / shock
    private long moodEnd = 0;
    private long nextAuto = 0;
    private long t0 = System.currentTimeMillis();
    private int taps = 0;
    private long tapAt = 0;
    private float eyeOpen = 1f;
    private float jelly = 0f;        // <0 压扁，>0 拉长
    private float jellyVel = 0f;
    private float jellyTarget = 0f;

    public PetView(Context c) {
        super(c);
        txt.setColor(Color.WHITE);
        txt.setTextAlign(Paint.Align.CENTER);
        try {
            int id = getResources().getIdentifier("pet_char", "drawable",
                    c.getPackageName());
            if (id != 0) {
                charBmp = BitmapFactory.decodeResource(getResources(), id);
                buildRig();
            }
        } catch (Throwable ignore) { }
    }

    // 头 / 上身 / 腿，切成三段做纸偶骨骼（相邻段留重叠，转动时不会露缝）
    private Bitmap bmpHead, bmpBody, bmpLegs;
    private static final float HEAD_END = 0.52f;
    private static final float BODY_START = 0.46f;
    private static final float BODY_END = 0.79f;
    private static final float LEGS_START = 0.73f;

    private void buildRig() {
        try {
            int w = charBmp.getWidth();
            int h = charBmp.getHeight();
            bmpHead = Bitmap.createBitmap(charBmp, 0, 0, w, (int) (h * HEAD_END));
            bmpBody = Bitmap.createBitmap(charBmp, 0, (int) (h * BODY_START), w,
                    (int) (h * (BODY_END - BODY_START)));
            bmpLegs = Bitmap.createBitmap(charBmp, 0, (int) (h * LEGS_START), w,
                    h - (int) (h * LEGS_START));
        } catch (Throwable ignore) { }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        nextAuto = System.currentTimeMillis() + 6000;
        h.postDelayed(loop, 50);
        scheduleBlink();
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    public int getStyle() {
        return style;
    }

    public void setStyle(int s) {
        this.style = s;
        invalidate();
    }

    // ---------------- 情绪 ----------------

    private void setMood(String m, long dur) {
        mood = m;
        moodEnd = System.currentTimeMillis() + dur;
        invalidate();
    }

    /** 拦截到一次小视频：生气一下 */
    public void kick() {
        setMood("angry", 1500);
        jellyVel -= 1.8f;
    }

    /** 被戳：连戳会换不同反应 */
    public void tapped() {
        long now = System.currentTimeMillis();
        if (now - tapAt > 1600) taps = 0;
        tapAt = now;
        taps++;
        jellyVel -= 1.9f;      // 先压扁，弹簧自己弹回来
        if (taps == 1) setMood("happy", 1600);
        else if (taps == 2) setMood("shock", 1100);
        else if (taps == 3) setMood("angry", 1700);
        else { setMood("lie", 2600); taps = 0; }
    }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            if (moodEnd > 0 && now > moodEnd) {
                mood = "idle";
                moodEnd = 0;
                nextAuto = now + 5000 + (long) (Math.random() * 8000);
            }
            if ("idle".equals(mood) && now > nextAuto) {
                String[] m = {"happy", "bored", "lie", "angry"};
                setMood(m[(int) (Math.random() * m.length)],
                        2000 + (long) (Math.random() * 1800));
            }
            float t = (now - t0) / 1000f;
            if ("happy".equals(mood)) {
                float p = (t * 2.2f) % 1f;
                jellyTarget = ((float) Math.sin(p * Math.PI) > 0.55f) ? 0.16f : -0.2f;
            } else if ("angry".equals(mood)) {
                jellyTarget = (float) Math.sin(t * 26) * 0.13f;
            } else if ("lie".equals(mood)) {
                jellyTarget = -0.42f;
            } else if ("bored".equals(mood)) {
                jellyTarget = -0.06f;
            } else if ("shock".equals(mood)) {
                jellyTarget = 0.2f;
            } else {
                jellyTarget = 0f;
            }
            jellyVel += (jellyTarget - jelly) * 0.22f;
            jellyVel *= 0.74f;
            jelly += jellyVel;
            if (jelly < -0.65f) jelly = -0.65f;
            if (jelly > 0.55f) jelly = 0.55f;

            invalidate();
            h.postDelayed(this, style == STYLE_CHAR ? 50 : 120);
        }
    };

    private void scheduleBlink() {
        h.postDelayed(new Runnable() {
            @Override public void run() {
                eyeOpen = 0.12f;
                invalidate();
                h.postDelayed(new Runnable() {
                    @Override public void run() {
                        eyeOpen = 1f;
                        invalidate();
                        scheduleBlink();
                    }
                }, 130);
            }
        }, 2400 + (int) (Math.random() * 2600));
    }

    // ---------------- 绘制 ----------------

    @Override protected void onDraw(Canvas c) {
        float t = (System.currentTimeMillis() - t0) / 1000f;
        if (style == STYLE_CHAR && charBmp != null) drawChar(c, t);
        else drawBlob(c, t);
    }

    private void drawChar(Canvas c, float t) {
        int w = getWidth();
        int hh = getHeight();
        float dx = 0, dy = 0, rot = 0, squash = 1f;
        float headRot = 0, bodyRot = 0, legRot = 0;
        float bodyDx = 0;

        if ("happy".equals(mood)) {
            float p = (t * 2.2f) % 1f;
            float jump = (float) Math.sin(p * Math.PI);
            dy = -jump * hh * 0.10f;
            squash = 1f + jump * 0.05f;          // 腾空时拉长
            headRot = (float) Math.sin(t * 9) * 6f;
            bodyRot = (float) Math.sin(t * 9 + 0.9) * 5f;
            legRot = (float) Math.sin(t * 9 + 1.8) * 10f;
        } else if ("bored".equals(mood)) {
            rot = 5f;
            dy = (float) Math.sin(t * 1.1) * hh * 0.01f;
            headRot = 5f + (float) Math.sin(t * 1.3) * 2f;   // 歪头更明显
            bodyRot = 2f;
            legRot = 0f;
        } else if ("angry".equals(mood)) {
            dx = (float) Math.sin(t * 44) * w * 0.05f;
            rot = (float) Math.sin(t * 44) * 2.5f;
            headRot = (float) Math.sin(t * 44 + 0.5) * 6f;
            bodyRot = (float) Math.sin(t * 44 + 1.2) * 5f;
            legRot = (float) Math.sin(t * 22) * 6f;
        } else if ("lie".equals(mood)) {
            rot = 26f;
            squash = 0.74f;
            dy = hh * 0.09f;
            headRot = 10f;
            bodyRot = 3f;
            legRot = -10f;
        } else if ("shock".equals(mood)) {
            dy = -hh * 0.06f;
            rot = -3f;
            headRot = -7f;                       // 头往后一仰
            bodyRot = -3f;
            legRot = 4f;
        } else {
            // 待机：呼吸 + 轻微摇头晃身 + 腿微摆
            float b = (float) Math.sin(t * 1.5);
            dy = b * hh * 0.012f;
            headRot = (float) Math.sin(t * 0.9) * 2.2f;
            bodyRot = (float) Math.sin(t * 0.9 + 0.6) * 1.4f;
            legRot = (float) Math.sin(t * 0.9 + 1.2) * 3f;
            bodyDx = b * w * 0.01f;
        }

        float rotScale = 1f - Math.abs(jelly) * 3.2f - Math.abs(jellyVel) * 1.2f;
        if (rotScale < 0.1f) rotScale = 0.1f;
        if (rotScale > 1f) rotScale = 1f;
        headRot *= rotScale;
        bodyRot *= rotScale;
        legRot *= rotScale;

        RectF rectHead = new RectF(0, 0, w, hh * HEAD_END);
        RectF rectBody = new RectF(0, hh * BODY_START, w, hh * BODY_END);
        RectF rectLegs = new RectF(0, hh * LEGS_START, w, hh);

        // 以脚底为支点做"压扁→弹回"
        float sx = 1f - jelly * 0.30f;
        float sy = 1f + jelly * 0.34f;
        float base = 0.84f;          // 留出压扁/拉长的余量
        sx *= base;
        sy *= base;
        if (sx * w > w) sx = 1f;     // 别溢出窗口
        if (sy * hh > hh) sy = 1f;

        c.save();
        c.translate(w / 2f + dx, hh + dy);
        c.scale(sx, sy);
        c.translate(-w / 2f, -hh);
        c.rotate(rot);

        if (bmpLegs != null && bmpLegs.getHeight() > 0) {
            c.save();
            c.rotate(legRot, w / 2f, hh * LEGS_START + 2f);
            c.drawBitmap(bmpLegs, null, rectLegs, paint);
            c.restore();
            c.save();
            c.translate(bodyDx, 0);
            c.rotate(bodyRot, w / 2f, hh * BODY_END);
            c.drawBitmap(bmpBody, null, rectBody, paint);
            c.restore();
            c.save();
            c.translate(bodyDx * 0.7f, 0);
            c.rotate(headRot, w / 2f, hh * HEAD_END - 2f);
            c.drawBitmap(bmpHead, null, rectHead, paint);
            c.restore();
        } else if (charBmp != null) {
            c.drawBitmap(charBmp, null, new RectF(0, 0, w, hh * 0.98f), paint);
        }
        c.restore();

        float topX = w * 0.5f + dx;
        float topY = hh * 0.14f + dy;
        if ("happy".equals(mood)) {
            for (int i = 0; i < 2; i++) {
                float p = ((t * 0.9f + i * 0.5f) % 1f);
                drawHeart(c, topX + (i == 0 ? -w * 0.4f : w * 0.4f),
                        topY + w * 0.1f - p * hh * 0.28f, w * 0.14f,
                        (int) (255 * (1f - p)));
            }
        } else if ("angry".equals(mood)) {
            drawAnger(c, topX + w * 0.34f, topY - hh * 0.02f, w * 0.16f);
        } else if ("bored".equals(mood)) {
            for (int i = 0; i < 3; i++) {
                float p = ((t * 0.5f + i * 0.33f) % 1f);
                txt.setColor(Color.argb((int) (200 * (1f - p)), 120, 140, 160));
                txt.setTextSize(w * 0.22f);
                c.drawText(i % 2 == 0 ? "z" : "Z",
                        topX + w * 0.3f + p * w * 0.2f,
                        topY + w * 0.05f - p * hh * 0.32f, txt);
            }
        } else if ("shock".equals(mood)) {
            drawBang(c, topX + w * 0.38f, topY, w * 0.17f);
        }
    }

    private void drawHeart(Canvas c, float x, float y, float r, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(Math.max(0, alpha), 255, 110, 150));
        Path p = new Path();
        p.moveTo(x, y + r * 0.9f);
        p.cubicTo(x - r * 1.6f, y - r * 0.3f, x - r * 0.6f, y - r * 1.3f, x, y - r * 0.45f);
        p.cubicTo(x + r * 0.6f, y - r * 1.3f, x + r * 1.6f, y - r * 0.3f, x, y + r * 0.9f);
        c.drawPath(p, paint);
    }

    /** 生气的「井」字怒气符号 */
    private void drawAnger(Canvas c, float x, float y, float r) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, r * 0.28f));
        paint.setColor(0xFFFF4D4D);
        c.drawLine(x - r, y, x + r, y, paint);
        c.drawLine(x, y - r, x, y + r, paint);
        c.drawLine(x - r * 0.8f, y - r * 0.8f, x - r * 0.2f, y - r * 0.2f, paint);
        c.drawLine(x + r * 0.2f, y + r * 0.2f, x + r * 0.8f, y + r * 0.8f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawBang(Canvas c, float x, float y, float r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFF5252);
        c.drawCircle(x, y, r * 1.2f, paint);
        txt.setColor(Color.WHITE);
        txt.setTextSize(r * 2f);
        c.drawText("!", x, y + r * 0.75f, txt);
    }

    // ---------------- 旧版圆脸 ----------------

    private void drawBlob(Canvas c, float t) {
        int w = getWidth();
        int hh = getHeight();
        boolean excited = "angry".equals(mood) || "shock".equals(mood);
        boolean happy = "happy".equals(mood);
        float bob = (float) Math.sin(t * 1.6) * hh * 0.02f;
        float cx = w / 2f;
        float cy = hh / 2f + bob;
        float r = Math.min(w, hh) / 2f - 2f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(excited ? 0xFFE8A24A : 0xFF5FB89A);
        Path p = new Path();
        p.moveTo(cx - r * 0.78f, cy - r * 0.42f);
        p.lineTo(cx - r * 0.62f, cy - r * 1.02f);
        p.lineTo(cx - r * 0.18f, cy - r * 0.62f);
        p.close();
        c.drawPath(p, paint);
        Path p2 = new Path();
        p2.moveTo(cx + r * 0.78f, cy - r * 0.42f);
        p2.lineTo(cx + r * 0.62f, cy - r * 1.02f);
        p2.lineTo(cx + r * 0.18f, cy - r * 0.62f);
        p2.close();
        c.drawPath(p2, paint);

        paint.setColor(excited ? 0xFFFFC46B : (happy ? 0xFF9BE3C4 : 0xFF7FD1AE));
        c.drawCircle(cx, cy, r * 0.82f, paint);

        paint.setColor(Color.WHITE);
        c.drawCircle(cx - r * 0.3f, cy - r * 0.08f, r * 0.23f, paint);
        c.drawCircle(cx + r * 0.3f, cy - r * 0.08f, r * 0.23f, paint);

        paint.setColor(0xFF23313D);
        float eh = Math.max(r * 0.02f, r * 0.2f * eyeOpen);
        c.drawOval(new RectF(cx - r * 0.3f - r * 0.13f, cy - r * 0.08f - eh,
                cx - r * 0.3f + r * 0.13f, cy - r * 0.08f + eh), paint);
        c.drawOval(new RectF(cx + r * 0.3f - r * 0.13f, cy - r * 0.08f - eh,
                cx + r * 0.3f + r * 0.13f, cy - r * 0.08f + eh), paint);

        paint.setColor(0x55FF8A9B);
        c.drawCircle(cx - r * 0.52f, cy + r * 0.2f, r * 0.13f, paint);
        c.drawCircle(cx + r * 0.52f, cy + r * 0.2f, r * 0.13f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF23313D);
        paint.setStrokeWidth(Math.max(2f, r * 0.075f));
        c.drawArc(new RectF(cx - r * 0.17f, cy + r * 0.08f, cx + r * 0.17f, cy + r * 0.32f),
                20f, 140f, false, paint);
        paint.setStyle(Paint.Style.FILL);

        if ("angry".equals(mood)) drawAnger(c, cx + r * 0.62f, cy - r * 0.75f, r * 0.16f);
        if ("shock".equals(mood)) drawBang(c, cx + r * 0.62f, cy - r * 0.7f, r * 0.16f);
        if ("happy".equals(mood)) {
            drawHeart(c, cx - r * 0.5f, cy - r * 0.9f, r * 0.12f, 220);
            drawHeart(c, cx + r * 0.5f, cy - r * 1.0f, r * 0.1f, 200);
        }
    }
}
