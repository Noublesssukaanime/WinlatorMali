package com.winlator.cmod.naruto;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.opengl.Matrix;
import android.view.Choreographer;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

import com.google.android.filament.Box;
import com.google.android.filament.Camera;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.Filament;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.SwapChain;
import com.google.android.filament.TransformManager;
import com.google.android.filament.View;
import com.google.android.filament.Viewport;
import com.google.android.filament.android.UiHelper;
import com.google.android.filament.gltfio.Animator;
import com.google.android.filament.gltfio.AssetLoader;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.android.filament.gltfio.FilamentInstance;
import com.google.android.filament.gltfio.Gltfio;
import com.google.android.filament.gltfio.ResourceLoader;
import com.google.android.filament.gltfio.UbershaderProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * Transparent Filament 3D stage rendered over NinjaStageView.
 * Supports animated .glb characters, pinch zoom in/out, 360 orbit rotation,
 * per-menu camera/lighting/model slots, and live resolution scaling inside 02 GRAPHICS.
 */
public class NinjaStage3DView extends TextureView implements UiHelper.RendererCallback, Choreographer.FrameCallback, SensorEventListener {
    public static final String PREF_MODEL_PREFIX = "naruto_3d_slot_";
    public static final String[] SLOT_KEYS = {
            "main", "graphics", "performance", "display", "controls", "save", "engine", "system"
    };

    private static volatile boolean libsLoaded = false;

    private final Context appContext;
    private UiHelper uiHelper;
    private Engine engine;
    private Renderer renderer;
    private Scene scene;
    private View filamentView;
    private Camera camera;
    private SwapChain swapChain;
    private IndirectLight indirectLight;
    private int cameraEntity = 0;
    private int keyLightEntity = 0;
    private int rimLightEntity = 0;

    private UbershaderProvider materialProvider;
    private AssetLoader assetLoader;
    private ResourceLoader resourceLoader;
    private FilamentAsset currentAsset;
    private FilamentInstance currentInstance;
    private Animator currentAnimator;
    private final float[] baseRootMat = new float[16];
    private boolean hasBaseRootMat = false;

    private final Choreographer choreographer = Choreographer.getInstance();
    private boolean active = true;
    private boolean destroyed = false;
    private long startTimeNs = 0L;

    private int layoutWidth = 0;
    private int layoutHeight = 0;

    // Resolution preview (only scaled inside 02 GRAPHICS)
    private boolean graphicsPreviewActive = false;
    private float previewResScale = 1.0f;
    private boolean previewFxaa = true;
    private boolean previewShadows = true;

    // Camera & orbit state
    private float userYawDeg = 0f;
    private float userPitchDeg = 8f;
    private float userZoom = 1.0f;

    private float targetPresetYawDeg = -14f;
    private float targetPresetPitchDeg = 8f;
    private float targetPresetZoom = 1.0f;
    private float targetFocusY = -0.18f;

    private float currentYawDeg = -14f;
    private float currentPitchDeg = 8f;
    private float currentZoom = 1.0f;
    private float currentFocusY = -0.18f;

    private int targetAccentColor = Color.parseColor("#FF7A1A");
    private String currentSlotKey = "main";
    private String loadedSourceTag = "";
    private int animMode = 0; // 0 = Idle, 1 = CombatReady

    // Touch detectors
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private float lastTouchX = 0f;
    private float lastTouchY = 0f;
    private boolean isDragging = false;
    private float stageHeightRatio = 0.50f;

    // Main-menu-only gyro / tilt parallax
    private final SensorManager sensorManager;
    private Sensor tiltSensor;
    private boolean usingRotationVector = false;
    private boolean gyroAllowed = true;
    private boolean gyroRegistered = false;
    private float gyroYawOffset = 0f;
    private float gyroPitchOffset = 0f;
    private boolean hasBaseTilt = false;
    private float baseAzimuthDeg = 0f;
    private float basePitchDeg = 0f;

