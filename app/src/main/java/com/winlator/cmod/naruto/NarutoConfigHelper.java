package com.winlator.cmod.naruto;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class NarutoConfigHelper {

    public static class StormGraphicsConfig {
        public String preset = "MEDIUM";
        public int resolutionScale = 65;
        public int width = 832;
        public int height = 468;
        public int shadowQuality = 1;   // 0=OFF(Real patch + Low), 1=LOW, 2=HIGH
        public int fxaa = 0;
        public int motionBlur = 0;
        public int glare = 0;           // 0=OFF, 1=ON
        public int ssaa = 0;
        public int msaa = 0;
        public int vsync = 0;
        public int windowed = 0;
        public int fps = 30;
        public int effectsLevel = 0;    // 0=OFF, 1=LIGHT, 2=HIGH
        public int particlesMode = 0;   // 0=NORMAL(Low via glare/res), 1=OFF(Exe patch)
        public int texturesLevel = 0;   // 0=LOW, 1=MEDIUM, 2=HIGH
        public int refBaseWidth = 1280;
        public int refBaseHeight = 720;

        public void setReferenceDimensions(boolean wideMode, int deviceLongEdge, int deviceShortEdge) {
            // Render internal DirectX buffer always in clean 16:9 (e.g. 448x252 at 35%)
            // because Storm 4/CRIWARE internally letterboxes/pillarboxes non-16:9 buffers.
            // WIDE mode then stretches edge-to-edge across full screen via Winlator GLRenderer.
            this.refBaseWidth = 1280;
            this.refBaseHeight = 720;
        }

        public void applyResolutionScale(int percent) {
            if (percent < 30) percent = 30;
            if (percent > 100) percent = 100;
            this.resolutionScale = percent;
            this.width = Math.max(320, ((refBaseWidth * percent / 100) / 2) * 2);
            this.height = Math.max(180, ((refBaseHeight * percent / 100) / 2) * 2);
        }

        public void applyEffectsLevel(int level) {
            this.effectsLevel = Math.max(0, Math.min(2, level));
            if (this.effectsLevel == 0) {
                this.glare = 0;
                this.fxaa = 0;
                this.motionBlur = 0;
                this.ssaa = 0;
                this.msaa = 0;
            } else if (this.effectsLevel == 1) {
                this.glare = 0;
                this.fxaa = 1;
                this.motionBlur = 0;
                this.ssaa = 0;
                this.msaa = 0;
            } else {
                this.glare = 1;
                this.fxaa = 1;
                this.motionBlur = 1;
                this.ssaa = 0;
                this.msaa = 0;
            }
        }

        public void applyPreset(String presetName) {
            this.preset = presetName;
            switch (presetName) {
                case "POTATO":
                    applyResolutionScale(35);
                    shadowQuality = 0;
                    texturesLevel = 0;
                    particlesMode = 1;
                    applyEffectsLevel(0);
                    vsync = 0;
                    break;
                case "LIGHT":
                    applyResolutionScale(45);
                    shadowQuality = 0;
                    texturesLevel = 0;
                    particlesMode = 0;
                    applyEffectsLevel(0);
                    vsync = 0;
                    break;
                case "MEDIUM":
                    applyResolutionScale(65);
                    shadowQuality = 1;
                    texturesLevel = 1;
                    particlesMode = 0;
                    applyEffectsLevel(1);
                    vsync = 0;
                    break;
                case "HIGH":
                    applyResolutionScale(80);
                    shadowQuality = 2;
                    texturesLevel = 2;
                    particlesMode = 0;
                    applyEffectsLevel(2);
                    vsync = 0;
                    break;
                case "ULTRA":
                    applyResolutionScale(100);
                    shadowQuality = 2;
                    texturesLevel = 2;
                    particlesMode = 0;
                    applyEffectsLevel(2);
                    vsync = 1;
                    break;
            }
        }
    }

    public static File findConfigIni(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return null;
        File dir = new File(folderPath);
        if (!dir.exists() || !dir.isDirectory()) return null;
        File exact = new File(dir, "config.ini");
        if (exact.exists()) return exact;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().equalsIgnoreCase("config.ini")) {
                    return f;
                }
            }
        }
        return exact;
    }

    public static List<File> findGameExecutables(String folderPath) {
        List<File> result = new ArrayList<>();
        if (folderPath == null || folderPath.isEmpty()) return result;
        File dir = new File(folderPath);
        if (!dir.isDirectory()) return result;
        File[] files = dir.listFiles();
        if (files == null) return result;
        for (File f : files) {
            if (!f.isFile()) continue;
            String lower = f.getName().toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".exe")) continue;
            if (lower.startsWith("unins") || lower.contains("redist") || lower.equals("dxsetup.exe") || lower.contains("crash")) {
                continue;
            }
            result.add(f);
        }
        return result;
    }

    public static boolean hasConfigIni(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return false;
        File dir = new File(folderPath);
        if (!dir.exists() || !dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.equalsIgnoreCase("config.ini")
                    || n.equalsIgnoreCase("NS3FB.ini")
                    || n.equalsIgnoreCase("NSUNSR.ini")
                    || n.equalsIgnoreCase("NSC.ini")) {
                return true;
            }
        }
        return false;
    }

    public static boolean deleteGraphicsConfigs(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return false;
        File dir = new File(folderPath);
        if (!dir.exists() || !dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        if (files == null) return false;
        boolean allOk = true;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.equalsIgnoreCase("config.ini")
                    || n.equalsIgnoreCase("NS3FB.ini")
                    || n.equalsIgnoreCase("NSUNSR.ini")
                    || n.equalsIgnoreCase("NSC.ini")) {
                if (!f.delete()) {
                    allOk = false;
                }
            }
        }
        return allOk && !hasConfigIni(folderPath);
    }

    public static StormGraphicsConfig loadGraphics(String folderPath) {
        return loadGraphics(folderPath, 720);
    }

    public static StormGraphicsConfig loadGraphics(String folderPath, int refBaseHeight) {
        StormGraphicsConfig cfg = new StormGraphicsConfig();
        int safeRefH = refBaseHeight > 180 ? refBaseHeight : 720;
        cfg.refBaseHeight = safeRefH;
        File ini = findConfigIni(folderPath);
        if (ini == null || !ini.exists()) {
            return cfg;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(ini), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("#") || trimmed.startsWith("[")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq <= 0) continue;
                String key = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String val = trimmed.substring(eq + 1).trim();
                try {
                    switch (key) {
                        case "width":
                            cfg.width = Integer.parseInt(val);
                            break;
                        case "height":
                            cfg.height = Integer.parseInt(val);
                            cfg.resolutionScale = Math.max(30, Math.min(100, Math.round((cfg.height / (float) safeRefH) * 100f)));
                            break;
                        case "shadowquality":
                            cfg.shadowQuality = Integer.parseInt(val);
                            break;
                        case "fxaa":
                            cfg.fxaa = Integer.parseInt(val);
                            break;
                        case "motionblur":
                            cfg.motionBlur = Integer.parseInt(val);
                            break;
                        case "glare":
                            cfg.glare = Integer.parseInt(val);
                            break;
                        case "ssaa":
                            cfg.ssaa = Integer.parseInt(val);
                            break;
                        case "msaa":
                            cfg.msaa = Integer.parseInt(val);
                            break;
                        case "vsync":
                            cfg.vsync = Integer.parseInt(val);
                            break;
                        case "windowed":
                            cfg.windowed = Integer.parseInt(val);
                            break;
                        case "framerate":
                        case "fps":
                            cfg.fps = Integer.parseInt(val);
                            break;
                        case "narutotextures":
                            cfg.texturesLevel = Integer.parseInt(val);
                            break;
                        case "narutoparticles":
                            cfg.particlesMode = Integer.parseInt(val);
                            break;
                        case "narutoeffects":
                            cfg.effectsLevel = Integer.parseInt(val);
                            break;
                    }
                } catch (NumberFormatException ignored) {}
            }
            if (cfg.glare == 1 || cfg.motionBlur == 1) {
                cfg.effectsLevel = 2;
            } else if (cfg.fxaa == 1) {
                cfg.effectsLevel = 1;
            }
        } catch (Exception ignored) {}
        return cfg;
    }

    public static boolean saveGraphics(String folderPath, StormGraphicsConfig cfg) {
        if (folderPath == null || folderPath.isEmpty()) return false;
        File ini = findConfigIni(folderPath);
        if (ini == null) return false;
        boolean ok = writeScreenIni(ini, cfg);

        // Also sync NS3FB.ini / NSUNSR.ini if their executable exists in the folder
        File dir = new File(folderPath);
        if (new File(dir, "NS3FB.exe").exists()) {
            writeScreenIni(new File(dir, "NS3FB.ini"), cfg);
        }
        if (new File(dir, "NSUNSR.exe").exists()) {
            writeScreenIni(new File(dir, "NSUNSR.ini"), cfg);
        }
        return ok;
    }

    private static boolean writeScreenIni(File ini, StormGraphicsConfig cfg) {
        Map<String, String> updates = new LinkedHashMap<>();
        int safeW = Math.max(320, cfg.width);
        int safeH = Math.max(180, cfg.height);
        int g = gcd(safeW, safeH);
        int aspectX = Math.max(1, safeW / g);
        int aspectY = Math.max(1, safeH / g);
        updates.put("width", String.valueOf(safeW));
        updates.put("height", String.valueOf(safeH));
        updates.put("windowed", String.valueOf(cfg.windowed));
        updates.put("aspectx", String.valueOf(aspectX));
        updates.put("aspecty", String.valueOf(aspectY));
        updates.put("ssaa", String.valueOf(cfg.ssaa));
        updates.put("msaa", String.valueOf(cfg.msaa));
        updates.put("shadowQuality", String.valueOf(cfg.shadowQuality));
        updates.put("fxaa", String.valueOf(cfg.fxaa));
        updates.put("motionBlur", String.valueOf(cfg.motionBlur));
        updates.put("glare", String.valueOf(cfg.glare));
        updates.put("vsync", String.valueOf(cfg.vsync));
        updates.put("showCursor", "0");
        updates.put("Framerate", String.valueOf(cfg.fps));
        updates.put("narutoTextures", String.valueOf(cfg.texturesLevel));
        updates.put("narutoParticles", String.valueOf(cfg.particlesMode));
        updates.put("narutoEffects", String.valueOf(cfg.effectsLevel));

        List<String> outLines = new ArrayList<>();
        boolean inScreenSetting = false;
        boolean foundScreenSection = false;
        Map<String, Boolean> written = new LinkedHashMap<>();
        for (String k : updates.keySet()) written.put(k.toLowerCase(Locale.ROOT), false);

        if (ini.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(ini), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                        if (inScreenSetting) {
                            appendMissingKeys(outLines, updates, written);
                        }
                        String secName = trimmed.substring(1, trimmed.length() - 1).trim();
                        inScreenSetting = secName.equalsIgnoreCase("screenSetting");
                        if (inScreenSetting) foundScreenSection = true;
                        outLines.add(line);
                        continue;
                    }
                    int eq = trimmed.indexOf('=');
                    if (inScreenSetting && eq > 0 && !trimmed.startsWith(";") && !trimmed.startsWith("#")) {
                        String key = trimmed.substring(0, eq).trim();
                        String matchedKey = findKeyIgnoreCase(updates, key);
                        if (matchedKey != null) {
                            outLines.add(key + "=" + updates.get(matchedKey));
                            written.put(matchedKey.toLowerCase(Locale.ROOT), true);
                            continue;
                        }
                    }
                    outLines.add(line);
                }
                if (inScreenSetting) {
                    appendMissingKeys(outLines, updates, written);
                }
            } catch (Exception e) {
                return false;
            }
        }

        if (!foundScreenSection) {
            if (!outLines.isEmpty()) outLines.add("");
            outLines.add("[screenSetting]");
            for (Map.Entry<String, String> entry : updates.entrySet()) {
                outLines.add(entry.getKey() + "=" + entry.getValue());
            }
        }

        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(ini, false), StandardCharsets.UTF_8)) {
            for (String l : outLines) {
                writer.write(l);
                writer.write("\r\n");
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String setGameLanguage(String folderPath, String languageValue) {
        if (folderPath == null || folderPath.isEmpty()) return null;
        String[] candidates = {"steam_emu.ini", "codex.ini", "ALI213.ini", "tenoke.ini", "flt.ini", "steam_api.ini"};
        File dir = new File(folderPath);
        if (!dir.isDirectory()) return null;
        for (String name : candidates) {
            File target = new File(dir, name);
            if (!target.exists()) continue;
            if (replaceIniKey(target, "Language", languageValue)) {
                return name;
            }
        }
        return null;
    }

    private static boolean replaceIniKey(File file, String targetKey, String newValue) {
        List<String> lines = new ArrayList<>();
        boolean changed = false;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                int eq = trimmed.indexOf('=');
                if (eq > 0 && !trimmed.startsWith(";") && !trimmed.startsWith("#")) {
                    String key = trimmed.substring(0, eq).trim();
                    if (key.equalsIgnoreCase(targetKey)) {
                        lines.add(key + "=" + newValue);
                        changed = true;
                        continue;
                    }
                }
                lines.add(line);
            }
        } catch (Exception e) {
            return false;
        }
        if (!changed) return false;
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8)) {
            for (String l : lines) {
                writer.write(l);
                writer.write("\r\n");
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void appendMissingKeys(List<String> outLines, Map<String, String> updates, Map<String, Boolean> written) {
        for (Map.Entry<String, String> entry : updates.entrySet()) {
            Boolean done = written.get(entry.getKey().toLowerCase(Locale.ROOT));
            if (done == null || !done) {
                outLines.add(entry.getKey() + "=" + entry.getValue());
                written.put(entry.getKey().toLowerCase(Locale.ROOT), true);
            }
        }
    }

    private static String findKeyIgnoreCase(Map<String, String> map, String key) {
        for (String k : map.keySet()) {
            if (k.equalsIgnoreCase(key)) return k;
        }
        return null;
    }

    private static int gcd(int a, int b) {
        int x = Math.abs(a);
        int y = Math.abs(b);
        while (y != 0) {
            int t = x % y;
            x = y;
            y = t;
        }
        return Math.max(1, x);
    }
}
