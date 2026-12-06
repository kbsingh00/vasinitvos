package com.kb.airplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.github.serezhka.jap2lib.Identity;
import com.github.serezhka.jap2lib.rtsp.AudioStreamInfo;
import com.github.serezhka.jap2lib.rtsp.VideoStreamInfo;
import com.github.serezhka.jap2server.AirPlayServer;
import com.github.serezhka.jap2server.AirplayDataConsumer;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An AirPlay mirroring receiver that exists only while this screen is open.
 * Opening it starts the server and announces it; leaving it withdraws the announcement and ends the process.
 */
public class MainActivity extends Activity implements AirplayDataConsumer, SurfaceHolder.Callback {
    static final String TAG = "KbAirPlay";
    private static final String DEFAULT_NAME = "GhostLight";
    private static final int CONTROL_PORT = 7000;
    private static final int MIRROR_PORT = 7100;
    private static final String FEATURES = "0x5A7FFFF7,0x1E";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<NsdManager.RegistrationListener> registrations = new ArrayList<>();
    private final VideoSink video = new VideoSink(this::onVideoSize);
    private final AudioSink audio = new AudioSink();
    private FrameLayout root;
    private SurfaceView surface;
    private View idle;
    private TextView nameView;
    private android.graphics.Typeface urbanist;
    private View gear;
    private String name;
    private WifiManager.MulticastLock multicast;
    private static boolean serverStarted;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        // Pure black wherever there is no picture: the projector throws no light there.
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        root.addView(surface, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        // Welcome: the receiver's name with a small settings button beside it, centred on black.
        SharedPreferences prefs = getSharedPreferences("identity", MODE_PRIVATE);
        name = prefs.getString("name", DEFAULT_NAME);
        float dp = getResources().getDisplayMetrics().density;
        // Urbanist, the same face as the home screen, for every piece of text here.
        urbanist = android.graphics.Typeface.createFromAsset(getAssets(), "fonts/Urbanist-Regular.ttf");
        nameView = new TextView(this);
        nameView.setTypeface(urbanist);
        nameView.setText(name);
        nameView.setTextColor(0xB3FFFFFF);
        nameView.setTextSize(44);
        ImageView gearIcon = new ImageView(this);
        gearIcon.setImageResource(R.drawable.gear);
        gearIcon.setFocusable(true);
        gearIcon.setFocusableInTouchMode(true);
        gearIcon.setAlpha(0.45f);
        gearIcon.setOnFocusChangeListener((v, focused) -> v.animate().alpha(focused ? 1f : 0.45f).scaleX(focused ? 1.25f : 1f).scaleY(focused ? 1.25f : 1f).setDuration(150).start());
        gearIcon.setOnClickListener(v -> openNamePanel());
        gear = gearIcon;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(nameView);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams((int) (26 * dp), (int) (26 * dp));
        glp.leftMargin = (int) (18 * dp);
        glp.topMargin = (int) (4 * dp);
        row.addView(gearIcon, glp);
        FrameLayout welcome = new FrameLayout(this);
        welcome.setBackgroundColor(Color.BLACK);
        welcome.addView(row, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        idle = welcome;
        root.addView(idle, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        gear.requestFocus();

        String seed64 = prefs.getString("seed", null);
        String id = prefs.getString("id", null);
        if (seed64 == null || id == null) {
            SecureRandom r = new SecureRandom();
            byte[] seed = new byte[32];
            r.nextBytes(seed);
            byte[] mac = new byte[6];
            r.nextBytes(mac);
            mac[0] = (byte) ((mac[0] & 0xFC) | 0x02); // locally administered, unicast
            StringBuilder sb = new StringBuilder();
            for (byte b : mac) sb.append(sb.length() == 0 ? "" : ":").append(String.format(Locale.US, "%02X", b));
            seed64 = Base64.encodeToString(seed, Base64.NO_WRAP);
            id = sb.toString();
            prefs.edit().putString("seed", seed64).putString("id", id).apply();
        }
        Identity.init(Base64.decode(seed64, Base64.NO_WRAP), id, name);

        if (!serverStarted) {
            serverStarted = true;
            try {
                new AirPlayServer(name, MIRROR_PORT, CONTROL_PORT, this).start();
            } catch (Exception e) {
                Log.e(TAG, "server start failed", e);
                nameView.setText("Port busy");
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        multicast = wifi.createMulticastLock("airplay");
        multicast.setReferenceCounted(false);
        multicast.acquire();
        announce();
    }

    /** Leaving the screen for any reason stops listening: withdraw the announcement, then end the process. */
    @Override
    protected void onStop() {
        super.onStop();
        withdraw();
        video.release();
        audio.release();
        if (multicast != null) multicast.release();
        finish();
        ui.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 400);
    }

    private void withdraw() {
        NsdManager nsd = (NsdManager) getSystemService(NSD_SERVICE);
        for (NsdManager.RegistrationListener l : registrations) {
            try { nsd.unregisterService(l); } catch (RuntimeException ignored) { }
        }
        registrations.clear();
    }

    /** The only setting for now, so the gear opens it directly. */
    private void openNamePanel() {
        float dp = getResources().getDisplayMetrics().density;
        EditText field = new EditText(this);
        field.setTypeface(urbanist);
        field.setText(name);
        field.setSelection(name.length());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        // The device theme outlines focused fields in orange; use the calm sky blue instead.
        android.graphics.drawable.GradientDrawable fieldBg = new android.graphics.drawable.GradientDrawable();
        fieldBg.setColor(0x1AFFFFFF);
        fieldBg.setCornerRadius(8 * dp);
        fieldBg.setStroke((int) (2 * dp), 0xFF7CC8F5);
        field.setBackground(fieldBg);
        field.setTextColor(Color.WHITE);
        field.setHighlightColor(0x557CC8F5);
        field.setPadding((int) (14 * dp), (int) (10 * dp), (int) (14 * dp), (int) (10 * dp));
        FrameLayout box = new FrameLayout(this);
        int pad = (int) (24 * dp);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Name")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> rename(field.getText().toString()))
                .create();
        field.setOnEditorActionListener((v, action, e) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            rename(field.getText().toString());
            dialog.dismiss();
            return true;
        });
        dialog.setOnDismissListener(d -> gear.requestFocus());
        dialog.show();
        field.requestFocus();
    }

    /** Takes effect at once: the old name is withdrawn and the new one announced. */
    private void rename(String raw) {
        String n = raw.trim();
        if (n.isEmpty() || n.equals(name)) return;
        name = n;
        getSharedPreferences("identity", MODE_PRIVATE).edit().putString("name", n).apply();
        Identity.name = n;
        nameView.setText(n);
        withdraw();
        ui.postDelayed(this::announce, 500);
    }

    private void announce() {
        if (!registrations.isEmpty()) return;
        String id = Identity.deviceId;
        StringBuilder pk = new StringBuilder();
        for (byte b : Identity.publicKey()) pk.append(String.format(Locale.US, "%02x", b));

        NsdServiceInfo airplay = new NsdServiceInfo();
        airplay.setServiceName(name);
        airplay.setServiceType("_airplay._tcp");
        airplay.setPort(CONTROL_PORT);
        String[][] a = {{"deviceid", id}, {"features", FEATURES}, {"srcvers", "220.68"}, {"flags", "0x4"}, {"vv", "2"},
                {"model", "AppleTV2,1"}, {"rhd", "5.6.0.0"}, {"pw", "false"}, {"pk", pk.toString()},
                {"pi", "2e388006-13ba-4041-9a67-25dd4a43d536"}};
        for (String[] kv : a) airplay.setAttribute(kv[0], kv[1]);

        NsdServiceInfo raop = new NsdServiceInfo();
        raop.setServiceName(id.replace(":", "") + "@" + name);
        raop.setServiceType("_raop._tcp");
        raop.setPort(CONTROL_PORT);
        String[][] r = {{"ch", "2"}, {"cn", "0,1,2,3"}, {"da", "true"}, {"et", "0,3,5"}, {"vv", "2"}, {"ft", FEATURES},
                {"am", "AppleTV2,1"}, {"md", "0,1,2"}, {"rhd", "5.6.0.0"}, {"pw", "false"}, {"sr", "44100"}, {"ss", "16"},
                {"sv", "false"}, {"tp", "UDP"}, {"txtvers", "1"}, {"sf", "0x4"}, {"vs", "220.68"}, {"vn", "65537"}, {"pk", pk.toString()}};
        for (String[] kv : r) raop.setAttribute(kv[0], kv[1]);

        NsdManager nsd = (NsdManager) getSystemService(NSD_SERVICE);
        for (NsdServiceInfo info : new NsdServiceInfo[]{airplay, raop}) {
            NsdManager.RegistrationListener l = new NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(NsdServiceInfo s, int code) { Log.e(TAG, "announce failed " + s.getServiceType() + " " + code); }
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int code) { }
                @Override public void onServiceRegistered(NsdServiceInfo s) { Log.i(TAG, "announced " + s.getServiceName()); }
                @Override public void onServiceUnregistered(NsdServiceInfo s) { }
            };
            registrations.add(l);
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l);
        }
    }

    // MARK: stream

    @Override public void onVideoFormat(VideoStreamInfo info) { Log.i(TAG, "video stream"); }

    @Override public void onVideo(byte[] packet) { video.push(packet); }

    @Override
    public void onVideoStopped() {
        Log.i(TAG, "video stopped");
        video.stop();
        ui.post(() -> idle.setVisibility(View.VISIBLE));
    }

    @Override public void onAudioFormat(AudioStreamInfo info) { audio.format(info); }

    @Override public void onAudio(byte[] packet) { audio.push(packet); }

    /** Fit the picture inside the screen, centred, black around it. */
    private void onVideoSize(int w, int h) {
        ui.post(() -> {
            idle.setVisibility(View.GONE);
            int rw = root.getWidth(), rh = root.getHeight();
            if (rw == 0 || rh == 0 || w == 0 || h == 0) return;
            float s = Math.min(rw / (float) w, rh / (float) h);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
            lp.width = Math.round(w * s);
            lp.height = Math.round(h * s);
            surface.setLayoutParams(lp);
        });
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { video.setSurface(holder.getSurface()); }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { video.setSurface(null); }
}
