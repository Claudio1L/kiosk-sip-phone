# v1.1.0

Adds password-protected backup and restore for Kiosk SIP Phone settings, including the SIP password and intercom key.

- Create an encrypted `.ksbackup` file from the plugin settings and download it using Kiosk Satellite's File Manager.
- Upload a backup to the target kiosk's Download folder and restore it from the plugin settings.
- Backups use AES-256-GCM and PBKDF2-HMAC-SHA-256. Wrong passwords and altered files are rejected before settings are applied.
- Backups require Android 8 or later and write access to shared Downloads. Keep the backup passphrase safe: without it, the file cannot be recovered.
- Restoring replaces the plugin settings, so finish any active call first. Kiosk-specific values can be adjusted afterwards.

The SIP phone itself retains its existing device requirements. Test calls and intercom audio after updating. See the README for installation, backup instructions, limitations, and credits to the upstream projects Kiosk-Satellite-SIP and Kiosk Phone.
