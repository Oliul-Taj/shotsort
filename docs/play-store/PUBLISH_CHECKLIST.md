# Play Console: pilot → production checklist

## 0. One-time: create your upload key (outside git!)
```bash
mkdir -p ~/keys && cd ~/keys
keytool -genkeypair -v -keystore shotsort-upload.jks -alias shotsort -keyalg RSA -keysize 4096 -validity 10000
# Back it up (password manager + offline copy). NEVER commit it. .gitignore already blocks *.jks / keystore/.
```
Optional, to let GitHub Actions sign releases, add these **repository secrets** (Settings → Secrets → Actions):
`SHOTSORT_KEYSTORE_BASE64` (= `base64 -w0 shotsort-upload.jks`), `SHOTSORT_STORE_PASSWORD`, `SHOTSORT_KEY_ALIAS`, `SHOTSORT_KEY_PASSWORD`.
Without secrets the release workflow ships an **unsigned AAB** and an APK signed with a throwaway pilot key.

## 1. Build a signed AAB locally (if not signing in CI)
```bash
cd android
mkdir -p keystore && cp ~/keys/shotsort-upload.jks keystore/
printf 'storeFile=shotsort-upload.jks
storePassword=...
keyAlias=shotsort
keyPassword=...
' > keystore/keystore.properties
./gradlew testDebugUnitTest bundleRelease      # app/build/outputs/bundle/release/app-release.aab
# or sign the CI artifact:  jarsigner -keystore ~/keys/shotsort-upload.jks ShotSort-v2.0.0-android.aab shotsort
```

## 2. Play Console setup
- [ ] Developer account (personal accounts created after Nov 2023 must run a **closed test with ≥12 testers for 14 days** before production).
- [ ] Create app: name "ShotSort: Sort & Clean", default language, App, Free.
- [ ] Enrol in **Play App Signing** (upload key = the one above).
- [ ] App content: Privacy policy URL, Ads = No, App access = no login, Content rating ([STORE_LISTING.md](STORE_LISTING.md)), Target audience 18+, Data safety ([DATA_SAFETY.md](DATA_SAFETY.md)), **All files access declaration** + video, Foreground service (dataSync: scheduled sorting) declaration.
- [ ] Store listing text + graphics ([STORE_LISTING.md](STORE_LISTING.md)).

## 3. Internal testing (day 0)
- [ ] Upload the signed AAB → Internal testing → add your own testers → install via the opt-in link.
- [ ] Smoke test on 2–3 devices (Android 10 [API 29, minimum: check the storage permission dialog], 12, 14, 16): onboarding, Sort now, reports open, Clean scan + delete, Ad Shield steps, System tab, scheduled run overnight.
- [ ] Check Pre-launch report (crashes, accessibility).

## 4. Closed testing pilot (14 days)
- [ ] Create closed track, ≥12 testers (Google Group or email list), roll out.
- [ ] Collect feedback (GitHub issues), fix, bump `versionCode`, upload new AAB.
- [ ] Keep ≥12 testers opted in for 14 consecutive days.

## 5. Production
- [ ] Apply for production access (answer the testing questions), then roll out staged: 10% → 50% → 100%.
- [ ] Tag the release in GitHub (`vX.Y.Z`) so APK/EXE/Linux bundles match the Play version.

## Every release
- [ ] `versionCode` +1, `versionName` updated in `android/app/build.gradle.kts`; CHANGELOG updated.
- [ ] `targetSdk` meets Play's current requirement (project targets API 36, minSdk 29 / Android 10+).
- [ ] All tests green (CI), secret scan clean, no keystore in git.
