package com.example.retrolauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    static class App { String label, pkg, cls; }

    static final String[] TN = {"LCD", "DARK", "AMBER", "ICE", "PAPER", "TERMINAL", "BACKLIGHT"};
    static final int[] TB = {0xFFCDD3B8, 0xFF1C2118, 0xFF1A1000, 0xFFDCEBFA, 0xFFF2F2F2, 0xFF000000, 0xFF062A2E};
    static final int[] TF = {0xFF1C2118, 0xFFCDD3B8, 0xFFFFB000, 0xFF123A66, 0xFF111111, 0xFF33FF55, 0xFF7FFFE0};
    static final String[] WN = {"NONE", "CALENDAR", "NOTES", "CHECKLIST", "HABITS"};
    static final int MAX_ESS = 8;

    SharedPreferences sp;
    FrameLayout root;
    int BG, FG;
    boolean lightBg;
    List<App> all = new ArrayList<>();
    String screen = "home";
    TextView infoView;
    Handler handler = new Handler(Looper.getMainLooper());
    Map<String, Drawable> iconCache = new HashMap<>();
    int iconCacheFG = 0;
    Runnable tick = new Runnable() {
        @Override public void run() {
            if (screen.equals("home")) {
                updateInfo();
                fetchWeather();
                handler.postDelayed(this, 30000);
            }
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("p", 0);
        root = new FrameLayout(this);
        setContentView(root);
    }
    @Override protected void onResume() {
        super.onResume();
        if (screen.equals("home") || root.getChildCount() == 0) showHome();
    }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); showHome(); }
    @Override public void onBackPressed() { showHome(); }

    // ---------- helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    void setup() {
        int ti = themeIndex();
        BG = TB[ti];
        FG = TF[ti];
        lightBg = (Color.red(BG) * 299 + Color.green(BG) * 587 + Color.blue(BG) * 114) / 1000 > 128;
        if (iconCacheFG != FG) { iconCache.clear(); iconCacheFG = FG; }
        root.removeAllViews();
        root.setBackgroundColor(BG);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        int f = lightBg ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0;
        getWindow().getDecorView().setSystemUiVisibility(f);
        infoView = null;
        loadApps();
    }

    int themeIndex() {
        if (sp.getBoolean("sun", false)) return isNight() ? 1 : 0;
        int t = sp.getInt("theme", 0);
        return (t >= 0 && t < TN.length) ? t : 0;
    }

    TextView tv(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(FG);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(24), dp(24), dp(24), dp(24));
        return l;
    }

    View spacerFixed(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    TextView button(String s) {
        TextView t = tv("[ " + s + " ]", 16);
        t.setPadding(dp(8), dp(12), dp(8), dp(12));
        return t;
    }

    void loadApps() {
        all.clear();
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            App a = new App();
            a.label = r.loadLabel(pm).toString();
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            all.add(a);
        }
        Collections.sort(all, (x, y) -> x.label.compareToIgnoreCase(y.label));
    }

    App find(String pkg) {
        for (App a : all) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    Set<String> hidden() { return new HashSet<>(sp.getStringSet("hidden", new HashSet<String>())); }

    List<String> lines(String key) {
        List<String> l = new ArrayList<>();
        for (String s : sp.getString(key, "").split("\n")) if (!s.isEmpty()) l.add(s);
        return l;
    }
    void saveLines(String key, List<String> l) { sp.edit().putString(key, String.join("\n", l)).apply(); }
    List<String> ess() { return lines("ess"); }
    void saveEss(List<String> l) { saveLines("ess", l); }

    void launch(App a) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName(a.pkg, a.cls));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "Can't open", Toast.LENGTH_SHORT).show(); }
    }

    boolean has(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }
    void ensure(String perm) { if (!has(perm)) requestPermissions(new String[]{perm}, 1); }

    void confirm(String msg, Runnable r) {
        new AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton("Yes", (d, w) -> r.run())
            .setNegativeButton("No", null).show();
    }

    void editText(String title, String initial, boolean multi, Consumer<String> cb) {
        final EditText e = new EditText(this);
        e.setInputType(multi ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE) : InputType.TYPE_CLASS_TEXT);
        e.setText(initial);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
            .setPositiveButton("OK", (d, w) -> cb.accept(e.getText().toString().trim()))
            .setNegativeButton("Cancel", null).show();
    }

    String day(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, offset);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    // ---------- location, sun, weather, info ----------
    double[] getLoc() {
        if (has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            try {
                LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
                Location best = null;
                for (String p : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                }
                if (best != null) {
                    sp.edit().putFloat("lat", (float) best.getLatitude()).putFloat("lon", (float) best.getLongitude()).apply();
                }
            } catch (Exception e) { }
        }
        if (sp.contains("lat")) return new double[]{sp.getFloat("lat", 0), sp.getFloat("lon", 0)};
        return null;
    }

    double mod(double a, double m) { return ((a % m) + m) % m; }

    boolean isNight() {
        double[] loc = getLoc();
        if (loc == null) {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            return h >= 19 || h < 7;
        }
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        double nowMin = u.get(Calendar.HOUR_OF_DAY) * 60 + u.get(Calendar.MINUTE);
        int n = u.get(Calendar.DAY_OF_YEAR);
        double g = 2 * Math.PI / 365 * (n - 1);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g)
                - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g)
                - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g)
                - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double lat = Math.toRadians(loc[0]);
        double cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(lat) * Math.cos(decl)) - Math.tan(lat) * Math.tan(decl);
        if (cosH > 1) return true;
        if (cosH < -1) return false;
        double ha = Math.toDegrees(Math.acos(cosH));
        double rise = mod(720 - 4 * (loc[1] + ha) - eq, 1440);
        double set = mod(720 - 4 * (loc[1] - ha) - eq, 1440);
        boolean dayTime = rise < set ? (nowMin >= rise && nowMin < set) : (nowMin >= rise || nowMin < set);
        return !dayTime;
    }

    boolean vpnOn() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (Exception e) { }
        return false;
    }

    String wname(int c) {
        if (c == 0) return "CLEAR";
        if (c <= 2) return "PARTLY CLOUDY";
        if (c == 3) return "CLOUDY";
        if (c == 45 || c == 48) return "FOG";
        if (c <= 57) return "DRIZZLE";
        if (c <= 67) return "RAIN";
        if (c <= 77) return "SNOW";
        if (c <= 82) return "SHOWERS";
        if (c <= 86) return "SNOW SHOWERS";
        return "STORM";
    }

    void updateInfo() {
        if (infoView == null) return;
        StringBuilder s = new StringBuilder();
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean ch = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
            s.append("BAT ").append(lv * 100 / sc).append("%").append(ch ? "+" : "");
        }
        s.append("   VPN ").append(vpnOn() ? "ON" : "OFF");
        if (sp.getBoolean("weather", false) && sp.contains("wcode")) {
            float c = sp.getFloat("wtc", 0);
            boolean f = sp.getBoolean("f", false);
            s.append("\n").append(Math.round(f ? c * 9 / 5 + 32 : c)).append("\u00B0").append(f ? "F " : "C ")
             .append(wname(sp.getInt("wcode", 0)));
        }
        infoView.setText(s.toString());
    }

    void fetchWeather() {
        if (!sp.getBoolean("weather", false)) return;
        if (sp.contains("wcode") && System.currentTimeMillis() - sp.getLong("wt", 0) < 30 * 60 * 1000) return;
        final double[] loc = getLoc();
        if (loc == null) return;
        new Thread(() -> {
            try {
                URL u = new URL("https://api.open-meteo.com/v1/forecast?latitude=" + loc[0] + "&longitude=" + loc[1]
                        + "&current=temperature_2m,weather_code");
                HttpURLConnection h = (HttpURLConnection) u.openConnection();
                h.setConnectTimeout(8000);
                h.setReadTimeout(8000);
                BufferedReader br = new BufferedReader(new InputStreamReader(h.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String ln;
                while ((ln = br.readLine()) != null) sb.append(ln);
                br.close();
                JSONObject cur = new JSONObject(sb.toString()).getJSONObject("current");
                sp.edit().putFloat("wtc", (float) cur.getDouble("temperature_2m"))
                        .putInt("wcode", cur.getInt("weather_code"))
                        .putLong("wt", System.currentTimeMillis()).apply();
                runOnUiThread(() -> updateInfo());
            } catch (Exception e) { }
        }).start();
    }

    // ---------- pixel icons ----------
    Drawable pixelIcon(App a) {
        Drawable cached = iconCache.get(a.pkg);
        if (cached != null) return cached;
        try {
            Drawable d = getPackageManager().getActivityIcon(new ComponentName(a.pkg, a.cls));
            int n = 20;
            Bitmap src = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(src);
            d.setBounds(0, 0, n, n);
            d.draw(cv);
            Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            for (int x = 0; x < n; x++) {
                for (int y = 0; y < n; y++) {
                    int p = src.getPixel(x, y);
                    if (Color.alpha(p) < 100) continue;
                    int lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000;
                    if (lum < 100) out.setPixel(x, y, FG);
                    else if (lum < 190) out.setPixel(x, y, (FG & 0x00FFFFFF) | 0x88000000);
                }
            }
            BitmapDrawable bd = new BitmapDrawable(getResources(), out);
            bd.setFilterBitmap(false);
            iconCache.put(a.pkg, bd);
            return bd;
        } catch (Exception e) {
            return null;
        }
    }

    LinearLayout appRow(App a, String text, int size) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(6), 0, dp(6));
        if (sp.getBoolean("pix", true)) {
            Drawable d = pixelIcon(a);
            if (d != null) {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(d);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
                r.addView(iv);
            }
        }
        TextView t = tv(text, size);
        t.setPadding(dp(12), 0, 0, 0);
        r.addView(t);
        return r;
    }

    // ---------- widgets ----------
    LinearLayout head(LinearLayout box, String title, View.OnClickListener add) {
        LinearLayout h = new LinearLayout(this);
        TextView t = tv(title, 13);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        h.addView(t);
        if (add != null) {
            TextView p = tv("[+]", 16);
            p.setOnClickListener(add);
            h.addView(p);
        }
        box.addView(h);
        return h;
    }

    View widget(int type) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setStroke(dp(2), FG);
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);

        if (type == 1) {
            head(b, "TODAY", null);
            if (!has(Manifest.permission.READ_CALENDAR)) {
                TextView t = tv("[ ALLOW CALENDAR ]", 14);
                t.setPadding(0, dp(6), 0, dp(6));
                t.setOnClickListener(v -> ensure(Manifest.permission.READ_CALENDAR));
                b.addView(t);
            } else {
                calendarRows(b);
            }
        } else if (type == 2) {
            head(b, "NOTES", null);
            String note = sp.getString("note", "");
            TextView t = tv(note.isEmpty() ? "(tap to write)" : note, 15);
            t.setPadding(0, dp(6), 0, dp(6));
            t.setOnClickListener(v -> editText("Notes", sp.getString("note", ""), true, txt -> {
                sp.edit().putString("note", txt).apply();
                showHome();
            }));
            b.addView(t);
        } else if (type == 3) {
            final List<String> items = lines("chk");
            head(b, "CHECKLIST", v -> editText("New item", "", false, txt -> {
                if (!txt.isEmpty()) {
                    items.add("0|" + txt);
                    saveLines("chk", items);
                    showHome();
                }
            }));
            if (items.isEmpty()) b.addView(tv("(empty)", 14));
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                final String it = items.get(i);
                final boolean done = it.startsWith("1|");
                final String text = it.length() > 2 ? it.substring(2) : "";
                TextView t = tv((done ? "[x] " : "[ ] ") + text, 15);
                t.setPadding(0, dp(5), 0, dp(5));
                t.setOnClickListener(v -> {
                    items.set(idx, (done ? "0|" : "1|") + text);
                    saveLines("chk", items);
                    showHome();
                });
                t.setOnLongClickListener(v -> {
                    confirm("Delete this item?", () -> {
                        items.remove(idx);
                        saveLines("chk", items);
                        showHome();
                    });
                    return true;
                });
                b.addView(t);
            }
        } else if (type == 4) {
            final List<String> hs = lines("hab");
            head(b, "HABITS", v -> {
                if (hs.size() >= 8) {
                    Toast.makeText(this, "Max 8 habits", Toast.LENGTH_SHORT).show();
                } else {
                    editText("New habit", "", false, txt -> {
                        if (!txt.isEmpty() && !hs.contains(txt)) {
                            hs.add(txt);
                            saveLines("hab", hs);
                            showHome();
                        }
                    });
                }
            });
            if (hs.isEmpty()) b.addView(tv("(empty)", 14));
            final String today = day(0);
            for (final String h : hs) {
                Set<String> done = new HashSet<>(sp.getStringSet("hd:" + h, new HashSet<String>()));
                StringBuilder dots = new StringBuilder();
                for (int i = 6; i >= 0; i--) dots.append(done.contains(day(-i)) ? "#" : ".");
                TextView t = tv((done.contains(today) ? "[x] " : "[ ] ") + h + "\n    " + dots, 14);
                t.setPadding(0, dp(5), 0, dp(5));
                t.setOnClickListener(v -> {
                    Set<String> dn = new HashSet<>(sp.getStringSet("hd:" + h, new HashSet<String>()));
                    if (!dn.add(today)) dn.remove(today);
                    sp.edit().putStringSet("hd:" + h, dn).apply();
                    showHome();
                });
                t.setOnLongClickListener(v -> {
                    confirm("Delete habit \"" + h + "\"?", () -> {
                        hs.remove(h);
                        saveLines("hab", hs);
                        sp.edit().remove("hd:" + h).apply();
                        showHome();
                    });
                    return true;
                });
                b.addView(t);
            }
        }
        return b;
    }

    void calendarRows(LinearLayout b) {
        try {
            long now = System.currentTimeMillis();
            Calendar end = Calendar.getInstance();
            end.set(Calendar.HOUR_OF_DAY, 23);
            end.set(Calendar.MINUTE, 59);
            end.set(Calendar.SECOND, 59);
            Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(ub, now);
            ContentUris.appendId(ub, end.getTimeInMillis());
            Cursor cur = getContentResolver().query(ub.build(),
                new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY},
                null, null, CalendarContract.Instances.BEGIN + " ASC");
            int n = 0;
            SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.US);
            if (cur != null) {
                while (cur.moveToNext() && n < 5) {
                    String title = cur.getString(0);
                    long begin = cur.getLong(1);
                    boolean allDay = cur.getInt(2) == 1;
                    TextView t = tv((allDay ? "ALL DAY" : f.format(new Date(begin))) + "  " + title, 14);
                    t.setPadding(0, dp(3), 0, dp(3));
                    b.addView(t);
                    n++;
                }
                cur.close();
            }
            if (n == 0) b.addView(tv("nothing left today", 14));
        } catch (Exception ex) {
            b.addView(tv("calendar unavailable", 14));
        }
    }

    // ---------- screens ----------
    void showHome() {
        screen = "home";
        setup();
        LinearLayout c = col();
        TextClock clk = new TextClock(this);
        clk.setFormat24Hour("HH:mm");
        clk.setFormat12Hour("hh:mm");
        clk.setTextSize(60);
        clk.setTextColor(FG);
        clk.setTypeface(Typeface.MONOSPACE);
        TextClock d = new TextClock(this);
        d.setFormat24Hour("EEE d MMM");
        d.setFormat12Hour("EEE d MMM");
        d.setTextSize(18);
        d.setTextColor(FG);
        d.setTypeface(Typeface.MONOSPACE);
        c.addView(clk);
        c.addView(d);
        infoView = tv("", 13);
        infoView.setPadding(0, dp(6), 0, 0);
        c.addView(infoView);
        updateInfo();

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(10), 0, 0);
        for (int k = 1; k <= 2; k++) {
            int w = sp.getInt("w" + k, 0);
            if (w > 0) list.addView(widget(w));
        }
        list.addView(spacerFixed(8));
        for (String pkg : ess()) {
            final App a = find(pkg);
            if (a == null) continue;
            LinearLayout row = appRow(a, a.label, 22);
            row.setOnClickListener(v -> launch(a));
            row.setOnLongClickListener(v -> { options(a); return true; });
            list.addView(row);
        }
        sv.addView(list);
        c.addView(sv);

        LinearLayout row = new LinearLayout(this);
        TextView apps = button("APPS");
        TextView set = button("SETTINGS");
        apps.setOnClickListener(v -> showApps());
        set.setOnClickListener(v -> showSettings());
        row.addView(apps);
        row.addView(set);
        c.addView(row);
        root.addView(c);

        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 30000);
        fetchWeather();
    }

    void showApps() {
        screen = "apps";
        setup();
        LinearLayout c = col();
        c.addView(tv("ALL APPS", 20));
        c.addView(tv("tap = open, hold = options", 12));
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        Set<String> hidden = hidden();
        List<String> ess = ess();
        for (final App a : all) {
            if (hidden.contains(a.pkg)) continue;
            LinearLayout row = appRow(a, (ess.contains(a.pkg) ? "* " : "") + a.label, 18);
            row.setOnClickListener(v -> tapApp(a));
            row.setOnLongClickListener(v -> { options(a); return true; });
            list.addView(row);
        }
        sv.addView(list);
        c.addView(sv);
        TextView back = button("< BACK");
        back.setOnClickListener(v -> showHome());
        c.addView(back);
        root.addView(c);
    }

    void tapApp(App a) {
        if (ess().contains(a.pkg) || !sp.getBoolean("pause", true)) { launch(a); return; }
        showKeypad(a);
    }

    void options(final App a) {
        final List<String> ess = ess();
        final boolean on = ess.contains(a.pkg);
        String[] items = { on ? "Remove from home" : "Add to home", "Hide app" };
        new AlertDialog.Builder(this).setTitle(a.label).setItems(items, (dlg, w) -> {
            if (w == 0) {
                if (on) ess.remove(a.pkg);
                else if (ess.size() >= MAX_ESS) { Toast.makeText(this, "Home is full (" + MAX_ESS + ")", Toast.LENGTH_SHORT).show(); return; }
                else ess.add(a.pkg);
                saveEss(ess);
            } else {
                Set<String> h = hidden(); h.add(a.pkg);
                sp.edit().putStringSet("hidden", h).apply();
                ess.remove(a.pkg); saveEss(ess);
            }
            if (screen.equals("home")) showHome(); else showApps();
        }).show();
    }

    void showKeypad(final App a) {
        screen = "keypad";
        setup();
        final int len = sp.getInt("len", 4);
        StringBuilder cb = new StringBuilder();
        Random r = new Random();
        for (int i = 0; i < len; i++) cb.append(r.nextInt(10));
        final String code = cb.toString();
        final StringBuilder entry = new StringBuilder();

        LinearLayout c = col();
        c.addView(tv(a.label, 20));
        c.addView(tv("type this code to open:", 14));
        TextView cv = tv(code, 40);
        cv.setPadding(0, dp(8), 0, dp(8));
        c.addView(cv);
        final TextView ev = tv("_", 32);
        c.addView(ev);
        View sp1 = new View(this);
        sp1.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        c.addView(sp1);

        String[][] rows = { {"1","2","3"}, {"4","5","6"}, {"7","8","9"}, {"C","0","X"} };
        for (String[] rw : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(68)));
            for (final String k : rw) {
                TextView b = tv(k, 24);
                b.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setStroke(dp(2), FG);
                b.setBackground(g);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                b.setLayoutParams(lp);
                b.setOnClickListener(v -> {
                    if (k.equals("X")) { showApps(); return; }
                    if (k.equals("C")) entry.setLength(0);
                    else entry.append(k);
                    if (entry.length() == len) {
                        if (entry.toString().equals(code)) { launch(a); showHome(); return; }
                        entry.setLength(0);
                    }
                    ev.setText(entry.length() == 0 ? "_" : entry.toString());
                });
                row.addView(b);
            }
            c.addView(row);
        }
        root.addView(c);
    }

    void addOpt(LinearLayout l, String s, Runnable r) {
        TextView t = button(s);
        t.setOnClickListener(v -> r.run());
        l.addView(t);
    }

    void showSettings() {
        screen = "settings";
        setup();
        LinearLayout c = col();
        c.addView(tv("SETTINGS", 20));
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(8), 0, 0);

        final boolean pause = sp.getBoolean("pause", true);
        final int len = sp.getInt("len", 4);
        final int theme = sp.getInt("theme", 0);
        final boolean sun = sp.getBoolean("sun", false);
        final boolean pix = sp.getBoolean("pix", true);
        final boolean weather = sp.getBoolean("weather", false);
        final boolean fahr = sp.getBoolean("f", false);

        addOpt(l, "PAUSE CODE: " + (pause ? "ON" : "OFF"), () -> { sp.edit().putBoolean("pause", !pause).apply(); showSettings(); });
        addOpt(l, "CODE LENGTH: " + len, () -> { sp.edit().putInt("len", len == 4 ? 6 : len == 6 ? 8 : 4).apply(); showSettings(); });
        addOpt(l, "THEME: " + TN[(theme >= 0 && theme < TN.length) ? theme : 0], () -> { sp.edit().putInt("theme", (theme + 1) % TN.length).apply(); showSettings(); });
        addOpt(l, "FOLLOW SUN: " + (sun ? "ON" : "OFF"), () -> {
            sp.edit().putBoolean("sun", !sun).apply();
            if (!sun) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
            showSettings();
        });
        addOpt(l, "PIXEL ICONS: " + (pix ? "ON" : "OFF"), () -> { sp.edit().putBoolean("pix", !pix).apply(); showSettings(); });
        for (int k = 1; k <= 2; k++) {
            final int kk = k;
            final int w = sp.getInt("w" + k, 0);
            addOpt(l, "WIDGET " + k + ": " + WN[w], () -> {
                int nw = (w + 1) % WN.length;
                sp.edit().putInt("w" + kk, nw).apply();
                if (nw == 1) ensure(Manifest.permission.READ_CALENDAR);
                showSettings();
            });
        }
        addOpt(l, "WEATHER: " + (weather ? "ON" : "OFF"), () -> {
            sp.edit().putBoolean("weather", !weather).apply();
            if (!weather) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
            showSettings();
        });
        addOpt(l, "UNITS: " + (fahr ? "F" : "C"), () -> { sp.edit().putBoolean("f", !fahr).apply(); showSettings(); });
        addOpt(l, "HIDDEN APPS (" + hidden().size() + ")", () -> showHidden());
        addOpt(l, "CHANGE HOME APP", () -> {
            try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        TextView note = tv("weather sends your approximate location to open-meteo.com", 11);
        note.setPadding(dp(8), dp(10), 0, dp(10));
        l.addView(note);

        sv.addView(l);
        c.addView(sv);
        TextView back = button("< BACK");
        back.setOnClickListener(v -> showHome());
        c.addView(back);
        root.addView(c);
    }

    void showHidden() {
        final List<App> hs = new ArrayList<>();
        Set<String> h = hidden();
        for (App a : all) if (h.contains(a.pkg)) hs.add(a);
        if (hs.isEmpty()) { Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show(); return; }
        String[] names = new String[hs.size()];
        for (int i = 0; i < names.length; i++) names[i] = hs.get(i).label;
        new AlertDialog.Builder(this).setTitle("Tap to unhide").setItems(names, (dlg, w) -> {
            Set<String> hh = hidden(); hh.remove(hs.get(w).pkg);
            sp.edit().putStringSet("hidden", hh).apply();
            showSettings();
        }).show();
    }
                    }
