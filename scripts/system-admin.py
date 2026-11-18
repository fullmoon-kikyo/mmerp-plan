#!/usr/bin/env python3
"""Initialize the first local administrator from a private password file, once."""
import argparse
import os
from pathlib import Path
import re
import subprocess

ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--username',required=True)
parser.add_argument('--password-file',type=Path,required=True)
args=parser.parse_args()
if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,63}',args.username):parser.error('Invalid username')
path=args.password_file.resolve()
if args.password_file.is_symlink() or not path.is_file() or path.stat().st_mode & 0o077:parser.error('Password file must be a private regular file (0600)')
env=os.environ.copy()
local=ROOT/'.local/runtime.env'
if local.exists():
    for line in local.read_text().splitlines():
        if line and not line.startswith('#') and '=' in line:
            key,value=line.split('=',1);env.setdefault(key,value)
env.update(MES_SYSTEM_ADMIN_NAME=args.username,MES_SYSTEM_ADMIN_PASSWORD_FILE=str(path))
subprocess.run(['java','-jar',str(ROOT/'backend/target/mes-0.0.1-SNAPSHOT.jar'),'--spring.main.web-application-type=none',
                '--mes.system.initialize-admin=true','--mes.system.admin-name='+args.username,
                '--mes.system.admin-password-file='+str(path),'--debug=false'],cwd=ROOT,env=env,check=True)
