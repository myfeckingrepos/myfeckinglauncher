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

abstract class Part4 extends Part3 {
    // ---------- app list with A-Z index ----------
    void rebuildVisible() {
        Set<String> hid = hidden();
        vis = new ArrayList<>();
        for (App a : all) if (!hid.contains(a.key)) vis.add(a);
        essSet = new HashSet<>(ess());
        Arrays.fill(firstPos, -1);
        for (int i = 0; i < vis.size(); i++) {
            int l = li(vis.get(i));
            if (firstPos[l] < 0) firstPos[l] = i;
        }
    }

    void showApps() {
        screen = "apps";
        setup();
        rebuildVisible();
        LinearLayout c = col();
        c.addView(tv("ALL APPS", 20));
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
                    row = new LinearLayout(Part4.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(6), 0, dp(6));
                    iv = new ImageView(Part4.this);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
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
        bubble.setBackgroundColor(BG);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setStroke(dp(2), FG);
        bubble.setBackground(bg);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER);
        bubble.setLayoutParams(bp);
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

    void options(final App a) {
        final List<String> ess = ess();
        final boolean on = ess.contains(a.key);
        String[] items = { on ? "Remove from home" : "Add to home", "Hide app" };
        new AlertDialog.Builder(this).setTitle(a.label).setItems(items, (dlg, w) -> {
            if (w == 0) {
                if (on) ess.remove(a.key);
                else if (ess.size() >= MAX_ESS) { toast("Home is full (" + MAX_ESS + ")"); return; }
                else ess.add(a.key);
                saveEss(ess);
            } else {
                Set<String> hh = hidden(); hh.add(a.key);
                sp.edit().putStringSet("hidden", hh).apply();
                ess.remove(a.key); saveEss(ess);
            }
            if (screen.equals("home")) showHome();
            else if (screen.equals("apps")) {
                rebuildVisible();
                if (adapter != null) adapter.notifyDataSetChanged();
            }
        }).show();
    }
          }
