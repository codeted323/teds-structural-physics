# Notes for Claude / AI assistants

Read `docs/DEVELOPING.md` first: code map, how the lift works, interop gotchas (Sable 1.2.2 only, Auto Sable Physics,
Sable: Destructive, Crash Assistant), the headless test workflow and the release checklist.

- Build with `./build.sh <version>` (plain javac, no Gradle).
- Test every change on the headless server with a `tests/*.txt` script before shipping.
- Write player-facing changes in `docs/changelog.md`. Keep `docs/settings.md` in step with `Config.java`.
- The owner (Ted) plays the "Vanilla Physics" CurseForge modpack. Explain changes in plain terms.
