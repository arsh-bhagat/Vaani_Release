# VAANI Play submission packet

Draft for com.bithead.shelter. No Console declarations or approval are implied.

## Store copy

**VAANI — Personal Safety**

Send SOS texts to trusted contacts and keep private evidence on your phone.

Hold for two seconds to start an SOS. With SMS permission, VAANI attempts to text each trusted contact automatically. Optional voice and motion triggers can also start an alert. If you enable location sharing, messages can include a recent position. Delivery depends on your SIM, carrier and network. Charges may apply. VAANI does not contact police or guarantee help.

Record audio during an SOS, even with the screen locked, when microphone access and battery allow. Sealed media stays encrypted on your device. At 10% battery or less, new alerts skip audio. Optional two-motion activation can then send real texts without voice confirmation. Screen-off monitoring requires compatible hardware and explicit arming. Practice your phrase without sending a message.

## Restricted permission declaration

Request [Physical safety/emergency alerts to send SMS](https://support.google.com/googleplay/android-developer/answer/10208820) for SEND_SMS only. Sending emergency alerts is core functionality. A user in danger may be unable to open a composer or press Send after a trigger. Users choose recipients and grant permission after a disclosure. No background inbox monitoring, call logs, promotions or unrelated messaging.

Show setup, disclosure, consent, denial, manual hold and automatic activation in the review video. Show an actual received message with sensitive details obscured. Explain the optional low-battery bypass. Use a controlled recipient with consent. If denied, remove SEND_SMS and automatic sending, provide a user-confirmed composer and revise the listing and policy before submission.

## Foreground service declarations

Provide accessible review video links for each [service type](https://support.google.com/googleplay/android-developer/answer/13392821). Demonstrate each start from visible UI, Android indicators, notification, screen lock and stop. Show the loss of functionality if interrupted.

| Type | Justification and demonstration |
|---|---|
| microphone | A user starts SOS or explicitly arms supported monitoring. A triggered voice check needs immediate microphone access. Interruption can miss confirmation or truncate evidence. Show the distinction between waiting, checking and recording, then stop and seal. |
| specialUse | User-armed screen-off motion detection for personal safety SOS with a stop notification. Waiting for wake-up motion requires timely sensor events. Scheduled work cannot detect a missed gesture. Show arming, cancellation and unsupported-device behavior. Justify this subtype separately from microphone capture. |
| location | Users start Share location in SOS to keep a recent fix available while locked. Delayed updates may leave an alert without coordinates. Show approximate and precise choices, stop, and an alert without a fix. |

No ACCESS_BACKGROUND_LOCATION is requested. Review [background-equivalent use](https://support.google.com/googleplay/android-developer/answer/9799150) even with foreground services. Confirm duration is limited to user expectations and satisfy any additional declaration or disclosure requirement before rollout.

## Reviewer access and release gates

1. No account is required. Choose Continue without an account on first launch. Google sign-in optionally fills a local display name. Use a device with screen lock configured. Unlock Vault with local Android authentication. Permit notifications and microphone when prompted. In Settings unlock the vault, then use Practice safeword above 10% with monitoring stopped for a safe demonstration. Do not trigger real SOS with personal contacts. Use a dedicated test SIM and consenting recipient for live review. Never include credentials or real evidence in footage.
2. At launch preparation, publish the [policy](../app/src/main/assets/privacy.md) at a stable public, read-only HTTPS URL and link it from Settings, verify anonymous access and enter that URL in Play Console, verify private support email and complete [Data safety](data-safety.md). Confirm launch countries and local recording consent requirements. Select No for ads for this build. Revisit before integrating any ad SDK.
3. Confirm intended age groups with the publisher, complete IARC and any applicable content declarations, and check app access answers. Capture real release screens with fictional data for SOS setup, practice, vault and privacy. Supply the 512 × 512 icon, 1024 × 500 feature graphic and at least two phone screenshots. Keep review footage separate from store assets.
4. Confirm unique application ID, next version code, current target requirement and upload certificate. Check CI, inspect the final AAB, sign outside source control, enroll in Play App Signing and test the Play-installed build. Verify real SMS failures, locked operation, interrupted recovery and 16 KB page support on devices before rollout.
5. Check [personal account testing eligibility](https://support.google.com/googleplay/android-developer/answer/14151465). Where applicable keep at least 12 testers opted into closed testing continuously for 14 days, record feedback and apply for production access. Wait for permission and production decisions before announcing availability.
