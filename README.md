# VAANI for Google Play

Independent Android release project based on [VAANI bbe315c](https://github.com/arsh-bhagat/VAANI-CODE-APEX-3.0/tree/bbe315c6762554ff02d21e9087a2e72944dfc8f4). Version 1.0 is a release candidate pending device validation and Play review. Do not rely on it in an emergency.

## Version 1.0 — Candidate for device testing

Version code 4 targets Android 16 and supports Android 8 and later. The core flow uses trusted-contact SMS and encrypted local evidence. There are no guardian accounts, cloud evidence uploads or ads.

Android 8–10 use the system PIN, pattern or password prompt for vault access. Android 11 and later allow strong biometrics or a device credential. The SOS screen warns if vault access is unavailable. SMS setup handles unavailable subscription information and a later screen-off attempt supersedes earlier dispatch errors.

See the [acceptance checklist](docs/acceptance-1.0.md) and [Play submission packet](docs/play-submission.md). Generate the standalone policy for review with `python3 scripts/render-privacy.py privacy.html`. This does not publish it.

## Batch 5D — Low-storage audio capture

SOS texting runs independently of audio. The recording service budgets 8 MiB of working space and splits the rest between raw audio and its encrypted copy. Below 8.5 MiB available, it skips audio. These are conservative initial values for device testing. No space is physically reserved.

The recorder gets a file-size limit. Every five seconds while running, VAANI also checks whether free space can cover the current recording, headroom and a 256 KiB margin. If space runs low it tries to stop and seal early. A positive duration and an audio track are required before indexing. A failed save follows the interrupted-file recovery path. Rapid storage exhaustion can still prevent encryption. Free space and review interrupted files in the Vault.

The latest recording result waits in memory until the activity resumes. A new session or process death can replace it. Deferred device checks include starting below the threshold, filling storage mid-capture with the screen locked, racing a manual stop with the file limit, verifying playback or recovery and checking that each SOS sends only once.

## Batch 5C — Emergency SMS feedback

The SOS screen shows the latest attempt time and aggregate counts. Open the unlocked Vault for individual results. Airplane mode triggers a warning. It does not prevent an attempt.

If Android gives no send result within 90 seconds, VAANI shows “Send unconfirmed” on the next active update. A late result can still update that attempt. VAANI never automatically retries. A manual retry may send a duplicate and incur another charge.

“Sent” means delivery is unconfirmed. Only a supported 3GPP delivery report with TP-Status 0 confirms delivery. Some carriers and devices provide no usable receipt. Delivery does not establish that anyone read the message or is responding. Older unverified delivery labels are treated as sent.

Deferred checks include permission denial, no default SIM, radio off, no service, mixed outcomes, missing or delayed results across sleep and restart, and callbacks arriving after a newer SOS. Use consenting test contacts.

## Batch 5B — First launch and map access

New installations open the welcome screen. The first row selects English, हिन्दी or मराठी. The interface follows the device language when supported until you choose a language. All three interface languages ship together. Speech recognition and the saved phrase are independent. The Hindi offline speech pack is still optional.

On Set up protection, unlock the vault and use Pick contact to save a single selected phone number, or type one manually. Returning from the phone picker relocks the vault. No address book permission is required.

Continue as a guest, leave the preferred name empty, type one or use Google. The next pages explain permissions, trusted contacts, phrase practice, motion and current access. Granting a permission during setup does not start a location session or camera. Finish offers a skippable seven-step tour. Open SOS leaves setup immediately. An incomplete step is retained for next launch. Existing installations can open Settings → Help & onboarding → Open setup. Replay walkthrough starts just the tour.

Google sign-in uses Android Credential Manager and the existing public web client ID in app/src/main/res/values/account.xml. Register the Android application ID and SHA-1 for each actual signing certificate in the same Google Cloud project. For Google Play use the Play app signing certificate. A sideloaded APK needs its own certificate registration. Verify the consent screen and test account eligibility. Never commit a client secret or signing key. The name is a local preference and grants no access to vault content.

The map checks location permission and device services on resume and listens for location mode changes. Permission, precision, a pending lookup and a failed lookup have separate labels. A saved fix has a timestamp. Permission and a map fix do not indicate that SOS tracking is active.

Deferred checks include clean install and upgrade, interrupted setup, Google cancellation, guest and offline use, denial and later grants, a disabled location provider, approximate access, setup replay, accessibility, all three languages and no real actions during the tour. Confirm Google authorization on a Play-installed build before release.

## Batch 5A — Offline safety guides

**Settings → Safety guides** opens three short lessons with practical examples in English, Hindi and Marathi. Readers can expand a topic, think through a situation and reveal an explanation. Content is bundled with the app. The reading screen needs no account, permissions, network or emergency data.

A new SMS attempt or active emergency recording takes priority over reading. The app returns to the top of SOS and cancels a pending decoy call. A deliberate blackout remains in place. The UI uses the existing SMS batch identifier to distinguish new attempts from late delivery callbacks, including when the text outcomes are identical.

### Deferred device review

* Read offline with large text and TalkBack. Check all three languages, rotation, Back navigation and quick exit.
* With synthetic contacts and a fake sender, trigger an alert during reading and repeat with audio unavailable. Confirm the SOS panel is visible, a later receipt does not reopen it and deliberate blackout remains dark. Repeat after locking and unlocking.
* Advertising remains disabled. Before considering a test banner on the reading screen, validate emergency access, review SDK data collection and consent, update Play declarations and confirm a failed network request cannot block SOS. Keep emergency, vault, contacts, location, support and quick-exit controls ad-free.

## Batch 4B — Vault, Map, Support and Settings

* Vault shows unlock, active capture and interrupted recovery before the evidence log. Deletion removes the media while retaining the local record and any recorded location. Capture and import remain available while the vault is locked.
* Map positioning still requires an explicit request. The time below the map is the last map fix. Nearby searches open the phone’s map app. SOS location sharing is separate.
* Support puts India’s emergency dialer shortcut first. Phone links open the dialer for user confirmation. They do not start VAANI alerts.
* Settings retains individual pages. Removing a trusted contact requires confirmation and affects future alerts.

For the deferred device review, check vault relocking, interrupted files, contact removal cancellation, map retry without connectivity and all four screens at large font sizes. Use synthetic data and avoid placing real calls.

## Motion and settings update

Open Settings and select a heading. Use Back to return to the list. Choose Motion confirmation to enable gesture detection, Safeword to unlock and edit or practice a phrase, and Screen-off protection to arm a supported phone. The SOS screen shows microphone status without a continuous listening switch.

Both foreground and screen-off monitoring now require at least 120 ms of near-freefall followed by an impact above 40 m/s² within 180 ms, or a strong shock with rapid rotation over consecutive 50 Hz samples. These are provisional thresholds. Validate with typical pocket and bed placement and deliberate motion on supported devices before release. Use an isolated test profile with no saved contacts and two-motion SOS disabled for handling checks. Avoid deliberately dropping a device.

## Batch 4A — SOS dashboard

The SOS tab distinguishes text setup, microphone access, active screen-off monitoring and location sharing. The gold control adapts to the available actions. Hold for two seconds or use the accessibility activation and confirmation. The latest text summary is per recipient and hides identities. Sent does not guarantee delivery. The recorder shows an elapsed incident timer only after startup is confirmed.

Settings lists headings that open individual pages. Authenticate in Settings before viewing, practicing or replacing a safeword. Lock and exit hides private details and leaves ongoing services running. A manual SOS remains independent of unlocking.

For device review, check the [interface decision table](docs/interface-review.md) with synthetic contacts, consent and a dedicated test SIM. Include TalkBack confirmation and cancellation, large fonts, Hindi and Marathi, and backgrounding while the phrase editor is visible.

## Batch 3B — privacy and Play review

Read the [privacy policy](app/src/main/assets/privacy.md) in Settings without unlocking the vault. See the [Data safety worksheet](docs/data-safety.md) and [submission packet](docs/play-submission.md) for remaining publisher decisions and review evidence.

## Batch 3A — release engineering

* Room 2.6.1 now generates the database and DAO with KSP. Keep the schema history in `app/schemas`. The version 3 identity matches the previously checked-in implementation. Existing databases still follow the 1 → 2 → 3 path. The new instrumented migration checks use synthetic rows and media bytes, and still need device execution.
* The Gradle wrapper and distribution are pinned to 8.11.1. Google Maven and Maven Central supply app dependencies. The resolved debug and release compile/runtime graphs are locked in `app/gradle.lockfile`. To intentionally update them, run `./gradlew :app:resolveAppLocks --write-locks` and review the diff. This locks versions, not every artifact byte.
* The Android checks workflow runs on pull requests to main or manual dispatch. It has read-only repository access and no upload credentials. It builds debug and unsigned release variants, compiles device tests, runs unit tests, lint and UI checks, then inspects the bundle and schema history. It never publishes an app.
* Release builds disable cleartext traffic and backups and exclude app data from Android 12+ device transfer. Keep any needed evidence before changing devices. The file provider exposes only the cache folder for explicit custody exports.

### Prepare a Play upload

Use a clean reviewed checkout. Confirm the final application ID before first publication. Build an **unsigned** bundle first. Choose a unique increasing version code for every Play upload. The following version values are examples.

```sh
./gradlew --no-daemon :app:resolveAppLocks :app:bundleRelease -PvaaniVersionCode=4 -PvaaniVersionName=1.0
python3 scripts/inspect-play.py
```

Sign locally with a dedicated upload key stored outside this checkout. Use the SHA-256 fingerprint of the **upload certificate** from a trusted record, such as Play Console → App integrity. For a first upload, securely record the new certificate fingerprint and back up the key before enrollment. Do not use the APK test key. The app signing key managed by Play is separate.

```sh
export VAANI_UPLOAD_STORE="$HOME/private/vaani-upload.p12"
export VAANI_UPLOAD_ALIAS="vaani-upload"
export VAANI_UPLOAD_SHA256="replace-with-trusted-upload-certificate-sha256"
java scripts/SignUpload.java
```

The JDK 21 tool prompts for the keystore password. For a noninteractive signing host provide `VAANI_STORE_PASSWORD` using a secret manager. Set `VAANI_KEY_PASSWORD` only for a separate key password. Keep passwords out of shell history, source control and Gradle. Run the signer after closing build processes and clear the environment afterward. It checks certificate validity and fingerprint, rejects previously signed inputs and verifies each payload entry. The signed file is `app/build/outputs/bundle/release/vaani-upload.aab`. Move it to secure storage before signing another build. Enroll in Play App Signing and verify the installed app through the internal track before rollout.

## Batch 2B — Play build preparation

The release targets API 36 with Android Gradle Plugin 8.10.1 and Gradle 8.11.1. It uses rule-based drop and snatch detection. Optional TensorFlow scoring, simulated waveforms, Notes launcher, community hazard examples and nearby exchange are absent from the live release. Bluetooth exchange remains development-only. Google name import is optional in release builds. **Lock and exit** locks the vault and sends the app to the background. It does not stop recording, location sharing or armed screen-off monitoring.

* There is no startup permission bundle. Set up the microphone and notifications under **Settings → Feature access**. A manual SOS can still attempt SMS without microphone access. Camera, one-time map positioning and ongoing SOS location sharing have separate actions. Android can offer approximate location. Map tiles are requested from OpenStreetMap. The map supplies no SOS coordinates.
* **Settings → Trusted contacts → Allow emergency SMS** explains automatic sends, optional recent location and carrier charges. VAANI attempts one SMS per configured recipient per activation. Delivery depends on permissions, SIM and network. No hash follow-up or police dispatch.
* **Play review remains required.** Document automatic emergency texting as a core feature in the store listing and apply for the physical safety exception for SEND_SMS. If rejected, remove the permission and change to user-confirmed messaging before submission. Declare location, microphone and special-use foreground services with demonstrations. Review background location policy, publish a privacy policy and complete Data safety based on the final build and SDKs.
* After building the bundle run `python3 scripts/inspect-play.py`. The static inspection covers manifest declarations and ELF load alignment. It cannot verify page-size runtime behavior, Android 16 changes, device-specific sensors or Play approval.

## Batch 2A.3B — safeword practice and trigger rules

Use **Settings → Safeword → Unlock vault → Practice safeword** with more than 10% battery and screen-off monitoring stopped. Press **Start practice**, wait for the microphone indicator, then say your saved phrase. The dialog shows whether the phrase matched. It uses the selected foreground speech engine. Keep **Use on-device speech only** enabled for offline practice.

* The practice listener has no alert or evidence actions. Automatic triggers are paused for the entire dialog, including after a result. Close the dialog to resume your configured foreground protection. Leaving the app ends practice. Re-arm screen-off monitoring separately if needed.
* Each attempt has a 15-second limit, or 8 seconds in power saving, including microphone setup. A battery mode change cancels the current attempt. If audio fails, check the microphone permission and close competing audio apps. Use **Check voice support** to retry after a persistent speech error.
* Foreground, locked and practice listeners accept the highest-ranked final transcript only. The complete saved phrase must occur as consecutive words. Case, punctuation separators and extra spaces are normalized. For example, “bring the blue umbrella” matches “blue umbrella” while “blueberry umbrella” does not. A lower-ranked alternative or a partial result cannot trigger SOS. This can delay activation or miss speech if recognition never finalizes.
* Practice checks the phrase only. It does not verify SMS delivery, location, screen-off operation or recording. Physical device validation is still pending.

## Batch 2A.3A — offline speech engines

**Use on-device speech only** defaults to on. Foreground recognition and the armed screen-off monitor share an engine selector. Screen-off mode always forces offline recognition. Turning off the offline preference explicitly selects the Android speech provider for foreground listening and may send audio over the network.

* **English** uses the bundled Vosk small US English 0.15 model (39.3 MiB compressed). First preparation extracts the model into app-private storage. Leave room for both temporary and unpacked copies.
* **Hindi** uses the Vosk small Hindi 0.22 model after an explicit download. Choose Hindi in Settings → Voice recognition with offline mode enabled, then select **Download offline Hindi (42 MiB)**. Keep VAANI open until it finishes. The download goes to Alpha Cephei and sends no audio. Interruptions may require a retry.
* **Marathi and other languages**, including Hindi before installation, depend on Android on-device recognition when offline. Model availability varies. Selecting a language does not translate or replace a safeword. Vosk uses its model vocabulary and final transcripts, so unusual words and short utterances may be missed. Manual SOS remains available.
* Both Vosk archives are pinned by SHA-256. The app verifies archives before extraction, stages installation outside backups and keeps one native model cached for reuse. Recognition uses 16 kHz mono PCM in memory. No voice samples are stored by this engine. Emergency evidence recording is separate.

**Build setup.** The first online Gradle build downloads the English archive from [Alpha Cephei](https://alphacephei.com/vosk/models) and packages it as an asset. Offline builders can prepopulate `$GRADLE_USER_HOME/vaani-models/vosk-model-small-en-us-0.15.zip` with the same file. Gradle checks its SHA-256 before staging. Maven dependencies include Vosk Android 0.3.75 and JNA 5.18.1. License notices are in `app/src/main/assets/licenses`.

## Batch 2A.2 — optional screen-off protection

Enable **Motion confirmation**, unlock the vault and select **Settings → Screen-off protection → Arm screen-off protection** before locking. The notification identifies VAANI on the lock screen. Use **Stop monitoring** there or in Settings. This session ends on SOS, disabling motion, starting a walkthrough, stopping the service or process death. There is no automatic rearm on reboot. Ordinary background app switching with the phone unlocked does not enable detection.

* Requires Android 12+, wake-up variants of **both** accelerometer and gyroscope, a local Vosk pack or Android on-device speech, microphone permission and notifications. Install the selected speech language first. Hardware availability does not guarantee reliable event delivery or recognition. Unsupported devices retain foreground motion controls.
* The user starts the foreground service while visible. It requests 50 Hz wake-up sensor streams with up to 250 ms batch latency while locked or noninteractive. Device FIFO support determines actual batching. There is no continuous CPU wake lock. A bounded partial wake lock covers each short speech window. No microphone input is requested by this monitor until a candidate gesture. A speech service can end the window early.
* A recognized safeword attempts SOS using configured contacts and eligible location, then switches the same service to audio recording. At 10% or below only explicitly enabled two-motion alerts can activate, subject to the 5% pause. **These can send real SMS without voice while locked.** Notification access, SMS permission, carrier coverage, available speech models and battery restrictions can all affect results.
* Before Play submission, declare and justify the microphone and Android 14+ special-use foreground service types in Play Console. Review SMS permission eligibility separately. Approval is pending. Validate lock, unlock, Doze, notification stop, false positives, unsupported devices, speech failures and battery drain on real phones before relying on this feature.

## Batch 2A.1 — emergency audio and battery behavior

Start SOS with VAANI visible. The app attempts SMS first. With microphone permission, a foreground service can continue an active audio recording through app switches, rotation or screen lock. Allow notifications for the **Stop and seal** action, or reopen VAANI to stop. Video still stops on pause. Android or the user can terminate the service. It never automatically restarts or resends SMS.

By default, motion and voice triggers require VAANI in the foreground. Enable Settings → Motion confirmation for gesture-first detection. The former continuous listening preference is removed on upgrade. The app checks battery capacity and Android Battery Saver on motion and SOS. A recording keeps the limit selected at activation.

| Battery at trigger | Voice confirmation after motion | New SOS audio | Requested location interval |
| --- | --- | --- | --- |
| Above 20% | 15 seconds | 5 minutes maximum | 30 seconds |
| 11–20% or Battery Saver above 10% | 8 seconds | 2 minutes maximum | 60 seconds |
| 6–10% | Off | Off | 110 seconds, network only |
| 0–5% | Off, motion paused by default | Off | 110 seconds, network only |

At 10% or below, manual SOS still works. Motion pauses unless you unlock the vault and separately enable two-motion SOS. This can send real messages without speech confirmation. Two detections 5–15 seconds apart trigger one attempt, followed by a 60-second cooldown in the current process. Ordinary handling can cause false alerts. The 5% pause overrides this option unless explicitly disabled. An unsupported battery reading uses normal or Battery Saver behavior and never enables direct motion SMS.

Location sharing is optional. The SMS and audio entry use the same eligible fix at trigger time. SMS proceeds without waiting for a new fix, so it may omit coordinates, especially if network location is unavailable.

### Device validation before release

* Use consenting test contacts. Start recording, lock immediately and after five seconds, then verify playable audio spans the lock. Repeat with rotation, app switching, notification permission denied, notification stop, timeout, incoming calls and process termination. Check for duplicate SMS, vault entries and accidental restarts.
* Test the 21/20, 11/10 and 6/5 boundaries, Battery Saver, permission changes and motion opt-in. Check Android microphone indicators, SMS counts and location age. Test ordinary walking and bag movements for false alerts. Battery simulation only tests switching logic.
* Measure real drain unplugged at fixed brightness, network and temperature. Compare equal one-hour foreground runs with motion off, motion only and motion with repeated listening windows. Repeat each three times with identical movement and location settings. Use charge-counter deltas where available and Android battery stats to compare drain per hour. Separately compare identical SOS attempts with and without recording. Measure locked idle, armed screen-off monitoring and locked recording separately. The two sensors request 50 Hz each. No measured savings are claimed.

## Interrupted captures

* If Android kills the process before finalization, open VAANI again and unlock the vault. Recognized pending audio, photo and video files are encrypted locally when possible. A failed encryption leaves a private plaintext file with a warning in the unlocked vault. Free space and retry, or confirm permanent deletion.
* **Recover file** decrypts to private temporary storage and checks image decoding or track metadata and duration. A readable file can join the vault with a recovered label. This cannot repair a damaged container or guarantee that every frame will play. Recovery does not send texts. Only authenticated users can initiate recovery or discard.
* Test on a dedicated phone using synthetic media. Record, switch apps, rotate, lock and unlock, and verify one finalized entry per activation. Interrupt before finalization, reopen and verify private recovery controls disappear when locked. Repeat with storage full, a media interruption and an unplayable clip. Confirm SMS counts and verify vault integrity after each test.

## Batch 1

* A deliberate SOS attempts one SMS per configured recipient before optional recording, including when the microphone is denied or sealing is in progress. There is no second hash SMS. The dashboard summarizes the current attempt. Carrier delivery can remain unconfirmed.
* **Share location in SOS** starts a visible tracking session. Only valid fixes from this session up to two minutes old can be included with current permission. Stopping or losing the process discards the fix. Map browsing does not supply coordinates for SOS. Local evidence metadata uses a separate path.
* Unlock the vault to manage recipients and see details of alerts, coordinates and recordings. Sending a configured SOS requires no vault unlock.
* Kotlin code lives under `app/src/main/java/com/bithead/shelter`. Feature screens live in `feature`, shared UI in `ui`, security in `core/security`, Room in `data/database`, settings in `data/preferences`, Android integration in `services` and activation logic in `domain/usecases`. MainActivity still coordinates recording, speech and sealing.

## Local verification

Use JDK 21, Android SDK 36 and Build Tools 35.0.0. Set ANDROID_HOME or configure local.properties. Run from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:bundleRelease
python3 scripts/localization/check_copy.py
python3 scripts/check-walkthrough.py
node scripts/check-map.cjs
```

Debug builds use Android’s standard local debug key and an isolated `.debug` application ID. The CI runner creates its own temporary debug key. With a dedicated test device connected, run `./gradlew :app:connectedDebugAndroidTest`.

The app retains the prototype application ID. Use a dedicated device or profile without original evidence. Do not uninstall an existing copy containing recordings. Only use consenting test contacts. Real carrier charges can apply.

## Device checks still required

1. Deny the microphone, then hold SOS. Verify exactly one carrier message per configured contact. Repeat while sealing and with the microphone in use.
2. Deny SMS and verify recording still works. Test no SIM and airplane mode. Check submitted and delivered status separately.
3. Try map-only use, disabled tracking, stale fixes, revoked permission and a fresh session. Check the actual received messages.
4. Lock the device and reopen. Check the vault, Settings, previews and accessibility tree. Test credential availability on Android 9 and 10 before rollout.

Record the remaining device and Play checks in the version 1.0 acceptance checklist.
