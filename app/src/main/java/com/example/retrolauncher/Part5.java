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

abstract class Part5 extends Part4 {
    static final String[] TN2 = {"LCD","DARK","AMBER","ICE","PAPER","TERMINAL","BACKLIGHT","GAMEBOY","SEPIA","MIDNIGHT","ROSE","FOREST","OCEAN","MONO","INVERT","CUSTOM"};
    static final int[] TB2 = {0xFFABB890,0xFF1C2118,0xFF1A1000,0xFFDCEBFA,0xFFF2F2F2,0xFF000000,0xFF062A2E,0xFF9BBC0F,0xFFF1E6CC,0xFF0B1020,0xFFF6DDE2,0xFF14231A,0xFFD3EAEE,0xFFFFFFFF,0xFF000000,0xFFABB890};
    static final int[] TF2 = {0xFF1E2418,0xFFABB890,0xFFFFB000,0xFF123A66,0xFF111111,0xFF33FF55,0xFF7FFFE0,0xFF0F380F,0xFF4A3724,0xFFC9D6FF,0xFF5A1F33,0xFFA9D8A4,0xFF0B3C49,0xFF000000,0xFFFFFFFF,0xFF1E2418};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int l, t, r, bt;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = ins.getInsets(WindowInsets.Type.systemBars());
                l = i.left; t = i.top; r = i.right; bt = i.bottom;
            } else {
                l = ins.getSystemWindowInsetLeft(); t = ins.getSystemWindowInsetTop();
                r = ins.getSystemWindowInsetRight(); bt = ins.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, bt);
            return ins;
        });
    }

    @Override int themeIndex() {
        int t;
        if (sp.getBoolean("sun", false)) t = isNight() ? sp.getInt("nightTheme", 1) : sp.getInt("dayTheme", 0);
        else t = sp.getInt("theme", 0);
        return (t >= 0 && t < TN2.length) ? t : 0;
    }

    @Override void setup() {
        int ti = themeIndex();
        if (ti == TN2.length - 1) { BG = sp.getInt("cbg", 0xFFABB890); FG = sp.getInt("cfg", 0xFF1E2418); }
        else { BG = TB2[ti]; FG = TF2[ti]; }
        scale = new float[]{0.9f, 1f, 1.15f}[Math.max(0, Math.min(2, sp.getInt("tsize", 1)))];
        lightBg = (Color.red(BG) * 299 + Color.green(BG) * 587 + Color.blue(BG) * 114) / 1000 > 128;
        root.removeAllViews();
        root.setBackgroundColor(BG);
        applyBars();
        timeView = null; batView = null; vpnView = null; tempView = null; batDots = null; playView = null;
        if (appsDirty || all.isEmpty()) loadApps();
        warm();
    }

    @Override void applyBars() {
        boolean hideS = sp.getBoolean("hidestatus", false), hideN = sp.getBoolean("hidenav", false);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        try { w.setNavigationBarContrastEnforced(false); } catch (Throwable e) { }
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        w.setAttributes(lp);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(lightBg ? light : 0, light);
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (hideS) c.hide(WindowInsets.Type.statusBars()); else c.show(WindowInsets.Type.statusBars());
                if (hideN) c.hide(WindowInsets.Type.navigationBars()); else c.show(WindowInsets.Type.navigationBars());
            }
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (lightBg) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (hideS) f |= View.SYSTEM_UI_FLAG_FULLSCREEN;
            if (hideN) f |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE;
            w.getDecorView().setSystemUiVisibility(f);
        }
        root.requestApplyInsets();
    }

    @Override LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int ep = sp.getInt("epad", 20);
        l.setPadding(dp(ep), dp(ep + sp.getInt("topgap", 0)), dp(ep), dp(Math.max(10, ep - 4)));
        return l;
    }

    @Override boolean handlePin(Intent i) {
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
                    if (!es.contains(key)) { es.add(key); saveEss(es); }
                    appsDirty = true;
                    CharSequence lab = si.getShortLabel();
                    toast("Added " + (lab == null ? "shortcut" : lab.toString()));
                }
            }
        } catch (Exception e) { toast("Could not add shortcut"); }
        return true;
    }

    // ---------- higher resolution icons ----------
    Drawable fromGlyph(String hex, int color) {
        int n = 32;
        Bitmap bm = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < n; y++) {
            long row = Long.parseLong(hex.substring(y * 8, y * 8 + 8), 16);
            for (int x = 0; x < n; x++) if (((row >> (31 - x)) & 1L) != 0) bm.setPixel(x, y, color);
        }
        BitmapDrawable bd = new BitmapDrawable(getResources(), bm);
        bd.setFilterBitmap(false);
        return bd;
    }

    Drawable pixelate32(Drawable d, int fg) {
        if (d == null) return null;
        try {
            int n = 32;
            Bitmap src = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(src);
            d.setBounds(0, 0, n, n);
            d.draw(cv);
            Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            int[][] bayer = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
            for (int x = 0; x < n; x++) {
                for (int y = 0; y < n; y++) {
                    int p = src.getPixel(x, y);
                    if (Color.alpha(p) < 100) continue;
                    int lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000;
                    int thr = (bayer[y & 3][x & 3] * 16) - 120;
                    if (lum + thr * 0.35f < 150) out.setPixel(x, y, fg);
                }
            }
            BitmapDrawable bd = new BitmapDrawable(getResources(), out);
            bd.setFilterBitmap(false);
            return bd;
        } catch (Exception e) {
            return null;
        }
    }

    @Override Drawable iconFor(App a, int fg) {
        int mode = sp.getInt("icons", 0);
        if (mode == 2) return null;
        String key = "b:" + a.key + ":" + mode + ":" + fg;
        Drawable c = iconCache.get(key);
        if (c != null) return c;
        Drawable d = null;
        if (mode == 0 && a.sid == null) {
            String g = glyphFor(a);
            if (g != null) {
                for (int i = 0; i < Glyphs.GN.length; i++)
                    if (Glyphs.GN[i].equals(g)) d = fromGlyph(Glyphs.GD[i], fg);
            }
        }
        if (d == null) d = pixelate32(rawIcon(a), fg);
        if (d != null) iconCache.put(key, d);
        return d;
    }

    // ---------- pickers ----------
    void pickColor(String title, int cur, final Consumer<Integer> cb) {
        final String[] hx = {"000000","1C2118","333333","666666","999999","FFFFFF","F2F2F2","F1E6CC","DCEBFA","D3EAEE","F6DDE2","ABB890",
            "0F380F","14231A","33FF55","9BBC0F","A9D8A4","2E7D32","0B1020","123A66","1E88E5","7FFFE0","C9D6FF","7E57C2",
            "1A1000","4A3724","FFB000","FF7043","E53935","5A1F33","FFF59D","FFD54F","F48FB1","CE93D8","80DEEA","FF5252"};
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        final AlertDialog[] dlg = new AlertDialog[1];
        for (int r = 0; r < 6; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 6; k++) {
                final int col = Color.parseColor("#" + hx[r * 6 + k]);
                View v = new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                v.setLayoutParams(lp);
                GradientDrawable g = new GradientDrawable();
                g.setColor(col);
                g.setStroke(dp(1), 0x66808080);
                v.setBackground(g);
                v.setOnClickListener(x -> { cb.accept(col); dlg[0].dismiss(); });
                row.addView(v);
            }
            box.addView(row);
        }
        sv.addView(box);
        dlg[0] = new AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setNeutralButton("HEX...", (d, w) -> editText("Hex colour, e.g. 1E2418", String.format("%06X", cur & 0xFFFFFF), false, txt -> {
                try { cb.accept(Color.parseColor("#" + txt.replace("#", "").trim())); }
                catch (Exception e) { toast("Use 6 hex digits"); }
            }))
            .setNegativeButton("Cancel", null).create();
        dlg[0].show();
    }

    void pickApps(String title, final String key) {
        final List<App> list = new ArrayList<>(all);
        final Set<String> cur = new HashSet<>(sp.getStringSet(key, new HashSet<String>()));
        String[] names = new String[list.size()];
        final boolean[] on = new boolean[list.size()];
        for (int i = 0; i < names.length; i++) { names[i] = list.get(i).label; on[i] = cur.contains(list.get(i).key); }
        new AlertDialog.Builder(this).setTitle(title)
            .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
            .setPositiveButton("OK", (d, w) -> {
                Set<String> out = new HashSet<>(cur);
                for (App a : list) out.remove(a.key);
                List<String> es = ess();
                for (int i = 0; i < on.length; i++) if (on[i]) { out.add(list.get(i).key); if (key.equals("hidden")) es.remove(list.get(i).key); }
                saveEss(es);
                sp.edit().putStringSet(key, out).apply();
                showSettings(page);
            })
            .setNegativeButton("Cancel", null).show();
    }
          }
