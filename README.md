# Libre Play Music

An open-source, browser-based music player for audio files stored in your own Google Drive. Libre Play Music creates a private `Libre Play Music` folder, plays tracks from that folder, and builds a lightweight radio queue from your own collection.

Existing music folders created by earlier versions are found automatically, so changing the app name does not strand an existing library.

## Run locally

1. Create a Google Cloud project, enable the Google Drive API, and configure the OAuth consent screen.
2. Create an OAuth 2.0 **Web application** client ID. Add the local origin you will use to its authorized JavaScript origins (for example, `http://localhost:8000`).
3. Put that client ID in `config.js` as the `googleClientId` value.
4. Serve this directory over localhost; for example, run `python3 -m http.server 8000` here and open `http://localhost:8000`.
5. Connect Drive and add audio files. Libre Play Music uploads them to its app folder in Drive.

Do not open `index.html` as a `file://` URL; Google OAuth requires a web origin. For public distribution, configure and verify the OAuth consent screen as required by Google for the Drive scope and your audience.

## Deploy free with GitHub Pages

In the repository settings, set **Pages → Build and deployment → Source** to **GitHub Actions**. The included workflow then publishes the static app whenever changes are pushed to `master`. After the first successful workflow run, the site will be available at `https://<owner>.github.io/<repository>/`.

Set `googleClientId` in `config.js` to a Google OAuth 2.0 web client ID, enable the Drive API in its Google Cloud project, and add the site's origin (for example, `https://<owner>.github.io`) to **Authorized JavaScript origins**. The client ID is public browser configuration; never publish a client secret.

For a GitHub Pages deployment, you can instead set a repository Actions variable named `GOOGLE_CLIENT_ID` to the public web client ID. The deploy workflow writes that value to `config.js` without storing it as a secret. If the variable is unset, the checked-in `config.js` value is used. Configure the variable at **Settings → Secrets and variables → Actions → Variables**.

### Configure Google Drive sign-in

For the hosted Libre Play Music site:

1. In Google Cloud Console, select the project that will own the OAuth client (or create one).
2. Under **APIs & Services → Library**, enable **Google Drive API**.
3. Configure the **OAuth consent screen** for your intended audience. If the app is in testing mode, add each account that will sign in as a test user.
4. Under **APIs & Services → Credentials**, create an **OAuth client ID** of type **Web application**.
5. Add `https://michael-mml.github.io` to **Authorized JavaScript origins**. Do not add a path such as `/libre-play-music/` to this origin.
6. Copy the client ID (ending in `.apps.googleusercontent.com`) into `config.js`:

   ```js
   window.APP_CONFIG = {
     googleClientId: "YOUR_WEB_CLIENT_ID.apps.googleusercontent.com"
   };
   ```

7. Commit and push the updated `config.js` to `master`, wait for the Pages deployment to succeed, then reload the site and connect Drive. The deploy workflow adds a unique version to the config script URL so browsers do not keep using a cached, empty config.

The client ID is intentionally public in this browser app. Do not put an OAuth client secret in `config.js` or GitHub Pages. Libre Play Music uses the Google Identity Services token model and the `drive.file` scope, so a client ID alone is not sufficient: the Drive API, consent screen, authorized origin, and (while testing) test-user access must also be set up. If the app displays a missing-client message after deployment, verify the deployed `config.js` and reload the site; each deployment uses a fresh config URL to avoid stale browser caches. If Google shows `origin_mismatch`, check the exact authorized JavaScript origin; for `http://localhost:8000`, add that exact local origin as well.

## Android Auto

The native companion in [`android/`](./android/) exposes Libre Play Music as a browsable Android Auto media source. Android Auto requires an installed Android media app; the GitHub Pages site alone cannot register as a car media source.

### Build and connect

1. Install JDK 17, Gradle 8.9, Android SDK Platform 35, and a device running Android 7.0 (API 24) or later.
2. In the same Google Cloud project used by the web app, enable Google Drive API and create an **Android** OAuth client for package `org.libreplaymusic.android`. Add the SHA-1 signing certificate fingerprint for the build you will install. For a local debug build, run `gradle :app:signingReport` from `android/` and use the debug variant's SHA-1.
3. In Google Auth Platform, keep the same app in testing while developing and add the Google account that will connect Drive under **Audience → Test users**. If sign-in shows `403 access_denied`, the selected account is not an approved tester for this OAuth app.
4. Build and install the debug app:

   ```sh
   cd android
   gradle :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

5. Open Libre Play Music on the phone and tap **Connect Google Drive**. After the library loads, open Libre Play Music from Android Auto's media apps.

The native app uses Google's Android `AuthorizationClient` and requests only `drive.file`; it contains no client secret. It looks in the `Libre Play Music` folder and falls back to the earlier `EchoDrive Music` folder, creating the current folder if neither exists. The short-lived access token stays in memory; after Android clears the app process, reopen the phone app and reconnect before browsing in the car. Android Auto receives only the browsable library and playback controls, not the phone setup screen.

The Android build is checked by the `Android build` workflow. Distribution through Google Play additionally requires Play app signing configuration and the corresponding SHA-1 on the Android OAuth client.

## Privacy and permissions

Libre Play Music requests only the Google Drive `drive.file` scope. It creates and uses its own folder and does not request access to the user's entire Drive. The access token is kept in memory and must be renewed after reloading the page. Audio is fetched to the browser for playback; this first version downloads a whole track into browser memory rather than streaming byte ranges.

The app has no server and makes no copy of the music library outside Google Drive. The Google OAuth client ID is public client configuration, not a secret. Never put a client secret in this browser app.

## Radio

Choose a seed track in Radio or use **Start radio** beside a library track. The queue ranks tracks using the artist and comma-separated genre metadata, likes, and recent play history. A filename formatted as `Artist - Title.ext` seeds artist and title automatically; optional upload tags can set an artist and genres for a batch. Dislikes are excluded from future queues. This is a personal recommendation queue, not a licensed or catalog-wide broadcast service.

## Development

Run tests with `npm test`. There are no runtime package dependencies; the app uses the browser APIs and Google's Identity Services.
