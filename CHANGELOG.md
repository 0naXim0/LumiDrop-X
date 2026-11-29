# Changelog

## 1.0.8 — version code 99

- Published Production Pass 33.
- Removed the repetitive “Opening your configured folder” popup on successful Files visits in specific-folder mode.
- Preserved honest fallback announcements when the configured folder cannot be reached.
- Added pure opening-announcement decisions and Pass-33 regression coverage.
- Preserved the official signing identity and increased the version code for seamless updates from v1.0.7.

## 1.0.7 — version code 98

- Published Production Final Pass 28.
- Fixed cancellation handling for confirmed browser download-manager connections.
- Added reliable Case-A/Case-B cancellation discrimination and honest verdict routing.
- Prevented false Completed states for streamed ZIP deliveries by requiring reader delivery evidence.
- Added Pass-28 browser-cancellation and ZIP-delivery regression coverage.
- Preserved the official signing identity and increased the version code for seamless updates from v1.0.6.

## 1.0.6 — version code 97

- Published Production Final Pass 26.
- Reworked legacy iOS receiving around a tracked XHR receive with explicit receiver finalization acknowledgement.
- Prevented false Completed states when a legacy receiver has not actually finalized the file.
- Added honest retry/deadline handling, attempt-scoped acknowledgement identity, and legacy quick-accept support.
- Added Pass-26 receiver acknowledgement regression coverage.
- Preserved the official signing identity for seamless updates.

## 1.0.5 — version code 96

- Published Production Final Pass 24.
- Replaced thumbnail-covering selection badges with a consistent accent ring across image, file, media, and app surfaces.
- Preserved thumbnail identity and selection state across filtering, sorting, virtualization, and rapid multi-selection.
- Added the Pass-24 web-client regression harness covering selection synchronization and thumbnail preservation.
- Maintained the existing signing identity for seamless updates from prior releases.

## 1.0.4 (version code 95)

- Fixed installer handoff by mapping staged update APKs through the internal cache FileProvider root.
- Added robust HTTP 416 recovery, real on-disk resume offsets, bounded retries, and complete-file reuse.
- Persisted discovered updates and ready-to-install state across process restarts.
- Corrected failed/cancelled installation retries so preserved APKs use the install path instead of re-downloading.
- Preserved the official signing identity for updates from v1.0.3 and earlier 1.0.4 builds.


## 1.0.3 (version code 93)

- Production-final updater reliability pass: deterministic finalization, verification, and installation handoff.
- Added guarded update operations and immediate progress feedback to prevent duplicate actions and stuck downloads.
- Redesigned Settings → About → Updates with a compact purple-themed AUTO CHECK pill and one state-driven primary action.
- Preserved the established signing identity so v1.0.2 users can update in place.

## 1.0.2 (version code 92)

- Hardened the in-app update center with version-code-aware release selection.
- Added APK package, version, signature, checksum, and install-result verification before installation.
- Improved download resume, cancellation, failure handling, and update-state persistence.
- Refined transfer, media, web-client, and native file-sharing reliability.
- Published a signed, zip-aligned universal APK using the established LumiDrop X release key.

## 1.0.1 (version code 90)

- Added **Check for update** to Settings → About.
- Checks the official LumiDrop X GitHub release for a newer version.
- Added a persistent **Download Latest Version** action backed by Android DownloadManager.
- Optimized the portfolio banner for faster loading.

## 1.0.0 (version code 89)

This is the supplied LumiDrop X first-public-release source baseline. The release-preparation pass preserved application code, resources, permissions, identity, version values, and existing build behavior. Repository-only changes add public documentation, organized screenshots, GitHub issue/CI templates, and secure externalized release signing configuration.
