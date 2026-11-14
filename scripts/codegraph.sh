#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
project_root="$(cd -- "${script_dir}/.." && pwd)"
cd -- "$project_root"

export DO_NOT_TRACK=1
export CODEGRAPH_TELEMETRY=0
export CODEGRAPH_NO_UPDATE_CHECK=1
export CODEGRAPH_NO_DOWNLOAD=1

usage() {
  cat <<'USAGE'
Usage: bash scripts/codegraph.sh <command> [arguments]
Commands:
  version                     Verify the pinned CLI version
  init | index | sync | status Operate on this repository's index
  explore | query | node      Find source and symbols
  callers | callees | impact  Inspect relationships and change impact
  files | affected            Inspect indexed files and affected tests
  mcp                         Start the STDIO MCP server for this repository

Requires @colbymchenry/codegraph 1.1.1 installed on PATH.
No automatic install, upgrade, global agent configuration or telemetry.
USAGE
}

action="${1:-help}"
case "$action" in
  help|-h|--help) usage; exit 0 ;;
  version|init|index|sync|status|explore|query|node|callers|callees|impact|files|affected|mcp) ;;
  *) usage >&2; exit 2 ;;
esac
shift

if ! command -v codegraph >/dev/null 2>&1; then
  printf '%s\n' 'CodeGraph is unavailable. Install the pinned 1.1.1 CLI; use rg and source inspection meanwhile.' >&2
  exit 127
fi
actual_version="$(codegraph --version)"
if [[ "$actual_version" != "1.1.1" ]]; then
  printf 'Expected CodeGraph 1.1.1, found %s. Validate upgrades before changing the pin.\n' "$actual_version" >&2
  exit 1
fi

case "$action" in
  version) printf '%s\n' "$actual_version" ;;
  mcp)
    if (( $# != 0 )); then usage >&2; exit 2; fi
    exec codegraph serve --mcp
    ;;
  init|index|sync|status)
    # Root comes from this script, independent of the calling shell's directory.
    # Reject alternate project paths: old-system queries must be explicit and separate.
    for argument in "$@"; do
      case "$argument" in
        --json|-j|--quiet|-q|--verbose|-v|--help|-h) ;;
        *) printf 'Unsupported option for %s: %s\n' "$action" "$argument" >&2; exit 2 ;;
      esac
    done
    exec codegraph "$action" "$project_root" "$@"
    ;;
  *) exec codegraph "$action" "$@" ;;
esac
