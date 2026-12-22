package com.phonesummary;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int BG = Color.parseColor("#121212");
    private static final int CARD = Color.parseColor("#1E1E1E");
    private static final int TEXT = Color.parseColor("#EEEEEE");
    private static final int MUTED = Color.parseColor("#9A9A9A");
    private static final int OK = Color.parseColor("#4CAF50");
    private static final int WARN = Color.parseColor("#FFB300");
    private static final int BAD = Color.parseColor("#EF5350");
    private static final int ACCENT = Color.parseColor("#42A5F5");

    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(16), dp(16), dp(8));

        TextView title = text("Phone Summary", 22, TEXT, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, tp);

        Button refresh = new Button(this);
        refresh.setText("Refresh");
        refresh.setAllCaps(false);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                build();
            }
        });
        header.addView(refresh);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(4), dp(12), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null) build();
    }

    // ---------------------------------------------------------------- build

    private void build() {
        content.removeAllViews();
        List<String> warnings = new ArrayList<String>();

        // ---- Battery
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = 0, scale = 100, status = 0, plugged = 0, health = 0, temp = 0, volt = 0;
        String tech = "?";
        int cycles = -1;
        if (b != null) {
            level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
            scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            status = b.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
            plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            health = b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
            temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            volt = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            String t = b.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
            if (t != null) tech = t;
            if (Build.VERSION.SDK_INT >= 34) {
                cycles = b.getIntExtra("android.os.extra.CYCLE_COUNT", -1);
            }
        }
        int pct = scale > 0 ? level * 100 / scale : level;
        double tempC = temp / 10.0;
        if (health != BatteryManager.BATTERY_HEALTH_GOOD && health != 0) {
            warnings.add("Battery health reported as " + healthName(health));
        }
        if (tempC >= 40) warnings.add("Battery is warm (" + fmt1(tempC) + " °C)");

        // ---- Memory
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        int ramUsedPct = (int) (100 - (mi.availMem * 100 / mi.totalMem));
        if (mi.availMem * 100 / mi.totalMem < 12) warnings.add("Low free memory (" + gb(mi.availMem) + " available)");

        // ---- Storage
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        long total = fs.getTotalBytes();
        long free = fs.getAvailableBytes();
        int storUsedPct = (int) (100 - (free * 100 / total));
        if (storUsedPct > 85) warnings.add("Storage is " + storUsedPct + "% full");

        // ---- Security
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        boolean locked = km.isDeviceSecure();
        if (!locked) warnings.add("No screen lock (PIN, pattern or fingerprint) is set");
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        int enc = dpm.getStorageEncryptionStatus();
        boolean encrypted = enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE
                || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER
                || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY;
        if (!encrypted) warnings.add("Storage is not encrypted");
        boolean adb = Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
        if (adb) warnings.add("USB debugging is on (turn it off when not needed)");
        String patch = Build.VERSION.SECURITY_PATCH;
        long patchAgeDays = patchAge(patch);
        if (patchAgeDays > 180) warnings.add("Security patch is " + patchAgeDays + " days old");

        long upMs = SystemClock.elapsedRealtime();
        long upDays = upMs / 86400000L;
        if (upDays >= 14) warnings.add("Not restarted for " + upDays + " days");

        // ---- Apps
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        int sys = 0;
        List<String> userApps = new ArrayList<String>();
        for (ApplicationInfo ai : apps) {
            boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            if (isSys) {
                sys++;
            } else if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                // Only count apps that have a launcher icon (hides background Google components)
                if (!ai.packageName.equals(getPackageName())
                        && pm.getLaunchIntentForPackage(ai.packageName) != null) {
                    userApps.add(String.valueOf(ai.loadLabel(pm)));
                }
            }
        }
        Collections.sort(userApps, String.CASE_INSENSITIVE_ORDER);

        // ---- Display
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float hz = getWindowManager().getDefaultDisplay().getRefreshRate();

        // ---- Network
        String net = "Offline";
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network active = cm.getActiveNetwork();
        if (active != null) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(active);
            if (nc != null) {
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) net = "Wi-Fi";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) net = "Mobile data";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) net = "Ethernet";
                else net = "Connected";
            }
        }

        // ================================================= render
        // Overview card
        LinearLayout ov = card();
        TextView verdict = text(warnings.isEmpty() ? "All good" : warnings.size() + (warnings.size() == 1 ? " thing needs attention" : " things need attention"),
                20, warnings.isEmpty() ? OK : WARN, true);
        ov.addView(verdict);
        ov.addView(text(Build.MANUFACTURER.toUpperCase(Locale.US) + " " + Build.MODEL + "  •  Android " + Build.VERSION.RELEASE, 14, MUTED, false));
        for (String w : warnings) {
            TextView tv = text("⚠  " + w, 14, TEXT, false);
            tv.setPadding(0, dp(6), 0, 0);
            ov.addView(tv);
        }
        content.addView(ov);

        // Battery card
        LinearLayout bc = card();
        bc.addView(title("Battery"));
        bc.addView(bar(pct, pct < 20 ? BAD : OK));
        bc.addView(row("Level", pct + "%  (" + statusName(status) + (plugged != 0 ? ", " + plugName(plugged) : "") + ")"));
        bc.addView(row("Health", healthName(health)));
        bc.addView(row("Temperature", fmt1(tempC) + " °C", tempC >= 40 ? WARN : TEXT));
        bc.addView(row("Voltage", (volt / 1000.0) + " V"));
        bc.addView(row("Technology", tech));
        if (cycles >= 0) bc.addView(row("Charge cycles", String.valueOf(cycles)));
        content.addView(bc);

        // Memory & storage
        LinearLayout ms = card();
        ms.addView(title("Memory"));
        ms.addView(bar(ramUsedPct, ramUsedPct > 90 ? WARN : ACCENT));
        ms.addView(row("RAM available", gb(mi.availMem) + " of " + gb(mi.totalMem)));
        ms.addView(title("Storage"));
        ms.addView(bar(storUsedPct, storUsedPct > 85 ? WARN : ACCENT));
        ms.addView(row("Free", gb(free) + " of " + gb(total)));
        content.addView(ms);

        // Security
        LinearLayout sc = card();
        sc.addView(title("Security"));
        sc.addView(row("Screen lock", locked ? "Set" : "Not set", locked ? OK : BAD));
        sc.addView(row("Encryption", encrypted ? "On" : "Off", encrypted ? OK : BAD));
        sc.addView(row("USB debugging", adb ? "On" : "Off", adb ? WARN : OK));
        sc.addView(row("Security patch", patch + (patchAgeDays >= 0 ? "  (" + patchAgeDays + " days old)" : ""),
                patchAgeDays > 180 ? WARN : OK));
        content.addView(sc);

        // Apps
        LinearLayout ac = card();
        ac.addView(title("Apps"));
        ac.addView(row("Installed by you", String.valueOf(userApps.size())));
        ac.addView(row("System apps", String.valueOf(sys)));
        if (!userApps.isEmpty()) {
            TextView list = text(join(userApps), 13, MUTED, false);
            list.setPadding(0, dp(6), 0, 0);
            ac.addView(list);
        }
        content.addView(ac);

        // Device
        LinearLayout dc = card();
        dc.addView(title("Device"));
        dc.addView(row("Model", Build.MANUFACTURER + " " + Build.MODEL));
        dc.addView(row("Android", Build.VERSION.RELEASE + "  (API " + Build.VERSION.SDK_INT + ")"));
        dc.addView(row("Build", Build.DISPLAY));
        dc.addView(row("Processor", Build.HARDWARE + ", " + Runtime.getRuntime().availableProcessors() + " cores, " + Build.SUPPORTED_ABIS[0]));
        dc.addView(row("Display", dm.widthPixels + " x " + dm.heightPixels + ", " + dm.densityDpi + " dpi, " + Math.round(hz) + " Hz"));
        dc.addView(row("Network", net));
        dc.addView(row("Uptime", uptime(upMs)));
        content.addView(dc);

        String stamp = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date());
        TextView foot = text("Updated " + stamp, 12, MUTED, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(8), 0, 0);
        content.addView(foot);
    }

    // ---------------------------------------------------------------- helpers

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView title(String s) {
        TextView tv = text(s, 16, ACCENT, true);
        tv.setPadding(0, dp(8), 0, dp(6));
        return tv;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(12), dp(16), dp(14));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(CARD);
        gd.setCornerRadius(dp(14));
        c.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private View row(String label, String value) {
        return row(label, value, TEXT);
    }

    private View row(String label, String value, int valueColor) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(5), 0, dp(5));
        TextView l = text(label, 14, MUTED, false);
        r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.4f));
        TextView v = text(value, 14, valueColor, false);
        v.setGravity(Gravity.END);
        r.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.6f));
        return r;
    }

    private View bar(int pct, int color) {
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(Math.max(0, Math.min(100, pct)));
        pb.setProgressTintList(ColorStateList.valueOf(color));
        pb.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#333333")));
        pb.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        return pb;
    }

    private static String fmt1(double d) {
        return String.format(Locale.US, "%.1f", d);
    }

    private static String gb(long bytes) {
        return String.format(Locale.US, "%.1f GB", bytes / 1073741824.0);
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(l.get(i));
        }
        return sb.toString();
    }

    private static long patchAge(String patch) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch);
            return (System.currentTimeMillis() - d.getTime()) / 86400000L;
        } catch (Exception e) {
            return -1;
        }
    }

    private static String uptime(long ms) {
        long m = ms / 60000;
        long d = m / 1440;
        long h = (m % 1440) / 60;
        long mm = m % 60;
        if (d > 0) return d + "d " + h + "h " + mm + "m";
        return h + "h " + mm + "m";
    }

    private static String healthName(int h) {
        switch (h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return "Good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "Overheating";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Over voltage";
            case BatteryManager.BATTERY_HEALTH_COLD: return "Cold";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE: return "Failure";
            default: return "Unknown";
        }
    }

    private static String statusName(int s) {
        switch (s) {
            case BatteryManager.BATTERY_STATUS_CHARGING: return "charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING: return "discharging";
            case BatteryManager.BATTERY_STATUS_FULL: return "full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: return "not charging";
            default: return "unknown";
        }
    }

    private static String plugName(int p) {
        switch (p) {
            case BatteryManager.BATTERY_PLUGGED_AC: return "AC";
            case BatteryManager.BATTERY_PLUGGED_USB: return "USB";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS: return "wireless";
            default: return "plugged";
        }
    }
}
