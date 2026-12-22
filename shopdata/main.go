// Command shopdata turns the output of `osmium export -f geojsonseq` into
// small static JSON tiles that a phone can download directly.
package main

import (
	"bufio"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"log"
	"math"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"
)

const (
	formatVersion = 1
	tileZoom      = 10 // OpenStreetMap zoom level, about 23 km across in the UK
	attribution   = "© OpenStreetMap contributors"
	licence       = "ODbL-1.0"
	licenceURL    = "https://www.openstreetmap.org/copyright"

	// The same shop is often mapped twice, as a point and as a building.
	duplicateMetres = 60
)

//go:embed brands.json
var brandsJSON []byte

// Shop is one shop. Field names are short because every byte is repeated
// hundreds of thousands of times.
type Shop struct {
	ID    string  `json:"id"`          // OSM object, e.g. n123 / w123 / r123
	Brand string  `json:"b"`           // stable key used to match lists, e.g. "tesco"
	Name  string  `json:"n"`           // name to show
	Lat   float64 `json:"lat"`         //
	Lon   float64 `json:"lon"`         //
	Kind  string  `json:"k,omitempty"` // OSM shop type, e.g. "supermarket"
}

type Tile struct {
	Attribution string `json:"attribution"`
	Licence     string `json:"licence"`
	Shops       []Shop `json:"shops"`
}

type TileInfo struct {
	Count int    `json:"count"`
	Hash  string `json:"hash"`
}

type Index struct {
	Version     int                 `json:"version"`
	Generated   string              `json:"generated"`
	Zoom        int                 `json:"zoom"`
	Attribution string              `json:"attribution"`
	Licence     string              `json:"licence"`
	LicenceURL  string              `json:"licenceUrl"`
	Shops       int                 `json:"shops"`
	Tiles       map[string]TileInfo `json:"tiles"`
}

type Brand struct {
	Key   string `json:"key"`
	Name  string `json:"name"`
	Count int    `json:"count"`
}

type feature struct {
	ID         string            `json:"id"`
	Properties map[string]string `json:"properties"`
	Geometry   struct {
		Type        string          `json:"type"`
		Coordinates json.RawMessage `json:"coordinates"`
	} `json:"geometry"`
}

func main() {
	in := flag.String("in", "-", "GeoJSON sequence from osmium export (- for stdin)")
	out := flag.String("out", "site", "output directory")
	minShops := flag.Int("min-shops", 0, "fail if fewer shops than this are found")
	require := flag.String("require", "", "comma separated brand keys that must be present")
	minBrand := flag.Int("min-brand", 3, "list a brand in brands.json once it has this many shops")
	flag.Parse()

	if err := run(*in, *out, *minShops, *require, *minBrand); err != nil {
		log.Fatal(err)
	}
}

func run(in, out string, minShops int, require string, minBrand int) error {
	var r io.Reader = os.Stdin
	if in != "-" {
		f, err := os.Open(in)
		if err != nil {
			return err
		}
		defer f.Close()
		r = f
	}
	names, err := loadBrands(brandsJSON)
	if err != nil {
		return err
	}
	shops, err := readShops(r, names)
	if err != nil {
		return err
	}
	before := len(shops)
	shops = dedupe(shops)
	brands := countBrands(shops, names, minBrand)

	// Check before writing anything: a broken download must not replace good data.
	if len(shops) < minShops {
		return fmt.Errorf("only %d shops found, expected at least %d", len(shops), minShops)
	}
	have := map[string]bool{}
	for _, s := range shops {
		have[s.Brand] = true
	}
	for _, k := range strings.Split(require, ",") {
		if k = strings.TrimSpace(k); k != "" && !have[k] {
			return fmt.Errorf("no %q shops found", k)
		}
	}

	idx, err := write(out, shops, brands)
	if err != nil {
		return err
	}
	log.Printf("%d shops (%d duplicates dropped), %d tiles, %d brands",
		len(shops), before-len(shops), len(idx.Tiles), len(brands))
	return nil
}

