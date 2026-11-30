package com.winlator.cmod.naruto;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Generates a lightweight, animated glTF 2.0 (.glb) 3D Shinobi Shadow Warrior
 * with glowing headband visor and orbiting chakra orb directly in memory.
 */
public final class ProceduralShinobiGlb {
    private ProceduralShinobiGlb() {}

    private static final int TARGET_ARRAY_BUFFER = 34962;
    private static final int TARGET_ELEMENT_BUFFER = 34963;
    private static final int COMP_UNSIGNED_SHORT = 5123;
    private static final int COMP_FLOAT = 5126;

    private static final class MeshBuilder {
        final List<Float> positions = new ArrayList<>();
        final List<Float> normals = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
        final float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        final float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};

        void addBox(float cx, float cy, float cz, float sx, float sy, float sz) {
            float hx = sx * 0.5f;
            float hy = sy * 0.5f;
            float hz = sz * 0.5f;

            float[][] faceNormals = {
                    {0, 0, 1}, {0, 0, -1},
                    {-1, 0, 0}, {1, 0, 0},
                    {0, 1, 0}, {0, -1, 0}
            };
            float[][][] faceVerts = {
                    {{cx - hx, cy - hy, cz + hz}, {cx + hx, cy - hy, cz + hz}, {cx + hx, cy + hy, cz + hz}, {cx - hx, cy + hy, cz + hz}},
                    {{cx + hx, cy - hy, cz - hz}, {cx - hx, cy - hy, cz - hz}, {cx - hx, cy + hy, cz - hz}, {cx + hx, cy + hy, cz - hz}},
                    {{cx - hx, cy - hy, cz - hz}, {cx - hx, cy - hy, cz + hz}, {cx - hx, cy + hy, cz + hz}, {cx - hx, cy + hy, cz - hz}},
                    {{cx + hx, cy - hy, cz + hz}, {cx + hx, cy - hy, cz - hz}, {cx + hx, cy + hy, cz - hz}, {cx + hx, cy + hy, cz + hz}},
                    {{cx - hx, cy + hy, cz + hz}, {cx + hx, cy + hy, cz + hz}, {cx + hx, cy + hy, cz - hz}, {cx - hx, cy + hy, cz - hz}},
                    {{cx - hx, cy - hy, cz - hz}, {cx + hx, cy - hy, cz - hz}, {cx + hx, cy - hy, cz + hz}, {cx - hx, cy - hy, cz + hz}}
            };

            for (int f = 0; f < 6; f++) {
                int base = positions.size() / 3;
                float[] n = faceNormals[f];
                for (int v = 0; v < 4; v++) {
                    addVertex(faceVerts[f][v][0], faceVerts[f][v][1], faceVerts[f][v][2], n[0], n[1], n[2]);
                }
                indices.add(base);
                indices.add(base + 1);
                indices.add(base + 2);
                indices.add(base);
                indices.add(base + 2);
                indices.add(base + 3);
            }
        }

        void addOctahedron(float cx, float cy, float cz, float r) {
            float[] top = {cx, cy + r, cz};
            float[] bot = {cx, cy - r, cz};
            float[] p0 = {cx, cy, cz + r};
            float[] p1 = {cx + r, cy, cz};
            float[] p2 = {cx, cy, cz - r};
            float[] p3 = {cx - r, cy, cz};
            float[][] ring = {p0, p1, p2, p3};
            for (int i = 0; i < 4; i++) {
                float[] a = ring[i];
                float[] b = ring[(i + 1) % 4];
                addTriangle(top, a, b);
                addTriangle(bot, b, a);
            }
        }

        private void addTriangle(float[] a, float[] b, float[] c) {
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            float vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) len = 1f;
            nx /= len;
            ny /= len;
            nz /= len;

