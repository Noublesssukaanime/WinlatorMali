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

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

public class NarutoRuntimeHelper {
    public static final String PREF_FSR_ENABLED = "naruto_fsr_enabled";
    public static final String PREF_FSR_SHARPNESS = "naruto_fsr_sharpness";
    public static final String PREF_FPS_LIMIT = "naruto_fps_limit";

    public static void ensureRuntimeContainer(Context context, Callback<Container> callback) {
        ImageFs imageFs = ImageFs.find(context);
        if (!imageFs.isValid()) {
            callback.call(null);
            return;
        }

        ContainerManager manager = new ContainerManager(context);
        ArrayList<Container> containers = manager.getContainers();
        if (!containers.isEmpty()) {
            callback.call(containers.get(0));
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", "NarutoRuntime");
            data.put("screenSize", "640x360");
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("cpuList", Container.getFallbackCPUList());
            data.put("cpuListWoW64", Container.getFallbackCPUListWoW64());
            data.put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER);
            data.put("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG);
            data.put("dxwrapper", "dxvk");
            data.put("dxwrapperConfig", "version=1.10.3-async,framerate=0,async=1,asyncCache=1,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl,dxvkConfig=1");
            data.put("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
            data.put("emulator", "FEXCore");
            data.put("wincomponents", "direct3d=1,directsound=1,directmusic=0,directshow=1,directplay=0,xaudio=1,vcrun2010=1,directinput=1");
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("showFPS", true);
            data.put("fullscreenStretched", true);
            data.put("emulationMode", UnifiedInputState.EmulationMode.GAME_CONTROLLER.name());
            data.put("startupSelection", Container.STARTUP_SELECTION_AGGRESSIVE);
            data.put("box64Version", DefaultVersion.BOX64);
            data.put("box64Preset", Box64Preset.COMPATIBILITY);
            data.put("fexcoreVersion", DefaultVersion.FEXCORE);
            data.put("fexcorePreset", FEXCorePreset.INTERMEDIATE);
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
        NarutoConfigHelper.StormGraphicsConfig gfx = NarutoConfigHelper.loadGraphics(profile.folderPath);
        gfx.windowed = 0;
        gfx.fps = profile.fpsLimit;
        NarutoConfigHelper.saveGraphics(profile.folderPath, gfx);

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
        container.saveData();

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        prefs.edit()
                .putBoolean(PREF_FSR_ENABLED, profile.fsrEnabled)
                .putFloat(PREF_FSR_SHARPNESS, profile.fsrSharpness)
                .putInt(PREF_FPS_LIMIT, profile.fpsLimit)
                .apply();

        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        intent.putExtra("shortcut_path", new File(profile.exePath).getAbsolutePath());
        intent.putExtra("shortcut_name", profile.title);
        activity.startActivity(intent);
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
