package com.winlator.cmod.naruto;

import android.opengl.Matrix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds rigged, skinned, and animated glTF 2.0 (.glb) models for extracted
 * Naruto Storm CPK characters, and parses CC2 nuccChunkAnm battle-idle ("wait")
 * motions from *mot*.xfbin / *anm*.xfbin archives with a safe skeletal idle fallback.
 */
public final class NarutoAnmGlbHelper {
    private NarutoAnmGlbHelper() {}

    public static final class RigNode {
        public int index;
        public String name = "";
        public int parentIndex = -1;
        public float[] pos = {0f, 0f, 0f};
        public float[] rotDeg = {0f, 0f, 0f};
        public float[] scale = {1f, 1f, 1f};
        public float[] localQuat = {0f, 0f, 0f, 1f};
        public float[] worldMatrix = new float[16];
        public float[] invBindMatrix = new float[16];
    }

    public static final class SkinnedPrimitive {
        public float[] positions;
        public float[] normals;
        public float[] uvs;
        public int[] joints;     // 4 joint indices per vertex (clamped to skeleton range)
        public float[] weights;  // 4 normalized weights per vertex
        public int[] indices;
        public int texturePngIndex = -1;
    }

    public static final class BoneTrack {
        public int nodeIndex;
        public float[] times;
        public float[] translations; // 3 * times.length (optional)
        public float[] rotations;    // 4 * times.length xyzw quat (optional)
        public float[] scales;       // 3 * times.length (optional)
    }

    public static final class DecodedAnimation {
        public String name = "BattleIdle";
        public String sourceLabel = "";
        public boolean fromNuccAnm = false;
        public float durationSec = 2.4f;
        public final List<BoneTrack> tracks = new ArrayList<>();
    }

    /**
     * Converts CC2 ZYX Euler degrees (matching Matrix.rotateM Z -> Y -> X order) to glTF xyzw quaternion.
     */
    public static float[] eulerDegZYXToQuat(float rxDeg, float ryDeg, float rzDeg) {
        double hx = Math.toRadians(rxDeg) * 0.5;
        double hy = Math.toRadians(ryDeg) * 0.5;
        double hz = Math.toRadians(rzDeg) * 0.5;

        double cx = Math.cos(hx), sx = Math.sin(hx);
        double cy = Math.cos(hy), sy = Math.sin(hy);
        double cz = Math.cos(hz), sz = Math.sin(hz);

        // q = qz * qy * qx
        float w = (float) (cz * cy * cx + sz * sy * sx);
        float x = (float) (cz * cy * sx - sz * sy * cx);
        float y = (float) (cz * sy * cx + sz * cy * sx);
        float z = (float) (sz * cy * cx - cz * sy * sx);
        float len = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        if (len > 1e-6f) {
            x /= len;
            y /= len;
            z /= len;
            w /= len;
        } else {
            x = 0f; y = 0f; z = 0f; w = 1f;
        }
        return new float[]{x, y, z, w};
    }

    /**
     * Derives likely motion/animation archive filenames inside spc/ from a character body filename.
     * Example: "2nrtbod1.xfbin" -> ["2nrtmot1.xfbin", "2nrtmot0.xfbin", "2nrtmot.xfbin", "2nrtanm.xfbin"]
     */
    public static List<String> deriveMotionStemsForBody(String bodyFileName) {
        List<String> stems = new ArrayList<>();
        if (bodyFileName == null || bodyFileName.isEmpty()) return stems;
        String low = bodyFileName.toLowerCase(Locale.ROOT);
        int bodIdx = low.indexOf("bod");
        if (bodIdx > 0) {
            String prefix = low.substring(0, bodIdx);
            stems.add(prefix + "mot1.xfbin");
            stems.add(prefix + "mot0.xfbin");
            stems.add(prefix + "mot.xfbin");
            stems.add(prefix + "anm1.xfbin");
            stems.add(prefix + "anm.xfbin");
            if (prefix.length() >= 4 && Character.isDigit(prefix.charAt(0))) {
                String tail = prefix.substring(1);
                stems.add("2" + tail + "mot1.xfbin");
                stems.add("4" + tail + "mot1.xfbin");
            }
        }
        return stems;
    }

