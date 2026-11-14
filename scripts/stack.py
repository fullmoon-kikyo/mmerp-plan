#!/usr/bin/env python3
"""Local-only Compose stack. Secrets never enter the staged image contexts."""
from pathlib import Path
import fcntl
import hashlib
import json
import os
import secrets
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / '.local/stack'
COMPOSE = ['docker', 'compose', '-p', 'mmerp-stack', '-f', str(ROOT / 'deploy/stack/compose.yaml')]
SECRET_NAMES = ['MES_DB_PASSWORD', 'MES_VALKEY_PASSWORD', 'MES_TECHNICAL_PASSWORD']


def run(args, **kwargs):
    return subprocess.run(args, cwd=ROOT, check=True, **kwargs)


def digest(path):
    result = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            result.update(chunk)
    return result.hexdigest()


def git_provenance():
    try:
        commit = run(['git', 'rev-parse', '--verify', 'HEAD'], capture_output=True, text=True).stdout.strip() or None
    except subprocess.CalledProcessError:
        return {'git_commit': None, 'git_worktree_dirty': True}
    dirty = bool(run(['git', 'status', '--porcelain', '--untracked-files=normal'], capture_output=True, text=True).stdout.strip())
    return {'git_commit': commit, 'git_worktree_dirty': dirty}


def private_dir(path):
    if path.is_symlink():
        raise RuntimeError('Refusing a symlink in the private stack directory')
    path.mkdir(mode=0o700, parents=True, exist_ok=True)
    path.chmod(0o700)


def initialize():
    for path in [STATE, STATE / 'secrets', STATE / 'tls']:
        private_dir(path)
    paths = [STATE / 'secrets' / name for name in SECRET_NAMES]
    present = [path.exists() for path in paths]
    if any(present) and not all(present):
        raise RuntimeError('Incomplete secrets: restore the original files; do not regenerate against existing data')
    if not any(present):
        volumes = run(['docker', 'volume', 'ls', '--filter', 'label=com.docker.compose.project=mmerp-stack', '--format', '{{.Name}}'], capture_output=True, text=True)
        if volumes.stdout.strip():
            raise RuntimeError('Stack volumes exist: restore their original secrets before initialization')
        for path in paths:
            with path.open('x') as stream:
                stream.write(secrets.token_urlsafe(32))
            # Host access is protected by 0700 parents. File-backed Compose secrets
            # retain host mode, and must be readable by the non-root container UIDs.
            path.chmod(0o444)
    for path in paths:
        if path.is_symlink() or not path.is_file() or len(path.read_text().strip()) < 32:
            raise RuntimeError('Invalid private secret file')
    cert, key = STATE / 'tls/server.crt', STATE / 'tls/server.key'
    if cert.is_symlink() or key.is_symlink():
        raise RuntimeError('TLS files must not be symlinks')
    if cert.exists() != key.exists():
        raise RuntimeError('Incomplete TLS pair: restore both certificate and key')
    if not cert.exists():
        run(['openssl', 'req', '-x509', '-newkey', 'rsa:3072', '-sha256', '-nodes', '-days', '365',
             '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost,IP:127.0.0.1',
             '-keyout', str(key), '-out', str(cert)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        key.chmod(0o444)
        cert.chmod(0o444)
    run(['openssl', 'x509', '-in', str(cert), '-checkend', '3600', '-noout'], stdout=subprocess.DEVNULL)
    print('Private stack secrets and local TLS certificate ready; existing values retained.')


def inputs():
    names = run(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], capture_output=True).stdout.decode().split('\0')
    prefixes = ('backend/src/main/', 'backend/.mvn/', 'frontend/apps/web-naive/src/',
                'frontend/apps/web-naive/public/', 'frontend/packages/', 'frontend/internal/', 'deploy/stack/')
    exact = {'backend/pom.xml', 'frontend/package.json', 'frontend/pnpm-lock.yaml', 'frontend/pnpm-workspace.yaml',
             'frontend/apps/web-naive/package.json', 'frontend/apps/web-naive/vite.config.ts', 'scripts/stack.py', 'scripts/stack.sh'}
    files = {name: digest(ROOT / name) for name in sorted(set(names))
             if name and (name.startswith(prefixes) or name in exact) and (ROOT / name).is_file()}
    for name in ['.env', '.env.production']:
        path = ROOT / 'frontend/apps/web-naive' / name
        if path.exists():
            files[str(path.relative_to(ROOT))] = digest(path)
    return files


def docker_env():
    env = os.environ.copy()
    config = STATE / 'docker-config'
    if (config / 'config.json').is_file():
        env['DOCKER_CONFIG'] = str(config)
    return env


def artifact_state(component):
    names = run(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], capture_output=True).stdout.decode().split('\0')
    prefixes = ('backend/',) if component == 'backend' else ('frontend/',)
    shared = {'scripts/check.sh', 'docs/api/openapi.json'}
    if component == 'frontend':
        shared.add('scripts/generate-api.ts')
    selected = {name: digest(ROOT / name) for name in sorted(set(names)) if name
                and (name.startswith(prefixes) or name in shared)
                and not name.endswith('.md') and (ROOT / name).is_file()
                and not name.startswith(('frontend/tests/e2e/', 'frontend/tests/performance/', 'frontend/tests/state/', 'frontend/tests/smoke/'))}
    if component == 'backend':
        artifact = ROOT / 'backend/target/mes-0.0.1-SNAPSHOT.jar'
        outputs = {str(artifact.relative_to(ROOT)): digest(artifact)} if artifact.is_file() else {}
        version = run(['java', '-version'], capture_output=True).stderr
    else:
        dist = ROOT / 'frontend/apps/web-naive/dist'
        outputs = {str(p.relative_to(ROOT)): digest(p) for p in dist.rglob('*') if p.is_file()}
        for name in ['.env', '.env.production']:
            path = ROOT / 'frontend/apps/web-naive' / name
            if path.is_file(): selected[str(path.relative_to(ROOT))] = digest(path)
        version = run(['node', '--version'], capture_output=True).stdout
    return {'inputs': selected, 'outputs': outputs, 'tool_version_hash': hashlib.sha256(version).hexdigest()}


