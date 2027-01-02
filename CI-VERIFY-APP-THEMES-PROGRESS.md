# CI verification scope

This pull request contains the backup UX, app APK archive, application settings and theme palette work.

Latest follow-up fixes:
- Discover the most recent local backup after an app restart before offering share/export.
- Add backup-library sorting by newest, oldest, name and largest file.
- Perform multi-file export to a selected document tree on an IO dispatcher.
- Keep the application logo and hero-card contrast intact when applying a color palette.

Validation target: Android ARM64 debug APK build on GitHub Actions. APK archiving includes installable APK base/split files only; it does not include private app data.
