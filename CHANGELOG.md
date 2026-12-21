# Changelog

Every push builds and tests an APK. Releases are published by hand from `main`, on the
[Releases page](https://github.com/ManiraM-1/spacejump/releases).

## Hears you better · December 2026

- Asks the speech recognizer for up to five guesses per sentence and takes the one that is a
  known command or names an app on your phone ("Google Play", not "Google pay").
- On Android 13 and newer, tells the recognizer to expect your app names and the instant
  commands.
- The quick path only opens names that are apps on your phone; anything else goes to the AI.
- Opening an app while you're still talking only happens when the sentence starts with "open".
- When OpenRouter credits run low, it says so plainly instead of trying the backup model,
  which uses the same account. The log says when the backup model answers.
- More names for the recent apps screen's Clear all button, and the log lists what that screen
  showed when none matched.
- You can talk over it: words that aren't its own voice stop the voice and are heard.
- "Close everything" swipes the app cards away one by one when the phone has no Clear all
  button the screen reader can see, after the same countdown.
- "Did you…?" right after an instant command is answered about that command.
- The same reply isn't spoken twice, and an app that was just opened isn't opened again.
- A screen that hides its content, or one that stops changing, is handed back to you with a
  short spoken note, instead of waiting until it gives up. Payments still stop at your PIN.
- Common apps are also found by their other names, such as "Google Pay" for GPay.
- The AI also sees the recognizer's other guesses for what you just said, so it can pick the
  one that fits the screen ("scroll up" when it heard "scroll update"). Instant commands
  don't wait for this.
- With no internet, it switches to the phone's own offline speech recognizer, if the phone has
  one for your language, and tries online again every minute. Nothing extra is added to the app.

## Talks back, and stops going round in circles · December 2026

- Speaks its answers, its plan for longer tasks, and short notes on bigger steps. "Be quiet"
  and "talk to me" turn the voice off and on. It doesn't listen while it speaks.
- Typing replaces what a field already holds. Before, typing a name into a search box that
  already had it made the name twice, so nothing matched and it kept trying.
- Coming back to the exact same screen a third time ends the task, and the AI is told when
  it's been on a screen before and what didn't work there.
- Talks more like a chat: it can just answer questions, gives a short plan and sticks to it,
  and sees the full app list when you ask about your apps.
- Starting early while you're still talking only opens an app now. It no longer presses Back
  or Home on half a sentence.
- Listening goes back to restarting after each sentence, because the long listening session
  missed what was said on some phones. Speech errors are written to the session log.
- Waits 2.5 seconds for words after it hears a voice, instead of 1.5.
- Starting a call gets the countdown, like sending a message.

## Listens when interrupted, and faster · December 2026

- Stops before the next tap as soon as it hears your voice, and plans again from what you
  said. "Wait" pauses, "go on" carries on, "no" stops the current steps.
- Your newest sentence is marked for the AI as a correction of what came before.
- App names that speech gets slightly wrong still find the right app. When two apps fit, it
  asks which one instead of opening a different app.
- A tap that changes nothing is not repeated more than twice, and a task stops after three
  rounds where the screen doesn't change.
- Remembers the last three tasks for three minutes, so "close it" or "I asked you to…" make sense.
- Questions like "could you tell me what you searched for?" are answered without any moves.
- "Open X" and "open X and search for Y" run without the AI. Fewer AI rounds after typing,
  screenshots only when the screen's text isn't enough, shorter AI answers, and the connection
  to the AI is opened when the session starts.
- "Close it" closes the app in front. Replies are one short line without dashes.
- Time spent on a task no longer counts toward the 5-minute idle stop, and the pill warns 30
  seconds before it.

## Fixes from the first phone test · December 2026

- Calculator sums finish in one go: when the screen changes between key taps, each key is
  found again by its name instead of by an id that has gone out of date.
- Split screen checks the windows on screen instead of trusting Android's answer, and tries
  the "launch beside" route when the split shortcut is refused. It reads both halves once split.
- A sentence cut off on a word like "the" waits for the rest instead of asking what you meant.
- "What are you doing?" and "did you book?" are answered from what was done, not by opening apps.
- "Close everything" uses the recent apps screen's Clear all button, with the countdown.
- Faster rounds: shorter settle wait on busy screens, the model's pauses are capped, smaller
  screenshots, and each round's timing is written to the session log.
- The screen is read again for a moment right after an app opens, instead of failing at once.

## First public release · December 2026

- Voice-driven agent that reads the screen and taps, types, scrolls, opens apps, splits the
  screen, and goes back and home.
- Starts on safe steps while you're still talking.
- 3-second countdown with Cancel before anything that spends money, sends something, or
  deletes data.
- Quick commands: stop, home, back, scroll up, scroll down.
- Status pill at the top of the screen, and a session log in the app.
