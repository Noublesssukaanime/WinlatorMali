package com.winlator.cmod.naruto;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.StringUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.inputcontrols.UnifiedInputState;
import com.winlator.cmod.renderer.GLRenderer;
import com.winlator.cmod.renderer.effects.FSREffect;
import com.winlator.cmod.widget.WinlatorHUD;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xenvironment.ImageFs;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Locale;

public class NarutoRuntimeHelper {
    public static final String PREF_FSR_ENABLED = "naruto_fsr_enabled";
    public static final String PREF_FSR_SHARPNESS = "naruto_fsr_sharpness";
    public static final String PREF_FPS_LIMIT = "naruto_fps_limit";
    private static final String PREF_STORAGE_TRIM_VER = "naruto_storage_trim_ver";
    private static final int CURRENT_STORAGE_TRIM_VER = 2;

    private static final String PREF_ENG_DRIVER = "naruto_eng_driver";
    private static final String PREF_ENG_VULKAN = "naruto_eng_vulkan";
    private static final String PREF_ENG_DISABLE_PRESENT_WAIT = "naruto_eng_disable_present_wait";
    private static final String PREF_ENG_ASTC = "naruto_eng_astc";
    private static final String PREF_ENG_BCN_MODE = "naruto_eng_bcn_mode";
    private static final String PREF_ENG_BCN_CACHE = "naruto_eng_bcn_cache";
    private static final String PREF_ENG_DXWRAPPER = "naruto_eng_dxwrapper";
    private static final String PREF_ENG_DXVK_VER = "naruto_eng_dxvk_ver";
    private static final String PREF_ENG_EMULATOR = "naruto_eng_emulator";
    private static final String PREF_ENG_PRESET = "naruto_eng_preset";
    private static final String PREF_ENG_AUDIO = "naruto_eng_audio";
    private static final String PREF_ENG_CPU_CORES = "naruto_eng_cpu_cores";

    public static class EngineSettings {
        public String graphicsDriver = "wrapper-leegao";
        public String vulkanVersion = "1.1";
        public boolean disablePresentWait = true;
        public boolean astcTranscode = true;
        public String bcnEmulation = "auto";
        public boolean bcnEmulationCache = true;
        public String dxwrapper = Container.DEFAULT_DXWRAPPER;
        public String dxvkVersion = "1.10.3-async";
        public String emulator = "box64";
        public String emulatorPreset = Box64Preset.PERFORMANCE;
        public String audioDriver = "pulseaudio";
        public String cpuCoresMode = "8"; // "8" = all 8 cores, "4" = upper 4 cores

        public String buildGraphicsDriverConfig() {
            return "vulkanVersion=" + vulkanVersion
                    + ";version=System"
                    + ";blacklistedExtensions="
                    + ";maxDeviceMemory=0"
                    + ";presentMode=mailbox"
                    + ";syncFrame=0"
                    + ";disablePresentWait=" + (disablePresentWait ? "1" : "0")
                    + ";astcTranscode=" + (astcTranscode ? "1" : "0")
                    + ";etc2Transcode=0"
                    + ";resourceType=auto"
                    + ";bcnEmulation=" + bcnEmulation
                    + ";bcnEmulationType=compute"
                    + ";bcnEmulationCache=" + (bcnEmulationCache ? "1" : "0")
                    + ";gpuName=Device";
        }

        public String buildDxWrapperConfig() {
            return "version=" + dxvkVersion
                    + ",framerate=0,async=1,asyncCache=1"
                    + ",vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=None"
                    + ",csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048"
                    + ",strict_shader_math=0,OffscreenRenderingMode=fbo,renderer=gl,dxvkConfig=1";
        }
    }

