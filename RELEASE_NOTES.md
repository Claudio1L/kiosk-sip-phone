# v1.0.0

First public release of an independent fork of [Kiosk-Satellite-SIP](https://github.com/Eibelucas/Kiosk-Satellite-SIP), incorporating intercom transport from [Kiosk Phone](https://github.com/mpjanofsky/kiosk-phone). See README and NOTICE for attribution and full differences.

## Features

- Responsive full-screen SIP dialer and floating shortcut, with automatic close after 10 seconds of inactivity.
- Four configurable one-touch contacts, incoming call alert and microphone settings.
- Optional experimental Kiosk Satellite intercom audio bridge, including the kiosk's own echo processing where supported.
- Configurable SIP provider or PBX; no local PBX is needed when the provider supports the plugin's SIP requirements.

## Limitations

- Intercom audio currently requires a second local answer after the SIP call connects. Intercom TLS is not supported by the bridge.
- SIP/RTP are unencrypted; G.711 and UDP only. The RTP peer address must match the configured SIP server. Not all providers or devices are supported.
- Tested on a small number of devices and with a local simulated bridge; more real-world testing is needed.
- This fork uses a new plugin ID and does not import settings from existing plugins. Disable other SIP clients before using the same account.

Full installation, configuration, build, testing and attribution details are in README.md.
