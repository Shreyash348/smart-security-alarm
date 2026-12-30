package com.example.securityalarm;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.io.InputStream;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class YoloObjectDetectorInstrumentedTest {

    @Test
    public void loadsBundledModelAndRunsCameraSizedFrame() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap frame = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        frame.eraseColor(Color.rgb(114, 114, 114));
        try (YoloObjectDetector detector = new YoloObjectDetector(context)) {
            for (int iteration = 0; iteration < 3; iteration++) {
                long startedAt = SystemClock.elapsedRealtime();
                List<YoloObjectDetector.Prediction> predictions =
                        detector.detect(frame, "balanced");
                long duration = SystemClock.elapsedRealtime() - startedAt;
                Log.i("Yolo11DetectorTest",
                        "Warm inference " + iteration + " completed in " + duration + " ms");
                assertNotNull(predictions);
                for (YoloObjectDetector.Prediction prediction : predictions) {
                    assertTrue(prediction.bounds.width() > 0f);
                    assertTrue(prediction.bounds.height() > 0f);
                }
            }

            try (InputStream sample = InstrumentationRegistry.getInstrumentation()
                    .getContext().getAssets().open("yolo-multiple-people.jpg")) {
                Bitmap peopleFrame = BitmapFactory.decodeStream(sample);
                assertNotNull(peopleFrame);
                try {
                    List<YoloObjectDetector.Prediction> detections =
                            detector.detect(peopleFrame, "balanced");
                    long detectedPeople = detections.stream()
                            .filter(prediction -> "person".equals(prediction.label))
                            .count();
                    Log.i("Yolo11DetectorTest",
                            "Multiple-person sample detected " + detectedPeople + " people");
                    assertTrue("Expected multiple people in the sample frame",
                            detectedPeople >= 2);
                } finally {
                    peopleFrame.recycle();
                }
            }
        } finally {
            frame.recycle();
        }
    }
}
