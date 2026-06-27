package com.memfs.infrastructure.config;

import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Computes SHA-256 checksums for file content integrity verification and duplicate detection.
 */
@Component
public class ChecksumCalculator {

    private static final String ALGORITHM = "SHA-256";
    private static final String EMPTY_CHECKSUM = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    /**
     * Computes the SHA-256 hex digest of the given bytes.
     *
     * @param content file content bytes; empty array returns the well-known empty-string SHA-256
     * @return lowercase hex string of the digest
     */
    public String compute(byte[] content) {
        if (content == null || content.length == 0) {
            return EMPTY_CHECKSUM;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
            byte[] hash = digest.digest(content);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable on this JVM", e);
        }
    }

    /** Returns {@code true} if the content matches the stored checksum. */
    public boolean verify(byte[] content, String expectedChecksum) {
        return compute(content).equals(expectedChecksum);
    }
}
