#!/usr/bin/env bash
# First-use costs: runs the startup training script in fresh processes of the installed build, with tracing,
# and prints for each step the longest UI-thread event (median of RUNS launches). Steps under 16 ms show 0.
# Usage: packaging/bench-firstuse.sh       RUNS=<n> (default 3), WAYFINDER_BIN=<launcher> (default: installed)
# Uses throwaway settings and a throwaway folder; reads (never writes) your Home folder for the sidebar tree.
# Steps run at 350 ms (install.sh uses the faster default), so each slow event lands on the step that caused it.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
bin="${WAYFINDER_BIN:-$HOME/.local/opt/wayfinder/bin/wayfinder}"
runs="${RUNS:-3}"
[ -x "$bin" ] || { echo "Not found: $bin (run packaging/install.sh)"; exit 1; }

work="$(mktemp -d /tmp/wayfinder-firstuse.XXXXXX)"
trap 'rm -rf "$work"' EXIT
tree="$work/files"
mkdir -p "$tree/Folder one" "$tree/Folder two"
for i in 1 2 3 4 5 6; do cp "$here/wayfinder.png" "$tree/Picture $i.png"; done
for i in $(seq 1 300); do : > "$tree/File $i.txt"; done

for run in $(seq 1 "$runs"); do
  rm -rf "$work/config" "$work/cache" "$work/data"
  opts="-Dwayfinder.training=true -Dwayfinder.trainingStepMs=350 -Dwayfinder.trace=true -Dwayfinder.configDir=$work/config -Dwayfinder.cacheDir=$work/cache -Dwayfinder.dataDir=$work/data"
  _JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS="$opts" timeout 180 "$bin" "$tree" >"$work/log.$run" 2>&1 || true
  awk '
    /^trace: step / { s = $0; sub(/^trace: step /, "", s); sub(/ #[0-9]+ [0-9]+$/, "", s); step = s
                      if (!(step in worst)) { worst[step] = 0; order[++n] = step }; next }
    /^trace: slow ui event / && step != "" { ms = $5; sub(/ms$/, "", ms); if (ms + 0 > worst[step]) worst[step] = ms + 0 }
    END { for (i = 1; i <= n; i++) printf "%s\t%d\n", order[i], worst[order[i]] }' "$work/log.$run" >>"$work/all"
done

echo "== first use, worst UI event per step (ms), median of $runs, $bin"
awk -F'\t' '{ if (!($1 in seen)) { seen[$1] = 1; order[++n] = $1 }; v[$1] = v[$1] " " $2 }
  END { for (i = 1; i <= n; i++) { k = order[i]; m = split(v[k], a, " "); asort(a); printf "%-28s %5d\n", k, a[int((m + 1) / 2)] } }' "$work/all"
