package com.desktopmate.vrmaconverter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class VrmAnimationWriter {
    private static final String EXTENSION_NAME = "VRMC_vrm_animation";
    private static final float[] IDENTITY_QUATERNION = {0.0f, 0.0f, 0.0f, 1.0f};
    private static final float[] FACE_FRONT = {0.0f, 0.0f, 1.0f};

    private static final String[] BONE_NAMES = {
            "hips", "spine", "chest", "upperChest", "neck", "head",
            "leftShoulder", "leftUpperArm", "leftLowerArm", "leftHand",
            "rightShoulder", "rightUpperArm", "rightLowerArm", "rightHand",
            "leftUpperLeg", "leftLowerLeg", "leftFoot", "leftToes",
            "rightUpperLeg", "rightLowerLeg", "rightFoot", "rightToes"
    };

    private static final int[] PARENT_NODES = {
            -1, 0, 1, 2, 3, 4, 3, 6, 7, 8, 3, 10, 11, 12, 0, 14, 15, 16, 0, 18, 19, 20
    };

    private static final float[][] REST_TRANSLATIONS = {
            {0.0f, 1.0f, 0.0f},
            {0.0f, 0.15f, 0.0f},
            {0.0f, 0.15f, 0.0f},
            {0.0f, 0.10f, 0.0f},
            {0.0f, 0.08f, 0.0f},
            {0.0f, 0.12f, 0.0f},
            {0.05f, 0.05f, 0.0f},
            {0.08f, 0.0f, 0.0f},
            {0.25f, 0.0f, 0.0f},
            {0.25f, 0.0f, 0.0f},
            {-0.05f, 0.05f, 0.0f},
            {-0.08f, 0.0f, 0.0f},
            {-0.25f, 0.0f, 0.0f},
            {-0.25f, 0.0f, 0.0f},
            {0.10f, -0.05f, 0.0f},
            {0.0f, -0.40f, 0.0f},
            {0.0f, -0.40f, 0.0f},
            {0.0f, -0.05f, 0.12f},
            {-0.10f, -0.05f, 0.0f},
            {0.0f, -0.40f, 0.0f},
            {0.0f, -0.40f, 0.0f},
            {0.0f, -0.05f, 0.12f}
    };

    private static final MotionSpec[] MOTION_SPECS = {
            new MotionSpec(1, -1, PoseTypes.LEFT_HIP, PoseTypes.RIGHT_HIP,
                    PoseTypes.LEFT_SHOULDER, PoseTypes.RIGHT_SHOULDER, 90.0f),
            new MotionSpec(4, 0, PoseTypes.LEFT_SHOULDER, PoseTypes.RIGHT_SHOULDER,
                    PoseTypes.LEFT_EAR, PoseTypes.RIGHT_EAR, 90.0f),
            new MotionSpec(5, 1, PoseTypes.LEFT_EAR, PoseTypes.RIGHT_EAR,
                    PoseTypes.NOSE, -1, 90.0f),
            new MotionSpec(7, 0, PoseTypes.LEFT_SHOULDER, -1,
                    PoseTypes.LEFT_ELBOW, -1, -90.0f),
            new MotionSpec(8, 3, PoseTypes.LEFT_ELBOW, -1,
                    PoseTypes.LEFT_WRIST, -1, -90.0f),
            new MotionSpec(9, 4, PoseTypes.LEFT_WRIST, -1,
                    PoseTypes.LEFT_INDEX, -1, -90.0f),
            new MotionSpec(11, 0, PoseTypes.RIGHT_SHOULDER, -1,
                    PoseTypes.RIGHT_ELBOW, -1, -90.0f),
            new MotionSpec(12, 6, PoseTypes.RIGHT_ELBOW, -1,
                    PoseTypes.RIGHT_WRIST, -1, -90.0f),
            new MotionSpec(13, 7, PoseTypes.RIGHT_WRIST, -1,
                    PoseTypes.RIGHT_INDEX, -1, -90.0f),
            new MotionSpec(14, -1, PoseTypes.LEFT_HIP, -1,
                    PoseTypes.LEFT_KNEE, -1, -90.0f),
            new MotionSpec(15, 9, PoseTypes.LEFT_KNEE, -1,
                    PoseTypes.LEFT_ANKLE, -1, -90.0f),
            new MotionSpec(18, -1, PoseTypes.RIGHT_HIP, -1,
                    PoseTypes.RIGHT_KNEE, -1, -90.0f),
            new MotionSpec(19, 11, PoseTypes.RIGHT_KNEE, -1,
                    PoseTypes.RIGHT_ANKLE, -1, -90.0f)
    };

    public byte[] write(PoseSequence sequence) throws Exception {
        return write(sequence, ViewAngle.FRONT);
    }

    public byte[] write(PoseSequence sequence, ViewAngle angle) throws Exception {
        List<PoseFrame> frames = new ArrayList<>();
        for (PoseFrame frame : sequence.getFrames()) {
            frames.add(angle == ViewAngle.BACK
                    ? mirrorFrame(frame, sequence.getImageWidth()) : frame);
        }
        int frameCount = frames.size();
        float[] times = new float[frameCount];
        float[] translations = new float[frameCount * 3];
        float[] hipsRotations = new float[frameCount * 4];
        float[][] rotations = new float[MOTION_SPECS.length][frameCount * 4];

        Point origin = null;
        float scale = 0.0f;
        float[] previousTranslation = {0.0f, 1.0f, 0.0f};
        double halfYaw = Math.toRadians(yawDegrees(angle)) / 2.0;
        float yawY = (float) Math.sin(halfYaw);
        float yawW = (float) Math.cos(halfYaw);

        for (int frameIndex = 0; frameIndex < frameCount; frameIndex++) {
            PoseFrame frame = frames.get(frameIndex);
            times[frameIndex] = frame.getTimeSeconds();
            Point hipCenter = point(frame, PoseTypes.LEFT_HIP, PoseTypes.RIGHT_HIP);
            if (origin == null && hipCenter != null) {
                origin = hipCenter;
                scale = computeScale(sequence, frame);
            }
            float[] translation = previousTranslation.clone();
            if (origin != null && hipCenter != null && scale > 0.0f) {
                float dx = (hipCenter.x - origin.x) / scale;
                float dy = (origin.y - hipCenter.y) / scale;
                if (angle == ViewAngle.PROFILE) {
                    translation[1] += dy;
                    translation[2] += dx;
                } else {
                    translation[0] += dx;
                    translation[1] += dy;
                }
                previousTranslation = translation.clone();
            }
            translations[frameIndex * 3] = translation[0];
            translations[frameIndex * 3 + 1] = translation[1];
            translations[frameIndex * 3 + 2] = translation[2];
            hipsRotations[frameIndex * 4] = 0.0f;
            hipsRotations[frameIndex * 4 + 1] = yawY;
            hipsRotations[frameIndex * 4 + 2] = 0.0f;
            hipsRotations[frameIndex * 4 + 3] = yawW;

            DeltaResult deltas = computeGlobalDeltas(frame, angle);
            for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
                MotionSpec spec = MOTION_SPECS[motionIndex];
                int offset = frameIndex * 4;
                float[] quaternion;
                if (spec.node == 5) {
                    quaternion = headRotation(frame, angle);
                } else if (spec.node == 4) {
                    quaternion = IDENTITY_QUATERNION;
                } else {
                    boolean parentValid = spec.parentMotion < 0 || deltas.valid[spec.parentMotion];
                    float parentDelta = spec.parentMotion >= 0
                            ? deltas.global[spec.parentMotion] : 0.0f;
                    float localDelta = parentValid
                            ? normalizeAngle(deltas.global[motionIndex] - parentDelta) : 0.0f;
                    float[] delta = angle == ViewAngle.PROFILE
                            ? quaternionX(localDelta) : quaternionZ(localDelta);
                    quaternion = spec.node == 7 || spec.node == 11
                            ? quaternionMultiply(delta, baseRotation(spec.node)) : delta;
                }
                rotations[motionIndex][offset] = quaternion[0];
                rotations[motionIndex][offset + 1] = quaternion[1];
                rotations[motionIndex][offset + 2] = quaternion[2];
                rotations[motionIndex][offset + 3] = quaternion[3];
            }
        }

        ByteArrayOutputStream binary = new ByteArrayOutputStream();
        BufferRegion timesRegion = writeRegion(binary, times);
        BufferRegion translationsRegion = writeRegion(binary, translations);
        BufferRegion hipsRotationsRegion = writeRegion(binary, hipsRotations);
        BufferRegion[] rotationRegions = new BufferRegion[MOTION_SPECS.length];
        for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
            rotationRegions[motionIndex] = writeRegion(binary, rotations[motionIndex]);
        }

        JSONArray bufferViews = new JSONArray();
        JSONArray accessors = new JSONArray();
        int timesAccessor = addAccessor(bufferViews, accessors, timesRegion, frameCount,
                "SCALAR", times[0], times[frameCount - 1]);
        int translationAccessor = addAccessor(bufferViews, accessors, translationsRegion,
                frameCount, "VEC3", null, null);
        int hipsRotationAccessor = addAccessor(bufferViews, accessors, hipsRotationsRegion,
                frameCount, "VEC4", null, null);
        int[] rotationAccessors = new int[MOTION_SPECS.length];
        for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
            rotationAccessors[motionIndex] = addAccessor(bufferViews, accessors,
                    rotationRegions[motionIndex], frameCount, "VEC4", null, null);
        }

        JSONObject gltf = new JSONObject();
        gltf.put("asset", new JSONObject()
                .put("version", "2.0")
                .put("generator", "Desktop Mate VRMA Converter"));
        gltf.put("scene", 0);
        gltf.put("scenes", new JSONArray().put(new JSONObject()
                .put("nodes", new JSONArray().put(0))));
        gltf.put("nodes", createNodes());
        gltf.put("buffers", new JSONArray().put(new JSONObject()
                .put("byteLength", binary.size())));
        gltf.put("bufferViews", bufferViews);
        gltf.put("accessors", accessors);
        gltf.put("animations", new JSONArray().put(createAnimation(
                timesAccessor, translationAccessor, hipsRotationAccessor, rotationAccessors)));

        JSONObject humanBones = new JSONObject();
        for (int nodeIndex = 0; nodeIndex < BONE_NAMES.length; nodeIndex++) {
            humanBones.put(BONE_NAMES[nodeIndex], new JSONObject().put("node", nodeIndex));
        }
        JSONObject extension = new JSONObject()
                .put("specVersion", "1.0")
                .put("humanoid", new JSONObject().put("humanBones", humanBones));
        gltf.put("extensionsUsed", new JSONArray().put(EXTENSION_NAME));
        gltf.put("extensions", new JSONObject().put(EXTENSION_NAME, extension));

        return createGlb(gltf, binary.toByteArray());
    }

    private static JSONObject createAnimation(int timesAccessor, int translationAccessor,
                                               int hipsRotationAccessor, int[] rotationAccessors)
            throws Exception {
        JSONArray samplers = new JSONArray();
        JSONArray channels = new JSONArray();
        int samplerIndex = 0;
        samplers.put(new JSONObject()
                .put("input", timesAccessor)
                .put("output", translationAccessor)
                .put("interpolation", "LINEAR"));
        channels.put(new JSONObject()
                .put("sampler", samplerIndex++)
                .put("target", new JSONObject().put("node", 0).put("path", "translation")));
        samplers.put(new JSONObject()
                .put("input", timesAccessor)
                .put("output", hipsRotationAccessor)
                .put("interpolation", "LINEAR"));
        channels.put(new JSONObject()
                .put("sampler", samplerIndex++)
                .put("target", new JSONObject().put("node", 0).put("path", "rotation")));
        for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
            samplers.put(new JSONObject()
                    .put("input", timesAccessor)
                    .put("output", rotationAccessors[motionIndex])
                    .put("interpolation", "LINEAR"));
            channels.put(new JSONObject()
                    .put("sampler", samplerIndex++)
                    .put("target", new JSONObject()
                            .put("node", MOTION_SPECS[motionIndex].node)
                            .put("path", "rotation")));
        }
        return new JSONObject()
                .put("name", "video")
                .put("samplers", samplers)
                .put("channels", channels);
    }

    private static JSONArray createNodes() throws Exception {
        JSONArray nodes = new JSONArray();
        for (int nodeIndex = 0; nodeIndex < BONE_NAMES.length; nodeIndex++) {
            JSONObject node = new JSONObject()
                    .put("name", BONE_NAMES[nodeIndex])
                    .put("translation", floatArray(REST_TRANSLATIONS[nodeIndex]));
            JSONArray children = new JSONArray();
            for (int childIndex = 0; childIndex < PARENT_NODES.length; childIndex++) {
                if (PARENT_NODES[childIndex] == nodeIndex) {
                    children.put(childIndex);
                }
            }
            if (children.length() > 0) {
                node.put("children", children);
            }
            nodes.put(node);
        }
        return nodes;
    }

    private static DeltaResult computeGlobalDeltas(PoseFrame frame, ViewAngle angle) {
        DeltaResult result = new DeltaResult(MOTION_SPECS.length);
        for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
            MotionSpec spec = MOTION_SPECS[motionIndex];
            Point start = point(frame, spec.startA, spec.startB);
            Point end = point(frame, spec.endA, spec.endB);
            boolean valid = start != null && end != null && distance(start, end) > 0.001f;
            if (spec.parentMotion >= 0 && !result.valid[spec.parentMotion]) {
                valid = false;
            }
            if (valid) {
                double angleDegrees;
                float restAngle;
                if (angle == ViewAngle.PROFILE) {
                    angleDegrees = Math.toDegrees(Math.atan2(end.y - start.y, end.x - start.x));
                    restAngle = profileRestAngle(spec);
                } else {
                    angleDegrees = Math.toDegrees(Math.atan2(-(end.y - start.y), end.x - start.x));
                    restAngle = spec.restAngle;
                }
                result.global[motionIndex] = normalizeAngle((float) angleDegrees - restAngle);
                result.valid[motionIndex] = true;
            } else {
                result.global[motionIndex] = spec.parentMotion >= 0
                        ? result.global[spec.parentMotion] : 0.0f;
                result.valid[motionIndex] = false;
            }
        }
        return result;
    }

    private static float profileRestAngle(MotionSpec spec) {
        if (spec.node == 1 || spec.node == 4 || spec.node == 5) {
            return -90.0f;
        }
        return 90.0f;
    }

    private static float[] headRotation(PoseFrame frame, ViewAngle angle) {
        Point ears = point(frame, PoseTypes.LEFT_EAR, PoseTypes.RIGHT_EAR);
        Point nose = point(frame, PoseTypes.NOSE, -1);
        if (ears == null || nose == null) {
            return IDENTITY_QUATERNION;
        }
        float dx = nose.x - ears.x;
        float dy = nose.y - ears.y;
        float[] target;
        if (angle == ViewAngle.PROFILE) {
            target = new float[]{0.0f, -dy, dx};
        } else {
            Point leftEar = point(frame, PoseTypes.LEFT_EAR, -1);
            Point rightEar = point(frame, PoseTypes.RIGHT_EAR, -1);
            float faceWidth = leftEar != null && rightEar != null
                    ? distance(leftEar, rightEar) : 40.0f;
            if (faceWidth < 1.0f) {
                faceWidth = 40.0f;
            }
            target = new float[]{dx, -dy, faceWidth};
        }
        return quaternionFromTo(FACE_FRONT, target);
    }

    private static float[] baseRotation(int node) {
        if (node == 7) {
            return quaternionZ(-90.0f);
        }
        if (node == 11) {
            return quaternionZ(90.0f);
        }
        return IDENTITY_QUATERNION;
    }

    private static float[] quaternionX(float degrees) {
        double half = Math.toRadians(degrees) / 2.0;
        return new float[]{(float) Math.sin(half), 0.0f, 0.0f, (float) Math.cos(half)};
    }

    private static float[] quaternionZ(float degrees) {
        double half = Math.toRadians(degrees) / 2.0;
        return new float[]{0.0f, 0.0f, (float) Math.sin(half), (float) Math.cos(half)};
    }

    private static float[] quaternionFromTo(float[] from, float[] to) {
        float fromLength = length(from);
        float toLength = length(to);
        if (fromLength < 0.0001f || toLength < 0.0001f) {
            return IDENTITY_QUATERNION;
        }
        float[] a = normalize(from, fromLength);
        float[] b = normalize(to, toLength);
        float dot = dot(a, b);
        if (dot < -0.999999f) {
            float[] axis = Math.abs(a[0]) < 0.9f
                    ? cross(a, new float[]{1.0f, 0.0f, 0.0f})
                    : cross(a, new float[]{0.0f, 1.0f, 0.0f});
            return normalizeQuaternion(new float[]{axis[0], axis[1], axis[2], 0.0f});
        }
        float[] cross = cross(a, b);
        return normalizeQuaternion(new float[]{cross[0], cross[1], cross[2], 1.0f + dot});
    }

    private static float[] quaternionMultiply(float[] a, float[] b) {
        float ax = a[0];
        float ay = a[1];
        float az = a[2];
        float aw = a[3];
        float bx = b[0];
        float by = b[1];
        float bz = b[2];
        float bw = b[3];
        return normalizeQuaternion(new float[]{
                aw * bx + ax * bw + ay * bz - az * by,
                aw * by - ax * bz + ay * bw + az * bx,
                aw * bz + ax * by - ay * bx + az * bw,
                aw * bw - ax * bx - ay * by - az * bz
        });
    }

    private static float[] normalizeQuaternion(float[] quaternion) {
        float length = (float) Math.sqrt(dot4(quaternion, quaternion));
        if (length < 0.0001f) {
            return IDENTITY_QUATERNION;
        }
        return new float[]{
                quaternion[0] / length,
                quaternion[1] / length,
                quaternion[2] / length,
                quaternion[3] / length
        };
    }

    private static float[] normalize(float[] vector, float length) {
        return new float[]{vector[0] / length, vector[1] / length, vector[2] / length};
    }

    private static float length(float[] vector) {
        return (float) Math.sqrt(dot(vector, vector));
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float dot4(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]
        };
    }

    private static float yawDegrees(ViewAngle angle) {
        switch (angle) {
            case PROFILE:
                return 90.0f;
            case BACK:
                return 180.0f;
            default:
                return 0.0f;
        }
    }

    private static PoseFrame mirrorFrame(PoseFrame frame, int imageWidth) {
        Map<Integer, Landmark> mirrored = new HashMap<>();
        for (Map.Entry<Integer, Landmark> entry : frame.getLandmarks().entrySet()) {
            Landmark landmark = entry.getValue();
            mirrored.put(entry.getKey(), new Landmark(
                    landmark.getType(),
                    imageWidth - landmark.getX(),
                    landmark.getY(),
                    landmark.getProbability()));
        }
        return new PoseFrame(frame.getTimeSeconds(), mirrored);
    }

    private static float computeScale(PoseSequence sequence, PoseFrame frame) {
        Point leftShoulder = point(frame, PoseTypes.LEFT_SHOULDER, -1);
        Point rightShoulder = point(frame, PoseTypes.RIGHT_SHOULDER, -1);
        Point leftHip = point(frame, PoseTypes.LEFT_HIP, -1);
        Point rightHip = point(frame, PoseTypes.RIGHT_HIP, -1);
        if (leftShoulder != null && rightShoulder != null) {
            float width = distance(leftShoulder, rightShoulder);
            if (width > 20.0f) {
                return width / 0.40f;
            }
        }
        if (leftHip != null && rightHip != null) {
            float width = distance(leftHip, rightHip);
            if (width > 20.0f) {
                return width / 0.25f;
            }
        }
        return Math.max(1.0f, sequence.getImageHeight() / 1.8f);
    }

    private static Point point(PoseFrame frame, int typeA, int typeB) {
        Landmark a = frame.getLandmark(typeA);
        Landmark b = typeB >= 0 ? frame.getLandmark(typeB) : null;
        if (a == null && b == null) {
            return null;
        }
        if (a == null) {
            return new Point(b.getX(), b.getY());
        }
        if (b == null) {
            return new Point(a.getX(), a.getY());
        }
        return new Point((a.getX() + b.getX()) / 2.0f, (a.getY() + b.getY()) / 2.0f);
    }

    private static float distance(Point a, Point b) {
        return (float) Math.hypot(b.x - a.x, b.y - a.y);
    }

    private static float normalizeAngle(float angle) {
        float result = angle;
        while (result > 180.0f) {
            result -= 360.0f;
        }
        while (result < -180.0f) {
            result += 360.0f;
        }
        return result;
    }

    private static BufferRegion writeRegion(ByteArrayOutputStream output, float[] values) {
        int offset = output.size();
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float value : values) {
            buffer.putFloat(value);
        }
        byte[] bytes = buffer.array();
        output.write(bytes, 0, bytes.length);
        return new BufferRegion(offset, bytes.length);
    }

    private static int addAccessor(JSONArray bufferViews, JSONArray accessors,
                                   BufferRegion region, int count, String type,
                                   Float minimum, Float maximum) throws Exception {
        int viewIndex = bufferViews.length();
        bufferViews.put(new JSONObject()
                .put("buffer", 0)
                .put("byteOffset", region.offset)
                .put("byteLength", region.length));
        JSONObject accessor = new JSONObject()
                .put("bufferView", viewIndex)
                .put("componentType", 5126)
                .put("count", count)
                .put("type", type);
        if (minimum != null && maximum != null) {
            accessor.put("min", new JSONArray().put(minimum));
            accessor.put("max", new JSONArray().put(maximum));
        }
        accessors.put(accessor);
        return accessors.length() - 1;
    }

    private static JSONArray floatArray(float[] values) throws Exception {
        JSONArray result = new JSONArray();
        for (float value : values) {
            result.put(value);
        }
        return result;
    }

    private static byte[] createGlb(JSONObject gltf, byte[] binary) throws Exception {
        byte[] json = gltf.toString().getBytes(StandardCharsets.UTF_8);
        int jsonPadding = (4 - json.length % 4) % 4;
        byte[] jsonChunk = Arrays.copyOf(json, json.length + jsonPadding);
        Arrays.fill(jsonChunk, json.length, jsonChunk.length, (byte) 0x20);
        int binaryPadding = (4 - binary.length % 4) % 4;
        byte[] binaryChunk = Arrays.copyOf(binary, binary.length + binaryPadding);
        int totalLength = 12 + 8 + jsonChunk.length + 8 + binaryChunk.length;
        ByteBuffer glb = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(0x46546C67);
        glb.putInt(2);
        glb.putInt(totalLength);
        glb.putInt(jsonChunk.length);
        glb.putInt(0x4E4F534A);
        glb.put(jsonChunk);
        glb.putInt(binaryChunk.length);
        glb.putInt(0x004E4942);
        glb.put(binaryChunk);
        return glb.array();
    }

    private static final class MotionSpec {
        private final int node;
        private final int parentMotion;
        private final int startA;
        private final int startB;
        private final int endA;
        private final int endB;
        private final float restAngle;

        private MotionSpec(int node, int parentMotion, int startA, int startB,
                           int endA, int endB, float restAngle) {
            this.node = node;
            this.parentMotion = parentMotion;
            this.startA = startA;
            this.startB = startB;
            this.endA = endA;
            this.endB = endB;
            this.restAngle = restAngle;
        }
    }

    private static final class DeltaResult {
        private final float[] global;
        private final boolean[] valid;

        private DeltaResult(int size) {
            global = new float[size];
            valid = new boolean[size];
        }
    }

    private static final class Point {
        private final float x;
        private final float y;

        private Point(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private static final class BufferRegion {
        private final int offset;
        private final int length;

        private BufferRegion(int offset, int length) {
            this.offset = offset;
            this.length = length;
        }
    }
}
