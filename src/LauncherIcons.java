package ru.pmtools.holsttablet;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.Arrays;

final class LauncherIcons {
    private final PackageManager pm;
    private final ComponentName holst, original;

    LauncherIcons(Context context) {
        pm = context.getPackageManager();
        String id = context.getPackageName();
        holst = new ComponentName(id, id + ".LauncherHolst");
        original = new ComponentName(id, id + ".LauncherPM");
    }

    boolean isHolst() {
        int state = pm.getComponentEnabledSetting(holst);
        if (state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        try {
            return pm.getActivityInfo(holst, 0).enabled;
        } catch (PackageManager.NameNotFoundException disabled) {
            return false;
        }
    }

    void choose(boolean brand) {
        ComponentName on = brand ? holst : original;
        ComponentName off = brand ? original : holst;
        int flags = PackageManager.DONT_KILL_APP;
        int enable = PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        int disable = PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(Arrays.asList(
                new PackageManager.ComponentEnabledSetting(on, enable, flags),
                new PackageManager.ComponentEnabledSetting(off, disable, flags)));
        } else {
            pm.setComponentEnabledSetting(on, enable, flags);
            pm.setComponentEnabledSetting(off, disable, flags);
        }
    }
}
