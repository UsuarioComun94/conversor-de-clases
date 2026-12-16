"""Locate the enabled save button in a local Downloads CREATE_DOCUMENT screen."""
import re
import xml.etree.ElementTree as ET

PACKAGES = {'com.google.android.documentsui', 'com.android.documentsui'}


def save_coordinates(xml, filename):
    nodes = list(ET.fromstring(xml).iter('node'))
    docs = [n for n in nodes if n.get('package') in PACKAGES]
    if not any(n.get('resource-id', '').endswith(':id/breadcrumb_text') and n.get('text', '').casefold() in {'downloads', 'descargas'} for n in docs):
        return None
    if not any(n.get('class') == 'android.widget.EditText' and n.get('resource-id') == 'android:id/title' and n.get('text') in {filename, filename.rsplit('.', 1)[0]} for n in docs):
        return None
    buttons = [n for n in docs if n.get('resource-id') == 'android:id/button1' and n.get('class') == 'android.widget.Button' and n.get('enabled') == 'true' and n.get('clickable') == 'true' and n.get('text', '').strip().casefold() in {'save', 'guardar'}]
    if len(buttons) != 1:
        return None
    match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', buttons[0].get('bounds', ''))
    if not match:
        return None
    x1, y1, x2, y2 = map(int, match.groups())
    return ((x1+x2)//2, (y1+y2)//2) if x2 > x1 and y2 > y1 else None
