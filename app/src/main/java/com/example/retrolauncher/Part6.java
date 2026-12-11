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

abstract class Part6 extends Part5 {
    int appsTab = 0, nAll = 0, nRare = 0;

    Set<String> rareSet() { return new HashSet<>(sp.getStringSet("rare", new HashSet<String>())); }

    LinearLayout iconBox(App a) {
        int isz = sp.getInt("isize", 50), style = sp.getInt("istyle", 0);
        LinearLayout w = new LinearLayout(this);
        w.setGravity(Gravity.CENTER);
        Drawable d = iconFor(a, style == 2 ? BG : FG);
        if (d == null) return null;
        int pad = style == 0 ? 0 : Math.max(3, isz / 7);
        w.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        if (style == 1) { GradientDrawable g = new GradientDrawable(); g.setStroke(dp(2), FG); w.setBackground(g); }
        else if (style == 2) w.setBackgroundColor(FG);
        w.addView(img(d, isz));
        return w;
    }

    @Override LinearLayout gridCell(final App a) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(sp.getInt("colgap", 2)), dp(sp.getInt("rowgap", 10)), dp(sp.getInt("colgap", 2)), dp(sp.getInt("rowgap", 10)));
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout ib = iconBox(a);
        if (ib != null) c.addView(ib);
        if (sp.getBoolean("labels", true) || ib == null) {
            TextView t = tv(a.label, sp.getInt("lsize", 12));
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(6), 0, 0);
            c.addView(t);
        }
        c.setOnClickListener(v -> launch(a));
        c.setOnLongClickListener(v -> { options(a); return true; });
        return c;
    }

    LinearLayout listCell(final App a) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(0, dp(sp.getInt("rowgap", 10) / 2 + 2), 0, dp(sp.getInt("rowgap", 10) / 2 + 2));
        LinearLayout ib = iconBox(a);
        if (ib != null) c.addView(ib);
        TextView t = tv(a.label, sp.getInt("lsize", 12) + 6);
        t.setPadding(dp(14), 0, 0, 0);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);
        c.setOnClickListener(v -> launch(a));
        c.setOnLongClickListener(v -> { options(a); return true; });
        return c;
    }

    @Override void showHome() {
        screen = "home";
        appsTab = 0;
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
        for (String key : ess()) { App a = find(key); if (a != null) eapps.add(a); }
        if (eapps.isEmpty()) {
            TextView hint = tv("Open APPS and hold an app to put it here.", 13);
            hint.setPadding(0, dp(24), 0, 0);
            list.addView(hint);
        }
        if (sp.getInt("hlayout", 0) == 1) {
            for (App a : eapps) list.addView(listCell(a));
        } else {
            int cols = Math.max(3, Math.min(6, sp.getInt("cols", 4)));
            for (int i = 0; i < eapps.size(); i += cols) {
                LinearLayout row = new LinearLayout(this);
                for (int j = 0; j < cols; j++) {
                    if (i + j < eapps.size()) row.addView(gridCell(eapps.get(i + j)));
                    else { View s = new View(this); s.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f)); row.addView(s); }
                }
                list.addView(row);
            }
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
                if (i == 1) playView = iv;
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

        updateInfo();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 10000);
        fetchWeather(false);
    }

    @Override void rebuildVisible() {
        Set<String> hid = hidden(), rare = rareSet();
        vis = new ArrayList<>();
        nAll = 0; nRare = 0;
        for (App a : all) {
            if (hid.contains(a.key)) continue;
            boolean r = rare.contains(a.key);
            if (r) nRare++; else nAll++;
            if ((appsTab == 1) == r) vis.add(a);
        }
        essSet = new HashSet<>(ess());
        Arrays.fill(firstPos, -1);
        for (int i = 0; i < vis.size(); i++) {
            int l = li(vis.get(i));
            if (firstPos[l] < 0) firstPos[l] = i;
        }
    }

    TextView tab(String s, boolean active) {
        TextView t = tv(s, 13);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        if (active) { t.setTextColor(BG); t.setBackgroundColor(FG); }
        else { GradientDrawable g = new GradientDrawable(); g.setStroke(dp(1), FG); t.setBackground(g); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, 0, dp(8), 0);
        t.setLayoutParams(lp);
        return t;
    }

    @Override void showApps() {
        screen = "apps";
        setup();
        rebuildVisible();
        LinearLayout c = col();
        LinearLayout tabs = new LinearLayout(this);
        TextView t0 = tab("ALL APPS (" + nAll + ")", appsTab == 0);
        TextView t1 = tab("RARELY USED (" + nRare + ")", appsTab == 1);
        t0.setOnClickListener(v -> { appsTab = 0; showApps(); });
        t1.setOnClickListener(v -> { appsTab = 1; showApps(); });
        tabs.addView(t0);
        tabs.addView(t1);
        c.addView(tabs);
        c.addView(gap(4));
        c.addView(tv("tap = open, hold = options", 12));
        c.addView(gap(6));

        final ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        lv.setCacheColorHint(Color.TRANSPARENT);
        lv.setVerticalScrollBarEnabled(false);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return vis.size(); }
            @Override public Object getItem(int i) { return vis.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                LinearLayout row;
                ImageView iv;
                TextView t;
                if (cv == null) {
                    row = new LinearLayout(Part6.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(6), 0, dp(6));
                    iv = new ImageView(Part6.this);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
                    t = tv("", 18);
                    t.setPadding(dp(12), 0, 0, 0);
                    t.setSingleLine(true);
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(iv);
                    row.addView(t);
                } else {
                    row = (LinearLayout) cv;
                    iv = (ImageView) row.getChildAt(0);
                    t = (TextView) row.getChildAt(1);
                }
                App a = vis.get(i);
                Drawable d = iconFor(a, FG);
                iv.setImageDrawable(d);
                iv.setVisibility(d == null ? View.GONE : View.VISIBLE);
                t.setTextColor(FG);
                t.setText((essSet.contains(a.key) ? "* " : "") + a.label);
                return row;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, pos, id) -> launch(vis.get(pos)));
        lv.setOnItemLongClickListener((p, v, pos, id) -> { options(vis.get(pos)); return true; });

        LinearLayout body = new LinearLayout(this);
        body.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        lv.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
        body.addView(lv);
        final IndexBar bar = new IndexBar(this);
        bar.setLayoutParams(new LinearLayout.LayoutParams(dp(28), -1));
        for (int i = 0; i < 27; i++) bar.present[i] = firstPos[i] >= 0;
        body.addView(bar);
        c.addView(body);
        TextView back = button("< BACK");
        back.setOnClickListener(v -> showHome());
        c.addView(back);
        root.addView(c);

        final TextView bubble = tv("A", 40);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setStroke(dp(2), FG);
        bubble.setBackground(bg);
        bubble.setLayoutParams(new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
        bubble.setVisibility(View.GONE);
        root.addView(bubble);

        bar.onSel = i -> {
            int j = i;
            while (j < 27 && firstPos[j] < 0) j++;
            if (j >= 27) { j = i; while (j >= 0 && firstPos[j] < 0) j--; }
            if (j < 0) return;
            lv.setSelectionFromTop(firstPos[j], 0);
            bubble.setText(LETTERS.substring(j, j + 1));
            bubble.setVisibility(View.VISIBLE);
        };
        bar.onUp = () -> bubble.setVisibility(View.GONE);
    }

    @Override void options(final App a) {
        final List<String> ess = ess();
        final boolean on = ess.contains(a.key);
        final boolean rare = rareSet().contains(a.key);
        String[] items = { on ? "Remove from home" : "Add to home", rare ? "Move back to ALL APPS" : "Move to RARELY USED", "Hide app" };
        new AlertDialog.Builder(this).setTitle(a.label).setItems(items, (dlg, w) -> {
            if (w == 0) {
                if (on) ess.remove(a.key); else ess.add(a.key);
                saveEss(ess);
            } else if (w == 1) {
                Set<String> r = rareSet();
                if (rare) r.remove(a.key); else r.add(a.key);
                sp.edit().putStringSet("rare", r).apply();
            } else {
                Set<String> hh = hidden(); hh.add(a.key);
                sp.edit().putStringSet("hidden", hh).apply();
                ess.remove(a.key); saveEss(ess);
            }
            if (screen.equals("home")) showHome(); else showApps();
        }).show();
    }
                     }
