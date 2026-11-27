package com.robb.vikiprobe;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 回执探针：模拟 Viki Words 的上报调用，逐条打印 resultCode / resultData / resultExtras。
 * 用法：adb install 后用 am start 启动，结果在 logcat -s VikiAck:*。
 * 六条分支：T1 正常接受 / T2 重复去重 / T3 空 session_id / T4 非法 payload / T5 无包名 / T6 quiz。
 */
public class MainActivity extends Activity {
    static final String TAG = "VikiAck";
    static final String ACTION = "com.family.screenlock.REPORT_WORD";
    static final String PKG = "com.family.screenlock";
    static final String CLS = "com.family.screenlock.WordReportReceiver";

    private final Handler ui = new Handler(Looper.getMainLooper());
    int step = 0;
    String runTag = "";

    /** 接收守护 App 回执。 */
    static class Ack extends BroadcastReceiver {
        MainActivity host;
        String tag;
        boolean[] done;

        Ack(MainActivity h, String t, boolean[] d) { host = h; tag = t; done = d; }

        @Override
        public void onReceive(Context c, Intent it) {
            done[0] = true;
            Bundle ex = getResultExtras(false);
            StringBuilder sb = new StringBuilder();
            sb.append("resultCode=").append(getResultCode())
              .append(" resultData=").append(getResultData())
              .append(" extras={");
            if (ex != null) {
                for (String k : ex.keySet()) {
                    Object v = ex.get(k);
                    sb.append(k).append("=").append(v).append("(")
                      .append(v == null ? "null" : v.getClass().getSimpleName()).append(") ");
                }
            } else {
                sb.append("<no-extra>");
            }
            sb.append("}");
            Log.i(TAG, tag + " => " + sb.toString());
            host.advance();
        }
    }

    /** 超时兜底：10 s 没回执记 unknown。 */
    static class Timeout implements Runnable {
        MainActivity host;
        String tag;
        boolean[] done;

        Timeout(MainActivity h, String t, boolean[] d) { host = h; tag = t; done = d; }

        public void run() {
            if (!done[0]) {
                Log.i(TAG, tag + " => NO_ACK within 10s (unknown)");
                host.advance();
            }
        }
    }

    static class Finisher implements Runnable {
        MainActivity host;

        Finisher(MainActivity h) { host = h; }

        public void run() { host.finish(); }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        runTag = String.valueOf(System.currentTimeMillis());
        Log.i(TAG, "=== probe start run=" + runTag);
        step = 0;
        advance();
    }

    private static String json(String sid, String type) {
        return "{\"session_id\":\"" + sid + "\",\"session_type\":\"" + type + "\","
                + "\"book\":\"BJ-1A\",\"unit\":1,"
                + "\"duration_ms\":120000,\"new_count\":5,\"review_count\":8,"
                + "\"answer_count\":15,\"correct_count\":12,\"first_answer_count\":14,"
                + "\"exit_reason\":\"normal\"}";
    }

    void advance() {
        step++;
        String payload;
        String tag;
        boolean withPkg = true;
        switch (step) {
            case 1:
                tag = "T1_valid";
                payload = json("s-probe-" + runTag + "-1", "study");
                break;
            case 2:
                tag = "T2_duplicate";
                payload = json("s-probe-" + runTag + "-1", "study");
                break;
            case 3:
                tag = "T3_empty_sid";
                payload = json("", "study");
                break;
            case 4:
                tag = "T4_bad_payload";
                payload = "not-a-json";
                break;
            case 5:
                tag = "T5_no_package";
                payload = json("s-probe-" + runTag + "-5", "study");
                withPkg = false;
                break;
            case 6:
                tag = "T6_quiz";
                payload = json("s-probe-" + runTag + "-6", "quiz");
                break;
            default:
                Log.i(TAG, "=== probe done");
                ui.postDelayed(new Finisher(this), 500);
                return;
        }
        send(tag, payload, withPkg);
    }

    private void send(String tag, String payload, boolean withPkg) {
        boolean[] done = {false};
        Intent i = new Intent(ACTION);
        i.setComponent(new ComponentName(PKG, CLS));
        if (withPkg) i.setPackage(PKG);
        i.putExtra("payload", payload);
        Log.i(TAG, tag + " send len=" + payload.length() + " withPkg=" + withPkg);
        sendOrderedBroadcast(i, null, new Ack(this, tag, done), ui, 0, null, null);
        ui.postDelayed(new Timeout(this, tag, done), 10000);
    }
}
