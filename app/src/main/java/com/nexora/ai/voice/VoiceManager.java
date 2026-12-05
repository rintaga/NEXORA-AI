package com.nexora.ai.voice;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;

import java.util.ArrayList;
import java.util.Locale;

public class VoiceManager {
    public interface SttListener {
        void onSpeechResult(String text);
        void onSpeechError(String error);
        void onListeningState(boolean listening);
    }

    private final Context context;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private Locale currentLocale = new Locale("id", "ID");

    public VoiceManager(Context context) {
        this.context = context.getApplicationContext();
        this.tts = new TextToSpeech(this.context, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                tts.setLanguage(currentLocale);
            }
        });
    }

    public void setLanguageTag(String langTag) {
        if (langTag == null || langTag.isEmpty()) return;
        currentLocale = Locale.forLanguageTag(langTag);
        if (ttsReady && tts != null) {
            tts.setLanguage(currentLocale);
        }
    }

    public void startListening(SttListener listener) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onSpeechError("Layanan pengenalan suara tidak tersedia di perangkat ini.");
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
        }
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { listener.onListeningState(true); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { listener.onListeningState(false); }
            @Override public void onError(int error) {
                listener.onListeningState(false);
                listener.onSpeechError("Kode error suara: " + error);
            }
            @Override public void onResults(Bundle results) {
                listener.onListeningState(false);
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    listener.onSpeechResult(matches.get(0));
                }
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLocale.toLanguageTag());
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        recognizer.startListening(intent);
    }

    public void speak(String text) {
        if (ttsReady && tts != null && text != null && !text.isEmpty()) {
            String clean = text.replaceAll("```[\\s\\S]*?```", " blok kode ");
            if (clean.length() > 800) clean = clean.substring(0, 800);
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "nexora_tts");
        }
    }

    public void shutdown() {
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
