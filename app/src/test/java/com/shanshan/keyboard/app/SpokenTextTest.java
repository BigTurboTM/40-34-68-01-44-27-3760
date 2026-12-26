package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SpokenTextTest {
    private static void becomes(String plain, String heard) {
        assertEquals(plain, SpokenText.plain(heard));
    }

    @Test
    public void onlyTheWordIHasACapital() {
        becomes("I think bob and I saw it in new york", "I think Bob and I saw it in New York");
        becomes("I'm late, I'll call when I've left", "i'm late, I'll call when i\u2019ve left");
        becomes("so do I, it is in india", "So do I, it is in India.");
        becomes("nasa and ai", "NASA and A.I.");
    }

    @Test
    public void onlyApostrophesCommasAndQuestionMarksStay() {
        becomes("hi, can't you come?", "Hi, can\u2019t you come?");
        becomes("no way he said stop now", "No way! He said: \u201cStop (now)\u201d;");
        becomes("a well known place we like", "A well-known place \u2014 we like\u2026");
        becomes("wait what?", "Wait...what?");
        becomes("yes, no", "Yes \u2014, no");
        becomes("he said why? and left", "He said: \u201cWhy?\u201d and left.");
        becomes("really? yes", "Really?! Yes!");
        becomes("should I? or bob, or you?", "Should I? Or Bob, or you?");
        becomes("at 7 pm? or 10:30?", "At 7 p.m.? Or 10:30?");
        becomes("is it example.com?", "Is it example.com?");
        becomes("", "...");
        becomes("", "?");
    }

    @Test
    public void numbersStayWhatTheyAre() {
        becomes("at 10:30, or 7 pm", "At 10:30, or 7 p.m.");
        becomes("$1,250.50 is 3.5%", "$1,250.50 is 3.5%.");
        becomes("call 555-0123", "Call 555-0123.");
        becomes("-5 or .5", "-5 or .5");
        becomes("it was 2019 then 3", "It was 2019. Then 3.");
    }

    @Test
    public void addressesStayWhole() {
        becomes("see example.com, or ask mary-ann.b@example.com", "See Example.com, or ask (Mary-Ann.B@example.com).");
    }
}
