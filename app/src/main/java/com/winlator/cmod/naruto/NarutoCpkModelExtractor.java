package com.winlator.cmod.naruto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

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
            new IconicSlotSpec("main", "Naruto", "2nrtbod1.xfbin", "3nrtbod1.xfbin", "4nrtbod1.xfbin", "1nrtbod1.xfbin", "2nrbbod1.xfbin", "5nrtbod1.xfbin"),
            new IconicSlotSpec("graphics", "Sasuke", "2sskbod1.xfbin", "3sskbod1.xfbin", "4sskbod1.xfbin", "1sskbod1.xfbin", "5sskbod1.xfbin"),
            new IconicSlotSpec("engine", "Pain (Storm 2)", "2panbod1.xfbin", "3panbod1.xfbin", "1panbod1.xfbin", "2peinbod1.xfbin"),
            new IconicSlotSpec("system", "Madara (Storm 4)", "2mdrbod1.xfbin", "3mdrbod1.xfbin", "4mdrbod1.xfbin", "1mdrbod1.xfbin"),
            new IconicSlotSpec("performance", "Minato", "2minbod1.xfbin", "3minbod1.xfbin", "1minbod1.xfbin", "4minbod1.xfbin"),
            new IconicSlotSpec("display", "Itachi", "2itcbod1.xfbin", "3itcbod1.xfbin", "1itcbod1.xfbin", "4itcbod1.xfbin"),
            new IconicSlotSpec("controls", "Kakashi", "2kksbod1.xfbin", "3kksbod1.xfbin", "1kksbod1.xfbin", "4kksbod1.xfbin"),
            new IconicSlotSpec("save", "Jiraiya", "2jrybod1.xfbin", "1jrybod1.xfbin", "3jrybod1.xfbin")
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
        ed.apply();
    }

    public static boolean needsExtraction(Context ctx, String gameFolderPath) {
        if (ctx == null || gameFolderPath == null || gameFolderPath.isEmpty()) return false;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        String prevFolder = prefs.getString(PREF_CPK_LAST_FOLDER, "");
        if (!gameFolderPath.equals(prevFolder)) return true;

        for (IconicSlotSpec spec : ICONIC_SLOTS) {
            File f = getCpkCacheFile(ctx, spec.slotKey);
            if (f.exists() && f.length() > 64) {
                return false;
            }
        }
        return true;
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

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
            String prevFolder = prefs.getString(PREF_CPK_LAST_FOLDER, "");
            if (forceRebuild || (!prevFolder.isEmpty() && !prevFolder.equals(gameFolderPath))) {
                clearCpkCache(ctx);
            }
            prefs.edit().putString(PREF_CPK_LAST_FOLDER, gameFolderPath).apply();

            // Map every candidate lowercase filename -> slot spec
            Map<String, IconicSlotSpec> stemToSlot = new HashMap<>();
            Set<String> pendingSlots = new HashSet<>();
            for (IconicSlotSpec spec : ICONIC_SLOTS) {
                File outFile = getCpkCacheFile(ctx, spec.slotKey);
                if (!forceRebuild && outFile.exists() && outFile.length() > 64) {
                    continue;
                }
                pendingSlots.add(spec.slotKey);
                for (String stem : spec.candidateFileStems) {
                    stemToSlot.put(stem.toLowerCase(Locale.ROOT), spec);
                }
            }

            if (pendingSlots.isEmpty()) {
                log.append("Semua slot CPK sudah ada di cache.");
                if (callback != null) callback.onFinished(0, log.toString());
                return;
            }

            // 1) Check loose unpacked .xfbin files under spc/ or data_win32/spc/
            List<File> looseDirs = Arrays.asList(
                    new File(gameDir, "data_win32/spc"),
                    new File(gameDir, "data/spc"),
                    new File(gameDir, "spc"),
                    new File(gameDir, "data_win32"),
                    new File(gameDir, "data"),
                    gameDir
            );
            for (File d : looseDirs) {
                if (pendingSlots.isEmpty()) break;
                if (!d.isDirectory()) continue;
                for (IconicSlotSpec spec : ICONIC_SLOTS) {
                    if (!pendingSlots.contains(spec.slotKey)) continue;
                    for (String stem : spec.candidateFileStems) {
                        File xf = findFileIgnoreCase(d, stem);
                        if (xf != null && xf.isFile() && xf.length() > 128) {
                            byte[] raw = readFileBytesCapped(xf, 32 * 1024 * 1024);
                            if (raw != null && tryConvertAndSave(ctx, spec, stem, raw, log)) {
                                pendingSlots.remove(spec.slotKey);
                                extracted++;
                                if (callback != null) callback.onSlotUpdated(spec.slotKey, stem);
                                break;
                            }
                        }
                    }
                }
            }

            // 2) Scan .cpk archives (reads TOC only, jumps straight to the 8 character offsets)
            if (!pendingSlots.isEmpty()) {
                List<File> cpks = collectCpkFiles(gameDir);
                if (cpks.isEmpty()) {
                    log.append("Tidak ditemukan file .cpk / spc/*.xfbin di ").append(gameDir.getName()).append("\n");
                }
                for (File cpkFile : cpks) {
                    if (pendingSlots.isEmpty()) break;
                    extracted += extractFromCpk(ctx, cpkFile, stemToSlot, pendingSlots, log, callback);
                }
            }

            if (extracted == 0 && log.length() == 0) {
                log.append("Karakter ikonik tidak ditemukan di arsip CPK folder ini.");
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

    private static File findFileIgnoreCase(File dir, String targetName) {
        File direct = new File(dir, targetName);
        if (direct.exists()) return direct;
        File[] list = dir.listFiles();
        if (list == null) return null;
        for (File f : list) {
            if (f.isFile() && f.getName().equalsIgnoreCase(targetName)) return f;
        }
        return null;
    }

    private static List<File> collectCpkFiles(File gameDir) {
        List<File> out = new ArrayList<>();
        List<File> dirs = Arrays.asList(
                new File(gameDir, "data_win32"),
                new File(gameDir, "data"),
                gameDir
        );
        Set<String> seen = new HashSet<>();
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String low = f.getName().toLowerCase(Locale.ROOT);
                if (!low.endsWith(".cpk")) continue;
                // Skip pure audio/video cpks to scan faster
                if (low.contains("sound") || low.contains("bgm") || low.contains("voice") || low.contains("movie")) {
                    continue;
                }
                if (seen.add(f.getAbsolutePath())) {
                    out.add(f);
                }
            }
        }
        // Sort so data1.cpk / data_win32/spc.cpk / data0.cpk come first
        out.sort((a, b) -> {
            String na = a.getName().toLowerCase(Locale.ROOT);
            String nb = b.getName().toLowerCase(Locale.ROOT);
            int pa = na.contains("spc") ? 0 : (na.contains("data1") ? 1 : (na.contains("data") ? 2 : 3));
            int pb = nb.contains("spc") ? 0 : (nb.contains("data1") ? 1 : (nb.contains("data") ? 2 : 3));
            if (pa != pb) return Integer.compare(pa, pb);
            return na.compareTo(nb);
        });
        return out;
    }

    // ==================== CRI .CPK + @UTF + CRILAYLA ====================

    private static int extractFromCpk(
            Context ctx,
            File cpkFile,
            Map<String, IconicSlotSpec> stemToSlot,
            Set<String> pendingSlots,
            StringBuilder log,
            ProgressCallback callback
    ) {
        int count = 0;
        try (RandomAccessFile raf = new RandomAccessFile(cpkFile, "r")) {
            if (raf.length() < 32) return 0;
            byte[] magic = new byte[4];
            raf.readFully(magic);
            if (!"CPK ".equals(new String(magic, StandardCharsets.US_ASCII))) {
                return 0;
            }

            byte[] cpkUtf = readUtfPacket(raf);
            if (cpkUtf == null) return 0;
            List<Map<String, Object>> hdrRows = parseUtfTable(cpkUtf);
            if (hdrRows.isEmpty()) return 0;

            Map<String, Object> hdr = hdrRows.get(0);
            long tocOffset = asLong(hdr.get("TocOffset"), -1L);
            long contentOffset = asLong(hdr.get("ContentOffset"), -1L);
            if (tocOffset == -1L || tocOffset <= 0 || tocOffset >= raf.length()) {
                return 0;
            }

            long addOffset;
            if (contentOffset == -1L) {
                addOffset = tocOffset;
            } else {
                addOffset = Long.compareUnsigned(contentOffset, tocOffset) < 0 ? contentOffset : tocOffset;
            }

            raf.seek(tocOffset);
            byte[] tocMagic = new byte[4];
            raf.readFully(tocMagic);
            if (!"TOC ".equals(new String(tocMagic, StandardCharsets.US_ASCII))) {
                return 0;
            }
            byte[] tocUtf = readUtfPacket(raf);
            if (tocUtf == null) return 0;
            List<Map<String, Object>> tocRows = parseUtfTable(tocUtf);

            // Pick best candidate (earliest stem in candidateFileStems) per slot
            Map<String, TocMatch> bestMatches = new LinkedHashMap<>();
            for (Map<String, Object> row : tocRows) {
                String fileName = asString(row.get("FileName"));
                if (fileName.isEmpty()) continue;
                String baseName = new File(fileName).getName().toLowerCase(Locale.ROOT);
                IconicSlotSpec spec = stemToSlot.get(baseName);
                if (spec == null || !pendingSlots.contains(spec.slotKey)) continue;

                String dirName = asString(row.get("DirName")).toLowerCase(Locale.ROOT);
                // Prefer actual character body archive inside spc/ rather than dummy/effect folders
                if (!dirName.isEmpty() && !dirName.contains("spc") && dirName.contains("eff")) continue;

                int prio = 99;
                for (int i = 0; i < spec.candidateFileStems.length; i++) {
                    if (spec.candidateFileStems[i].equalsIgnoreCase(baseName)) {
                        prio = i;
                        break;
                    }
                }
                long fileSize = asLong(row.get("FileSize"), 0L);
                long extractSize = asLong(row.get("ExtractSize"), fileSize);
                long fileOffset = asLong(row.get("FileOffset"), -1L);
                if (fileOffset < 0 || fileSize <= 64 || fileSize > 32 * 1024 * 1024) continue;

                long absOffset = fileOffset + addOffset;
                if (absOffset < 0 || absOffset + fileSize > raf.length()) continue;

                TocMatch prev = bestMatches.get(spec.slotKey);
                if (prev == null || prio < prev.priority) {
                    bestMatches.put(spec.slotKey, new TocMatch(spec, baseName, absOffset, (int) fileSize, (int) extractSize, prio));
                }
            }

            for (TocMatch m : bestMatches.values()) {
                if (!pendingSlots.contains(m.spec.slotKey)) continue;
                byte[] raw = new byte[m.fileSize];
                raf.seek(m.absOffset);
                raf.readFully(raw);

                byte[] payload = maybeDecompressCrilayla(raw);
                if (payload == null) continue;

                if (tryConvertAndSave(ctx, m.spec, m.fileName, payload, log)) {
                    pendingSlots.remove(m.spec.slotKey);
                    count++;
                    if (callback != null) callback.onSlotUpdated(m.spec.slotKey, m.fileName);
                }
            }
        } catch (Throwable t) {
            log.append(cpkFile.getName()).append(": ").append(t.getMessage()).append("\n");
        }
        return count;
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
            int nameOff = bb.getInt();
            colNames[i] = readCString(utf, stringsOffset + nameOff);
            if ((flags & 0xF0) == 0x30) {
                colConstants[i] = readUtfTypedValue(bb, flags & 0x0F, utf, stringsOffset, dataOffset);
            }
        }

        for (int r = 0; r < numRows; r++) {
            int rowStart = rowsOffset + r * rowLength;
            if (rowStart < 0 || rowStart > utf.length) break;
            bb.position(rowStart);
            Map<String, Object> rowMap = new HashMap<>(numColumns * 2);
            for (int c = 0; c < numColumns; c++) {
                int storage = colFlags[c] & 0xF0;
                int type = colFlags[c] & 0x0F;
                if (storage == 0x00 || storage == 0x10) {
                    rowMap.put(colNames[c], null);
                } else if (storage == 0x30) {
                    rowMap.put(colNames[c], colConstants[c]);
                } else {
                    rowMap.put(colNames[c], readUtfTypedValue(bb, type, utf, stringsOffset, dataOffset));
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

        int[] inputOffset = {input.length - 0x100 - 1};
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

    private static boolean tryConvertAndSave(
            Context ctx,
            IconicSlotSpec spec,
            String sourceName,
            byte[] xfbinBytes,
            StringBuilder log
    ) {
        try {
            byte[] glb = convertXfbinToGlb(xfbinBytes);
            if (glb == null || glb.length < 64) {
                log.append(spec.displayChar).append(" (").append(sourceName).append("): mesh kosong\n");
                return false;
            }
            File outFile = getCpkCacheFile(ctx, spec.slotKey);
            File tmp = new File(outFile.getParentFile(), spec.slotKey + ".glb.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(glb);
            }
            if (outFile.exists()) outFile.delete();
            if (!tmp.renameTo(outFile)) {
                return false;
            }
            PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                    .putString(PREF_CPK_SRC_PREFIX + spec.slotKey, spec.displayChar + " (" + sourceName + ")")
                    .apply();
            log.append("OK: ").append(spec.displayChar).append(" <- ").append(sourceName)
                    .append(" (").append(glb.length / 1024).append(" KB)\n");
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

    private static final class GlbPrimitive {
        float[] positions;
        float[] normals;
        float[] uvs;
        int[] indices;
        int texturePngIndex = -1;
    }

    private static byte[] convertXfbinToGlb(byte[] xfbin) throws Exception {
        if (xfbin.length < 64) return null;
        ByteBuffer br = ByteBuffer.wrap(xfbin).order(ByteOrder.BIG_ENDIAN);
        byte[] magic = new byte[4];
        br.get(magic);
        if (!"NUCC".equals(new String(magic, StandardCharsets.US_ASCII))) {
            return null;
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
        // Skip chunkMapReferences (8 bytes each)
        br.position(br.position() + chunkMapRefsCount * 8);

        int[] chunkMapIndices = new int[chunkMapIndicesCount];
        for (int i = 0; i < chunkMapIndicesCount; i++) {
            chunkMapIndices[i] = br.getInt();
        }

        // Global chunk registries indexed by chunkMap global index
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

        if (models.isEmpty()) return null;

        // Compute world matrices for each Clump's bone hierarchy
        for (ParsedClump cl : clumpByGlobal.values()) {
            computeClumpMatrices(cl, coordByGlobal);
        }

        // Convert every valid NDP3 mesh into GlbPrimitive
        List<byte[]> pngTextures = new ArrayList<>();
        Map<Integer, Integer> globalTexToPngIdx = new HashMap<>();
        List<GlbPrimitive> primitives = new ArrayList<>();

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

            // Resolve diffuse texture PNG for this model's materials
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

            parseNdp3IntoPrimitives(mdl.ndp3Bytes, rigidMatrix, matPngIdx, primitives);
        }

        if (primitives.isEmpty()) return null;
        return buildGlbFromPrimitives(primitives, pngTextures);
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
        int totalSize = bb.getInt();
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

        if (version < 0x200) {
            bb.position(bb.position() + 16);
        } else {
            bb.position(bb.position() + 16);
        }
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
        // eXt + GIDX (0x18) + hashId (4) + pad (4) = 0x20
        if (bb.remaining() < 0x20) return null;
        bb.position(bb.position() + 0x20);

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
            int[] matPngIndices,
            List<GlbPrimitive> out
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
        for (int g = 0; g < meshGroupCount; g++) {
            if (bb.remaining() < 0x30) return;
            bb.position(bb.position() + 32); // boundingSphere (8 floats)
            int gNameOff = bb.getInt();
            groupNames[g] = (nameStart + gNameOff < ndp.length) ? readCString(ndp, nameStart + gNameOff) : "";
            bb.getShort(); // unk
            bb.getShort(); // boneFlags
            bb.getShort(); // singleBind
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
                bb.get(); // faceFlag
                bb.position(mStart + 0x30);

                if (skipGroup || vertexCount == 0 || faceCount < 3) continue;

                // Check first material cullMode (0x04 = inverted hull outline in Storm 4)
                boolean skipOutlineMat = false;
                if (texProps[0] > 0 && texProps[0] + 24 <= ndp.length) {
                    int cullMode = bb.getShort(texProps[0] + 20) & 0xFFFF;
                    if (cullMode == 0x04) skipOutlineMat = true;
                }
                if (skipOutlineMat) continue;

                // Decode triangle strips -> triangles
                if (mPolyStart < 0 || mPolyStart + faceCount * 2 > ndp.length) continue;
                int[] rawFaces = new int[faceCount];
                ByteBuffer fb = ByteBuffer.wrap(ndp, mPolyStart, faceCount * 2).order(ByteOrder.BIG_ENDIAN);
                for (int i = 0; i < faceCount; i++) {
                    rawFaces[i] = fb.getShort() & 0xFFFF;
                }
                int[] tris = decodeTriangleStrips(rawFaces, vertexCount);
                if (tris.length < 3) continue;

                // Decode vertices & UVs
                int boneType = vertexSize & 0xF0;
                int vertexType = vertexSize & 0x0F;
                int uvCount = uvSize >> 4;
                int uvType = uvSize & 0x0F;

                float[] pos = new float[vertexCount * 3];
                float[] nrm = new float[vertexCount * 3];
                float[] uvs = new float[vertexCount * 2];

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
                    if (!readNudVertices(ndp, mVertAddStart, vertexCount, vertexType, boneType, uvSize, pos, nrm, null)) {
                        continue;
                    }
                } else {
                    if (mVertStart < 0 || mVertStart >= ndp.length) continue;
                    if (!readNudVertices(ndp, mVertStart, vertexCount, vertexType, 0, uvSize, pos, nrm, uvs)) {
                        continue;
                    }
                }

                // Scale CC2 cm -> meters & apply rigid bone transform if needed
                float[] tmpIn = new float[4];
                float[] tmpOut = new float[4];
                for (int i = 0; i < vertexCount; i++) {
                    float px = Float.isFinite(pos[i * 3]) ? pos[i * 3] * 0.01f : 0f;
                    float py = Float.isFinite(pos[i * 3 + 1]) ? pos[i * 3 + 1] * 0.01f : 0f;
                    float pz = Float.isFinite(pos[i * 3 + 2]) ? pos[i * 3 + 2] * 0.01f : 0f;
                    if (boneType == 0 && rigidMatrix != null) {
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

                GlbPrimitive prim = new GlbPrimitive();
                prim.positions = pos;
                prim.normals = nrm;
                prim.uvs = uvs;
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
            float[] outPos,
            float[] outNrm,
            float[] outUv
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
            } else if (boneType == 0x10) {
                if (vb.remaining() < 32) return false;
                vb.position(vb.position() + 32);
            } else if (boneType == 0x20) {
                if (vb.remaining() < 16) return false;
                vb.position(vb.position() + 16);
            } else if (boneType == 0x40) {
                if (vb.remaining() < 8) return false;
                vb.position(vb.position() + 8);
            } else {
                return false;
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

    // ==================== GLB (glTF 2.0) BUILDER ====================

    private static byte[] buildGlbFromPrimitives(List<GlbPrimitive> primitives, List<byte[]> pngTextures) throws Exception {
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        JSONArray bufferViews = new JSONArray();
        JSONArray accessors = new JSONArray();
        JSONArray meshPrimitives = new JSONArray();

        for (GlbPrimitive prim : primitives) {
            int vertCount = prim.positions.length / 3;
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = 0; i < vertCount; i++) {
                float x = prim.positions[i * 3];
                float y = prim.positions[i * 3 + 1];
                float z = prim.positions[i * 3 + 2];
                if (x < min[0]) min[0] = x;
                if (y < min[1]) min[1] = y;
                if (z < min[2]) min[2] = z;
                if (x > max[0]) max[0] = x;
                if (y > max[1]) max[1] = y;
                if (z > max[2]) max[2] = z;
            }

            int posAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.positions, "VEC3", min, max);
            int nrmAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.normals, "VEC3", null, null);
            int uvAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.uvs, "VEC2", null, null);
            int idxAcc = appendIndexAccessor(bin, bufferViews, accessors, prim.indices);

            JSONObject attrs = new JSONObject();
            attrs.put("POSITION", posAcc);
            attrs.put("NORMAL", nrmAcc);
            attrs.put("TEXCOORD_0", uvAcc);

            JSONObject pObj = new JSONObject();
            pObj.put("attributes", attrs);
            pObj.put("indices", idxAcc);
            pObj.put("material", prim.texturePngIndex >= 0 ? (prim.texturePngIndex + 1) : 0);
            meshPrimitives.put(pObj);
        }

        // Materials: 0 = default cel grey, 1..N = textured Storm materials
        JSONArray materials = new JSONArray();
        JSONObject defMat = new JSONObject();
        JSONObject defPbr = new JSONObject();
        defPbr.put("baseColorFactor", new JSONArray(Arrays.asList(0.82, 0.84, 0.88, 1.0)));
        defPbr.put("metallicFactor", 0.05);
        defPbr.put("roughnessFactor", 0.78);
        defMat.put("pbrMetallicRoughness", defPbr);
        defMat.put("doubleSided", true);
        materials.put(defMat);

        JSONArray images = new JSONArray();
        JSONArray textures = new JSONArray();
        JSONArray samplers = new JSONArray();
        if (!pngTextures.isEmpty()) {
            JSONObject sampler = new JSONObject();
            sampler.put("magFilter", 9729);
            sampler.put("minFilter", 9987);
            sampler.put("wrapS", 10497);
            sampler.put("wrapT", 10497);
            samplers.put(sampler);
        }

        for (int i = 0; i < pngTextures.size(); i++) {
            byte[] png = pngTextures.get(i);
            align4(bin);
            int offset = bin.size();
            bin.write(png);
            int bvIdx = bufferViews.length();
            JSONObject bv = new JSONObject();
            bv.put("buffer", 0);
            bv.put("byteOffset", offset);
            bv.put("byteLength", png.length);
            bufferViews.put(bv);

            JSONObject img = new JSONObject();
            img.put("bufferView", bvIdx);
            img.put("mimeType", "image/png");
            images.put(img);

            JSONObject tex = new JSONObject();
            tex.put("sampler", 0);
            tex.put("source", i);
            textures.put(tex);

            JSONObject mat = new JSONObject();
            JSONObject pbr = new JSONObject();
            JSONObject texInfo = new JSONObject();
            texInfo.put("index", i);
            pbr.put("baseColorTexture", texInfo);
            pbr.put("metallicFactor", 0.04);
            pbr.put("roughnessFactor", 0.76);
            mat.put("pbrMetallicRoughness", pbr);
            mat.put("alphaMode", "MASK");
            mat.put("alphaCutoff", 0.30);
            mat.put("doubleSided", true);
            materials.put(mat);
        }

        align4(bin);
        byte[] binBytes = bin.toByteArray();

        JSONObject root = new JSONObject();
        JSONObject asset = new JSONObject();
        asset.put("version", "2.0");
        asset.put("generator", "NarutoCpkModelExtractor");
        root.put("asset", asset);
        root.put("scene", 0);
        root.put("scenes", new JSONArray().put(new JSONObject().put("nodes", new JSONArray().put(0))));
        root.put("nodes", new JSONArray().put(new JSONObject().put("mesh", 0)));
        root.put("meshes", new JSONArray().put(new JSONObject().put("primitives", meshPrimitives)));
        root.put("materials", materials);
        if (images.length() > 0) {
            root.put("images", images);
            root.put("textures", textures);
            root.put("samplers", samplers);
        }
        root.put("buffers", new JSONArray().put(new JSONObject().put("byteLength", binBytes.length)));
        root.put("bufferViews", bufferViews);
        root.put("accessors", accessors);

        byte[] rawJson = root.toString().getBytes(StandardCharsets.UTF_8);
        int jsonPad = (4 - (rawJson.length & 3)) & 3;
        byte[] jsonBytes = new byte[rawJson.length + jsonPad];
        System.arraycopy(rawJson, 0, jsonBytes, 0, rawJson.length);
        Arrays.fill(jsonBytes, rawJson.length, jsonBytes.length, (byte) 0x20);

        int totalLen = 12 + 8 + jsonBytes.length + 8 + binBytes.length;
        ByteBuffer glb = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(0x46546C67); // glTF
        glb.putInt(2);
        glb.putInt(totalLen);

        glb.putInt(jsonBytes.length);
        glb.putInt(0x4E4F534A); // JSON
        glb.put(jsonBytes);

        glb.putInt(binBytes.length);
        glb.putInt(0x004E4942); // BIN\0
        glb.put(binBytes);
        return glb.array();
    }

    private static int appendFloatAccessor(
            ByteArrayOutputStream bin,
            JSONArray bufferViews,
            JSONArray accessors,
            float[] data,
            String type,
            float[] min,
            float[] max
    ) throws Exception {
        align4(bin);
        int offset = bin.size();
        ByteBuffer bb = ByteBuffer.allocate(data.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : data) bb.putFloat(Float.isFinite(f) ? f : 0f);
        bin.write(bb.array());

        int bvIdx = bufferViews.length();
        JSONObject bv = new JSONObject();
        bv.put("buffer", 0);
        bv.put("byteOffset", offset);
        bv.put("byteLength", data.length * 4);
        bv.put("target", 34962);
        bufferViews.put(bv);

        int accIdx = accessors.length();
        JSONObject acc = new JSONObject();
        acc.put("bufferView", bvIdx);
        acc.put("componentType", 5126);
        acc.put("count", data.length / ("VEC3".equals(type) ? 3 : 2));
        acc.put("type", type);
        if (min != null && max != null) {
            acc.put("min", new JSONArray(Arrays.asList((double) min[0], (double) min[1], (double) min[2])));
            acc.put("max", new JSONArray(Arrays.asList((double) max[0], (double) max[1], (double) max[2])));
        }
        accessors.put(acc);
        return accIdx;
    }

    private static int appendIndexAccessor(
            ByteArrayOutputStream bin,
            JSONArray bufferViews,
            JSONArray accessors,
            int[] indices
    ) throws Exception {
        align4(bin);
        int offset = bin.size();
        ByteBuffer bb = ByteBuffer.allocate(indices.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int idx : indices) bb.putInt(idx);
        bin.write(bb.array());

        int bvIdx = bufferViews.length();
        JSONObject bv = new JSONObject();
        bv.put("buffer", 0);
        bv.put("byteOffset", offset);
        bv.put("byteLength", indices.length * 4);
        bv.put("target", 34963);
        bufferViews.put(bv);

        int accIdx = accessors.length();
        JSONObject acc = new JSONObject();
        acc.put("bufferView", bvIdx);
        acc.put("componentType", 5125); // UNSIGNED_INT
        acc.put("count", indices.length);
        acc.put("type", "SCALAR");
        accessors.put(acc);
        return accIdx;
    }

    private static void align4(ByteArrayOutputStream bos) {
        int pad = (4 - (bos.size() & 3)) & 3;
        for (int i = 0; i < pad; i++) bos.write(0);
    }

    // ==================== HELPERS ====================

    private static int indexOfAscii(byte[] data, String ascii) {
        byte[] pat = ascii.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i <= data.length - pat.length; i++) {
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
