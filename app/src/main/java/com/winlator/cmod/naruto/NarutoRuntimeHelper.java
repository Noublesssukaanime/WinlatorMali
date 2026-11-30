package com.winlator.cmod.naruto;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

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
                    + ",strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl,dxvkConfig=1";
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
        if (!containers.isEmpty()) {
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
            data.put("screenSize", "640x360");
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("cpuList", Container.getFallbackCPUList());
            data.put("cpuListWoW64", Container.getFallbackCPUListWoW64());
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
        NarutoConfigHelper.StormGraphicsConfig gfx = NarutoConfigHelper.loadGraphics(profile.folderPath);
        gfx.windowed = 0;
        gfx.fps = profile.fpsLimit;
        NarutoConfigHelper.saveGraphics(profile.folderPath, gfx);

        applyEngineSettingsToContainer(activity, container);

        String screenSize = gfx.width + "x" + gfx.height;
        container.setScreenSize(screenSize);
        container.setShowFPS(profile.fpsOverlay);
        container.setFullscreenStretched("WIDE".equalsIgnoreCase(profile.aspectMode));
        container.setInputType(WinHandler.DEFAULT_INPUT_TYPE);
        container.setEmulationMode(UnifiedInputState.EmulationMode.GAME_CONTROLLER);
        container.setExclusiveXInput(true);

        EnvVars envVars = new EnvVars(Container.DEFAULT_ENV_VARS);
        envVars.put("DXVK_FRAME_RATE", profile.fpsLimit);
        envVars.put("DXVK_HUD", profile.fpsOverlay ? "fps" : "0");
        container.setEnvVars(envVars.toString());

        String dosExePath = toWindowsPath(container, profile.folderPath, profile.exePath);
        container.saveData();

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        prefs.edit()
                .putBoolean(PREF_FSR_ENABLED, profile.fsrEnabled)
                .putFloat(PREF_FSR_SHARPNESS, profile.fsrSharpness)
                .putInt(PREF_FPS_LIMIT, profile.fpsLimit)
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
        activity.startActivity(intent);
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
        String drives = container.getDrives();
        String gameDir = new File(folderPath).getAbsolutePath();
        if (!drives.contains("G:")) {
            container.setDrives(drives + "G:" + gameDir);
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
        boolean fsrEnabled = prefs.getBoolean(PREF_FSR_ENABLED, true);
        float fsrSharpness = prefs.getFloat(PREF_FSR_SHARPNESS, 1.0f);
        renderer.getEffectComposer().updateFSREffect(
                fsrEnabled,
                FSREffect.MODE_SUPER_RESOLUTION,
                Math.max(1.0f, fsrSharpness)
        );
    }

    public static ControlsProfile pickDefaultControlsProfile(InputControlsManager manager) {
        if (manager == null) return null;
        ArrayList<ControlsProfile> profiles = manager.getProfiles(true);
        if (profiles == null || profiles.isEmpty()) return null;
        for (ControlsProfile p : profiles) {
            if (p.getName() != null && p.getName().toLowerCase(Locale.ROOT).contains("gamepad")) {
                return p;
            }
        }
        return profiles.get(0);
    }
}
