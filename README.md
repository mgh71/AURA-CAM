# AURA CAM 1.0

ONVIF camera controller for Android: live view (RTSP), pan/tilt/zoom joystick, saved positions
(stored on the camera), motion alerts, and a background patrol. Persian (RTL) and English UI.

## Build

Requirements: JDK 17+, Android SDK with platform 37 (Android Studio installs it automatically).

```
./gradlew assembleRelease        # APK in app/build/outputs/apk/release/
./gradlew testDebugUnitTest      # unit tests (protocol code is pure Kotlin)
```

GitHub: push to GitHub; the **Android CI** workflow runs the tests and uploads the APK as an artifact.

### Optional: sign with your own key (so updates install over older versions)

```
keytool -genkeypair -v -keystore aura.jks -alias aura -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 aura.jks        # paste into the secret AURA_KEYSTORE_BASE64
```
Repository secrets: `AURA_KEYSTORE_BASE64`, `AURA_KEYSTORE_PASSWORD`, `AURA_KEY_ALIAS`, `AURA_KEY_PASSWORD`.
Without them the release APK is signed with the debug key (installable, but each CI run uses a new
debug key, so Android will ask you to uninstall the previous build first).

## Using it

1. Create an ONVIF user in the camera's own app/web page (often separate from the app login).
2. Phone on the camera's Wi-Fi/LAN → **Connect** → *Search network*, or type `192.168.1.50`
   (ports 80, 8080, 2020, 8000, 8899, 8999 are tried automatically) or `192.168.1.50:8899`.
3. Remote use: connect the phone to your home network through a VPN (e.g. Tailscale; 100.64.x–100.127.x is accepted).
   Public IP addresses are refused on purpose: ONVIF/RTSP are unencrypted.

## Architecture

```
domain/camera   CameraAdapter interface + models (UI never sees ONVIF)
data/onvif      SOAP transport, WS-Security, HTTP Digest, WS-Discovery, ONVIF operations (no reflection, no 3rd-party library)
data/network    private-address policy, Wi-Fi network binding
data/store      settings + Keystore-encrypted password
patrol          PatrolRunner (logic) + PatrolService (foreground service/wake lock)
ui              Compose screens, ViewModel, drawn icon set, RTSP player
```

## Not verified on a real camera
The protocol layer follows the ONVIF specs and is unit-tested against spec test vectors, but it has
not been run against physical hardware. If a camera misbehaves, send the error text shown by the app.
