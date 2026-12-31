# VAANI privacy policy

Android release • Revision 2 • Maintained by arsh-bhagat for VAANI

VAANI helps you contact people you choose and keep evidence on your phone. It has no developer account system, evidence server, advertising or analytics SDK or Bluetooth exchange in this release. We do not sell your information. VAANI does not dispatch emergency services.

## Optional profile and setup

You can use VAANI without an account. Your preferred name and setup progress are stored on this phone so setup can resume and the tour can greet you. To change or remove the name, open Settings → Help & onboarding → Open setup, edit or clear the field and continue. Clearing app storage also removes it and destroys local evidence.

If you select Sign in with Google, Android Credential Manager and Google process the request. Google can receive app, device, account and network information under its own policies. The credential can contain an email address, identifier, ID token, display name and photo link. VAANI saves only the preferred name. It does not create a server account, use Google to unlock evidence or send your evidence to Google.

Choosing Preview Google photo requests that image from Google over HTTPS, revealing the photo link and IP address to the provider. VAANI displays the preview in memory and does not save the image. Removing your local name does not delete your Google account or provider records. Manage Google access in your Google account settings.

## Trusted contacts and emergency SMS

Names and phone numbers you enter or select are saved in private app storage. With SMS permission, a manual SOS or enabled automatic trigger attempts a text to each trusted number without another prompt. This includes an enabled two-motion alert at low battery without speech confirmation. Accidental alerts and carrier charges are possible.

The carrier processes the destination and message. Recipients can see your sending number, a request to call, incident ID and, if available, a dated Google Maps link with coordinates. Opening it gives the map provider those coordinates. SMS is not end-to-end encrypted. Your phone may retain sent messages. VAANI keeps the time, contact names, numbers and results of the latest SMS attempt until replaced or app data is cleared, even if you remove a contact.

## Location and motion

If you start SOS location sharing, VAANI uses approximate or precise location even while locked or in another app. The latest fix is held in memory until replaced or sharing stops. A fix up to two minutes old may be sent in an alert. Location can also remain with evidence. One-time map positioning is separate from SOS sharing.

Motion and battery readings guide local trigger and power decisions. Armed screen-off monitoring can wake the microphone for a voice check. Protection notifications can reveal activity on your lock screen. Lock and exit does not stop active services. Use the notification controls or turn protection off in the app.

## Voice and recording

VAANI saves your chosen phrase locally. Voice checks and practice process microphone audio for matching. Practice does not send an SOS or save evidence. Vosk works locally. Screen-off checks use offline recognition. If you allow network speech in the foreground, your speech provider may receive audio and return text under its own retention policy. Keep on-device speech enabled to avoid this transfer.

SOS audio may continue while locked. Follow local consent and recording laws. Camera photos, silent video, selected imports and SOS audio are encrypted when sealed using a key protected by Android Keystore. Recording, recovery, playback and previews can leave temporary unencrypted files in private storage. If sealing fails, pending files can remain until recovered or discarded in the unlocked vault.

## Maps, downloads and sharing

Opening the map requests tiles from OpenStreetMap. Tile requests reveal the area viewed, potentially near your location, and your IP address. Downloading an optional speech pack connects to alphacephei.com and reveals your IP address and requested model. These requests use HTTPS. Providers manage their own logs and retention. External links, map searches and calls pass their destinations or search terms to your chosen apps.

If you share a custody report, the selected app receives a readable JSON file with incident details such as identifiers, file reference, time, integrity hashes and any recorded location. The report does not include the media itself. A copy may remain in app cache until cleared. Recipients control their copies.

## Retention and deletion

Settings and contact records persist until changed or cleared. Remove trusted contacts in Settings and revoke permissions in Android settings. Android handles device authentication. VAANI does not receive biometric templates.

Vault media stays until deleted or app storage is cleared. Deletion keeps the local database record, including timestamps, hashes, file reference, incident data and any saved coordinates, to preserve the integrity history. Retry failed deletions. These records and preferences do not have the media's extra encryption.

To remove all local VAANI data, clear app storage in Android settings or uninstall. This can permanently destroy evidence. It cannot erase original imports, sent texts, exports held elsewhere or provider records. VAANI cannot recover your vault remotely.

## Privacy contact

For privacy questions or requests, email the VAANI maintainer at arshcybersphere@gmail.com. We use your address and message to respond. Do not attach evidence, reports, locations or contact lists.