def validate_artifacts():
    path = STATE / 'artifact-validation.json'
    previous = json.loads(path.read_text()) if path.is_file() else {}
    for component in ['backend', 'frontend']:
        current = artifact_state(component)
        if current['outputs'] and previous.get(component) == current:
            print('Reusing unchanged, verified ' + component + ' artifacts.', flush=True)
            continue
        print('Running ' + component + ' quality checks.', flush=True)
        run(['bash', 'scripts/check.sh', component])
        verified = artifact_state(component)
        if current['inputs'] != verified['inputs'] or not verified['outputs']:
            raise RuntimeError('Build inputs changed during validation; retry with a stable workspace')
        previous[component] = verified
        path.write_text(json.dumps(previous, indent=2) + '\n')


def retain_verified_images():
    """Keep addressable local tags before a build can replace current image tags."""
    manifest = STATE / 'build-manifest.json'
    if not manifest.is_file():
        return {}
    retained = {}
    for reference, expected in json.loads(manifest.read_text())['images'].items():
        if not reference.startswith('mmerp-') or not expected.startswith('sha256:'):
            raise RuntimeError('Unexpected image in previous build manifest')
        try:
            actual = json.loads(run(['docker', 'image', 'inspect', expected], capture_output=True, text=True).stdout)[0]['Id']
        except subprocess.CalledProcessError:
            raise RuntimeError('Previous verified image is unavailable; restore it before rebuilding') from None
        if actual != expected:
            raise RuntimeError('Previous verified image ID differs')
        tag = 'mmerp-rollback:' + reference.split(':')[0].removeprefix('mmerp-') + '-' + expected.removeprefix('sha256:')[:16]
        run(['docker', 'tag', expected, tag])
        retained[reference] = {'image_id': expected, 'retained_tag': tag}
    (STATE / 'rollback-images.json').write_text(json.dumps({
        'source_manifest_sha256': digest(manifest), 'images': retained}, indent=2) + '\n')
    return retained


def compose_services():
    services = json.loads(run(COMPOSE + ['config', '--format', 'json'], env=docker_env(),
                              capture_output=True, text=True).stdout)['services']
    if set(services) != {'postgres', 'valkey', 'app', 'gateway'}:
        raise RuntimeError('Unexpected services in the local stack configuration')
    return services


def require_complete_images(manifest, services):
    required = {service['image'] for service in services.values()}
    if not isinstance(manifest.get('images'), dict) or set(manifest['images']) != required:
        raise RuntimeError('Build manifest does not cover exactly the current Compose images')


def require_stable_build(source_inputs, verified):
    if inputs() != source_inputs:
        raise RuntimeError('Build source inputs changed; rebuild from a stable workspace')
    for component in ['backend', 'frontend']:
        if not verified.get(component) or not verified[component].get('outputs') or artifact_state(component) != verified[component]:
            raise RuntimeError('Verified ' + component + ' inputs, tools or artifacts changed during build')


def context_hashes(context):
    return {str(p.relative_to(context)): digest(p) for p in sorted(context.rglob('*')) if p.is_file()}


