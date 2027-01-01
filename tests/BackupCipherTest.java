// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

public final class BackupCipherTest {
    private interface Checked { void run() throws Exception; }
    private static void rejects(Checked operation) throws Exception {
        try { operation.run(); throw new AssertionError("Expected rejection"); }
        catch (GeneralSecurityException expected) { }
    }
    public static void main(String[] args) throws Exception {
        char[] password = "A sufficiently long test passphrase".toCharArray();
        byte[] plain = "synthetic configuration and credential".getBytes(StandardCharsets.UTF_8);
        byte[] first = BackupCipher.encrypt(plain, password);
        byte[] second = BackupCipher.encrypt(plain, password);
        if (Arrays.equals(first, second)) throw new AssertionError("Missing randomness");
        if (!Arrays.equals(plain, BackupCipher.decrypt(first, password))) throw new AssertionError("Round trip failed");
        rejects(() -> BackupCipher.decrypt(first, "a different valid passphrase".toCharArray()));
        byte[] damaged = first.clone(); damaged[damaged.length - 1] ^= 1;
        rejects(() -> BackupCipher.decrypt(damaged, password));
        byte[] damagedHeader = first.clone(); damagedHeader[10] ^= 1;
        rejects(() -> BackupCipher.decrypt(damagedHeader, password));
        rejects(() -> BackupCipher.decrypt(Arrays.copyOf(first, 15), password));
        rejects(() -> BackupCipher.encrypt(plain, "short".toCharArray()));
        System.out.println("Backup encryption: round-trip and tampering checks passed");
    }
}
