<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.webp">
    <img src="docs/images/banner-light.webp" width="100%" alt="Passing: the right shopping list, right when you're near the shop">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/aaronburt/passing/releases/latest"><img src="https://img.shields.io/github/v/release/aaronburt/passing?style=for-the-badge&label=Release&labelColor=17204F&color=FFD83D" alt="Latest release"></a>
  <a href="https://github.com/aaronburt/passing/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/aaronburt/passing/android.yml?branch=main&style=for-the-badge&label=Build&labelColor=17204F&logo=githubactions&logoColor=white" alt="Build status"></a>
  <a href="#install"><img src="https://img.shields.io/badge/Android-11%2B-FFD83D?style=for-the-badge&labelColor=17204F&logo=android&logoColor=white" alt="Android 11 or newer"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/Licence-MIT-FFD83D?style=for-the-badge&labelColor=17204F" alt="MIT licence"></a>
  <br>
  <img src="https://img.shields.io/badge/Kotlin-17204F?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack_Compose-17204F?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Material_You-17204F?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material You">
  <a href="https://www.openstreetmap.org/copyright"><img src="https://img.shields.io/badge/OpenStreetMap-17204F?style=for-the-badge&logo=openstreetmap&logoColor=white" alt="OpenStreetMap"></a>
</p>

<p align="center">
  Make a list for a shop. Walk past any branch, and Passing tells you what you need from it.<br>
  UK shops, no account, no ads, no tracking.
</p>

<p align="center">
  <a href="https://github.com/aaronburt/passing/releases/latest/download/passing.apk"><img src="docs/images/download.webp" height="56" alt="Download for Android"></a>
</p>

> [!IMPORTANT]
> **This app was built with AI, and reviewed and orchestrated by a human.**

## How it works

<table>
  <tr>
    <td align="center" width="33%"><h3>1. Pick a shop</h3></td>
    <td align="center" width="33%"><h3>2. Write your list</h3></td>
    <td align="center" width="33%"><h3>3. Get told when you're near</h3></td>
  </tr>
  <tr>
    <td align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/picker-dark.webp"><img src="docs/images/picker-light.webp" width="240" alt="Choosing a shop from a searchable list"></picture></td>
    <td align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/near-dark.webp"><img src="docs/images/near-light.webp" width="240" alt="A Tesco list marked Closest, above lists for other shops with their distances"></picture></td>
    <td align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/alert-dark.webp"><img src="docs/images/alert-light.webp" width="240" alt="A notification saying You're near Tesco, with what to get"></picture></td>
  </tr>
  <tr>
    <td align="center">One list covers every branch of the chain.</td>
    <td align="center">The closest shop is always at the top.</td>
    <td align="center">Alerts work with the app closed.</td>
  </tr>
</table>

## More to it

<table>
  <tr>
    <td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/add-shop-dark.webp"><img src="docs/images/add-shop-light.webp" width="240" alt="Saving your own shop at your current location"></picture></td>
    <td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/settings-dark.webp"><img src="docs/images/settings-light.webp" width="240" alt="Settings, with theme choices, your own shops and the privacy promise"></picture></td>
    <td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/deleted-dark.webp"><img src="docs/images/deleted-light.webp" width="240" alt="Recently deleted things, each with a Restore button"></picture></td>
  </tr>
  <tr>
    <td align="center"><b>Add your own shops</b><br>Stand at the village butcher and save the spot.</td>
    <td align="center"><b>Make it yours</b><br>Light, dark, your wallpaper's colours, or navy and yellow.</td>
    <td align="center"><b>Undo for a day</b><br>Deleted things can be restored for 24 hours.</td>
  </tr>
</table>

## Privacy promise

| Does Passing | |
| :--- | :---: |
| Need an account | ❌ |
| Show ads | ❌ |
| Track you | ❌ |
| Send us your location or lists (we don't have a server) | ❌ |
| Save your lists on your phone | ✅ |

### Who it connects to

| | What for | What they see |
| --- | --- | --- |
| **GitHub** | Downloads the shops near you, and new versions of the app | Which part of the country you're in |
| **OpenStreetMap** | Downloads the map at the top of your lists | Which streets are on your map |
| **Google** | Runs the alerts, and backs up your lists if Android backup is on | Your backup, and your location if it's on for Google |

They all see your IP address, like any website you visit.

## Install

1. On an Android 11 or newer phone, [download `passing.apk`](https://github.com/aaronburt/passing/releases/latest/download/passing.apk).
2. Open it, and let your browser install apps if Android asks.
3. Allow location "all the time", so alerts work with the app closed.

For new versions, use **Settings > Check for update** in the app.

## Under the bonnet

```mermaid
flowchart LR
  osm[(OpenStreetMap<br>UK extract)] -->|every week| action[GitHub Actions<br>shopdata]
  action --> pages[GitHub Pages<br>small JSON tiles]
  pages -->|tiles around you| app[Passing<br>on your phone]
  app --> fence{{Within 150 m<br>of a shop?}}
  fence --> alert([You're near Tesco])
```

There is no server and no Google Maps. The phone downloads the map squares around it, finds the
shops you have lists for, and asks Android to watch the closest ones.

| Folder | What's in it |
| --- | --- |
| [`android/`](android) | the app |
| [`shopdata/`](shopdata) | turns an OpenStreetMap extract into small JSON tiles |
| [`.github/workflows/`](.github/workflows) | builds the app, and refreshes the shops weekly |

<details>
<summary><b>Set up your own copy</b></summary>

1. Settings > Pages > Source: **GitHub Actions**.
2. Actions > Update shop data > **Run workflow**.

To build the shop data on your own computer, with `osmium-tool` and Go installed:

```sh
shopdata/build.sh united-kingdom-latest.osm.pbf site
```

Each push to `main` that touches `android/` publishes a signed APK under
[Releases](https://github.com/aaronburt/passing/releases). Pull requests build a debug APK you can
download from the run. A debug build can't be updated to a release: uninstall it first, which clears
its lists.

</details>

<details>
<summary><b>Files the phone downloads</b></summary>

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

</details>

<details>
<summary><b>Signing key for releases</b></summary>

Keep the file and password safe: an update only installs over the old app if it is signed with the
same key.

```sh
keytool -genkeypair -keystore passing.jks -storetype PKCS12 -alias passing -keyalg RSA -keysize 4096 -validity 10000 -dname CN=Passing
```

Turn it into text with `base64 -w0 passing.jks`, or in PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\passing.jks")) | Set-Clipboard
```

Under **Settings > Secrets and variables > Actions**, add it as `SIGNING_KEY` and the password as
`SIGNING_PASSWORD`. Then run **Build Android app** on `main`, or push a change.

</details>

## Licence

Code: [MIT](LICENSE). Shop data and map: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright),
[ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). The app must show that credit.
