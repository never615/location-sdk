package com.mallto.sdk;

import android.app.Notification;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

public class Global {
    public static boolean debug = false;
    public volatile static Context application;
    // 检测设备超时时间
    public static long regionTimeout = 10_000L;
    public static final String BEACON_LAYOUT = "m:2-3=0215,i:4-19,i:20-21,i:22-23,p:24-24";
    // 用户唯一标识（3字节，16进制字符串）
    public static String userIdentifier = "unknown";
    // 支持的设备的uuid，按uuid过滤后，上传服务器，支持外部传入
    private static final List<String> mallToUuids = new ArrayList<>();

    // 扫描间隔固定为 1100ms
    public static final long SCAN_INTERVAL = 1100L;

    public static Notification notification;

    public static Handler uiHandler = new Handler(Looper.getMainLooper());

    static void setSupportedUUIDList(@NonNull List<String> uuids) {
        mallToUuids.clear();
        for (String uuid : uuids) {
            mallToUuids.add(uuid.toUpperCase());
        }
    }

    static List<String> getSupportedUuidList() {
        return mallToUuids;
    }
}
