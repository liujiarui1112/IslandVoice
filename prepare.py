"""Resolve compile-only APIs from their published Maven artifacts. Uses your local 26.2 install."""
import argparse,concurrent.futures,hashlib,json,re,shutil,subprocess,sys,time,urllib.request,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent
LOCK=json.loads((ROOT/'libraries.lock.json').read_text(encoding='utf-8'))
CACHE=ROOT/'build'/'deps'
def digest(f):
    with f.open('rb')as src:
        h=hashlib.sha256()
        for block in iter(lambda:src.read(1024*1024),b''):h.update(block)
        return h.hexdigest()
def verified(f,s):return f.is_file()and digest(f)==s
def ensure(row):
    url=row['url']
    if not url.startswith(('https://maven.fabricmc.net/','https://maven.neoforged.net/','https://maven.minecraftforge.net/')):raise ValueError(url)
    path=CACHE/url.rsplit('/',1)[-1]
    if verified(path,row['sha256']):return path
    print('Downloading',path.name,flush=True)
    for attempt in range(3):
        try:
            tmp=path.with_suffix('.part')
            req=urllib.request.Request(url,headers={'User-Agent':'IslandVoice-multiloader-build/1.4.0'})
            with urllib.request.urlopen(req,timeout=55)as r,tmp.open('wb')as dst:shutil.copyfileobj(r,dst)
            if not verified(tmp,row['sha256']):raise ValueError('SHA-256 mismatch '+path.name)
            tmp.replace(path);return path
        except Exception:
            if attempt==2:raise
            time.sleep(1+attempt)
def fetch_inputs(parser):
    game=parser.game.resolve()
    if not verified(game,LOCK['game']):raise SystemExit('Provide the unmodified Minecraft Java Edition 26.2 client JAR.')
    mc=[game]
    for lib in LOCK['common']:
        dep=parser.libraries.resolve()/lib['file']
        if not verified(dep,lib['sha256']):raise SystemExit('Install or repair vanilla Minecraft 26.2 libraries. Missing or mismatched '+str(dep))
        mc.append(dep)
    result={'common':[f.as_posix()for f in mc]}
    CACHE.mkdir(exist_ok=True,parents=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=3)as executor:
        for part in ['fabric','forge','neoforge']:
            jars=list(executor.map(ensure,LOCK[part]))
            if part=='fabric':
                bundle=next(f for f in jars if f.name.startswith('fabric-api-'))
                unpacked=CACHE/'fabric-api'
                unpacked.mkdir(exist_ok=True)
                with zipfile.ZipFile(bundle)as z:
                    for name in sorted(z.namelist()):
                        if re.fullmatch(r'META-INF/jars/[^/\\]+\.jar',name):
                            file=unpacked/Path(name).name
                            file.write_bytes(z.read(name));jars.append(file)
                jars.remove(bundle)
            result[part]=[f.as_posix()for f in jars]+result['common']
    paths=ROOT/'build'/'resolved.json'
    paths.write_text(json.dumps(result,indent=2),encoding='utf-8')
    return paths
if __name__=='__main__':
    args=argparse.ArgumentParser()
    args.add_argument('--game',type=Path,required=True,help='Official local 26.2 client jar')
    args.add_argument('--libraries',type=Path,required=True,help='Minecraft libraries directory')
    subprocess.run([sys.executable,ROOT/'build.py',fetch_inputs(args.parse_args())],check=True)
