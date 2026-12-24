# Security

No software is unhackable, and this app does not claim to be. This page says what it defends against, how that is checked, and what is left.

## What it defends against

| Attack | Defence |
| --- | --- |
| Someone on the network guesses the password | 12-character random password. A device is locked out after 5 wrong tries, for longer each time. After 30 wrong tries from everyone together, sharing stops. |
| Someone listens on the network | TLS 1.3 only. Sharing has no unencrypted or password-free mode. |
| Someone pretends to be the phone | The app shows its certificate's full fingerprint to compare. |
| A visitor reaches files outside the folder | Android grants the app that folder and nothing else. The server also refuses `..`, encoded and malformed paths. |
| A stolen session cookie | Works only from the address that signed in. Ends after 30 idle minutes, 12 hours, a password change or a stop. |
| Another website uses a visitor's session | Same-origin checks, `SameSite=Strict` and `__Host-` cookies, and a fixed host name, which also stops DNS rebinding. |
| A shared or uploaded file attacks visitors | Shared pages can't run scripts, unless the folder is served as a website, which is read-only. Uploads never replace files, and deceptive names are refused. |
| Malformed or ambiguous requests | A strict parser with one way to frame a body. |
| Slow or greedy clients | Limits on connections, header size and time. Strangers get one short deadline. |
| Sharing on the wrong network | Bound to one address, never mobile data, off when the network changes or the time is up. |
| Other apps on the phone | Each page has a private host name and a one-time link. The app hides overlays, blocks task hijacking, and exports only its two screens. |
| A page you open misbehaves | No internet unless allowed, no camera, microphone or location, and no access to other servers on the phone. |
| Someone copies the app's data | The private key and password are encrypted with a key held by Android's key store. Nothing is backed up. |

## How it is checked

Every push runs the server tests (path escapes, request forgery, lockout, protocol abuse, random junk), CodeQL's extended security rules, Android lint, a check of the APK's permissions, and a walk-through on Android 10 and 15 emulators.

For a longer fuzzing run, set the `fuzz` system property to the number of requests.

## What is left

- **The first visit.** If a visitor accepts the browser warning without comparing the fingerprint, an attacker between them and the phone could read everything, including the password.
- **Availability.** Someone on the network can fill the connection limit, or send 30 wrong passwords to stop sharing. They get no data that way.
- **A compromised phone, browser or visitor's computer.** Nothing in this app can protect against that.
- **Pages with the internet off** are blocked by the page's security policy and by the app, but WebRTC in a hostile page may still make network contact. Turn scripts off for pages you distrust.
- **Encryption modules.** The app uses the phone's own TLS and encryption. Whether those are FIPS-validated depends on the phone and its version.
- **No independent audit or penetration test** has been done.

## Before using it on a managed or government phone

Get approval from whoever manages the phone. Give them this file, the source and the build log, and sign releases with a key your organisation holds.

## Reporting a problem

Use **Security → Report a vulnerability** on GitHub if it is turned on, not a public issue.
