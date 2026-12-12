package me.ri3d.openauto.input;

import org.junit.Test;
import static org.junit.Assert.*;
import static me.ri3d.openauto.input.EdgeGesture.*;

public class EdgeGestureTest {
    private final EdgeGesture edge = new EdgeGesture();

    @Test public void capturesOnceAndSuppressesTrailingFinger() {
        assertEquals(PASS, edge.event(0, 1, 6, 40, 0, 800, 0));
        assertEquals(CAPTURE, edge.event(5, 2, 8, 41, 28, 800, 110));
        assertEquals(CONSUME, edge.event(2, 2, 24, 43, 42, 800, 210));
        assertEquals(LEFT, edge.event(2, 2, 91, 48, 101, 800, 310));
        assertEquals(CONSUME, edge.event(6, 2, 103, 50, 124, 800, 350));
        assertEquals(CONSUME, edge.event(1, 1, 107, 50, 0, 800, 420));
        assertEquals(PASS, edge.event(0, 1, 400, 40, 0, 800, 500));
    }
    @Test public void simultaneousRightEdgeAndVerticalMotion() {
        edge.event(0, 1, 798, 60, 0, 800, 0);
        edge.event(5, 2, 798, 60, 779, 800, 54);
        assertEquals(RIGHT, edge.event(2, 2, 692, 61, 674, 800, 187));
        edge.event(0, 1, 798, 60, 0, 800, 300);
        edge.event(5, 2, 798, 60, 779, 800, 320);
        assertEquals(CONSUME, edge.event(2, 2, 687, 200, 677, 800, 410));
    }
    @Test public void centralPinchesLateFingersAndSingleSwipesPassThrough() {
        edge.event(0, 1, 400, 60, 0, 800, 0);
        assertEquals(PASS, edge.event(5, 2, 400, 60, 420, 800, 120));
        edge.event(0, 1, 14, 60, 0, 800, 300);
        assertEquals(PASS, edge.event(2, 1, 120, 60, 0, 800, 450));
        assertEquals(PASS, edge.event(5, 2, 15, 60, 45, 800, 780));
    }
}
