"""Summarize test failures for the APK. Build errors remain fatal."""
import os, re
from pathlib import Path
import xml.etree.ElementTree as ET

failed, passed, skipped = [], 0, 0
for module in ['patches', 'extensions/instagram']:
    count = 0
    for file in Path(module, 'build/test-results').glob('**/TEST-*.xml'):
        suite = ET.parse(file).getroot()
        cases = suite.findall('testcase')
        if not cases and int(suite.attrib['tests']):
            raise ValueError('Incomplete test report')
        for case in cases:
            count += 1
            if case.find('failure') is not None or case.find('error') is not None:
                failed.append(re.sub('[^a-zA-Z0-9_.-]', '_', case.get('classname','Unknown').split('.')[-1]))
            elif case.find('skipped') is not None:
                skipped += 1
            else:
                passed += 1
    if not count:
        raise ValueError('Missing test reports: '+module)
names = ', '.join(sorted(set(failed)))
summary = f'{len(failed)} failed, {passed} passed, {skipped} skipped'
if names:
    summary += ' - ' + (names if len(names)<=185 else names[:180]+'...')
    print('::warning::'+summary)
with open(os.environ['GITHUB_STEP_SUMMARY'],'a',encoding='utf8') as out:
    print('### SecoGram tests',summary,names,sep='\n\n',file=out)
with open(os.environ['GITHUB_OUTPUT'],'a',encoding='utf8') as out:
    print('summary='+summary,file=out)
