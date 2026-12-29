import hashlib
import importlib.util
import json
import re
import subprocess
import tempfile
import unittest
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("natives", ROOT / "scripts/check-natives.py")
natives = importlib.util.module_from_spec(spec)
spec.loader.exec_module(natives)


class BuildContractsTest(unittest.TestCase):
    def test_native_libraries_require_full_linker_hardening(self):
        import struct
        from android_elf import verify_hardening

        def fixture(load_flags=5, stack_flags=6, dynamic_flags=8):
            data = bytearray(320)
            data[:6] = b"\x7fELF\x02\x01"
            struct.pack_into("<HH", data, 16, 3, 183)
            struct.pack_into("<Q", data, 32, 64)
            struct.pack_into("<HH", data, 54, 56, 4)
            for index, (kind, flags, offset, length, alignment) in enumerate((
                    (1, load_flags, 0, len(data), 16384),
                    (0x6474E551, stack_flags, 0, 0, 16),
                    (0x6474E552, 4, 288, 32, 1),
                    (2, 6, 288, 32, 8))):
                struct.pack_into("<IIQQQQQQ", data, 64 + index * 56,
                                 kind, flags, offset, 0, 0, length, length, alignment)
            struct.pack_into("<qQqQ", data, 288, 30, dynamic_flags, 0, 0)
            return data

        verify_hardening(fixture(), "arm64-v8a")
        for kwargs in ({"load_flags": 7}, {"stack_flags": 7}, {"dynamic_flags": 0}):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                verify_hardening(fixture(**kwargs), "arm64-v8a")

    def test_private_components_and_backup_policy_are_explicit(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        root = ROOT / "app/src/main"
        app = ET.parse(root / "AndroidManifest.xml").getroot().find("application")
        self.assertEqual("false", app.get(ns + "allowBackup"))
        self.assertEqual("@xml/backup_rules", app.get(ns + "fullBackupContent"))
        self.assertEqual("@xml/data_extraction_rules", app.get(ns + "dataExtractionRules"))
        for component in ("app.farvater.vpn.vpn.VpnWidget", "app.farvater.vpn.vpn.BootReceiver",
                          "app.farvater.vpn.vpn.ToggleActivity", "app.farvater.vpn.vpn.FarvaterVpnService"):
            declaration = next(child for child in app if child.get(ns + "name") == component)
            self.assertEqual("false", declaration.get(ns + "exported"))
        domains = {"root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref"}
        legacy = ET.parse(root / "res/xml/backup_rules.xml").getroot()
        modern = ET.parse(root / "res/xml/data_extraction_rules.xml").getroot()
        for section in (legacy, modern.find("cloud-backup"), modern.find("device-transfer")):
            self.assertEqual(domains, {entry.get("domain") for entry in section.findall("exclude") if entry.get("path") == "."})

    def test_dex_modified_utf8_does_not_hide_jni_methods(self):
        spec = importlib.util.spec_from_file_location("apk", ROOT / "scripts/check-release-apk.py")
        apk = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(apk)
        dump = (b"Class #0\nClass descriptor : 'Lexample/Bridge;'\n"
                b"literal: '\xc0\x80'\nname : 'start'\ntype : '()V'\naccess : 0x0001 (PUBLIC)\n")
        self.assertEqual({"Lexample/Bridge;": [("start", "()V", "PUBLIC")]}, apk.dex_classes(dump))

    def test_hev_source_and_recursive_dependencies_must_match_clean_pins(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, module = root / "source", root / "module"
            def git(path, *args):
                return subprocess.check_output(["git", "-C", str(path),
                    "-c", "user.name=Fixture", "-c", "user.email=fixture@example.test",
                    "-c", "protocol.file.allow=always", *args], text=True, stderr=subprocess.DEVNULL).strip()
            for path in (source, module):
                path.mkdir()
                git(path, "init", "-q")
                (path / "code.c").write_text("synthetic source\n")
                git(path, "add", "code.c")
                git(path, "commit", "-qm", "Fixture")
            git(source, "submodule", "add", str(module), "third-part/library")
            git(source, "commit", "-qam", "Dependency")
            (root / "scripts").mkdir()
            pin = {"hevCommit": git(source, "rev-parse", "HEAD"),
                "hevSubmodules": {"third-part/library": git(module, "rev-parse", "HEAD")}}
            (root / "scripts/native-versions.json").write_text(json.dumps(pin))
            natives.verify_hev_source(source, root)
            for path in (source / "code.c", source / "third-part/library/code.c"):
                original = path.read_text()
                path.write_text("modified source\n")
                with self.assertRaises(ValueError):
                    natives.verify_hev_source(source, root)
                path.write_text(original)
            unexpected = source / "unexpected.c"
            unexpected.write_text("additional build input\n")
            with self.assertRaises(ValueError):
                natives.verify_hev_source(source, root)
            unexpected.unlink()
            dependency = source / "third-part/library"
            (dependency / "code.c").write_text("new dependency revision\n")
            git(dependency, "commit", "-qam", "Changed dependency")
            git(source, "commit", "-qam", "Changed root")
            pin["hevCommit"] = git(source, "rev-parse", "HEAD")
            (root / "scripts/native-versions.json").write_text(json.dumps(pin))
            with self.assertRaises(ValueError):
                natives.verify_hev_source(source, root)

    def native_fixture(self, root, missing=None, wrong=None):
        module = "v1.0.0-0.20260101000000-0123456789ab"
        for name in natives.FILES:
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(name.encode())
        aar = root / natives.FILES[0]
        with zipfile.ZipFile(aar, "w") as archive:
            for abi in natives.ABIS:
                if abi == missing:
                    continue
                version = "v0.0.0" if abi == wrong else module
                archive.writestr(f"jni/{abi}/libgojni.so",
                    b"\x7fELF" + f"dep\tgithub.com/xtls/xray-core\t{version}\th1:synthetic\n".encode())
        (root / "scripts").mkdir(exist_ok=True)
        pin = {"aarSha256": hashlib.sha256(aar.read_bytes()).hexdigest(), "xrayModuleVersion": module}
        (root / "scripts/native-versions.json").write_text(json.dumps(pin))

    def test_android_arm64_requires_16_kib_load_segments(self):
        import struct
        from android_elf import verify_elf

        library = bytearray(120)
        library[:6] = b"\x7fELF\x02\x01"
        struct.pack_into("<H", library, 18, 183)
        struct.pack_into("<Q", library, 32, 64)
        struct.pack_into("<HH", library, 54, 56, 1)
        struct.pack_into("<I", library, 64, 1)
        struct.pack_into("<Q", library, 112, 16384)
        verify_elf(library, "arm64-v8a")
        with self.assertRaises(ValueError):
            verify_elf(library, "x86_64")
        struct.pack_into("<Q", library, 112, 4096)
        with self.assertRaises(ValueError):
            verify_elf(library, "arm64-v8a")

    def test_correct_hash_with_missing_abi_is_rejected(self):
        for abi in natives.ABIS:
            with self.subTest(abi=abi), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                self.native_fixture(root, missing=abi)
                with self.assertRaises(ValueError):
                    natives.verify_aar(root)

    def test_core_revision_is_verified_for_every_abi(self):
        for abi in natives.ABIS:
            with self.subTest(abi=abi), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                self.native_fixture(root, wrong=abi)
                with self.assertRaises(ValueError):
                    natives.verify_aar(root)

    def test_actions_are_pinned_and_jobs_have_explicit_permissions(self):
        for path in (ROOT / ".github/workflows").glob("*.yml"):
            text = path.read_text()
            self.assertIn("permissions: {}", text, path.name)
            for action in re.findall(r"uses:\s*(\S+)", text):
                self.assertRegex(action, r"^[\w.-]+/[\w./-]+@[0-9a-f]{40}$", path.name)
            jobs = text.split("\njobs:\n", 1)[1]
            for job in re.split(r"\n(?=  [\w-]+:\n)", jobs):
                self.assertRegex(job, r"\n    permissions:\n      contents: (read|write)\n", path.name)

    def test_release_version_is_validated_as_data(self):
        text = (ROOT / ".github/workflows/release.yml").read_text()
        self.assertIn('"-PfarvaterVersion=$TAG"', text)
        self.assertNotIn("-PfarvaterVersion=${{", text)
        self.assertIn("TAG: ${{ needs.check.outputs.tag }}", text)
        lines = text.splitlines()
        start = next(i for i, line in enumerate(lines) if 'TAG="${GITHUB_REF_NAME##*/}"' in line)
        script = "\n".join(line.strip() for line in lines[start:start + 2])
        for name in ("v1.0.31", "release/v1.0.31", "test/v1.0.31-beta5"):
            self.assertEqual(0, subprocess.run(["bash", "-c", script], env={"GITHUB_REF_NAME": name}).returncode)
        for name in ("v01.0.31", "v1.0", "v1.0.31-beta0", "v1.0.31;true", "v1.0.31$(true)", "v1.0.31\nINJECTED=yes"):
            self.assertNotEqual(0, subprocess.run(["bash", "-c", script], env={"GITHUB_REF_NAME": name}).returncode)

    def test_cache_always_verifies_digests(self):
        development = (ROOT / ".github/workflows/build.yml").read_text()
        self.assertEqual(2, development.count("run: python3 scripts/check-natives.py"))
        self.assertEqual(2, development.count("            app/libs/natives-sha256.json"))
        self.assertNotRegex(development, r"if:.*\n\s+run: python3 scripts/check-natives.py")

        signed = (ROOT / ".github/workflows/release.yml").read_text()
        self.assertNotIn("actions/cache@", signed)
        self.assertNotIn("cache-hit", signed)
        self.assertIn("cache-disabled: true", signed)
        self.assertIn("gradle --no-build-cache", signed)
        self.assertIn("run: ./scripts/fetch-natives.sh", signed)
        self.assertIn("run: python3 scripts/check-natives.py", signed)
        self.assertIn('[[ "$signer" == "$expected_cert" ]]', signed)

    def test_android_signer_formats_check_the_same_single_certificate(self):
        lines = (ROOT / ".github/workflows/release.yml").read_text().splitlines()
        start = next(i for i, line in enumerate(lines) if "'Number of signers: 1'" in line)
        script = "\n".join(line.strip() for line in lines[start:start + 3])
        digest = "ab" * 32
        for label in ("Signer #1", "V3.0 Signer:"):
            for count, actual, expected_status in ((1, digest, 0), (1, "00" * 32, 1), (2, digest, 1)):
                schemes = f"Number of signers: {count}\n{label} certificate SHA-256 digest: {actual}"
                status = subprocess.run(["bash", "-c", script],
                    env={"expected_cert": digest, "schemes": schemes}, stdout=subprocess.DEVNULL).returncode
                self.assertEqual(expected_status, status)

    def test_cache_corruption_or_manifest_substitution_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.native_fixture(root)
            natives.verify(root, record=True)
            natives.verify(root)
            for name in natives.FILES:
                path = root / name
                data = path.read_bytes()
                path.write_bytes(data + b"changed")
                with self.assertRaises(ValueError):
                    natives.verify(root)
                path.write_bytes(data)
            aar = root / natives.FILES[0]
            original = aar.read_bytes()
            manifest = root / "app/libs/natives-sha256.json"
            aar.write_bytes(b"old AAR with matching old manifest")
            stale = json.loads(manifest.read_text())
            stale[natives.FILES[0]] = hashlib.sha256(aar.read_bytes()).hexdigest()
            manifest.write_text(json.dumps(stale))
            with self.assertRaises(ValueError):
                natives.verify(root)
            with self.assertRaises(ValueError):
                natives.verify(root, record=True)
            aar.write_bytes(original)
            natives.verify(root, record=True)
            manifest.write_text(json.dumps({"../../outside": "00" * 32}))
            with self.assertRaises(ValueError):
                natives.verify(root)


    def test_update_feed_matches_the_application_id_and_preserves_legacy_feeds(self):
        gradle = (ROOT / "app/build.gradle.kts").read_text()
        updates = (ROOT / "app/src/main/java/app/farvater/vpn/data/Updates.kt").read_text()
        release = (ROOT / ".github/workflows/release.yml").read_text()
        self.assertIn('applicationId = "farvater.app"', gradle)
        self.assertIn('namespace = "app.farvater.vpn"', gradle)
        self.assertIn('isForApplication(BuildConfig.APPLICATION_ID)', updates)
        self.assertEqual(3, updates.count('farvater-update.json'))
        self.assertIn('cp dist/farvater-update.json upd/farvater-update.json', release)
        self.assertNotRegex(release, r'dist/(?!farvater-)[\w-]+-update\.json')
        self.assertNotIn('dist/update.json', release)
        self.assertIn("name='farvater[.]app'", release)

    def test_launcher_and_providers_keep_the_namespace_separate_from_the_package(self):
        import xml.etree.ElementTree as ET
        android = "{http://schemas.android.com/apk/res/android}"
        app = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").find("application")
        self.assertEqual("@string/app_name", app.get(android + "label"))
        self.assertEqual("false", app.get(android + "allowBackup"))
        aliases = app.findall("activity-alias")
        self.assertTrue(aliases)
        for alias in aliases:
            self.assertEqual("app.farvater.vpn.FarvaterActivity", alias.get(android + "targetActivity"))
            self.assertTrue(alias.get(android + "name").startswith("app.farvater.vpn."))
        providers = app.findall("provider")
        self.assertEqual({"${applicationId}." + suffix for suffix in ("apk", "files", "probes")},
                         {item.get(android + "authorities") for item in providers})
        for item in providers:
            self.assertEqual("false", item.get(android + "exported"))

    def test_manifest_requires_all_variants_and_matches_gradle_versions(self):
        for version, code in (("1.0.36", 10036), ("1.0.36-beta2", 10035)):
            with self.subTest(version=version), tempfile.TemporaryDirectory() as directory:
                dest = Path(directory)
                args = ["python3", str(ROOT / "scripts/make-update-json.py"), version,
                        "farvater-app/farvater", "v" + version, str(dest / "notes"), directory]
                for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64", "universal"):
                    (dest / f"Farvater-{version}-{abi}.apk").write_bytes(abi.encode())
                manifest = json.loads(subprocess.check_output(args))
                self.assertEqual("farvater.app", manifest["applicationId"])
                self.assertEqual(code, manifest["versionCode"])
                self.assertEqual(version, manifest["versionName"])
                self.assertEqual(5, len(manifest["assets"]))
                for abi, asset in manifest["assets"].items():
                    self.assertEqual(len(abi), asset["size"])
                    self.assertEqual(hashlib.sha256(abi.encode()).hexdigest(), asset["sha256"])
                    self.assertTrue(asset["url"].endswith(f"/v{version}/Farvater-{version}-{abi}.apk"))
                (dest / f"Farvater-{version}-x86.apk").unlink()
                self.assertNotEqual(0, subprocess.run(args, capture_output=True).returncode)

    def test_release_signing_preflight_checks_secrets_and_pinned_certificate(self):
        release = (ROOT / ".github/workflows/release.yml").read_text()
        gradle = (ROOT / "app/build.gradle.kts").read_text()
        for text in (release, gradle):
            self.assertNotRegex(text, r"secrets\.[A-Z0-9]+_KEY(?:STORE)?_")
            self.assertNotIn("FARVATER_KEY", text)
            self.assertNotIn("keystore.properties", text)
            self.assertIn("FARVATER_APP_KEYSTORE_PASSWORD", text)
            self.assertIn("signing/farvater.app.sha256", text)
            self.assertIn("PKCS12", text)
            self.assertIn("farvater.app", text)
        self.assertIn("environment: farvater-app-release", release)
        self.assertIn("secrets.FARVATER_APP_KEYSTORE_BASE64", release)
        self.assertIn("keytool -exportcert", release)
        self.assertIn("trap 'rm -f", release)
        self.assertIn('[[ "$actual" == "$expected_cert" ]]', release)
        self.assertIn('[[ "$signer" == "$expected_cert" ]]', release)
        self.assertLess(release.index(":app:assembleRelease"), release.index("secrets.FARVATER_APP_KEYSTORE"))
        self.assertLess(release.index("keytool -exportcert"), release.index('apksigner" sign'))
        self.assertNotIn("b0a472bf916a9eaf", release.lower())
        self.assertIn("HexFormat.of().formatHex(digest) == pin", gradle)

    def test_new_key_requires_a_terminal_and_never_replaces_a_directory(self):
        script = ROOT / "scripts/create-release-key.sh"
        subprocess.run(["bash", "-n", script], check=True)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "owner"
            status = subprocess.run(["bash", script, path], stdin=subprocess.DEVNULL, capture_output=True)
            self.assertNotEqual(0, status.returncode)
            self.assertFalse(path.exists())
            self.assertIn('mkdir -m 700 -- "$dir"', script.read_text())


if __name__ == "__main__":
    unittest.main()
