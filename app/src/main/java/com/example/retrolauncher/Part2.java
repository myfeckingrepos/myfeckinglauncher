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

abstract class Part2 extends Part1 {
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
        String key = "s:" + kind + ":" + FG;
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
                    else if (kind.equals("play")) on = x >= 2 && x <= 9 - Math.abs(y - 5);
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

    Drawable rawIcon(App a) {
        try {
            if (a.sid != null) {
                ShortcutInfo si = sinfo.get(a.key);
                LauncherApps la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                return la.getShortcutIconDrawable(si, 0);
            }
            return getPackageManager().getActivityIcon(new ComponentName(a.pkg, a.cls));
        } catch (Exception e) {
            return null;
        }
    }

    Drawable pixelate(Drawable d, int fg) {
        if (d == null) return null;
        try {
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
                    if (lum < 100) out.setPixel(x, y, fg);
                    else if (lum < 190) out.setPixel(x, y, (fg & 0x00FFFFFF) | 0x88000000);
                }
            }
            BitmapDrawable bd = new BitmapDrawable(getResources(), out);
            bd.setFilterBitmap(false);
            return bd;
        } catch (Exception e) {
            return null;
        }
    }

    Drawable iconFor(App a, int fg) {
        int mode = sp.getInt("icons", 0);
        if (mode == 2) return null;
        String key = "a:" + a.key + ":" + mode + ":" + fg;
        Drawable c = iconCache.get(key);
        if (c != null) return c;
        Drawable d = null;
        if (mode == 0 && a.sid == null) {
            String g = glyphFor(a);
            if (g != null) {
                for (int i = 0; i < Glyphs.GN.length; i++)
                    if (Glyphs.GN[i].equals(g)) d = fromBits(Glyphs.GD[i], 16, 16, fg);
            }
        }
        if (d == null) d = pixelate(rawIcon(a), fg);
        if (d != null) iconCache.put(key, d);
        return d;
    }

    ImageView img(Drawable d, int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(d);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    // ---------- location, sun, info ----------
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
        if (!sp.getBoolean("weather", false) || !sp.contains("wtc")) return "";
        float c = sp.getFloat("wtc", 0);
        int u = sp.getInt("units", 0);
        int f = Math.round(c * 9 / 5 + 32), cc = Math.round(c);
        String t = u == 1 ? cc + "\u00B0C" : (u == 2 ? f + "\u00B0F" : f + "\u00B0F / " + cc + "\u00B0C");
        String cond = sp.getString("wtxt", "");
        if (sp.getBoolean("wcond", false) && !cond.isEmpty()) t += "  " + cond.toUpperCase(Locale.US);
        return t;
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

    void updateBattery() {
        if (batView == null) return;
        int pct = -1;
        boolean plugged = false;
        try {
            BatteryManager bm = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
            pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        } catch (Exception e) { }
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0;
            if (pct < 0 || pct > 100) {
                int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                pct = lv < 0 ? 0 : Math.round(lv * 100f / Math.max(1, sc));
            }
        }
        if (pct < 0 || pct > 100) pct = 0;
        batView.setText(pct + "%" + (plugged ? "+" : ""));
        if (batDots != null) fillDots(batDots, (pct + 19) / 20, 5);
    }

    void updateInfo() {
        if (timeView != null) timeView.setText(fmtTime(System.currentTimeMillis()));
        if (tempView != null) tempView.setText(tempText());
        if (vpnView != null) vpnView.setText(vpnOn() ? "ON" : "OFF");
        updateBattery();
        updatePlay();
    }

    void updatePlay() {
        if (playView == null) return;
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            playView.setImageDrawable(shape(am.isMusicActive() ? "pause" : "play"));
        } catch (Exception e) { }
    }

    void media(int key) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            long t = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0));
        } catch (Exception e) { }
        handler.postDelayed(() -> updatePlay(), 500);
        handler.postDelayed(() -> updatePlay(), 1500);
    }

    // ---------- weather ----------
    String httpGet(String u) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", "RetroLauncher");
        int code = h.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        BufferedReader br = new BufferedReader(new InputStreamReader(h.getInputStream()));
        StringBuilder sb = new StringBuilder();
        String ln;
        while ((ln = br.readLine()) != null) sb.append(ln);
        br.close();
        return sb.toString();
    }

    Object jget(Object root, String path) {
        Object cur = root;
        for (String part : path.split("\\.")) {
            if (part.isEmpty()) continue;
            try {
                if (cur instanceof JSONObject) cur = ((JSONObject) cur).opt(part);
                else if (cur instanceof JSONArray) cur = ((JSONArray) cur).opt(Integer.parseInt(part));
                else return null;
            } catch (Exception e) { return null; }
            if (cur == null) return null;
        }
        return cur;
    }

    double[] weatherLoc() {
        if (sp.getInt("wloc", 0) == 1 && sp.contains("mlat")) return new double[]{sp.getFloat("mlat", 0), sp.getFloat("mlon", 0)};
        return getLoc();
    }

    String wname(int c) {
        if (c == 0) return "clear";
        if (c <= 2) return "partly cloudy";
        if (c == 3) return "cloudy";
        if (c == 45 || c == 48) return "fog";
        if (c <= 57) return "drizzle";
        if (c <= 67) return "rain";
        if (c <= 77) return "snow";
        if (c <= 82) return "showers";
        if (c <= 86) return "snow showers";
        return "storm";
    }

    void fetchWeather(boolean force) {
        if (!sp.getBoolean("weather", false) || fetching) return;
        long every = sp.getInt("wint", 30) * 60000L;
        if (!force && sp.contains("wtc") && System.currentTimeMillis() - sp.getLong("wt", 0) < every) return;
        final int prov = sp.getInt("wprov", 0);
        final String key = sp.getString("wkey", "").trim();
        final String tmpl = sp.getString("wurl", "");
        final double[] loc = weatherLoc();
        if (loc == null && !(prov == 3 && !tmpl.contains("{lat}"))) {
            sp.edit().putString("werr", "No location (allow location or set a city)").apply();
            return;
        }
        if ((prov == 1 || prov == 2) && key.isEmpty()) {
            sp.edit().putString("werr", "API key missing").apply();
            return;
        }
        fetching = true;
        new Thread(() -> {
            try {
                String lat = loc == null ? "0" : String.valueOf(loc[0]), lon = loc == null ? "0" : String.valueOf(loc[1]);
                String k = URLEncoder.encode(key, "UTF-8");
                String url, tPath, cPath = "";
                boolean fahr = false;
                if (prov == 1) {
                    url = "https://api.openweathermap.org/data/2.5/weather?lat=" + lat + "&lon=" + lon + "&units=metric&appid=" + k;
                    tPath = "main.temp"; cPath = "weather.0.main";
                } else if (prov == 2) {
                    url = "https://api.weatherapi.com/v1/current.json?key=" + k + "&q=" + lat + "," + lon;
                    tPath = "current.temp_c"; cPath = "current.condition.text";
                } else if (prov == 3) {
                    url = tmpl.replace("{lat}", lat).replace("{lon}", lon).replace("{key}", k);
                    tPath = sp.getString("wtpath", "");
                    cPath = sp.getString("wcpath", "");
                    fahr = sp.getInt("wcunit", 0) == 1;
                } else {
                    url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                            + "&current=temperature_2m,weather_code";
                    tPath = "current.temperature_2m";
                }
                Object rootObj = new JSONTokener(httpGet(url)).nextValue();
                Object tv = jget(rootObj, tPath);
                double t;
                if (tv instanceof Number) t = ((Number) tv).doubleValue();
                else if (tv instanceof String) t = Double.parseDouble((String) tv);
                else throw new Exception("Temperature not found at path: " + tPath);
                if (fahr) t = (t - 32) * 5 / 9;
                String cond = "";
                if (prov == 0) {
                    Object code = jget(rootObj, "current.weather_code");
                    if (code instanceof Number) cond = wname(((Number) code).intValue());
                } else if (!cPath.isEmpty()) {
                    Object cv = jget(rootObj, cPath);
                    if (cv != null) cond = String.valueOf(cv);
                }
                sp.edit().putFloat("wtc", (float) t).putString("wtxt", cond)
                    .putLong("wt", System.currentTimeMillis()).remove("werr").apply();
            } catch (Exception e) {
                String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                sp.edit().putString("werr", m).apply();
            }
            fetching = false;
            runOnUiThread(() -> { updateInfo(); if (screen.equals("settings") && page.equals("weather")) showSettings("weather"); });
        }).start();
    }

    void searchCity(final String name) {
        new Thread(() -> {
            try {
                String body = httpGet("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(name, "UTF-8"));
                JSONObject r = new JSONObject(body).getJSONArray("results").getJSONObject(0);
                String nm = r.optString("name") + (r.has("country") ? ", " + r.optString("country") : "");
                sp.edit().putFloat("mlat", (float) r.getDouble("latitude")).putFloat("mlon", (float) r.getDouble("longitude"))
                    .putString("mname", nm).putInt("wloc", 1).apply();
                runOnUiThread(() -> {
                    toast("Location: " + nm);
                    if (screen.equals("settings")) showSettings(page);
                    fetchWeather(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("City not found"));
            }
        }).start();
    }
}