func readShops(r io.Reader, names brandNames) ([]Shop, error) {
	br := bufio.NewReaderSize(r, 1<<20)
	var shops []Shop
	for n := 1; ; n++ {
		line, readErr := br.ReadString('\n')
		// osmium can prefix each record with the RFC 8142 separator.
		if text := strings.Trim(line, "\x1e\r\n\t "); text != "" {
			var f feature
			if err := json.Unmarshal([]byte(text), &f); err != nil {
				return nil, fmt.Errorf("line %d: %w", n, err)
			}
			s, ok, err := toShop(f, names)
			if err != nil {
				return nil, fmt.Errorf("line %d (%s): %w", n, f.ID, err)
			}
			if ok {
				shops = append(shops, s)
			}
		}
		if errors.Is(readErr, io.EOF) {
			return shops, nil
		}
		if readErr != nil {
			return nil, readErr
		}
	}
}

func toShop(f feature, names brandNames) (Shop, bool, error) {
	p := f.Properties
	kind := p["shop"]
	switch kind {
	case "no", "vacant", "disused":
		return Shop{}, false, nil
	case "":
		if p["amenity"] != "pharmacy" {
			return Shop{}, false, nil
		}
		kind = "pharmacy"
	}
	label := p["brand"]
	if label == "" {
		label = p["name"]
	}
	key, _ := names.resolve(label)
	if key == "" {
		return Shop{}, false, nil // unnamed: nothing to match a list against
	}
	name := p["name"]
	if name == "" {
		name = label
	}
	lon, lat, err := centre(f.Geometry.Type, f.Geometry.Coordinates)
	if err != nil {
		return Shop{}, false, err
	}
	return Shop{ID: osmID(f.ID), Brand: key, Name: name,
		Lat: round5(lat), Lon: round5(lon), Kind: kind}, true, nil
}

// osmID undoes osmium's area numbering (a<2*way> or a<2*relation+1>).
func osmID(id string) string {
	var n int64
	if _, err := fmt.Sscanf(id, "a%d", &n); err != nil {
		return id
	}
	if n%2 == 0 {
		return fmt.Sprintf("w%d", n/2)
	}
	return fmt.Sprintf("r%d", (n-1)/2)
}

// centre returns the point itself, or the middle of the bounding box.
func centre(kind string, raw json.RawMessage) (lon, lat float64, err error) {
	var pts [][2]float64
	switch kind {
	case "Point":
		var p [2]float64
		err = json.Unmarshal(raw, &p)
		pts = append(pts, p)
	case "Polygon":
		var poly [][][2]float64
		err = json.Unmarshal(raw, &poly)
		for _, ring := range poly {
			pts = append(pts, ring...)
		}
	case "MultiPolygon":
		var multi [][][][2]float64
		err = json.Unmarshal(raw, &multi)
		for _, poly := range multi {
			for _, ring := range poly {
				pts = append(pts, ring...)
			}
		}
	default:
		return 0, 0, fmt.Errorf("unexpected geometry %q", kind)
	}
	if err != nil {
		return 0, 0, err
	}
	if len(pts) == 0 {
		return 0, 0, errors.New("empty geometry")
	}
	min, max := pts[0], pts[0]
	for _, p := range pts {
		for i := range p {
			min[i] = math.Min(min[i], p[i])
			max[i] = math.Max(max[i], p[i])
		}
	}
	return (min[0] + max[0]) / 2, (min[1] + max[1]) / 2, nil
}

// round5 keeps five decimals, about one metre.
func round5(v float64) float64 { return math.Round(v*1e5) / 1e5 }

func metres(a, b Shop) float64 {
	const perDegree = 111_320
	dy := (a.Lat - b.Lat) * perDegree
	dx := (a.Lon - b.Lon) * perDegree * math.Cos(a.Lat*math.Pi/180)
	return math.Hypot(dx, dy)
}

