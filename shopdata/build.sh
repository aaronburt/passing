#!/usr/bin/env bash
# Usage: build.sh <map.osm.pbf> <output dir> [extra shopdata flags]
# Needs osmium-tool and Go.
set -euo pipefail

map=$(realpath "$1")
mkdir -p "$2"
out=$(realpath "$2")
shift 2
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

osmium tags-filter "$map" nwr/shop nwr/amenity=pharmacy -o "$work/shops.osm.pbf"
osmium export "$work/shops.osm.pbf" --geometry-types=point,polygon \
  --add-unique-id=type_id -f geojsonseq -o "$work/shops.geojsonseq"
go run . -in "$work/shops.geojsonseq" -out "$out" "$@"
