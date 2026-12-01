import unittest
from span_verifier import verify_and_locate_span

class TestSpanVerifier(unittest.TestCase):
    def test_exact_match(self):
        chunk = "Acme Corporation announced the launch."
        span = verify_and_locate_span(chunk, "Acme Corporation")
        self.assertIsNotNone(span)
        self.assertEqual(span['start'], 0)
        self.assertEqual(span['end'], len("Acme Corporation"))

    def test_case_mismatch(self):
        chunk = "Acme Corporation announced the launch."
        span = verify_and_locate_span(chunk, "acme corporation")
        self.assertIsNone(span)

    def test_missing_text(self):
        chunk = "Acme Corporation announced the launch."
        span = verify_and_locate_span(chunk, "Nonexistent")
        self.assertIsNone(span)

    def test_empty_input(self):
        chunk = "Acme Corporation announced the launch."
        self.assertIsNone(verify_and_locate_span(chunk, ""))
        self.assertIsNone(verify_and_locate_span(chunk, "   "))
        self.assertIsNone(verify_and_locate_span("", "Acme"))

    def test_repeated_occurrence(self):
        chunk = "Foo bar Foo bar"
        span = verify_and_locate_span(chunk, "Foo")
        # Two occurrences, should be ambiguous -> None
        self.assertIsNone(span)

if __name__ == '__main__':
    unittest.main()
