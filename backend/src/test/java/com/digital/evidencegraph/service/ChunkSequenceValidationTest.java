package com.digital.evidencegraph.service;

import com.digital.evidencegraph.model.Chunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChunkSequenceValidationTest {

    private PipelineOrchestrationService service;

    @BeforeEach
    void setUp() {
        service = new PipelineOrchestrationService(
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null
        );
    }

    @Test
    void convertRawChunk_validPositiveInteger_succeeds() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 1);
        raw.put("text", "Sample paragraph text.");
        raw.put("kind", "PARAGRAPH");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNotNull(chunk);
        assertEquals(1, chunk.getSeq());
        assertEquals("proj-1", chunk.getProjectId());
        assertEquals("doc-1", chunk.getDocumentId());
        assertEquals("Sample paragraph text.", chunk.getText());
        assertEquals(1, chunk.getLocation().getPage());
        assertEquals(1, chunk.getLocation().getParagraph());
    }

    @Test
    void convertRawChunk_validDoubleAsExactInteger_succeeds() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 5.0); // e.g. from JSON deserializer that uses Double
        raw.put("text", "Chunk 5");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNotNull(chunk);
        assertEquals(5, chunk.getSeq());
    }

    @Test
    void convertRawChunk_missingSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("text", "Missing seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_nullSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", null);
        raw.put("text", "Null seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_nonNumericSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", "one");
        raw.put("text", "String seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_zeroSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 0);
        raw.put("text", "Zero seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_negativeSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", -2);
        raw.put("text", "Negative seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_fractionalSequence_returnsNull() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 2.5);
        raw.put("text", "Fractional seq");

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNull(chunk);
    }

    @Test
    void convertRawChunk_preservesLocationAndBbox() {
        Map<String, Object> loc = new HashMap<>();
        loc.put("page", 3);
        loc.put("paragraph", 7);
        loc.put("subPart", "Clause A");
        loc.put("bbox", List.of(10, 20, 100, 200));

        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 4);
        raw.put("text", "Clause A text");
        raw.put("location", loc);

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNotNull(chunk);
        assertEquals(4, chunk.getSeq());
        assertEquals(3, chunk.getLocation().getPage());
        assertEquals(7, chunk.getLocation().getParagraph());
        assertEquals("Clause A", chunk.getLocation().getSubPart());
        assertEquals(List.of(10, 20, 100, 200), chunk.getLocation().getBbox());
    }

    @Test
    void convertRawChunk_invalidBbox_isSafelyNull() {
        Map<String, Object> loc = new HashMap<>();
        loc.put("bbox", List.of(10, 20)); // only 2 elements, invalid

        Map<String, Object> raw = new HashMap<>();
        raw.put("seq", 1);
        raw.put("location", loc);

        Chunk chunk = service.convertRawChunk(raw, "proj-1", "doc-1");
        assertNotNull(chunk);
        assertNull(chunk.getLocation().getBbox());
    }
}
