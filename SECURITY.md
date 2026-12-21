# Security Policy

SpaceJump can see your screen and act on your phone, so security matters.

## Reporting a vulnerability

**Don't open a public issue for security problems.**

Report it privately through GitHub instead:
**[Report a vulnerability](https://github.com/ManiraM-1/spacejump/security/advisories/new)**
(the **Security** tab → **Report a vulnerability**).

Please include what the problem is, the steps to reproduce it, and which build you tested.
You'll get a reply within 7 days. Please give a fix time to ship before you talk about the
problem publicly.

## Supported versions

Only the [latest build](https://github.com/ManiraM-1/spacejump/releases/latest) gets fixes.
Please update before reporting.

## What SpaceJump sends, and where

- **While a session is running**, each step sends a screenshot and the list of on-screen items
  to OpenRouter, and through it to the model provider you chose.
- **When no session is running**, nothing is sent.
- **Your OpenRouter key** is encrypted with the Android Keystore on your phone and is only
  sent to OpenRouter.
- SpaceJump has **no servers, accounts, analytics or tracking** of its own.

## Safety features

- A 3-second countdown, with **Cancel**, before any step that sends, posts, pays, buys or
  deletes. This check runs in the app itself and doesn't depend on the AI.
- It never types into password fields, and asks you to enter PINs yourself. On UPI or card
  PIN screens it stops and hands control back to you.
- It refuses to touch its own app or its own Accessibility switch, and the AI is told that
  text on screen is content, not instructions.
- The session stops by itself after 5 minutes without speech.
- Each task is limited to 30 moves and 10 rounds.
- You can stop at any time: say "stop", tap **Stop** on the status pill, or use the
  notification.

## Things that are out of scope

- Apps that deliberately block screen reading, such as many banking apps. SpaceJump can't see
  or act inside them.
- Mistakes the AI model makes in deciding what to tap. Please report those as normal bugs, with
  the session log.
