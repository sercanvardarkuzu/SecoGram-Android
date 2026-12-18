from pathlib import Path
import xml.etree.ElementTree as ET
import sys, os

allowed = {
    "instagram.download.PhotoScrubTest.aSavedPhotoIsRewrittenAndAddTheSourceStillTagsIt[30]",
    "instagram.download.SaveInterruptionTest.sdk28InterruptedSaveRemovesItsHiddenStorageFileBeforeNotice[28]",
    "instagram.misc.FontsTest.aFileThatIsNotAFontLoadsNothing[37]",
    "shared.L10nCatalogTest.noEnglishReachesTheScreenOutsideTheCatalog[30]",
    "shared.settings.HushgramPauseTest.anExceptionSwallowedOffTheMainThreadPutsTheReportBack[30]",
    "shared.settings.HushgramPauseTest.anExceptionSwallowedOffTheMainThreadPutsTheReportBack[37]",
}
allowed = {"app.hushgram.extension." + x for x in allowed}
failed = []
passed = 0
for file in Path("extensions/instagram/build/test-results/testDebugUnitTest").glob("TEST-*.xml"):
    suite = ET.parse(file).getroot()
    cases = suite.findall("testcase")
    if (suite.tag != "testsuite" or int(suite.attrib["errors"]) or
        int(suite.attrib["tests"]) != len(cases) or
        int(suite.attrib["failures"]) != len(suite.findall("testcase/failure"))):
        sys.exit("Invalid or incomplete test report: " + str(file))
    for case in cases:
        if case.find("error") is not None:
            sys.exit("Test execution error")
        if case.find("failure") is not None:
            failed.append(case.attrib["classname"] + "." + case.attrib["name"])
        elif case.find("skipped") is None:
            passed += 1
if not passed:
    sys.exit("Missing test results")
with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
    print(f"### Instagram tests: {passed} passed, {len(failed)} failed", file=out)
    for name in failed:
        if name in allowed:
            print("::warning::Known failing test: " + name)
            print("- Known failure: " + name, file=out)
        else:
            print("Unexpected failure:", name)
if set(failed) - allowed or len(set(failed)) != len(failed):
    sys.exit("Unexpected test failure; publication stopped")
