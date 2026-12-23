package com.desktopmate.vrmaconverter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public final class VrmAnimationWriter {
    private static final String EXTENSION_NAME = "VRMC_vrm_animation";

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
                    PoseTypes.LEFT_ELBOW, -1, 0.0f),
            new MotionSpec(8, 3, PoseTypes.LEFT_ELBOW, -1,
                    PoseTypes.LEFT_WRIST, -1, 0.0f),
            new MotionSpec(9, 4, PoseTypes.LEFT_WRIST, -1,
                    PoseTypes.LEFT_INDEX, -1, 0.0f),
            new MotionSpec(11, 0, PoseTypes.RIGHT_SHOULDER, -1,
                    PoseTypes.RIGHT_ELBOW, -1, 180.0f),
            new MotionSpec(12, 6, PoseTypes.RIGHT_ELBOW, -1,
                    PoseTypes.RIGHT_WRIST, -1, 180.0f),
            new MotionSpec(13, 7, PoseTypes.RIGHT_WRIST, -1,
                    PoseTypes.RIGHT_INDEX, -1, 180.0f),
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
        List<PoseFrame> frames = sequence.getFrames();
        int frameCount = frames.size();
        float[] times = new float[frameCount];
        float[] translations = new float[frameCount * 3];
        float[][] rotations = new float[MOTION_SPECS.length][frameCount * 4];

        Point origin = null;
        float scale = 0.0f;
        float[] previousTranslation = {0.0f, 1.0f, 0.0f};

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
                translation[0] += (hipCenter.x - origin.x) / scale;
                translation[1] += (origin.y - hipCenter.y) / scale;
                previousTranslation = translation.clone();
            }
            translations[frameIndex * 3] = translation[0];
            translations[frameIndex * 3 + 1] = translation[1];
            translations[frameIndex * 3 + 2] = translation[2];

            float[] globalDeltas = computeGlobalDeltas(frame);
            for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
                MotionSpec spec = MOTION_SPECS[motionIndex];
                float parentDelta = spec.parentMotion >= 0
                        ? globalDeltas[spec.parentMotion] : 0.0f;
                float localDelta = normalizeAngle(globalDeltas[motionIndex] - parentDelta);
                double halfAngle = Math.toRadians(localDelta) / 2.0;
                int offset = frameIndex * 4;
                rotations[motionIndex][offset] = 0.0f;
                rotations[motionIndex][offset + 1] = 0.0f;
                rotations[motionIndex][offset + 2] = (float) Math.sin(halfAngle);
                rotations[motionIndex][offset + 3] = (float) Math.cos(halfAngle);
            }
        }

        ByteArrayOutputStream binary = new ByteArrayOutputStream();
        BufferRegion timesRegion = writeRegion(binary, times);
        BufferRegion translationsRegion = writeRegion(binary, translations);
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
                timesAccessor, translationAccessor, rotationAccessors)));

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
                                               int[] rotationAccessors) throws Exception {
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

    private static float[] computeGlobalDeltas(PoseFrame frame) {
        float[] result = new float[MOTION_SPECS.length];
        for (int motionIndex = 0; motionIndex < MOTION_SPECS.length; motionIndex++) {
            MotionSpec spec = MOTION_SPECS[motionIndex];
            Point start = point(frame, spec.startA, spec.startB);
            Point end = point(frame, spec.endA, spec.endB);
            if (start != null && end != null && distance(start, end) > 0.001f) {
                double angle = Math.toDegrees(Math.atan2(-(end.y - start.y), end.x - start.x));
                result[motionIndex] = normalizeAngle((float) angle - spec.restAngle);
            } else if (spec.parentMotion >= 0) {
                result[motionIndex] = result[spec.parentMotion];
            } else {
                result[motionIndex] = 0.0f;
            }
        }
        return result;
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
