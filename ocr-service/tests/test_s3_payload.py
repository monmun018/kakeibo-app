import io
import unittest

from fastapi import HTTPException

from app import s3_payload


class S3PayloadTest(unittest.TestCase):
    def tearDown(self) -> None:
        s3_payload._s3_client = None

    def test_resolve_s3_uri(self) -> None:
        bucket, key = s3_payload.resolve_s3_reference("s3://receipt-bucket/path/to/receipt%201.jpg", None, None)

        self.assertEqual(bucket, "receipt-bucket")
        self.assertEqual(key, "path/to/receipt 1.jpg")

    def test_resolve_bucket_and_key(self) -> None:
        bucket, key = s3_payload.resolve_s3_reference(None, "receipt-bucket", "path/to/receipt.jpg")

        self.assertEqual(bucket, "receipt-bucket")
        self.assertEqual(key, "path/to/receipt.jpg")

    def test_missing_s3_reference_returns_400(self) -> None:
        with self.assertRaises(HTTPException) as raised:
            s3_payload.resolve_s3_reference(None, "receipt-bucket", None)

        self.assertEqual(raised.exception.status_code, 400)

    def test_s3_download_returns_bytes(self) -> None:
        s3_payload._s3_client = FakeS3Client(body=b"image-bytes")

        data = s3_payload.download_s3_payload("s3://receipt-bucket/path/to/receipt.jpg", None, None)

        self.assertEqual(data, b"image-bytes")
        self.assertEqual(s3_payload._s3_client.bucket, "receipt-bucket")
        self.assertEqual(s3_payload._s3_client.key, "path/to/receipt.jpg")

    def test_s3_download_failure_returns_422_without_object_details(self) -> None:
        s3_payload._s3_client = FailingS3Client()

        with self.assertRaises(HTTPException) as raised:
            s3_payload.download_s3_payload("s3://secret-bucket/private/receipt.jpg", None, None)

        self.assertEqual(raised.exception.status_code, 422)
        self.assertEqual(raised.exception.detail, "Failed to download OCR image from S3")


class FakeS3Client:
    def __init__(self, body: bytes) -> None:
        self.body = body
        self.bucket = None
        self.key = None

    def get_object(self, *, Bucket: str, Key: str):
        self.bucket = Bucket
        self.key = Key
        return {"Body": io.BytesIO(self.body)}


class FailingS3Client:
    def get_object(self, *, Bucket: str, Key: str):
        raise RuntimeError(f"do not leak {Bucket}/{Key}")


if __name__ == "__main__":
    unittest.main()
