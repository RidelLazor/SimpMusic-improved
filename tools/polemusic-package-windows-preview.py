from pathlib import Path
import zipfile, shutil, re, os, hashlib
root=Path('/root/polemusic-build')
src=root/'source'
out=root/'PoleMusic-Windows-x64-Optimized-Preview'
if out.exists(): shutil.rmtree(out)
(out/'lib').mkdir(parents=True)
(out/'mpv').mkdir()
with zipfile.ZipFile(root/'windows-jre.zip') as z:
    names=z.namelist()
    prefix=names[0].split('/')[0]+'/'
    for info in z.infolist():
        if info.is_dir(): continue
        name=info.filename
        if not name.startswith(prefix): raise RuntimeError('unexpected JRE layout')
        rel=Path(name[len(prefix):])
        if rel.is_absolute() or '..' in rel.parts: raise RuntimeError('unsafe JRE path')
        dest=out/'runtime'/rel; dest.parent.mkdir(parents=True,exist_ok=True)
        with z.open(info) as i, dest.open('wb') as o: shutil.copyfileobj(i,o)
conf=(src/'desktopApp/generated.conveyor.conf').read_text()
section=conf.split('app.inputs = ${app.inputs} [',1)[1].split('\n]',1)[0]
entries=[str(src/'desktopApp/build/libs/desktopApp-jvm-2.7.0.jar')]+[s.strip() for s in section.splitlines() if s.strip()]
used=set()
for ent in entries:
    p,*alias=ent.split(' -> ')
    p=Path(p)
    if not p.is_file(): raise RuntimeError('Missing jar: '+str(p))
    name=alias[0] if alias else p.name
    if name.lower() in used: raise RuntimeError('Duplicate jar: '+name)
    used.add(name.lower())
    target = out/'lib'/name
    if name.startswith('skiko-awt-runtime-all-'):
        # Keep classes/resources and Windows x64 native; remove unrelated native
        # binaries only. Do not mutate the Gradle cache or original upstream jar.
        removed = ('libskiko-linux-', 'libskiko-macos-', 'skiko-windows-arm64.')
        with zipfile.ZipFile(p) as source, zipfile.ZipFile(target, 'w') as dest:
            for info in source.infolist():
                if not info.filename.startswith(removed):
                    dest.writestr(info, source.read(info.filename))
        with zipfile.ZipFile(target) as z:
            assert {'skiko-windows-x64.dll', 'skiko-windows-x64.dll.sha256', 'icudtl.dat'}.issubset(z.namelist())
            assert not any(n.startswith(removed) for n in z.namelist())
            assert z.testzip() is None
    else:
        shutil.copy2(p,target)
shutil.copy2(src/'mpv-natives/windows-x64/libmpv-2.dll',out/'mpv/libmpv-2.dll')
shutil.copy2(src/'LICENSE',out/'LICENSE.txt')
(out/'Start PoleMusic.bat').write_bytes(b'@echo off\r\nsetlocal\r\ncd /d "%~dp0"\r\nstart "" "%~dp0runtime\\bin\\javaw.exe" --add-opens=java.base/java.nio=ALL-UNNAMED "-Dcompose.application.resources.dir=%~dp0mpv" -cp "%~dp0lib\\*" com.maxrave.simpmusic.MainKt\r\n')
(out/'README.txt').write_text('PoleMusic Windows x64 optimized preview\n\nExtract the entire ZIP, then double-click Start PoleMusic.bat. Windows x64 only. Java is bundled. This is an unsigned experimental portable build, not an installer. Windows may warn before running it. It has not been tested on Windows; audio playback, sign-ins and Listen Together need device testing. The default room server is temporary and can change; configure a custom server in settings if needed. The live server does not support room chat or strict wait-for-all loading. Invite URL registration is not installed automatically.\n\nPoleMusic is derived from GPL-3.0 SimpMusic. See LICENSE.txt. Modified application source is provided in the accompanying source archive. Bundled Java is Eclipse Temurin; its notices are in runtime. libmpv and dependencies are supplied from upstream SimpMusic native assets.\n',encoding='utf-8')
archive=root/'PoleMusic-Windows-x64-Optimized-Preview.zip'
with zipfile.ZipFile(archive,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6,allowZip64=True) as z:
    for p in out.rglob('*'):
        if p.is_file(): z.write(p,Path(out.name)/p.relative_to(out))
with zipfile.ZipFile(archive) as z:
    err=z.testzip()
    if err: raise RuntimeError('bad ZIP member '+err)
    print('ZIP verified; files:',len(z.namelist()))
print('JAR files:',len(entries),'size:',archive.stat().st_size)
print('SHA256:',hashlib.file_digest(open(archive,'rb'),'sha256').hexdigest())
