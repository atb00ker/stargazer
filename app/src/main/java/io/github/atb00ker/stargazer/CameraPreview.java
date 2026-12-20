package io.github.atb00ker.stargazer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;
import android.view.TextureView;

import java.util.Collections;

final class CameraPreview implements TextureView.SurfaceTextureListener {
    interface Listener {
        void lens(double horizontal, double vertical, int rotation);
        void frame(long timestamp);
        void status(String message, boolean retry);
    }

    private final TextureView view;
    private final CameraManager manager;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;
    private boolean requested;
    private boolean opening;
    private boolean parked;
    private CaptureRequest repeating;
    private int generation;
    private Size stream;
    private int orientation;
    private PreviewLens lens;
    private boolean realtime;
    private boolean hasVideoStabilization;

    CameraPreview(Context context, TextureView view, Listener listener) {
        this.view = view;
        this.listener = listener;
        manager = context.getSystemService(CameraManager.class);
        view.setSurfaceTextureListener(this);
    }

    void start() {
        requested = true;
        if (parked) {
            parked = false;
            if (session != null) {
                repeat();
                return;
            }
        }
        if (view.isAvailable()) open();
    }

    void park() {
        parked = true;
        if (session != null) {
            try {
                session.stopRepeating();
            } catch (CameraAccessException | IllegalStateException failure) {
                release();
            }
        }
    }

    void stop() {
        parked = false;
        requested = false;
        release();
    }

    private void release() {
        generation++;
        opening = false;
        if (session != null) session.close();
        if (device != null) device.close();
        if (surface != null) surface.release();
        session = null;
        device = null;
        surface = null;
        stream = null;
        repeating = null;
    }

    private void fail(String message) {
        release();
        listener.status(message, true);
    }

    @SuppressLint("MissingPermission")
    private void open() {
        if (!requested || parked || opening || device != null) return;
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics info = manager.getCameraCharacteristics(id);
                Integer facing = info.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                StreamConfigurationMap config = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (config == null) continue;
                Size[] sizes = config.getOutputSizes(SurfaceTexture.class);
                if (sizes == null || sizes.length == 0) continue;
                stream = selectStream(sizes);
                Integer sensorOrientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                orientation = sensorOrientation != null ? sensorOrientation : 90;
                Integer source = info.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE);
                realtime = source != null && source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME;
                int[] stabilization = info.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
                hasVideoStabilization = stabilization != null && stabilization.length > 1;
                lens = estimateLens(info);
                int attempt = ++generation;
                opening = true;
                listener.status("Opening camera…", false);
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice camera) {
                        if (attempt != generation) {
                            camera.close();
                            return;
                        }
                        opening = false;
                        device = camera;
                        configure(attempt);
                    }
                    @Override public void onDisconnected(CameraDevice camera) {
                        camera.close();
                        if (attempt == generation) fail("Camera disconnected. Tap to retry.");
                    }
                    @Override public void onError(CameraDevice camera, int error) {
                        camera.close();
                        if (attempt == generation) fail("Camera unavailable. Tap to retry.");
                    }
                }, main);
                return;
            }
            fail("This device has no supported rear camera.");
        } catch (CameraAccessException | SecurityException failure) {
            fail("Camera unavailable. Tap to retry.");
        }
    }

    private static Size selectStream(Size[] sizes) {
        Size best = sizes[0];
        long target = 1280L * 960;
        for (Size size : sizes) {
            long area = (long) size.getWidth() * size.getHeight();
            long bestArea = (long) best.getWidth() * best.getHeight();
            if (Math.abs(area - target) < Math.abs(bestArea - target)) best = size;
        }
        return best;
    }

    private PreviewLens estimateLens(CameraCharacteristics info) {
        SizeF sensor = info.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        Rect active = info.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        Size pixels = info.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        float[] focal = info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        double width = sensor == null ? 0 : sensor.getWidth();
        double height = sensor == null ? 0 : sensor.getHeight();
        if (active != null && pixels != null && pixels.getWidth() > 0 && pixels.getHeight() > 0) {
            width *= (double) active.width() / pixels.getWidth();
            height *= (double) active.height() / pixels.getHeight();
        }
        return new PreviewLens((double) stream.getWidth() / stream.getHeight(),
                width, height,
                active == null ? 0 : active.width(), active == null ? 0 : active.height(),
                focal == null || focal.length == 0 ? 0 : focal[0]);
    }

    private final CameraCaptureSession.CaptureCallback captures = new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureCompleted(CameraCaptureSession source, CaptureRequest request,
                                                  TotalCaptureResult result) {
            if (source != session || parked || !requested) return;
            // Use the result and active array of the same logical preview stream.
            Float focal = result.get(CaptureResult.LENS_FOCAL_LENGTH);
            Rect crop = result.get(CaptureResult.SCALER_CROP_REGION);
            if (lens.update(focal == null ? 0 : focal, crop == null ? 0 : crop.width(),
                    crop == null ? 0 : crop.height())) {
                transform();
            }
        }
    };

    @SuppressWarnings("deprecation")
    private void configure(int attempt) {
        SurfaceTexture texture = view.getSurfaceTexture();
        if (texture == null) {
            release();
            return;
        }
        texture.setDefaultBufferSize(stream.getWidth(), stream.getHeight());
        surface = new Surface(texture);
        transform();
        try {
            CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            // Keep the image tied to the lens rather than digitally moving it during turns.
            if (hasVideoStabilization) {
                request.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            }
            repeating = request.build();
            device.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession configured) {
                    if (attempt != generation) {
                        configured.close();
                        return;
                    }
                    session = configured;
                    if (!parked) repeat();
                }
                @Override public void onConfigureFailed(CameraCaptureSession configured) {
                    configured.close();
                    if (attempt == generation) fail("Preview unavailable. Tap to retry.");
                }
            }, main);
        } catch (CameraAccessException | IllegalStateException failure) {
            fail("Preview unavailable. Tap to retry.");
        }
    }

    private void repeat() {
        try {
            session.setRepeatingRequest(repeating, captures, main);
            listener.status("", false);
        } catch (CameraAccessException | IllegalStateException failure) {
            fail("Preview interrupted. Tap to retry.");
        }
    }

    void transform() {
        if (stream == null || view.getWidth() == 0 || view.getHeight() == 0 || view.getDisplay() == null) return;
        int rotation = (orientation - view.getDisplay().getRotation() * 90 + 360) % 360;
        float width = view.getWidth();
        float height = view.getHeight();
        float sourceWidth = stream.getWidth();
        float sourceHeight = stream.getHeight();
        boolean sideways = rotation % 180 != 0;
        float scale = Math.max(width / (sideways ? sourceHeight : sourceWidth),
                height / (sideways ? sourceWidth : sourceHeight));
        Matrix matrix = new Matrix();
        matrix.postTranslate(-width / 2, -height / 2);
        // TextureView already accounts for the camera sensor's native rotation.
        boolean nativeSideways = orientation % 180 != 0;
        matrix.postScale((nativeSideways ? sourceHeight : sourceWidth) * scale / width,
                (nativeSideways ? sourceWidth : sourceHeight) * scale / height);
        matrix.postRotate(-view.getDisplay().getRotation() * 90);
        matrix.postTranslate(width / 2, height / 2);
        view.setTransform(matrix);
        listener.lens(lens.horizontal, lens.vertical, rotation);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        open();
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        transform();
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        release();
        return true;
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
        if (requested && !parked && session != null) {
            listener.frame(realtime ? texture.getTimestamp() : 0);
        }
    }
}
