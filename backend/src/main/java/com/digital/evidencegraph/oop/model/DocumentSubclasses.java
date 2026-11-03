package com.digital.evidencegraph.oop.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

public class DocumentSubclasses {

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class PdfDocumentModel extends DocumentBase {
        private int pageCount;
        private boolean isEncrypted;
        private String producer;

        @Override
        public String getFormatSpecificSummary() {
            return String.format("PDF Document: %d pages, Producer: %s, Encrypted: %b", pageCount, producer, isEncrypted);
        }

        @Override
        public boolean validateFormat() {
            return pageCount >= 0 && getTitle().toLowerCase().endsWith(".pdf");
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class DocxDocumentModel extends DocumentBase {
        private int paragraphCount;
        private int tableCount;

        @Override
        public String getFormatSpecificSummary() {
            return String.format("DOCX Document: %d paragraphs, %d tables", paragraphCount, tableCount);
        }

        @Override
        public boolean validateFormat() {
            return paragraphCount >= 0 && (getTitle().toLowerCase().endsWith(".docx") || getTitle().toLowerCase().endsWith(".doc"));
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class TxtDocumentModel extends DocumentBase {
        private String encoding;
        private int lineCount;

        @Override
        public String getFormatSpecificSummary() {
            return String.format("Text Document: %d lines, Encoding: %s", lineCount, encoding);
        }

        @Override
        public boolean validateFormat() {
            return getTitle().toLowerCase().endsWith(".txt") || getTitle().toLowerCase().endsWith(".md");
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class ImageDocumentModel extends DocumentBase {
        private String dimensions;
        private String ocrEngine;
        private double ocrConfidence;

        @Override
        public String getFormatSpecificSummary() {
            return String.format("Image Scan: %s, OCR Engine: %s (Confidence: %.2f%%)", dimensions, ocrEngine, ocrConfidence * 100);
        }

        @Override
        public boolean validateFormat() {
            String lower = getTitle().toLowerCase();
            return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".tiff");
        }
    }
}
