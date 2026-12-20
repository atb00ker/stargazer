package io.github.atb00ker.stargazer;

/** Camera2 sensor crop followed by stream aspect crop, before display rotation. */
final class PreviewLens {
    private final double aspect;
    private final double sensorWidth;
    private final double sensorHeight;
    private final int activeWidth;
    private final int activeHeight;
    private double focal;
    private int width;
    private int height;
    double horizontal;
    double vertical;

    PreviewLens(double aspect, double sensorWidth, double sensorHeight,
                int activeWidth, int activeHeight, double initialFocal) {
        this.aspect = aspect;
        this.sensorWidth = sensorWidth;
        this.sensorHeight = sensorHeight;
        this.activeWidth = activeWidth;
        this.activeHeight = activeHeight;
        update(initialFocal, activeWidth, activeHeight);
    }

    boolean update(double focalLength, int cropWidth, int cropHeight) {
        // Missing optional result fields keep the most recent usable measurement.
        if (!(focalLength > 0 && Double.isFinite(focalLength))) focalLength = focal;
        if (cropWidth <= 0 || cropHeight <= 0 || cropWidth > activeWidth || cropHeight > activeHeight) {
            cropWidth = width;
            cropHeight = height;
        }
        if (horizontal > 0 && focalLength == focal && cropWidth == width && cropHeight == height) {
            return false;
        }
        focal = focalLength;
        width = cropWidth;
        height = cropHeight;
        double halfSpan = Math.tan(Math.PI / 6); // 60 degrees if no physical calibration exists.
        if (sensorWidth > 0 && sensorHeight > 0 && focal > 0) {
            double visibleWidth = width > 0 ? sensorWidth * width / activeWidth : sensorWidth;
            double visibleHeight = height > 0 ? sensorHeight * height / activeHeight : sensorHeight;
            halfSpan = Math.min(visibleWidth, visibleHeight * aspect) / (2 * focal);
        }
        horizontal = Math.toDegrees(2 * Math.atan(halfSpan));
        vertical = Math.toDegrees(2 * Math.atan(halfSpan / aspect));
        return true;
    }
}
