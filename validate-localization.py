#!/usr/bin/env python3
"""Validate resource key, placeholder and escape parity without Android SDK."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET
p = Path(__file__).parent / 'android/app/src/main/res'
a = ET.parse(p / 'values/strings.xml').getroot()
b = ET.parse(p / 'values-zh-rCN/strings.xml').getroot()
def keyed(root):
    result = {}
    for e in root:
        k = (e.tag, e.attrib['name'])
        assert k not in result, ('duplicate', k)
        result[k] = e
    return result
x,y = keyed(a), keyed(b)
assert x.keys() == y.keys(), ('keys differ', x.keys()-y.keys(), y.keys()-x.keys())
pattern = r'%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]'
for k,e in x.items():
    s,t = ''.join(e.itertext()), ''.join(y[k].itertext())
    assert re.findall(pattern,s) == re.findall(pattern,t), ('placeholder mismatch',k)
    assert s.count(r'\n') == t.count(r'\n'), ('newline mismatch',k)
    assert t.strip(), ('empty',k)
    assert not re.search(r"(?<!\\)'",t), ('unescaped apostrophe', k)
    assert e.attrib == y[k].attrib, ('attribute mismatch', k)
print(f'PASS: {len(x)}/{len(x)} resource entries; identical keys, printf placeholders, newline escapes and attributes.')
print('No source plurals or string-arrays found.' if not any(e.tag in ('plurals','string-array') for e in a) else 'Review plural/array entries separately.')
