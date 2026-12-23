package com.desktopmate.vrmaconverter;

public enum ViewAngle {
    FRONT,
    PROFILE,
    BACK;

    public static ViewAngle fromIndex(int index) {
        switch (index) {
            case 1:
                return PROFILE;
            case 2:
                return BACK;
            default:
                return FRONT;
        }
    }
}
