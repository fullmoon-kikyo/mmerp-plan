#!/usr/bin/env python3
"""Compare stage-0 indexed Spring routes/callers with current source and OpenAPI."""
import hashlib
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent.parent
OUTPUT = ROOT / '.local/phase0-graph'


def query(*args):
    result = subprocess.run(['bash', 'scripts/codegraph.sh', *args], cwd=ROOT,
                            capture_output=True, text=True, check=True, timeout=30)
    return json.loads(result.stdout)


def check_routes(rows, contract):
    expected = {verb.upper() + ' ' + path for path, operations in contract['paths'].items()
                if path.startswith(('/api/auth/', '/api/technical/'))
                for verb in operations if verb in {'get', 'post', 'put', 'delete', 'patch'}}
    found = set()
    for row in rows:
        node = row['node']
        path = ROOT / node['filePath']
        if not path.is_relative_to(ROOT / 'backend/src/main/java/com/factory/mes/technical/controller'):
            continue
        source = path.read_text()
        line = source.splitlines()[node['startLine'] - 1]
        root = re.search(r'@RequestMapping\((?:value=)?"([^"]+)"', source).group(1)
        mapping = re.search(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\("([^"]*)"\))?', line)
        assert mapping, 'Indexed route no longer points at its source annotation'
        route = mapping.group(1).upper() + ' ' + root + (mapping.group(2) or '')
        assert node['name'] == route, 'Indexed route differs from current source'
        found.add(route)
    assert found == expected, 'Indexed/source/OpenAPI route sets differ'
    return sorted(found)


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    routes = query('query', '/api/', '-k', 'route', '-l', '100', '-j')
    contract = json.loads((ROOT / 'docs/api/openapi.json').read_text())
    checked = check_routes(routes, contract)
    callers = query('callers', 'TechnicalRecordService.create', '-j')
    matches = [c for c in callers['callers'] if c['filePath'].endswith('/controller/TechnicalRecordController.java') and c['name'] == 'create']
    assert len(matches) == 1, 'Expected Controller caller missing'
    caller = matches[0]
    source_path = ROOT / caller['filePath']
    lines = source_path.read_text().splitlines()
    # Java nodes begin at their annotations rather than necessarily the signature.
    method = '\n'.join(lines[caller['startLine'] - 1:caller['startLine'] + 3])
    assert ' create(' in method and 'service.create(' in method
    # A controlled missing-route fixture must be rejected by the same comparison.
    try:
        check_routes([r for r in routes if r['node']['name'] != checked[0]], contract)
    except AssertionError:
        missing_route_rejected = True
    else:
        raise AssertionError('Missing-route fixture was incorrectly accepted')
    report = {'passed': True, 'routes': checked, 'route_count': len(checked), 'direct_caller': caller,
              'source_sha256': hashlib.sha256(source_path.read_bytes()).hexdigest(),
              'missing_route_rejected': missing_route_rejected,
              'scope': 'CLI only; direct Spring annotations and one explicit Java call; dynamic SQL/DI/reflection/HTTP not established'}
    (OUTPUT / 'routes.json').write_text(json.dumps(routes, indent=2) + '\n')
    (OUTPUT / 'callers.json').write_text(json.dumps(callers, indent=2) + '\n')
    (OUTPUT / 'verification.json').write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report))


if __name__ == '__main__':
    main()
