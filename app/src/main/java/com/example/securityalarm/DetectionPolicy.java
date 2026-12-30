package com.example.securityalarm;

public final class DetectionPolicy {

    private DetectionPolicy() {
    }

    public static boolean accepts(String label, float score) {
        return accepts(label, score, "strict");
    }

    public static boolean accepts(String label, float score, String sensitivity) {
        ObjectDetectionClassifier.Kind kind = ObjectDetectionClassifier.classify(label);
        boolean balanced = "balanced".equalsIgnoreCase(sensitivity);
        if (kind == ObjectDetectionClassifier.Kind.PERSON) {
            return score >= (balanced ? 0.25f : 0.60f);
        }
        if (kind == ObjectDetectionClassifier.Kind.ANIMAL) {
            return score >= (balanced ? 0.30f : 0.70f);
        }
        if (kind == ObjectDetectionClassifier.Kind.VEHICLE) {
            return score >= (balanced ? 0.30f : 0.65f);
        }
        return false;
    }
}
