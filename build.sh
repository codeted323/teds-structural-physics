#!/usr/bin/env bash
# Compile and package Ted's Structural Physics. Usage: ./build.sh <version>
set -euo pipefail

# --- edit these for your machine ---
LIBS="${LIBS:-$HOME/curseforge/minecraft/Install/libraries}"
SABLE="${SABLE:-$HOME/curseforge/minecraft/Instances/Vanilla Physics/mods/sable-neoforge-1.21.1-1.2.2.jar}"
SABLE_COMPANION="${SABLE_COMPANION:-./lib/sable-companion-common-1.21.1-1.6.0.jar}"
# -----------------------------------

VER="${1:?usage: ./build.sh <version>}"
cd "$(dirname "$0")"

NF="$LIBS/net/neoforged/neoforge/21.1.268/neoforge-21.1.268-client.jar"
CP="$NF:$(find "$LIBS" -name '*.jar' | sort | tr '\n' ':')$SABLE:$SABLE_COMPANION"

rm -rf out && mkdir out
javac -nowarn --release 21 -proc:none -cp "$CP" -d out $(find src -name '*.java')
cp -r res/. out/
(cd out && jar cfm "tedphysics-$VER.jar" ../MANIFEST.MF .)

mkdir -p "builds/$VER"
mv "out/tedphysics-$VER.jar" "builds/$VER/"
echo "Built builds/$VER/tedphysics-$VER.jar"
