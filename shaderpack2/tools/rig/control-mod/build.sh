#!/usr/bin/env bash
# Builds the rig's control mod with plain javac against the slim client's own libraries (setup.sh first) and puts it in
# the slim client's mods. A test tool: never goes into pack/mods.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
LIB="${MAIN:-/home/user/cg-client}/libraries"
SLIM="${SLIM:-/home/user/cg-slim}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
CP="$(ls "$LIB"/net/neoforged/neoforge/21.1.262/*client.jar):$(ls "$LIB"/net/minecraft/client/*/client-*-srg.jar | head -1):$(find "$LIB" -name '*.jar' | tr '\n' ':')"
javac --release 21 -nowarn -proc:none -cp "$CP" -d "$WORK" $(find "$HERE/src/main/java" -name '*.java')
cp -r "$HERE/src/main/resources/." "$WORK/"
rm -f "$SLIM"/mods/create-galore-rigctl*.jar
(cd "$WORK" && jar --create --file "$SLIM/mods/create-galore-rigctl.jar" .)
echo "built $SLIM/mods/create-galore-rigctl.jar"
