# Kakeibo Ops

`tools/` là nơi chuẩn để chứa toàn bộ tooling vận hành cục bộ của repository, được đóng gói dưới tên `kakeibo_ops`.

Package này phục vụ hai nhóm nhu cầu:
- workflow local cho developer như khởi tạo env, chạy compose, kiểm tra health
- workflow vận hành production như publish image và deploy one-shot lên VM

## Điểm Vào
- command sau khi cài: `kakeiboctl`
- chạy theo module: `PYTHONPATH=tools/src python3 -m kakeibo_ops`

Cài ở chế độ editable:

```bash
python3 -m pip install -e tools
```

Kiểm tra:

```bash
kakeiboctl --help
```

## Cấu Trúc

```text
tools/
├── pyproject.toml
├── README.md
├── README_VN.md
├── deploy.targets.yaml
├── templates/
├── tests/
└── src/
    └── kakeibo_ops/
        ├── cli.py
        ├── config.py
        ├── output.py
        ├── repo.py
        ├── commands/
        └── ops/
```

## Thiết Kế
- `commands/` là lớp adapter CLI viết bằng `argparse`.
- `ops/` chứa các helper tái sử dụng cho vận hành như publish image, render release env, SSH/rsync sync, chạy remote compose, và render systemd.
- `config.py` resolve path của repo và parse file YAML cho target deploy.
- `output.py` format output console thành các step dễ đọc và command rõ ràng.
- `templates/` chứa các template env và systemd được tool render ra.

## Nhóm Lệnh
- `env`: khởi tạo local `.env.prod` từ template
- `compose`: thao tác vòng đời Docker Compose local
- `image`: build, push, hoặc publish OCI image
- `deploy`: bootstrap VM, sync file, restart stack, và one-shot release
- `release`: sinh file release env với image ref bất biến
- `service`: render hoặc cài systemd unit
- `health`: kiểm tra backend health endpoint
- `ocr`: ping health của OCR service

## Local Development
Khởi tạo local env kiểu production:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops env init
```

Chạy local stack:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops compose up
PYTHONPATH=tools/src python3 -m kakeibo_ops compose status
PYTHONPATH=tools/src python3 -m kakeibo_ops compose logs
PYTHONPATH=tools/src python3 -m kakeibo_ops compose down
```

Kiểm tra health:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops health check
PYTHONPATH=tools/src python3 -m kakeibo_ops ocr ping
```

Chế độ debug backend bằng IDE:

- Dùng [`docker-compose.backend-debug.yml`](/home/mun/dev/kakeibo-app/docker-compose.backend-debug.yml) khi muốn giữ `frontend` trong Docker nhưng chạy `backend` từ IntelliJ hoặc IDE local khác trên `localhost:8080`.
- File compose này cũng khởi động luôn OCR service local tại `http://localhost:8000` để debug receipt OCR.
- Khởi động các service phụ trợ bằng:

```bash
docker compose -f docker-compose.backend-debug.yml up --build -d
```

- Trong run configuration của backend trên IDE, set các biến môi trường sau:

```env
DB_URL=jdbc:postgresql://localhost:5432/kakeibo
DB_USER=kakeibo
DB_PASSWORD=kakeibo
RABBITMQ_HOST=localhost
RABBITMQ_PORT=5672
RABBITMQ_USER=kakeibo
RABBITMQ_PASSWORD=kakeibo
RABBITMQ_VHOST=/
JWT_SECRET=change-me-dev-secret
JWT_EXP_SECONDS=3600
JWT_REFRESH_EXP_SECONDS=604800
RECEIPT_OCR_IMAGE_ADAPTER=self-host
RECEIPT_OCR_IMAGE_ADAPTER_URL=http://localhost:8000/ocr/image
```

- Cần dùng đúng key `RABBITMQ_PASSWORD`; nếu gõ nhầm như `RABBITMQ_PASSWOR` thì RabbitMQ sẽ báo sai mật khẩu.
- OCR adapter chỉ có đúng 3 mode `noop`, `lambda`, và `self-host`.
- Nếu không set `RECEIPT_OCR_IMAGE_ADAPTER=self-host` hoặc `lambda` thì backend vẫn dùng adapter `noop`, và OCR ảnh sẽ trả về text rỗng.
- Adapter `lambda` luôn staging bytes ảnh lên S3 trước khi gọi `/ocr/image`; production cần set `RECEIPT_OCR_LAMBDA_S3_BUCKET` và `RECEIPT_OCR_LAMBDA_S3_REGION`.

## Production Release
Luồng production được khuyến nghị là one-shot release.

1. Cập nhật [deploy.targets.yaml](/home/mun/dev/kakeibo-app/tools/deploy.targets.yaml) với cấu hình VM `main`, `ocr`, và section `oci` cho registry.
2. Đảm bảo các file env ổn định ở local đã sẵn sàng:
   - `.env.prod` cho main VM
   - `ocr-service/deploy/ocr.env` nếu OCR có file env ổn định cần sync
3. Chạy:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml
```

Nếu cần stream đầy đủ log Docker build và push:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml --stream-build-logs
```

