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

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSequenceWithLessThanTwoFrames() {
        new PoseSequence(Arrays.asList(frame(0.0f, 0.0f, 100.0f)), 320, 240);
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
