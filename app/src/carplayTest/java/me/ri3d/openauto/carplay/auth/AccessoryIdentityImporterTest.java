package me.ri3d.openauto.carplay.auth;

import static me.ri3d.openauto.carplay.auth.AccessoryIdentityImporter.install;
import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.certificate;
import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.pkcs7;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;

import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.IdentityException;
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator.Reason;

/** Uses only synthetic host-generated keys and certificates. */
public class AccessoryIdentityImporterTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private File directory;
    private byte[] cert;
    private byte[] key;

    @Before public void setUp() throws Exception {
        directory = new File(tmp.getRoot(), "carplay-identity");
        KeyPair pair = generatePair();
        cert = certificate(pair.getPublic().getEncoded());
        key = pair.getPrivate().getEncoded();
    }

    @Test public void acceptsShortReadsAndPublishesOnlyTheCompleteEnvelopeAndKey() throws Exception {
        byte[] envelope = pkcs7(cert);
        install(directory, shortReads(envelope), shortReads(key));
        assertArrayEquals(envelope, LocalMfiAuthenticator.load(directory).readCertificate(4096));
        assertArrayEquals(key, Files.readAllBytes(new File(directory, LocalMfiAuthenticator.KEY_FILE).toPath()));
        assertArrayEquals(new String[]{directory.getName()}, tmp.getRoot().list());
    }

    @Test public void refusesToReplaceExistingIdentityEvenWithAnotherValidPair() throws Exception {
        assertTrue(directory.mkdir());
        install(directory, stream(cert), stream(key));
        KeyPair other = generatePair();
        byte[] replacement = certificate(other.getPublic().getEncoded());
        assertThrows(IOException.class, () -> install(directory, stream(replacement), stream(other.getPrivate().getEncoded())));
        assertArrayEquals(cert, LocalMfiAuthenticator.load(directory).readCertificate(4096));
    }

    @Test public void leavesPartialOrUnrelatedFilesAlone() throws Exception {
        assertTrue(directory.mkdir());
        File existing = new File(directory, LocalMfiAuthenticator.KEY_FILE);
        Files.write(existing.toPath(), new byte[]{42});
        assertThrows(IOException.class, () -> install(directory, stream(cert), stream(key)));
        assertArrayEquals(new byte[]{42}, Files.readAllBytes(existing.toPath()));
        assertArrayEquals(new String[]{existing.getName()}, directory.list());
    }

    @Test public void refusesMalformedOrMismatchedDataWithoutLeavingFilesAndAllowsRetry() throws Exception {
        reject(Reason.MALFORMED, new byte[]{1, 2, 3}, key);
        reject(Reason.MALFORMED, cert, new byte[]{1, 2, 3});
        reject(Reason.MISMATCHED, cert, generatePair().getPrivate().getEncoded());
        install(directory, stream(cert), stream(key));
        assertArrayEquals(cert, LocalMfiAuthenticator.load(directory).readCertificate(4096));
    }

    @Test public void boundsEachInputIndependentlyAndReadsAtMostOneExcessByte() throws Exception {
        reject(Reason.LENGTH, new byte[0], key);
        reject(Reason.LENGTH, cert, new byte[0]);
        reject(Reason.MALFORMED, Arrays.copyOf(cert, 4096), key);
        reject(Reason.MALFORMED, cert, Arrays.copyOf(key, 16384));
        ByteArrayInputStream tooBig = stream(new byte[4098]);
        ByteArrayInputStream untouched = stream(key);
        assertEquals(Reason.LENGTH, assertThrows(IdentityException.class,
                () -> install(directory, tooBig, untouched)).reason);
        assertEquals(1, tooBig.available());
        assertEquals(key.length, untouched.available());
        reject(Reason.LENGTH, cert, new byte[16385]);
    }

    @Test public void cleansUpFailedProviderReadsAndRecoversAfterAnInterruptedImport() throws Exception {
        InputStream broken = new InputStream() {
            @Override public int read() throws IOException { throw new IOException("provider detail"); }
        };
        IOException error = assertThrows(IOException.class, () -> install(directory, stream(cert), broken));
        assertNull(error.getCause());
        assertFalse(error.getMessage().contains("provider detail"));
        assertEquals(0, tmp.getRoot().list().length);

        File stage = tmp.newFolder(".carplay-identity.import");
        Files.write(new File(stage, LocalMfiAuthenticator.KEY_FILE).toPath(), new byte[]{1});
        install(directory, stream(cert), stream(key));
        assertFalse(stage.exists());
        assertArrayEquals(cert, LocalMfiAuthenticator.load(directory).readCertificate(4096));
    }

    private void reject(Reason reason, byte[] certificate, byte[] privateKey) {
        IdentityException error = assertThrows(IdentityException.class,
                () -> install(directory, stream(certificate), stream(privateKey)));
        assertEquals(reason, error.reason);
        assertNull(error.getCause());
        assertEquals(0, tmp.getRoot().list().length);
    }

    private InputStream shortReads(byte[] data) {
        return new ByteArrayInputStream(data) {
            @Override public int available() { return 0; }
            @Override public int read(byte[] b, int off, int len) {
                assertFalse(directory.exists());
                return super.read(b, off, Math.min(3, len));
            }
            @Override public void close() { throw new AssertionError("Caller owns this stream"); }
        };
    }

    private static ByteArrayInputStream stream(byte[] data) {
        return new ByteArrayInputStream(data);
    }

    private static KeyPair generatePair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }
}
