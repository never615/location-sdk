package com.mallto.sdk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresPermission;
import androidx.core.app.ActivityCompat;

import com.mallto.sdk.bean.MalltoBeacon;
import com.mallto.sdk.callback.FetchSlugCallback;

import org.altbeacon.beacon.Beacon;
import org.altbeacon.beacon.BeaconManager;
import org.altbeacon.beacon.BeaconParser;
import org.altbeacon.beacon.BeaconTransmitter;
import org.altbeacon.beacon.Region;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@SuppressLint("MissingPermission")
public class Internal {

    private static final boolean BEACON = false;

    private static BeaconSDK.Callback callback;
    @SuppressLint("StaticFieldLeak")
    private static BeaconManager sBeaconManager;
    private static long lastReportTs = 0L;
    private static BeaconTransmitter transmitter;

    private static final BoundedQueue<Boolean> qualityQueue = new BoundedQueue<>(10);

    public static boolean isRunning() {
        boolean isScan = false;
        BeaconManager bm = sBeaconManager;
        if (bm != null) {
            isScan = !bm.getRangingNotifiers().isEmpty();
        }
        return isScan;
    }

    public static void updateUserIdentifier(String userIdentifier) {
        if (userIdentifier == null) {
            return;
        }
        if ("unknown".equals(userIdentifier) || TextUtils.isEmpty(userIdentifier)) {
            Global.userIdentifier = "unknown";
        } else {
            Global.userIdentifier = userIdentifier;
        }
    }

    static class Instance {
        public static Region region = new Region("all-beacons-region", null, null, null);
    }


    static void start(BeaconSDK.Callback callback) {
        Global.uiHandler.post(() -> {
            startRangingOrAoa(callback);
        });
    }

    private synchronized static void startRangingOrAoa(BeaconSDK.Callback callback) {
        if (Global.application == null) {
            if (callback != null) {
                callback.onError("application is null");
            }
            return;
        }
        // 启动运动检测
        MotionDetector.INSTANCE.start(Global.application);

        BeaconParser parser = new BeaconParser().setBeaconLayout(Global.BEACON_LAYOUT);
        sBeaconManager = BeaconManager.getInstanceForApplication(Global.application);
        if (sBeaconManager == null) {
            if (callback != null) {
                callback.onError("BeaconManager not initialized");
            }
            return;
        }
        sBeaconManager.getBeaconParsers().add(parser);
        sBeaconManager.setForegroundScanPeriod(Global.SCAN_INTERVAL);
        sBeaconManager.setBackgroundBetweenScanPeriod(0L);
        sBeaconManager.setBackgroundScanPeriod(Global.SCAN_INTERVAL);
        sBeaconManager.enableForegroundServiceScanning(Global.notification, 456);
        sBeaconManager.removeAllRangeNotifiers();
        sBeaconManager.addRangeNotifier((beacons, region) -> {

            List<Beacon> supportedBeacons = getSupportedBeacons(beacons);
            // 是否存在信号强度>-90的beacon
            // 队列保存每次扫描的质量，true的个数/qualityQueue.size
            qualityQueue.add(checkQuality(supportedBeacons));
            List<MalltoBeacon> malltoBeacons = convertToMallToBeacons(supportedBeacons);

            Global.uiHandler.post(() -> {
                if (callback != null) {
                    callback.onRangingBeacons(malltoBeacons);
                }
            });
            dualAdvertising(malltoBeacons, callback);

        });
        // 因为要过滤多个uuid，所以不按region过滤
        Region region = Instance.region;
        lastReportTs = SystemClock.elapsedRealtime();
        sBeaconManager.startRangingBeacons(region);
    }

    private static Boolean checkQuality(List<Beacon> supportedBeacons) {
        for (Beacon beacon : supportedBeacons) {
            if (beacon.getRssi() >= -90) {
                return true;
            }
        }
        return false;
    }

