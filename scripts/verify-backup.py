#!/usr/bin/env python3
"""Dump the owned local technical database, restore to a new disposable database and compare counts."""
import json
from pathlib import Path
import subprocess
import uuid

root=Path(__file__).resolve().parent.parent
folder=root/'.local/backups';folder.mkdir(parents=True,exist_ok=True)
backup=folder/'technical-baseline.dump'
container='mmerp-local-postgres-1'
temporary='mmerp_restore_'+uuid.uuid4().hex[:12]
created=False
result={}

def run(arguments,**kwargs):
    return subprocess.run(['docker','exec','-i',container,*arguments],check=True,stderr=subprocess.PIPE,**kwargs)

def counts(database):
    statement="SELECT 'records',count(*) FROM tech_validation_record UNION ALL SELECT 'audit',count(*) FROM tech_validation_audit UNION ALL SELECT 'jobs',count(*) FROM tech_validation_job UNION ALL SELECT 'migrations',count(*) FROM flyway_schema_history WHERE success ORDER BY 1;"
    return run(['psql','-qAt','-U','mmerp','-d',database,'-c',statement],stdout=subprocess.PIPE,text=True).stdout.strip()

try:
    with backup.open('wb') as stream:run(['pg_dump','-U','mmerp','-d','mmerp','-Fc'],stdout=stream)
    backup.chmod(0o600)
    run(['createdb','-U','mmerp',temporary],stdout=subprocess.PIPE);created=True
    with backup.open('rb') as stream:run(['pg_restore','--no-owner','-U','mmerp','-d',temporary],stdin=stream,stdout=subprocess.PIPE)
    original=counts('mmerp');restored=counts(temporary)
    assert original==restored,'Restored technical table counts differ'
    result={'passed':True,'table_counts':restored.splitlines(),'backup_bytes':backup.stat().st_size}
except Exception as error:
    result={'passed':False,'failure':type(error).__name__}
finally:
    if created:run(['dropdb','-U','mmerp',temporary],stdout=subprocess.PIPE)
    (root/'.local/backup-verification.json').write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result))
if not result.get('passed'):raise SystemExit(1)
