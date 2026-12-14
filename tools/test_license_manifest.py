from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class LicenseManifestTest(unittest.TestCase):
    def test_apache_license_is_declared(self):
        license_text = (ROOT / "LICENSE").read_text("utf-8")
        readme = (ROOT / "README.md").read_text("utf-8")
        self.assertIn("Apache License", license_text)
        self.assertIn("Version 2.0", license_text)
        self.assertIn("Apache-2.0](LICENSE)", readme)

    def test_release_certificate_pin_is_64_hex_digits(self):
        pin = (ROOT / "signing/release-cert.sha256").read_text("ascii").strip()
        self.assertRegex(pin, r"^[0-9a-f]{64}$")
        self.assertEqual("476b364714617b44cd01b78a663e7e0f3b130d34d9e96d702082c2dad1f9db97", pin)


if __name__ == "__main__":
    unittest.main()
