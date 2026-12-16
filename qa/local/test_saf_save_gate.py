import unittest
from saf_save_gate import save_coordinates

NAME = 'Conversor_QA_FLEURS-cdaee032.txt'
XML = f'''<hierarchy><node package="com.google.android.documentsui" resource-id="com.google.android.documentsui:id/breadcrumb_text" text="Downloads"/><node package="com.google.android.documentsui" class="android.widget.EditText" resource-id="android:id/title" text="{NAME}"/><node package="com.google.android.documentsui" class="android.widget.Button" resource-id="android:id/button1" text="SAVE" enabled="true" clickable="true" bounds="[218,568][306,616]"/></hierarchy>'''


class SaveTests(unittest.TestCase):
    def test_uppercase(self):
        self.assertEqual(save_coordinates(XML, NAME), (262, 592))

    def test_spanish(self):
        self.assertEqual(save_coordinates(XML.replace('SAVE', 'GUARDAR').replace('Downloads', 'Descargas'), NAME), (262, 592))

    def test_wrong_location(self):
        self.assertIsNone(save_coordinates(XML.replace('Downloads', 'Drive'), NAME))

    def test_wrong_name(self):
        self.assertIsNone(save_coordinates(XML, 'another.txt'))

    def test_disabled(self):
        self.assertIsNone(save_coordinates(XML.replace('enabled="true"', 'enabled="false"'), NAME))

    def test_wrong_package(self):
        self.assertIsNone(save_coordinates(XML.replace('com.google.android.documentsui', 'other.app'), NAME))

    def test_ambiguous(self):
        button = XML[XML.rindex('<node'):XML.rindex('</hierarchy>')]
        self.assertIsNone(save_coordinates(XML.replace('</hierarchy>', button + '</hierarchy>'), NAME))

    def test_wrong_button(self):
        self.assertIsNone(save_coordinates(XML.replace('android:id/button1', 'android:id/button2'), NAME))
