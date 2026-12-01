package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "chunks")
@CompoundIndex(name = "doc_seq_idx", def = "{'documentId': 1, 'seq': 1}", unique = true)
public class Chunk {

    @Id
    private String id;

    private String projectId;

    private String documentId;

    private int seq;

    @Builder.Default
    private String kind = "PARAGRAPH"; // HEADING | PARAGRAPH | TABLE | OCR_BLOCK

    private String text;

    private int charCount;

    @Builder.Default
    private ChunkLocation location = new ChunkLocation();

    private Double ocrConfidence;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChunkLocation {
        @Builder.Default
        private int page = 1;
        @Builder.Default
        private int paragraph = 1;
        private String subPart;
        private List<Integer> bbox; // [x1, y1, x2, y2]
    }
}