def build():
    initialize()
    source_inputs = inputs()
    provenance = git_provenance()
    env = docker_env()
    run(['docker', 'buildx', 'version'], env=env)
    retained = retain_verified_images()
    validate_artifacts()
    verified = json.loads((STATE / 'artifact-validation.json').read_text())
    require_stable_build(source_inputs, verified)
    context = STATE / 'context'
    if context.is_symlink():
        raise RuntimeError('Refusing a symlink build context')
    if context.exists():
        shutil.rmtree(context)
    app, gateway = context / 'app', context / 'gateway'
    app.mkdir(parents=True)
    gateway.mkdir()
    shutil.copy2(ROOT / 'backend/target/mes-0.0.1-SNAPSHOT.jar', app / 'application.jar')
    shutil.copy2(ROOT / 'deploy/stack/backend.Dockerfile', app / 'Dockerfile')
    run(['javac', '--release', '25', '-d', str(app), 'deploy/stack/HttpProbe.java'])
    shutil.copytree(ROOT / 'frontend/apps/web-naive/dist', gateway / 'html')
    shutil.copy2(ROOT / 'deploy/stack/gateway.Dockerfile', gateway / 'Dockerfile')
    shutil.copy2(ROOT / 'deploy/stack/nginx.conf', gateway / 'nginx.conf')
    shutil.copy2(ROOT / 'frontend/LICENSE', gateway / 'frontend.LICENSE')
    for service in ['postgres', 'valkey']:
        target = context / service
        target.mkdir()
        shutil.copy2(ROOT / ('deploy/stack/' + service + '.Dockerfile'), target / 'Dockerfile')
    if digest(app / 'application.jar') != verified['backend']['outputs']['backend/target/mes-0.0.1-SNAPSHOT.jar']:
        raise RuntimeError('Staged JAR differs from the verified artifact')
    expected_frontend = {str(Path(name).relative_to('frontend/apps/web-naive/dist')): value
                         for name, value in verified['frontend']['outputs'].items()}
    if context_hashes(gateway / 'html') != expected_frontend:
        raise RuntimeError('Staged frontend differs from the verified artifacts')
    # Whitelist staging is intentional: the repo, .env and sibling secrets are not a build context.
    secret_values = [(STATE / 'secrets' / name).read_bytes() for name in SECRET_NAMES]
    for path in context.rglob('*'):
        if path.is_symlink():
            raise RuntimeError('Symlinks are forbidden in the staged build context')
        if path.is_file() and any(value in path.read_bytes() for value in secret_values):
            raise RuntimeError('A secret was found in the staged context')
    require_stable_build(source_inputs, verified)
    staged_files = context_hashes(context)
    services = compose_services()
    run(COMPOSE + ['build'], env=env)
    require_stable_build(source_inputs, verified)
    if context_hashes(context) != staged_files:
        raise RuntimeError('Staged context changed during Docker build')
    manifest = {'source_inputs': source_inputs, 'jar_sha256': digest(app / 'application.jar'),
                'context_files': staged_files,
                **provenance, 'rollback_images': retained,
                'images': {name: json.loads(run(['docker', 'image', 'inspect', name], capture_output=True, text=True).stdout)[0]['Id']
                           for name in {service['image'] for service in services.values()}}}
    require_complete_images(manifest, services)
    require_stable_build(source_inputs, verified)
    pending_manifest = STATE / 'build-manifest.pending.json'
    pending_manifest.write_text(json.dumps(manifest, indent=2) + '\n')
    pending_manifest.replace(STATE / 'build-manifest.json')
    print('Validated artifacts built into local images; manifest saved without credentials.')


def main():
    action = sys.argv[1] if len(sys.argv) >= 2 else 'help'
    if action == 'verify':
        os.execv(sys.executable, [sys.executable, str(ROOT / 'scripts/verify-stack.py'), *sys.argv[2:]])
    if len(sys.argv) > 2 or action not in {'init', 'build', 'up', 'stop', 'down', 'status'}:
        print('Usage: bash scripts/stack.sh init|build|up|stop|down|status|verify')
        return 0 if action in {'help', '--help'} and len(sys.argv) <= 2 else 2
    if action in {'build', 'up'} and os.environ.get('MMERP_STACK_PROFILE', 'local') not in {'local', 'production'}:
        raise RuntimeError('Only local and production profiles are supported by this validation stack')
    private_dir(STATE)
    with (STATE / '.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if action == 'init':
            initialize()
        elif action == 'build':
            build()
        elif action == 'up':
            initialize()
            manifest_path = STATE / 'build-manifest.json'
            if not manifest_path.is_file():
                raise RuntimeError('Missing or stale images: run bash scripts/stack.sh build first')
            manifest = json.loads(manifest_path.read_text())
            if manifest.get('source_inputs') != inputs():
                raise RuntimeError('Missing or stale images: run bash scripts/stack.sh build first')
            require_complete_images(manifest, compose_services())
            for image, expected in manifest['images'].items():
                actual = json.loads(run(['docker', 'image', 'inspect', image], capture_output=True, text=True).stdout)[0]['Id']
                if actual != expected:
                    raise RuntimeError('Image tag differs from the verified build manifest')
            if manifest['source_inputs'] != inputs():
                raise RuntimeError('Source inputs changed while checking images; retry after rebuilding')
            run(COMPOSE + ['up', '-d', '--wait', '--wait-timeout', '180'], env=docker_env())
        elif action in {'stop', 'down'}:
            run(COMPOSE + [action], env=docker_env())
        else:
            run(COMPOSE + ['ps'], env=docker_env())
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (RuntimeError, OSError, subprocess.CalledProcessError) as error:
        # Arguments and subprocess stderr may contain operator input; keep this summary generic.
        print('stack_operation_failed: ' + (str(error) if isinstance(error, RuntimeError) else type(error).__name__), file=sys.stderr)
        raise SystemExit(1)
