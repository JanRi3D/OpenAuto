package me.ri3d.openauto.input;

/** Two-finger swipes that start at a screen edge. Dimensions are density independent. */
public final class EdgeGesture {
    public static final int PASS = 0, CAPTURE = 1, CONSUME = 2, LEFT = 3, RIGHT = 4;
    private boolean captured, finished;
    private long down;
    private float startX, startY;
    private int edge;

    public int event(int action, int count, float x, float y, float otherX, float width, long now) {
        if (action == 0) {
            down = now;
            startX = x;
            startY = y;
            edge = x <= 30 ? LEFT : x >= width - 30 ? RIGHT : PASS;
            captured = finished = false;
            return PASS;
        }
        if (!captured) {
            if (edge == PASS) return PASS;
            if (now - down > 260 || Math.abs(x - startX) > 18 || Math.abs(y - startY) > 18) edge = PASS;
            if (action != 5 || count != 2 || edge == PASS) return PASS;
            if (edge == LEFT ? otherX > 64 : otherX < width - 64) { edge = PASS; return PASS; }
            captured = true;
            return CAPTURE;
        }
        if (count != 2 || action != 2 || now - down > 1000 || Math.abs(y - startY) > 56) finished = true;
        if (!finished && (edge == LEFT ? Math.min(x, otherX) - startX : startX - Math.max(x, otherX)) >= 60) {
            finished = true;
            return edge;
        }
        return CONSUME;
    }
}
