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
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

public class LauncherActivity extends MainActivity {
    static final int S_IDLE = 0, S_LISTEN = 1, S_THINK = 2, S_TALK = 3, S_ERR = 4, S_SLEEP = 5, S_WAKE = 6, S_GROGGY = 7;
    volatile int aiState = S_SLEEP;
    volatile boolean aiCancel = false, aiStreamDone = true;
    java.util.concurrent.atomic.AtomicInteger ttsPending = new java.util.concurrent.atomic.AtomicInteger(0);
    String aiStatus = "ASLEEP - TAP TO WAKE", aiQuestion = "", aiReply = "", pendingSpeech = "", aiLinksRaw = "";
    boolean needsWarm = true, inLinks = false;
    long wakeStart = 0;
    List<String[]> aiLinks = new ArrayList<>();
    LinearLayout aiLinksBox;
    Runnable sleepRun = new Runnable() {
        @Override public void run() {
            if (aiState == S_IDLE || aiState == S_ERR) { needsWarm = true; setAi(S_SLEEP, "ASLEEP - TAP TO WAKE"); }
        }
    };
    TextView aiReplyView, aiStatusView;
    View aiFace;
    SpeechRecognizer recognizer;
    TextToSpeech tts;
    boolean ttsReady = false;
    int utt = 0;

