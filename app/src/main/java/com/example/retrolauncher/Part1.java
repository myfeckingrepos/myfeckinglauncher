package com.example.retrolauncher;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.location.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.os.Process;
import android.provider.*;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

abstract class Part1 extends Activity {
    static class App { String label, pkg, cls, sid, key; }
    static class Ev { long id, begin, end; String title; boolean allDay; }

    static final String[] TN = {"LCD", "DARK", "AMBER", "ICE", "PAPER", "TERMINAL", "BACKLIGHT"};
    static final int[] TB = {0xFFABB890, 0xFF1C2118, 0xFF1A1000, 0xFFDCEBFA, 0xFFF2F2F2, 0xFF000000, 0xFF062A2E};
    static final int[] TF = {0xFF1E2418, 0xFFABB890, 0xFFFFB000, 0xFF123A66, 0xFF111111, 0xFF33FF55, 0xFF7FFFE0};
    static final String[] WN = {"NONE", "CALENDAR", "NOTES", "CHECKLIST", "HABITS"};
    static final String[] PN = {"OPEN-METEO (FREE)", "OPENWEATHERMAP", "WEATHERAPI.COM", "CUSTOM URL"};
    static final int MAX_ESS = 20;
    static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#";

    SharedPreferences sp;
    FrameLayout root;
    int BG, FG;
    float scale = 1f;
    boolean lightBg;
    List<App> all = new ArrayList<>();
    boolean appsDirty = true;
    String screen = "home", page = "";
    TextView timeView, batView, vpnView, tempView;
    LinearLayout batDots;
    ImageView playView;
    Handler handler = new Handler(Looper.getMainLooper());
    Map<String, Drawable> iconCache = new ConcurrentHashMap<>();
    Map<String, ShortcutInfo> sinfo = new ConcurrentHashMap<>();
    int warmKey = -1;
    boolean fetching = false;
    // app list screen state
    List<App> vis = new ArrayList<>();
    Set<String> essSet = new HashSet<>();
    BaseAdapter adapter;
    int[] firstPos = new int[27];
    // swipe gestures
    float downX, downY;
    int zone = 0;

