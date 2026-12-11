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

abstract class Part3 extends Part2 {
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
        Drawable d = iconFor(a, FG);
        if (d != null) c.addView(img(d, 50));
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
    }