            int base = positions.size() / 3;
            addVertex(a[0], a[1], a[2], nx, ny, nz);
            addVertex(b[0], b[1], b[2], nx, ny, nz);
            addVertex(c[0], c[1], c[2], nx, ny, nz);
            indices.add(base);
            indices.add(base + 1);
            indices.add(base + 2);
        }

        private void addVertex(float x, float y, float z, float nx, float ny, float nz) {
            positions.add(x);
            positions.add(y);
            positions.add(z);
            normals.add(nx);
            normals.add(ny);
            normals.add(nz);
            if (x < min[0]) min[0] = x;
            if (y < min[1]) min[1] = y;
            if (z < min[2]) min[2] = z;
            if (x > max[0]) max[0] = x;
            if (y > max[1]) max[1] = y;
            if (z > max[2]) max[2] = z;
        }
    }

    private static final class BinWriter {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final JSONArray bufferViews = new JSONArray();
        final JSONArray accessors = new JSONArray();

        int addFloatVec3(List<Float> vals, int target, float[] min, float[] max) throws Exception {
            align4();
            int offset = out.size();
            ByteBuffer bb = ByteBuffer.allocate(vals.size() * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (float v : vals) bb.putFloat(v);
            byte[] bytes = bb.toByteArray();
            out.write(bytes);

            int bvIdx = bufferViews.length();
            JSONObject bv = new JSONObject();
            bv.put("buffer", 0);
            bv.put("byteOffset", offset);
            bv.put("byteLength", bytes.length);
            if (target > 0) bv.put("target", target);
            bufferViews.put(bv);

            int accIdx = accessors.length();
            JSONObject acc = new JSONObject();
            acc.put("bufferView", bvIdx);
            acc.put("componentType", COMP_FLOAT);
            acc.put("count", vals.size() / 3);
            acc.put("type", "VEC3");
            if (min != null && max != null) {
                acc.put("min", new JSONArray(new double[]{min[0], min[1], min[2]}));
                acc.put("max", new JSONArray(new double[]{max[0], max[1], max[2]}));
            }
            accessors.put(acc);
            return accIdx;
        }

        int addFloatArray(float[] vals, String type, boolean includeMinMax) throws Exception {
            align4();
            int offset = out.size();
            ByteBuffer bb = ByteBuffer.allocate(vals.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            float minV = Float.MAX_VALUE;
            float maxV = -Float.MAX_VALUE;
            for (float v : vals) {
                bb.putFloat(v);
                if (v < minV) minV = v;
                if (v > maxV) maxV = v;
            }
            byte[] bytes = bb.toByteArray();
            out.write(bytes);

            int bvIdx = bufferViews.length();
            JSONObject bv = new JSONObject();
            bv.put("buffer", 0);
            bv.put("byteOffset", offset);
            bv.put("byteLength", bytes.length);
            bufferViews.put(bv);

            int stride = "SCALAR".equals(type) ? 1 : ("VEC3".equals(type) ? 3 : 4);
            int accIdx = accessors.length();
            JSONObject acc = new JSONObject();
            acc.put("bufferView", bvIdx);
            acc.put("componentType", COMP_FLOAT);
            acc.put("count", vals.length / stride);
            acc.put("type", type);
            if (includeMinMax && stride == 1) {
                acc.put("min", new JSONArray(new double[]{minV}));
                acc.put("max", new JSONArray(new double[]{maxV}));
            }
            accessors.put(acc);
            return accIdx;
        }

        int addIndices(List<Integer> idxList) throws Exception {
            align4();
            int offset = out.size();
            ByteBuffer bb = ByteBuffer.allocate(idxList.size() * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int v : idxList) bb.putShort((short) v);
            byte[] bytes = bb.toByteArray();
            out.write(bytes);

            int bvIdx = bufferViews.length();
            JSONObject bv = new JSONObject();
            bv.put("buffer", 0);
            bv.put("byteOffset", offset);
            bv.put("byteLength", bytes.length);
            bv.put("target", TARGET_ELEMENT_BUFFER);
            bufferViews.put(bv);

            int accIdx = accessors.length();
            JSONObject acc = new JSONObject();
            acc.put("bufferView", bvIdx);
            acc.put("componentType", COMP_UNSIGNED_SHORT);
            acc.put("count", idxList.size());
            acc.put("type", "SCALAR");
            accessors.put(acc);
            return accIdx;
        }

        void align4() {
            while ((out.size() & 3) != 0) {
                out.write(0);
            }
        }
    }

    public static ByteBuffer build() {
        try {
            BinWriter bin = new BinWriter();
            JSONArray meshes = new JSONArray();

            // Mesh 0: Torso + Haori Cloak (dark suit + orange trim)
            MeshBuilder torsoSuit = new MeshBuilder();
            torsoSuit.addBox(0f, 0.22f, 0f, 0.36f, 0.44f, 0.20f); // chest
            torsoSuit.addBox(-0.22f, 0.36f, 0f, 0.12f, 0.14f, 0.19f); // left shoulder pad
            torsoSuit.addBox(0.22f, 0.36f, 0f, 0.12f, 0.14f, 0.19f); // right shoulder pad
            torsoSuit.addBox(0f, 0.14f, -0.11f, 0.32f, 0.34f, 0.04f); // back cloak

            MeshBuilder torsoTrim = new MeshBuilder();
            torsoTrim.addBox(0f, 0.04f, 0f, 0.38f, 0.07f, 0.22f); // obi sash
            torsoTrim.addBox(0f, 0.38f, 0.02f, 0.24f, 0.09f, 0.22f); // high shinobi collar
            torsoTrim.addBox(0.11f, 0.00f, 0.12f, 0.07f, 0.16f, 0.02f); // sash ribbon

            meshes.put(makeMesh(bin, new MeshBuilder[]{torsoSuit, torsoTrim}, new int[]{0, 1}));

            // Mesh 1: Head + Headband + Steel Plate + Glowing Visor
            MeshBuilder headDark = new MeshBuilder();
            headDark.addBox(0f, 0.13f, 0f, 0.22f, 0.24f, 0.22f); // head
            headDark.addBox(0f, 0.25f, -0.02f, 0.24f, 0.06f, 0.24f); // spiky hair top
            headDark.addBox(-0.08f, 0.28f, 0.03f, 0.09f, 0.07f, 0.10f); // hair tuft L
            headDark.addBox(0.08f, 0.29f, -0.02f, 0.09f, 0.08f, 0.10f); // hair tuft R
            headDark.addBox(0f, 0.19f, 0f, 0.235f, 0.055f, 0.235f); // headband cloth
            headDark.addBox(-0.06f, 0.12f, -0.15f, 0.04f, 0.18f, 0.02f); // headband tail L
            headDark.addBox(0.05f, 0.14f, -0.15f, 0.04f, 0.15f, 0.02f); // headband tail R

            MeshBuilder headSteel = new MeshBuilder();
            headSteel.addBox(0f, 0.19f, 0.122f, 0.14f, 0.048f, 0.018f); // metal forehead plate

            MeshBuilder headEyes = new MeshBuilder();
            headEyes.addBox(-0.048f, 0.135f, 0.114f, 0.046f, 0.018f, 0.01f); // left eye glow
            headEyes.addBox(0.048f, 0.135f, 0.114f, 0.046f, 0.018f, 0.01f); // right eye glow

            meshes.put(makeMesh(bin, new MeshBuilder[]{headDark, headSteel, headEyes}, new int[]{0, 2, 3}));

            // Mesh 2: Left Arm (guard stance + kunai)
            MeshBuilder leftArmSuit = new MeshBuilder();
            leftArmSuit.addBox(0f, -0.13f, 0.04f, 0.10f, 0.26f, 0.10f);
            leftArmSuit.addBox(0.05f, -0.26f, 0.14f, 0.09f, 0.10f, 0.22f);

            MeshBuilder leftArmSteel = new MeshBuilder();
            leftArmSteel.addBox(0.06f, -0.25f, 0.30f, 0.022f, 0.045f, 0.18f); // kunai blade

            meshes.put(makeMesh(bin, new MeshBuilder[]{leftArmSuit, leftArmSteel}, new int[]{0, 2}));

            // Mesh 3: Right Arm (chakra focus arm)
            MeshBuilder rightArmSuit = new MeshBuilder();
            rightArmSuit.addBox(0f, -0.13f, 0.04f, 0.10f, 0.26f, 0.10f);
            rightArmSuit.addBox(-0.04f, -0.24f, 0.16f, 0.09f, 0.10f, 0.22f);

            MeshBuilder rightArmTrim = new MeshBuilder();
            rightArmTrim.addBox(-0.04f, -0.24f, 0.22f, 0.10f, 0.11f, 0.06f); // wrist guard

            meshes.put(makeMesh(bin, new MeshBuilder[]{rightArmSuit, rightArmTrim}, new int[]{0, 1}));

            // Mesh 4: Left Leg (planted wide stance)
            MeshBuilder leftLegSuit = new MeshBuilder();
            leftLegSuit.addBox(0f, 0.56f, -0.02f, 0.14f, 0.36f, 0.15f); // thigh
            leftLegSuit.addBox(-0.03f, 0.23f, -0.04f, 0.12f, 0.34f, 0.13f); // shin

            MeshBuilder leftLegTrim = new MeshBuilder();
            leftLegTrim.addBox(-0.03f, 0.045f, 0.01f, 0.13f, 0.09f, 0.22f); // sandal boot
            leftLegTrim.addBox(-0.03f, 0.31f, -0.04f, 0.13f, 0.05f, 0.14f); // leg bandage

            meshes.put(makeMesh(bin, new MeshBuilder[]{leftLegSuit, leftLegTrim}, new int[]{0, 1}));

            // Mesh 5: Right Leg (forward lunge stance)
            MeshBuilder rightLegSuit = new MeshBuilder();
            rightLegSuit.addBox(0f, 0.56f, 0.03f, 0.14f, 0.36f, 0.15f);
            rightLegSuit.addBox(0.03f, 0.23f, 0.05f, 0.12f, 0.34f, 0.13f);

            MeshBuilder rightLegTrim = new MeshBuilder();
            rightLegTrim.addBox(0.03f, 0.045f, 0.10f, 0.13f, 0.09f, 0.22f);
            rightLegTrim.addBox(0.03f, 0.31f, 0.05f, 0.13f, 0.05f, 0.14f);

            meshes.put(makeMesh(bin, new MeshBuilder[]{rightLegSuit, rightLegTrim}, new int[]{0, 1}));

            // Mesh 6: Glowing Chakra Orb (Rasengan)
            MeshBuilder orbMesh = new MeshBuilder();
            orbMesh.addOctahedron(0f, 0f, 0f, 0.11f);
            meshes.put(makeMesh(bin, new MeshBuilder[]{orbMesh}, new int[]{4}));

            // Materials
            JSONArray materials = new JSONArray();
            materials.put(makeMaterial("ShinobiSuit", new double[]{0.07, 0.08, 0.12, 1.0}, 0.15, 0.65, null));
            materials.put(makeMaterial("NinjaTrim", new double[]{0.96, 0.42, 0.08, 1.0}, 0.10, 0.48, new double[]{0.25, 0.08, 0.01}));
            materials.put(makeMaterial("SteelPlate", new double[]{0.80, 0.84, 0.90, 1.0}, 0.92, 0.22, null));
            materials.put(makeMaterial("ChakraVisor", new double[]{1.0, 0.78, 0.22, 1.0}, 0.0, 0.2, new double[]{1.0, 0.60, 0.08}));
            materials.put(makeMaterial("RasenganOrb", new double[]{0.25, 0.80, 1.0, 1.0}, 0.0, 0.12, new double[]{0.22, 0.78, 1.0}));

            // Nodes:
            // 0: Root
            // 1: Torso (child of 0, pos y=0.72)
            // 2: Head (child of 1, pos y=0.45)
            // 3: LeftArm (child of 1, pos [-0.25, 0.36, 0.02])
            // 4: RightArm (child of 1, pos [0.25, 0.36, 0.02])
            // 5: LeftLeg (child of 0, pos [-0.15, 0.0, 0.0])
            // 6: RightLeg (child of 0, pos [0.15, 0.0, 0.02])
            // 7: ChakraOrb (child of 4, pos [-0.04, -0.22, 0.34])
            JSONArray nodes = new JSONArray();
            nodes.put(new JSONObject().put("name", "Root").put("children", new JSONArray(new int[]{1, 5, 6})));
            nodes.put(new JSONObject().put("name", "Torso").put("mesh", 0)
                    .put("translation", vec3(0, 0.72, 0))
                    .put("children", new JSONArray(new int[]{2, 3, 4})));
            nodes.put(new JSONObject().put("name", "Head").put("mesh", 1)
                    .put("translation", vec3(0, 0.44, 0)));
            nodes.put(new JSONObject().put("name", "LeftArm").put("mesh", 2)
                    .put("translation", vec3(-0.25, 0.36, 0.02)));
            nodes.put(new JSONObject().put("name", "RightArm").put("mesh", 3)
                    .put("translation", vec3(0.25, 0.36, 0.02))
                    .put("children", new JSONArray(new int[]{7})));
            nodes.put(new JSONObject().put("name", "LeftLeg").put("mesh", 4)
                    .put("translation", vec3(-0.14, 0.0, -0.02)));
            nodes.put(new JSONObject().put("name", "RightLeg").put("mesh", 5)
                    .put("translation", vec3(0.14, 0.0, 0.02)));
            nodes.put(new JSONObject().put("name", "ChakraOrb").put("mesh", 6)
                    .put("translation", vec3(-0.04, -0.21, 0.34)));

            // Animations: 0 = IdleStance (2.4s), 1 = CombatReady (1.4s)
            JSONArray animations = new JSONArray();
            animations.put(buildAnimation(bin, "IdleStance", 2.4f, false));
            animations.put(buildAnimation(bin, "CombatReady", 1.4f, true));

            bin.align4();
            byte[] binBytes = bin.out.toByteArray();

            JSONObject gltf = new JSONObject();
            gltf.put("asset", new JSONObject().put("version", "2.0").put("generator", "NarutoStormLauncher"));
            gltf.put("scene", 0);
            gltf.put("scenes", new JSONArray().put(new JSONObject().put("nodes", new JSONArray(new int[]{0}))));
            gltf.put("nodes", nodes);
            gltf.put("meshes", meshes);
            gltf.put("materials", materials);
            gltf.put("animations", animations);
            gltf.put("accessors", bin.accessors);
            gltf.put("bufferViews", bin.bufferViews);
            gltf.put("buffers", new JSONArray().put(new JSONObject().put("byteLength", binBytes.length)));

            byte[] jsonRaw = gltf.toString().getBytes(StandardCharsets.UTF_8);
            int jsonPad = (4 - (jsonRaw.length & 3)) & 3;
            int jsonChunkLen = jsonRaw.length + jsonPad;
            int totalLen = 12 + 8 + jsonChunkLen + 8 + binBytes.length;

            ByteBuffer glb = ByteBuffer.allocateDirect(totalLen).order(ByteOrder.LITTLE_ENDIAN);
            glb.putInt(0x46546C67); // "glTF"
            glb.putInt(2);
            glb.putInt(totalLen);

            glb.putInt(jsonChunkLen);
            glb.putInt(0x4E4F534A); // "JSON"
            glb.put(jsonRaw);
            for (int i = 0; i < jsonPad; i++) glb.put((byte) 0x20);

            glb.putInt(binBytes.length);
            glb.putInt(0x004E4942); // "BIN\0"
            glb.put(binBytes);

            glb.flip();
            return glb;
        } catch (Exception e) {
            throw new RuntimeException("Failed to build procedural shinobi GLB", e);
        }
    }

    private static JSONObject buildAnimation(BinWriter bin, String name, float dur, boolean combat) throws Exception {
        float t0 = 0f;
        float t1 = dur * 0.25f;
        float t2 = dur * 0.50f;
        float t3 = dur * 0.75f;
        float t4 = dur;

        int timeAcc = bin.addFloatArray(new float[]{t0, t1, t2, t3, t4}, "SCALAR", true);

        float bob = combat ? 0.032f : 0.018f;
        int torsoPosAcc = bin.addFloatArray(new float[]{
                0f, 0.72f, 0f,
                0f, 0.72f + bob, 0f,
                0f, 0.72f, 0f,
                0f, 0.72f - bob * 0.4f, 0f,
                0f, 0.72f, 0f
        }, "VEC3", false);

        float[] headRot = packQuatSeries(new float[][]{
                eulerY(0f), eulerY(combat ? 0.08f : 0.12f), eulerY(0f), eulerY(combat ? -0.08f : -0.12f), eulerY(0f)
        });
        int headRotAcc = bin.addFloatArray(headRot, "VEC4", false);

        float armSwing = combat ? 0.18f : 0.08f;
        int leftArmRotAcc = bin.addFloatArray(packQuatSeries(new float[][]{
                eulerX(-0.18f), eulerX(-0.18f - armSwing), eulerX(-0.18f), eulerX(-0.18f + armSwing * 0.5f), eulerX(-0.18f)
        }), "VEC4", false);

        float rightRaise = combat ? -0.52f : -0.25f;
        int rightArmRotAcc = bin.addFloatArray(packQuatSeries(new float[][]{
                eulerX(rightRaise), eulerX(rightRaise - armSwing), eulerX(rightRaise), eulerX(rightRaise + armSwing * 0.6f), eulerX(rightRaise)
        }), "VEC4", false);

        int orbRotAcc = bin.addFloatArray(packQuatSeries(new float[][]{
                eulerY(0f),
                eulerY((float) (Math.PI * 0.5)),
                eulerY((float) Math.PI),
                eulerY((float) (Math.PI * 1.5)),
                eulerY((float) (Math.PI * 2.0))
        }), "VEC4", false);

        float sLo = combat ? 0.90f : 0.85f;
        float sHi = combat ? 1.28f : 1.06f;
        int orbScaleAcc = bin.addFloatArray(new float[]{
                sLo, sLo, sLo,
                sHi, sHi, sHi,
                sLo, sLo, sLo,
                sHi, sHi, sHi,
                sLo, sLo, sLo
        }, "VEC3", false);

        JSONArray samplers = new JSONArray();
        JSONArray channels = new JSONArray();

        addAnimChannel(samplers, channels, timeAcc, torsoPosAcc, 1, "translation");
        addAnimChannel(samplers, channels, timeAcc, headRotAcc, 2, "rotation");
        addAnimChannel(samplers, channels, timeAcc, leftArmRotAcc, 3, "rotation");
        addAnimChannel(samplers, channels, timeAcc, rightArmRotAcc, 4, "rotation");
        addAnimChannel(samplers, channels, timeAcc, orbRotAcc, 7, "rotation");
        addAnimChannel(samplers, channels, timeAcc, orbScaleAcc, 7, "scale");

        return new JSONObject()
                .put("name", name)
                .put("samplers", samplers)
                .put("channels", channels);
    }

    private static void addAnimChannel(JSONArray samplers, JSONArray channels,
                                       int inputAcc, int outputAcc, int nodeIdx, String path) throws Exception {
        int sIdx = samplers.length();
        samplers.put(new JSONObject()
                .put("input", inputAcc)
                .put("interpolation", "LINEAR")
                .put("output", outputAcc));
        channels.put(new JSONObject()
                .put("sampler", sIdx)
                .put("target", new JSONObject().put("node", nodeIdx).put("path", path)));
    }

    private static JSONObject makeMesh(BinWriter bin, MeshBuilder[] parts, int[] materialIndices) throws Exception {
        JSONArray prims = new JSONArray();
        for (int i = 0; i < parts.length; i++) {
            MeshBuilder mb = parts[i];
            int posAcc = bin.addFloatVec3(mb.positions, TARGET_ARRAY_BUFFER, mb.min, mb.max);
            int normAcc = bin.addFloatVec3(mb.normals, TARGET_ARRAY_BUFFER, null, null);
            int idxAcc = bin.addIndices(mb.indices);

            JSONObject attrs = new JSONObject();
            attrs.put("POSITION", posAcc);
            attrs.put("NORMAL", normAcc);

            JSONObject prim = new JSONObject();
            prim.put("attributes", attrs);
            prim.put("indices", idxAcc);
            prim.put("material", materialIndices[i]);
            prims.put(prim);
        }
        return new JSONObject().put("primitives", prims);
    }

    private static JSONObject makeMaterial(String name, double[] baseColor, double metallic,
                                           double roughness, double[] emissive) throws Exception {
        JSONObject pbr = new JSONObject()
                .put("baseColorFactor", new JSONArray(baseColor))
                .put("metallicFactor", metallic)
                .put("roughnessFactor", roughness);
        JSONObject mat = new JSONObject()
                .put("name", name)
                .put("pbrMetallicRoughness", pbr);
        if (emissive != null) {
            mat.put("emissiveFactor", new JSONArray(emissive));
        }
        return mat;
    }

    private static JSONArray vec3(double x, double y, double z) throws Exception {
        return new JSONArray(new double[]{x, y, z});
    }

    private static float[] eulerX(float rad) {
        float h = rad * 0.5f;
        return new float[]{(float) Math.sin(h), 0f, 0f, (float) Math.cos(h)};
    }

    private static float[] eulerY(float rad) {
        float h = rad * 0.5f;
        return new float[]{0f, (float) Math.sin(h), 0f, (float) Math.cos(h)};
    }

    private static float[] packQuatSeries(float[][] quats) {
        float[] out = new float[quats.length * 4];
        for (int i = 0; i < quats.length; i++) {
            out[i * 4] = quats[i][0];
            out[i * 4 + 1] = quats[i][1];
            out[i * 4 + 2] = quats[i][2];
            out[i * 4 + 3] = quats[i][3];
        }
        return out;
    }
}
