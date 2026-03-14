package com.mallto.sdk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertisingSet;
import android.bluetooth.le.AdvertisingSetCallback;
import android.bluetooth.le.AdvertisingSetParameters;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.RequiresPermission;

import com.mallto.sdk.bean.MalltoBeacon;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * 双广播器：同时广播 BeaconForward 和 AOA 数据
 * 使用 startAdvertisingSet 支持多广播
 */
@RequiresApi(api = Build.VERSION_CODES.O)
public class DualAdvertiser {

    private static final int BEACON_COMPANY_ID = 0x8888;
    private static final int AOA_COMPANY_ID = 0x1b1b;
    private static final int MAX_BEACONS_PER_PACKET = 7;

    @Nullable
    private BluetoothLeAdvertiser mBluetoothLeAdvertiser;
    private AdvertisingSetCallback mBeaconCallback;
    private AdvertisingSetCallback mAoaCallback;

    public static DualAdvertiser INSTANCE = new DualAdvertiser();

    private DualAdvertiser() {
    }

    /**
     * 同时启动 BeaconForward 和 AOA 广播
     */
    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void startDualAdvertising(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState, @Nullable BeaconSDK.Callback callback) {
        stopAdvertising();

        BluetoothAdapter bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        MtLog.d("bluetoothAdapter isMultipleAdvertisementSupported:" + bluetoothAdapter.isMultipleAdvertisementSupported());

        mBluetoothLeAdvertiser = bluetoothAdapter.getBluetoothLeAdvertiser();

        if (mBluetoothLeAdvertiser == null) {
            Global.uiHandler.post(() -> {
                if (callback != null) {
                    callback.onError("当前设备不支持蓝牙广播功能");
                }
            });
            return;
        }

        // 启动 BeaconForward 广播
        if (!beacons.isEmpty()) {
            startBeaconForwardAdvertising(beacons, uniqueId, motionState, callback);
        }

        // 启动 AOA 广播
        startAoaAdvertising(uniqueId, callback);
    }

    /**
     * 启动 BeaconForward 广播
     */
    @SuppressLint("MissingPermission")
    private void startBeaconForwardAdvertising(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState, @Nullable BeaconSDK.Callback callback) {
        AdvertisingSetParameters parameters = new AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setConnectable(false)
                .setScannable(false)
                .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                .build();

        byte[] manufacturerData = buildBeaconManufacturerData(beacons, uniqueId, motionState);
        StringBuilder hexStr = new StringBuilder();
        for (byte b : manufacturerData) {
            hexStr.append(String.format("%02X", b));
        }
        MtLog.d("BeaconForward data hex:" + hexStr);

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(BEACON_COMPANY_ID, manufacturerData)
                .build();

        mBeaconCallback = new AdvertisingSetCallback() {
            @Override
            public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    MtLog.i("BeaconForward 广播启动成功, txPower=" + txPower);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onAdvertising(BeaconSDK.AdvertisingType.BEACON_FORWARD);
                        }
                    });
                } else {
                    MtLog.e("BeaconForward 广播启动失败: " + status);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onError("BeaconForward failed:" + status);
                        }
                    });
                }
            }

            @Override
            public void onAdvertisingSetStopped(AdvertisingSet advertisingSet) {
                MtLog.i("BeaconForward 广播已停止");
            }
        };

        mBluetoothLeAdvertiser.startAdvertisingSet(
                parameters, advertiseData, null, null, null,
                0, 0, mBeaconCallback
        );
    }

    /**
     * 启动 AOA 广播
     */
    @SuppressLint("MissingPermission")
    private void startAoaAdvertising(byte [] userIdentifier,@Nullable BeaconSDK.Callback callback) {
        AdvertisingSetParameters parameters = new AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setConnectable(false)
                .setScannable(false)
                .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                .build();

        String aoaData = AoaUtils.getAoaData(userIdentifier);
        MtLog.i("aoaData:" + aoaData);
        byte[] aoaDataBytes = AoaUtils.hexStringToBytes(aoaData);

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(AOA_COMPANY_ID, aoaDataBytes)
                .build();

        mAoaCallback = new AdvertisingSetCallback() {
            @Override
            public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    MtLog.i("AOA 广播启动成功, txPower=" + txPower);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onAdvertising(BeaconSDK.AdvertisingType.AOA);
                        }
                    });
                } else {
                    MtLog.e("AOA 广播启动失败: " + status);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onError("AOA failed:" + status);
                        }
                    });
                }
            }

            @Override
            public void onAdvertisingSetStopped(AdvertisingSet advertisingSet) {
                MtLog.i("AOA 广播已停止");
            }
        };

        mBluetoothLeAdvertiser.startAdvertisingSet(
                parameters, advertiseData, null, null, null,
                0, 0, mAoaCallback
        );
    }

    /**
     * 构建 BeaconForward 广播数据
     * 完整广播包(31字节): 0x1e(length) + 0xff(AD Type) + 0x8888(Company ID) + manufacturerData(27字节)
     * manufacturerData: 1(运动状态) + 2(预留) + 3(唯一标识) + 21(7组iBeacon) = 27 bytes
     */
    private byte[] buildBeaconManufacturerData(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState) {
        ByteBuffer buffer = ByteBuffer.allocate(27);
        buffer.order(ByteOrder.BIG_ENDIAN);

        // 运动状态 (1 byte)
        buffer.put(motionState);
        // 预留字段 (2 bytes)
        buffer.put((byte) 0x00);
        buffer.put((byte) 0x00);

        // 唯一标识 (3 bytes)
        if (uniqueId != null && uniqueId.length == 3) {
            buffer.put(uniqueId);
        } else {
            buffer.put((byte) 0x00);
            buffer.put((byte) 0x00);
            buffer.put((byte) 0x00);
        }

        // iBeacon 信息 (21 bytes, 最多7组)
        int beaconCount = Math.min(beacons.size(), MAX_BEACONS_PER_PACKET);
        for (int i = 0; i < beaconCount; i++) {
            MalltoBeacon beacon = beacons.get(i);
            int minor = parseMinor(beacon.getMinor());
            buffer.putShort((short) minor);
            buffer.put((byte) beacon.getRssi());
        }

        // 不足7组的用 0xFF 填充
        int remainingBytes = 21 - (beaconCount * 3);
        for (int i = 0; i < remainingBytes; i++) {
            buffer.put((byte) 0xFF);
        }
        return buffer.array();
    }

    private int parseMinor(String minorStr) {
        try {
            return Integer.parseInt(minorStr);
        } catch (NumberFormatException e) {
            MtLog.e("解析 minor 失败: " + minorStr);
            return 0;
        }
    }

    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void stopAdvertising() {
        if (mBluetoothLeAdvertiser != null) {
            if (mBeaconCallback != null) {
                mBluetoothLeAdvertiser.stopAdvertisingSet(mBeaconCallback);
                mBeaconCallback = null;
                MtLog.i("BeaconForward 广播已停止");
            }
            if (mAoaCallback != null) {
                mBluetoothLeAdvertiser.stopAdvertisingSet(mAoaCallback);
                mAoaCallback = null;
                MtLog.i("AOA 广播已停止");
            }
        }
    }
}
