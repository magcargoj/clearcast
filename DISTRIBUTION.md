# Distributing ClearCast

ClearCast is configured for clean, automated open-source distribution across **GitHub Releases**, **Obtainium**, **IzzyOnDroid**, and **Official F-Droid**.

---

## 1. Cutting a New Release (GitHub Releases + Obtainium)

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add release notes in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
3. Commit, tag, and push:
   ```bash
   git add -A
   git commit -m "Release v1.0.1"
   git tag v1.0.1
   git push origin main --tags
   ```
4. GitHub Actions (`.github/workflows/release.yml`) automatically runs unit tests, builds the signed `ClearCast-v1.0.1.apk`, generates its SHA-256 checksum, and publishes the GitHub Release.
5. **Obtainium** users receive the update automatically.

---

## 2. Submitting to IzzyOnDroid (Fastest F-Droid Client Repo)

IzzyOnDroid pulls signed APKs directly from GitHub Releases and serves them inside any F-Droid client (F-Droid, Droid-ify, Neo Store).

1. Go to: `https://gitlab.com/IzzyOnDroid/repo/-/issues/new`
2. Use the **"App Inclusion Request"** template with:
   - **App Name**: ClearCast
   - **Application ID**: `io.github.magcargoj.clearcast`
   - **Source Code**: `https://github.com/magcargoj/clearcast`
   - **License**: `GPL-3.0-only`
   - **APK Source**: GitHub Releases (`ClearCast-v*.apk`)
   - **Fastlane Metadata**: Already present at `fastlane/metadata/android/en-US/`
   - **Dependencies**: 100% FOSS (AndroidX, Media3, Room, WorkManager, OkHttp, Coil 3; `dependenciesInfo` disabled).

---

## 3. Submitting to Official F-Droid

A ready-to-submit `fdroiddata` recipe is included at [`fdroid/io.github.magcargoj.clearcast.yml`](fdroid/io.github.magcargoj.clearcast.yml).

1. Fork `https://gitlab.com/fdroid/fdroiddata` on GitLab.
2. Copy `fdroid/io.github.magcargoj.clearcast.yml` to `metadata/io.github.magcargoj.clearcast.yml` in your `fdroiddata` fork (updating `commit:` to the release tag, e.g., `v1.0.0`).
3. Open a Merge Request targeting `fdroid/fdroiddata` `master`.
4. F-Droid's CI will automatically run `fdroid build`, `fdroid lint`, and verify there are no proprietary blobs.
