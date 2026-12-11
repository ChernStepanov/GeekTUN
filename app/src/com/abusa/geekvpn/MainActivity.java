package com.abusa.geekvpn;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Random;

public final class MainActivity extends Activity {

    private static final int COLOR_BACKGROUND = 0xFF0E1116;
    private static final int COLOR_LOG_BACKGROUND = 0xFF0B0D11;
    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_LOG_TEXT = 0xFFC8D1E0;
    private static final int COLOR_MUTED = 0xFF8A93A6;
    private static final int COLOR_HINT = 0xFF5A6376;
    private static final int COLOR_ACTION = 0xFF7CE38B;
    private static final int COLOR_CONTROL = 0xFF1A1F28;
    private static final int COLOR_DISABLED = 0xFF232A34;
    private static final int COLOR_DISABLED_TEXT = 0xFF7E8899;

    private static final float SPACING_TITLE = -0.05f;
    private static final float SPACING_LABEL = -0.045f;
    private static final float SPACING_BODY = -0.02f;

    private static final long POLL_INTERVAL_MS = 3000L;
    private static final String NOTE_HOTSPOT = "Disable the running hotspot first";
    private static final String NOTE_VPN = "VPN is not connected";

    private final Handler handler = new Handler(Looper.getMainLooper());

    private SharedPreferences preferences;
    private Typeface typefaceRegular;
    private Typeface typefaceBold;
    private RootShell shell;
    private HotspotController controller;

    private EditText ssidField;
    private EditText passwordField;
    private Switch vpnSwitch;
    private Switch ttlSwitch;
    private Button primaryButton;
    private ProgressBar progress;
    private TextView noteView;
    private TextView logView;
    private ScrollView logScroll;

    private boolean busy;
    private boolean sharing;
    private boolean vpnBlocked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences("cfg", MODE_PRIVATE);
        typefaceRegular = Typeface.createFromAsset(getAssets(), "fonts/OpenDyslexic-Regular.otf");
        typefaceBold = Typeface.createFromAsset(getAssets(), "fonts/OpenDyslexic-Bold.otf");
        shell = new RootShell();
        controller = new HotspotController(shell);

        buildInterface();

        sharing = preferences.getBoolean("running", false);
        if (sharing) {
            primaryButton.setText("STOP");
        }

        log("Checking root and VPN...");
        new Thread(() -> {
            boolean root = shell.hasRoot();
            HotspotController.State state = controller.poll();
            handler.post(() -> {
                log(root ? "root: ok" : "root: not available");
                applyState(state);
            });
        }).start();