// dedupe drops shops of the same brand that sit on top of each other, and
// leaves the result in a stable order so unchanged tiles keep their hash.
func dedupe(shops []Shop) []Shop {
	sort.Slice(shops, func(i, j int) bool {
		a, b := shops[i], shops[j]
		if a.Brand != b.Brand {
			return a.Brand < b.Brand
		}
		if a.Lat != b.Lat {
			return a.Lat < b.Lat
		}
		if a.Lon != b.Lon {
			return a.Lon < b.Lon
		}
		return a.ID < b.ID
	})
	var kept []Shop
next:
	for _, s := range shops {
		for i := len(kept) - 1; i >= 0; i-- {
			k := kept[i]
			if k.Brand != s.Brand || (s.Lat-k.Lat)*111_320 > duplicateMetres {
				break // sorted by latitude, so nothing earlier can be closer
			}
			if metres(k, s) <= duplicateMetres {
				continue next
			}
		}
		kept = append(kept, s)
	}
	return kept
}

// tileKey returns "x/y" in the standard OpenStreetMap (slippy map) scheme.
// https://wiki.openstreetmap.org/wiki/Slippy_map_tilenames
func tileKey(lat, lon float64) string {
	const n = 1 << tileZoom
	rad := lat * math.Pi / 180
	x := int(math.Floor((lon + 180) / 360 * n))
	y := int(math.Floor((1 - math.Asinh(math.Tan(rad))/math.Pi) / 2 * n))
	return fmt.Sprintf("%d/%d", x, y)
}

func countBrands(shops []Shop, names brandNames, min int) []Brand {
	count := map[string]int{}
	label := map[string]map[string]int{}
	for _, s := range shops {
		count[s.Brand]++
		if label[s.Brand] == nil {
			label[s.Brand] = map[string]int{}
		}
		label[s.Brand][s.Name]++
	}
	brands := []Brand{}
	for key, n := range count {
		if n < min {
			continue
		}
		name := names.display[key]
		if name == "" { // not curated: use the most common spelling
			best := 0
			for l, c := range label[key] {
				if c > best || (c == best && l < name) {
					name, best = l, c
				}
			}
		}
		brands = append(brands, Brand{key, name, n})
	}
	sort.Slice(brands, func(i, j int) bool {
		if brands[i].Count != brands[j].Count {
			return brands[i].Count > brands[j].Count
		}
		return brands[i].Key < brands[j].Key
	})
	return brands
}

func write(out string, shops []Shop, brands []Brand) (Index, error) {
	idx := Index{Version: formatVersion, Generated: time.Now().UTC().Format(time.RFC3339),
		Zoom: tileZoom, Attribution: attribution, Licence: licence,
		LicenceURL: licenceURL, Shops: len(shops), Tiles: map[string]TileInfo{}}

	tiles := map[string][]Shop{}
	for _, s := range shops {
		k := tileKey(s.Lat, s.Lon)
		tiles[k] = append(tiles[k], s)
	}
	root := filepath.Join(out, "v1")
	// Clear old tiles, or a square that lost its last shop would linger.
	if err := os.RemoveAll(root); err != nil {
		return idx, err
	}
	if err := os.MkdirAll(filepath.Join(root, "tiles"), 0o755); err != nil {
		return idx, err
	}
	for k, list := range tiles {
		data, err := json.Marshal(Tile{attribution, licence, list})
		if err != nil {
			return idx, err
		}
		path := filepath.Join(root, "tiles", strconv.Itoa(tileZoom), filepath.FromSlash(k)+".json")
		if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
			return idx, err
		}
		if err := os.WriteFile(path, data, 0o644); err != nil {
			return idx, err
		}
		sum := sha256.Sum256(data)
		idx.Tiles[k] = TileInfo{len(list), hex.EncodeToString(sum[:6])}
	}
	for name, v := range map[string]any{
		"index.json": idx,
		"brands.json": map[string]any{
			"attribution": attribution, "licence": licence, "brands": brands},
	} {
		data, err := json.Marshal(v)
		if err != nil {
			return idx, err
		}
		if err := os.WriteFile(filepath.Join(root, name), data, 0o644); err != nil {
			return idx, err
		}
	}
	return idx, nil
}