    /**
     * Scans a NUCC .xfbin container (such as 2nrtmot1.xfbin or bod1.xfbin) for the best
     * standing battle-idle ("wait") nuccChunkAnm chunk and converts valid tracks onto the skeleton.
     */
    public static DecodedAnimation extractWaitAnimationFromXfbin(byte[] xfbin, List<RigNode> skeleton) {
        if (xfbin == null || xfbin.length < 64 || skeleton == null || skeleton.isEmpty()) return null;
        try {
            ByteBuffer br = ByteBuffer.wrap(xfbin).order(ByteOrder.BIG_ENDIAN);
            byte[] magic = new byte[4];
            br.get(magic);
            if (!"NUCC".equals(new String(magic, StandardCharsets.US_ASCII))) return null;

            br.getInt();
            br.position(br.position() + 8);
            br.getInt();
            br.getInt();
            br.getShort();
            br.getShort();

            int chunkTypeCount = br.getInt();
            br.getInt();
            int filePathCount = br.getInt();
            br.getInt();
            int chunkNameCount = br.getInt();
            br.getInt();
            int chunkMapCount = br.getInt();
            br.getInt();
            int chunkMapIndicesCount = br.getInt();
            int chunkMapRefsCount = br.getInt();

            if (chunkTypeCount < 0 || chunkTypeCount > 4096 || chunkMapCount <= 0 || chunkMapCount > 65535) {
                return null;
            }

            String[] chunkTypes = new String[chunkTypeCount];
            for (int i = 0; i < chunkTypeCount; i++) chunkTypes[i] = readNtString(br);
            for (int i = 0; i < filePathCount; i++) readNtString(br);
            String[] chunkNames = new String[chunkNameCount];
            for (int i = 0; i < chunkNameCount; i++) chunkNames[i] = readNtString(br);

            int align = (4 - (br.position() & 3)) & 3;
            br.position(br.position() + align);

            String[] mapType = new String[chunkMapCount];
            String[] mapName = new String[chunkMapCount];
            for (int i = 0; i < chunkMapCount; i++) {
                int tIdx = br.getInt();
                br.getInt();
                int nIdx = br.getInt();
                mapType[i] = (tIdx >= 0 && tIdx < chunkTypes.length) ? chunkTypes[tIdx] : "";
                mapName[i] = (nIdx >= 0 && nIdx < chunkNames.length) ? chunkNames[nIdx] : "";
            }
            if (chunkMapRefsCount * 8L > br.remaining()) return null;
            br.position(br.position() + chunkMapRefsCount * 8);

            if (chunkMapIndicesCount * 4L > br.remaining()) return null;
            int[] chunkMapIndices = new int[chunkMapIndicesCount];
            for (int i = 0; i < chunkMapIndicesCount; i++) chunkMapIndices[i] = br.getInt();

            // Build fast lookup from lowercase bone name -> node index (node index = boneIndex + 1 in glTF)
            Map<String, Integer> boneNameToIndex = new HashMap<>();
            for (RigNode node : skeleton) {
                if (node.name != null && !node.name.isEmpty()) {
                    boneNameToIndex.put(normalizeBoneName(node.name), node.index);
                }
            }

            int bestScore = Integer.MIN_VALUE;
            String bestChunkName = "";
            byte[] bestAnmBytes = null;
            List<String> bestPageBones = null;

            int curPageStart = 0;
            List<String> curPageCoordNames = new ArrayList<>();
            while (br.remaining() >= 12) {
                int chunkSize = br.getInt();
                int localMapIdx = br.getInt();
                br.getShort(); // nuccId
                br.getShort();
                if (chunkSize < 0 || chunkSize > br.remaining()) break;
                byte[] data = new byte[chunkSize];
                br.get(data);

                int pageIdxPos = curPageStart + localMapIdx;
                if (pageIdxPos < 0 || pageIdxPos >= chunkMapIndices.length) continue;
                int globalIdx = chunkMapIndices[pageIdxPos];
                if (globalIdx < 0 || globalIdx >= chunkMapCount) continue;

                String type = mapType[globalIdx];
                String name = mapName[globalIdx];
                if ("nuccChunkPage".equalsIgnoreCase(type)) {
                    if (data.length >= 8) {
                        ByteBuffer pb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
                        int pageSize = pb.getInt();
                        curPageStart += Math.max(0, pageSize);
                        curPageCoordNames.clear();
                    }
                } else if ("nuccChunkCoord".equalsIgnoreCase(type)) {
                    curPageCoordNames.add(name);
                } else if ("nuccChunkAnm".equalsIgnoreCase(type) && data.length >= 32) {
                    int score = scoreWaitClipName(name);
                    if (score > bestScore) {
                        bestScore = score;
                        bestChunkName = name;
                        bestAnmBytes = data;
                        bestPageBones = new ArrayList<>(curPageCoordNames);
                    }
                }
            }

            if (bestAnmBytes == null || bestScore < 0) return null;
            return parseNuccAnmChunk(bestChunkName, bestAnmBytes, bestPageBones, skeleton, boneNameToIndex);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int scoreWaitClipName(String rawName) {
        if (rawName == null) return -100;
        String n = rawName.toLowerCase(Locale.ROOT);
        int score = 0;
        if (n.contains("wait")) score += 100;
        else if (n.contains("idle") || n.contains("stay")) score += 80;
        else if (n.endsWith("_000") || n.endsWith("_00") || n.contains("cmn00")) score += 40;
        else if (n.contains("stand")) score += 30;
        else return -50;

        // Avoid victory, hit, attack, dash, menu, facial/camera-only clips
        String[] avoid = {"atk", "cmb", "combo", "dmg", "damage", "hit", "down", "die", "dead",
                "dash", "jump", "guard", "win", "lose", "run", "walk", "cam", "eye", "face", "lip", "awaken"};
        for (String a : avoid) {
            if (n.contains(a)) score -= 120;
        }
        if (n.contains("mt_wait") || n.endsWith("_wait") || n.contains("cmn_wait")) {
            score += 40;
        }
        return score;
    }

    /**
     * Decodes standard uncompressed / half-float CC2 nuccChunkAnm curves into validated bone tracks.
     * Strict sanity checks ensure exotic compressed curve formats fall back cleanly without twisting meshes.
     */
    private static DecodedAnimation parseNuccAnmChunk(
            String chunkName,
            byte[] data,
            List<String> pageCoordNames,
            List<RigNode> skeleton,
            Map<String, Integer> boneNameToIndex
    ) {
        if (data.length < 28) return null;
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);

        int frameCount = bb.getInt();
        int frameSize = bb.getInt();
        int entryCount = bb.getShort() & 0xFFFF;
        int isLooped = bb.getShort() & 0xFFFF;
        int clumpCount = bb.getShort() & 0xFFFF;
        int otherCount = bb.getShort() & 0xFFFF;
        int unknown = bb.getInt();
        int curveCount = bb.getInt();

        if (frameCount < 2 || frameCount > 1200 || entryCount == 0 || entryCount > 512
                || clumpCount > 64 || curveCount <= 0 || curveCount > 4096) {
            return null;
        }

        float fps = 30f;
        float durationSec = Math.max(0.4f, Math.min(10.0f, frameCount / fps));

        // Skip clump & coord entry header tables safely while verifying bounds
        // Each clump header: 4-byte clumpIdx + 2-byte boneCount + 2-byte modelCount + bone/model indices
        List<Integer> entryToSkeletonBone = new ArrayList<>();
        for (int c = 0; c < clumpCount; c++) {
            if (bb.remaining() < 8) return null;
            bb.getInt(); // clumpLocalIdx
            int boneRefCount = bb.getShort() & 0xFFFF;
            int mdlRefCount = bb.getShort() & 0xFFFF;
            if (boneRefCount > 512 || mdlRefCount > 256 || bb.remaining() < (boneRefCount + mdlRefCount) * 4) {
                return null;
            }
            for (int b = 0; b < boneRefCount; b++) {
                int localCoord = bb.getInt();
                int targetBoneIdx = -1;
                if (pageCoordNames != null && localCoord >= 0 && localCoord < pageCoordNames.size()) {
                    Integer mapped = boneNameToIndex.get(normalizeBoneName(pageCoordNames.get(localCoord)));
                    if (mapped != null) targetBoneIdx = mapped;
                }
                if (targetBoneIdx < 0 && localCoord >= 0 && localCoord < skeleton.size()) {
                    targetBoneIdx = localCoord;
                }
                entryToSkeletonBone.add(targetBoneIdx);
            }
            bb.position(bb.position() + mdlRefCount * 4);
        }

        // Skip other entries (6 ints or pairs depending on version; we only animate bones)
        // Parse entries: each entry has clumpIdx (2), boneIdx (2), curveCount (2), curveFormat (2)
        // Note: In Storm 4 (0x79), entries can vary slightly; scan carefully and validate curve payloads.
        Map<Integer, BoneTrack> tracksByNode = new HashMap<>();
        int maxSampleFrames = Math.min(frameCount, 48);
        int frameStep = Math.max(1, frameCount / maxSampleFrames);

        while (bb.remaining() >= 12) {
            int entryPos = bb.position();
            int clumpIdx = bb.getShort() & 0xFFFF;
            int boneIdx = bb.getShort() & 0xFFFF;
            int localCurves = bb.getShort() & 0xFFFF;
            int unkFlags = bb.getShort() & 0xFFFF;
            if (clumpIdx > 64 || localCurves == 0 || localCurves > 16) {
                bb.position(entryPos);
                break;
            }

            int targetBone = -1;
            if (boneIdx < entryToSkeletonBone.size()) {
                targetBone = entryToSkeletonBone.get(boneIdx);
            } else if (boneIdx < skeleton.size()) {
                targetBone = boneIdx;
            }

            boolean ok = true;
            for (int ci = 0; ci < localCurves; ci++) {
                if (bb.remaining() < 8) { ok = false; break; }
                int curveIdx = bb.getShort() & 0xFFFF;
                int curveFormat = bb.getShort() & 0xFFFF;
                int kfCount = bb.getShort() & 0xFFFF;
                int curveSizeBytes = bb.getShort() & 0xFFFF;

                if (curveSizeBytes <= 0 || curveSizeBytes > bb.remaining() || kfCount == 0 || kfCount > 2400) {
                    ok = false;
                    break;
                }
                int payloadStart = bb.position();
                // Standard uncompressed CC2 float3 / quat4 / short3-quat curves:
                // curveFormat 0x05/0x06: vec3 float32 keyframes (translation or scale)
                // curveFormat 0x08/0x0C: quat4 float32 or short4 normalized keyframes (rotation)
                if (targetBone >= 0 && targetBone < skeleton.size()) {
                    int nodeIdx = 1 + targetBone; // node 0 = root
                    if ((curveFormat == 0x05 || curveFormat == 0x08) && curveSizeBytes == kfCount * 16) {
                        // Timed or padded float4 (quat) keyframes
                        List<Float> tList = new ArrayList<>();
                        List<Float> qList = new ArrayList<>();
                        boolean sane = true;
                        for (int k = 0; k < kfCount; k += frameStep) {
                            int kOff = payloadStart + k * 16;
                            float qx = bb.getFloat(kOff);
                            float qy = bb.getFloat(kOff + 4);
                            float qz = bb.getFloat(kOff + 8);
                            float qw = bb.getFloat(kOff + 12);
                            float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
                            if (!Float.isFinite(len) || len < 0.5f || len > 1.5f) {
                                sane = false;
                                break;
                            }
                            tList.add((k / (float) Math.max(1, frameCount - 1)) * durationSec);
                            qList.add(qx / len); qList.add(qy / len); qList.add(qz / len); qList.add(qw / len);
                        }
                        if (sane && tList.size() >= 2) {
                            BoneTrack tr = tracksByNode.computeIfAbsent(nodeIdx, id -> new BoneTrack());
                            tr.nodeIndex = nodeIdx;
                            tr.times = toFloatArray(tList);
                            tr.rotations = toFloatArray(qList);
                        }
                    } else if ((curveFormat == 0x0C || curveFormat == 0x0E) && curveSizeBytes == kfCount * 8) {
                        // Quantized int16 XYZW quaternion (/ 32767.0)
                        List<Float> tList = new ArrayList<>();
                        List<Float> qList = new ArrayList<>();
                        boolean sane = true;
                        for (int k = 0; k < kfCount; k += frameStep) {
                            int kOff = payloadStart + k * 8;
                            float qx = bb.getShort(kOff) / 32767f;
                            float qy = bb.getShort(kOff + 2) / 32767f;
                            float qz = bb.getShort(kOff + 4) / 32767f;
                            float qw = bb.getShort(kOff + 6) / 32767f;
                            float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
                            if (!Float.isFinite(len) || len < 0.7f || len > 1.3f) {
                                sane = false;
                                break;
                            }
                            tList.add((k / (float) Math.max(1, frameCount - 1)) * durationSec);
                            qList.add(qx / len); qList.add(qy / len); qList.add(qz / len); qList.add(qw / len);
                        }
                        if (sane && tList.size() >= 2) {
                            BoneTrack tr = tracksByNode.computeIfAbsent(nodeIdx, id -> new BoneTrack());
                            tr.nodeIndex = nodeIdx;
                            tr.times = toFloatArray(tList);
                            tr.rotations = toFloatArray(qList);
                        }
                    }
                }
                bb.position(payloadStart + curveSizeBytes);
            }
            if (!ok) break;
        }

        if (tracksByNode.size() < 3) {
            return null;
        }
        DecodedAnimation out = new DecodedAnimation();
        out.name = "BattleIdle_Wait";
        out.sourceLabel = "Anm: " + chunkName;
        out.fromNuccAnm = true;
        out.durationSec = durationSec;
        out.tracks.addAll(tracksByNode.values());
        return out;
    }

    /**
     * Generates a clean, loopable Shinobi Battle-Idle animation mapped onto real skeleton bones
     * (spine/chest/head/shoulders/hips) when *mot*.xfbin isn't decoded natively, or onto root node 0.
     */
    public static DecodedAnimation buildProceduralBattleIdle(List<RigNode> skeleton) {
        DecodedAnimation anim = new DecodedAnimation();
        anim.name = "BattleIdle_Stance";
        anim.durationSec = 2.6f;
        float[] times = {0.0f, 0.65f, 1.30f, 1.95f, 2.60f};

        if (skeleton != null && !skeleton.isEmpty()) {
            Set<Integer> animatedBones = new HashSet<>();
            for (RigNode node : skeleton) {
                String n = normalizeBoneName(node.name);
                boolean isHip = n.contains("pelvis") || n.contains("hips") || n.contains("waist") || n.equals("root") || n.contains("koshi");
                boolean isSpine = n.contains("spine") || n.contains("chest") || n.contains("mune") || n.contains("sebone");
                boolean isHead = n.contains("neck") || n.contains("head") || n.contains("atama") || n.contains("kubi");
                boolean isShoulderL = (n.contains("arm") || n.contains("kata") || n.contains("shoulder")) && (n.endsWith("l") || n.contains("_l") || n.contains("left"));
                boolean isShoulderR = (n.contains("arm") || n.contains("kata") || n.contains("shoulder")) && (n.endsWith("r") || n.contains("_r") || n.contains("right"));

                if (!isHip && !isSpine && !isHead && !isShoulderL && !isShoulderR) continue;
                if (!animatedBones.add(node.index)) continue;

                BoneTrack tr = new BoneTrack();
                tr.nodeIndex = 1 + node.index;
                tr.times = times;

                if (isHip) {
                    // Subtle knee/waist bounce in battle stance
                    float[] trans = new float[times.length * 3];
                    float[] dy = {0f, -0.012f, -0.020f, -0.012f, 0f};
                    for (int i = 0; i < times.length; i++) {
                        trans[i * 3] = node.pos[0];
                        trans[i * 3 + 1] = node.pos[1] + dy[i];
                        trans[i * 3 + 2] = node.pos[2];
                    }
                    tr.translations = trans;
                } else {
                    float[] rots = new float[times.length * 4];
                    float[] deltaPitch = isSpine
                            ? new float[]{0f, 1.6f, 3.0f, 1.6f, 0f}
                            : (isHead
                                ? new float[]{0f, -1.2f, -2.2f, -1.2f, 0f}
                                : new float[]{0f, 2.0f, 3.8f, 2.0f, 0f});
                    float[] deltaRoll = isShoulderL
                            ? new float[]{0f, 1.8f, 3.2f, 1.8f, 0f}
                            : (isShoulderR ? new float[]{0f, -1.8f, -3.2f, -1.8f, 0f} : new float[5]);

                    for (int i = 0; i < times.length; i++) {
                        float[] q = eulerDegZYXToQuat(
                                node.rotDeg[0] + deltaPitch[i],
                                node.rotDeg[1],
                                node.rotDeg[2] + deltaRoll[i]
                        );
                        rots[i * 4] = q[0];
                        rots[i * 4 + 1] = q[1];
                        rots[i * 4 + 2] = q[2];
                        rots[i * 4 + 3] = q[3];
                    }
                    tr.rotations = rots;
                }
                anim.tracks.add(tr);
                if (anim.tracks.size() >= 10) break;
            }
            if (!anim.tracks.isEmpty()) {
                anim.sourceLabel = "Rig Idle (" + anim.tracks.size() + " tulang)";
                return anim;
            }
        }

        // Fallback root breathing + slight ninja stance twist on node 0
        BoneTrack root = new BoneTrack();
        root.nodeIndex = 0;
        root.times = times;
        root.translations = new float[]{
                0f, 0.00f, 0f,
                0f, 0.020f, 0f,
                0f, 0.036f, 0f,
                0f, 0.020f, 0f,
                0f, 0.00f, 0f
        };
        float[] q0 = eulerDegZYXToQuat(0f, -2.5f, 0f);
        float[] q1 = eulerDegZYXToQuat(1.2f, 0.0f, 0.6f);
        float[] q2 = eulerDegZYXToQuat(2.0f, 2.5f, 0f);
        float[] q3 = eulerDegZYXToQuat(1.2f, 0.0f, -0.6f);
        root.rotations = new float[]{
                q0[0], q0[1], q0[2], q0[3],
                q1[0], q1[1], q1[2], q1[3],
                q2[0], q2[1], q2[2], q2[3],
                q3[0], q3[1], q3[2], q3[3],
                q0[0], q0[1], q0[2], q0[3]
        };
        anim.tracks.add(root);
        anim.sourceLabel = "Idle Sway";
        return anim;
    }

    /**
     * Packs primitives, textures, skeleton hierarchy, skin weights, and idle animation
     * into a complete Filament-compatible glTF 2.0 binary (.glb).
     */
    public static byte[] buildSkinnedAnimatedGlb(
            List<SkinnedPrimitive> primitives,
            List<byte[]> pngTextures,
            List<RigNode> skeleton,
            DecodedAnimation animation
    ) throws Exception {
        boolean hasRig = skeleton != null && !skeleton.isEmpty();
        boolean anySkinned = false;
        if (hasRig) {
            for (SkinnedPrimitive p : primitives) {
                if (p.joints != null && p.weights != null) {
                    anySkinned = true;
                    break;
                }
            }
        }
        boolean useSkin = hasRig && anySkinned;

        DecodedAnimation activeAnim = animation;
        if (activeAnim == null || activeAnim.tracks.isEmpty()) {
            activeAnim = buildProceduralBattleIdle(useSkin ? skeleton : null);
        }

        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        JSONArray bufferViews = new JSONArray();
        JSONArray accessors = new JSONArray();
        JSONArray meshPrimitives = new JSONArray();

        for (SkinnedPrimitive prim : primitives) {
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

            int posAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.positions, "VEC3", 34962, min, max);
            int nrmAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.normals, "VEC3", 34962, null, null);
            int uvAcc = appendFloatAccessor(bin, bufferViews, accessors, prim.uvs, "VEC2", 34962, null, null);
            int idxAcc = appendIndexAccessor(bin, bufferViews, accessors, prim.indices);

            JSONObject attrs = new JSONObject();
            attrs.put("POSITION", posAcc);
            attrs.put("NORMAL", nrmAcc);
            attrs.put("TEXCOORD_0", uvAcc);

            if (useSkin) {
                int[] joints = prim.joints;
                float[] weights = prim.weights;
                if (joints == null || weights == null || joints.length != vertCount * 4 || weights.length != vertCount * 4) {
                    joints = new int[vertCount * 4];
                    weights = new float[vertCount * 4];
                    for (int v = 0; v < vertCount; v++) weights[v * 4] = 1.0f;
                }
                int jointsAcc = appendJointsAccessor(bin, bufferViews, accessors, joints, skeleton.size());
                int weightsAcc = appendFloatAccessor(bin, bufferViews, accessors, weights, "VEC4", 34962, null, null);
                attrs.put("JOINTS_0", jointsAcc);
                attrs.put("WEIGHTS_0", weightsAcc);
            }

            JSONObject pObj = new JSONObject();
            pObj.put("attributes", attrs);
            pObj.put("indices", idxAcc);
            pObj.put("material", prim.texturePngIndex >= 0 ? (prim.texturePngIndex + 1) : 0);
            meshPrimitives.put(pObj);
        }

