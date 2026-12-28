---
id: 8d-2026-006-tombstoning-model
doc_type: 8d
variant: model
cefr: C1
pair: null
scenario: tombstoning_mainboard
related: ncr-2026-019-tombstoning-model
---

# 8D Report

| Field | Detail |
|---|---|
| 8D No. | 8D-2026-006 |
| Related NCR | NCR-2026-019 |
| Date opened | 30 April 2026 |
| Date closed | 9 June 2026 |
| Supplier | DeltaPCB Manufacturing Ltd. |
| Part | Mainboard MB-55-200-V3, lot MB-2605-A17 |
| Customer contact | Eng. M. Samy, IQC, NileView Electronics |
| Supplier contact | Mr. Liu Wei, Quality Manager |

## D1 - Team

- Mr. Liu Wei - Quality Manager (team leader)
- Ms. Zhao Lin - SMT Process Engineer
- Mr. Chen Bo - Reflow Process Specialist
- Ms. Amira Fekry - Supplier Quality Engineer, NileView Electronics (customer representative)

## D2 - Problem description

Four of 125 sampled mainboards from lot MB-2605-A17 (date code 2615) showed tombstoning on chip resistor R245 (0402). The lot was rejected at incoming inspection. No field failures have been reported for earlier lots.

## D3 - Interim containment actions

| Action | Owner | Date | Result |
|---|---|---|---|
| 100% visual inspection of lots MB-2605-A17/A18 at customer IQC | Customer IQC | 29 Apr | 4 defective in lot A17; 0 in 1,800 pcs of lot A18 |
| Re-test of supplier finished-goods stock, date code 2615 (4,800 pcs) | DeltaPCB | 30 Apr | 23 defective boards found and scrapped |
| Shipment stop for date code 2615 | DeltaPCB | 30 Apr | No further boards shipped |
| Sorted stock marked with a green dot and re-inspected before shipment | DeltaPCB | 2 May | Effective until D6 verified |

## D4 - Root cause analysis (5-Why)

1. **Why** did the resistors stand up? - Uneven wetting force during reflow lifted one end of the component.
2. **Why** was the wetting force uneven? - Excess solder paste on one pad.
3. **Why** was there excess paste? - The stencil apertures for R245 were 10% wider than the design.
4. **Why** were the apertures wider than the design? - The stencil was modified locally in January to fix a solder-insufficient complaint, without a design review.
5. **Why** was there no design review? - The stencil modification process had no mandatory review step for aperture changes.

**Root cause:** an unreviewed stencil modification (process escape), made possible by a missing review step in the stencil modification procedure (systemic cause).

## D5 - Permanent corrective actions chosen

1. Revert the R245 stencil apertures to the design dimensions and verify with a paste-height measurement study.
2. Add a mandatory engineering review and customer notification step for any stencil aperture change.
3. Add paste-height SPC monitoring (X-bar/R chart) at the printing station.

## D6 - Implementation and validation

| Action | Date implemented | Validation |
|---|---|---|
| New stencil ordered and verified | 12 May | Paste height Cpk 1.67 on 30 boards |
| Procedure QP-14 updated with review step | 15 May | Internal audit finding closed |
| Paste-height SPC live | 18 May | 6 weeks of stable data, no points out of control |
| Verification lots MB-2606-B01 to B05 shipped | 19 May - 2 Jun | Zero tombstoning in 5 consecutive lots (sampled 125 pcs each at customer IQC) |

## D7 - Prevent recurrence

- Stencil design review added to the new-project and engineering-change checklists.
- Stencil life limit set to 50,000 prints, with automatic alert in the MES.
- SMT operators and stencil-room staff retrained on the updated procedure QP-14 (training records TR-2026-33).
- Control plan and PFMEA updated (revision C, 15 May 2026).

## D8 - Recognize the team

The customer thanks the DeltaPCB team for the fast containment and the thorough analysis. The 8D is closed based on the verification data in D6. Paste-height SPC data will be reviewed monthly for one further quarter.

**Prepared by:** Mr. Liu Wei, Quality Manager, DeltaPCB
**Approved by:** Ms. Amira Fekry, SQE, NileView Electronics