    /**
     * 切换到扫描这块的逻辑后面应该要优化一下，因为实际中即便距离信标很远偶尔一阵妖风吹过就扫到了。。。比如距离50m。。。
     *
     * 所以要优化成10s内扫到过三次。  并且rssi大于-90算作一次有效扫描
     *
     * 目前实现的不是10s，是10次扫描
     */
    private static boolean shouldStopAdvertising() {
        int qualifiedCount = 0;
        for (Boolean b : qualityQueue.getDeque()) {
            if (b) {
                qualifiedCount += 1;
            }
        }
        return qualifiedCount >= 3;
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private static void stopAdvertising() {
        isAdvertising = false;
        // 停止双广播
        DualAdvertiser.INSTANCE.stopAdvertising();
    }

    /**
     * 按传入的uuid过滤beacon设备
     *
     * @param beacons 检测到的全部设备
     * @return 支持的设备
     */
    private static List<Beacon> getSupportedBeacons(Collection<Beacon> beacons) {
        List<String> supportedUUIDList = Global.getSupportedUuidList();
        List<Beacon> result = new ArrayList<>();
        if (supportedUUIDList.isEmpty()) {
            // 未设置支持的设备uuidList
            result.addAll(getTopDeviceList(new ArrayList<>(beacons), 200));
        } else {
            for (Beacon beacon : beacons) {
                if (supportedUUIDList.contains(beacon.getId1().toString().toUpperCase())) {
                    result.add(beacon);
                }
            }
        }

        return result;
    }

    private static Collection<? extends Beacon> getTopDeviceList(List<Beacon> beacons, int size) {
        Collections.sort(beacons, (o1, o2) -> o2.getRssi() - o1.getRssi());
        if (beacons.size() > size) {
            return beacons.subList(0, size);
        } else {
            return beacons;
        }


    }

    public synchronized static void stop() {
        BeaconManager bm = sBeaconManager;
        if (bm != null) {
            bm.stopRangingBeacons(Instance.region);
            bm.removeAllRangeNotifiers();
            sBeaconManager = null;
        }
        callback = null;
        qualityQueue.clear();
        stopAdvertising();
        // 停止运动检测
        MotionDetector.INSTANCE.stop();
    }

    private static boolean isAdvertising = false;


    private static List<MalltoBeacon> convertToMallToBeacons(List<Beacon> beaconList) {
        List<MalltoBeacon> result = new ArrayList<>();
        for (Beacon beacon : beaconList) {
            MalltoBeacon malltoBeacon = new MalltoBeacon();
            malltoBeacon.setUuid(beacon.getId1().toString());
            malltoBeacon.setMajor(beacon.getId2().toString());
            malltoBeacon.setMinor(beacon.getId3().toString());
            malltoBeacon.setRssi(beacon.getRssi());
            result.add(malltoBeacon);
        }
        return result;
    }

    /**
     * 转发 beacon 广播
     * @param beacons beacon 列表
     * @param callback 回调
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private static void forwardBeaconBroadcast(List<MalltoBeacon> beacons, BeaconSDK.Callback callback) {
        if (beacons == null || beacons.isEmpty()) {
            return;
        }

        // 获取3字节唯一标识（从 Global.userIdentifier 获取）
        byte[] uniqueId = getUniqueIdBytes();

        // 从运动检测器获取运动状态
        byte motionState = MotionDetector.INSTANCE.getMotionState();

        // 启动广播
        BeaconForwardAdvertiser.INSTANCE.startAdvertising(beacons, uniqueId, motionState, callback);
    }

    /**
     * 同时广播 BeaconForward 和 AOA
     * @param beacons beacon 列表
     * @param callback 回调
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    private static void dualAdvertising(@NonNull List<MalltoBeacon> beacons, BeaconSDK.Callback callback) {
        // 获取3字节唯一标识（从 Global.userIdentifier 获取）
        byte[] uniqueId = getUniqueIdBytes();

        // 从运动检测器获取运动状态
        byte motionState = MotionDetector.INSTANCE.getMotionState();

        // 同时启动两个广播
        DualAdvertiser.INSTANCE.startDualAdvertising(beacons, uniqueId, motionState, callback);
        isAdvertising = true;
    }

    /**
     * 从 Global.userIdentifier 获取3字节唯一标识
     * @return 3字节数组
     */
    private static byte[] getUniqueIdBytes() {
        String userIdentifier = Global.userIdentifier;
        if (userIdentifier == null || userIdentifier.length() < 6) {
            // 如果 userIdentifier 不足6位，返回默认值
            return new byte[]{0x00, 0x00, 0x00};
        }

        try {
            // 取前6位16进制字符，转换为3字节
            String hexStr = userIdentifier.substring(0, 6);
            return AoaUtils.hexStringToBytes(hexStr);
        } catch (Exception e) {
            MtLog.e("解析 uniqueId 失败: " + e.getMessage());
            return new byte[]{0x00, 0x00, 0x00};
        }
    }
}
