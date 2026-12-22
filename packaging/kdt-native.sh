#!/usr/bin/env bash
# Builds kotlin-desktop-toolkit's Linux native library for Wayfinder's native Wayland window (docs/kdt-wayland-plan.md):
# KDT 0.0.90 plus upstream fix 05dbfbdb01 (a drag out that Hyprland ends without an action crashed the app).
# Output: app/build/kdt-native/kdt/libdesktop_linux_x64.so, packed into the app jar by app/build.gradle.kts.
# Needs curl, tar, python3 and cargo (Rust 1.88 or newer; set RUSTUP_TOOLCHAIN to pick one). Run again after a clean.
set -euo pipefail

KDT_COMMIT=f8126ba8d9d758a17ab7d1dcd440db929fad373b # tag 0.0.90
root="$(cd "$(dirname "$0")/.." && pwd)"
src="$root/app/build/kdt-src"
out="$root/app/build/kdt-native/kdt"

rm -rf "$src"
mkdir -p "$src" "$out"
curl -fsSL "https://codeload.github.com/JetBrains/kotlin-desktop-toolkit/tar.gz/$KDT_COMMIT" | tar -xz -C "$src" --strip-components=1

python3 -I - "$src/native/desktop-linux/src/linux/data_transfer.rs" <<'EOF'
import sys
path = sys.argv[1]
text = open(path).read()
old = '''        let window_id = self.current_drag_source_window_id.take().unwrap();
        let action = self.current_drag_source_action.take().unwrap();
        self.send_event(&Event::DragAndDropFinished {
            window_id,
            action: DragAndDropAction::from(action),
        });'''
new = '''        // Upstream fix 05dbfbdb01: the compositor may finish a drag without sending an action.
        let window_id = self.current_drag_source_window_id.take();
        let action = self.current_drag_source_action.take();
        if let Some(window_id) = window_id
            && let Some(action) = action
        {
            self.send_event(&Event::DragAndDropFinished {
                window_id,
                action: DragAndDropAction::from(action),
            });
        }'''
if text.count(old) != 1:
    sys.exit("kdt-native.sh: the code to patch was not found; is this KDT 0.0.90?")
open(path, "w").write(text.replace(old, new))
EOF

(cd "$src/native" && RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-stable}" cargo build --release -p desktop-linux)
cp "$src/native/target/release/libdesktop_linux.so" "$out/libdesktop_linux_x64.so"
echo "kdt-native.sh: built $out/libdesktop_linux_x64.so"
