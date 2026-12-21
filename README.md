# DOOMDOWN

DOOMDOWN is an Android voice assistant that works your phone for you. Talk to it in
English or Telugu: it opens apps, reads the screen, taps, types and scrolls through
Android's Accessibility service, answers questions, and speaks back. Hands-free mode
waits for **"Hey DOOMDOWN"**, so you don't need to touch the phone.

It is built on the open-source SpaceJump project (Apache 2.0, see `LICENSE` and
`DOOMDOWN-CHANGES.md`).

## Download the APK

Every push to GitHub builds a debug APK automatically.

1. Open the repository's **Actions** tab, then the latest **Build APK** run.
2. Under **Artifacts**, download `DOOMDOWN-debug-<number>`. It's a zip: unzip it to get the `.apk`.
3. To build without pushing, open **Actions → Build APK → Run workflow**.

## Install on your phone (Android 11 or newer)

1. Copy the `.apk` to the phone and open it. Allow "Install unknown apps" for your file manager or browser when asked.
2. Open DOOMDOWN, tap the settings icon and finish setup:
   - **Accessibility**: turn DOOMDOWN on. On Android 13 and newer, if it's greyed out, open
     *Settings → Apps → DOOMDOWN → ⋮ → Allow restricted settings* first.
   - **Microphone**: allow.
   - **OpenRouter key** (optional): add a key from openrouter.ai/keys for full AI help. It is stored
     encrypted on the phone. Without a key, the built-in commands still work.
   - **Speech language**: pick *Telugu* or *English (India)*. The phone's speech recognizer hears
     one language at a time.
   - **Battery**: set to *Unrestricted* if hands-free stops by itself.
3. Allow notifications when asked: the notification shows whenever the microphone is on, with a Stop button.

## Using it

- **Talk**: tap Talk and speak. Say "stop" at any time.
- **Hands-free**: turn on *Hands-free* on the main screen. Say "Hey DOOMDOWN", then your command,
  or both together: "Hey DOOMDOWN, open YouTube". Follow-ups within about 20 seconds need no wake
  phrase. Turn the switch off, or tap Stop in the notification, to stop listening at once.
- **Built-in commands** (work without internet or a key): open an app ("open WhatsApp",
  "YouTube ఓపెన్ చెయ్యి", "maps open cheyyi"), scroll up/down (పైకి / కిందకి), back (వెనక్కి),
  home (హోమ్), close the app, close everything, stop (ఆపు), wait (ఆగు), be quiet.
- Anything else goes to the AI model you chose. It replies in the language you spoke.
- Sending, paying, calling and deleting get a spoken countdown first, so you can say "stop".
  DOOMDOWN never unlocks the phone and never types passwords or PINs.

## Privacy

The microphone is only on while a session or hands-free mode runs, and a notification
shows the whole time. Nothing is recorded or stored. In hands-free mode, the phone's
on-device recognizer is used when it has your language; otherwise Android's online
recognizer is used. The screen and your request go to your OpenRouter model only while
it works on something you asked for.

## Build it yourself

Needs JDK 17 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. For a release-signed
build in CI, add the secrets `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

## Upstream

Original project: https://github.com/ManiraM-1/spacejump, Apache License 2.0.
