#!/bin/bash
# Run the desktop client.  Usage: ./run.sh [server-address] [port]   (default 127.0.0.1 10000)
# Run from this directory: the button images are loaded from res/assets.
set -e
cd "$(dirname "$0")"
[ -d build/classes/client ] || ./build.sh
exec java -cp build/classes client.Main "$@"
