# Releasing

1. Raise `version.txt` (for example `0.1.0` to `0.2.0`). The version code is worked out from it, so
   a higher version always installs over a lower one.
2. Add release notes at `docs/releases/vVERSION.md`.
3. Merge to `main`. The **Obtainium release** workflow tests, builds, signs with the public key,
   checks the signer against `signing-certificate.sha256` and the previous release, and publishes
   `launcher.apk`, its SHA-256, and `release-info.json` as release `vVERSION`.

You can also run it from Actions › Obtainium release › Run workflow on `main`. Published versions
are never overwritten.