        // Materials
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

        // Build nodes & optional skin
        JSONArray nodes = new JSONArray();
        JSONArray skins = new JSONArray();
        if (useSkin) {
            int boneCount = skeleton.size();
            int meshNodeIdx = 1 + boneCount;

            // Children mapping for root & bones
            List<Integer> rootChildren = new ArrayList<>();
            Map<Integer, List<Integer>> boneChildren = new HashMap<>();
            for (RigNode rn : skeleton) {
                if (rn.parentIndex >= 0 && rn.parentIndex < rn.index) {
                    boneChildren.computeIfAbsent(rn.parentIndex, k -> new ArrayList<>()).add(1 + rn.index);
                } else {
                    rootChildren.add(1 + rn.index);
                }
            }
            rootChildren.add(meshNodeIdx);

            // Node 0: root
            JSONObject rootNode = new JSONObject();
            rootNode.put("name", "StageRoot");
            rootNode.put("children", new JSONArray(rootChildren));
            nodes.put(rootNode);

            // Nodes 1..boneCount: skeleton joints
            for (RigNode rn : skeleton) {
                JSONObject bNode = new JSONObject();
                bNode.put("name", (rn.name != null && !rn.name.isEmpty()) ? rn.name : ("bone_" + rn.index));
                bNode.put("translation", new JSONArray(Arrays.asList(
                        (double) safeFloat(rn.pos[0]), (double) safeFloat(rn.pos[1]), (double) safeFloat(rn.pos[2]))));
                bNode.put("rotation", new JSONArray(Arrays.asList(
                        (double) safeFloat(rn.localQuat[0]), (double) safeFloat(rn.localQuat[1]),
                        (double) safeFloat(rn.localQuat[2]), (double) safeFloat(rn.localQuat[3]))));
                bNode.put("scale", new JSONArray(Arrays.asList(
                        (double) safeScale(rn.scale[0]), (double) safeScale(rn.scale[1]), (double) safeScale(rn.scale[2]))));
                List<Integer> ch = boneChildren.get(rn.index);
                if (ch != null && !ch.isEmpty()) {
                    bNode.put("children", new JSONArray(ch));
                }
                nodes.put(bNode);
            }

            // Node meshNodeIdx: skinned mesh
            JSONObject meshNode = new JSONObject();
            meshNode.put("name", "ShinobiBody");
            meshNode.put("mesh", 0);
            meshNode.put("skin", 0);
            nodes.put(meshNode);

            // Inverse bind matrices MAT4
            float[] ibmData = new float[boneCount * 16];
            JSONArray jointArray = new JSONArray();
            for (int i = 0; i < boneCount; i++) {
                jointArray.put(1 + i);
                float[] inv = new float[16];
                if (!Matrix.invertM(inv, 0, skeleton.get(i).worldMatrix, 0)) {
                    Matrix.setIdentityM(inv, 0);
                }
                for (int k = 0; k < 16; k++) {
                    ibmData[i * 16 + k] = Float.isFinite(inv[k]) ? inv[k] : ((k % 5 == 0) ? 1f : 0f);
                }
            }
            int ibmAcc = appendMat4Accessor(bin, bufferViews, accessors, ibmData, boneCount);
            JSONObject skinObj = new JSONObject();
            skinObj.put("inverseBindMatrices", ibmAcc);
            skinObj.put("skeleton", 1);
            skinObj.put("joints", jointArray);
            skins.put(skinObj);
        } else {
            JSONObject rootNode = new JSONObject();
            rootNode.put("name", "StageRoot");
            rootNode.put("mesh", 0);
            nodes.put(rootNode);
        }

