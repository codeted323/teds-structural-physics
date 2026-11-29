#!/bin/bash
# t.sh <cmdfile> : fresh world, latest test jar, run, print TEDTEST lines
cd $HOME/srv
rm -f mods/tedphysics-*.jar; cp "$HOME/mnt/Vanilla Physics/_upload_kit/tedphysics-test.jar" mods/tedphysics-test.jar
rm -rf testworld
./run_once.sh "$1" 170 >/dev/null
grep -a -E "TEDTEST|panicked|Exception in server tick|Can't keep up" console.log | sed -E 's/^.*TEDTEST /  /' | cut -c1-260
