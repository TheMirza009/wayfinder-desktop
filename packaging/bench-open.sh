#!/usr/bin/env bash
# Times opening an image: Enter in Wayfinder and in Dolphin until the viewer's window is mapped,
# then the launch commands on their own. Hyprland (Lua config) with GNOME Loupe as the viewer.
# Usage: packaging/bench-open.sh
#   WAYFINDER_BIN=<path> measures another build (default: the installed one). RUNS=<n> (default 5).
# It opens and focuses windows: leave the keyboard and mouse alone while it runs.
# Wayfinder runs with throwaway folders. No file-type default or app setting is changed.
set -euo pipefail

runs="${RUNS:-5}"
bin="${WAYFINDER_BIN:-$HOME/.local/opt/wayfinder/bin/wayfinder}"
# Loupe's window class depends on how it was launched.
viewer_class='(org\.gnome\.Loupe|loupe)'

fail() { echo "$*" >&2; exit 1; }
[ -n "${HYPRLAND_INSTANCE_SIGNATURE:-}" ] || fail "Hyprland is not running."
for tool in hyprctl socat jq ffmpeg gio gdbus dolphin loupe; do
  command -v "$tool" >/dev/null || fail "Missing: $tool"
done
[ -x "$bin" ] || fail "Not found: $bin (run packaging/install.sh)"
# Cold runs kill the viewer, so none of your own windows may be open.
pgrep -x loupe >/dev/null && fail "Close all Loupe windows first (and wait for it to exit)."
pgrep -x dolphin >/dev/null && fail "Close all Dolphin windows first."

work="$(mktemp -d /tmp/wayfinder-open.XXXXXX)"
folder="$work/pictures"
mkdir -p "$folder" "$work/config"
image="$folder/test.jpg"
ffmpeg -loglevel error -f lavfi -i testsrc2=size=6000x4000 -frames:v 1 "$image"

app_pid=""
events_pid=""
cleanup() {
  [ -n "$events_pid" ] && kill "$events_pid" 2>/dev/null || true
  [ -n "$app_pid" ] && kill $(tree "$app_pid") 2>/dev/null || true
  pkill -x loupe 2>/dev/null || true
  rm -rf "$work"
}
trap cleanup EXIT

tree() { echo "$1"; local c; for c in $(pgrep -P "$1" 2>/dev/null); do tree "$c"; done; }
median() { sort -n | awk '{a[NR] = $1} END {if (NR) print a[int((NR + 1) / 2)]; else print "-"}'; }
dispatch() { [ "$(hyprctl dispatch "$1")" = ok ] || fail "hyprctl dispatch failed: $1"; }
focus_window() { dispatch "hl.dsp.focus({ window = \"address:$1\" })"; sleep 0.3; }
close_window() { dispatch "hl.dsp.window.close({ window = \"address:$1\" })"; }

window_of() { # the address of the first mapped window of process $1 or its children
  local p
  for p in $(tree "$1"); do
    hyprctl clients -j | jq -er --argjson p "$p" 'first(.[] | select(.pid == $p and .mapped) | .address)' 2>/dev/null && return 0
  done
  return 1
}

# Runs "$@" and prints "<ms> <focused: yes|no>" for the viewer window it causes, then closes that window.
time_viewer() {
  : >"$work/events"
  socat -u "UNIX-CONNECT:$XDG_RUNTIME_DIR/hypr/$HYPRLAND_INSTANCE_SIGNATURE/.socket2.sock" - >"$work/events" 2>/dev/null &
  events_pid=$!
  sleep 0.1
  local start address="" ms focused=no
  start=$(date +%s%N)
  "$@" >/dev/null 2>&1 &
  for _ in $(seq 2000); do
    address=$(sed -nE "s/^openwindow>>([0-9a-f]+),[^,]*,$viewer_class,.*/\1/p" "$work/events" | head -n 1)
    [ -n "$address" ] && break
    sleep 0.005
  done
  ms=$(( ($(date +%s%N) - start) / 1000000 ))
  kill "$events_pid" 2>/dev/null || true
  events_pid=""
  if [ -z "$address" ]; then
    echo "No viewer window within 10 s after: $*" >&2
    echo "Focused window: $(hyprctl activewindow -j | jq -c '{class, title, pid, xwayland, size}')" >&2
    echo "Loupe processes: $(pgrep -a -x loupe || echo none)" >&2
    echo "Windows opened meanwhile: $(grep '^openwindow>>' "$work/events" || echo none)" >&2
    [ -s "$work/app.log" ] && { echo "App log:" >&2; grep -v '^WARNING' "$work/app.log" | tail -n 15 >&2; }
    exit 1
  fi
  sleep 0.3
  [ "$(hyprctl activewindow -j | jq -r .address)" = "0x$address" ] && focused=yes
  close_window "0x$address"
  sleep 1
  echo "$ms $focused"
}

