"""Build the client from four separate, pre-resolved development classpaths using JDK 25."""
from pathlib import Path
import json,os,subprocess as sp,shutil,sys,zipfile,hashlib,concurrent.futures as cf
root=Path(__file__).resolve().parent
src=root/'src'
out=root/'build'
out.mkdir(exist_ok=True)
binpath=Path(os.environ['JAVA_HOME'])/'bin'
suffix='.exe' if os.name=='nt' else ''
version=json.loads((src/'fabric/resources/fabric.mod.json').read_text('utf-8'))['version']
def run(tool,args,role):
    if tool=='java':
        sp.run([binpath/(tool+suffix),*args],check=True)
        return
    arg=out/(role+'.args')
    arg.write_text('\n'.join('"'+str(k).replace('\\','/').replace('"','\\"')+'"' for k in args),encoding='utf-8')
    sp.run([binpath/(tool+suffix),'@'+str(arg)],check=True)
def compile_java(part,cp):
    dest=out/part
    if dest.is_dir():shutil.rmtree(dest)
    dest.mkdir()
    files=sorted((src/part/'java').rglob('*.java'))
    run('javac',['--release','25','-proc:none','-encoding','UTF-8','-classpath',cp,'-d',dest,*files],part)
    print('OK',part,len(files),flush=True)
def assemble(parts=('common','fabric','neoforge','forge'),label='universal'):
    result=out/f'IslandVoice-{version}-{label}-26.2.jar'
    resources={'META-INF/MANIFEST.MF':('Manifest-Version: 1.0\r\nImplementation-Title: IslandVoice\r\nImplementation-Version: '+version+'\r\nAutomatic-Module-Name: cn.xianjian.islandvoice\r\n\r\n').encode()}
    for part in parts:
        for base in (out/part,src/part/'resources'):
            for f in sorted(base.rglob('*')):
                if f.is_file():
                    name=f.relative_to(base).as_posix()
                    assert name not in resources
                    resources[name]=f.read_bytes()
    with zipfile.ZipFile(result,'w') as z:
        for name,data in resources.items():
            zi=zipfile.ZipInfo(name,date_time=(2026,6,30,0,0,0))
            zi.external_attr=0o644<<16
            z.writestr(zi,data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
    print(result.name,result.stat().st_size,hashlib.sha256(result.read_bytes()).hexdigest())
    return result
def main():
    conf=Path(sys.argv[1]) if len(sys.argv)>1 else root/'paths.json'
    paths=json.loads(conf.read_text(encoding='utf-8-sig'))
    def cp(part):
        return os.pathsep.join([str(out/'common'),*paths[part]])
    compile_java('common',os.pathsep.join(paths['common']))
    def build(a):compile_java(a,cp('common' if a=='test' else a))
    with cf.ThreadPoolExecutor(3)as pool:list(pool.map(build,['forge','neoforge','fabric','test']))
    run('java',['-cp',os.pathsep.join([str(out/'common'),str(out/'test')]),'cn.xianjian.islandvoice.SpeechTest'],'check')
    universal=assemble()
    for distro in ('fabric','neoforge','forge'):
        single=assemble(('common',distro),distro)
        with zipfile.ZipFile(single)as z,zipfile.ZipFile(universal)as u:
            assert z.testzip() is None
            assert all(z.read(f)==u.read(f)for f in z.namelist()), 'Adapter mismatch'
if __name__=='__main__':main()

