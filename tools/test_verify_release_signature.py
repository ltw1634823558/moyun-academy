from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from verify_release_signature import certificate_sha256


class CertificateFingerprintTest(unittest.TestCase):
    def test_normalizes_apksigner_fingerprint(self):
        digest = "476b364714617b44cd01b78a663e7e0f3b130d34d9e96d702082c2dad1f9db97"
        colon = ":".join(digest[i:i + 2] for i in range(0, len(digest), 2)).upper()
        self.assertEqual(digest, certificate_sha256(
            "Signer #1 certificate SHA-256 digest: " + colon))

    def test_rejects_multiple_or_malformed_signers(self):
        valid = "a" * 64
        for report in [
            "no signing certificate",
            f"Signer #1 certificate SHA-256 digest: {valid}\nSigner #2 certificate SHA-256 digest: {valid}",
            "Signer #1 certificate SHA-256 digest: xyz",
        ]:
            with self.subTest(report=report), self.assertRaises(ValueError):
                certificate_sha256(report)


if __name__ == "__main__":
    unittest.main()
