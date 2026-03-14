package com.mallto.sdk;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Pair;

/**
 * 运动状态检测器
 * 使用加速度传感器检测设备是否在移动
 */
public class MotionDetector implements SensorEventListener {

    private static final float MOTION_THRESHOLD = 0.5f; // 运动阈值
    private static final long STATIC_TIMEOUT = 3000L; // 3秒内无明显运动则判定为静止

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private float lastX, lastY, lastZ;
    private long lastMotionTime = 0L;
    private boolean isInitialized = false;

    public static MotionDetector INSTANCE = new MotionDetector();

    private MotionDetector() {
    }

    /**
     * 启动运动检测
     */
    public void start(Context context) {
        if (sensorManager != null) {
            return; // 已经启动
        }

        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager == null) {
            MtLog.e("SensorManager 不可用");
            return;
        }

        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer == null) {
            MtLog.e("加速度传感器不可用");
            return;
        }

        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
        lastMotionTime = System.currentTimeMillis();
        MtLog.i("运动检测已启动");
    }

    /**
     * 停止运动检测
     */
    public void stop() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorManager = null;
            accelerometer = null;
            isInitialized = false;
            MtLog.i("运动检测已停止");
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) {
            return;
        }

        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];

        if (!isInitialized) {
            lastX = x;
            lastY = y;
            lastZ = z;
            isInitialized = true;
            return;
        }

        float deltaX = Math.abs(lastX - x);
        float deltaY = Math.abs(lastY - y);
        float deltaZ = Math.abs(lastZ - z);

        if (deltaX > MOTION_THRESHOLD || deltaY > MOTION_THRESHOLD || deltaZ > MOTION_THRESHOLD) {
            lastMotionTime = System.currentTimeMillis();
        }

        lastX = x;
        lastY = y;
        lastZ = z;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // 不需要处理精度变化
    }

    /**
     * 获取当前运动状态
     * @return 0x02=正在移动, 0x01=静止, 0x00=未启用
     */
    public byte getMotionState() {
        if (sensorManager == null || accelerometer == null) {
            return 0x00; // 未启用
        }

        long timeSinceLastMotion = System.currentTimeMillis() - lastMotionTime;
        if (timeSinceLastMotion < STATIC_TIMEOUT) {
            return 0x02; // 正在移动
        } else {
            return 0x01; // 静止
        }
    }

    public byte getMotionStateXX2ForAoa() {
        if (sensorManager == null || accelerometer == null) {
            return 0x01; // 未启用
        }

        long timeSinceLastMotion = System.currentTimeMillis() - lastMotionTime;
        if (timeSinceLastMotion < STATIC_TIMEOUT) {
            return 0x12; // 正在移动
        } else {
            return 0x02; // 静止
        }
    }

    /**
     * 是否正在移动
     */
    public boolean isMoving() {
        return getMotionState() == 0x02;
    }
}
