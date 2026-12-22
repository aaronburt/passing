package main

import (
	"encoding/json"
	"fmt"
	"strings"
	"unicode"
)

// brandNames folds the many spellings of a chain into one key, so a "Tesco"
// list also matches Tesco Express and Tesco Extra.
type brandNames struct {
	alias   map[string]string // key of any spelling -> key of the chain
	display map[string]string // key of the chain -> name to show
}

func loadBrands(data []byte) (brandNames, error) {
	var raw map[string][]string
	if err := json.Unmarshal(data, &raw); err != nil {
		return brandNames{}, fmt.Errorf("brands.json: %w", err)
	}
	b := brandNames{map[string]string{}, map[string]string{}}
	for name, others := range raw {
		key := slug(name)
		b.display[key] = name
		for _, o := range append(others, name) {
			if prev, ok := b.alias[slug(o)]; ok && prev != key {
				return b, fmt.Errorf("brands.json: %q belongs to both %q and %q", o, prev, key)
			}
			b.alias[slug(o)] = key
		}
	}
	return b, nil
}

func (b brandNames) resolve(label string) (key string, known bool) {
	key = slug(label)
	if k, ok := b.alias[key]; ok {
		return k, true
	}
	return key, false
}

// slug: "Sainsbury's Local" -> "sainsburys-local", "M&S" -> "m-and-s".
func slug(s string) string {
	s = strings.NewReplacer("'", "", "’", "", "‘", "", "`", "", "&", " and ").Replace(strings.ToLower(s))
	return strings.Join(strings.FieldsFunc(s, func(r rune) bool {
		return !unicode.IsLetter(r) && !unicode.IsDigit(r) && !unicode.IsMark(r)
	}), "-")
}
