package com.mallto.sdk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertisingSetCallback;
import android.bluetooth.le.AdvertisingSetParameters;
import android.bluetooth.le.AdvertisingSet;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.RequiresPermission;

import com.mallto.sdk.bean.MalltoBeacon;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

/**
 * iBeacon 信息转发广播器
 * 将扫描到的 iBeacon 信息通过 BLE 广播包转发出去
 * 使用 startAdvertisingSet 控制广播次数
 */
@RequiresApi(api = Build.VERSION_CODES.O)
public class BeaconForwardAdvertiser {

    private static final int COMPANY_ID = 0x8888;
    private static final int MAX_BEACONS_PER_PACKET = 7;
    private static final int MAX_ADVERTISE_COUNT = 0;

    @Nullable
    private BluetoothLeAdvertiser mBluetoothLeAdvertiser;
    private AdvertisingSetCallback mAdvertisingSetCallback;

    public static BeaconForwardAdvertiser INSTANCE = new BeaconForwardAdvertiser();

    private BeaconForwardAdvertiser() {
    }

    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void startAdvertising(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState, @Nullable BeaconSDK.Callback callback) {
        // 先停止之前的广播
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

        AdvertisingSetParameters parameters = new AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setConnectable(false)
                .setScannable(false)
                .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                .build();

        byte[] manufacturerData = buildManufacturerData(beacons, uniqueId, motionState);
        byte[] rawData = buildRawAdvertisingData(COMPANY_ID, manufacturerData);
        StringBuilder hexStr = new StringBuilder();
        for (byte b : manufacturerData) {
            hexStr.append(String.format("%02X", b));
        }
        MtLog.d("data hex:" + hexStr);
        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(COMPANY_ID, manufacturerData)
                .build();

        mAdvertisingSetCallback = new AdvertisingSetCallback() {
            @Override
            public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    MtLog.i("BeaconForward 广播启动成功, txPower=" + txPower);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onAdvertising(BeaconSDK.AdvertisingType.BEACON_FORWARD, rawData);
                        }
                    });
                } else {
                    MtLog.e("BeaconForward 广播启动失败: " + status);
                    Global.uiHandler.post(() -> {
                        if (callback != null) {
                            callback.onError("BeaconForward AdvertisingSet failed:" + status);
                        }
                    });
                }
            }

            @Override
            public void onAdvertisingSetStopped(AdvertisingSet advertisingSet) {
                MtLog.i("BeaconForward 广播已自动停止 (已发送" + MAX_ADVERTISE_COUNT + "次)");
            }
        };
        // duration=0 不限时, maxExtendedAdvertisingEvents=5 发送5次后自动停止
        mBluetoothLeAdvertiser.startAdvertisingSet(
                parameters, advertiseData, null, null, null,
                0, MAX_ADVERTISE_COUNT, mAdvertisingSetCallback
        );
    }

    /**
     * 构建广播数据
     * 完整广播包(31字节): 0x1e(length) + 0xff(AD Type) + 0x8888(Company ID) + manufacturerData(27字节)
     * manufacturerData: 1(运动状态) + 2(预留) + 3(唯一标识) + 21(7组iBeacon) = 27 bytes
     */
    private byte[] buildManufacturerData(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState) {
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

    /**
     * 构建完整的31字节广播原始数据
     * 格式: 0x1e(length) + 0xff(AD Type) + companyId(2 bytes LE) + manufacturerData
     */
    private byte[] buildRawAdvertisingData(int companyId, byte[] manufacturerData) {
        ByteBuffer buffer = ByteBuffer.allocate(31);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.put((byte) 0x1E);
        buffer.put((byte) 0xFF);
        buffer.putShort((short) companyId);
        buffer.put(manufacturerData);
        int remaining = 31 - buffer.position();
        for (int i = 0; i < remaining; i++) {
            buffer.put((byte) 0x00);
        }
        return buffer.array();
    }

    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void stopAdvertising() {
        if (mBluetoothLeAdvertiser != null && mAdvertisingSetCallback != null) {
            mBluetoothLeAdvertiser.stopAdvertisingSet(mAdvertisingSetCallback);
            mAdvertisingSetCallback = null;
            MtLog.i("BeaconForward 广播已停止");
        }
    }
}
