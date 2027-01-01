// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.io.*;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Encrypted backup files in a directory explicitly supplied by the caller. */
final class BackupFiles {
    private static final int MAX_FILE = 33000;
    private BackupFiles() {}
    static String create(File directory, Map<String,Object> settings, char[] password) throws Exception {
        return create(directory, settings, password, () -> true);
    }
    static String create(File directory, Map<String,Object> settings, char[] password, BooleanSupplier permitted) throws Exception {
        if (!directory.isDirectory()) throw new IOException("Cartella Download non disponibile");
        byte[] ciphertext = BackupCipher.encrypt(BackupSettings.encode(settings), password);
        if (!permitted.getAsBoolean()) throw new IOException("Operazione annullata");
        File temp = File.createTempFile("kiosk-sip-", ".tmp", directory);
        File output = new File(directory, "kiosk-sip-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 8) + ".ksbackup");
        try {
            try (FileOutputStream stream = new FileOutputStream(temp)) { stream.write(ciphertext); stream.getFD().sync(); }
            if (!permitted.getAsBoolean()) throw new IOException("Operazione annullata");
            if (output.exists() || !temp.renameTo(output)) throw new IOException("Impossibile salvare il file");
            return output.getName();
        } finally { if (temp.exists()) temp.delete(); }
    }
    static Map<String,Object> read(File directory, String name, char[] password) throws Exception {
        if (name == null || !name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,119}\\.ksbackup"))
            throw new IOException("Nome del file non valido");
        File root = directory.getCanonicalFile(), file = new File(root, name).getCanonicalFile();
        if (!root.equals(file.getParentFile()) || !file.isFile()) throw new IOException("File non trovato nella cartella Download");
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int n, total = 0;
            while ((n = in.read(buf)) != -1) { total += n; if (total > MAX_FILE) throw new IOException("File troppo grande"); out.write(buf, 0, n); }
            return BackupSettings.decode(BackupCipher.decrypt(out.toByteArray(), password));
        }
    }
}
