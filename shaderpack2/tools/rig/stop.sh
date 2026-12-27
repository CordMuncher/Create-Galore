#!/usr/bin/env bash
# Stops the game (not the virtual screen) and waits until it is gone: it writes its options as it goes, over what
# launch.sh would set for the next one.
pkill -f 'net.neoforged|cpw.mods.bootstraplauncher|fml.loading' || true
for _ in $(seq 60); do pgrep -f 'java.*bootstraplauncher' >/dev/null || break; sleep 1; done
