package com.payflow.common.util;

import java.security.SecureRandom;

/** Cryptographically random identifiers and tokens. */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
    private static final char[] UPPER_ALNUM = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray(); // no I/O to avoid confusion

    private Ids() {}

    /** e.g. prefixed("PAY-", 12) -> PAY-7K2M9QX4B1ZD */
    public static String prefixed(String prefix, int length) {
        return prefix + random(UPPER_ALNUM, length);
    }

    /** High-entropy base62 token, e.g. for API keys and checkout tokens. */
    public static String base62(int length) {
        return random(BASE62, length);
    }

    private static String random(char[] alphabet, int length) {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) out[i] = alphabet[RANDOM.nextInt(alphabet.length)];
        return new String(out);
    }
}
