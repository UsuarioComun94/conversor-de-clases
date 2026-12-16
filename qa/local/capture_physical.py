"""Read-only ADB sampler for QA16; raw evidence, not a certification."""
import argparse
import json
import re
import subprocess
import time
from pathlib import Path

PKG = 'com.conversor.clases.parakeet.qa'
PROPS = {'model': 'ro.product.model', 'primary_abi': 'ro.product.cpu.abi',
         'api': 'ro.build.version.sdk', 'native_bridge': 'ro.dalvik.vm.native.bridge',
         'kernel_qemu': 'ro.kernel.qemu', 'boot_qemu': 'ro.boot.qemu'}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def parse_settings(raw):
    lines = raw.strip().splitlines()
    require(len(lines) == 3 and all(v in ('0', '1') for v in lines), 'Unknown connectivity setting')
    return dict(airplane=lines[0] == '1', wifi=lines[1] == '1', mobile_data=lines[2] == '1')


def parse_pss(raw):
    # Reject multiple processes or unknown output rather than guess a subtotal.
    values = re.findall(r'(?m)^\s*TOTAL PSS:\s*(\d+)\b', raw)
    require(len(values) == 1 and int(values[0]) > 0, 'Missing or ambiguous app PSS')
    return int(values[0])


def capture(serial, seconds, out):
    require(not serial.startswith('emulator-') and ':' not in serial, 'Use a physical USB ADB device')
    require(10 <= seconds <= 7200, 'Capture duration must be 10..7200 seconds')
    require(not out.exists(), 'Output already exists')
    def adb(*args, timeout=10):
        return subprocess.check_output(['adb', '-s', serial, *args], text=True, timeout=timeout).strip()
    require(adb('get-state') == 'device', 'Device unavailable')
    props = {key: adb('shell', 'getprop', value) for key, value in PROPS.items()}
    require(props['kernel_qemu'] in ('', '0') and props['boot_qemu'] in ('', '0'), 'Emulator properties detected')
    require(props['native_bridge'] in ('', '0', 'none') and props['primary_abi'] == 'arm64-v8a', 'Not native ARM64')
    require(props['api'].isdigit() and int(props['api']) >= 26, 'Unsupported API')
    meminfo = adb('shell', 'cat', '/proc/meminfo')
    mem = re.search(r'(?m)^MemTotal:\s+(\d+)\s+kB', meminfo)
    require(mem, 'MemTotal unavailable')
    paths = adb('shell', 'pm', 'path', PKG).splitlines()
    require(len(paths) == 1 and paths[0].startswith('package:'), 'Expected one installed QA APK')
    apk_hash = adb('shell', 'sha256sum', paths[0][8:], timeout=60).split()[0]
    require(re.fullmatch('[a-f0-9]{64}', apk_hash), 'APK hash unavailable')
    out.mkdir(parents=True, exist_ok=False)
    (out / 'device.json').write_text(json.dumps(dict(properties=props, mem_total_kib=int(mem[1]), apk_sha256=apk_hash,
                                                    status='RAW_PHYSICAL_CAPTURE_ONLY'), indent=2)+'\n')
    start = time.monotonic()
    previous = None
    with (out / 'samples.jsonl').open('x', encoding='utf-8') as stream:
        while time.monotonic() - start < seconds:
            tick = time.monotonic()
            # Each sample is retained even if the parser cannot establish its validity.
            raw = adb('shell', 'dumpsys', 'meminfo', PKG)
            settings = adb('shell', 'settings get global airplane_mode_on; settings get global wifi_on; settings get global mobile_data')
            elapsed = time.monotonic() - start
            record = dict(t_seconds=elapsed, capture_seconds=time.monotonic()-tick, raw_meminfo=raw, raw_settings=settings)
            try:
                record.update(parse_settings(settings), pss_kib=parse_pss(raw))
                record['valid'] = previous is None or elapsed - previous <= 5
            except ValueError as exc:
                record.update(valid=False, error=str(exc))
            stream.write(json.dumps(record, ensure_ascii=False)+'\n')
            stream.flush()
            previous = elapsed
            time.sleep(max(0, 2 - (time.monotonic()-tick)))
    print('RAW_PHYSICAL_CAPTURE_ONLY:', out)


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True)
    p.add_argument('--seconds', required=True, type=int)
    p.add_argument('output', type=Path)
    args = p.parse_args()
    capture(args.serial, args.seconds, args.output)
