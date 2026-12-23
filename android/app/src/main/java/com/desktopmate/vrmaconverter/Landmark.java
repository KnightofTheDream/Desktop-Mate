package com.desktopmate.vrmaconverter;

public final class Landmark {
    private final int type;
    private final float x;
    private final float y;
    private final float probability;

    public Landmark(int type, float x, float y, float probability) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.probability = probability;
    }

    public int getType() {
        return type;
    }

    public float getX() {
        return x;
    }

    public float getY() {
        return y;
    }

    public float getProbability() {
        return probability;
    }
}
