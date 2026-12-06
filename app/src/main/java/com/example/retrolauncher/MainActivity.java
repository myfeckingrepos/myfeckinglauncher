package com.example.retrolauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    static class App { String label, pkg, cls; }

    SharedPreferences sp;
    FrameLayout root;
    int BG, FG;
    List<App> all = new ArrayList<>();
    static final int MAX_ESS = 8;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("p", 0);
        root = new FrameLayout(this);
        setContentView(root);
        showHome();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); showHome(); }
    @Override public void onBackPressed() { showHome(); }

    // ---------- helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    void setup() {
        boolean dark = sp.getBoolean("dark", false);
        BG = dark ? 0xFF1C2118 : 0xFFCDD3B8;
        FG = dark ? 0xFFCDD3B8 : 0xFF1C2118;
        root.removeAllViews();
        root.setBackgroundColor(BG);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        int f = dark ? 0 : (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().getDecorView().setSystemUiVisibility(f);
        loadApps();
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

    View spacer() {
        return new View(this) {{
            setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        }};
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

    List<String> ess() {
        List<String> l = new ArrayList<>();
        for (String s : sp.getString("ess", "").split("\n")) if (!s.isEmpty()) l.add(s);
        return l;
    }
    void saveEss(List<String> l) { sp.edit().putString("ess", String.join("\n", l)).apply(); }

    void launch(App a) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName(a.pkg, a.cls));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "Can't open", Toast.LENGTH_SHORT).show(); }
    }

    TextView button(String s) {
        TextView t = tv("[ " + s + " ]", 16);
        t.setPadding(dp(8), dp(14), dp(8), dp(14));
        return t;
    }

    // ---------- screens ----------
    void showHome() {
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
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(1, dp(32)));
        c.addView(gap);

        for (String pkg : ess()) {
            final App a = find(pkg);
            if (a == null) continue;
            TextView t = tv("> " + a.label, 22);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setOnClickListener(v -> launch(a));
            t.setOnLongClickListener(v -> { options(a); return true; });
            c.addView(t);
        }
        c.addView(spacer());

        LinearLayout row = new LinearLayout(this);
        TextView apps = button("APPS");
        TextView set = button("SETTINGS");
        apps.setOnClickListener(v -> showApps());
        set.setOnClickListener(v -> showSettings());
        row.addView(apps);
        row.addView(set);
        c.addView(row);
        root.addView(c);
    }

    void showApps() {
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
            TextView t = tv((ess.contains(a.pkg) ? "* " : "  ") + a.label, 18);
            t.setPadding(0, dp(9), 0, dp(9));
            t.setOnClickListener(v -> tapApp(a));
            t.setOnLongClickListener(v -> { options(a); return true; });
            list.addView(t);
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
            showApps();
        }).show();
    }

    void showKeypad(final App a) {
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
        c.addView(spacer());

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

    void showSettings() {
        setup();
        LinearLayout c = col();
        c.addView(tv("SETTINGS", 20));
        c.addView(spacerFixed());

        final boolean pause = sp.getBoolean("pause", true);
        final int len = sp.getInt("len", 4);
        final boolean dark = sp.getBoolean("dark", false);

        TextView t1 = button("PAUSE CODE: " + (pause ? "ON" : "OFF"));
        t1.setOnClickListener(v -> { sp.edit().putBoolean("pause", !pause).apply(); showSettings(); });
        TextView t2 = button("CODE LENGTH: " + len);
        t2.setOnClickListener(v -> {
            sp.edit().putInt("len", len == 4 ? 6 : len == 6 ? 8 : 4).apply(); showSettings(); });
        TextView t3 = button("SCREEN: " + (dark ? "DARK" : "LIGHT"));
        t3.setOnClickListener(v -> { sp.edit().putBoolean("dark", !dark).apply(); showSettings(); });
        TextView t4 = button("HIDDEN APPS (" + hidden().size() + ")");
        t4.setOnClickListener(v -> showHidden());
        TextView t5 = button("CHANGE HOME APP");
        t5.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        c.addView(t1); c.addView(t2); c.addView(t3); c.addView(t4); c.addView(t5);
        c.addView(spacer());
        TextView back = button("< BACK");
        back.setOnClickListener(v -> showHome());
        c.addView(back);
        root.addView(c);
    }

    View spacerFixed() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(16)));
        return v;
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
