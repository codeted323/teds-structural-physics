# Headless tests

A bare test server (NeoForge 21.1.268 + Sable 1.2.2 + this mod) runs a command file, then stops.
Every result line in the log starts with `TEDTEST`.

- `run_once.sh <commands-file> <max-seconds>`: start the server, feed commands once it's up
  (lines `sleep N` pause), stop it.
- `fell.txt`: plants trees on a sky platform, notches and cuts each one toward a given side, and records
  every physics object for 20 seconds: start/end position, top speed, top upward speed, top spin.
  Flags `LAUNCHED`, `TOO_FAST`, `SPINNING`, `DID_NOT_FALL`, `WRONG_DIRECTION`.

The `/tedphysics test ...` commands are for operators only.
