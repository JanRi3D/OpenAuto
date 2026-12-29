package me.ri3d.openauto.media;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.*;

public class FramePacerTest {
    /** The phone's clock has nothing to do with ours. */
    private static final long PHONE = 987_654_321_000L, MAX = 40_000;

    /** What a viewer sees: how much the steps between frames differ from the steps the phone drew, in ms. */
    private static final class Playback {
        final FramePacer pacer = new FramePacer(MAX);
        double unevenOnArrival, uneven, longestHold, lastHold;

        Playback run(int fps, int frames, long unit, Delay delay) {
            long period = 1_000_000 / fps, arrived = 0, shown = 0;
            int counted = 0;
            for (int i = 0; i < frames; i++) {
                long made = i * period;
                long arrival = Math.max(arrived, made + delay.us(i)); // frames never overtake each other
                long now = Math.max(arrival, pacer.due((PHONE + made) * unit / 1000, arrival));
                lastHold = (now - arrival) / 1000.0;
                longestHold = Math.max(longestHold, lastHold);
                if (i > frames / 3) { // the first seconds are for learning the link
                    unevenOnArrival += Math.abs(arrival - arrived - period) / 1000.0;
                    uneven += Math.abs(now - shown - period) / 1000.0;
                    counted++;
                }
                arrived = arrival;
                shown = now;
            }
            unevenOnArrival /= counted;
            uneven /= counted;
            return this;
        }
    }

    private interface Delay { long us(int frame); }

    /** Most frames a little late and one in eight held up, like a phone on a busy network. */
    private static Delay busy(int ms) {
        Random random = new Random(7);
        return i -> 3000 + (random.nextInt(8) == 0 ? ms * 1000L : random.nextInt(ms * 250));
    }

    @Test public void burstsOverWifiAreShownAtAnEvenPace() {
        for (int fps : new int[]{30, 60}) for (int ms : new int[]{15, 25, 35}) {
            Playback p = new Playback().run(fps, 900, 1000, busy(ms));
            String result = fps + " fps, " + ms + " ms: " + p.unevenOnArrival + " -> " + p.uneven;
            assertTrue(result, p.unevenOnArrival > 3);
            assertTrue(result, p.uneven < p.unevenOnArrival / 8);
            assertTrue(p.longestHold <= MAX / 1000.0);
        }
    }

    /** A frame due near a screen refresh must not fall before it once and after it the next time. */
    @Test public void aSteadyLinkKeepsTheSameDelayForEveryFrame() {
        Random random = new Random(3);
        FramePacer pacer = new FramePacer(MAX);
        long delay = 0;
        for (int i = 0; i < 2000; i++) {
            long made = i * 16_667L, due = pacer.due(PHONE + made, made + 4000 + random.nextInt(1500));
            if (i == 200) delay = due - made;
            else if (i > 200) assertEquals(delay, due - made);
        }
    }

    @Test public void aSteadyLinkAddsNoNoticeableDelay() {
        Random random = new Random(1);
        Playback p = new Playback().run(60, 600, 1000, i -> 4000 + random.nextInt(1500));
        assertTrue("" + p.longestHold, p.longestHold < 4);
    }

    @Test public void theReserveShrinksAgainWhenTheLinkRecovers() {
        Delay busy = busy(35);
        Playback p = new Playback().run(60, 900, 1000, i -> i < 400 ? busy.us(i) : 3000);
        assertTrue("" + p.lastHold, p.lastHold <= 5);
    }

    @Test public void framesThatStayLateGetANewDelayWithinASecond() {
        Playback p = new Playback().run(60, 400, 1000, i -> i < 340 ? 3000 : 120_000);
        assertTrue("" + p.lastHold, p.lastHold >= 0 && p.lastHold < 5);
        FramePacer pacer = new FramePacer(MAX);
        long due = 0;
        for (int i = 0; i < 400; i++) due = pacer.due(PHONE + i * 16_667L, i * 16_667L + (i < 340 ? 3000 : 120_000)) - i * 16_667L;
        assertTrue("" + due, due >= 120_000 && due < 125_000);
    }

    @Test public void aStillMapDoesNotLeaveAClockErrorBehind() {
        FramePacer pacer = new FramePacer(MAX);
        for (int i = 0; i < 200; i++) pacer.due(PHONE + i * 33_333L, 5000 + i * 33_333L);
        // Ten minutes later the phone's clock is 100 ms behind ours, or ahead of it.
        for (long drift : new long[]{100_000, -200_000}) {
            long later = 600_000_000L * (drift > 0 ? 1 : 2);
            long now = 5000 + later + drift, due = pacer.due(PHONE + later, now);
            assertTrue(due >= now && due < now + 3000);
        }
    }

    @Test public void timestampsThatAreNotMicrosecondsAreIgnored() {
        for (long unit : new long[]{1, 1_000_000}) { // milliseconds and nanoseconds
            Playback p = new Playback().run(60, 300, unit, busy(35));
            assertTrue(p.longestHold <= MAX / 1000.0);
            assertEquals(5_200_000, p.pacer.due((PHONE + 5_100_000) * unit / 1000, 5_200_000));
        }
        FramePacer missing = new FramePacer(MAX);
        for (int i = 0; i < 100; i++) assertEquals(i * 16_667L, missing.due(0, i * 16_667L));
    }
}
