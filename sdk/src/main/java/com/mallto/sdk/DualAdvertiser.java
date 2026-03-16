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
 * 首次启动广播，后续通过 setAdvertisingData 动态更新数据，避免反复 stop/start
 */
@RequiresApi(api = Build.VERSION_CODES.O)
public class DualAdvertiser {

    private static final int BEACON_COMPANY_ID = 0x8888;
    private static final int AOA_COMPANY_ID = 0x1b03;
    private static final int MAX_BEACONS_PER_PACKET = 7;

    @Nullable
    private BluetoothLeAdvertiser mBluetoothLeAdvertiser;
    private AdvertisingSetCallback mBeaconCallback;
    private AdvertisingSetCallback mAoaCallback;
    @Nullable
    private AdvertisingSet mBeaconAdvertisingSet;
    @Nullable
    private AdvertisingSet mAoaAdvertisingSet;

    public static DualAdvertiser INSTANCE = new DualAdvertiser();

    /**
     * 同时启动/更新 BeaconForward 和 AOA 广播
     */
    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void startDualAdvertising(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState, @Nullable BeaconSDK.Callback callback) {
        BluetoothAdapter bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        if (bluetoothAdapter == null) {
            Global.uiHandler.post(() -> {
                if (callback != null) {
                    callback.onError("当前设备不支持蓝牙");
                }
            });
            return;
        }

        if (mBluetoothLeAdvertiser == null) {
            mBluetoothLeAdvertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
            if (mBluetoothLeAdvertiser == null) {
                Global.uiHandler.post(() -> {
                    if (callback != null) {
                        callback.onError("当前设备不支持蓝牙广播功能");
                    }
                });
                return;
            }
        }

        // 启动或更新 BeaconForward 广播
        if (!beacons.isEmpty()) {
            startOrUpdateBeaconForwardAdvertising(beacons, uniqueId, motionState, callback);
        }

        // 启动或更新 AOA 广播
        startOrUpdateAoaAdvertising(uniqueId, callback);
    }

    /**
     * 启动或更新 BeaconForward 广播
     */
    @SuppressLint("MissingPermission")
    private void startOrUpdateBeaconForwardAdvertising(List<MalltoBeacon> beacons, byte[] uniqueId, byte motionState, @Nullable BeaconSDK.Callback callback) {
        byte[] manufacturerData = buildBeaconManufacturerData(beacons, uniqueId, motionState);
        byte[] beaconRawData = buildRawAdvertisingData(BEACON_COMPANY_ID, manufacturerData);

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(BEACON_COMPANY_ID, manufacturerData)
                .build();

        if (mBeaconAdvertisingSet != null) {
            // 已启动，直接更新数据
            mBeaconAdvertisingSet.setAdvertisingData(advertiseData);
            MtLog.d("BeaconForward 广播数据已更新");
            // 数据更新后回调
            Global.uiHandler.post(() -> {
                if (callback != null) {
                    callback.onAdvertising(BeaconSDK.AdvertisingType.BEACON_FORWARD, beaconRawData);
                }
            });
        } else {
            // 首次启动
            AdvertisingSetParameters parameters = new AdvertisingSetParameters.Builder()
                    .setLegacyMode(true)
                    .setConnectable(false)
                    .setScannable(false)
                    .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                    .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                    .build();

            mBeaconCallback = new AdvertisingSetCallback() {
                @Override
                public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                    if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                        mBeaconAdvertisingSet = advertisingSet;
                        MtLog.i("BeaconForward 广播启动成功, txPower=" + txPower);
                        Global.uiHandler.post(() -> {
                            if (callback != null) {
                                callback.onAdvertising(BeaconSDK.AdvertisingType.BEACON_FORWARD, beaconRawData);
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
                    mBeaconAdvertisingSet = null;
                    MtLog.i("BeaconForward 广播已停止");
                }
            };

            mBluetoothLeAdvertiser.startAdvertisingSet(
                    parameters, advertiseData, null, null, null,
                    0, 0, mBeaconCallback
            );
        }
    }

    /**
     * 启动或更新 AOA 广播
     */
    @SuppressLint("MissingPermission")
    private void startOrUpdateAoaAdvertising(byte[] userIdentifier, @Nullable BeaconSDK.Callback callback) {
        String aoaData = AoaUtils.getAoaData(userIdentifier);
        byte[] aoaDataBytes = AoaUtils.hexStringToBytes(aoaData);
        byte[] aoaRawData = buildRawAdvertisingData(AOA_COMPANY_ID, aoaDataBytes);

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addManufacturerData(AOA_COMPANY_ID, aoaDataBytes)
                .build();

        if (mAoaAdvertisingSet != null) {
            // 已启动，直接更新数据
            mAoaAdvertisingSet.setAdvertisingData(advertiseData);
            MtLog.d("AOA 广播数据已更新");
            // 数据更新后回调
            Global.uiHandler.post(() -> {
                if (callback != null) {
                    callback.onAdvertising(BeaconSDK.AdvertisingType.AOA, aoaRawData);
                }
            });
        } else {
            // 首次启动
            AdvertisingSetParameters parameters = new AdvertisingSetParameters.Builder()
                    .setLegacyMode(true)
                    .setConnectable(false)
                    .setScannable(false)
                    .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
                    .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                    .build();

            mAoaCallback = new AdvertisingSetCallback() {
                @Override
                public void onAdvertisingSetStarted(AdvertisingSet advertisingSet, int txPower, int status) {
                    if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                        mAoaAdvertisingSet = advertisingSet;
                        MtLog.i("AOA 广播启动成功, txPower=" + txPower);
                        Global.uiHandler.post(() -> {
                            if (callback != null) {
                                callback.onAdvertising(BeaconSDK.AdvertisingType.AOA, aoaRawData);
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
                    mAoaAdvertisingSet = null;
                    MtLog.i("AOA 广播已停止");
                }
            };

            mBluetoothLeAdvertiser.startAdvertisingSet(
                    parameters, advertiseData, null, null, null,
                    0, 0, mAoaCallback
            );
        }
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
        // 填充剩余字节
        int remaining = 31 - buffer.position();
        for (int i = 0; i < remaining; i++) {
            buffer.put((byte) 0x00);
        }
        return buffer.array();
    }

    @SuppressLint("MissingPermission")
    @RequiresPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
    public void stopAdvertising() {
        if (mBluetoothLeAdvertiser != null) {
            if (mBeaconCallback != null) {
                try {
                    mBluetoothLeAdvertiser.stopAdvertisingSet(mBeaconCallback);
                } catch (Exception e) {
                    MtLog.e("停止 BeaconForward 广播异常: " + e.getMessage());
                }
                mBeaconCallback = null;
            }
            if (mAoaCallback != null) {
                try {
                    mBluetoothLeAdvertiser.stopAdvertisingSet(mAoaCallback);
                } catch (Exception e) {
                    MtLog.e("停止 AOA 广播异常: " + e.getMessage());
                }
                mAoaCallback = null;
            }
        }
        mBeaconAdvertisingSet = null;
        mAoaAdvertisingSet = null;
        mBluetoothLeAdvertiser = null;
    }
}

