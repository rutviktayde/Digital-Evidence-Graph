package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class PolarityConflictRule implements ConflictRule {

    @Override
    public String getRuleId() {
        return "PolarityConflictRule";
    }

    @Override
    public String getDescription() {
        return "Detects direct assertion contradictions where one claim affirms (POSITIVE) and another refutes (NEGATIVE) the same predicate and target.";
    }

    @Override
    public Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context) {
        if (claimA.getId() != null && claimA.getId().equals(claimB.getId())) {
            return Optional.empty();
        }

        if (claimA.getSubjectId() == null || !claimA.getSubjectId().equals(claimB.getSubjectId())) {
            return Optional.empty();
        }

        String predA = claimA.getPredicate() != null ? claimA.getPredicate().trim().toUpperCase() : "";
        String predB = claimB.getPredicate() != null ? claimB.getPredicate().trim().toUpperCase() : "";

        if (!predA.equals(predB) || predA.isBlank()) {
            return Optional.empty();
        }

        // Check object compatibility so "Acme acquired Nexus (POS)" vs "Acme acquired Zenith (NEG)" isn't a false positive
        if (!objectsCompatible(claimA, claimB)) {
            return Optional.empty();
        }

        String polA = claimA.getPolarity() != null ? claimA.getPolarity().toUpperCase() : "POSITIVE";
        String polB = claimB.getPolarity() != null ? claimB.getPolarity().toUpperCase() : "POSITIVE";

        if ((polA.equals("POSITIVE") && polB.equals("NEGATIVE")) || (polA.equals("NEGATIVE") && polB.equals("POSITIVE"))) {
            List<String> docIds = new ArrayList<>();
            if (claimA.getDocumentId() != null) docIds.add(claimA.getDocumentId());
            if (claimB.getDocumentId() != null && !docIds.contains(claimB.getDocumentId())) docIds.add(claimB.getDocumentId());

            return Optional.of(Conflict.builder()
                    .projectId(claimA.getProjectId())
                    .claimAId(claimA.getId())
                    .claimBId(claimB.getId())
                    .documentIds(docIds)
                    .ruleId(getRuleId())
                    .severity("HIGH")
                    .explanation(String.format("Direct polarity conflict on '%s': '%s' vs '%s'",
                            predA, safeSnippet(claimA.getText()), safeSnippet(claimB.getText())))
                    .status("OPEN")
                    .build());
        }

        return Optional.empty();
    }

    private boolean objectsCompatible(Claim a, Claim b) {
        if (a.getObjectId() != null && b.getObjectId() != null) {
            return a.getObjectId().equals(b.getObjectId());
        }
        if (a.getObjectId() != null || b.getObjectId() != null) {
            return false;
        }
        String valA = a.getObjectValue() != null && a.getObjectValue().get("raw") != null
                ? String.valueOf(a.getObjectValue().get("raw")).trim() : null;
        String valB = b.getObjectValue() != null && b.getObjectValue().get("raw") != null
                ? String.valueOf(b.getObjectValue().get("raw")).trim() : null;
        if (valA != null && valB != null) {
            return valA.equalsIgnoreCase(valB);
        }
        return true;
    }

    private String safeSnippet(String text) {
        if (text == null) return "";
        return text.length() > 120 ? text.substring(0, 117) + "..." : text;
    }
}
