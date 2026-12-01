package com.winlator.cmod;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Html;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IntRange;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.core.ImageUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.naruto.NarutoConfigHelper;
import com.winlator.cmod.naruto.NarutoCpkModelExtractor;
import com.winlator.cmod.naruto.NarutoExePatcher;
import com.winlator.cmod.naruto.NarutoGameProfile;
import com.winlator.cmod.naruto.NarutoRuntimeHelper;
import com.winlator.cmod.naruto.NarutoSaveHelper;
import com.winlator.cmod.naruto.NarutoStyle;
import com.winlator.cmod.naruto.NinjaStage3DView;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.xenvironment.ImageFsInstaller;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final byte PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 1;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    public static final byte OPEN_IMAGE_REQUEST_CODE = 5;
    public static final byte PICK_GLB_REQUEST_CODE = 6;
    public static final byte PICK_SAVE_REQUEST_CODE = 7;
    public static final byte PICK_COVER_REQUEST_CODE = 8;

    private static final String PREF_UI_SOUND = "naruto_ui_sound";
    private static final String PREF_MENU_MUSIC = "naruto_menu_music";
    private static final String PREF_SELECTED_CTRL_IDX = "selected_profile_index";

    private static final String SUB_MAIN = "main";
    private static final String SUB_GRAPHICS = "graphics";
    private static final String SUB_PERFORMANCE = "performance";
    private static final String SUB_DISPLAY = "display";
    private static final String SUB_CONTROLS = "controls";
    private static final String SUB_SAVE = "save";
    private static final String SUB_DRIVER = "driver";
    private static final String SUB_SYSTEM = "system";

    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private ContainerManager containerManager;
    private boolean editInputControls = false;
    private int selectedProfileId = 0;

    private List<NarutoGameProfile> profiles = new ArrayList<>();
    private NarutoGameProfile activeProfile = null;
    private String currentSubPage = SUB_MAIN;
    private int activeHubIndex = 0;
    private int activeSelectorIndex = 0;

    private FrameLayout rootStageContainer;
    private NarutoStyle.NinjaStageView stageView;
    private NinjaStage3DView stage3DView;
    private LinearLayout foregroundLayer;
    private String pendingGlbSlot = "main";
    private NarutoGameProfile pendingCoverProfile = null;
    private TextView systemStatusStatView;
    private TextView stageSealKanjiView;
    private TextView stageSealTagView;
    private Typeface brushTypeface;
    private SoundFX soundFX;
    private AmbientBGM ambientBGM;
    private final Map<String, Bitmap> coverCache = new HashMap<>();
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean launchingGame = false;
    private String lastAutoCpkFolderChecked = "";

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable systemProgressPoll = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (ImageFsInstaller.isInstalling()) {
                if (systemStatusStatView != null) {
                    systemStatusStatView.setText("SYSTEM: " + ImageFsInstaller.getProgress() + "%");
                }
                uiHandler.postDelayed(this, 400);
            } else if (systemStatusStatView != null) {
                renderCurrentScreen();
            }
        }
    };

    private static class SoundFX {
        private static final int SAMPLE_RATE = 22050;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private AudioTrack tickTrack;
        private AudioTrack confirmTrack;
        private AudioTrack backTrack;
        private volatile boolean enabled = true;

        SoundFX(boolean enabled) {
            this.enabled = enabled;
            try {
                tickTrack = createTrack(buildTone(920, 440, 22, 0.35));
                confirmTrack = createTrack(buildTwoTone(740, 1120, 56, 0.42));
                backTrack = createTrack(buildTone(620, 320, 40, 0.35));
            } catch (Throwable ignored) {}
        }

        void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        void playTick() { playTrack(tickTrack); }
        void playConfirm() { playTrack(confirmTrack); }
        void playBack() { playTrack(backTrack); }

        private void playTrack(final AudioTrack track) {
            if (!enabled || track == null || executor.isShutdown()) return;
            executor.execute(() -> {
                try {
                    if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop();
                    }
                    track.reloadStaticData();
                    track.play();
                } catch (Throwable ignored) {}
            });
        }

        void release() {
            executor.shutdownNow();
            releaseTrack(tickTrack);
            releaseTrack(confirmTrack);
            releaseTrack(backTrack);
        }

        private static void releaseTrack(AudioTrack t) {
            if (t != null) {
                try { t.release(); } catch (Throwable ignored) {}
            }
        }

        private static AudioTrack createTrack(short[] pcm) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat fmt = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(pcm, 0, pcm.length);
            return track;
        }

        private static short[] buildTone(double startHz, double endHz, int ms, double amp) {
            int count = (SAMPLE_RATE * ms) / 1000;
            short[] buf = new short[count];
            double phase = 0.0;
            for (int i = 0; i < count; i++) {
                double t = (double) i / count;
                double freq = startHz + (endHz - startHz) * t;
                phase += 2.0 * Math.PI * freq / SAMPLE_RATE;
                double env = Math.pow(1.0 - t, 1.8);
                double val = Math.sin(phase) * env * amp;
                buf[i] = (short) Math.max(-32767, Math.min(32767, val * 32767));
            }
            return buf;
        }

        private static short[] buildTwoTone(double hz1, double hz2, int ms, double amp) {
            int count = (SAMPLE_RATE * ms) / 1000;
            short[] buf = new short[count];
            double phase = 0.0;
            int half = count / 2;
            for (int i = 0; i < count; i++) {
                double t = (double) i / count;
                double freq = i < half ? hz1 : hz2;
                phase += 2.0 * Math.PI * freq / SAMPLE_RATE;
                double env = Math.pow(1.0 - t, 1.4);
                double val = (Math.sin(phase) * 0.8 + Math.sin(phase * 2.0) * 0.2) * env * amp;
                buf[i] = (short) Math.max(-32767, Math.min(32767, val * 32767));
            }
            return buf;
        }
    }

    /**
     * Synthesized dark shinobi ambient menu music (pentatonic shamisen/koto pluck + warm drone).
     */
    private static class AmbientBGM {
        private static final int SAMPLE_RATE = 22050;
        private volatile boolean enabled;
        private volatile boolean running = false;
        private Thread loopThread;

        AmbientBGM(boolean enabled) {
            this.enabled = enabled;
        }

        void setEnabled(boolean enabled) {
            this.enabled = enabled;
            if (!enabled) {
                stop();
            } else {
                start();
            }
        }

        synchronized void start() {
            if (!enabled || running) return;
            running = true;
            loopThread = new Thread(() -> {
                AudioTrack track = null;
                try {
                    int minBuf = AudioTrack.getMinBufferSize(
                            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(SAMPLE_RATE)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build())
                            .setBufferSizeInBytes(Math.max(minBuf, SAMPLE_RATE / 2))
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build();
                    track.play();

                    // Japanese Yo/In-sen inspired pentatonic frequencies (D3, F3, G3, A3, C4, D4, A3, G3)
                    final double[] notes = {146.83, 174.61, 196.00, 220.00, 261.63, 293.66, 220.00, 196.00};
                    final int stepSamples = (int) (SAMPLE_RATE * 1.15);
                    short[] chunk = new short[2048];
                    double dronePhase1 = 0.0;
                    double dronePhase2 = 0.0;
                    double pluckPhase = 0.0;
                    long samplePos = 0L;

                    while (running && enabled) {
                        for (int i = 0; i < chunk.length; i++) {
                            int stepIdx = (int) ((samplePos / stepSamples) % notes.length);
                            int inStep = (int) (samplePos % stepSamples);
                            double stepT = (double) inStep / stepSamples;

                            dronePhase1 += 2.0 * Math.PI * 73.42 / SAMPLE_RATE; // D2 warm drone
                            dronePhase2 += 2.0 * Math.PI * 110.00 / SAMPLE_RATE; // A2 fifth
                            double drone = (Math.sin(dronePhase1) * 0.55 + Math.sin(dronePhase2) * 0.35) * 0.065;

                            double noteHz = notes[stepIdx];
                            pluckPhase += 2.0 * Math.PI * noteHz / SAMPLE_RATE;
                            double env = Math.min(1.0, inStep / (SAMPLE_RATE * 0.025)) * Math.exp(-3.6 * stepT);
                            double pluck = (Math.sin(pluckPhase) * 0.72 + Math.sin(pluckPhase * 2.0) * 0.22) * env * 0.085;

                            double mix = drone + pluck;
                            chunk[i] = (short) Math.max(-32767, Math.min(32767, mix * 32767));
                            samplePos++;
                        }
                        if (!running || !enabled) break;
                        track.write(chunk, 0, chunk.length);
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (track != null) {
                        try { track.stop(); } catch (Throwable ignored) {}
                        try { track.release(); } catch (Throwable ignored) {}
                    }
                }
            }, "NarutoAmbientBGM");
            loopThread.start();
        }

        synchronized void stop() {
            running = false;
            if (loopThread != null) {
                loopThread.interrupt();
                loopThread = null;
            }
        }
    }

    private static class HubMenuItem {
        final String number;
        final String title;
        final String subInfo;
        final String description;
        final String slotKey;
        final String sealKanji;
        final String sealTag;
        final int animMode;
        final int topColor;
        final int midColor;
        final int accentColor;
        final Runnable action;

        HubMenuItem(String number, String title, String subInfo, String description,
                    String slotKey, String sealKanji, String sealTag, int animMode,
                    int topColor, int midColor, int accentColor, Runnable action) {
            this.number = number;
            this.title = title;
            this.subInfo = subInfo;
            this.description = description;
            this.slotKey = slotKey;
            this.sealKanji = sealKanji;
            this.sealTag = sealTag;
            this.animMode = animMode;
            this.topColor = topColor;
            this.midColor = midColor;
            this.accentColor = accentColor;
            this.action = action;
        }
    }

    private static class HubRowHolder {
        LinearLayout root;
        TextView tvNum;
        TextView tvTitle;
        TextView tvStar;
        TextView tvSubInfo;
        HubMenuItem item;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_Dark);

        File winlatorDir = new File(SettingsFragment.DEFAULT_WINLATOR_PATH);
        if (!winlatorDir.exists()) {
            winlatorDir.mkdirs();
        }
        containerManager = new ContainerManager(this);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean uiSoundOn = prefs.getBoolean(PREF_UI_SOUND, true);
        boolean menuMusicOn = prefs.getBoolean(PREF_MENU_MUSIC, true);
        soundFX = new SoundFX(uiSoundOn);
        ambientBGM = new AmbientBGM(menuMusicOn);
        loadBrushTypeface();

        buildLauncherRoot();
        profiles = NarutoGameProfile.loadProfiles(this);

        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);
        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            if (!profiles.isEmpty()) {
                activeProfile = profiles.get(0);
                currentSubPage = SUB_CONTROLS;
            }
            if (selectedProfileId > 0) {
                InputControlsManager mgr = new InputControlsManager(this);
                ArrayList<ControlsProfile> all = mgr.getProfiles();
                for (int i = 0; i < all.size(); i++) {
                    if (all.get(i).id == selectedProfileId) {
                        prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, i).apply();
                        break;
                    }
                }
            }
        }

        // Silent background extraction immediately (internal files dir does not need storage permissions)
        ImageFsInstaller.installIfNeeded(this);
        bgExecutor.execute(() -> NarutoRuntimeHelper.autoTrimStorageIfNeeded(MainActivity.this, freed -> {
            if (freed != null && !freed.equals("0.0 MB") && !freed.equals("0 MB")) {
                uiHandler.post(() -> Toast.makeText(MainActivity.this, "Auto-slim runtime hemat " + freed + " storage!", Toast.LENGTH_SHORT).show());
            }
        }));
        renderCurrentScreen();

        requestAppPermissions();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            showAllFilesAccessDialog();
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
            }
        }

        checkLastLaunchError();
    }

    @Override
    protected void onResume() {
        super.onResume();
        launchingGame = false;
        if (stageView != null) {
            stageView.setActive(true);
        }
        if (stage3DView != null) {
            stage3DView.onResume();
        }
        if (ambientBGM != null) {
            ambientBGM.start();
        }
        checkLastLaunchError();
        if (activeProfile != null && activeProfile.isConfigured()
                && NarutoCpkModelExtractor.needsExtraction(this, activeProfile.folderPath)) {
            maybeStartCpkModelExtraction(activeProfile.folderPath, false);
        }
        if (ImageFsInstaller.isInstalling()) {
            uiHandler.removeCallbacks(systemProgressPoll);
            uiHandler.postDelayed(systemProgressPoll, 400);
        }
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(systemProgressPoll);
        if (ambientBGM != null) {
            ambientBGM.stop();
        }
        if (stageView != null) {
            stageView.setActive(false);
        }
        if (stage3DView != null) {
            stage3DView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(systemProgressPoll);
        if (ambientBGM != null) {
            ambientBGM.stop();
        }
        if (stage3DView != null) {
            stage3DView.onDestroy();
        }
        if (soundFX != null) {
            soundFX.release();
        }
        bgExecutor.shutdownNow();
        super.onDestroy();
    }

    private void checkLastLaunchError() {
        String err = NarutoRuntimeHelper.consumeLaunchError(this);
        if (err != null && !err.trim().isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Log Kegagalan Launch")
                    .setMessage(err)
                    .setPositiveButton("Tutup", null)
                    .show();
        }
    }

    private void loadBrushTypeface() {
        Typeface fallback = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC);
        try {
            String[] files = getAssets().list("fonts");
            if (files != null && files.length > 0) {
                String picked = null;
                for (String f : files) {
                    if (f.equalsIgnoreCase("naruto_brush.ttf") || f.equalsIgnoreCase("naruto_brush.otf")) {
                        picked = f;
                        break;
                    }
                    String low = f.toLowerCase(Locale.ROOT);
                    if (picked == null && (low.endsWith(".ttf") || low.endsWith(".otf"))) {
                        picked = f;
                    }
                }
                if (picked != null) {
                    Typeface custom = Typeface.createFromAsset(getAssets(), "fonts/" + picked);
                    brushTypeface = Typeface.create(custom, Typeface.BOLD_ITALIC);
                    return;
                }
            }
        } catch (Exception ignored) {}
        brushTypeface = fallback;
    }

    private void styleShadowTitle(TextView tv, float sizeSp, int color) {
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(brushTypeface);
        tv.setLetterSpacing(0.05f);
        tv.setShadowLayer(10f, 3f, 3f, Color.argb(240, 0, 0, 0));
    }

    private int getRefBaseHeight(NarutoGameProfile profile) {
        return 720;
    }

    private void applyDeviceReferenceDims(NarutoConfigHelper.StormGraphicsConfig cfg, NarutoGameProfile profile) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int longEdge = Math.max(dm.widthPixels, dm.heightPixels);
        int shortEdge = Math.min(dm.widthPixels, dm.heightPixels);
        boolean wide = profile == null || !"16:9".equalsIgnoreCase(profile.aspectMode);
        cfg.setReferenceDimensions(wide, longEdge, shortEdge);
    }

    private void buildLauncherRoot() {
        rootStageContainer = new FrameLayout(this);
        rootStageContainer.setBackgroundColor(Color.parseColor("#07060A"));
        rootStageContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        stageView = new NarutoStyle.NinjaStageView(this);
        rootStageContainer.addView(stageView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        stage3DView = new NinjaStage3DView(this);
        rootStageContainer.addView(stage3DView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        foregroundLayer = new LinearLayout(this);
        foregroundLayer.setOrientation(LinearLayout.VERTICAL);
        rootStageContainer.addView(foregroundLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        setContentView(rootStageContainer);
    }

    private void renderCurrentScreen() {
        if (rootStageContainer == null || foregroundLayer == null || stageView == null) {
            buildLauncherRoot();
        }
        systemStatusStatView = null;
        stageSealKanjiView = null;
        stageSealTagView = null;
        uiHandler.removeCallbacks(systemProgressPoll);
        foregroundLayer.removeAllViews();

        if (activeProfile == null) {
            renderGameSelectorScreen();
        } else {
            renderGameHubScreen(activeProfile);
        }

        if (ImageFsInstaller.isInstalling()) {
            uiHandler.postDelayed(systemProgressPoll, 400);
        }
    }

    private Bitmap resolveGameCoverBitmap(final NarutoGameProfile profile) {
        if (profile == null) return null;
        String cacheKey = profile.id + "|" + (profile.exePath != null ? profile.exePath : "");
        if (coverCache.containsKey(cacheKey)) {
            return coverCache.get(cacheKey);
        }
        Bitmap bmp = null;

        // 1) Custom user cover saved from gallery
        File customCover = new File(getFilesDir(), "covers/" + safeFileId(profile.id) + ".png");
        if (customCover.isFile() && customCover.length() > 64) {
            bmp = BitmapFactory.decodeFile(customCover.getAbsolutePath());
        }

        // 2) Local cover.* / icon.* in game folder
        if (bmp == null && profile.folderPath != null && !profile.folderPath.isEmpty()) {
            String[] names = {"cover.png", "cover.jpg", "cover.jpeg", "icon.png", "folder.jpg"};
            for (String n : names) {
                File f = new File(profile.folderPath, n);
                if (f.isFile() && f.length() > 64) {
                    bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bmp != null) break;
                }
            }
        }

        // 3) Embedded PNG icon inside .exe (.rsrc)
        if (bmp == null && profile.exePath != null && !profile.exePath.isEmpty()) {
            bmp = NarutoStyle.extractExeIconBitmap(profile.exePath);
        }

        // 4) Bundled assets/covers/<id>.png
        if (bmp == null) {
            try (InputStream is = getAssets().open("covers/" + safeFileId(profile.id) + ".png")) {
                bmp = BitmapFactory.decodeStream(is);
            } catch (Exception ignored) {}
        }

        coverCache.put(cacheKey, bmp);
        return bmp;
    }

    private static String safeFileId(String id) {
        if (id == null || id.isEmpty()) return "custom";
        return id.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void renderGameSelectorScreen() {
        profiles = NarutoGameProfile.loadProfiles(this);
        if (activeSelectorIndex >= profiles.size()) activeSelectorIndex = 0;

        for (NarutoGameProfile p : profiles) {
            if (p.isConfigured() && NarutoCpkModelExtractor.needsExtraction(this, p.folderPath)) {
                maybeStartCpkModelExtraction(p.folderPath, false);
                break;
            }
        }

        int accent = Color.parseColor("#FF7A1A");
        stageView.setThemeColors(
                Color.parseColor("#4A2308"),
                Color.parseColor("#1A0C04"),
                accent
        );
        if (stage3DView != null) {
            stage3DView.setGyroEnabled(true);
            stage3DView.setGraphicsPreview(false, 1.0f, true, 2);
            stage3DView.setStageState("main", accent, 0, 0.42f, false);
        }

        String rightLine1 = ImageFsInstaller.isInstalling()
                ? "SYSTEM: " + ImageFsInstaller.getProgress() + "%"
                : "LEEGAO · v1.3";

        foregroundLayer.addView(buildTopHeader(
                "NARUTO SHIPPUDEN · PORTABLE",
                "NARUTO STORM LAUNCHER",
                "MALI-G57",
                "PROTON 10",
                rightLine1,
                "Tap / tahan untuk cover",
                accent,
                false
        ));

        LinearLayout midStage = new LinearLayout(this);
        midStage.setOrientation(LinearLayout.HORIZONTAL);
        midStage.setGravity(Gravity.BOTTOM | Gravity.START);
        midStage.setPadding(dp(20), dp(8), dp(20), dp(8));
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.36f);
        midStage.setLayoutParams(midLp);
        midStage.setOnTouchListener((v, ev) -> stage3DView != null && stage3DView.handleStageTouch(ev));

        TextView seal = NarutoStyle.createKanjiSeal(this, "忍", Color.parseColor("#C62828"));
        midStage.addView(seal, new LinearLayout.LayoutParams(dp(26), dp(26)));

        TextView tvStageLabel = new TextView(this);
        tvStageLabel.setText("  NARUTO · PILIH GAME");
        styleShadowTitle(tvStageLabel, 15, Color.WHITE);
        midStage.addView(tvStageLabel);
        foregroundLayer.addView(midStage);

        final TextView tvFooterDesc = new TextView(this);
        tvFooterDesc.setText("Ketuk game untuk masuk · Tahan baris game untuk ganti cover.");
        tvFooterDesc.setTextColor(Color.parseColor("#E6EAF2"));
        tvFooterDesc.setTextSize(12);
        tvFooterDesc.setMaxLines(2);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        scroll.setLayoutParams(scrollLp);

        LinearLayout listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(dp(10), dp(2), dp(14), dp(12));

        final List<LinearLayout> cardViews = new ArrayList<>();
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        for (int i = 0; i < profiles.size(); i++) {
            final int idx = i;
            final NarutoGameProfile profile = profiles.get(i);
            final LinearLayout row = createShadowGameRow(i + 1, profile, i == activeSelectorIndex);
            final float[] downPos = {0f, 0f};
            final boolean[] longTriggered = {false};
            final Runnable longPressRunnable = () -> {
                longTriggered[0] = true;
                soundFX.playConfirm();
                openCoverPickerForProfile(profile);
            };

            row.setOnTouchListener((v, ev) -> {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downPos[0] = ev.getX();
                    downPos[1] = ev.getY();
                    longTriggered[0] = false;
                    uiHandler.postDelayed(longPressRunnable, 550);
                    if (activeSelectorIndex != idx) {
                        activeSelectorIndex = idx;
                        soundFX.playTick();
                        highlightSelectorRow(cardViews, profiles, idx, tvFooterDesc);
                    } else {
                        v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(90).start();
                    }
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (Math.abs(ev.getX() - downPos[0]) > touchSlop || Math.abs(ev.getY() - downPos[1]) > touchSlop) {
                        uiHandler.removeCallbacks(longPressRunnable);
                    }
                } else if (action == MotionEvent.ACTION_CANCEL) {
                    uiHandler.removeCallbacks(longPressRunnable);
                    v.animate().scaleX(idx == activeSelectorIndex ? 1.04f : 1.0f)
                            .scaleY(idx == activeSelectorIndex ? 1.04f : 1.0f).setDuration(120).start();
                } else if (action == MotionEvent.ACTION_UP) {
                    uiHandler.removeCallbacks(longPressRunnable);
                    if (!longTriggered[0]
                            && Math.abs(ev.getX() - downPos[0]) <= touchSlop * 2
                            && Math.abs(ev.getY() - downPos[1]) <= touchSlop * 2) {
                        soundFX.playConfirm();
                        activeProfile = profile;
                        currentSubPage = SUB_MAIN;
                        activeHubIndex = 0;
                        renderCurrentScreen();
                    } else {
                        v.animate().scaleX(idx == activeSelectorIndex ? 1.04f : 1.0f)
                                .scaleY(idx == activeSelectorIndex ? 1.04f : 1.0f).setDuration(120).start();
                    }
                }
                return true;
            });
            cardViews.add(row);
            listLayout.addView(row);
        }

        LinearLayout extraRow = new LinearLayout(this);
        extraRow.setOrientation(LinearLayout.HORIZONTAL);
        extraRow.setPadding(dp(8), dp(8), dp(4), dp(4));

        TextView btnAdd = createSkewActionTag("+ TAMBAH GAME / MOD", Color.parseColor("#CCFF7A1A"), Color.parseColor("#FFAE52"), Color.WHITE);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(0, dp(40), 1.3f);
        addLp.rightMargin = dp(8);
        btnAdd.setLayoutParams(addLp);
        btnAdd.setOnClickListener(v -> {
            soundFX.playConfirm();
            showAddCustomGameDialog();
        });
        extraRow.addView(btnAdd);

        TextView btnLic = createSkewActionTag("LICENSES (MIT)", Color.parseColor("#661A1E28"), Color.parseColor("#88FFFFFF"), Color.parseColor("#D0D6E2"));
        LinearLayout.LayoutParams licLp = new LinearLayout.LayoutParams(0, dp(40), 0.9f);
        btnLic.setLayoutParams(licLp);
        btnLic.setOnClickListener(v -> {
            soundFX.playConfirm();
            showLicensesDialog();
        });
        extraRow.addView(btnLic);

        listLayout.addView(extraRow);
        scroll.addView(listLayout);
        foregroundLayer.addView(scroll);

        foregroundLayer.addView(buildFooterBar(tvFooterDesc, "KETUK GAME UNTUK MASUK · TAHAN UNTUK GANTI COVER"));
    }

    private LinearLayout createShadowGameRow(int num, NarutoGameProfile profile, boolean selected) {
        int cardAccent = Color.parseColor("#FF7A1A");
        try {
            cardAccent = Color.parseColor(profile.accentHex);
        } catch (Exception ignored) {}

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(5);
        row.setLayoutParams(lp);
        row.setPivotX(0f);

        if (selected) {
            row.setBackground(NarutoStyle.createBrushDrawable(cardAccent));
            row.setScaleX(1.04f);
            row.setScaleY(1.04f);
        }

        // Skewed Cover Thumbnail Card (auto cover / exe icon / vector shinobi emblem)
        FrameLayout coverWrap = new FrameLayout(this);
        LinearLayout.LayoutParams covLp = new LinearLayout.LayoutParams(dp(44), dp(54));
        covLp.rightMargin = dp(10);
        coverWrap.setLayoutParams(covLp);
        coverWrap.setRotation(-5f);
        coverWrap.setBackground(NarutoStyle.createSealDrawable(Color.argb(180, 14, 16, 24)));
        coverWrap.setPadding(dp(2), dp(2), dp(2), dp(2));

        ImageView ivCover = new ImageView(this);
        ivCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap coverBmp = resolveGameCoverBitmap(profile);
        if (coverBmp != null) {
            ivCover.setImageBitmap(coverBmp);
        } else {
            ivCover.setImageDrawable(NarutoStyle.createGameCoverDrawable(profile.id, profile.title, cardAccent));
        }
        coverWrap.addView(ivCover, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        row.addView(coverWrap);

        TextView tvNum = new TextView(this);
        tvNum.setText(String.format(Locale.US, "%02d", num));
        tvNum.setTextColor(selected ? Color.WHITE : Color.parseColor("#B8BFC9"));
        tvNum.setTextSize(12);
        tvNum.setTypeface(Typeface.DEFAULT_BOLD);
        tvNum.setPadding(0, 0, dp(8), 0);
        row.addView(tvNum);

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(profile.title);
        styleShadowTitle(tvTitle, selected ? 18 : 16, selected ? Color.WHITE : Color.parseColor("#D8DCE6"));
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        center.addView(tvTitle);

        boolean ready = profile.isConfigured() && new File(profile.exePath).exists();
        boolean save100 = NarutoSaveHelper.is100SaveActive(this, profile);
        TextView tvSub = new TextView(this);
        String statusStr = ready
                ? "READY · " + new File(profile.exePath).getName() + (save100 ? " · 100% SAVE" : "")
                : profile.subtitle + " · BELUM DIATUR";
        tvSub.setText(statusStr);
        tvSub.setTextColor(ready ? Color.parseColor("#86EFAC") : Color.parseColor("#FBBF24"));
        tvSub.setTextSize(10);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        center.addView(tvSub);
        row.addView(center);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(selected ? "✦" : "›");
        tvBadge.setTextColor(selected ? Color.WHITE : Color.parseColor("#8E97A6"));
        tvBadge.setTextSize(selected ? 17 : 20);
        row.addView(tvBadge);

        return row;
    }

    private void highlightSelectorRow(List<LinearLayout> rows, List<NarutoGameProfile> profs, int targetIdx, TextView footer) {
        for (int i = 0; i < rows.size(); i++) {
            LinearLayout r = rows.get(i);
            NarutoGameProfile p = profs.get(i);
            boolean sel = (i == targetIdx);
            int cAccent = Color.parseColor("#FF7A1A");
            try { cAccent = Color.parseColor(p.accentHex); } catch (Exception ignored) {}
            r.setBackground(sel ? NarutoStyle.createBrushDrawable(cAccent) : null);
            r.animate()
                    .scaleX(sel ? 1.04f : 1.0f)
                    .scaleY(sel ? 1.04f : 1.0f)
                    .setDuration(140)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            if (sel) {
                stageView.setThemeColors(Color.parseColor("#4A2308"), Color.parseColor("#1A0C04"), cAccent);
                if (stage3DView != null) {
                    stage3DView.setStageState("main", cAccent, 0, 0.42f, false);
                }
                boolean ready = p.isConfigured() && new File(p.exePath).exists();
                footer.setText(ready ? "Siap dimainkan: " + p.exePath : "Ketuk untuk pilih folder " + p.title + ".");
            }
        }
    }

    private void renderGameHubScreen(final NarutoGameProfile profile) {
        if (profile.isConfigured() && NarutoCpkModelExtractor.needsExtraction(this, profile.folderPath)) {
            maybeStartCpkModelExtraction(profile.folderPath, false);
        }
        NarutoConfigHelper.StormGraphicsConfig gfx = NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile));
        NarutoRuntimeHelper.EngineSettings eng = NarutoRuntimeHelper.loadEngineSettings(this);

        String statsLine1 = ImageFsInstaller.isInstalling()
                ? "SYSTEM: " + ImageFsInstaller.getProgress() + "%"
                : gfx.width + "×" + gfx.height + " · " + profile.fpsLimit + " FPS · " + profile.aspectMode;
        String statsLine2 = eng.graphicsDriver.toUpperCase(Locale.ROOT) + " · " + eng.cpuCoresMode + "-CORE";

        int headerAccent = getPageAccentColor();
        boolean showLiveBadge = SUB_GRAPHICS.equals(currentSubPage)
                || SUB_PERFORMANCE.equals(currentSubPage)
                || SUB_DISPLAY.equals(currentSubPage);

        foregroundLayer.addView(buildTopHeader(
                "NARUTO SHIPPUDEN",
                profile.title,
                "NATIVE PC",
                "SMART 8",
                statsLine1,
                statsLine2,
                headerAccent,
                showLiveBadge
        ));

        if (SUB_MAIN.equals(currentSubPage)) {
            renderHubMainPage(profile, gfx, eng);
        } else if (SUB_GRAPHICS.equals(currentSubPage)) {
            renderGraphicsSubPage(profile);
        } else if (SUB_PERFORMANCE.equals(currentSubPage)) {
            renderPerformanceSubPage(profile);
        } else if (SUB_DISPLAY.equals(currentSubPage)) {
            renderDisplaySubPage(profile);
        } else if (SUB_CONTROLS.equals(currentSubPage)) {
            renderControlsSubPage();
        } else if (SUB_SAVE.equals(currentSubPage)) {
            renderSaveSubPage(profile);
        } else if (SUB_DRIVER.equals(currentSubPage)) {
            renderDriverSubPage();
        } else if (SUB_SYSTEM.equals(currentSubPage)) {
            renderSystemSubPage(profile);
        }
    }

    private int getPageAccentColor() {
        switch (currentSubPage) {
            case SUB_GRAPHICS: return Color.parseColor("#8B5CF6");
            case SUB_PERFORMANCE: return Color.parseColor("#EAB308");
            case SUB_DISPLAY: return Color.parseColor("#EF4444");
            case SUB_CONTROLS: return Color.parseColor("#38BDF8");
            case SUB_SAVE: return Color.parseColor("#F59E0B");
            case SUB_DRIVER: return Color.parseColor("#10B981");
            case SUB_SYSTEM: return Color.parseColor("#F43F5E");
            default: return Color.parseColor("#FF7A1A");
        }
    }

    private void renderHubMainPage(final NarutoGameProfile profile,
                                   NarutoConfigHelper.StormGraphicsConfig gfx,
                                   NarutoRuntimeHelper.EngineSettings eng) {
        final boolean ready = profile.isConfigured() && new File(profile.exePath).exists();
        final String resSummary = gfx.width + "×" + gfx.height + " · " + profile.fpsLimit + " FPS · " + profile.aspectMode;

        ControlsProfile activeCtrl = getSelectedControlsProfile(new InputControlsManager(this));
        String ctrlName = activeCtrl != null && activeCtrl.getName() != null
                ? activeCtrl.getName().toUpperCase(Locale.ROOT)
                : "VIRTUAL PAD";

        boolean saveActive = NarutoSaveHelper.is100SaveActive(this, profile);

        final List<HubMenuItem> items = new ArrayList<>();
        items.add(new HubMenuItem("01", "PLAY",
                ready ? resSummary : "FOLDER BELUM DIATUR",
                ready ? "Jalankan game langsung dengan RAM Guard & config terisolasi." : "Pilih folder game terlebih dahulu sebelum bermain.",
                "main", "戦", "NARUTO", 1,
                Color.parseColor("#4D2408"), Color.parseColor("#1C0D05"), Color.parseColor("#FF7A1A"),
                () -> launchNarutoGame(profile)));

        items.add(new HubMenuItem("02", "GRAPHICS",
                gfx.preset + " · " + gfx.resolutionScale + "% · SHADOW " + (gfx.shadowQuality == 0 ? "OFF" : (gfx.shadowQuality == 1 ? "LOW" : "HIGH")),
                "Preset POTATO, resolusi 35% (448×252), patch bayangan/partikel .exe & efek.",
                SUB_GRAPHICS, "絵", "SASUKE", 0,
                Color.parseColor("#24113D"), Color.parseColor("#11081E"), Color.parseColor("#8B5CF6"),
                () -> openSubPage(SUB_GRAPHICS)));

        items.add(new HubMenuItem("03", "PERFORMANCE",
                profile.fpsLimit + " FPS · MINI FPS " + (profile.fpsOverlay ? "ON" : "OFF"),
                "Atur batas FPS (saran 30 FPS Smart 8) dan Mini Floating FPS overlay.",
                SUB_PERFORMANCE, "速", "MINATO", 1,
                Color.parseColor("#3E2D09"), Color.parseColor("#171104"), Color.parseColor("#EAB308"),
                () -> openSubPage(SUB_PERFORMANCE)));

        items.add(new HubMenuItem("04", "DISPLAY",
                (profile.aspectMode != null ? profile.aspectMode : "WIDE") + " · FSR " + (profile.fsrEnabled ? "ON" : "OFF"),
                "Atur aspek layar WIDE penuh tanpa bar hitam / 16:9 asli dan FSR.",
                SUB_DISPLAY, "眼", "ITACHI", 0,
                Color.parseColor("#420A0E"), Color.parseColor("#180406"), Color.parseColor("#EF4444"),
                () -> openSubPage(SUB_DISPLAY)));

        items.add(new HubMenuItem("05", "CONTROLS",
                ctrlName + " · VIRTUAL PAD",
                "Pilih profile tombol sentuh, edit tata letak layar, dan mapping gamepad.",
                SUB_CONTROLS, "印", "KAKASHI", 1,
                Color.parseColor("#0D2440"), Color.parseColor("#07101C"), Color.parseColor("#38BDF8"),
                () -> openSubPage(SUB_CONTROLS)));

        items.add(new HubMenuItem("06", "100% SAVE",
                saveActive ? "AKTIF (FULL UNLOCK)" : "NONAKTIF · " + NarutoSaveHelper.get100SaveSourceLabel(this, profile),
                "Aktifkan/matikan 100% Save Data instan (save asli otomatis di-backup).",
                SUB_SAVE, "巻", "JIRAIYA", 0,
                Color.parseColor("#3D2506"), Color.parseColor("#170D02"), Color.parseColor("#F59E0B"),
                () -> openSubPage(SUB_SAVE)));

        items.add(new HubMenuItem("07", "DRIVER",
                eng.graphicsDriver.toUpperCase(Locale.ROOT) + " · " + eng.cpuCoresMode + "-CORE · " + eng.dxvkVersion.toUpperCase(Locale.ROOT),
                "Setting Mali-G57 (Leegao, DXVK/WineD3D, 8-Core CPU, Box64 0.4.3).",
                "engine", "輪", "PAIN", 0,
                Color.parseColor("#0A2F2C"), Color.parseColor("#051414"), Color.parseColor("#10B981"),
                () -> openSubPage(SUB_DRIVER)));

        items.add(new HubMenuItem("08", "SYSTEM",
                ready ? new File(profile.exePath).getName() : "PILIH FOLDER GAME",
                "Folder game, ganti cover, bersihkan storage, musik menu, model 3D (.glb).",
                SUB_SYSTEM, "影", "MADARA", 0,
                Color.parseColor("#381018"), Color.parseColor("#12060A"), Color.parseColor("#F43F5E"),
                () -> openSubPage(SUB_SYSTEM)));

        if (activeHubIndex < 0 || activeHubIndex >= items.size()) {
            activeHubIndex = 0;
        }
        HubMenuItem initial = items.get(activeHubIndex);
        stageView.setThemeColors(initial.topColor, initial.midColor, initial.accentColor);
        if (stage3DView != null) {
            stage3DView.setGyroEnabled(true);
            stage3DView.setGraphicsPreview(false, 1.0f, true, 2);
            stage3DView.setStageState(initial.slotKey, initial.accentColor, initial.animMode, 0.45f, false);
        }

        LinearLayout stageSpacer = new LinearLayout(this);
        stageSpacer.setOrientation(LinearLayout.VERTICAL);
        stageSpacer.setGravity(Gravity.BOTTOM);
        stageSpacer.setPadding(dp(18), dp(4), dp(18), dp(6));
        stageSpacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout stageControlsRow = new LinearLayout(this);
        stageControlsRow.setOrientation(LinearLayout.HORIZONTAL);
        stageControlsRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnAllGames = new TextView(this);
        btnAllGames.setText("‹ ALL GAMES");
        styleShadowTitle(btnAllGames, 13, Color.parseColor("#E6EAF2"));
        btnAllGames.setPadding(0, dp(6), dp(14), dp(6));
        btnAllGames.setOnClickListener(v -> {
            soundFX.playBack();
            activeProfile = null;
            currentSubPage = SUB_MAIN;
            renderCurrentScreen();
        });
        stageControlsRow.addView(btnAllGames);

        View flexSpacer = new View(this);
        stageControlsRow.addView(flexSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        stageSealKanjiView = NarutoStyle.createKanjiSeal(this, initial.sealKanji,
                Color.parseColor("#C62828"));
        stageControlsRow.addView(stageSealKanjiView, new LinearLayout.LayoutParams(dp(26), dp(26)));

        stageSealTagView = new TextView(this);
        stageSealTagView.setText("  " + initial.sealTag);
        styleShadowTitle(stageSealTagView, 14, Color.WHITE);
        stageControlsRow.addView(stageSealTagView);

        stageSpacer.addView(stageControlsRow);
        stageSpacer.setOnTouchListener((v, ev) -> stage3DView != null && stage3DView.handleStageTouch(ev));
        foregroundLayer.addView(stageSpacer);

        int screenH = getResources().getDisplayMetrics().heightPixels;
        int rowVertPad = screenH < 1300 ? dp(4) : dp(6);
        float activeTitleSp = screenH < 1300 ? 22f : 25f;
        float idleTitleSp = screenH < 1300 ? 16f : 18f;

        final LinearLayout menuContainer = new LinearLayout(this);
        menuContainer.setOrientation(LinearLayout.VERTICAL);
        menuContainer.setPadding(dp(10), dp(2), dp(18), dp(2));
        menuContainer.setClipChildren(false);
        menuContainer.setClipToPadding(false);

        final List<HubRowHolder> holders = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            HubMenuItem item = items.get(i);
            HubRowHolder h = new HubRowHolder();
            h.item = item;

            h.root = new LinearLayout(this);
            h.root.setOrientation(LinearLayout.HORIZONTAL);
            h.root.setGravity(Gravity.CENTER_VERTICAL);
            h.root.setPadding(dp(12), rowVertPad, dp(18), rowVertPad);
            h.root.setPivotX(0f);
            h.root.setClickable(false);
            h.root.setFocusable(false);

            h.tvNum = new TextView(this);
            h.tvNum.setText(item.number);
            h.tvNum.setTextSize(12);
            h.tvNum.setTypeface(Typeface.DEFAULT_BOLD);
            h.tvNum.setPadding(0, 0, dp(12), 0);
            h.root.addView(h.tvNum);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            h.tvTitle = new TextView(this);
            h.tvTitle.setText(item.title);
            styleShadowTitle(h.tvTitle, idleTitleSp, Color.parseColor("#CFD5E2"));
            titleRow.addView(h.tvTitle);

            h.tvStar = new TextView(this);
            h.tvStar.setText("  ✦");
            h.tvStar.setTextColor(Color.WHITE);
            h.tvStar.setTextSize(17);
            titleRow.addView(h.tvStar);

            col.addView(titleRow);

            h.tvSubInfo = new TextView(this);
            h.tvSubInfo.setText(item.subInfo);
            h.tvSubInfo.setTextColor(Color.parseColor("#F5F7FA"));
            h.tvSubInfo.setTextSize(10);
            h.tvSubInfo.setTypeface(Typeface.DEFAULT_BOLD);
            col.addView(h.tvSubInfo);

            h.root.addView(col);
            holders.add(h);
            menuContainer.addView(h.root);
        }

        final TextView tvFooterDesc = new TextView(this);
        tvFooterDesc.setTextColor(Color.parseColor("#F0F2F7"));
        tvFooterDesc.setTextSize(12);
        tvFooterDesc.setMaxLines(2);

        applyHubFocus(holders, activeHubIndex, false, false, activeTitleSp, idleTitleSp, tvFooterDesc);

        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final int[] downIdx = {-1};
        final float[] downY = {0f};
        final boolean[] isScrubbing = {false};

        menuContainer.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            float x = event.getX();
            float y = event.getY();
            int hitIdx = -1;
            if (x >= -dp(12) && x <= v.getWidth() + dp(12)) {
                for (int i = 0; i < holders.size(); i++) {
                    View r = holders.get(i).root;
                    if (y >= r.getTop() && y <= r.getBottom()) {
                        hitIdx = i;
                        break;
                    }
                }
            }

            if (action == MotionEvent.ACTION_DOWN) {
                downIdx[0] = hitIdx;
                downY[0] = y;
                isScrubbing[0] = false;
                if (hitIdx >= 0) {
                    boolean changed = (hitIdx != activeHubIndex);
                    activeHubIndex = hitIdx;
                    applyHubFocus(holders, hitIdx, true, changed, activeTitleSp, idleTitleSp, tvFooterDesc);
                    if (!changed) {
                        holders.get(hitIdx).root.animate()
                                .scaleX(1.14f).scaleY(1.14f).setDuration(90).start();
                    }
                }
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (Math.abs(y - downY[0]) > touchSlop) {
                    isScrubbing[0] = true;
                }
                if (isScrubbing[0] && hitIdx >= 0 && hitIdx != activeHubIndex) {
                    activeHubIndex = hitIdx;
                    applyHubFocus(holders, hitIdx, true, true, activeTitleSp, idleTitleSp, tvFooterDesc);
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                int targetIdx = (!isScrubbing[0] && downIdx[0] >= 0)
                        ? downIdx[0]
                        : (hitIdx >= 0 ? hitIdx : -1);
                if (targetIdx >= 0 && targetIdx < holders.size()) {
                    activeHubIndex = targetIdx;
                    applyHubFocus(holders, targetIdx, true, false, activeTitleSp, idleTitleSp, tvFooterDesc);
                    soundFX.playConfirm();
                    holders.get(targetIdx).item.action.run();
                } else if (activeHubIndex >= 0 && activeHubIndex < holders.size()) {
                    applyHubFocus(holders, activeHubIndex, true, false, activeTitleSp, idleTitleSp, tvFooterDesc);
                }
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                if (activeHubIndex >= 0 && activeHubIndex < holders.size()) {
                    applyHubFocus(holders, activeHubIndex, true, false, activeTitleSp, idleTitleSp, tvFooterDesc);
                }
                return true;
            }
            return false;
        });

        foregroundLayer.addView(menuContainer);
        foregroundLayer.addView(buildFooterBar(tvFooterDesc, "TAP OR DRAG MENU · RELEASE TO ENTER"));
    }

    private void applyHubFocus(List<HubRowHolder> holders, int focusIdx,
                               boolean animate, boolean playTickSound,
                               float activeTitleSp, float idleTitleSp,
                               TextView footerDesc) {
        if (playTickSound) {
            soundFX.playTick();
        }
        for (int i = 0; i < holders.size(); i++) {
            HubRowHolder h = holders.get(i);
            boolean active = (i == focusIdx);
            if (active) {
                h.root.setBackground(NarutoStyle.createBrushDrawable(h.item.accentColor));
                h.tvNum.setTextColor(Color.WHITE);
                h.tvTitle.setTextColor(Color.WHITE);
                h.tvTitle.setTextSize(activeTitleSp);
                h.tvStar.setVisibility(View.VISIBLE);
                h.tvSubInfo.setVisibility(View.VISIBLE);
                if (animate) {
                    h.root.animate()
                            .scaleX(1.10f)
                            .scaleY(1.10f)
                            .setDuration(150)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    h.tvStar.setRotation(-45f);
                    h.tvStar.animate().rotation(0f).setDuration(220).start();
                } else {
                    h.root.setScaleX(1.10f);
                    h.root.setScaleY(1.10f);
                }
                stageView.setThemeColors(h.item.topColor, h.item.midColor, h.item.accentColor);
                if (stage3DView != null) {
                    stage3DView.setStageState(h.item.slotKey, h.item.accentColor, h.item.animMode, 0.45f, false);
                }
                if (stageSealKanjiView != null) {
                    stageSealKanjiView.setText(h.item.sealKanji);
                }
                if (stageSealTagView != null) {
                    stageSealTagView.setText("  " + h.item.sealTag);
                }
                footerDesc.setText(h.item.description);
            } else {
                h.root.setBackground(null);
                h.tvNum.setTextColor(Color.parseColor("#8D95A5"));
                h.tvTitle.setTextColor(Color.parseColor("#CBD2DF"));
                h.tvTitle.setTextSize(idleTitleSp);
                h.tvStar.setVisibility(View.GONE);
                h.tvSubInfo.setVisibility(View.GONE);
                if (animate) {
                    h.root.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(140)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                } else {
                    h.root.setScaleX(1.0f);
                    h.root.setScaleY(1.0f);
                }
            }
        }
    }

    private void openSubPage(String page) {
        currentSubPage = page;
        renderCurrentScreen();
    }

    private LinearLayout createSubPageShell(String num, String title, String sealKanji, String sealTag,
                                            int topHex, int midHex, int accentHex,
                                            String footerText, String footerHint) {
        stageView.setThemeColors(topHex, midHex, accentHex);
        if (stage3DView != null) {
            stage3DView.setGyroEnabled(false);
            if (!SUB_GRAPHICS.equals(currentSubPage)) {
                stage3DView.setGraphicsPreview(false, 1.0f, true, 2);
            }
            int anim = (SUB_PERFORMANCE.equals(currentSubPage) || SUB_CONTROLS.equals(currentSubPage)) ? 1 : 0;
            String slot = SUB_DRIVER.equals(currentSubPage) ? "engine" : currentSubPage;
            stage3DView.setStageState(slot, accentHex, anim, 0.36f, false);
        }

        LinearLayout topSpacer = new LinearLayout(this);
        topSpacer.setOrientation(LinearLayout.HORIZONTAL);
        topSpacer.setGravity(Gravity.BOTTOM | Gravity.END);
        topSpacer.setPadding(dp(18), dp(4), dp(18), dp(6));
        topSpacer.setOnTouchListener((v, ev) -> stage3DView != null && stage3DView.handleStageTouch(ev));

        TextView seal = NarutoStyle.createKanjiSeal(this, sealKanji, Color.parseColor("#C62828"));
        topSpacer.addView(seal, new LinearLayout.LayoutParams(dp(24), dp(24)));

        TextView tvSealTag = new TextView(this);
        tvSealTag.setText("  " + sealTag);
        styleShadowTitle(tvSealTag, 13, Color.WHITE);
        topSpacer.addView(tvSealTag);

        foregroundLayer.addView(topSpacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.34f));

        LinearLayout headerWrap = new LinearLayout(this);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setPadding(dp(16), dp(2), dp(16), dp(6));

        TextView btnBack = new TextView(this);
        btnBack.setText("‹  BACK");
        styleShadowTitle(btnBack, 14, Color.WHITE);
        btnBack.setPadding(0, dp(4), dp(16), dp(4));
        btnBack.setOnClickListener(v -> {
            soundFX.playBack();
            currentSubPage = SUB_MAIN;
            renderCurrentScreen();
        });
        headerWrap.addView(btnBack);

        LinearLayout titleBar = new LinearLayout(this);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setBackground(NarutoStyle.createBrushDrawable(accentHex));
        titleBar.setPadding(dp(10), dp(6), dp(24), dp(6));

        TextView tvNum = new TextView(this);
        tvNum.setText(num);
        tvNum.setTextColor(Color.WHITE);
        tvNum.setTextSize(12);
        tvNum.setTypeface(Typeface.DEFAULT_BOLD);
        tvNum.setPadding(0, 0, dp(10), 0);
        titleBar.addView(tvNum);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        styleShadowTitle(tvTitle, 24, Color.WHITE);
        titleBar.addView(tvTitle);

        headerWrap.addView(titleBar);
        foregroundLayer.addView(headerWrap);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(6), dp(14), dp(14));
        scroll.addView(content);
        foregroundLayer.addView(scroll);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(footerText);
        tvDesc.setTextColor(Color.parseColor("#E8ECF5"));
        tvDesc.setTextSize(12);
        tvDesc.setMaxLines(2);
        foregroundLayer.addView(buildFooterBar(tvDesc, footerHint));

        return content;
    }

    private void renderGraphicsSubPage(final NarutoGameProfile profile) {
        if (!profile.isConfigured()) {
            currentSubPage = SUB_MAIN;
            renderHubMainPage(
                    profile,
                    NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile)),
                    NarutoRuntimeHelper.loadEngineSettings(this)
            );
            Toast.makeText(this, "Pilih folder game dulu di 08 SYSTEM.", Toast.LENGTH_SHORT).show();
            openFolderBrowser(profile);
            return;
        }
        int accent = Color.parseColor("#8B5CF6");
        final NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile));
        applyDeviceReferenceDims(cfg, profile);

        if (stage3DView != null) {
            stage3DView.setGraphicsPreview(true, cfg.resolutionScale / 100f, cfg.fxaa == 1, cfg.shadowQuality);
        }

        final NarutoExePatcher.PatchStatus patchStatus = NarutoExePatcher.inspect(profile.exePath);

        LinearLayout list = createSubPageShell(
                "02", "GRAPHICS", "絵", "SASUKE",
                Color.parseColor("#24113D"), Color.parseColor("#11081E"), accent,
                "Preview 3D mengikuti " + cfg.width + "×" + cfg.height + " (" + cfg.resolutionScale + "%). Keluar = tajam lagi.",
                "PINCH/PUTAR 3D · AUTO-PATCH .EXE AMAN · < BACK"
        );

        String[] presets = {"POTATO", "LIGHT", "MEDIUM", "HIGH", "ULTRA"};
        list.addView(buildOvalChoiceRow("OVERALL PRESET", presets, cfg.preset, accent, true, chosen -> {
            applyDeviceReferenceDims(cfg, profile);
            cfg.applyPreset(chosen);
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            boolean needPatch = (cfg.shadowQuality == 0 || cfg.particlesMode == 1);
            boolean patchedOk = NarutoExePatcher.syncFolderExecutables(profile.exePath, profile.folderPath, cfg.shadowQuality == 0, cfg.particlesMode == 1);
            if (needPatch && !patchedOk) {
                Toast.makeText(this, "Preset disimpan, tapi patch .exe gagal: " + NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_LONG).show();
            } else if (needPatch) {
                Toast.makeText(this, "Preset " + chosen + ": " + NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_SHORT).show();
            }
            soundFX.playConfirm();
            renderCurrentScreen();
        }));

        LinearLayout resRow = new LinearLayout(this);
        resRow.setOrientation(LinearLayout.HORIZONTAL);
        resRow.setGravity(Gravity.CENTER_VERTICAL);
        resRow.setPadding(dp(8), dp(10), dp(8), dp(10));

        TextView tvResLbl = new TextView(this);
        tvResLbl.setText("RES SCALE");
        styleShadowTitle(tvResLbl, 16, Color.WHITE);
        tvResLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        resRow.addView(tvResLbl);

        TextView btnMinus = createSkewActionTag("  -  ", Color.parseColor("#441E1E2E"), Color.parseColor("#88FFFFFF"), Color.WHITE);
        btnMinus.setOnClickListener(v -> {
            applyDeviceReferenceDims(cfg, profile);
            int next = Math.max(35, cfg.resolutionScale - 5);
            cfg.applyResolutionScale(next);
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            soundFX.playTick();
            renderCurrentScreen();
        });
        resRow.addView(btnMinus);

        TextView tvResVal = new TextView(this);
        tvResVal.setText("  " + cfg.resolutionScale + "% · " + cfg.width + "×" + cfg.height + "  ");
        tvResVal.setTextColor(Color.WHITE);
        tvResVal.setTextSize(13);
        tvResVal.setTypeface(Typeface.DEFAULT_BOLD);
        resRow.addView(tvResVal);

        TextView btnPlus = createSkewActionTag("  +  ", Color.parseColor("#441E1E2E"), Color.parseColor("#88FFFFFF"), Color.WHITE);
        btnPlus.setOnClickListener(v -> {
            applyDeviceReferenceDims(cfg, profile);
            int next = Math.min(100, cfg.resolutionScale + 5);
            cfg.applyResolutionScale(next);
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            soundFX.playTick();
            renderCurrentScreen();
        });
        resRow.addView(btnPlus);
        list.addView(resRow);

        String shadowCur = cfg.shadowQuality == 0 ? "OFF" : (cfg.shadowQuality == 1 ? "LOW" : "HIGH");
        String shadowLabel;
        if (patchStatus.shadowPatched) {
            shadowLabel = "SHADOWS (PATCHED " + patchStatus.shadowPatchedCount + " SYM)";
        } else if (patchStatus.supportsShadowPatch) {
            shadowLabel = cfg.shadowQuality == 0 ? "SHADOWS (BELUM TER-PATCH)" : "SHADOWS";
        } else {
            shadowLabel = "SHADOWS (LOW ONLY · .EXE N/A)";
        }
        list.addView(buildOvalChoiceRow(shadowLabel, new String[]{"OFF", "LOW", "HIGH"}, shadowCur, accent, false, chosen -> {
            cfg.shadowQuality = "OFF".equals(chosen) ? 0 : ("LOW".equals(chosen) ? 1 : 2);
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            boolean ok = NarutoExePatcher.syncFolderExecutables(profile.exePath, profile.folderPath, cfg.shadowQuality == 0, cfg.particlesMode == 1);
            if (!ok) {
                Toast.makeText(this, "Gagal sinkron Shadow .exe: " + NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_LONG).show();
            } else if (cfg.shadowQuality == 0 && cfg.particlesMode != 1) {
                Toast.makeText(this, NarutoExePatcher.getLastDiagnostic() + " Disarankan PARTICLES: OFF juga.", Toast.LENGTH_LONG).show();
            } else if (cfg.shadowQuality == 0) {
                Toast.makeText(this, NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_SHORT).show();
            }
            soundFX.playTick();
            renderCurrentScreen();
        }));

        String partCur = cfg.particlesMode == 1 ? "OFF" : "NORMAL";
        String partLabel = patchStatus.particlePatched
                ? "PARTICLES (PATCHED " + patchStatus.particlePatchedCount + " SYM)"
                : (patchStatus.supportsParticlePatch ? "PARTICLES" : "PARTICLES (.EXE N/A)");
        list.addView(buildOvalChoiceRow(partLabel, new String[]{"NORMAL", "OFF"}, partCur, accent, false, chosen -> {
            cfg.particlesMode = "OFF".equals(chosen) ? 1 : 0;
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            boolean ok = NarutoExePatcher.syncFolderExecutables(profile.exePath, profile.folderPath, cfg.shadowQuality == 0, cfg.particlesMode == 1);
            if (!ok) {
                Toast.makeText(this, "Gagal sinkron Particle .exe: " + NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_LONG).show();
            }
            soundFX.playTick();
            renderCurrentScreen();
        }));

        String texCur = cfg.texturesLevel == 0 ? "LOW" : (cfg.texturesLevel == 1 ? "MEDIUM" : "HIGH");
        list.addView(buildOvalChoiceRow("TEXTURES", new String[]{"LOW", "MEDIUM", "HIGH"}, texCur, accent, false, chosen -> {
            cfg.texturesLevel = "LOW".equals(chosen) ? 0 : ("MEDIUM".equals(chosen) ? 1 : 2);
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        String fxCur = cfg.effectsLevel == 0 ? "OFF" : (cfg.effectsLevel == 1 ? "LIGHT" : "HIGH");
        list.addView(buildOvalChoiceRow("EFFECTS (GLARE/FXAA/BLUR)", new String[]{"OFF", "LIGHT", "HIGH"}, fxCur, accent, false, chosen -> {
            int lvl = "OFF".equals(chosen) ? 0 : ("LIGHT".equals(chosen) ? 1 : 2);
            cfg.applyEffectsLevel(lvl);
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildToggleRow("VSYNC", cfg.vsync == 1, accent, () -> {
            cfg.vsync = cfg.vsync == 1 ? 0 : 1;
            cfg.preset = "CUSTOM";
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        if (patchStatus.hasBackup) {
            list.addView(buildActionRow(
                    "RESTORE .EXE ASLI & HAPUS BACKUP",
                    "Kembalikan .exe original dan hapus file backup .naruto_bak",
                    accent,
                    () -> {
                        boolean ok = NarutoExePatcher.restoreFolderOriginals(profile.exePath, profile.folderPath);
                        if (ok) {
                            cfg.shadowQuality = 1;
                            cfg.particlesMode = 0;
                            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
                            soundFX.playConfirm();
                            Toast.makeText(this, ".exe asli dipulihkan & backup .naruto_bak dihapus!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "Gagal memulihkan .exe: " + NarutoExePatcher.getLastDiagnostic(), Toast.LENGTH_LONG).show();
                        }
                        renderCurrentScreen();
                    }
            ));
        }

        if (NarutoConfigHelper.hasConfigIni(profile.folderPath) || patchStatus.hasBackup) {
            list.addView(buildActionRow(
                    "HAPUS CONFIG.INI & RESET GRAFIK",
                    "Hapus config.ini + kembalikan .exe original tanpa jejak patch",
                    accent,
                    () -> {
                        boolean deleted = !NarutoConfigHelper.hasConfigIni(profile.folderPath)
                                || NarutoConfigHelper.deleteGraphicsConfigs(profile.folderPath);
                        boolean restored = !patchStatus.hasBackup
                                || NarutoExePatcher.restoreFolderOriginals(profile.exePath, profile.folderPath);
                        if (deleted && restored) {
                            soundFX.playConfirm();
                            Toast.makeText(this, "config.ini & patch .exe dihapus bersih!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this,
                                    "Reset belum bersih: " + (!deleted ? "config.ini gagal dihapus. " : "")
                                            + (!restored ? NarutoExePatcher.getLastDiagnostic() : ""),
                                    Toast.LENGTH_LONG).show();
                        }
                        renderCurrentScreen();
                    }
            ));
        }
    }

    private void renderPerformanceSubPage(final NarutoGameProfile profile) {
        int accent = Color.parseColor("#EAB308");
        LinearLayout list = createSubPageShell(
                "03", "PERFORMANCE", "速", "MINATO",
                Color.parseColor("#3E2D09"), Color.parseColor("#171104"), accent,
                "Disarankan 30 FPS untuk Infinix Smart 8 agar suhu stabil dan tidak patah-patah.",
                "TAP ANGKA FPS UNTUK SIMPAN · < BACK"
        );

        String[] fpsOpts = {"20", "24", "30", "40", "50", "60"};
        list.addView(buildOvalChoiceRow("GAME FPS LIMIT", fpsOpts, String.valueOf(profile.fpsLimit), accent, true, chosen -> {
            profile.fpsLimit = Integer.parseInt(chosen);
            NarutoGameProfile.updateProfile(this, profile);
            if (profile.isConfigured()) {
                NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile));
                cfg.fps = profile.fpsLimit;
                NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            }
            soundFX.playConfirm();
            renderCurrentScreen();
        }));

        list.addView(buildToggleRow("MINI FLOATING FPS", profile.fpsOverlay, accent, () -> {
            profile.fpsOverlay = !profile.fpsOverlay;
            NarutoGameProfile.updateProfile(this, profile);
            soundFX.playTick();
            renderCurrentScreen();
        }));
    }

    private void renderDisplaySubPage(final NarutoGameProfile profile) {
        int accent = Color.parseColor("#EF4444");
        LinearLayout list = createSubPageShell(
                "04", "DISPLAY", "眼", "ITACHI",
                Color.parseColor("#420A0E"), Color.parseColor("#180406"), accent,
                "WIDE mengisi penuh layar HP (stretch tanpa bar hitam tepi); 16:9 mempertahankan rasio asli.",
                "TAP PILIHAN UNTUK SIMPAN · < BACK"
        );

        String curAspect = (profile.aspectMode == null || profile.aspectMode.isEmpty()) ? "WIDE" : profile.aspectMode;
        list.addView(buildOvalChoiceRow("ASPECT RATIO", new String[]{"16:9", "WIDE"}, curAspect, accent, true, chosen -> {
            profile.aspectMode = chosen;
            NarutoGameProfile.updateProfile(this, profile);
            if (profile.isConfigured()) {
                NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile));
                applyDeviceReferenceDims(cfg, profile);
                cfg.applyResolutionScale(cfg.resolutionScale);
                NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
            }
            soundFX.playConfirm();
            renderCurrentScreen();
        }));

        list.addView(buildToggleRow("UPSCALING (FSR)", profile.fsrEnabled, accent, () -> {
            profile.fsrEnabled = !profile.fsrEnabled;
            NarutoGameProfile.updateProfile(this, profile);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        float curSharp = profile.fsrSharpness <= 0f ? 1.0f : profile.fsrSharpness;
        String sharpCur = String.format(Locale.US, "%.1f", curSharp);
        list.addView(buildOvalChoiceRow("FSR SHARPNESS", new String[]{"1.0", "1.5", "2.0", "3.0"}, sharpCur, accent, false, chosen -> {
            profile.fsrSharpness = Float.parseFloat(chosen);
            NarutoGameProfile.updateProfile(this, profile);
            soundFX.playTick();
            renderCurrentScreen();
        }));
    }

    private ControlsProfile getSelectedControlsProfile(InputControlsManager mgr) {
        ControlsProfile chosen = NarutoRuntimeHelper.ensureDefaultGamepadSelected(this, mgr);
        if (chosen != null) return chosen;

        ArrayList<ControlsProfile> all = mgr.getProfiles();
        if (all == null || all.isEmpty()) return null;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        int savedIdx = prefs.getInt(PREF_SELECTED_CTRL_IDX, -1);
        if (savedIdx >= 0 && savedIdx < all.size()) {
            return all.get(savedIdx);
        }
        prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, 0).apply();
        return all.get(0);
    }

    private void renderControlsSubPage() {
        int accent = Color.parseColor("#38BDF8");
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        final InputControlsManager mgr = new InputControlsManager(this);

        NarutoRuntimeHelper.ensureDefaultGamepadSelected(this, mgr);
        ArrayList<ControlsProfile> editable = mgr.getProfiles(true);
        if (editable == null || editable.isEmpty()) {
            ControlsProfile created = mgr.createProfile("Naruto Storm");
            ArrayList<ControlsProfile> allAfter = mgr.getProfiles();
            int idx = allAfter != null ? allAfter.indexOf(created) : 0;
            prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, Math.max(0, idx))
                    .putBoolean("show_touchscreen_controls_enabled", true)
                    .apply();
            editable = mgr.getProfiles(true);
        }

        final ArrayList<ControlsProfile> allProfiles = mgr.getProfiles();
        final ControlsProfile selected = getSelectedControlsProfile(mgr);
        final String selectedName = selected != null && selected.getName() != null ? selected.getName() : "Naruto Storm";

        LinearLayout list = createSubPageShell(
                "05", "CONTROLS", "印", "KAKASHI",
                Color.parseColor("#0D2440"), Color.parseColor("#07101C"), accent,
                "Virtual Gamepad terkunci otomatis saat PLAY. Edit tata letak tombol di sini.",
                "AUTO-SAVE PROFILE · < BACK"
        );

        String[] profileNames = new String[editable.size()];
        for (int i = 0; i < editable.size(); i++) {
            String n = editable.get(i).getName();
            profileNames[i] = n != null ? n : ("Profile " + editable.get(i).id);
        }

        final ArrayList<ControlsProfile> editableRef = editable;
        list.addView(buildOvalChoiceRow("PROFILE KONTROL", profileNames, selectedName, accent, true, chosen -> {
            for (ControlsProfile p : editableRef) {
                if (p.getName() != null && p.getName().equalsIgnoreCase(chosen)) {
                    int realIdx = allProfiles.indexOf(p);
                    if (realIdx >= 0) {
                        prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, realIdx).apply();
                    }
                    break;
                }
            }
            soundFX.playConfirm();
            renderCurrentScreen();
        }));

        list.addView(buildActionRow(
                "BUKA VISUAL CONTROLS EDITOR",
                "Edit posisi & ukuran tombol virtual untuk: " + selectedName,
                accent,
                () -> {
                    soundFX.playConfirm();
                    ControlsProfile target = getSelectedControlsProfile(mgr);
                    if (target == null) {
                        target = mgr.createProfile("Naruto Storm");
                    }
                    Intent intent = new Intent(MainActivity.this, ControlsEditorActivity.class);
                    intent.putExtra("profile_id", target.id);
                    startActivity(intent);
                }
        ));

        int curOpacityPct = Math.round(prefs.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY) * 100f);
        curOpacityPct = Math.max(10, Math.min(100, curOpacityPct));
        final int opacityNow = curOpacityPct;

        LinearLayout opRow = new LinearLayout(this);
        opRow.setOrientation(LinearLayout.HORIZONTAL);
        opRow.setGravity(Gravity.CENTER_VERTICAL);
        opRow.setPadding(dp(8), dp(10), dp(8), dp(10));

        TextView tvOpLbl = new TextView(this);
        tvOpLbl.setText("TRANSPARANSI TOMBOL");
        styleShadowTitle(tvOpLbl, 15, Color.WHITE);
        tvOpLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        opRow.addView(tvOpLbl);

        TextView btnOpMinus = createSkewActionTag("  -  ", Color.parseColor("#441E1E2E"), Color.parseColor("#88FFFFFF"), Color.WHITE);
        btnOpMinus.setOnClickListener(v -> {
            int next = Math.max(10, opacityNow - 10);
            prefs.edit().putFloat("overlay_opacity", next / 100f).apply();
            soundFX.playTick();
            renderCurrentScreen();
        });
        opRow.addView(btnOpMinus);

        TextView tvOpVal = new TextView(this);
        tvOpVal.setText("  " + opacityNow + "%  ");
        tvOpVal.setTextColor(Color.WHITE);
        tvOpVal.setTextSize(13);
        tvOpVal.setTypeface(Typeface.DEFAULT_BOLD);
        opRow.addView(tvOpVal);

        TextView btnOpPlus = createSkewActionTag("  +  ", Color.parseColor("#441E1E2E"), Color.parseColor("#88FFFFFF"), Color.WHITE);
        btnOpPlus.setOnClickListener(v -> {
            int next = Math.min(100, opacityNow + 10);
            prefs.edit().putFloat("overlay_opacity", next / 100f).apply();
            soundFX.playTick();
            renderCurrentScreen();
        });
        opRow.addView(btnOpPlus);
        list.addView(opRow);

        boolean touchEnabled = prefs.getBoolean("show_touchscreen_controls_enabled", true);
        list.addView(buildToggleRow("TAMPILKAN TOMBOL SENTUH", touchEnabled, accent, () -> {
            prefs.edit().putBoolean("show_touchscreen_controls_enabled", !touchEnabled).apply();
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildActionRow(
                "BUAT / DUPLIKAT PROFILE",
                "Buat profile baru atau gandakan " + selectedName,
                accent,
                () -> showCreateOrDuplicateProfileDialog(mgr, selected)
        ));

        ArrayList<ExternalController> connected = ExternalController.getControllers();
        if (connected != null && !connected.isEmpty()) {
            for (final ExternalController ec : connected) {
                list.addView(buildActionRow(
                        "GAMEPAD: " + ec.getName(),
                        "Ketuk untuk atur mapping tombol stik",
                        accent,
                        () -> {
                            ControlsProfile target = getSelectedControlsProfile(mgr);
                            if (target == null) return;
                            soundFX.playConfirm();
                            Intent intent = new Intent(MainActivity.this, ExternalControllerBindingsActivity.class);
                            intent.putExtra("profile_id", target.id);
                            intent.putExtra("controller_id", ec.getId());
                            startActivity(intent);
                        }
                ));
            }
        }
    }

    private void renderSaveSubPage(final NarutoGameProfile profile) {
        int accent = Color.parseColor("#F59E0B");
        String appId = NarutoSaveHelper.getAppId(profile);
        String sourceLabel = NarutoSaveHelper.get100SaveSourceLabel(this, profile);
        boolean active = NarutoSaveHelper.is100SaveActive(this, profile);

        LinearLayout list = createSubPageShell(
                "06", "100% SAVE", "巻", "JIRAIYA",
                Color.parseColor("#3D2506"), Color.parseColor("#170D02"), accent,
                "AppID: " + appId + " · Sumber: " + sourceLabel + ". Save asli otomatis di-backup.",
                "IMPORT .ZIP/.S ATAU SAKLAR ON/OFF · < BACK"
        );

        list.addView(buildToggleRow("AKTIFKAN 100% SAVE DATA", active, accent, () -> {
            if (!profile.isConfigured()) {
                Toast.makeText(this, "Pilih folder game dulu di 08 SYSTEM.", Toast.LENGTH_SHORT).show();
                openFolderBrowser(profile);
                return;
            }
            boolean wantEnable = !active;
            if (wantEnable && !NarutoSaveHelper.hasAny100Save(this, profile)) {
                soundFX.playConfirm();
                Toast.makeText(this, "Belum ada file 100% Save. Pilih file .zip atau .S dari HP.", Toast.LENGTH_LONG).show();
                openImportSavePicker();
                return;
            }
            boolean ok = NarutoSaveHelper.set100SaveEnabled(this, profile, wantEnable);
            if (ok) {
                soundFX.playConfirm();
                Toast.makeText(this,
                        wantEnable ? "100% Save diaktifkan! (Save asli aman ter-backup)" : "Save asli dipulihkan.",
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Gagal menukar save data.", Toast.LENGTH_SHORT).show();
            }
            renderCurrentScreen();
        }));

        list.addView(buildActionRow(
                "IMPORT SAVE (.ZIP / .S) DARI HP",
                "Sumber saat ini: " + sourceLabel,
                accent,
                () -> {
                    soundFX.playConfirm();
                    openImportSavePicker();
                }
        ));

        list.addView(buildActionRow(
                "INFO LOKASI SAVE (" + appId + ")",
                "Target: " + String.join(" + ", NarutoSaveHelper.getSaveFileAliases(profile)) + " · Wine + Crack",
                accent,
                () -> {
                    soundFX.playTick();
                    String report = NarutoSaveHelper.getDiagnosticReport(this, profile);
                    String targetsLog = NarutoSaveHelper.getLastAppliedTargetsLog(this, profile);
                    String detail = "1. Import file .zip atau .S (untuk Storm 4 otomatis ditulis sebagai NSUNS4.S + STORM4.S + nama .S asli jika ada).\n"
                            + "2. Ubah saklar AKTIFKAN 100% SAVE DATA menjadi ON (juga otomatis disinkronkan lagi setiap kali 01 PLAY ditekan).\n"
                            + "3. Save lama kamu otomatis di-backup dan kembali saat saklar dimatikan (OFF).\n\n"
                            + report;
                    if (targetsLog != null && !targetsLog.isEmpty()) {
                        detail += "\n\nLokasi terakhir yang berhasil ditulis:\n" + targetsLog;
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("Cara Pakai & Diagnostik 100% Save")
                            .setMessage(detail)
                            .setPositiveButton("Mengerti", null)
                            .show();
                }
        ));
    }

    private void openImportSavePicker() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        startActivityForResult(pick, PICK_SAVE_REQUEST_CODE);
    }

    private void openCoverPickerForProfile(NarutoGameProfile profile) {
        pendingCoverProfile = profile;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        startActivityForResult(pick, PICK_COVER_REQUEST_CODE);
    }

    private void showCreateOrDuplicateProfileDialog(final InputControlsManager mgr, final ControlsProfile current) {
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        final EditText et = new EditText(this);
        et.setHint("Nama profile (contoh: Storm 4 Pro)");
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#7D8596"));
        et.setPadding(dp(18), dp(14), dp(18), dp(10));

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Profile Kontrol")
                .setView(et)
                .setPositiveButton("Buat Baru", (d, w) -> {
                    String name = et.getText().toString().trim();
                    if (name.isEmpty()) name = "Naruto Custom";
                    ControlsProfile p = mgr.createProfile(name);
                    int idx = mgr.getProfiles().indexOf(p);
                    if (idx >= 0) prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, idx).apply();
                    soundFX.playConfirm();
                    renderCurrentScreen();
                })
                .setNegativeButton("Batal", null);
        if (current != null) {
            b.setNeutralButton("Duplikat", (d, w) -> {
                ControlsProfile p = mgr.duplicateProfile(current);
                int idx = mgr.getProfiles().indexOf(p);
                if (idx >= 0) prefs.edit().putInt(PREF_SELECTED_CTRL_IDX, idx).apply();
                soundFX.playConfirm();
                renderCurrentScreen();
            });
        }
        b.show();
    }

    private void renderDriverSubPage() {
        int accent = Color.parseColor("#10B981");
        final NarutoRuntimeHelper.EngineSettings s = NarutoRuntimeHelper.loadEngineSettings(this);

        LinearLayout list = createSubPageShell(
                "07", "DRIVER (MALI-G57)", "輪", "PAIN",
                Color.parseColor("#0A2F2C"), Color.parseColor("#051414"), accent,
                "Driver Vulkan aktif: SYSTEM HP (Mali-G57 · Non-Adreno). Atur core CPU & DXVK di sini.",
                "AUTO-SAVE KE CONTAINER · < BACK"
        );

        list.addView(buildOvalChoiceRow("WRAPPER DRIVER (SYSTEM MALI)", new String[]{"wrapper-leegao", "wrapper"}, s.graphicsDriver, accent, true, chosen -> {
            s.graphicsDriver = chosen;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playConfirm();
            renderCurrentScreen();
        }));

        String coreLabel = "8".equals(s.cpuCoresMode) ? "ALL 8-CORE" : "4-CORE";
        list.addView(buildOvalChoiceRow("CPU CORES", new String[]{"ALL 8-CORE", "4-CORE"}, coreLabel, accent, false, chosen -> {
            s.cpuCoresMode = chosen.startsWith("ALL") ? "8" : "4";
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        String dxMode = "wined3d".equalsIgnoreCase(s.dxwrapper) ? "WineD3D" : "DXVK";
        list.addView(buildOvalChoiceRow("DX RENDERER", new String[]{"DXVK", "WineD3D"}, dxMode, accent, false, chosen -> {
            s.dxwrapper = "WineD3D".equalsIgnoreCase(chosen) ? "wined3d" : "dxvk+vkd3d";
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildOvalChoiceRow("VULKAN VERSION", new String[]{"1.1", "1.2", "1.3"}, s.vulkanVersion, accent, false, chosen -> {
            s.vulkanVersion = chosen;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildOvalChoiceRow("DXVK VERSION", new String[]{"1.10.3-async", "1.11.1-sarek"}, s.dxvkVersion, accent, false, chosen -> {
            s.dxvkVersion = chosen;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildOvalChoiceRow("32-BIT EMULATOR", new String[]{"box64", "FEXCore"}, s.emulator, accent, false, chosen -> {
            s.emulator = chosen;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildOvalChoiceRow("EMU PRESET",
                new String[]{Box64Preset.PERFORMANCE, Box64Preset.INTERMEDIATE, Box64Preset.COMPATIBILITY},
                s.emulatorPreset, accent, false, chosen -> {
                    s.emulatorPreset = chosen;
                    NarutoRuntimeHelper.saveEngineSettings(this, s);
                    soundFX.playTick();
                    renderCurrentScreen();
                }));

        list.addView(buildToggleRow("DISABLE KHR_PRESENT_WAIT", s.disablePresentWait, accent, () -> {
            s.disablePresentWait = !s.disablePresentWait;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildToggleRow("ASTC TRANSCODE", s.astcTranscode, accent, () -> {
            s.astcTranscode = !s.astcTranscode;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildToggleRow("BCN EMULATION CACHE", s.bcnEmulationCache, accent, () -> {
            s.bcnEmulationCache = !s.bcnEmulationCache;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildOvalChoiceRow("AUDIO DRIVER", new String[]{"pulseaudio", "alsa"}, s.audioDriver, accent, false, chosen -> {
            s.audioDriver = chosen;
            NarutoRuntimeHelper.saveEngineSettings(this, s);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        list.addView(buildActionRow("RESET DEFAULT SMART 8", "Leegao + 8-Core + 1.10.3 Async + Box64 Perf", accent, () -> {
            NarutoRuntimeHelper.saveEngineSettings(this, new NarutoRuntimeHelper.EngineSettings());
            soundFX.playConfirm();
            Toast.makeText(this, "Driver dikembalikan ke setting Smart 8.", Toast.LENGTH_SHORT).show();
            renderCurrentScreen();
        }));
    }

    private void renderSystemSubPage(final NarutoGameProfile profile) {
        int accent = Color.parseColor("#F43F5E");
        LinearLayout list = createSubPageShell(
                "08", "SYSTEM", "影", "MADARA",
                Color.parseColor("#381018"), Color.parseColor("#12060A"), accent,
                "Folder game: " + (profile.isConfigured() ? profile.exePath : "Belum dipilih"),
                "TAP UNTUK UBAH · < BACK"
        );

        list.addView(buildActionRow("GANTI FOLDER / .EXE GAME",
                profile.isConfigured() ? new File(profile.exePath).getName() : "Ketuk untuk pilih folder",
                accent, () -> {
                    soundFX.playConfirm();
                    openFolderBrowser(profile);
                }));

        list.addView(buildActionRow("GANTI COVER GAME (.PNG / .JPG)",
                "Ubah gambar thumbnail kartu game di menu pilih game",
                accent, () -> {
                    soundFX.playConfirm();
                    openCoverPickerForProfile(profile);
                }));

        list.addView(buildActionRow("PRESET POTATO SMART 8 (MAX FPS)",
                "35% WIDE FULL (448×252 stretch) · 30 FPS · Patch Shadow/Particle",
                accent, () -> {
                    profile.fpsLimit = 30;
                    profile.fpsOverlay = true;
                    profile.aspectMode = "WIDE";
                    profile.fsrEnabled = false;
                    profile.fsrSharpness = 1.0f;
                    NarutoGameProfile.updateProfile(this, profile);
                    if (profile.isConfigured()) {
                        NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath, getRefBaseHeight(profile));
                        applyDeviceReferenceDims(cfg, profile);
                        cfg.applyPreset("POTATO");
                        cfg.fps = 30;
                        NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
                        NarutoExePatcher.syncFolderExecutables(profile.exePath, profile.folderPath, true, true);
                    }
                    soundFX.playConfirm();
                    Toast.makeText(this, "Preset POTATO Smart 8 aktif!", Toast.LENGTH_SHORT).show();
                    renderCurrentScreen();
                }));

        list.addView(buildActionRow("BERSIHKAN CACHE & SISA RUNTIME",
                "Terpakai: " + NarutoRuntimeHelper.getAppStorageLabel(this) + " · Hapus Proton 9, Gecko/Mono, driver Adreno & cache (save aman)",
                accent, () -> {
                    soundFX.playConfirm();
                    Toast.makeText(this, "Membersihkan sisa runtime...", Toast.LENGTH_SHORT).show();
                    bgExecutor.execute(() -> {
                        final String freed = NarutoRuntimeHelper.cleanOldRuntimeStorage(MainActivity.this);
                        uiHandler.post(() -> {
                            Toast.makeText(MainActivity.this, "Selesai! Berhasil hemat " + freed + " storage.", Toast.LENGTH_LONG).show();
                            renderCurrentScreen();
                        });
                    });
                }));

        list.addView(buildActionRow("BAHASA TEKS GAME",
                "Saat ini: " + profile.gameLanguage.toUpperCase(Locale.ROOT),
                accent, () -> {
                    soundFX.playConfirm();
                    showGameLanguageDialog(profile);
                }));

        list.addView(buildActionRow("MODEL 3D KARAKTER (.GLB)",
                "Main: " + NinjaStage3DView.getSlotLabel(this, "main") + " (Tap untuk ganti/reset)",
                accent, () -> {
                    soundFX.playConfirm();
                    showModel3DPickerMenu();
                }));

        boolean musicOn = PreferenceManager.getDefaultSharedPreferences(this).getBoolean(PREF_MENU_MUSIC, true);
        list.addView(buildToggleRow("MENU MUSIC (AMBIENT)", musicOn, accent, () -> {
            boolean next = !musicOn;
            PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean(PREF_MENU_MUSIC, next).apply();
            if (ambientBGM != null) ambientBGM.setEnabled(next);
            soundFX.playTick();
            renderCurrentScreen();
        }));

        boolean soundOn = PreferenceManager.getDefaultSharedPreferences(this).getBoolean(PREF_UI_SOUND, true);
        list.addView(buildToggleRow("UI SOUND EFFECTS", soundOn, accent, () -> {
            boolean next = !soundOn;
            PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean(PREF_UI_SOUND, next).apply();
            soundFX.setEnabled(next);
            if (next) soundFX.playConfirm();
            renderCurrentScreen();
        }));

        list.addView(buildActionRow("LICENSES (MIT) & INFO",
                "Winlator, WinlatorMali, Wine, Box64, DXVK",
                accent, () -> {
                    soundFX.playConfirm();
                    showLicensesDialog();
                }));

        if (profile.id.startsWith("custom_")) {
            list.addView(buildActionRow("HAPUS DARI DAFTAR",
                    "Hanya menghapus dari launcher (file game aman)",
                    accent, () -> {
                        soundFX.playBack();
                        removeCustomProfile(profile);
                    }));
        }
    }

    private interface OptionCallback {
        void onSelect(String value);
    }

    private View buildOvalChoiceRow(String label, String[] options, String currentValue,
                                    int accent, boolean brushRowBg, final OptionCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(9), dp(10), dp(11));
        if (brushRowBg) {
            row.setBackground(NarutoStyle.createBrushDrawable(accent));
        }

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        styleShadowTitle(tvLbl, 16, Color.WHITE);
        row.addView(tvLbl);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout optRow = new LinearLayout(this);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setGravity(Gravity.CENTER_VERTICAL);
        optRow.setPadding(0, dp(5), 0, dp(2));

        for (final String opt : options) {
            boolean active = opt.equalsIgnoreCase(currentValue);
            TextView tvOpt = new TextView(this);
            tvOpt.setText(opt.toUpperCase(Locale.ROOT));
            tvOpt.setTextSize(12);
            tvOpt.setTypeface(Typeface.DEFAULT_BOLD);
            tvOpt.setTextColor(active ? Color.WHITE : Color.parseColor("#B6BECB"));
            tvOpt.setPadding(dp(13), dp(6), dp(13), dp(6));
            if (active) {
                tvOpt.setBackground(NarutoStyle.createOvalRingDrawable(accent));
            }
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.rightMargin = dp(6);
            tvOpt.setLayoutParams(olp);
            tvOpt.setOnClickListener(v -> cb.onSelect(opt));
            optRow.addView(tvOpt);
        }

        hsv.addView(optRow);
        row.addView(hsv);
        return row;
    }

    private View buildToggleRow(String label, boolean enabled, int accent, final Runnable onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        styleShadowTitle(tvLbl, 15, Color.WHITE);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvLbl);

        TextView badge = new TextView(this);
        badge.setText(enabled ? "ON" : "OFF");
        badge.setTextColor(enabled ? Color.WHITE : Color.parseColor("#9BA3B4"));
        badge.setTextSize(12);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(14), dp(6), dp(14), dp(6));
        badge.setMinimumWidth(dp(64));
        badge.setBackground(NarutoStyle.createStampDrawable(
                enabled ? Color.argb(190, Color.red(accent), Color.green(accent), Color.blue(accent)) : Color.parseColor("#44141822"),
                enabled ? Color.WHITE : Color.parseColor("#6E7687")
        ));
        row.addView(badge);

        row.setOnClickListener(v -> onToggle.run());
        return row;
    }

    private View buildActionRow(String label, String valueHint, int accent, final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        styleShadowTitle(tvLbl, 15, Color.WHITE);
        left.addView(tvLbl);

        TextView tvHint = new TextView(this);
        tvHint.setText(valueHint);
        tvHint.setTextColor(Color.parseColor("#B5BDCB"));
        tvHint.setTextSize(11);
        tvHint.setSingleLine(true);
        tvHint.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        left.addView(tvHint);

        row.addView(left);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(accent);
        arrow.setTextSize(24);
        arrow.setPadding(dp(10), 0, dp(4), 0);
        row.addView(arrow);

        row.setOnClickListener(v -> onTap.run());
        return row;
    }

    private TextView createSkewActionTag(String text, int fillColor, int strokeColor, int textColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(5), dp(12), dp(5));
        tv.setBackground(NarutoStyle.createSkewTagDrawable(fillColor, strokeColor));
        return tv;
    }

    private LinearLayout buildTopHeader(String overline, String title, String tag1, String tag2,
                                        String rightStat1, String rightStat2, int accent,
                                        boolean livePreviewBadge) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(14), dp(18), dp(4));

        LinearLayout overRow = new LinearLayout(this);
        overRow.setOrientation(LinearLayout.HORIZONTAL);
        overRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvOver = new TextView(this);
        tvOver.setText(overline);
        tvOver.setTextColor(accent);
        tvOver.setTextSize(10);
        tvOver.setTypeface(Typeface.DEFAULT_BOLD);
        tvOver.setLetterSpacing(0.18f);
        tvOver.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        overRow.addView(tvOver);

        if (livePreviewBadge) {
            TextView tvLive = createSkewActionTag(
                    "LIVE PREVIEW",
                    Color.argb(140, Color.red(accent), Color.green(accent), Color.blue(accent)),
                    Color.WHITE,
                    Color.WHITE
            );
            tvLive.setTextSize(8);
            tvLive.setPadding(dp(8), dp(2), dp(8), dp(2));
            overRow.addView(tvLive);
        }
        header.addView(overRow);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        styleShadowTitle(tvTitle, 22, Color.WHITE);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(tvTitle);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        subRow.setPadding(0, dp(4), 0, 0);

        TextView tvTag1 = createSkewActionTag(
                tag1,
                Color.argb(60, Color.red(accent), Color.green(accent), Color.blue(accent)),
                accent,
                accent
        );
        tvTag1.setTextSize(9);
        tvTag1.setPadding(dp(9), dp(3), dp(9), dp(3));
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        t1Lp.rightMargin = dp(5);
        tvTag1.setLayoutParams(t1Lp);
        subRow.addView(tvTag1);

        TextView tvTag2 = createSkewActionTag(
                tag2,
                Color.parseColor("#33181D28"),
                Color.parseColor("#66FFFFFF"),
                Color.parseColor("#D0D6E2")
        );
        tvTag2.setTextSize(9);
        tvTag2.setPadding(dp(9), dp(3), dp(9), dp(3));
        subRow.addView(tvTag2);

        LinearLayout rightStats = new LinearLayout(this);
        rightStats.setOrientation(LinearLayout.VERTICAL);
        rightStats.setGravity(Gravity.END);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rLp.leftMargin = dp(6);
        rightStats.setLayoutParams(rLp);

        TextView tvR1 = new TextView(this);
        tvR1.setText(rightStat1);
        tvR1.setTextColor(Color.WHITE);
        tvR1.setTextSize(10);
        tvR1.setTypeface(Typeface.DEFAULT_BOLD);
        tvR1.setGravity(Gravity.END);
        tvR1.setSingleLine(true);
        tvR1.setEllipsize(TextUtils.TruncateAt.END);
        rightStats.addView(tvR1);
        systemStatusStatView = tvR1;

        TextView tvR2 = new TextView(this);
        tvR2.setText(rightStat2);
        tvR2.setTextColor(Color.parseColor("#B5BDCB"));
        tvR2.setTextSize(9);
        tvR2.setGravity(Gravity.END);
        tvR2.setSingleLine(true);
        tvR2.setEllipsize(TextUtils.TruncateAt.END);
        rightStats.addView(tvR2);

        subRow.addView(rightStats);
        header.addView(subRow);
        return header;
    }

    private LinearLayout buildFooterBar(TextView descView, String hintText) {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(dp(18), dp(6), dp(18), dp(14));

        footer.addView(descView);

        TextView tvHint = new TextView(this);
        tvHint.setText(hintText);
        tvHint.setTextColor(Color.parseColor("#9DA5B4"));
        tvHint.setTextSize(9);
        tvHint.setTypeface(Typeface.DEFAULT_BOLD);
        tvHint.setLetterSpacing(0.14f);
        tvHint.setPadding(0, dp(6), 0, 0);
        footer.addView(tvHint);
        return footer;
    }

    private void launchNarutoGame(final NarutoGameProfile profile) {
        if (!profile.isConfigured() || !new File(profile.exePath).exists()) {
            new AlertDialog.Builder(this)
                    .setTitle("Folder Game Belum Dipilih")
                    .setMessage("Pilih dulu folder tempat file .exe game ini berada.")
                    .setPositiveButton("Pilih Folder Sekarang", (d, w) -> openFolderBrowser(profile))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        if (ImageFsInstaller.isInstalling()) {
            Toast.makeText(this, "Menyelesaikan ekstrak sistem (" + ImageFsInstaller.getProgress() + "%)...", Toast.LENGTH_SHORT).show();
            ImageFsInstaller.runWhenReady(this, () -> startGameDirect(profile));
            return;
        }
        startGameDirect(profile);
    }

    private void startGameDirect(final NarutoGameProfile profile) {
        // RAM Guard: free 3D stage & menu audio before launching Wine + DXVK
        launchingGame = true;
        if (ambientBGM != null) ambientBGM.stop();
        if (stage3DView != null) stage3DView.onPause();
        if (stageView != null) stageView.setActive(false);

        NarutoRuntimeHelper.ensureRuntimeContainer(this, container -> runOnUiThread(() -> {
            if (container == null) {
                launchingGame = false;
                if (stageView != null) stageView.setActive(true);
                if (stage3DView != null) stage3DView.onResume();
                if (ambientBGM != null) ambientBGM.start();
                ImageFsInstaller.installIfNeeded(MainActivity.this);
                Toast.makeText(MainActivity.this, "Sistem sedang disiapkan, coba tap PLAY beberapa detik lagi.", Toast.LENGTH_LONG).show();
                return;
            }
            NarutoRuntimeHelper.launchGame(MainActivity.this, container, profile);
        }));
    }

    private void openFolderBrowser(final NarutoGameProfile profile) {
        File startDir = new File("/storage/emulated/0");
        if (!startDir.exists() || !startDir.canRead()) {
            startDir = Environment.getExternalStorageDirectory();
        }
        if (profile.folderPath != null && !profile.folderPath.isEmpty()) {
            File current = new File(profile.folderPath);
            if (current.isDirectory() && current.canRead()) {
                startDir = current;
            }
        }
        showDirectoryDialog(profile, startDir);
    }

    private void showDirectoryDialog(final NarutoGameProfile profile, final File dir) {
        File[] rawFiles = dir.listFiles();
        List<File> subDirs = new ArrayList<>();
        List<File> exeFiles = new ArrayList<>();
        if (rawFiles != null) {
            for (File f : rawFiles) {
                if (f.isDirectory() && !f.getName().startsWith(".")) {
                    subDirs.add(f);
                } else if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".exe")) {
                    exeFiles.add(f);
                }
            }
        }
        Collections.sort(subDirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        Collections.sort(exeFiles, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        final List<String> labels = new ArrayList<>();
        final List<File> targets = new ArrayList<>();
        final List<Boolean> isExeFlags = new ArrayList<>();

        File parent = dir.getParentFile();
        if (parent != null && parent.canRead()) {
            labels.add("⬆ .. (Kembali ke atas)");
            targets.add(parent);
            isExeFlags.add(false);
        }
        for (File d : subDirs) {
            labels.add("📁 " + d.getName());
            targets.add(d);
            isExeFlags.add(false);
        }
        for (File exe : exeFiles) {
            labels.add("🎮 " + exe.getName());
            targets.add(exe);
            isExeFlags.add(true);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(dir.getAbsolutePath())
                .setItems(labels.toArray(new String[0]), (d, idx) -> {
                    File chosen = targets.get(idx);
                    if (isExeFlags.get(idx)) {
                        saveSelectedExe(profile, dir, chosen);
                    } else {
                        showDirectoryDialog(profile, chosen);
                    }
                })
                .setPositiveButton("Pilih Folder Ini", (d, w) -> detectAndSelectExeInFolder(profile, dir))
                .setNegativeButton("Batal", null);
        if (labels.isEmpty()) {
            builder.setMessage("Folder kosong / belum ada izin akses storage.");
        }
        builder.show();
    }

    private void detectAndSelectExeInFolder(final NarutoGameProfile profile, final File dir) {
        List<File> exes = NarutoConfigHelper.findGameExecutables(dir.getAbsolutePath());
        if (exes.isEmpty()) {
            Toast.makeText(this, "Tidak ditemukan file .exe di folder ini. Masuk ke dalam folder gamenya dulu.", Toast.LENGTH_LONG).show();
            showDirectoryDialog(profile, dir);
            return;
        }
        if (profile.exeHint != null && !profile.exeHint.isEmpty()) {
            for (File exe : exes) {
                if (exe.getName().equalsIgnoreCase(profile.exeHint)) {
                    saveSelectedExe(profile, dir, exe);
                    return;
                }
            }
        }
        if (exes.size() == 1) {
            saveSelectedExe(profile, dir, exes.get(0));
            return;
        }
        String[] exeNames = new String[exes.size()];
        for (int i = 0; i < exes.size(); i++) exeNames[i] = exes.get(i).getName();
        new AlertDialog.Builder(this)
                .setTitle("Pilih File .EXE Utama")
                .setItems(exeNames, (d, i) -> saveSelectedExe(profile, dir, exes.get(i)))
                .show();
    }

    private void saveSelectedExe(NarutoGameProfile profile, File folder, File exeFile) {
        profile.folderPath = folder.getAbsolutePath();
        profile.exePath = exeFile.getAbsolutePath();
        NarutoGameProfile.updateProfile(this, profile);
        coverCache.clear();
        renderCurrentScreen();
        File ini = NarutoConfigHelper.findConfigIni(profile.folderPath);
        String msg = "Dipilih: " + exeFile.getName()
                + (ini != null && ini.exists() ? " (config.ini terdeteksi)" : " (config.ini akan dibuat saat simpan Graphics)");
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        lastAutoCpkFolderChecked = "";
        maybeStartCpkModelExtraction(profile.folderPath, false);
    }

    private void showGameLanguageDialog(final NarutoGameProfile profile) {
        final String[] langs = {"english", "japanese", "spanish", "french", "german", "italian", "portuguese"};
        new AlertDialog.Builder(this)
                .setTitle("Game Text Language")
                .setItems(langs, (d, i) -> {
                    profile.gameLanguage = langs[i];
                    NarutoGameProfile.updateProfile(this, profile);
                    String iniEdited = NarutoConfigHelper.setGameLanguage(profile.folderPath, langs[i]);
                    if (iniEdited != null) {
                        Toast.makeText(this, "Bahasa teks diubah di " + iniEdited, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Disimpan. (File steam_emu.ini / codex.ini tidak ditemukan di folder game)", Toast.LENGTH_SHORT).show();
                    }
                    renderCurrentScreen();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void removeCustomProfile(NarutoGameProfile profile) {
        List<NarutoGameProfile> all = NarutoGameProfile.loadProfiles(this);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(profile.id)) {
                all.remove(i);
                break;
            }
        }
        NarutoGameProfile.saveProfiles(this, all);
        activeProfile = null;
        currentSubPage = SUB_MAIN;
        renderCurrentScreen();
        Toast.makeText(this, "Game dihapus dari daftar.", Toast.LENGTH_SHORT).show();
    }

    private void showAddCustomGameDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(10));

        final EditText etTitle = new EditText(this);
        etTitle.setHint("Nama Game / Mod (contoh: Storm 4 Evolution)");
        etTitle.setTextColor(Color.WHITE);
        etTitle.setHintTextColor(Color.parseColor("#7D8596"));
        layout.addView(etTitle);

        final EditText etSub = new EditText(this);
        etSub.setHint("Keterangan singkat (contoh: Mod · PC)");
        etSub.setTextColor(Color.WHITE);
        etSub.setHintTextColor(Color.parseColor("#7D8596"));
        layout.addView(etSub);

        new AlertDialog.Builder(this)
                .setTitle("Tambah Game / Mod Naruto")
                .setView(layout)
                .setPositiveButton("Tambah", (d, w) -> {
                    String title = etTitle.getText().toString().trim();
                    if (title.isEmpty()) {
                        Toast.makeText(this, "Nama game tidak boleh kosong.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String sub = etSub.getText().toString().trim();
                    if (sub.isEmpty()) sub = "Custom Mod · PC";
                    NarutoGameProfile custom = new NarutoGameProfile(
                            "custom_" + System.currentTimeMillis(),
                            title.toUpperCase(Locale.ROOT),
                            sub,
                            "#FF7A1A",
                            ""
                    );
                    custom.fsrEnabled = false;
                    List<NarutoGameProfile> all = NarutoGameProfile.loadProfiles(this);
                    all.add(custom);
                    NarutoGameProfile.saveProfiles(this, all);
                    activeProfile = custom;
                    currentSubPage = SUB_MAIN;
                    renderCurrentScreen();
                    openFolderBrowser(custom);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showLicensesDialog() {
        String version = "1.3";
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            version = pInfo.versionName;
        } catch (PackageManager.NameNotFoundException ignored) {}

        String html = "<b>Naruto Storm Launcher</b> (v" + version + ")<br/>"
                + "Berbasis open-source <b>Winlator</b> (MIT License, Copyright 2023 BrunoSX) &amp; <b>Winlator Mali</b> (Fcharan).<br/><br/>"
                + "<b>Komponen Open-Source:</b><br/>"
                + "• Wine (<a href=\"https://www.winehq.org\">winehq.org</a>)<br/>"
                + "• Box64 (<a href=\"https://github.com/ptitSeb/box64\">github.com/ptitSeb/box64</a>)<br/>"
                + "• FEX-Emu (<a href=\"https://github.com/FEX-Emu/FEX\">github.com/FEX-Emu/FEX</a>)<br/>"
                + "• DXVK (<a href=\"https://github.com/doitsujin/dxvk\">github.com/doitsujin/dxvk</a>)<br/>"
                + "• Mesa Wrapper (<a href=\"https://github.com/xMeM/mesa/tree/wrapper\">github.com/xMeM/mesa</a>)<br/>"
                + "• libadrenotools (<a href=\"https://github.com/bylaws/libadrenotools\">github.com/bylaws/libadrenotools</a>)";

        TextView tv = new TextView(this);
        tv.setText(Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setPadding(dp(20), dp(14), dp(20), dp(14));

        new AlertDialog.Builder(this)
                .setTitle("Licenses (MIT)")
                .setView(tv)
                .setPositiveButton("Tutup", null)
                .show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showAllFilesAccessDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Izin Akses File Diperlukan")
                .setMessage("Agar launcher dapat membaca folder game Naruto dan config.ini di penyimpanan internal, aktifkan izin All Files Access.")
                .setPositiveButton("Buka Pengaturan", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                })
                .setNegativeButton("Nanti", null)
                .show();
    }

    private boolean requestAppPermissions() {
        boolean hasWrite = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        boolean hasRead = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        boolean hasManage = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();
        if (hasWrite && hasRead && hasManage) {
            return false;
        }
        if (!hasWrite || !hasRead) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE},
                    PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);
        }
        return true;
    }

    @Override
    public void onBackPressed() {
        if (activeProfile != null && !SUB_MAIN.equals(currentSubPage)) {
            soundFX.playBack();
            currentSubPage = SUB_MAIN;
            renderCurrentScreen();
            return;
        }
        if (activeProfile != null) {
            soundFX.playBack();
            activeProfile = null;
            currentSubPage = SUB_MAIN;
            renderCurrentScreen();
            return;
        }
        super.onBackPressed();
    }

    public ContainerManager getContainerManager() {
        return containerManager;
    }

    private void maybeStartCpkModelExtraction(final String folderPath, final boolean force) {
        if (folderPath == null || folderPath.isEmpty()) return;
        if (ImageFsInstaller.isInstalling() || launchingGame || NarutoCpkModelExtractor.isRunning()) {
            if (force) {
                Toast.makeText(this, "Proses sistem/ekstrak CPK lain masih berjalan, coba sebentar lagi.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (!force) {
            if (folderPath.equals(lastAutoCpkFolderChecked)) return;
            if (!NarutoCpkModelExtractor.needsExtraction(this, folderPath)) {
                lastAutoCpkFolderChecked = folderPath;
                return;
            }
            lastAutoCpkFolderChecked = folderPath;
        } else {
            lastAutoCpkFolderChecked = folderPath;
            Toast.makeText(this, "Membaca 8 karakter ikonik dari CPK game...", Toast.LENGTH_SHORT).show();
        }

        new Thread(() -> NarutoCpkModelExtractor.extractIconicModelsFromGameFolder(
                MainActivity.this,
                folderPath,
                force,
                new NarutoCpkModelExtractor.ProgressCallback() {
                    @Override
                    public void onSlotUpdated(String slotKey, String sourceName) {
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (stage3DView != null) {
                                stage3DView.reloadSlot(slotKey);
                            }
                        });
                    }

                    @Override
                    public void onFinished(int extractedCount, String summary) {
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (extractedCount > 0) {
                                if (stage3DView != null) stage3DView.reloadModel();
                                Toast.makeText(
                                        MainActivity.this,
                                        "3D Menu: " + extractedCount + " karakter diambil dari CPK game!",
                                        Toast.LENGTH_SHORT
                                ).show();
                            } else if (force) {
                                Toast.makeText(
                                        MainActivity.this,
                                        "CPK selesai dipindai (cek Log Ekstrak CPK).",
                                        Toast.LENGTH_LONG
                                ).show();
                            }
                        });
                    }
                }
        ), "NarutoCpkExtractor").start();
    }

    private void showModel3DPickerMenu() {
        final String[] labels = {
                "01 Play · Naruto (" + NinjaStage3DView.getSlotLabel(this, "main") + ")",
                "02 Graphics · Sasuke (" + NinjaStage3DView.getSlotLabel(this, SUB_GRAPHICS) + ")",
                "03 Performance · Minato (" + NinjaStage3DView.getSlotLabel(this, SUB_PERFORMANCE) + ")",
                "04 Display · Itachi (" + NinjaStage3DView.getSlotLabel(this, SUB_DISPLAY) + ")",
                "05 Controls · Kakashi (" + NinjaStage3DView.getSlotLabel(this, SUB_CONTROLS) + ")",
                "06 100% Save · Jiraiya (" + NinjaStage3DView.getSlotLabel(this, SUB_SAVE) + ")",
                "07 Driver · Pain (" + NinjaStage3DView.getSlotLabel(this, "engine") + ")",
                "08 System · Madara (" + NinjaStage3DView.getSlotLabel(this, SUB_SYSTEM) + ")",
                "Ekstrak Ulang 8 Karakter dari CPK Game",
                "Lihat Log Ekstrak CPK",
                "Reset Semua ke Default Shinobi 3D"
        };
        final String[] keys = {
                "main", SUB_GRAPHICS, SUB_PERFORMANCE, SUB_DISPLAY, SUB_CONTROLS, SUB_SAVE, "engine", SUB_SYSTEM
        };

        new AlertDialog.Builder(this)
                .setTitle("Pilih Slot Model 3D (.glb)")
                .setItems(labels, (d, idx) -> {
                    if (idx == labels.length - 1) {
                        File modelsDir = new File(getFilesDir(), "models");
                        if (modelsDir.exists()) {
                            File[] files = modelsDir.listFiles();
                            if (files != null) {
                                for (File f : files) {
                                    if (f.isFile()) f.delete();
                                }
                            }
                        }
                        NarutoCpkModelExtractor.clearCpkCache(this);
                        if (activeProfile != null && activeProfile.isConfigured()) {
                            lastAutoCpkFolderChecked = activeProfile.folderPath;
                        }
                        SharedPreferences.Editor ed = PreferenceManager.getDefaultSharedPreferences(this).edit();
                        for (String k : keys) ed.remove(NinjaStage3DView.PREF_MODEL_PREFIX + k);
                        ed.apply();
                        if (stage3DView != null) stage3DView.reloadModel();
                        Toast.makeText(this, "Semua slot dikembalikan ke Shinobi 3D bawaan.", Toast.LENGTH_SHORT).show();
                        renderCurrentScreen();
                    } else if (idx == labels.length - 2) {
                        new AlertDialog.Builder(this)
                                .setTitle("Log Ekstrak CPK 3D")
                                .setMessage(NarutoCpkModelExtractor.getLastExtractionLog(this))
                                .setPositiveButton("Tutup", null)
                                .show();
                    } else if (idx == labels.length - 3) {
                        String targetFolder = (activeProfile != null && activeProfile.isConfigured()) ? activeProfile.folderPath : "";
                        if (targetFolder.isEmpty() && profiles != null) {
                            for (NarutoGameProfile p : profiles) {
                                if (p.isConfigured()) {
                                    targetFolder = p.folderPath;
                                    break;
                                }
                            }
                        }
                        if (targetFolder.isEmpty()) {
                            Toast.makeText(this, "Pilih folder game dulu di 08 SYSTEM.", Toast.LENGTH_SHORT).show();
                        } else {
                            maybeStartCpkModelExtraction(targetFolder, true);
                        }
                    } else {
                        pendingGlbSlot = keys[idx];
                        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        pick.addCategory(Intent.CATEGORY_OPENABLE);
                        pick.setType("*/*");
                        startActivityForResult(pick, PICK_GLB_REQUEST_CODE);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private String resolveDisplayName(Uri uri) {
        if (uri == null) return "";
        String name = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) {}
        if (name == null || name.isEmpty()) {
            name = uri.getLastPathSegment();
            if (name != null && name.contains("/")) {
                name = name.substring(name.lastIndexOf('/') + 1);
            }
        }
        return name != null ? name : "";
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (requestCode == OPEN_IMAGE_REQUEST_CODE) {
            Bitmap bitmap = ImageUtils.getBitmapFromUri(this, uri, 1280);
            if (bitmap == null) return;
            File userWallpaperFile = WineThemeManager.getUserWallpaperFile(this);
            ImageUtils.save(bitmap, userWallpaperFile, Bitmap.CompressFormat.PNG, 100);
        } else if (requestCode == PICK_GLB_REQUEST_CODE) {
            importGlbFromUri(uri, pendingGlbSlot);
        } else if (requestCode == PICK_SAVE_REQUEST_CODE && activeProfile != null) {
            String displayName = resolveDisplayName(uri);
            boolean ok = NarutoSaveHelper.importSaveFromUri(this, activeProfile, uri, displayName);
            if (ok) {
                soundFX.playConfirm();
                Toast.makeText(this, "Save di-import: " + displayName + "! Aktifkan saklar 100% Save.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Gagal membaca file save (.zip / .S).", Toast.LENGTH_LONG).show();
            }
            renderCurrentScreen();
        } else if (requestCode == PICK_COVER_REQUEST_CODE) {
            NarutoGameProfile target = pendingCoverProfile != null ? pendingCoverProfile : activeProfile;
            pendingCoverProfile = null;
            if (target == null) return;
            Bitmap bitmap = ImageUtils.getBitmapFromUri(this, uri, 512);
            if (bitmap != null) {
                File coversDir = new File(getFilesDir(), "covers");
                if (!coversDir.exists()) coversDir.mkdirs();
                File outCover = new File(coversDir, safeFileId(target.id) + ".png");
                ImageUtils.save(bitmap, outCover, Bitmap.CompressFormat.PNG, 95);
                coverCache.clear();
                soundFX.playConfirm();
                Toast.makeText(this, "Cover " + target.title + " diperbarui!", Toast.LENGTH_SHORT).show();
                renderCurrentScreen();
            }
        }
    }

    private void importGlbFromUri(Uri uri, String slotKey) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return;
            byte[] header = new byte[4];
            int hRead = is.read(header);
            boolean validGlb = hRead == 4 && header[0] == 'g' && header[1] == 'l' && header[2] == 'T' && header[3] == 'F';
            if (!validGlb) {
                Toast.makeText(this, "File harus format .glb (glTF binary).", Toast.LENGTH_LONG).show();
                return;
            }
            File modelsDir = new File(getFilesDir(), "models");
            if (!modelsDir.exists()) modelsDir.mkdirs();
            File outFile = new File(modelsDir, slotKey + ".glb");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(header, 0, 4);
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
            }
            String displayName = resolveDisplayName(uri);
            if (displayName.isEmpty()) displayName = slotKey + ".glb";
            PreferenceManager.getDefaultSharedPreferences(this)
                    .edit().putString(NinjaStage3DView.PREF_MODEL_PREFIX + slotKey, displayName).apply();
            if (stage3DView != null) stage3DView.reloadModel();
            Toast.makeText(this, "Model 3D dipasang ke slot " + slotKey.toUpperCase(Locale.ROOT) + "!", Toast.LENGTH_SHORT).show();
            renderCurrentScreen();
        } catch (Exception e) {
            Toast.makeText(this, "Gagal membaca .glb: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
