package com.winlator.cmod.naruto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Environment;

import androidx.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Directly reads Naruto Storm PC .cpk archives (or loose .xfbin files),
 * extracts only the 8 fixed iconic menu characters, converts CC2 XFBIN
 * (NUCC / NDP3 / NTP3-DDS) meshes + textures to lightweight .glb caches,
 * and falls back safely to Default Shinobi 3D if any game format differs.
 */
public final class NarutoCpkModelExtractor {
    private NarutoCpkModelExtractor() {}

    public static final String PREF_CPK_SRC_PREFIX = "naruto_3d_cpk_src_";
    public static final String PREF_CPK_LAST_LOG = "naruto_3d_cpk_last_log";
    private static final String PREF_CPK_LAST_FOLDER = "naruto_3d_cpk_last_folder";
    private static final String PREF_CPK_EXTRACTOR_VER = "naruto_3d_cpk_ver";
    private static final String PREF_CPK_DONE_FOLDER = "naruto_3d_cpk_done_folder";
    private static final int CURRENT_EXTRACTOR_VER = 3;

    private static volatile boolean running = false;

    public interface ProgressCallback {
        void onSlotUpdated(String slotKey, String sourceName);
        void onFinished(int extractedCount, String summary);
    }

    public static final class IconicSlotSpec {
        public final String slotKey;
        public final String displayChar;
        public final String[] candidateFileStems;

        IconicSlotSpec(String slotKey, String displayChar, String... candidateFileStems) {
            this.slotKey = slotKey;
            this.displayChar = displayChar;
            this.candidateFileStems = candidateFileStems;
        }
    }

    // Order prioritizes "main" (Naruto) first so Main Menu updates immediately.
    public static final IconicSlotSpec[] ICONIC_SLOTS = {
            new IconicSlotSpec("main", "Naruto", "2nrtbod1.xfbin", "4nrtbod1.xfbin", "3nrtbod1.xfbin", "1nrtbod1.xfbin", "2nrbbod1.xfbin", "5nrtbod1.xfbin", "2nrt00bod1.xfbin", "4nrt00bod1.xfbin"),
            new IconicSlotSpec("graphics", "Sasuke", "2sskbod1.xfbin", "4sskbod1.xfbin", "3sskbod1.xfbin", "1sskbod1.xfbin", "5sskbod1.xfbin", "2ssk00bod1.xfbin", "4ssk00bod1.xfbin"),
            new IconicSlotSpec("engine", "Pain (Storm 2)", "2peabod1.xfbin", "2pebbod1.xfbin", "2pecbod1.xfbin", "2panbod1.xfbin", "2peinbod1.xfbin", "3peabod1.xfbin", "1peabod1.xfbin", "2nagbod1.xfbin", "2pan00bod1.xfbin"),
            new IconicSlotSpec("system", "Madara (Storm 4)", "3mdrbod1.xfbin", "4mdrbod1.xfbin", "2mdrbod1.xfbin", "5mdrbod1.xfbin", "1mdrbod1.xfbin", "3mdr00bod1.xfbin", "4mdr00bod1.xfbin", "2mdr00bod1.xfbin"),
            new IconicSlotSpec("performance", "Minato", "2foubod1.xfbin", "2foxbod1.xfbin", "4foubod1.xfbin", "3foubod1.xfbin", "2minbod1.xfbin", "3minbod1.xfbin", "1minbod1.xfbin", "4minbod1.xfbin", "2mntbod1.xfbin", "2fou00bod1.xfbin"),
            new IconicSlotSpec("display", "Itachi", "2itcbod1.xfbin", "3itcbod1.xfbin", "4itcbod1.xfbin", "1itcbod1.xfbin", "2itc00bod1.xfbin"),
            new IconicSlotSpec("controls", "Kakashi", "2kksbod1.xfbin", "3kksbod1.xfbin", "4kksbod1.xfbin", "1kksbod1.xfbin", "2kks00bod1.xfbin"),
            new IconicSlotSpec("save", "Jiraiya", "2jrybod1.xfbin", "1jrybod1.xfbin", "3jrybod1.xfbin", "4jrybod1.xfbin", "2jry00bod1.xfbin")
    };

    public static boolean isRunning() {
        return running;
    }

