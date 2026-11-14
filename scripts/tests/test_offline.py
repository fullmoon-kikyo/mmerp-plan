"""Delivery completeness, portability and refusal paths without touching live data."""
from contextlib import ExitStack
import copy
import importlib.util
import io
import json
from pathlib import Path
import socket
import tarfile
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('offline', Path(__file__).parents[1] / 'offline.py')
offline = importlib.util.module_from_spec(spec); spec.loader.exec_module(offline)


class OfflineTest(unittest.TestCase):
    def fixture(self, folder):
        root = Path(folder)
        source = {'name': 'mmerp-stack', 'services': {name: {'image': 'old-' + name,
                  'build': {'context': '/source/private'}, 'environment': {}} for name in offline.SERVICES},
                  'secrets': {'old': {'file': '/source/private/secret'}},
                  'networks': {'default': {'name': 'mmerp-stack_default'}},
                  'volumes': {'postgres_data': {'name': 'mmerp-stack_postgres_data'}}}
        source['services']['valkey']['volumes'] = [{'type': 'volume', 'source': 'valkey_data', 'target': '/data'},
            {'type': 'bind', 'source': '/source/private/start.sh', 'target': '/usr/local/bin/stack-valkey.sh'}]
        infos = {name: {'Id': 'sha256:' + digit * 64, 'Os': 'linux', 'Architecture': 'amd64',
                  'Config': {'User': '10001', 'Env': ['FIXTURE=true']}, 'RootFS': {'Layers': ['sha256:' + 'f' * 64]}}
                  for name, digit in zip(offline.SERVICES, 'abcd')}
        images = {name: {'reference': 'mmerp-offline:' + name + '-fixture', 'source_image_id': info['Id'],
                        'runtime_fingerprint': offline.fingerprint(info)} for name, info in infos.items()}
        config = offline.make_compose(source, images, 'mmerp-offline-fixture', 19080, 19443)
        for name in offline.PAYLOAD:
            (root / name).write_text(json.dumps(config) if name == 'compose.json' else 'delivered fixture')
        manifest = {'schema_version': 1, 'platform': offline.PLATFORM, 'project': 'mmerp-offline-fixture',
                    'http_port': 19080, 'https_port': 19443, 'images': images,
                    'files': {name: offline.digest(root / name) for name in offline.PAYLOAD}}
        (root / 'bundle.json').write_text(json.dumps(manifest))
        return root, manifest, config, infos

    def save_manifest(self, root, manifest):
        (root / 'bundle.json').write_text(json.dumps(manifest))

    def test_generated_compose_has_no_source_host_or_registry_dependency(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, config, infos = self.fixture(folder)
            self.assertNotIn('/source/private', json.dumps(config))
            self.assertNotIn('mmerp-stack_', json.dumps(config))
            self.assertTrue(config['networks']['default']['internal'])
            self.assertEqual(config['networks']['gateway'], {})
            self.assertEqual(set(config['services']['gateway']['networks']), {'default', 'gateway'})
            for name in ['postgres', 'valkey', 'app']:
                self.assertNotIn('gateway', config['services'][name].get('networks', {}))
            for name in offline.SERVICES:
                self.assertNotIn('build', config['services'][name])
                self.assertEqual(config['services'][name]['pull_policy'], 'never')
            self.assertEqual(config['secrets']['MES_DB_PASSWORD']['file'], './runtime/secrets/MES_DB_PASSWORD')
            self.assertEqual(offline.verify_bundle(root)['project'], manifest['project'])

    def test_corrupt_or_missing_payload_is_rejected(self):
        for name in ['images.tar', 'compose.json', 'run.py']:
            with self.subTest(name=name), tempfile.TemporaryDirectory() as folder:
                root, manifest, _, _ = self.fixture(folder)
                (root / name).write_text('corrupted')
                with self.assertRaisesRegex(offline.BundleError, 'checksum'): offline.verify_bundle(root)
                (root / name).unlink()
                with self.assertRaisesRegex(offline.BundleError, 'missing'): offline.verify_bundle(root)

    def test_incomplete_inventory_and_unexpected_file_are_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            (root / '.env').write_text('unexpected fixture')
            with self.assertRaisesRegex(offline.BundleError, 'Unexpected'): offline.verify_bundle(root)
            (root / '.env').unlink();del manifest['images']['postgres'];self.save_manifest(root, manifest)
            with self.assertRaisesRegex(offline.BundleError, 'four-service'): offline.verify_bundle(root)

    def test_runtime_directory_is_not_part_of_transferred_payload(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            (root / 'runtime').mkdir();(root / 'runtime/local-state').write_text('onsite fixture')
            self.assertEqual(offline.verify_bundle(root), manifest)

    def test_manifest_cannot_enable_build_or_pull(self):
        for key, value in [('build', {'context': '.'}), ('pull_policy', 'always')]:
            with self.subTest(key=key), tempfile.TemporaryDirectory() as folder:
                root, manifest, config, _ = self.fixture(folder)
                config['services']['app'][key] = value
                (root / 'compose.json').write_text(json.dumps(config))
                manifest['files']['compose.json'] = offline.digest(root / 'compose.json');self.save_manifest(root, manifest)
                with self.assertRaisesRegex(offline.BundleError, 'never build or pull'): offline.verify_bundle(root)

    def test_runtime_identity_survives_index_id_change_but_rejects_content_change(self):
        info = {'Os': 'linux', 'Architecture': 'amd64', 'Config': {'User': '10001'}, 'RootFS': {'Layers': ['a']}, 'Id': 'old'}
        changed = copy.deepcopy(info);changed['Id'] = 'different-index'
        self.assertEqual(offline.fingerprint(info), offline.fingerprint(changed))
        changed['Config']['User'] = 'other'
        self.assertNotEqual(offline.fingerprint(info), offline.fingerprint(changed))
        changed = copy.deepcopy(info);changed['RootFS']['Layers'] = ['b']
        self.assertNotEqual(offline.fingerprint(info), offline.fingerprint(changed))

    def test_project_and_ports_cannot_reuse_development_project(self):
        for args in [('mmerp-stack', 19080, 19443), ('mmerp-offline', 19080, 19080), ('mmerp-offline', 0, 19443)]:
            with self.subTest(args=args), self.assertRaises(offline.BundleError): offline.validate_options(*args)

    def test_archive_requires_every_referenced_config_and_layer(self):
        for missing in [False, True]:
            with self.subTest(missing=missing), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'images.tar'
                rows = [{'RepoTags': [name], 'Config': name + '.json', 'Layers': [name + '.layer']} for name in offline.SERVICES]
                with tarfile.open(path, 'w') as archive:
                    items = {'manifest.json': json.dumps(rows).encode()}
                    for name in offline.SERVICES:
                        items[name + '.json'] = b'{}'
                        if not (missing and name == 'gateway'): items[name + '.layer'] = b'fixture'
                    for name, data in items.items():
                        member = tarfile.TarInfo(name);member.size = len(data);archive.addfile(member, io.BytesIO(data))
                if missing:
                    with self.assertRaisesRegex(offline.BundleError, 'missing'): offline.archive_inventory(path, offline.SERVICES)
                else:self.assertEqual(offline.archive_inventory(path, offline.SERVICES), 4)

    def test_init_is_idempotent_and_incomplete_secrets_are_not_regenerated(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            def command(args, home):
                if '-keyout' in args:
                    Path(args[args.index('-keyout') + 1]).write_text('key fixture')
                    Path(args[args.index('-out') + 1]).write_text('cert fixture')
                return ''
            with patch.object(offline, 'docker', return_value=''), patch.object(offline, 'command', side_effect=command):
                offline.initialize(root, manifest, root / 'runtime/client')
                before={str(p.relative_to(root)):p.read_bytes() for p in (root / 'runtime').rglob('*') if p.is_file()}
                offline.initialize(root, manifest, root / 'runtime/client')
                self.assertEqual(before, {str(p.relative_to(root)):p.read_bytes() for p in (root / 'runtime').rglob('*') if p.is_file()})
                (root / 'runtime/secrets/MES_DB_PASSWORD').unlink()
                with self.assertRaisesRegex(offline.BundleError, 'Incomplete secrets'): offline.initialize(root, manifest, root / 'runtime/client')
                self.assertFalse((root / 'runtime/secrets/MES_DB_PASSWORD').exists())

    def test_existing_volumes_without_original_secrets_refuse_init(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            with patch.object(offline, 'docker', return_value='existing-volume'):
                with self.assertRaisesRegex(offline.BundleError, 'original secrets'): offline.initialize(root, manifest, root / 'runtime/client')

    def test_wrong_server_platform_refused(self):
        with patch.object(offline, 'docker', return_value=json.dumps({'Os': 'linux', 'Arch': 'arm64'})):
            with self.assertRaisesRegex(offline.BundleError, 'platform'): offline.toolchain(Path('/unused'))

    def test_missing_image_has_actionable_preflight_error(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            with patch.object(offline, 'toolchain', return_value={}), patch.object(offline, 'check_runtime_files'), \
                 patch.object(offline, 'inspect_image', side_effect=offline.BundleError('missing')):
                with self.assertRaisesRegex(offline.BundleError, 'run python3 run.py load'): offline.preflight(root, manifest, root / 'runtime/client')

    def test_occupied_port_refused_before_compose_start(self):
        with tempfile.TemporaryDirectory() as folder, socket.socket() as listener:
            listener.bind(('127.0.0.1', 0));listener.listen()
            root, manifest, _, infos = self.fixture(folder);manifest['http_port'] = listener.getsockname()[1]
            def inspect(reference, home):return infos[next(name for name in offline.SERVICES if reference == manifest['images'][name]['reference'])]
            with patch.object(offline, 'toolchain', return_value={}), patch.object(offline, 'check_runtime_files'), \
                 patch.object(offline, 'inspect_image', side_effect=inspect), patch.object(offline, 'docker', return_value=''):
                with self.assertRaisesRegex(offline.BundleError, 'occupied'): offline.preflight(root, manifest, root / 'runtime/client')

    def test_up_explicitly_disables_build_and_pull(self):
        with tempfile.TemporaryDirectory() as folder, ExitStack() as patches:
            root, manifest, _, _ = self.fixture(folder)
            patches.enter_context(patch.object(offline, '__file__', str(root / 'run.py')))
            patches.enter_context(patch.object(offline.sys, 'argv', ['run.py', 'up']))
            patches.enter_context(patch.object(offline, 'preflight', return_value={}))
            reachable = patches.enter_context(patch.object(offline, 'check_gateway'))
            compose = patches.enter_context(patch.object(offline, 'compose', return_value=''))
            self.assertEqual(offline.main(), 0)
            self.assertEqual(compose.call_args.args[3:], ('up', '-d', '--pull', 'never', '--no-build', '--wait', '--wait-timeout', '180'))
            reachable.assert_called_once_with(root, manifest)

    def test_recently_closed_http_connection_does_not_block_restart(self):
        with tempfile.TemporaryDirectory() as folder:
            listener = socket.socket(); listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            listener.bind(('127.0.0.1', 0)); listener.listen(); port = listener.getsockname()[1]
            client = socket.create_connection(('127.0.0.1', port))
            accepted, _ = listener.accept(); accepted.close()
            self.assertEqual(client.recv(1), b''); client.close(); listener.close()
            with socket.socket() as without_reuse:
                with self.assertRaises(OSError): without_reuse.bind(('127.0.0.1', port))
            root, manifest, _, infos = self.fixture(folder); manifest['http_port'] = port
            with socket.socket() as unused:
                unused.bind(('127.0.0.1', 0)); manifest['https_port'] = unused.getsockname()[1]
            def inspect(reference, home): return infos[next(name for name in offline.SERVICES if reference == manifest['images'][name]['reference'])]
            with patch.object(offline, 'toolchain', return_value={}), patch.object(offline, 'check_runtime_files'), \
                 patch.object(offline, 'inspect_image', side_effect=inspect), patch.object(offline, 'docker', return_value=''), \
                 patch.object(offline, 'compose', return_value=''):
                offline.preflight(root, manifest, root / 'runtime/client')

    def test_container_health_alone_does_not_prove_published_https_ready(self):
        with tempfile.TemporaryDirectory() as folder:
            root, manifest, _, _ = self.fixture(folder)
            with patch.object(offline.ssl, 'create_default_context'), patch.object(offline.urllib.request, 'build_opener') as opener:
                opener.return_value.open.side_effect = offline.urllib.error.URLError('port not published')
                with self.assertRaisesRegex(offline.BundleError, 'HTTPS readiness failed'):
                    offline.check_gateway(root, manifest)


if __name__ == '__main__':
    unittest.main()
