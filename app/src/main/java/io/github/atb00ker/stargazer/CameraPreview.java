package io.github.atb00ker.stargazer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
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
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;
import android.view.TextureView;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

final class CameraPreview implements TextureView.SurfaceTextureListener {
    private static final long ANALYSIS_INTERVAL_NANOS = 400_000_000L;

    interface Listener {
        void lens(double horizontal, double vertical, int rotation);
        void frame(long timestamp);
        // Runs on the analysis worker. The packed sensor-space luma is borrowed until this returns.
        void analyze(byte[] luma, int width, int height, long timestamp);
        void analysisUnavailable();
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
    private CaptureRequest previewOnly;
    private CaptureRequest withAnalysis;
    private int generation;
    private int configuration;
    private Size stream;
    private StreamConfigurationMap streams;
    private AnalysisFrames analysis;
    private boolean analysisRequested;
    private boolean analysisFailed;
    private int orientation;
    private PreviewLens lens;
    private boolean realtime;
    private boolean hasVideoStabilization;
    private boolean focusesAtInfinity;
    private Range<Integer> frameRate;

    CameraPreview(Context context, TextureView view, Listener listener) {
        this.view = view;
        this.listener = listener;
        manager = context.getSystemService(CameraManager.class);
        view.setSurfaceTextureListener(this);
    }

    void setAnalysis(boolean enabled) {
        if (analysisRequested == enabled) return;
        analysisRequested = enabled;
        analysisFailed = false;
        if (device == null || surface == null || parked) return;
        // Once a session has both streams, switching only changes the request. The preview never stops.
        if (enabled && analysis == null) configureSession();
        else if (session != null) repeat();
    }

    void start() {
        requested = true;
        if (parked) {
            parked = false;
            if (device != null && surface != null && analysisRequested && !analysisFailed) {
                configureSession();
                return;
            }
            if (session != null) {
                repeat();
                return;
            }
        }
        if (view.isAvailable()) open();
    }

    void park() {
        parked = true;
        if (analysis != null) {
            configureSession();
            return;
        }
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
        closeSession();
        if (device != null) device.close();
        if (surface != null) surface.release();
        device = null;
        surface = null;
        stream = null;
        streams = null;
        analysisFailed = false;
    }

