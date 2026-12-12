package me.ri3d.openauto.wireless;

/** Main-thread state for a chain of reconnects. A fresh user action cancels the entire chain. */
public final class PlaybackRecovery {
    private int attempts;
    private String previousPhone;
    private long lostAt;

    public void reset() {
        attempts = 0;
        previousPhone = null;
    }

    public long retry(boolean wasConnected) {
        if ((!wasConnected && attempts == 0) || attempts >= 3) return -1;
        return ++attempts * 2000L;
    }

    public void remember(String phone, long now, long lastMusic) {
        previousPhone = !phone.isEmpty() && lastMusic > 0 && now - lastMusic >= 0
                && now - lastMusic <= 1200 ? phone : null;
        lostAt = now;
    }

    public boolean take(String phone, long now) {
        boolean resume = phone.equals(previousPhone) && now >= lostAt && now - lostAt <= 60000;
        previousPhone = null;
        return resume;
    }
}
