package me.ri3d.openauto.media;

/** One recovery sequence per visible USB video surface, independent of repeated AV_START events. */
public final class UsbVideoStartup {
    public enum Action { WAIT, REQUEST, RESTART_DECODER, HELP }

    private long deadline = -1;
    private boolean hadSurface;
    private Action last = Action.WAIT;

    public void reset() {
        deadline = -1;
        last = Action.WAIT;
    }

    public boolean retrying() { return last == Action.REQUEST || last == Action.RESTART_DECODER; }

    public Action tick(long now, boolean visible, boolean surfaceReady, boolean hasPicture, boolean hasInput) {
        if (!visible || hasPicture) {
            reset();
            return Action.WAIT;
        }
        if (deadline < 0 || surfaceReady != hadSurface) {
            hadSurface = surfaceReady;
            last = Action.WAIT;
            deadline = now + (surfaceReady ? 3000 : 7000);
        }
        if (now < deadline) return Action.WAIT;
        if (surfaceReady && last == Action.WAIT) {
            deadline = now + 4000;
            return last = Action.REQUEST;
        }
        if (surfaceReady && last == Action.REQUEST && hasInput) {
            deadline = now + 5000;
            return last = Action.RESTART_DECODER;
        }
        return last = Action.HELP;
    }
}
