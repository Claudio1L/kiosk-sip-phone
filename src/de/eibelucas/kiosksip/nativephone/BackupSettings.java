// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.io.*;
import java.util.*;

/** Strict, bounded serialization for the plugin's own settings. */
final class BackupSettings {
    static final String[] KEYS = {"audioPath", "intercomKey", "intercomPort", "microphoneSource",
        "microphoneGain", "ringVolume", "server", "port", "extension", "password", "localPort",
        "side", "bottomOffset", "language", "quickName1", "quickNumber1", "quickName2",
        "quickNumber2", "quickName3", "quickNumber3", "quickName4", "quickNumber4"};
    private BackupSettings() {}
    static byte[] encode(Map<String,Object> settings) throws IOException {
        for (String key : KEYS) {
            Object value = settings.get(key);
            if (!(value instanceof String) || ((String)value).length() > 512 || "__set__".equals(value))
                throw new IOException("Impostazione non disponibile: " + key);
        }
        validate(settings);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(KEYS.length);
        for (String key : KEYS) {
            Object value = settings.get(key);
            out.writeUTF(key); out.writeUTF((String)value);
        }
        out.flush();
        return bytes.toByteArray();
    }
    static Map<String,Object> decode(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length > 32768) throw new IOException("File troppo grande");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != KEYS.length) throw new IOException("Formato delle impostazioni non valido");
        Map<String,Object> values = new LinkedHashMap<>();
        for (String expected : KEYS) {
            String key = in.readUTF(), value = in.readUTF();
            if (!key.equals(expected) || value.length() > 512 || "__set__".equals(value))
                throw new IOException("Impostazioni non valide");
            values.put(key, value);
        }
        if (in.read() != -1) throw new IOException("Dati aggiuntivi non validi");
        validate(values);
        return values;
    }
    private static void validate(Map<String,Object> values) throws IOException {
        choice(values, "audioPath", "Android", "Interfono sperimentale");
        choice(values, "microphoneSource", "Comunicazione", "Riconoscimento voce", "Microfono standard");
        choice(values, "side", "left", "right");
        choice(values, "language", "English", "Deutsch");
        // These are string settings in the manifest. The phone applies its own
        // defaults and bounds at runtime; a backup must preserve saved values
        // such as an offset of zero, including temporarily unconfigured fields.
    }
    private static void choice(Map<String,Object> values, String key, String... options) throws IOException {
        if (!Arrays.asList(options).contains(values.get(key))) throw new IOException("Opzione non valida: " + key);
    }
}