One-shot flow sẽ làm:
1. Resolve release tag.
2. Chạy preflight checks:
   - kiểm tra xác thực OCI registry nếu có `oci.service_account_key_file`
   - kiểm tra SSH vào OCR VM
   - kiểm tra SSH vào main VM
3. Build local image cho `backend`, `frontend`, và `receipt-ocr`.
4. Push các image đó lên OCI.
5. Bootstrap OCR VM nếu thiếu `rsync`, Docker Engine, buildx, hoặc Compose.
6. Sync asset OCR, login OCI trên OCR VM nếu có `oci.service_account_key_file`, rồi pull image và restart OCR.
7. Bootstrap main VM nếu thiếu `rsync`, Docker Engine, buildx, hoặc Compose.
8. Sync asset main app, login OCI trên main VM nếu có `oci.service_account_key_file`, rồi pull image và restart toàn bộ main stack.

`bootstrap-vm` là lệnh idempotent và có thể chạy lặp lại an toàn trên Ubuntu hoặc Debian.

Workflow GHCR publish OCR thành hai variant tag trên cùng package image `receipt-ocr`: `<tag>-arm` cho self-hosted ARM Compose và `<tag>-lambda` cho AWS Lambda.

Lưu ý:
- với one-shot deploy, `main.host` trong `tools/deploy.targets.yaml` là nguồn sự thật cho `HOST_IP` được stage sang VM
- nếu local `.env.prod` đang chứa IP cũ, tool sẽ normalize lại file staged theo `main.host` khi deploy main app

## YAML Target Deploy
Ví dụ:

```yaml
oci:
  registry: asia-docker.pkg.dev
  namespace: learn-java-beam
  repository_prefix: kakeibo
  target_platform: linux/amd64
  service_account_key_file: ~/.ssh/key.json

main:
  host: 1.2.3.4
  user: ubuntu
  ssh_key: ~/.ssh/kakeibo_main.pem
  remote_dir: /opt/kakeibo
  sudo: false
  env_file_name: prod.env
  secrets_env_name: .env.prod

ocr:
  host: 5.6.7.8
  user: ubuntu
  ssh_key: ~/.ssh/kakeibo_ocr.pem
  remote_dir: /opt/kakeibo-ocr
  sudo: false
  env_file_name: ocr.release.env
  secrets_env_name: ocr.env
```

Quy tắc:
- nếu có section `oci`, thì `oci.registry` và `oci.namespace` là bắt buộc
- `oci.repository_prefix` và `oci.target_platform` là tùy chọn
- `oci.service_account_key_file` là tùy chọn. Nếu có, `deploy release`, `image push`, và `image publish` sẽ tự `docker login` bằng `_json_key`. Khi deploy, tool cũng sẽ copy key tạm lên từng VM, login Docker vào OCI, rồi xóa file key trên VM.
- `main.host`, `main.user`, `ocr.host`, và `ocr.user` là bắt buộc.
- `ssh_key` là tùy chọn. Nếu bỏ trống, tool sẽ dùng SSH agent local hoặc default key.
- `remote_dir`, `sudo`, `env_file_name`, và `secrets_env_name` có giá trị mặc định.
- `~` trong `ssh_key` sẽ được expand trước khi dùng.

## Luồng Manual Fallback
Các lệnh mức thấp hơn vẫn được giữ lại để debug hoặc rerun từng phần.

Các lệnh mức thấp này vẫn đọc OCI config từ environment variables nếu bạn không đi qua `deploy release`.

Chỉ publish image:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops image publish --tag <tag>
```

Stream đầy đủ local build/push logs:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops image publish --tag <tag> --stream-build-logs
```

Bootstrap VM thủ công:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm --remote-user ubuntu --remote-host <ip> --ssh-key ~/.ssh/key.pem
```

Chỉ deploy OCR:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ocr-release --tag <tag> --remote-dir /opt/kakeibo-ocr --remote-user ubuntu --remote-host <ip>
```

Chỉ deploy main app:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy main-release --tag <tag> --remote-dir /opt/kakeibo --remote-user ubuntu --remote-host <ip>
```

## Runtime Và File Model
- `.env.prod` là nguồn sự thật cho runtime env và secret ổn định của main app.
- `.release/prod.env` được sinh theo từng release và chứa image reference có thể thay đổi.
- `ocr-service/deploy/ocr.env` là OCR runtime env ổn định nếu có ở local.
- `.release/ocr.release.env` được sinh theo từng release và chứa OCR image reference.
- Deploy main app sẽ sync `docker-compose.prod.yml`, `.env.prod`, generated release env, và `env.prod.example`.
- Deploy OCR sẽ sync `docker-compose.vm.yml`, generated OCR release env, `ocr.env.example`, và có thể kèm local `ocr.env`.

## Ghi Chú
- `tools/` thay thế hoàn toàn các operational script cũ. Workflow deploy hoặc compose mới nên nằm ở đây.
- `compose rebuild` vẫn tồn tại cho local maintenance, nhưng production path là artifact-first và không build lại trên VM.
- Deploy main app sẽ normalize staged `.env.prod` để `HOST_IP` khớp với remote host được chọn và `CORS_ALLOWED_ORIGINS` được dựng lại từ host đó.
- Nếu remote user không có quyền ghi vào `/opt`, thêm `--sudo` vào lệnh `deploy` tương ứng.
