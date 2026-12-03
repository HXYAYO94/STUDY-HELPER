package com.dsh.biliguard;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;

public class MainActivity extends Activity {

    private TextView statusView;
    private TextView countView;
    private TextView diagView;
    private TextView diagHeader;
    private LinearLayout diagBody;
    private CheckBox toggle;
    private Button studyBtn;
    private TextView studyInfo;
    private ScrollView scrollView;
    private SharedPreferences prefs;

    private boolean dark;
    private int cText, cSub, cBg, cBtnBg, cBtnTx;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(GuardService.PREFS, MODE_PRIVATE);
        dark = isDark();
        // 状态栏透明，让背景图铺到最上面
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            int ui = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (!dark) ui |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(ui);
        } catch (Throwable ignore) { }
        cText = dark ? 0xFFEDEDED : Color.BLACK;
        cSub = dark ? 0xFF9AA0A6 : 0xFF666666;
        cBg = dark ? 0xFF121316 : 0xFFF5F5F5;
        cBtnBg = dark ? 0xFF2C3038 : 0xFFE6E6E6;
        cBtnTx = dark ? 0xFFEDEDED : 0xFF202124;

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(cBg);
        frame.addView(buildUi(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (savedInstanceState == null) {
            final View splash = buildSplash();
            frame.addView(splash, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            splash.postDelayed(new Runnable() {
                @Override public void run() {
                    splash.animate().alpha(0f).setDuration(350).withEndAction(new Runnable() {
                        @Override public void run() {
                            try { ((ViewGroup) splash.getParent()).removeView(splash); }
                            catch (Throwable ignore) { }
                        }
                    }).start();
                }
            }, 1400);
        }
        setContentView(frame);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private boolean isDark() {
        int mode = prefs.getInt("themeMode", 0);   // 0 跟随系统 1 白天 2 暗夜
        if (mode == 1) return false;
        if (mode == 2) return true;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private int statusBarHeight() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return getResources().getDimensionPixelSize(id);
        } catch (Throwable ignore) { }
        return dp(24);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private Button mkBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(cBtnTx);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(4), 0, dp(4), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(cBtnBg);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        return b;
    }

    /** 一行，按钮等宽等高 */
    private LinearLayout gridRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.setMargins(0, dp(4), 0, 0);
        row.setLayoutParams(rp);
        return row;
    }

    private void addCell(LinearLayout row, Button b, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), weight);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, lp);
    }

    private Button cell(String text, View.OnClickListener l) {
        Button b = mkBtn(text);
        b.setOnClickListener(l);
        return b;
    }

    private TextView mkNote(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setTextColor(color);
        t.setLineSpacing(0f, 1.25f);
        return t;
    }

    private TextView mkHeader(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTextColor(cText);
        t.setPadding(0, dp(16), 0, dp(10));
        return t;
    }

    /** 可折叠的一段：点头部才展开 */
    private View makeSection(String title, final LinearLayout body, boolean expanded) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        final TextView header = mkHeader((expanded ? "▾ " : "▸ ") + title);
        wrap.addView(header);

        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        wrap.addView(body);

        header.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean vis = body.getVisibility() == View.VISIBLE;
                body.setVisibility(vis ? View.GONE : View.VISIBLE);
                String t = header.getText().toString().substring(2);
                header.setText((vis ? "▸ " : "▾ ") + t);
            }
        });
        return wrap;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(cBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), statusBarHeight() + dp(8), dp(18), dp(26));

        // ================= B站 拦截 =================
        LinearLayout secBlock = new LinearLayout(this);
        secBlock.setOrientation(LinearLayout.VERTICAL);

        secBlock.addView(mkNote("点进竖屏视频能看，但上滑切下一个会被拦回；刷不动就退回首页。", cSub));

        statusView = new TextView(this);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        statusView.setPadding(0, dp(10), 0, dp(10));
        secBlock.addView(statusView);

        Button openAcc = mkBtn("去开启无障碍服务");
        openAcc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "打不开设置，手动去 设置→无障碍",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
        secBlock.addView(openAcc);

        toggle = new CheckBox(this);
        toggle.setText("拦截开关");
        toggle.setTextColor(cText);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        toggle.setChecked(prefs.getBoolean("enabled", true));
        toggle.setPadding(0, dp(10), 0, dp(2));
        toggle.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("enabled", checked).apply();
            }
        });
        secBlock.addView(toggle);

        CheckBox petBox = new CheckBox(this);
        petBox.setText("屏幕上的小宠物（防止被系统清后台）");
        petBox.setTextColor(cText);
        petBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        petBox.setChecked(prefs.getBoolean("pet", true));
        petBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("pet", checked).apply();
            }
        });
        secBlock.addView(petBox);

        CheckBox petCharBox = new CheckBox(this);
        petCharBox.setText("麦香鱼（关掉=旧版小圆脸）");
        petCharBox.setTextColor(cText);
        petCharBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        petCharBox.setChecked(prefs.getBoolean("petChar", true));
        petCharBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("petChar", checked).putBoolean("petDirty", true).apply();
            }
        });
        secBlock.addView(petCharBox);

        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.setPadding(0, dp(6), 0, dp(2));
        String[] labels = {"小", "标准", "大"};
        float[] scales = {0.75f, 1f, 1.35f};
        for (int i = 0; i < labels.length; i++) {
            final float sc = scales[i];
            Button bs = mkBtn(labels[i]);
            bs.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putFloat("petScale", sc).putBoolean("petDirty", true).apply();
                    Toast.makeText(MainActivity.this, "宠物大小已调整", Toast.LENGTH_SHORT).show();
                }
            });
            addCell(sizeRow, bs, 1f);
        }
        secBlock.addView(sizeRow);

        secBlock.addView(mkNote("小宠物走无障碍专用悬浮层，不用去设置里授权。", cSub));

        countView = new TextView(this);
        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        countView.setTextColor(cText);
        countView.setPadding(0, dp(10), 0, dp(4));
        secBlock.addView(countView);

        secBlock.addView(mkNote("本功能仅作用于哔哩哔哩；抖音、快手即使打开也不会被拦截。", cSub));

        root.addView(makeSection("哔哩哔哩短视频拦截", secBlock, true));

        // ================= 屏蔽其它短视频 =================
        LinearLayout secBan = new LinearLayout(this);
        secBan.setOrientation(LinearLayout.VERTICAL);

        secBan.addView(mkNote("打勾后，打开这个 App 会被立刻收起（不受学习模式影响）。", cSub));

        CheckBox banDy = new CheckBox(this);
        banDy.setText("禁用抖音");
        banDy.setTextColor(cText);
        banDy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        banDy.setChecked(prefs.getBoolean("banDouyin", false));
        banDy.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("banDouyin", checked).apply();
            }
        });
        secBan.addView(banDy);

        CheckBox banKs = new CheckBox(this);
        banKs.setText("禁用快手");
        banKs.setTextColor(cText);
        banKs.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        banKs.setChecked(prefs.getBoolean("banKuaishou", false));
        banKs.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("banKuaishou", checked).apply();
            }
        });
        secBan.addView(banKs);

        root.addView(makeSection("屏蔽其它短视频（抖音 / 快手）", secBan, true));

        // ================= 学习模式 =================
        LinearLayout secStudy = new LinearLayout(this);
        secStudy.setOrientation(LinearLayout.VERTICAL);

        CheckBox syncBox = new CheckBox(this);
        syncBox.setText("两台设备同步（同一 WiFi 下）");
        syncBox.setTextColor(cText);
        syncBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        syncBox.setChecked(prefs.getBoolean("syncOn", false));
        syncBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean("syncOn", checked).apply();
            }
        });
        secStudy.addView(syncBox);

        secStudy.addView(mkNote("同步码：两台设备填一样才会互相同步（改成一个只有你们知道的词）", cSub));

        final EditText codeEdit = new EditText(this);
        codeEdit.setHint("例如 maixiangyu");
        codeEdit.setText(prefs.getString("syncGroup", "study"));
        codeEdit.setTextColor(cText);
        codeEdit.setHintTextColor(cSub);
        codeEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        codeEdit.setSingleLine(true);
        codeEdit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                prefs.edit().putString("syncGroup", e.toString().trim()).apply();
            }
        });
        secStudy.addView(codeEdit);

        secStudy.addView(mkNote("使用顺序：先选「学习时长」和「休息时长」→ 再点「开始学习」才生效。",
                cText));

        secStudy.addView(studyRow(new String[]{"学习 15 分", "学习 25 分", "学习 45 分"},
                new int[]{15, 25, 45}, "studyLen"));
        secStudy.addView(studyRow(new String[]{"休息 5 分", "休息 10 分"},
                new int[]{5, 10}, "breakLen"));

        LinearLayout sRow1 = gridRow();
        studyBtn = cell("开始学习", new View.OnClickListener() {
            @Override public void onClick(View v) { toggleStudy(); }
        });
        addCell(sRow1, studyBtn, 1f);
        secStudy.addView(sRow1);

        LinearLayout wxRow = gridRow();
        final Button wxBtn = mkBtn("微信放行 5 分钟");
        wxBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long now = System.currentTimeMillis();
                long cool = prefs.getLong("wxCoolUntil", 0L);
                if (now < cool) {
                    int left = (int) ((cool - now) / 60000L) + 1;
                    Toast.makeText(MainActivity.this, "冷却中，还要 " + left + " 分钟",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.edit()
                        .putLong("wxPassUntil", now + 300 * 1000L)
                        .putLong("wxCoolUntil", now + 300 * 1000L + 600 * 1000L)
                        .apply();
                Toast.makeText(MainActivity.this, "只放行微信 5 分钟，到点自动收起",
                        Toast.LENGTH_LONG).show();
                refresh();
            }
        });
        addCell(wxRow, wxBtn, 1f);
        secStudy.addView(wxRow);

        LinearLayout toolRow = gridRow();
        Button bigBtn = mkBtn("横屏倒计时");
        bigBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!prefs.getBoolean("studyOn", false)) {
                    Toast.makeText(MainActivity.this, "先开始学习才有倒计时", Toast.LENGTH_SHORT).show();
                    return;
                }
                startActivity(new Intent(MainActivity.this, CountdownActivity.class));
            }
        });
        addCell(toolRow, bigBtn, 1f);
        secStudy.addView(toolRow);

        studyInfo = new TextView(this);
        studyInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        studyInfo.setTextColor(cSub);
        studyInfo.setPadding(0, dp(8), 0, dp(2));
        studyInfo.setLineSpacing(0f, 1.25f);
        secStudy.addView(studyInfo);

        root.addView(makeSection("学习模式", secStudy, true));

        // ================= 背景与主题 =================
        LinearLayout secLook = new LinearLayout(this);
        secLook.setOrientation(LinearLayout.VERTICAL);

        secLook.addView(mkNote("背景分两种：\n· 倒计时背景 → 「横屏倒计时」里用\n· 软件背景 → 当前这个界面用", cSub));

        LinearLayout bgRow = gridRow();
        Button bgBtn = mkBtn("换倒计时背景");
        bgBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickBackground(100); }
        });
        addCell(bgRow, bgBtn, 1f);

        Button appBgBtn = mkBtn("换软件背景");
        appBgBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickBackground(101); }
        });
        addCell(bgRow, appBgBtn, 1f);
        secLook.addView(bgRow);

        secLook.addView(mkNote("选完会自动按屏幕比例居中裁剪，不会拉伸变形。", cSub));

        secLook.addView(mkNote("主题", cText));
        LinearLayout themeRow = gridRow();
        String[] themeNames = {"跟随系统", "白天", "暗夜"};
        for (int i = 0; i < themeNames.length; i++) {
            final int mode = i;
            Button tb = mkBtn(themeNames[i]);
            if (prefs.getInt("themeMode", 0) == mode) tb.setText("• " + themeNames[i]);
            tb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt("themeMode", mode).apply();
                    recreate();
                }
            });
            addCell(themeRow, tb, 1f);
        }
        secLook.addView(themeRow);

        root.addView(makeSection("背景与主题", secLook, false));

        // ================= 诊断（默认收起） =================
        LinearLayout secDiag = new LinearLayout(this);
        secDiag.setOrientation(LinearLayout.VERTICAL);

        diagView = new TextView(this);
        diagView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        diagView.setTextColor(cSub);
        diagView.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagView.setPadding(0, dp(6), 0, dp(6));
        diagView.setTextIsSelectable(true);
        secDiag.addView(diagView);

        LinearLayout dRow = new LinearLayout(this);
        dRow.setOrientation(LinearLayout.HORIZONTAL);
        Button copy = mkBtn("复制诊断");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyDiag(); }
        });
        dRow.addView(copy);
        Button clear = mkBtn("清空日志");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putString("sampleCompact", "").putString("sampleRaw", "")
                        .putInt("blocked", 0).apply();
                try { new java.io.File(getFilesDir(), GuardService.LOG_NAME).delete(); }
                catch (Throwable ignore) { }
                refresh();
            }
        });
        dRow.addView(clear);
        secDiag.addView(dRow);

        secDiag.addView(mkNote("小米手机请把本应用后台设为「无限制」，否则系统会自动关掉无障碍。"
                + "安卓 13+ 首次授权若被拦：设置 → 应用管理 → 本应用 → 右上角 ⋮ → 允许受限制的设置。",
                cSub));

        root.addView(makeSection("诊断（无效时打开）", secDiag, false));

        // 页脚：logo + 两行署名
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.BOTTOM);
        footer.setPadding(0, dp(26), 0, dp(8));

        ImageView flogo = new ImageView(this);
        int lid = getResources().getIdentifier("brand_logo", "drawable", getPackageName());
        if (lid != 0) {
            flogo.setImageResource(lid);
            flogo.setColorFilter(dark ? Color.WHITE : 0xFF3A3A3A);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(34), dp(31));
        footer.addView(flogo, flp);

        TextView ftxt = new TextView(this);
        ftxt.setText("made with DSH\nfrom H_p");
        ftxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        ftxt.setTextColor(cSub);
        ftxt.setGravity(Gravity.CENTER_VERTICAL);
        ftxt.setLineSpacing(0f, 1.05f);
        ftxt.setPadding(dp(8), 0, 0, 0);
        LinearLayout.LayoutParams ftp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(31));
        footer.addView(ftxt, ftp);

        root.addView(footer);

        scroll.addView(root);
        scrollView = scroll;
        applyAppBg(scroll);
        return scroll;
    }

    private LinearLayout studyRow(String[] names, final int[] mins, final String key) {
        LinearLayout row = gridRow();
        for (int i = 0; i < names.length; i++) {
            final int mm = mins[i];
            Button b = mkBtn(names[i]);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(key, mm).apply();
                    Toast.makeText(MainActivity.this,
                            ("studyLen".equals(key) ? "学习时长 " : "休息时长 ") + mm + " 分钟",
                            Toast.LENGTH_SHORT).show();
                    refresh();
                }
            });
            addCell(row, b, 1f);
        }
        return row;
    }

    private View buildSplash() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        ImageView iv = new ImageView(this);
        int id = getResources().getIdentifier("brand_logo", "drawable", getPackageName());
        if (id != 0) iv.setImageResource(id);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(180), dp(162));
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = (int) (getResources().getDisplayMetrics().heightPixels * 0.28f);
        iv.setLayoutParams(lp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv);
        return f;
    }

    private void applyAppBg(View view) {
        if (view == null) return;
        try {
            java.io.File f = new java.io.File(getFilesDir(), "app_bg.jpg");
            if (!f.exists()) {
                view.setBackgroundColor(cBg);
                return;
            }
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bmp == null) {
                view.setBackgroundColor(cBg);
                return;
            }
            BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
            bd.setGravity(Gravity.FILL);
            int scrim = dark ? 0xD9000000 : 0xE0FFFFFF;
            LayerDrawable ld = new LayerDrawable(new Drawable[]{bd, new ColorDrawable(scrim)});
            view.setBackground(ld);
        } catch (Throwable e) {
            view.setBackgroundColor(cBg);
        }
    }

    private void pickBackground(final int code) {
        if (code == 100 && prefs.getBoolean("studyOn", false)
                && prefs.getInt("studyPhase", 1) == 1) {
            Toast.makeText(this, "学习时段不能换倒计时背景，休息或结束后再换",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, code);
        } catch (Throwable e) {
            Toast.makeText(this, "打不开图片选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap cropToAspect(Bitmap src, int tw, int th) {
        try {
            int w = src.getWidth(), h = src.getHeight();
            if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) return src;
            float target = (float) tw / (float) th;
            float cur = (float) w / (float) h;
            int nw, nh;
            if (cur > target) { nh = h; nw = Math.round(h * target); }
            else { nw = w; nh = Math.round(w / target); }
            if (nw <= 0) nw = 1;
            if (nh <= 0) nh = 1;
            if (nw >= w && nh >= h) return src;
            return Bitmap.createBitmap(src, Math.max(0, (w - nw) / 2),
                    Math.max(0, (h - nh) / 2), nw, nh);
        } catch (Throwable e) {
            return src;
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req != 100 && req != 101) || res != RESULT_OK || data == null
                || data.getData() == null) return;
        try {
            InputStream in = getContentResolver().openInputStream(data.getData());
            Bitmap bmp = BitmapFactory.decodeStream(in);
            in.close();
            if (bmp == null) {
                Toast.makeText(this, "这张图读不出来", Toast.LENGTH_SHORT).show();
                return;
            }
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int tw = Math.max(dm.widthPixels, dm.heightPixels);
            int th = Math.min(dm.widthPixels, dm.heightPixels);
            bmp = (req == 100) ? cropToAspect(bmp, tw, th) : cropToAspect(bmp, th, tw);
            int max = 1600;
            int bw = bmp.getWidth(), bh = bmp.getHeight();
            if (bw > max || bh > max) {
                float sc = Math.min((float) max / bw, (float) max / bh);
                bmp = Bitmap.createScaledBitmap(bmp, (int) (bw * sc), (int) (bh * sc), true);
            }
            String name = req == 100 ? "bg.jpg" : "app_bg.jpg";
            FileOutputStream fo = new FileOutputStream(new java.io.File(getFilesDir(), name));
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, fo);
            fo.close();
            if (req == 100) {
                Toast.makeText(this, "倒计时背景已更新，去「横屏倒计时」看看",
                        Toast.LENGTH_SHORT).show();
            } else {
                applyAppBg(scrollView);
                Toast.makeText(this, "软件背景已更新", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable e) {
            Toast.makeText(this, "保存失败：" + e, Toast.LENGTH_LONG).show();
        }
    }

    private void toggleStudy() {
        if (prefs.getBoolean("studyOn", false)) {
            showQuitDialog(1);
        } else {
            int len = prefs.getInt("studyLen", 25);
            prefs.edit().putBoolean("studyOn", true).putInt("studyPhase", 1)
                    .putLong("studyEndAt", System.currentTimeMillis() + len * 60000L)
                    .putLong("wxPassUntil", 0L).putLong("wxCoolUntil", 0L).apply();
            Toast.makeText(this, "开始学习 " + len + " 分钟", Toast.LENGTH_SHORT).show();
            refresh();
        }
    }

    private void showQuitDialog(final int step) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int boxW = Math.min(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.86f), dp(330));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(dark ? 0xFF202124 : 0xFFFFFFFF);
        bg.setCornerRadius(dp(24));
        box.setBackground(bg);

        ImageView iv = new ImageView(this);
        int imgId = getResources().getIdentifier("pet_plead", "drawable", getPackageName());
        if (imgId != 0) iv.setImageResource(imgId);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(150), dp(212));
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        iv.setLayoutParams(ip);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        box.addView(iv);

        TextView msg = new TextView(this);
        msg.setText(step == 1 ? "真的要退出学习模式吗？" : "求求你了，再学一会儿吧…");
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        msg.setTextColor(cText);
        msg.setGravity(Gravity.CENTER);
        msg.setSingleLine(false);
        msg.setPadding(0, dp(12), 0, dp(14));
        msg.setLayoutParams(new LinearLayout.LayoutParams(
                boxW - dp(32), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(msg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

        Button cancel = mkBtn(step == 1 ? "取消" : "再学一会儿");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        row.addView(cancel, half);

        Button ok = mkBtn(step == 1 ? "确认" : "狠心离开");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (step == 1) {
                    showQuitDialog(2);
                } else {
                    prefs.edit().putBoolean("studyOn", false).putLong("studyEndAt", 0L).apply();
                    Toast.makeText(MainActivity.this, "学习模式已结束", Toast.LENGTH_SHORT).show();
                    refresh();
                }
            }
        });
        row.addView(ok, half);
        box.addView(row);

        d.setContentView(box);
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
            d.getWindow().setLayout(boxW, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private String fmt(long t) {
        if (t <= 0) return "从未";
        return new SimpleDateFormat("MM-dd HH:mm:ss").format(new Date(t));
    }

    private void refresh() {
        SharedPreferences p = prefs;
        boolean on = isAccessibilityOn();
        if (statusView != null) {
            statusView.setText(on ? "无障碍：已开启 ✓" : "无障碍：未开启 ✗（先点下面的按钮）");
            statusView.setTextColor(on ? 0xFF2E7D32 : 0xFFC62828);
        }
        int blocked = p.getInt("blocked", 0);
        if (countView != null) {
            String overlay = p.getBoolean("pet", true)
                    ? "小宠物：" + p.getString("petState", "还没显示")
                    : "小宠物：关";
            countView.setText("已拦下 " + blocked + " 次　最近：" + fmt(p.getLong("lastAt", 0L))
                    + "\n" + overlay);
        }

        boolean son = p.getBoolean("studyOn", false);
        if (studyBtn != null) studyBtn.setText(son ? "结束学习" : "开始学习");
        if (studyInfo != null) {
            StringBuilder si = new StringBuilder();
            if (son) {
                long left = Math.max(0L, p.getLong("studyEndAt", 0L) - System.currentTimeMillis());
                si.append(p.getInt("studyPhase", 1) == 1 ? "学习中 " : "休息中 ")
                        .append(left / 60000).append(":")
                        .append(String.format("%02d", (left / 1000) % 60));
            } else {
                si.append("未开始");
            }
            si.append("　学习 ").append(p.getInt("studyLen", 25))
                    .append(" 分 / 休息 ").append(p.getInt("breakLen", 5)).append(" 分");
            si.append("　今日 ").append(p.getLong("statStudySec", 0L) / 60).append(" 分钟 · 拦下 ")
                    .append(p.getInt("statBlocks", 0)).append(" 次");
            long ta = p.getLong("wxPassUntil", 0L) - System.currentTimeMillis();
            if (ta > 0) si.append("　微信放行剩 ").append(ta / 1000).append(" 秒");
            si.append("\n规则：除系统应用 / DSH 外全锁；微信需申请放行，结束后进入冷却");
            studyInfo.setText(si.toString());
        }

        if (diagView != null) diagView.setText(buildDiagText(p));
    }

    private String buildDiagText(SharedPreferences p) {
        StringBuilder sb = new StringBuilder();
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int swdp = getResources().getConfiguration().smallestScreenWidthDp;
            sb.append("设备：").append(dm.widthPixels).append("x").append(dm.heightPixels)
                    .append(" · ").append(String.format("%.0f", dm.density)).append("x")
                    .append(swdp >= 600 ? " · 平板" : " · 手机").append("\n");
        } catch (Throwable ignore) { }
        sb.append("服务连接：").append(fmt(p.getLong("svcConn", 0))).append("\n");
        sb.append("心跳：").append(fmt(p.getLong("hb", 0)))
                .append("　检查次数：").append(p.getInt("checks", 0)).append("\n");
        String compact = p.getString("sampleCompact", "");
        sb.append("最近采样：").append(compact.length() == 0 ? "（还没有）" : "").append("\n");
        if (compact.length() > 0) sb.append(compact).append("\n");
        sb.append("\n--- 日志末尾 ---\n").append(tail(p));
        return sb.toString();
    }

    private String tail(SharedPreferences p) {
        StringBuilder out = new StringBuilder();
        try {
            java.io.File f = new java.io.File(getFilesDir(), GuardService.LOG_NAME);
            if (f.exists()) {
                BufferedReader br = new BufferedReader(new java.io.FileReader(f));
                String line;
                java.util.ArrayList<String> all = new java.util.ArrayList<String>();
                while ((line = br.readLine()) != null) {
                    all.add(line);
                    if (all.size() > 40) all.remove(0);
                }
                br.close();
                for (int i = all.size() - 1; i >= 0; i--) out.append(all.get(i)).append("\n");
            } else {
                out.append("(没有日志文件)\n");
            }
        } catch (Throwable e) {
            out.append("(读日志失败 ").append(e).append(")\n");
        }
        String raw = p.getString("sampleRaw", "");
        if (raw.length() > 0) out.append("\n").append(raw).append("\n");
        return out.toString();
    }

    private void copyDiag() {
        try {
            String ver = "";
            try {
                ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Throwable ignore) { }
            String s = "包=" + getPackageName() + " 版本" + ver + "\n"
                    + "无障碍=" + isAccessibilityOn() + "\n" + diagView.getText().toString();
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("diag", s));
            Toast.makeText(this, "已复制，粘贴给我就行", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Toast.makeText(this, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isAccessibilityOn() {
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(enabled)) return false;
            return enabled.contains(getPackageName() + "/");
        } catch (Throwable e) {
            return false;
        }
    }
}
