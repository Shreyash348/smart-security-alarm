package com.example.securityalarm;

import java.util.Locale;

public final class ObjectDetectionClassifier {

    private ObjectDetectionClassifier() {
    }

    public static Kind classify(String label) {
        if (label == null) {
            return Kind.OTHER;
        }
        String normalized = label.trim().toLowerCase(Locale.ROOT);
        if ("person".equals(normalized)) {
            return Kind.PERSON;
        }
        switch (normalized) {
            case "bird":
            case "cat":
            case "dog":
            case "horse":
            case "sheep":
            case "cow":
            case "elephant":
            case "bear":
            case "zebra":
            case "giraffe":
                return Kind.ANIMAL;
            case "bicycle":
            case "car":
            case "motorcycle":
            case "airplane":
            case "bus":
            case "train":
            case "truck":
            case "boat":
                return Kind.VEHICLE;
            default:
                return Kind.OTHER;
        }
    }

    public enum Kind {
        PERSON,
        ANIMAL,
        VEHICLE,
        OTHER
    }
}
