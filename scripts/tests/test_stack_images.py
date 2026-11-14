"""Protect the rollback images before mutable build tags are replaced."""
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from contextlib import ExitStack
import hashlib

spec = importlib.util.spec_from_file_location('stack_images', Path(__file__).parents[1] / 'stack.py')
stack = importlib.util.module_from_spec(spec); spec.loader.exec_module(stack)


class StackImagesTest(unittest.TestCase):
    def test_actual_git_revision_and_dirty_state_are_recorded(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            def git(*args):
                return subprocess.run(['git', *args], cwd=root, check=True, capture_output=True, text=True).stdout.strip()
            git('init', '-b', 'main')
            git('config', 'user.name', 'Stage0 fixture')
            git('config', 'user.email', 'stage0-fixture@example.invalid')
            with patch.object(stack, 'ROOT', root):
                self.assertEqual(stack.git_provenance(), {'git_commit': None, 'git_worktree_dirty': True})
                (root / 'source.txt').write_text('committed fixture')
                git('add', 'source.txt');git('commit', '-m', 'fixture baseline')
                revision = git('rev-parse', 'HEAD')
                self.assertEqual(stack.git_provenance(), {'git_commit': revision, 'git_worktree_dirty': False})
                (root / 'source.txt').write_text('changed fixture')
                self.assertEqual(stack.git_provenance(), {'git_commit': revision, 'git_worktree_dirty': True})

    def fixture(self, folder):
        root = Path(folder)
        for name, data in {
            'backend/src/main/Fixture.java': 'before',
            'backend/target/mes-0.0.1-SNAPSHOT.jar': 'verified jar fixture',
            'frontend/apps/web-naive/dist/index.html': '<html>verified fixture</html>',
            'frontend/LICENSE': 'MIT fixture',
            'deploy/stack/nginx.conf': '# fixture',
            **{'deploy/stack/' + name + '.Dockerfile': 'FROM scratch' for name in ['backend', 'gateway', 'postgres', 'valkey']},
        }.items():
            path = root / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(data)
        state = root / '.local/stack'; state.mkdir(parents=True)
        for name in stack.SECRET_NAMES:
            path = state / 'secrets' / name; path.parent.mkdir(exist_ok=True); path.write_text('isolated-test-secret-' + 'x' * 32)
        images = {'mmerp-' + name + ':fixture': 'sha256:' + digit * 64
                  for name, digit in zip(['postgres', 'valkey', 'app', 'gateway'], 'abcd')}
        services = {name: {'image': ref, 'build': {'context': 'fixture'}}
                    for name, ref in zip(['postgres', 'valkey', 'app', 'gateway'], images)}
        source = root / 'backend/src/main/Fixture.java'
        def inputs():
            return {'source': hashlib.sha256(source.read_bytes()).hexdigest()}
        def artifact_state(component):
            paths = [root / 'backend/target/mes-0.0.1-SNAPSHOT.jar'] if component == 'backend' else list((root / 'frontend/apps/web-naive/dist').rglob('*'))
            return {'inputs': inputs(), 'outputs': {str(p.relative_to(root)): stack.digest(p) for p in paths if p.is_file()}, 'tool_version_hash': 'fixture'}
        receipt = {component: artifact_state(component) for component in ['backend', 'frontend']}
        (state / 'artifact-validation.json').write_text(json.dumps(receipt))
        original = json.dumps({'source_inputs': inputs(), 'images': images}).encode()
        (state / 'build-manifest.json').write_bytes(original)
        return root, state, images, services, source, inputs, artifact_state, original

    def test_incomplete_manifest_cannot_start_compose(self):
        with tempfile.TemporaryDirectory() as folder, ExitStack() as patches:
            root, state, images, services, source, inputs, artifact_state, original = self.fixture(folder)
            manifest = json.loads(original); manifest['images'].pop('mmerp-postgres:fixture')
            (state / 'build-manifest.json').write_text(json.dumps(manifest))
            commands = []
            def run(args, **kwargs):
                commands.append(args)
                value = {'services': services} if 'config' in args else [{'Id': images.get(args[-1])}]
                return subprocess.CompletedProcess(args, 0, stdout=json.dumps(value))
            for name, value in [('ROOT', root), ('STATE', state), ('inputs', inputs), ('initialize', lambda: None),
                                ('docker_env', lambda: {}), ('run', run)]:
                patches.enter_context(patch.object(stack, name, value))
            patches.enter_context(patch.object(stack.sys, 'argv', ['stack.py', 'up']))
            with self.assertRaisesRegex(RuntimeError, 'cover|incomplete'):
                stack.main()
            self.assertFalse(any('up' in args for args in commands))

    def test_source_change_during_docker_build_preserves_previous_manifest(self):
        self.rejected_build_mutation('backend/src/main/Fixture.java')

    def rejected_build_mutation(self, relative_path=None, copy_tamper=None, replace_failure=False):
        with tempfile.TemporaryDirectory() as folder, ExitStack() as patches:
            root, state, images, services, source, inputs, artifact_state, original = self.fixture(folder)
            commands = []
            def run(args, **kwargs):
                commands.append(args)
                if args[0] == 'javac':
                    (Path(args[args.index('-d') + 1]) / 'HttpProbe.class').write_bytes(b'fixture')
                if args == stack.COMPOSE + ['build'] and relative_path:
                    (root / relative_path).write_text('changed while Docker was building')
                value = {'services': services} if 'config' in args else [{'Id': images.get(args[-1])}]
                return subprocess.CompletedProcess(args, 0, stdout=json.dumps(value))
            for name, value in [('ROOT', root), ('STATE', state), ('inputs', inputs), ('artifact_state', artifact_state),
                                ('initialize', lambda: None), ('docker_env', lambda: {}), ('run', run),
                                ('retain_verified_images', lambda: {}), ('validate_artifacts', lambda: None)]:
                patches.enter_context(patch.object(stack, name, value))
            if copy_tamper == 'jar':
                copy = stack.shutil.copy2
                def copy_jar(src, dst, **kwargs):
                    result = copy(src, dst, **kwargs)
                    if Path(dst).name == 'application.jar': Path(dst).write_bytes(b'corrupted staged jar')
                    return result
                patches.enter_context(patch.object(stack.shutil, 'copy2', copy_jar))
            elif copy_tamper == 'frontend':
                copy = stack.shutil.copytree
                def copy_frontend(src, dst, **kwargs):
                    result = copy(src, dst, **kwargs)
                    (Path(dst) / 'unverified.js').write_text('extra staged file')
                    return result
                patches.enter_context(patch.object(stack.shutil, 'copytree', copy_frontend))
            if replace_failure:
                patches.enter_context(patch.object(Path, 'replace', side_effect=OSError('fixture_replace_failure')))
                with self.assertRaises(OSError): stack.build()
            else:
                with self.assertRaisesRegex(RuntimeError, 'changed|differ'):
                    stack.build()
            self.assertEqual((state / 'build-manifest.json').read_bytes(), original)
            if copy_tamper:
                self.assertNotIn(stack.COMPOSE + ['build'], commands)

    def test_artifact_or_context_change_during_build_cannot_publish_manifest(self):
        for name in ['backend/target/mes-0.0.1-SNAPSHOT.jar', 'frontend/apps/web-naive/dist/index.html',
                     '.local/stack/context/gateway/html/index.html']:
            with self.subTest(path=name): self.rejected_build_mutation(name)

    def test_staging_must_match_verified_jar_and_complete_frontend_inventory(self):
        for kind in ['jar', 'frontend']:
            with self.subTest(kind=kind): self.rejected_build_mutation(copy_tamper=kind)

    def test_failed_manifest_replace_preserves_last_verified_manifest(self):
        self.rejected_build_mutation(replace_failure=True)

    def test_extra_or_missing_image_entries_are_rejected(self):
        services = {name: {'image': 'mmerp-' + name + ':fixture'} for name in ['postgres', 'valkey', 'app', 'gateway']}
        images = {service['image']: 'sha256:' + 'a' * 64 for service in services.values()}
        stack.require_complete_images({'images': images}, services)
        for entries in [None, {}, {**images, 'mmerp-extra:fixture': 'sha256:' + 'a' * 64},
                        {key: value for key, value in images.items() if key != 'mmerp-valkey:fixture'}]:
            with self.subTest(entries=entries), self.assertRaisesRegex(RuntimeError, 'cover'):
                stack.require_complete_images({'images': entries}, services)

    def test_first_build_has_no_rollback_images(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(stack, 'STATE', Path(folder)), patch.object(stack, 'run') as run:
            self.assertEqual(stack.retain_verified_images(), {})
            run.assert_not_called()

    def test_all_four_verified_images_get_retained_tags(self):
        images = {'mmerp-' + service + ':fixture': 'sha256:' + digit * 64
                  for service, digit in zip(['postgres', 'valkey', 'app', 'gateway'], 'abcd')}
        calls = []
        def run(args, **kwargs):
            calls.append(args)
            return subprocess.CompletedProcess(args, 0, stdout=json.dumps([{'Id': args[-1]}]))
        with tempfile.TemporaryDirectory() as folder, patch.object(stack, 'STATE', Path(folder)), patch.object(stack, 'run', side_effect=run):
            (Path(folder) / 'build-manifest.json').write_text(json.dumps({'images': images}))
            result = stack.retain_verified_images()
            tags = [args for args in calls if args[:2] == ['docker', 'tag']]
            self.assertEqual(len(tags), 4)
            self.assertEqual(set(result), set(images))
            for reference, image in result.items():
                self.assertEqual(image['image_id'], images[reference])
                self.assertIn(['docker', 'tag', images[reference], image['retained_tag']], tags)
            saved = json.loads((Path(folder) / 'rollback-images.json').read_text())
            self.assertEqual(saved['images'], result)
            self.assertIn('source_manifest_sha256', saved)

    def test_missing_old_image_stops_before_any_new_build(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(stack, 'STATE', Path(folder)):
            (Path(folder) / 'build-manifest.json').write_text(json.dumps({'images': {'mmerp-app:fixture': 'sha256:' + 'a' * 64}}))
            with patch.object(stack, 'run', side_effect=subprocess.CalledProcessError(1, ['docker', 'image', 'inspect'])) as run:
                with self.assertRaisesRegex(RuntimeError, 'unavailable'): stack.retain_verified_images()
                self.assertEqual(run.call_count, 1)
            self.assertFalse((Path(folder) / 'rollback-images.json').exists())


if __name__ == '__main__':
    unittest.main()