    public NinjaStage3DView(Context context) {
        super(context);
        this.appContext = context.getApplicationContext();
        this.sensorManager = (SensorManager) this.appContext.getSystemService(Context.SENSOR_SERVICE);
        if (this.sensorManager != null) {
            Sensor rv = this.sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (rv != null) {
                tiltSensor = rv;
                usingRotationVector = true;
            } else {
                tiltSensor = this.sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                usingRotationVector = false;
            }
        }

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                // Pinch out (factor > 1) -> zoom in (smaller camera distance)
                userZoom = clamp(userZoom / Math.max(0.5f, Math.min(2.0f, factor)), 0.36f, 1.85f);
                return true;
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                userYawDeg = 0f;
                userPitchDeg = 8f;
                userZoom = 1.0f;
                return true;
            }
        });

        initFilament();
    }

    private void initFilament() {
        try {
            if (!libsLoaded) {
                Filament.init();
                Gltfio.init();
                libsLoaded = true;
            }

            engine = Engine.create();
            renderer = engine.createRenderer();
            scene = engine.createScene();
            filamentView = engine.createView();
            cameraEntity = EntityManager.get().create();
            camera = engine.createCamera(cameraEntity);

            filamentView.setScene(scene);
            filamentView.setCamera(camera);
            filamentView.setBlendMode(View.BlendMode.TRANSLUCENT);
            filamentView.setAntiAliasing(View.AntiAliasing.FXAA);
            filamentView.setShadowingEnabled(true);

            Renderer.ClearOptions clearOptions = new Renderer.ClearOptions();
            clearOptions.clear = true;
            clearOptions.clearColor = new float[]{0f, 0f, 0f, 0f};
            renderer.setClearOptions(clearOptions);

            indirectLight = new IndirectLight.Builder()
                    .irradiance(1, new float[]{0.85f, 0.85f, 0.90f})
                    .intensity(22000f)
                    .build(engine);
            scene.setIndirectLight(indirectLight);

            keyLightEntity = EntityManager.get().create();
            new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                    .color(1.0f, 0.96f, 0.92f)
                    .intensity(95000f)
                    .direction(-0.45f, -0.75f, -0.55f)
                    .castShadows(true)
                    .build(engine, keyLightEntity);
            scene.addEntity(keyLightEntity);

            rimLightEntity = EntityManager.get().create();
            new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                    .color(1.0f, 0.48f, 0.10f)
                    .intensity(110000f)
                    .direction(0.55f, -0.20f, 0.78f)
                    .castShadows(false)
                    .build(engine, rimLightEntity);
            scene.addEntity(rimLightEntity);

            materialProvider = new UbershaderProvider(engine);
            assetLoader = new AssetLoader(engine, materialProvider, EntityManager.get());
            resourceLoader = new ResourceLoader(engine);

            uiHelper = new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK);
            uiHelper.setOpaque(false);
            uiHelper.setRenderCallback(this);
            uiHelper.attachTo(this);

            loadModelForSlot(currentSlotKey, true);
        } catch (Throwable ignored) {
            // Safe fallback: if a device lacks GLES support, 2D NinjaStageView remains visible
        }
    }

    public boolean handleStageTouch(MotionEvent event) {
        if (event == null) return false;
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastTouchX = event.getX();
            lastTouchY = event.getY();
            isDragging = true;
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (event.getPointerCount() > 1 || scaleDetector.isInProgress()) {
                isDragging = false;
                return true;
            }
            if (isDragging) {
                float dx = event.getX() - lastTouchX;
                float dy = event.getY() - lastTouchY;
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                userYawDeg += dx * 0.45f;
                userPitchDeg = clamp(userPitchDeg + dy * 0.20f, -18f, 34f);
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isDragging = false;
            return true;
        }
        return false;
    }

    public void setStageState(String slotKey, int accentColor, int animMode, float stageRatio, boolean forceReload) {
        this.targetAccentColor = accentColor;
        this.animMode = animMode;
        this.stageHeightRatio = stageRatio;
        if (slotKey == null || slotKey.isEmpty()) slotKey = "main";
        boolean slotChanged = !slotKey.equals(this.currentSlotKey);
        this.currentSlotKey = slotKey;

        applyPresetForSlot(slotKey, stageRatio);
        updateRimLightColor(accentColor);

        if (slotChanged || forceReload) {
            loadModelForSlot(slotKey, forceReload);
        }
    }

    public void reloadModel() {
        loadModelForSlot(currentSlotKey, true);
    }

    public void reloadSlot(String slotKey) {
        if (slotKey == null || slotKey.isEmpty()) return;
        if (slotKey.equals(currentSlotKey) || "main".equals(slotKey)) {
            loadModelForSlot(currentSlotKey, true);
        }
    }

    public void setGraphicsPreview(boolean active, float resScale, boolean fxaa, int shadowQuality) {
        this.graphicsPreviewActive = active;
        this.previewResScale = active ? clamp(resScale, 0.35f, 1.0f) : 1.0f;
        this.previewFxaa = !active || fxaa;
        this.previewShadows = !active || shadowQuality > 0;
        applySurfaceResolution();
    }

    private void applySurfaceResolution() {
        if (engine == null || filamentView == null || uiHelper == null) return;
        filamentView.setAntiAliasing(previewFxaa ? View.AntiAliasing.FXAA : View.AntiAliasing.NONE);
        filamentView.setShadowingEnabled(previewShadows);

        if (layoutWidth > 0 && layoutHeight > 0) {
            float scale = graphicsPreviewActive ? previewResScale : 1.0f;
            int targetW = Math.max(96, Math.round(layoutWidth * scale));
            int targetH = Math.max(96, Math.round(layoutHeight * scale));
            if (uiHelper.getDesiredWidth() != targetW || uiHelper.getDesiredHeight() != targetH) {
                uiHelper.setDesiredSize(targetW, targetH);
            }
        }
    }

    private void applyPresetForSlot(String slotKey, float stageRatio) {
        // Position character nicely above the bottom menu based on how tall the open stage is
        float baseFocus = stageRatio >= 0.45f ? -0.18f : (stageRatio >= 0.36f ? -0.30f : -0.42f);
        targetFocusY = baseFocus;

        switch (slotKey) {
            case "graphics":
                targetPresetYawDeg = -22f;
                targetPresetPitchDeg = 10f;
                targetPresetZoom = 0.92f;
                break;
            case "performance":
                targetPresetYawDeg = 18f;
                targetPresetPitchDeg = 4f;
                targetPresetZoom = 0.98f;
                break;
            case "display":
                targetPresetYawDeg = -34f;
                targetPresetPitchDeg = 12f;
                targetPresetZoom = 1.06f;
                break;
            case "controls":
                targetPresetYawDeg = 28f;
                targetPresetPitchDeg = 14f;
                targetPresetZoom = 0.90f;
                break;
            case "save":
                targetPresetYawDeg = -18f;
                targetPresetPitchDeg = 6f;
                targetPresetZoom = 0.96f;
                break;
            case "engine":
                targetPresetYawDeg = 160f;
                targetPresetPitchDeg = 10f;
                targetPresetZoom = 1.02f;
                break;
            case "system":
                targetPresetYawDeg = 0f;
                targetPresetPitchDeg = 18f;
                targetPresetZoom = 1.12f;
                break;
            default: // main / 01 PLAY
                targetPresetYawDeg = -14f;
                targetPresetPitchDeg = 8f;
                targetPresetZoom = 1.0f;
                break;
        }
    }

    private void updateRimLightColor(int color) {
        if (engine == null || rimLightEntity == 0) return;
        LightManager lm = engine.getLightManager();
        int inst = lm.getInstance(rimLightEntity);
        if (inst != 0) {
            lm.setColor(inst,
                    Color.red(color) / 255f,
                    Color.green(color) / 255f,
                    Color.blue(color) / 255f);
        }
    }

    private void loadModelForSlot(String slotKey, boolean forceReload) {
        if (engine == null || assetLoader == null || resourceLoader == null) return;

        ModelSource src = resolveModelSource(slotKey);
        if (!forceReload && src.tag.equals(loadedSourceTag) && currentAsset != null) {
            return;
        }

        ByteBuffer glbData = readSourceBuffer(src);
        if (glbData == null) {
            glbData = ProceduralShinobiGlb.build();
            src = new ModelSource("procedural", null, null);
        }

        destroyCurrentAsset();

        FilamentAsset asset = assetLoader.createAsset(glbData);
        if (asset == null) {
            if (!"procedural".equals(src.tag)) {
                glbData = ProceduralShinobiGlb.build();
                src = new ModelSource("procedural", null, null);
                asset = assetLoader.createAsset(glbData);
            }
            if (asset == null) return;
        }

        resourceLoader.loadResources(asset);
        asset.releaseSourceData();
        scene.addEntities(asset.getEntities());

        currentAsset = asset;
        currentInstance = asset.getInstance();
        currentAnimator = currentInstance != null ? currentInstance.getAnimator() : null;
        loadedSourceTag = src.tag;

        // Auto-normalize scale and rest model feet at y = 0
        hasBaseRootMat = false;
        TransformManager tm = engine.getTransformManager();
        int rootInst = tm.getInstance(asset.getRoot());
        if (rootInst != 0) {
            Box box = asset.getBoundingBox();
            float[] center = box.getCenter();
            float[] half = box.getHalfExtent();
            float maxDim = Math.max(half[0] * 2f, Math.max(half[1] * 2f, half[2] * 2f));
            float normScale = 1.65f / Math.max(0.01f, maxDim);

            Matrix.setIdentityM(baseRootMat, 0);
            Matrix.scaleM(baseRootMat, 0, normScale, normScale, normScale);
            Matrix.translateM(baseRootMat, 0, -center[0], -(center[1] - half[1]), -center[2]);
            tm.setTransform(rootInst, baseRootMat);
            hasBaseRootMat = true;
        }
    }

    private static final class ModelSource {
        final String tag;
        final File file;
        final String assetPath;

        ModelSource(String tag, File file, String assetPath) {
            this.tag = tag;
            this.file = file;
            this.assetPath = assetPath;
        }
    }

    private ModelSource resolveModelSource(String slotKey) {
        File modelsDir = new File(appContext.getFilesDir(), "models");
        File slotFile = new File(modelsDir, slotKey + ".glb");
        if (slotFile.exists() && slotFile.length() > 12) {
            return new ModelSource("file:" + slotKey + ":" + slotFile.lastModified(), slotFile, null);
        }

        File cpkSlotFile = NarutoCpkModelExtractor.getCpkCacheFile(appContext, slotKey);
        if (cpkSlotFile.exists() && cpkSlotFile.length() > 64) {
            return new ModelSource("cpk:" + slotKey + ":" + cpkSlotFile.lastModified(), cpkSlotFile, null);
        }

        String[] bundled = null;
        try {
            bundled = appContext.getAssets().list("models");
            if (bundled != null) {
                for (String name : bundled) {
                    if (name.equalsIgnoreCase(slotKey + ".glb")) {
                        return new ModelSource("asset:" + name, null, "models/" + name);
                    }
                }
            }
        } catch (Exception ignored) {}

        File mainFile = new File(modelsDir, "main.glb");
        if (mainFile.exists() && mainFile.length() > 12) {
            return new ModelSource("file:main:" + mainFile.lastModified(), mainFile, null);
        }

        File cpkMainFile = NarutoCpkModelExtractor.getCpkCacheFile(appContext, "main");
        if (cpkMainFile.exists() && cpkMainFile.length() > 64) {
            return new ModelSource("cpk:main:" + cpkMainFile.lastModified(), cpkMainFile, null);
        }

        if (bundled != null) {
            for (String name : bundled) {
                if (name.equalsIgnoreCase("main.glb")) {
                    return new ModelSource("asset:" + name, null, "models/" + name);
                }
            }
            for (String name : bundled) {
                if (name.toLowerCase().endsWith(".glb")) {
                    return new ModelSource("asset:" + name, null, "models/" + name);
                }
            }
        }
        return new ModelSource("procedural", null, null);
    }

    private ByteBuffer readSourceBuffer(ModelSource src) {
        if ("procedural".equals(src.tag)) {
            return ProceduralShinobiGlb.build();
        }
        try (InputStream is = src.file != null
                ? new FileInputStream(src.file)
                : appContext.getAssets().open(src.assetPath)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            byte[] bytes = bos.toByteArray();
            ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length);
            direct.put(bytes);
            direct.flip();
            return direct;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String getSlotLabel(Context ctx, String slotKey) {
        File f = new File(ctx.getFilesDir(), "models/" + slotKey + ".glb");
        if (f.exists() && f.length() > 12) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
            return prefs.getString(PREF_MODEL_PREFIX + slotKey, slotKey + ".glb");
        }
        File cpkFile = NarutoCpkModelExtractor.getCpkCacheFile(ctx, slotKey);
        if (cpkFile.exists() && cpkFile.length() > 64) {
            String srcName = NarutoCpkModelExtractor.getCachedCpkSourceName(ctx, slotKey);
            return srcName.isEmpty() ? ("CPK (" + slotKey + ")") : srcName;
        }
        try {
            String[] bundled = ctx.getAssets().list("models");
            if (bundled != null) {
                for (String name : bundled) {
                    if (name.equalsIgnoreCase(slotKey + ".glb")) {
                        return "Bawaan APK (" + name + ")";
                    }
                }
            }
        } catch (Exception ignored) {}
        return "Default Shinobi 3D";
    }

    private void destroyCurrentAsset() {
        if (currentAsset != null && scene != null && assetLoader != null) {
            try {
                scene.removeEntities(currentAsset.getEntities());
                assetLoader.destroyAsset(currentAsset);
            } catch (Throwable ignored) {}
        }
        currentAsset = null;
        currentInstance = null;
        currentAnimator = null;
    }

    public void setGyroEnabled(boolean enabled) {
        this.gyroAllowed = enabled;
        if (!enabled) {
            gyroYawOffset = 0f;
            gyroPitchOffset = 0f;
            hasBaseTilt = false;
            unregisterGyro();
        } else if (active && !destroyed) {
            registerGyro();
        }
    }

    private void registerGyro() {
        if (sensorManager == null || tiltSensor == null || gyroRegistered || !gyroAllowed) return;
        hasBaseTilt = false;
        try {
            sensorManager.registerListener(this, tiltSensor, SensorManager.SENSOR_DELAY_GAME);
            gyroRegistered = true;
        } catch (Throwable ignored) {}
    }

    private void unregisterGyro() {
        if (sensorManager != null && gyroRegistered) {
            try {
                sensorManager.unregisterListener(this);
            } catch (Throwable ignored) {}
        }
        gyroRegistered = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!gyroAllowed || !active || destroyed || event == null || event.values == null) return;
        if (usingRotationVector && event.values.length >= 3) {
            float[] rotMat = new float[9];
            float[] orient = new float[3];
            SensorManager.getRotationMatrixFromVector(rotMat, event.values);
            SensorManager.getOrientation(rotMat, orient);
            float yawDeg = (float) Math.toDegrees(orient[0]);
            float pitchDeg = (float) Math.toDegrees(orient[1]);
            float rollDeg = (float) Math.toDegrees(orient[2]);
            if (!hasBaseTilt) {
                baseAzimuthDeg = rollDeg;
                basePitchDeg = pitchDeg;
                hasBaseTilt = true;
                return;
            }
            float dRoll = clamp(rollDeg - baseAzimuthDeg, -30f, 30f);
            float dPitch = clamp(pitchDeg - basePitchDeg, -25f, 25f);
            gyroYawOffset = clamp(-dRoll * 0.55f, -15f, 15f);
            gyroPitchOffset = clamp(dPitch * 0.35f, -8f, 8f);
            // Gently recenter baseline so hand shift feels natural
            baseAzimuthDeg += (rollDeg - baseAzimuthDeg) * 0.015f;
            basePitchDeg += (pitchDeg - basePitchDeg) * 0.015f;
        } else if (!usingRotationVector && event.values.length >= 3) {
            // Accelerometer tilt fallback for devices without hardware gyroscope
            float ax = event.values[0];
            float ay = event.values[1];
            if (!hasBaseTilt) {
                baseAzimuthDeg = ax;
                basePitchDeg = ay;
                hasBaseTilt = true;
                return;
            }
            gyroYawOffset = clamp((ax - baseAzimuthDeg) * 3.2f, -14f, 14f);
            gyroPitchOffset = clamp(-(ay - basePitchDeg) * 2.2f, -8f, 8f);
            baseAzimuthDeg += (ax - baseAzimuthDeg) * 0.012f;
            basePitchDeg += (ay - basePitchDeg) * 0.012f;
        }
        float unused = 0f;
        if (unused != 0f) {
            hasBaseTilt = false;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    public void onResume() {
        active = true;
        startTimeNs = 0L;
        if (!destroyed) {
            choreographer.removeFrameCallback(this);
            choreographer.postFrameCallback(this);
            if (gyroAllowed) registerGyro();
        }
    }

    public void onPause() {
        active = false;
        unregisterGyro();
        choreographer.removeFrameCallback(this);
    }

    public void onDestroy() {
        destroyed = true;
        active = false;
        unregisterGyro();
        choreographer.removeFrameCallback(this);
        if (uiHelper != null) {
            uiHelper.detach();
        }
        if (engine != null) {
            destroyCurrentAsset();
            if (resourceLoader != null) resourceLoader.destroy();
            if (assetLoader != null) assetLoader.destroy();
            if (materialProvider != null) {
                materialProvider.destroyMaterials();
                materialProvider.destroy();
            }
            if (swapChain != null) {
                engine.destroySwapChain(swapChain);
                swapChain = null;
            }
            if (keyLightEntity != 0) {
                scene.removeEntity(keyLightEntity);
                engine.destroyEntity(keyLightEntity);
            }
            if (rimLightEntity != 0) {
                scene.removeEntity(rimLightEntity);
                engine.destroyEntity(rimLightEntity);
            }
            if (indirectLight != null) {
                engine.destroyIndirectLight(indirectLight);
            }
            engine.destroyRenderer(renderer);
            engine.destroyView(filamentView);
            engine.destroyScene(scene);
            if (cameraEntity != 0) {
                engine.destroyCameraComponent(cameraEntity);
                EntityManager.get().destroy(cameraEntity);
            }
            engine.destroy();
            engine = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            layoutWidth = w;
            layoutHeight = h;
            applySurfaceResolution();
        }
    }

    @Override
    public void onNativeWindowChanged(Surface surface) {
        if (engine == null || uiHelper == null) return;
        if (swapChain != null) {
            engine.destroySwapChain(swapChain);
            swapChain = null;
        }
        swapChain = engine.createSwapChain(surface, uiHelper.getSwapChainFlags());
    }

    @Override
    public void onDetachedFromSurface() {
        if (engine != null && swapChain != null) {
            engine.destroySwapChain(swapChain);
            engine.flushAndWait();
            swapChain = null;
        }
    }

    @Override
    public void onResized(int width, int height) {
        if (filamentView == null || camera == null || width <= 0 || height <= 0) return;
        filamentView.setViewport(new Viewport(0, 0, width, height));
        double aspect = layoutWidth > 0 && layoutHeight > 0
                ? (double) layoutWidth / (double) layoutHeight
                : (double) width / (double) height;
        camera.setProjection(46.0, aspect, 0.05, 60.0, Camera.Fov.VERTICAL);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (destroyed || !active) return;
        choreographer.postFrameCallback(this);

        if (engine == null || uiHelper == null || !uiHelper.isReadyToRender() || swapChain == null) {
            return;
        }

        if (startTimeNs == 0L) startTimeNs = frameTimeNanos;
        float elapsedSec = (frameTimeNanos - startTimeNs) / 1_000_000_000f;

        // Update skeletal / node animation (or gentle root breathing for static custom .glb imports)
        if (currentAnimator != null && currentAnimator.getAnimationCount() > 0) {
            int clip = animMode < currentAnimator.getAnimationCount() ? animMode : 0;
            float dur = Math.max(0.1f, currentAnimator.getAnimationDuration(clip));
            currentAnimator.applyAnimation(clip, elapsedSec % dur);
            currentAnimator.updateBoneMatrices();
        } else if (currentAsset != null && hasBaseRootMat) {
            TransformManager tm = engine.getTransformManager();
            int rootInst = tm.getInstance(currentAsset.getRoot());
            if (rootInst != 0) {
                float breath = (float) Math.sin(elapsedSec * 2.2f);
                float[] animMat = new float[16];
                float[] offsetMat = new float[16];
                Matrix.setIdentityM(offsetMat, 0);
                Matrix.translateM(offsetMat, 0, 0f, breath * 0.015f, 0f);
                Matrix.rotateM(offsetMat, 0, (float) Math.sin(elapsedSec * 1.1f) * 2.5f, 0f, 1f, 0f);
                Matrix.multiplyMM(animMat, 0, offsetMat, 0, baseRootMat, 0);
                tm.setTransform(rootInst, animMat);
            }
        }

        // Smooth camera interpolation + gentle idle sway + main-menu-only gyro parallax
        float activeGyroYaw = gyroAllowed ? gyroYawOffset : 0f;
        float activeGyroPitch = gyroAllowed ? gyroPitchOffset : 0f;
        float desiredYaw = targetPresetYawDeg + userYawDeg + activeGyroYaw + (float) Math.sin(elapsedSec * 0.7f) * 3.5f;
        float desiredPitch = clamp(targetPresetPitchDeg + userPitchDeg + activeGyroPitch, -18f, 40f);
        float desiredZoom = clamp(targetPresetZoom * userZoom, 0.36f, 1.85f);

        currentYawDeg += (desiredYaw - currentYawDeg) * 0.14f;
        currentPitchDeg += (desiredPitch - currentPitchDeg) * 0.14f;
        currentZoom += (desiredZoom - currentZoom) * 0.16f;
        currentFocusY += (targetFocusY - currentFocusY) * 0.14f;

        double dist = 5.6 * currentZoom;
        double yawRad = Math.toRadians(currentYawDeg);
        double pitchRad = Math.toRadians(currentPitchDeg);

        double cx = dist * Math.cos(pitchRad) * Math.sin(yawRad);
        double cy = 0.85 + dist * Math.sin(pitchRad);
        double cz = dist * Math.cos(pitchRad) * Math.cos(yawRad);

        camera.lookAt(cx, cy, cz, 0.0, currentFocusY, 0.0, 0.0, 1.0, 0.0);

        if (renderer.beginFrame(swapChain, frameTimeNanos)) {
            renderer.render(filamentView);
            renderer.endFrame();
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
