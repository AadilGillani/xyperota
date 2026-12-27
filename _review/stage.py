"""Prepare a new, offline review bundle from previously extracted single APKs.
Requires Android SDK apksigner and apkanalyzer. Never uploads or executes APKs.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
from xml.etree import ElementTree
import argparse, hashlib, json, os, re, shutil, subprocess

NS = '{http://schemas.android.com/apk/res/android}'
HEX = r'[0-9a-f]{64}'
PKG = r'[a-z][a-z0-9_]*(?:[.][a-z][a-z0-9_]*)+'
def require(ok, reason):
    if not ok:
        raise ValueError(reason)

def safe(v, pattern):
    return isinstance(v, str) and re.fullmatch(pattern, v) is not None

def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def run(*cmd):
    return subprocess.run(cmd, check=True, capture_output=True, text=True, timeout=90).stdout

def inspect(path):
    report = run('apksigner','verify','--verbose','--print-certs','-Werr',str(path))
    pins = re.findall(r'^Signer #[0-9]+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$',report,re.M)
    require(len(pins)==1, 'Need exactly one independently trusted signer')
    xml = ElementTree.fromstring(run('apkanalyzer','manifest','print',str(path)))
    require(xml.tag=='manifest' and not xml.get('split') and not xml.get('configForSplit')
            and not xml.get(NS+'splitTypes') and not xml.get(NS+'requiredSplitTypes')
            and not xml.get(NS+'versionCodeMajor') and xml.find('uses-split') is None,
            'Unsupported split or extended version')
    a = xml.find('application')
    require(a is not None and all(a.get(NS+k,'false')=='false'
          for k in ('debuggable','testOnly','isSplitRequired')) and
          all('splits.required' not in child.get(NS+'name','') for child in a.findall('meta-data')),
          'Reject debug, test and split packages')
    sdk = xml.find('uses-sdk')
    require(sdk is not None,'Missing SDK')
    return dict(package=xml.get('package'),version=xml.get(NS+'versionName'),
        code=int(xml.get(NS+'versionCode')),minSdk=int(sdk.get(NS+'minSdkVersion')),signer=pins[0].lower())

def stage(rom, records, directory, output):
    """All inputs are operator-reviewed local paths. Treat ROM contents as untrusted."""
    require(bool(records), 'Supply independent release approvals first')
    require(not output.exists() and not output.is_symlink(), 'Use a new empty destination')
    rom = rom.resolve(strict=True)
    require(not output.resolve().is_relative_to(rom),'Bundle must be outside ROM')
    catalog = {(a['package'],a['code'],a['version']) for a in directory['apps']}
    files, seen = [], set()
    with TemporaryDirectory(dir=output.parent) as tmp:
        base = Path(tmp) / 'bundle'
        for r in records:
            pkg,code,version = r['package'],r['code'],r['version']
            require(safe(pkg,PKG) and type(code) is int and 0<code<2**31
                and (pkg,code,version) in catalog, 'Unknown release')
            require((pkg,code) not in seen,'Ambiguous release, scope to one model')
            seen.add((pkg,code))
            require(r.get('commercialRedistribution') is True and r.get('ownerRelease') is True
                and r.get('compatibilityTested') is True and r.get('securityReviewed') is True
                and all(safe(r.get(k),r'[a-zA-Z0-9][a-zA-Z0-9._-]{2,100}') for k in
                    ('rightsRef','testRef','reviewRef','build')), 'Missing approvals or evidence')
            require(safe(r.get('model'),r'[a-z0-9_]{2,40}') and safe(r.get('region'),r'[a-zA-Z0-9 -]{2,32}')
                and all(safe(r.get(k),HEX) for k in ('sha256','signer','romSha256'))
                and type(r.get('minSdk')) is int and r['minSdk']>0, 'Missing trusted provenance')
            relative = Path(r['input'])
            require(not relative.is_absolute() and '..' not in relative.parts and relative.suffix=='.apk'
                and not any((rom / p).is_symlink() for p in (relative,*relative.parents)), 'Unsafe source')
            source = (rom / relative).resolve(strict=True)
            require(source.is_relative_to(rom) and source.is_file() and 0 < source.stat().st_size <= 512*1024**2,
                'Unsafe APK')
            dest = base/'downloads'/pkg/str(code)/(r['sha256']+'.apk')
            dest.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(source,dest)
            require(digest(dest)==r['sha256'],'Unexpected APK digest')
            actual = inspect(dest)
            require(all(actual[k]==r[k] for k in ('package','version','code','minSdk','signer')),
                'APK manifest or signer mismatch')
            files.append(dict(actual, sha256=r['sha256'],model=r['model'],region=r['region'],
                build=r['build'],status='approved'))
        (base/'data').mkdir()
        (base/'data'/'verified-releases.json').write_text(json.dumps({'schema':1,'releases':files},indent=2)+'\n')
        require(not output.exists(),'Choose an unused review destination')
        os.rename(base,output)
    return len(files)

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('rom','approvals','catalog','output'):
        p.add_argument(arg,type=Path)
    a=p.parse_args()
    print(stage(a.rom,json.loads(a.approvals.read_text()),json.loads(a.catalog.read_text()),a.output),
          'file(s) prepared for offline review. Nothing uploaded.')
