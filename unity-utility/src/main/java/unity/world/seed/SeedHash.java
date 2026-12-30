package unity.world.seed;

import java.security.DigestException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** The number a server sends in place of its seed: the first eight bytes of the SHA-256 of it. One for each thread. */
public final class SeedHash {
    private final MessageDigest sha;
    private final byte[] in = new byte[8], out = new byte[32];

    public SeedHash() {
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public long of(long seed) {
        for (int i = 0; i < 8; i++) in[i] = (byte) (seed >>> i * 8);
        sha.update(in);
        try {
            sha.digest(out, 0, 32);
        } catch (DigestException e) {
            throw new IllegalStateException(e);
        }
        long hash = 0;
        for (int i = 7; i >= 0; i--) hash = hash << 8 | out[i] & 255;
        return hash;
    }
}
