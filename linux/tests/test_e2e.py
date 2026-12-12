"""End-to-end: renders real test images, runs the Linux agent with offline OCR (tesseract or RapidOCR) in a temp home,
checks sorting, Unclear queue, exclusions, WhatsApp duplicates, two-pass Gemini (fake API), and that reports are complete."""
import json
import os
import shutil
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
TMP = Path(tempfile.mkdtemp(prefix="sorter-e2e-"))
os.environ["SORTER_AGENT_CONFIG"] = str(TMP / "cfg")
os.environ["SORTER_AGENT_STATE"] = str(TMP / "state")
from sorter_agent import config, engine, reports, vision  # noqa: E402

try:
    from PIL import Image, ImageDraw, ImageFont  # noqa: E402
except ImportError:  # pragma: no cover
    Image = None

FONT = next((p for p in ["/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF/Roboto-Regular.ttf",
                         "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"] if os.path.exists(p)), None)


def render(path, lines, size=(1080, 1600), bg="white"):
    img = Image.new("RGB", size, bg)
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype(FONT, 40) if FONT else ImageFont.load_default()
    y = 80
    for l in lines:
        d.text((50, y), l, fill="black", font=f)
        y += 64
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


SHOTS = {
    "Screenshot_2026-11-26-10-00-00-001_com.google.android.youtube.png": ["Robotics BD", "1.2M subscribers   Subscribe", "Arduino line follower robot with", "L298N motor driver and IR sensor", "Connect the servo and sensor to the", "breadboard, upload code to the", "microcontroller"],
    "Screenshot_2026-11-26-10-00-50-002_com.google.android.youtube.png": ["Robotics BD", "1.2M subscribers   Subscribe", "Arduino line follower robot: PID tuning", "of the motor driver and servo sensor", "calibration on the breadboard, upload", "code to the microcontroller"],
    "Screenshot_2026-11-26-11-00-00-003_com.instagram.android.png": ["codewithharry  Follow", "Python tutorial: list comprehension", "Learn how to write a for loop and", "filter an array in Python programming", "https://www.codewithharry.com/python", "def square(x): return x * x"],
    "Screenshot_2026-11-26-12-00-00-004.png": ["nice view from here today", "feeling good with everyone around"],
    "Screenshot_2026-11-26-13-00-00-005_com.linkedin.android.png": ["We are hiring! Junior Embedded Engineer", "internship. Apply before the deadline", "with your resume and CV. Remote position,", "salary negotiable. Career opportunity", "at a robotics startup, job interview"],
    "Screenshot_2026-11-26-14-00-00-006_com.bkash.customerapp.png": ["bKash", "Send money", "Balance 12,345"],
}


