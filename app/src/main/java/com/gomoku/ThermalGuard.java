package com.gomoku;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

/** API 29+ reports thermal pressure without device-specific sensors or permissions. */
abstract class ThermalGuard {
    interface Callback { void changed(boolean hot); }
    abstract void close();

    static ThermalGuard observe(Context context, Callback listener) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                return new SystemThermal((PowerManager)context.getSystemService(Context.POWER_SERVICE),listener);
            } catch (RuntimeException ignored) { /* unavailable on some vendor images */ }
        }
        return new ThermalGuard() { void close() {} };
    }

    @android.annotation.TargetApi(29)
    private static final class SystemThermal extends ThermalGuard implements PowerManager.OnThermalStatusChangedListener {
        private final PowerManager power;
        private final Callback callback;
        private boolean closed;
        SystemThermal(PowerManager power, Callback callback) {
            this.power = power;
            this.callback = callback;
            power.addThermalStatusListener(this);
        }

        @Override public void onThermalStatusChanged(int value) {
            if (!closed) callback.changed(value >= PowerManager.THERMAL_STATUS_SEVERE);
        }

        @Override void close() {
            closed = true;
            try { power.removeThermalStatusListener(this); }
            catch (RuntimeException ignored) {}
        }
    }
}
