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
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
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
    static class Ev { long id, begin, end; String title; boolean allDay; }

    static final String[] TN = {"LCD", "DARK", "AMBER", "ICE", "PAPER", "TERMINAL", "BACKLIGHT"};
    static final int[] TB = {0xFFABB890, 0xFF1C2118, 0xFF1A1000, 0xFFDCEBFA, 0xFFF2F2F2, 0xFF000000, 0xFF062A2E};
    static final int[] TF = {0xFF1E2418, 0xFFABB890, 0xFFFFB000, 0xFF123A66, 0xFF111111, 0xFF33FF55, 0xFF7FFFE0};
    static final String[] WN = {"NONE", "CALENDAR", "NOTES", "CHECKLIST", "HABITS"};
    static final int MAX_ESS = 20;

    SharedPreferences sp;
    FrameLayout root;
    int BG, FG;
    float scale = 1f;
    boolean lightBg;
    List<App> all = new ArrayList<>();
    String screen = "home", page = "";
    TextView timeView, batView, vpnView, tempView;
    LinearLayout batDots;
    Handler handler = new Handler(Looper.getMainLooper());
    Map<String, Drawable> iconCache = new HashMap<>();
    int iconCacheFG = 0;
    Runnable tick = new Runnable() {
        @Override public void run() {
            if (screen.equals("home")) {
                updateInfo();
                fetchWeather();
                handler.postDelayed(this, 10000);
            }
        }
    };

    class Dash extends View {
        boolean vert;
        Paint p = new Paint();
        Dash(Context c, boolean v) {
            super(c);
            vert = v;
            p.setColor(FG);
            p.setStrokeWidth(dp(1));
            p.setPathEffect(new DashPathEffect(new float[]{dp(2), dp(3)}, 0));
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
        @Override protected void onDraw(Canvas c) {
            if (vert) c.drawLine(getWidth() / 2f, 0, getWidth() / 2f, getHeight(), p);
            else c.drawLine(0, getHeight() / 2f, getWidth(), getHeight() / 2f, p);
        }
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("p", 0);
        root = new FrameLayout(this);
        setContentView(root);
    }
    @Override protected void onResume() {
        super.onResume();
        if (root.getChildCount() == 0 || screen.equals("home")) showHome();
        else if (screen.equals("settings")) showSettings(page);
    }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); showHome(); }
    @Override public void onBackPressed() {
        if (screen.equals("settings") && !page.isEmpty()) {
            showSettings(page.equals("order") ? "apps" : "");
        } else showHome();
    }

    // ---------- helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    void setup() {
        int ti = themeIndex();
        BG = TB[ti];
        FG = TF[ti];
        scale = new float[]{0.9f, 1f, 1.15f}[Math.max(0, Math.min(2, sp.getInt("tsize", 1)))];
        lightBg = (Color.red(BG) * 299 + Color.green(BG) * 587 + Color.blue(BG) * 114) / 1000 > 128;
        if (iconCacheFG != FG) { iconCache.clear(); iconCacheFG = FG; }
        root.removeAllViews();
        root.setBackgroundColor(BG);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(lightBg
            ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0);
        timeView = null; batView = null; vpnView = null; tempView = null; batDots = null;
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
        t.setTextSize(size * scale);
        t.setTextColor(FG);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    TextView cap(String s) {
        TextView t = tv(s, 11);
        t.setLetterSpacing(0.15f);
        return t;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(20), dp(20), dp(16));
        return l;
    }

    View gap(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    View line(int h) {
        View v = new View(this);
        v.setBackgroundColor(FG);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(h)));
        return v;
    }

    View dashH() {
        View v = new Dash(this, false);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(5)));
        return v;
    }

    LinearLayout bordered() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setStroke(dp(2), FG);
        b.setBackground(g);
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        return b;
    }

    TextView button(String s) {
        TextView t = tv("[ " + s + " ]", 15);
        t.setPadding(dp(4), dp(12), dp(12), dp(12));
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
        try { startActivity(i); } catch (Exception e) { toast("Can't open"); }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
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

    void choose(String title, String[] opts, int cur, Consumer<Integer> cb) {
        new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(opts, cur, (d, w) -> { d.dismiss(); cb.accept(w); })
            .setNegativeButton("Cancel", null).show();
    }

    String dayKey(long ms, boolean utc) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        if (utc) f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }
    String day(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, offset);
        return dayKey(c.getTimeInMillis(), false);
    }

    boolean use24() {
        int c = sp.getInt("clock", 0);
        if (c == 1) return false;
        if (c == 2) return true;
        return android.text.format.DateFormat.is24HourFormat(this);
    }
    String fmtTime(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        if (use24()) return String.format(Locale.US, "%02d:%02d", h, m);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return String.format(Locale.US, "%d:%02d%s", h12, m, h < 12 ? "a" : "p");
    }
    String city() {
        String id = TimeZone.getDefault().getID();
        int i = id.lastIndexOf('/');
        return (i >= 0 ? id.substring(i + 1) : id).replace('_', ' ').toUpperCase(Locale.US);
    }

    // ---------- pixel drawing ----------
    Drawable fromBits(String bits, int w, int h, int color) {
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (bits.charAt(y * w + x) == '#') bm.setPixel(x, y, color);
        BitmapDrawable bd = new BitmapDrawable(getResources(), bm);
        bd.setFilterBitmap(false);
        return bd;
    }

    Drawable shape(String kind) {
        String key = "s:" + kind;
        Drawable c = iconCache.get(key);
        if (c != null) return c;
        int n = 11;
        char[] px = new char[n * n];
        Arrays.fill(px, '.');
        if (kind.startsWith("check")) {
            for (int i = 0; i < n; i++) { px[i] = '#'; px[(n - 1) * n + i] = '#'; px[i * n] = '#'; px[i * n + n - 1] = '#'; }
            if (kind.equals("check1")) {
                int[][] pts = {{2,5},{3,6},{4,7},{5,6},{6,5},{7,4},{8,3},{2,6},{3,7},{4,8},{5,7},{6,6},{7,5},{8,4}};
                for (int[] p : pts) px[p[1] * n + p[0]] = '#';
            }
        } else {
            for (int y = 1; y <= 9; y++) {
                for (int x = 0; x < n; x++) {
                    boolean on = false;
                    if (kind.equals("pause")) on = (x >= 2 && x <= 3) || (x >= 7 && x <= 8);
                    else if (kind.equals("prev")) on = x <= 1 || (x >= 3 + Math.abs(y - 5) && x <= 9);
                    else if (kind.equals("next")) { int xx = 10 - x; on = xx <= 1 || (xx >= 3 + Math.abs(y - 5) && xx <= 9); }
                    if (on) px[y * n + x] = '#';
                }
            }
        }
        Drawable d = fromBits(new String(px), n, n, FG);
        iconCache.put(key, d);
        return d;
    }

    String glyphFor(App a) {
        String s = (a.label + " " + a.pkg).toLowerCase(Locale.US);
        String[][] m = {{"calendar","calendar"},{"calculator","calc"},{"calc","calc"},{"camera","camera"},{"clock","clock"},
            {"alarm","clock"},{"timer","clock"},{"phone","phone"},{"dialer","phone"},{"contact","contacts"},{"people","contacts"},
            {"mail","mail"},{"outlook","mail"},{"message","message"},{"sms","message"},{"whatsapp","message"},{"signal","message"},
            {"telegram","message"},{"chat","message"},{"maps","maps"},{"navigat","maps"},{"waze","maps"},{"setting","settings"},
            {"photo","photos"},{"gallery","photos"},{"chrome","browser"},{"browser","browser"},{"brave","browser"},{"firefox","browser"},
            {"music","music"},{"spotify","music"},{"podcast","music"},{"wallet","wallet"},{"bank","wallet"},{"weather","weather"},
            {"video","video"},{"youtube","video"},{"netflix","video"},{"note","notes"},{"keep","notes"},{"docs","notes"},
            {"file","folder"},{"download","folder"}};
        for (String[] k : m) if (s.contains(k[0])) return k[1];
        return null;
    }

    Drawable appPixels(App a) {
        try {
            Drawable d = getPackageManager().getActivityIcon(new ComponentName(a.pkg, a.cls));
            int n = 24;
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
            return bd;
        } catch (Exception e) {
            return null;
        }
    }

    Drawable iconFor(App a) {
        int mode = sp.getInt("icons", 0);
        if (mode == 2) return null;
        Drawable c = iconCache.get("a:" + a.pkg + mode);
        if (c != null) return c;
        Drawable d = null;
        if (mode == 0) {
            String g = glyphFor(a);
            if (g == null) g = null;
            if (g != null) {
                for (int i = 0; i < Glyphs.GN.length; i++) if (Glyphs.GN[i].equals(g)) d = fromBits(Glyphs.GD[i], 16, 16, FG);
            }
        }
        if (d == null) d = appPixels(a);
        if (d != null) iconCache.put("a:" + a.pkg + mode, d);
        return d;
    }

    ImageView img(Drawable d, int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(d);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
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
                if (best != null)
                    sp.edit().putFloat("lat", (float) best.getLatitude()).putFloat("lon", (float) best.getLongitude()).apply();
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

    String tempText() {
        if (!sp.getBoolean("weather", false) || !sp.contains("wcode")) return "";
        float c = sp.getFloat("wtc", 0);
        int u = sp.getInt("units", 0);
        int f = Math.round(c * 9 / 5 + 32), cc = Math.round(c);
        if (u == 1) return cc + "\u00B0C";
        if (u == 2) return f + "\u00B0F";
        return f + "\u00B0F / " + cc + "\u00B0C";
    }

    void fillDots(LinearLayout row, int on, int total) {
        row.removeAllViews();
        for (int i = 0; i < total; i++) {
            View v = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
            lp.setMargins(dp(1), 0, dp(1), 0);
            v.setLayoutParams(lp);
            if (i < on) v.setBackgroundColor(FG);
            else {
                GradientDrawable g = new GradientDrawable();
                g.setStroke(dp(1), FG);
                v.setBackground(g);
            }
            row.addView(v);
        }
    }

    void updateInfo() {
        if (timeView != null) timeView.setText(fmtTime(System.currentTimeMillis()));
        if (tempView != null) tempView.setText(tempText());
        if (vpnView != null) vpnView.setText(vpnOn() ? "ON" : "OFF");
        if (batView != null) {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean ch = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                int pct = lv * 100 / Math.max(1, sc);
                batView.setText(pct + "%" + (ch ? "+" : ""));
                if (batDots != null) fillDots(batDots, (pct + 19) / 20, 5);
            }
        }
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

    void media(int key) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            long t = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0));
        } catch (Exception e) { }
    }

    // ---------- calendar ----------
    List<Ev> events() {
        List<Ev> out = new ArrayList<>();
        try {
            Calendar s = Calendar.getInstance();
            if (sp.getBoolean("cpast", false)) {
                s.set(Calendar.HOUR_OF_DAY, 0); s.set(Calendar.MINUTE, 0); s.set(Calendar.SECOND, 0); s.set(Calendar.MILLISECOND, 0);
            }
            Calendar e = Calendar.getInstance();
            e.add(Calendar.DAY_OF_YEAR, new int[]{0, 1, 6}[Math.max(0, Math.min(2, sp.getInt("crange", 0)))]);
            e.set(Calendar.HOUR_OF_DAY, 23); e.set(Calendar.MINUTE, 59); e.set(Calendar.SECOND, 59);
            Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(ub, s.getTimeInMillis());
            ContentUris.appendId(ub, e.getTimeInMillis());
            String sel = CalendarContract.Instances.VISIBLE + "=1";
            Set<String> cs = sp.getStringSet("cals", new HashSet<String>());
            if (!cs.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (String id : cs) if (id.matches("\\d+")) sb.append(sb.length() > 0 ? "," : "").append(id);
                if (sb.length() > 0) sel = CalendarContract.Instances.CALENDAR_ID + " IN (" + sb + ")";
            }
            boolean showAll = sp.getBoolean("call", true);
            Cursor cur = getContentResolver().query(ub.build(),
                new String[]{CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY},
                sel, null, CalendarContract.Instances.BEGIN + " ASC");
            if (cur != null) {
                while (cur.moveToNext()) {
                    Ev ev = new Ev();
                    ev.id = cur.getLong(0);
                    ev.title = cur.getString(1);
                    ev.begin = cur.getLong(2);
                    ev.end = cur.getLong(3);
                    ev.allDay = cur.getInt(4) == 1;
                    if (ev.allDay && !showAll) continue;
                    out.add(ev);
                }
                cur.close();
            }
        } catch (Exception ex) { }
        return out;
    }

    LinearLayout evRow(final Ev e) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(5), 0, dp(5));
        String when;
        boolean today = dayKey(e.begin, e.allDay).equals(day(0));
        if (today) when = e.allDay ? "all day" : fmtTime(e.begin);
        else {
            SimpleDateFormat f = new SimpleDateFormat("EEE", Locale.US);
            if (e.allDay) f.setTimeZone(TimeZone.getTimeZone("UTC"));
            when = f.format(new Date(e.begin)) + (e.allDay ? "" : " " + fmtTime(e.begin));
        }
        TextView a = tv(when, 13);
        a.setMinWidth(dp(86));
        TextView b = tv(e.title == null || e.title.isEmpty() ? "(no title)" : e.title, 15);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(a);
        r.addView(b);
        r.addView(tv(">", 12));
        r.setOnClickListener(v -> {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id));
                i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin);
                i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ex) { toast("No calendar app"); }
        });
        return r;
    }

    // ---------- widgets ----------
    void head(LinearLayout box, String title, String right, View.OnClickListener click) {
        LinearLayout h = new LinearLayout(this);
        TextView t = cap(title);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        h.addView(t);
        if (right != null) {
            TextView p = tv(right, click != null ? 15 : 12);
            if (click != null) { p.setPadding(dp(14), 0, 0, 0); p.setOnClickListener(click); }
            h.addView(p);
        }
        box.addView(h);
    }

    LinearLayout checkRow(boolean done, String text, String right) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(6), 0, dp(6));
        r.addView(img(shape(done ? "check1" : "check0"), 18));
        TextView t = tv(text, 15);
        t.setPadding(dp(14), 0, 0, 0);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (done) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(t);
        if (right != null) r.addView(tv(right, 10));
        return r;
    }

    View widget(int type) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(0, dp(2), 0, dp(2));
        if (type == 1) {
            String[] titles = {"TODAY", "NEXT 2 DAYS", "NEXT 7 DAYS"};
            String title = titles[Math.max(0, Math.min(2, sp.getInt("crange", 0)))];
            if (!has(Manifest.permission.READ_CALENDAR)) {
                head(b, title, null, null);
                TextView t = tv("[ ALLOW CALENDAR ]", 14);
                t.setPadding(0, dp(8), 0, dp(8));
                t.setOnClickListener(v -> ensure(Manifest.permission.READ_CALENDAR));
                b.addView(t);
            } else {
                List<Ev> evs = events();
                int max = sp.getInt("cmax", 3);
                head(b, title, evs.size() > max ? "+" + (evs.size() - max) + " more" : null, null);
                for (int i = 0; i < evs.size() && i < max; i++) b.addView(evRow(evs.get(i)));
                if (evs.isEmpty()) {
                    TextView t = tv("nothing scheduled", 14);
                    t.setPadding(0, dp(6), 0, dp(6));
                    b.addView(t);
                }
            }
        } else if (type == 2) {
            head(b, "NOTES", null, null);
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
            int nd = 0;
            for (String s : items) if (s.startsWith("1|")) nd++;
            head(b, "CHECKLIST", items.isEmpty() ? "[+]" : nd + " of " + items.size() + "  [+]", v -> editText("New item", "", false, txt -> {
                if (!txt.isEmpty()) { items.add("0|" + txt); saveLines("chk", items); showHome(); }
            }));
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                final String it = items.get(i);
                final boolean done = it.startsWith("1|");
                final String text = it.length() > 2 ? it.substring(2) : "";
                LinearLayout r = checkRow(done, text, null);
                r.setOnClickListener(v -> {
                    items.set(idx, (done ? "0|" : "1|") + text);
                    saveLines("chk", items);
                    showHome();
                });
                r.setOnLongClickListener(v -> {
                    confirm("Delete this item?", () -> { items.remove(idx); saveLines("chk", items); showHome(); });
                    return true;
                });
                b.addView(r);
            }
        } else if (type == 4) {
            final List<String> hs = lines("hab");
            final String today = day(0);
            int nd = 0;
            for (String h : hs) if (sp.getStringSet("hd:" + h, new HashSet<String>()).contains(today)) nd++;
            head(b, "HABITS", hs.isEmpty() ? "[+]" : nd + " of " + hs.size() + "  [+]", v -> {
                if (hs.size() >= 8) toast("Max 8 habits");
                else editText("New habit", "", false, txt -> {
                    if (!txt.isEmpty() && !hs.contains(txt)) { hs.add(txt); saveLines("hab", hs); showHome(); }
                });
            });
            for (final String h : hs) {
                Set<String> done = new HashSet<>(sp.getStringSet("hd:" + h, new HashSet<String>()));
                StringBuilder dots = new StringBuilder();
                for (int i = 6; i >= 0; i--) dots.append(done.contains(day(-i)) ? "#" : ".");
                LinearLayout r = checkRow(done.contains(today), h, dots.toString());
                r.setOnClickListener(v -> {
                    Set<String> dn = new HashSet<>(sp.getStringSet("hd:" + h, new HashSet<String>()));
                    if (!dn.add(today)) dn.remove(today);
                    sp.edit().putStringSet("hd:" + h, dn).apply();
                    showHome();
                });
                r.setOnLongClickListener(v -> {
                    confirm("Delete habit \"" + h + "\"?", () -> {
                        hs.remove(h);
                        saveLines("hab", hs);
                        sp.edit().remove("hd:" + h).apply();
                        showHome();
                    });
                    return true;
                });
                b.addView(r);
            }
        }
        return b;
    }

    // ---------- home ----------
    LinearLayout cell(String label, TextView value, LinearLayout dots) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(2), dp(4), dp(2), dp(4));
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView l = cap(label);
        l.setTextSize(9 * scale);
        l.setSingleLine(true);
        c.addView(l);
        value.setTextSize(19 * scale);
        c.addView(value);
        if (dots != null) c.addView(dots);
        return c;
    }

    LinearLayout gridCell(final App a) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(2), dp(10), dp(2), dp(10));
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        Drawable d = iconFor(a);
        if (d != null) {
            ImageView iv = img(d, 50);
            c.addView(iv);
        }
        TextView t = tv(a.label, 12);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, 0);
        c.addView(t);
        c.setOnClickListener(v -> launch(a));
        c.setOnLongClickListener(v -> { options(a); return true; });
        return c;
    }

    void showHome() {
        screen = "home";
        setup();
        LinearLayout c = col();

        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.BOTTOM);
        TextClock d = new TextClock(this);
        d.setFormat12Hour("EEE MMM d");
        d.setFormat24Hour("EEE MMM d");
        d.setTextSize(18 * scale);
        d.setTextColor(BG);
        d.setTypeface(Typeface.MONOSPACE);
        d.setBackgroundColor(FG);
        d.setPadding(dp(10), dp(4), dp(10), dp(4));
        h.addView(d);
        tempView = tv("", 15);
        tempView.setGravity(Gravity.END);
        tempView.setPadding(0, 0, dp(2), dp(4));
        tempView.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        h.addView(tempView);
        c.addView(h);
        c.addView(line(2));
        c.addView(gap(10));

        boolean cT = sp.getBoolean("cellT", true), cB = sp.getBoolean("cellB", true), cV = sp.getBoolean("cellV", true);
        if (cT || cB || cV) {
            LinearLayout box = bordered();
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setPadding(dp(4), dp(6), dp(4), dp(6));
            boolean first = true;
            if (cT) {
                timeView = tv("", 19);
                box.addView(cell(city(), timeView, null));
                first = false;
            }
            if (cB) {
                if (!first) { View dv = new Dash(this, true); dv.setLayoutParams(new LinearLayout.LayoutParams(dp(5), -1)); box.addView(dv); }
                batView = tv("", 19);
                batDots = new LinearLayout(this);
                batDots.setGravity(Gravity.CENTER);
                box.addView(cell("BATTERY", batView, batDots));
                first = false;
            }
            if (cV) {
                if (!first) { View dv = new Dash(this, true); dv.setLayoutParams(new LinearLayout.LayoutParams(dp(5), -1)); box.addView(dv); }
                vpnView = tv("", 19);
                box.addView(cell("VPN", vpnView, null));
            }
            c.addView(box);
            c.addView(gap(8));
        }
        updateInfo();

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        List<View> secs = new ArrayList<>();
        for (int k = 1; k <= 2; k++) {
            int w = sp.getInt("w" + k, 0);
            if (w > 0) secs.add(widget(w));
        }
        if (!secs.isEmpty()) {
            LinearLayout wb = bordered();
            for (int i = 0; i < secs.size(); i++) {
                if (i > 0) wb.addView(dashH());
                wb.addView(secs.get(i));
            }
            list.addView(wb);
        }

        List<App> eapps = new ArrayList<>();
        for (String pkg : ess()) { App a = find(pkg); if (a != null) eapps.add(a); }
        if (eapps.isEmpty()) {
            TextView hint = tv("Open APPS and hold an app to put it here.", 13);
            hint.setPadding(0, dp(24), 0, 0);
            list.addView(hint);
        }
        int cols = Math.max(3, Math.min(5, sp.getInt("cols", 4)));
        for (int i = 0; i < eapps.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            for (int j = 0; j < cols; j++) {
                if (i + j < eapps.size()) row.addView(gridCell(eapps.get(i + j)));
                else { View s = new View(this); s.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f)); row.addView(s); }
            }
            list.addView(row);
        }
        sv.addView(list);
        c.addView(sv);

        c.addView(line(2));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView set = cap("SETTINGS");
        set.setTextSize(12 * scale);
        set.setPadding(0, dp(14), dp(14), dp(14));
        set.setOnClickListener(v -> showSettings(""));
        bar.addView(set);
        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER);
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        if (sp.getBoolean("media", true)) {
            String[] ks = {"prev", "pause", "next"};
            int[] kc = {KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT};
            for (int i = 0; i < 3; i++) {
                final int code = kc[i];
                ImageView iv = img(shape(ks[i]), 24);
                iv.setPadding(dp(10), dp(10), dp(10), dp(10));
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
                iv.setOnClickListener(v -> media(code));
                mid.addView(iv);
            }
        }
        bar.addView(mid);
        TextView apps = cap("APPS");
        apps.setTextSize(12 * scale);
        apps.setPadding(dp(14), dp(14), 0, dp(14));
        apps.setOnClickListener(v -> showApps());
        bar.addView(apps);
        c.addView(bar);
        root.addView(c);

        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 10000);
        fetchWeather();
    }

    void showApps() {
        screen = "apps";
        setup();
        LinearLayout c = col();
        c.addView(tv("ALL APPS", 20));
        c.addView(tv("tap = open, hold = options", 12));
        c.addView(gap(6));
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        Set<String> hidden = hidden();
        List<String> ess = ess();
        for (final App a : all) {
            if (hidden.contains(a.pkg)) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            Drawable d = iconFor(a);
            if (d != null) row.addView(img(d, 30));
            TextView t = tv((ess.contains(a.pkg) ? "* " : "") + a.label, 18);
            t.setPadding(dp(12), 0, 0, 0);
            row.addView(t);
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
                else if (ess.size() >= MAX_ESS) { toast("Home is full (" + MAX_ESS + ")"); return; }
                else ess.add(a.pkg);
                saveEss(ess);
            } else {
                Set<String> hh = hidden(); hh.add(a.pkg);
                sp.edit().putStringSet("hidden", hh).apply();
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
        View fill = new View(this);
        fill.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        c.addView(fill);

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

    // ---------- settings ----------
    void srow(LinearLayout l, String label, String value, Runnable r) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(0, dp(13), 0, dp(13));
        TextView a = tv(label, 14);
        a.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView b = tv(value + "  >", 14);
        b.setGravity(Gravity.END);
        h.addView(a);
        h.addView(b);
        h.setOnClickListener(v -> r.run());
        l.addView(h);
        l.addView(dashH());
    }

    void sec(LinearLayout l, String s) {
        TextView t = cap(s);
        t.setPadding(0, dp(16), 0, dp(4));
        l.addView(t);
    }

    String onoff(boolean b) { return b ? "ON" : "OFF"; }

    void toggle(String key, boolean def) { sp.edit().putBoolean(key, !sp.getBoolean(key, def)).apply(); showSettings(page); }

    void pick(final String key, String title, final String[] names, final int[] vals, int def) {
        int cur = sp.getInt(key, def), idx = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) idx = i;
        choose(title, names, idx, w -> { sp.edit().putInt(key, vals[w]).apply(); showSettings(page); });
    }

    String pickName(String key, String[] names, int[] vals, int def) {
        int cur = sp.getInt(key, def);
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) return names[i];
        return names[0];
    }

    void showSettings(String p) {
        screen = "settings";
        page = p;
        setup();
        String[] titles = {"", "look", "home", "cal", "weather", "focus", "apps", "order", "system"};
        String[] names = {"SETTINGS", "APPEARANCE", "HOME SCREEN", "CALENDAR", "WEATHER", "FOCUS", "APPS", "HOME APPS", "SYSTEM"};
        String title = "SETTINGS";
        for (int i = 0; i < titles.length; i++) if (titles[i].equals(p)) title = names[i];
        LinearLayout c = col();
        c.addView(tv(title, 20));
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(6), 0, dp(12));

        final int[] i01 = {0, 1}, i012 = {0, 1, 2};
        if (p.isEmpty()) {
            srow(l, "APPEARANCE", TN[Math.max(0, Math.min(TN.length - 1, sp.getInt("theme", 0)))], () -> showSettings("look"));
            srow(l, "HOME SCREEN", WN[sp.getInt("w1", 0)] + " / " + WN[sp.getInt("w2", 0)], () -> showSettings("home"));
            srow(l, "CALENDAR", has(Manifest.permission.READ_CALENDAR) ? "ALLOWED" : "NOT ALLOWED", () -> showSettings("cal"));
            srow(l, "WEATHER", onoff(sp.getBoolean("weather", false)), () -> showSettings("weather"));
            srow(l, "FOCUS", sp.getBoolean("pause", true) ? "CODE ON" : "CODE OFF", () -> showSettings("focus"));
            srow(l, "APPS", "HOME / HIDDEN", () -> showSettings("apps"));
            srow(l, "SYSTEM", "", () -> showSettings("system"));
        } else if (p.equals("look")) {
            final int theme = sp.getInt("theme", 0);
            srow(l, "THEME", TN[Math.max(0, Math.min(TN.length - 1, theme))], () ->
                choose("Theme", TN, theme, w -> { sp.edit().putInt("theme", w).apply(); showSettings("look"); }));
            srow(l, "FOLLOW SUN (LCD / DARK)", onoff(sp.getBoolean("sun", false)), () -> {
                if (!sp.getBoolean("sun", false)) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
                toggle("sun", false);
            });
            String[] in = {"PIXEL GLYPHS", "FROM APP", "NONE"};
            srow(l, "ICONS", pickName("icons", in, i012, 0), () -> pick("icons", "Icons", in, i012, 0));
            String[] cn = {"AUTO", "12 HOUR", "24 HOUR"};
            srow(l, "CLOCK FORMAT", pickName("clock", cn, i012, 0), () -> pick("clock", "Clock format", cn, i012, 0));
            String[] tn = {"SMALL", "NORMAL", "LARGE"};
            srow(l, "TEXT SIZE", pickName("tsize", tn, i012, 1), () -> pick("tsize", "Text size", tn, i012, 1));
        } else if (p.equals("home")) {
            for (int k = 1; k <= 2; k++) {
                final int kk = k;
                final int w = sp.getInt("w" + k, 0);
                srow(l, "WIDGET " + k, WN[w], () -> choose("Widget " + kk, WN, w, nw -> {
                    sp.edit().putInt("w" + kk, nw).apply();
                    if (nw == 1) ensure(Manifest.permission.READ_CALENDAR);
                    showSettings("home");
                }));
            }
            sec(l, "INFO BOX");
            srow(l, "TIME + CITY", onoff(sp.getBoolean("cellT", true)), () -> toggle("cellT", true));
            srow(l, "BATTERY", onoff(sp.getBoolean("cellB", true)), () -> toggle("cellB", true));
            srow(l, "VPN STATUS", onoff(sp.getBoolean("cellV", true)), () -> toggle("cellV", true));
            sec(l, "LAYOUT");
            String[] gn = {"3", "4", "5"};
            int[] gv = {3, 4, 5};
            srow(l, "APP GRID COLUMNS", pickName("cols", gn, gv, 4), () -> pick("cols", "Columns", gn, gv, 4));
            srow(l, "MEDIA BUTTONS", onoff(sp.getBoolean("media", true)), () -> toggle("media", true));
        } else if (p.equals("cal")) {
            boolean ok = has(Manifest.permission.READ_CALENDAR);
            srow(l, "PERMISSION", ok ? "ALLOWED" : "ALLOW", () -> {
                if (ok) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else ensure(Manifest.permission.READ_CALENDAR);
            });
            Set<String> cs = sp.getStringSet("cals", new HashSet<String>());
            srow(l, "SOURCES", cs.isEmpty() ? "ALL" : cs.size() + " SELECTED", () -> pickCalendars());
            String[] rn = {"TODAY", "NEXT 2 DAYS", "NEXT 7 DAYS"};
            srow(l, "RANGE", pickName("crange", rn, i012, 0), () -> pick("crange", "Range", rn, i012, 0));
            String[] mn = {"3", "5", "8"};
            int[] mv = {3, 5, 8};
            srow(l, "MAX EVENTS SHOWN", pickName("cmax", mn, mv, 3), () -> pick("cmax", "Max events", mn, mv, 3));
            srow(l, "ALL-DAY EVENTS", onoff(sp.getBoolean("call", true)), () -> toggle("call", true));
            srow(l, "INCLUDE EARLIER TODAY", onoff(sp.getBoolean("cpast", false)), () -> toggle("cpast", false));
            l.addView(tv("Put the Calendar widget on the home screen under HOME SCREEN.", 11));
        } else if (p.equals("weather")) {
            srow(l, "WEATHER", onoff(sp.getBoolean("weather", false)), () -> {
                if (!sp.getBoolean("weather", false)) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
                toggle("weather", false);
            });
            String[] un = {"F / C", "C", "F"};
            srow(l, "UNITS", pickName("units", un, i012, 0), () -> pick("units", "Units", un, i012, 0));
            boolean lok = has(Manifest.permission.ACCESS_COARSE_LOCATION);
            srow(l, "LOCATION", lok ? "ALLOWED" : "ALLOW", () -> {
                if (lok) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
            });
            srow(l, "REFRESH NOW", "", () -> { sp.edit().remove("wt").apply(); fetchWeather(); toast("Refreshing"); });
            TextView note = tv("Weather sends your approximate location to open-meteo.com.", 11);
            note.setPadding(0, dp(10), 0, 0);
            l.addView(note);
        } else if (p.equals("focus")) {
            srow(l, "PAUSE CODE", onoff(sp.getBoolean("pause", true)), () -> toggle("pause", true));
            String[] ln = {"4", "6", "8"};
            int[] lv = {4, 6, 8};
            srow(l, "CODE LENGTH", pickName("len", ln, lv, 4), () -> pick("len", "Code length", ln, lv, 4));
            TextView note = tv("Apps on your home screen open instantly. Every other app needs the code.", 11);
            note.setPadding(0, dp(10), 0, 0);
            l.addView(note);
        } else if (p.equals("apps")) {
            srow(l, "HOME APPS", ess().size() + " / " + MAX_ESS, () -> showSettings("order"));
            srow(l, "HIDDEN APPS", "" + hidden().size(), () -> showHidden());
        } else if (p.equals("order")) {
            final List<String> es = ess();
            if (es.isEmpty()) l.addView(tv("No home apps yet.", 14));
            for (int i = 0; i < es.size(); i++) {
                final int idx = i;
                App a = find(es.get(i));
                if (a == null) continue;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(4), 0, dp(4));
                TextView t = tv(a.label, 15);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(t);
                String[] bn = {"[^]", "[v]", "[x]"};
                for (int j = 0; j < 3; j++) {
                    final int jj = j;
                    TextView bt = tv(bn[j], 15);
                    bt.setPadding(dp(10), dp(10), dp(10), dp(10));
                    bt.setOnClickListener(v -> {
                        if (jj == 0 && idx > 0) Collections.swap(es, idx, idx - 1);
                        else if (jj == 1 && idx < es.size() - 1) Collections.swap(es, idx, idx + 1);
                        else if (jj == 2) es.remove(idx);
                        saveEss(es);
                        showSettings("order");
                    });
                    row.addView(bt);
                }
                l.addView(row);
                l.addView(dashH());
            }
        } else if (p.equals("system")) {
            srow(l, "CHANGE HOME APP", "", () -> {
                try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
                catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            });
            srow(l, "APP PERMISSIONS", "", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
            srow(l, "RESET ALL SETTINGS", "", () -> confirm("Reset everything, including home apps, notes and habits?", () -> {
                sp.edit().clear().apply();
                showSettings("");
            }));
        }

        sv.addView(l);
        c.addView(sv);
        TextView back = button("< BACK");
        back.setOnClickListener(v -> onBackPressed());
        c.addView(back);
        root.addView(c);
    }

    void pickCalendars() {
        if (!has(Manifest.permission.READ_CALENDAR)) { ensure(Manifest.permission.READ_CALENDAR); return; }
        final List<String> ids = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        try {
            Cursor cur = getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
                new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME}, null, null, CalendarContract.Calendars.ACCOUNT_NAME);
            if (cur != null) {
                while (cur.moveToNext()) {
                    ids.add(String.valueOf(cur.getLong(0)));
                    names.add(cur.getString(1) + "\n" + cur.getString(2));
                }
                cur.close();
            }
        } catch (Exception e) { }
        if (ids.isEmpty()) { toast("No calendars found"); return; }
        Set<String> sel = sp.getStringSet("cals", new HashSet<String>());
        final boolean[] on = new boolean[ids.size()];
        for (int i = 0; i < on.length; i++) on[i] = sel.isEmpty() || sel.contains(ids.get(i));
        new AlertDialog.Builder(this).setTitle("Calendar sources")
            .setMultiChoiceItems(names.toArray(new String[0]), on, (d, w, checked) -> on[w] = checked)
            .setPositiveButton("OK", (d, w) -> {
                Set<String> out = new HashSet<>();
                boolean allOn = true;
                for (int i = 0; i < on.length; i++) { if (on[i]) out.add(ids.get(i)); else allOn = false; }
                if (allOn) out.clear();
                sp.edit().putStringSet("cals", out).apply();
                showSettings("cal");
            })
            .setNegativeButton("Cancel", null).show();
    }

    void showHidden() {
        final List<App> hs = new ArrayList<>();
        Set<String> h = hidden();
        for (App a : all) if (h.contains(a.pkg)) hs.add(a);
        if (hs.isEmpty()) { toast("No hidden apps"); return; }
        String[] names = new String[hs.size()];
        for (int i = 0; i < names.length; i++) names[i] = hs.get(i).label;
        new AlertDialog.Builder(this).setTitle("Tap to unhide").setItems(names, (dlg, w) -> {
            Set<String> hh = hidden(); hh.remove(hs.get(w).pkg);
            sp.edit().putStringSet("hidden", hh).apply();
            showSettings("apps");
        }).show();
    }
                        }
