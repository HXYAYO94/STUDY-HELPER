package com.dsh.biliguard;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * B站 竖屏视频「看一条就够」：
 *  - 点进去能正常看这一条
 *  - 上滑换到下一条 → 立刻退回首页
 * 判据只认内容性文字（UP主/标题/搜索建议），忽略按钮和数字，
 * 这样暂停、在线人数变化都不会误判。回滚做不到，所以用退回首页兜底。
 */
public class GuardService extends AccessibilityService {

    static final String BILI = "tv.danmaku.bili";
    static final String DOUYIN = "com.ss.android.ugc.aweme";
    static final String KUAISHOU = "com.smile.gifmaker";
    static final String BILI_HD = "com.bilibili.hd";
    static final String[] PKGS = {"tv.danmaku.bili", "com.bilibili.hd"};

    static boolean isBili(CharSequence pkg) {
        if (pkg == null) return false;
        String s = pkg.toString();
        for (int i = 0; i < PKGS.length; i++) {
            if (PKGS[i].equals(s)) return true;
        }
        return false;
    }
    static final String PREFS = "guard";
    static final String LOG_NAME = "guard.log";

    private static final int MAX_NODES = 400;
    private static final Pattern TIME =
            Pattern.compile("\\d{1,2}:\\d{2}\\s*/\\s*(\\d{1,2}:\\d{2})");
    private static final long GRACE = 1800L;
    private static final long LOST_TOLERANCE = 3000L;
    private static final long EXIT_COOLDOWN = 1500L;
    private static final double SAME_RATIO = 0.5;

    /** 界面按钮/固定文案，不参与「换条」判定 */
    private static final String[] CHROME = {
            "点赞", "评论", "投币", "收藏", "分享", "发弹幕", "关闭弹幕", "弹幕",
            "返回", "搜索", "更多", "关注", "已关注", "播放", "全屏", "详情页",
            "UP主头像", "layer_avatar", "人正在看", "粉丝", "万播放", "投屏",
            "清屏", "简介", "展开", "收起", "空"
    };

    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler io;
    private SharedPreferences prefs;

    private boolean inFeed = false;
    private List<String> allowed = null;
    private long enteredAt = 0L;
    private long lastFeedAt = 0L;
    private long lastExit = 0L;
    private List<String> pending = null;
    private int pendingCount = 0;
    private long lastPrefWrite = 0L;

