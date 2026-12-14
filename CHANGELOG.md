# Changelog

## 1.0.0
- Replaced the reflection-based third-party ONVIF wrapper with a built-in, typed ONVIF client.
- Fixed: motion switch stayed off; move/stop race could leave the camera moving; bare IP addresses and
  Tailscale/VPN addresses were rejected; discovery crashed without Wi-Fi; motion times were shown in UTC.
- Presets now live on the camera (survive restarts); patrol runs in the background via a foreground service.
- Analogue joystick, hold-to-zoom, stream-quality switch, RTP-over-TCP, Wi-Fi network binding for
  internet-less camera hotspots.
- Password remembered only on request, encrypted with Android Keystore.
- Strings moved to resources; Persian/English; edge-to-edge; adaptive icon; R8 enabled.
- Build: AGP 9.5, Gradle 9.6 wrapper, Kotlin 2.4, Compose BOM 2026.08, Media3 1.11.1, compileSdk 37, targetSdk 36; unit tests + CI.

## 1.1.0
- Flexible patrol: editable step list (saved position / timed turn by N degrees / home), per-step dwell time, quick plans (90 degrees every 30 min, tour of saved positions), turning-speed calibration.
- ONVIF port 6688 (used by CareCam-family cameras) and 5000 added to the probe list.
- Connection log with a Copy button on the Setup screen, for troubleshooting.
- CI: gradlew is made executable before running.
