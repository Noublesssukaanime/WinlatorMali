package com.winlator.cmod.naruto;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Safely patches Storm PC executables (NSUNS4.exe, NS3FB.exe, NSC.exe, etc.)
 * with automatic .bak backup so SHADOWS: OFF and PARTICLES: OFF truly disable
 * render passes without risking permanent file damage.
 */
public final class NarutoExePatcher {
    private NarutoExePatcher() {}

    private static final byte[] STR_PRE_SHADOW = "PE_PRE_DRAW.SHADOW".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] STR_START_SHADOW = "START_SHADOW".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] STR_PARTICLE_THREAD = "PARTICLE_DRAW_THREAD".getBytes(StandardCharsets.US_ASCII);

    public static final class PatchStatus {
        public boolean hasExe;
        public boolean hasBackup;
        public boolean supportsShadowPatch;
        public boolean supportsParticlePatch;
        public boolean shadowPatched;
        public boolean particlePatched;
    }

    public static File getBackupFile(File exeFile) {
        return new File(exeFile.getParentFile(), exeFile.getName() + ".naruto_bak");
    }

    public static PatchStatus inspect(String exePath) {
        PatchStatus st = new PatchStatus();
        if (exePath == null || exePath.isEmpty()) return st;
        File exe = new File(exePath);
        if (!exe.exists() || !exe.isFile()) return st;
        st.hasExe = true;
        File bak = getBackupFile(exe);
        st.hasBackup = bak.exists() && bak.length() > 1024;

        File sourceForSupport = st.hasBackup ? bak : exe;
        st.supportsShadowPatch = containsBytes(sourceForSupport, STR_PRE_SHADOW)
                || containsBytes(sourceForSupport, STR_START_SHADOW);
        st.supportsParticlePatch = containsBytes(sourceForSupport, STR_PARTICLE_THREAD);

        if (st.hasBackup) {
            boolean preShadowStillPresent = containsBytes(exe, STR_PRE_SHADOW);
            boolean startShadowStillPresent = containsBytes(exe, STR_START_SHADOW);
            st.shadowPatched = st.supportsShadowPatch && !preShadowStillPresent && !startShadowStillPresent;
            st.particlePatched = st.supportsParticlePatch && !containsBytes(exe, STR_PARTICLE_THREAD);
        }
        return st;
    }

    public static boolean syncWithConfig(String exePath, boolean disableShadows, boolean disableParticles) {
        if (exePath == null || exePath.isEmpty()) return false;
        File exe = new File(exePath);
        if (!exe.exists() || !exe.isFile()) return false;

        File bak = getBackupFile(exe);
        if (!disableShadows && !disableParticles) {
            if (bak.exists()) {
                return restoreOriginal(exePath);
            }
            return true;
        }

        // Fast-path: skip copying & scanning entire .exe on UI thread if current patch state already matches
        PatchStatus cur = inspect(exePath);
        if (cur.hasBackup) {
            boolean shadowsMatch = !cur.supportsShadowPatch || (cur.shadowPatched == disableShadows);
            boolean particlesMatch = !cur.supportsParticlePatch || (cur.particlePatched == disableParticles);
            if (shadowsMatch && particlesMatch) {
                return true;
            }
        }

        // Create backup once before any modification
        if (!bak.exists()) {
            if (!copyFile(exe, bak)) return false;
        }

        // Restore clean copy from backup first, then apply exact requested patches
        if (!copyFile(bak, exe)) return false;

        boolean changed = false;
        if (disableShadows) {
            if (replaceAllAsciiInFile(exe, STR_PRE_SHADOW, makeDots(STR_PRE_SHADOW.length))) {
                changed = true;
            }
            if (replaceAllAsciiInFile(exe, STR_START_SHADOW, makeDots(STR_START_SHADOW.length))) {
                changed = true;
            }
        }
        if (disableParticles) {
            if (replaceAllAsciiInFile(exe, STR_PARTICLE_THREAD, makeDots(STR_PARTICLE_THREAD.length))) {
                changed = true;
            }
        }
        return changed || !disableShadows;
    }

    public static boolean restoreOriginal(String exePath) {
        if (exePath == null || exePath.isEmpty()) return false;
        File exe = new File(exePath);
        File bak = getBackupFile(exe);
        if (!bak.exists() || bak.length() < 1024) return false;
        return copyFile(bak, exe);
    }

    private static byte[] makeDots(int len) {
        byte[] b = new byte[len];
        Arrays.fill(b, (byte) '.');
        return b;
    }

    private static boolean containsBytes(File file, byte[] needle) {
        return !findOffsets(file, needle, true).isEmpty();
    }

    private static boolean replaceAllAsciiInFile(File file, byte[] target, byte[] replacement) {
        if (target.length != replacement.length) return false;
        List<Long> offsets = findOffsets(file, target, false);
        if (offsets.isEmpty()) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            for (long off : offsets) {
                raf.seek(off);
                raf.write(replacement);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static List<Long> findOffsets(File file, byte[] pattern, boolean stopAtFirst) {
        List<Long> hits = new ArrayList<>();
        if (file == null || !file.exists() || pattern.length == 0) return hits;
        final int overlap = pattern.length - 1;
        final int chunkSize = 256 * 1024;
        byte[] buf = new byte[chunkSize + overlap];
        int carry = 0;
        long fileOffset = 0L;

        try (FileInputStream fis = new FileInputStream(file)) {
            int n;
            while ((n = fis.read(buf, carry, chunkSize)) != -1) {
                int total = carry + n;
                for (int i = 0; i <= total - pattern.length; i++) {
                    if (buf[i] == pattern[0] && matchesAt(buf, i, pattern)) {
                        hits.add(fileOffset + i - carry);
                        if (stopAtFirst) return hits;
                    }
                }
                if (total >= overlap) {
                    System.arraycopy(buf, total - overlap, buf, 0, overlap);
                    carry = overlap;
                } else {
                    System.arraycopy(buf, 0, buf, 0, total);
                    carry = total;
                }
                fileOffset += n;
            }
        } catch (Exception ignored) {}
        return hits;
    }

    private static boolean matchesAt(byte[] buf, int pos, byte[] pat) {
        for (int j = 1; j < pat.length; j++) {
            if (buf[pos + j] != pat[j]) return false;
        }
        return true;
    }

    private static boolean copyFile(File src, File dst) {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(tmp, false)) {
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.getFD().sync();
        } catch (Exception e) {
            if (tmp.exists()) tmp.delete();
            return false;
        }
        if (dst.exists() && !dst.delete()) {
            tmp.delete();
            return false;
        }
        return tmp.renameTo(dst);
    }
}
