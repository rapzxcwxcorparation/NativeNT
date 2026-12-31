package com.forhernt.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * Voice typing for the Windows keyboard: Android's speech recognizer listens, and what it hears goes
 * to Windows as text, so the Windows layout, language and app do not matter. It keeps listening after
 * each phrase until the voice key is tapped again, the keyboard closes or another app takes the screen.
 */
final class VoiceInput {
    interface Listener {
        /** on: voice is on; status: what to show (listening hint or partial words). */
        void onVoice(boolean on, String status);
    }

    private static final long RESTART_MS = 250;
    private static final long QUICK_MS = 1500;
    private static final long BUSY_MS = 800;

    private final PanelActivity host;
    private final PanelView panel;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable restart = this::restartListening;

    private SpeechRecognizer recognizer;
    private boolean active, pending;
    private long startedAt;
    private int quickErrors = 0;
    private String status = "";

    VoiceInput(PanelActivity host, PanelView panel, Listener listener) {
        this.host = host;
        this.panel = panel;
        this.listener = listener;
    }

    boolean active() {
        return active;
    }

    /** A permission dialog is up, and the next grant should start listening. */
    boolean pendingPermission() {
        return pending;
    }

    void toggle() {
        if (active) stop();
        else start();
    }

    void start() {
        if (active || panel == null || host.isDestroyed()) return;
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pending = true;
            host.askForMicrophone();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(host)) {
            Toast.makeText(host, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        active = true;
        quickErrors = 0;
        status = host.getString(R.string.voice_listening);
        listener.onVoice(true, status);
        recognize();
    }

    /** The answer to the microphone permission dialog. */
    void permission(boolean granted) {
        if (!pending) return;
        pending = false;
        if (granted) start();
        else Toast.makeText(host, R.string.voice_permission, Toast.LENGTH_LONG).show();
    }

    private void recognize() {
        main.removeCallbacks(restart);
        if (!active) return;
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        startedAt = SystemClock.uptimeMillis();
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(host);
                if (recognizer == null) {
                    fail(R.string.voice_unavailable);
                    return;
                }
                recognizer.setRecognitionListener(recognition);
            }
            recognizer.startListening(intent);
        } catch (RuntimeException e) {
            fail(R.string.voice_failed);
        }
    }

    private void restartListening() {
        if (active) recognize();
    }

    private void scheduleRestart(long delay) {
        main.removeCallbacks(restart);
        if (active) main.postDelayed(restart, delay);
    }

    private final RecognitionListener recognition = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {
            if (!active) return;
            status = host.getString(R.string.voice_listening);
            listener.onVoice(true, status);
        }

        @Override public void onBeginningOfSpeech() { }

        @Override public void onRmsChanged(float rms) { }

        @Override public void onBufferReceived(byte[] buffer) { }

        @Override public void onEndOfSpeech() {
            if (!active) return;
            status = host.getString(R.string.voice_listening);
            listener.onVoice(true, status);
        }

        @Override public void onError(int error) {
            if (!active) return;
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                if (SystemClock.uptimeMillis() - startedAt < QUICK_MS) {
                    if (++quickErrors >= 3) {
                        fail(R.string.voice_failed);
                        return;
                    }
                    scheduleRestart(BUSY_MS);
                } else {
                    quickErrors = 0;
                    scheduleRestart(RESTART_MS);
                }
                return;
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                scheduleRestart(BUSY_MS);
                return;
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                fail(R.string.voice_permission);
                return;
            }
            if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                    || error == SpeechRecognizer.ERROR_SERVER) {
                fail(R.string.voice_network);
                return;
            }
            fail(R.string.voice_failed);
        }

        @Override public void onResults(Bundle results) {
            if (!active) return;
            quickErrors = 0;
            String text = best(results);
            if (!text.isEmpty()) {
                // A space between phrases, as a person would leave; Windows gets the words as typed text.
                panel.softText(text.endsWith(" ") ? text : text + " ");
            }
            status = host.getString(R.string.voice_listening);
            listener.onVoice(true, status);
            scheduleRestart(RESTART_MS);
        }

        @Override public void onPartialResults(Bundle partialResults) {
            if (!active) return;
            String text = best(partialResults);
            if (!text.isEmpty()) {
                status = text;
                listener.onVoice(true, status);
            }
        }

        @Override public void onEvent(int eventType, Bundle params) { }
    };

    private static String best(Bundle data) {
        if (data == null) return "";
        ArrayList<String> list = data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (list == null || list.isEmpty()) return "";
        String first = list.get(0);
        return first == null ? "" : first.trim();
    }

    /** Another app or a dialog has the screen; stop listening unless the microphone dialog is up. */
    void focusLost() {
        if (pending) return;
        stop();
    }

    /** Stops listening and lets go of the recognizer. */
    void stop() {
        pending = false;
        main.removeCallbacks(restart);
        release();
        status = "";
        listener.onVoice(false, "");
    }

    private void fail(int message) {
        main.removeCallbacks(restart);
        release();
        status = "";
        listener.onVoice(false, "");
        Toast.makeText(host, message, Toast.LENGTH_LONG).show();
    }

    private void release() {
        active = false;
        if (recognizer != null) {
            try {
                recognizer.cancel();
            } catch (RuntimeException ignored) {
            }
            try {
                recognizer.destroy();
            } catch (RuntimeException ignored) {
            }
            recognizer = null;
        }
    }
}
