"""Drive a synthetic queue job through real Android UI, force-stop, resume and SAF."""
import argparse
import json
import re
import subprocess
import time
from pathlib import Path

from queue_recovery_gate import PKG, capture, file_sha, journal, queue, require, verify, verify_exports
from saf_save_gate import save_coordinates

NAME = 'Conversor_QA_FLEURS.mp4'
SOURCE_SHA = '5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3'
REMOTE = '/sdcard/Download/' + NAME


def active_checkpoint(jobs, jid, read):
    if jid not in jobs:
        return None
    _, _, mode, state, journal_id = jobs[jid]
    require(mode == 'BOTH', 'Unexpected job mode')
    if state in ('FAILED', 'CANCELLED', 'COMPLETED', 'INTERRUPTED'):
        raise ValueError('Job ended before active interruption: ' + state)
    if state != 'RUNNING' or not journal_id:
        return None
    try:
        identity, complete, blocks = journal(read('transcription-jobs/' + journal_id + '.job'), journal_id)
        prefix = 'class-queue/results/' + jid + '/'
        txt = read(prefix + 'transcription.txt').decode('utf-8')
        marker = read(prefix + 'audio.checkpoint').decode('utf-8')
    except subprocess.CalledProcessError:
        return None  # Atomic first publication may not have happened yet.
    require(identity[3] == SOURCE_SHA, 'Wrong recovery input')
    if complete or not blocks or not txt.strip() or not marker.startswith('audio-first-track-v1\n' + SOURCE_SHA + '\n'):
        return None
    if txt != ' '.join(b[2] for b in blocks if b[2].strip()):
        return None  # A new block can be committed just before TXT publication.
    return len(blocks)


