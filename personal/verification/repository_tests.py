"""Runs the repository's tests the way CI does, minus the ones for languages the personal builds leave out."""
from pathlib import Path
import sys
import unittest

# As "python -m unittest" does from the repository root: the tests import tools and tests as packages.
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

# The personal builds ship English, Traditional Chinese and Japanese only (resourceConfigurations).
LEFT_OUT = {"test_hebrew_resources.HebrewResourcesTest.test_hebrew_strings_cover_default_and_keep_format_arguments"}


def kept(suite):
    result = unittest.TestSuite()
    for item in suite:
        if isinstance(item, unittest.TestSuite): result.addTest(kept(item))
        elif item.id() not in LEFT_OUT: result.addTest(item)
    return result


if __name__ == "__main__":
    print("Left out: " + ", ".join(sorted(LEFT_OUT)))
    outcome = unittest.TextTestRunner(verbosity=2).run(kept(unittest.defaultTestLoader.discover("tests", "test*.py")))
    sys.exit(not outcome.wasSuccessful())
