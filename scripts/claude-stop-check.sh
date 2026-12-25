#!/usr/bin/env bash
# Claude Code Stop hook: before the agent may report "done", run the unit tests of the admin-gui (a few seconds)
# if something they read has uncommitted changes. The Java tests take minutes and stay out: ./gradlew test.
# Registered in .claude/settings.local.json (hooks.Stop), not in git.
set -uo pipefail

# Exit code that tells Claude Code to block the stop and show stderr to the agent.
readonly BLOCK_STOP=2
# Lines of failing test output handed back; enough for the failure summary without flooding the context.
readonly OUTPUT_TAIL_LINES=60
# Everything the admin tests read: besides the admin itself the shared names, the design system, and from core
# the Java sources (error texts, form names) and the list of components.
readonly WATCHED=(
  services/admin-gui
  services/contracts
  services/design-system
  services/core/src/main/java
  services/core/src/main/resources/components
)

cd "$(dirname "$0")/.." || exit 1

changed=$(git status --porcelain --untracked-files=all -- "${WATCHED[@]}") || exit 1
if [ -z "$changed" ]; then
  exit 0
fi

if ! output=$(cd services/admin-gui && npx vitest run 2>&1); then
  echo "Stop-Check: the admin-gui tests are red — fix them before finishing." >&2
  tail -n "$OUTPUT_TAIL_LINES" <<<"$output" >&2
  exit "$BLOCK_STOP"
fi