    private boolean pendingCheck = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            inspect();
            ensurePet();
            studyTick();
            banTick();
            long nn = System.currentTimeMillis();
            if (nn - lastBeatLog > 60000L) {
                lastBeatLog = nn;
                log("alive inFeed=" + inFeed + " pet=" + (pet != null));
            }
            main.postDelayed(this, inFeed ? 500L : 1000L);
        }
    };

    /** 事件触发的即时检查：独立 runnable，不碰周期 tick（否则会被进度条事件饿死） */
    private final Runnable immediate = new Runnable() {
        @Override public void run() {
            pendingCheck = false;
            inspect();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        HandlerThread t = new HandlerThread("guard-io");
        t.start();
        io = new Handler(t.getLooper());
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putLong("svcConn", System.currentTimeMillis()).apply();
        log("== connected ==");
        if (syncPeer == null) {
            syncPeer = new SyncPeer(this);
            Thread st = new Thread(syncPeer, "sync-peer");
            st.setDaemon(true);
            st.start();
        }
        buildAllowSet();
        log("allow=" + allowSet);
        startForegroundPersist();
        main.removeCallbacks(tick);
        main.postDelayed(tick, 400L);
        toast("短视频闸门已开启");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || !inFeed) return;
        CharSequence pkg = event.getPackageName();
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            lastActivityPkg = pkg == null ? null : pkg.toString();
        }
        if (!isBili(pkg)) return;
        if (!pendingCheck) {
            pendingCheck = true;
            main.postDelayed(immediate, 200L);
        }
        // 滚动到底部大列表 = 有人在换条
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && inFeed
                && System.currentTimeMillis() - enteredAt > GRACE) {
            log("SCROLL event");
            hardExit("滚动事件");
        }
    }

    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        log("== destroyed ==");
        if (syncPeer != null) { syncPeer.stop(); syncPeer = null; }
        removePet();
        removeTimer();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void inspect() {
        try {
            if (prefs == null) prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            long now = System.currentTimeMillis();

            AccessibilityNodeInfo root = null;
            try { root = getRootInActiveWindow(); } catch (Throwable ignore) { }
            if (root == null) { maybeLeave(now); return; }
            CharSequence pkg = root.getPackageName();
            if (!isBili(pkg)) { maybeLeave(now); return; }
            if (!prefs.getBoolean("enabled", true)) { maybeLeave(now); return; }

            boolean portrait = getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_PORTRAIT;
            // 平板（最小宽度 >= 600dp）横着用也认，不再强制竖屏
            boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
            boolean orientOk = tablet || portrait;

            List<String> raw = new ArrayList<String>();
            walk(root, raw, 0);
            if (raw.isEmpty()) { maybeLeave(now); return; }

            boolean excluded = false;
            boolean detail = false, online = false, danmu = false, nobar = false, search = false;
            boolean hasTime = false;
            for (int i = 0; i < raw.size(); i++) {
                String t = raw.get(i);
                if (t.contains("简介") || t.contains("相关推荐") || t.contains("说点什么")
                        || t.contains("弹幕设置") || t.contains("条评论")) excluded = true;
                if (t.equals("详情页")) detail = true;
                if (t.contains("人正在看")) online = true;
                if (t.equals("发弹幕")) danmu = true;
                if (t.equals("关闭弹幕")) nobar = true;
                if (t.startsWith("搜索·") || t.startsWith("搜索 ·")) search = true;
                if (TIME.matcher(t).find()) hasTime = true;
            }
            int score = (detail ? 2 : 0) + (online ? 1 : 0) + (danmu ? 1 : 0)
                    + (nobar ? 1 : 0) + (search ? 1 : 0) + (hasTime ? 1 : 0);
            // 一旦判定进了竖屏视频流，就保持"在里面"，直到出现评论区/离开 B站，
            // 不再要求分数一直 >=2（不同视频页的按钮组合会变，比如「详情页」变「全屏」）
            boolean isFeed = orientOk && !excluded && (score >= 1 || inFeed);

            List<String> content = contentTokens(raw);

            if (now - lastPrefWrite > 1500L) {
                lastPrefWrite = now;
                prefs.edit()
                        .putString("sampleCompact", "竖屏=" + portrait + " score=" + score
                                + " 排除=" + excluded + " 在流里=" + inFeed
                                + "\n内容=" + join(content))
                        .putLong("hb", now)
                        .apply();
            }

            if (!isFeed) { maybeLeave(now); return; }

            lastFeedAt = now;
            if (!inFeed) {
                inFeed = true;
                enteredAt = now;
                allowed = content;
                pending = null;
                pendingCount = 0;
                log("ENTER score=" + score + " 内容=" + join(content));
                return;
            }

            if (now - enteredAt < GRACE) {
                allowed = content;
                return;
            }
            if (content.isEmpty() || allowed == null || allowed.isEmpty()) return;

            if (same(allowed, content)) {
                pending = null;
                pendingCount = 0;
                return;
            }

            if (pending != null && same(pending, content)) pendingCount++;
            else { pending = content; pendingCount = 1; }
            log("CHANGED pending=" + pendingCount + " 内容=" + join(content));

            if (pendingCount >= 2) hardExit("换到下一条");
        } catch (Throwable e) {
            log("ERR " + e);
        }
    }

    private void maybeLeave(long now) {
        if (inFeed && now - lastFeedAt > LOST_TOLERANCE) {
            inFeed = false;
            allowed = null;
            log("leave feed");
        }
    }

    private void hardExit(String why) {
        long now = System.currentTimeMillis();
        if (now - lastExit < EXIT_COOLDOWN) {
            log("EXIT skipped by cooldown");
            return;
        }
        if (prefs == null) prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        lastExit = now;
        int total = prefs.getInt("blocked", 0) + 1;
        prefs.edit().putInt("blocked", total).putLong("lastAt", now).apply();
        log("EXIT " + why + " total=" + total);
        inFeed = false;
        allowed = null;
        pending = null;
        pendingCount = 0;
        if (pet != null) pet.kick();
        toast("看完这条就够了 · 回首页");
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    /** 只留内容性文字：去掉数字、时间码、按钮文案 */
    private List<String> contentTokens(List<String> texts) {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < texts.size(); i++) {
            String s = texts.get(i);
            if (s.length() == 0) continue;
            if (s.matches("^[0-9.]+$")) continue;
            Matcher mt = TIME.matcher(s);
            if (mt.find()) {
                String dur = "dur:" + mt.group(1);   // 00:03 / 03:08 → dur:03:08
                if (!out.contains(dur)) out.add(dur);
                continue;
            }
            s = s.replaceAll("[0-9０-９]+", "#");
            s = s.replaceAll("[\\s\\u200b-\\u200f\\u2060\\ufeff]+", "");
            if (s.length() < 2) continue;
            if (s.replaceAll("[#.万亿wW]", "").length() == 0) continue;
            if (isChrome(s)) continue;
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    private boolean isChrome(String s) {
        for (int i = 0; i < CHROME.length; i++) {
            if (s.equals(CHROME[i])) return true;
        }
        // 短的按钮类文字（如「点赞·空」「#人正在看」）也算界面元素
        if (s.length() <= 8) {
            for (int i = 0; i < CHROME.length; i++) {
                if (s.contains(CHROME[i])) return true;
            }
        }
        // 纯符号行、只有数字占位行
        if (s.matches("^[#·.，,、:：!！?？\\-—]+$")) return true;
        return false;
    }

    /** 严格比对：集合里任何一个内容项变了就算变了 */
    private boolean same(List<String> a, List<String> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!b.contains(a.get(i))) return false;
        }
        return true;
    }

    private String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(" | ");
            sb.append(list.get(i));
        }
        String s = sb.toString();
        return s.length() > 100 ? s.substring(0, 100) : s;
    }

    private int screenW() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int screenH() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private boolean onScreen(AccessibilityNodeInfo n) {
        try {
            android.graphics.Rect r = new android.graphics.Rect();
            n.getBoundsInScreen(r);
            if (r.right <= 0 || r.left >= screenW()) return false;
            if (r.bottom <= 0 || r.top >= screenH()) return false;
            return r.width() > 0 && r.height() > 0;
        } catch (Throwable e) {
            return true;
        }
    }

    // ---------- 学习模式 ----------
    private StudyOverlay timerView;
    private WindowManager.LayoutParams timerLp;
    private String lastActivityPkg = null;
    private long lastBlockAt = 0L;

    private void ensureTimer() {
        try {
            if (prefs == null) return;
            if (!prefs.getBoolean("studyOn", false)) { removeTimer(); return; }
            if (prefs.getBoolean("bigTimerOn", false)) { removeTimer(); return; }
            if (timerView != null) return;
            WindowManager w = (WindowManager) getSystemService(WINDOW_SERVICE);
            timerView = new StudyOverlay(this);
            int type = (Build.VERSION.SDK_INT >= 22) ? 2032 : 2002;
            timerLp = new WindowManager.LayoutParams(dp(80), dp(30), type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            timerLp.gravity = Gravity.TOP | Gravity.END;
            timerLp.x = dp(10);
            timerLp.y = dp(52);
            w.addView(timerView, timerLp);
        } catch (Throwable e) {
            log("timer fail " + e);
            timerView = null;
        }
    }

    private void removeTimer() {
        if (timerView == null) return;
        try {
            ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(timerView);
        } catch (Throwable ignore) { }
        timerView = null;
    }

    /** 勾选禁用后，任何时候打开抖音/快手都退回桌面 */
    private void banTick() {
        try {
            if (prefs == null) return;
            boolean dy = prefs.getBoolean("banDouyin", false);
            boolean ks = prefs.getBoolean("banKuaishou", false);
            if (!dy && !ks) return;
            long now = System.currentTimeMillis();
            if (now - lastBanAt < 2500L) return;
            String cur = currentPkg();
            if (cur == null) return;
            boolean hit = (dy && DOUYIN.equals(cur)) || (ks && KUAISHOU.equals(cur));
            if (!hit) return;
            lastBanAt = now;
            addStat(1, 0);
            log("BAN " + cur);
            toast("这个 App 已被禁用");
            performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        } catch (Throwable e) {
            log("ban err " + e);
        }
    }

    private void studyTick() {
        try {
            if (prefs == null) return;
            if (!prefs.getBoolean("studyOn", false)) { removeTimer(); return; }
            long now = System.currentTimeMillis();
            long endAt = prefs.getLong("studyEndAt", 0L);
            if (endAt <= 0L) return;
            if (now >= endAt) {
                int phase = prefs.getInt("studyPhase", 1);
                if (phase == 1) {
                    addStat(0, prefs.getInt("studyLen", 25) * 60);
                    int bl = prefs.getInt("breakLen", 5);
                    prefs.edit().putInt("studyPhase", 2)
                            .putLong("studyEndAt", now + bl * 60000L).apply();
                    toast("这段学完了 · 休息 " + bl + " 分钟");
                    if (pet != null) pet.kick();
                } else {
                    int sl = prefs.getInt("studyLen", 25);
                    prefs.edit().putInt("studyPhase", 1)
                            .putLong("studyEndAt", now + sl * 60000L)
                            .putLong("wxFirst", 0L).putLong("wxCool", 0L).apply();
                    toast("休息结束 · 继续 " + sl + " 分钟");
                }
            }
            ensureTimer();
            if (timerView != null) {
                long left = prefs.getLong("studyEndAt", 0L) - System.currentTimeMillis();
                timerView.update((int) Math.max(0L, left / 1000L), prefs.getInt("studyPhase", 1));
            }
            long pass = prefs.getLong("wxPassUntil", 0L);
            if (pass > 0L && now >= pass) {
                prefs.edit().putLong("wxPassUntil", 0L).apply();
                if ("com.tencent.mm".equals(lastActivityPkg)) {
                    toast("微信放行结束");
                    performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                }
            }
            if (prefs.getInt("studyPhase", 1) == 1) {
                String cur = currentPkg();
                if (cur != null) checkApp(cur);
            }
        } catch (Throwable e) {
            log("study err " + e);
        }
    }

    private String currentPkg() {
        try {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && r.getPackageName() != null) {
                return r.getPackageName().toString();
            }
        } catch (Throwable ignore) { }
        return null;
    }

    private void checkApp(String pkg) {
        if (pkg == null) return;
        long now = System.currentTimeMillis();
        if (now - lastBlockAt < 2500L) return;
        if (pkg.equals(getPackageName())) return;

        if ("com.tencent.mm".equals(pkg)) {
            long pass = prefs.getLong("wxPassUntil", 0L);
            if (now < pass) return;                       // 放行中
            lastBlockAt = now;
            log("BLOCK wx");
            addStat(1, 0);
            long cool = prefs.getLong("wxCoolUntil", 0L);
            if (now < cool) {
                int left = (int) ((cool - now) / 60000L) + 1;
                toast("微信已锁 · 还要等 " + left + " 分钟");
            } else {
                toast("微信已锁 · 到 App 里申请放行");
            }
            performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            return;
        }
        if (isAllowed(pkg)) return;
        lastBlockAt = now;
        lastActivityPkg = null;
        addStat(1, 0);
        log("BLOCK pkg=" + pkg);
        toast("学习时间 · 已收起");
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
    }

    private final java.util.Set<String> allowSet = new java.util.HashSet<String>();

    private void buildAllowSet() {
        try {
            allowSet.clear();
            allowSet.add(getPackageName());
            android.content.pm.PackageManager pm = getPackageManager();

            // 桌面
            try {
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                android.content.pm.ResolveInfo ri = pm.resolveActivity(home, 0);
                if (ri != null && ri.activityInfo != null) {
                    allowSet.add(ri.activityInfo.packageName);
                }
            } catch (Throwable ignore) { }

            // 默认电话（用反射，编译用的 android.jar 里没有 telecom 包）
            try {
                Object tm = getSystemService("telecom");
                if (tm != null) {
                    Object d = tm.getClass().getMethod("getDefaultDialerPackage").invoke(tm);
                    if (d != null) allowSet.add(d.toString());
                }
            } catch (Throwable ignore) { }

            // 默认短信
            try {
                String sms = android.provider.Telephony.Sms.getDefaultSmsPackage(this);
                if (sms != null) allowSet.add(sms);
            } catch (Throwable ignore) { }

            // 输入法
            try {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                                getSystemService(INPUT_METHOD_SERVICE);
                java.util.List<android.view.inputmethod.InputMethodInfo> list =
                        imm.getEnabledInputMethodList();
                for (int i = 0; i < list.size(); i++) {
                    allowSet.add(list.get(i).getPackageName());
                }
            } catch (Throwable ignore) { }

            // 名字里带 DSH / DeepSeek 的（DSH Go 的包名不固定）
            try {
                java.util.List<android.content.pm.ApplicationInfo> apps =
                        pm.getInstalledApplications(0);
                for (int i = 0; i < apps.size(); i++) {
                    CharSequence label = pm.getApplicationLabel(apps.get(i));
                    String lb = label == null ? "" : label.toString();
                    if (lb.contains("DSH") || lb.contains("DeepSeek")) {
                        allowSet.add(apps.get(i).packageName);
                    }
                }
            } catch (Throwable ignore) { }
        } catch (Throwable e) {
            log("allow set fail " + e);
        }
    }

    private boolean isAllowed(String pkg) {
        if (pkg == null) return true;
        if (pkg.equals(getPackageName())) return true;
        if (allowSet.contains(pkg)) return true;
        String low = pkg.toLowerCase();
        // DSH Go 在手机/平板上的包名可能不同，靠包名也兜一层
        if (low.contains("dsh") || low.contains("deepseek")) return true;
        if (pkg.startsWith("com.android.")) return true;
        if (pkg.startsWith("com.miui.")) return true;
        if (pkg.startsWith("com.google.android.")) return true;
        return false;
    }

    private void addStat(int blocks, int studySec) {
        String day = new SimpleDateFormat("yyyyMMdd").format(new Date());
        if (!day.equals(prefs.getString("statDay", ""))) {
            prefs.edit().putString("statDay", day)
                    .putLong("statStudySec", 0L).putInt("statBlocks", 0).apply();
        }
        prefs.edit()
                .putLong("statStudySec", prefs.getLong("statStudySec", 0L) + studySec)
                .putInt("statBlocks", prefs.getInt("statBlocks", 0) + blocks)
                .apply();
    }

    // ---------- 悬浮小宠物 ----------
    private WindowManager wm;
    private PetView pet;
    private WindowManager.LayoutParams petLp;
    private int petSize;
    private int petW, petH;
    private float touchDownX, touchDownY;
    private int downLpX, downLpY;
    private long downTime;
    private boolean dragging;
    private long lastPetCheck = 0L;
    private long lastBeatLog = 0L;
    private SyncPeer syncPeer;
    private long lastBanAt = 0L;
    private float appliedScale = 1f;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private final View.OnTouchListener petTouch = new View.OnTouchListener() {
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touchDownX = e.getRawX();
                    touchDownY = e.getRawY();
                    downLpX = petLp.x;
                    downLpY = petLp.y;
                    downTime = System.currentTimeMillis();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - touchDownX;
                    float dy = e.getRawY() - touchDownY;
                    if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) dragging = true;
                    if (dragging) {
                        petLp.x = downLpX + (int) dx;
                        petLp.y = downLpY + (int) dy;
                        try { wm.updateViewLayout(pet, petLp); } catch (Throwable ignore) { }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        prefs.edit().putInt("petX", petLp.x).putInt("petY", petLp.y).apply();
                    } else if (System.currentTimeMillis() - downTime < 400) {
                        int total = prefs.getInt("blocked", 0);
                        toast("已拦下 " + total + " 次" + (total == 0 ? "，今天还没破功" : ""));
                        if (pet != null) pet.tapped();
                    }
                    return true;
            }
            return false;
        }
    };

    /** 常驻通知：把服务顶成前台，系统清后台时会优先留它 */
    private void startForegroundPersist() {
        try {
            int icon = getResources().getIdentifier("ic_stat", "drawable", getPackageName());
            if (icon == 0) icon = getResources().getIdentifier("ic_launcher", "drawable", getPackageName());
            if (icon == 0) icon = android.R.drawable.ic_dialog_info;
            android.app.Notification n = null;
            String channelId = "guard_fg";
            if (Build.VERSION.SDK_INT >= 26) {
                Object nm = getSystemService(NOTIFICATION_SERVICE);
                Class<?> chCls = Class.forName("android.app.NotificationChannel");
                Object ch = chCls.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(channelId, "短视频闸门", 1);
                nm.getClass().getMethod("createNotificationChannel", chCls).invoke(nm, ch);
                Class<?> bcl = Class.forName("android.app.Notification$Builder");
                Object b = bcl.getConstructor(android.content.Context.class, String.class)
                        .newInstance(this, channelId);
                b.getClass().getMethod("setSmallIcon", int.class).invoke(b, icon);
                b.getClass().getMethod("setContentTitle", CharSequence.class)
                        .invoke(b, "Study Helper 在看着呢");
                b.getClass().getMethod("setContentText", CharSequence.class)
                        .invoke(b, "竖屏短视频：能看一条，不能往下刷");
                b.getClass().getMethod("setOngoing", boolean.class).invoke(b, true);
                n = (android.app.Notification) b.getClass().getMethod("build").invoke(b);
            } else {
                n = new android.app.Notification.Builder(this)
                        .setSmallIcon(icon)
                        .setContentTitle("Study Helper 在看着呢")
                        .setContentText("竖屏短视频：能看一条，不能往下刷")
                        .setOngoing(true)
                        .build();
            }
            startForeground(1001, n);
            log("foreground on");
        } catch (Throwable e) {
            log("foreground fail " + e);
        }
    }

    private void ensurePet() {
        try {
            if (prefs == null) return;
            if (!prefs.getBoolean("pet", true)) { removePet(); return; }
            if (pet != null && prefs.getBoolean("petDirty", false)) {
                prefs.edit().putBoolean("petDirty", false).apply();
                removePet();
            }
            if (pet != null) return;
            long now = System.currentTimeMillis();
            if (now - lastPetCheck < 5000L) return;
            lastPetCheck = now;
            showPet();
        } catch (Throwable e) {
            log("pet err " + e);
        }
    }

    private void showPet() {
        try {
            if (pet != null) return;
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            int want = prefs.getBoolean("petChar", true) ? PetView.STYLE_CHAR : PetView.STYLE_BLOB;
            float k = prefs.getFloat("petScale", 1f);
            if (k <= 0f) k = 1f;
            int shortSide = Math.min(screenW(), screenH());
            if (want == PetView.STYLE_CHAR) {
                appliedScale = k;
            petW = (int) (shortSide * 0.088f * k);   // 手机约 38dp，平板自动等比
                petH = (int) (petW * 1.40f);
            } else {
                petW = (int) (shortSide * 0.13f * k);
                petH = petW;
            }
            if (petW < dp(24)) petW = dp(24);
            if (petH < dp(24)) petH = dp(24);
            petSize = petW;
            pet = new PetView(this);
            pet.setStyle(want);
            // 2032 = TYPE_ACCESSIBILITY_OVERLAY：无障碍服务自带的悬浮层，不需要"显示悬浮窗"权限
            int type = (Build.VERSION.SDK_INT >= 22) ? 2032 : 2002;
            petLp = new WindowManager.LayoutParams(petW, petH, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            petLp.gravity = Gravity.TOP | Gravity.START;
            int px = prefs.getInt("petX", screenW() - petW - dp(6));
            int py = prefs.getInt("petY", screenH() / 3);
            if (px < 0) px = 0;
            if (px > screenW() - petW) px = Math.max(0, screenW() - petW);
            if (py < 0) py = 0;
            if (py > screenH() - petH) py = Math.max(0, screenH() - petH);
            petLp.x = px;
            petLp.y = py;
            pet.setOnTouchListener(petTouch);
            try {
                wm.addView(pet, petLp);
                prefs.edit().putString("petState", "显示中 ✓").apply();
                log("pet shown");
            } catch (Throwable first) {
                // 退路：如果系统不给用无障碍悬浮层，再尝试普通悬浮窗（需要授权）
                if (Build.VERSION.SDK_INT >= 26 && Settings.canDrawOverlays(this)) {
                    petLp.type = 2038;
                    wm.addView(pet, petLp);
                    prefs.edit().putString("petState", "显示中（走悬浮窗权限）").apply();
                    log("pet shown via overlay perm");
                } else {
                    pet = null;
                    prefs.edit().putString("petState", "被系统拒绝：" + first).apply();
                    log("pet blocked " + first);
                }
            }
        } catch (Throwable e) {
            log("pet fail " + e);
            pet = null;
        }
    }

    private void removePet() {
        if (pet == null) return;
        try { if (wm != null) wm.removeView(pet); } catch (Throwable ignore) { }
        pet = null;
        prefs.edit().putString("petState", "未显示").apply();
        log("pet removed");
    }

    private void walk(AccessibilityNodeInfo n, List<String> out, int depth) {
        if (n == null || out.size() >= MAX_NODES || depth > 25) return;
        if (!onScreen(n)) return;      // 邻页跳过
        CharSequence t = n.getText();
        if (t != null) {
            String s = t.toString().trim();
            if (s.length() > 0) out.add(s);
        }
        CharSequence d = n.getContentDescription();
        if (d != null) {
            String s = d.toString().trim();
            if (s.length() > 0) out.add(s);
        }
        int c = n.getChildCount();
        for (int i = 0; i < c; i++) walk(n.getChild(i), out, depth + 1);
    }

    private void log(final String line) {
        if (io == null) return;
        io.post(new Runnable() {
            @Override public void run() {
                String full = new SimpleDateFormat("HH:mm:ss").format(new Date()) + "  " + line + "\n";
                try {
                    FileWriter fw = new FileWriter(new File(getFilesDir(), LOG_NAME), true);
                    fw.write(full);
                    fw.close();
                } catch (Throwable ignore) { }
            }
        });
    }

    private void toast(String s) {
        try {
            Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignore) { }
    }
}
