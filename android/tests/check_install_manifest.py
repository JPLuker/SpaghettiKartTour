"""Reject APKs Android will only install using adb's test override."""
import sys
from xml.etree import ElementTree

app = ElementTree.parse(sys.argv[1]).getroot().find("application")
if app is None or app.get("{http://schemas.android.com/apk/res/android}testOnly", "false") != "false":
    sys.exit("APK manifest must allow ordinary installation")