        // Build animations array
        JSONArray animations = new JSONArray();
        if (activeAnim != null && !activeAnim.tracks.isEmpty()) {
            JSONArray samplersArr = new JSONArray();
            JSONArray channelsArr = new JSONArray();
            int nodeCount = nodes.length();

            for (BoneTrack tr : activeAnim.tracks) {
                if (tr.times == null || tr.times.length < 2 || tr.nodeIndex < 0 || tr.nodeIndex >= nodeCount) {
                    continue;
                }
                float minT = tr.times[0];
                float maxT = tr.times[tr.times.length - 1];
                int timeAcc = appendScalarFloatAccessor(bin, bufferViews, accessors, tr.times, minT, maxT);

                if (tr.translations != null && tr.translations.length == tr.times.length * 3) {
                    int outAcc = appendFloatAccessor(bin, bufferViews, accessors, tr.translations, "VEC3", 0, null, null);
                    int sIdx = samplersArr.length();
                    samplersArr.put(new JSONObject().put("input", timeAcc).put("interpolation", "LINEAR").put("output", outAcc));
                    channelsArr.put(new JSONObject().put("sampler", sIdx).put("target",
                            new JSONObject().put("node", tr.nodeIndex).put("path", "translation")));
                }
                if (tr.rotations != null && tr.rotations.length == tr.times.length * 4) {
                    int outAcc = appendFloatAccessor(bin, bufferViews, accessors, tr.rotations, "VEC4", 0, null, null);
                    int sIdx = samplersArr.length();
                    samplersArr.put(new JSONObject().put("input", timeAcc).put("interpolation", "LINEAR").put("output", outAcc));
                    channelsArr.put(new JSONObject().put("sampler", sIdx).put("target",
                            new JSONObject().put("node", tr.nodeIndex).put("path", "rotation")));
                }
                if (tr.scales != null && tr.scales.length == tr.times.length * 3) {
                    int outAcc = appendFloatAccessor(bin, bufferViews, accessors, tr.scales, "VEC3", 0, null, null);
                    int sIdx = samplersArr.length();
                    samplersArr.put(new JSONObject().put("input", timeAcc).put("interpolation", "LINEAR").put("output", outAcc));
                    channelsArr.put(new JSONObject().put("sampler", sIdx).put("target",
                            new JSONObject().put("node", tr.nodeIndex).put("path", "scale")));
                }
            }
            if (channelsArr.length() > 0) {
                animations.put(new JSONObject()
                        .put("name", activeAnim.name)
                        .put("samplers", samplersArr)
                        .put("channels", channelsArr));
            }
        }

