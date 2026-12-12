import datetime as dt
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from sorter_agent import core  # noqa: E402

ARDUINO = "Robotics BD\n1.2M subscribers  Subscribe\nArduino line follower robot with L298N motor driver and IR sensor\nConnect the servo and sensor to the breadboard, upload code to the microcontroller"
PYTHON = "codewithharry • Follow\nPython tutorial: list comprehension explained\nLearn how to write a for loop and filter an array in Python\nhttps://www.codewithharry.com/tutorial/python-list\n12.3k likes"
PYCODE = "codewithharry • Follow\nPython tutorial: list comprehension explained\nLearn how to write a for loop and filter an array in Python\ndef square(x): return x * x\nprint([square(i) for i in range(10)])\n12.3k likes  Reply  Share"
JOB = "We are hiring! Junior Embedded Engineer internship\nApply before the deadline with your resume and CV. Remote position, salary negotiable.\nCareer opportunity at a robotics startup"
UNI = "BUET Department of EEE notice\nClass test routine for semester Level-2 Term-1. Midterm and final exam syllabus attached.\nRegistration deadline for course code EEE 201"
BANK = "Account balance 1234567890123 transferred via bKash payment to card 4111 1111 1111 1111 transaction receipt"
VAGUE = "nice view from here today feeling good with everyone around here"


class CoreTest(unittest.TestCase):
    clf = core.Classifier.default()

    def test_classify_same_as_android(self):
        self.assertEqual("Programming", self.clf.classify(PYCODE, "Instagram").category)
        self.assertEqual("Electronics_Robotics", self.clf.classify(ARDUINO, "YouTube").category)
        self.assertEqual("Jobs_Career", self.clf.classify(JOB, "LinkedIn").category)
        self.assertEqual("University", self.clf.classify(UNI).category)
        fin = self.clf.classify(BANK)
        self.assertEqual("Finance", fin.category)
        self.assertIn("withheld", fin.topic)
        self.assertEqual("Other", self.clf.classify("sunset beach holiday family").category)

    def test_source_channel_link(self):
        self.assertEqual("Instagram", core.detect_source("Screenshot_2026-11-14-21-05-33-123_com.instagram.android.jpg", PYTHON)[0])
        self.assertEqual(("YouTube", "Robotics BD"), core.detect_source("x.png", ARDUINO))
        self.assertEqual("codewithharry", core.find_channel("Instagram", PYTHON))
        self.assertEqual("https://www.codewithharry.com/tutorial/python-list", core.find_link(PYTHON))
        self.assertTrue(core.is_bank_package("com.bkash.customerapp"))

    def test_masking(self):
        self.assertEqual("•••••••••••23", core.mask_numbers("1234567890123"))
        self.assertFalse(core.has_meaningful_text("12:45 LTE 87%"))

    def test_pass1_decisions(self):
        c = self.clf.classify
        self.assertEqual(core.SORT, core.decide(False, False, ARDUINO, c(ARDUINO, "YouTube")))
        self.assertEqual(core.UNCLEAR_D, core.decide(False, False, VAGUE, c(VAGUE)))
        self.assertEqual(core.UNCLEAR_D, core.decide(False, False, "", None))
        self.assertEqual(core.LEAVE, core.decide(False, True, ARDUINO, c(ARDUINO)))
        self.assertEqual(core.LEAVE, core.decide(True, False, "sunset", c("sunset")))
        self.assertEqual(core.SORT, core.decide(True, False, UNI + "\n" + UNI, c(UNI + UNI)))
        self.assertEqual(core.SORT, core.decide(False, False, BANK, c(BANK)))

    def test_exclusions(self):
        r = core.DEFAULT_EXCLUSIONS
        for p in ["Pictures/Banking", "Pictures/Banking/2024", "DCIM/Personal", "Pictures/Family/x", "a/My Private", "Download/bKash", "x/.Statuses"]:
            self.assertTrue(core.is_excluded(p, r), p)
        for p in ["DCIM/Screenshots", "Pictures/Familyday", "Pictures/Screenshots"]:
            self.assertFalse(core.is_excluded(p, r), p)

    def test_agent_name_and_schedule(self):
        self.assertEqual("Alex Rahman - laptop Sorter Agent", core.agent_name(" Alex  Rahman", "laptop"))
        self.assertEqual("User - Device Sorter Agent", core.agent_name("", None))
        now = dt.datetime(2026, 11, 26, 22, 0)  # Thursday
        self.assertIsNone(core.Schedule().next_run(now))
        self.assertEqual(dt.datetime(2026, 11, 27, 21, 0), core.Schedule(True, 21, 0).next_run(now))
        self.assertEqual(dt.datetime(2026, 11, 30, 9, 30), core.Schedule(True, 9, 30, ["Mon"]).next_run(now))
        self.assertEqual("Mon,Fri *-*-* 20:15:00", core.Schedule(True, 20, 15, ["Fri", "Mon"]).on_calendar())
        self.assertEqual("*-*-* 21:00:00", core.Schedule(True, 21, 0).on_calendar())

    def test_grouping_and_duplicates(self):
        b = 1_795_665_600_000
        mk = lambda n, t, ch, text: core.ShotItem(n, n, t, "YouTube", ch, "Electronics_Robotics", "t", [], sorted(set(core.meaningful_words(text))), n, "Pictures/Screenshots")
        g = core.group([mk("a", b, "Robotics BD", ARDUINO), mk("b", b + 40000, "Robotics BD", ARDUINO), mk("c", b + 3600000, "Robotics BD", ARDUINO)], "2026-11-26")
        self.assertEqual([2, 1], [len(e.items) for e in g])
        self.assertTrue(g[0].summary.startswith("2 sequential screenshots"))
        g2 = core.group([mk("a", b, "Robotics BD", ARDUINO), mk("b", b + 50000, "RoboticsBD", ARDUINO + " PID tuning")], "2026-11-26")
        self.assertEqual([2], [len(e.items) for e in g2])   # OCR dropped the space in the channel name
        plan = core.plan_duplicates([("/a.docx", 10, 1, "h"), ("/a (1).docx", 10, 3, "h"), ("/b.docx", 10, 2, "x")])
        self.assertEqual(1, len(plan)); self.assertEqual("/a (1).docx", plan[0]["keep"][0]); self.assertEqual(["/a.docx"], [o[0] for o in plan[0]["older"]])

    def test_no_hardcoded_person(self):
        root = Path(__file__).resolve().parents[1]
        for f in list((root / "sorter_agent").rglob("*.py")) + [root / "install.sh", root / "README.md"]:
            if f.exists():
                self.assertNotIn("oli" + "ul", f.read_text().lower(), str(f))


if __name__ == "__main__":
    unittest.main()
