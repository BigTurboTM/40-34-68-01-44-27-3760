package com.shanshan.keyboard.speech;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/** Tells a voice from other sounds, with the small Silero model. */
public final class VoiceDetector implements AutoCloseable {
    /** How many samples it takes at a time, 32 ms. */
    static final int STEP = 512;
    /** It also wants to see the end of the sound before. */
    private static final int LEAD = 64;
    private static final int STATE = 2 * 128;

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
    private final OrtSession session;
    private final FloatBuffer input = floats(LEAD + STEP), state = floats(STATE);

    public VoiceDetector(ByteBuffer model) throws OrtException {
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(1);
            session = environment.createSession(model, options);
        }
    }

    private static FloatBuffer floats(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /** How likely there is a voice in this sound, from 0 to 1. It has to follow the one before. */
    float chance(float[] sound) throws OrtException {
        for (int i = 0; i < LEAD; i++) {
            input.put(i, input.get(STEP + i));
        }
        input.duplicate().position(LEAD).put(sound, 0, STEP);
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(environment, input, new long[] {1, LEAD + STEP});
             OnnxTensor stateTensor = OnnxTensor.createTensor(environment, state, new long[] {2, 1, STATE / 2});
             OnnxTensor rate = OnnxTensor.createTensor(environment, (long) Recognizer.RATE);
             OrtSession.Result result = session.run(Map.of("input", inputTensor, "state", stateTensor, "sr", rate))) {
            state.duplicate().put(((OnnxTensor) result.get(1)).getFloatBuffer());
            return ((OnnxTensor) result.get(0)).getFloatBuffer().get(0);
        }
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
