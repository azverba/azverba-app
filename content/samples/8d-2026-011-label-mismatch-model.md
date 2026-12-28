---
id: 8d-2026-011-label-mismatch-model
doc_type: 8d
variant: model
cefr: B2
pair: null
scenario: label_mismatch_carton
related: ncr-2026-027-label-mismatch-model
---

# 8D Report

| Field | Detail |
|---|---|
| 8D No. | 8D-2026-011 |
| Related NCR | NCR-2026-027 |
| Date opened | 20 May 2026 |
| Date closed | 15 June 2026 |
| Supplier | PackWell Cartons S.A.E. |
| Part | Printed carton CT-55-200-P5, lot CT-26L-310 |
| Customer contact | Eng. M. Samy, IQC, NileView Electronics |
| Supplier contact | Eng. Rania Lotfy, Quality Manager |

## D1 - Team

- Eng. Rania Lotfy - Quality Manager (team leader)
- Mr. Tamer Hosny - Printing Supervisor
- Ms. Dina Samir - Packing Line Leader
- Eng. M. Samy - IQC Engineer, NileView Electronics (customer representative)

## D2 - Problem description

Eighteen of 60 sampled cartons from lot CT-26L-310 carried labels for model 55QLED-100 while the cartons contained model 55QLED-200. Lot and date codes were correct; only the model identification was wrong. First occurrence of a labelling defect from this supplier.

## D3 - Interim containment actions

| Action | Owner | Date | Result |
|---|---|---|---|
| Lot CT-26L-310 held at customer; affected cartons re-labelled under IQC supervision | Customer IQC | 19 May | 210 cartons re-labelled and verified (18 wrong + 192 rechecked) |
| 100% label check of supplier finished stock (3,400 cartons) | PackWell | 20 May | 46 further cartons found with wrong labels, segregated |
| Shipment stop for all model 55QLED-200 cartons | PackWell | 20 May | Lifted 26 May after D6 verification |

## D4 - Root cause analysis (5-Why)

1. **Why** did the cartons carry the wrong labels? - The operator applied label rolls for model 55QLED-100.
2. **Why** did the operator take the wrong rolls? - Both models' label rolls are stored in the same open rack and look similar.
3. **Why** was the wrong choice not detected? - Label application is manual, with no barcode verification against the production order.
4. **Why** is there no verification? - The label-printing station was designed for one model; verification was judged unnecessary when the second model was introduced.
5. **Why** was the risk not assessed when the second model was introduced? - The change was treated as a commercial change, so it did not pass through the change-management procedure.

**Root cause:** manual label application without verification, combined with similar-looking rolls stored together; the introduction of a second model did not trigger a change-management review.

## D5 - Permanent corrective actions chosen

1. Install a barcode scanner at the label station that blocks application if the label does not match the production order (poka-yoke).
2. Store label rolls for different models in separate, clearly marked racks.
3. Add label verification to the packing-line opening checklist.

## D6 - Implementation and validation

| Action | Date implemented | Validation |
|---|---|---|
| Barcode verification scanner installed and tested | 2 Jun | 20 intentional wrong-label trials all blocked |
| Separate labelled racks in place | 28 May | Verified on site |
| Opening checklist updated and operators trained | 3 Jun | Training records TR-2026-18 |
| Verification lots CT-26M-402 and CT-26M-415 shipped | 5 and 12 Jun | Zero label mismatches at customer IQC (60 pcs sampled each) |

## D7 - Prevent recurrence

- The change-management procedure now requires a quality review for any new model or variant, including packaging and labelling.
- The same barcode-verification approach is being evaluated for the two other packing lines (decision due in July).
- Control plan and PFMEA updated (revision B, 3 June 2026).

## D8 - Recognize the team

The customer appreciates the fast containment and the simple, effective poka-yoke. The 8D is closed based on two clean verification lots; label checks at customer IQC continue at the tightened level for one further month.

**Prepared by:** Eng. Rania Lotfy, Quality Manager, PackWell
**Approved by:** Eng. M. Samy, IQC Engineer, NileView Electronics
