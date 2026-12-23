#!/usr/bin/env bash
# The E2E tests (Playwright) in a fresh installation of the last commit that is gone afterwards — your own Docker and its content stay as they are.
# Every night by .github/workflows/nightly.yml. Needs once: cd e2e && npm install && npx playwright install chromium firefox
#   scripts/e2e-fresh.sh                     all tests
#   scripts/e2e-fresh.sh forms.spec.js       what follows goes to "playwright test"
# With the test login (Keycloak, OIDC) on port 8180 — switch your own off before (scripts/docker.sh oidc-test off).
set -euo pipefail
cd "$(dirname "$0")/.."

INSTANCE=cayu-e2e
HTTP_PORT=8491
HTTPS_PORT=8494
. scripts/throwaway.sh

[ -z "$(git status --porcelain)" ] || echo "Achtung: Getestet wird CaYu im letzten Commit, nicht mit den Änderungen, die hier noch offen sind."
throwaway_clone .
echo "Starte eine Wegwerf-Installation …"
throwaway_docker up
throwaway_browser_tests "$@"
