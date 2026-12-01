import json
import unittest
from unittest.mock import patch, Mock
from ollama_client import extract_from_chunk_ollama

class TestOllamaClient(unittest.TestCase):
    def setUp(self):
        self.chunk = "Acme Corporation announced the launch of Project Titan on January 15, 2024."
        self.valid_response = {
            "entities": [
                {"name": "Acme Corporation", "type": "ORGANIZATION", "aliases": []},
                {"name": "Project Titan", "type": "PRODUCT", "aliases": []}
            ],
            "claims": [
                {
                    "subject": "Acme Corporation",
                    "predicate": "ANNOUNCED",
                    "object": "Project Titan",
                    "polarity": "POSITIVE",
                    "exact_span": "Acme Corporation announced the launch of Project Titan",
                    "confidence": 0.9
                }
            ]
        }

    @patch('requests.post')
    def test_ollama_successful_extraction(self, mock_post):
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": json.dumps(self.valid_response)}
        mock_post.return_value = mock_resp
        result = extract_from_chunk_ollama(self.chunk)
        trace = result['trace']
        self.assertEqual(trace['extractionMethod'], 'OLLAMA')
        self.assertTrue(trace['parsed'])
        # Verify spans are exact matches
        ent_span = result['entities'][0].get('span')
        self.assertIsNotNone(ent_span)
        self.assertEqual(ent_span['start'], 0)
        self.assertEqual(ent_span['end'], len('Acme Corporation'))
        claim_span = result['claims'][0].get('span')
        self.assertIsNotNone(claim_span)
        self.assertEqual(claim_span['start'], 0)
        self.assertEqual(claim_span['end'], len('Acme Corporation announced the launch of Project Titan'))

    @patch('requests.post')
    def test_ollama_fallback_to_heuristic(self, mock_post):
        mock_post.side_effect = Exception('Connection failed')
        result = extract_from_chunk_ollama(self.chunk)
        trace = result['trace']
        self.assertEqual(trace['extractionMethod'], 'HEURISTIC')
        self.assertFalse(trace['parsed'])
        # Ensure rawOutput is empty string
        self.assertEqual(trace['rawOutput'], "")
        # Verify no fabricated spans
        for ent in result['entities']:
            span = ent.get('span')
            if span is not None:
                self.assertIn('start', span)
                self.assertIn('end', span)
        for cl in result['claims']:
            span = cl.get('span')
            if span is not None:
                self.assertIn('start', span)
                self.assertIn('end', span)

    @patch('requests.post')
    def test_ollama_empty_response_keeps_raw_output_empty(self, mock_post):
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": ""}
        mock_post.return_value = mock_resp
        result = extract_from_chunk_ollama(self.chunk)
        trace = result['trace']
        self.assertEqual(trace['extractionMethod'], 'HEURISTIC')
        self.assertEqual(trace['rawOutput'], "")
        self.assertFalse(trace['parsed'])
        for ent in result['entities']:
            self.assertIsNone(ent.get('span'))
        for cl in result['claims']:
            self.assertIsNone(cl.get('span'))

    @patch('requests.post')
    def test_claim_without_exact_span_results_in_none(self, mock_post):
        response = {
            "entities": [{"name": "Acme Corporation", "type": "ORGANIZATION", "aliases": []}],
            "claims": [{"subject": "Acme Corporation", "predicate": "ANNOUNCED", "object": "Project Titan", "polarity": "POSITIVE", "confidence": 0.9}]
        }
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": json.dumps(response)}
        mock_post.return_value = mock_resp
        result = extract_from_chunk_ollama(self.chunk)
        claim = result['claims'][0]
        self.assertIsNone(claim.get('span'))

    @patch('requests.post')
    def test_ambiguous_or_invalid_exact_span_results_in_none(self, mock_post):
        response = {
            "entities": [{"name": "Acme Corporation", "type": "ORGANIZATION", "aliases": []}],
            "claims": [{"subject": "Acme Corporation", "predicate": "ANNOUNCED", "object": "Project Titan", "polarity": "POSITIVE", "exact_span": "acme corporation announced the launch", "confidence": 0.9}]
        }
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": json.dumps(response)}
        mock_post.return_value = mock_resp
        result = extract_from_chunk_ollama(self.chunk)
        claim = result['claims'][0]
        self.assertIsNone(claim.get('span'))

    @patch('requests.post')
    def test_entity_name_with_spaces_not_trimmed(self, mock_post):
        response = {
            "entities": [{"name": " Acme Corporation ", "type": "ORGANIZATION", "aliases": []}],
            "claims": []
        }
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": json.dumps(response)}
        mock_post.return_value = mock_resp
        result = extract_from_chunk_ollama(self.chunk)
        ent = result['entities'][0]
        self.assertIsNone(ent.get('span'))

if __name__ == '__main__':
    unittest.main()
