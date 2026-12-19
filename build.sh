#!/usr/bin/env bash
# Compile and package Ted's Structural Physics. Usage: ./build.sh <version>
set -euo pipefail

# --- edit these for your machine ---
LIBS="${LIBS:-$HOME/curseforge/minecraft/Install/libraries}"
SABLE="${SABLE:-$HOME/curseforge/minecraft/Instances/Vanilla Physics/mods/sable-neoforge-1.21.1-1.2.2.jar}"
SABLE_COMPANION="${SABLE_COMPANION:-./lib/sable-companion-common-1.21.1-1.6.0.jar}"
CREATE_LIBS="${CREATE_LIBS:-$(dirname "$0")/../create-libs}"
# -----------------------------------

VER="${1:?usage: ./build.sh <version>}"
cd "$(dirname "$0")"

NF="$LIBS/net/neoforged/neoforge/21.1.268/neoforge-21.1.268-client.jar"
JAVAC="${JAVAC:-javac}"
# Optional: SERVER_LIBS=<a NeoForge 21.1.268 server's libraries/ folder> uses exactly that set plus the patched client
# jars, for when $LIBS also holds other Forge versions (as a CurseForge install does).
libs() {
  echo "$NF"
  if [ -n "${SERVER_LIBS:-}" ]; then
    find "$LIBS/net/minecraft/client" -name 'client-1.21.1-*-srg.jar'
    find "$LIBS/org/lwjgl" -path '*/3.3.3/*' -name '*.jar' -not -name '*natives*'
    find "$SERVER_LIBS" -name '*.jar' -not -path '*/net/minecraft/server/*' -not -name 'neoforge-21.1.268-server.jar' | sort
  else
    find "$LIBS" -name '*.jar' | sort
  fi
  echo "$SABLE"; echo "$SABLE_COMPANION"
  # Create and the libraries it carries (extract META-INF/jarjar/*.jar from its jar): only compile-time, tedphysics still runs without Create
  [ -d "$CREATE_LIBS" ] || { echo "No Create jars in $CREATE_LIBS (see docs/DEVELOPING.md)" >&2; exit 1; }
  find "$CREATE_LIBS" -name '*.jar' | sort
}
# Windows (Git Bash): Windows paths, ';' between jars, and an argument file (the command line is too long otherwise)
if command -v cygpath >/dev/null; then win() { cygpath -m "$1"; }; SEP=';'; else win() { printf '%s' "$1"; }; SEP=':'; fi

rm -rf out && mkdir out
{
  printf -- '-cp\n"'
  libs | while read -r j; do printf '%s%s' "$(win "$j")" "$SEP"; done
  printf '"\n'
  find src -name '*.java' | while read -r f; do printf '"%s"\n' "$(win "$f")"; done
} > javac-args.txt
"$JAVAC" -nowarn --release 21 -proc:none -encoding UTF-8 -d out @javac-args.txt
rm -f javac-args.txt
cp -r res/. out/
(cd out && "${JAR:-jar}" cfm "tedphysics-$VER.jar" ../MANIFEST.MF .)

mkdir -p "builds/$VER"
mv "out/tedphysics-$VER.jar" "builds/$VER/"
echo "Built builds/$VER/tedphysics-$VER.jar"
