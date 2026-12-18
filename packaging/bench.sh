#!/usr/bin/env bash
# Launch benchmark for Wayfinder and Dolphin on Hyprland: window time, idle CPU and memory.
# Usage: packaging/bench.sh wayfinder|dolphin [--jfr]
#   WAYFINDER_BIN=<path> measures another build (default: the installed one).
#   FOLDER=<path> opens another folder (default: ~/Downloads).
#   SETTLE_S=<seconds> waits longer before measuring idle CPU and memory (default 15).
#   BLUR=1 gives focus back to the window that had it 10 s after the window appears (adds 10 s).
#   LOW_MEMORY=1 turns on Lower memory mode in the throwaway settings (Wayfinder only).
# Wayfinder runs with throwaway folders holding a copy of your settings. Nothing in your
# configuration or file-type defaults is changed.
set -euo pipefail

app="${1:-}"
folder="${FOLDER:-$HOME/Downloads}"
runs="${RUNS:-5}"
bin="${WAYFINDER_BIN:-$HOME/.local/opt/wayfinder/bin/wayfinder}"
case "$app" in
  wayfinder) [ -x "$bin" ] || { echo "Not found: $bin (run packaging/install.sh)"; exit 1; } ;;
  dolphin) pgrep -x dolphin >/dev/null && { echo "Close all Dolphin windows first."; exit 1; } ;;
  *) echo "Usage: $0 wayfinder|dolphin [--jfr]"; exit 1 ;;
esac

work="$(mktemp -d /tmp/wayfinder-bench.XXXXXX)"
pid=""
trap '[ -n "$pid" ] && kill $(tree "$pid") 2>/dev/null; rm -rf "$work"/config "$work"/cache "$work"/data "$work"/log' EXIT
mkdir -p "$work/config"
cp "${XDG_CONFIG_HOME:-$HOME/.config}/wayfinder/settings.json" "$work/config/" 2>/dev/null || true
if [ -n "${LOW_MEMORY:-}" ]; then
  f="$work/config/settings.json"; [ -s "$f" ] || echo '{}' >"$f"
  jq '.lowMemory = true' "$f" >"$f.new" && mv "$f.new" "$f"
fi

tree() { echo "$1"; local c; for c in $(pgrep -P "$1" 2>/dev/null); do tree "$c"; done; }
cpu_ticks() { local t=0 p; for p in $(tree "$pid"); do t=$((t + $(awk '{print $14 + $15}' "/proc/$p/stat" 2>/dev/null || echo 0))); done; echo "$t"; }
rss_mb() { local t=0 p; for p in $(tree "$pid"); do t=$((t + $(awk '/^VmRSS/ {print $2}' "/proc/$p/status" 2>/dev/null || echo 0))); done; echo $((t / 1024)); }
window_shown() { local p; for p in $(tree "$pid"); do hyprctl clients -j | jq -e --argjson p "$p" 'any(.[]; .pid == $p and .mapped)' >/dev/null && return 0; done; return 1; }
pss_mb() { local t=0 p; for p in $(tree "$pid"); do t=$((t + $(awk '/^Pss:/ {print $2}' "/proc/$p/smaps_rollup" 2>/dev/null || echo 0))); done; echo $((t / 1024)); }
median() { sort -n | awk '{a[NR] = $1} END {if (NR) print a[int((NR + 1) / 2)]; else print "-"}'; }

launch() {
  if [ "$app" = wayfinder ]; then
    local opts="-Dwayfinder.trace=true -Dwayfinder.configDir=$work/config -Dwayfinder.cacheDir=$work/cache -Dwayfinder.dataDir=$work/data"
    [ -n "${jfr:-}" ] && opts="$opts -XX:StartFlightRecording=filename=$work/wayfinder-$1.jfr,settings=profile"
    _JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS="$opts" "$bin" "$folder" >"$work/log" 2>&1 &
  else
    dolphin --new-window "$folder" >"$work/log" 2>&1 &
  fi
  pid=$!
}

[ "${2:-}" = --jfr ] && jfr=1
: >"$work/m1"; : >"$work/m6"; : >"$work/m7"; : >"$work/m8"; : >"$work/trace"
hz="$(getconf CLK_TCK)"
for run in $(seq 0 "$runs"); do
  start=$(date +%s%N)
  launch "$run"
  prev=""; [ -n "${BLUR:-}" ] && prev="$(hyprctl activewindow -j | jq -r '.address // empty')"
  shown=""
  for _ in $(seq 600); do
    if window_shown; then shown=$(( ($(date +%s%N) - start) / 1000000 )); break; fi
    sleep 0.01
  done
  # Give focus back to the window that had it (the terminal), once start-up work is done.
  if [ -n "$prev" ]; then sleep 10; hyprctl dispatch "hl.dsp.focus({ window = \"address:$prev\" })" >/dev/null; fi
  sleep "${SETTLE_S:-15}"
  before=$(cpu_ticks); sleep 10; idle=$(( ($(cpu_ticks) - before) * 1000 / hz ))
  mem=$(rss_mb)
  pss=$(pss_mb)
  returns=$(grep -c '^trace: memory returned' "$work/log" || true)
  kill $(tree "$pid") 2>/dev/null || true
  wait "$pid" 2>/dev/null || true
  pid=""
  sleep 1
  [ "$run" = 0 ] && continue # warm-up run
  echo "run $run: window ${shown:-?} ms, idle CPU ${idle} ms/10 s, RSS ${mem} MB, PSS ${pss} MB, memory returned ${returns}×"
  echo "${shown:-0}" >>"$work/m1"; echo "$idle" >>"$work/m6"; echo "$mem" >>"$work/m7"; echo "$pss" >>"$work/m8"
  grep '^trace:' "$work/log" >>"$work/trace" || true
done

echo "== $app, $folder, median of $runs"
echo "M1 window shown: $(median <"$work/m1") ms"
echo "M6 idle CPU:     $(median <"$work/m6") ms per 10 s"
echo "M7 RSS:          $(median <"$work/m7") MB"
echo "M8 PSS:          $(median <"$work/m8") MB"
for name in "main" "window created" "view model ready" "first composition" "window shown" "first content frame" "first listing shown" "first frame after listing" "thumbnails settled"; do
  value=$(sed -n "s/^trace: $name \([0-9]*\)$/\1/p" "$work/trace" | median)
  [ "$value" != - ] && echo "trace $name: $value ms after JVM start"
done
if [ -n "${jfr:-}" ]; then echo "Flight recordings: $work/*.jfr"; fi
