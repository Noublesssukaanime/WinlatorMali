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
        public String preset = "LIGHT";
        public int resolutionScale = 45;
        public int width = 576;
        public int height = 324;
        public int shadowQuality = 0;
        public int fxaa = 0;
        public int motionBlur = 0;
        public int vsync = 0;
        public int windowed = 1;
        public int fps = 30;

        public void applyResolutionScale(int percent) {
            if (percent < 35) percent = 35;
            if (percent > 100) percent = 100;
            this.resolutionScale = percent;
            this.width = ((1280 * percent / 100) / 2) * 2;
            this.height = ((720 * percent / 100) / 2) * 2;
        }

        public void applyPreset(String presetName) {
            this.preset = presetName;
            switch (presetName) {
                case "LIGHT":
                    applyResolutionScale(45);
                    shadowQuality = 0;
                    fxaa = 0;
                    motionBlur = 0;
                    vsync = 0;
                    break;
                case "MEDIUM":
                    applyResolutionScale(65);
                    shadowQuality = 1;
                    fxaa = 0;
                    motionBlur = 0;
                    vsync = 0;
                    break;
                case "HIGH":
                    applyResolutionScale(80);
                    shadowQuality = 2;
                    fxaa = 1;
                    motionBlur = 0;
                    vsync = 0;
                    break;
                case "ULTRA":
                    applyResolutionScale(100);
                    shadowQuality = 2;
                    fxaa = 1;
                    motionBlur = 1;
                    vsync = 0;
                    break;
            }
        }
    }

    public static File findConfigIni(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return null;
        File dir = new File(folderPath);
        if (!dir.isDirectory()) return null;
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

    public static StormGraphicsConfig loadGraphics(String folderPath) {
        StormGraphicsConfig cfg = new StormGraphicsConfig();
        File ini = findConfigIni(folderPath);
        if (ini == null || !ini.exists()) return cfg;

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
                            cfg.resolutionScale = Math.max(35, Math.min(100, Math.round((cfg.width / 1280f) * 100f)));
                            break;
                        case "height":
                            cfg.height = Integer.parseInt(val);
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
                    }
                } catch (NumberFormatException ignored) {}
            }
        } catch (Exception ignored) {}
        return cfg;
    }

    public static boolean saveGraphics(String folderPath, StormGraphicsConfig cfg) {
        if (folderPath == null || folderPath.isEmpty()) return false;
        File ini = findConfigIni(folderPath);
        if (ini == null) return false;

        Map<String, String> updates = new LinkedHashMap<>();
        updates.put("width", String.valueOf(cfg.width));
        updates.put("height", String.valueOf(cfg.height));
        updates.put("windowed", String.valueOf(cfg.windowed));
        updates.put("aspectx", "16");
        updates.put("aspecty", "9");
        updates.put("shadowQuality", String.valueOf(cfg.shadowQuality));
        updates.put("fxaa", String.valueOf(cfg.fxaa));
        updates.put("motionBlur", String.valueOf(cfg.motionBlur));
        updates.put("vsync", String.valueOf(cfg.vsync));
        updates.put("Framerate", String.valueOf(cfg.fps));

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
}
