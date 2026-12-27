import json, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import stage

class Gate(unittest.TestCase):
    def setUp(self):
        t=tempfile.TemporaryDirectory()
        self.addCleanup(t.cleanup)
        self.rom=Path(t.name)/'rom'
        self.rom.mkdir()
        self.out=self.rom.parent/'output'
        f=self.rom/'demo.apk'
        f.write_bytes(b'Synthetic fixture only')
        self.r=dict(package='org.example.demo',version='1.0',code=11,minSdk=31,signer='a'*64,
                    model='device',region='Global',build='test',sha256=stage.digest(f),
                    commercialRedistribution=True,securityReviewed=True,ownerRelease=True,compatibilityTested=True,
                    testRef='T-123',rightsRef='R-123',reviewRef='S-123',romSha256='b'*64,input='demo.apk')
        self.catalog={'apps': [self.r.copy()]}
        self.xml=('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.example.demo" '
            'android:versionName="1.0" android:versionCode="11"><uses-sdk android:minSdkVersion="31"/>'
            '<application/></manifest>')
        self.report='Signer #1 certificate SHA-256 digest: '+'a'*64+'\n'

    def attempt(self,rows):
        with patch('stage.run',side_effect=[self.report,self.xml]*len(rows)):
            return stage.stage(self.rom,rows,self.catalog,self.out)

    def rejected(self,rows):
        with self.assertRaises(ValueError):
            self.attempt(rows)
        self.assertFalse(self.out.exists())

    def test_match(self):
        self.assertEqual(self.attempt([self.r]),1)
        data=json.loads((self.out/'data/verified-releases.json').read_text())
        self.assertEqual(len(data['releases']),1)
        self.assertNotIn('rightsRef',str(data))
        self.assertEqual(stage.digest(next(self.out.rglob('*.apk'))),self.r['sha256'])
    def test_checks(self):
        for k,v in [('input','../demo.apk'),('input','/a.apk'),('ownerRelease',False),
                ('securityReviewed',False),('commercialRedistribution',False),('compatibilityTested',False),
                ('sha256','c'*64),('signer','c'*64),('minSdk',23),('code',13),('version','1.2'),
                ('package','org.example.unknown'),('model','../test'),('romSha256',''),('rightsRef','')]:
            with self.subTest(k=k):
                self.rejected([dict(self.r,**{k:v})])
    def test_empty(self): self.rejected([])
    def test_ambiguous(self): self.rejected([self.r]*2)
    def test_split(self):
        self.xml=self.xml.replace('<manifest ','<manifest split="config.arm" ')
        self.rejected([self.r])
    def test_debug(self):
        self.xml=self.xml.replace('<application/>','<application android:debuggable="true"/>')
        self.rejected([self.r])
    def test_multiple_signers(self):
        self.report*=2
        self.rejected([self.r])
    def test_mismatch(self):
        self.xml=self.xml.replace('org.example.demo','org.example.other')
        self.rejected([self.r])
    def test_symlink(self):
        (self.rom/'other.apk').symlink_to('demo.apk')
        self.rejected([dict(self.r,input='other.apk')])
    def test_no_overwrite(self):
        self.out.mkdir()
        with self.assertRaises(ValueError): self.attempt([self.r])
        self.assertTrue(self.out.exists())

if __name__=='__main__': unittest.main()
