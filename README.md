# Kiosk SIP Phone

A SIP phone plugin for [Kiosk Satellite](https://kiosksatellite.com/), with a touch dialer, four configurable quick-dial buttons, incoming calls and an optional audio bridge through Kiosk Satellite's intercom.

**This is an independent derivative, not an official release of its upstream projects or of Kiosk Satellite.** It started from [Eibelucas/Kiosk-Satellite-SIP](https://github.com/Eibelucas/Kiosk-Satellite-SIP) and incorporates intercom transport code from [mpjanofsky/kiosk-phone](https://github.com/mpjanofsky/kiosk-phone). See [Credits and license](#credits-and-license) for details.

## What changed in this fork

Compared with the source archive of Kiosk-Satellite-SIP (plugin 26.10.18), this fork adds or changes:

- A responsive full-screen phone view with a smaller floating button, large keypad text and a 10-second inactivity close timer. The timer never closes an active call and resets when the user types.
- Four optional, individually named quick-dial buttons on the left of the keypad. Tapping one immediately starts the call.
- A repeating incoming-call alert, with a separate plugin volume setting. Its final loudness still depends on the device's Android ringtone channel and volume.
- A microphone gain control and a choice of Android microphone sources for the direct audio path. Android AEC availability is shown in plugin status after a call; availability does not guarantee effective cancellation.
- An **experimental intercom audio path** adapted from Kiosk Phone. It sends SIP audio through the local Kiosk Satellite intercom, so the kiosk can apply its own microphone processing and echo cancellation.
- A local loopback smoke test for the intercom/SIP audio bridge. The plugin also retains upstream SIP and model tests.

The original UI, gateway and Home Assistant add-on from Kiosk-Satellite-SIP are not part of this repository. This repository distributes the Android plugin only.

## Requirements and limitations

- Kiosk Satellite **2026.12.45 or newer**, Android 7.0 or newer, and a compatible SIP account or PBX. Real-world testing has so far been limited to a small number of devices and SIP setups; other providers and devices need testing.
- SIP signalling uses UDP, and audio uses RTP with G.711 A-law or μ-law. The audio peer must use the same resolved IPv4 address as the configured SIP server; deployments with separate media servers may fail. SIP providers requiring unsupported proxy routing, TLS, SRTP, non-numeric usernames or other codecs may not work.
- SIP signalling and RTP are **not encrypted** by this plugin. The intercom bridge currently supports only an unencrypted Kiosk Satellite intercom. It does not expose SIP credentials in the package; the SIP password and intercom key are stored as Kiosk Satellite secret settings.
- The intercom path requires intercom enabled, the correct intercom key, remote administration and a reachable local admin port. Do Not Disturb, intercom availability and kiosk policies can prevent a call. It does not require an Asterisk server when a compatible SIP account can register directly.
- **Extra answer step in intercom mode:** after the SIP call connects, the kiosk displays a local intercom call from “Telefono SIP”. Answer it to connect audio. The far end may hear silence until then. This is experimental and needs more testing; echo reduction is not guaranteed on every device.
- Audio capture in direct Android mode and the intercom mode have different wake-word and volume behavior. In intercom mode, the kiosk processes microphone audio using its own intercom settings. The plugin microphone gain is applied afterwards.
- Do not use this experimental plugin as the sole means of reaching emergency services.

## Install

1. In Kiosk Satellite open **Settings → Plugin Manager**, enable plugins and choose **Add plugin**.
2. Enter this repository's URL, review its permissions and choose **Trust and install** after a release is available.
3. Enable **Kiosk SIP Phone** and configure the SIP account.

To test a local build, use **Developer Tools → Install from ZIP** in the remote Plugin Manager.

This fork has its own plugin ID, `kiosk-sip-phone`, so it installs separately from the original `kiosk-satellite-sip` and the local lab builds. **Settings do not migrate automatically.** Disable the other SIP plugin before registering the same account, then enter the settings in this plugin. The original plugins can be re-enabled if needed.

## Configuration

### Encrypted settings backup

The **Backup e ripristino** section can save this plugin's settings, including the SIP password and intercom key, into a password-protected `.ksbackup` file. It uses AES-256-GCM and PBKDF2-HMAC-SHA-256 (310,000 iterations) with a fresh random salt and nonce. Use a unique, strong passphrase of at least 12 characters. If it is lost, the backup cannot be restored.

Backups require Android 8 or later and write permission to shared Downloads. If access fails, grant the kiosk app the appropriate file access in Android/Kiosk Satellite settings. The passphrase is entered into the plugin's secret setting and cleared after the operation when possible. A remote-admin connection over HTTP is not encrypted; use a trusted connection when entering credentials. Fleet Management may sync plugin secret settings while the passphrase is set.

1. Enter a passphrase under **Password backup** and press **Crea backup**. A new encrypted file with a unique name is written in the kiosk's Download folder; the setting **Nome file backup** is populated with its name.
2. Open **Gestione file → Memoria condivisa → Download** and download the `.ksbackup` file to your computer. Keep both the file and passphrase safe.
3. To restore, upload the file to the target kiosk's Download folder in **Gestione file**. In the plugin settings enter its exact filename and the backup passphrase, then press **Ripristina backup** and confirm. The entire saved plugin configuration, including credentials, replaces the current settings.

Restoring requires no active SIP call. Kiosk-specific values, such as the local SIP port, may need adjustment afterwards. A file with an incorrect password or modified contents is rejected before settings are applied. The file is not an export of other Kiosk Satellite or Home Assistant settings.

In the plugin settings:

1. Enter **SIP server**, **SIP server port**, **SIP username** and **SIP password** from the provider or PBX. The username must currently be numeric. A server port of `5060` is common, but use your provider's actual settings. Set a free **Local SIP port** on the kiosk.
2. For the direct path, choose **Percorso audio → Android**. Under **Audio**, select an Android microphone source and a microphone gain from `100` to `400` percent (`100` leaves the signal unchanged). Higher gain may amplify noise and clip speech.
3. To test echo cancellation through the intercom, choose **Percorso audio → Interfono sperimentale**. Enable Kiosk Satellite intercom, set **Chiave interfono** to the same intercom key, and set **Porta amministrazione kiosk** (normally `2324`). Start at microphone gain `100` and adjust after a call. Select a suitable intercom talk mode for your kiosk.
4. Under **Contatti rapidi**, enter up to four names and numbers. An empty number hides its button. A quick-dial tap immediately initiates a call.
5. **Incoming ringtone volume** controls the plugin's alert level from `0` to `100`. **Screen side** and **Bottom offset** position the floating phone button.

Settings for microphone source and Android AEC apply to the direct Android path; the intercom path uses Kiosk Satellite's own audio processing. Changing settings can restart the SIP session; finish any call first.

### Call flow

Open the floating phone button, enter a number and press **Call**, or tap a quick-dial contact. To receive a call, press **Answer**. In experimental intercom mode, after the SIP side connects, answer the additional **Telefono SIP** intercom screen. Ending the SIP call or the intercom leg should end the bridge. Test incoming, outgoing, both audio directions and hang-up on your own devices.

## Build and test

Requires Python 3, JDK 21, Android SDK Platform 35 and Android Build Tools 35.0.0. Set `JAVA_HOME` and `ANDROID_HOME`:

```bash
python3 tools/test_plugin_contract.py
python3 tools/test_backup.py
python3 tools/test_native.py
python3 tools/test_intercom_bridge.py
python3 tools/build.py --version 1.0.0
python3 tools/verify_package.py
```

The protocol and bridge tests bind loopback ports; they do not call a real SIP provider. The package is written to `dist/`. The release workflow builds the ZIP and checksum using GitHub Actions.

## Credits and license

This project is distributed under Apache-2.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE).

- [Eibelucas/Kiosk-Satellite-SIP](https://github.com/Eibelucas/Kiosk-Satellite-SIP) is the upstream project for the SIP dialer, packaging, SDK and tests. The changes above were made in this fork.
- [mpjanofsky/kiosk-phone](https://github.com/mpjanofsky/kiosk-phone), copyright 2026 Mike Janofsky, supplies the intercom protocol and audio-bridge components used here. The copied source retains its Apache-2.0 notices.
- [meiser79/kiosk-satellite-sip-phone](https://github.com/meiser79/kiosk-satellite-sip-phone), by Peter Meiser, is the upstream source for parts of the SIP and audio implementation, as credited by the upstream projects.
- [jxlarrea/kiosk-satellite-plugins](https://github.com/jxlarrea/kiosk-satellite-plugins) supplies the Kiosk Satellite plugin SDK interfaces.

This fork is maintained independently and is not endorsed by those authors.

## In italiano

Il progetto deriva da **Kiosk-Satellite-SIP** e integra componenti interfono di **Kiosk Phone**. Aggiunge tastiera adattiva, quattro contatti rapidi, squillo, regolazione del microfono e una modalità interfono sperimentale per sfruttare la cancellazione dell'eco di Kiosk Satellite. Nella modalità interfono è richiesta una seconda risposta sul kiosk dopo la connessione SIP. Le impostazioni del vecchio plugin non migrano automaticamente perché questo fork usa un identificativo distinto.
