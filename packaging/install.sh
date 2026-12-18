#!/usr/bin/env bash
# Installs Wayfinder for the current user. From a source checkout it builds first (run again after
# changing the code); from a release archive it installs the app that ships next to this script.
# --release builds the optimised app that releases ship (takes several minutes).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
app="${WAYFINDER_APP:-$HOME/.local/opt/wayfinder}"
launcher="$HOME/.local/bin/wayfinder"
entry="$HOME/.local/share/applications/wayfinder.desktop"
icon="$HOME/.local/share/icons/hicolor/256x256/apps/wayfinder.png"

case "${1:-}" in
  "") task=createDistributable variant=main ;;
  --release) task=createReleaseDistributable variant=main-release ;;
  *) echo "Usage: $0 [--release]" >&2; exit 2 ;;
esac

if [ -d "$here/wayfinder" ]; then
  built="$here/wayfinder"
else
  (cd "$here/.." && ./gradlew ":app:$task")
  built="$here/../app/build/compose/binaries/$variant/app/wayfinder"
fi

mkdir -p "$(dirname "$app")" "$(dirname "$launcher")" "$(dirname "$entry")"
rm -rf "$app"
cp -r "$built" "$app"
install -Dm644 "$here/wayfinder.png" "$icon"

# Java's ahead-of-time cache: a short training run records what startup loads, so later launches
# skip that work. It must be made from the installed copy, which must not change afterwards.
build_aot_cache() {
  local cfg="$app/lib/app/wayfinder.cfg" cache="$app/lib/app/wayfinder.aot"
  local work tree plain i
  work="$(mktemp -d)"
  tree="$work/files"
  plain="$(cat "$cfg")"
  mkdir -p "$tree/Folder one" "$tree/Folder two"
  for i in 1 2 3 4 5 6; do cp "$here/wayfinder.png" "$tree/Picture $i.png"; done
  echo "Wayfinder" > "$tree/Notes.txt"
  # Enough files to scroll, so the training records the list and grid scrolling code.
  for i in $(seq 1 300); do : > "$tree/File $i.txt"; done
  if command -v ffmpeg >/dev/null; then
    ffmpeg -loglevel error -f lavfi -i testsrc=duration=1:size=320x240:rate=10 "$tree/Video.mp4" || true
  fi
  # Runs the installed launcher once with extra Java options.
  run_with() {
    { printf '%s\n' "$plain"; printf 'java-options=%s\n' "$@"; } > "$cfg"
    _JAVA_AWT_WM_NONREPARENTING=1 timeout 120 "$app/bin/wayfinder" "$tree" > "$work/log" 2>&1
  }
  local started=$SECONDS
  echo "Optimising startup: a Wayfinder window will open and close by itself."
  if run_with -XX:AOTMode=record "-XX:AOTConfiguration=$work/aot.conf" -Dwayfinder.training=true \
        "-Dwayfinder.configDir=$work/config" "-Dwayfinder.cacheDir=$work/cache" "-Dwayfinder.dataDir=$work/data" \
      && run_with -XX:AOTMode=create "-XX:AOTConfiguration=$work/aot.conf" "-XX:AOTCache=$cache" \
      && [ -s "$cache" ]; then
    { printf '%s\n' "$plain"; echo 'java-options=-XX:AOTCache=$APPDIR/wayfinder.aot'; } > "$cfg"
  else
    printf '%s\n' "$plain" > "$cfg"
    rm -f "$cache"
    cp "$work/log" "$app/aot-training.log"
    echo "Startup optimisation FAILED; Wayfinder is installed without it and will start slowly."
    echo "Full log: $app/aot-training.log. Last lines:"
    tail -n 15 "$work/log"
  fi
  echo "Startup optimisation took $((SECONDS - started)) s."
  rm -rf "$work"
}
build_aot_cache

cat > "$launcher" <<LAUNCHER
#!/bin/sh
# Hyprland and other non-reparenting window managers need this set before Java starts.
export _JAVA_AWT_WM_NONREPARENTING=1
exec "$app/bin/wayfinder" "\$@"
LAUNCHER
chmod +x "$launcher"

cat > "$entry" <<DESKTOP
[Desktop Entry]
Type=Application
Name=Wayfinder
Comment=File manager
Exec="$launcher" %U
Icon=wayfinder
# The window's class, so docks and task switchers find this entry and its icon.
StartupWMClass=wayfinder
Terminal=false
Categories=System;FileTools;FileManager;
MimeType=inode/directory;
DESKTOP

echo "Installed. Start it with: wayfinder"