    Runnable tick = new Runnable() {
        @Override public void run() {
            if (screen.equals("home")) {
                updateInfo();
                fetchWeather(false);
                handler.postDelayed(this, 10000);
            }
        }
    };
    BroadcastReceiver pkgRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            appsDirty = true;
            if (screen.equals("home")) showHome();
            else if (screen.equals("apps")) showApps();
        }
    };
    BroadcastReceiver batRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateBattery(); }
    };
    AudioManager.AudioPlaybackCallback apc = new AudioManager.AudioPlaybackCallback() {
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) { updatePlay(); }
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

    class IndexBar extends View {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean[] present = new boolean[27];
        Consumer<Integer> onSel;
        Runnable onUp;
        IndexBar(Context c) {
            super(c);
            p.setTypeface(Typeface.MONOSPACE);
            p.setTextAlign(Paint.Align.CENTER);
        }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight() / 27f;
            p.setTextSize(Math.min(h * 0.8f, dp(14)));
            for (int i = 0; i < 27; i++) {
                p.setColor(FG);
                p.setAlpha(present[i] ? 255 : 70);
                c.drawText(LETTERS.substring(i, i + 1), getWidth() / 2f, h * i + h / 2f + p.getTextSize() / 3f, p);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                getParent().requestDisallowInterceptTouchEvent(true);
                int i = (int) (e.getY() / (getHeight() / 27f));
                i = Math.max(0, Math.min(26, i));
                if (onSel != null) onSel.accept(i);
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (onUp != null) onUp.run();
                return true;
            }
            return true;
        }
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("p", 0);
        root = new FrameLayout(this);
        setContentView(root);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgRx, f);
        handlePin(getIntent());
    }
    @Override protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(pkgRx); } catch (Exception e) { }
    }
    @Override protected void onResume() {
        super.onResume();
        try { registerReceiver(batRx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); } catch (Exception e) { }
        try {
            ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).registerAudioPlaybackCallback(apc, handler);
        } catch (Exception e) { }
        if (root.getChildCount() == 0 || screen.equals("home")) showHome();
        else if (screen.equals("settings")) showSettings(page);
    }
    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        try { unregisterReceiver(batRx); } catch (Exception e) { }
        try {
            ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).unregisterAudioPlaybackCallback(apc);
        } catch (Exception e) { }
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handlePin(i);
        showHome();
    }
    @Override public void onBackPressed() {
        if (screen.equals("settings") && !page.isEmpty()) {
            showSettings(page.equals("order") ? "apps" : "");
        } else showHome();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (sp != null && screen.equals("home") && sp.getBoolean("swipe", true)) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                int h = getResources().getDisplayMetrics().heightPixels;
                zone = downY > h - dp(130) ? 1 : (downY < dp(180) ? 2 : 0);
            } else if (a == MotionEvent.ACTION_UP && zone != 0) {
                float dy = ev.getRawY() - downY, dx = Math.abs(ev.getRawX() - downX);
                int z = zone;
                zone = 0;
                if (dx < Math.abs(dy)) {
                    if (z == 1 && dy < -dp(70)) { showApps(); return true; }
                    if (z == 2 && dy > dp(70)) { expandNotifications(); return true; }
                }
            } else if (a == MotionEvent.ACTION_CANCEL) zone = 0;
        }
        return super.dispatchTouchEvent(ev);
    }

    void expandNotifications() {
        try {
            Object sb = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb);
        } catch (Exception e) { toast("Not supported on this phone"); }
    }

    // ---------- pinned shortcuts (installed web apps) ----------
    boolean handlePin(Intent i) {
        if (i == null || !LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT.equals(i.getAction())) return false;
        try {
            LauncherApps la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
            LauncherApps.PinItemRequest req = la.getPinItemRequest(i);
            if (req != null && req.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
                ShortcutInfo si = req.getShortcutInfo();
                if (si != null && req.accept()) {
                    List<String> pins = lines("pins");
                    String rec = si.getPackage() + "\t" + si.getId();
                    if (!pins.contains(rec)) pins.add(rec);
                    saveLines("pins", pins);
                    String key = "sc:" + si.getPackage() + "/" + si.getId();
                    List<String> es = ess();
                    if (!es.contains(key) && es.size() < MAX_ESS) { es.add(key); saveEss(es); }
                    appsDirty = true;
                    CharSequence lab = si.getShortLabel();
                    toast("Added " + (lab == null ? "shortcut" : lab.toString()));
                }
            }
        } catch (Exception e) { toast("Could not add shortcut"); }
        return true;
    }

    void loadShortcuts(List<App> out) {
        try {
            LauncherApps la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (!la.hasShortcutHostPermission()) return;
            Set<String> seen = new HashSet<>();
            List<ShortcutInfo> found = new ArrayList<>();
            try {
                LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                List<ShortcutInfo> l = la.getShortcuts(q, Process.myUserHandle());
                if (l != null) found.addAll(l);
            } catch (Exception e) { }
            for (String rec : lines("pins")) {
                String[] pr = rec.split("\t");
                if (pr.length != 2) continue;
                try {
                    LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                    q.setPackage(pr[0]);
                    q.setShortcutIds(Collections.singletonList(pr[1]));
                    q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                    List<ShortcutInfo> l = la.getShortcuts(q, Process.myUserHandle());
                    if (l != null) found.addAll(l);
                } catch (Exception e) { }
            }
            for (ShortcutInfo si : found) {
                String key = "sc:" + si.getPackage() + "/" + si.getId();
                if (!seen.add(key)) continue;
                App a = new App();
                CharSequence lab = si.getShortLabel();
                a.label = lab == null ? si.getId() : lab.toString();
                a.pkg = si.getPackage();
                a.sid = si.getId();
                a.key = key;
                sinfo.put(key, si);
                out.add(a);
            }
        } catch (Exception e) { }
    }

    // ---------- helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    void applyBars() {
        boolean hideS = sp.getBoolean("hidestatus", false), hideN = sp.getBoolean("hidenav", false);
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c == null) return;
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(lightBg ? light : 0, light);
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (hideS) c.hide(WindowInsets.Type.statusBars()); else c.show(WindowInsets.Type.statusBars());
            if (hideN) c.hide(WindowInsets.Type.navigationBars()); else c.show(WindowInsets.Type.navigationBars());
        } else {
            int f = lightBg ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0;
            if (hideS) f |= View.SYSTEM_UI_FLAG_FULLSCREEN;
            if (hideN) f |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    void setup() {
        int ti = themeIndex();
        BG = TB[ti];
        FG = TF[ti];
        scale = new float[]{0.9f, 1f, 1.15f}[Math.max(0, Math.min(2, sp.getInt("tsize", 1)))];
        lightBg = (Color.red(BG) * 299 + Color.green(BG) * 587 + Color.blue(BG) * 114) / 1000 > 128;
        root.removeAllViews();
        root.setBackgroundColor(BG);
        applyBars();
        timeView = null; batView = null; vpnView = null; tempView = null; batDots = null; playView = null;
        if (appsDirty || all.isEmpty()) loadApps();
        warm();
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

    int li(App a) {
        char ch = a.label.isEmpty() ? '#' : Character.toUpperCase(a.label.charAt(0));
        return (ch >= 'A' && ch <= 'Z') ? ch - 'A' : 26;
    }

    void loadApps() {
        appsDirty = false;
        PackageManager pm = getPackageManager();
        List<App> n = new ArrayList<>();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            App a = new App();
            a.label = r.loadLabel(pm).toString();
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            a.key = a.pkg;
            n.add(a);
        }
        loadShortcuts(n);
        Collections.sort(n, (x, y) -> {
            int p = li(x), q = li(y);
            if (p != q) return p - q;
            return x.label.compareToIgnoreCase(y.label);
        });
        all = n;
    }

    void warm() {
        int mode = sp.getInt("icons", 0);
        int k = FG * 31 + mode + all.size();
        if (k == warmKey || mode == 2) return;
        warmKey = k;
        final List<App> snap = new ArrayList<>(all);
        final int fg = FG;
        new Thread(() -> { for (App a : snap) iconFor(a, fg); }).start();
    }

    App find(String key) {
        for (App a : all) if (a.key.equals(key)) return a;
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
        if (a.sid != null) {
            try {
                LauncherApps la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                la.startShortcut(a.pkg, a.sid, null, null, Process.myUserHandle());
            } catch (Exception e) { toast("Can't open"); }
            return;
        }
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


    abstract void showHome();
    abstract void showApps();
    abstract void showSettings(String p);
    abstract void updateInfo();
    abstract void updateBattery();
    abstract void updatePlay();
    abstract void fetchWeather(boolean force);
    abstract boolean isNight();
    abstract Drawable iconFor(App a, int fg);
    abstract void options(App a);
}
