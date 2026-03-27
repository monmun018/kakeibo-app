#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"

DRY_RUN=false
QUIET=false

usage() {
  cat <<'EOF'
Usage: tools/cleanup-build.sh [--dry-run] [--quiet] [--help]

Clean local build artifacts and caches for this repository.

Options:
  --dry-run   Print targets without deleting
  --quiet     Minimize output
  --help      Show this help
EOF
}

log() {
  if [[ "${QUIET}" == false ]]; then
    echo "$*"
  fi
}

remove_path() {
  local path="$1"
  if [[ ! -e "${path}" ]]; then
    return
  fi

  if [[ "${DRY_RUN}" == true ]]; then
    echo "[dry-run] rm -rf ${path}"
  else
    rm -rf "${path}"
    log "Removed ${path}"
  fi
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --dry-run)
      DRY_RUN=true
      shift
      ;;
    --quiet)
      QUIET=true
      shift
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

if [[ ! -d "${ROOT_DIR}/backend" || ! -d "${ROOT_DIR}/frontend" ]]; then
  echo "Repository root validation failed. Run this script from the project tree." >&2
  exit 1
fi

log "Cleaning build artifacts under ${ROOT_DIR}"

# Known top-level build/cache targets.
TARGETS=(
  "${ROOT_DIR}/.gradle"
  "${ROOT_DIR}/.gradle-local"
  "${ROOT_DIR}/.release"
  "${ROOT_DIR}/backend/.gradle"
  "${ROOT_DIR}/backend/build"
  "${ROOT_DIR}/backend/bin"
  "${ROOT_DIR}/frontend/.next"
  "${ROOT_DIR}/frontend/node_modules"
  "${ROOT_DIR}/frontend/dist"
  "${ROOT_DIR}/frontend/coverage"
)

for path in "${TARGETS[@]}"; do
  remove_path "${path}"
done

# Python caches in repo modules.
while IFS= read -r cache_dir; do
  remove_path "${cache_dir}"
done < <(find \
  "${ROOT_DIR}/tools" \
  "${ROOT_DIR}/ocr-service" \
  "${ROOT_DIR}/backend" \
  -type d \
  \( -name "__pycache__" -o -name ".pytest_cache" -o -name ".mypy_cache" -o -name ".ruff_cache" -o -name "*.egg-info" \) \
  2>/dev/null)

log "Cleanup complete."