    public static File getCpkCacheFile(Context ctx, String slotKey) {
        File dir = new File(ctx.getFilesDir(), "models/cpk");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, slotKey + ".glb");
    }

    public static String getCachedCpkSourceName(Context ctx, String slotKey) {
        return PreferenceManager.getDefaultSharedPreferences(ctx)
                .getString(PREF_CPK_SRC_PREFIX + slotKey, "");
    }

    public static String getLastExtractionLog(Context ctx) {
        return PreferenceManager.getDefaultSharedPreferences(ctx)
                .getString(PREF_CPK_LAST_LOG, "Belum pernah mengekstrak CPK.");
    }

    public static void clearCpkCache(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "models/cpk");
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
        }
        SharedPreferences.Editor ed = PreferenceManager.getDefaultSharedPreferences(ctx).edit();
        for (IconicSlotSpec spec : ICONIC_SLOTS) {
            ed.remove(PREF_CPK_SRC_PREFIX + spec.slotKey);
        }
        ed.remove(PREF_CPK_LAST_FOLDER);
        ed.remove(PREF_CPK_DONE_FOLDER);
        ed.apply();
    }

    private static boolean hasStorageReadAccess(File gameDir) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            String path = gameDir != null ? gameDir.getAbsolutePath() : "";
            if (path.startsWith("/storage/") || path.startsWith("/sdcard/")) {
                return false;
            }
        }
        return gameDir != null && gameDir.listFiles() != null;
    }

    public static boolean needsExtraction(Context ctx, String gameFolderPath) {
        if (ctx == null || gameFolderPath == null || gameFolderPath.isEmpty()) return false;
        File gameDir = new File(gameFolderPath);
        if (!hasStorageReadAccess(gameDir)) return false;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        int cachedVer = prefs.getInt(PREF_CPK_EXTRACTOR_VER, 0);
        if (cachedVer < CURRENT_EXTRACTOR_VER) return true;

        String prevFolder = prefs.getString(PREF_CPK_LAST_FOLDER, "");
        if (!gameFolderPath.equals(prevFolder)) return true;

        boolean allExist = true;
        for (IconicSlotSpec spec : ICONIC_SLOTS) {
            File f = getCpkCacheFile(ctx, spec.slotKey);
            if (!f.exists() || f.length() <= 64) {
                allExist = false;
                break;
            }
        }
        if (allExist) return false;

        // Avoid repeating full CPK scans on every resume if this exact folder & version already finished once
        String doneFolder = prefs.getString(PREF_CPK_DONE_FOLDER, "");
        return !gameFolderPath.equals(doneFolder);
    }

    public static void extractIconicModelsFromGameFolder(
            Context ctx,
            String gameFolderPath,
            boolean forceRebuild,
            ProgressCallback callback
    ) {
        if (ctx == null || gameFolderPath == null || gameFolderPath.isEmpty()) return;
        if (running) return;
        running = true;

        StringBuilder log = new StringBuilder();
        int extracted = 0;

        try {
            File gameDir = new File(gameFolderPath);
            if (!gameDir.isDirectory()) {
                log.append("Folder game tidak valid: ").append(gameFolderPath);
                saveLog(ctx, log.toString());
                if (callback != null) callback.onFinished(0, log.toString());
                return;
            }

            if (!hasStorageReadAccess(gameDir)) {
                log.append("Izin Akses Semua File (All Files Access) belum aktif atau folder tidak bisa dibaca.\n")
                        .append("Aktifkan izin penyimpanan untuk Winlator di Setelan Android lalu pilih Ekstrak Ulang.");
                saveLog(ctx, log.toString());
                if (callback != null) callback.onFinished(0, log.toString());
                return;
            }

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
            String prevFolder = prefs.getString(PREF_CPK_LAST_FOLDER, "");
            int cachedVer = prefs.getInt(PREF_CPK_EXTRACTOR_VER, 0);
            if (forceRebuild || cachedVer < CURRENT_EXTRACTOR_VER
                    || (!prevFolder.isEmpty() && !prevFolder.equals(gameFolderPath))) {
                clearCpkCache(ctx);
            }
            prefs.edit()
                    .putString(PREF_CPK_LAST_FOLDER, gameFolderPath)
                    .putInt(PREF_CPK_EXTRACTOR_VER, CURRENT_EXTRACTOR_VER)
                    .apply();

            Map<String, IconicSlotSpec> stemToSlot = new HashMap<>();
            Map<String, IconicSlotSpec> motStemToSlot = new HashMap<>();
            Set<String> pendingSlots = new HashSet<>();
            for (IconicSlotSpec spec : ICONIC_SLOTS) {
                File outFile = getCpkCacheFile(ctx, spec.slotKey);
                if (!forceRebuild && cachedVer >= CURRENT_EXTRACTOR_VER && outFile.exists() && outFile.length() > 64) {
                    continue;
                }
                pendingSlots.add(spec.slotKey);
                for (String stem : spec.candidateFileStems) {
                    String lowStem = stem.toLowerCase(Locale.ROOT);
                    stemToSlot.put(lowStem, spec);
                    for (String mot : NarutoAnmGlbHelper.deriveMotionStemsForBody(lowStem)) {
                        motStemToSlot.put(mot, spec);
                    }
                }
            }

            if (pendingSlots.isEmpty()) {
                log.append("Semua slot CPK sudah ada di cache (v").append(CURRENT_EXTRACTOR_VER).append(").");
                if (callback != null) callback.onFinished(0, log.toString());
                return;
            }

            // Collect all loose .xfbin files (both body meshes and *mot*.xfbin battle-idle animations)
            Map<String, File> looseXfbinMap = new HashMap<>();
            collectLooseXfbinFiles(gameDir, 0, looseXfbinMap);

            // Hold matched body & motion archives across CPK files (freed immediately per character)
            Map<String, byte[]> motBytesBySlot = new HashMap<>();
            Map<String, String> motNameBySlot = new HashMap<>();
            Map<String, byte[]> bodyBytesBySlot = new HashMap<>();
            Map<String, String> bodyNameBySlot = new HashMap<>();
            Map<String, String> bodyOriginBySlot = new HashMap<>();
            Map<String, byte[]> bodyFallbackBytesBySlot = new HashMap<>();
            Map<String, String> bodyFallbackNameBySlot = new HashMap<>();
            Map<String, String> bodyFallbackOriginBySlot = new HashMap<>();

            // Preload loose *mot*.xfbin matches first
            for (IconicSlotSpec spec : ICONIC_SLOTS) {
                if (!pendingSlots.contains(spec.slotKey)) continue;
                for (String stem : spec.candidateFileStems) {
                    for (String motStem : NarutoAnmGlbHelper.deriveMotionStemsForBody(stem)) {
                        File mf = looseXfbinMap.get(motStem);
                        if (mf != null && mf.isFile() && mf.length() > 128) {
                            byte[] mRaw = readFileBytesCapped(mf, 20 * 1024 * 1024);
                            if (mRaw != null) {
                                byte[] decodedMot = unwrapCc2Payload(mRaw);
                                if (decodedMot != null) {
                                    motBytesBySlot.put(spec.slotKey, decodedMot);
                                    motNameBySlot.put(spec.slotKey, motStem);
                                    break;
                                }
                            }
                        }
                    }
                    if (motBytesBySlot.containsKey(spec.slotKey)) break;
                }
            }

            // 1) Process loose unpacked *bod1.xfbin files
            for (IconicSlotSpec spec : ICONIC_SLOTS) {
                if (!pendingSlots.contains(spec.slotKey)) continue;
                for (String stem : spec.candidateFileStems) {
                    File xf = looseXfbinMap.get(stem.toLowerCase(Locale.ROOT));
                    if (xf != null && xf.isFile() && xf.length() > 128) {
                        byte[] raw = readFileBytesCapped(xf, 24 * 1024 * 1024);
                        byte[] payload = raw != null ? unwrapCc2Payload(raw) : null;
                        if (payload != null) {
                            String origin = xf.getParentFile() != null ? xf.getParentFile().getName() : "spc";
                            if (xfbinContainsNdp3Model(payload)) {
                                bodyBytesBySlot.put(spec.slotKey, payload);
                                bodyNameBySlot.put(spec.slotKey, stem);
                                bodyOriginBySlot.put(spec.slotKey, origin);
                                break;
                            } else if (!bodyFallbackBytesBySlot.containsKey(spec.slotKey)) {
                                bodyFallbackBytesBySlot.put(spec.slotKey, payload);
                                bodyFallbackNameBySlot.put(spec.slotKey, stem);
                                bodyFallbackOriginBySlot.put(spec.slotKey, origin);
                            }
                        }
                    }
                }
            }

            // 2) Scan .cpk archives recursively (includes extensionless cpk1/data1 detected via "CPK " magic)
            List<File> cpks = collectCpkFiles(gameDir);
            if (cpks.isEmpty() && bodyBytesBySlot.isEmpty()) {
                log.append("Tidak ditemukan arsip CPK / spc/*.xfbin di ").append(gameDir.getName()).append(".\n");
                appendFolderDiagnostic(gameDir, log);
            } else if (!cpks.isEmpty()) {
                log.append("CPK ditemukan: ").append(cpks.size()).append(" file");
                int listMax = Math.min(cpks.size(), 6);
                log.append(" (");
                for (int i = 0; i < listMax; i++) {
                    if (i > 0) log.append(", ");
                    log.append(relativeLabel(gameDir, cpks.get(i)));
                }
                if (cpks.size() > listMax) log.append(", ...");
                log.append(")\n");
            }

            for (File cpkFile : cpks) {
                boolean needAnyBody = bodyBytesBySlot.size() < pendingSlots.size();
                boolean needAnyMot = motBytesBySlot.size() < pendingSlots.size();
                if (!needAnyBody && !needAnyMot) break;
                collectFromCpk(
                        gameDir, cpkFile, stemToSlot, motStemToSlot, pendingSlots,
                        bodyBytesBySlot, bodyNameBySlot, bodyOriginBySlot,
                        bodyFallbackBytesBySlot, bodyFallbackNameBySlot, bodyFallbackOriginBySlot,
                        motBytesBySlot, motNameBySlot, log
                );
            }

            // 3) Convert each matched character body + battle-idle animation -> rigged .glb
            for (IconicSlotSpec spec : ICONIC_SLOTS) {
                if (!pendingSlots.contains(spec.slotKey)) continue;
                byte[] bodyBytes = bodyBytesBySlot.remove(spec.slotKey);
                String bodyName = bodyNameBySlot.get(spec.slotKey);
                String origin = bodyOriginBySlot.get(spec.slotKey);
                if (bodyBytes == null) {
                    bodyBytes = bodyFallbackBytesBySlot.remove(spec.slotKey);
                    bodyName = bodyFallbackNameBySlot.get(spec.slotKey);
                    origin = bodyFallbackOriginBySlot.get(spec.slotKey);
                } else {
                    bodyFallbackBytesBySlot.remove(spec.slotKey);
                }
                byte[] motBytes = motBytesBySlot.remove(spec.slotKey);
                String motName = motNameBySlot.get(spec.slotKey);

                if (bodyBytes != null && bodyName != null) {
                    if (tryConvertAndSave(ctx, spec, bodyName, origin, bodyBytes, motName, motBytes, log)) {
                        pendingSlots.remove(spec.slotKey);
                        extracted++;
                        if (callback != null) callback.onSlotUpdated(spec.slotKey, bodyName);
                    }
                }
            }

            prefs.edit().putString(PREF_CPK_DONE_FOLDER, gameFolderPath).apply();

            if (extracted == 0 && log.length() == 0) {
                log.append("Karakter ikonik tidak ditemukan di arsip CPK folder ini.\n");
                appendFolderDiagnostic(gameDir, log);
            }
        } catch (Throwable t) {
            log.append("Error CPK: ").append(t.getMessage());
        } finally {
            saveLog(ctx, log.toString());
            running = false;
        }

        if (callback != null) {
            callback.onFinished(extracted, log.toString());
        }
    }

    private static void saveLog(Context ctx, String msg) {
        PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                .putString(PREF_CPK_LAST_LOG, msg != null && !msg.isEmpty() ? msg : "Selesai.")
                .apply();
    }

    private static boolean shouldSkipSubdir(String dirName) {
        String low = dirName.toLowerCase(Locale.ROOT);
        return low.equals("savedata") || low.equals("save") || low.equals("_commonredist")
                || low.equals("redist") || low.equals("directx") || low.equals("movie")
                || low.equals("sound") || low.equals("bgm") || low.equals("voice");
    }

    private static void collectLooseXfbinFiles(File dir, int depth, Map<String, File> out) {
        if (dir == null || depth > 5 || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                if (!shouldSkipSubdir(f.getName())) {
                    collectLooseXfbinFiles(f, depth + 1, out);
                }
            } else if (f.isFile()) {
                String low = f.getName().toLowerCase(Locale.ROOT);
                if (low.endsWith(".xfbin") && !out.containsKey(low)) {
                    out.put(low, f);
                }
            }
        }
    }

    private static boolean isKnownNonCpkExtension(String lowName) {
        String[] skipExts = {
                ".exe", ".dll", ".ini", ".txt", ".log", ".bat", ".cmd", ".ps1", ".reg",
                ".png", ".jpg", ".jpeg", ".bmp", ".webp", ".dds", ".tga",
                ".s", ".sav", ".awb", ".acb", ".hca", ".adx", ".usm", ".bik", ".wem", ".mp4", ".wav", ".ogg",
                ".zip", ".rar", ".7z", ".tmp", ".naruto_bak", ".xfbin"
        };
        for (String ext : skipExts) {
            if (lowName.endsWith(ext)) return true;
        }
        return false;
    }

    private static boolean hasCpkMagic(File f) {
        if (f == null || !f.isFile() || f.length() < 64) return false;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] hdr = new byte[4];
            if (fis.read(hdr) != 4) return false;
            return hdr[0] == 'C' && hdr[1] == 'P' && hdr[2] == 'K' && hdr[3] == ' ';
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isCpkCandidateFile(File f, String lowName) {
        if (lowName.contains("sound") || lowName.contains("bgm") || lowName.contains("voice") || lowName.contains("movie")) {
            return false;
        }
        if (isKnownNonCpkExtension(lowName)) return false;
        if (lowName.endsWith(".cpk")) return true;
        int dot = lowName.lastIndexOf('.');
        if (dot >= 0) {
            String ext = lowName.substring(dot + 1);
            if (ext.startsWith("cpk") && ext.length() <= 6) {
                boolean digits = true;
                for (int i = 3; i < ext.length(); i++) {
                    if (!Character.isDigit(ext.charAt(i))) {
                        digits = false;
                        break;
                    }
                }
                if (digits) return true;
            }
        }
        // Fallback: detect extensionless CPKs such as "cpk1", "data_cpk1", "data1" via "CPK " 4-byte magic
        return f.length() >= 4096 && hasCpkMagic(f);
    }

    private static int getCpkPathPriority(File file) {
        String p = file.getAbsolutePath().replace('\\', '/').toLowerCase(Locale.ROOT);
        String n = file.getName().toLowerCase(Locale.ROOT);
        if (p.contains("/data/patch/")) return 0;
        if (p.contains("/patch/")) return 1;
        if (p.contains("/data/sim/") || p.contains("/sim/")) return 2;
        if (p.contains("/data/launch/")) return 3;
        if (p.contains("/launch/")) return 4;
        if (n.contains("spc")) return 5;
        if (n.contains("data1") || n.contains("cpk1")) return 6;
        if (n.contains("data")) return 7;
        return 8;
    }

    private static int extractPatchNumber(File file) {
        String p = file.getParentFile() != null ? file.getParentFile().getName() : "";
        try {
            return Integer.parseInt(p.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static List<File> collectCpkFiles(File gameDir) {
        List<File> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        collectCpkFilesRecursive(gameDir, 0, seen, out);
        out.sort((a, b) -> {
            int pa = getCpkPathPriority(a);
            int pb = getCpkPathPriority(b);
            if (pa != pb) return Integer.compare(pa, pb);
            if (pa <= 1) {
                int na = extractPatchNumber(a);
                int nb = extractPatchNumber(b);
                if (na != nb) return Integer.compare(nb, na);
            }
            return a.getName().compareToIgnoreCase(b.getName());
        });
        return out;
    }

    private static void collectCpkFilesRecursive(File dir, int depth, Set<String> seen, List<File> out) {
        if (dir == null || depth > 6 || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                if (!shouldSkipSubdir(f.getName())) {
                    collectCpkFilesRecursive(f, depth + 1, seen, out);
                }
            } else if (f.isFile()) {
                String low = f.getName().toLowerCase(Locale.ROOT);
                if (!isCpkCandidateFile(f, low)) continue;
                if (seen.add(f.getAbsolutePath())) {
                    out.add(f);
                }
            }
        }
    }

    private static String relativeLabel(File root, File target) {
        String rp = root.getAbsolutePath();
        String tp = target.getAbsolutePath();
        if (tp.startsWith(rp)) {
            String rel = tp.substring(rp.length());
            if (rel.startsWith("/") || rel.startsWith("\\")) rel = rel.substring(1);
            return rel;
        }
        return target.getName();
    }

    private static void appendFolderDiagnostic(File gameDir, StringBuilder log) {
        File[] top = gameDir.listFiles();
        if (top == null) {
            log.append("Isi folder tidak dapat dibaca (periksa izin penyimpanan).");
            return;
        }
        Arrays.sort(top, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        log.append("Isi ").append(gameDir.getName()).append(": ");
        int limit = Math.min(top.length, 10);
        for (int i = 0; i < limit; i++) {
            if (i > 0) log.append(", ");
            log.append(top[i].getName()).append(top[i].isDirectory() ? "/" : "");
        }
        if (top.length > limit) {
            log.append(" (+").append(top.length - limit).append(" lainnya)");
        }
        File dataDir = new File(gameDir, "data");
        if (dataDir.isDirectory()) {
            File[] sub = dataDir.listFiles();
            if (sub != null && sub.length > 0) {
                Arrays.sort(sub, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                log.append("\nIsi data/: ");
                int sLim = Math.min(sub.length, 10);
                for (int i = 0; i < sLim; i++) {
                    if (i > 0) log.append(", ");
                    log.append(sub[i].getName()).append(sub[i].isDirectory() ? "/" : "");
                }
            }
        }
    }

    // ==================== CRI .CPK + @UTF + CRILAYLA ====================

    private static void collectFromCpk(
            File gameDir,
            File cpkFile,
            Map<String, IconicSlotSpec> stemToSlot,
            Map<String, IconicSlotSpec> motStemToSlot,
            Set<String> pendingSlots,
            Map<String, byte[]> bodyBytesBySlot,
            Map<String, String> bodyNameBySlot,
            Map<String, String> bodyOriginBySlot,
            Map<String, byte[]> bodyFallbackBytesBySlot,
            Map<String, String> bodyFallbackNameBySlot,
            Map<String, String> bodyFallbackOriginBySlot,
            Map<String, byte[]> motBytesBySlot,
            Map<String, String> motNameBySlot,
            StringBuilder log
    ) {
        try (RandomAccessFile raf = new RandomAccessFile(cpkFile, "r")) {
            if (raf.length() < 32) return;
            byte[] magic = new byte[4];
            raf.readFully(magic);
            if (!"CPK ".equals(new String(magic, StandardCharsets.US_ASCII))) {
                return;
            }

            byte[] cpkUtf = readUtfPacket(raf);
            if (cpkUtf == null) return;
            List<Map<String, Object>> hdrRows = parseUtfTable(cpkUtf);
            if (hdrRows.isEmpty()) return;

            Map<String, Object> hdr = hdrRows.get(0);
            long tocOffset = asLong(hdr.get("TocOffset"), -1L);
            long contentOffset = asLong(hdr.get("ContentOffset"), -1L);
            if (tocOffset == -1L || tocOffset <= 0 || tocOffset >= raf.length()) {
                return;
            }

            long addOffset = (contentOffset <= 0L)
                    ? tocOffset
                    : (Long.compareUnsigned(contentOffset, tocOffset) < 0 ? contentOffset : tocOffset);

            raf.seek(tocOffset);
            byte[] tocMagic = new byte[4];
            raf.readFully(tocMagic);
            if (!"TOC ".equals(new String(tocMagic, StandardCharsets.US_ASCII))) {
                return;
            }
            byte[] tocUtf = readUtfPacket(raf);
            if (tocUtf == null) return;
            List<Map<String, Object>> tocRows = parseUtfTable(tocUtf);

            Map<String, TocMatch> bestBodyMatches = new LinkedHashMap<>();
            Map<String, TocMatch> bestMotMatches = new LinkedHashMap<>();

            for (Map<String, Object> row : tocRows) {
                String fileName = asString(row.get("FileName"));
                if (fileName.isEmpty()) continue;
                String baseName = new File(fileName).getName().toLowerCase(Locale.ROOT);
                String dirName = asString(row.get("DirName")).toLowerCase(Locale.ROOT);
                if (!dirName.isEmpty() && !dirName.contains("spc") && dirName.contains("eff")) continue;

                long fileSize = asLong(row.get("FileSize"), 0L);
                long extractSize = asLong(row.get("ExtractSize"), fileSize);
                long fileOffset = asLong(row.get("FileOffset"), -1L);
                if (fileOffset < 0 || fileSize <= 32 || fileSize > 24 * 1024 * 1024) continue;

                long resolvedAbsOffset = resolveCpkEntryOffset(raf, fileOffset, fileSize, addOffset, contentOffset, tocOffset);
                if (resolvedAbsOffset < 0 || resolvedAbsOffset + fileSize > raf.length()) continue;

                IconicSlotSpec bodySpec = stemToSlot.get(baseName);
                if (bodySpec != null && pendingSlots.contains(bodySpec.slotKey)
                        && !bodyBytesBySlot.containsKey(bodySpec.slotKey)) {
                    int prio = 99;
                    for (int i = 0; i < bodySpec.candidateFileStems.length; i++) {
                        if (bodySpec.candidateFileStems[i].equalsIgnoreCase(baseName)) {
                            prio = i;
                            break;
                        }
                    }
                    TocMatch prev = bestBodyMatches.get(bodySpec.slotKey);
                    if (prev == null || prio < prev.priority) {
                        bestBodyMatches.put(bodySpec.slotKey,
                                new TocMatch(bodySpec, baseName, resolvedAbsOffset, (int) fileSize, (int) extractSize, prio));
                    }
                }

                IconicSlotSpec motSpec = motStemToSlot.get(baseName);
                if (motSpec != null && pendingSlots.contains(motSpec.slotKey)
                        && !motBytesBySlot.containsKey(motSpec.slotKey)) {
                    int prio = baseName.contains("mot1") ? 0 : (baseName.contains("mot0") ? 1 : 2);
                    TocMatch prev = bestMotMatches.get(motSpec.slotKey);
                    if (prev == null || prio < prev.priority) {
                        bestMotMatches.put(motSpec.slotKey,
                                new TocMatch(motSpec, baseName, resolvedAbsOffset, (int) fileSize, (int) extractSize, prio));
                    }
                }
            }

            String originLabel = relativeLabel(gameDir, cpkFile);
            for (TocMatch m : bestBodyMatches.values()) {
                byte[] payload = readAndUnwrapCpkEntry(raf, m);
                if (payload != null) {
                    if (xfbinContainsNdp3Model(payload)) {
                        bodyBytesBySlot.put(m.spec.slotKey, payload);
                        bodyNameBySlot.put(m.spec.slotKey, m.fileName);
                        bodyOriginBySlot.put(m.spec.slotKey, originLabel);
                    } else if (!bodyFallbackBytesBySlot.containsKey(m.spec.slotKey)) {
                        // Keep patch/material-only .xfbin only as diagnostic fallback so later CPKs can provide real NDP3 mesh
                        bodyFallbackBytesBySlot.put(m.spec.slotKey, payload);
                        bodyFallbackNameBySlot.put(m.spec.slotKey, m.fileName);
                        bodyFallbackOriginBySlot.put(m.spec.slotKey, originLabel);
                    }
                }
            }
            for (TocMatch m : bestMotMatches.values()) {
                byte[] payload = readAndUnwrapCpkEntry(raf, m);
                if (payload != null) {
                    motBytesBySlot.put(m.spec.slotKey, payload);
                    motNameBySlot.put(m.spec.slotKey, m.fileName);
                }
            }
        } catch (Throwable t) {
            log.append(cpkFile.getName()).append(": ").append(t.getMessage()).append("\n");
        }
    }

    private static long resolveCpkEntryOffset(
            RandomAccessFile raf,
            long fileOffset,
            long fileSize,
            long primaryAddOffset,
            long contentOffset,
            long tocOffset
    ) {
        long[] bases = {primaryAddOffset, contentOffset, tocOffset, 0L};
        long firstInBounds = -1L;
        byte[] head = new byte[4];
        try {
            long len = raf.length();
            for (long base : bases) {
                if (base < 0) continue;
                long abs = fileOffset + base;
                if (abs < 0 || abs + 4 > len || abs + fileSize > len) continue;
                if (firstInBounds < 0) firstInBounds = abs;
                raf.seek(abs);
                raf.readFully(head);
                if (isKnownXfbinOrCc2Magic(head)) {
                    return abs;
                }
            }
        } catch (Exception ignored) {
        }
        return firstInBounds;
    }

    private static boolean isKnownXfbinOrCc2Magic(byte[] hdr) {
        if (hdr == null || hdr.length < 4) return false;
        int b0 = hdr[0] & 0xFF;
        int b1 = hdr[1] & 0xFF;
        int b2 = hdr[2] & 0xFF;
        int b3 = hdr[3] & 0xFF;
        // "NUCC" or "CRIL" plaintext
        if (b0 == 'N' && b1 == 'U' && b2 == 'C' && b3 == 'C') return true;
        if (b0 == 'C' && b1 == 'R' && b2 == 'I' && b3 == 'L') return true;
        // CC2 Storm 4 Xorshift128 first dword 0x0C789DCC (LE: CC 9D 78 0C):
        // "CRIL" ^ 0x0C789DCC => 8F CF 31 40
        // "NUCC" ^ 0x0C789DCC => 82 C8 3B 4F
        if (b0 == 0x8F && b1 == 0xCF && b2 == 0x31 && b3 == 0x40) return true;
        return b0 == 0x82 && b1 == 0xC8 && b2 == 0x3B && b3 == 0x4F;
    }

    private static byte[] readAndUnwrapCpkEntry(RandomAccessFile raf, TocMatch m) throws Exception {
        byte[] raw = new byte[m.fileSize];
        raf.seek(m.absOffset);
        raf.readFully(raw);

        boolean cc2Encrypted = isCc2EncryptedMagic(raw);
        if (cc2Encrypted) {
            decryptCc2Xorshift128(raw);
        }

        // Guard against CRI CPK TOC FileSize under-report on CRILAYLA entries
        if (raw.length >= 16 && "CRILAYLA".equals(new String(raw, 0, 8, StandardCharsets.US_ASCII))) {
            ByteBuffer hdr = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            int uncompHeaderOff = hdr.getInt(12);
            if (uncompHeaderOff > 0 && uncompHeaderOff <= 32 * 1024 * 1024) {
                int neededLen = uncompHeaderOff + 0x10 + 0x100;
                if (neededLen > raw.length && m.absOffset + neededLen <= raf.length()) {
                    raw = new byte[neededLen];
                    raf.seek(m.absOffset);
                    raf.readFully(raw);
                    if (cc2Encrypted) {
                        decryptCc2Xorshift128(raw);
                    }
                }
            }
        }
        return maybeDecompressCrilayla(raw);
    }

    private static byte[] unwrapCc2Payload(byte[] raw) {
        if (raw == null || raw.length < 16) return raw;
        byte[] work = raw;
        if (isCc2EncryptedMagic(work)) {
            work = Arrays.copyOf(raw, raw.length);
            decryptCc2Xorshift128(work);
        }
        return maybeDecompressCrilayla(work);
    }

    private static boolean isCc2EncryptedMagic(byte[] data) {
        if (data == null || data.length < 4) return false;
        int b0 = data[0] & 0xFF;
        int b1 = data[1] & 0xFF;
        int b2 = data[2] & 0xFF;
        int b3 = data[3] & 0xFF;
        // Encrypted "CRIL" (0x8FCF3140), "NUCC" (0x82C83B4F), "<?xm" (0xF0A20061), or PNG (0x45CD364B)
        return (b0 == 0x8F && b1 == 0xCF && b2 == 0x31 && b3 == 0x40)
                || (b0 == 0x82 && b1 == 0xC8 && b2 == 0x3B && b3 == 0x4F)
                || (b0 == 0xF0 && b1 == 0xA2 && b2 == 0x00 && b3 == 0x61)
                || (b0 == 0x45 && b1 == 0xCD && b2 == 0x36 && b3 == 0x4B);
    }

    /**
     * Decrypts CyberConnect2 (Naruto Storm 4 / CC2) CPK file payloads using
     * Marsaglia Xorshift128 seeded with (0x154F048D, 0x02B3D1CD, 0x43A3D2F9, 0x617E9602).
     */
    private static void decryptCc2Xorshift128(byte[] data) {
        int x = 0x154F048D;
        int y = 0x02B3D1CD;
        int z = 0x43A3D2F9;
        int w = 0x617E9602;
        int len = data.length;
        for (int pos = 0; pos < len; pos += 4) {
            int t = x ^ (x << 11);
            x = y;
            y = z;
            z = w;
            w = w ^ (w >>> 19) ^ t ^ (t >>> 8);
            data[pos] ^= (byte) (w & 0xFF);
            if (pos + 1 < len) data[pos + 1] ^= (byte) ((w >>> 8) & 0xFF);
            if (pos + 2 < len) data[pos + 2] ^= (byte) ((w >>> 16) & 0xFF);
            if (pos + 3 < len) data[pos + 3] ^= (byte) ((w >>> 24) & 0xFF);
        }
    }

    private static boolean xfbinContainsNdp3Model(byte[] xfbin) {
        if (xfbin == null || xfbin.length < 64) return false;
        if (xfbin[0] != 'N' || xfbin[1] != 'U' || xfbin[2] != 'C' || xfbin[3] != 'C') return false;
        return indexOfAsciiFrom(xfbin, "NDP3", 64) >= 0;
    }

    private static final class TocMatch {
        final IconicSlotSpec spec;
        final String fileName;
        final long absOffset;
        final int fileSize;
        final int extractSize;
        final int priority;

        TocMatch(IconicSlotSpec spec, String fileName, long absOffset, int fileSize, int extractSize, int priority) {
            this.spec = spec;
            this.fileName = fileName;
            this.absOffset = absOffset;
            this.fileSize = fileSize;
            this.extractSize = extractSize;
            this.priority = priority;
        }
    }

    private static byte[] readUtfPacket(RandomAccessFile raf) throws Exception {
        byte[] hdr = new byte[12];
        raf.readFully(hdr);
        ByteBuffer bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN);
        bb.getInt(); // unk1
        long utfSize = bb.getLong();
        if (utfSize < 32 || utfSize > 48 * 1024 * 1024) return null;
        byte[] packet = new byte[(int) utfSize];
        raf.readFully(packet);
        if (!(packet[0] == '@' && packet[1] == 'U' && packet[2] == 'T' && packet[3] == 'F')) {
            int m = 0x0000655f;
            int t = 0x00004115;
            for (int i = 0; i < packet.length; i++) {
                packet[i] = (byte) (packet[i] ^ (m & 0xff));
                m *= t;
            }
        }
        if (!(packet[0] == '@' && packet[1] == 'U' && packet[2] == 'T' && packet[3] == 'F')) {
            return null;
        }
        return packet;
    }

    private static List<Map<String, Object>> parseUtfTable(byte[] utf) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (utf.length < 32) return out;
        ByteBuffer bb = ByteBuffer.wrap(utf).order(ByteOrder.BIG_ENDIAN);
        int magic = bb.getInt();
        if (magic != 0x40555446) return out; // @UTF

        bb.getInt(); // tableSize
        int rowsOffset = bb.getInt() + 8;
        int stringsOffset = bb.getInt() + 8;
        int dataOffset = bb.getInt() + 8;
        bb.getInt(); // tableName
        int numColumns = bb.getShort() & 0xFFFF;
        int rowLength = bb.getShort() & 0xFFFF;
        int numRows = bb.getInt();

        int[] colFlags = new int[numColumns];
        String[] colNames = new String[numColumns];
        Object[] colConstants = new Object[numColumns];

        for (int i = 0; i < numColumns; i++) {
            if (!bb.hasRemaining()) return out;
            int flags = bb.get() & 0xFF;
            if (flags == 0 && bb.remaining() >= 4) {
                bb.position(bb.position() + 3);
                flags = bb.get() & 0xFF;
            }
            colFlags[i] = flags;
            if ((flags & 0x10) != 0 && bb.remaining() >= 4) {
                int nameOff = bb.getInt();
                colNames[i] = readCString(utf, stringsOffset + nameOff);
            } else {
                colNames[i] = "col_" + i;
            }
            if ((flags & 0x20) != 0) {
                colConstants[i] = readUtfTypedValue(bb, flags & 0x0F, utf, stringsOffset, dataOffset);
            }
        }

        for (int r = 0; r < numRows; r++) {
            int rowStart = rowsOffset + r * rowLength;
            if (rowStart < 0 || rowStart > utf.length) break;
            bb.position(rowStart);
            Map<String, Object> rowMap = new HashMap<>(numColumns * 2);
            for (int c = 0; c < numColumns; c++) {
                int flags = colFlags[c];
                int type = flags & 0x0F;
                if ((flags & 0x40) != 0) {
                    rowMap.put(colNames[c], readUtfTypedValue(bb, type, utf, stringsOffset, dataOffset));
                } else if ((flags & 0x20) != 0) {
                    rowMap.put(colNames[c], colConstants[c]);
                } else {
                    rowMap.put(colNames[c], null);
                }
            }
            out.add(rowMap);
        }
        return out;
    }

    private static Object readUtfTypedValue(ByteBuffer bb, int type, byte[] utf, int stringsOffset, int dataOffset) {
        switch (type) {
            case 0:
            case 1:
                return bb.remaining() >= 1 ? (bb.get() & 0xFF) : 0;
            case 2:
            case 3:
                return bb.remaining() >= 2 ? (bb.getShort() & 0xFFFF) : 0;
            case 4:
            case 5:
                return bb.remaining() >= 4 ? (bb.getInt() & 0xFFFFFFFFL) : 0L;
            case 6:
            case 7:
                return bb.remaining() >= 8 ? bb.getLong() : 0L;
            case 8:
                return bb.remaining() >= 4 ? bb.getFloat() : 0f;
            case 9:
                return bb.remaining() >= 8 ? bb.getDouble() : 0.0;
            case 0xA:
                return bb.remaining() >= 4 ? readCString(utf, stringsOffset + bb.getInt()) : "";
            case 0xB: {
                if (bb.remaining() < 8) return null;
                int pos = dataOffset + bb.getInt();
                int len = bb.getInt();
                if (pos >= 0 && len >= 0 && pos + len <= utf.length) {
                    return Arrays.copyOfRange(utf, pos, pos + len);
                }
                return null;
            }
            case 0xC: {
                if (bb.remaining() >= 16) {
                    bb.position(bb.position() + 16);
                }
                return null;
            }
            default:
                return null;
        }
    }

    private static byte[] maybeDecompressCrilayla(byte[] input) {
        if (input == null || input.length < 16) return input;
        String sig = new String(input, 0, 8, StandardCharsets.US_ASCII);
        if (!"CRILAYLA".equals(sig)) return input;

        ByteBuffer bb = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
        int uncompressedSize = bb.getInt(8);
        int uncompressedHeaderOffset = bb.getInt(12);
        if (uncompressedSize <= 0 || uncompressedSize > 64 * 1024 * 1024) return null;
        if (uncompressedHeaderOffset < 0 || uncompressedHeaderOffset + 0x10 + 0x100 > input.length) return null;

        byte[] result = new byte[uncompressedSize + 0x100];
        System.arraycopy(input, uncompressedHeaderOffset + 0x10, result, 0, 0x100);

        int[] inputOffset = {uncompressedHeaderOffset + 0x10 - 1};
        int[] bitPool = {0};
        int[] bitsLeft = {0};
        int outputEnd = 0x100 + uncompressedSize - 1;
        int bytesOutput = 0;
        final int[] vleLens = {2, 3, 5, 8};

        while (bytesOutput < uncompressedSize) {
            if (getNextBits(input, inputOffset, bitPool, bitsLeft, 1) > 0) {
                int backOffset = outputEnd - bytesOutput + getNextBits(input, inputOffset, bitPool, bitsLeft, 13) + 3;
                int backLen = 3;
                int vleLevel;
                for (vleLevel = 0; vleLevel < vleLens.length; vleLevel++) {
                    int lvl = getNextBits(input, inputOffset, bitPool, bitsLeft, vleLens[vleLevel]);
                    backLen += lvl;
                    if (lvl != ((1 << vleLens[vleLevel]) - 1)) break;
                }
                if (vleLevel == vleLens.length) {
                    int lvl;
                    do {
                        lvl = getNextBits(input, inputOffset, bitPool, bitsLeft, 8);
                        backLen += lvl;
                    } while (lvl == 255);
                }
                for (int i = 0; i < backLen && bytesOutput < uncompressedSize; i++) {
                    if (backOffset < 0 || backOffset >= result.length) return null;
                    result[outputEnd - bytesOutput] = result[backOffset--];
                    bytesOutput++;
                }
            } else {
                result[outputEnd - bytesOutput] = (byte) getNextBits(input, inputOffset, bitPool, bitsLeft, 8);
                bytesOutput++;
            }
        }
        return result;
    }

    private static int getNextBits(byte[] input, int[] offsetP, int[] bitPoolP, int[] bitsLeftP, int bitCount) {
        int outBits = 0;
        int produced = 0;
        while (produced < bitCount) {
            if (bitsLeftP[0] == 0) {
                if (offsetP[0] < 0) return 0;
                bitPoolP[0] = input[offsetP[0]] & 0xFF;
                bitsLeftP[0] = 8;
                offsetP[0]--;
            }
            int round = Math.min(bitsLeftP[0], bitCount - produced);
            outBits <<= round;
            outBits |= (bitPoolP[0] >> (bitsLeftP[0] - round)) & ((1 << round) - 1);
            bitsLeftP[0] -= round;
            produced += round;
        }
        return outBits;
    }

    // ==================== XFBIN (NUCC -> NDP3 + NTP3) ====================

    private static final class ConvertResult {
        byte[] glbBytes;
        int meshCount;
        int boneCount;
        String animTag = "";
        String failReason = "";
    }

    private static boolean tryConvertAndSave(
            Context ctx,
            IconicSlotSpec spec,
            String sourceName,
            String originCpk,
            byte[] xfbinBytes,
            String motSourceName,
            byte[] motXfbinBytes,
            StringBuilder log
    ) {
        try {
            ConvertResult res = convertXfbinToGlb(xfbinBytes, motXfbinBytes);
            if (res == null || res.glbBytes == null || res.glbBytes.length < 64) {
                String why = (res != null && res.failReason != null && !res.failReason.isEmpty())
                        ? res.failReason
                        : "mesh kosong";
                log.append(spec.displayChar).append(" (").append(sourceName).append("): ").append(why).append("\n");
                return false;
            }
            File outFile = getCpkCacheFile(ctx, spec.slotKey);
            File tmp = new File(outFile.getParentFile(), spec.slotKey + ".glb.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(res.glbBytes);
            }
            if (outFile.exists()) outFile.delete();
            if (!tmp.renameTo(outFile)) {
                return false;
            }
            String srcLabel = spec.displayChar + " (" + sourceName + (res.animTag.isEmpty() ? "" : " · " + res.animTag) + ")";
            PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                    .putString(PREF_CPK_SRC_PREFIX + spec.slotKey, srcLabel)
                    .apply();
            log.append("OK: ").append(spec.displayChar).append(" <- ").append(sourceName);
            if (originCpk != null && !originCpk.isEmpty()) log.append(" [").append(originCpk).append("]");
            log.append(" · ").append(res.boneCount).append(" tulang · ").append(res.animTag);
            if (motSourceName != null && !motSourceName.isEmpty()) {
                log.append(" (").append(motSourceName).append(")");
            }
            log.append(" · ").append(res.glbBytes.length / 1024).append(" KB\n");
            return true;
        } catch (Throwable t) {
            log.append(spec.displayChar).append(" (").append(sourceName).append(") gagal: ")
                    .append(t.getMessage()).append("\n");
            return false;
        }
    }

    private static final class ChunkDef {
        final String type;
        final String name;
        ChunkDef(String type, String name) {
            this.type = type;
            this.name = name;
        }
    }

    private static final class ParsedTexture {
        byte[] pngBytes;
    }

    private static final class ParsedMaterial {
        final List<Integer> firstTexChunkGlobals = new ArrayList<>();
    }

    private static final class ParsedCoord {
        float[] pos = {0, 0, 0};
        float[] rotDeg = {0, 0, 0};
        float[] scale = {1, 1, 1};
    }

    private static final class ParsedClump {
        int[] coordParents = new int[0];
        int[] coordGlobals = new int[0];
        float[][] worldMatrices;
    }

    private static final class ParsedModelChunk {
        String name;
        byte[] ndp3Bytes;
        int clumpGlobal = -1;
        int meshBoneIndex = -1;
        int[] materialGlobals = new int[0];
    }

    private static ConvertResult failResult(String reason) {
        ConvertResult r = new ConvertResult();
        r.failReason = reason;
        return r;
    }

    private static String describeHeaderHex(byte[] buf) {
        if (buf == null || buf.length < 4) return "len=" + (buf == null ? 0 : buf.length);
        return String.format(Locale.US, "%02X%02X%02X%02X (%dKB)",
                buf[0] & 0xFF, buf[1] & 0xFF, buf[2] & 0xFF, buf[3] & 0xFF, buf.length / 1024);
    }

    private static ConvertResult convertXfbinToGlb(byte[] xfbin, byte[] motXfbin) throws Exception {
        if (xfbin == null || xfbin.length < 64) return failResult("data terlalu pendek");
        ByteBuffer br = ByteBuffer.wrap(xfbin).order(ByteOrder.BIG_ENDIAN);
        byte[] magic = new byte[4];
        br.get(magic);
        if (!"NUCC".equals(new String(magic, StandardCharsets.US_ASCII))) {
            return failResult("bukan NUCC [" + describeHeaderHex(xfbin) + "]");
        }
        br.getInt(); // nuccId
        br.position(br.position() + 8);
        br.getInt(); // chunkTableSize
        br.getInt(); // minPageSize
        br.getShort(); // nuccId2
        br.getShort(); // unk

        int chunkTypeCount = br.getInt();
        br.getInt(); // chunkTypeSize
        int filePathCount = br.getInt();
        br.getInt(); // filePathSize
        int chunkNameCount = br.getInt();
        br.getInt(); // chunkNameSize
        int chunkMapCount = br.getInt();
        br.getInt(); // chunkMapSize
        int chunkMapIndicesCount = br.getInt();
        int chunkMapRefsCount = br.getInt();

        String[] chunkTypes = new String[chunkTypeCount];
        for (int i = 0; i < chunkTypeCount; i++) chunkTypes[i] = readNtString(br);
        for (int i = 0; i < filePathCount; i++) readNtString(br); // skip filePaths
        String[] chunkNames = new String[chunkNameCount];
        for (int i = 0; i < chunkNameCount; i++) chunkNames[i] = readNtString(br);

        int align = (4 - (br.position() & 3)) & 3;
        br.position(br.position() + align);

        ChunkDef[] chunkDefs = new ChunkDef[chunkMapCount];
        for (int i = 0; i < chunkMapCount; i++) {
            int tIdx = br.getInt();
            br.getInt(); // fIdx
            int nIdx = br.getInt();
            String t = (tIdx >= 0 && tIdx < chunkTypes.length) ? chunkTypes[tIdx] : "";
            String n = (nIdx >= 0 && nIdx < chunkNames.length) ? chunkNames[nIdx] : "";
            chunkDefs[i] = new ChunkDef(t, n);
        }
        br.position(br.position() + chunkMapRefsCount * 8);

        int[] chunkMapIndices = new int[chunkMapIndicesCount];
        for (int i = 0; i < chunkMapIndicesCount; i++) {
            chunkMapIndices[i] = br.getInt();
        }

        Map<Integer, ParsedTexture> texByGlobal = new HashMap<>();
        Map<Integer, ParsedMaterial> matByGlobal = new HashMap<>();
        Map<Integer, ParsedCoord> coordByGlobal = new HashMap<>();
        Map<Integer, ParsedClump> clumpByGlobal = new HashMap<>();
        List<ParsedModelChunk> models = new ArrayList<>();

        int curPageStart = 0;
        while (br.remaining() >= 12) {
            int chunkSize = br.getInt();
            int localMapIdx = br.getInt();
            int nuccId = br.getShort() & 0xFFFF;
            br.getShort(); // unk
            if (chunkSize < 0 || chunkSize > br.remaining()) break;
            byte[] data = new byte[chunkSize];
            br.get(data);

            int pageIdxPos = curPageStart + localMapIdx;
            if (pageIdxPos < 0 || pageIdxPos >= chunkMapIndices.length) continue;
            int globalIdx = chunkMapIndices[pageIdxPos];
            if (globalIdx < 0 || globalIdx >= chunkDefs.length) continue;
            ChunkDef def = chunkDefs[globalIdx];

            if ("nuccChunkPage".equalsIgnoreCase(def.type)) {
                if (data.length >= 8) {
                    ByteBuffer pb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
                    int pageSize = pb.getInt();
                    pb.getInt(); // refSize
                    curPageStart += Math.max(0, pageSize);
                }
            } else if ("nuccChunkTexture".equalsIgnoreCase(def.type)) {
                ParsedTexture pt = parseTextureChunk(data);
                if (pt != null) texByGlobal.put(globalIdx, pt);
            } else if ("nuccChunkMaterial".equalsIgnoreCase(def.type)) {
                ParsedMaterial pm = parseMaterialChunk(data, chunkMapIndices, curPageStart);
                if (pm != null) matByGlobal.put(globalIdx, pm);
            } else if ("nuccChunkCoord".equalsIgnoreCase(def.type)) {
                ParsedCoord pc = parseCoordChunk(data);
                if (pc != null) coordByGlobal.put(globalIdx, pc);
            } else if ("nuccChunkClump".equalsIgnoreCase(def.type)) {
                ParsedClump cl = parseClumpChunk(data, chunkMapIndices, curPageStart);
                if (cl != null) clumpByGlobal.put(globalIdx, cl);
            } else if ("nuccChunkModel".equalsIgnoreCase(def.type)) {
                ParsedModelChunk mdl = parseModelChunk(def.name, nuccId, data, chunkMapIndices, curPageStart);
                if (mdl != null) models.add(mdl);
            }
        }

        if (models.isEmpty()) {
            return failResult("NUCC 0 nuccChunkModel (" + (xfbin.length / 1024) + "KB)");
        }

        // Compute world matrices for each Clump's bone hierarchy
        ParsedClump primaryClump = null;
        for (ParsedClump cl : clumpByGlobal.values()) {
            computeClumpMatrices(cl, coordByGlobal);
            if (primaryClump == null || cl.coordGlobals.length > primaryClump.coordGlobals.length) {
                primaryClump = cl;
            }
        }

        List<NarutoAnmGlbHelper.RigNode> skeleton = new ArrayList<>();
        if (primaryClump != null && primaryClump.coordGlobals.length > 0 && primaryClump.coordGlobals.length <= 512) {
            for (int i = 0; i < primaryClump.coordGlobals.length; i++) {
                NarutoAnmGlbHelper.RigNode rn = new NarutoAnmGlbHelper.RigNode();
                rn.index = i;
                int gIdx = primaryClump.coordGlobals[i];
                rn.name = (gIdx >= 0 && gIdx < chunkDefs.length) ? chunkDefs[gIdx].name : ("bone_" + i);
                int pIdx = primaryClump.coordParents[i];
                rn.parentIndex = (pIdx >= 0 && pIdx < i) ? pIdx : -1;
                ParsedCoord c = coordByGlobal.get(gIdx);
                if (c != null) {
                    System.arraycopy(c.pos, 0, rn.pos, 0, 3);
                    System.arraycopy(c.rotDeg, 0, rn.rotDeg, 0, 3);
                    System.arraycopy(c.scale, 0, rn.scale, 0, 3);
                    rn.localQuat = NarutoAnmGlbHelper.eulerDegZYXToQuat(c.rotDeg[0], c.rotDeg[1], c.rotDeg[2]);
                }
                if (primaryClump.worldMatrices != null && i < primaryClump.worldMatrices.length) {
                    System.arraycopy(primaryClump.worldMatrices[i], 0, rn.worldMatrix, 0, 16);
                } else {
                    android.opengl.Matrix.setIdentityM(rn.worldMatrix, 0);
                }
                skeleton.add(rn);
            }
        }

        List<byte[]> pngTextures = new ArrayList<>();
        Map<Integer, Integer> globalTexToPngIdx = new HashMap<>();
        List<NarutoAnmGlbHelper.SkinnedPrimitive> primitives = new ArrayList<>();

        for (ParsedModelChunk mdl : models) {
            if (mdl.name != null) {
                String low = mdl.name.toLowerCase(Locale.ROOT);
                if (low.contains("outline") || low.endsWith("_out") || low.contains("shadow")) {
                    continue;
                }
            }
            float[] rigidMatrix = null;
            if (mdl.meshBoneIndex >= 0) {
                ParsedClump cl = clumpByGlobal.get(mdl.clumpGlobal);
                if (cl != null && cl.worldMatrices != null && mdl.meshBoneIndex < cl.worldMatrices.length) {
                    rigidMatrix = cl.worldMatrices[mdl.meshBoneIndex];
                }
            }

            int[] matPngIdx = new int[Math.max(1, mdl.materialGlobals.length)];
            Arrays.fill(matPngIdx, -1);
            for (int mi = 0; mi < mdl.materialGlobals.length; mi++) {
                ParsedMaterial mat = matByGlobal.get(mdl.materialGlobals[mi]);
                if (mat == null) continue;
                for (int texGlobal : mat.firstTexChunkGlobals) {
                    if (texByGlobal.containsKey(texGlobal)) {
                        Integer existing = globalTexToPngIdx.get(texGlobal);
                        if (existing == null) {
                            existing = pngTextures.size();
                            pngTextures.add(texByGlobal.get(texGlobal).pngBytes);
                            globalTexToPngIdx.put(texGlobal, existing);
                        }
                        matPngIdx[mi] = existing;
                        break;
                    }
                }
            }

            parseNdp3IntoPrimitives(mdl.ndp3Bytes, rigidMatrix, mdl.meshBoneIndex, skeleton.size(), matPngIdx, primitives);
        }

        if (primitives.isEmpty()) {
            return failResult("mesh kosong (" + models.size() + " NDP3, 0 prim)");
        }

        // Decode battle idle ("wait") animation from *mot*.xfbin or embedded nuccChunkAnm, else procedural skeletal idle
        NarutoAnmGlbHelper.DecodedAnimation anim = null;
        if (motXfbin != null) {
            anim = NarutoAnmGlbHelper.extractWaitAnimationFromXfbin(motXfbin, skeleton);
        }
        if (anim == null) {
            anim = NarutoAnmGlbHelper.extractWaitAnimationFromXfbin(xfbin, skeleton);
        }
        if (anim == null) {
            anim = NarutoAnmGlbHelper.buildProceduralBattleIdle(skeleton);
        }

        byte[] glb = NarutoAnmGlbHelper.buildSkinnedAnimatedGlb(primitives, pngTextures, skeleton, anim);
        ConvertResult res = new ConvertResult();
        res.glbBytes = glb;
        res.meshCount = primitives.size();
        res.boneCount = skeleton.size();
        res.animTag = anim.sourceLabel;
        return res;
    }

    private static int resolveLocal(int[] chunkMapIndices, int pageStart, int localIdx) {
        int pos = pageStart + localIdx;
        if (pos >= 0 && pos < chunkMapIndices.length) {
            return chunkMapIndices[pos];
        }
        return -1;
    }

    private static ParsedTexture parseTextureChunk(byte[] data) {
        int ntpStart = indexOfAscii(data, "NTP3");
        if (ntpStart < 0 || ntpStart + 16 >= data.length) return null;
        ByteBuffer bb = ByteBuffer.wrap(data, ntpStart, data.length - ntpStart).order(ByteOrder.BIG_ENDIAN);
        bb.position(4);
        int version = bb.getShort() & 0xFFFF;
        int texCount = bb.getShort() & 0xFFFF;
        if (texCount < 1) return null;
        bb.getInt();
        bb.getInt();

        int texHeaderStart = bb.position();
        if (bb.remaining() < 48) return null;
        bb.getInt(); // totalSize
        bb.getInt();
        int dataSize = bb.getInt();
        int headerSize = bb.getShort() & 0xFFFF;
        bb.getShort();
        bb.get();
        int mipCount = bb.get() & 0xFF;
        bb.get();
        int pixelFormat = bb.get() & 0xFF;
        int width = bb.getShort() & 0xFFFF;
        int height = bb.getShort() & 0xFFFF;
        bb.getInt();
        int cubeMapFormat = bb.getInt();
        boolean isCube = (cubeMapFormat & 0x200) != 0;

        bb.position(bb.position() + 16);
        if (isCube && bb.remaining() >= 16) {
            bb.position(bb.position() + 16);
        }
        int mip0Size = dataSize;
        if (mipCount > 1 && bb.remaining() >= mipCount * 4) {
            mip0Size = bb.getInt();
            for (int m = 1; m < mipCount; m++) bb.getInt();
            int rel = bb.position() - texHeaderStart;
            int pad = (16 - (rel & 15)) & 15;
            if (bb.remaining() >= pad) bb.position(bb.position() + pad);
        }

        // Locate GIDX marker inside NTP3 entry header cleanly (handles both eXt+GIDX and GIDX-only headers)
        int gidxRel = indexOfAsciiFrom(data, "GIDX", ntpStart + texHeaderStart);
        int headerAbsEnd = (headerSize > 0 && ntpStart + texHeaderStart + headerSize <= data.length)
                ? (ntpStart + texHeaderStart + headerSize)
                : -1;
        if (gidxRel >= 0 && gidxRel + 16 <= data.length && (headerAbsEnd < 0 || gidxRel < headerAbsEnd + 32)) {
            bb.position(gidxRel - ntpStart + 16);
        } else if (headerAbsEnd >= 0) {
            bb.position(headerAbsEnd - ntpStart);
        } else {
            if (bb.remaining() < 0x20) return null;
            bb.position(bb.position() + 0x20);
        }

        int readLen = Math.min(mip0Size > 0 ? mip0Size : dataSize, bb.remaining());
        if (readLen <= 0 || width <= 0 || height <= 0 || width > 4096 || height > 4096) return null;
        byte[] rawPixels = new byte[readLen];
        bb.get(rawPixels);

        int[] argb = decodeNutPixelsToArgb(rawPixels, width, height, pixelFormat);
        if (argb == null) return null;

        Bitmap bmp = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
        int maxDim = Math.max(width, height);
        if (maxDim > 256) {
            float scale = 256f / maxDim;
            int nw = Math.max(4, Math.round(width * scale));
            int nh = Math.max(4, Math.round(height * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true);
            bmp.recycle();
            bmp = scaled;
        }
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.PNG, 90, pngOut);
        bmp.recycle();

        ParsedTexture pt = new ParsedTexture();
        pt.pngBytes = pngOut.toByteArray();
        return pt;
    }

    private static ParsedMaterial parseMaterialChunk(byte[] data, int[] chunkMapIndices, int pageStart) {
        if (data.length < 16) return null;
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        int groupCount = bb.getShort() & 0xFFFF;
        bb.get(); // field02 / alpha
        bb.get();
        bb.getFloat(); // field04 / glare
        int format = bb.getInt();
        int floatCount = 0;
        if ((format & 0x40) != 0) floatCount += 1;
        if ((format & 0x20) != 0) floatCount += 1;
        if ((format & 0x10) != 0) floatCount += 2;
        if ((format & 0x08) != 0) floatCount += 4;
        if ((format & 0x04) != 0) floatCount += 4;
        if ((format & 0x02) != 0) floatCount += 4;
        if ((format & 0x01) != 0) floatCount += 4;
        if (bb.remaining() < floatCount * 4) return null;
        bb.position(bb.position() + floatCount * 4);

        ParsedMaterial pm = new ParsedMaterial();
        for (int g = 0; g < groupCount && bb.remaining() >= 8; g++) {
            int texCount = bb.getShort() & 0xFFFF;
            bb.getShort();
            bb.getInt(); // unk
            for (int t = 0; t < texCount && bb.remaining() >= 4; t++) {
                int localTex = bb.getInt();
                int globalTex = resolveLocal(chunkMapIndices, pageStart, localTex);
                if (globalTex >= 0) pm.firstTexChunkGlobals.add(globalTex);
            }
        }
        return pm;
    }

    private static ParsedCoord parseCoordChunk(byte[] data) {
        if (data.length < 36) return null;
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        ParsedCoord c = new ParsedCoord();
        c.pos[0] = bb.getFloat() * 0.01f;
        c.pos[1] = bb.getFloat() * 0.01f;
        c.pos[2] = bb.getFloat() * 0.01f;
        c.rotDeg[0] = bb.getFloat();
        c.rotDeg[1] = bb.getFloat();
        c.rotDeg[2] = bb.getFloat();
        c.scale[0] = bb.getFloat();
        c.scale[1] = bb.getFloat();
        c.scale[2] = bb.getFloat();
        return c;
    }

    private static ParsedClump parseClumpChunk(byte[] data, int[] chunkMapIndices, int pageStart) {
        if (data.length < 12) return null;
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        bb.getInt(); // field00
        int coordCount = bb.getShort() & 0xFFFF;
        bb.getShort(); // coordFlags
        if (coordCount > 4096 || bb.remaining() < coordCount * 6) return null;
        ParsedClump cl = new ParsedClump();
        cl.coordParents = new int[coordCount];
        for (int i = 0; i < coordCount; i++) {
            cl.coordParents[i] = bb.getShort();
        }
        cl.coordGlobals = new int[coordCount];
        for (int i = 0; i < coordCount; i++) {
            cl.coordGlobals[i] = resolveLocal(chunkMapIndices, pageStart, bb.getInt());
        }
        return cl;
    }

    private static void computeClumpMatrices(ParsedClump cl, Map<Integer, ParsedCoord> coords) {
        int n = cl.coordGlobals.length;
        cl.worldMatrices = new float[n][16];
        for (int i = 0; i < n; i++) {
            float[] local = new float[16];
            android.opengl.Matrix.setIdentityM(local, 0);
            ParsedCoord c = coords.get(cl.coordGlobals[i]);
            if (c != null) {
                android.opengl.Matrix.translateM(local, 0, c.pos[0], c.pos[1], c.pos[2]);
                android.opengl.Matrix.rotateM(local, 0, c.rotDeg[2], 0f, 0f, 1f);
                android.opengl.Matrix.rotateM(local, 0, c.rotDeg[1], 0f, 1f, 0f);
                android.opengl.Matrix.rotateM(local, 0, c.rotDeg[0], 1f, 0f, 0f);
                android.opengl.Matrix.scaleM(local, 0, c.scale[0], c.scale[1], c.scale[2]);
            }
            int parent = cl.coordParents[i];
            if (parent >= 0 && parent < i) {
                android.opengl.Matrix.multiplyMM(cl.worldMatrices[i], 0, cl.worldMatrices[parent], 0, local, 0);
            } else {
                System.arraycopy(local, 0, cl.worldMatrices[i], 0, 16);
            }
        }
    }

    private static ParsedModelChunk parseModelChunk(String name, int nuccVersion, byte[] data, int[] chunkMapIndices, int pageStart) {
        int nudStart = indexOfAscii(data, "NDP3");
        if (nudStart < 16 || nudStart + 0x30 > data.length) return null;

        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        int nudSize = bb.getInt(nudStart + 4);
        if (nudSize <= 0x30 || nudStart + nudSize > data.length) return null;

        if (bb.remaining() < 16) return null;
        bb.getShort(); // field00
        bb.getShort(); // riggingFlag
        int attributes = bb.getShort() & 0xFFFF;
        bb.getShort(); // renderLayer + lightModeID
        if (nuccVersion > 0x73 && !(nuccVersion > 0x73 && nuccVersion < 0x76)) {
            if (bb.remaining() >= 4) bb.getInt(); // lightCategoryFlag in Storm 4 (0x79)
        }
        int clumpLocal = bb.remaining() >= 4 ? bb.getInt() : -1;
        if (bb.remaining() >= 4) bb.getInt(); // hitIndex

        if ((attributes & 0x04) != 0 && bb.position() + 24 <= nudStart) {
            bb.position(bb.position() + 24); // optional boundingBox
        }

        int meshBoneIndex = -1;
        if (bb.position() + 8 <= nudStart && bb.getInt(nudStart - 4) == nudSize) {
            int cand = bb.getInt(nudStart - 8);
            if (cand >= 0 && cand < 4096) meshBoneIndex = cand;
        } else if (bb.position() + 4 <= nudStart) {
            int nextInt = bb.getInt();
            if (nextInt != nudSize && nextInt >= 0 && nextInt < 4096) {
                meshBoneIndex = nextInt;
            }
        }

        ParsedModelChunk mdl = new ParsedModelChunk();
        mdl.name = name;
        mdl.clumpGlobal = resolveLocal(chunkMapIndices, pageStart, clumpLocal);
        mdl.meshBoneIndex = meshBoneIndex;
        mdl.ndp3Bytes = Arrays.copyOfRange(data, nudStart, nudStart + nudSize);

        int afterNud = nudStart + nudSize;
        if (afterNud + 2 <= data.length) {
            bb.position(afterNud);
            int matCount = bb.getShort() & 0xFFFF;
            if (matCount <= 64 && bb.remaining() >= matCount * 4) {
                mdl.materialGlobals = new int[matCount];
                for (int i = 0; i < matCount; i++) {
                    mdl.materialGlobals[i] = resolveLocal(chunkMapIndices, pageStart, bb.getInt());
                }
            }
        }
        return mdl;
    }

    private static void parseNdp3IntoPrimitives(
            byte[] ndp,
            float[] rigidMatrix,
            int meshBoneIndex,
            int skeletonSize,
            int[] matPngIndices,
            List<NarutoAnmGlbHelper.SkinnedPrimitive> out
    ) {
        if (ndp == null || ndp.length < 0x30) return;
        ByteBuffer bb = ByteBuffer.wrap(ndp).order(ByteOrder.BIG_ENDIAN);
        byte[] magic = new byte[4];
        bb.get(magic);
        if (!"NDP3".equals(new String(magic, StandardCharsets.US_ASCII))) return;

        bb.getInt(); // fileSize
        bb.getShort(); // version
        int meshGroupCount = bb.getShort() & 0xFFFF;
        bb.getShort(); // boneStart
        bb.getShort(); // boneEnd
        int polyClumpStart = bb.getInt() + 0x30;
        int polyClumpSize = bb.getInt();
        int vertClumpStart = polyClumpStart + polyClumpSize;
        int vertClumpSize = bb.getInt();
        int vertAddClumpStart = vertClumpStart + vertClumpSize;
        int vertAddClumpSize = bb.getInt();
        int nameStart = vertAddClumpStart + vertAddClumpSize;
        bb.position(0x30);

        if (meshGroupCount <= 0 || meshGroupCount > 512) return;

        int[] groupMeshCount = new int[meshGroupCount];
        String[] groupNames = new String[meshGroupCount];
        int[] groupSingleBinds = new int[meshGroupCount];
        for (int g = 0; g < meshGroupCount; g++) {
            if (bb.remaining() < 0x30) return;
            bb.position(bb.position() + 32); // boundingSphere (8 floats)
            int gNameOff = bb.getInt();
            groupNames[g] = (nameStart + gNameOff < ndp.length) ? readCString(ndp, nameStart + gNameOff) : "";
            bb.getShort(); // unk
            bb.getShort(); // boneFlags
            groupSingleBinds[g] = bb.getShort(); // singleBind
            groupMeshCount[g] = bb.getShort() & 0xFFFF;
            bb.getInt(); // positionb
        }

        for (int g = 0; g < meshGroupCount; g++) {
            String gLow = groupNames[g].toLowerCase(Locale.ROOT);
            boolean skipGroup = gLow.contains("outline") || gLow.endsWith("_out") || gLow.contains("shadow");
            int mCount = groupMeshCount[g];
            for (int m = 0; m < mCount; m++) {
                if (bb.remaining() < 0x30) return;
                int mStart = bb.position();
                int mPolyStart = bb.getInt() + polyClumpStart;
                int mVertStart = bb.getInt() + vertClumpStart;
                int mVertAddStart = bb.getInt() + vertAddClumpStart;
                int vertexCount = bb.getShort() & 0xFFFF;
                int vertexSize = bb.get() & 0xFF;
                int uvSize = bb.get() & 0xFF;
                int[] texProps = {bb.getInt(), bb.getInt(), bb.getInt(), bb.getInt()};
                int faceCount = bb.getShort() & 0xFFFF;
                bb.get(); // faceSize
                int faceFlag = bb.get() & 0xFF;
                bb.position(mStart + 0x30);

                if (skipGroup || vertexCount == 0 || faceCount < 3) continue;

                boolean skipOutlineMat = false;
                if (texProps[0] > 0 && texProps[0] + 24 <= ndp.length) {
                    int cullMode = bb.getShort(texProps[0] + 18) & 0xFFFF;
                    if (cullMode == 0x04) skipOutlineMat = true;
                }
                if (skipOutlineMat) continue;

                if (mPolyStart < 0 || mPolyStart + faceCount * 2 > ndp.length) continue;
                int[] rawFaces = new int[faceCount];
                ByteBuffer fb = ByteBuffer.wrap(ndp, mPolyStart, faceCount * 2).order(ByteOrder.BIG_ENDIAN);
                for (int i = 0; i < faceCount; i++) {
                    rawFaces[i] = fb.getShort() & 0xFFFF;
                }
                int[] tris = (faceFlag == 0x40)
                        ? decodeTriangleList(rawFaces, vertexCount)
                        : decodeTriangleStrips(rawFaces, vertexCount);
                if (tris.length < 3) continue;

                int boneType = vertexSize & 0xF0;
                int vertexType = vertexSize & 0x0F;
                int uvCount = uvSize >> 4;
                int uvType = uvSize & 0x0F;

                float[] pos = new float[vertexCount * 3];
                float[] nrm = new float[vertexCount * 3];
                float[] uvs = new float[vertexCount * 2];
                int[] joints = skeletonSize > 0 ? new int[vertexCount * 4] : null;
                float[] weights = skeletonSize > 0 ? new float[vertexCount * 4] : null;

                if (boneType > 0) {
                    if (mVertStart < 0 || mVertStart >= ndp.length) continue;
                    ByteBuffer uvb = ByteBuffer.wrap(ndp).order(ByteOrder.BIG_ENDIAN);
                    uvb.position(mVertStart);
                    for (int i = 0; i < vertexCount; i++) {
                        if (uvType == 2 && uvb.remaining() >= 4) {
                            uvb.position(uvb.position() + 4);
                        } else if (uvType == 4 && uvb.remaining() >= 8) {
                            uvb.position(uvb.position() + 8);
                        }
                        for (int u = 0; u < uvCount && uvb.remaining() >= 4; u++) {
                            float uu = halfToFloat(uvb.getShort());
                            float vv = halfToFloat(uvb.getShort());
                            if (u == 0) {
                                uvs[i * 2] = uu;
                                uvs[i * 2 + 1] = vv;
                            }
                        }
                    }
                    if (mVertAddStart < 0 || mVertAddStart >= ndp.length) continue;
                    if (!readNudVertices(ndp, mVertAddStart, vertexCount, vertexType, boneType, uvSize, skeletonSize, pos, nrm, null, joints, weights)) {
                        continue;
                    }
                } else {
                    if (mVertStart < 0 || mVertStart >= ndp.length) continue;
                    if (!readNudVertices(ndp, mVertStart, vertexCount, vertexType, 0, uvSize, skeletonSize, pos, nrm, uvs, null, null)) {
                        continue;
                    }
                    if (joints != null && weights != null) {
                        int bindBone = (meshBoneIndex >= 0 && meshBoneIndex < skeletonSize)
                                ? meshBoneIndex
                                : ((groupSingleBinds[g] >= 0 && groupSingleBinds[g] < skeletonSize) ? groupSingleBinds[g] : 0);
                        for (int v = 0; v < vertexCount; v++) {
                            joints[v * 4] = bindBone;
                            weights[v * 4] = 1.0f;
                        }
                    }
                }

                // Scale CC2 cm -> meters; if rigid without skin, bake rigidMatrix
                float[] tmpIn = new float[4];
                float[] tmpOut = new float[4];
                for (int i = 0; i < vertexCount; i++) {
                    float px = Float.isFinite(pos[i * 3]) ? pos[i * 3] * 0.01f : 0f;
                    float py = Float.isFinite(pos[i * 3 + 1]) ? pos[i * 3 + 1] * 0.01f : 0f;
                    float pz = Float.isFinite(pos[i * 3 + 2]) ? pos[i * 3 + 2] * 0.01f : 0f;
                    if (boneType == 0 && rigidMatrix != null && skeletonSize == 0) {
                        tmpIn[0] = px; tmpIn[1] = py; tmpIn[2] = pz; tmpIn[3] = 1f;
                        android.opengl.Matrix.multiplyMV(tmpOut, 0, rigidMatrix, 0, tmpIn, 0);
                        px = Float.isFinite(tmpOut[0]) ? tmpOut[0] : px;
                        py = Float.isFinite(tmpOut[1]) ? tmpOut[1] : py;
                        pz = Float.isFinite(tmpOut[2]) ? tmpOut[2] : pz;
                    }
                    pos[i * 3] = px;
                    pos[i * 3 + 1] = py;
                    pos[i * 3 + 2] = pz;
                }

                if (vertexType == 0) {
                    computeSmoothNormals(pos, tris, nrm);
                } else {
                    for (int i = 0; i < vertexCount; i++) {
                        float nx = nrm[i * 3], ny = nrm[i * 3 + 1], nz = nrm[i * 3 + 2];
                        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                        if (len > 1e-5f) {
                            nrm[i * 3] = nx / len;
                            nrm[i * 3 + 1] = ny / len;
                            nrm[i * 3 + 2] = nz / len;
                        } else {
                            nrm[i * 3] = 0f;
                            nrm[i * 3 + 1] = 1f;
                            nrm[i * 3 + 2] = 0f;
                        }
                    }
                }

                NarutoAnmGlbHelper.SkinnedPrimitive prim = new NarutoAnmGlbHelper.SkinnedPrimitive();
                prim.positions = pos;
                prim.normals = nrm;
                prim.uvs = uvs;
                prim.joints = joints;
                prim.weights = weights;
                prim.indices = tris;
                if (matPngIndices.length > 0) {
                    int pngIdx = (m < matPngIndices.length) ? matPngIndices[m] : matPngIndices[0];
                    prim.texturePngIndex = pngIdx;
                }
                out.add(prim);
            }
        }
    }

    private static boolean readNudVertices(
            byte[] ndp,
            int startOffset,
            int vertexCount,
            int vertexType,
            int boneType,
            int uvSize,
            int skeletonSize,
            float[] outPos,
            float[] outNrm,
            float[] outUv,
            int[] outJoints,
            float[] outWeights
    ) {
        ByteBuffer vb = ByteBuffer.wrap(ndp).order(ByteOrder.BIG_ENDIAN);
        vb.position(startOffset);
        int uvCount = uvSize >> 4;

        for (int i = 0; i < vertexCount; i++) {
            if (vb.remaining() < 12) return false;
            outPos[i * 3] = vb.getFloat();
            outPos[i * 3 + 1] = vb.getFloat();
            outPos[i * 3 + 2] = vb.getFloat();

            switch (vertexType) {
                case 0: // NoNormals
                    if (vb.remaining() < 4) return false;
                    vb.getFloat();
                    break;
                case 1: // NormalsFloat
                    if (vb.remaining() < 20) return false;
                    vb.getFloat();
                    outNrm[i * 3] = vb.getFloat();
                    outNrm[i * 3 + 1] = vb.getFloat();
                    outNrm[i * 3 + 2] = vb.getFloat();
                    vb.getFloat();
                    break;
                case 2: // Unknown (pos + 3 nrm + 1 + 9 floats)
                    if (vb.remaining() < 52) return false;
                    outNrm[i * 3] = vb.getFloat();
                    outNrm[i * 3 + 1] = vb.getFloat();
                    outNrm[i * 3 + 2] = vb.getFloat();
                    vb.position(vb.position() + 40);
                    break;
                case 3: // NormalsTanBiTanFloat
                    if (vb.remaining() < 52) return false;
                    vb.getFloat();
                    outNrm[i * 3] = vb.getFloat();
                    outNrm[i * 3 + 1] = vb.getFloat();
                    outNrm[i * 3 + 2] = vb.getFloat();
                    vb.position(vb.position() + 36);
                    break;
                case 6: // NormalsHalfFloat
                    if (vb.remaining() < 8) return false;
                    outNrm[i * 3] = halfToFloat(vb.getShort());
                    outNrm[i * 3 + 1] = halfToFloat(vb.getShort());
                    outNrm[i * 3 + 2] = halfToFloat(vb.getShort());
                    vb.getShort();
                    break;
                case 7: // NormalsTanBiTanHalfFloat
                    if (vb.remaining() < 24) return false;
                    outNrm[i * 3] = halfToFloat(vb.getShort());
                    outNrm[i * 3 + 1] = halfToFloat(vb.getShort());
                    outNrm[i * 3 + 2] = halfToFloat(vb.getShort());
                    vb.position(vb.position() + 18);
                    break;
                default:
                    return false;
            }

            if (boneType == 0) {
                if (uvSize >= 18) {
                    if (vb.remaining() < 4) return false;
                    vb.getInt(); // color
                }
                for (int u = 0; u < uvCount; u++) {
                    if (vb.remaining() < 4) return false;
                    float uu = halfToFloat(vb.getShort());
                    float vv = halfToFloat(vb.getShort());
                    if (u == 0 && outUv != null) {
                        outUv[i * 2] = uu;
                        outUv[i * 2 + 1] = vv;
                    }
                }
            } else {
                int[] bIds = new int[4];
                float[] bWts = new float[4];
                if (boneType == 0x10) {
                    if (vb.remaining() < 32) return false;
                    for (int k = 0; k < 4; k++) bIds[k] = vb.getInt();
                    for (int k = 0; k < 4; k++) bWts[k] = vb.getFloat();
                } else if (boneType == 0x20) {
                    if (vb.remaining() < 16) return false;
                    for (int k = 0; k < 4; k++) bIds[k] = vb.getShort() & 0xFFFF;
                    for (int k = 0; k < 4; k++) bWts[k] = halfToFloat(vb.getShort());
                } else if (boneType == 0x40) {
                    if (vb.remaining() < 8) return false;
                    for (int k = 0; k < 4; k++) bIds[k] = vb.get() & 0xFF;
                    for (int k = 0; k < 4; k++) bWts[k] = (vb.get() & 0xFF) / 255.0f;
                } else {
                    return false;
                }

                if (outJoints != null && outWeights != null && skeletonSize > 0) {
                    float sum = 0f;
                    for (int k = 0; k < 4; k++) {
                        int j = (bIds[k] >= 0 && bIds[k] < skeletonSize) ? bIds[k] : 0;
                        float w = (Float.isFinite(bWts[k]) && bWts[k] > 0f && bIds[k] >= 0 && bIds[k] < skeletonSize)
                                ? bWts[k] : 0f;
                        outJoints[i * 4 + k] = j;
                        outWeights[i * 4 + k] = w;
                        sum += w;
                    }
                    if (sum > 1e-5f) {
                        for (int k = 0; k < 4; k++) outWeights[i * 4 + k] /= sum;
                    } else {
                        outJoints[i * 4] = 0;
                        outWeights[i * 4] = 1.0f;
                    }
                }
            }
        }
        return true;
    }

    private static int[] decodeTriangleStrips(int[] raw, int vertexCount) {
        List<Integer> tris = new ArrayList<>(raw.length * 2);
        int stripStart = 0;
        for (int pos = 0; pos <= raw.length; pos++) {
            boolean isEnd = (pos == raw.length) || (raw[pos] == 0xFFFF);
            if (!isEnd) continue;
            int len = pos - stripStart;
            if (len >= 3) {
                for (int i = 0; i < len - 2; i++) {
                    int a = raw[stripStart + i];
                    int b = (i % 2 == 0) ? raw[stripStart + i + 1] : raw[stripStart + i + 2];
                    int c = (i % 2 == 0) ? raw[stripStart + i + 2] : raw[stripStart + i + 1];
                    if (a < vertexCount && b < vertexCount && c < vertexCount && a != b && b != c && a != c) {
                        tris.add(a);
                        tris.add(b);
                        tris.add(c);
                    }
                }
            }
            stripStart = pos + 1;
        }
        int[] out = new int[tris.size()];
        for (int i = 0; i < tris.size(); i++) out[i] = tris.get(i);
        return out;
    }

    private static int[] decodeTriangleList(int[] raw, int vertexCount) {
        List<Integer> tris = new ArrayList<>(raw.length);
        for (int i = 0; i + 2 < raw.length; i += 3) {
            int a = raw[i], b = raw[i + 1], c = raw[i + 2];
            if (a < vertexCount && b < vertexCount && c < vertexCount && a != b && b != c && a != c) {
                tris.add(a);
                tris.add(b);
                tris.add(c);
            }
        }
        int[] out = new int[tris.size()];
        for (int i = 0; i < tris.size(); i++) out[i] = tris.get(i);
        return out;
    }

    private static void computeSmoothNormals(float[] pos, int[] tris, float[] outNrm) {
        for (int i = 0; i + 2 < tris.length; i += 3) {
            int i0 = tris[i] * 3, i1 = tris[i + 1] * 3, i2 = tris[i + 2] * 3;
            float ux = pos[i1] - pos[i0], uy = pos[i1 + 1] - pos[i0 + 1], uz = pos[i1 + 2] - pos[i0 + 2];
            float vx = pos[i2] - pos[i0], vy = pos[i2 + 1] - pos[i0 + 1], vz = pos[i2 + 2] - pos[i0 + 2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            outNrm[i0] += nx; outNrm[i0 + 1] += ny; outNrm[i0 + 2] += nz;
            outNrm[i1] += nx; outNrm[i1 + 1] += ny; outNrm[i1 + 2] += nz;
            outNrm[i2] += nx; outNrm[i2 + 1] += ny; outNrm[i2 + 2] += nz;
        }
        for (int i = 0; i < outNrm.length; i += 3) {
            float len = (float) Math.sqrt(outNrm[i] * outNrm[i] + outNrm[i + 1] * outNrm[i + 1] + outNrm[i + 2] * outNrm[i + 2]);
            if (len > 1e-5f) {
                outNrm[i] /= len; outNrm[i + 1] /= len; outNrm[i + 2] /= len;
            } else {
                outNrm[i] = 0f; outNrm[i + 1] = 1f; outNrm[i + 2] = 0f;
            }
        }
    }

    // ==================== DDS / NUT PIXEL DECODER ====================

    private static int[] decodeNutPixelsToArgb(byte[] data, int w, int h, int pixelFormat) {
        switch (pixelFormat) {
            case 0: // DXT1
                return decodeDxt1(data, w, h);
            case 1: // DXT3
                return decodeDxt3(data, w, h);
            case 2: // DXT5
                return decodeDxt5(data, w, h);
            case 14:
            case 17: // R8G8B8A8
                return decodeRgba8888(data, w, h);
            case 8: // B5G6R5
                return decodeRgb565(data, w, h);
            default:
                return decodeDxt5(data, w, h);
        }
    }

    private static int[] decodeDxt1(byte[] data, int w, int h) {
        int[] out = new int[w * h];
        int bw = Math.max(1, (w + 3) / 4);
        int bh = Math.max(1, (h + 3) / 4);
        int off = 0;
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                if (off + 8 > data.length) return out;
                int c0 = (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
                int c1 = (data[off + 2] & 0xFF) | ((data[off + 3] & 0xFF) << 8);
                int[] pal = buildDxtColorPalette(c0, c1, c0 <= c1);
                int bits = (data[off + 4] & 0xFF)
                        | ((data[off + 5] & 0xFF) << 8)
                        | ((data[off + 6] & 0xFF) << 16)
                        | ((data[off + 7] & 0xFF) << 24);
                off += 8;
                for (int py = 0; py < 4; py++) {
                    for (int px = 0; px < 4; px++) {
                        int x = bx * 4 + px;
                        int y = by * 4 + py;
                        int idx = (bits >>> ((py * 4 + px) * 2)) & 0x03;
                        if (x < w && y < h) out[y * w + x] = pal[idx];
                    }
                }
            }
        }
        return out;
    }

    private static int[] decodeDxt3(byte[] data, int w, int h) {
        int[] out = new int[w * h];
        int bw = Math.max(1, (w + 3) / 4);
        int bh = Math.max(1, (h + 3) / 4);
        int off = 0;
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                if (off + 16 > data.length) return out;
                int c0 = (data[off + 8] & 0xFF) | ((data[off + 9] & 0xFF) << 8);
                int c1 = (data[off + 10] & 0xFF) | ((data[off + 11] & 0xFF) << 8);
                int[] pal = buildDxtColorPalette(c0, c1, false);
                int bits = (data[off + 12] & 0xFF)
                        | ((data[off + 13] & 0xFF) << 8)
                        | ((data[off + 14] & 0xFF) << 16)
                        | ((data[off + 15] & 0xFF) << 24);
                for (int py = 0; py < 4; py++) {
                    int rowAlpha = (data[off + py * 2] & 0xFF) | ((data[off + py * 2 + 1] & 0xFF) << 8);
                    for (int px = 0; px < 4; px++) {
                        int a = ((rowAlpha >>> (px * 4)) & 0x0F) * 17;
                        int x = bx * 4 + px;
                        int y = by * 4 + py;
                        int idx = (bits >>> ((py * 4 + px) * 2)) & 0x03;
                        if (x < w && y < h) {
                            out[y * w + x] = (a << 24) | (pal[idx] & 0x00FFFFFF);
                        }
                    }
                }
                off += 16;
            }
        }
        return out;
    }

    private static int[] decodeDxt5(byte[] data, int w, int h) {
        int[] out = new int[w * h];
        int bw = Math.max(1, (w + 3) / 4);
        int bh = Math.max(1, (h + 3) / 4);
        int off = 0;
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                if (off + 16 > data.length) return out;
                int a0 = data[off] & 0xFF;
                int a1 = data[off + 1] & 0xFF;
                int[] aPal = new int[8];
                aPal[0] = a0;
                aPal[1] = a1;
                if (a0 > a1) {
                    for (int i = 1; i <= 6; i++) aPal[1 + i] = ((7 - i) * a0 + i * a1) / 7;
                } else {
                    for (int i = 1; i <= 4; i++) aPal[1 + i] = ((5 - i) * a0 + i * a1) / 5;
                    aPal[6] = 0;
                    aPal[7] = 255;
                }
                long aBits = 0;
                for (int i = 0; i < 6; i++) {
                    aBits |= ((long) (data[off + 2 + i] & 0xFF)) << (i * 8);
                }

                int c0 = (data[off + 8] & 0xFF) | ((data[off + 9] & 0xFF) << 8);
                int c1 = (data[off + 10] & 0xFF) | ((data[off + 11] & 0xFF) << 8);
                int[] pal = buildDxtColorPalette(c0, c1, false);
                int bits = (data[off + 12] & 0xFF)
                        | ((data[off + 13] & 0xFF) << 8)
                        | ((data[off + 14] & 0xFF) << 16)
                        | ((data[off + 15] & 0xFF) << 24);
                off += 16;

                for (int py = 0; py < 4; py++) {
                    for (int px = 0; px < 4; px++) {
                        int p = py * 4 + px;
                        int a = aPal[(int) ((aBits >>> (p * 3)) & 0x07)];
                        int idx = (bits >>> (p * 2)) & 0x03;
                        int x = bx * 4 + px;
                        int y = by * 4 + py;
                        if (x < w && y < h) {
                            out[y * w + x] = (a << 24) | (pal[idx] & 0x00FFFFFF);
                        }
                    }
                }
            }
        }
        return out;
    }

    private static int[] decodeRgba8888(byte[] data, int w, int h) {
        int[] out = new int[w * h];
        for (int i = 0; i < out.length && i * 4 + 3 < data.length; i++) {
            int r = data[i * 4] & 0xFF;
            int g = data[i * 4 + 1] & 0xFF;
            int b = data[i * 4 + 2] & 0xFF;
            int a = data[i * 4 + 3] & 0xFF;
            out[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    private static int[] decodeRgb565(byte[] data, int w, int h) {
        int[] out = new int[w * h];
        for (int i = 0; i < out.length && i * 2 + 1 < data.length; i++) {
            int v = (data[i * 2] & 0xFF) | ((data[i * 2 + 1] & 0xFF) << 8);
            int r = ((v >> 11) & 0x1F) * 255 / 31;
            int g = ((v >> 5) & 0x3F) * 255 / 63;
            int b = (v & 0x1F) * 255 / 31;
            out[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    private static int[] buildDxtColorPalette(int c0, int c1, boolean alphaPunch) {
        int r0 = ((c0 >> 11) & 0x1F) * 255 / 31;
        int g0 = ((c0 >> 5) & 0x3F) * 255 / 63;
        int b0 = (c0 & 0x1F) * 255 / 31;
        int r1 = ((c1 >> 11) & 0x1F) * 255 / 31;
        int g1 = ((c1 >> 5) & 0x3F) * 255 / 63;
        int b1 = (c1 & 0x1F) * 255 / 31;

        int[] p = new int[4];
        p[0] = 0xFF000000 | (r0 << 16) | (g0 << 8) | b0;
        p[1] = 0xFF000000 | (r1 << 16) | (g1 << 8) | b1;
        if (!alphaPunch) {
            p[2] = 0xFF000000 | (((2 * r0 + r1) / 3) << 16) | (((2 * g0 + g1) / 3) << 8) | ((2 * b0 + b1) / 3);
            p[3] = 0xFF000000 | (((r0 + 2 * r1) / 3) << 16) | (((g0 + 2 * g1) / 3) << 8) | ((b0 + 2 * b1) / 3);
        } else {
            p[2] = 0xFF000000 | (((r0 + r1) / 2) << 16) | (((g0 + g1) / 2) << 8) | ((b0 + b1) / 2);
            p[3] = 0x00000000;
        }
        return p;
    }

    // ==================== HELPERS ====================

    private static int indexOfAscii(byte[] data, String ascii) {
        return indexOfAsciiFrom(data, ascii, 0);
    }

    private static int indexOfAsciiFrom(byte[] data, String ascii, int fromIndex) {
        byte[] pat = ascii.getBytes(StandardCharsets.US_ASCII);
        int start = Math.max(0, fromIndex);
        outer:
        for (int i = start; i <= data.length - pat.length; i++) {
            for (int j = 0; j < pat.length; j++) {
                if (data[i + j] != pat[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static float halfToFloat(short hbits) {
        int h = hbits & 0xFFFF;
        int mant = h & 0x03FF;
        int exp = h & 0x7C00;
        if (exp == 0x7C00) {
            exp = 0x3FC00;
        } else if (exp != 0) {
            exp += 0x1C000;
        } else if (mant != 0) {
            exp = 0x1C400;
            do {
                mant <<= 1;
                exp -= 0x400;
            } while ((mant & 0x400) == 0);
            mant &= 0x3FF;
        }
        float val = Float.intBitsToFloat(((h & 0x8000) << 16) | ((exp | mant) << 13));
        return Float.isFinite(val) ? val : 0f;
    }

    private static String readCString(byte[] data, int start) {
        if (start < 0 || start >= data.length) return "";
        int end = start;
        while (end < data.length && data[end] != 0) end++;
        return new String(data, start, end - start, StandardCharsets.UTF_8);
    }

    private static String readNtString(ByteBuffer bb) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        while (bb.hasRemaining()) {
            byte b = bb.get();
            if (b == 0) break;
            bos.write(b);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] readFileBytesCapped(File f, int maxBytes) {
        try {
            if (f.length() > maxBytes) return null;
            byte[] buf = new byte[(int) f.length()];
            try (FileInputStream fis = new FileInputStream(f)) {
                int pos = 0;
                while (pos < buf.length) {
                    int n = fis.read(buf, pos, buf.length - pos);
                    if (n < 0) break;
                    pos += n;
                }
            }
            return buf;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static long asLong(Object o, long def) {
        if (o instanceof Number) return ((Number) o).longValue();
        return def;
    }

    private static String asString(Object o) {
        return o instanceof String ? (String) o : "";
    }
}
