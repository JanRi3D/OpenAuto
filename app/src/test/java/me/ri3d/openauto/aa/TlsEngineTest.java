package me.ri3d.openauto.aa;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Real TLS 1.2 handshake with client certificate between the BouncyCastle engine and a JSSE server, records carried by hand. */
public class TlsEngineTest {

    @Test
    public void handshakeAndRecordsRoundTrip() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        LoopbackTlsServer phone = new LoopbackTlsServer();
        TlsEngine engine = new TlsEngine(creds);
        try {
            phone.startHandshake();
            byte[] clientFlight = engine.beginHandshake();
            assertTrue("ClientHello expected", clientFlight.length > 0);
            assertEquals(0x16, clientFlight[0] & 0xFF); // handshake record
            int rounds = 0;
            while (!engine.isHandshakeDone()) {
                byte[] serverFlight = phone.exchange(clientFlight);
                clientFlight = engine.continueHandshake(serverFlight, 0, serverFlight.length);
                assertTrue("handshake did not converge", ++rounds < 6);
            }
            if (clientFlight.length > 0) phone.exchange(clientFlight);
            assertTrue(String.valueOf(phone.hsError), phone.hsError == null);
            assertTrue(engine.cipherSuite(), engine.cipherSuite().startsWith("TLSv1.2"));
            assertTrue("server must have seen our certificate", phone.ssl.getSession().getPeerCertificates().length == 1);

            // head unit -> phone: encrypt() yields exactly the records the server can decrypt
            byte[] plain = new byte[3000];
            new Random(3).nextBytes(plain);
            byte[] rec = new byte[70000];
            int n = engine.encrypt(plain, 0, plain.length, rec, 10);
            assertEquals(0x17, rec[10] & 0xFF);
            assertArrayEquals(plain, phone.decrypt(java.util.Arrays.copyOfRange(rec, 10, 10 + n)));

            // phone -> head unit: a 16 KiB chunk and small ones, each decrypted per frame
            for (int size : new int[]{16384, 1, 777}) {
                byte[] msg = new byte[size];
                new Random(size).nextBytes(msg);
                byte[] records = phone.encrypt(msg);
                byte[] out = new byte[20000];
                int m = engine.decrypt(records, 0, records.length, out, 0);
                assertArrayEquals("size " + size, msg, java.util.Arrays.copyOf(out, m));
            }
        } finally {
            engine.close();
            phone.close();
        }
    }

    /** AesTlsCrypto leaves out most of BouncyCastle's ciphers, so each one in the client hello has to work. */
    @Test
    public void everyOfferedCipherConnects() throws Exception {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (String mac : new String[]{"RSA", "ECDSA"}) {
            names.put(mac.equals("RSA") ? 0xCCA8 : 0xCCA9, "TLS_ECDHE_" + mac + "_WITH_CHACHA20_POLY1305_SHA256");
            names.put(mac.equals("RSA") ? 0xC02F : 0xC02B, "TLS_ECDHE_" + mac + "_WITH_AES_128_GCM_SHA256");
            names.put(mac.equals("RSA") ? 0xC027 : 0xC023, "TLS_ECDHE_" + mac + "_WITH_AES_128_CBC_SHA256");
            names.put(mac.equals("RSA") ? 0xC013 : 0xC009, "TLS_ECDHE_" + mac + "_WITH_AES_128_CBC_SHA");
        }
        names.put(0xCCAA, "TLS_DHE_RSA_WITH_CHACHA20_POLY1305_SHA256");
        names.put(0x009E, "TLS_DHE_RSA_WITH_AES_128_GCM_SHA256");
        names.put(0x0067, "TLS_DHE_RSA_WITH_AES_128_CBC_SHA256");
        names.put(0x0033, "TLS_DHE_RSA_WITH_AES_128_CBC_SHA");

        TlsEngine probe = new TlsEngine(LoopbackTlsServer.testCredentials());
        byte[] hello = probe.beginHandshake();
        probe.close();
        int at = 5 + 4 + 2 + 32; // record header, message header, version, random
        at += 1 + hello[at];     // session id
        int count = ((hello[at] & 0xFF) << 8 | hello[at + 1] & 0xFF) / 2, connected = 0;
        for (int i = 0; i < count; i++) {
            int suite = (hello[at + 2 + 2 * i] & 0xFF) << 8 | hello[at + 3 + 2 * i] & 0xFF;
            if (suite == 0x00FF || suite >> 8 == 0x13) continue; // renegotiation marker; TLS 1.3, which is never negotiated
            String name = names.get(suite);
            assertTrue("untested cipher 0x" + Integer.toHexString(suite), name != null);
            if (name.contains("ECDSA")) continue; // the test phone has an RSA certificate
            LoopbackTlsServer phone = new LoopbackTlsServer();
            TlsEngine engine = new TlsEngine(LoopbackTlsServer.testCredentials());
            try {
                assertTrue(name, Arrays.asList(phone.ssl.getSupportedCipherSuites()).contains(name));
                phone.ssl.setEnabledCipherSuites(new String[]{name});
                phone.startHandshake();
                byte[] flight = engine.beginHandshake();
                for (int round = 0; round < 6 && !engine.isHandshakeDone(); round++) {
                    byte[] reply = phone.exchange(flight);
                    flight = engine.continueHandshake(reply, 0, reply.length);
                }
                assertTrue(name, engine.isHandshakeDone());
                assertEquals(name, phone.ssl.getSession().getCipherSuite());
                byte[] plain = new byte[3000], record = new byte[70000], out = new byte[20000];
                new Random(suite).nextBytes(plain);
                int n = engine.encrypt(plain, 0, plain.length, record, 0);
                assertArrayEquals(name, plain, phone.decrypt(Arrays.copyOf(record, n)));
                byte[] back = phone.encrypt(plain);
                assertArrayEquals(name, plain, Arrays.copyOf(out, engine.decrypt(back, 0, back.length, out, 0)));
                connected++;
            } finally {
                engine.close();
                phone.close();
            }
        }
        assertEquals(8, connected);
    }

    @Test
    public void loadsShippedCredentials() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        org.bouncycastle.asn1.x509.Certificate c = org.bouncycastle.asn1.x509.Certificate.getInstance(creds.certificateDer);
        assertTrue(c.getIssuer().toString(), c.getIssuer().toString().contains("Google Automotive Link"));
        assertEquals(1217, creds.privateKeyPkcs8.length);
    }
}
