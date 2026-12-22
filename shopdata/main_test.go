package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

const sample = "\x1e" + `{"type":"Feature","id":"n1","geometry":{"type":"Point","coordinates":[-0.1001,51.5001]},"properties":{"shop":"convenience","brand":"Tesco Express","name":"Tesco Express"}}
{"type":"Feature","id":"a4","geometry":{"type":"MultiPolygon","coordinates":[[[[-0.1002,51.5000],[-0.1000,51.5000],[-0.1000,51.5002],[-0.1002,51.5002],[-0.1002,51.5000]]]]},"properties":{"shop":"supermarket","name":"Tesco"}}
{"type":"Feature","id":"n3","geometry":{"type":"Point","coordinates":[0.1,51.5]},"properties":{"shop":"supermarket","brand":"ALDI"}}
{"type":"Feature","id":"n4","geometry":{"type":"Point","coordinates":[0.1,51.5]},"properties":{"shop":"vacant","name":"Old Shop"}}
{"type":"Feature","id":"n5","geometry":{"type":"Point","coordinates":[0.1,51.5]},"properties":{"shop":"florist"}}
{"type":"Feature","id":"n6","geometry":{"type":"Point","coordinates":[0.1,51.6]},"properties":{"amenity":"pharmacy","name":"Boots Pharmacy"}}
{"type":"Feature","id":"n7","geometry":{"type":"Point","coordinates":[-0.1101,51.5001]},"properties":{"shop":"supermarket","brand":"Tesco","name":"Tesco Extra"}}
`

func TestPipeline(t *testing.T) {
	dir := t.TempDir()
	in, out := filepath.Join(dir, "in"), filepath.Join(dir, "site")
	if err := os.WriteFile(in, []byte(sample), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := run(in, out, 4, "tesco,aldi", 1); err != nil {
		t.Fatal(err)
	}
	var idx Index
	read(t, filepath.Join(out, "v1/index.json"), &idx)
	// Two Tescos (the building and point are one shop), one Aldi, one Boots.
	if idx.Shops != 4 || idx.Tiles["511/340"].Count != 2 || idx.Tiles["512/340"].Count != 2 {
		t.Fatalf("unexpected index: %+v", idx)
	}
	var tile Tile
	read(t, filepath.Join(out, "v1/tiles/10/511/340.json"), &tile)
	for _, s := range tile.Shops {
		if s.Brand != "tesco" {
			t.Errorf("brand = %q, want tesco", s.Brand)
		}
	}
	first := idx.Tiles["511/340"].Hash
	if err := run(in, out, 0, "", 1); err != nil {
		t.Fatal(err)
	}
	read(t, filepath.Join(out, "v1/index.json"), &idx)
	if idx.Tiles["511/340"].Hash != first {
		t.Error("same input gave a different hash")
	}
}

func TestBadDataLeavesOldFilesAlone(t *testing.T) {
	dir := t.TempDir()
	in, out := filepath.Join(dir, "in"), filepath.Join(dir, "site")
	os.WriteFile(in, []byte(sample), 0o644)
	if err := run(in, out, 0, "", 1); err != nil {
		t.Fatal(err)
	}
	if run(in, out, 1000, "", 1) == nil {
		t.Error("too few shops should fail")
	}
	if run(in, out, 0, "lidl", 1) == nil {
		t.Error("missing brand should fail")
	}
	os.WriteFile(in, []byte(sample+`{"type":"Fea`), 0o644)
	if run(in, out, 0, "", 1) == nil {
		t.Error("truncated input should fail")
	}
	if _, err := os.Stat(filepath.Join(out, "v1/tiles/10/511/340.json")); err != nil {
		t.Error(err)
	}
}

func TestBrandSpellings(t *testing.T) {
	b, err := loadBrands(brandsJSON)
	if err != nil {
		t.Fatal(err)
	}
	for in, want := range map[string]string{
		"Tesco Express": "tesco", "ALDI": "aldi", "Sainsbury’s Local": "sainsburys",
		"M&S Simply Food": "marks-and-spencer", "The Co-operative Food": "co-op",
		"Smith & Sons": "smith-and-sons", "  ": "",
	} {
		if got, _ := b.resolve(in); got != want {
			t.Errorf("resolve(%q) = %q, want %q", in, got, want)
		}
	}
}

func TestOSMID(t *testing.T) {
	for in, want := range map[string]string{"n5": "n5", "a10": "w5", "a11": "r5"} {
		if got := osmID(in); got != want {
			t.Errorf("osmID(%q) = %q, want %q", in, got, want)
		}
	}
}

func read(t *testing.T, path string, v any) {
	t.Helper()
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if err := json.NewDecoder(strings.NewReader(string(data))).Decode(v); err != nil {
		t.Fatal(err)
	}
}

func TestTileKey(t *testing.T) {
	for want, at := range map[string][2]float64{
		"512/511": {0.1, 0.1}, "511/512": {-0.1, -0.1}, "511/340": {51.5074, -0.1278},
	} {
		if got := tileKey(at[0], at[1]); got != want {
			t.Errorf("tileKey(%v) = %s, want %s", at, got, want)
		}
	}
}
