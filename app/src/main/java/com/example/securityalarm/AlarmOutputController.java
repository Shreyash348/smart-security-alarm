package com.example.securityalarm;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.widget.Toast;

final class AlarmOutputController {

    private static final String TAG = "SecurityAlarm";
    private static final long[] VIBRATION_PATTERN = {0, 450, 220, 450, 500};
    private static final long[] TEST_VIBRATION_PATTERN = {0, 180, 140, 180};
    private static final long TEST_SOUND_DURATION_MS = 5_000L;
    private static final int[] BEEP_TONES = {
            ToneGenerator.TONE_PROP_BEEP2,
            ToneGenerator.TONE_PROP_BEEP2,
            ToneGenerator.TONE_PROP_BEEP
    };
    private static final int[] BEEP_DURATIONS_MS = {170, 170, 500};
    private static final int[] BEEP_GAPS_MS = {120, 180, 500};

    private final Handler handler = new Handler();

    private ToneGenerator toneGenerator;
    private int beepStep;
    private Vibrator vibrator;
    private boolean vibrating;
    private final Runnable beepLoop = new Runnable() {
        @Override
        public void run() {
            if (toneGenerator == null) {
                return;
            }
            toneGenerator.startTone(BEEP_TONES[beepStep], BEEP_DURATIONS_MS[beepStep]);
            int delay = BEEP_DURATIONS_MS[beepStep] + BEEP_GAPS_MS[beepStep];
            beepStep = (beepStep + 1) % BEEP_TONES.length;
            handler.postDelayed(this, delay);
        }
    };

    void start(Context context, boolean soundEnabled, boolean vibrationEnabled) {
        if (soundEnabled) {
            startSound();
        } else {
            stopSound();
        }

        if (vibrationEnabled && !vibrating) {
            startVibration(context);
        } else if (!vibrationEnabled) {
            stopVibration();
        }
    }

    void stop() {
        stopSound();
        stopVibration();
    }

    static void playTest(Context context, Handler handler,
                         boolean soundEnabled, boolean vibrationEnabled) {
        boolean soundStarted = false;
        if (soundEnabled) {
            ToneGenerator testGenerator = null;
            try {
                testGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
                ToneGenerator scheduledGenerator = testGenerator;
                int[] testStep = {0};
                Runnable testPattern = new Runnable() {
                    @Override
                    public void run() {
                        scheduledGenerator.startTone(
                                BEEP_TONES[testStep[0]], BEEP_DURATIONS_MS[testStep[0]]);
                        int delay = BEEP_DURATIONS_MS[testStep[0]]
                                + BEEP_GAPS_MS[testStep[0]];
                        testStep[0] = (testStep[0] + 1) % BEEP_TONES.length;
                        handler.postDelayed(this, delay);
                    }
                };
                Runnable stopTest = () -> {
                    handler.removeCallbacks(testPattern);
                    scheduledGenerator.stopTone();
                    scheduledGenerator.release();
                };
                handler.post(testPattern);
                handler.postDelayed(stopTest, TEST_SOUND_DURATION_MS);
                soundStarted = true;
            } catch (RuntimeException exception) {
                if (testGenerator != null) {
                    testGenerator.release();
                }
                Log.e(TAG, "Could not play test beep pattern", exception);
            }
        }

        boolean vibrationStarted = false;
        if (vibrationEnabled) {
            Vibrator testVibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (testVibrator != null && testVibrator.hasVibrator()) {
                vibrate(testVibrator, TEST_VIBRATION_PATTERN, -1);
                handler.postDelayed(testVibrator::cancel, 700L);
                vibrationStarted = true;
            }
        }

        if (!soundStarted && !vibrationStarted) {
            Toast.makeText(context, soundEnabled || vibrationEnabled
                    ? "Could not start the selected alert outputs."
                    : "Enable sound or vibration first.", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(context, "Alert output test started.", Toast.LENGTH_SHORT).show();
        }
    }

    private void startSound() {
        if (toneGenerator != null) {
            return;
        }
        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
            beepStep = 0;
            handler.removeCallbacks(beepLoop);
            handler.post(beepLoop);
        } catch (RuntimeException exception) {
            stopSound();
            Log.e(TAG, "Could not start alarm beep pattern", exception);
        }
    }

    private void stopSound() {
        handler.removeCallbacks(beepLoop);
        if (toneGenerator != null) {
            toneGenerator.stopTone();
            toneGenerator.release();
            toneGenerator = null;
        }
    }

    private void startVibration(Context context) {
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            vibrator = null;
            return;
        }
        vibrate(vibrator, VIBRATION_PATTERN, 0);
        vibrating = true;
    }

    private void stopVibration() {
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
        vibrating = false;
    }

    private static void vibrate(Vibrator vibrator, long[] pattern, int repeat) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, repeat));
        } else {
            vibrator.vibrate(pattern, repeat);
        }
    }
}
