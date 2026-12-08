import re
import xml.etree.ElementTree as ET


def scan_result_cards(xml, package):
    seen = set()
    for node in ET.fromstring(xml).iter('node'):
        if node.get('package') != package or node.get('class') != 'android.widget.TextView':
            continue
        label = (node.get('text') or '').strip()
        for kind in ('TXT', 'M4A'):
            if re.fullmatch(r'✓ Archivo ' + kind + r' listo \(\d+ KB\)', label):
                seen.add(kind)
    return seen


def result_swipe(xml, package, seen):
    if seen not in ({'TXT'}, {'M4A'}):
        return None
    for node in ET.fromstring(xml).iter('node'):
        if node.get('package') != package or node.get('scrollable') != 'true':
            continue
        match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
        if not match:
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        if x2 <= x1 or y2 - y1 < 100:
            continue
        x = (x1 + x2) // 2
        high = y1 + (y2 - y1) * 4 // 5
        low = y1 + (y2 - y1) // 4
        start, end = (high, low) if seen == {'TXT'} else (low, high)
        return tuple(map(str, (x, start, x, end, 400)))
    return None
