package com.desktopmate.vrmaconverter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PointF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseDetection;
import com.google.mlkit.vision.pose.PoseDetector;
import com.google.mlkit.vision.pose.PoseDetectorOptionsBase;
import com.google.mlkit.vision.pose.PoseLandmark;
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class VideoPoseConverter {
    public enum Stage {
        READING,
        DETECTING,
        GENERATING
    }

    public interface ProgressListener {
        void onProgress(Stage stage, int current, int total);
    }

    private static final int SAMPLE_FPS = 15;
    private static final int MAX_FRAMES = 900;
    private static final int MAX_IMAGE_DIMENSION = 640;
    private static final float MIN_LANDMARK_PROBABILITY = 0.25f;

    public PoseSequence convert(Context context, Uri videoUri) throws Exception {
        return convert(context, videoUri, null);
    }

    public PoseSequence convert(Context context, Uri videoUri, ProgressListener listener) throws Exception {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        PoseDetector detector = PoseDetection.getClient(
                new AccuratePoseDetectorOptions.Builder()
                        .setDetectorMode(PoseDetectorOptionsBase.SINGLE_IMAGE_MODE)
                        .build());
        try {
            retriever.setDataSource(context, videoUri);
            long durationMs = Long.parseLong(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if (durationMs <= 0) {
                throw new IllegalArgumentException("El video no tiene una duración válida");
            }
            int rotation = parseRotation(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            int frameCount = (int) Math.min(MAX_FRAMES,
                    Math.max(2, durationMs * SAMPLE_FPS / 1000));
            long durationUs = durationMs * 1000;
            long stepUs = Math.max(1, durationUs / frameCount);
            List<PoseFrame> frames = new ArrayList<>();
            int imageWidth = 0;
            int imageHeight = 0;
            notifyProgress(listener, Stage.READING, 0, frameCount);

            for (int index = 0; index < frameCount; index++) {
                notifyProgress(listener, Stage.DETECTING, index + 1, frameCount);
                long timeUs = Math.min(index * stepUs, durationUs - 1);
                Bitmap bitmap = retriever.getFrameAtTime(
                        timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
                if (bitmap == null) {
                    continue;
                }
                try {
                    Bitmap scaled = scaleBitmap(bitmap);
                    if (scaled != bitmap) {
                        bitmap.recycle();
                    }
                    bitmap = scaled;
                    imageWidth = bitmap.getWidth();
                    imageHeight = bitmap.getHeight();
                    InputImage image = InputImage.fromBitmap(bitmap, rotation);
                    Pose pose;
                    try {
                        pose = Tasks.await(detector.process(image));
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw exception;
                    } catch (Exception exception) {
                        continue;
                    }
                    Map<Integer, Landmark> landmarks = readLandmarks(pose);
                    if (landmarks.size() >= 8) {
                        frames.add(new PoseFrame(timeUs / 1_000_000.0f, landmarks));
                    }
                } finally {
                    bitmap.recycle();
                }
            }
            if (frames.size() < 2) {
                throw new IllegalStateException(
                        "No se detectaron suficientes poses. Usa un video con la persona de cuerpo completo visible.");
            }
            notifyProgress(listener, Stage.GENERATING, frames.size(), frames.size());
            return new PoseSequence(frames, imageWidth, imageHeight);
        } finally {
            detector.close();
            retriever.release();
        }
    }

    private static void notifyProgress(ProgressListener listener, Stage stage, int current, int total) {
        if (listener != null) {
            listener.onProgress(stage, current, total);
        }
    }

    private static Bitmap scaleBitmap(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int largest = Math.max(width, height);
        if (largest <= MAX_IMAGE_DIMENSION) {
            return bitmap;
        }
        float scale = (float) MAX_IMAGE_DIMENSION / largest;
        int scaledWidth = Math.max(1, Math.round(width * scale));
        int scaledHeight = Math.max(1, Math.round(height * scale));
        return Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true);
    }

    private static Map<Integer, Landmark> readLandmarks(Pose pose) {
        Map<Integer, Landmark> result = new HashMap<>();
        for (PoseLandmark landmark : pose.getAllPoseLandmarks()) {
            int type = mapLandmarkType(landmark.getLandmarkType());
            PointF position = landmark.getPosition();
            if (type >= 0 && position != null
                    && landmark.getInFrameLikelihood() >= MIN_LANDMARK_PROBABILITY) {
                result.put(type, new Landmark(type, position.x, position.y,
                        landmark.getInFrameLikelihood()));
            }
        }
        return result;
    }

    private static int parseRotation(String value) {
        if (value == null) {
            return 0;
        }
        try {
            int rotation = Integer.parseInt(value);
            return rotation == 90 || rotation == 180 || rotation == 270 ? rotation : 0;
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static int mapLandmarkType(int type) {
        switch (type) {
            case PoseLandmark.NOSE:
                return PoseTypes.NOSE;
            case PoseLandmark.LEFT_EYE_INNER:
                return PoseTypes.LEFT_EYE_INNER;
            case PoseLandmark.LEFT_EYE:
                return PoseTypes.LEFT_EYE;
            case PoseLandmark.LEFT_EYE_OUTER:
                return PoseTypes.LEFT_EYE_OUTER;
            case PoseLandmark.RIGHT_EYE_INNER:
                return PoseTypes.RIGHT_EYE_INNER;
            case PoseLandmark.RIGHT_EYE:
                return PoseTypes.RIGHT_EYE;
            case PoseLandmark.RIGHT_EYE_OUTER:
                return PoseTypes.RIGHT_EYE_OUTER;
            case PoseLandmark.LEFT_EAR:
                return PoseTypes.LEFT_EAR;
            case PoseLandmark.RIGHT_EAR:
                return PoseTypes.RIGHT_EAR;
            case PoseLandmark.LEFT_MOUTH:
                return PoseTypes.LEFT_MOUTH;
            case PoseLandmark.RIGHT_MOUTH:
                return PoseTypes.RIGHT_MOUTH;
            case PoseLandmark.LEFT_SHOULDER:
                return PoseTypes.LEFT_SHOULDER;
            case PoseLandmark.RIGHT_SHOULDER:
                return PoseTypes.RIGHT_SHOULDER;
            case PoseLandmark.LEFT_ELBOW:
                return PoseTypes.LEFT_ELBOW;
            case PoseLandmark.RIGHT_ELBOW:
                return PoseTypes.RIGHT_ELBOW;
            case PoseLandmark.LEFT_WRIST:
                return PoseTypes.LEFT_WRIST;
            case PoseLandmark.RIGHT_WRIST:
                return PoseTypes.RIGHT_WRIST;
            case PoseLandmark.LEFT_PINKY:
                return PoseTypes.LEFT_PINKY;
            case PoseLandmark.RIGHT_PINKY:
                return PoseTypes.RIGHT_PINKY;
            case PoseLandmark.LEFT_INDEX:
                return PoseTypes.LEFT_INDEX;
            case PoseLandmark.RIGHT_INDEX:
                return PoseTypes.RIGHT_INDEX;
            case PoseLandmark.LEFT_THUMB:
                return PoseTypes.LEFT_THUMB;
            case PoseLandmark.RIGHT_THUMB:
                return PoseTypes.RIGHT_THUMB;
            case PoseLandmark.LEFT_HIP:
                return PoseTypes.LEFT_HIP;
            case PoseLandmark.RIGHT_HIP:
                return PoseTypes.RIGHT_HIP;
            case PoseLandmark.LEFT_KNEE:
                return PoseTypes.LEFT_KNEE;
            case PoseLandmark.RIGHT_KNEE:
                return PoseTypes.RIGHT_KNEE;
            case PoseLandmark.LEFT_ANKLE:
                return PoseTypes.LEFT_ANKLE;
            case PoseLandmark.RIGHT_ANKLE:
                return PoseTypes.RIGHT_ANKLE;
            case PoseLandmark.LEFT_HEEL:
                return PoseTypes.LEFT_HEEL;
            case PoseLandmark.RIGHT_HEEL:
                return PoseTypes.RIGHT_HEEL;
            case PoseLandmark.LEFT_FOOT_INDEX:
                return PoseTypes.LEFT_FOOT_INDEX;
            case PoseLandmark.RIGHT_FOOT_INDEX:
                return PoseTypes.RIGHT_FOOT_INDEX;
            default:
                return -1;
        }
    }
}
