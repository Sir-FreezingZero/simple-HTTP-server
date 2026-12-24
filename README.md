# Simple HTTP Server for Android

A small web server for your phone. No ads, no tracking, no third-party libraries, no storage permission.

| Tab | What it does |
| --- | --- |
| **Web Serve** | Runs HTML pages on the phone. Tap an `.html` file in a file manager and choose **Run page**. |
| **File Sharing** | Lets other devices on your network open one folder in a browser. |
| **Log** | Shows every request: who asked, for what, and what they got. |

Needs Android 8.0 or later.

## Install

Open the latest run under **Actions → Build**, download `simple-http-server-apk`, unzip it and open the APK on the phone.

Builds are signed with a throwaway key unless you add your own, and Android refuses to update an app signed with a different key. To be able to update without uninstalling first, make a key once:

```sh
keytool -genkeypair -keystore release.jks -alias app -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks
```

Then add the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Never commit the key itself.

## Web Serve

A file manager hands over only the file you tapped, not the folder around it. If a page needs its own styles, scripts or images, the app offers **Allow folder**. Pages in folders you have allowed load everything from then on.

Pages run on a real `http://127.0.0.1` address, so modules, `fetch` and saved data work as they do on a website. **Browser** opens the same page in your usual browser.

## File Sharing

Choose a folder, press **Start**, and open the address on another device, or scan the QR code. Visitors can browse, filter, sort, stream video, and download files or whole folders as ZIP.

Uploading, renaming and deleting are off until you turn them on. **Serve as website** shows `index.html` and runs scripts instead of listing files.

Scripts work too: `curl -k -u :PASSWORD -T photo.jpg https://PHONE:8443/`

Since version 11, Android does not let any app pick the whole storage or the Download folder itself. Pick, or make, a folder inside.

### The browser warning

The phone makes its own certificate, so browsers warn the first time. To be sure you have reached your phone and not someone in between, compare the certificate's SHA-256 fingerprint in the browser with the one in the app.

## Security

- Password and HTTPS (TLS 1.2 or 1.3) are on by default. Five wrong passwords lock that device out, for longer each time.
- Only the picked folder can be reached. Android enforces this, and the server also refuses `..` and encoded variants.
- Listens on one network address, never on mobile data. Stops when the network changes, and after an hour unless you choose otherwise.
- Other websites cannot use a signed-in visitor's session, and DNS rebinding is blocked.
- Shared HTML files cannot run scripts unless **Serve as website** is on, which also makes the folder read-only.
- Pages in Web Serve are reachable only from this phone and only through a one-time link from the app.
- Limits on connections, header size and time stop slow or greedy clients.

What it does not do: hide that a server is running, protect you after you turn the password or HTTPS off, or make it safe to forward the port to the internet. Use it on networks you trust.

## Build

```sh
./gradlew assembleRelease            # app/build/outputs/apk/release
./gradlew testReleaseUnitTest        # server tests, no phone needed
./gradlew connectedDebugAndroidTest  # full walk-through on an emulator
```

The server is in `app/src/main/java/.../core` and uses only plain Java. The rest of the app is around it.
