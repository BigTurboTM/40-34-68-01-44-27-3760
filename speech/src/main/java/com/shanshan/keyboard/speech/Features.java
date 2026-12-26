package com.shanshan.keyboard.speech;

/**
 * Turns sound into what the speech model sees: how strong 128 pitches are, 100 times a second. It has to match what the model was
 * trained with, which is NVIDIA's NeMo.
 */
final class Features {
    static final int PITCHES = 128, HOP = 160;
    private static final int WINDOW = 400, SIZE = 512, BINS = SIZE / 2 + 1;

    private final float[] window = new float[SIZE];
    private final double[] cos = new double[SIZE / 2], sin = new double[SIZE / 2];
    /** For each pitch, how much of each bin belongs to it, from its first bin on. */
    private final float[][] shares = new float[PITCHES][];
    private final int[] firstBin = new int[PITCHES];

    Features() {
        for (int i = 0; i < WINDOW; i++) {
            window[(SIZE - WINDOW) / 2 + i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (WINDOW - 1)));
        }
        for (int i = 0; i < SIZE / 2; i++) {
            cos[i] = Math.cos(2 * Math.PI * i / SIZE);
            sin[i] = -Math.sin(2 * Math.PI * i / SIZE);
        }
        double top = toMel(Recognizer.RATE / 2.);
        double[] edges = new double[PITCHES + 2];
        for (int i = 0; i < edges.length; i++) {
            edges[i] = toHertz(top * i / (PITCHES + 1));
        }
        for (int pitch = 0; pitch < PITCHES; pitch++) {
            double low = edges[pitch], middle = edges[pitch + 1], high = edges[pitch + 2];
            float[] all = new float[BINS];
            int first = BINS, last = -1;
            for (int bin = 0; bin < BINS; bin++) {
                double hertz = (double) bin * Recognizer.RATE / SIZE;
                double share = Math.min((hertz - low) / (middle - low), (high - hertz) / (high - middle));
                if (share > 0) {
                    all[bin] = (float) (share * 2 / (high - low));
                    first = Math.min(first, bin);
                    last = bin;
                }
            }
            firstBin[pitch] = last < 0 ? 0 : first;
            shares[pitch] = last < 0 ? new float[0] : java.util.Arrays.copyOfRange(all, first, last + 1);
        }
    }

    /** Slaney's scale: even up to 1000 Hz, and logarithmic from there. */
    private static double toMel(double hertz) {
        return hertz < 1000 ? hertz * 3 / 200 : 15 + Math.log(hertz / 1000) * 27 / Math.log(6.4);
    }

    private static double toHertz(double mel) {
        return mel < 15 ? mel * 200 / 3 : 1000 * Math.exp((mel - 15) * Math.log(6.4) / 27);
    }

    static int frames(int samples) {
        return samples / HOP;
    }

    /** @return all frames of the first pitch, then those of the next one, and so on */
    float[] of(float[] sound, int length) {
        int frames = frames(length);
        float[] result = new float[PITCHES * frames];
        double[] real = new double[SIZE], imaginary = new double[SIZE];
        for (int frame = 0; frame < frames; frame++) {
            int start = frame * HOP - SIZE / 2;
            for (int i = 0; i < SIZE; i++) {
                int at = start + i;
                // High pitches are weaker in speech, which this makes up for
                double sample = at < 0 || at >= length ? 0 : at == 0 ? sound[0] : sound[at] - 0.97 * sound[at - 1];
                real[i] = sample * window[i];
                imaginary[i] = 0;
            }
            transform(real, imaginary);
            for (int pitch = 0; pitch < PITCHES; pitch++) {
                double sum = 0;
                float[] share = shares[pitch];
                for (int i = 0; i < share.length; i++) {
                    int bin = firstBin[pitch] + i;
                    sum += share[i] * (real[bin] * real[bin] + imaginary[bin] * imaginary[bin]);
                }
                result[pitch * frames + frame] = (float) Math.log(sum + 0x1p-24);
            }
        }
        for (int pitch = 0; pitch < PITCHES; pitch++) {
            normalize(result, pitch * frames, frames);
        }
        return result;
    }

    private static void normalize(float[] values, int from, int count) {
        double sum = 0, squares = 0;
        for (int i = from; i < from + count; i++) {
            sum += values[i];
        }
        double mean = sum / count;
        for (int i = from; i < from + count; i++) {
            squares += (values[i] - mean) * (values[i] - mean);
        }
        double spread = Math.sqrt(squares / Math.max(1, count - 1)) + 1e-5;
        for (int i = from; i < from + count; i++) {
            values[i] = (float) ((values[i] - mean) / spread);
        }
    }

    /** A Fourier transform in place. */
    private void transform(double[] real, double[] imaginary) {
        for (int i = 1, j = 0; i < SIZE; i++) {
            int bit = SIZE >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                double swapped = real[i];
                real[i] = real[j];
                real[j] = swapped;
            }
        }
        for (int length = 2; length <= SIZE; length <<= 1) {
            int half = length / 2, step = SIZE / length;
            for (int start = 0; start < SIZE; start += length) {
                for (int i = 0; i < half; i++) {
                    int a = start + i, b = a + half;
                    double c = cos[i * step], s = sin[i * step];
                    double re = real[b] * c - imaginary[b] * s, im = real[b] * s + imaginary[b] * c;
                    real[b] = real[a] - re;
                    imaginary[b] = imaginary[a] - im;
                    real[a] += re;
                    imaginary[a] += im;
                }
            }
        }
    }
}
