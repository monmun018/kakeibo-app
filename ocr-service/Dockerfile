FROM public.ecr.aws/lambda/python:3.12

WORKDIR ${LAMBDA_TASK_ROOT}

RUN dnf install -y \
        glib2 \
        libgomp \
        libSM \
        libXext \
        mesa-libGL \
    && dnf clean all \
    && rm -rf /var/cache/dnf

ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONUNBUFFERED=1
ENV PIP_NO_CACHE_DIR=1
ENV HOME=/tmp
ENV TMPDIR=/tmp
ENV XDG_CACHE_HOME=/tmp/.cache
ENV PADDLE_HOME=/tmp/.paddle
ENV OMP_NUM_THREADS=1
ENV FLAGS_cpu_math_library_num_threads=1
ENV PADDLEOCR_LANG=japan
ENV PADDLEOCR_DEVICE=cpu
ENV PADDLEOCR_TEXT_DETECTION_MODEL_NAME=PP-OCRv5_mobile_det
ENV PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME=PP-OCRv5_mobile_rec
ENV PADDLEOCR_TEXT_DETECTION_MODEL_DIR=/opt/kakeibo/.paddlex/official_models/PP-OCRv5_mobile_det
ENV PADDLEOCR_TEXT_RECOGNITION_MODEL_DIR=/opt/kakeibo/.paddlex/official_models/PP-OCRv5_mobile_rec
ENV PADDLEOCR_USE_DOC_ORIENTATION_CLASSIFY=false
ENV PADDLEOCR_USE_DOC_UNWARPING=false
ENV PADDLEOCR_USE_TEXTLINE_ORIENTATION=false
ENV PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK=True
ENV PADDLE_OCR_BASE_DIR=/opt/kakeibo/.paddlex/official_models
ENV OCR_MAX_INPUT_BYTES=3500000
ENV OCR_MAX_CONCURRENT_REQUESTS=1
ENV OCR_REQUEST_QUEUE_TIMEOUT_SECONDS=10
ENV OCR_THREADPOOL_WORKERS=1
ENV OCR_IMAGE_MAX_DIMENSION=1800
ENV OCR_IMAGE_JPEG_QUALITY=85
ENV OCR_IMAGE_SAVE_OPTIMIZE=false

COPY requirements.txt .
RUN python -m pip install paddlepaddle==3.2.0 -i https://www.paddlepaddle.org.cn/packages/stable/cpu/ \
    && python -m pip install -r requirements.txt

COPY app ./app

RUN mkdir -p "${PADDLE_OCR_BASE_DIR}" /tmp/.cache /tmp/.paddle \
    && HOME=/opt/kakeibo python -m app.download_models \
    && chmod -R a+rX /opt/kakeibo "${LAMBDA_TASK_ROOT}" \
    && rm -rf /tmp/.cache /tmp/.paddle /tmp/.paddlex

CMD ["app.main.handler"]
