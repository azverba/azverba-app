---
id: ncr-2026-024-power-board-model
doc_type: ncr
variant: model
cefr: B2
pair: null
scenario: power_board_no_power
---

# Non-Conformance Report

| Field | Detail |
|---|---|
| NCR No. | NCR-2026-024 |
| Date issued | 9 May 2026 |
| Issued by | Eng. M. Samy, IQC |
| Part name | Power board for model 43FHD-150 |
| Part number | PB-43-150-V2 |
| Supplier | GoldCircuits Electronics Co. |
| PO number | PO-4502-8933 |
| Lot code | PB-26W-042 |
| Received quantity | 1,800 pcs |
| Sample size | 32 pcs (functional test: AQL 0, special level S-3) |

## 1. Problem description

During the electrical function test on 9 May 2026, 4 of the 32 sampled power boards showed a complete no-power-on condition: the standby LED did not light and there was no output voltage on the main rail. A visual check of the failed units found burn marks and a cracked package on capacitor C118 (electrolytic, 47 uF / 450 V) in three units; the fourth unit showed no visible damage.

Because this is a functional failure with a possible safety aspect, the sampling plan requires zero failures; the lot is rejected.

## 2. Location of detection

IQC electrical test bench 2, function and safety test.

## 3. Disposition

- Lot PB-26W-042 is **rejected** and moved to the quarantine area.
- The four failed boards are quarantined separately for failure analysis.
- Production was informed; no power boards from this lot entered the line.

## 4. Containment requested from supplier

1. Confirm receipt of this NCR within 24 hours.
2. Stop all further shipments of part PB-43-150-V2 until the root cause is confirmed.
3. Provide failure analysis of the returned units and a full 8D report within 10 working days.
4. Confirm the capacitor supplier and date codes used on this lot.

## 5. Attachments

- Photos of capacitor C118 damage (3 files)
- Electrical test records IR-2026-0468
- Hi-pot test results for the sample (all passed)

**Prepared by:** Eng. M. Samy, IQC Engineer
**Reviewed by:** Eng. H. Adel, Quality Supervisor
**Safety note:** Failed units must not be powered again before analysis.
