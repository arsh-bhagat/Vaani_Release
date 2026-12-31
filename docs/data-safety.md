# VAANI Data safety worksheet

For the Android release variant only. Reconcile with every version distributed under the same Play application ID before submitting. The [policy draft](../app/src/main/assets/privacy.md) is available offline in Settings. Confirm the listed developer identity, private support address and public access from launch regions.

## Proposed answers and evidence

Under [Play's definitions](https://support.google.com/googleplay/android-developer/answer/10787469), collection includes transfers off device, including transfers to SDKs. A sharing exception does not automatically exempt collection. Use app functionality as the purpose for the optional flows below. Start with **Yes** to data transmitted off device. Do not assume ephemeral processing without evidence of real-time memory-only use.

| Data type to review | Release path and recipient | Proposed treatment |
|---|---|---|
| Contacts, phone numbers, SMS and other in-app messages | TrustedContacts stores selected entries locally. EmergencySms sends numbers, SOS text and incident ID via the carrier to configured contacts. The sending number may be visible. | Declare optional off-device messaging data conservatively. Assess the direct communication exception separately for each field. Document explicit recipient configuration and automatic sends before relying on user-directed sharing. No inbox or call log access. |
| Approximate and precise location | LocationTrackingService holds a session fix. EmergencySms can send coordinates with time. Evidence and custody exports can contain location. | Include both precisions. Review automatic SMS sharing separately from a deliberate export. A local fix alone is outside collection. |
| Map area, IP address and network metadata | CommunityScreen loads OpenStreetMap tiles on opening Map, even without location permission. A zoomed tile near a fix can narrow location. Optional voice models come from Alpha Cephei. | Review both location precisions and device or other IDs according to actual IP use. Treat independent third-party transfers as shared unless an exception is documented. Verify provider logging and retention. |
| Voice or sound recordings and recognized text | Local Vosk, practice and vault capture are local. Optional foreground provider recognition may send audio for transcription. | Include optional audio where transmitted. Check chosen provider roles, text handling and identifiers before determining sharing. Verify on-device fallback behavior. |
| Photos, videos, files and documents | EvidenceSealer stores local media. MainActivity exports a readable custody report through the share sheet. | Local media alone is outside collection. Review report fields including filenames and location. Assess the user-directed sharing and direct transfer rules for the report. |
| Other activity, personal information and device IDs | Motion, battery state, phrase, alert results and vault metadata are used locally. No release account, Bluetooth exchange, ads or developer analytics. | Exclude purely local operations. Inspect final transitive SDKs, WebView traffic and system integrations before excluding additional identifiers, diagnostics or activity. |

## Security and deletion

* Do not claim all transfers are encrypted in transit while in-scope SMS is present. HTTPS protects map and model downloads. Keystore encryption protects sealed media at rest. Preferences, the database, raw recovery files and shared JSON have different protections.
* No VAANI account creation. Document local removal separately from any developer deletion request process. Removing a contact can leave a previous SMS status. Vault deletion retains the database row including coordinates. Clearing storage removes local records and vault keys. External copies remain with their recipients.
* Before sign-off, compare the signed bundle's merged manifest and runtime dependency list with this table. Use synthetic data to inspect network destinations with offline speech, online speech, map, model download and export. Verify the final answers against [User Data](https://support.google.com/googleplay/android-developer/answer/10144311), including disclosures before sensitive access. Repeat on SDK or advertising changes.
