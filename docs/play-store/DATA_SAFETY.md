# Play Console: Data safety answers (ShotSort)

App content → Data safety. Answers for ShotSort 2.0.0 (package `app.shotsort`).

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No** |
| Is all of the user data collected by your app encrypted in transit? | Not applicable (no data collected). The optional Gemini request uses HTTPS. |
| Do you provide a way for users to request that their data is deleted? | Not applicable: no data leaves the device. Users delete local data by removing the app folders or uninstalling. |
| Committed to Play Families Policy? | Not targeting children |

**Why "No collection" is correct:** Google defines *collection* as data transmitted off the device by the app. ShotSort processes photos and files **only on-device**. The optional Gemini feature is **user-initiated with the user's own API key**, sends only screenshots the user chooses to have classified, and goes straight from the device to Google under the user's own account. Under Play's guidance, data the user sends to a service they configure, which the developer never receives, is not developer collection. If you prefer the conservative option, declare instead:

* Photos and videos → **Photos**: Collected: Yes · Shared: No · Processed ephemerally: Yes · Optional (user can choose): Yes · Purpose: **App functionality**.

Other declarations:
* **Ads:** No ads.
* **Account creation:** None.
* **Target audience:** 18+ / general (not designed for children).
* **Security practices:** Data not collected; open-source code; independent review via GitHub.
* **Privacy policy URL:** https://github.com/Oliul-Taj/shotsort/blob/main/docs/PRIVACY_POLICY.md
