package com.dsh.biliguard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 屏幕上的小倒计时：显示剩余时间 + 学习/休息状态 */
public class StudyOverlay extends View {

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int remain = 0;
    private int phase = 1;

    public StudyOverlay(Context c) {
        super(c);
        bg.setColor(0xCC1E2430);
        txt.setColor(Color.WHITE);
        txt.setTextAlign(Paint.Align.CENTER);
        bar.setColor(0xFF7FD1AE);
    }

    public void update(int remainSec, int phase) {
        this.remain = remainSec;
        this.phase = phase;
        bar.setColor(phase == 1 ? 0xFF7FD1AE : 0xFFFFC46B);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        float r = h * 0.32f;
        c.drawRoundRect(new RectF(0, 0, w, h), r, r, bg);

        int m = remain / 60;
        int s = remain % 60;
        String time = String.format("%d:%02d", m, s);
        txt.setTextSize(h * 0.56f);
        txt.setFakeBoldText(true);
        c.drawText(time, w * 0.56f, h * 0.68f, txt);

        txt.setTextSize(h * 0.34f);
        txt.setFakeBoldText(false);
        txt.setColor(phase == 1 ? 0xFF9FE6C6 : 0xFFF3C27A);
        c.drawText(phase == 1 ? "学" : "休", w * 0.14f, h * 0.66f, txt);
        txt.setColor(Color.WHITE);

        // 底部进度条
        float p = 1f - Math.min(1f, remain / 1500f);
        c.drawRoundRect(new RectF(4, h - h * 0.12f, 4 + (w - 8) * p, h - h * 0.04f),
                h * 0.04f, h * 0.04f, bar);
    }
}
