#!/usr/bin/env python3
"""Crash and recover an owned local technical Worker; never touches production services."""
import json
import os
from pathlib import Path
import subprocess
import time
from urllib.request import urlopen
import uuid

root=Path(__file__).resolve().parent.parent
env=os.environ.copy()
for line in (root/'.local/runtime.env').read_text().splitlines():
    if '=' in line:
        key,value=line.split('=',1);env[key]=value
env['SPRING_PROFILES_ACTIVE']='worker'
children=[]
streams=[]
result={}

def sql(statement):
    response=subprocess.run(['docker','exec','-i','mmerp-local-postgres-1','psql','-qAt','-v','ON_ERROR_STOP=1','-U','mmerp','-d','mmerp'],input=statement,text=True,capture_output=True,check=True)
    return response.stdout.strip()

def start(label):
    stream=(root/f'.local/worker-{label}.log').open('w');streams.append(stream)
    child=subprocess.Popen(['java','-Dmes.worker=true','-jar','backend/target/mes-0.0.1-SNAPSHOT.jar','--debug=false'],cwd=root,env=env,stdout=stream,stderr=subprocess.STDOUT)
    children.append(child);return child

def wait_for(predicate,timeout=30):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        if predicate():return
        time.sleep(0.25)
    raise TimeoutError('Worker verification did not reach the expected state')

try:
    key=str(uuid.uuid4())
    payload=json.dumps({'schemaVersion':1,'message':'worker-recovery-verification','durationMillis':6000})
    job_id=int(sql(f"INSERT INTO tech_validation_job(request_key,payload) VALUES ('{key}','{payload}'::jsonb) RETURNING id;"))
    first=start('first')
    wait_for(lambda: sql(f"SELECT state FROM tech_validation_job WHERE id={job_id};")=='RUNNING')
    heartbeat=sql(f"SELECT heartbeat_at FROM tech_validation_job WHERE id={job_id};")
    wait_for(lambda: sql(f"SELECT heartbeat_at FROM tech_validation_job WHERE id={job_id};")!=heartbeat,5)
    result['heartbeat']=True
    with urlopen('http://127.0.0.1:8080/actuator/health',timeout=3) as response:
        assert response.status==200
    result['web_process_remains_healthy']=True
    first.kill();first.wait(timeout=5)
    start('recovery')
    wait_for(lambda: sql(f"SELECT state FROM tech_validation_job WHERE id={job_id};")=='SUCCEEDED')
    attempts=int(sql(f"SELECT attempts FROM tech_validation_job WHERE id={job_id};"))
    assert attempts==2,attempts
    result.update({'crash_recovered':True,'attempts':attempts,'passed':True})
except Exception as error:
    result.update({'passed':False,'failure':f'{type(error).__name__}: {error}'})
finally:
    for child in children:
        if child.poll() is None:
            child.terminate()
            try:child.wait(timeout=5)
            except subprocess.TimeoutExpired:child.kill();child.wait()
    for stream in streams:stream.close()
    (root/'.local/worker-verification.json').write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result))
if not result.get('passed'):raise SystemExit(1)
