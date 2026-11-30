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
 * with automatic .naruto_bak backup so SHADOWS: OFF and PARTICLES: OFF truly disable
 * render passes using null-byte (0x00) termination and in-place FUSE-safe writes.
 */
public final class NarutoExePatcher {
    private NarutoExePatcher() {}

    // Ordered longest-first so shorter prefixes never leave trailing characters.
    // Strictly targets CC2 NuEngine shadow render passes and HLSL shadow uniforms.
    private static final byte[][] SHADOW_TARGETS = {
            "PE_PRE_DRAW.SHADOW".getBytes(StandardCharsets.US_ASCII),
            "g_chShadowColor".getBytes(StandardCharsets.US_ASCII),
            "g_bgShadowColor".getBytes(StandardCharsets.US_ASCII),
            "shadowStrength".getBytes(StandardCharsets.US_ASCII),
            "g_shadowMatrix".getBytes(StandardCharsets.US_ASCII),
            "SHADOW_CASCADE".getBytes(StandardCharsets.US_ASCII),
            "g_shadowParam".getBytes(StandardCharsets.US_ASCII),
            "g_shadowColor".getBytes(StandardCharsets.US_ASCII),
            "START_SHADOW3".getBytes(StandardCharsets.US_ASCII),
            "START_SHADOW2".getBytes(StandardCharsets.US_ASCII),
            "SOFT_SHADOW3".getBytes(StandardCharsets.US_ASCII),
            "SOFT_SHADOW2".getBytes(StandardCharsets.US_ASCII),
            "START_SHADOW".getBytes(StandardCharsets.US_ASCII),
            "g_shadowBias".getBytes(StandardCharsets.US_ASCII),
            "g_shadowMap".getBytes(StandardCharsets.US_ASCII),
            "g_shadowTex".getBytes(StandardCharsets.US_ASCII),
            "SOFT_SHADOW".getBytes(StandardCharsets.US_ASCII),
            "DRAW_SHADOW".getBytes(StandardCharsets.US_ASCII),
            "SHADOW_MAP".getBytes(StandardCharsets.US_ASCII),
            "SHADOW_BG".getBytes(StandardCharsets.US_ASCII),
            "PE_SHADOW".getBytes(StandardCharsets.US_ASCII),
            "shadowMap".getBytes(StandardCharsets.US_ASCII)
    };

    private static final byte[][] PARTICLE_TARGETS = {
            "nuccParticleRootManager".getBytes(StandardCharsets.US_ASCII),
            "PARTICLE_DRAW_THREAD".getBytes(StandardCharsets.US_ASCII),
            "nuccChunkParticle".getBytes(StandardCharsets.US_ASCII)
    };

    // Legacy dot-patch signature from v1.0-v1.2 so old dot-patched EXEs upgrade cleanly to 0x00 nulls
    private static final byte[] LEGACY_DOTS_PRE_SHADOW = makeDots("PE_PRE_DRAW.SHADOW".length());
    private static final byte[] LEGACY_DOTS_PARTICLE = makeDots("PARTICLE_DRAW_THREAD".length());

    private static volatile String lastDiagnostic = "";

    public static String getLastDiagnostic() {
        return lastDiagnostic;
    }

    public static final class PatchStatus {
        public boolean hasExe;
        public boolean hasBackup;
        public boolean supportsShadowPatch;
        public boolean supportsParticlePatch;
        public boolean shadowPatched;
        public boolean particlePatched;
        public int shadowMatchesFound;
        public int shadowPatchedCount;
        public int particleMatchesFound;
        public int particlePatchedCount;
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
        int shadowInSrc = countMatchedTargets(sourceForSupport, SHADOW_TARGETS);
        int particleInSrc = countMatchedTargets(sourceForSupport, PARTICLE_TARGETS);
        st.shadowMatchesFound = shadowInSrc;
        st.particleMatchesFound = particleInSrc;
        st.supportsShadowPatch = shadowInSrc > 0;
        st.supportsParticlePatch = particleInSrc > 0;

        // If backup exists from an older patch, also check exe directly for newly added targets
        if (!st.supportsShadowPatch && countMatchedTargets(exe, SHADOW_TARGETS) > 0) {
            st.supportsShadowPatch = true;
            st.shadowMatchesFound = countMatchedTargets(exe, SHADOW_TARGETS);
        }
        if (!st.supportsParticlePatch && countMatchedTargets(exe, PARTICLE_TARGETS) > 0) {
            st.supportsParticlePatch = true;
            st.particleMatchesFound = countMatchedTargets(exe, PARTICLE_TARGETS);
        }

