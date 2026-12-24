# Android development

- Update README.md with behavior changes. Commit completed changes separately
  and leave unrelated work out of commits.
- Prefer emulator tests. Run `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease`.
  Use the README emulator command for `me.danielschaefer.android.youbike.debug`.
  Keep daily phone installs on signed GitHub releases via Obtainium.
  Never uninstall a conflicting app without approval.
- Follow README.md under “Publishing”. Only push or tag when requested.
  Use a higher vMAJOR.MINOR.PATCH tag. Preserve the release ID and original
  shared Blading Tag key. Never print, commit or regenerate signing secrets.
