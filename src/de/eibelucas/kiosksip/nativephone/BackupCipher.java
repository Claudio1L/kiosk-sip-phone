// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned, authenticated encryption for portable configuration backups. */
final class BackupCipher {
    private static final byte[] MAGIC = {'K','S','S','I','P','B','K',1};
    private static final int SALT = 16, NONCE = 12, TAG = 16, ITERATIONS = 310000;
    private static final int MAX_PLAINTEXT = 32768;
    private BackupCipher() {}

    static byte[] encrypt(byte[] plaintext, char[] password) throws GeneralSecurityException {
        if (plaintext == null || plaintext.length > MAX_PLAINTEXT || password == null || password.length < 12)
            throw new GeneralSecurityException("Invalid backup data or password");
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT], nonce = new byte[NONCE];
        random.nextBytes(salt); random.nextBytes(nonce);
        byte[] header = header(salt, nonce);
        byte[] key = derive(password, salt);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(header);
            byte[] encrypted = cipher.doFinal(plaintext);
            ByteArrayOutputStream out = new ByteArrayOutputStream(header.length + encrypted.length);
            out.write(header, 0, header.length); out.write(encrypted, 0, encrypted.length);
            return out.toByteArray();
        } finally { Arrays.fill(key, (byte) 0); }
    }

    static byte[] decrypt(byte[] backup, char[] password) throws GeneralSecurityException {
        int headerLength = MAGIC.length + SALT + NONCE;
        if (backup == null || password == null || password.length < 12 ||
            backup.length < headerLength + TAG || backup.length > headerLength + MAX_PLAINTEXT + TAG)
            throw new GeneralSecurityException("Invalid backup or password");
        for (int i = 0; i < MAGIC.length; i++)
            if (backup[i] != MAGIC[i]) throw new GeneralSecurityException("Unsupported backup format");
        byte[] salt = Arrays.copyOfRange(backup, MAGIC.length, MAGIC.length + SALT);
        byte[] nonce = Arrays.copyOfRange(backup, MAGIC.length + SALT, headerLength);
        byte[] key = derive(password, salt);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(backup, 0, headerLength);
            return cipher.doFinal(backup, headerLength, backup.length - headerLength);
        } finally { Arrays.fill(key, (byte) 0); }
    }

    private static byte[] derive(char[] password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    private static byte[] header(byte[] salt, byte[] nonce) {
        byte[] result = new byte[MAGIC.length + salt.length + nonce.length];
        System.arraycopy(MAGIC, 0, result, 0, MAGIC.length);
        System.arraycopy(salt, 0, result, MAGIC.length, salt.length);
        System.arraycopy(nonce, 0, result, MAGIC.length + salt.length, nonce.length);
        return result;
    }
}
