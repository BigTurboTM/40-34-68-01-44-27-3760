package com.shanshan.keyboard.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.speech.Recognizer;
import com.shanshan.keyboard.speech.VoiceDetector;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

import ai.onnxruntime.OrtException;

/** The speech model that comes with the app, and the microphone. */
final class SpeechModel {
    private static final String TAG = "SpeechModel", FOLDER = "speech/";
    /** It takes two or three seconds to load, but too much memory to keep it for long. */
    private static final int KEEP_MS = 60_000;
    /** More are slower, because phones only have a few quick cores. */
    private static final int THREADS = 4;

    private final Context context;
    /** Loads and closes the model. Made at the first use. */
    private Handler closer;
    private final Runnable close = this::close;
    private Recognizer recognizer;

    SpeechModel(Context context) {
        this.context = context;
    }

    /** Starts listening. Call {@link #release} after it. */
    Ear listen(Ear.Listener listener) {
        if (closer == null) {
            HandlerThread thread = new HandlerThread("Speech model");
            thread.start();
            closer = new Handler(thread.getLooper());
        }
        closer.removeCallbacks(close);
        Ear ear = new Ear(this::load, () -> new VoiceDetector(map("silero_vad.onnx")), listener);
        ear.start(MicrophoneSound::new);
        return ear;
    }

    /** The model isn't needed for now. */
    void release() {
        if (closer != null) {
            closer.removeCallbacks(close);
            closer.postDelayed(close, KEEP_MS);
        }
    }

    void stop() {
        if (closer != null) {
            closer.removeCallbacks(close);
            closer.post(close);
            closer.getLooper().quitSafely();
            closer = null;
        }
    }

    private synchronized Recognizer load() throws IOException, OrtException {
        if (recognizer == null) {
            ByteBuffer parts;
            try (InputStream in = context.getAssets().open(FOLDER + "tokens.txt")) {
                parts = ByteBuffer.wrap(in.readAllBytes());
            }
            recognizer = new Recognizer(map("encoder.int8.onnx"), map("decoder.int8.onnx"), map("joiner.int8.onnx"), parts, THREADS);
        }
        return recognizer;
    }

    private synchronized void close() {
        if (recognizer != null) {
            try {
                recognizer.close();
            } catch (OrtException e) {
                Log.w(TAG, "The model can't be closed", e);
            }
            recognizer = null;
        }
    }

    /** The file as it is in the app, without a copy of it in memory. */
    private ByteBuffer map(String name) throws IOException {
        try (AssetFileDescriptor file = context.getAssets().openFd(FOLDER + name); FileInputStream in = file.createInputStream()) {
            return in.getChannel().map(FileChannel.MapMode.READ_ONLY, file.getStartOffset(), file.getDeclaredLength());
        }
    }

    private static final class MicrophoneSound implements Ear.Sound {
        /** So much can wait here while the phone is busy. */
        private static final int BUFFER_SECONDS = 2;

        private final AudioRecord record;

        // Dictation asks for it before
        @SuppressLint("MissingPermission")
        MicrophoneSound() throws IOException {
            record = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(Recognizer.RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                    .setBufferSizeInBytes(BUFFER_SECONDS * Recognizer.RATE * Float.BYTES)
                    .build();
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                record.release();
                throw new IOException("Another app has the microphone");
            }
        }

        @Override
        public boolean read(float[] into) throws IOException {
            for (int at = 0; at < into.length; ) {
                int count = record.read(into, at, into.length - at, AudioRecord.READ_BLOCKING);
                if (count <= 0) {
                    throw new IOException("The microphone stopped: " + count);
                }
                at += count;
            }
            return true;
        }

        @Override
        public void close() {
            record.release();
        }
    }
}