# Keys go through Hyprland: wtype's keys don't reach XWayland apps such as Wayfinder.
send_key() { dispatch "hl.dsp.send_shortcut({ mods = \"\", key = \"$1\", window = \"address:$app_window\" })"; }
press_enter() { send_key Return; }
# Focuses an app window and selects its only file, outside the timed part.
select_file() { focus_window "$1"; send_key Down; sleep 0.3; }

# series <label> <cold|warm> <window to focus, or -> <command...>
series() {
  local label="$1" mode="$2" window="$3" run result
  shift 3
  : >"$work/ms"
  local focused=0
  for run in $(seq 0 "$runs"); do # run 0 warms the page cache
    if [ "$mode" = cold ]; then
      pkill -x loupe 2>/dev/null || true
      while pgrep -x loupe >/dev/null; do sleep 0.1; done
    fi
    [ "$window" = - ] || select_file "$window"
    result=$(time_viewer "$@")
    [ "$run" = 0 ] && continue
    echo "${result% *}" >>"$work/ms"
    [ "${result#* }" = yes ] && focused=$((focused + 1))
  done
  echo "$label, $mode: $(median <"$work/ms") ms, viewer focused $focused/$runs"
}

# start_app <command...>: sets app_pid and app_window
start_app() {
  "$@" >"$work/app.log" 2>&1 &
  app_pid=$!
  app_window=""
  for _ in $(seq 100); do
    app_window=$(window_of "$app_pid") && break
    sleep 0.1
  done
  [ -n "$app_window" ] || fail "No window from: $*"
  sleep 5
}

stop_app() {
  kill $(tree "$app_pid") 2>/dev/null || true
  wait "$app_pid" 2>/dev/null || true
  app_pid=""
  sleep 1
}

opts="-Dwayfinder.trace=true -Dwayfinder.configDir=$work/config -Dwayfinder.cacheDir=$work/cache -Dwayfinder.dataDir=$work/data"
for token in normal stale; do
  extra=()
  [ "$token" = stale ] && extra=(XDG_ACTIVATION_TOKEN=stale DESKTOP_STARTUP_ID=stale)
  start_app env _JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS="$opts" "${extra[@]}" "$bin" "$folder"
  series "Wayfinder ($token token)" cold "$app_window" press_enter
  series "Wayfinder ($token token)" warm "$app_window" press_enter
  echo "Wayfinder's own part (ms after JVM start):"
  grep '^trace: open ' "$work/app.log" | head -n 6 || true
  stop_app
done

start_app dolphin --new-window "$folder"
series Dolphin cold "$app_window" press_enter
select_file "$app_window"
press_enter
sleep 3
echo "Loupe as started by Dolphin: $(pgrep -a -x loupe || echo not running)"
pkill -x loupe 2>/dev/null || true
sleep 1
series Dolphin warm "$app_window" press_enter
close_window "$app_window"
stop_app

echo "== Launch commands alone"
for mode in cold warm; do
  series "(a) xdg-open" $mode - xdg-open "$image"
  series "(b) gio open" $mode - gio open "$image"
  series "(c) direct exec" $mode - loupe "$image"
  series "(d) D-Bus Open" $mode - gdbus call --session --dest org.gnome.Loupe --object-path /org/gnome/Loupe \
    --method org.freedesktop.Application.Open "['file://$image']" "{}"
done
