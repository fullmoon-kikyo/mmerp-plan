#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd -- "$project_root"
mode="${1:-code}"

backend_checks() {
  (cd backend && ./mvnw -B -ntp clean verify)
}
frontend_checks() {
  node scripts/generate-api.ts --check
  (cd frontend && pnpm typecheck && pnpm typecheck:form && pnpm test:unit && pnpm test:form && pnpm test:dom && pnpm build)
}
code_checks() {
  backend_checks
  frontend_checks
}
e2e_checks() {
  # Start the local backend and dependencies first, as described in deploy/README.md.
  (cd frontend && pnpm exec playwright test)
}
table_checks() {
  # Isolated local fixture imports the real table; no backend or credentials required.
  (cd frontend && pnpm test:table)
}
security_checks() {
  local result=0
  (cd frontend && pnpm audit --audit-level high) || result=1
  python3 scripts/audit-backend.py || result=1
  (cd frontend && pnpm licenses list) || result=1
  return "$result"
}
case "$mode" in
  code) code_checks ;;
  backend) backend_checks ;;
  frontend) frontend_checks ;;
  e2e) e2e_checks; table_checks ;;
  table) table_checks ;;
  security) security_checks ;;
  images) python3 scripts/audit-images.py scan ;;
  all) code_checks; e2e_checks; table_checks; security_checks ;;
  *) printf '%s\n' 'Usage: bash scripts/check.sh code|backend|frontend|e2e|table|security|images|all' >&2; exit 2 ;;
esac
