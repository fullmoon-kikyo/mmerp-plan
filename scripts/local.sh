#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd -- "$project_root"
action="${1:-help}"
case "$action" in
  init)
    python3 - <<'PY'
from pathlib import Path
import os,secrets
folder=Path('.local');folder.mkdir(mode=0o700,exist_ok=True)
path=folder/'runtime.env'
if not path.exists():
    content='MES_DB_USER=mmerp\nMES_DB_URL=jdbc:postgresql://localhost:15432/mmerp\nMES_VALKEY_HOST=localhost\nMES_VALKEY_PORT=16379\nSPRING_PROFILES_ACTIVE=local\n'
    for name in ['MES_DB_PASSWORD','MES_VALKEY_PASSWORD','MES_TECHNICAL_PASSWORD']:
        content+=name+'='+secrets.token_urlsafe(32)+'\n'
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,'w') as stream:stream.write(content)
    print('Created ignored .local/runtime.env (0600); credentials are not printed.')
else: print('Existing local credentials retained.')
app=Path('frontend/apps/web-naive')
for filename in ['.env','.env.development','.env.production']:
    target=app/filename
    if not target.exists():target.write_text((app/'.env.example').read_text())
PY
    ;;
  infra|stop|backend|frontend)
    if [[ ! -f .local/runtime.env ]]; then printf '%s\n' 'Run bash scripts/local.sh init first.' >&2; exit 1; fi
    case "$action" in
      infra) exec docker compose --env-file .local/runtime.env -f deploy/docker-compose.yml up -d --wait ;;
      stop) exec docker compose --env-file .local/runtime.env -f deploy/docker-compose.yml stop ;;
      backend)
        set -a
        source .local/runtime.env
        set +a
        exec java -jar backend/target/mes-0.0.1-SNAPSHOT.jar --debug=false
        ;;
      frontend) cd frontend; exec pnpm dev ;;
    esac
    ;;
  *) printf '%s\n' 'Usage: bash scripts/local.sh init|infra|backend|frontend|stop' ;;
esac
