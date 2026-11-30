"""Regression tests for byte-exact staged Pages readback."""

import json
import struct
import unittest
from unittest.mock import patch

import verify_development_gallery as verify


class StagedReadbackTest(unittest.TestCase):
    def setUp(self):
        self.revision = 'a' * 40
        self.raw = verify.original_media_base(self.revision)
        self.image = 'development/levels/previews/test.png'
        self.animation = 'development/levels/previews/test.webm'
        self.png = b'\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR' + struct.pack('>II', 1, 1)
        self.clip = b'original video'
        items = [
            dict(path='development/levels/previews/other.png'),
            dict(path=self.image, url=self.image, width=1, height=1, sha256=verify.digest(self.png),
                 animation=dict(url=self.animation, sha256=verify.digest(self.clip))),
        ]
        self.documents = {
            'index.html': b'project landing',
            verify.GALLERY: f'const originalCapture=path=>{json.dumps(self.raw)}+path;'.encode(),
            verify.MANIFEST: json.dumps(dict(images=items)).encode(),
        }
        self.receipt = dict(version=1, commit=self.revision, files={
            name: verify.digest(data) for name, data in self.documents.items()
        })
        self.responses = {verify.BASE + path: data for path, data in self.documents.items()}
        self.responses.update({self.raw + self.image: self.png, self.raw + self.animation: self.clip})

    def read(self, url, retries, full=True):
        return self.responses[url]

    def test_exact_documents_and_immutable_media_sample(self):
        with patch.object(verify, 'read_url', side_effect=self.read) as read:
            report = verify.verify(self.revision, self.receipt, sample_size=1)

        self.assertEqual(set(report['documents_verified']), set(self.documents))
        self.assertEqual((report['image_count'], report['checked_image_count']), (2, 1))
        self.assertEqual(report['media_verification'], 'sampled')
        self.assertTrue(report['checks'][0]['full_sha256_verified'])
        self.assertEqual(report['checks'][0]['animation_urls_verified'], [self.animation])
        self.assertEqual({call.args[0] for call in read.call_args_list}, set(self.responses))

    def test_stale_deployed_document(self):
        self.responses[verify.BASE + verify.GALLERY] = b'old site'
        with patch.object(verify, 'read_url', side_effect=self.read), patch.object(verify.time, 'sleep'):
            with self.assertRaisesRegex(ValueError, 'differs from staged artifact'):
                verify.verify(self.revision, self.receipt, sample_size=1)

    def test_wrong_revision_in_deployed_media_binding(self):
        wrong = self.documents[verify.GALLERY].replace(self.revision.encode(), b'b' * 40)
        self.responses[verify.BASE + verify.GALLERY] = wrong
        self.receipt['files'][verify.GALLERY] = verify.digest(wrong)
        with patch.object(verify, 'read_url', side_effect=self.read):
            with self.assertRaisesRegex(ValueError, 'does not pin its original media'):
                verify.verify(self.revision, self.receipt, sample_size=1)

    def test_changed_original_bytes(self):
        self.responses[self.raw + self.image] = self.png + b'altered'
        with patch.object(verify, 'read_url', side_effect=self.read):
            with self.assertRaisesRegex(ValueError, 'PNG SHA-256 differs'):
                verify.verify(self.revision, self.receipt, sample_size=1)


if __name__ == '__main__':
    unittest.main()
