package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = 21;

    private static final Object INSTALL_LOCK = new Object();
    private static volatile boolean installing = false;
    private static volatile int currentProgress = 0;
    private static final List<Runnable> pendingCallbacks = new ArrayList<>();

    public static boolean isInstalling() {
        return installing;
    }

    public static int getProgress() {
        return currentProgress;
    }

    public static void runWhenReady(final MainActivity activity, final Runnable callback) {
        if (callback == null) return;
        ImageFs imageFs = ImageFs.find(activity);
        synchronized (INSTALL_LOCK) {
            if (!installing && imageFs.isValid() && imageFs.getVersion() >= LATEST_VERSION) {
                activity.runOnUiThread(callback);
                return;
            }
            pendingCallbacks.add(() -> activity.runOnUiThread(callback));
        }
        if (!installing) {
            installIfNeeded(activity);
        }
    }

    private static void flushCallbacks() {
        List<Runnable> copy;
        synchronized (INSTALL_LOCK) {
            copy = new ArrayList<>(pendingCallbacks);
            pendingCallbacks.clear();
            installing = false;
        }
        Handler main = new Handler(Looper.getMainLooper());
        for (Runnable r : copy) {
            main.post(r);
        }
    }

    private static void resetContainerImgVersions(Context context) {
        ContainerManager manager = new ContainerManager(context);
        for (Container container : manager.getContainers()) {
            String imgVersion = container.getExtra("imgVersion");
            String wineVersion = container.getWineVersion();
            if (!imgVersion.isEmpty() && WineInfo.isMainWineVersion(wineVersion) && Short.parseShort(imgVersion) <= 5) {
                container.putExtra("wineprefixNeedsUpdate", "t");
            }
            container.putExtra("imgVersion", null);
            container.saveData();
        }
    }

    public static void installWineFromAssets(final MainActivity activity) {
        String[] versions = activity.getResources().getStringArray(R.array.wine_entries);
        File rootDir = ImageFs.find(activity).getRootDir();
        for (int i = 0; i < versions.length; i++) {
            final String version = versions[i];
            File outFile = new File(rootDir, "/opt/" + version);
            outFile.mkdirs();
            long rawSize = Math.max(1L, FileUtils.getSize(activity, version + ".txz") * 4L);
            AtomicLong extracted = new AtomicLong();
            final int basePct = 55 + (i * 40 / Math.max(1, versions.length));
            final int spanPct = 40 / Math.max(1, versions.length);
            TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, activity, version + ".txz", outFile, (file, size) -> {
                if (size > 0) {
                    long total = extracted.addAndGet(size);
                    int p = basePct + (int) Math.min(spanPct - 1, (total * spanPct) / rawSize);
                    currentProgress = Math.max(currentProgress, p);
                }
                return file;
            });
        }
    }

    public static void installDriversFromAssets(final MainActivity activity) {
        AdrenotoolsManager adrenotoolsManager = new AdrenotoolsManager(activity);
        String[] adrenotoolsAssetDrivers = activity.getResources().getStringArray(R.array.wrapper_graphics_driver_version_entries);
        for (String driver : adrenotoolsAssetDrivers) {
            adrenotoolsManager.extractDriverFromResources(driver);
        }
    }

    public static void installFromAssets(final MainActivity activity) {
        synchronized (INSTALL_LOCK) {
            if (installing) return;
            installing = true;
            currentProgress = 1;
        }
        ImageFs imageFs = ImageFs.find(activity);
        File rootDir = imageFs.getRootDir();
        SettingsFragment.resetEmulatorsVersion(activity);

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                clearRootDir(rootDir);
                final byte compressionRatio = 22;
                final long contentLength = Math.max(1L, (long) (FileUtils.getSize(activity, "imagefs.txz") * (100.0f / compressionRatio)));
                AtomicLong totalSizeRef = new AtomicLong();

                boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, activity, "imagefs.txz", rootDir, (file, size) -> {
                    if (size > 0) {
                        long totalSize = totalSizeRef.addAndGet(size);
                        int p = (int) Math.min(55, (totalSize * 55L) / contentLength);
                        currentProgress = Math.max(currentProgress, p);
                    }
                    return file;
                });

                if (success) {
                    currentProgress = 55;
                    installWineFromAssets(activity);
                    currentProgress = 96;
                    installDriversFromAssets(activity);
                    currentProgress = 99;
                    imageFs.createImgVersionFile(LATEST_VERSION);
                    FileUtils.symlink("libSDL2-2.0.so", new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                    currentProgress = 100;
                } else {
                    AppUtils.showToast(activity, R.string.unable_to_install_system_files);
                }
            } finally {
                flushCallbacks();
            }
        });
    }

    public static void installIfNeeded(final MainActivity activity) {
        ImageFs imageFs = ImageFs.find(activity);
        if (!imageFs.isValid() || imageFs.getVersion() < LATEST_VERSION) {
            installFromAssets(activity);
        }
    }

    private static void clearOptDir(File optDir) {
        File[] files = optDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().equals("installed-wine")) continue;
                FileUtils.delete(file);
            }
        }
    }

    private static void clearRootDir(File rootDir) {
        if (rootDir.isDirectory()) {
            File[] files = rootDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory() && file.getName().equals("home")) {
                        continue;
                    }
                    FileUtils.delete(file);
                }
            }
        } else {
            rootDir.mkdirs();
        }
    }
}
