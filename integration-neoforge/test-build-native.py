#!/usr/bin/env python3
import importlib.util
import pathlib
import tempfile
import unittest
import zipfile

spec=importlib.util.spec_from_file_location('build_native',pathlib.Path(__file__).with_name('build-native.py'))
b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)

class BuildTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup)
        self.path=pathlib.Path(self.tmp.name)/'test.jar'
    def archive(self,entries):
        with zipfile.ZipFile(self.path,'w') as z:
            for k,v in entries.items(): z.writestr(k,v)
    def tacz(self):
        return {'META-INF/neoforge.mods.toml':'[[mods]]\nmodId="tacz"\nversion="1.2.0"\n',**{n:b'test fixture only' for n in b.TACZ_API}}
    def diagnostic(self):
        return {'META-INF/neoforge.mods.toml':'[[mods]]\nmodId="reapxr"\nversion="0.1.0-dev"\n', 'META-INF/MANIFEST.MF':'Manifest-Version: 1.0\nREAPXR-Gameplay: disabled\n', 'fr/reapxr/games/neoforge/ReapxrMod.class':'fixture','fr/reapxr/games/neoforge/ReapxrDiagnosticHooks.class':'fixture','fr/reapxr/games/zombies/ZombieRun.class':'fixture','reapxr/guns.tsv':'fixture','assets/reapxr/test.png':'fixture'}
    def test_exact_version(self):
        b.check_version('21.1.123')
        for v in ['21.1.x','21.2.0','[21.1,21.2)','21.1.1 -Pfoo=bar','21.1.']:
            with self.subTest(v=v),self.assertRaises(ValueError): b.check_version(v)
    def test_tacz_valid(self):
        self.archive(self.tacz());b.check_tacz(self.path)
    def test_tacz_missing_api(self):
        for n in b.TACZ_API:
            d=self.tacz();del d[n];self.archive(d)
            with self.subTest(n=n),self.assertRaises(ValueError): b.check_tacz(self.path)
    def test_tacz_wrong_version(self):
        d=self.tacz();d['META-INF/neoforge.mods.toml']=d['META-INF/neoforge.mods.toml'].replace('1.2.0','1.2.1');self.archive(d)
        with self.assertRaises(ValueError): b.check_tacz(self.path)
    def test_diagnostic_valid(self):
        self.archive(self.diagnostic());b.check_diagnostic(self.path)
    def test_diagnostic_incomplete(self):
        for n in list(self.diagnostic())[2:]:
            d=self.diagnostic();del d[n];self.archive(d)
            with self.subTest(n=n),self.assertRaises(ValueError): b.check_diagnostic(self.path)
    def test_diagnostic_no_marker(self):
        d=self.diagnostic();d['META-INF/MANIFEST.MF']='Manifest-Version: 1.0\n';self.archive(d)
        with self.assertRaises(ValueError): b.check_diagnostic(self.path)
    def test_diagnostic_foreign_dependencies(self):
        for n in ['com/tacz/Foo.class','fr/pokecontracts/Foo.class','net/minecraft/Foo.class','net/neoforged/Foo.class','top/theillusivec4/curios/Foo.class']:
            d=self.diagnostic();d[n]='fixture';self.archive(d)
            with self.subTest(n=n),self.assertRaises(ValueError): b.check_diagnostic(self.path)
    def test_diagnostic_mixins(self):
        d=self.diagnostic();d['reapxr.mixins.json']='{}';self.archive(d)
        with self.assertRaises(ValueError): b.check_diagnostic(self.path)
        d=self.diagnostic();d['META-INF/neoforge.mods.toml']+='\n[[mixins]]\nconfig="foo.json"\n';self.archive(d)
        with self.assertRaises(ValueError): b.check_diagnostic(self.path)
    def test_not_zip(self):
        self.path.write_bytes(b'bad')
        with self.assertRaises(zipfile.BadZipFile): b.check_tacz(self.path)

if __name__=='__main__': unittest.main(verbosity=2)