    private void closeSession() {
        configuration++;
        if (session != null) session.close();
        if (analysis != null) analysis.close();
        session = null;
        analysis = null;
        previewOnly = withAnalysis = null;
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
                streams = config;
                Integer sensorOrientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                orientation = sensorOrientation != null ? sensorOrientation : 90;
                Integer source = info.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE);
                realtime = source != null && source == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME;
                int[] stabilization = info.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
                hasVideoStabilization = stabilization != null && stabilization.length > 1;
                Integer calibration = info.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION);
                int[] focusModes = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                Float nearest = info.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                focusesAtInfinity = nearest != null && nearest > 0 && calibration != null
                        && calibration != CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED
                        && focusModes != null && Arrays.stream(focusModes)
                                .anyMatch(mode -> mode == CameraCharacteristics.CONTROL_AF_MODE_OFF);
                frameRate = selectFrameRate(info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES));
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
                        configure();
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

    /** Allow the longest exposure in the dark without slowing the preview in better light. */
    private static Range<Integer> selectFrameRate(Range<Integer>[] ranges) {
        Range<Integer> best = null;
        if (ranges == null) return null;
        for (Range<Integer> range : ranges) {
            if (range.getUpper() < 24 || range.getUpper() > 30) continue;
            if (best == null || range.getLower() < best.getLower()) best = range;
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

    private void configure() {
        SurfaceTexture texture = view.getSurfaceTexture();
        if (texture == null) {
            release();
            return;
        }
        texture.setDefaultBufferSize(stream.getWidth(), stream.getHeight());
        surface = new Surface(texture);
        transform();
        configureSession();
    }

    @SuppressWarnings("deprecation")
    private void configureSession() {
        closeSession();
        int attempt = configuration;
        boolean enableAnalysis = !parked && analysisRequested && !analysisFailed;
        try {
            if (enableAnalysis) {
                Size size = selectAnalysisStream(streams.getOutputSizes(ImageFormat.YUV_420_888));
                if (size == null) {
                    fallback();
                    return;
                }
                analysis = new AnalysisFrames(size, realtime);
            }
            CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            // Keep the image tied to the lens rather than digitally moving it during turns.
            if (hasVideoStabilization) {
                request.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            }
            // Autofocus hunts in the dark and blurs the stars that alignment depends on.
            if (focusesAtInfinity) {
                request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
                request.set(CaptureRequest.LENS_FOCUS_DISTANCE, 0f);
            }
            if (frameRate != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, frameRate);
            previewOnly = request.build();
            Surface analysisSurface = enableAnalysis ? analysis.reader.getSurface() : null;
            if (analysisSurface != null) {
                request.addTarget(analysisSurface);
                withAnalysis = request.build();
            }
            device.createCaptureSession(analysisSurface == null ? Collections.singletonList(surface)
                    : Arrays.asList(surface, analysisSurface), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession configured) {
                    if (attempt != configuration) {
                        configured.close();
                        return;
                    }
                    session = configured;
                    if (!parked) repeat();
                }
                @Override public void onConfigureFailed(CameraCaptureSession configured) {
                    configured.close();
                    if (attempt != configuration) return;
                    if (enableAnalysis) fallback();
                    else fail("Preview unavailable. Tap to retry.");
                }
            }, main);
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException failure) {
            if (attempt != configuration) return;
            if (enableAnalysis) fallback();
            else fail("Preview unavailable. Tap to retry.");
        }
    }

    private Size selectAnalysisStream(Size[] sizes) {
        if (sizes == null) return null;
        Size best = null;
        int bestEdge = 0;
        for (Size size : sizes) {
            int edge = analysisStreamEdge(size.getWidth(), size.getHeight(), stream.getWidth(), stream.getHeight());
            if (edge > bestEdge) {
                best = size;
                bestEdge = edge;
            }
        }
        return best;
    }

    static int analysisStreamEdge(int width, int height, int previewWidth, int previewHeight) {
        int edge = Math.max(width, height);
        return edge >= 640 && edge <= 1280 && (long) width * previewHeight == (long) height * previewWidth
                ? edge : 0;
    }

    private void fallback() {
        analysisFailed = true;
        configureSession();
        if (requested && analysisRequested && analysisFailed) listener.analysisUnavailable();
    }

    private void repeat() {
        try {
            session.setRepeatingRequest(analysisRequested && withAnalysis != null ? withAnalysis : previewOnly,
                    captures, main);
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException failure) {
            if (analysis != null) fallback();
            else fail("Preview interrupted. Tap to retry.");
            return;
        }
        listener.status("", false);
    }

    static void copyLuma(ByteBuffer source, byte[] luma, int width, int height, int rowStride, int pixelStride) {
        ByteBuffer buffer = source.duplicate();
        int offset = buffer.position();
        if (pixelStride == 1 && rowStride == width) {
            buffer.get(luma);
            return;
        }
        for (int row = 0; row < height; row++) {
            int start = offset + row * rowStride;
            if (pixelStride == 1) {
                buffer.position(start);
                buffer.get(luma, row * width, width);
            } else {
                for (int column = 0; column < width; column++) {
                    luma[row * width + column] = buffer.get(start + column * pixelStride);
                }
            }
        }
    }

    private final class AnalysisFrames {
        private final ImageReader reader;
        private final HandlerThread drain = new HandlerThread("camera-images");
        private final Handler images;
        private final ExecutorService worker = Executors.newSingleThreadExecutor(
                runnable -> new Thread(runnable, "sky-analysis"));
        private final byte[] luma;
        private final int width;
        private final int height;
        private final boolean realtime;
        private volatile boolean closed;
        private boolean analyzing;
        private boolean failed;
        private long nextSample;
        private int slowSamples;

        AnalysisFrames(Size size, boolean realtime) {
            width = size.getWidth();
            height = size.getHeight();
            this.realtime = realtime;
            luma = new byte[width * height];
            reader = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2);
            drain.start();
            images = new Handler(drain.getLooper());
            reader.setOnImageAvailableListener(this::receive, images);
        }

        private void receive(ImageReader source) {
            if (closed) return;
            long timestamp;
            try (Image image = source.acquireLatestImage()) {
                if (image == null || failed || analyzing || SystemClock.elapsedRealtimeNanos() < nextSample) return;
                Image.Plane plane = image.getPlanes()[0];
                copyLuma(plane.getBuffer(), luma, width, height, plane.getRowStride(), plane.getPixelStride());
                timestamp = realtime ? image.getTimestamp() : 0;
            } catch (RuntimeException failure) {
                failAnalysis();
                return;
            }
            // Drain the reader independently so a slow match cannot stall the live preview.
            analyzing = true;
            try {
                worker.execute(() -> analyze(timestamp));
            } catch (RejectedExecutionException stopped) {
                if (!closed) failAnalysis();
            }
        }

        private void analyze(long timestamp) {
            if (closed) return;
            long start = SystemClock.elapsedRealtimeNanos();
            try {
                listener.analyze(luma, width, height, timestamp);
            } catch (RuntimeException failure) {
                images.post(this::failAnalysis);
            } finally {
                long duration = SystemClock.elapsedRealtimeNanos() - start;
                images.post(() -> {
                    nextSample = start + Math.max(ANALYSIS_INTERVAL_NANOS, duration * 2);
                    analyzing = false;
                });
            }
        }

        private void failAnalysis() {
            if (failed || closed) return;
            failed = true;
            main.post(() -> {
                if (analysis == this) fallback();
            });
        }

        void close() {
            closed = true;
            reader.setOnImageAvailableListener(null, null);
            images.post(() -> {
                reader.close();
                drain.quitSafely();
            });
            worker.shutdownNow();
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
