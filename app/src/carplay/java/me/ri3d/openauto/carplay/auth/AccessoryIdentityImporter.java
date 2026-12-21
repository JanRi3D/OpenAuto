package me.ri3d.openauto.carplay.auth;

import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.CERTIFICATE_FILE;
import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.KEY_FILE;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.IdentityException;
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.Reason;

/** Installs a device owner's accessory credentials in the app's private files directory. */
public final class AccessoryIdentityImporter {
    // Both wired and wireless iAP2 limit the certificate envelope to 4 KiB.
    private static final int MAX_CERTIFICATE_LENGTH = 4096;

    private AccessoryIdentityImporter() {}

    /**
     * The caller owns both streams. Only a validated pair becomes visible to the receiver.
     * Serialize imports so a retry can safely clean up staging left by process death.
     */
    public static synchronized void install(File directory, InputStream certificate, InputStream privateKey)
            throws IOException, IdentityException {
        if (directory == null || directory.getParentFile() == null || certificate == null || privateKey == null) {
            throw new IOException("Missing accessory identity input");
        }
        if (directory.exists()) {
            String[] files = directory.list();
            if (files == null || files.length != 0) throw new IOException("Identity directory already in use");
        }

        File stage = new File(directory.getParentFile(), "." + directory.getName() + ".import");
        clearStage(stage);
        if (!stage.mkdir()) throw new IOException("Cannot stage accessory identity");
        try {
            copy(certificate, new File(stage, CERTIFICATE_FILE), MAX_CERTIFICATE_LENGTH);
            copy(privateKey, new File(stage, KEY_FILE), LocalMfiAuthenticator.MAX_FILE_LENGTH);
            try {
                LocalMfiAuthenticator.load(stage);
            } catch (IdentityException failure) {
                // A user could select their key in the certificate picker. Discard parser details.
                throw new IdentityException(failure.reason, "Invalid accessory identity");
            }

            // File.delete on a directory only succeeds if it is still empty. A sibling rename
            // publishes both files together on Android, including on API 16.
            if (directory.exists() && (!directory.isDirectory() || !directory.delete())) {
                throw new IOException("Identity directory already in use");
            }
            if (!stage.renameTo(directory)) throw new IOException("Cannot install accessory identity");
        } finally {
            clearStage(stage);
        }
    }

    private static void copy(InputStream input, File file, int limit) throws IOException, IdentityException {
        // Document providers need not report a length or support seeking.
        byte[] buffer = new byte[limit + 1];
        try {
            int size = 0;
            while (size < buffer.length) {
                int count = input.read(buffer, size, buffer.length - size);
                if (count < 0) break;
                if (count == 0) throw new IOException("No input progress");
                size += count;
            }
            if (size == 0 || size > limit) throw new IdentityException(Reason.LENGTH, "Invalid file size");
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(buffer, 0, size);
            }
        } catch (IOException failure) {
            throw new IOException("Cannot copy accessory identity file");
        } finally {
            Arrays.fill(buffer, (byte) 0);
        }
    }

    private static void clearStage(File stage) throws IOException {
        if (!stage.exists()) return;
        if (!stage.isDirectory()) throw new IOException("Invalid staging directory");
        for (String name : new String[] { KEY_FILE, CERTIFICATE_FILE }) {
            File file = new File(stage, name);
            if (file.exists() && !file.delete()) throw new IOException("Cannot clear staged identity file");
        }
        if (!stage.delete()) throw new IOException("Cannot clear staging directory");
    }
}
