# CLAUDE.md

Public Android app (Kotlin, no Compose, no dependencies), package `app.noiseprofilemasker`, Gradle project at the
repo root. Read `README.md` and `docs/masking-algorithm.md`.

- Never build, run Gradle or typecheck on daniellaptop. Push and let `.github/workflows/android.yml` build.
- Toolchain known good: AGP 8.7.3, Kotlin 2.0.21, Gradle 8.11.1 via `gradle/actions/setup-gradle` (no wrapper),
  compileSdk 35, minSdk 29.
- Signing: keystore `~/.config/android-signing/noise-profile-masker.jks`, alias `masker`, password in
  `noise-profile-masker.pass`; backed up in 1Password vault Development ("Android signing key - Noise Profile
  Masker" + "... - password"). Repo secrets `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`. Signer SHA-256
  in `~/.config/android-signing/noise-profile-masker.sha256`.
- Release tier: **small** (`v1.0`, `v1.1`, ...). Tag with `git tag -a vX.Y -m ...`; the workflow creates the
  GitHub release with the APK. `versionCode` = workflow run number.
- If the band set in `Bands.kt` changes, stored profiles (30 values each) need migrating.
- Related private repo: `danielrosehill/Noise-Masking-Profiles` (the author's own fixed profiles, older app).
