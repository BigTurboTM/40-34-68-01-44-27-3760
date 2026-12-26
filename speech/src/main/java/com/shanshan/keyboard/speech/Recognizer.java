package com.shanshan.keyboard.speech;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Writes down English speech with NVIDIA's Parakeet TDT 0.6B v2.
 * <p>
 * It takes about 700 MB of memory, so close it when it isn't needed. Threads wait for each other.
 */
public final class Recognizer implements AutoCloseable {
    /** The samples per second it needs. */
    public static final int RATE = 16000;
    /** Shorter sounds have no words. */
    private static final int SHORTEST = RATE / 10;
    private static final int DEPTH = 1024, STATE = 640, LAYERS = 2;
    /** A frame can't have more parts of words than this. */
    private static final int MAX_PER_FRAME = 10;
    /** What parts of words start with if a space comes before them. */
    private static final char SPACE = '\u2581';

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
    private final Features features = new Features();
    private final OrtSession encoder, decoder, joiner;
    private final String[] parts;
    /** Stands for no part. The model's output has the parts first, then this, then how many frames to go on by. */
    private final int blank;

    /** @param parts the parts that words are made of, as text with a number after each */
    public Recognizer(ByteBuffer encoder, ByteBuffer decoder, ByteBuffer joiner, ByteBuffer parts, int threads) throws OrtException {
        String[] lines = StandardCharsets.UTF_8.decode(parts).toString().trim().split("\n");
        this.parts = new String[lines.length];
        for (String line : lines) {
            int space = line.lastIndexOf(' ');
            this.parts[Integer.parseInt(line.substring(space + 1).trim())] = line.substring(0, space);
        }
        blank = lines.length - 1;
        this.encoder = open(encoder, threads);
        this.decoder = open(decoder, 1);
        this.joiner = open(joiner, 1);
    }

    private OrtSession open(ByteBuffer model, int threads) throws OrtException {
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(threads);
            // Both only trade memory for speed, and were no faster here
            options.setCPUArenaAllocator(false);
            options.addConfigEntry("session.disable_prepacking", "1");
            // Threads that wait sleep instead of spinning. It takes a third less of the processor and is as fast.
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            return environment.createSession(model, options);
        }
    }

    /** @param sound between -1 and 1 */
    public synchronized List<HeardWord> recognize(float[] sound, int length) throws OrtException {
        if (length < SHORTEST) {
            return List.of();
        }
        int frames = Features.frames(length);
        FloatBuffer seen = floats(Features.PITCHES * frames);
        seen.duplicate().put(features.of(sound, length));
        try (OnnxTensor input = OnnxTensor.createTensor(environment, seen, new long[] {1, Features.PITCHES, frames});
             OnnxTensor size = OnnxTensor.createTensor(environment, new long[] {frames});
             OrtSession.Result encoded = encoder.run(Map.of("audio_signal", input, "length", size))) {
            OnnxTensor all = (OnnxTensor) encoded.get(0);
            return write(all.getFloatBuffer(), (int) all.getInfo().getShape()[2]);
        }
    }

    /** @param encoded all frames of the first value, then those of the next one, and so on */
    private List<HeardWord> write(FloatBuffer encoded, int frames) throws OrtException {
        Words words = new Words();
        FloatBuffer frame = floats(DEPTH), said = floats(STATE), first = floats(LAYERS * STATE), second = floats(LAYERS * STATE);
        try (OnnxTensor frameTensor = OnnxTensor.createTensor(environment, frame, new long[] {1, DEPTH, 1});
             OnnxTensor saidTensor = OnnxTensor.createTensor(environment, said, new long[] {1, STATE, 1})) {
            say(blank, said, first, second);
            int here = 0;
            for (int at = 0; at < frames; ) {
                for (int i = 0; i < DEPTH; i++) {
                    frame.put(i, encoded.get(i * frames + at));
                }
                float[] scores = new float[blank + 6];
                try (OrtSession.Result joined = joiner.run(Map.of("encoder_outputs", frameTensor, "decoder_outputs", saidTensor))) {
                    ((OnnxTensor) joined.get(0)).getFloatBuffer().get(scores);
                }
                int part = best(scores, 0, blank + 1), skip = best(scores, blank + 1, scores.length) - blank - 1;
                if (part != blank) {
                    words.add(parts[part], certainty(scores, part));
                    say(part, said, first, second);
                    here++;
                }
                if (skip == 0 && (part == blank || here >= MAX_PER_FRAME)) {
                    skip = 1;
                }
                if (skip > 0) {
                    here = 0;
                    at += skip;
                }
            }
        }
        return words.all();
    }

    /** Tells the model what was written last. */
    private void say(int part, FloatBuffer said, FloatBuffer first, FloatBuffer second) throws OrtException {
        long[] state = {LAYERS, 1, STATE};
        try (OnnxTensor target = OnnxTensor.createTensor(environment, IntBuffer.wrap(new int[] {part}), new long[] {1, 1});
             OnnxTensor length = OnnxTensor.createTensor(environment, IntBuffer.wrap(new int[] {1}), new long[] {1});
             OnnxTensor oldFirst = OnnxTensor.createTensor(environment, first, state);
             OnnxTensor oldSecond = OnnxTensor.createTensor(environment, second, state);
             OrtSession.Result result = decoder.run(Map.of("targets", target, "target_length", length, "states.1", oldFirst,
                     "onnx::Slice_3", oldSecond))) {
            said.duplicate().put(((OnnxTensor) result.get(0)).getFloatBuffer());
            first.duplicate().put(((OnnxTensor) result.get(2)).getFloatBuffer());
            second.duplicate().put(((OnnxTensor) result.get(3)).getFloatBuffer());
        }
    }

    private static int best(float[] scores, int from, int to) {
        int best = from;
        for (int i = from + 1; i < to; i++) {
            if (scores[i] > scores[best]) {
                best = i;
            }
        }
        return best;
    }

    /** The share of this part among all parts. */
    private float certainty(float[] scores, int part) {
        double sum = 0;
        for (int i = 0; i <= blank; i++) {
            sum += Math.exp(scores[i] - scores[part]);
        }
        return (float) (1 / sum);
    }

    private static FloatBuffer floats(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /** Puts words together from their parts. A word is as certain as its least certain part. */
    private static final class Words {
        private final List<HeardWord> done = new ArrayList<>();
        private final StringBuilder word = new StringBuilder();
        private float certainty = 1;

        void add(String part, float partCertainty) {
            if (part.charAt(0) == SPACE) {
                finish();
                part = part.substring(1);
            }
            word.append(part);
            certainty = Math.min(certainty, partCertainty);
        }

        private void finish() {
            if (word.length() > 0) {
                done.add(new HeardWord(word.toString(), certainty));
                word.setLength(0);
            }
            certainty = 1;
        }

        List<HeardWord> all() {
            finish();
            return done;
        }
    }

    @Override
    public synchronized void close() throws OrtException {
        encoder.close();
        decoder.close();
        joiner.close();
    }
}
