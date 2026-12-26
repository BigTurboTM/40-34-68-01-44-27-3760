package com.shanshan.keyboard.speech;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Callable;

/**
 * Listens to someone and writes down what they say while they are talking.
 * <p>
 * One thread takes in the sound, so that nothing is missed while another one is busy understanding it. That can only write whole
 * utterances, so it writes the current one again and again, until a pause ends it.
 */
public final class Ear {
    /** Where the sound comes from, such as a microphone. */
    public interface Sound extends AutoCloseable {
        /**
         * Waits until there is enough sound.
         *
         * @return false if there won't be any more
         */
        boolean read(float[] into) throws Exception;
    }

    /** Hears about the words. It is called from other threads, but never by two at once. */
    public interface Listener {
        /** @param loudness from 0 to 1 */
        void loud(float loudness);

        /**
         * The words of the current utterance, in place of those before. They can be none.
         *
         * @param certain whether they won't change anymore and the next words are another utterance
         */
        void heard(List<HeardWord> words, boolean certain);

        /** Nothing more will come. */
        void done();

        /** Nothing more will come, because of this. */
        void failed(Exception why);
    }

    /** How much new sound is worth writing the utterance again. */
    private static final long AGAIN_MS = 400;
    /** Loudness in decibels, from a quiet room to a loud voice. */
    private static final double QUIET = -50, LOUD = -15;

    private final Callable<Recognizer> recognizer;
    private final Callable<VoiceDetector> detector;
    private final Listener listener;

    private final Object lock = new Object();
    private final Queue<float[]> finished = new ArrayDeque<>();
    private final Utterances utterances = new Utterances();
    private long version;
    private boolean isStopped, isCancelled, isOver;
    private Exception failure;

    /**
     * @param recognizer gets the recognizer when it is needed, which can take a while. Whoever made it closes it.
     * @param detector   makes a new detector, which is closed in the end
     */
    public Ear(Callable<Recognizer> recognizer, Callable<VoiceDetector> detector, Listener listener) {
        this.recognizer = recognizer;
        this.detector = detector;
        this.listener = listener;
    }

    public void start(Callable<Sound> sound) {
        start("Listening", () -> listen(sound));
        start("Understanding", this::understand);
    }

    private static void start(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    /** Takes in no more sound. The last words still come. */
    public void stop() {
        synchronized (lock) {
            isStopped = true;
        }
    }

    /** Takes in no more sound and isn't interested in the last words. The listener may still be called once more. */
    public void cancel() {
        synchronized (lock) {
            isStopped = isCancelled = true;
            lock.notifyAll();
        }
    }

    private void listen(Callable<Sound> source) {
        try (VoiceDetector detector = this.detector.call(); Sound sound = source.call()) {
            float[] step = new float[VoiceDetector.STEP];
            while (true) {
                synchronized (lock) {
                    if (isStopped) {
                        break;
                    }
                }
                if (!sound.read(step)) {
                    break;
                }
                float voice = detector.chance(step);
                float loudness = loudness(step);
                synchronized (lock) {
                    float[] utterance = utterances.add(step, voice);
                    if (utterance != null) {
                        finished.add(utterance);
                    }
                    version++;
                    lock.notifyAll();
                }
                synchronized (listener) {
                    listener.loud(loudness);
                }
            }
        } catch (Exception e) {
            failure = e;
        }
        synchronized (lock) {
            float[] last = utterances.end();
            if (last != null) {
                finished.add(last);
            }
            isOver = true;
            lock.notifyAll();
        }
    }

    private static float loudness(float[] sound) {
        double sum = 1e-10;
        for (float sample : sound) {
            sum += sample * sample;
        }
        double decibels = 10 * Math.log10(sum / sound.length);
        return (float) Math.max(0, Math.min(1, (decibels - QUIET) / (LOUD - QUIET)));
    }

    private void understand() {
        Exception why = null;
        try {
            Recognizer recognizer = this.recognizer.call();
            long seen = 0, wait = AGAIN_MS;
            while (true) {
                float[] sound;
                boolean certain;
                synchronized (lock) {
                    // Whatever is said while it was writing is worth looking at soon, but not so often that it never rests
                    long until = System.nanoTime() / 1_000_000 + wait;
                    long left = wait;
                    while (finished.isEmpty() && !isOver && !isCancelled && left > 0) {
                        lock.wait(left);
                        left = until - System.nanoTime() / 1_000_000;
                    }
                    sound = finished.poll();
                    certain = sound != null;
                    if (!certain && isOver || isCancelled) {
                        break;
                    }
                    if (!certain && version != seen) {
                        sound = utterances.soFar();
                        seen = version;
                    }
                }
                if (sound == null) {
                    continue;
                }
                long start = System.nanoTime();
                List<HeardWord> words = recognizer.recognize(sound, sound.length);
                wait = Math.max(AGAIN_MS, (System.nanoTime() - start) / 1_000_000);
                synchronized (listener) {
                    listener.heard(words, certain);
                }
            }
            why = failure;
        } catch (Exception e) {
            why = e;
            stop();
        }
        synchronized (listener) {
            if (why == null) {
                listener.done();
            } else {
                listener.failed(why);
            }
        }
    }
}