        align4(bin);
        byte[] binBytes = bin.toByteArray();

        JSONObject root = new JSONObject();
        JSONObject asset = new JSONObject();
        asset.put("version", "2.0");
        asset.put("generator", "NarutoCpkModelExtractor+Anm");
        root.put("asset", asset);
        root.put("scene", 0);
        root.put("scenes", new JSONArray().put(new JSONObject().put("nodes", new JSONArray().put(0))));
        root.put("nodes", nodes);
        root.put("meshes", new JSONArray().put(new JSONObject().put("primitives", meshPrimitives)));
        if (skins.length() > 0) root.put("skins", skins);
        if (animations.length() > 0) root.put("animations", animations);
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
            int target,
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
        if (target > 0) bv.put("target", target);
        bufferViews.put(bv);

        int comps = "VEC4".equals(type) ? 4 : ("VEC3".equals(type) ? 3 : 2);
        int accIdx = accessors.length();
        JSONObject acc = new JSONObject();
        acc.put("bufferView", bvIdx);
        acc.put("componentType", 5126);
        acc.put("count", data.length / comps);
        acc.put("type", type);
        if (min != null && max != null && comps == 3) {
            acc.put("min", new JSONArray(Arrays.asList((double) min[0], (double) min[1], (double) min[2])));
            acc.put("max", new JSONArray(Arrays.asList((double) max[0], (double) max[1], (double) max[2])));
        }
        accessors.put(acc);
        return accIdx;
    }

    private static int appendScalarFloatAccessor(
            ByteArrayOutputStream bin,
            JSONArray bufferViews,
            JSONArray accessors,
            float[] data,
            float min,
            float max
    ) throws Exception {
        align4(bin);
        int offset = bin.size();
        ByteBuffer bb = ByteBuffer.allocate(data.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : data) bb.putFloat(Float.isFinite(f) ? f : 0f);
        bin.write(bb.array());

        int bvIdx = bufferViews.length();
        bufferViews.put(new JSONObject()
                .put("buffer", 0)
                .put("byteOffset", offset)
                .put("byteLength", data.length * 4));

        int accIdx = accessors.length();
        accessors.put(new JSONObject()
                .put("bufferView", bvIdx)
                .put("componentType", 5126)
                .put("count", data.length)
                .put("type", "SCALAR")
                .put("min", new JSONArray().put(min))
                .put("max", new JSONArray().put(max)));
        return accIdx;
    }

    private static int appendJointsAccessor(
            ByteArrayOutputStream bin,
            JSONArray bufferViews,
            JSONArray accessors,
            int[] joints,
            int skeletonSize
    ) throws Exception {
        align4(bin);
        int offset = bin.size();
        ByteBuffer bb = ByteBuffer.allocate(joints.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        int maxIdx = Math.max(0, skeletonSize - 1);
        for (int j : joints) {
            int clamped = (j < 0 || j > maxIdx) ? 0 : j;
            bb.putShort((short) clamped);
        }
        bin.write(bb.array());

        int bvIdx = bufferViews.length();
        bufferViews.put(new JSONObject()
                .put("buffer", 0)
                .put("byteOffset", offset)
                .put("byteLength", joints.length * 2)
                .put("target", 34962));

        int accIdx = accessors.length();
        accessors.put(new JSONObject()
                .put("bufferView", bvIdx)
                .put("componentType", 5123) // UNSIGNED_SHORT
                .put("count", joints.length / 4)
                .put("type", "VEC4"));
        return accIdx;
    }

    private static int appendMat4Accessor(
            ByteArrayOutputStream bin,
            JSONArray bufferViews,
            JSONArray accessors,
            float[] mats,
            int matCount
    ) throws Exception {
        align4(bin);
        int offset = bin.size();
        ByteBuffer bb = ByteBuffer.allocate(mats.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : mats) bb.putFloat(Float.isFinite(f) ? f : 0f);
        bin.write(bb.array());

        int bvIdx = bufferViews.length();
        bufferViews.put(new JSONObject()
                .put("buffer", 0)
                .put("byteOffset", offset)
                .put("byteLength", mats.length * 4));

        int accIdx = accessors.length();
        accessors.put(new JSONObject()
                .put("bufferView", bvIdx)
                .put("componentType", 5126)
                .put("count", matCount)
                .put("type", "MAT4"));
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
        bufferViews.put(new JSONObject()
                .put("buffer", 0)
                .put("byteOffset", offset)
                .put("byteLength", indices.length * 4)
                .put("target", 34963));

        int accIdx = accessors.length();
        accessors.put(new JSONObject()
                .put("bufferView", bvIdx)
                .put("componentType", 5125)
                .put("count", indices.length)
                .put("type", "SCALAR"));
        return accIdx;
    }

    private static void align4(ByteArrayOutputStream bos) {
        int pad = (4 - (bos.size() & 3)) & 3;
        for (int i = 0; i < pad; i++) bos.write(0);
    }

    private static String normalizeBoneName(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).trim();
    }

    private static float safeFloat(float v) {
        return Float.isFinite(v) ? v : 0f;
    }

    private static float safeScale(float v) {
        return (Float.isFinite(v) && Math.abs(v) > 1e-4f) ? v : 1f;
    }

    private static float[] toFloatArray(List<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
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
}
