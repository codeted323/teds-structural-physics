#!/bin/bash
# Usage: run_once.sh <commands-file> <max-seconds>
cd $HOME/srv
export PATH=$HOME/jdk/jdk-21.0.13.1+2/bin:$PATH
unset JAVA_TOOL_OPTIONS
CMDS="$1"; MAX="${2:-160}"
rm -f console.log
(
  # wait for the server to finish starting, then feed commands (lines "sleep N" pause)
  for i in $(seq 1 $MAX); do grep -q "Done (" console.log 2>/dev/null && break; sleep 1; done
  while IFS= read -r line; do
    case "$line" in sleep\ *) sleep ${line#sleep };; *) echo "$line";; esac
  done < "$CMDS"
  echo stop
  sleep 30
) | timeout $MAX java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.268/unix_args.txt nogui > console.log 2>&1
echo "exit=$?"
