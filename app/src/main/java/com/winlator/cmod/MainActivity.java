package com.winlator.cmod;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.Html;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.core.ImageUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.naruto.NarutoConfigHelper;
import com.winlator.cmod.naruto.NarutoGameProfile;
import com.winlator.cmod.naruto.NarutoRuntimeHelper;
import com.winlator.cmod.xenvironment.ImageFsInstaller;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final byte PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 1;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    public static final byte OPEN_IMAGE_REQUEST_CODE = 5;

    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private ContainerManager containerManager;
    private boolean editInputControls = false;
    private boolean showingControlsEditor = false;
    private int selectedProfileId = 0;

    private List<NarutoGameProfile> profiles = new ArrayList<>();
    private NarutoGameProfile activeProfile = null;
    private LinearLayout rootScreenContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_Dark);

        File winlatorDir = new File(SettingsFragment.DEFAULT_WINLATOR_PATH);
        if (!winlatorDir.exists()) {
            winlatorDir.mkdirs();
        }

        containerManager = new ContainerManager(this);
        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);

        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            openControlsFragment(selectedProfileId);
            return;
        }

        buildLauncherRoot();
        profiles = NarutoGameProfile.loadProfiles(this);
        renderCurrentScreen();

        if (!requestAppPermissions()) {
            ImageFsInstaller.installIfNeeded(this);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            showAllFilesAccessDialog();
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
            }
        }
    }

    private void openControlsFragment(int profileId) {
        showingControlsEditor = true;
        setContentView(R.layout.main_activity);
        DrawerLayout drawerLayout = findViewById(R.id.DrawerLayout);
        if (drawerLayout != null) {
            drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        }
        setSupportActionBar(findViewById(R.id.Toolbar));
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setHomeAsUpIndicator(R.drawable.icon_action_bar_back);
            actionBar.setTitle(R.string.input_controls);
        }
        FragmentManager fm = getSupportFragmentManager();
        fm.beginTransaction()
                .replace(R.id.FLFragmentContainer, new InputControlsFragment(profileId))
                .commit();
    }

    private void buildLauncherRoot() {
        rootScreenContainer = new LinearLayout(this);
        rootScreenContainer.setOrientation(LinearLayout.VERTICAL);
        rootScreenContainer.setBackgroundColor(Color.parseColor("#0D0F14"));
        rootScreenContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(rootScreenContainer);
    }

    private void renderCurrentScreen() {
        if (rootScreenContainer == null) {
            buildLauncherRoot();
        }
        rootScreenContainer.removeAllViews();
        if (activeProfile == null) {
            renderGameSelectorScreen();
        } else {
            renderGameHubScreen(activeProfile);
        }
    }

    private void renderGameSelectorScreen() {
        profiles = NarutoGameProfile.loadProfiles(this);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(22), dp(20), dp(14));
        header.setBackgroundColor(Color.parseColor("#13161E"));

        TextView tvBrand = new TextView(this);
        tvBrand.setText("NARUTO STORM LAUNCHER");
        tvBrand.setTextColor(Color.parseColor("#FF7A1A"));
        tvBrand.setTextSize(20);
        tvBrand.setTypeface(Typeface.DEFAULT_BOLD);
        tvBrand.setLetterSpacing(0.06f);
        header.addView(tvBrand);

        TextView tvSub = new TextView(this);
        tvSub.setText("Pilih Game Naruto · Config Terisolasi Per Game");
        tvSub.setTextColor(Color.parseColor("#9AA3B2"));
        tvSub.setTextSize(12);
        tvSub.setPadding(0, dp(4), 0, 0);
        header.addView(tvSub);

        rootScreenContainer.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#232836"));
        rootScreenContainer.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scroll.setLayoutParams(scrollLp);

        LinearLayout listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(dp(16), dp(16), dp(16), dp(24));

        for (final NarutoGameProfile profile : profiles) {
            listLayout.addView(createGameCard(profile));
        }

        Button btnAdd = makeActionButton("+ TAMBAH GAME / MOD NARUTO", "#1B202C", "#FF7A1A");
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        addLp.topMargin = dp(8);
        btnAdd.setLayoutParams(addLp);
        btnAdd.setOnClickListener(v -> showAddCustomGameDialog());
        listLayout.addView(btnAdd);

        Button btnLic = makeActionButton("LICENSES (MIT) & INFO", "#141720", "#8B95A5");
        LinearLayout.LayoutParams licLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        licLp.topMargin = dp(10);
        btnLic.setLayoutParams(licLp);
        btnLic.setOnClickListener(v -> showLicensesDialog());
        listLayout.addView(btnLic);

        scroll.addView(listLayout);
        rootScreenContainer.addView(scroll);
    }

    private View createGameCard(final NarutoGameProfile profile) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(0, 0, dp(16), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#161A23"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#252B3B"));
        card.setBackground(bg);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(12);
        card.setLayoutParams(cardLp);

        View accentBar = new View(this);
        int accentColor = Color.parseColor("#FF7A1A");
        try {
            accentColor = Color.parseColor(profile.accentHex);
        } catch (Exception ignored) {}
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(accentColor);
        barBg.setCornerRadii(new float[]{dp(10), dp(10), 0, 0, 0, 0, dp(10), dp(10)});
        accentBar.setBackground(barBg);
        card.addView(accentBar, new LinearLayout.LayoutParams(dp(6), dp(74)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(14), dp(12), dp(8), dp(12));
        info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(profile.title);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(profile.subtitle);
        tvSub.setTextColor(Color.parseColor("#8F98A8"));
        tvSub.setTextSize(12);
        tvSub.setPadding(0, dp(2), 0, dp(4));
        info.addView(tvSub);

        boolean ready = profile.isConfigured() && new File(profile.exePath).exists();
        TextView tvStatus = new TextView(this);
        if (ready) {
            tvStatus.setText("SIAP · " + new File(profile.exePath).getName());
            tvStatus.setTextColor(Color.parseColor("#66BB6A"));
        } else {
            tvStatus.setText("BELUM DIATUR · Ketuk untuk pilih folder game");
            tvStatus.setTextColor(Color.parseColor("#FFA726"));
        }
        tvStatus.setTextSize(11);
        tvStatus.setSingleLine(true);
        tvStatus.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvStatus);

        card.addView(info);

        TextView tvArrow = new TextView(this);
        tvArrow.setText("›");
        tvArrow.setTextColor(Color.parseColor("#6C7486"));
        tvArrow.setTextSize(24);
        card.addView(tvArrow);

        card.setOnClickListener(v -> {
            activeProfile = profile;
            renderCurrentScreen();
        });
        return card;
    }

    private void renderGameHubScreen(final NarutoGameProfile profile) {
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(dp(18), dp(18), dp(18), dp(14));
        topBar.setBackgroundColor(Color.parseColor("#13161E"));

        TextView btnBack = new TextView(this);
        btnBack.setText("‹ KEMBALI KE DAFTAR GAME");
        btnBack.setTextColor(Color.parseColor("#FF7A1A"));
        btnBack.setTextSize(12);
        btnBack.setTypeface(Typeface.DEFAULT_BOLD);
        btnBack.setPadding(0, 0, dp(12), dp(8));
        btnBack.setOnClickListener(v -> {
            activeProfile = null;
            renderCurrentScreen();
        });
        topBar.addView(btnBack);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(profile.title);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(tvTitle);

        TextView tvPath = new TextView(this);
        boolean ready = profile.isConfigured() && new File(profile.exePath).exists();
        tvPath.setText(ready ? profile.exePath : "Folder game belum dipilih (pilih lewat 06 SYSTEM)");
        tvPath.setTextColor(ready ? Color.parseColor("#66BB6A") : Color.parseColor("#FFA726"));
        tvPath.setTextSize(11);
        tvPath.setSingleLine(true);
        tvPath.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        tvPath.setPadding(0, dp(4), 0, 0);
        topBar.addView(tvPath);

        rootScreenContainer.addView(topBar);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#232836"));
        rootScreenContainer.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout menuList = new LinearLayout(this);
        menuList.setOrientation(LinearLayout.VERTICAL);
        menuList.setPadding(dp(18), dp(18), dp(18), dp(24));

        menuList.addView(createHubMenuButton("01", "PLAY", "Jalankan game langsung (DX11 + FEXCore)", true, v -> handlePlayGame(profile)));
        menuList.addView(createHubMenuButton("02", "GRAPHICS", "Preset, Resolusi, Shadow, FXAA, VSync (config.ini game ini)", false, v -> showGraphicsDialog(profile)));
        menuList.addView(createHubMenuButton("03", "PERFORMANCE", "FPS Limit (" + profile.fpsLimit + " FPS) & FPS Overlay (" + (profile.fpsOverlay ? "ON" : "OFF") + ")", false, v -> showPerformanceDialog(profile)));
        menuList.addView(createHubMenuButton("04", "DISPLAY", "Aspect: " + profile.aspectMode + " · Upscale: " + (profile.fsrEnabled ? "FSR" : "NORMAL"), false, v -> showDisplayDialog(profile)));
        menuList.addView(createHubMenuButton("05", "CONTROLS", "Atur tombol sentuh virtual & XInput gamepad", false, v -> showControlsDialog()));
        menuList.addView(createHubMenuButton("06", "SYSTEM", "Pilih folder game, Bahasa, Rekomendasi Smart 8, Lisensi", false, v -> showSystemDialog(profile)));

        scroll.addView(menuList);
        rootScreenContainer.addView(scroll);
    }

    private View createHubMenuButton(String num, String label, String desc, boolean primary, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        GradientDrawable bg = new GradientDrawable();
        if (primary) {
            bg.setColor(Color.parseColor("#FF7A1A"));
        } else {
            bg.setColor(Color.parseColor("#161A23"));
            bg.setStroke(dp(1), Color.parseColor("#252B3B"));
        }
        bg.setCornerRadius(dp(10));
        row.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(11);
        row.setLayoutParams(lp);

        TextView tvNum = new TextView(this);
        tvNum.setText(num);
        tvNum.setTextColor(primary ? Color.parseColor("#1A1008") : Color.parseColor("#FF7A1A"));
        tvNum.setTextSize(17);
        tvNum.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvNum.setPadding(0, 0, dp(16), 0);
        row.addView(tvNum);

        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(primary ? Color.parseColor("#101216") : Color.WHITE);
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textBox.addView(tvLabel);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(desc);
        tvDesc.setTextColor(primary ? Color.parseColor("#2B1A0D") : Color.parseColor("#8F98A8"));
        tvDesc.setTextSize(11);
        tvDesc.setPadding(0, dp(2), 0, 0);
        textBox.addView(tvDesc);

        row.addView(textBox);
        row.setOnClickListener(listener);
        return row;
    }

    private void handlePlayGame(final NarutoGameProfile profile) {
        if (!profile.isConfigured() || !new File(profile.exePath).exists()) {
            new AlertDialog.Builder(this)
                    .setTitle("Folder Game Belum Dipilih")
                    .setMessage("Pilih dulu folder tempat file .exe game ini berada.")
                    .setPositiveButton("Pilih Folder Sekarang", (d, w) -> openFolderBrowser(profile))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }

        preloaderDialog.show("Menyiapkan Naruto Runtime...");
        NarutoRuntimeHelper.ensureRuntimeContainer(this, container -> runOnUiThread(() -> {
            preloaderDialog.close();
            if (container == null) {
                ImageFsInstaller.installIfNeeded(MainActivity.this);
                Toast.makeText(MainActivity.this, "Runtime sistem sedang disiapkan, tunggu sebentar lalu tekan PLAY lagi.", Toast.LENGTH_LONG).show();
                return;
            }
            NarutoRuntimeHelper.launchGame(MainActivity.this, container, profile);
        }));
    }

    private void showGraphicsDialog(final NarutoGameProfile profile) {
        if (!profile.isConfigured()) {
            Toast.makeText(this, "Pilih folder game dulu di 06 SYSTEM.", Toast.LENGTH_SHORT).show();
            openFolderBrowser(profile);
            return;
        }

        final NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath);

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(10));

        TextView tvNote = new TextView(this);
        tvNote.setText("Mengubah config.ini khusus di:\n" + profile.folderPath);
        tvNote.setTextColor(Color.parseColor("#9AA3B2"));
        tvNote.setTextSize(11);
        tvNote.setPadding(0, 0, 0, dp(12));
        layout.addView(tvNote);

        final TextView tvRes = new TextView(this);
        tvRes.setTextColor(Color.WHITE);
        tvRes.setTextSize(13);
        tvRes.setTypeface(Typeface.DEFAULT_BOLD);

        final SeekBar sbRes = new SeekBar(this);
        sbRes.setMax(65); // 35..100
        sbRes.setProgress(Math.max(0, Math.min(65, cfg.resolutionScale - 35)));

        final Button btnShadow = makeActionButton("", "#1E2430", "#FFFFFF");
        final CheckBox cbFxaa = new CheckBox(this);
        cbFxaa.setText("FXAA Anti-Aliasing");
        cbFxaa.setTextColor(Color.WHITE);

        final CheckBox cbBlur = new CheckBox(this);
        cbBlur.setText("Motion Blur");
        cbBlur.setTextColor(Color.WHITE);

        final CheckBox cbVsync = new CheckBox(this);
        cbVsync.setText("VSync");
        cbVsync.setTextColor(Color.WHITE);

        final Runnable refreshFields = () -> {
            tvRes.setText("Resolution Scale: " + cfg.resolutionScale + "% (" + cfg.width + "x" + cfg.height + ")");
            sbRes.setProgress(Math.max(0, Math.min(65, cfg.resolutionScale - 35)));
            String shadowText = cfg.shadowQuality == 0 ? "OFF" : (cfg.shadowQuality == 1 ? "LOW" : "HIGH");
            btnShadow.setText("Shadow Quality: " + shadowText + " (Ketuk untuk ubah)");
            cbFxaa.setChecked(cfg.fxaa == 1);
            cbBlur.setChecked(cfg.motionBlur == 1);
            cbVsync.setChecked(cfg.vsync == 1);
        };

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] presets = {"LIGHT", "MEDIUM", "HIGH", "ULTRA"};
        for (final String pName : presets) {
            Button b = makeActionButton(pName, "#252B3B", "#FF7A1A");
            b.setTextSize(11);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            blp.rightMargin = dp(4);
            b.setLayoutParams(blp);
            b.setOnClickListener(v -> {
                cfg.applyPreset(pName);
                refreshFields.run();
            });
            presetRow.addView(b);
        }
        layout.addView(presetRow);

        LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resLp.topMargin = dp(14);
        tvRes.setLayoutParams(resLp);
        layout.addView(tvRes);

        sbRes.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    cfg.applyResolutionScale(35 + progress);
                    tvRes.setText("Resolution Scale: " + cfg.resolutionScale + "% (" + cfg.width + "x" + cfg.height + ")");
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        layout.addView(sbRes);

        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        shLp.topMargin = dp(10);
        shLp.bottomMargin = dp(8);
        btnShadow.setLayoutParams(shLp);
        btnShadow.setOnClickListener(v -> {
            cfg.shadowQuality = (cfg.shadowQuality + 1) % 3;
            refreshFields.run();
        });
        layout.addView(btnShadow);

        layout.addView(cbFxaa);
        layout.addView(cbBlur);
        layout.addView(cbVsync);
        refreshFields.run();

        scroll.addView(layout);

        new AlertDialog.Builder(this)
                .setTitle("02 GRAPHICS · " + profile.title)
                .setView(scroll)
                .setPositiveButton("Simpan", (d, w) -> {
                    cfg.fxaa = cbFxaa.isChecked() ? 1 : 0;
                    cfg.motionBlur = cbBlur.isChecked() ? 1 : 0;
                    cfg.vsync = cbVsync.isChecked() ? 1 : 0;
                    cfg.windowed = 0;
                    cfg.fps = profile.fpsLimit;
                    boolean ok = NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
                    Toast.makeText(this, ok ? "Graphics game ini tersimpan!" : "Gagal menulis config.ini", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showPerformanceDialog(final NarutoGameProfile profile) {
        final int[] fpsChoices = {20, 24, 30, 40, 50, 60};
        final int[] selectedIdx = {2};
        for (int i = 0; i < fpsChoices.length; i++) {
            if (fpsChoices[i] == profile.fpsLimit) {
                selectedIdx[0] = i;
                break;
            }
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(10));

        final Button btnFps = makeActionButton("FPS Limit: " + fpsChoices[selectedIdx[0]] + " FPS (Ketuk untuk ubah)", "#1E2430", "#FF7A1A");
        btnFps.setOnClickListener(v -> {
            selectedIdx[0] = (selectedIdx[0] + 1) % fpsChoices.length;
            btnFps.setText("FPS Limit: " + fpsChoices[selectedIdx[0]] + " FPS (Ketuk untuk ubah)");
        });
        layout.addView(btnFps);

        final CheckBox cbOverlay = new CheckBox(this);
        cbOverlay.setText("Tampilkan FPS Overlay (DXVK HUD)");
        cbOverlay.setTextColor(Color.WHITE);
        cbOverlay.setChecked(profile.fpsOverlay);
        cbOverlay.setPadding(0, dp(12), 0, 0);
        layout.addView(cbOverlay);

        new AlertDialog.Builder(this)
                .setTitle("03 PERFORMANCE")
                .setView(layout)
                .setPositiveButton("Simpan", (d, w) -> {
                    profile.fpsLimit = fpsChoices[selectedIdx[0]];
                    profile.fpsOverlay = cbOverlay.isChecked();
                    NarutoGameProfile.updateProfile(this, profile);
                    renderCurrentScreen();
                    Toast.makeText(this, "Performance tersimpan!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showDisplayDialog(final NarutoGameProfile profile) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(10));

        final boolean[] isWide = {"WIDE".equalsIgnoreCase(profile.aspectMode)};
        final boolean[] isFsr = {profile.fsrEnabled};
        final float[] sharp = {profile.fsrSharpness};

        final Button btnAspect = makeActionButton("", "#1E2430", "#FFFFFF");
        final Button btnUpscale = makeActionButton("", "#1E2430", "#FF7A1A");
        final TextView tvSharp = new TextView(this);
        tvSharp.setTextColor(Color.WHITE);
        tvSharp.setTextSize(12);

        final SeekBar sbSharp = new SeekBar(this);
        sbSharp.setMax(20);
        sbSharp.setProgress(Math.round(sharp[0] * 10f));

        final Runnable refresh = () -> {
            btnAspect.setText("Aspect Ratio: " + (isWide[0] ? "WIDE (Full Layar)" : "16:9 (Asli)") + " · Ketuk ubah");
            btnUpscale.setText("Upscaling: " + (isFsr[0] ? "FSR (Tajam)" : "NORMAL") + " · Ketuk ubah");
            tvSharp.setText(String.format(Locale.US, "FSR Sharpness: %.1f", sharp[0]));
            sbSharp.setEnabled(isFsr[0]);
        };

        btnAspect.setOnClickListener(v -> {
            isWide[0] = !isWide[0];
            refresh.run();
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        lp2.topMargin = dp(10);
        lp2.bottomMargin = dp(10);
        btnUpscale.setLayoutParams(lp2);
        btnUpscale.setOnClickListener(v -> {
            isFsr[0] = !isFsr[0];
            refresh.run();
        });

        sbSharp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    sharp[0] = progress / 10f;
                    tvSharp.setText(String.format(Locale.US, "FSR Sharpness: %.1f", sharp[0]));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        refresh.run();
        layout.addView(btnAspect);
        layout.addView(btnUpscale);
        layout.addView(tvSharp);
        layout.addView(sbSharp);

        new AlertDialog.Builder(this)
                .setTitle("04 DISPLAY")
                .setView(layout)
                .setPositiveButton("Simpan", (d, w) -> {
                    profile.aspectMode = isWide[0] ? "WIDE" : "16:9";
                    profile.fsrEnabled = isFsr[0];
                    profile.fsrSharpness = sharp[0];
                    NarutoGameProfile.updateProfile(this, profile);
                    renderCurrentScreen();
                    Toast.makeText(this, "Display tersimpan!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showControlsDialog() {
        new AlertDialog.Builder(this)
                .setTitle("05 CONTROLS")
                .setMessage("Mode Input: XInput Controller (Otomatis aktif untuk gamepad Bluetooth/OTG maupun tombol sentuh virtual).\n\nTekan tombol di bawah untuk mengatur posisi/profil tombol virtual di layar.")
                .setPositiveButton("Atur Tombol Virtual", (d, w) -> openControlsFragment(0))
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showSystemDialog(final NarutoGameProfile profile) {
        List<String> options = new ArrayList<>();
        options.add("Pilih Folder Game & EXE");
        options.add("Game Text Language (" + profile.gameLanguage + ")");
        options.add("Voice Language (" + profile.voiceLanguage + ")");
        options.add("Recommended Settings (Infinix Smart 8)");
        if (profile.id.startsWith("custom_")) {
            options.add("Hapus Game Ini dari Daftar");
        }
        options.add("Licenses (MIT)");

        new AlertDialog.Builder(this)
                .setTitle("06 SYSTEM · " + profile.title)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    String item = options.get(which);
                    if (item.startsWith("Pilih Folder")) {
                        openFolderBrowser(profile);
                    } else if (item.startsWith("Game Text")) {
                        showGameLanguageDialog(profile);
                    } else if (item.startsWith("Voice Language")) {
                        showVoiceLanguageDialog(profile);
                    } else if (item.startsWith("Recommended")) {
                        applySmart8Recommended(profile);
                    } else if (item.startsWith("Hapus Game")) {
                        deleteCustomProfile(profile);
                    } else {
                        showLicensesDialog();
                    }
                })
                .show();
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
        renderCurrentScreen();
        File ini = NarutoConfigHelper.findConfigIni(profile.folderPath);
        String msg = "Dipilih: " + exeFile.getName() + (ini != null && ini.exists() ? " (config.ini terdeteksi)" : " (config.ini akan dibuat saat simpan Graphics)");
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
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
                        Toast.makeText(this, "Preferensi bahasa disimpan (atur bahasa juga di menu dalam game jika perlu).", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showVoiceLanguageDialog(final NarutoGameProfile profile) {
        final String[] voices = {"japanese", "english"};
        new AlertDialog.Builder(this)
                .setTitle("Voice Language")
                .setItems(voices, (d, i) -> {
                    profile.voiceLanguage = voices[i];
                    NarutoGameProfile.updateProfile(this, profile);
                    Toast.makeText(this, "Voice diset ke " + voices[i], Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void applySmart8Recommended(NarutoGameProfile profile) {
        profile.applyRecommendedSettings();
        NarutoGameProfile.updateProfile(this, profile);
        if (profile.isConfigured()) {
            NarutoConfigHelper.StormGraphicsConfig cfg = NarutoConfigHelper.loadGraphics(profile.folderPath);
            cfg.applyPreset("LIGHT");
            cfg.windowed = 0;
            cfg.fps = 30;
            NarutoConfigHelper.saveGraphics(profile.folderPath, cfg);
        }
        renderCurrentScreen();
        Toast.makeText(this, "Recommended Settings Smart 8 diterapkan (LIGHT 45%, 30 FPS, FSR ON, WIDE).", Toast.LENGTH_LONG).show();
    }

    private void deleteCustomProfile(NarutoGameProfile profile) {
        List<NarutoGameProfile> all = NarutoGameProfile.loadProfiles(this);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(profile.id)) {
                all.remove(i);
                break;
            }
        }
        NarutoGameProfile.saveProfiles(this, all);
        activeProfile = null;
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
                    List<NarutoGameProfile> all = NarutoGameProfile.loadProfiles(this);
                    all.add(custom);
                    NarutoGameProfile.saveProfiles(this, all);
                    activeProfile = custom;
                    renderCurrentScreen();
                    openFolderBrowser(custom);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showLicensesDialog() {
        String version = "1.0";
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

    private Button makeActionButton(String text, String bgHex, String textHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.parseColor(textHex));
        btn.setAllCaps(false);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#2A3142"));
        btn.setBackground(bg);
        return btn;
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
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                ImageFsInstaller.installIfNeeded(this);
            }
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home && showingControlsEditor) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onBackPressed() {
        if (editInputControls) {
            super.onBackPressed();
            return;
        }
        if (showingControlsEditor) {
            showingControlsEditor = false;
            renderCurrentScreen();
            return;
        }
        if (activeProfile != null) {
            activeProfile = null;
            renderCurrentScreen();
            return;
        }
        super.onBackPressed();
    }

    public ContainerManager getContainerManager() {
        return containerManager;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OPEN_IMAGE_REQUEST_CODE && resultCode == RESULT_OK && data != null) {
            Bitmap bitmap = ImageUtils.getBitmapFromUri(this, data.getData(), 1280);
            if (bitmap == null) return;
            File userWallpaperFile = WineThemeManager.getUserWallpaperFile(this);
            ImageUtils.save(bitmap, userWallpaperFile, Bitmap.CompressFormat.PNG, 100);
        }
    }
            }
