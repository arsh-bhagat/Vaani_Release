# VAANI Android interface review

Pre-implementation assessment. Reviewed the Compose source on the release branch and compared it with the original design references. This is a design assessment. Device screenshots, usability, accessibility and emergency behavior still need verification.

## Keep the identity

Use the release theme in `ui/theme` as the reference. Keep the charcoal canvas (#0D0D0F), bone text (#E8E6E0), gold (#ECC246), 4 dp corners, Space Grotesk headings and restrained JetBrains Mono labels. Keep the two-second hold and haptic progress. Reserve crimson for active recording, urgent failure or destructive actions. Always pair color with text. The older light mockups include capabilities absent from release, so keep them out of store screenshots.

## Batch 4A design goals

1. **Make the first screen truthful.** In `ui/VaaniApp.kt`, replace the static Armed Operations title with a neutral SOS title. In `feature/emergency/EmergencyScreen.kt`, show exactly what the next hold can do. Use separate states for SMS eligibility, recording and actual screen-off monitoring. A saved preference is insufficient evidence that a service is running. Keep one stable location for the hold action. Put setup shortcuts below it.
2. **Protect the phrase.** Emergency and Settings currently show the saved safeword. Display Set or Missing. Require authentication before revealing or replacing it, including suggested phrases and practice screens. Clear any reveal state on background, lock and exit. Remove the phrase from accessibility descriptions while hidden. Keep manual SOS immediately accessible.
3. **Reduce competing controls.** The home screen has six sections. Keep activation, readiness and current incident status prominent. Move detailed voice configuration to Settings, nearby resources to Support and evidence history to Vault. Keep quick access to camera and decoy call. Group Settings by contacts, voice and motion, battery, location, then privacy and help. Explain that Lock and exit leaves active services running.
4. **Improve navigation and accessibility.** Rename Vaani to SOS and Community to Map to match the actual screens. Replace 9 sp English navigation text with a scalable 12–14 sp starting point. Maintain at least 48 dp touch targets, logical TalkBack order and a deliberate accessible equivalent to holding. Check 320 dp width, large text and English, Hindi and Marathi before finalizing. Use localized descriptions for permission and failure states.

## Home screen decision table

| Observed state | Primary copy and behavior |
|---|---|
| No recipients, audio possible | Explain that nobody will receive an alert. Offer Hold 2s to record and Add trusted contacts. |
| Recipients, permission and default SIM configured | Describe an SMS attempt. Indicate audio and location availability independently. |
| Battery at 10% or less, SMS available | Hold 2s for SMS only. Show motion bypass only when explicitly enabled and available. |
| Neither SMS nor recording available | Explain the missing prerequisites. Provide direct access to emergency dialing and setup. Never show a success state. |
| Recorder starting or failed | Show the actual recorder state and preserve SMS results independently. |
| Recording confirmed | Elapsed time, Stop & seal audio and separate counts for pending, sent, delivered and failed texts. Keep recipient identities behind unlock. |
| Sealing or recovery required | Show progress followed by the actual outcome. Provide an authenticated route to recovery if needed. |

Before publishing, capture real screens from the final release with synthetic contacts and evidence. Exclude ads from SOS, permissions, recording, recovery and vault surfaces.
