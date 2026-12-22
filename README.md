# Passing

An Android app that brings up the right shopping list when you are near that shop.
No server and no Google Maps: shop locations come from OpenStreetMap.

> **This app was built with AI, and reviewed and orchestrated by a human.**

<p>
  <img src="docs/screenshots/near.jpg" width="240" alt="The Tesco list at the top, marked You're here">
  <img src="docs/screenshots/picker.jpg" width="240" alt="Choosing which shop a list is for">
  <img src="docs/screenshots/add-shop.jpg" width="240" alt="Saving your own shop at your current location">
</p>
<p>
  <img src="docs/screenshots/dark.jpg" width="240" alt="Lists in the dark navy and yellow theme">
  <img src="docs/screenshots/settings.jpg" width="240" alt="Settings">
  <img src="docs/screenshots/privacy.jpg" width="240" alt="The privacy promise table">
</p>

- `android/` is the app
- `shopdata/` turns an OpenStreetMap extract into small JSON tiles
- `.github/workflows/shops.yml` does that weekly and publishes to GitHub Pages

## Setup

1. Settings > Pages > Source: **GitHub Actions**.
2. Actions > Update shop data > **Run workflow**.

## Files the phone downloads

Under `https://aaronburt.github.io/passing/v1/`:

| File | Contents |
| --- | --- |
| `index.json` | every tile, with its shop count and a hash |
| `brands.json` | chains with three or more shops, for the shop picker |
| `tiles/10/<x>/<y>.json` | shops in one map square |

Squares use [OpenStreetMap's own tile numbering](https://wiki.openstreetmap.org/wiki/Slippy_map_tilenames)
at zoom 10, about 23 km across in the UK. `index.json` keys them as `x/y`. Only fetch tiles listed in
`index.json`, and skip any whose hash has not changed.

In a tile, `b` is the brand key a list is matched on. Tesco Express and Tesco Extra
are both `tesco`; edit `shopdata/brands.json` to group other names.

## Build locally

    shopdata/build.sh united-kingdom-latest.osm.pbf site

Needs `osmium-tool` and Go.

## The app

Android 11 or newer. Lists, shops of your own and settings stay on the phone, apart from
Android's own backup.

Each push to `main` that touches `android/` publishes a signed APK under
[Releases](https://github.com/aaronburt/passing/releases), and **Settings > Check for update**
in the app finds it. Pull requests build a debug APK you can download from the run.

### Signing key

Releases need a key, made once. Keep the file and password safe: an update only installs over
the old app if it is signed with the same key.

    keytool -genkeypair -keystore passing.jks -storetype PKCS12 -alias passing -keyalg RSA -keysize 4096 -validity 10000 -dname CN=Passing

Turn it into text, with `base64 -w0 passing.jks`, or in PowerShell
`[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\passing.jks")) | Set-Clipboard`.
Under **Settings > Secrets and variables > Actions**, add it as `SIGNING_KEY` and the password
as `SIGNING_PASSWORD`. Then run **Build Android app** on `main`, or push a change.

A debug build can't be updated to a release. Uninstall it first, which clears its lists.

Google Play Services is used only for geofencing (`Geofences.kt`).

## Licence

Code: MIT. Shop data: © OpenStreetMap contributors, ODbL 1.0. The app must show that credit.
