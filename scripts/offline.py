#!/usr/bin/env python3
"""Export a verified stage-0 stack; copied as run.py for a standalone offline host."""
import argparse
import fcntl
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import ssl
import subprocess
import sys
import tarfile
import tempfile
import urllib.error
import urllib.request

SERVICES = ('postgres', 'valkey', 'app', 'gateway')
SECRET_NAMES = ('MES_DB_PASSWORD', 'MES_VALKEY_PASSWORD', 'MES_TECHNICAL_PASSWORD')
PAYLOAD = {'run.py', 'compose.json', 'nginx.conf', 'valkey-start.sh', 'frontend.LICENSE', 'icons-NOTICE.md', 'README.md', 'images.tar'}
PLATFORM = {'os': 'linux', 'architecture': 'amd64'}


class BundleError(RuntimeError):
    pass


def digest(path):
    value = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            value.update(chunk)
    return value.hexdigest()


def fingerprint(info):
    # Runtime configuration and uncompressed filesystem identities survive save/load
    # even when an engine represents the OCI index with a different image ID.
    value = {key: info[key] for key in ['Os', 'Architecture', 'Config', 'RootFS']}
    return hashlib.sha256(json.dumps(value, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def private_dir(path):
    if path.is_symlink():
        raise BundleError('Runtime directory must not be a symlink')
    path.mkdir(parents=True, exist_ok=True, mode=0o700)
    path.chmod(0o700)


def command(args, home):
    private_dir(home)
    env = {'PATH': os.environ.get('PATH', os.defpath), 'HOME': str(home),
           'DOCKER_HOST': 'unix:///var/run/docker.sock', 'DO_NOT_TRACK': '1'}
    try:
        result = subprocess.run(args, env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    except FileNotFoundError:
        raise BundleError('Required executable missing: ' + args[0]) from None
    with (home / 'operations.log').open('ab') as log:
        log.write(result.stdout + result.stderr)
    if result.returncode:
        raise BundleError('Command failed; see runtime/client/operations.log (or exporter client log)')
    return result.stdout.decode()


def docker(home, *args):
    return command(['docker', *args], home)


def inspect_image(reference, home):
    return json.loads(docker(home, 'image', 'inspect', reference))[0]


def validate_options(project, http_port, https_port):
    if not re.fullmatch(r'mmerp-offline(?:-[a-z0-9]+)*', project):
        raise BundleError('Project must be mmerp-offline or mmerp-offline-<suffix>')
    if any(type(port) is not int or not 1024 <= port <= 65535 for port in [http_port, https_port]) or http_port == https_port:
        raise BundleError('Use two distinct ports in 1024..65535')


def make_compose(source, images, project, http_port, https_port):
    validate_options(project, http_port, https_port)
    config = json.loads(json.dumps(source))
    config['name'] = project
    # Docker 29 does not publish ports for an internal-only endpoint. Keep the
    # application/data network internal and give only Nginx a publishing bridge.
    config['networks'] = {'default': {'internal': True}, 'gateway': {}}
    config['volumes'] = {'postgres_data': {}, 'valkey_data': {}}
    config['secrets'] = {name: {'file': './runtime/secrets/' + name} for name in SECRET_NAMES}
    config['secrets'].update(tls_cert={'file': './runtime/tls/server.crt'}, tls_key={'file': './runtime/tls/server.key'})
    for service in SERVICES:
        item = config['services'][service]
        item.pop('build', None)
        item['image'] = images[service]['reference']
        item['pull_policy'] = 'never'
    config['services']['app']['environment']['SPRING_PROFILES_ACTIVE'] = 'local'
    for volume in config['services']['valkey']['volumes']:
        if isinstance(volume, dict) and volume.get('type') == 'bind':
            volume['source'] = './valkey-start.sh'
            volume['bind'] = {'create_host_path': False}
    gateway = config['services']['gateway']
    gateway['networks'] = {'default': {}, 'gateway': {}}
    gateway['volumes'] = [{'type': 'bind', 'source': './nginx.conf', 'target': '/etc/nginx/nginx.conf',
                           'read_only': True, 'bind': {'create_host_path': False}}]
    gateway['ports'] = [{'target': target, 'published': str(port), 'host_ip': '127.0.0.1', 'protocol': 'tcp'}
                        for target, port in [(8080, http_port), (8443, https_port)]]
    return config


def archive_inventory(path, references):
    # Read only metadata; never unpack a Docker image archive into the host tree.
    with tarfile.open(path) as archive:
        rows = json.load(archive.extractfile('manifest.json'))
        found = set()
        for row in rows:
            found.update(row.get('RepoTags') or [])
            for name in [row['Config'], *(row.get('Layers') or [])]:
                try:
                    regular = archive.getmember(name).isfile()
                except KeyError:
                    regular = False
                if not regular:
                    raise BundleError('Image archive is missing a regular config/layer file')
        if found != set(references):
            raise BundleError('Image archive does not contain exactly the four delivery references')
    return len(rows)


def bundle_readme(project, http_port, https_port):
    return f'''# ERP/MES 阶段 0 离线验证包

项目：{project}；HTTP {http_port}，HTTPS {https_port}；仅回环地址。
仅验证 Linux amd64。需事先安装 Python 3、Docker Engine、Docker Compose v2、OpenSSL；不需要 Java、Node、Git 或在线仓库。

在本目录依次执行：
python3 run.py verify
python3 run.py init
python3 run.py load
python3 run.py preflight
python3 run.py up

入口 https://localhost:{https_port}，本机自签证书。技术账号 validator、reader、other-workshop；密码在 runtime/secrets/MES_TECHNICAL_PASSWORD，只在本机使用，不复制到日志。
默认 local Profile，只是技术验证对象，不是正式 system 模块或生产配置。

python3 run.py status
python3 run.py stop
python3 run.py down

stop/down 保留命名卷和 runtime；没有清卷或自动密码重置命令。
init 重复执行不覆盖秘密或证书；缺失部分秘密/已有卷却无秘密时恢复原文件。
runtime 是本机私有状态，初始化后包含秘密和证书；再次交付请重新 export，不转发已初始化的运行目录。
run.py 禁止构建/拉取镜像；应用/数据使用内部网络，仅 Nginx 加入端口发布网络。运行不依赖外部服务，网关网络本身不构成外网阻断策略。
缺工具/镜像、平台不匹配或端口被占用时先处理预检结果。
正式服务器 OS/架构、域名/监听地址、证书及业务配置仍需对应目标环境验证。
'''


def export_bundle(output, project='mmerp-offline', http_port=19080, https_port=19443):
    validate_options(project, http_port, https_port)
    source_root = Path(__file__).resolve().parents[1]
    stack_path = source_root / 'scripts/stack.py'
    if not stack_path.is_file():
        raise BundleError('Export requires the source checkout and an existing verified stack build')
    output = output.absolute()
    if output.exists() or output.is_symlink():
        raise BundleError('Output already exists; use a new delivery directory')
    output.parent.mkdir(parents=True, exist_ok=True)
    spec = importlib.util.spec_from_file_location('stack_export', stack_path)
    stack = importlib.util.module_from_spec(spec); spec.loader.exec_module(stack)
    state = stack.STATE
    private_dir(state)
    pending = Path(tempfile.mkdtemp(prefix='.pending-offline-', dir=output.parent))
    exporter_hash = digest(Path(__file__))
    try:
        with (state / '.lock').open('a') as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)
            manifest_path = state / 'build-manifest.json'
            if not manifest_path.is_file():
                raise BundleError('Build first: bash scripts/stack.sh build')
            built = json.loads(manifest_path.read_text())
            verified = json.loads((state / 'artifact-validation.json').read_text())
            stack.require_stable_build(built['source_inputs'], verified)
            source = json.loads(stack.run(stack.COMPOSE + ['config', '--format', 'json'], capture_output=True, text=True).stdout)
            stack.require_complete_images(built, source['services'])
            if stack.context_hashes(state / 'context') != built['context_files']:
                raise BundleError('Staged build differs from the verified manifest; rebuild first')
            home = state / 'export-client'
            images = {}
            for service in SERVICES:
                original = source['services'][service]['image']
                info = inspect_image(original, home)
                if info['Id'] != built['images'][original] or {key: info[name] for key, name in [('os', 'Os'), ('architecture', 'Architecture')]} != PLATFORM:
                    raise BundleError('Verified image ID/platform mismatch')
                reference = 'mmerp-offline:' + service + '-' + info['Id'].split(':')[1][:16]
                docker(home, 'tag', info['Id'], reference)
                images[service] = {'reference': reference, 'source_image_id': info['Id'], 'runtime_fingerprint': fingerprint(info)}
            config = make_compose(source, images, project, http_port, https_port)
            (pending / 'compose.json').write_text(json.dumps(config, indent=2) + '\n')
            (pending / 'run.py').write_bytes(Path(__file__).read_bytes())
            nginx = (source_root / 'deploy/stack/nginx.conf').read_text().replace('18443', str(https_port))
            (pending / 'nginx.conf').write_text(nginx)
            shutil.copy2(source_root / 'deploy/stack/valkey-start.sh', pending / 'valkey-start.sh')
            shutil.copy2(source_root / 'frontend/LICENSE', pending / 'frontend.LICENSE')
            shutil.copy2(source_root / 'frontend/packages/@core/base/icons/NOTICE.md', pending / 'icons-NOTICE.md')
            (pending / 'README.md').write_text(bundle_readme(project, http_port, https_port))
            print('Saving the four verified images; existing application data is not exported.', flush=True)
            docker(home, 'image', 'save', '--platform=linux/amd64', '-o', str(pending / 'images.tar'),
                   *(images[service]['reference'] for service in SERVICES))
            archive_inventory(pending / 'images.tar', [item['reference'] for item in images.values()])
            for item in images.values():
                if fingerprint(inspect_image(item['reference'], home)) != item['runtime_fingerprint']:
                    raise BundleError('Delivery image changed during export')
            stack.require_stable_build(built['source_inputs'], verified)
            if digest(Path(__file__)) != exporter_hash or stack.context_hashes(state / 'context') != built['context_files']:
                raise BundleError('Exporter or staged context changed during export')
            delivery = {'schema_version': 1, 'scope': 'stage0_local_offline_validation', 'platform': PLATFORM,
                        'project': project, 'http_port': http_port, 'https_port': https_port, 'images': images,
                        'provenance': {'git_commit': built.get('git_commit'),
                                       'git_worktree_dirty': built.get('git_worktree_dirty', True),
                                       'build_manifest_sha256': digest(manifest_path),
                                       'source_inputs_sha256': hashlib.sha256(json.dumps(built['source_inputs'], sort_keys=True).encode()).hexdigest(),
                                       'jar_sha256': built['jar_sha256']},
                        'files': {name: digest(pending / name) for name in sorted(PAYLOAD)}}
            (pending / 'bundle.json').write_text(json.dumps(delivery, indent=2) + '\n')
            verify_bundle(pending)
            if output.exists():
                raise BundleError('Output appeared during export; refusing replacement')
            pending.rename(output)
            print(json.dumps({'output': str(output), 'bundle_manifest_sha256': digest(output / 'bundle.json'),
                              'archive_bytes': (output / 'images.tar').stat().st_size, 'images': 4}))
    finally:
        if pending.exists():
            shutil.rmtree(pending)


def verify_bundle(root):
    manifest_path = root / 'bundle.json'
    if not manifest_path.is_file() or manifest_path.is_symlink():
        raise BundleError('Use the delivered run.py next to bundle.json')
    manifest = json.loads(manifest_path.read_text())
    if manifest.get('schema_version') != 1 or manifest.get('platform') != PLATFORM:
        raise BundleError('Unsupported bundle schema/platform')
    validate_options(manifest['project'], manifest['http_port'], manifest['https_port'])
    if set(manifest.get('images', {})) != set(SERVICES) or set(manifest.get('files', {})) != PAYLOAD:
        raise BundleError('Bundle must contain the complete four-service inventory')
    if {p.name for p in root.iterdir()} - (PAYLOAD | {'bundle.json', 'runtime'}):
        raise BundleError('Unexpected file in the delivery directory')
    for name, expected in manifest['files'].items():
        path = root / name
        if path.is_symlink() or not path.is_file() or digest(path) != expected:
            raise BundleError('Delivery file missing or checksum mismatch: ' + name)
    config = json.loads((root / 'compose.json').read_text())
    if set(config['services']) != set(SERVICES) or config.get('name') != manifest['project'] or not config.get('networks', {}).get('default', {}).get('internal'):
        raise BundleError('Offline Compose project/network mismatch')
    for service, item in manifest['images'].items():
        if not re.fullmatch(r'mmerp-offline:[a-z0-9-]+', item['reference']) or not re.fullmatch(r'[a-f0-9]{64}', item['runtime_fingerprint']):
            raise BundleError('Invalid delivery image identity')
        definition = config['services'][service]
        if definition.get('build') or definition.get('pull_policy') != 'never' or definition['image'] != item['reference']:
            raise BundleError('Offline Compose must never build or pull')
    return manifest


def toolchain(home):
    server = json.loads(docker(home, 'version', '--format', '{{json .Server}}'))
    architecture = server['Arch']
    if server['Os'] != PLATFORM['os'] or architecture not in ['amd64', 'x86_64']:
        raise BundleError('Docker server platform does not match Linux amd64 delivery')
    version = docker(home, 'compose', 'version', '--short').strip()
    help_text = docker(home, 'compose', 'up', '--help')
    if not version.lstrip('v').startswith('2.') or not all(flag in help_text for flag in ['--pull', '--no-build', '--wait']):
        raise BundleError('Docker Compose v2 with --pull/--no-build/--wait is required')
    return {'docker': server['Version'], 'compose': version, 'platform': PLATFORM}


def initialize(root, manifest, home):
    for name in ['runtime', 'runtime/secrets', 'runtime/tls']:
        private_dir(root / name)
    paths = [root / 'runtime/secrets' / name for name in SECRET_NAMES]
    present = [p.exists() for p in paths]
    if any(present) and not all(present):
        raise BundleError('Incomplete secrets; restore original files before initialization')
    if not any(present):
        volumes = docker(home, 'volume', 'ls', '--filter', 'label=com.docker.compose.project=' + manifest['project'], '--format', '{{.Name}}')
        if volumes.strip():
            raise BundleError('Existing volumes require their original secrets; initialization refused')
        for path in paths:
            with path.open('x') as stream:
                stream.write(secrets.token_urlsafe(32))
            path.chmod(0o444)
    if any(p.is_symlink() or not p.is_file() or not re.fullmatch(r'[A-Za-z0-9_-]{32,}', p.read_text().strip()) for p in paths):
        raise BundleError('Invalid runtime secret file')
    cert, key = root / 'runtime/tls/server.crt', root / 'runtime/tls/server.key'
    if cert.is_symlink() or key.is_symlink() or cert.exists() != key.exists():
        raise BundleError('Incomplete or invalid TLS pair; restore original files')
    if not cert.exists():
        command(['openssl', 'req', '-x509', '-newkey', 'rsa:3072', '-sha256', '-nodes', '-days', '365',
                 '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost,IP:127.0.0.1',
                 '-keyout', str(key), '-out', str(cert)], home)
        key.chmod(0o444); cert.chmod(0o444)
    command(['openssl', 'x509', '-in', str(cert), '-checkend', '3600', '-noout'], home)


def compose(root, manifest, home, *args):
    return docker(home, 'compose', '-p', manifest['project'], '-f', str(root / 'compose.json'), *args)


def check_runtime_files(root, home):
    for name in SECRET_NAMES:
        path = root / 'runtime/secrets' / name
        if path.is_symlink() or not path.is_file() or not re.fullmatch(r'[A-Za-z0-9_-]{32,}', path.read_text().strip()):
            raise BundleError('Initialize/restore runtime secrets before preflight')
    for name in ['server.crt', 'server.key']:
        path = root / 'runtime/tls' / name
        if path.is_symlink() or not path.is_file():
            raise BundleError('Initialize/restore the TLS pair before preflight')
    command(['openssl', 'x509', '-in', str(root / 'runtime/tls/server.crt'), '-checkend', '3600', '-noout'], home)


def preflight(root, manifest, home):
    tools = toolchain(home)
    check_runtime_files(root, home)
    for item in manifest['images'].values():
        try:
            info = inspect_image(item['reference'], home)
        except BundleError:
            raise BundleError('A delivery image is missing; run python3 run.py load') from None
        if fingerprint(info) != item['runtime_fingerprint']:
            raise BundleError('Loaded image differs from the delivery; reload images.tar')
    owned_ports = set()
    ids = docker(home, 'ps', '-q', '--filter', 'label=com.docker.compose.project=' + manifest['project'],
                 '--filter', 'label=com.docker.compose.service=gateway').split()
    for container_id in ids:
        info = json.loads(docker(home, 'inspect', container_id))[0]
        for bindings in (info['HostConfig'].get('PortBindings') or {}).values():
            owned_ports.update(int(binding['HostPort']) for binding in bindings if binding['HostIp'] == '127.0.0.1')
    for port in [manifest['http_port'], manifest['https_port']]:
        if port not in owned_ports:
            with socket.socket() as probe:
                # A recent down may leave accepted HTTP connections in TIME_WAIT.
                # This permits that restart, while an active listener still fails.
                probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                try:
                    probe.bind(('127.0.0.1', port))
                except OSError:
                    raise BundleError('Requested local port is occupied: ' + str(port)) from None
    compose(root, manifest, home, 'config', '--quiet')
    return tools


def check_gateway(root, manifest):
    context = ssl.create_default_context(cafile=str(root / 'runtime/tls/server.crt'))
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=context))
    try:
        with opener.open('https://localhost:' + str(manifest['https_port']) + '/readyz', timeout=10) as response:
            if response.status != 200:
                raise BundleError('Local HTTPS readiness failed; inspect gateway status and port publishing')
    except (urllib.error.URLError, OSError):
        raise BundleError('Local HTTPS readiness failed; inspect gateway status and port publishing') from None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    export = sub.add_parser('export')
    export.add_argument('--output', type=Path, required=True)
    export.add_argument('--project', default='mmerp-offline')
    export.add_argument('--http-port', type=int, default=19080)
    export.add_argument('--https-port', type=int, default=19443)
    for name in ['verify', 'init', 'load', 'preflight', 'up', 'status', 'stop', 'down']:
        sub.add_parser(name)
    args = parser.parse_args()
    if args.action == 'export':
        export_bundle(args.output, args.project, args.http_port, args.https_port)
        return 0
    root = Path(__file__).resolve().parent
    manifest = verify_bundle(root)
    if args.action == 'verify':
        print('Delivery checksums and four-service inventory verified; runtime state excluded.')
        return 0
    private_dir(root / 'runtime')
    home = root / 'runtime/client'
    with (root / 'runtime/.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if args.action == 'init':
            toolchain(home)
            initialize(root, manifest, home)
        elif args.action == 'load':
            toolchain(home)
            docker(home, 'image', 'load', '-i', str(root / 'images.tar'))
            for item in manifest['images'].values():
                if fingerprint(inspect_image(item['reference'], home)) != item['runtime_fingerprint']:
                    raise BundleError('Imported image identity differs')
        elif args.action in ['preflight', 'up']:
            tools = preflight(root, manifest, home)
            if args.action == 'up':
                compose(root, manifest, home, 'up', '-d', '--pull', 'never', '--no-build', '--wait', '--wait-timeout', '180')
                check_gateway(root, manifest)
            print(json.dumps(tools))
        else:
            print(compose(root, manifest, home, 'ps' if args.action == 'status' else args.action))
    print('offline_' + args.action + '_complete')
    return 0


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (BundleError, OSError, ValueError, KeyError, TypeError, tarfile.TarError) as error:
        print('offline_operation_failed: ' + (str(error) if isinstance(error, BundleError) else type(error).__name__), file=sys.stderr)
        raise SystemExit(1)