    public static EngineSettings loadEngineSettings(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        EngineSettings s = new EngineSettings();
        s.graphicsDriver = prefs.getString(PREF_ENG_DRIVER, "wrapper-leegao");
        s.vulkanVersion = prefs.getString(PREF_ENG_VULKAN, "1.1");
        s.disablePresentWait = prefs.getBoolean(PREF_ENG_DISABLE_PRESENT_WAIT, true);
        s.astcTranscode = prefs.getBoolean(PREF_ENG_ASTC, true);
        s.bcnEmulation = prefs.getString(PREF_ENG_BCN_MODE, "auto");
        s.bcnEmulationCache = prefs.getBoolean(PREF_ENG_BCN_CACHE, true);
        s.dxwrapper = prefs.getString(PREF_ENG_DXWRAPPER, Container.DEFAULT_DXWRAPPER);
        s.dxvkVersion = prefs.getString(PREF_ENG_DXVK_VER, "1.10.3-async");
        s.emulator = prefs.getString(PREF_ENG_EMULATOR, "box64");
        s.emulatorPreset = prefs.getString(PREF_ENG_PRESET, Box64Preset.PERFORMANCE);
        s.audioDriver = prefs.getString(PREF_ENG_AUDIO, "pulseaudio");
        s.cpuCoresMode = prefs.getString(PREF_ENG_CPU_CORES, "8");
        return s;
    }

