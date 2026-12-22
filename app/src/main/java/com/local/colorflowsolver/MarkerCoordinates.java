package com.local.colorflowsolver;

/* loaded from: classes2.dex */
final class MarkerCoordinates {
    private MarkerCoordinates() {
    }

    static float localPixel(float fraction, int displayPixels, int overlayOrigin) {
        return (displayPixels * fraction) - overlayOrigin;
    }
}
