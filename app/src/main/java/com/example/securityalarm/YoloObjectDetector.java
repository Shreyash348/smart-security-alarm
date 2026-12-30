package com.example.securityalarm;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.RectF;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.OnnxValue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class YoloObjectDetector implements AutoCloseable {

    private static final String MODEL_ASSET = "yolo11n.onnx";
    private static final int INPUT_SIZE = 640;
    private static final int CLASS_COUNT = 80;
    private static final int MAX_DETECTIONS = 30;
    private static final int INFERENCE_THREADS = 2;
    private static final float NMS_IOU_THRESHOLD = 0.45f;

    private final OrtSession session;
    private final OrtEnvironment environment;
    private final String inputName;

    YoloObjectDetector(Context context) throws IOException, OrtException {
        File modelFile = copyModelToCache(context);
        environment = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = createSessionOptions()) {
            session = environment.createSession(modelFile.getAbsolutePath(), options);
        }
        inputName = session.getInputNames().iterator().next();
    }

    private OrtSession.SessionOptions createSessionOptions() throws OrtException {
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(Math.min(INFERENCE_THREADS,
                Runtime.getRuntime().availableProcessors()));
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        return options;
    }

    List<Prediction> detect(Bitmap bitmap, String sensitivity) throws OrtException {
        int sourceWidth = bitmap.getWidth();
        int sourceHeight = bitmap.getHeight();
        float scale = Math.min(INPUT_SIZE / (float) sourceWidth,
                INPUT_SIZE / (float) sourceHeight);
        int resizedWidth = Math.max(1, Math.round(sourceWidth * scale));
        int resizedHeight = Math.max(1, Math.round(sourceHeight * scale));
        int leftPadding = (INPUT_SIZE - resizedWidth) / 2;
        int topPadding = (INPUT_SIZE - resizedHeight) / 2;

        Bitmap resized = Bitmap.createScaledBitmap(
                bitmap, resizedWidth, resizedHeight, true);
        int[] pixels = new int[resizedWidth * resizedHeight];
        resized.getPixels(pixels, 0, resizedWidth, 0, 0, resizedWidth, resizedHeight);
        if (resized != bitmap) {
            resized.recycle();
        }

        float[] input = new float[3 * INPUT_SIZE * INPUT_SIZE];
        float padColor = 114f / 255f;
        int planeSize = INPUT_SIZE * INPUT_SIZE;
        java.util.Arrays.fill(input, 0, planeSize, padColor);
        java.util.Arrays.fill(input, planeSize, planeSize * 2, padColor);
        java.util.Arrays.fill(input, planeSize * 2, planeSize * 3, padColor);
        for (int y = 0; y < resizedHeight; y++) {
            int inputRow = (y + topPadding) * INPUT_SIZE + leftPadding;
            int pixelRow = y * resizedWidth;
            for (int x = 0; x < resizedWidth; x++) {
                int pixel = pixels[pixelRow + x];
                int index = inputRow + x;
                input[index] = ((pixel >> 16) & 0xFF) / 255f;
                input[planeSize + index] = ((pixel >> 8) & 0xFF) / 255f;
                input[planeSize * 2 + index] = (pixel & 0xFF) / 255f;
            }
        }

        List<Prediction> candidates = new ArrayList<>();
        long[] inputShape = {1, 3, INPUT_SIZE, INPUT_SIZE};
        try (OnnxTensor tensor = OnnxTensor.createTensor(
                environment, FloatBuffer.wrap(input), inputShape);
             OrtSession.Result result = session.run(singleInput(tensor))) {
            OnnxValue value = result.get(0);
            Object rawOutput = value.getValue();
            if (!(rawOutput instanceof float[][][])) {
                throw new IllegalStateException("YOLO output tensor is not float data");
            }
            float[][] output = ((float[][][]) rawOutput)[0];
            if (output.length != CLASS_COUNT + 4 || output[0].length != 8400) {
                throw new IllegalStateException("Unexpected YOLO output tensor shape");
            }
            for (int anchor = 0; anchor < output[0].length; anchor++) {
                int bestClass = -1;
                float bestScore = 0f;
                for (int classIndex = 0; classIndex < CLASS_COUNT; classIndex++) {
                    String label = labelFor(classIndex);
                    if (label == null) {
                        continue;
                    }
                    float score = output[classIndex + 4][anchor];
                    if (score > bestScore) {
                        bestScore = score;
                        bestClass = classIndex;
                    }
                }
                if (bestClass < 0) {
                    continue;
                }
                String label = labelFor(bestClass);
                if (!DetectionPolicy.accepts(label, bestScore, sensitivity)) {
                    continue;
                }
                float centerX = (output[0][anchor] - leftPadding) / scale;
                float centerY = (output[1][anchor] - topPadding) / scale;
                float width = output[2][anchor] / scale;
                float height = output[3][anchor] / scale;
                RectF bounds = new RectF(
                        clamp(centerX - width / 2f, 0f, sourceWidth),
                        clamp(centerY - height / 2f, 0f, sourceHeight),
                        clamp(centerX + width / 2f, 0f, sourceWidth),
                        clamp(centerY + height / 2f, 0f, sourceHeight));
                if (bounds.width() >= 2f && bounds.height() >= 2f) {
                    candidates.add(new Prediction(label, bestClass, bestScore, bounds));
                }
            }
        }
        return applyNms(candidates);
    }

    private Map<String, OnnxTensor> singleInput(OnnxTensor tensor) {
        Map<String, OnnxTensor> inputs = new HashMap<>();
        inputs.put(inputName, tensor);
        return inputs;
    }

    private List<Prediction> applyNms(List<Prediction> candidates) {
        candidates.sort(Comparator.comparingDouble(
                (Prediction prediction) -> prediction.score).reversed());
        List<Prediction> kept = new ArrayList<>();
        for (Prediction candidate : candidates) {
            boolean overlaps = false;
            for (Prediction accepted : kept) {
                if (candidate.classIndex == accepted.classIndex
                        && intersectionOverUnion(candidate.bounds, accepted.bounds)
                        > NMS_IOU_THRESHOLD) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) {
                kept.add(candidate);
                if (kept.size() >= MAX_DETECTIONS) {
                    break;
                }
            }
        }
        return kept;
    }

    private float intersectionOverUnion(RectF first, RectF second) {
        float intersectionWidth = Math.max(0f,
                Math.min(first.right, second.right) - Math.max(first.left, second.left));
        float intersectionHeight = Math.max(0f,
                Math.min(first.bottom, second.bottom) - Math.max(first.top, second.top));
        float intersection = intersectionWidth * intersectionHeight;
        float union = first.width() * first.height()
                + second.width() * second.height() - intersection;
        return union <= 0f ? 0f : intersection / union;
    }

    private String labelFor(int classIndex) {
        switch (classIndex) {
            case 0: return "person";
            case 1: return "bicycle";
            case 2: return "car";
            case 3: return "motorcycle";
            case 4: return "airplane";
            case 5: return "bus";
            case 6: return "train";
            case 7: return "truck";
            case 8: return "boat";
            case 14: return "bird";
            case 15: return "cat";
            case 16: return "dog";
            case 17: return "horse";
            case 18: return "sheep";
            case 19: return "cow";
            case 20: return "elephant";
            case 21: return "bear";
            case 22: return "zebra";
            case 23: return "giraffe";
            default: return null;
        }
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private File copyModelToCache(Context context) throws IOException {
        File modelFile = new File(context.getCodeCacheDir(), MODEL_ASSET);
        try (AssetFileDescriptor descriptor = context.getAssets().openFd(MODEL_ASSET)) {
            if (modelFile.isFile() && modelFile.length() == descriptor.getLength()) {
                return modelFile;
            }
        }
        try (InputStream input = context.getAssets().open(MODEL_ASSET);
             FileOutputStream output = new FileOutputStream(modelFile, false)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            output.getFD().sync();
        }
        return modelFile;
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }

    static final class Prediction {
        final String label;
        final int classIndex;
        final float score;
        final RectF bounds;

        Prediction(String label, int classIndex, float score, RectF bounds) {
            this.label = label;
            this.classIndex = classIndex;
            this.score = score;
            this.bounds = new RectF(bounds);
        }
    }
}
