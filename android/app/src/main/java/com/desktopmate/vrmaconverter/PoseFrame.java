package com.desktopmate.vrmaconverter;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class PoseFrame {
    private final float timeSeconds;
    private final Map<Integer, Landmark> landmarks;

    public PoseFrame(float timeSeconds, Map<Integer, Landmark> landmarks) {
        this.timeSeconds = timeSeconds;
        this.landmarks = Collections.unmodifiableMap(new HashMap<>(landmarks));
    }

    public float getTimeSeconds() {
        return timeSeconds;
    }

    public Landmark getLandmark(int type) {
        return landmarks.get(type);
    }

    public Map<Integer, Landmark> getLandmarks() {
        return landmarks;
    }

    public int landmarkCount() {
        return landmarks.size();
    }
}
