#!/usr/bin/env python3
"""Local, OS-package-only image gate. Never pulls images or mounts runtime secrets."""
import argparse
from collections import Counter
from datetime import datetime, timezone, timedelta
import fcntl
import hashlib
import json
import os
from pathlib import Path
import platform
import subprocess
import sys
import uuid

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / '.local/image-audit'
VERSION = '0.76.2'
BINARY_SHA256 = '6a972c69606c7b3ea4c6bdcc6fc9332ea9ad38381624310c1e85cc77345909f3'
BINARY = ROOT / f'.local/security-tools/trivy-{VERSION}/trivy'
COMPOSE = ['docker', 'compose', '-p', 'mmerp-stack', '-f', str(ROOT / 'deploy/stack/compose.yaml')]
SERVICES = ('postgres', 'valkey', 'app', 'gateway')
SEVERITIES = ('UNKNOWN', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL')


class AuditError(RuntimeError):
    pass


def digest(path):
    value = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            value.update(chunk)
    return value.hexdigest()


def private_dir(path):
    if path.is_symlink():
        raise AuditError('private_directory_is_symlink')
    path.mkdir(mode=0o700, parents=True, exist_ok=True)
    path.chmod(0o700)


def environment():
    # No inherited TRIVY_*, credentials, Docker context, or global scanner config.
    return {'PATH': os.defpath, 'HOME': str(STATE / 'home'),
            'TMPDIR': str(STATE / 'tmp'), 'DO_NOT_TRACK': '1',
            'DOCKER_HOST': 'unix:///var/run/docker.sock'}


def command(args, *, log=None, timeout=600):
    result = subprocess.run(args, cwd=STATE / 'home', env=environment(),
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    if log:
        log.write_bytes(result.stdout + result.stderr)
    if result.returncode:
        raise AuditError('external_command_failed')
    return result.stdout.decode()


def scanner():
    if platform.system() != 'Linux' or platform.machine() not in ('x86_64', 'amd64'):
        raise AuditError('scanner_requires_linux_amd64')
    if BINARY.is_symlink() or not BINARY.is_file() or digest(BINARY) != BINARY_SHA256:
        raise AuditError('scanner_missing_or_checksum_mismatch')
    result = json.loads(command([str(BINARY), 'version', '--format', 'json']))
    if result.get('Version') != VERSION:
        raise AuditError('scanner_version_mismatch')
    return [str(BINARY), 'image', '--config', '', '--cache-dir', str(STATE / 'cache'),
            '--disable-telemetry', '--skip-version-check']


def database(now):
    folder = STATE / 'cache/db'
    metadata = json.loads((folder / 'metadata.json').read_text())
    updated = datetime.fromisoformat(metadata['UpdatedAt'].replace('Z', '+00:00'))
    next_update = datetime.fromisoformat(metadata['NextUpdate'].replace('Z', '+00:00'))
    if metadata.get('Version') != 2 or updated > now + timedelta(minutes=5) or now - updated > timedelta(hours=24) or next_update <= now:
        raise AuditError('vulnerability_database_stale_or_invalid')
    return {'metadata': metadata, 'sha256': digest(folder / 'trivy.db')}


def targets():
    config = json.loads(command(COMPOSE + ['config', '--format', 'json']))['services']
    if set(config) != set(SERVICES):
        raise AuditError('unexpected_compose_services')
    manifest = json.loads((ROOT / '.local/stack/build-manifest.json').read_text())
    result = {}
    for service in SERVICES:
        reference = config[service]['image']
        info = json.loads(command(['docker', 'image', 'inspect', reference]))[0]
        if info['Os'] != 'linux' or info['Architecture'] != 'amd64':
            raise AuditError('image_platform_mismatch')
        if config[service].get('build'):
            if manifest['images'].get(reference) != info['Id']:
                raise AuditError('image_differs_from_build_manifest')
        else:
            repository, separator, pinned_digest = reference.partition('@')
            if ':' in repository.rsplit('/', 1)[-1]:
                repository = repository.rsplit(':', 1)[0]
            # Docker's RepoDigests omit the human-readable tag before @sha256.
            if separator != '@' or not pinned_digest.startswith('sha256:') or repository + '@' + pinned_digest not in info.get('RepoDigests', []):
                raise AuditError('base_image_digest_mismatch')
        result[service] = {'reference': reference, 'image_id': info['Id'],
                           'repo_digests': info.get('RepoDigests', [])}
    return result


def summarize(raw, expected_id):
    """Fail closed on wrong image, absent inventory, unexpected classes/severities."""
    metadata = raw.get('Metadata', {})
    operating_system = metadata.get('OS', {})
    if raw.get('SchemaVersion') != 2 or metadata.get('ImageID') != expected_id or not operating_system.get('Family'):
        raise AuditError('report_image_or_os_invalid')
    results = raw.get('Results', [])
    inventories = [item for item in results if item.get('Class') == 'os-pkgs']
    packages = [package for item in inventories for package in item.get('Packages', [])]
    if not packages:
        raise AuditError('os_package_inventory_missing')
    counts = Counter({name: 0 for name in SEVERITIES})
    findings = []
    for item in results:
        if item.get('Vulnerabilities') and item.get('Class') != 'os-pkgs':
            raise AuditError('unexpected_vulnerability_scope')
        if item.get('ExperimentalModifiedFindings'):
            raise AuditError('suppressed_findings_present')
        for finding in item.get('Vulnerabilities', []):
            severity = finding.get('Severity')
            if severity not in SEVERITIES:
                raise AuditError('unknown_severity_value')
            counts[severity] += 1
            findings.append({key: finding.get(key) for key in
                             ['VulnerabilityID', 'PkgName', 'InstalledVersion', 'FixedVersion',
                              'Severity', 'Status', 'PrimaryURL']})
    licenses = Counter(license_name for package in packages for license_name in package.get('Licenses', []))
    missing_licenses = sum(not package.get('Licenses') for package in packages)
    license_findings = sum(len(item.get('Licenses', [])) for item in results)
    return {'os': operating_system, 'packages': len(packages), 'vulnerabilities': dict(counts),
            'findings': findings, 'package_license_counts': dict(sorted(licenses.items())),
            'packages_without_license_metadata': missing_licenses, 'license_findings': license_findings,
            'license_review': 'pending_enterprise_review',
            'gate_passed': not (counts['HIGH'] or counts['CRITICAL'] or counts['UNKNOWN'] or operating_system.get('EOSL'))}


def write_summary(report):
    temp = STATE / 'summary.tmp'
    temp.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    temp.replace(STATE / 'summary.json')


def execute(action):
    now = datetime.now(timezone.utc)
    report = {'action': action, 'date_utc': now.isoformat(), 'scope': 'local four-image OS packages only',
              'scan_completed': False, 'gate_passed': False, 'license_review': 'pending_enterprise_review',
              'scanner': {'version': VERSION, 'binary_sha256': BINARY_SHA256}, 'services': {}}
    # Replace any earlier passing summary before preflight, including failed updates.
    write_summary(report)
    try:
        args = scanner()
        if action == 'update-db':
            command(args + ['--db-repository', 'ghcr.io/aquasecurity/trivy-db:2', '--download-db-only'],
                    log=STATE / 'db-update.log')
            report['database'] = database(datetime.now(timezone.utc))
            report['database_updated'] = True
            return_code = 0
        else:
            report['database'] = database(now)
            images = targets()
            run_dir = STATE / ('run-' + now.strftime('%Y%m%dT%H%M%SZ-') + uuid.uuid4().hex[:8])
            private_dir(run_dir)
            for service, image in images.items():
                raw_path = run_dir / (service + '.json')
                command(args + ['--skip-db-update', '--skip-java-db-update', '--offline-scan',
                        '--image-src', 'docker', '--scanners', 'vuln,license', '--pkg-types', 'os',
                        '--ignorefile', '', '--show-suppressed', '--list-all-pkgs',
                        '--format', 'json', '--output', str(raw_path), image['image_id']],
                        log=run_dir / (service + '.log'))
                raw = json.loads(raw_path.read_text())
                report['services'][service] = {**image, **summarize(raw, image['image_id']),
                         'report': str(raw_path.relative_to(ROOT)), 'report_sha256': digest(raw_path)}
                print('Scanned ' + service + '; OS package inventory recorded.', flush=True)
            if database(datetime.now(timezone.utc)) != report['database'] or targets() != images:
                raise AuditError('database_or_image_changed_during_scan')
            report['scan_completed'] = True
            report['gate_passed'] = all(item['gate_passed'] for item in report['services'].values())
            return_code = 0 if report['gate_passed'] else 1
    except (AuditError, OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
        report['failure'] = str(error) if isinstance(error, AuditError) else type(error).__name__
        return_code = 2
    report['exit_code'] = return_code
    write_summary(report)
    print(json.dumps({'scan_completed': report['scan_completed'], 'gate_passed': report['gate_passed'],
                      'exit_code': return_code, 'failure': report.get('failure'),
                      'summary': '.local/image-audit/summary.json'}))
    return return_code


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['scan', 'update-db'], nargs='?', default='scan')
    args = parser.parse_args()
    for path in [STATE, STATE / 'home', STATE / 'tmp', STATE / 'cache']:
        private_dir(path)
    with (STATE / '.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        return execute(args.action)


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (OSError, AuditError) as error:
        print('image_audit_initialization_failed: ' + type(error).__name__, file=sys.stderr)
        sys.exit(2)