    public static void saveEngineSettings(Context context, EngineSettings s) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(PREF_ENG_DRIVER, s.graphicsDriver)
                .putString(PREF_ENG_VULKAN, s.vulkanVersion)
                .putBoolean(PREF_ENG_DISABLE_PRESENT_WAIT, s.disablePresentWait)
                .putBoolean(PREF_ENG_ASTC, s.astcTranscode)
                .putString(PREF_ENG_BCN_MODE, s.bcnEmulation)
                .putBoolean(PREF_ENG_BCN_CACHE, s.bcnEmulationCache)
                .putString(PREF_ENG_DXWRAPPER, s.dxwrapper)
                .putString(PREF_ENG_DXVK_VER, s.dxvkVersion)
                .putString(PREF_ENG_EMULATOR, s.emulator)
                .putString(PREF_ENG_PRESET, s.emulatorPreset)
                .putString(PREF_ENG_AUDIO, s.audioDriver)
                .putString(PREF_ENG_CPU_CORES, s.cpuCoresMode)
                .apply();
    }

    public static void applyEngineSettingsToContainer(Context context, Container container) {
        EngineSettings s = loadEngineSettings(context);
        container.setGraphicsDriver(s.graphicsDriver);
        container.setGraphicsDriverConfig(s.buildGraphicsDriverConfig());
        container.setDXWrapper(s.dxwrapper);
        container.setDXWrapperConfig(s.buildDxWrapperConfig());
        container.setAudioDriver(s.audioDriver);
        container.setEmulator(s.emulator);
        container.setBox64Version("0.4.3");
        container.setBox64Preset(s.emulatorPreset);
        container.setFEXCoreVersion(DefaultVersion.FEXCORE);
        container.setFEXCorePreset(mapFexPreset(s.emulatorPreset));
        container.setStartupSelection(Container.STARTUP_SELECTION_AGGRESSIVE);

        if ("8".equals(s.cpuCoresMode)) {
            String allCores = Container.getFallbackCPUList();
            container.setCPUList(allCores);
            container.setCPUListWoW64(allCores);
        } else {
            container.setCPUList(Container.getFallbackCPUList());
            container.setCPUListWoW64(Container.getFallbackCPUListWoW64());
        }
    }

    private static String mapFexPreset(String preset) {
        if (Box64Preset.STABILITY.equals(preset)) return FEXCorePreset.STABILITY;
        if (Box64Preset.COMPATIBILITY.equals(preset)) return FEXCorePreset.COMPATIBILITY;
        if (Box64Preset.INTERMEDIATE.equals(preset)) return FEXCorePreset.INTERMEDIATE;
        return FEXCorePreset.PERFORMANCE;
    }

    public static void ensureRuntimeContainer(Context context, Callback<Container> callback) {
        ImageFs imageFs = ImageFs.find(context);
        if (!imageFs.isValid()) {
            callback.call(null);
            return;
        }

        ContainerManager manager = new ContainerManager(context);
        ArrayList<Container> containers = manager.getContainers();
        if (containers != null && !containers.isEmpty()) {
            Container existing = containers.get(0);
            applyEngineSettingsToContainer(context, existing);
            existing.saveData();
            callback.call(existing);
            return;
        }

        EngineSettings s = loadEngineSettings(context);
        try {
            JSONObject data = new JSONObject();
            data.put("name", "NarutoRuntime");
            data.put("screenSize", "448x252");
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("cpuList", Container.getFallbackCPUList());
            data.put("cpuListWoW64", "8".equals(s.cpuCoresMode) ? Container.getFallbackCPUList() : Container.getFallbackCPUListWoW64());
            data.put("graphicsDriver", s.graphicsDriver);
            data.put("graphicsDriverConfig", s.buildGraphicsDriverConfig());
            data.put("dxwrapper", s.dxwrapper);
            data.put("dxwrapperConfig", s.buildDxWrapperConfig());
            data.put("audioDriver", s.audioDriver);
            data.put("emulator", s.emulator);
            data.put("wincomponents", "direct3d=1,directsound=1,directmusic=0,directshow=1,directplay=0,xaudio=1,vcrun2010=1,directinput=1");
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("showFPS", true);
            data.put("fullscreenStretched", true);
            data.put("emulationMode", UnifiedInputState.EmulationMode.GAME_CONTROLLER.name());
            data.put("startupSelection", Container.STARTUP_SELECTION_AGGRESSIVE);
            data.put("box64Version", "0.4.3");
            data.put("box64Preset", s.emulatorPreset);
            data.put("fexcoreVersion", DefaultVersion.FEXCORE);
            data.put("fexcorePreset", mapFexPreset(s.emulatorPreset));
            data.put("desktopTheme", WineThemeManager.DEFAULT_DESKTOP_THEME);
            data.put("wineVersion", WineInfo.MAIN_WINE_VERSION.identifier());
            data.put("midiSoundFont", "");
            data.put("lc_all", "");
            data.put("primaryController", 1);
            data.put("controllerMapping", new String(new char[Container.XrControllerMapping.values().length]));

            ContentsManager contentsManager = new ContentsManager(context);
            contentsManager.syncContents();
            manager.createContainerAsync(data, contentsManager, callback);
        } catch (JSONException e) {
            callback.call(null);
        }
    }

    public static void launchGame(Activity activity, Container container, NarutoGameProfile profile) {
        clearLaunchError(activity);
        NarutoConfigHelper.StormGraphicsConfig gfx = NarutoConfigHelper.loadGraphics(profile.folderPath, 720);
        boolean isWide = profile.aspectMode == null || profile.aspectMode.isEmpty() || "WIDE".equalsIgnoreCase(profile.aspectMode);
        gfx.setReferenceDimensions(isWide, 1280, 720);
        gfx.applyResolutionScale(gfx.resolutionScale);
        gfx.windowed = 0;
        gfx.fps = profile.fpsLimit;
        if (gfx.effectsLevel == 0) {
            gfx.glare = 0;
            gfx.ssaa = 0;
            gfx.msaa = 0;
        }
        NarutoConfigHelper.saveGraphics(profile.folderPath, gfx);

        // Sync 100% Save directly into the newly ready container drive_c + local game dirs
        NarutoSaveHelper.syncIfActive(activity, profile, container.getRootDir());

        // Apply safe .exe binary patches (PE_PRE_DRAW.SHADOW / g_shadowMatrix / PARTICLE_DRAW_THREAD) with .bak backup
        NarutoExePatcher.syncFolderExecutables(profile.exePath, profile.folderPath, gfx.shadowQuality == 0, gfx.particlesMode == 1);

        // Ensure Virtual Gamepad is forced ready & empty Winlator templates are cleaned out
        ensureDefaultGamepadSelected(activity, new InputControlsManager(activity));

        applyEngineSettingsToContainer(activity, container);
        String screenSize = gfx.width + "x" + gfx.height;
        container.setScreenSize(screenSize);
        container.setShowFPS(profile.fpsOverlay);
        container.setFullscreenStretched(isWide);
        container.setInputType(WinHandler.DEFAULT_INPUT_TYPE);
        container.setEmulationMode(UnifiedInputState.EmulationMode.GAME_CONTROLLER);
        container.setExclusiveXInput(true);

        writeMaliDxvkConf(container, gfx);

        EnvVars envVars = new EnvVars(Container.DEFAULT_ENV_VARS);
        envVars.put("DXVK_FRAME_RATE", profile.fpsLimit);
        envVars.put("DXVK_HUD", "0");
        envVars.put("DXVK_STATE_CACHE", "1");
        envVars.put("DXVK_CONFIG_FILE", "C:\\dxvk.conf");
        envVars.put("MESA_SHADER_CACHE_MAX_SIZE", "128MB");
        container.setEnvVars(envVars.toString());

        String dosExePath = toWindowsPath(container, profile.folderPath, profile.exePath);
        container.saveData();

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        prefs.edit()
                .putBoolean(PREF_FSR_ENABLED, profile.fsrEnabled)
                .putFloat(PREF_FSR_SHARPNESS, profile.fsrSharpness)
                .putInt(PREF_FPS_LIMIT, profile.fpsLimit)
                .putBoolean("show_touchscreen_controls_enabled", true)
                .apply();

        String launchPath = new File(profile.exePath).getAbsolutePath();
        File desktopDir = container.getDesktopDir();
        if (!desktopDir.exists()) desktopDir.mkdirs();
        File desktopFile = new File(desktopDir, "naruto_active.desktop");
        try (PrintWriter writer = new PrintWriter(new FileWriter(desktopFile))) {
            String escapedExecPath = StringUtils.escapeFileDOSPath(dosExePath);
            String winePrefix = "/home/" + ImageFs.USER + "/.wine";
            writer.println("[Desktop Entry]");
            writer.println("Name=" + profile.title);
            writer.println("Exec=env WINEPREFIX=\"" + winePrefix + "\" wine " + escapedExecPath);
            writer.println("Type=Application");
            writer.println("container_id:" + container.id);
            launchPath = desktopFile.getAbsolutePath();
        } catch (IOException ignored) {}

        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        intent.putExtra("shortcut_path", launchPath);
        intent.putExtra("shortcut_name", profile.title);
        intent.putExtra("naruto_fullscreen_stretched", isWide);
        intent.putExtra("naruto_mini_fps", true);
        activity.startActivity(intent);
    }

    private static void writeMaliDxvkConf(Container container, NarutoConfigHelper.StormGraphicsConfig gfx) {
        if (container == null) return;
        File driveC = new File(container.getRootDir(), ".wine/drive_c");
        if (!driveC.isDirectory()) return;
        File conf = new File(driveC, "dxvk.conf");
        try (PrintWriter pw = new PrintWriter(new FileWriter(conf, false))) {
            pw.println("dxvk.enableAsync = True");
            pw.println("dxvk.numCompilerThreads = 2");
            pw.println("dxvk.tearFree = False");
            if (gfx.texturesLevel == 0) {
                pw.println("d3d11.samplerAnisotropy = 0");
                pw.println("d3d9.samplerAnisotropy = 0");
            } else if (gfx.texturesLevel == 1) {
                pw.println("d3d11.samplerAnisotropy = 2");
                pw.println("d3d9.samplerAnisotropy = 2");
            }
        } catch (IOException ignored) {}
    }

    public static void saveLaunchError(Context context, String msg) {
        if (context == null || msg == null) return;
        File f = new File(context.getFilesDir(), "last_launch_error.txt");
        try (PrintWriter pw = new PrintWriter(new FileWriter(f))) {
            pw.print(msg);
        } catch (IOException ignored) {}
    }

    public static String consumeLaunchError(Context context) {
        if (context == null) return null;
        File f = new File(context.getFilesDir(), "last_launch_error.txt");
        if (!f.exists()) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
        } catch (IOException ignored) {}
        f.delete();
        String res = sb.toString().trim();
        return res.isEmpty() ? null : res;
    }

    public static void clearLaunchError(Context context) {
        if (context == null) return;
        File f = new File(context.getFilesDir(), "last_launch_error.txt");
        if (f.exists()) f.delete();
    }

    private static String toWindowsPath(Container container, String folderPath, String exePath) {
        String absExe = new File(exePath).getAbsolutePath();
        String bestLetter = null;
        String bestPath = "";
        for (String[] drive : container.drivesIterator()) {
            String drivePath = new File(drive[1]).getAbsolutePath();
            if (absExe.startsWith(drivePath) && drivePath.length() > bestPath.length()) {
                bestPath = drivePath;
                bestLetter = drive[0].toUpperCase(Locale.ENGLISH);
            }
        }
        if (bestLetter != null) {
            String rel = absExe.substring(bestPath.length()).replace('/', '\\');
            if (rel.startsWith("\\")) rel = rel.substring(1);
            return bestLetter + ":\\" + rel;
        }
        String gameDir = new File(folderPath).getAbsolutePath();
        StringBuilder rebuiltDrives = new StringBuilder();
        for (String[] drive : container.drivesIterator()) {
            if (!"G".equalsIgnoreCase(drive[0])) {
                rebuiltDrives.append(drive[0].toUpperCase(Locale.ENGLISH)).append(':').append(drive[1]);
            }
        }
        rebuiltDrives.append("G:").append(gameDir);
        container.setDrives(rebuiltDrives.toString());

        if (absExe.startsWith(gameDir)) {
            String rel = absExe.substring(gameDir.length()).replace('/', '\\');
            if (rel.startsWith("\\")) rel = rel.substring(1);
            if (!rel.isEmpty()) return "G:\\" + rel;
        }
        String fileName = new File(absExe).getName();
        return "G:\\" + fileName;
    }

    public static void applyDisplayEffects(Context context, GLRenderer renderer) {
        if (context == null || renderer == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int fpsLimit = prefs.getInt(PREF_FPS_LIMIT, 30);
        if (fpsLimit > 0) {
            renderer.setFpsLimit(fpsLimit);
        }
        boolean fsrEnabled = prefs.getBoolean(PREF_FSR_ENABLED, false);
        float fsrSharpness = prefs.getFloat(PREF_FSR_SHARPNESS, 1.0f);
        renderer.getEffectComposer().updateFSREffect(
                fsrEnabled,
                FSREffect.MODE_SUPER_RESOLUTION,
                Math.max(1.0f, fsrSharpness)
        );
    }

    public static void configureMiniFpsHud(Context context, WinlatorHUD hud) {
        if (hud == null) return;
        hud.enableByUser();
        hud.toggleElement(0, true);   // FPS ON
        hud.toggleElement(1, false);  // Slot ekstra OFF
        hud.toggleElement(2, false);  // GPU OFF
        hud.toggleElement(3, false);  // CPU OFF
        hud.toggleElement(4, false);  // Battery OFF
        hud.toggleElement(5, false);  // Graph OFF
        hud.toggleElement(6, false);  // Renderer OFF
        hud.toggleElement(7, false);  // RAM OFF
        hud.toggleElement(8, false);  // Batt % OFF
        hud.toggleElement(10, false); // Border OFF
        hud.toggleElement(11, true);  // Compact mode ON (Mini Floating FPS)
        hud.toggleElement(12, false); // Wrapper OFF
        hud.toggleElement(13, false); // Unlocked (floating / draggable)
        hud.toggleElement(14, false); // CPU Temp OFF
        hud.setVertical(false);
        hud.setHudAlpha(0.75f);
        hud.setHudScale(0.85f);
        hud.setPositionPreset(0);     // Top Left menggantikan DXVK HUD yang dihapus
    }

    public static void cleanOldTemplateProfiles(Context context) {
        if (context == null) return;
        File dir = InputControlsManager.getProfilesDir(context);
        File[] files = dir.listFiles();
        if (files == null || files.length <= 1) return;

        boolean hasNonTemplate = false;
        ArrayList<File> templatesToRemove = new ArrayList<>();
        for (File f : files) {
            ControlsProfile p = InputControlsManager.loadProfile(context, f);
            if (p == null) continue;
            String name = p.getName() != null ? p.getName().trim().toLowerCase(Locale.ROOT) : "";
            boolean isEmptyBuiltIn = "rts".equals(name) || name.startsWith("template (12");
            if (isEmptyBuiltIn) {
                templatesToRemove.add(f);
            } else {
                hasNonTemplate = true;
            }
        }
        if (hasNonTemplate) {
            for (File f : templatesToRemove) {
                f.delete();
            }
        }
    }

    public static ControlsProfile ensureDefaultGamepadSelected(Context context, InputControlsManager manager) {
        if (context == null || manager == null) return null;
        manager.loadProfiles(false);
        cleanOldTemplateProfiles(context);
        manager.loadProfiles(false);

        ArrayList<ControlsProfile> all = manager.getProfiles();
        if (all == null || all.isEmpty()) return null;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int idx = prefs.getInt("selected_profile_index", -1);
        ControlsProfile chosen = null;

        if (idx >= 0 && idx < all.size()) {
            ControlsProfile cur = all.get(idx);
            String name = cur.getName() != null ? cur.getName().toLowerCase(Locale.ROOT) : "";
            if (!"rts".equals(name) && !name.startsWith("template (12")) {
                chosen = cur;
            }
        }

        if (chosen == null) {
            chosen = pickDefaultControlsProfile(manager);
            if (chosen != null) {
                int newIdx = all.indexOf(chosen);
                if (newIdx >= 0) {
                    prefs.edit()
                            .putInt("selected_profile_index", newIdx)
                            .putBoolean("show_touchscreen_controls_enabled", true)
                            .apply();
                }
            }
        }
        return chosen;
    }

    public static ControlsProfile pickDefaultControlsProfile(InputControlsManager manager) {
        if (manager == null) return null;
        ArrayList<ControlsProfile> profiles = manager.getProfiles();
        if (profiles == null || profiles.isEmpty()) return null;
        for (ControlsProfile p : profiles) {
            String n = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
            if (n.contains("naruto") || n.contains("gamepad")) {
                return p;
            }
        }
        for (ControlsProfile p : profiles) {
            String n = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
            if (!"rts".equals(n) && !n.startsWith("template (12")) {
                return p;
            }
        }
        return profiles.get(0);
    }

    public static void styleInGameDrawer(Activity activity, NavigationView nav, String gameTitle) {
        if (activity == null || nav == null) return;
        float d = activity.getResources().getDisplayMetrics().density;

        nav.setBackgroundColor(Color.parseColor("#110E17"));
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        ColorStateList textColors = new ColorStateList(states, new int[]{
                Color.parseColor("#FFAE52"),
                Color.parseColor("#F3F4F6")
        });
        ColorStateList iconColors = new ColorStateList(states, new int[]{
                Color.parseColor("#FFAE52"),
                Color.parseColor("#FF7A1A")
        });
        nav.setItemTextColor(textColors);
        nav.setItemIconTintList(iconColors);

        // Replace Winlator bright header with dark Shinobi Storm header
        while (nav.getHeaderCount() > 0) {
            nav.removeHeaderView(nav.getHeaderView(0));
        }

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        header.setPadding(pad, Math.round(28 * d), pad, Math.round(14 * d));
        GradientDrawable hBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#2B1306"), Color.parseColor("#110E17")}
        );
        header.setBackground(hBg);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView seal = NarutoStyle.createKanjiSeal(activity, "忍", Color.parseColor("#C62828"));
        topRow.addView(seal, new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d)));

        TextView tvBrand = new TextView(activity);
        tvBrand.setText("  NARUTO STORM · MENU");
        tvBrand.setTextColor(Color.parseColor("#FF9E44"));
        tvBrand.setTextSize(14);
        tvBrand.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(tvBrand);
        header.addView(topRow);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(gameTitle != null && !gameTitle.isEmpty() ? gameTitle : "IN-GAME SESSION");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setPadding(0, Math.round(8 * d), 0, Math.round(2 * d));
        header.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText("SYSTEM MALI-G57 · VIRTUAL GAMEPAD");
        tvSub.setTextColor(Color.parseColor("#9CA3AF"));
        tvSub.setTextSize(10);
        tvSub.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(tvSub);

        View divider = new View(activity);
        divider.setBackgroundColor(Color.parseColor("#44FF7A1A"));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(1 * d)));
        divLp.topMargin = Math.round(12 * d);
        header.addView(divider, divLp);

        nav.addHeaderView(header);

        // Hide unnecessary legacy Winlator menu clutter & simplify labels
        Menu menu = nav.getMenu();
        int[] removeIds = {
                R.id.main_menu_mouse_settings,
                R.id.main_menu_task_manager,
                R.id.main_menu_graphics_enhancements,
                R.id.main_menu_logs
        };
        for (int id : removeIds) {
            menu.removeItem(id);
        }
        MenuItem mCtrl = menu.findItem(R.id.main_menu_input_controls);
        if (mCtrl != null) mCtrl.setTitle("Virtual Gamepad / Controls");
        MenuItem mKbd = menu.findItem(R.id.main_menu_keyboard);
        if (mKbd != null) mKbd.setTitle("Keyboard");
        MenuItem mDisp = menu.findItem(R.id.main_menu_display_session);
        if (mDisp != null) mDisp.setTitle("Display & Layar");
        MenuItem mHud = menu.findItem(R.id.main_menu_hud);
        if (mHud != null) mHud.setTitle("Mini FPS & HUD");
        MenuItem mExit = menu.findItem(R.id.main_menu_exit);
        if (mExit != null) mExit.setTitle("Keluar ke Launcher");
    }

    public static void autoTrimStorageIfNeeded(Context context, Callback<String> onFreedCallback) {
        if (context == null) return;
        if (com.winlator.cmod.xenvironment.ImageFsInstaller.isInstalling()) return;
        if (!com.winlator.cmod.xenvironment.ImageFs.find(context).isValid()) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int doneVer = prefs.getInt(PREF_STORAGE_TRIM_VER, 0);
        File optDir = new File(context.getFilesDir(), "imagefs/opt");
        boolean hasLegacyProton9 = false;
        if (optDir.isDirectory()) {
            File[] opts = optDir.listFiles();
            if (opts != null) {
                for (File f : opts) {
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (n.contains("proton-9") || n.contains("wine-9")) {
                        hasLegacyProton9 = true;
                        break;
                    }
                }
            }
        }
        if (doneVer >= CURRENT_STORAGE_TRIM_VER && !hasLegacyProton9) return;
        String freed = cleanOldRuntimeStorage(context);
        prefs.edit().putInt(PREF_STORAGE_TRIM_VER, CURRENT_STORAGE_TRIM_VER).apply();
        if (onFreedCallback != null) {
            onFreedCallback.call(freed);
        }
    }

    public static String getAppStorageLabel(Context context) {
        if (context == null) return "0 MB";
        long total = measureDirSize(context.getFilesDir()) + measureDirSize(context.getCacheDir());
        double mb = total / (1024.0 * 1024.0);
        if (mb >= 1024.0) {
            return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        }
        return String.format(Locale.US, "%.0f MB", mb);
    }

    public static String cleanOldRuntimeStorage(Context context) {
        if (context == null) return "0 MB";
        long freedBytes = 0L;
        File filesDir = context.getFilesDir();
        File imageFs = new File(filesDir, "imagefs");

        // 1) Old Proton 9 / Wine 9 remnants left over from v1.0-v1.2 in-place upgrades (~1.6-2.2 GB)
        File optDir = new File(imageFs, "opt");
        if (optDir.isDirectory()) {
            File[] opts = optDir.listFiles();
            if (opts != null) {
                for (File f : opts) {
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (n.contains("proton-9") || n.contains("wine-9")) {
                        freedBytes += deleteRecursiveSize(f);
                    } else if (f.isDirectory()) {
                        // Safe runtime trim: Storm DX11 games do not use Gecko HTML, .NET Mono, or docs
                        freedBytes += deleteRecursiveSize(new File(f, "share/wine/gecko"));
                        freedBytes += deleteRecursiveSize(new File(f, "share/wine/mono"));
                        freedBytes += deleteRecursiveSize(new File(f, "share/man"));
                        freedBytes += deleteRecursiveSize(new File(f, "share/doc"));
                    }
                }
            }
        }

        // 2) Safe Linux rootfs docs/man/gtk-doc trim
        freedBytes += deleteRecursiveSize(new File(imageFs, "usr/share/doc"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "usr/share/man"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "usr/share/gtk-doc"));

        // 3) Unused Adreno-only extracted drivers from earlier versions (Mali-G57 uses wrapper-leegao)
        File adrenoDir = new File(filesDir, "contents/adrenotools");
        if (adrenoDir.isDirectory()) {
            String[] unusedDrivers = {"v819", "turnip25.1.0", "wrapper-v2", "wrapper-gamenative"};
            for (String dName : unusedDrivers) {
                freedBytes += deleteRecursiveSize(new File(adrenoDir, dName));
            }
        }

        // 4) Temp & shader caches (save data under drive_c/users is NEVER touched)
        freedBytes += deleteRecursiveSize(new File(imageFs, "tmp"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "home/xuser/.cache/mesa_shader_cache"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "home/xuser/.wine/drive_c/users/xuser/Temp"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "home/xuser/.wine/drive_c/windows/Temp"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "home/xuser/.wine/drive_c/windows/Installer"));
        freedBytes += deleteRecursiveSize(new File(imageFs, "home/xuser/.wine/drive_c/windows/Logs"));

        // 5) Old unused orphan xuser-* dirs ONLY (NEVER delete active containers that hold .container or xuser target)
        File homeDir = new File(imageFs, "home");
        String activeUserTarget = "";
        try {
            File xuserLink = new File(homeDir, ImageFs.USER);
            if (xuserLink.exists()) {
                activeUserTarget = xuserLink.getCanonicalFile().getName();
            }
        } catch (IOException ignored) {}

        if (homeDir.isDirectory()) {
            File[] users = homeDir.listFiles();
            if (users != null) {
                for (File u : users) {
                    String name = u.getName();
                    if (u.isDirectory() && name.startsWith(ImageFs.USER + "-")) {
                        if (name.equals(activeUserTarget)) continue;
                        File containerCfg = new File(u, ".container");
                        if (containerCfg.exists()) continue;
                        freedBytes += deleteRecursiveSize(u);
                    }
                }
            }
        }

        // 6) App cache dir
        freedBytes += deleteRecursiveSize(context.getCacheDir());
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(PREF_STORAGE_TRIM_VER, CURRENT_STORAGE_TRIM_VER)
                .apply();

        double mb = freedBytes / (1024.0 * 1024.0);
        if (mb >= 1024.0) {
            return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private static long measureDirSize(File file) {
        if (file == null || !file.exists()) return 0L;
        if (!file.isDirectory()) return file.length();
        long total = 0L;
        File[] children = file.listFiles();
        if (children != null) {
            for (File c : children) {
                total += measureDirSize(c);
            }
        }
        return total;
    }

    private static long deleteRecursiveSize(File file) {
        if (file == null || !file.exists()) return 0L;
        long total = 0L;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File c : children) {
                    total += deleteRecursiveSize(c);
                }
            }
        } else {
            total += file.length();
        }
        file.delete();
        return total;
    }
}
