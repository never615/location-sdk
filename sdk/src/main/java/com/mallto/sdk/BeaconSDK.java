package com.mallto.sdk;

import android.text.TextUtils;

import com.mallto.sdk.bean.MalltoBeacon;

import java.util.List;

public class BeaconSDK {


    public static void init(BeaconConfig config) {
        Internal.stop();
        Global.debug = config.isDebug();
        String userIdentifier = config.getUserIdentifier();
        if (!TextUtils.isEmpty(userIdentifier)) {
            Global.userIdentifier = userIdentifier;
        }
        if (config.getDeviceUUIDList() != null && !config.getDeviceUUIDList().isEmpty()) {
            Global.setSupportedUUIDList(config.getDeviceUUIDList());
        }
        if (config.getNotification() != null) {
            Global.notification = config.getNotification();
        }
    }

    public static void start(Callback callback) {
        Internal.start(callback);
    }

    public static void updateUserIdentifier(String userIdentifier) {
        Internal.updateUserIdentifier(userIdentifier);
    }

    public static void stop() {
        Internal.stop();
    }

    public static boolean isRunning() {
        return Internal.isRunning();
    }

    public interface Callback {
        void onRangingBeacons(List<MalltoBeacon> beacons);

        void onAdvertising(int type);

        default void onError(String error){}
    }

    public static class AdvertisingType {
        public static final int AOA = 1;
        public static final int BEACON_FORWARD = 2;
        public static final int DUAL = 3;
    }

}
