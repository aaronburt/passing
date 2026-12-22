# Passing

An Android app that brings up the right shopping list when you are near that shop.
No server and no Google Maps: shop locations come from OpenStreetMap.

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

Android 11 or newer. Each push that touches `android/` builds an APK: open the run under
**Actions > Build Android app** and download `passing.apk`.

These are debug builds, each signed with a fresh key, so uninstall the old one before
installing a newer one. That also clears your lists.

Google Play Services is used only for geofencing (`Geofences.kt`).

## Licence

Code: MIT. Shop data: © OpenStreetMap contributors, ODbL 1.0. The app must show that credit.
