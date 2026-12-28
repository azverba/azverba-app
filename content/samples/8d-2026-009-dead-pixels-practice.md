---
id: 8d-2026-009-dead-pixels-practice
doc_type: 8d
variant: practice_errors
cefr: B1
pair: 8d-2026-009-dead-pixels-model
scenario: dead_pixels_panel
related: ncr-2026-014-dead-pixels-practice
---

# 8D Report

| Field | Detail |
|---|---|
| 8D No. | 8D-2026-009 |
| Related NCRs | NCR-2026-014 (April), plus two earlier NCRs in February and March |
| Date opened | 16 April 2026 |
| Date closed | 30 June 2026 |
| Supplier | BrightVue Optoelectronics Co., Ltd. |
| Part | 55" LCD open cell panel PNL-55-Q200 |
| Customer contact | Eng. M. Samy, IQC, NileView Electronics |
| Supplier contact | Ms. Park Ji-yeon, Quality Director |

## D1 - Team

- Ms. Park Ji-yeon - Quality Director (team leader)
- Mr. Kim Dae-ho - Cell Process Engineer
- Ms. Hana Sato - Final Test Engineer
- Mr. Omar Nabil - Supplier Quality Engineer, NileView Electronics (customer representative)

## D2 - Problem description

Dead pixels (permanent bright dots) founded at customer incoming inspection on three lots in three consecutive months: 3 from 200 sampled in February, 2 from 200 in March, and 6 from 200 in April (lot LCD-26C-118). The defect appear in both central and outer zones. The recurrence indicate that the earlier corrective actions (packaging improvement in March) did not solve the true root cause.

## D3 - Interim containment actions

| Action | Owner | Date | Result |
|---|---|---|---|
| 100% pixel test added at supplier final test for all PNL-55-Q200 panels | BrightVue | 18 Apr | Running; ~0.4% of panels screened out |
| Customer IQC: sampling increased to 315 pcs (tightened) | Customer IQC | 19 Apr | In place until D6 verified |
| Warehouse and in-transit stock (5,150 pcs) re-tested | BrightVue | 22 Apr | 21 panels rejected |
| Suspect lot LCD-26C-118 quarantined at customer | Customer IQC | 14 Apr | On hold |

## D4 - Root cause analysis

Fishbone categories reviewed: Man, Machine, Method, Material, Measurement, Environment.

**5-Why chain:**
1. **Why** the panels have dead pixels? - The sub-pixel driving transistors is damaged.
2. **Why** the transistors damaged? - Because electrostatic discharge (ESD) during handling.
3. **Why** ESD happen during handling? - Panels transferred between carts in the packing line without wrist straps or ionized air.
4. **Why** the packing line missing ESD controls? - The line moved to temporary hall in January and the ESD controls from the original line was not transferred.
5. **Why** the controls was not transferred? - The line-move checklist not include ESD-control verification step.

**Root cause:** ESD damage in the temporary packing hall, because the line-move checklist not verifying ESD controls.

Evidence: ESD audit (20 April) found no working ionizers in the temporary hall and 3 from 12 wrist-strap testers out of order; defect density maps matching the manual-transfer positions.

## D5 - Permanent corrective actions chosen

1. Install ionizing air bars and grounded work surfaces at all packing-line transfer points.
2. Add daily wrist-strap and ionizer verification to the line-opening checklist.
3. Add ESD-control verification step to the line-move / layout-change checklist.

## D6 - Implementation and validation

| Action | Date implemented | Validation |
|---|---|---|
| Ionizers and grounded surfaces installed, temporary hall | 8 May | ESD audit passed (surface voltage < 100 V) |
| Daily ESD verification on line-opening checklist | 9 May | Records reviewed weekly; 100% completion since start |
| Line-move checklist updated | 12 May | Verified on a trial layout change |
| Verification lots LCD-26E-201 to E-206 shipped | 15 May - 26 Jun | Zero dead pixels found at customer IQC in 6 consecutive lots (tightened sampling) |

## D7 - Prevent recurrence

- ESD-control verification added to the global layout-change procedure QP-07 (all BrightVue sites).
- Quarterly ESD audits added to the internal audit program.
- Packing-line operators retrained on ESD handling (training records TR-2026-51).
- PFMEA updated: ESD at packing now has detection controls rated and monitored.

## D8 - Recognize the team

The customer thanks the BrightVue team for treating the recurrence seriously and for the transparent audit. The 8D is closed based on six clean verification lots. The tightened sampling at customer IQC will return to normal after one further clean month.

**Prepared by:** Ms. Park Ji-yeon, Quality Director, BrightVue
**Approved by:** Mr. Omar Nabil, SQE, NileView Electronics

---

## Error key (for self-check)

1. "founded at customer incoming inspection" → **were found at customer incoming inspection** (*found* is the past of *find*; *founded* means established).
2. "3 from 200 sampled" → **3 of 200 sampled** ("of" for a share of a group). Same in the March and April phrases.
3. "The defect appear" → **The defect appears** (third person -s).
4. "The recurrence indicate" → **The recurrence indicates** (third person -s).
5. "did not solve the true root cause" → **did not address the true root cause** (*address/tackle a root cause* is the natural collocation; *solve a problem*).
6. "**Why** the panels have dead pixels?" → **Why do the panels have dead pixels?** (questions need the auxiliary *do*). The same pattern applies to every question in the 5-Why chain.
7. "the transistors is damaged" → **the transistors are damaged** (plural agreement).
8. "Panels transferred between carts" → **Panels are transferred between carts** (passive).
9. "in the packing line" → **at the packing line**.
10. "The line moved to temporary hall" → **The line was moved to a temporary hall** (passive + article).
11. "the ESD controls ... was not transferred" → **were not transferred** (plural agreement).
12. "The line-move checklist not include" → **did not include** (negation needs *did not*).
13. "because the line-move checklist not verifying" → **caused by a line-move checklist that did not verify** (a full clause needs a finite verb; the model phrasing is tighter).
14. "3 from 12 wrist-strap testers" → **3 of 12 wrist-strap testers**.
15. "defect density maps matching" → **defect density maps match** (finite verb needed in a sentence).
