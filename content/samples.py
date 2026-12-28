"""Synthetic sample quality documents (NCR, 8D, supplier email threads) used as Writing Lab
model texts and correction-practice material.

ALL CONTENT IS SYNTHETIC. Supplier names (BrightVue Optoelectronics, DeltaPCB Manufacturing,
GoldCircuits Electronics, ClearSound Acoustics, PackWell Cartons), the buyer name
(NileView Electronics), all people, lot codes, dates, quantities and email addresses are
invented for training and do not come from any real workplace.

Variants:
  - "model": clean professional English at roughly the stated CEFR level; learn-from material.
  - "practice_errors": the same facts written with typical B1 Arabic-speaker mistakes, with an
    error key at the bottom; correction-practice material. Facts (numbers, codes, dates) are
    identical to the paired model version so learners can compare without factual drift.

doc_type values match the Writing Lab doc types in the writing API.
"""
import os

_HERE = os.path.dirname(os.path.abspath(__file__))

SAMPLES = [
    dict(id="ncr-2026-014-dead-pixels-model", doc_type="ncr", variant="model", cefr="B2",
         scenario="dead_pixels_panel", pair="ncr-2026-014-dead-pixels-practice",
         path="samples/ncr-2026-014-dead-pixels-model.md",
         title="NCR: dead pixels on 55\" LCD panel lot LCD-26C-118"),
    dict(id="ncr-2026-014-dead-pixels-practice", doc_type="ncr", variant="practice_errors", cefr="B1",
         scenario="dead_pixels_panel", pair="ncr-2026-014-dead-pixels-model",
         path="samples/ncr-2026-014-dead-pixels-practice.md",
         title="NCR (with learner errors): dead pixels on panel lot LCD-26C-118"),
    dict(id="ncr-2026-019-tombstoning-model", doc_type="ncr", variant="model", cefr="B2",
         scenario="tombstoning_mainboard", pair="ncr-2026-019-tombstoning-practice",
         path="samples/ncr-2026-019-tombstoning-model.md",
         title="NCR: tombstoning on mainboard lot MB-2605-A17"),
    dict(id="ncr-2026-019-tombstoning-practice", doc_type="ncr", variant="practice_errors", cefr="B1",
         scenario="tombstoning_mainboard", pair="ncr-2026-019-tombstoning-model",
         path="samples/ncr-2026-019-tombstoning-practice.md",
         title="NCR (with learner errors): tombstoning on mainboard lot MB-2605-A17"),
    dict(id="ncr-2026-024-power-board-model", doc_type="ncr", variant="model", cefr="B2",
         scenario="power_board_no_power", pair=None,
         path="samples/ncr-2026-024-power-board-model.md",
         title="NCR: power board no-power-on, lot PB-26W-042"),
    dict(id="ncr-2026-027-label-mismatch-model", doc_type="ncr", variant="model", cefr="B1",
         scenario="label_mismatch_carton", pair="ncr-2026-027-label-mismatch-practice",
         path="samples/ncr-2026-027-label-mismatch-model.md",
         title="NCR: carton label mismatch, lot CT-26L-310"),
    dict(id="ncr-2026-027-label-mismatch-practice", doc_type="ncr", variant="practice_errors", cefr="A2",
         scenario="label_mismatch_carton", pair="ncr-2026-027-label-mismatch-model",
         path="samples/ncr-2026-027-label-mismatch-practice.md",
         title="NCR (with learner errors): carton label mismatch, lot CT-26L-310"),
    dict(id="ncr-2026-031-speaker-model", doc_type="ncr", variant="model", cefr="B1",
         scenario="speaker_distortion", pair=None,
         path="samples/ncr-2026-031-speaker-model.md",
         title="NCR: distorted sound on speaker lot SPK-26K-077"),
    dict(id="8d-2026-006-tombstoning-model", doc_type="8d", variant="model", cefr="C1",
         scenario="tombstoning_mainboard", pair=None,
         path="samples/8d-2026-006-tombstoning-model.md",
         title="8D: tombstoning on mainboard (supplier response, closed)"),
    dict(id="8d-2026-009-dead-pixels-model", doc_type="8d", variant="model", cefr="C1",
         scenario="dead_pixels_panel", pair="8d-2026-009-dead-pixels-practice",
         path="samples/8d-2026-009-dead-pixels-model.md",
         title="8D: recurring dead pixels, ESD root cause (closed)"),
    dict(id="8d-2026-009-dead-pixels-practice", doc_type="8d", variant="practice_errors", cefr="B1",
         scenario="dead_pixels_panel", pair="8d-2026-009-dead-pixels-model",
         path="samples/8d-2026-009-dead-pixels-practice.md",
         title="8D (with learner errors): recurring dead pixels"),
    dict(id="8d-2026-011-label-mismatch-model", doc_type="8d", variant="model", cefr="B2",
         scenario="label_mismatch_carton", pair=None,
         path="samples/8d-2026-011-label-mismatch-model.md",
         title="8D: carton label mismatch, poka-yoke fix (closed)"),
    dict(id="email-thread-containment-model", doc_type="supplier_email", variant="model", cefr="B2",
         scenario="tombstoning_mainboard", pair="email-thread-followup-practice",
         path="samples/email-thread-containment-model.md",
         title="Email thread: containment request, supplier reply, corrective-action follow-up"),
    dict(id="email-thread-followup-practice", doc_type="supplier_email", variant="practice_errors", cefr="B1",
         scenario="dead_pixels_panel", pair="email-thread-containment-model",
         path="samples/email-thread-followup-practice.md",
         title="Email thread (with learner errors): containment request and follow-up"),
]

def text(sample_id: str) -> str:
    """Return the markdown text of one sample document."""
    s = next(s for s in SAMPLES if s["id"] == sample_id)
    with open(os.path.join(_HERE, s["path"]), encoding="utf-8") as f:
        return f.read()
