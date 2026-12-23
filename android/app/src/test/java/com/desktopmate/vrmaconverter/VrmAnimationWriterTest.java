package com.desktopmate.vrmaconverter;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VrmAnimationWriterTest {
    @Test
    public void writesGlbWithVrmAnimationExtension() throws Exception {
        byte[] content = new VrmAnimationWriter().write(sequence());
        ByteBuffer buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x46546C67, buffer.getInt());
        assertEquals(2, buffer.getInt());
        assertEquals(content.length, buffer.getInt());
        int jsonLength = buffer.getInt();
        assertEquals(0x4E4F534A, buffer.getInt());
        byte[] jsonBytes = new byte[jsonLength];
        buffer.get(jsonBytes);
        JSONObject gltf = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8).trim());

        assertEquals("2.0", gltf.getJSONObject("asset").getString("version"));
        assertTrue(gltf.getJSONArray("extensionsUsed").toString().contains("VRMC_vrm_animation"));
        JSONObject extension = gltf.getJSONObject("extensions")
                .getJSONObject("VRMC_vrm_animation");
        assertEquals("1.0", extension.getString("specVersion"));
        assertEquals(22, extension.getJSONObject("humanoid")
                .getJSONObject("humanBones").length());
        assertEquals(15, gltf.getJSONArray("animations").getJSONObject(0)
                .getJSONArray("channels").length());
    }

    @Test
    public void writesAllViewAngles() throws Exception {
        for (ViewAngle angle : ViewAngle.values()) {
            byte[] content = new VrmAnimationWriter().write(sequence(), angle);
            ByteBuffer buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x46546C67, buffer.getInt());
            assertEquals(2, buffer.getInt());
            assertEquals(content.length, buffer.getInt());
        }
    }

    @Test
    public void profileLowersArmsAndKeepsHeadForward() throws Exception {
        byte[] content = new VrmAnimationWriter().write(walkingSequence(), ViewAngle.PROFILE);
        float[] leftUpperArm = firstRotation(content, 7);
        float[] rightUpperArm = firstRotation(content, 11);
        float[] neck = firstRotation(content, 4);
        float[] head = firstRotation(content, 5);

        assertEquals(-0.7071, leftUpperArm[2], 0.001);
        assertEquals(0.7071, leftUpperArm[3], 0.001);
        assertEquals(0.7071, rightUpperArm[2], 0.001);
        assertEquals(0.7071, rightUpperArm[3], 0.001);
        assertEquals(1.0, neck[3], 0.001);
        assertEquals(1.0, head[3], 0.001);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSequenceWithLessThanTwoFrames() {
        new PoseSequence(Arrays.asList(frame(0.0f, 0.0f, 100.0f)), 320, 240);
    }

    private static float[] firstRotation(byte[] content, int node) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
        buffer.getInt();
        buffer.getInt();
        buffer.getInt();
        int jsonLength = buffer.getInt();
        buffer.getInt();
        byte[] jsonBytes = new byte[jsonLength];
        buffer.get(jsonBytes);
        JSONObject gltf = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8).trim());
        int binaryHeader = 20 + jsonLength;
        buffer.position(binaryHeader);
        buffer.getInt();
        buffer.getInt();
        int binaryStart = buffer.position();
        JSONObject animation = gltf.getJSONArray("animations").getJSONObject(0);
        for (int channelIndex = 0; channelIndex < animation.getJSONArray("channels").length(); channelIndex++) {
            JSONObject channel = animation.getJSONArray("channels").getJSONObject(channelIndex);
            JSONObject target = channel.getJSONObject("target");
            if (target.getInt("node") == node && "rotation".equals(target.getString("path"))) {
                int samplerIndex = channel.getInt("sampler");
                int accessorIndex = animation.getJSONArray("samplers")
                        .getJSONObject(samplerIndex).getInt("output");
                JSONObject accessor = gltf.getJSONArray("accessors").getJSONObject(accessorIndex);
                JSONObject view = gltf.getJSONArray("bufferViews")
                        .getJSONObject(accessor.getInt("bufferView"));
                int offset = view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0);
                buffer.position(binaryStart + offset);
                return new float[]{buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat()};
            }
        }
        throw new IllegalArgumentException("No rotation channel for node " + node);
    }

    private static PoseSequence walkingSequence() {
        return new PoseSequence(Arrays.asList(walkingFrame(0.0f), walkingFrame(1.0f)), 320, 240);
    }

    private static PoseFrame walkingFrame(float time) {
        Map<Integer, Landmark> landmarks = new HashMap<>();
        add(landmarks, PoseTypes.NOSE, 190, 70);
        add(landmarks, PoseTypes.LEFT_EAR, 140, 70);
        add(landmarks, PoseTypes.RIGHT_EAR, 180, 70);
        add(landmarks, PoseTypes.LEFT_SHOULDER, 120, 100);
        add(landmarks, PoseTypes.RIGHT_SHOULDER, 200, 100);
        add(landmarks, PoseTypes.LEFT_ELBOW, 120, 150);
        add(landmarks, PoseTypes.RIGHT_ELBOW, 200, 150);
        add(landmarks, PoseTypes.LEFT_WRIST, 130, 200);
        add(landmarks, PoseTypes.RIGHT_WRIST, 190, 200);
        add(landmarks, PoseTypes.LEFT_INDEX, 135, 220);
        add(landmarks, PoseTypes.RIGHT_INDEX, 195, 220);
        add(landmarks, PoseTypes.LEFT_HIP, 140, 160);
        add(landmarks, PoseTypes.RIGHT_HIP, 180, 160);
        add(landmarks, PoseTypes.LEFT_KNEE, 160, 220);
        add(landmarks, PoseTypes.RIGHT_KNEE, 160, 220);
        add(landmarks, PoseTypes.LEFT_ANKLE, 180, 280);
        add(landmarks, PoseTypes.RIGHT_ANKLE, 140, 280);
        return new PoseFrame(time, landmarks);
    }

    private static PoseSequence sequence() {
        return new PoseSequence(Arrays.asList(
                frame(0.0f, 0.0f, 100.0f),
                frame(1.0f, 10.0f, 80.0f)), 320, 240);
    }

    private static PoseFrame frame(float time, float shiftX, float leftElbowY) {
        Map<Integer, Landmark> landmarks = new HashMap<>();
        add(landmarks, PoseTypes.NOSE, 160 + shiftX, 60);
        add(landmarks, PoseTypes.LEFT_EAR, 140 + shiftX, 70);
        add(landmarks, PoseTypes.RIGHT_EAR, 180 + shiftX, 70);
        add(landmarks, PoseTypes.LEFT_SHOULDER, 120 + shiftX, 100);
        add(landmarks, PoseTypes.RIGHT_SHOULDER, 200 + shiftX, 100);
        add(landmarks, PoseTypes.LEFT_ELBOW, 80 + shiftX, leftElbowY);
        add(landmarks, PoseTypes.RIGHT_ELBOW, 240 + shiftX, 100);
        add(landmarks, PoseTypes.LEFT_WRIST, 40 + shiftX, 100);
        add(landmarks, PoseTypes.RIGHT_WRIST, 280 + shiftX, 100);
        add(landmarks, PoseTypes.LEFT_INDEX, 20 + shiftX, 100);
        add(landmarks, PoseTypes.RIGHT_INDEX, 300 + shiftX, 100);
        add(landmarks, PoseTypes.LEFT_HIP, 140 + shiftX, 160);
        add(landmarks, PoseTypes.RIGHT_HIP, 180 + shiftX, 160);
        add(landmarks, PoseTypes.LEFT_KNEE, 140 + shiftX, 220);
        add(landmarks, PoseTypes.RIGHT_KNEE, 180 + shiftX, 220);
        add(landmarks, PoseTypes.LEFT_ANKLE, 140 + shiftX, 280);
        add(landmarks, PoseTypes.RIGHT_ANKLE, 180 + shiftX, 280);
        return new PoseFrame(time, landmarks);
    }

    private static void add(Map<Integer, Landmark> landmarks, int type, float x, float y) {
        landmarks.put(type, new Landmark(type, x, y, 1.0f));
    }
}
