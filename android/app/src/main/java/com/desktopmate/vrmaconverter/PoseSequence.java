package com.desktopmate.vrmaconverter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PoseSequence {
    private final List<PoseFrame> frames;
    private final int imageWidth;
    private final int imageHeight;

    public PoseSequence(List<PoseFrame> frames, int imageWidth, int imageHeight) {
        if (frames.size() < 2) {
            throw new IllegalArgumentException("Se necesitan al menos dos poses válidas");
        }
        this.frames = Collections.unmodifiableList(new ArrayList<>(frames));
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    public List<PoseFrame> getFrames() {
        return frames;
    }

    public int getImageWidth() {
        return imageWidth;
    }

    public int getImageHeight() {
        return imageHeight;
    }
}
