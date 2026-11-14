#!/usr/bin/env python3
"""Scan public Maven coordinates from the packaged runtime; no source or credentials are sent."""
import io
import json
from pathlib import Path
from urllib.request import Request,urlopen
import zipfile

root=Path(__file__).resolve().parent.parent
report={'scope':'packaged runtime Maven dependencies','source':'https://api.osv.dev/v1/querybatch','passed':False}
try:
    jar_path=root/'backend/target/mes-0.0.1-SNAPSHOT.jar'
    packages={}
    unresolved=[]
    repository=Path.home()/'.m2/repository'
    local_jars={}
    for path in repository.rglob('*.jar'):
        local_jars.setdefault(path.name,[]).append(path)
    with zipfile.ZipFile(jar_path) as application:
        for entry in application.namelist():
            if not entry.startswith('BOOT-INF/lib/') or not entry.endswith('.jar'):continue
            filename=Path(entry).name
            coordinates=[]
            with zipfile.ZipFile(io.BytesIO(application.read(entry))) as library:
                # Boot embeds this packaging tool without pom.properties. Its published Maven
                # coordinate was verified; require the module name and version to match the JAR.
                if filename.startswith('spring-boot-jarmode-tools-') and 'META-INF/MANIFEST.MF' in library.namelist():
                    manifest=dict(line.split(': ',1) for line in library.read('META-INF/MANIFEST.MF').decode().splitlines() if ': ' in line)
                    version=manifest.get('Implementation-Version')
                    if manifest.get('Automatic-Module-Name')=='spring.boot.jarmode.tools' and filename==f'spring-boot-jarmode-tools-{version}.jar':
                        coordinates.append(('org.springframework.boot','spring-boot-jarmode-tools',version))
                for resource in library.namelist():
                    if resource.startswith('META-INF/maven/') and resource.endswith('/pom.properties'):
                        properties=dict(line.split('=',1) for line in library.read(resource).decode().splitlines() if '=' in line and not line.startswith('#'))
                        if all(key in properties for key in ['groupId','artifactId','version']):
                            if filename==properties['artifactId']+'-'+properties['version']+'.jar':
                                coordinates.append((properties['groupId'],properties['artifactId'],properties['version']))
            if not coordinates and len(local_jars.get(filename,[]))==1:
                parts=local_jars[filename][0].relative_to(repository).parts
                coordinates.append(('.'.join(parts[:-3]),parts[-3],parts[-2]))
            if len(set(coordinates))!=1:
                unresolved.append(filename);continue
            group,artifact,version=coordinates[0]
            packages[group+':'+artifact]={'package':{'ecosystem':'Maven','name':group+':'+artifact},'version':version}
    queries=list(packages.values())
    assert queries,'No runtime dependencies found'
    findings=[]
    for offset in range(0,len(queries),100):
        pending=[(query,query.copy()) for query in queries[offset:offset+100]]
        for _ in range(10):
            if not pending:break
            payload=json.dumps({'queries':[item[1] for item in pending]}).encode()
            request=Request(report['source'],data=payload,headers={'Content-Type':'application/json'},method='POST')
            with urlopen(request,timeout=25) as response:data=json.load(response)
            results=data.get('results',[])
            if len(results)!=len(pending):raise RuntimeError('Incomplete OSV response')
            following=[]
            for (original,_),result in zip(pending,results):
                if result.get('vulns'):findings.append({'name':original['package']['name'],'version':original['version'],'vulnerabilities':result['vulns']})
                if result.get('next_page_token'):following.append((original,{**original,'page_token':result['next_page_token']}))
            pending=following
        if pending:raise RuntimeError('OSV pagination limit reached; scan is incomplete')
    report.update({'packages':queries,'package_count':len(queries),'unresolved_libraries':unresolved,'findings':findings,
                   'passed':not findings and not unresolved})
except Exception as error:
    report['failure']=f'{type(error).__name__}: {error}'
(root/'.local').mkdir(exist_ok=True)
(root/'.local/backend-audit.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({key:value for key,value in report.items() if key not in ['packages','findings']},ensure_ascii=False))
if not report['passed']:raise SystemExit(1)
