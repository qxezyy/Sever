#!/usr/bin/env python3
"""Create regular executable JARs sharing identical dependency files.
Each service keeps its own exact manifest Class-Path; MVC and Gateway never share a wildcard classpath.
"""
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
import hashlib,json,shutil
from importlib.util import spec_from_file_location,module_from_spec
ROOT=Path(__file__).resolve().parent
RUN=ROOT/'run'
SERVICES=['config-server','discovery-server','user-service','courier-service','delivery-service','api-gateway']
RUN.mkdir(exist_ok=True)
if (RUN/'lib').exists():shutil.rmtree(RUN/'lib')
(RUN/'lib').mkdir()
manifest={}

def folded(value):
 lines=[value[:70]];value=value[70:]
 while value:lines.append(' '+value[:69]);value=value[69:]
 return '\r\n'.join(lines)

for service in SERVICES:
 source=ROOT/service/'target'/(service+'-1.0.0.jar')
 dependencies=[]
 with ZipFile(source) as fat:
  text=fat.read('META-INF/MANIFEST.MF').decode()
  attributes={}
  previous=None
  for line in text.splitlines():
   if line.startswith(' ') and previous:attributes[previous]+=line[1:]
   elif ': ' in line:
    previous,value=line.split(': ',1);attributes[previous]=value
  main=attributes['Start-Class']
  for name in fat.namelist():
   if not name.startswith('BOOT-INF/lib/') or not name.endswith('.jar'):continue
   data=fat.read(name);digest=hashlib.sha256(data).hexdigest()
   filename=Path(name).stem+'-'+digest[:12]+'.jar'
   dest=RUN/'lib'/filename
   if not dest.exists():dest.write_bytes(data)
   dependencies.append('lib/'+filename)
  headers='Manifest-Version: 1.0\r\nMain-Class: '+main+'\r\n'+folded('Class-Path: '+' '.join(dependencies))+'\r\n\r\n'
  with ZipFile(RUN/(service+'.jar'),'w',ZIP_DEFLATED) as thin:
   # Java's ordinary URLClassLoader and Spring package scanners require directory entries.
   directories={'META-INF/'}
   for item in fat.namelist():
    if item.startswith('BOOT-INF/classes/'):
     relative=item.removeprefix('BOOT-INF/classes/')
     parts=relative.split('/')
     for end in range(1,len(parts)):directories.add('/'.join(parts[:end])+'/')
   for directory in sorted(directories):thin.writestr(directory,b'')
   thin.writestr('META-INF/MANIFEST.MF',headers)
   for name in fat.namelist():
    if name.startswith('BOOT-INF/classes/') and not name.endswith('/'):
     thin.writestr(name.removeprefix('BOOT-INF/classes/'),fat.read(name))
  manifest[service]={'mainClass':main,'dependencies':dependencies,'sha256':hashlib.sha256((RUN/(service+'.jar')).read_bytes()).hexdigest()}
(RUN/'runtime-manifest.json').write_text(json.dumps(manifest,indent=2))
launcher_spec=spec_from_file_location('package_launcher',ROOT/'package-launcher.py')
launcher_module=module_from_spec(launcher_spec)
launcher_spec.loader.exec_module(launcher_module)
launcher_module.build_launcher()
size=sum(p.stat().st_size for p in RUN.rglob('*') if p.is_file())
print(f'Runtime ready: {len(SERVICES)} services, {len(list((RUN/"lib").glob("*.jar")))} shared libraries, {size/1024/1024:.1f} MiB')
