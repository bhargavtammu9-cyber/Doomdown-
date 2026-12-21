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
   - **AI assistant** (optional, off by default): see below. Phone commands never need it.
   - **Speech language**: pick *Telugu* or *English (India)*. The phone's speech recognizer hears
     one language at a time.
   - **Battery**: set to *Unrestricted* if hands-free stops by itself.
3. Allow notifications when asked: the notification shows whenever the microphone is on, with a Stop button.

## Using it

- **Talk**: tap Talk and speak. DOOMDOWN stays open and shows what it hears and does. Tap
  **Stop** (or say "stop") to turn the microphone off; it never restarts by itself after Stop.
  After 10 minutes with no speech it **pauses** and says so; tap Talk to resume.
- **Hands-free**: turn on *Hands-free*. Say "Hey DOOMDOWN", then your command, or both together:
  "Hey DOOMDOWN, open YouTube". Follow-ups within about 20 seconds need no wake phrase. Switch it
  off, or tap Stop in its notification, to release the microphone at once.
- **Notifications**: while the microphone is on, Android requires a notification. DOOMDOWN's is
  silent and minimised (no sound, no vibration, no pop-up). The small status pill over other
  apps appears only while DOOMDOWN is doing something, such as the countdown before sending.

### Free phone commands (no AI, no internet, no credits)

| English | Telugu / Tenglish |
|---|---|
| Open YouTube / Chrome / Instagram / Settings / any app | "YouTube ఓపెన్ చెయ్యి", "Chrome తెరువు", "instagram open cheyyi" |
| Go home | "హోమ్", "home ki vellu" |
| Go back | "వెనక్కి", "venakki" |
| Scroll down / up | "కిందకి" / "పైకి", "kindaki" / "paiki" |
| Stop, wait, go on, be quiet | "ఆపు", "ఆగు", "కొనసాగించు", "మాట్లాడకు" |
| Close the app, close everything | |

These are handled entirely on the phone and are never sent to any AI service.

### Optional AI assistant

Off by default. Turn it on in **Settings → AI assistant** for questions and multi-step tasks
("send hi to Ravi on WhatsApp"). It uses your OpenRouter key and costs credits per request, and
needs internet. To keep costs predictable:
- nothing is sent until you finish a sentence, and phone commands never are;
- failed requests are not retried; no credits or a bad key switches the AI off for the session;
- at most 8 requests a minute, at least 1.2 seconds apart; after a network failure it waits 30 seconds;
- mumbled speech (low recognizer confidence) and repeated sentences are ignored.

Sending, paying, calling and deleting get a spoken countdown first, so you can say "stop".
DOOMDOWN never unlocks the phone and never types passwords or PINs.

### Screen off and Android 16

Hands-free uses a microphone foreground service, which Android 16 allows while the user started
it. Whether speech recognition keeps working with the screen off depends on the phone: some
phones (including many vivo/iQOO builds) stop it to save battery. DOOMDOWN detects this and
says so on the main screen. Setting **Battery → Unrestricted** and allowing **Background &
autostart** (both in DOOMDOWN's Settings) helps. After a reboot Android may not allow the
microphone to start in the background; DOOMDOWN then shows a silent "tap to turn Hands-free
back on" notification instead.

## Privacy

The microphone is only on while you are using Talk or Hands-free. Nothing is recorded or
stored. DOOMDOWN uses the phone's offline speech recognizer first, so audio stays on the phone
when it has your language pack; otherwise Android's online recognizer is used. Nothing goes
to an AI service unless you switch the AI assistant on.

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
