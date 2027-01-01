// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

public final class BackupFilesTest {
    private interface Checked { void run() throws Exception; }
    private static void rejects(Checked op) throws Exception {
        try { op.run(); throw new AssertionError("Expected failure"); }
        catch (IOException | java.security.GeneralSecurityException expected) { }
    }
    public static void main(String[] args) throws Exception {
        File directory=Files.createTempDirectory("sip-backup-test").toFile();
        char[] password="long-enough-password".toCharArray();
        Map<String,Object> settings=new LinkedHashMap<>();
        for(String key:BackupSettings.KEYS)settings.put(key, "");
        settings.put("audioPath","Interfono sperimentale"); settings.put("intercomKey","test-intercom-secret");
        settings.put("intercomPort","2324");settings.put("microphoneSource","Comunicazione");
        settings.put("microphoneGain","150");settings.put("ringVolume","80");settings.put("server","sip.example.test");
        settings.put("port","5060");settings.put("localPort","5090");settings.put("extension","123456");
        settings.put("password","test-sip-secret");settings.put("side","right");settings.put("bottomOffset","88");
        settings.put("language","English");settings.put("bottomOffset","0");settings.put("quickName1","Test");settings.put("quickNumber1","12345");
        String file=BackupFiles.create(directory,settings,password);
        if(!settings.equals(BackupFiles.read(directory,file,password)))throw new AssertionError("Settings round trip");
        byte[] bytes=Files.readAllBytes(new File(directory,file).toPath());
        if(new String(bytes,"ISO-8859-1").contains("test-sip-secret"))throw new AssertionError("Cleartext leaked");
        rejects(()->BackupFiles.read(directory,file,"wrong-long-password".toCharArray()));
        rejects(()->BackupFiles.read(directory,"../"+file,password));
        int before=Objects.requireNonNull(directory.list()).length;
        rejects(()->BackupFiles.create(directory,settings,password,()->false));
        if(Objects.requireNonNull(directory.list()).length!=before)throw new AssertionError("Canceled export left a file");
        bytes[bytes.length-1]^=1;Files.write(new File(directory,file).toPath(),bytes);
        rejects(()->BackupFiles.read(directory,file,password));
        settings.put("side","unsupported");
        rejects(()->BackupSettings.decode(BackupSettings.encode(settings)));
        System.out.println("Backup files: settings, secrets, password, tampering and validation passed");
    }
}
