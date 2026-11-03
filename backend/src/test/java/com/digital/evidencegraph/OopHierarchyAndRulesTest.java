package com.digital.evidencegraph;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import com.digital.evidencegraph.oop.model.DocumentSubclasses.*;
import com.digital.evidencegraph.oop.model.EvidenceBase.*;
import com.digital.evidencegraph.oop.rules.*;
import com.digital.evidencegraph.oop.util.OopUtilities.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class OopHierarchyAndRulesTest {

    @Test
    public void testDocumentInheritance() {
        PdfDocumentModel pdf = PdfDocumentModel.builder()
                .id("doc_1")
                .title("Financial_Report.pdf")
                .format("PDF")
                .sizeBytes(102400)
                .pageCount(14)
                .producer("Adobe")
                .isEncrypted(false)
                .build();

        assertTrue(pdf.validateFormat());
        assertTrue(pdf.getFormatSpecificSummary().contains("14 pages"));

        TxtDocumentModel txt = TxtDocumentModel.builder()
                .id("doc_2")
                .title("notes.txt")
                .format("TXT")
                .lineCount(120)
                .encoding("UTF-8")
                .build();

        assertTrue(txt.validateFormat());
        assertTrue(txt.getFormatSpecificSummary().contains("120 lines"));
    }

    @Test
    public void testEvidencePolymorphism() {
        SupportingEvidenceModel sup = SupportingEvidenceModel.builder()
                .score(0.8)
                .build();
        double baseConf = 0.5;
        double boosted = sup.calculateImpact(baseConf);
        assertTrue(boosted > baseConf, "Supporting evidence must increase confidence");

        ContradictingEvidenceModel contra = ContradictingEvidenceModel.builder()
                .score(0.8)
                .build();
        double penalized = contra.calculateImpact(baseConf);
        assertTrue(penalized < baseConf, "Contradicting evidence must decrease confidence");
    }

    @Test
    public void testPolymorphicConflictDetection() {
        Claim claim1 = Claim.builder()
                .id("c1")
                .projectId("p1")
                .subjectId("ent_acme")
                .predicate("CEO_OF")
                .objectId("ent_john")
                .text("John Smith is CEO of Acme Corp")
                .polarity("POSITIVE")
                .build();

        Claim claim2 = Claim.builder()
                .id("c2")
                .projectId("p1")
                .subjectId("ent_acme")
                .predicate("CEO_OF")
                .objectId("ent_alice")
                .text("Alice Vance is CEO of Acme Corp")
                .polarity("POSITIVE")
                .build();

        Claim claim3 = Claim.builder()
                .id("c3")
                .projectId("p1")
                .subjectId("ent_acme")
                .predicate("ACQUIRED")
                .objectId("ent_nexus")
                .polarity("POSITIVE")
                .build();

        Claim claim4 = Claim.builder()
                .id("c4")
                .projectId("p1")
                .subjectId("ent_acme")
                .predicate("ACQUIRED")
                .objectId("ent_nexus")
                .polarity("NEGATIVE")
                .build();

        List<ConflictRule> rules = List.of(
                new FunctionalPredicateConflictRule(),
                new TemporalContradictionRule(),
                new PolarityConflictRule()
        );

        ConflictDetector detector = new ConflictDetector(rules);
        List<Conflict> conflicts = detector.detectConflicts(List.of(claim1, claim2, claim3, claim4), Collections.emptyMap());

        assertEquals(2, conflicts.size(), "Should detect 1 Functional Predicate conflict and 1 Polarity conflict");
    }

    @Test
    public void testGenericResultAndSerialization() throws IOException, ClassNotFoundException {
        Result<String> okResult = Result.ok("Pipeline OK");
        assertTrue(okResult.isSuccess());
        assertEquals("PIPELINE OK", okResult.map(String::toUpperCase).getData());

        byte[] serialized = ObjectSerializer.serialize(okResult);
        Result<String> deserialized = ObjectSerializer.deserialize(serialized);
        assertEquals("Pipeline OK", deserialized.getData());
    }
}
