# DOOMDOWN modification record

This project is derived from SpaceJump. Original source files and the Apache-2.0
LICENSE are retained. Modifications in this prototype:
- Changed Android application ID to `com.doomdown.assistant`.
- Changed user-facing application label and selected log/confirmation labels to DOOMDOWN.
- Changed the OpenRouter app title header to DOOMDOWN.
- Added a DOOMDOWN monochrome adaptive-icon mark.
- Updated GitHub Actions to upload the prototype APK artifact even without release signing secrets.
- Added this project-specific README guidance.

The internal Kotlin namespace remains `com.spacejump.app` in this first pass to
avoid a broad package migration before the first successful build.

## Second pass
- Moved the project to the repository root so GitHub Actions runs it.
- Replaced the launcher icon, header logo and splash screen with the original DOOMDOWN logo, on black;
  removed the redrawn monochrome mark. Brand colours changed to the logo's green and white.
- Hands-free mode: a background-listening switch and a configurable wake phrase ("Hey DOOMDOWN"),
  with a 20-second follow-up window. It prefers the on-device speech recognizer, has no idle
  timeout, stops immediately when switched off, and resumes after a restart when Android allows it.
- Telugu: Telugu built-in commands and "<app> ఓపెన్ చెయ్యి" style app opening, Telugu text kept
  intact when splitting words, built-in spoken sentences in Telugu, and the model answers in the
  language the user spoke.
- Works without an OpenRouter key (built-in commands only) and fails fast with a spoken
  explanation when there's no internet.
- Settings: wake phrase, battery optimisation and a permissions-and-privacy explanation.
- CI builds and uploads a debug APK on every push, pull request and manual run; a signed
  release is built only when signing secrets exist.
