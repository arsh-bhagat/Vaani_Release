# VAANI 1.0 acceptance checklist

Use an isolated test phone, a test screen lock and a consenting recipient. Never add an emergency services number. Even on a test build a real SOS can send chargeable SMS. Use phrase practice before enabling gestures. Record the commit, phone model, Android version and outcome for each check. Keep private recordings and phone numbers out of issue reports.

## Device checks before distribution

- [ ] On a clean Hindi or Marathi device, check the first screen offline. Switch languages, restart and verify the selection persists without changing recognition or the safeword. Check the logo, language buttons and name field with large text on a narrow phone.
- [ ] Unlock Trusted contacts during setup, cancel the picker and verify no change. Pick a number, check the count and confirm the vault relocks. Add the same number manually and check for duplicates.

- [ ] Install cleanly and upgrade from an earlier build with the same signing key. Verify guest setup, interrupted setup, the optional tour and permission denial. Confirm the app works without Google login.
- [ ] On Android 9 and 10 test no device lock, PIN enrollment, cancellation, successful unlock, rotation and relocking on background. Repeat on Android 11+ with strong biometrics and credential fallback. Check that locked Settings and Vault hide contacts, reports, previews and coordinates from TalkBack and Recents.
- [ ] Deny microphone, hold SOS and confirm exactly one SMS per contact. Repeat with airplane mode, denied SMS, missing default SIM and delayed receipts. Confirm that a newer attempt supersedes older results. Compare the displayed outcome against the receiving device.
- [ ] Confirm a map-only location never enters SMS. Enable SOS location sharing, confirm a fresh fix, then stop sharing and revoke permission. Verify an alert still works without a fix.
- [ ] Practice the phrase without sending. Check ordinary phone placement, deliberate motion, failed voice checks and cancellation. Test explicitly armed screen-off activation on supported hardware. Confirm disarm ends monitoring. With a consenting recipient verify low-battery two-motion SMS and no audio.
- [ ] Record harmless audio, lock the screen and stop from the notification. Confirm playback, automatic stopping, low-space handling, interrupted-file recovery and deletion on a spare device. Check that recovery never sends another alert.
- [ ] Repeat on two phone brands, with TalkBack, large text, Hindi and Marathi. Include Android 16 and a 16 KB page device or emulator. Record actual battery drain and service interruptions.

## Play gates

- [ ] Confirm the application ID and unused version code. Use a dedicated upload key, Play App Signing and the correct Google OAuth certificates. Repeat device checks from a Play-installed build.
- [ ] Review and publish the privacy policy when ready. Complete Data safety and app content declarations. Submit the SMS and foreground service evidence in the [submission packet](play-submission.md). Resolve any permission denials before rollout.
- [ ] Meet applicable account holder and testing requirements. Approve release only after safety issues are resolved and Play grants access. The candidate includes no ad SDK.
