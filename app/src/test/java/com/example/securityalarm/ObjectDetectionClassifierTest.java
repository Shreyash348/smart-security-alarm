package com.example.securityalarm;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ObjectDetectionClassifierTest {

    @Test
    public void personClassIsSeparateFromAnimalClasses() {
        assertEquals(ObjectDetectionClassifier.Kind.PERSON,
                ObjectDetectionClassifier.classify("person"));
        assertEquals(ObjectDetectionClassifier.Kind.ANIMAL,
                ObjectDetectionClassifier.classify("dog"));
        assertEquals(ObjectDetectionClassifier.Kind.ANIMAL,
                ObjectDetectionClassifier.classify("cat"));
    }

    @Test
    public void commonVehicleClassesAreRecognized() {
        assertEquals(ObjectDetectionClassifier.Kind.VEHICLE,
                ObjectDetectionClassifier.classify("car"));
        assertEquals(ObjectDetectionClassifier.Kind.VEHICLE,
                ObjectDetectionClassifier.classify("motorcycle"));
        assertEquals(ObjectDetectionClassifier.Kind.VEHICLE,
                ObjectDetectionClassifier.classify("truck"));
        assertEquals(ObjectDetectionClassifier.Kind.VEHICLE,
                ObjectDetectionClassifier.classify("bicycle"));
    }

    @Test
    public void unknownOrMissingClassesStayUnclassified() {
        assertEquals(ObjectDetectionClassifier.Kind.OTHER,
                ObjectDetectionClassifier.classify("tree"));
        assertEquals(ObjectDetectionClassifier.Kind.OTHER,
                ObjectDetectionClassifier.classify(null));
        assertEquals(ObjectDetectionClassifier.Kind.PERSON,
                ObjectDetectionClassifier.classify(" Person "));
    }

    @Test
    public void detectionPolicyRejectsIrrelevantAndLowConfidenceLabels() {
        assertEquals(false, DetectionPolicy.accepts("toilet", 0.99f));
        assertEquals(false, DetectionPolicy.accepts("scissors", 0.99f));
        assertEquals(false, DetectionPolicy.accepts("kite", 0.99f));
        assertEquals(false, DetectionPolicy.accepts("person", 0.59f));
        assertEquals(true, DetectionPolicy.accepts("person", 0.60f));
        assertEquals(false, DetectionPolicy.accepts("dog", 0.69f));
        assertEquals(true, DetectionPolicy.accepts("dog", 0.70f));
        assertEquals(false, DetectionPolicy.accepts("car", 0.64f));
        assertEquals(true, DetectionPolicy.accepts("car", 0.65f));
        assertEquals(true, DetectionPolicy.accepts("person", 0.52f, "balanced"));
        assertEquals(true, DetectionPolicy.accepts("person", 0.30f, "balanced"));
        assertEquals(true, DetectionPolicy.accepts("dog", 0.35f, "balanced"));
        assertEquals(true, DetectionPolicy.accepts("car", 0.35f, "balanced"));
    }
}
