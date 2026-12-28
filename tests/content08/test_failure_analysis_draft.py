"""Structural/content consistency checks, not language or learning validation."""
import json
import unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / 'backend/app/content/failure_analysis08.json'

class FailureAnalysisDraft(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.unit = json.loads(PACK.read_text())

    def test_draft_cannot_claim_delivery(self):
        self.assertEqual(self.unit['status'], 'LOCAL_CANDIDATE_NOT_RELEASED')
        self.assertIn('Physical-phone playback and installed-voice acceptance', self.unit['implementation_acceptance']['not_implemented'])

    def test_three_separate_records_and_audio_sources(self):
        cases = [self.unit[k] for k in ('worked_case', 'transfer_case', 'delayed_case')]
        self.assertEqual(len({x['id'] for x in cases}), 3)
        for c in cases:
            audio = ' '.join(t['text'] for t in c['audio'])
            self.assertNotEqual(audio, c['reading'])
            self.assertGreaterEqual(len(c['audio']), 3)
            self.assertNotIn(c['reading'], audio)
        self.assertEqual(len({c['reading'] for c in cases}), 3)

    def test_worked_record_arithmetic(self):
        f = self.unit['worked_case']['facts']
        self.assertEqual(f['preliminary_failure_entries'] - f['duplicate_entries'], f['distinct_affected_units'])
        self.assertEqual(f['cold_retested_units'] + f['affected_units_not_retested'], f['distinct_affected_units'])
        self.assertEqual(f['repeat_failures'], f['cold_retested_units'])
        self.assertLess(f['distinct_affected_units'], f['sample_units'])

    def test_transfer_count_and_retest_arithmetic(self):
        f = self.unit['transfer_case']['facts']
        self.assertEqual(3 + 1 + 1, f['failure_events'])
        self.assertEqual(f['distinct_affected_units'], 3)
        self.assertEqual(f['vibration_retested_units'] + f['affected_units_not_retested'], f['distinct_affected_units'])

    def test_delayed_count_and_mixed_result_arithmetic(self):
        f = self.unit['delayed_case']['facts']
        self.assertEqual(3 + 1 + 1 + 1, f['failure_events'])
        self.assertEqual(f['distinct_affected_units'], 4)
        self.assertEqual(f['repeat_failures'] + f['repeat_starts'], f['retested_units'])
        self.assertEqual(f['retested_units'] + f['affected_units_not_retested'], f['distinct_affected_units'])

    def test_no_invented_cause_or_release_in_structured_facts(self):
        for key in ('worked_case', 'transfer_case', 'delayed_case'):
            f = self.unit[key]['facts']
            self.assertFalse(f['cause_verified'])
            self.assertFalse(f['release_recorded'])

    def test_question_contract_and_bilingual_feedback(self):
        questions = [q for key in ('worked_case', 'transfer_case') for q in self.unit[key]['questions']]
        self.assertEqual(len(questions), 9)
        self.assertEqual(len({(q['id'], q['question']) for q in questions}), 9)
        for q in questions:
            ids = [x['id'] for x in q['options']]
            self.assertEqual(len(ids), len(set(ids)))
            self.assertIn(q['correct_option'], ids)
            self.assertTrue(q['feedback_ar'])
            self.assertTrue(q['question_ar'])
            self.assertTrue(q['feedback'])
        expected = {'count':'3', 'retest':'Two affected boards were checked again and both failed.', 'denominator':'Initially checked boards', 'cause':'The failure mechanism remains unverified.'}
        for q in self.unit['worked_case']['questions']:
            if q['id'] in expected:
                answer = next(o['text'] for o in q['options'] if o['id'] == q['correct_option'])
                self.assertEqual(answer, expected[q['id']])

    def test_model_length_and_scenario_specificity(self):
        c = self.unit['worked_case']; model = c['model']
        self.assertTrue(80 <= len(model.split()) <= 140)
        for term in ('24', 'four failure entries', 'Three distinct', 'Two of these three', 'third has not been retested', 'no release decision'):
            self.assertIn(term, model)
        self.assertNotIn('D28', model)
        self.assertNotIn('P39', model)

    def test_no_transfer_or_delayed_prose_model(self):
        self.assertIsNone(self.unit['transfer_case']['model'])
        self.assertIsNone(self.unit['delayed_case']['model'])
        self.assertEqual(self.unit['transfer_case']['review_facts_visibility'], 'after_first_response')
        self.assertIn('no validated automatic judgment', self.unit['assessment_limits']['original_writing'])
        self.assertIn('Missing historical metadata stays unknown', self.unit['assessment_limits']['exposure'])

    def test_cost_scope(self):
        cost = self.unit['implementation_acceptance']['cost']
        for flag in ('new_service', 'new_key', 'new_recurring_cost'):
            self.assertFalse(cost[flag])
        self.assertTrue(cost['existing_playback_required'])

    def test_current_catalogue_snapshot(self):
        d = json.loads((ROOT / 'backend/app/content/offline_course05.json').read_text())
        evidence = json.loads((ROOT / 'docs/learning-depth08/coverage-evidence.json').read_text())
        self.assertEqual(len(d['catalog']), evidence['catalog_count'])
        self.assertEqual(sum(evidence['course_entries'].values()), 224)
        self.assertEqual(len(evidence['domain_introductions']), 14)
        for intro in evidence['domain_introductions']:
            lesson = d['lessons'][intro['id']]
            self.assertEqual(len(lesson['body']['vocabulary']), intro['vocabulary_terms'])
            self.assertEqual(len(lesson['exercises']), intro['comprehension_items'])

    def test_matching_content_is_wired_to_both_clients(self):
        self.assertEqual(PACK.read_bytes(), (ROOT / 'web/lib/failure_analysis08.json').read_bytes())
        self.assertIn('FailureAnalysis', (ROOT / 'web/app/practice/failure-analysis/page.tsx').read_text())
        self.assertIn('"failure-analysis" -> key(m.repo.owner)', (ROOT / 'android/app/src/main/java/com/qenglish/app/MainActivity.kt').read_text())

if __name__ == '__main__':
    unittest.main(verbosity=2)
