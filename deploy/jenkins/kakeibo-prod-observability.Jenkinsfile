pipeline {
  agent any

  options {
    timestamps()
    buildDiscarder(logRotator(numToKeepStr: '20'))
    disableConcurrentBuilds()
  }

  parameters {
    choice(name: 'ACTION', choices: ['status', 'deploy', 'restart'], description: 'Production observability action')
  }

  environment {
    JOB_NAME_EXPECTED = 'kakeibo-prod-observability-deploy'
    PROD_HOST = '138.2.70.245'
    PROD_USER = 'opc'
    PROD_SSH_KEY = '/var/jenkins_home/.ssh/kakeibo'
    PROD_DIR = '/opt/kakeibo/observability'
    SOURCE_DIR = '/var/jenkins_home/kakeibo-observability-source'
    SOURCE_REVISION = 'd35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca'
  }

  stages {
    stage('Validate') {
      steps {
        sh '''
          set -eu
          test "$JOB_NAME" = "$JOB_NAME_EXPECTED"
          case "$ACTION" in
            status|deploy|restart) ;;
            *) echo "Unsupported ACTION" >&2; exit 2 ;;
          esac
          test -r "$PROD_SSH_KEY"
          test -d "$SOURCE_DIR"
          test -r "$SOURCE_DIR/REVISION"
          test "$(tr -d '\r\n' < "$SOURCE_DIR/REVISION")" = "$SOURCE_REVISION"
          test ! -e "$SOURCE_DIR/.env"
          if find "$SOURCE_DIR" -name '._*' -print -quit | grep -q .; then
            echo 'AppleDouble metadata file detected in Jenkins source bundle' >&2
            exit 1
          fi
          ssh -i "$PROD_SSH_KEY" -o BatchMode=yes -o StrictHostKeyChecking=accept-new \
            "$PROD_USER@$PROD_HOST" "test -r '$PROD_DIR/.env' && docker network inspect kakeibo_default >/dev/null"
        '''
      }
    }

    stage('Status') {
      when {
        expression { params.ACTION == 'status' }
      }
      steps {
        sh '''
          set -eu
          ssh -i "$PROD_SSH_KEY" -o BatchMode=yes "$PROD_USER@$PROD_HOST" \
            "PROD_DIR='$PROD_DIR' bash -s" <<'REMOTE'
          set -euo pipefail
          cd "$PROD_DIR"
          test -r .env
          docker compose --env-file .env config --quiet
          docker compose --env-file .env ps
          curl -fsS http://127.0.0.1:9090/-/ready >/dev/null
          curl -fsS http://127.0.0.1:9090/api/v1/targets | python3 -c '
import json, sys
payload = json.load(sys.stdin)
targets = payload["data"]["activeTargets"]
health = {target["labels"]["job"]: target["health"] for target in targets}
assert health == {"node": "up", "kakeibo-backend": "up"}, health
'
          curl -fsS http://127.0.0.1:3100/ready >/dev/null
          curl -fsS http://127.0.0.1:3001/api/health | python3 -c '
import json, sys
assert json.load(sys.stdin)["database"] == "ok"
'
          curl -kfsS https://127.0.0.1/ >/dev/null
          ss -lntH | awk '{print $4}' | grep -qx '127.0.0.1:9090'
          ss -lntH | awk '{print $4}' | grep -qx '172.30.0.1:9100'
          if ss -lntH | awk '{print $4}' | grep -Eq '^(0\\.0\\.0\\.0|\\[::\\]|\\*):(9090|9100)$'; then
            echo 'Public metrics listener detected' >&2
            exit 1
          fi
REMOTE
        '''
      }
    }

    stage('Deploy or restart') {
      when {
        expression { params.ACTION == 'deploy' || params.ACTION == 'restart' }
      }
      steps {
        sh '''
          set -eu
          safe_build_tag=$(printf '%s' "$BUILD_TAG" | tr -c 'A-Za-z0-9._-' '-')
          remote_stage="/tmp/kakeibo-observability-${safe_build_tag}"

          if [ "$ACTION" = deploy ]; then
            ssh -i "$PROD_SSH_KEY" -o BatchMode=yes "$PROD_USER@$PROD_HOST" \
              "rm -rf '$remote_stage' && install -d -m 0750 '$remote_stage'"
            scp -i "$PROD_SSH_KEY" -o BatchMode=yes -r "$SOURCE_DIR/." \
              "$PROD_USER@$PROD_HOST:$remote_stage/"
          fi

          ssh -i "$PROD_SSH_KEY" -o BatchMode=yes "$PROD_USER@$PROD_HOST" \
            "ACTION='$ACTION' PROD_DIR='$PROD_DIR' REMOTE_STAGE='$remote_stage' SOURCE_REVISION='$SOURCE_REVISION' bash -s" <<'REMOTE'
          set -euo pipefail

          backup_dir=''
          config_changed=false
          services_changed=false
          previous_had_metrics=false

          cleanup() {
            code=$?
            set +e
            if [ "$code" -ne 0 ] && [ -n "$backup_dir" ]; then
              echo "Deployment verification failed; restoring $backup_dir"
              cd "$PROD_DIR"
              if [ "$services_changed" = true ]; then
                docker compose --env-file .env stop prometheus node-exporter
                docker compose --env-file .env rm -f prometheus node-exporter
              fi
              if [ "$config_changed" = true ]; then
                rsync -a --delete "$backup_dir/" "$PROD_DIR/"
              fi
              cd "$PROD_DIR"
              if [ "$services_changed" = true ] && [ "$previous_had_metrics" = true ]; then
                docker compose --env-file .env up -d prometheus node-exporter
              fi
              if [ "$services_changed" = true ]; then
                docker compose --env-file .env up -d --no-deps grafana
              fi
            fi
            rm -rf "$REMOTE_STAGE"
            exit "$code"
          }
          trap cleanup EXIT

          verify_stack() {
            test "$(docker inspect -f '{{.State.Status}}' observability-grafana)" = running || return 1
            curl -fsS http://127.0.0.1:9090/-/ready >/dev/null || return 1
            curl -fsS http://127.0.0.1:9090/api/v1/targets | python3 -c '
import json, sys
payload = json.load(sys.stdin)
targets = payload["data"]["activeTargets"]
health = {target["labels"]["job"]: target["health"] for target in targets}
assert health == {"node": "up", "kakeibo-backend": "up"}, health
' || return 1
            curl -fsS http://127.0.0.1:3100/ready >/dev/null || return 1
            curl -fsS http://127.0.0.1:3001/api/health | python3 -c '
import json, sys
assert json.load(sys.stdin)["database"] == "ok"
' || return 1
            curl -kfsS https://127.0.0.1/ >/dev/null || return 1
            ss -lntH | awk '{print $4}' | grep -qx '127.0.0.1:9090' || return 1
            ss -lntH | awk '{print $4}' | grep -qx '172.30.0.1:9100' || return 1
            if ss -lntH | awk '{print $4}' | grep -Eq '^(0\\.0\\.0\\.0|\\[::\\]|\\*):(9090|9100)$'; then
              echo 'Public metrics listener detected' >&2
              return 1
            fi

            grafana_user=$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' observability-grafana \
              | sed -n 's/^GF_SECURITY_ADMIN_USER=//p' | head -1) || return 1
            grafana_password=$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' observability-grafana \
              | sed -n 's/^GF_SECURITY_ADMIN_PASSWORD=//p' | head -1) || return 1
            test -n "$grafana_user" || return 1
            test -n "$grafana_password" || return 1
            curl -fsS -u "$grafana_user:$grafana_password" http://127.0.0.1:3001/api/datasources \
              | python3 -c '
import json, sys
uids = {item["uid"] for item in json.load(sys.stdin)}
assert {"loki", "prometheus"}.issubset(uids), uids
' || return 1
            curl -fsS -u "$grafana_user:$grafana_password" 'http://127.0.0.1:3001/api/search?type=dash-db' \
              | python3 -c '
import json, sys
uids = {item["uid"] for item in json.load(sys.stdin)}
assert {"kakeibo-node-exporter", "kakeibo-backend"}.issubset(uids), uids
' || return 1
            unset grafana_password
            return 0
          }

          cd "$PROD_DIR"
          test -r .env

          if [ "$ACTION" = deploy ]; then
            test "$(tr -d '\r\n' < "$REMOTE_STAGE/REVISION")" = "$SOURCE_REVISION"
            test ! -e "$REMOTE_STAGE/.env"
            if find "$REMOTE_STAGE" -name '._*' -print -quit | grep -q .; then
              echo 'AppleDouble metadata file detected in remote staging bundle' >&2
              exit 1
            fi
            cd "$REMOTE_STAGE"
            docker network inspect $(docker network ls -q) \
              --format '{{range .IPAM.Config}}{{$.Name}} {{.Subnet}}{{println}}{{end}}' \
              | python3 ./check-network-overlap.py 172.30.0.0/24 \
                  --ignore-name kakeibo-observability_metrics_host
            cd "$PROD_DIR"

            if ss -lntH | awk '{print $4}' | grep -q ':9090$'; then
              docker ps --format '{{.Names}}' | grep -qx observability-prometheus
            fi
            if ss -lntH | awk '{print $4}' | grep -q ':9100$'; then
              docker ps --format '{{.Names}}' | grep -qx observability-node-exporter
            fi

            docker exec kakeibo-nginx wget -q -O /dev/null \
              http://backend:8080/actuator/prometheus

            backup_dir="/opt/kakeibo/backups/jenkins-observability-$(date -u +%Y%m%dT%H%M%SZ)"
            install -d -m 0750 "$backup_dir"
            if docker compose --env-file .env config --services | grep -qx prometheus; then
              previous_had_metrics=true
            fi
            rsync -a "$PROD_DIR/" "$backup_dir/"
            echo "Backup: $backup_dir"

            rsync -a --delete --exclude=.env "$REMOTE_STAGE/" "$PROD_DIR/"
            config_changed=true
            cd "$PROD_DIR"

            ensure_default() {
              key="$1"
              value="$2"
              grep -q "^${key}=" .env || printf '%s=%s\n' "$key" "$value" >> .env
            }
            ensure_default PROMETHEUS_BIND_ADDRESS 127.0.0.1
            ensure_default PROMETHEUS_PORT 9090
            ensure_default KAKEIBO_APP_NETWORK kakeibo_default
            ensure_default PROMETHEUS_IMAGE prom/prometheus:v3.12.0
            ensure_default NODE_EXPORTER_IMAGE quay.io/prometheus/node-exporter:v1.11.1
          fi

          docker compose --env-file .env config --quiet
          docker run --rm --entrypoint /bin/promtool \
            -v "$PROD_DIR/prometheus:/etc/prometheus:ro" \
            prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml

          services_changed=true
          docker compose --env-file .env up -d --force-recreate prometheus node-exporter
          docker compose --env-file .env up -d --no-deps --force-recreate grafana

          required_consecutive_checks=5
          consecutive_checks=0
          for attempt in $(seq 1 60); do
            if verify_stack; then
              consecutive_checks=$((consecutive_checks + 1))
              if [ "$consecutive_checks" -ge "$required_consecutive_checks" ]; then
                config_changed=false
                services_changed=false
                echo "Observability ${ACTION} verification passed after ${consecutive_checks} consecutive checks."
                exit 0
              fi
            else
              consecutive_checks=0
            fi
            echo "Waiting for stable observability readiness: ${attempt}/60 (${consecutive_checks}/${required_consecutive_checks})"
            sleep 2
          done

          echo 'Observability did not become ready in time.' >&2
          exit 1
REMOTE
        '''
      }
    }
  }
}
