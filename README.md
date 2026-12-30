# VAANI for Google Play

Independent Android release project based on [VAANI bbe315c](https://github.com/arsh-bhagat/VAANI-CODE-APEX-3.0/tree/bbe315c6762554ff02d21e9087a2e72944dfc8f4). This is a development build. Do not rely on it in an emergency.

## Batch 1

* A deliberate SOS attempts one SMS per configured recipient before optional recording, including when the microphone is denied or sealing is in progress. There is no second hash SMS. The dashboard summarizes the current attempt. Carrier delivery can remain unconfirmed.
* **Share location in SOS** starts a visible tracking session. Only valid fixes from this session up to two minutes old can be included with current permission. Stopping or losing the process discards the fix. Map browsing does not supply coordinates for SOS. Local evidence metadata uses a separate path.
* Unlock the vault to manage recipients and see details of alerts, coordinates and recordings. Sending a configured SOS requires no vault unlock.
* Kotlin code lives under `app/src/main/java/com/bithead/shelter`. Feature screens live in `feature`, shared UI in `ui`, security in `core/security`, Room in `data/database`, settings in `data/preferences`, Android integration in `services` and activation logic in `domain/usecases`. MainActivity still coordinates recording, speech and sealing.

## Local verification

Use JDK 21, Android SDK 35 and Build Tools 34.0.0. Set ANDROID_HOME or configure local.properties. Run from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:bundleRelease
python3 scripts/localization/check_copy.py
python3 scripts/check-walkthrough.py
node scripts/check-map.cjs
```

Release bundles are unsigned until production signing is configured. For local device tests create an untracked development key if needed.

```sh
keytool -genkeypair -keystore app/vaani-debug.keystore -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US"
./gradlew :app:connectedDebugAndroidTest
```

The app retains the prototype application ID. Use a dedicated device or profile without original evidence. Do not uninstall an existing copy containing recordings. Only use consenting test contacts. Real carrier charges can apply.

## Device checks still required

1. Deny the microphone, then hold SOS. Verify exactly one carrier message per configured contact. Repeat while sealing and with the microphone in use.
2. Deny SMS and verify recording still works. Test no SIM and airplane mode. Check submitted and delivered status separately.
3. Try map-only use, disabled tracking, stale fixes, revoked permission and a fresh session. Check the actual received messages.
4. Lock the device and reopen. Check the vault, Settings, previews and accessibility tree. Test credential availability on Android 9 and 10 before rollout.

Further batches must address recording recovery and lifecycle, authentication compatibility, Play SDK and native library requirements, sensitive permissions, prototype features, disclosures, signing and real-device acceptance. No ads are integrated yet.
