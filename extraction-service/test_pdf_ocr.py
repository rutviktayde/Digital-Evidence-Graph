import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

sys.path.insert(0, str(Path(__file__).parent))
import parser


class _FakePage:
    images = [object()]

    def extract_text(self):
        return "Case 2:19-cr-00159-RSL Document 33 Filed 08/28/19 Page 1 of 7"


class _FakeFullPageImage:
    image = SimpleNamespace(size=(3000, 4000))


class _FakeFullPageScan:
    images = [_FakeFullPageImage()]
    mediabox = SimpleNamespace(width=600, height=800)

    def extract_text(self):
        return "A searchable header layer with some extra words. " * 3


class _FakeTextPage:
    images = []

    def extract_text(self):
        return "A short but searchable text-only page."


class _FakeReader:
    def __init__(self, _stream):
        self.pages = [_FakePage()]
        self.is_encrypted = False
        self.metadata = SimpleNamespace(producer="test")


class TestPdfOcr(unittest.TestCase):
    @patch.object(parser, "pytesseract", None)
    @patch.object(parser, "tessdata")
    @patch.object(parser, "tesserocr")
    @patch.object(parser.Image, "open")
    def test_bundled_tesserocr_is_used_without_a_system_executable(
        self, open_image, tesserocr_module, tessdata_module
    ):
        fake_image = object()
        open_image.return_value = fake_image
        tessdata_module.data_path.return_value = "test-tessdata"
        api = MagicMock()
        api.__enter__.return_value = api
        api.GetUTF8Text.return_value = "Recognized scanned page text"
        tesserocr_module.PyTessBaseAPI.return_value = api
        tesserocr_module.PSM.AUTO = 3
        page = SimpleNamespace(images=[SimpleNamespace(data=b"image-bytes")])

        text = parser._ocr_pdf_page(page)

        self.assertEqual(text, "Recognized scanned page text")
        tesserocr_module.PyTessBaseAPI.assert_called_once_with(
            path="test-tessdata", lang="eng", psm=3
        )
        api.SetImage.assert_called_once_with(fake_image)

    @patch.object(parser, "PYPDF_AVAILABLE", True)
    @patch.object(parser, "PdfReader", _FakeReader)
    @patch.object(parser, "ocr_engine_available", return_value=True)
    @patch.object(parser, "_ocr_pdf_page")
    def test_sparse_searchable_header_is_replaced_by_page_ocr(
        self, ocr_page, _ocr_available
    ):
        recovered = (
            "The grand jury charges the defendant with unauthorized access to a protected computer. "
            "The indictment states that the conduct occurred in the Western District of Washington."
        )
        ocr_page.return_value = recovered

        result = parser.extract_content(b"%PDF-test", "indictment.pdf", "application/pdf")

        self.assertIn("The grand jury charges", result["raw_text"])
        self.assertNotIn("Page 1 of 7", result["raw_text"])
        self.assertEqual(result["meta"]["ocr_pages"], 1)
        ocr_page.assert_called_once()

    @patch.object(parser, "PYPDF_AVAILABLE", True)
    @patch.object(parser, "PdfReader", _FakeReader)
    @patch.object(parser, "ocr_engine_available", return_value=False)
    @patch.object(parser, "_ocr_pdf_page", return_value="")
    def test_scan_without_ocr_fails_clearly_instead_of_extracting_header_only(
        self, _ocr_page, _ocr_available
    ):
        with self.assertRaisesRegex(RuntimeError, "OCR is unavailable"):
            parser.extract_content(b"%PDF-test", "indictment.pdf", "application/pdf")

    @patch.object(parser, "PYPDF_AVAILABLE", True)
    @patch.object(parser, "PdfReader", side_effect=lambda _stream: SimpleNamespace(
        pages=[_FakeFullPageScan()],
        is_encrypted=False,
        metadata=SimpleNamespace(producer="test"),
    ))
    @patch.object(parser, "ocr_engine_available", return_value=True)
    @patch.object(parser, "_ocr_pdf_page", return_value="Recovered page body. " * 20)
    def test_full_page_scan_is_ocrd_despite_a_partial_text_layer(
        self, ocr_page, _ocr_available, _reader
    ):
        result = parser.extract_content(b"%PDF-test", "partial-scan.pdf", "application/pdf")

        self.assertIn("Recovered page body", result["raw_text"])
        self.assertEqual(result["meta"]["ocr_pages"], 1)
        ocr_page.assert_called_once()

    @patch.object(parser, "PYPDF_AVAILABLE", True)
    @patch.object(parser, "PdfReader", side_effect=lambda _stream: SimpleNamespace(
        pages=[_FakeTextPage()],
        is_encrypted=False,
        metadata=SimpleNamespace(producer="test"),
    ))
    def test_short_text_only_page_does_not_require_ocr(self, _reader):
        result = parser.extract_content(b"%PDF-test", "short.pdf", "application/pdf")
        self.assertEqual(result["pages"][0]["text"], "A short but searchable text-only page.")
        self.assertEqual(result["meta"]["ocr_pages"], 0)


if __name__ == "__main__":
    unittest.main()
