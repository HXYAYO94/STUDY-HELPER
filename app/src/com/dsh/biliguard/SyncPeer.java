package com.dsh.biliguard;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/**
 * 两台设备局域网同步学习状态（无需服务器、无需账号）。
 * 协议：SH1|同步码|命令|是否在学|阶段|结束时刻|发送方时间|设备id
 * 命令：S=开始 T=结束 H=心跳
 * 同步的是"学习结束时刻"这个绝对时间戳，并用手表差值校正两台设备的时钟偏差。
 */
public class SyncPeer implements Runnable {

    static final int PORT = 47821;
    private final Context ctx;
    private final SharedPreferences prefs;
    private final String myId;
    private volatile boolean running = true;

    private boolean lastOn = false;
    private long lastEndAt = 0L;
    private boolean sentOnce = false;

    public SyncPeer(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences(GuardService.PREFS, Context.MODE_PRIVATE);
        myId = Long.toHexString(System.currentTimeMillis() ^ (int) (Math.random() * 0xffff));
    }

    public void stop() {
        running = false;
    }

    @Override public void run() {
        DatagramSocket sock = null;
        try {
            sock = new DatagramSocket(PORT);
            sock.setBroadcast(true);
            sock.setSoTimeout(700);
        } catch (Throwable e) {
            return;
        }
        byte[] buf = new byte[512];
        while (running) {
            try {
                if (prefs.getBoolean("syncOn", false)) {
                    boolean on = prefs.getBoolean("studyOn", false);
                    long endAt = prefs.getLong("studyEndAt", 0L);
                    boolean changed = (on != lastOn) || Math.abs(endAt - lastEndAt) > 1000L;
                    if (changed || !sentOnce) {
                        lastOn = on;
                        lastEndAt = endAt;
                        sentOnce = true;
                        send(sock, on ? "S" : "T");
                    }
                }
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                sock.receive(p);
                String msg = new String(p.getData(), 0, p.getLength(), "UTF-8");
                handle(msg);
            } catch (java.net.SocketTimeoutException ignore) {
            } catch (Throwable e) {
                try { Thread.sleep(500); } catch (Throwable ignore2) { }
            }
        }
        try { sock.close(); } catch (Throwable ignore) { }
    }

    private void send(DatagramSocket sock, String cmd) {
        try {
            String grp = prefs.getString("syncGroup", "study");
            boolean on = prefs.getBoolean("studyOn", false);
            int phase = prefs.getInt("studyPhase", 1);
            long endAt = prefs.getLong("studyEndAt", 0L);
            String m = "SH1|" + grp + "|" + cmd + "|" + (on ? 1 : 0) + "|" + phase + "|"
                    + endAt + "|" + System.currentTimeMillis() + "|" + myId;
            byte[] data = m.getBytes("UTF-8");
            DatagramPacket p = new DatagramPacket(data, data.length,
                    InetAddress.getByName("255.255.255.255"), PORT);
            sock.send(p);
        } catch (Throwable ignore) { }
    }

    private void handle(String msg) {
        try {
            if (!prefs.getBoolean("syncOn", false)) return;
            String[] f = msg.split("\\|");
            if (f.length < 8 || !"SH1".equals(f[0])) return;
            if (!prefs.getString("syncGroup", "study").equals(f[1])) return;
            if (myId.equals(f[7])) return;

            String cmd = f[2];
            boolean remoteOn = "1".equals(f[3]);
            int remotePhase = Integer.parseInt(f[4]);
            long remoteEndRaw = Long.parseLong(f[5]);
            long remoteNow = Long.parseLong(f[6]);

            // 用两台设备的时钟差校正（假设传输耗时忽略不计）
            long offset = remoteNow - System.currentTimeMillis();
            long remoteEnd = remoteEndRaw - offset;

            long localEnd = prefs.getLong("studyEndAt", 0L);
            boolean localOn = prefs.getBoolean("studyOn", false);

            if ("T".equals(cmd)) {
                if (localOn) {
                    prefs.edit().putBoolean("studyOn", false).putLong("studyEndAt", 0L).apply();
                }
                return;
            }
            if (!remoteOn) return;

            if (!localOn) {
                prefs.edit().putBoolean("studyOn", true)
                        .putInt("studyPhase", remotePhase)
                        .putLong("studyEndAt", remoteEnd).apply();
            } else if (Math.abs(remoteEnd - localEnd) > 3000L) {
                // 两边都在学但对不齐，跟剩余时间更长的那台走，避免被提前截断
                if (remoteEnd > localEnd) {
                    prefs.edit().putInt("studyPhase", remotePhase)
                            .putLong("studyEndAt", remoteEnd).apply();
                }
            }
        } catch (Throwable ignore) { }
    }
}