def run(serial, apk, fixture, out, *, check_abandoned_stage=False):
    from media_gate import by_text, poll
    from uri_gate import persisted_read_records
    def adb(*args, timeout=60):
        return subprocess.check_output(['adb', '-s', serial, *map(str, args)], timeout=timeout)
    def shell(*args):
        return adb('shell', *args).decode('utf-8', errors='replace').strip()
    def pid():
        try:
            return shell('pidof', PKG)
        except subprocess.CalledProcessError as exc:
            if exc.returncode == 1 and not exc.output.strip():
                return ''
            raise
    def read(relative):
        return adb('exec-out', 'run-as', PKG, 'cat', 'files/' + relative)
    def jobs():
        return queue(read('class-queue/queue.bin'))
    def dump():
        shell('uiautomator', 'dump', '/sdcard/p0-recovery-ui.xml')
        xml = shell('cat', '/sdcard/p0-recovery-ui.xml')
        (out / 'last-ui.xml').write_text(xml)
        return xml
    def tap(predicate, seconds=25):
        xy = poll(lambda: by_text(dump(), predicate), seconds, 'Recovery UI control missing')
        shell('input', 'tap', *xy)
    def exact(label):
        return lambda t, d: t == label or d == label
    def scroll_find(predicate):
        dims = re.findall(r'(\d+)x(\d+)', shell('wm', 'size'))
        require(dims, 'Cannot read screen dimensions')
        w, h = map(int, dims[-1])
        for direction in (1, -1):
            for _ in range(6):
                if by_text(dump(), predicate):
                    return
                y1, y2 = (h*4//5, h//4) if direction == 1 else (h//4, h*4//5)
                shell('input', 'swipe', w//2, y1, w//2, y2, 400)
                time.sleep(.4)
        raise ValueError('Missing scrollable control')
    def open_queue():
        shell('am', 'start', '-W', '-n', PKG + '/com.conversor.clases.MainActivity')
        # A previous legacy FLEURS result can be visible on entry.
        if not by_text(dump(), exact('Cola de clases')):
            home = lambda t, d: 'Volver al inicio' in t
            try:
                scroll_find(home)
                tap(home)
            except ValueError:
                pass
        scroll_find(exact('Cola de clases'))
        tap(exact('Cola de clases'))
        tap_queue = exact('Agregar archivos')
        poll(lambda: by_text(dump(), tap_queue), 25, 'Queue screen missing')
    def downloads():
        tap(lambda t, d: d in {'Show roots', 'Mostrar raíces', 'Abrir desde', 'Open from'} or t in {'Recientes', 'Recent'})
        tap(lambda t, d: t in {'Downloads', 'Descargas'} or d in {'Downloads', 'Descargas'})
    require(serial.startswith('emulator-') and shell('getprop', 'ro.kernel.qemu') == '1', 'Disposable emulator only')
    require(shell('getprop', 'ro.build.version.sdk') == '35', 'Expected API35')
    require('arm64-v8a' in shell('getprop', 'ro.product.cpu.abilist').split(','), 'ARM64 unavailable')
    require(fixture.name == NAME and file_sha(fixture) == SOURCE_SHA, 'Only frozen public fixture allowed')
    paths = shell('pm', 'path', PKG).splitlines()
    require(len(paths) == 1 and paths[0].startswith('package:'), 'Expected QA APK')
    apk_sha = file_sha(apk)
    require(shell('sha256sum', paths[0][8:]).split()[0] == apk_sha, 'Installed APK differs')
    require(shell('run-as', PKG, 'id').startswith('uid='), 'Expected debuggable QA package')
    require(shell('run-as', PKG, 'sh', '-c', "'if [ -e files/class-queue ]; then echo present; fi'") != 'present', 'Queue is not fresh; no reset performed')
    out.mkdir(parents=True, exist_ok=False)
    if NAME not in shell('ls', '/sdcard/Download').splitlines():
        adb('push', fixture, REMOTE)
        shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + REMOTE)
    require(shell('sha256sum', REMOTE).split()[0] == SOURCE_SHA, 'Remote fixture differs')
    open_queue()
    tap(exact('Agregar archivos'))
    if not by_text(dump(), exact(NAME)):
        downloads()
    tap(exact(NAME))
    # Some DocumentsUI versions expose an explicit confirmation for multi-select.
    xml = dump()
    if NAME not in xml or 'Agregar archivos' not in xml:
        coord = by_text(xml, lambda t, d: t in {'Open', 'Abrir', 'Select', 'Seleccionar'})
        if coord:
            shell('input', 'tap', *coord)
    def selected():
        try:
            items = jobs()
        except subprocess.CalledProcessError:
            return None
        require(len(items) == 1, 'Unexpected number of jobs')
        jid, job = next(iter(items.items()))
        require(job[1:4] == (NAME, 'BOTH', 'QUEUED'), 'Unexpected imported job')
        return jid
    jid = poll(selected, 45, 'Job was not enqueued')
    require(persisted_read_records(shell('dumpsys', 'activity', 'permissions'), PKG), 'Persisted read grant missing')
    tap(exact('Procesar cola'))
    before_blocks = poll(lambda: active_checkpoint(jobs(), jid, read), 900, 'No committed block while job active', interval=.25)
    require(jobs()[jid][3] == 'RUNNING', 'Job no longer active before force-stop')
    old_pid = pid()
    require(old_pid, 'Missing running app PID')
    shell('am', 'force-stop', PKG)
    poll(lambda: not pid(), 15, 'Process did not stop')
    require(jobs()[jid][3] == 'RUNNING', 'Interrupted state was not left for recovery')
    open_queue()
    poll(lambda: jobs()[jid][3] == 'INTERRUPTED', 45, 'UI did not recover interrupted job')
    capture(serial, apk, out / 'paused', jid)
    stage = 'files/class-queue/results/' + jid + '/.conversor-output-123456789.tmp'
    if check_abandoned_stage:
        shell('run-as', PKG, 'sh', '-c', f"'test ! -e {stage} && printf qa-orphan > {stage}'")
        require(shell('run-as', PKG, 'cat', stage) == 'qa-orphan', 'Cannot create isolated QA stage')
    row = lambda t, d: NAME in t and 'Interrumpido' in t
    tap(row)
    tap(exact('Reanudar'))
    def completed():
        state = jobs()[jid][3]
        require(state not in ('FAILED', 'CANCELLED'), 'Resumed job failed')
        return state == 'COMPLETED'
    poll(completed, 1200, 'Job did not complete after resume', interval=2)
    capture(serial, apk, out / 'completed', jid)
    result = verify(out / 'paused', out / 'completed', jid, SOURCE_SHA)
    if check_abandoned_stage:
        shell('run-as', PKG, 'sh', '-c', f"'test ! -e {stage}'")
        result['abandoned_stage_removed'] = True
    require(result['paused_blocks'] >= before_blocks, 'Committed blocks lost')
    result.update(status='DIRECTED_ANDROID_QUEUE_RECOVERY_ONLY', apk_sha256=apk_sha,
                  force_stop_observed=True, active_blocks_before_stop=before_blocks)
    (out / 'recovery-before-export.json').write_text(json.dumps(result, indent=2) + '\n')
    exports = {}
    for kind in ('txt', 'm4a'):
        name = NAME.rsplit('.', 1)[0] + '-' + jid[:8] + '.' + kind
        target = '/sdcard/Download/' + name
        require(name not in shell('ls', '/sdcard/Download').splitlines(), 'Export target exists')
        tap(lambda t, d: NAME in t and 'Completado' in t)
        tap(exact('Guardar ' + kind.upper()))
        # Navigate only to local Downloads, never a cloud provider.
        downloads()
        xy = poll(lambda: save_coordinates(dump(), name), 25, 'No enabled Downloads save button for expected filename')
        shell('input', 'tap', *xy)
        expected = file_sha(out / 'completed' / ('transcription.txt' if kind == 'txt' else 'audio.m4a'))
        def exported():
            if name not in shell('ls', '/sdcard/Download').splitlines():
                return False
            return shell('sha256sum', target).split()[0] == expected
        poll(exported, 60, 'Export bytes did not match')
        poll(lambda: 'Archivo guardado y verificado' in dump(), 60, 'No verified export state')
        local = out / ('export.' + kind)
        adb('pull', target, local)
        exports[kind] = local
        require(file_sha(local) == expected, 'Pulled export differs')
        (out / ('export-' + kind + '.json')).write_text(json.dumps({'kind': kind, 'sha256': expected, 'verified': True}, indent=2) + '\n')
    result['exports'] = verify_exports(out / 'completed', exports['txt'], exports['m4a'])
    result.update(status='DIRECTED_ANDROID_QUEUE_RECOVERY_ONLY', apk_sha256=apk_sha,
                  force_stop_observed=True, active_blocks_before_stop=before_blocks,
                  limits='Frozen public fixture on translated Android emulator; not physical, low-storage or cloud certification.')
    (out / 'recovery-report.json').write_text(json.dumps(result, indent=2) + '\n')
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True)
    p.add_argument('--apk', required=True, type=Path)
    p.add_argument('--disposable-emulator', required=True, action='store_true')
    p.add_argument('--check-abandoned-stage', action='store_true')
    p.add_argument('fixture', type=Path)
    p.add_argument('evidence', type=Path)
    a = p.parse_args()
    print(json.dumps(run(a.serial, a.apk, a.fixture, a.evidence, check_abandoned_stage=a.check_abandoned_stage), indent=2))


if __name__ == '__main__':
    main()
