package com.shanshan.keyboard.words;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** The words that the app comes with, and nothing learned yet. */
final class TestWords {
    private static WordModel model;

    final WordFixer fixer;
    final LearnedWords learned;
    final WordPredictor predictor;

    TestWords() throws IOException {
        if (model == null) {
            try (InputStream in = new FileInputStream("src/main/assets/word-model-en.bin")) {
                model = new WordModel(in);
            }
        }
        try (InputStream in = new FileInputStream("src/main/assets/words-en.txt")) {
            fixer = new WordFixer(in);
        }
        learned = new LearnedWords(fixer::isInDictionary);
        predictor = new WordPredictor(model, learned);
        fixer.setContext(learned, predictor);
    }

    /** Types a sentence as often as it is given. */
    void learn(String... sentences) {
        for (String sentence : sentences) {
            learn(learned, sentence);
        }
    }

    static void learn(LearnedWords learned, String sentence) {
        String[] words = sentence.split(" ");
        for (int i = 0; i < words.length; i++) {
            learned.learn(java.util.Arrays.asList(words).subList(0, i), words[i]);
        }
    }
}
