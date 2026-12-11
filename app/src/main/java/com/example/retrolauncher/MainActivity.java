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

public class MainActivity extends Part6 {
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
    String hex(int c) { return String.format("%06X", c & 0xFFFFFF); }

    void openSetting(String action) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); toast("Opened main settings instead"); }
            catch (Exception e2) { toast("Can't open settings"); }
        }
    }

    String[] numNames(int[] v) { String[] n = new String[v.length]; for (int i = 0; i < v.length; i++) n[i] = "" + v[i]; return n; }

    void showSettings(String p) {
        screen = "settings";
        page = p;
        setup();
        String[] titles = {"", "look", "home", "cal", "weather", "apps", "order", "phone", "system"};
        String[] names = {"SETTINGS", "APPEARANCE", "HOME SCREEN", "CALENDAR", "WEATHER", "APPS", "HOME APPS", "PHONE SETTINGS", "LAUNCHER"};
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
            srow(l, "PHONE SETTINGS", "WI-FI, DISPLAY...", () -> showSettings("phone"));
            srow(l, "APPEARANCE", TN2[themeIndex()], () -> showSettings("look"));
            srow(l, "HOME SCREEN", WN[sp.getInt("w1", 0)] + " / " + WN[sp.getInt("w2", 0)], () -> showSettings("home"));
            srow(l, "CALENDAR", has(Manifest.permission.READ_CALENDAR) ? "ALLOWED" : "NOT ALLOWED", () -> showSettings("cal"));
            srow(l, "WEATHER", onoff(sp.getBoolean("weather", false)), () -> showSettings("weather"));
            srow(l, "APPS", "HOME / HIDDEN / RARE", () -> showSettings("apps"));
            srow(l, "LAUNCHER", "", () -> showSettings("system"));
        } else if (p.equals("phone")) {
            srow(l, "OPEN PHONE SETTINGS APP", "", () -> openSetting("android.settings.SETTINGS"));
            String[][] ps = {{"WI-FI","android.settings.WIFI_SETTINGS"},{"BLUETOOTH","android.settings.BLUETOOTH_SETTINGS"},
                {"MOBILE NETWORK","android.settings.WIRELESS_SETTINGS"},{"AIRPLANE MODE","android.settings.AIRPLANE_MODE_SETTINGS"},
                {"VPN","android.settings.VPN_SETTINGS"},{"NFC","android.settings.NFC_SETTINGS"},
                {"DISPLAY","android.settings.DISPLAY_SETTINGS"},{"SOUND","android.settings.SOUND_SETTINGS"},
                {"BATTERY SAVER","android.settings.BATTERY_SAVER_SETTINGS"},{"STORAGE","android.settings.INTERNAL_STORAGE_SETTINGS"},
                {"APPS (MANAGE / UNINSTALL)","android.settings.APPLICATION_SETTINGS"},{"DEFAULT APPS","android.settings.MANAGE_DEFAULT_APPS_SETTINGS"},
                {"LOCATION","android.settings.LOCATION_SOURCE_SETTINGS"},{"SECURITY","android.settings.SECURITY_SETTINGS"},
                {"PRIVACY","android.settings.PRIVACY_SETTINGS"},{"DATE AND TIME","android.settings.DATE_SETTINGS"},
                {"LANGUAGE","android.settings.LOCALE_SETTINGS"},{"ACCESSIBILITY","android.settings.ACCESSIBILITY_SETTINGS"},
                {"DEVELOPER OPTIONS","android.settings.APPLICATION_DEVELOPMENT_SETTINGS"},{"ABOUT PHONE","android.settings.DEVICE_INFO_SETTINGS"}};
            for (final String[] s : ps) srow(l, s[0], "", () -> openSetting(s[1]));
        } else if (p.equals("look")) {
            final int theme = sp.getInt("theme", 0);
            srow(l, "THEME", TN2[Math.max(0, Math.min(TN2.length - 1, theme))], () ->
                choose("Theme", TN2, theme, w -> { sp.edit().putInt("theme", w).apply(); showSettings("look"); }));
            sec(l, "CUSTOM COLOURS");
            srow(l, "BACKGROUND", hex(sp.getInt("cbg", 0xFFABB890)), () -> pickColor("Background", sp.getInt("cbg", 0xFFABB890), col -> {
                sp.edit().putInt("cbg", col).putInt("theme", TN2.length - 1).apply(); showSettings("look"); }));
            srow(l, "TEXT AND ICONS", hex(sp.getInt("cfg", 0xFF1E2418)), () -> pickColor("Text and icons", sp.getInt("cfg", 0xFF1E2418), col -> {
                sp.edit().putInt("cfg", col).putInt("theme", TN2.length - 1).apply(); showSettings("look"); }));
            sec(l, "DAY AND NIGHT");
            srow(l, "FOLLOW SUN", onoff(sp.getBoolean("sun", false)), () -> {
                if (!sp.getBoolean("sun", false)) ensure(Manifest.permission.ACCESS_COARSE_LOCATION);
                toggle("sun", false);
            });
            final int dt = sp.getInt("dayTheme", 0), nt = sp.getInt("nightTheme", 1);
            srow(l, "DAY THEME", TN2[Math.max(0, Math.min(TN2.length - 1, dt))], () ->
                choose("Day theme", TN2, dt, w -> { sp.edit().putInt("dayTheme", w).apply(); showSettings("look"); }));
            srow(l, "NIGHT THEME", TN2[Math.max(0, Math.min(TN2.length - 1, nt))], () ->
                choose("Night theme", TN2, nt, w -> { sp.edit().putInt("nightTheme", w).apply(); showSettings("look"); }));
            sec(l, "GENERAL");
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
            note(l, "Hidden bars come back for a moment when you swipe from the screen edge. Swipe up from the bottom bar opens APPS, swipe down from the top area opens notifications.");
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
            sec(l, "HOME APPS");
            String[] ln = {"GRID", "LIST"};
            srow(l, "LAYOUT", pickName("hlayout", ln, i01, 0), () -> pick("hlayout", "Layout", ln, i01, 0));
            int[] cv = {3, 4, 5, 6};
            srow(l, "GRID COLUMNS", pickName("cols", numNames(cv), cv, 4), () -> pick("cols", "Columns", numNames(cv), cv, 4));
            int[] iz = {28, 36, 44, 50, 60, 72, 84};
            srow(l, "ICON SIZE", pickName("isize", numNames(iz), iz, 50), () -> pick("isize", "Icon size", numNames(iz), iz, 50));
            String[] st = {"PLAIN", "BOXED", "FILLED"};
            srow(l, "ICON STYLE", pickName("istyle", st, i012, 0), () -> pick("istyle", "Icon style", st, i012, 0));
            srow(l, "LABELS", onoff(sp.getBoolean("labels", true)), () -> toggle("labels", true));
            int[] ls = {9, 10, 11, 12, 13, 14, 16};
            srow(l, "LABEL SIZE", pickName("lsize", numNames(ls), ls, 12), () -> pick("lsize", "Label size", numNames(ls), ls, 12));
            int[] rg = {0, 4, 10, 16, 24, 32};
            srow(l, "ROW SPACING", pickName("rowgap", numNames(rg), rg, 10), () -> pick("rowgap", "Row spacing", numNames(rg), rg, 10));
            int[] cg = {0, 2, 6, 10, 16};
            srow(l, "COLUMN SPACING", pickName("colgap", numNames(cg), cg, 2), () -> pick("colgap", "Column spacing", numNames(cg), cg, 2));
            sec(l, "SCREEN");
            int[] ep = {6, 12, 20, 28, 36};
            srow(l, "SIDE PADDING", pickName("epad", numNames(ep), ep, 20), () -> pick("epad", "Side padding", numNames(ep), ep, 20));
            int[] tg = {0, 8, 16, 24, 36, 48};
            srow(l, "EXTRA TOP SPACE", pickName("topgap", numNames(tg), tg, 0), () -> pick("topgap", "Extra top space", numNames(tg), tg, 0));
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
            int[] mv = {3, 5, 8};
            srow(l, "MAX EVENTS SHOWN", pickName("cmax", numNames(mv), mv, 3), () -> pick("cmax", "Max events", numNames(mv), mv, 3));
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
            if (prov >= 1) srow(l, "API KEY", sp.getString("wkey", "").isEmpty() ? "NOT SET" : "SET", () -> textPref("wkey", "API key", false));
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
            String stt = !err.isEmpty() ? "ERROR" : (sp.contains("wt") ? "UPDATED " + fmtTime(sp.getLong("wt", 0)) : "NOT YET");
            srow(l, "LAST UPDATE", stt, () -> { if (!err.isEmpty()) new AlertDialog.Builder(this).setMessage(err).setPositiveButton("OK", null).show(); });
            srow(l, "REFRESH NOW", "", () -> { sp.edit().remove("werr").apply(); fetchWeather(true); toast("Refreshing"); });
            note(l, "Your API key is stored on this phone only. Open-Meteo needs no key.");
        } else if (p.equals("apps")) {
            srow(l, "HOME APPS (ORDER / REMOVE)", "" + ess().size(), () -> showSettings("order"));
            srow(l, "RARELY USED", "" + rareSet().size(), () -> pickApps("Rarely used apps", "rare"));
            srow(l, "HIDDEN APPS", "" + hidden().size(), () -> pickApps("Hidden apps", "hidden"));
            srow(l, "REFRESH APP LIST", "", () -> { appsDirty = true; showSettings("apps"); toast("App list refreshed"); });
            note(l, "RARELY USED apps move to their own tab in APPS. HIDDEN apps disappear from every list, which is handy for apps you can't uninstall. Tick or untick apps in the list to change them.");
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
                catch (Exception e) { openSetting("android.settings.SETTINGS"); }
            });
            srow(l, "LAUNCHER PERMISSIONS", "", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
            srow(l, "RESET ALL LAUNCHER SETTINGS", "", () -> confirm("Reset everything, including home apps, notes and habits?", () -> {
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
}
