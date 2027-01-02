"""The harness and main-dispatcher lint rules in the production guard.

A fixed sleep in a test is a guess about a loaded runner; the suite waits for
conditions through WaitHarness.kt instead, and the guard refuses a new sleep
anywhere else. A Handler or an imperative dialog built off the main dispatcher
is the same family of race from the app side: a source scan cannot see which
dispatcher a new call site runs on, so a new construction is a finding for
review, named in the guard once reviewed. Compose dialogs are composables and
are not flagged.
"""

import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

import production_guard as guard  # noqa: E402


def _tree(monkeypatch, tmp_path, files):
    for relative, content in files.items():
        path = tmp_path / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    monkeypatch.setattr(guard, "ROOT", tmp_path)
    return guard.collect()


TEST_DIR = "android/app/src/test/java/com/qenglish/app"
MAIN_DIR = "android/app/src/main/java/com/qenglish/app"


def test_a_fixed_sleep_outside_the_harness_is_a_finding(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{TEST_DIR}/FlakyTest.kt": "class FlakyTest { fun t() { Thread.sleep(60) } }\n",
    })
    assert any("fixed sleep outside the waiting harness" in f for f in findings)


def test_the_harness_itself_may_poll(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{TEST_DIR}/WaitHarness.kt": "fun poll() { Thread.sleep(10) }\n",
        f"{TEST_DIR}/CalmTest.kt": "class CalmTest { fun t() { awaitCondition(1) { true } } }\n",
    })
    assert findings == []


def test_a_handler_without_the_main_looper_is_a_finding(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{MAIN_DIR}/Worker.kt": "class Worker { val h = Handler() }\n",
    })
    assert any("Handler built without the main looper" in f for f in findings)


def test_a_handler_on_the_main_looper_is_clean(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{MAIN_DIR}/Worker.kt":
        "class Worker { val h = android.os.Handler(android.os.Looper.getMainLooper()) }\n",
    })
    assert findings == []


def test_a_new_imperative_dialog_is_a_finding_for_review(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{MAIN_DIR}/Screen.kt": "fun show(c: Context) { TimePickerDialog(c, null, 1, 1, true) }\n",
    })
    assert any("imperative TimePickerDialog" in f for f in findings)


def test_a_compose_dialog_is_not_flagged(monkeypatch, tmp_path):
    findings = _tree(monkeypatch, tmp_path, {
        f"{MAIN_DIR}/Screen.kt": (
            "import androidx.compose.ui.window.Dialog\n"
            "fun Show() { Dialog(onDismissRequest = {}) {} }\n"
        ),
    })
    assert findings == []


def test_the_real_tree_is_clean():
    # The guard runs in process in the production gate; the tree it judges is this one.
    assert guard.collect() == []
