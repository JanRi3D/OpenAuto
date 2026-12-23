package me.ri3d.openauto.aa;

import org.bouncycastle.crypto.BlockCipher;
import org.bouncycastle.crypto.Digest;
import org.bouncycastle.crypto.digests.MD5Digest;
import org.bouncycastle.crypto.digests.SHA1Digest;
import org.bouncycastle.crypto.digests.SHA224Digest;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.digests.SHA384Digest;
import org.bouncycastle.crypto.digests.SHA512Digest;
import org.bouncycastle.tls.AlertDescription;
import org.bouncycastle.tls.EncryptionAlgorithm;
import org.bouncycastle.tls.TlsFatalAlert;
import org.bouncycastle.tls.crypto.CryptoHashAlgorithm;
import org.bouncycastle.tls.crypto.TlsCipher;
import org.bouncycastle.tls.crypto.TlsCryptoParameters;
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;

import java.io.IOException;
import java.security.SecureRandom;

/**
 * The ciphers and hashes that {@link TlsEngine} offers to the phone. BouncyCastle's own version also
 * builds Camellia, ARIA, SEED, SM4, 3DES and GOST, which R8 would have to keep in the APK.
 */
final class AesTlsCrypto extends BcTlsCrypto {
    AesTlsCrypto(SecureRandom random) { super(random); }

    @Override public TlsCipher createCipher(TlsCryptoParameters params, int cipher, int mac) throws IOException {
        switch (cipher) {
            case EncryptionAlgorithm.AES_128_CBC: return createCipher_CBC(params, cipher, 16, mac);
            case EncryptionAlgorithm.AES_256_CBC: return createCipher_CBC(params, cipher, 32, mac);
            case EncryptionAlgorithm.AES_128_GCM: return createCipher_AES_GCM(params, 16, 16);
            case EncryptionAlgorithm.AES_256_GCM: return createCipher_AES_GCM(params, 32, 16);
            case EncryptionAlgorithm.CHACHA20_POLY1305: return createChaCha20Poly1305(params);
            default: throw new TlsFatalAlert(AlertDescription.internal_error);
        }
    }

    @Override protected BlockCipher createBlockCipher(int cipher) throws IOException { return createAESEngine(); }

    @Override public Digest createDigest(int hash) {
        switch (hash) {
            case CryptoHashAlgorithm.md5: return new MD5Digest();
            case CryptoHashAlgorithm.sha1: return new SHA1Digest();
            case CryptoHashAlgorithm.sha224: return new SHA224Digest();
            case CryptoHashAlgorithm.sha256: return new SHA256Digest();
            case CryptoHashAlgorithm.sha384: return new SHA384Digest();
            case CryptoHashAlgorithm.sha512: return new SHA512Digest();
            default: throw new IllegalArgumentException("hash " + hash);
        }
    }

    @Override public Digest cloneDigest(int hash, Digest from) {
        switch (hash) {
            case CryptoHashAlgorithm.md5: return new MD5Digest((MD5Digest) from);
            case CryptoHashAlgorithm.sha1: return new SHA1Digest((SHA1Digest) from);
            case CryptoHashAlgorithm.sha224: return new SHA224Digest((SHA224Digest) from);
            case CryptoHashAlgorithm.sha256: return SHA256Digest.newInstance(from);
            case CryptoHashAlgorithm.sha384: return new SHA384Digest((SHA384Digest) from);
            case CryptoHashAlgorithm.sha512: return new SHA512Digest((SHA512Digest) from);
            default: throw new IllegalArgumentException("hash " + hash);
        }
    }
}
