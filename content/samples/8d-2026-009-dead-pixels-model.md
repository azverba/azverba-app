---
id: 8d-2026-009-dead-pixels-model
doc_type: 8d
variant: model
cefr: C1
pair: 8d-2026-009-dead-pixels-practice
scenario: dead_pixels_panel
related: ncr-2026-014-dead-pixels-model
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

Dead pixels (permanently bright dots) were found at customer incoming inspection on three lots in three consecutive months: 3 of 200 sampled in February, 2 of 200 in March, and 6 of 200 in April (lot LCD-26C-118). The defect appears in both central and outer viewing zones. The recurrence indicates that earlier corrective actions (packaging improvement in March) did not address the true root cause.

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
1. **Why** do the panels have dead pixels? - Sub-pixel driving transistors are damaged.
2. **Why** are the transistors damaged? - Electrostatic discharge (ESD) during handling.
3. **Why** does ESD occur during handling? - Panels are transferred between carts at the packing line without wrist straps or ionized air.
4. **Why** is the packing line missing ESD controls? - The line was moved to a temporary hall in January and the ESD controls from the original line were not transferred.
5. **Why** were the controls not transferred? - The line-move checklist did not include an ESD-control verification step.

**Root cause:** ESD damage at the temporary packing hall, caused by a line-move checklist that did not verify ESD controls.

Evidence: ESD audit (20 April) found no working ionizers in the temporary hall and 3 of 12 wrist-strap testers out of order; defect density maps match the manual-transfer positions.

## D5 - Permanent corrective actions chosen

1. Install ionizing air bars and grounded work surfaces at all packing-line transfer points.
2. Add daily wrist-strap and ionizer verification to the line-opening checklist.
3. Add an ESD-control verification step to the line-move / layout-change checklist.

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
