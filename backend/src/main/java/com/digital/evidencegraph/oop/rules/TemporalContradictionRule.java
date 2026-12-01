package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class TemporalContradictionRule implements ConflictRule {

    @Override
    public String getRuleId() {
        return "TemporalContradictionRule";
    }

    @Override
    public String getDescription() {
        return "Detects conflicting chronological dates or incompatible event timestamps on related claims.";
    }

    @Override
    public Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context) {
        if (claimA.getId() != null && claimA.getId().equals(claimB.getId())) {
            return Optional.empty();
        }

        if (claimA.getSubjectId() == null || !claimA.getSubjectId().equals(claimB.getSubjectId())) {
            return Optional.empty();
        }

        if (claimA.getTime() != null && claimB.getTime() != null) {
            String timeA = claimA.getTime().getStart();
            String timeB = claimB.getTime().getStart();

            if (timeA != null && timeB != null && !timeA.isBlank() && !timeB.isBlank()) {
                String normA = timeA.trim();
                String normB = timeB.trim();
                if (normA.equalsIgnoreCase(normB)) {
                    return Optional.empty();
                }
                // A more specific date (e.g. "2024-03-15") refines a coarser one ("2024-03" or "2024")
                if (normA.startsWith(normB) || normB.startsWith(normA)) {
                    return Optional.empty();
                }

                // If both have objectId, only compare if they refer to the same target object
                if (claimA.getObjectId() != null && claimB.getObjectId() != null
                        && !claimA.getObjectId().equals(claimB.getObjectId())) {
                    return Optional.empty();
                }

                String predA = claimA.getPredicate() != null ? claimA.getPredicate().trim() : "";
                String predB = claimB.getPredicate() != null ? claimB.getPredicate().trim() : "";

                if (!predA.isBlank() && predA.equalsIgnoreCase(predB)) {
                    List<String> docIds = new ArrayList<>();
                    if (claimA.getDocumentId() != null) docIds.add(claimA.getDocumentId());
                    if (claimB.getDocumentId() != null && !docIds.contains(claimB.getDocumentId())) docIds.add(claimB.getDocumentId());

                    return Optional.of(Conflict.builder()
                            .projectId(claimA.getProjectId())
                            .claimAId(claimA.getId())
                            .claimBId(claimB.getId())
                            .documentIds(docIds)
                            .ruleId(getRuleId())
                            .severity("MEDIUM")
                            .explanation(String.format("Temporal discrepancy for action '%s': dated '%s' vs '%s'.",
                                    predA, normA, normB))
                            .benignNote("Could indicate announcement date versus actual operational date.")
                            .status("OPEN")
                            .build());
                }
            }
        }

        return Optional.empty();
    }
}
