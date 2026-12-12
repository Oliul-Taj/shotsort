# Contributing

Thanks for helping! The `main` branch is protected.

1. **Fork** the repo (or, if you are a collaborator, create a branch such as `feature/my-change`). Nobody pushes directly to `main`.
2. Make your change and run the checks:
   ```bash
   bash -n cleaner/phone_cleanup.sh && bash cleaner/tests/test_guards.sh
   (cd linux && python3 -m unittest discover -s tests)
   (cd android && ./gradlew testDebugUnitTest)   # needs JDK 17 + Android SDK 34
   ```
3. Open a **Pull Request** into `main`. At least **one approving review** is required before merge; new commits after approval need re-approval.
4. Keep PRs focused and describe what changed and why.

## Safety rules for the phone cleaner (non-negotiable)

* Cleaning modes must never run a package-changing command. Do not weaken the `sh()` guard.
* Anything that turns off a package belongs only in `tracker_off()`: exact allowlist, system package only, never user-installed, never protected, always `-k`.
* Never add wildcard or name-pattern removals (a broad "facebook" pattern is exactly how user apps used to get caught).
* Any new removal code needs a test in `cleaner/tests/test_guards.sh`.

## Never commit

API keys, tokens, keystores (`*.jks`, `keystore.properties`), real names, device serials, local paths or screenshots of your own files.
