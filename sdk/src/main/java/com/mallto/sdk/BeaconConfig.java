package com.mallto.sdk;

import android.app.Notification;

import java.util.List;

public class BeaconConfig {
    private final List<String> deviceUUIDList;
    private final boolean debug;
    private final String userIdentifier;
    private final Notification notification;

    private BeaconConfig(Builder builder) {
        this.deviceUUIDList = builder.deviceUUIDList;
        this.debug = builder.debug;
        this.notification = builder.notification;
        this.userIdentifier = builder.userIdentifier;
    }

    public static class Builder {
        private List<String> deviceUUIDList;
        private boolean debug;
        private Notification notification;
        private String userIdentifier;

        public Builder() {
        }

        public Builder setDeviceUUIDList(List<String> deviceUUIDList) {
            this.deviceUUIDList = deviceUUIDList;
            return this;
        }

        public Builder setDebug(boolean debug) {
            this.debug = debug;
            return this;
        }

        public Builder setUserIdentifier(String userIdentifier) {
            this.userIdentifier = userIdentifier;
            return this;
        }

        public Builder setNotification(Notification notification) {
            this.notification = notification;
            return this;
        }

        public BeaconConfig build() {
            return new BeaconConfig(this);
        }
    }

    public List<String> getDeviceUUIDList() {
        return deviceUUIDList;
    }

    public boolean isDebug() {
        return debug;
    }

    public Notification getNotification() {
        return notification;
    }

    public String getUserIdentifier() {
        return userIdentifier;
    }
}