    class FaceView extends View {
        Paint p = new Paint();
        int t = 0, nextBlink = 20;
        Runnable loop = new Runnable() {
            @Override public void run() { t++; invalidate(); postDelayed(this, 130); }
        };
        FaceView(Context c) { super(c); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(loop); postDelayed(loop, 130); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(loop); super.onDetachedFromWindow(); }
        void r(Canvas c, float u, float ox, float oy, int x, int y, int w, int h) {
            c.drawRect(ox + x * u, oy + y * u, ox + (x + w) * u, oy + (y + h) * u, p);
        }
        @Override protected void onDraw(Canvas c) {
            p.setColor(FG);
            float u = (float) Math.floor(Math.min(getWidth() / 32f, getHeight() / 18f));
            if (u < 1) u = 1;
            float ox = (getWidth() - 32 * u) / 2f, oy = (getHeight() - 18 * u) / 2f;
            int st = aiState;
            boolean blink = (st == S_IDLE || st == S_TALK) && t >= nextBlink && t < nextBlink + 2;
            if (t >= nextBlink + 2) nextBlink = t + 15 + (int) (Math.random() * 25);
            if (st == S_SLEEP) {
                r(c, u, ox, oy, 7, 8, 5, 1); r(c, u, ox, oy, 20, 8, 5, 1);
                r(c, u, ox, oy, 6, 7, 1, 1); r(c, u, ox, oy, 12, 7, 1, 1);
                r(c, u, ox, oy, 19, 7, 1, 1); r(c, u, ox, oy, 25, 7, 1, 1);
                r(c, u, ox, oy, 14, 13, 4, ((t / 8) % 2 == 0) ? 1 : 2);
                for (int k = 0; k < 2; k++) {
                    int ph = (t / 2 + k * 12) % 24;
                    int zx = 22 + ph / 6, zy = 9 - ph / 3;
                    if (k == 0) { r(c, u, ox, oy, zx, zy, 3, 1); r(c, u, ox, oy, zx + 1, zy + 1, 1, 1); r(c, u, ox, oy, zx, zy + 2, 3, 1); }
                    else { r(c, u, ox, oy, zx, zy, 5, 1); r(c, u, ox, oy, zx + 3, zy + 1, 1, 1); r(c, u, ox, oy, zx + 2, zy + 2, 1, 1); r(c, u, ox, oy, zx + 1, zy + 3, 1, 1); r(c, u, ox, oy, zx, zy + 4, 5, 1); }
                }
            } else if (st == S_WAKE) {
                float pr = Math.min(1f, (System.currentTimeMillis() - wakeStart) / 1300f);
                int eh = pr < 0.2f ? 1 : pr < 0.4f ? 2 : pr < 0.55f ? 1 : pr < 0.8f ? 4 : 7;
                r(c, u, ox, oy, 7, 11 - eh, 5, eh); r(c, u, ox, oy, 20, 11 - eh, 5, eh);
                int mh = pr < 0.3f ? 1 : pr < 0.7f ? 5 : 2;
                r(c, u, ox, oy, 12, 12, 8, mh);
            } else if (st == S_GROGGY) {
                int[] hs = {2, 3, 1};
                int h = hs[(t / 6) % 3];
                r(c, u, ox, oy, 7, 7, 5, 1); r(c, u, ox, oy, 20, 7, 5, 1);
                r(c, u, ox, oy, 7, 8, 5, h); r(c, u, ox, oy, 20, 8, 5, h);
                if ((t / 4) % 2 == 0) { r(c, u, ox, oy, 12, 13, 3, 1); r(c, u, ox, oy, 15, 14, 3, 1); r(c, u, ox, oy, 18, 13, 3, 1); }
                else { r(c, u, ox, oy, 12, 14, 3, 1); r(c, u, ox, oy, 15, 13, 3, 1); r(c, u, ox, oy, 18, 14, 3, 1); }
                int n = (t / 4) % 4;
                for (int i = 0; i < n; i++) r(c, u, ox, oy, 11 + i * 4, 16, 2, 1);
                r(c, u, ox, oy, 27, 3, 3, 1); r(c, u, ox, oy, 28, 4, 1, 1); r(c, u, ox, oy, 27, 5, 3, 1);
            } else if (st == S_ERR) {
                for (int i = 0; i < 5; i++) {
                    r(c, u, ox, oy, 7 + i, 5 + i, 1, 1); r(c, u, ox, oy, 11 - i, 5 + i, 1, 1);
                    r(c, u, ox, oy, 20 + i, 5 + i, 1, 1); r(c, u, ox, oy, 24 - i, 5 + i, 1, 1);
                }
                r(c, u, ox, oy, 12, 14, 8, 1); r(c, u, ox, oy, 11, 15, 1, 1); r(c, u, ox, oy, 20, 15, 1, 1);
            } else if (st == S_LISTEN) {
                r(c, u, ox, oy, 6, 3, 6, 9); r(c, u, ox, oy, 20, 3, 6, 9);
                r(c, u, ox, oy, 5, 1, 8, 1); r(c, u, ox, oy, 19, 1, 8, 1);
                r(c, u, ox, oy, 14, 14, 4, 1); r(c, u, ox, oy, 14, 16, 4, 1);
                r(c, u, ox, oy, 14, 15, 1, 1); r(c, u, ox, oy, 17, 15, 1, 1);
            } else if (st == S_THINK) {
                r(c, u, ox, oy, 9, 3, 5, 6); r(c, u, ox, oy, 22, 3, 5, 6);
                r(c, u, ox, oy, 12, 12, 8, 1);
                int n = (t / 3) % 4;
                for (int i = 0; i < n; i++) r(c, u, ox, oy, 11 + i * 4, 15, 2, 2);
            } else {
                if (blink) { r(c, u, ox, oy, 7, 7, 5, 1); r(c, u, ox, oy, 20, 7, 5, 1); }
                else { r(c, u, ox, oy, 7, 4, 5, 7); r(c, u, ox, oy, 20, 4, 5, 7); }
                if (st == S_TALK) {
                    int[] hs = {3, 2, 1, 2, 3, 1, 2};
                    int h = hs[t % hs.length];
                    r(c, u, ox, oy, 11, 12, 10, h);
                } else {
                    r(c, u, ox, oy, 10, 12, 1, 1); r(c, u, ox, oy, 11, 13, 10, 1); r(c, u, ox, oy, 21, 12, 1, 1);
                }
            }
        }
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) {
                tts.setLanguage(Locale.getDefault());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { runOnUiThread(() -> { if (aiState != S_LISTEN) setAi(S_TALK, "SPEAKING"); }); }
                    @Override public void onDone(String id) { runOnUiThread(() -> speechEnded()); }
                    @Override public void onError(String id) { runOnUiThread(() -> speechEnded()); }
                });
            }
        });
    }
    @Override protected void onDestroy() {
        super.onDestroy();
        try { if (recognizer != null) recognizer.destroy(); } catch (Exception e) { }
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Exception e) { }
    }
    @Override public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        super.onRequestPermissionsResult(rc, perms, res);
        if (rc == 7 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startListening();
    }

    // ---------- home widget ----------
    @Override void showHome() {
        aiReplyView = null; aiStatusView = null; aiFace = null; aiLinksBox = null;
        super.showHome();
        if (!sp.getBoolean("aiOn", false)) return;
        try {
            LinearLayout c = (LinearLayout) root.getChildAt(0);
            ScrollView sv = null;
            for (int i = 0; i < c.getChildCount(); i++) if (c.getChildAt(i) instanceof ScrollView) { sv = (ScrollView) c.getChildAt(i); break; }
            LinearLayout list = (LinearLayout) sv.getChildAt(0);
            LinearLayout box = bordered();
            box.addView(faceWidget());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(8));
            box.setLayoutParams(lp);
            list.addView(box, 0);
        } catch (Exception e) { }
    }

    String aiName() { return sp.getString("aiName", "SHIRO").toUpperCase(Locale.US); }
    String aiUrl() {
        String u = sp.getString("aiUrl", "").trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (!u.isEmpty() && !u.startsWith("http")) u = "http://" + u;
        return u;
    }

    View faceWidget() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        LinearLayout h = new LinearLayout(this);
        TextView name = cap(aiName());
        name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        h.addView(name);
        aiStatusView = tv(aiStatus, 11);
        h.addView(aiStatusView);
        b.addView(h);

        FaceView fv = new FaceView(this);
        fv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(sp.getInt("aiSize", 140))));
        fv.setOnClickListener(v -> onFaceTap());
        fv.setOnLongClickListener(v -> { faceMenu(); return true; });
        aiFace = fv;
        b.addView(fv);

        aiReplyView = tv(replyText(), 14);
        aiReplyView.setPadding(0, dp(6), 0, dp(6));
        b.addView(aiReplyView);
        aiLinksBox = new LinearLayout(this);
        aiLinksBox.setOrientation(LinearLayout.VERTICAL);
        b.addView(aiLinksBox);
        renderLinks();

        LinearLayout row = new LinearLayout(this);
        TextView type = tv("[ TYPE ]", 13);
        type.setPadding(0, dp(8), dp(18), dp(8));
        type.setOnClickListener(v -> aiType());
        TextView clear = tv("[ CLEAR ]", 13);
        clear.setPadding(0, dp(8), dp(18), dp(8));
        clear.setOnClickListener(v -> aiClear());
        TextView set = tv("[ SETUP ]", 13);
        set.setPadding(0, dp(8), 0, dp(8));
        set.setOnClickListener(v -> showSettings("ai"));
        row.addView(type); row.addView(clear); row.addView(set);
        b.addView(row);
        return b;
    }

    String clean(String s) {
        return s.replaceAll("[\\p{So}\\p{Cs}\\p{Sk}\\u200d\\ufe0f]", "").replace("*", "").replace("`", "").replace("#", "").replace("~", "");
    }

    String replyText() {
        if (aiQuestion.isEmpty() && aiReply.isEmpty()) return "Tap the face and ask me anything.";
        String s = aiQuestion.isEmpty() ? "" : "> " + aiQuestion + "\n";
        return s + clean(aiReply).trim();
    }

    void renderLinks() {
        if (aiLinksBox == null) return;
        aiLinksBox.removeAllViews();
        for (final String[] l : aiLinks) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            TextView t = tv("[" + l[0] + "] " + clean(l[1]) + "  >", 13);
            row.addView(t);
            String src = l[3].split("\u00b7")[0].trim();
            if (!src.isEmpty()) row.addView(tv("    " + src, 10));
            row.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(l[2])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception e) { toast("Can't open link"); }
            });
            aiLinksBox.addView(row);
        }
    }

    void refreshReply() { if (aiReplyView != null) aiReplyView.setText(replyText()); }

    void setAi(int st, String status) {
        aiState = st;
        aiStatus = status;
        if (st == S_IDLE || st == S_ERR) schedSleep(); else handler.removeCallbacks(sleepRun);
        if (aiStatusView != null) aiStatusView.setText(status);
        if (aiFace != null) aiFace.invalidate();
    }

    void faceMenu() {
        String[] items = {"Type a message", "Clear memory", "AI settings"};
        new AlertDialog.Builder(this).setTitle(aiName()).setItems(items, (d, w) -> {
            if (w == 0) aiType(); else if (w == 1) aiClear(); else showSettings("ai");
        }).show();
    }

    // ---------- talking to the AI ----------
    void onFaceTap() {
        if (aiState == S_WAKE) return;
        if (aiState == S_SLEEP) {
            if (aiUrl().isEmpty()) { toast("Set the server address first"); showSettings("ai"); return; }
            wake(() -> startListening());
            return;
        }
        if (aiState == S_THINK || aiState == S_TALK || aiState == S_GROGGY) { stopAi(); return; }
        if (aiState == S_LISTEN) { try { recognizer.stopListening(); } catch (Exception e) { } return; }
        if (aiUrl().isEmpty()) { toast("Set the server address first"); showSettings("ai"); return; }
        startListening();
    }

    void aiType() {
        if (aiUrl().isEmpty()) { toast("Set the server address first"); showSettings("ai"); return; }
        if (aiState == S_WAKE) return;
        final Runnable ask = () -> editText("Ask " + aiName(), "", false, txt -> { if (!txt.isEmpty()) askAi(txt); });
        if (aiState == S_SLEEP) { wake(ask); return; }
        stopAi();
        ask.run();
    }

    void startListening() {
        if (!has(Manifest.permission.RECORD_AUDIO)) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("No speech service found. Use TYPE."); return; }
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle p) { }
                    @Override public void onBeginningOfSpeech() { }
                    @Override public void onRmsChanged(float v) { }
                    @Override public void onBufferReceived(byte[] b) { }
                    @Override public void onEndOfSpeech() { }
                    @Override public void onEvent(int t, Bundle b) { }
                    @Override public void onPartialResults(Bundle b) {
                        ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (l != null && !l.isEmpty()) { aiQuestion = l.get(0); aiReply = ""; refreshReply(); }
                    }
                    @Override public void onResults(Bundle b) {
                        ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (l != null && !l.isEmpty() && !l.get(0).trim().isEmpty()) askAi(l.get(0));
                        else setAi(S_IDLE, "DIDN'T CATCH THAT");
                    }
                    @Override public void onError(int e) {
                        if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) setAi(S_IDLE, "DIDN'T CATCH THAT");
                        else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) setAi(S_ERR, "MIC NOT ALLOWED");
                        else setAi(S_ERR, "VOICE ERROR " + e);
                    }
                });
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            aiQuestion = ""; aiReply = ""; refreshReply();
            setAi(S_LISTEN, "LISTENING...");
            recognizer.startListening(i);
        } catch (Exception e) { setAi(S_ERR, "VOICE ERROR"); }
    }

    void wake(final Runnable after) {
        needsWarm = true;
        wakeStart = System.currentTimeMillis();
        setAi(S_WAKE, "WAKING UP...");
        warmServer();
        handler.postDelayed(() -> {
            if (aiState == S_WAKE) { setAi(S_IDLE, "READY"); if (after != null) after.run(); }
        }, 1300);
    }

    void warmServer() {
        final String url = aiUrl(), token = sp.getString("aiToken", "");
        if (url.isEmpty()) return;
        new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url + "/warm").openConnection();
                h.setRequestMethod("POST");
                h.setConnectTimeout(5000);
                h.setDoOutput(true);
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("Content-Type", "application/json");
                OutputStream os = h.getOutputStream();
                os.write("{}".getBytes("UTF-8"));
                os.close();
                h.getResponseCode();
                h.disconnect();
            } catch (Exception e) { }
        }).start();
    }

    void schedSleep() {
        handler.removeCallbacks(sleepRun);
        int m = sp.getInt("aiSleep", 5);
        if (m > 0) handler.postDelayed(sleepRun, m * 60000L);
    }

    void stopAi() {
        aiCancel = true;
        ttsPending.set(0);
        try { if (tts != null) tts.stop(); } catch (Exception e) { }
        try { if (recognizer != null) recognizer.cancel(); } catch (Exception e) { }
        setAi(S_IDLE, "TAP TO TALK");
    }

    void askAi(final String text) {
        final String url = aiUrl(), token = sp.getString("aiToken", "");
        aiCancel = false;
        aiStreamDone = false;
        aiQuestion = text;
        aiReply = "";
        pendingSpeech = "";
        ttsPending.set(0);
        inLinks = false; aiLinksRaw = ""; aiLinks.clear();
        renderLinks();
        refreshReply();
        boolean web = text.toLowerCase(Locale.US).contains("web search");
        if (needsWarm) setAi(S_GROGGY, web ? "SEARCHING THE WEB..." : "WAKING UP...");
        else setAi(S_THINK, web ? "SEARCHING THE WEB..." : "THINKING...");
        new Thread(() -> {
            HttpURLConnection h = null;
            try {
                h = (HttpURLConnection) new URL(url + "/chat").openConnection();
                h.setRequestMethod("POST");
                h.setConnectTimeout(8000);
                h.setReadTimeout(120000);
                h.setDoOutput(true);
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("Content-Type", "application/json");
                JSONObject body = new JSONObject();
                body.put("message", text);
                body.put("session", "launcher");
                body.put("now", new SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm (zzzz)", Locale.US).format(new Date()));
                OutputStream os = h.getOutputStream();
                os.write(body.toString().getBytes("UTF-8"));
                os.close();
                int code = h.getResponseCode();
                if (code != 200) throw new Exception(code == 401 ? "WRONG TOKEN" : "SERVER ERROR " + code);
                InputStreamReader r = new InputStreamReader(h.getInputStream(), "UTF-8");
                char[] buf = new char[256];
                int n;
                while ((n = r.read(buf)) > 0 && !aiCancel) {
                    final String piece = new String(buf, 0, n);
                    runOnUiThread(() -> onAiPiece(piece));
                }
                if (!aiCancel) runOnUiThread(() -> onAiDone());
            } catch (Exception e) {
                final String m = e.getMessage() == null ? "CAN'T REACH SERVER" : e.getMessage();
                if (!aiCancel) runOnUiThread(() -> {
                    aiStreamDone = true;
                    aiReply = "";
                    refreshReply();
                    setAi(S_ERR, m.length() > 28 ? "CAN'T REACH SERVER" : m.toUpperCase(Locale.US));
                });
            } finally { if (h != null) h.disconnect(); }
        }).start();
    }

    void onAiPiece(String piece) {
        if (aiCancel) return;
        if (inLinks) { aiLinksRaw += piece; return; }
        int k = piece.indexOf('\u001e');
        if (k >= 0) { inLinks = true; aiLinksRaw = piece.substring(k + 1); piece = piece.substring(0, k); }
        if (!piece.isEmpty()) {
            needsWarm = false;
            if (aiState == S_THINK || aiState == S_GROGGY) setAi(S_TALK, sp.getBoolean("aiSpeak", true) ? "SPEAKING" : "REPLYING");
            aiReply += piece;
            pendingSpeech += piece;
            refreshReply();
            flushSpeech(false);
        }
    }

    void onAiDone() {
        aiStreamDone = true;
        needsWarm = false;
        if (!aiLinksRaw.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(aiLinksRaw);
                aiLinks.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    aiLinks.add(new String[]{o.optString("n"), o.optString("t"), o.optString("u"), o.optString("s")});
                }
            } catch (Exception e) { }
            renderLinks();
        }
        flushSpeech(true);
        if (ttsPending.get() <= 0) {
            handler.postDelayed(() -> { if (aiStreamDone && ttsPending.get() <= 0 && aiState == S_TALK) setAi(S_IDLE, "TAP TO TALK"); }, 700);
        }
    }

    void speechEnded() {
        if (ttsPending.decrementAndGet() <= 0 && aiStreamDone && aiState == S_TALK) setAi(S_IDLE, "TAP TO TALK");
    }

    void flushSpeech(boolean all) {
        while (true) {
            int idx = -1;
            for (int i = 0; i < pendingSpeech.length(); i++) {
                char ch = pendingSpeech.charAt(i);
                boolean term = ch == '.' || ch == '!' || ch == '?';
                boolean nextWs = i + 1 < pendingSpeech.length() && Character.isWhitespace(pendingSpeech.charAt(i + 1));
                if (ch == '\n' || (term && nextWs)) { idx = i; break; }
            }
            if (idx < 0) break;
            speak(pendingSpeech.substring(0, idx + 1));
            pendingSpeech = pendingSpeech.substring(idx + 1);
        }
        if (all && pendingSpeech.trim().length() > 0) { speak(pendingSpeech); pendingSpeech = ""; }
    }

    void speak(String s) {
        if (!sp.getBoolean("aiSpeak", true) || !ttsReady || tts == null) return;
        s = clean(s).trim();
        if (s.isEmpty()) return;
        float[] rates = {0.8f, 1f, 1.3f};
        tts.setSpeechRate(rates[Math.max(0, Math.min(2, sp.getInt("aiRate", 1)))]);
        ttsPending.incrementAndGet();
        tts.speak(s, TextToSpeech.QUEUE_ADD, null, "u" + (utt++));
    }

    void aiClear() {
        stopAi();
        aiQuestion = ""; aiReply = ""; aiLinks.clear();
        renderLinks();
        refreshReply();
        final String url = aiUrl(), token = sp.getString("aiToken", "");
        if (!url.isEmpty()) new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url + "/reset").openConnection();
                h.setRequestMethod("POST");
                h.setConnectTimeout(6000);
                h.setDoOutput(true);
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("Content-Type", "application/json");
                OutputStream os = h.getOutputStream();
                os.write("{\"session\":\"launcher\"}".getBytes("UTF-8"));
                os.close();
                h.getResponseCode();
                h.disconnect();
            } catch (Exception e) { }
        }).start();
        toast("Memory cleared");
    }

    void testAi() {
        final String url = aiUrl(), tok = sp.getString("aiToken", "");
        if (url.isEmpty()) { toast("Set the server address first"); return; }
        toast("Testing...");
        new Thread(() -> {
            String msg;
            try {
                String hh = httpGet(url + "/health");
                String model = new JSONObject(hh).optString("model", "?");
                HttpURLConnection h = (HttpURLConnection) new URL(url + "/ping").openConnection();
                h.setConnectTimeout(6000);
                h.setRequestProperty("Authorization", "Bearer " + tok);
                int code = h.getResponseCode();
                h.disconnect();
                if (code == 401) msg = "Server reached (model: " + model + ") but the token is wrong.";
                else msg = "Connected. Model: " + model + ". Token OK.";
            } catch (Exception e) { msg = "Can't reach the server: " + e.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> new AlertDialog.Builder(this).setMessage(m).setPositiveButton("OK", null).show());
        }).start();
    }

    // ---------- settings page ----------
    LinearLayout arow(String label, String value, Runnable r) {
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
        return h;
    }

    void addRow(LinearLayout l, String label, String value, Runnable r) {
        l.addView(arow(label, value, r));
        l.addView(dashH());
    }

    @Override void showSettings(String p) {
        if (p.equals("ai")) { aiPage(); return; }
        super.showSettings(p);
        if (p.isEmpty()) {
            try {
                LinearLayout c = (LinearLayout) root.getChildAt(0);
                ScrollView sv = (ScrollView) c.getChildAt(1);
                LinearLayout l = (LinearLayout) sv.getChildAt(0);
                l.addView(arow("AI ASSISTANT", sp.getBoolean("aiOn", false) ? "ON" : "OFF", () -> showSettings("ai")), 2);
                l.addView(dashH(), 3);
            } catch (Exception e) { }
        }
    }

    void aiPage() {
        screen = "settings";
        page = "ai";
        setup();
        LinearLayout c = col();
        c.addView(tv("AI ASSISTANT", 20));
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(6), 0, dp(12));

        addRow(l, "SHOW ON HOME SCREEN", sp.getBoolean("aiOn", false) ? "ON" : "OFF", () -> {
            sp.edit().putBoolean("aiOn", !sp.getBoolean("aiOn", false)).apply(); showSettings("ai"); });
        sec2(l, "SERVER");
        addRow(l, "SERVER ADDRESS", sp.getString("aiUrl", "").isEmpty() ? "NOT SET" : sp.getString("aiUrl", ""), () ->
            editText("Server address, e.g. http://100.72.194.52:8890", sp.getString("aiUrl", "http://100.72.194.52:8890"), false, txt -> {
                sp.edit().putString("aiUrl", txt).apply(); showSettings("ai"); }));
        addRow(l, "ACCESS TOKEN", sp.getString("aiToken", "").isEmpty() ? "NOT SET" : "SET", () ->
            editText("Token (the TOKEN from your .env file)", sp.getString("aiToken", ""), false, txt -> {
                sp.edit().putString("aiToken", txt).apply(); showSettings("ai"); }));
        addRow(l, "TEST CONNECTION", "", () -> testAi());
        addRow(l, "CLEAR MEMORY", "", () -> aiClear());
        sec2(l, "LOOK");
        addRow(l, "NAME", aiName(), () -> editText("Name shown on the widget", sp.getString("aiName", "SHIRO"), false, txt -> {
            if (!txt.isEmpty()) sp.edit().putString("aiName", txt).apply(); showSettings("ai"); }));
        final int[] sizes = {100, 140, 180, 220};
        final String[] sn = {"SMALL", "MEDIUM", "LARGE", "HUGE"};
        int cur = sp.getInt("aiSize", 140), ci = 1;
        for (int i = 0; i < sizes.length; i++) if (sizes[i] == cur) ci = i;
        final int cidx = ci;
        addRow(l, "FACE SIZE", sn[ci], () -> choose("Face size", sn, cidx, w -> { sp.edit().putInt("aiSize", sizes[w]).apply(); showSettings("ai"); }));
        final int[] sl = {1, 2, 5, 10, 30, 0};
        final String[] sln = {"1 MIN", "2 MIN", "5 MIN", "10 MIN", "30 MIN", "NEVER"};
        int sc = sp.getInt("aiSleep", 5), si = 2;
        for (int i = 0; i < sl.length; i++) if (sl[i] == sc) si = i;
        final int sidx = si;
        addRow(l, "FALL ASLEEP AFTER", sln[si], () -> choose("Fall asleep after", sln, sidx, w -> { sp.edit().putInt("aiSleep", sl[w]).apply(); showSettings("ai"); }));
        sec2(l, "VOICE");
        addRow(l, "SPEAK REPLIES", sp.getBoolean("aiSpeak", true) ? "ON" : "OFF", () -> {
            sp.edit().putBoolean("aiSpeak", !sp.getBoolean("aiSpeak", true)).apply(); showSettings("ai"); });
        final String[] rn = {"SLOW", "NORMAL", "FAST"};
        final int rc = Math.max(0, Math.min(2, sp.getInt("aiRate", 1)));
        addRow(l, "VOICE SPEED", rn[rc], () -> choose("Voice speed", rn, rc, w -> { sp.edit().putInt("aiRate", w).apply(); showSettings("ai"); }));
        addRow(l, "PHONE VOICE SETTINGS", "", () -> {
            try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
            catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception e2) { toast("Can't open settings"); } }
        });
        boolean mic = has(Manifest.permission.RECORD_AUDIO);
        addRow(l, "MICROPHONE", mic ? "ALLOWED" : "ALLOW", () -> {
            if (mic) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
        });
        TextView note = tv("Tap the face to talk, tap again to stop. Hold the face for more options. Voice recognition and speech use your phone's built-in services.", 11);
        note.setPadding(0, dp(10), 0, 0);
        l.addView(note);

        sv.addView(l);
        c.addView(sv);
        TextView back = button("< BACK");
        back.setOnClickListener(v -> onBackPressed());
        c.addView(back);
        root.addView(c);
    }

    void sec2(LinearLayout l, String s) {
        TextView t = cap(s);
        t.setPadding(0, dp(16), 0, dp(4));
        l.addView(t);
    }
}
