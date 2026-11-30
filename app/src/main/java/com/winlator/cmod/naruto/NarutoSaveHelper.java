package com.winlator.cmod.naruto;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.PreferenceManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Manages 100% Save Data ON/OFF switching per Naruto Storm game profile.
 * Supports bundled assets/saves/<id>.zip (or folder) and phone-imported .zip/.S files,
 * automatically backing up the user's original save before swapping.
 */
public final class NarutoSaveHelper {
    private NarutoSaveHelper() {}

    private static final String PREF_SAVE_ACTIVE_PREFIX = "naruto_save100_active_";
    private static final String PREF_SAVE_SOURCE_PREFIX = "naruto_save100_src_";

    public static String getAppId(NarutoGameProfile profile) {
        if (profile == null || profile.id == null) return "349040";
        String id = profile.id.toLowerCase(Locale.ROOT);
        if (id.contains("storm2")) return "543870";
        if (id.contains("storm3") || id.contains("ns3")) return "234670";
        if (id.contains("rev")) return "272510";
        if (id.contains("conn")) return "1020790";
        if (id.contains("storm1") || id.contains("ns1")) return "495140";
        return "349040"; // Storm 4 & Evolution
    }

    public static String getDefaultSaveFileName(NarutoGameProfile profile) {
        if (profile == null || profile.id == null) return "NSUNS4.S";
        String id = profile.id.toLowerCase(Locale.ROOT);
        if (id.contains("storm2")) return "NSUNS2.S";
        if (id.contains("storm3")) return "NS3FB.S";
        if (id.contains("rev")) return "NSUNSR.S";
        if (id.contains("conn")) return "NSC.S";
        return "NSUNS4.S";
    }

    public static boolean is100SaveActive(Context ctx, NarutoGameProfile profile) {
        if (ctx == null || profile == null) return false;
        return PreferenceManager.getDefaultSharedPreferences(ctx)
                .getBoolean(PREF_SAVE_ACTIVE_PREFIX + profile.id, false);
    }

    public static String get100SaveSourceLabel(Context ctx, NarutoGameProfile profile) {
        if (ctx == null || profile == null) return "Belum ada";
        File customDir = getCustom100Dir(ctx, profile.id);
        if (hasFiles(customDir)) {
            return PreferenceManager.getDefaultSharedPreferences(ctx)
                    .getString(PREF_SAVE_SOURCE_PREFIX + profile.id, "Imported (.S/.zip)");
        }
        if (hasBundledAssetSave(ctx, profile.id)) {
            return "Bawaan APK (" + profile.id + ")";
        }
        return "Belum ada (Import .zip/.S)";
    }

    public static boolean hasAny100Save(Context ctx, NarutoGameProfile profile) {
        if (ctx == null || profile == null) return false;
        return hasFiles(getCustom100Dir(ctx, profile.id)) || hasBundledAssetSave(ctx, profile.id);
    }

