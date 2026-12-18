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

public class HomeActivity extends LauncherActivity {
    // ---------- multi-select in the app list ----------
    boolean selecting = false;
    Set<String> sel = new HashSet<>();
    LinearLayout curC, curBar;
    View curBack;
    TextView curSelBtn, curCount;
    BaseAdapter curWrap;

    @Override void showHome() {
        selecting = false;
        sel.clear();
        super.showHome();
        try {
            LinearLayout c = (LinearLayout) root.getChildAt(0);
            LinearLayout h = (LinearLayout) c.getChildAt(0);
            View date = h.getChildAt(0);
            date.setOnClickListener(v -> openCalendarApp());
            tap(timeView, () -> openClockApp());
            tap(batView, () -> openBattery());
            tap(vpnView, () -> openTailscale());
        } catch (Exception e) { }
    }

    @Override public void onBackPressed() {
        if (screen.equals("apps") && selecting) { setSelecting(false); return; }
        super.onBackPressed();
    }

    @Override void showApps() {
        super.showApps();
        try { decorateApps(); } catch (Exception e) { }
    }

    ListView findList(View v) {
        if (v instanceof ListView) return (ListView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ListView r = findList(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    void decorateApps() {
        final LinearLayout c = (LinearLayout) root.getChildAt(0);
        final ListView lv = findList(c);
        if (lv == null) return;
        final LinearLayout tabs = (LinearLayout) c.getChildAt(0);
        final BaseAdapter orig = adapter;
        curC = c;
        curBack = c.getChildAt(c.getChildCount() - 1);
        try { ((TextView) c.getChildAt(2)).setText("tap = open, hold = select several"); } catch (Exception e) { }

        curWrap = new BaseAdapter() {
            @Override public int getCount() { return orig.getCount(); }
            @Override public Object getItem(int i) { return orig.getItem(i); }
            @Override public long getItemId(int i) { return orig.getItemId(i); }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                View v = orig.getView(i, cv, parent);
                try {
                    TextView t = (TextView) ((LinearLayout) v).getChildAt(1);
                    boolean on = selecting && sel.contains(vis.get(i).key);
                    if (selecting) t.setText((on ? "[x] " : "[ ] ") + t.getText());
                    v.setBackgroundColor(on ? ((FG & 0x00FFFFFF) | 0x33000000) : Color.TRANSPARENT);
                } catch (Exception e) { }
                return v;
            }
        };
        adapter = curWrap;
        lv.setAdapter(curWrap);

        curSelBtn = tab(selecting ? "DONE" : "SELECT", false);
        curSelBtn.setOnClickListener(v -> setSelecting(!selecting));
        tabs.addView(curSelBtn);

        curBar = new LinearLayout(this);
        curBar.setGravity(Gravity.CENTER_VERTICAL);
        curCount = tv("0 selected", 12);
        curCount.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView all = button("ALL");
        all.setOnClickListener(v -> {
            boolean everything = sel.size() >= vis.size();
            sel.clear();
            if (!everything) for (App a : vis) sel.add(a.key);
            curWrap.notifyDataSetChanged();
            updateCount();
        });
        TextView act = button("ACTIONS");
        act.setOnClickListener(v -> showActions());
        curBar.addView(curCount);
        curBar.addView(all);
        curBar.addView(act);

        lv.setOnItemClickListener((p, v, pos, id) -> {
            App a = vis.get(pos);
            if (selecting) {
                if (!sel.remove(a.key)) sel.add(a.key);
                curWrap.notifyDataSetChanged();
                updateCount();
            } else launch(a);
        });
        lv.setOnItemLongClickListener((p, v, pos, id) -> {
            App a = vis.get(pos);
            if (!selecting) setSelecting(true);
            sel.add(a.key);
            curWrap.notifyDataSetChanged();
            updateCount();
            return true;
        });

        if (selecting) {
            c.removeViewAt(c.getChildCount() - 1);
            c.addView(curBar);
            updateCount();
        }
    }

    void setSelecting(boolean on) {
        selecting = on;
        sel.clear();
        if (curC == null) return;
        int last = curC.getChildCount() - 1;
        curC.removeViewAt(last);
        curC.addView(on ? curBar : curBack);
        curSelBtn.setText(on ? "DONE" : "SELECT");
        updateCount();
        curWrap.notifyDataSetChanged();
    }

    void updateCount() { if (curCount != null) curCount.setText(sel.size() + " selected"); }

    void showActions() {
        if (sel.isEmpty()) { toast("Nothing selected yet"); return; }
        String[] items = { "Hide", appsTab == 1 ? "Move to ALL APPS" : "Move to RARELY USED", "Add to home", "Remove from home" };
        new AlertDialog.Builder(this).setTitle(sel.size() + " apps").setItems(items, (d, w) -> applyAction(w)).show();
    }

    void applyAction(int w) {
        Set<String> keys = new HashSet<>(sel);
        if (w == 0) {
            Set<String> h = hidden();
            h.addAll(keys);
            sp.edit().putStringSet("hidden", h).apply();
            List<String> es = ess();
            es.removeAll(keys);
            saveEss(es);
        } else if (w == 1) {
            Set<String> r = rareSet();
            if (appsTab == 1) r.removeAll(keys); else r.addAll(keys);
            sp.edit().putStringSet("rare", r).apply();
        } else if (w == 2) {
            List<String> es = ess();
            for (App a : vis) if (keys.contains(a.key) && !es.contains(a.key)) es.add(a.key);
            saveEss(es);
        } else {
            List<String> es = ess();
            es.removeAll(keys);
            saveEss(es);
        }
        selecting = false;
        sel.clear();
        toast(keys.size() + " apps updated");
        showApps();
    }

    // ---------- tap actions on the home screen ----------
    void tap(TextView v, Runnable r) {
        if (v != null && v.getParent() instanceof View) ((View) v.getParent()).setOnClickListener(x -> r.run());
    }

    App findByWords(String... words) {
        for (String w : words)
            for (App a : all)
                if ((a.label + " " + a.pkg).toLowerCase(Locale.US).contains(w)) return a;
        return null;
    }

    void openClockApp() {
        App a = findByWords("clock", "alarm");
        if (a != null) { launch(a); return; }
        try { startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("No clock app found"); }
    }

    void openCalendarApp() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Exception e) { }
        App a = findByWords("calendar");
        if (a != null) { launch(a); return; }
        toast("No calendar app found");
    }

    void openBattery() {
        try { startActivity(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
        catch (Exception e) { }
        try { startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Can't open battery settings"); }
    }

    void openTailscale() {
        App a = findByWords("tailscale");
        if (a != null) { launch(a); return; }
        toast("Tailscale not found");
    }
}
