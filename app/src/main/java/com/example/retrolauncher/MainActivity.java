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

public class MainActivity extends Part4 {
    // ---------- settings ----------
    void srow(LinearLayout l, String label, String value, Runnable r) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(0, dp(13), 0, dp(13));
        TextView a = tv(label, 14);
        a.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView b = tv(value + "  >", 14);
        b.setGravity(Gravity.END);
        b.setMaxWidth(dp(190));
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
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

    void note(LinearLayout l, String s) {
        TextView t = tv(s, 11);
        t.setPadding(0, dp(10), 0, 0);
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

    void textPref(final String key, final String title, boolean multi) {
        editText(title, sp.getString(key, ""), multi, txt -> { sp.edit().putString(key, txt).apply(); showSettings(page); });
    }

    String shorten(String s, int n) { return s.length() > n ? s.substring(0, n) + "..." : s; }

    void showSettings(String p) {
        screen = "settings";
        page = p;
        setup();
        String[] titles = {"", "look", "home", "cal", "weather", "apps", "order", "system"};
        String[] names = {"SETTINGS", "APPEARANCE", "HOME SCREEN", "CALENDAR", "WEATHER", "APPS", "HOME APPS", "SYSTEM"};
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
            sec(l, "SYSTEM BARS AND GESTURES");
            srow(l, "STATUS BAR (TOP)", sp.getBoolean("hidestatus", false) ? "HIDDEN" : "SHOWN", () -> toggle("hidestatus", false));
            srow(l, "NAVIGATION BAR (BOTTOM)", sp.getBoolean("hidenav", false) ? "HIDDEN" : "SHOWN", () -> toggle("hidenav", false));
            srow(l, "SWIPE GESTURES", onoff(sp.getBoolean("swipe", true)), () -> toggle("swipe", true));
            note(l, "Hidden bars come back for a moment when you swipe from the screen edge. "
                + "Swipe gestures: swipe up from the bottom bar to open APPS, swipe down from the top area to open notifications. "
                + "Gesture or 3-button navigation is a system setting, and some phones switch to 3-button when a non-default launcher is used.");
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
            note(l, "Put the Calendar widget on the home screen under HOME SCREEN.");
        } else if (p.equals("weather")) {
            final int prov = sp.getInt("wprov", 0);
            srow(l, "WEATHER", onoff(sp.getBoolean("weather", false)), () -> {
                if (!sp.getBoolean("weather", false)) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
                toggle("weather", false);
            });
            sec(l, "SOURCE");
            srow(l, "PROVIDER", PN[Math.max(0, Math.min(3, prov))], () ->
                choose("Weather provider", PN, prov, w -> { sp.edit().putInt("wprov", w).remove("wt").apply(); showSettings("weather"); }));
            if (prov >= 1) {
                srow(l, "API KEY", sp.getString("wkey", "").isEmpty() ? "NOT SET" : "SET", () -> textPref("wkey", "API key", false));
            }
            if (prov == 3) {
                srow(l, "URL TEMPLATE", sp.getString("wurl", "").isEmpty() ? "NOT SET" : shorten(sp.getString("wurl", ""), 18), () -> textPref("wurl", "URL ({lat} {lon} {key})", true));
                srow(l, "TEMPERATURE PATH", sp.getString("wtpath", "").isEmpty() ? "NOT SET" : sp.getString("wtpath", ""), () -> textPref("wtpath", "JSON path to temperature, e.g. current.temp", false));
                srow(l, "CONDITION PATH (OPT.)", sp.getString("wcpath", "").isEmpty() ? "NONE" : sp.getString("wcpath", ""), () -> textPref("wcpath", "JSON path to condition text (optional)", false));
                String[] cu = {"CELSIUS", "FAHRENHEIT"};
                srow(l, "API RETURNS", pickName("wcunit", cu, i01, 0), () -> pick("wcunit", "API returns", cu, i01, 0));
                note(l, "Use {lat}, {lon} and {key} in the URL. Paths use dots, e.g. main.temp or weather.0.main.");
            }
            sec(l, "LOCATION");
            String[] lm = {"DEVICE", "MANUAL"};
            srow(l, "LOCATION MODE", pickName("wloc", lm, i01, 0), () -> pick("wloc", "Location mode", lm, i01, 0));
            srow(l, "SEARCH CITY", sp.getString("mname", "NONE"), () -> editText("City name", "", false, txt -> { if (!txt.isEmpty()) searchCity(txt); }));
            srow(l, "COORDINATES (LAT,LON)", sp.contains("mlat") ? sp.getFloat("mlat", 0) + "," + sp.getFloat("mlon", 0) : "NOT SET", () ->
                editText("Latitude,longitude", sp.contains("mlat") ? sp.getFloat("mlat", 0) + "," + sp.getFloat("mlon", 0) : "", false, txt -> {
                    try {
                        String[] pr = txt.split(",");
                        sp.edit().putFloat("mlat", Float.parseFloat(pr[0].trim())).putFloat("mlon", Float.parseFloat(pr[1].trim()))
                            .putString("mname", "CUSTOM").putInt("wloc", 1).remove("wt").apply();
                    } catch (Exception e) { toast("Use the form 40.71,-74.00"); }
                    showSettings("weather");
                }));
            boolean lok = has(Manifest.permission.ACCESS_COARSE_LOCATION);
            srow(l, "DEVICE LOCATION PERMISSION", lok ? "ALLOWED" : "ALLOW", () -> {
                if (lok) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
            });
            sec(l, "DISPLAY");
            String[] un = {"F / C", "C", "F"};
            srow(l, "UNITS", pickName("units", un, i012, 0), () -> pick("units", "Units", un, i012, 0));
            srow(l, "SHOW CONDITION", onoff(sp.getBoolean("wcond", false)), () -> toggle("wcond", false));
            String[] iv = {"15 MIN", "30 MIN", "1 HOUR", "3 HOURS"};
            int[] ivv = {15, 30, 60, 180};
            srow(l, "UPDATE EVERY", pickName("wint", iv, ivv, 30), () -> pick("wint", "Update interval", iv, ivv, 30));
            sec(l, "STATUS");
            final String err = sp.getString("werr", "");
            String st = !err.isEmpty() ? "ERROR" : (sp.contains("wt") ? "UPDATED " + fmtTime(sp.getLong("wt", 0)) : "NOT YET");
            srow(l, "LAST UPDATE", st, () -> { if (!err.isEmpty()) new AlertDialog.Builder(this).setMessage(err).setPositiveButton("OK", null).show(); });
            srow(l, "REFRESH NOW", "", () -> { sp.edit().remove("werr").apply(); fetchWeather(true); toast("Refreshing"); });
            note(l, "Your API key is stored on this phone only. Open-Meteo needs no key.");
        } else if (p.equals("apps")) {
            srow(l, "HOME APPS", ess().size() + " / " + MAX_ESS, () -> showSettings("order"));
            srow(l, "HIDDEN APPS", "" + hidden().size(), () -> showHidden());
            srow(l, "REFRESH APP LIST", "", () -> { appsDirty = true; showSettings("apps"); toast("App list refreshed"); });
            note(l, "Web apps (PWAs) added from your browser appear here once this launcher is your default home app. Add them again if they were added before.");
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
                appsDirty = true;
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
        for (App a : all) if (h.contains(a.key)) hs.add(a);
        if (hs.isEmpty()) { toast("No hidden apps"); return; }
        String[] names = new String[hs.size()];
        for (int i = 0; i < names.length; i++) names[i] = hs.get(i).label;
        new AlertDialog.Builder(this).setTitle("Tap to unhide").setItems(names, (dlg, w) -> {
            Set<String> hh = hidden(); hh.remove(hs.get(w).key);
            sp.edit().putStringSet("hidden", hh).apply();
            showSettings("apps");
        }).show();
    }
}