        if (st.hasBackup) {
            boolean hasLegacyDotsShadow = containsBytes(exe, LEGACY_DOTS_PRE_SHADOW);
            boolean hasLegacyDotsParticle = containsBytes(exe, LEGACY_DOTS_PARTICLE);
            int remainingShadows = countMatchedTargets(exe, SHADOW_TARGETS);
            int remainingParticles = countMatchedTargets(exe, PARTICLE_TARGETS);
            st.shadowPatchedCount = Math.max(0, st.shadowMatchesFound - remainingShadows);
            st.particlePatchedCount = Math.max(0, st.particleMatchesFound - remainingParticles);
            st.shadowPatched = st.supportsShadowPatch && !hasLegacyDotsShadow && remainingShadows == 0;
            st.particlePatched = st.supportsParticlePatch && !hasLegacyDotsParticle && remainingParticles == 0;
        }
        return st;
    }

    public static boolean syncWithConfig(String exePath, boolean disableShadows, boolean disableParticles) {
        if (exePath == null || exePath.isEmpty()) {
            lastDiagnostic = "Path .exe kosong.";
            return false;
        }
        File exe = new File(exePath);
        if (!exe.exists() || !exe.isFile()) {
            lastDiagnostic = "File .exe tidak ditemukan: " + exePath;
            return false;
        }

        File bak = getBackupFile(exe);
        if (!disableShadows && !disableParticles) {
            if (bak.exists()) {
                return restoreOriginal(exePath);
            }
            lastDiagnostic = "Mode Shadow/Particle aktif normal (tidak perlu patch).";
            return true;
        }

        PatchStatus cur = inspect(exePath);
        if (cur.hasBackup) {
            boolean shadowsMatch = !cur.supportsShadowPatch || (cur.shadowPatched == disableShadows);
            boolean particlesMatch = !cur.supportsParticlePatch || (cur.particlePatched == disableParticles);
            if (shadowsMatch && particlesMatch) {
                lastDiagnostic = "Patch biner sudah aktif & sinkron.";
                return true;
            }
        }

        if (!cur.supportsShadowPatch && !cur.supportsParticlePatch) {
            lastDiagnostic = "Tidak ditemukan simbol shader/pass Shadow atau Particle CC2 di " + exe.getName() + ".";
            return false;
        }

        // Create clean backup once before modifying, or refresh if exe was externally replaced
        if (!bak.exists() || bak.length() < 1024) {
            if (!copyFileInPlace(exe, bak)) {
                lastDiagnostic = "Gagal membuat backup " + bak.getName() + " (cek izin All Files Access).";
                return false;
            }
        } else {
            // If exe has targets that older bak didn't have, refresh bak from exe first
            boolean exeHasShadows = containsAny(exe, SHADOW_TARGETS);
            boolean bakHasShadows = containsAny(bak, SHADOW_TARGETS);
            if (exeHasShadows && !bakHasShadows) {
                if (!copyFileInPlace(exe, bak)) {
                    lastDiagnostic = "Gagal memperbarui backup " + bak.getName() + ".";
                    return false;
                }
            } else {
                // Restore clean original bytes in-place (never unlink exe on Android FUSE)
                if (!copyFileInPlace(bak, exe)) {
                    lastDiagnostic = "Gagal menulis ulang " + exe.getName() + " dari backup (cek izin storage / file read-only).";
                    return false;
                }
            }
        }

        int patchedTargets = 0;
        if (disableShadows) {
            for (byte[] target : SHADOW_TARGETS) {
                if (replaceAllAsciiInFile(exe, target, makeNulls(target.length))) {
                    patchedTargets++;
                }
            }
        }
        if (disableParticles) {
            for (byte[] target : PARTICLE_TARGETS) {
                if (replaceAllAsciiInFile(exe, target, makeNulls(target.length))) {
                    patchedTargets++;
                }
            }
        }

        if (patchedTargets > 0) {
            lastDiagnostic = "Berhasil mem-patch " + patchedTargets + " jenis simbol di " + exe.getName() + ".";
            return true;
        }
        lastDiagnostic = "Gagal menulis patch 0x00 ke " + exe.getName() + " (tidak ada offset yang terganti).";
        return false;
    }

