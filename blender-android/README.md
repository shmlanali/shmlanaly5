# Blender Android — Full Standard

This folder tracks the **Full Standard** Android build for the AL ZAEEM workflow.

## Upstream source
- Project: https://github.com/simfeo/blender
- Release: https://github.com/simfeo/blender/releases/tag/v5.3.0-android.20261130
- APK: `blender-5.3.0-android.apk` (Full Blender using the device's vendor Vulkan driver)
- Published size: 310,503,390 bytes
- SHA-256: `0ab0d8455f05c927a8cdeed0426171a2222a9ae98d01768f62287507f2748e1b`

The APK itself is not committed here: GitHub blocks ordinary repository files larger than 100 MB. Instead, the workflow in `.github/workflows/fetch-blender-android.yml` downloads the upstream APK, verifies its SHA-256, and stores it as a GitHub Actions artifact.

## Important
This is an unofficial Blender Android port, not an official Blender Foundation build. Samsung devices may block installation while Auto Blocker is enabled. Only disable that setting temporarily if you trust the source and have verified the checksum. The port's release notes mention known UI resizing issues.

The Galaxy S22 Ultra SM-S908U (Snapdragon 8 Gen 1 / Adreno 730) has not been independently verified by this repository. The standard build is the recommended first attempt; the Turnip build is experimental and should only be tried if the vendor-driver build misbehaves.

## Download from this repository
1. Open the **Actions** tab.
2. Run **Fetch Blender Android Full APK** using **Run workflow**.
3. Open the completed run and download the `blender-android-full-standard` artifact.
4. Verify the SHA-256 shown above before installation.