@unittest.skipIf(Image is None, "Pillow not installed")
class E2E(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.home = TMP / "home"
        for n, lines in SHOTS.items():
            render(cls.home / "Pictures/Screenshots" / n, lines)
        render(cls.home / "Pictures/Camera/IMG_20261126_150000.jpg", ["BUET Department of EEE notice", "Class test routine for semester", "Level-2 Term-1. Midterm and final exam", "syllabus attached. Registration deadline", "for course code EEE 201. Lab report", "submission and assignment schedule", "for all students of the university"], bg="#f4f1e8")
        render(cls.home / "Pictures/Camera/IMG_20261126_160000.jpg", [], bg="#88aa66")          # plain photo, no text → stays
        render(cls.home / "Pictures/Banking/Screenshot_2026-11-26-09-00-00.png", ["Account balance 1234567890"])  # never touched
        wa = cls.home / "WhatsApp/Media/WhatsApp Documents"
        wa.mkdir(parents=True)
        (wa / "Notes.docx").write_bytes(b"same-content" * 100)
        (wa / "Notes (1).docx").write_bytes(b"same-content" * 100)
        (wa / "Notes final.docx").write_bytes(b"other-content" * 100)
        os.utime(wa / "Notes.docx", (1_700_000_000, 1_700_000_000))
        priv = cls.home / "WhatsApp/Media/WhatsApp Documents/Private"
        priv.mkdir()
        (priv / "id.docx").write_bytes(b"same-content" * 100)
        cls.cfg = config.Config(onboarded=True, root=str(cls.home), user_name="Test User", device_name="test-laptop",
                                screenshot_folders=["Pictures/Screenshots", "Pictures/Banking"], camera_folders=["Pictures/Camera"],
                                whatsapp_enabled=True, whatsapp_folders=["WhatsApp/Media"],
                                whatsapp_never_touch=["WhatsApp/Media/WhatsApp Documents/Private"], use_clip=False, notify=False)
        cls.store = config.Store()
        cls.backend = vision.ocr_backend(cls.cfg.ocr_backend)
        cls.out = engine.run_all(cls.cfg, cls.store, "Test")
        cls.loc = reports.Locations(str(cls.home))

    def test_1_sorted_into_folders_under_each_source(self):
        if self.backend == "none":
            self.skipTest("no OCR engine")
        s = self.home / "Pictures/Screenshots/sorted"
        self.assertEqual(2, len(list((s / "Electronics_Robotics").glob("*.png"))))
        self.assertTrue((s / "Unclear").is_dir())
        self.assertTrue(list((self.home / "Pictures/Camera/sorted/University").glob("*.jpg")))
        self.assertTrue((self.home / "Pictures/Camera/IMG_20261126_160000.jpg").exists())
        # copy mode: originals stay
        self.assertTrue((self.home / "Pictures/Screenshots/Screenshot_2026-11-26-12-00-00-004.png").exists())
        # banking app screenshot and Banking folder never touched
        self.assertFalse(any("bkash" in p.name for p in s.rglob("*")))
        self.assertFalse((self.home / "Pictures/Banking/sorted").exists())

    def test_2_reports_exist_and_are_complete(self):
        self.assertTrue(Path(self.loc.xlsx).exists())
        self.assertTrue(Path(self.loc.daily_log(engine.today())).exists())
        self.assertTrue(Path(self.loc.where_file).exists())
        z = zipfile.ZipFile(self.loc.xlsx)
        s1 = z.read("xl/worksheets/sheet1.xml").decode()
        for col in reports.sort_columns("Original location"):
            self.assertIn(f">{col.replace('&', '&amp;')}<", s1)
        if self.backend != "none":
            self.assertIn("Robotics BD", s1)
            self.assertIn("Pictures/Screenshots/sorted/Electronics_Robotics/", s1)
            self.assertIn("Unclear (waiting)", s1)
            self.assertIn("2 sequential screenshots", s1)
        doc = zipfile.ZipFile(self.loc.daily_log(engine.today())).read("word/document.xml").decode()
        for s in ["Today at a glance", "Where each output went", "WhatsApp duplicates", "Notes.docx", "Where to find everything", "Skipped never-touch folder: Pictures/Banking"]:
            self.assertIn(s, doc)
        self.assertNotIn("1234567890", s1 + doc)

    def test_3_whatsapp_exact_duplicates_only(self):
        wa = self.home / "WhatsApp/Media/WhatsApp Documents"
        self.assertTrue((wa / "Notes (1).docx").exists())          # newest kept
        self.assertFalse((wa / "Notes.docx").exists())             # older → holding
        self.assertTrue((wa / "Notes final.docx").exists())        # different content untouched
        self.assertTrue((wa / "Private/id.docx").exists())         # never-touch folder untouched
        held = self.store.held()
        self.assertEqual(1, len(held))
        self.assertTrue(Path(held[0]["held"]).exists())
        self.assertTrue(held[0]["held"].startswith(self.loc.hold_root))

    def test_4_pass2_updates_rows_in_place(self):
        if self.backend == "none":
            self.skipTest("no OCR engine")
        before = self.store.entries()
        n_unclear = sum(1 for e in before for s in e.items if s.unclear)
        self.assertGreaterEqual(n_unclear, 1)
        sent = []

        def fake(key, model, path, hint):
            sent.append(path)
            return 200, json.dumps({"candidates": [{"content": {"parts": [{"text": json.dumps({"source_app": "Facebook", "channel": "Travel BD", "link": None,
                    "category": "Educational", "topic": "Field trip notes", "summary": "A scenic field-trip post.", "keywords": ["trip"]})}]}}]})
        cfg = config.Config(**{**self.cfg.__dict__, "ai_mode": "auto", "gemini_key": "test"})
        rec = engine.pass2(cfg, self.store, call=fake)
        self.store.add_run(engine.today(), rec)
        after = self.store.entries()
        self.assertEqual(len(before), len(after))                    # no duplicated rows
        self.assertEqual(n_unclear, rec.ai_resolved)
        self.assertTrue(all("/sorted/Unclear/" in p for p in sent))   # only the Unclear queue is sent
        self.assertFalse(any("WhatsApp" in p or "Camera" in p for p in sent))
        row = next(e for e in after if e.topic == "Field trip notes")
        self.assertEqual("Gemini Flash-Lite (pass 2)", row.items[0].read_by)
        self.assertTrue((self.home / "Pictures/Screenshots/sorted/Educational").is_dir())
        engine.finish(cfg, self.store, engine.today(), "t", [])
        s1 = zipfile.ZipFile(self.loc.xlsx).read("xl/worksheets/sheet1.xml").decode()
        self.assertIn("Field trip notes", s1)
        self.assertEqual(len(after) + 1, s1.count("<row "))

    def test_5_reports_survive_failures(self):
        orig_wa, orig_p1 = engine.whatsapp, engine.pass1
        engine.whatsapp = lambda *a, **k: (_ for _ in ()).throw(RuntimeError("boom-wa"))
        engine.pass1 = lambda *a, **k: (_ for _ in ()).throw(RuntimeError("boom-p1"))
        try:
            Path(self.loc.xlsx).unlink()
            engine.run_all(self.cfg, self.store, "Failure test")
        finally:
            engine.whatsapp, engine.pass1 = orig_wa, orig_p1
        self.assertTrue(Path(self.loc.xlsx).exists())
        doc = zipfile.ZipFile(self.loc.daily_log(engine.today())).read("word/document.xml").decode()
        self.assertIn("boom-p1", doc); self.assertIn("boom-wa", doc)

    def test_6_approve_delete(self):
        held = self.store.held()
        n = engine.delete_approved(self.cfg, self.store, held, engine.today())
        self.assertEqual(1, n)
        self.assertEqual([], self.store.held())

    @classmethod
    def tearDownClass(cls):
        out = os.environ.get("SORTER_SAMPLE_OUT")
        if out:
            Path(out).mkdir(parents=True, exist_ok=True)
            shutil.copytree(cls.home, Path(out) / "e2e-home", dirs_exist_ok=True)


if __name__ == "__main__":
    unittest.main()
