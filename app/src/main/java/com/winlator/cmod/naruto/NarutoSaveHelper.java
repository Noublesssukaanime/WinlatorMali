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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Manages 100% Save Data ON/OFF switching per Naruto Storm game profile.
 * - Keeps both NSUNS4.S and STORM4.S for Storm 4 (plus mirroring any existing .S save filename).
 * - Scans ALL Wine prefix user folders (xuser, steamuser, Public, etc.), crack SavePath INIs
 *   (depth 2), Goldberg local_save.txt, and active Container drive_c.
 * - Supports syncIfActive(...) right at launch time so saves enabled BEFORE first container
 *   creation are automatically synced right after the Wine prefix is initialized.
 */
public final class NarutoSaveHelper {
    private NarutoSaveHelper() {}

    private static final String PREF_SAVE_ACTIVE_PREFIX = "naruto_save100_active_";
    private static final String PREF_SAVE_SOURCE_PREFIX = "naruto_save100_src_";
    private static final String PREF_SAVE_LAST_TARGETS_PREFIX = "naruto_save100_targets_";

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

    public static String[] getSaveFileAliases(NarutoGameProfile profile) {
        String primary = getDefaultSaveFileName(profile);
        String appId = getAppId(profile);
        if ("349040".equals(appId)) {
            return new String[]{"NSUNS4.S", "STORM4.S"};
        }
        return new String[]{primary};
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

    public static String getLastAppliedTargetsLog(Context ctx, NarutoGameProfile profile) {
        if (ctx == null || profile == null) return "";
        return PreferenceManager.getDefaultSharedPreferences(ctx)
                .getString(PREF_SAVE_LAST_TARGETS_PREFIX + profile.id, "");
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
        String[] aliases = getSaveFileAliases(profile);
        String defaultSaveName = aliases[0];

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
            if (allBytes.length == 0) return false;

            if (isZip) {
                extractZipBytes(allBytes, packDir);
                normalizeAliasesInDir(packDir, aliases);
            } else {
                String rawName = (displayName != null && !displayName.isEmpty())
                        ? new File(displayName).getName()
                        : defaultSaveName;
                boolean isDotS = rawName.toLowerCase(Locale.ROOT).endsWith(".s")
                        || rawName.toLowerCase(Locale.ROOT).contains("storm")
                        || rawName.toLowerCase(Locale.ROOT).contains("save");
                if (isDotS) {
                    for (String alias : aliases) {
                        try (FileOutputStream fos = new FileOutputStream(new File(packDir, alias))) {
                            fos.write(allBytes);
                        }
                    }
                    // Also keep original raw filename if distinct (e.g. STORM4_MOD.S)
                    boolean matchesAlias = false;
                    for (String alias : aliases) {
                        if (alias.equalsIgnoreCase(rawName)) {
                            matchesAlias = true;
                            break;
                        }
                    }
                    if (!matchesAlias && rawName.toLowerCase(Locale.ROOT).endsWith(".s")) {
                        try (FileOutputStream fos = new FileOutputStream(new File(packDir, rawName))) {
                            fos.write(allBytes);
                        }
                    }
                } else {
                    try (FileOutputStream fos = new FileOutputStream(new File(packDir, rawName))) {
                        fos.write(allBytes);
                    }
                }
            }

            if (!hasFiles(packDir)) return false;

            String label = (displayName != null && !displayName.isEmpty())
                    ? displayName + " -> " + String.join(" + ", aliases)
                    : String.join(" + ", aliases);

            PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                    .putString(PREF_SAVE_SOURCE_PREFIX + profile.id, label)
                    .apply();

            if (is100SaveActive(ctx, profile)) {
                set100SaveEnabled(ctx, profile, true);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Ensures all expected save filename aliases (e.g. BOTH NSUNS4.S and STORM4.S)
     * exist in the source pack so any crack/mod build reads it regardless of filename convention.
     */
    private static void normalizeAliasesInDir(File dir, String[] aliases) {
        if (dir == null || !dir.isDirectory() || aliases == null || aliases.length == 0) return;
        File[] files = dir.listFiles();
        if (files == null) return;

        File canonical = null;
        for (String alias : aliases) {
            File f = findChildIgnoreCase(files, alias);
            if (f != null && f.length() > 0) {
                canonical = f;
                break;
            }
        }
        if (canonical == null) {
            for (File f : files) {
                if (f.isFile() && f.length() > 0 && f.getName().toLowerCase(Locale.ROOT).endsWith(".s")) {
                    canonical = f;
                    break;
                }
            }
        }
        if (canonical == null) return;

        for (String alias : aliases) {
            File existing = findChildIgnoreCase(files, alias);
            if (existing == null) {
                copyFile(canonical, new File(dir, alias));
            }
        }
    }

    private static File findChildIgnoreCase(File[] files, String name) {
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    public static void syncIfActive(Context ctx, NarutoGameProfile profile, File containerRootDir) {
        if (ctx == null || profile == null || !profile.isConfigured()) return;
        if (!is100SaveActive(ctx, profile)) return;
        set100SaveEnabledInternal(ctx, profile, true, containerRootDir);
    }

    public static boolean set100SaveEnabled(Context ctx, NarutoGameProfile profile, boolean enable) {
        return set100SaveEnabledInternal(ctx, profile, enable, null);
    }

    private static boolean set100SaveEnabledInternal(Context ctx, NarutoGameProfile profile, boolean enable, File extraContainerRoot) {
        if (ctx == null || profile == null || !profile.isConfigured()) return false;
        List<File> targets = resolveSaveTargetDirs(ctx, profile, extraContainerRoot);
        if (targets.isEmpty()) return false;

        File backupDir = getBackupOriginalDir(ctx, profile.id);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        String[] aliases = getSaveFileAliases(profile);

        if (enable) {
            if (!hasAny100Save(ctx, profile)) return false;

            if (!hasFiles(backupDir)) {
                copyAnySaveFiles(targets, backupDir);
            }

            File sourceDir = prepareSourcePackDir(ctx, profile);
            if (!hasFiles(sourceDir)) return false;
            normalizeAliasesInDir(sourceDir, aliases);

            File primaryDotS = findAnyDotS(sourceDir);
            StringBuilder writtenPaths = new StringBuilder();
            for (File target : targets) {
                // Mirror onto any pre-existing .S file name already created by the game in this folder!
                List<String> existingDotSNames = listDotSNames(target);
                copyFlatOrTree(sourceDir, target);
                if (primaryDotS != null) {
                    for (String existingName : existingDotSNames) {
                        File mirrorTarget = new File(target, existingName);
                        copyFile(primaryDotS, mirrorTarget);
                    }
                }
                if (writtenPaths.length() > 0) writtenPaths.append("\n");
                writtenPaths.append("• ").append(target.getAbsolutePath());
            }
            syncSteamIdIfIncluded(sourceDir, profile.folderPath);

            prefs.edit()
                    .putBoolean(PREF_SAVE_ACTIVE_PREFIX + profile.id, true)
                    .putString(PREF_SAVE_LAST_TARGETS_PREFIX + profile.id, writtenPaths.toString())
                    .apply();
            return true;
        } else {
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

    public static String getDiagnosticReport(Context ctx, NarutoGameProfile profile) {
        if (ctx == null || profile == null) return "";
        String appId = getAppId(profile);
        StringBuilder sb = new StringBuilder();
        sb.append("AppID: ").append(appId).append("\n");
        sb.append("Alias Save: ").append(String.join(" + ", getSaveFileAliases(profile))).append("\n");
        sb.append("Sumber: ").append(get100SaveSourceLabel(ctx, profile)).append("\n");

        File gameDir = profile.isConfigured() ? new File(profile.folderPath) : null;
        if (gameDir != null && gameDir.isDirectory()) {
            List<File> crackInis = collectCrackInis(gameDir);
            if (crackInis.isEmpty()) {
                sb.append("Crack INI di folder game: tidak terdeteksi\n");
            } else {
                sb.append("Crack INI ditemukan: ");
                for (int i = 0; i < crackInis.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(crackInis.get(i).getName());
                }
                sb.append("\n");
            }
        }

        List<File> targets = profile.isConfigured() ? resolveSaveTargetDirs(ctx, profile, null) : new ArrayList<>();
        sb.append("Total folder target siap tulis: ").append(targets.size()).append("\n");
        int count = 0;
        for (File t : targets) {
            if (count >= 12) {
                sb.append("• ... (+").append(targets.size() - count).append(" folder lagi)\n");
                break;
            }
            List<String> sFiles = listDotSNames(t);
            sb.append("• ").append(t.getAbsolutePath());
            if (!sFiles.isEmpty()) {
                sb.append(" [").append(String.join(", ", sFiles)).append("]");
            }
            sb.append("\n");
            count++;
        }
        return sb.toString().trim();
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

    private static List<File> collectWineDriveCs(Context ctx, File extraContainerRoot) {
        Set<File> driveCs = new LinkedHashSet<>();
        if (extraContainerRoot != null) {
            File dc = new File(extraContainerRoot, ".wine/drive_c");
            if (dc.isDirectory()) driveCs.add(dc);
        }
        File homeDir = new File(ctx.getFilesDir(), "imagefs/home");
        if (homeDir.isDirectory()) {
            File[] users = homeDir.listFiles();
            if (users != null) {
                for (File u : users) {
                    if (!u.isDirectory()) continue;
                    File dc = new File(u, ".wine/drive_c");
                    if (dc.isDirectory()) {
                        driveCs.add(dc);
                    }
                }
            }
        }
        return new ArrayList<>(driveCs);
    }

    private static List<File> collectCrackInis(File gameDir) {
        List<File> out = new ArrayList<>();
        if (gameDir == null || !gameDir.isDirectory()) return out;
        String[] iniNames = {
                "steam_emu.ini", "codex.ini", "ALI213.ini", "SmartSteamEmu.ini",
                "tenoke.ini", "steam_api.ini", "steam_api64.ini", "rune.ini",
                "flt.ini", "configs.user.ini", "local_save.txt"
        };
        collectCrackInisRecursive(gameDir, 0, iniNames, out);
        return out;
    }

    private static void collectCrackInisRecursive(File dir, int depth, String[] names, List<File> out) {
        if (dir == null || depth > 2 || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                for (String n : names) {
                    if (f.getName().equalsIgnoreCase(n)) {
                        out.add(f);
                        break;
                    }
                }
            } else if (f.isDirectory()) {
                String lower = f.getName().toLowerCase(Locale.ROOT);
                if (!lower.equals("data") && !lower.equals("data_win32") && !lower.equals("movie") && !lower.equals("sound")) {
                    collectCrackInisRecursive(f, depth + 1, names, out);
                }
            }
        }
    }

    private static List<File> resolveSaveTargetDirs(Context ctx, NarutoGameProfile profile, File extraContainerRoot) {
        Set<File> unique = new LinkedHashSet<>();
        String appId = getAppId(profile);
        String defaultSave = getDefaultSaveFileName(profile);
        File gameDir = new File(profile.folderPath);
        List<File> wineDriveCs = collectWineDriveCs(ctx, extraContainerRoot);

        // Discover active Wine user directories under each drive_c/users/
        List<String> wineUsers = new ArrayList<>();
        for (File dc : wineDriveCs) {
            File usersDir = new File(dc, "users");
            File[] entries = usersDir.isDirectory() ? usersDir.listFiles() : null;
            if (entries != null) {
                for (File u : entries) {
                    if (u.isDirectory() && !"Public".equalsIgnoreCase(u.getName())) {
                        if (!wineUsers.contains(u.getName())) {
                            wineUsers.add(u.getName());
                        }
                    }
                }
            }
        }
        if (!wineUsers.contains("xuser")) {
            wineUsers.add("xuser");
        }

        // 1) Scan inside gameDir for any existing .S save file + crack INI SavePath / local_save.txt
        if (gameDir.isDirectory()) {
            findExistingSaveParentDirs(gameDir, defaultSave, 0, unique);

            for (File iniFile : collectCrackInis(gameDir)) {
                String savePathVal = null;
                if (iniFile.getName().equalsIgnoreCase("local_save.txt")) {
                    savePathVal = readFirstNonEmptyLine(iniFile);
                } else {
                    savePathVal = readIniKey(iniFile, "SavePath");
                    if (savePathVal == null || savePathVal.isEmpty()) {
                        savePathVal = readIniKey(iniFile, "LocalSave");
                    }
                    if (savePathVal == null || savePathVal.isEmpty()) {
                        savePathVal = readIniKey(iniFile, "saves_folder_name");
                    }
                }
                if (savePathVal != null && !savePathVal.isEmpty()) {
                    addResolvedSavePath(savePathVal, iniFile.getParentFile(), gameDir, appId, wineDriveCs, wineUsers, unique);
                }
            }

            // Common local crack folders inside the game folder itself
            String[] localCandidates = {
                    "remote",
                    "Savedata",
                    "Save",
                    "Saves",
                    "Profile/Saves",
                    "Profile/CODEX/Saves",
                    "Profile/ALI213/Saves",
                    "Profile/VALVE/Saves",
                    "ALI213/Saves",
                    "OfflineStorage/User/remote",
                    "CODEX/" + appId + "/remote",
                    "SmartSteamEmu/" + appId + "/remote",
                    "Goldberg SteamEmu Saves/" + appId + "/remote",
                    "steam_settings/saves/" + appId + "/remote",
                    appId + "/remote",
                    appId
            };
            for (String rel : localCandidates) {
                File d = new File(gameDir, rel);
                if (d.isDirectory()) unique.add(d);
            }
        }

        // 2) Active Wine prefix(es): all discovered user folders + Public + root Documents
        for (File containerWine : wineDriveCs) {
            findExistingSaveParentDirs(new File(containerWine, "users"), defaultSave, 0, unique);

            String[] publicPaths = {
                    "users/Public/Documents/Steam/CODEX/" + appId + "/remote",
                    "users/Public/Documents/Steam/RUNE/" + appId + "/remote",
                    "users/Public/Documents/OnlineFix/" + appId + "/Saves",
                    "users/Public/Documents/Steam/CODEX/" + appId,
                    "users/Public/Documents/Steam/RUNE/" + appId
            };
            for (String rel : publicPaths) {
                File d = new File(containerWine, rel);
                d.mkdirs();
                if (d.isDirectory()) unique.add(d);
            }

            for (String userName : wineUsers) {
                String[] perUserPaths = {
                        "users/" + userName + "/AppData/Roaming/Goldberg SteamEmu Saves/" + appId + "/remote",
                        "users/" + userName + "/AppData/Roaming/Goldberg SteamEmu Saves/" + appId,
                        "users/" + userName + "/AppData/Roaming/GSE Saves/" + appId + "/remote",
                        "users/" + userName + "/AppData/Roaming/GSE Saves/" + appId,
                        "users/" + userName + "/AppData/Roaming/SmartSteamEmu/" + appId + "/remote",
                        "users/" + userName + "/AppData/Roaming/Steam/CODEX/" + appId + "/remote",
                        "users/" + userName + "/AppData/Roaming/CODEX/" + appId + "/remote",
                        "users/" + userName + "/AppData/Roaming/EMPRESS/" + appId + "/remote",
                        "users/" + userName + "/Application Data/Goldberg SteamEmu Saves/" + appId + "/remote",
                        "users/" + userName + "/Application Data/GSE Saves/" + appId + "/remote",
                        "users/" + userName + "/Documents/Steam/CODEX/" + appId + "/remote"
                };
                for (String rel : perUserPaths) {
                    File d = new File(containerWine, rel);
                    d.mkdirs();
                    if (d.isDirectory()) unique.add(d);
                }
                if ("543870".equals(appId)) {
                    File nuns2 = new File(containerWine, "users/" + userName + "/AppData/Roaming/CyberConnect2/NUNS2");
                    nuns2.mkdirs();
                    if (nuns2.isDirectory()) unique.add(nuns2);
                }
            }
        }

        // If no local/Wine folder matched yet, also write to gameDir/remote + gameDir
        if (gameDir.isDirectory() && unique.isEmpty()) {
            File fallback = new File(gameDir, "remote");
            fallback.mkdirs();
            unique.add(fallback);
            unique.add(gameDir);
        }
        return new ArrayList<>(unique);
    }

    private static void addResolvedSavePath(String rawPath, File iniParent, File gameDir, String appId,
                                            List<File> driveCs, List<String> wineUsers, Set<File> out) {
        String p = rawPath.replace('\\', '/').trim();
        if (p.isEmpty()) return;
        String lower = p.toLowerCase(Locale.ROOT);

        if (lower.startsWith("%appdata%") || lower.startsWith("%userprofile%") || lower.startsWith("%localappdata%") || lower.startsWith("c:/")) {
            for (File dc : driveCs) {
                for (String user : wineUsers) {
                    String mapped = null;
                    if (lower.startsWith("%appdata%")) {
                        mapped = "users/" + user + "/AppData/Roaming" + p.substring("%appdata%".length());
                    } else if (lower.startsWith("%localappdata%")) {
                        mapped = "users/" + user + "/AppData/Local" + p.substring("%localappdata%".length());
                    } else if (lower.startsWith("%userprofile%")) {
                        mapped = "users/" + user + p.substring("%userprofile%".length());
                    } else if (lower.startsWith("c:/")) {
                        mapped = p.substring(3);
                    }
                    if (mapped != null) {
                        addAppSubVariants(new File(dc, mapped), appId, out, true);
                    }
                }
            }
            return;
        }

        if (!p.contains(":")) {
            File baseFromGame = new File(gameDir, p);
            addAppSubVariants(baseFromGame, appId, out, true);
            if (iniParent != null && !iniParent.equals(gameDir)) {
                addAppSubVariants(new File(iniParent, p), appId, out, true);
            }
        }
    }

    private static void addAppSubVariants(File baseDir, String appId, Set<File> out, boolean createIfSafe) {
        if (baseDir == null) return;
        File appRemote = new File(baseDir, appId + "/remote");
        File appOnly = new File(baseDir, appId);
        File directRemote = new File(baseDir, "remote");
        if (createIfSafe) {
            appRemote.mkdirs();
        }
        if (appRemote.isDirectory()) out.add(appRemote);
        if (appOnly.isDirectory()) out.add(appOnly);
        if (directRemote.isDirectory()) out.add(directRemote);
        if (baseDir.isDirectory()) out.add(baseDir);
    }

    private static String readFirstNonEmptyLine(File file) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (!t.isEmpty() && !t.startsWith("#") && !t.startsWith(";")) return t;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static void findExistingSaveParentDirs(File dir, String expectedSaveName, int depth, Set<File> out) {
        if (dir == null || depth > 5 || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.equals("windows") || n.equals("data") || n.equals("data_win32") || n.equals("movie") || n.equals("sound")) {
                    continue;
                }
                findExistingSaveParentDirs(f, expectedSaveName, depth + 1, out);
            } else if (f.isFile()) {
                String n = f.getName();
                if (n.equalsIgnoreCase(expectedSaveName) || n.toLowerCase(Locale.ROOT).endsWith(".s")) {
                    File parent = f.getParentFile();
                    if (parent != null) out.add(parent);
                }
            }
        }
    }

    private static String readIniKey(File file, String targetKey) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                int eq = t.indexOf('=');
                if (eq > 0 && !t.startsWith(";") && !t.startsWith("#")) {
                    String k = t.substring(0, eq).trim();
                    if (k.equalsIgnoreCase(targetKey)) {
                        return t.substring(eq + 1).trim();
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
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

        for (File f : collectCrackInis(new File(gameFolder))) {
            replaceKey(f, "AccountId", steamId);
            replaceKey(f, "UserSteamID", steamId);
            replaceKey(f, "SteamID", steamId);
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

    private static File findAnyDotS(File dir) {
        File[] files = dir != null ? dir.listFiles() : null;
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.length() > 0 && f.getName().toLowerCase(Locale.ROOT).endsWith(".s")) {
                return f;
            }
        }
        return null;
    }

    private static List<String> listDotSNames(File dir) {
        List<String> names = new ArrayList<>();
        File[] files = dir != null ? dir.listFiles() : null;
        if (files == null) return names;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".s")) {
                names.add(f.getName());
            }
        }
        return names;
    }

    private static void copyAnySaveFiles(List<File> sources, File dstDir) {
        for (File src : sources) {
            if (!src.isDirectory()) continue;
            File[] files = src.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.length() > 0 && f.getName().toLowerCase(Locale.ROOT).endsWith(".s")) {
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
             FileOutputStream out = new FileOutputStream(dst, false)) {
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
