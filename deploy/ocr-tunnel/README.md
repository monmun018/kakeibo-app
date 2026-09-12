# OCR tunnel

Production runs the OCR engine on the private host `192.168.1.9` and reaches it
through an SSH reverse tunnel. The production application does not upload OCR
inputs to S3 in this mode.

The tunnel client runs on `192.168.1.9` beside the OCR container and forwards
remote loopback port `18000` to the local OCR endpoint:

```bash
docker run -d \
  --name kakeibo-ocr-tunnel \
  --restart unless-stopped \
  --network kakeibo-grafana-tunnel_default \
  -v /home/mun/wp/docker/kakeibo-grafana-tunnel/ssh/config:/home/tunnel/.ssh/config:ro \
  -v /home/mun/wp/docker/kakeibo-grafana-tunnel/ssh/known_hosts:/home/tunnel/.ssh/known_hosts:ro \
  -v /home/mun/.secrets/kakeibo-grafana-tunnel/id_ed25519:/run/secrets/kakeibo_grafana_ssh_key:ro \
  local/kakeibo-grafana-tunnel:latest \
  -M 0 -N -g -o ExitOnForwardFailure=yes \
  -R 18000:192.168.1.9:8000 kakeibo
```

The production Compose stack runs `receipt-ocr-tunnel-relay` with host
networking. It exposes the relay only on the production Docker bridge gateway and forwards
to the reverse tunnel's loopback port. The backend uses
`http://172.18.0.1:18001/ocr/image` by default. Keep port `18000` private to
the production host; do not publish it publicly.

Verify the path before accepting an OCR run:

```bash
curl http://127.0.0.1:18000/health
curl http://172.18.0.1:18001/health
```

Never run `docker compose down --volumes` while changing this tunnel. The
application database and receipt data volumes are independent of the tunnel.
