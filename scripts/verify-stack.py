#!/usr/bin/env python3
"""Verify the isolated local stack without printing credentials, tokens or response bodies."""
from pathlib import Path
import argparse
import json
import os
import re
import ssl
import subprocess
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / '.local/stack'
COMPOSE = ['docker', 'compose', '-p', 'mmerp-stack', '-f', str(ROOT / 'deploy/stack/compose.yaml')]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class Verifier:
    def __init__(self):
        self.report = {'checks': {}, 'passed': False, 'scope': 'local isolated stack, not production acceptance'}
        self.step = 'initialization'
        self.secrets = [(STATE / 'secrets' / name).read_text().strip() for name in
                        ['MES_DB_PASSWORD', 'MES_VALKEY_PASSWORD', 'MES_TECHNICAL_PASSWORD']]
        self.tokens = []
        context = ssl.create_default_context(cafile=str(STATE / 'tls/server.crt'))
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}),
                      urllib.request.HTTPSHandler(context=context), NoRedirect())

    def check(self, name, condition):
        self.step = name
        self.report['checks'][name] = bool(condition)
        if not condition:
            self.last_failed_check = name
            raise RuntimeError(name)

    def command(self, args, env=None):
        return subprocess.run(args, cwd=ROOT, env=env, check=True, capture_output=True, text=True).stdout

    def request(self, method, path, body=None, token=None, http=False):
        url = ('http://localhost:18080' if http else 'https://localhost:18443') + path
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        request = urllib.request.Request(url, data=None if body is None else json.dumps(body).encode(), headers=headers, method=method)
        try:
            response = self.opener.open(request, timeout=8)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            return response.status, response.headers, response.read()

    def api(self, method, path, body=None, token=None, status=200):
        code, headers, raw = self.request(method, path, body, token)
        self.check('api_status_' + str(status), code == status)
        value = json.loads(raw)
        self.check('request_id_matches_body', value.get('requestId') == headers.get('X-Request-Id')
                   and bool(re.fullmatch(r'[a-f0-9-]{36}', value.get('requestId', ''))))
        self.last_request_id = value['requestId']
        return value.get('data')

    def login(self, username):
        value = self.api('POST', '/api/auth/login', {'username': username, 'password': self.secrets[2]})
        token = value['accessToken']
        self.check('token_issued', isinstance(token, str) and len(token) >= 20)
        self.tokens.append(token)
        return token

    def wait_ready(self, status=200, timeout=80):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                if self.request('GET', '/readyz')[0] == status:
                    return
            except (OSError, urllib.error.URLError):
                pass
            time.sleep(1)
        self.check('readiness_' + str(status), False)

    def container(self, service):
        container_id = self.command(COMPOSE + ['ps', '-q', service]).strip()
        self.check('single_scoped_container_' + service, bool(re.fullmatch(r'[a-f0-9]+', container_id)))
        info = json.loads(self.command(['docker', 'inspect', container_id]))[0]
        labels = info['Config']['Labels']
        self.check('project_scope_' + service, labels.get('com.docker.compose.project') == 'mmerp-stack'
                   and labels.get('com.docker.compose.service') == service)
        return info

    def basic(self):
        self.wait_ready()
        code, headers, _ = self.request('GET', '/', http=True)
        self.check('http_redirects_to_local_tls', code == 308 and headers.get('Location') == 'https://localhost:18443/')
        code, headers, index = self.request('GET', '/')
        self.check('https_index', code == 200 and b'<html' in index.lower() and 'no-store' in headers.get('Cache-Control', ''))
        scripts = re.findall(r'(?:src|href)="(/[^" ]+[.]js)"', index.decode())
        self.check('bundled_javascript_link', bool(scripts))
        code, headers, _ = self.request('GET', scripts[0])
        self.check('javascript_mime', code == 200 and 'javascript' in headers.get('Content-Type', ''))
        for path in ['/actuator/health', '/v3/api-docs', '/.env', '/js/missing-stack-fixture.js']:
            self.check('blocked_' + path, self.request('GET', path)[0] == 404)
        self.api('GET', '/api/technical/records', status=401)
        reader = self.login('reader')
        self.api('POST', '/api/technical/records', {'title': 'forbidden'}, reader, 403)
        self.writer = self.login('validator')
        title = 'container-fixture-' + uuid.uuid4().hex
        created = self.api('POST', '/api/technical/records', {'title': title, 'description': 'local technical validation'}, self.writer)
        self.record_id = created['id']
        updated = self.api('PUT', '/api/technical/records/' + self.record_id,
                           {'title': title, 'description': 'updated', 'version': created['version']}, self.writer)
        self.check('version_increment', updated['version'] == created['version'] + 1)
        self.api('PUT', '/api/technical/records/' + self.record_id,
                 {'title': title, 'description': 'stale', 'version': created['version']}, self.writer, 409)
        audits = self.api('GET', '/api/technical/records/' + self.record_id + '/audit', token=self.writer)
        self.check('audit_create_update', [a['action'] for a in audits] == ['CREATE', 'UPDATE'])
        other = self.login('other-workshop')
        self.api('GET', '/api/technical/records/' + self.record_id, token=other, status=404)
        self.api('GET', '/api/technical/records/' + self.record_id, token=self.writer)
        self.correlation_id = self.last_request_id

    def isolation(self):
        for directory in [STATE, STATE / 'secrets', STATE / 'tls']:
            self.check('private_directory_' + directory.name, directory.stat().st_mode & 0o777 == 0o700)
        for service in ['postgres', 'valkey', 'app', 'gateway']:
            info = self.container(service)
            if service in ['app', 'gateway']:
                self.check('non_root_' + service, info['Config']['User'].split(':')[0] in ['10001', '101'])
                self.check('readonly_' + service, info['HostConfig']['ReadonlyRootfs'])
            if service != 'gateway':
                self.check('no_published_ports_' + service, not info['HostConfig'].get('PortBindings'))
            else:
                self.check('loopback_gateway_ports', all(binding['HostIp'] == '127.0.0.1'
                           for bindings in info['HostConfig']['PortBindings'].values() for binding in bindings))
            encoded = json.dumps(info['Config'])
            self.check('no_secrets_in_config_' + service, not any(secret in encoded for secret in self.secrets))
        services = json.loads(self.command(COMPOSE + ['config', '--format', 'json']))['services']
        for image in [service['image'] for service in services.values() if service.get('build')]:
            history = self.command(['docker', 'history', '--no-trunc', '--format', '{{.CreatedBy}}', image])
            self.check('image_history_clean_' + image, not any(secret in history for secret in self.secrets))
        for path in (STATE / 'context').rglob('*'):
            if path.is_file():
                self.check('context_secret_free', not any(secret.encode() in path.read_bytes() for secret in self.secrets))
        self.check('metadata_checks', True)

    def lifecycle(self):
        self.container('postgres')
        self.command(COMPOSE + ['restart', 'postgres'])
        time.sleep(3)
        self.command(COMPOSE + ['restart', 'app'])
        self.wait_ready()
        self.api('GET', '/api/technical/records/' + self.record_id, token=self.writer)
        self.check('restart_preserves_record_and_session', True)
        self.container('valkey')
        try:
            self.command(COMPOSE + ['pause', 'valkey'])
            self.wait_ready(503, timeout=30)
            self.check('gateway_still_alive', self.request('GET', '/healthz')[0] == 200)
            self.api('GET', '/api/technical/records', token=self.writer, status=503)
            self.check('dependency_failure_rejected', True)
        finally:
            self.command(COMPOSE + ['unpause', 'valkey'])
            self.wait_ready()
        try:
            self.container('app')
            env = os.environ.copy()
            env['MMERP_STACK_PROFILE'] = 'production'
            self.step = 'production_profile_start'
            self.command(COMPOSE + ['up', '-d', '--no-deps', '--force-recreate', '--wait', 'app'], env=env)
            self.wait_ready()
            status, _, raw = self.request('POST', '/api/auth/login', {'username': 'validator', 'password': self.secrets[2]})
            self.report['production_login_http_status'] = status
            self.check('production_login_disabled', status == 404 and b'accessToken' not in raw)
            self.check('production_guard_still_requires_session', self.request('GET', '/api/technical/records')[0] == 401)
            # The global API guard remains active in production. Use the prior
            # valid local session to prove the collection route itself is absent.
            status = self.request('GET', '/api/technical/records', token=self.writer)[0]
            self.report['production_records_http_status'] = status
            self.check('production_records_disabled', status == 404)
        finally:
            env = os.environ.copy()
            env['MMERP_STACK_PROFILE'] = 'local'
            self.step = 'local_profile_restore'
            self.command(COMPOSE + ['up', '-d', '--no-deps', '--force-recreate', '--wait', 'app'], env=env)
            self.wait_ready()

    def logs(self):
        raw = self.command(COMPOSE + ['logs', '--no-color'])
        self.check('credentials_absent_from_logs', not any(value in raw for value in self.secrets + self.tokens))
        gateway = self.command(COMPOSE + ['logs', '--no-color', 'gateway'])
        self.check('gateway_request_id_correlated', self.correlation_id in gateway)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--lifecycle', action='store_true')
    args = parser.parse_args()
    verifier = None
    report = {'passed': False}
    try:
        verifier = Verifier()
        verifier.basic()
        verifier.isolation()
        if args.lifecycle:
            verifier.lifecycle()
        verifier.logs()
        verifier.report['passed'] = True
    except Exception as error:
        if verifier:
            verifier.report['failure_type'] = type(error).__name__
            verifier.report['failed_step'] = getattr(verifier, 'last_failed_check', verifier.step)
        else:
            report['failure_type'] = type(error).__name__
    if verifier:
        report = verifier.report
    report['lifecycle_requested'] = args.lifecycle
    (STATE / 'verification.json').write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report))
    return 0 if report['passed'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
