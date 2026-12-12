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
    @Override void showHome() {
        super.showHome();
        try {
            LinearLayout c = (LinearLayout) root.getChildAt(0);
            LinearLayout h = (LinearLayout) c.getChildAt(0);
            View date = h.getChildAt(0);
            date.setOnClickListener(v -> openCalendarApp());
            if (timeView != null && timeView.getParent() instanceof View) {
                ((View) timeView.getParent()).setOnClickListener(v -> openClockApp());
            }
        } catch (Exception e) { }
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
}
