package io.github.muxue1230.mig.api.component;

/**
 * Optic configuration payload stored in {@code mig:optic_state}.
 */
public record OpticStateData(
        int zoomIndex,
        int zeroDistanceM,
        int reticleBrightness,
        boolean thermalActive
) {
    public static final OpticStateData DEFAULT = new OpticStateData(0, 100, 5, false);

    public OpticStateData {
        if (zoomIndex < 0) zoomIndex = 0;
        if (zeroDistanceM < 0) zeroDistanceM = 0;
        if (reticleBrightness < 0) reticleBrightness = 0;
        if (reticleBrightness > 10) reticleBrightness = 10;
    }
}
