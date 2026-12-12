# Safety: zero user apps touched

This page explains, in plain language, why running the cleaner can never remove your apps, and how that is verified.

## Background

An early private version of the phone cleaner turned off **Facebook, Messenger, Instagram and LinkedIn** on a real phone. The cause was a broad name pattern ("anything containing *facebook*") that also matched the user-installed apps, combined with a plain `pm uninstall --user 0` that did not keep app data. This repository is built so that class of bug cannot happen again.

## The guarantees

1. **Cleaning never changes packages.** `--quick`, `--deep` and `--all` only call: read-only `pm list`, `pm trim-caches` (Android's own cache cleaner), file deletes inside `/sdcard` for thumbnail caches / junk logs (junk is backed up to the laptop first and you confirm), and `rmdir` of empty folders.
2. **A hard guard wraps every phone command.** `sh()` in `cleaner/phone_cleanup.sh` refuses any command containing `pm uninstall`, `pm disable`, `pm hide`, `pm suspend`, `pm clear`, `pm enable/install/revoke/reset/set-*`, `cmd package`, `am force-stop`, `settings put`, `/data/data`, `/data/app`, any `..` path, and any `rm` outside `/sdcard/`.
3. **Tracker turn-off is opt-in and single-door.** Only `--trackers` (or menu option 5) can turn anything off, and only through one function, `tracker_off()`, which requires **all** of:
   * a valid package name (no shell metacharacters),
   * not on the protected list (Facebook, Messenger, Instagram, WhatsApp, Telegram, LinkedIn, X, Snapchat, TikTok, Discord, Viber, Skype, Reddit, YouTube, Gmail, Chrome, Google Photos, Mi Health, Turbo VPN, bKash and a regex for banks / wallets / payments / launcher / settings / dialer / Play services, ...),
   * not in your own keep-list (`~/.config/phone_cleanup/keep.txt`),
   * an exact entry in the fixed allowlist of ad / telemetry packages,
   * reported by Android as a **system** package (`pm list packages -s`),
   * **not** reported as user-installed (`pm list packages -3`) - so even if you installed an app whose name matches the allowlist, it is skipped,
   * and the package lists could be read at all (otherwise nothing is changed).

   It then runs exactly `pm uninstall -k --user 0 <package>`: `-k` keeps app data, `--user 0` only hides it for the current user, and `--restore` brings it back (`cmd package install-existing`).
4. **No wildcards.** Allowlist, protect list and keep-list are exact package names; the extra regex only ever *blocks*.
5. **Your Download folder is never deleted** (old APK installers are only counted).
6. **The sorters cannot touch apps either.** The Android sorter has no code that uses PackageManager to install/uninstall/disable anything and does not request `REQUEST_DELETE_PACKAGES`. Its only deletes are: the source file after a verified move, temp files, and WhatsApp duplicates you explicitly tick and confirm. The Linux sorter shells out only to `tesseract`, `notify-send`, `systemctl --user` and its own CLIP helper.

## Verify it yourself

```bash
bash -n cleaner/phone_cleanup.sh
bash cleaner/tests/test_guards.sh      # 48 checks against a fake phone, no real device needed
```

The tests assert that every cleaning mode issues zero package-changing commands, that `--trackers` never touches user-installed apps (including look-alike names), the keep-list, protected apps, or anything when the system list is unreadable, and that `sh()` refuses every dangerous command.

You can also run `phone-cleanup --dry-run` on your own phone: it only reads.

## If something is ever turned off by mistake

```bash
phone-cleanup --restore        # pick the restore file, restore one by one or all
# or manually:
adb shell cmd package install-existing <package.name>
```
