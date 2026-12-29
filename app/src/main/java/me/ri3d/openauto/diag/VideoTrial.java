package me.ri3d.openauto.diag;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import me.ri3d.openauto.aa.H264;

/** The trial uses bundled, AUD-delimited AVC clips with one keyframe each. */
public final class VideoTrial {
    private VideoTrial() {}

    public static final int[] HEIGHTS = {480, 720, 1080};

    public static int recommend(int w, int h, int[] rates) {
        for (int i = HEIGHTS.length - 1; i >= 0; i--) {
            int height = HEIGHTS[i];
            if (rates[i] >= 30 && (height == 480 || h >= height || w >= height * 16 / 9)) return height;
        }
        return 0;
    }

    /**
     * The frame rate to use at a size that ran at {@code rate}. Starting up takes part of the time, so a
     * decoder that just keeps up with 60 measures a little less.
     */
    public static int fps(int rate) {
        return rate >= 55 ? 60 : 30;
    }

    public static List<byte[]> units(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) out.write(chunk, 0, n);
        byte[] data = out.toByteArray();
        List<byte[]> frames = new ArrayList<>();
        int start = -1;
        for (int p = H264.nalStart(data, 0, data.length); p >= 0; p = H264.nalStart(data, p + 1, data.length)) {
            if ((data[p] & 31) != 9) continue;
            int boundary = p >= 4 && data[p - 4] == 0 ? p - 4 : p - 3;
            if (start >= 0) frames.add(Arrays.copyOfRange(data, start, boundary));
            start = boundary;
        }
        if (start >= 0) frames.add(Arrays.copyOfRange(data, start, data.length));
        return frames;
    }
}
