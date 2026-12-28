package com.fongmi.android.tv.webui.environment;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.Set;

/** Device capabilities and logical window dimensions for the React Native host. */
public final class DeviceEnvironment {
    private final String deviceProfile;
    private long revision;
    private String activeInput;

    public DeviceEnvironment(Activity activity) {
        PackageManager packages = activity.getPackageManager();
        UiModeManager modes = (UiModeManager) activity.getSystemService(Context.UI_MODE_SERVICE);
        boolean tv = "leanback".equals(com.fongmi.android.tv.BuildConfig.FLAVOR)
                || modes != null && modes.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        tv |= packages.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
                || packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        // Maximum bounds retain the device class when a tablet enters a narrow split window.
        float density = activity.getResources().getDisplayMetrics().density;
        int smallestDp;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect bounds = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            smallestDp = Math.round(Math.min(bounds.width(), bounds.height()) / density);
        } else {
            DisplayMetrics metrics = new DisplayMetrics();
            activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
            smallestDp = Math.round(Math.min(metrics.widthPixels, metrics.heightPixels) / density);
        }
        deviceProfile = tv ? "tv" : smallestDp >= 600 ? "tablet" : "phone";
    }

    public boolean isTelevision() {
        return "tv".equals(deviceProfile);
    }

    public void recordInput(InputEvent event) {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE) || event.isFromSource(InputDevice.SOURCE_STYLUS)) {
            activeInput = "pointer";
        } else if (event instanceof MotionEvent && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            activeInput = "touch";
        } else if (event.isFromSource(InputDevice.SOURCE_DPAD)) {
            activeInput = "dpad";
        } else if (event.isFromSource(InputDevice.SOURCE_KEYBOARD)) {
            activeInput = "keyboard";
        }
    }

    public JSONObject snapshot(Activity activity, String displayOverride, double contentWidthCssPx,
                               double contentHeightCssPx) throws JSONException {
        if (!Set.of("auto", "phone", "tablet", "tv").contains(displayOverride)) {
            throw new IllegalArgumentException("Unsupported display mode");
        }
        if (!Double.isFinite(contentWidthCssPx) || !Double.isFinite(contentHeightCssPx)
                || contentWidthCssPx <= 0 || contentHeightCssPx <= 0) {
            throw new IllegalArgumentException("Content must have finite positive CSS dimensions");
        }
        Configuration configuration = activity.getResources().getConfiguration();
        Set<String> inputs = new LinkedHashSet<>();
        if (activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) inputs.add("touch");
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device == null || device.isVirtual()) continue;
            if (device.supportsSource(InputDevice.SOURCE_MOUSE) || device.supportsSource(InputDevice.SOURCE_STYLUS)) inputs.add("pointer");
            if (device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) inputs.add("keyboard");
            if (device.supportsSource(InputDevice.SOURCE_DPAD)) inputs.add("dpad");
        }
        if (activeInput != null) inputs.add(activeInput);
        JSONObject result = new JSONObject();
        result.put("revision", ++revision);
        result.put("deviceProfile", deviceProfile);
        result.put("displayOverride", displayOverride);
        result.put("windowWidthDp", configuration.screenWidthDp);
        result.put("windowHeightDp", configuration.screenHeightDp);
        result.put("contentWidthCssPx", contentWidthCssPx);
        result.put("contentHeightCssPx", contentHeightCssPx);
        result.put("orientation", contentWidthCssPx > contentHeightCssPx ? "landscape" : "portrait");
        // The host already applies system insets to the root content.
        result.put("insetsCssPx", new JSONObject().put("top", 0).put("right", 0).put("bottom", 0).put("left", 0));
        result.put("inputs", new JSONArray(inputs));
        result.put("activeInput", activeInput == null ? JSONObject.NULL : activeInput);
        result.put("fontScale", configuration.fontScale);
        result.put("reducedMotion", Settings.Global.getFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f);
        return result;
    }
}