    /**
     * Syncs the selected primary executable AND any sibling Storm game executables inside folderPath
     * (helps when the user launched via a wrapper/mod stub .exe while NSUNS4.exe sits alongside it).
     */
    public static boolean syncFolderExecutables(String primaryExePath, String folderPath, boolean disableShadows, boolean disableParticles) {
        boolean primaryOk = syncWithConfig(primaryExePath, disableShadows, disableParticles);
        String primaryDiag = lastDiagnostic;

        boolean anySiblingOk = false;
        if (folderPath != null && !folderPath.isEmpty()) {
            List<File> exes = NarutoConfigHelper.findGameExecutables(folderPath);
            String primaryAbs = primaryExePath != null ? new File(primaryExePath).getAbsolutePath() : "";
            for (File exe : exes) {
                if (exe.getAbsolutePath().equals(primaryAbs)) continue;
                PatchStatus st = inspect(exe.getAbsolutePath());
                if (st.supportsShadowPatch || st.supportsParticlePatch || st.hasBackup) {
                    if (syncWithConfig(exe.getAbsolutePath(), disableShadows, disableParticles)) {
                        anySiblingOk = true;
                    }
                }
            }
        }
        if (primaryOk) {
            lastDiagnostic = primaryDiag;
            return true;
        }
        return anySiblingOk;
    }

    public static boolean restoreOriginal(String exePath) {
        if (exePath == null || exePath.isEmpty()) {
            lastDiagnostic = "Path .exe kosong.";
            return false;
        }
        File exe = new File(exePath);
        File bak = getBackupFile(exe);
        if (!bak.exists() || bak.length() < 1024) {
            lastDiagnostic = "Backup " + bak.getName() + " tidak ditemukan.";
            return false;
        }
        boolean restored = copyFileInPlace(bak, exe);
        if (restored) {
            if (!bak.delete()) {
                // Truncate fallback if delete fails on weird FUSE layer
                bak.deleteOnExit();
            }
            lastDiagnostic = exe.getName() + " dikembalikan ke original.";
            return true;
        }
        lastDiagnostic = "Gagal memulihkan " + exe.getName() + " dari " + bak.getName() + " (cek izin storage).";
        return false;
    }

    public static boolean restoreFolderOriginals(String primaryExePath, String folderPath) {
        boolean anyRestored = false;
        boolean allClean = true;
        if (primaryExePath != null && !primaryExePath.isEmpty()) {
            File bak = getBackupFile(new File(primaryExePath));
            if (bak.exists()) {
                if (restoreOriginal(primaryExePath)) {
                    anyRestored = true;
                } else {
                    allClean = false;
                }
            }
        }
        if (folderPath != null && !folderPath.isEmpty()) {
            for (File exe : NarutoConfigHelper.findGameExecutables(folderPath)) {
                File bak = getBackupFile(exe);
                if (bak.exists()) {
                    if (restoreOriginal(exe.getAbsolutePath())) {
                        anyRestored = true;
                    } else {
                        allClean = false;
                    }
                }
            }
        }
        return allClean && (anyRestored || primaryExePath != null);
    }

    private static byte[] makeNulls(int len) {
        return new byte[len]; // zero-initialized (0x00)
    }

    private static byte[] makeDots(int len) {
        byte[] b = new byte[len];
        Arrays.fill(b, (byte) '.');
        return b;
    }

    private static int countMatchedTargets(File file, byte[][] needles) {
        int count = 0;
        for (byte[] n : needles) {
            if (containsBytes(file, n)) count++;
        }
        return count;
    }

    private static boolean containsAny(File file, byte[][] needles) {
        for (byte[] n : needles) {
            if (containsBytes(file, n)) return true;
        }
        return false;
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
            raf.getFD().sync();
            return true;
        } catch (Exception e) {
            lastDiagnostic = "Gagal menulis ke " + file.getName() + ": " + e.getMessage();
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

    /**
     * Overwrites dst directly in-place using FileOutputStream(dst, false) instead of deleting & renaming,
     * which avoids Android 11+ FUSE / Scoped Storage permission & lock failures on existing .exe files.
     */
    private static boolean copyFileInPlace(File src, File dst) {
        if (src == null || dst == null || !src.exists()) return false;
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst, false)) {
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            out.getFD().sync();
            return dst.length() == src.length();
        } catch (Exception e) {
            lastDiagnostic = "Copy in-place gagal (" + dst.getName() + "): " + e.getMessage();
            return false;
        }
    }
}
