"""Regression checks for the image gate's refusal paths; no Docker or network."""
import copy
from datetime import datetime, timezone, timedelta
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('audit_images', Path(__file__).parents[1] / 'audit-images.py')
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class ImageAuditTest(unittest.TestCase):
    def setUp(self):
        self.image_id = 'sha256:' + 'a' * 64
        self.raw = {'SchemaVersion': 2, 'Metadata': {'ImageID': self.image_id,
                    'OS': {'Family': 'ubuntu', 'Name': '24.04', 'EOSL': False}},
                    'Results': [{'Class': 'os-pkgs', 'Packages': [
                        {'Name': 'lib-one', 'Licenses': ['MIT']}, {'Name': 'lib-two'}],
                        'Vulnerabilities': []}]}

    def summarize(self, raw=None):
        return audit.summarize(raw or self.raw, self.image_id)

    def finding(self, severity, **extra):
        self.raw['Results'][0]['Vulnerabilities'].append({
            'VulnerabilityID': 'CVE-fixture', 'PkgName': 'lib-one',
            'InstalledVersion': '1', 'Severity': severity, **extra})

    def test_license_inventory_does_not_imply_enterprise_approval(self):
        result = self.summarize()
        self.assertTrue(result['gate_passed'])
        self.assertEqual(result['package_license_counts'], {'MIT': 1})
        self.assertEqual(result['packages_without_license_metadata'], 1)
        self.assertEqual(result['license_review'], 'pending_enterprise_review')

    def test_fixed_and_unfixed_high_critical_are_both_blocking(self):
        for severity in ['HIGH', 'CRITICAL']:
            for fixed in ['', '2.0']:
                with self.subTest(severity=severity, fixed=fixed):
                    raw = copy.deepcopy(self.raw)
                    raw['Results'][0]['Vulnerabilities'] = [{'Severity': severity, 'FixedVersion': fixed}]
                    self.assertFalse(self.summarize(raw)['gate_passed'])

    def test_lower_severities_retained_without_hiding_findings(self):
        for severity in ['LOW', 'MEDIUM']:
            self.finding(severity)
        result = self.summarize()
        self.assertTrue(result['gate_passed'])
        self.assertEqual(len(result['findings']), 2)
        self.assertEqual(result['vulnerabilities']['MEDIUM'], 1)

    def test_unknown_severity_and_eol_fail_gate(self):
        self.finding('UNKNOWN')
        self.assertFalse(self.summarize()['gate_passed'])
        self.raw['Results'][0]['Vulnerabilities'] = []
        self.raw['Metadata']['OS']['EOSL'] = True
        self.assertFalse(self.summarize()['gate_passed'])

    def test_invalid_report_is_not_a_clean_scan(self):
        cases = []
        for field, value in [('SchemaVersion', 9), ('Results', [])]:
            raw = copy.deepcopy(self.raw); raw[field] = value; cases.append(raw)
        raw = copy.deepcopy(self.raw); raw['Metadata']['ImageID'] = 'other'; cases.append(raw)
        raw = copy.deepcopy(self.raw); raw['Metadata']['OS'] = {}; cases.append(raw)
        raw = copy.deepcopy(self.raw); raw['Results'][0]['Vulnerabilities'] = [{'Severity': 'invented'}]; cases.append(raw)
        raw = copy.deepcopy(self.raw); raw['Results'][0]['ExperimentalModifiedFindings'] = [{}]; cases.append(raw)
        raw = copy.deepcopy(self.raw); raw['Results'].append({'Class': 'lang-pkgs', 'Vulnerabilities': [{'Severity': 'HIGH'}]}); cases.append(raw)
        for raw in cases:
            with self.subTest(raw=raw), self.assertRaises(audit.AuditError):
                self.summarize(raw)

    def test_database_freshness_and_clock_checks(self):
        now = datetime(2026, 11, 14, tzinfo=timezone.utc)
        with tempfile.TemporaryDirectory() as folder, patch.object(audit, 'STATE', Path(folder)):
            db = Path(folder) / 'cache/db'; db.mkdir(parents=True)
            (db / 'trivy.db').write_bytes(b'fixture')
            for updated, next_update, valid in [
                (now - timedelta(hours=1), now + timedelta(hours=5), True),
                (now - timedelta(hours=25), now + timedelta(hours=5), False),
                (now - timedelta(hours=1), now, False),
                (now + timedelta(hours=1), now + timedelta(hours=5), False)]:
                (db / 'metadata.json').write_text(json.dumps({'Version': 2,
                    'UpdatedAt': updated.isoformat(), 'NextUpdate': next_update.isoformat()}))
                if valid:
                    self.assertIn('sha256', audit.database(now))
                else:
                    with self.assertRaises(audit.AuditError): audit.database(now)

    def test_tampered_binary_rejected_before_execution(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'trivy'; path.write_bytes(b'tampered')
            with patch.object(audit, 'BINARY', path), patch.object(audit, 'command') as command:
                with self.assertRaises(audit.AuditError): audit.scanner()
                command.assert_not_called()

    def test_failure_replaces_previous_passing_summary(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(audit, 'STATE', Path(folder)):
            output = Path(folder) / 'summary.json'
            output.write_text('{"gate_passed": true}')
            with patch.object(audit, 'scanner', side_effect=audit.AuditError('fixture_scanner_missing')):
                self.assertEqual(audit.execute('scan'), 2)
            result = json.loads(output.read_text())
            self.assertFalse(result['scan_completed'])
            self.assertFalse(result['gate_passed'])
            self.assertEqual(result['services'], {})

    def test_host_scanner_environment_and_secrets_are_not_inherited(self):
        with patch.dict(audit.os.environ, {'TRIVY_IGNORE_UNFIXED': 'true', 'TRIVY_SERVER': 'https://untrusted',
                        'MES_DB_PASSWORD': 'fixture-secret', 'DOCKER_CONTEXT': 'remote'}, clear=True):
            result = audit.environment()
        self.assertNotIn('TRIVY_IGNORE_UNFIXED', result)
        self.assertNotIn('TRIVY_SERVER', result)
        self.assertNotIn('MES_DB_PASSWORD', result)
        self.assertNotIn('DOCKER_CONTEXT', result)
        self.assertEqual(result['DOCKER_HOST'], 'unix:///var/run/docker.sock')

    def test_image_references_platform_and_build_ids_are_verified(self):
        references = {'postgres': 'postgres:18.6@sha256:' + 'b' * 64,
                      'valkey': 'valkey/valkey:8.1.11@sha256:' + 'c' * 64,
                      'app': 'mmerp-app:0.0.1-stage0', 'gateway': 'mmerp-gateway:0.0.1-stage0'}
        config = {'services': {key: {'image': value} for key, value in references.items()}}
        for key in ['app', 'gateway']:
            config['services'][key]['build'] = {'context': 'fixture'}
        infos = {reference: {'Id': self.image_id, 'Os': 'linux', 'Architecture': 'amd64',
                            'RepoDigests': [reference]} for reference in references.values()}
        for key in ['postgres', 'valkey']:
            reference = references[key]
            infos[reference]['RepoDigests'] = [reference.split('@')[0].rsplit(':', 1)[0] + '@' + reference.split('@')[1]]
        with tempfile.TemporaryDirectory() as folder, patch.object(audit, 'ROOT', Path(folder)):
            manifest = Path(folder) / '.local/stack/build-manifest.json'
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({'images': {references[key]: self.image_id for key in ['app', 'gateway']}}))
            def command(args):
                return json.dumps(config if args[-1] == 'json' else [infos[args[-1]]])
            with patch.object(audit, 'command', side_effect=command):
                self.assertEqual(set(audit.targets()), set(audit.SERVICES))
                infos[references['app']]['Id'] = 'changed'
                with self.assertRaisesRegex(audit.AuditError, 'build_manifest'): audit.targets()
                infos[references['app']]['Id'] = self.image_id
                infos[references['postgres']]['RepoDigests'] = []
                with self.assertRaisesRegex(audit.AuditError, 'digest_mismatch'): audit.targets()
                infos[references['postgres']]['RepoDigests'] = ['postgres@sha256:' + 'b' * 64]
                infos[references['gateway']]['Architecture'] = 'arm64'
                with self.assertRaisesRegex(audit.AuditError, 'platform_mismatch'): audit.targets()

    def test_patched_infrastructure_requires_build_manifest_image_id(self):
        references = {key: 'mmerp-' + key + ':fixture' for key in audit.SERVICES}
        config = {'services': {key: {'image': value, 'build': {'context': 'fixture'}}
                              for key, value in references.items()}}
        infos = {reference: {'Id': self.image_id, 'Os': 'linux', 'Architecture': 'amd64',
                            'RepoDigests': []} for reference in references.values()}
        with tempfile.TemporaryDirectory() as folder, patch.object(audit, 'ROOT', Path(folder)):
            manifest = Path(folder) / '.local/stack/build-manifest.json'
            manifest.parent.mkdir(parents=True)
            expected = {ref: self.image_id for ref in references.values()}
            manifest.write_text(json.dumps({'images': expected}))
            def command(args):
                return json.dumps(config if args[-1] == 'json' else [infos[args[-1]]])
            with patch.object(audit, 'command', side_effect=command):
                self.assertEqual(set(audit.targets()), set(audit.SERVICES))
                for service in ['postgres', 'valkey']:
                    with self.subTest(service=service):
                        infos[references[service]]['Id'] = 'tampered'
                        with self.assertRaisesRegex(audit.AuditError, 'build_manifest'): audit.targets()
                        infos[references[service]]['Id'] = self.image_id
                        manifest.write_text(json.dumps({'images': {k: v for k, v in expected.items() if k != references[service]}}))
                        with self.assertRaisesRegex(audit.AuditError, 'build_manifest'): audit.targets()
                        manifest.write_text(json.dumps({'images': expected}))

    def test_gate_scans_all_four_images_even_when_first_has_high_findings(self):
        images = {key: {'image_id': self.image_id} for key in audit.SERVICES}
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder); state = root / '.local/image-audit'; state.mkdir(parents=True)
            invocations = []
            def command(args, **kwargs):
                output = Path(args[args.index('--output') + 1])
                raw = copy.deepcopy(self.raw)
                if not invocations: raw['Results'][0]['Vulnerabilities'] = [{'Severity': 'HIGH'}]
                output.write_text(json.dumps(raw))
                invocations.append(args)
                return ''
            with patch.object(audit, 'ROOT', root), patch.object(audit, 'STATE', state), \
                 patch.object(audit, 'scanner', return_value=['fixture-trivy']), \
                 patch.object(audit, 'database', return_value={'sha256': 'fixture'}), \
                 patch.object(audit, 'targets', return_value=images), \
                 patch.object(audit, 'command', side_effect=command):
                self.assertEqual(audit.execute('scan'), 1)
            result = json.loads((state / 'summary.json').read_text())
            self.assertTrue(result['scan_completed'])
            self.assertFalse(result['gate_passed'])
            self.assertEqual(set(result['services']), set(audit.SERVICES))
            self.assertEqual(len(invocations), 4)
            for args in invocations:
                self.assertIn('--offline-scan', args)
                self.assertIn('--skip-db-update', args)
                self.assertEqual(args[args.index('--image-src') + 1], 'docker')
                self.assertEqual(args[args.index('--ignorefile') + 1], '')
                self.assertEqual(args[-1], self.image_id)


if __name__ == '__main__':
    unittest.main()
