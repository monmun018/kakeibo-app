from __future__ import annotations

from textwrap import dedent


def build_bootstrap_vm_command() -> str:
    return dedent(
        """
        set -eu
        if [ ! -f /etc/os-release ]; then
          echo "Unsupported host: missing /etc/os-release" >&2
          exit 1
        fi

        . /etc/os-release
        if [ "${ID:-}" != "ubuntu" ] && [ "${ID:-}" != "debian" ]; then
          echo "Unsupported Linux distribution: ${ID:-unknown}" >&2
          exit 1
        fi

        need_rsync=0
        need_docker=0

        if ! command -v rsync >/dev/null 2>&1; then
          need_rsync=1
        fi

        if ! command -v docker >/dev/null 2>&1; then
          need_docker=1
        elif ! docker compose version >/dev/null 2>&1; then
          need_docker=1
        fi

        if [ "$need_rsync" -eq 1 ]; then
          sudo apt-get update
          sudo apt-get install -y rsync ca-certificates curl
        fi

        if [ "$need_docker" -eq 1 ]; then
          sudo apt-get update
          sudo apt-get install -y ca-certificates curl
          sudo install -m 0755 -d /etc/apt/keyrings
          if [ ! -f /etc/apt/keyrings/docker.asc ]; then
            sudo curl -fsSL https://download.docker.com/linux/${ID}/gpg -o /etc/apt/keyrings/docker.asc
            sudo chmod a+r /etc/apt/keyrings/docker.asc
          fi
          if [ ! -f /etc/apt/sources.list.d/docker.list ]; then
            echo \
              "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/${ID} \
              ${VERSION_CODENAME} stable" | \
              sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
          fi
          sudo apt-get update
          sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
          sudo systemctl enable --now docker
        fi

        if getent group docker >/dev/null 2>&1; then
          sudo usermod -aG docker "$(id -un)" || true
        fi

        echo "docker=$(docker --version 2>/dev/null || true)"
        echo "compose=$(docker compose version 2>/dev/null || true)"
        echo "rsync=$(rsync --version 2>/dev/null | head -n 1 || true)"
        """
    ).strip()
