#!/usr/bin/env bash
# Compile the same built-in demo for both editors, with no randomized project ID.
set -euo pipefail
for language in en ar; do
    (
        echo "const localStorage={lang:'$language'};"
        cat app/src/main/assets/music.js
        echo 'const preset=project(true);delete preset.id;console.log(JSON.stringify(preset));'
    ) | node > "$1/demo-$language.json"
done