    private static File getSaveRoot(Context ctx, String profileId) {
        File dir = new File(ctx.getFilesDir(), "naruto_saves/" + safeId(profileId));
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File getCustom100Dir(Context ctx, String profileId) {
        File dir = new File(getSaveRoot(ctx, profileId), "pack100");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File getBackupOriginalDir(Context ctx, String profileId) {
        File dir = new File(getSaveRoot(ctx, profileId), "orig_backup");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static String safeId(String id) {
        if (id == null || id.isEmpty()) return "storm4";
        return id.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static boolean hasBundledAssetSave(Context ctx, String profileId) {
        String id = safeId(profileId);
        try {
            String[] top = ctx.getAssets().list("saves");
            if (top != null) {
                for (String name : top) {
                    if (name.equalsIgnoreCase(id + ".zip")
                            || name.equalsIgnoreCase(id + ".s")) {
                        return true;
                    }
                }
            }
            String[] sub = ctx.getAssets().list("saves/" + id);
            if (sub != null && sub.length > 0) return true;
        } catch (Exception ignored) {}
        return false;
    }

    public static boolean importSaveFromUri(Context ctx, NarutoGameProfile profile, Uri uri, String displayName) {
        if (ctx == null || profile == null || uri == null) return false;
        File packDir = getCustom100Dir(ctx, profile.id);
        deleteRecursiveContents(packDir);

        String lower = displayName != null ? displayName.toLowerCase(Locale.ROOT) : "";
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) return false;
            byte[] header = new byte[4];
            int r = is.read(header);
            boolean isZip = (r >= 2 && header[0] == 'P' && header[1] == 'K') || lower.endsWith(".zip");

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (r > 0) bos.write(header, 0, r);
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            byte[] allBytes = bos.toByteArray();

            if (isZip) {
                extractZipBytes(allBytes, packDir);
            } else {
                String outName = (displayName != null && !displayName.isEmpty())
                        ? new File(displayName).getName()
                        : getDefaultSaveFileName(profile);
                try (FileOutputStream fos = new FileOutputStream(new File(packDir, outName))) {
                    fos.write(allBytes);
                }
            }

            if (!hasFiles(packDir)) return false;

            PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                    .putString(PREF_SAVE_SOURCE_PREFIX + profile.id,
                            displayName != null && !displayName.isEmpty() ? displayName : "Save Imported")
                    .apply();

            if (is100SaveActive(ctx, profile)) {
                set100SaveEnabled(ctx, profile, true);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static boolean set100SaveEnabled(Context ctx, NarutoGameProfile profile, boolean enable) {
        if (ctx == null || profile == null || !profile.isConfigured()) return false;
        List<File> targets = resolveSaveTargetDirs(ctx, profile);
        if (targets.isEmpty()) return false;

        File backupDir = getBackupOriginalDir(ctx, profile.id);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);

        if (enable) {
            if (!hasAny100Save(ctx, profile)) return false;

            // Backup original save once if not already backed up
            if (!hasFiles(backupDir)) {
                copyAnySaveFiles(targets, backupDir);
            }

            File sourceDir = prepareSourcePackDir(ctx, profile);
            if (!hasFiles(sourceDir)) return false;

            for (File target : targets) {
                copyFlatOrTree(sourceDir, target);
            }
            syncSteamIdIfIncluded(sourceDir, profile.folderPath);

            prefs.edit().putBoolean(PREF_SAVE_ACTIVE_PREFIX + profile.id, true).apply();
            return true;
        } else {
            // Restore original save if backup exists; otherwise remove swapped 100% files cleanly
            if (hasFiles(backupDir)) {
                for (File target : targets) {
                    copyFlatOrTree(backupDir, target);
                }
                deleteRecursiveContents(backupDir);
            } else {
                File sourceDir = prepareSourcePackDir(ctx, profile);
                if (sourceDir != null && sourceDir.exists()) {
                    String[] names = sourceDir.list();
                    if (names != null) {
                        for (File target : targets) {
                            for (String n : names) {
                                File f = new File(target, n);
                                if (f.isFile()) f.delete();
                            }
                        }
                    }
                }
            }
            prefs.edit().putBoolean(PREF_SAVE_ACTIVE_PREFIX + profile.id, false).apply();
            return true;
        }
    }

    private static File prepareSourcePackDir(Context ctx, NarutoGameProfile profile) {
        File customDir = getCustom100Dir(ctx, profile.id);
        if (hasFiles(customDir)) return customDir;

        File unpackedDir = new File(getSaveRoot(ctx, profile.id), "bundled_unpacked");
        if (!unpackedDir.exists()) unpackedDir.mkdirs();
        deleteRecursiveContents(unpackedDir);

        String id = safeId(profile.id);
        try {
            String[] top = ctx.getAssets().list("saves");
            if (top != null) {
                for (String name : top) {
                    if (name.equalsIgnoreCase(id + ".zip")) {
                        try (InputStream is = ctx.getAssets().open("saves/" + name)) {
                            extractZipStream(is, unpackedDir);
                        }
                        if (hasFiles(unpackedDir)) return unpackedDir;
                    } else if (name.equalsIgnoreCase(id + ".s")) {
                        try (InputStream is = ctx.getAssets().open("saves/" + name)) {
                            copyStreamToFile(is, new File(unpackedDir, getDefaultSaveFileName(profile)));
                        }
                        if (hasFiles(unpackedDir)) return unpackedDir;
                    }
                }
            }
            String[] sub = ctx.getAssets().list("saves/" + id);
            if (sub != null) {
                for (String s : sub) {
                    try (InputStream is = ctx.getAssets().open("saves/" + id + "/" + s)) {
                        copyStreamToFile(is, new File(unpackedDir, s));
                    }
                }
            }
        } catch (Exception ignored) {}
        return unpackedDir;
    }

    private static List<File> resolveSaveTargetDirs(Context ctx, NarutoGameProfile profile) {
        List<File> list = new ArrayList<>();
        String appId = getAppId(profile);
        File gameDir = new File(profile.folderPath);

        // 1) Common crack folders inside the game folder itself
        String[] localCandidates = {
                "remote",
                "Profile/Saves",
                "Profile/ALI213/Saves",
                "ALI213/Saves",
                "OfflineStorage/User/remote",
                "CODEX/" + appId + "/remote"
        };
        for (String rel : localCandidates) {
            File d = new File(gameDir, rel);
            if (d.isDirectory()) list.add(d);
        }

        // 2) Wine prefix inside NarutoRuntime container
        File containerWine = new File(ctx.getFilesDir(), "imagefs/home/xuser/.wine/drive_c");
        if (containerWine.isDirectory()) {
            File codexRemote = new File(containerWine, "users/Public/Documents/Steam/CODEX/" + appId + "/remote");
            File goldbergRemote = new File(containerWine, "users/xuser/AppData/Roaming/Goldberg SteamEmu Saves/" + appId + "/remote");
            File runeRemote = new File(containerWine, "users/Public/Documents/Steam/RUNE/" + appId + "/remote");
            codexRemote.mkdirs();
            goldbergRemote.mkdirs();
            runeRemote.mkdirs();
            list.add(codexRemote);
            list.add(goldbergRemote);
            list.add(runeRemote);

            if ("543870".equals(appId)) {
                File nuns2 = new File(containerWine, "users/xuser/AppData/Roaming/CyberConnect2/NUNS2");
                nuns2.mkdirs();
                list.add(nuns2);
            }
        }

        if (list.isEmpty() && gameDir.isDirectory()) {
            File fallback = new File(gameDir, "remote");
            fallback.mkdirs();
            list.add(fallback);
        }
        return list;
    }

    private static void syncSteamIdIfIncluded(File sourceDir, String gameFolder) {
        if (sourceDir == null || gameFolder == null || gameFolder.isEmpty()) return;
        File idTxt = new File(sourceDir, "steamid.txt");
        if (!idTxt.exists()) return;
        String steamId = "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(idTxt), StandardCharsets.UTF_8))) {
            String l = br.readLine();
            if (l != null) steamId = l.trim();
        } catch (Exception ignored) {}
        if (steamId.isEmpty()) return;

        String[] inis = {"steam_emu.ini", "codex.ini", "ALI213.ini", "tenoke.ini"};
        for (String name : inis) {
            File f = new File(gameFolder, name);
            if (f.exists()) {
                replaceKey(f, "AccountId", steamId);
                replaceKey(f, "UserSteamID", steamId);
            }
        }
    }

    private static void replaceKey(File file, String targetKey, String newVal) {
        List<String> lines = new ArrayList<>();
        boolean changed = false;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                int eq = t.indexOf('=');
                if (eq > 0 && !t.startsWith(";") && !t.startsWith("#")) {
                    String k = t.substring(0, eq).trim();
                    if (k.equalsIgnoreCase(targetKey)) {
                        lines.add(k + "=" + newVal);
                        changed = true;
                        continue;
                    }
                }
                lines.add(line);
            }
        } catch (Exception ignored) {
            return;
        }
        if (!changed) return;
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8)) {
            for (String l : lines) {
                w.write(l);
                w.write("\r\n");
            }
        } catch (Exception ignored) {}
    }

    private static void copyAnySaveFiles(List<File> sources, File dstDir) {
        for (File src : sources) {
            if (!src.isDirectory()) continue;
            File[] files = src.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.length() > 0) {
                    copyFile(f, new File(dstDir, f.getName()));
                }
            }
        }
    }

    private static void copyFlatOrTree(File srcDir, File dstDir) {
        if (!dstDir.exists()) dstDir.mkdirs();
        File[] files = srcDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && !"steamid.txt".equalsIgnoreCase(f.getName())) {
                copyFile(f, new File(dstDir, f.getName()));
            } else if (f.isDirectory()) {
                copyFlatOrTree(f, dstDir);
            }
        }
    }

    private static void extractZipBytes(byte[] bytes, File dstDir) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            extractZipInternal(zis, dstDir);
        }
    }

    private static void extractZipStream(InputStream is, File dstDir) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(is)) {
            extractZipInternal(zis, dstDir);
        }
    }

    private static void extractZipInternal(ZipInputStream zis, File dstDir) throws Exception {
        ZipEntry entry;
        byte[] buf = new byte[16384];
        while ((entry = zis.getNextEntry()) != null) {
            if (entry.isDirectory()) {
                zis.closeEntry();
                continue;
            }
            String baseName = new File(entry.getName()).getName();
            if (baseName.isEmpty() || baseName.startsWith(".")) {
                zis.closeEntry();
                continue;
            }
            File out = new File(dstDir, baseName);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                int n;
                while ((n = zis.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
            }
            zis.closeEntry();
        }
    }

    private static void copyStreamToFile(InputStream is, File dst) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) {
                fos.write(buf, 0, n);
            }
        }
    }

    private static void copyFile(File src, File dst) {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        } catch (Exception ignored) {}
    }

    private static boolean hasFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File[] f = dir.listFiles();
        return f != null && f.length > 0;
    }

    private static void deleteRecursiveContents(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) deleteRecursiveContents(f);
            f.delete();
        }
    }
}