        schedulePoll();
    }

    private void schedulePoll() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                new Thread(() -> {
                    HotspotController.State state = controller.poll();
                    handler.post(() -> applyState(state));
                    handler.postDelayed(this, POLL_INTERVAL_MS);
                }).start();
            }
        }, POLL_INTERVAL_MS);
    }

    private void applyState(HotspotController.State state) {
        boolean vpnPresent = state.hasVpn();
        vpnSwitch.setEnabled(vpnPresent);
        if (!vpnPresent) {
            vpnSwitch.setChecked(false);
        } else {
            vpnBlocked = false;
        }
        vpnSwitch.setText(vpnPresent
                ? "VPN in hotspot (" + state.vpnInterface + ")"
                : "VPN in hotspot — no active VPN");

        if (busy) {
            return;
        }
        if (sharing && !state.hasHotspot()) {
            sharing = false;
            preferences.edit().putBoolean("running", false).apply();
        }
        renderPrimaryButton(state.hasHotspot());
    }

    private void renderPrimaryButton(boolean hotspotRunning) {
        if (sharing) {
            primaryButton.setEnabled(true);
            primaryButton.setBackgroundColor(COLOR_ACTION);
            primaryButton.setTextColor(COLOR_BACKGROUND);
            primaryButton.setText("STOP");
            noteView.setVisibility(View.GONE);
            return;
        }

        primaryButton.setText("SHARE");
        if (hotspotRunning) {
            freeze(NOTE_HOTSPOT);
        } else if (vpnBlocked) {
            freeze(NOTE_VPN);
        } else {
            primaryButton.setEnabled(true);
            primaryButton.setBackgroundColor(COLOR_ACTION);
            primaryButton.setTextColor(COLOR_BACKGROUND);
            noteView.setVisibility(View.GONE);
        }
    }

    private void freeze(String note) {
        primaryButton.setEnabled(false);
        primaryButton.setBackgroundColor(COLOR_DISABLED);
        primaryButton.setTextColor(COLOR_DISABLED_TEXT);
        noteView.setText(note);
        noteView.setVisibility(View.VISIBLE);
    }

    private void startSharing() {
        String ssid = ssidField.getText().toString().trim();
        if (ssid.isEmpty()) {
            ssid = generateSsid();
            ssidField.setText(ssid);
        }
        String password = passwordField.getText().toString();
        if (password.length() < 8) {
            log("Password must be at least 8 characters");
            return;
        }

        String finalSsid = ssid;
        boolean useVpn = vpnSwitch.isChecked() && vpnSwitch.isEnabled();
        boolean useTtl = ttlSwitch.isChecked();
        preferences.edit()
                .putString("ssid", finalSsid)
                .putString("pass", password)
                .putBoolean("vpn", useVpn)
                .putBoolean("ttl", useTtl)
                .apply();

        setBusy(true);
        log("Starting...");
        new Thread(() -> {
            try {
                controller.installCore(getAssets().open("sing-box"), getFilesDir());
            } catch (IOException error) {
                handler.post(() -> {
                    log("Core install error: " + error.getMessage());
                    setBusy(false);
                });
                return;
            }
            String output = controller.start(finalSsid, password, useVpn, useTtl);
            appendFileLog("=== START " + finalSsid + " ===\n" + output);
            handler.post(() -> finishStart(output, finalSsid));
        }).start();
    }

    private void finishStart(String output, String ssid) {
        setBusy(false);
        if (output.contains(HotspotController.VPN_MISSING)) {
            vpnBlocked = true;
            renderPrimaryButton(false);
            return;
        }
        log(output.trim());
        if (output.contains(HotspotController.READY)) {
            sharing = true;
            preferences.edit().putBoolean("running", true).apply();
            renderPrimaryButton(true);
            log("Ready. Network: " + ssid);
        } else {
            log("Failed. See log above.");
        }
    }

    private void stopSharing() {
        setBusy(true);
        log("Stopping...");
        new Thread(() -> {
            String output = controller.stop();
            appendFileLog("=== STOP ===\n" + output);
            handler.post(() -> {
                log(output.trim());
                sharing = false;
                preferences.edit().putBoolean("running", false).apply();
                setBusy(false);
                primaryButton.setText("SHARE");
            });
        }).start();
    }

    private void setBusy(boolean value) {
        busy = value;
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        if (value) {
            primaryButton.setEnabled(false);
        }
    }

    private String generateSsid() {
        String saved = preferences.getString("ssid", null);
        if (saved != null && !saved.isEmpty() && !saved.startsWith("PixelVPN")) {
            return saved;
        }
        String generated = "GeekVPN_" + (1000 + new Random().nextInt(9000));
        preferences.edit().putString("ssid", generated).apply();
        return generated;
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(20), dp(14) + insets.getSystemWindowInsetTop(),
                    dp(20), dp(10) + insets.getSystemWindowInsetBottom());
            return insets;
        });

        TextView title = new TextView(this);
        title.setText("GeekTUN");
        title.setTextSize(28);
        title.setTypeface(typefaceBold);
        title.setLetterSpacing(SPACING_TITLE);
        title.setTextColor(COLOR_TEXT);
        root.addView(title);

        ssidField = createField(preferences.getString("ssid", generateSsid()), "SSID");
        passwordField = createField(preferences.getString("pass", "12345678"), "Password (min 8 chars)");
        root.addView(ssidField);
        root.addView(passwordField);

        vpnSwitch = createSwitch("VPN in hotspot", preferences.getBoolean("vpn", true));
        ttlSwitch = createSwitch("TTL 64 (hide tethering)", preferences.getBoolean("ttl", true));
        root.addView(vpnSwitch);
        root.addView(ttlSwitch);

        primaryButton = new Button(this);
        primaryButton.setText("SHARE");
        primaryButton.setTextSize(22);
        primaryButton.setTypeface(typefaceBold);
        primaryButton.setLetterSpacing(SPACING_BODY);
        primaryButton.setTextColor(COLOR_BACKGROUND);
        primaryButton.setBackgroundColor(COLOR_ACTION);
        primaryButton.setOnClickListener(view -> {
            if (busy) {
                return;
            }
            if (sharing) {
                stopSharing();
            } else {
                startSharing();
            }
        });
        LinearLayout.LayoutParams primaryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(76));
        primaryParams.topMargin = dp(26);
        root.addView(primaryButton, primaryParams);

        progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(COLOR_ACTION));
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        progressParams.topMargin = dp(12);
        root.addView(progress, progressParams);

        noteView = new TextView(this);
        noteView.setTextColor(COLOR_MUTED);
        noteView.setTextSize(13);
        noteView.setTypeface(typefaceRegular);
        noteView.setLetterSpacing(SPACING_LABEL);
        noteView.setGravity(Gravity.CENTER);
        noteView.setVisibility(View.GONE);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(10);
        root.addView(noteView, noteParams);

        logView = new TextView(this);
        logView.setTextColor(COLOR_LOG_TEXT);
        logView.setTextSize(11);
        logView.setTypeface(typefaceRegular);
        logView.setLetterSpacing(SPACING_BODY);
        logView.setPadding(dp(10), dp(10), dp(10), dp(10));
        logView.setTextIsSelectable(true);
        logView.setMovementMethod(new ScrollingMovementMethod());
        logView.setBackgroundColor(COLOR_LOG_BACKGROUND);

        logScroll = new ScrollView(this);
        logScroll.setFillViewport(true);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.addView(logView);
        root.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(buildLogControls());
        setContentView(root);
    }

    private LinearLayout buildLogControls() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        rowParams.topMargin = dp(10);
        rowParams.bottomMargin = dp(12);
        row.setLayoutParams(rowParams);

        Button copyButton = createControlButton("COPY LOG");
        copyButton.setOnClickListener(view -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("GeekTUN log", logView.getText()));
            Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
        });
        row.addView(copyButton, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        Button clearButton = createControlButton("CLEAR LOG");
        clearButton.setOnClickListener(view -> logView.setText(""));
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clearParams.leftMargin = dp(8);
        row.addView(clearButton, clearParams);
        return row;
    }

    private EditText createField(String value, String hint) {
        EditText field = new EditText(this);
        field.setText(value);
        field.setHint(hint);
        field.setHintTextColor(COLOR_HINT);
        field.setTextColor(COLOR_TEXT);
        field.setTextSize(16);
        field.setTypeface(typefaceRegular);
        field.setLetterSpacing(SPACING_BODY);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        params.topMargin = dp(8);
        field.setLayoutParams(params);
        return field;
    }

    private Switch createSwitch(String label, boolean checked) {
        Switch view = new Switch(this);
        view.setText(label);
        view.setTextColor(COLOR_TEXT);
        view.setTextSize(16);
        view.setTypeface(typefaceRegular);
        view.setLetterSpacing(SPACING_LABEL);
        view.setChecked(checked);
        view.setPadding(0, dp(18), 0, 0);
        return view;
    }

    private Button createControlButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(14);
        button.setTypeface(typefaceBold);
        button.setLetterSpacing(SPACING_BODY);
        button.setTextColor(COLOR_LOG_TEXT);
        button.setBackgroundColor(COLOR_CONTROL);
        return button;
    }

    private void log(String message) {
        logView.append(message + "\n");
        logScroll.post(() -> logScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void appendFileLog(String message) {
        try (FileOutputStream output = new FileOutputStream(
                new File(getFilesDir(), "log.txt"), true)) {
            output.write(message.getBytes());
        } catch (IOException ignored) {
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
