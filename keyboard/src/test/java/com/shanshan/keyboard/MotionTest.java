package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MotionTest {
    private static final Key KEY = Key.get("a");

    @Test
    public void aKeyIsLitAtOnceAndFadesWhenItIsLetGo() {
        Motion motion = new Motion(true, 3);
        assertEquals(0, motion.lit(KEY, false, 1000), 0);
        assertFalse(motion.isMoving(1000));
        assertEquals(1, motion.lit(KEY, true, 1000), 0);
        assertTrue("it grows", motion.isMoving(1000));
        assertFalse("a held key doesn't need new pictures", motion.isMoving(1500));
        assertEquals("it fades from when it's let go", 1, motion.lit(KEY, false, 9000), 0);
        assertTrue(motion.isMoving(9000));
        float later = motion.lit(KEY, false, 9080);
        assertTrue(later > 0 && later < 1);
        assertEquals(0, motion.lit(KEY, false, 9400), 0);
        assertFalse(motion.isMoving(9500));
    }

    @Test
    public void aKeyGrowsUnderTheFingerAndSpringsBack() {
        Motion motion = new Motion(true, 3);
        motion.lit(KEY, true, 1000);
        assertTrue("a quick tap is seen", motion.grown(KEY, 1000) >= .5f);
        assertTrue("a little too far", motion.grown(KEY, 1140) > 1);
        assertEquals(1, motion.grown(KEY, 1500), 0);
        motion.lit(KEY, false, 2000);
        assertTrue("and back", motion.grown(KEY, 2140) < 0);
        assertEquals(0, motion.grown(KEY, 2500), 0);
    }

    @Test
    public void aPulledKeyFollowsTheFingerAndSpringsBack() {
        Motion motion = new Motion(true, 3);
        motion.pull(KEY, .1f, false, 0, false, 1000);
        float near = motion.way(KEY, 1000);
        motion.pull(KEY, .6f, false, 1, true, 1010);
        float far = motion.way(KEY, 1010);
        assertTrue("it follows at once", near > .08f && far > near);
        assertTrue("but less the farther it goes", far < .4f);
        assertEquals(0, motion.enough(KEY, 1010), 0);
        assertTrue(motion.isMoving(1020));
        assertTrue(motion.enough(KEY, 1150) > 1);
        assertFalse("a finger that rests doesn't need new pictures", motion.isMoving(1600));
        motion.endPull(KEY, 2000);
        assertEquals(far, motion.way(KEY, 2000), 0);
        assertTrue(motion.isMoving(2000));
        assertTrue("too far the other way", motion.way(KEY, 2140) < 0 && motion.swipe(KEY, 2140) < 0);
        assertEquals(0, motion.way(KEY, 2500), 0);
        assertFalse(motion.isMoving(2500));
        motion.pull(KEY, -.6f, false, 0, false, 3000);
        assertTrue("this way there is no symbol", motion.way(KEY, 3000) < 0 && motion.way(KEY, 3000) > -far / 2);
    }

    @Test
    public void onlyNewWordsComeIn() {
        Motion motion = new Motion(true, 3);
        assertEquals(0, motion.word(0, "you", 1000), 0);
        assertEquals(1, motion.word(0, "you", 1200), 0);
        assertEquals(0, motion.word(0, "your", 1300), 0);
        assertTrue(motion.isMoving(1300));
        motion.noWord(0);
        assertFalse(motion.isMoving(1300));
        assertEquals(0, motion.word(0, "your", 1400), 0);
    }

    @Test
    public void nothingMovesWithoutAnimations() {
        Motion motion = new Motion(false, 3);
        motion.lit(KEY, true, 1000);
        assertEquals(0, motion.lit(KEY, false, 1000), 0);
        assertEquals(1, motion.word(0, "you", 1000), 0);
        motion.turnPage(1000);
        assertEquals(1, motion.page(1000), 0);
        motion.pull(KEY, .5f, false, 1, true, 1000);
        assertEquals(0, motion.way(KEY, 1000), 0);
        assertEquals("the symbol still shows", 1, motion.swipe(KEY, 1000), 0);
        motion.endPull(KEY, 1000);
        assertEquals(0, motion.swipe(KEY, 1000), 0);
        motion.take("you", true, 10, 20, 1000);
        assertNull(motion.taken(1000));
        assertFalse(motion.isMoving(1000));
    }

    @Test
    public void aChosenWordLeaves() {
        Motion motion = new Motion(true, 3);
        motion.take("you", true, 10, 20, 1000);
        assertNotNull(motion.taken(1100));
        assertEquals("it can be read first", 1, motion.opacityOf(motion.taken(1100), 1100), 0);
        assertNull(motion.taken(1500));
    }
}
