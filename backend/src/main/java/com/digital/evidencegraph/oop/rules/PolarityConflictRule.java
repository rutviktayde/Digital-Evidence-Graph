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
        return "Detects direct assertion contradictions where one claim affirms (POSITIVE) and another refutes (NEGATIVE) the same predicate.";
    }

    @Override
    public Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context) {
        if (claimA.getId() != null && claimA.getId().equals(claimB.getId())) {
            return Optional.empty();
        }

        if (claimA.getSubjectId() == null || !claimA.getSubjectId().equals(claimB.getSubjectId())) {
            return Optional.empty();
        }

        String predA = claimA.getPredicate() != null ? claimA.getPredicate().toUpperCase() : "";
        String predB = claimB.getPredicate() != null ? claimB.getPredicate().toUpperCase() : "";

        if (predA.equals(predB) && !predA.isBlank()) {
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
                        .explanation(String.format("Direct polarity conflict: one source affirms '%s %s' while another source explicitly denies it.",
                                claimA.getSubjectId(), predA))
                        .status("OPEN")
                        .build());
            }
        }

        return Optional.empty();
    }
}
