import re
import xml.etree.ElementTree as ET

PERMISSION_HEADER = re.compile(r"(?m)^[ \t]*(?:\*\s+)?UriPermission\{[^\r\n]*\}[ \t]*\r?$")
UID_HEADER = re.compile(r"(?m)^[ \t]*\*\s+UID\s+\d+\s+holds:[ \t]*\r?$")

def persisted_read_records(dump, package):
    boundaries = sorted([(m.start(), True) for m in PERMISSION_HEADER.finditer(dump)] +
                        [(m.start(), False) for m in UID_HEADER.finditer(dump)] + [(len(dump), False)])
    records = []
    for (start, is_record), (end, _) in zip(boundaries, boundaries[1:]):
        if not is_record:
            continue
        block = dump[start:end].strip()
        target = re.search(r"(?m)(?:^|[ \t])targetPkg=([^\s]+)(?=\s|$)", block)
        flags = re.search(r"(?m)(?:^|[ \t])persisted=0x([0-9a-fA-F]+)(?=\s|$)", block)
        if target and target.group(1) == package and flags and int(flags.group(1), 16) & 1:
            records.append(block)
    return records

def selected_fixture(xml, package, filename):
    root = ET.fromstring(xml)
    return any(n.get("package") == package and n.get("class") == "android.widget.TextView"
               and (n.get("text") or "").strip().removeprefix("✓").strip() == filename
               for n in root.iter("node"))
