package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class FunctionalPredicateConflictRule implements ConflictRule {

    private static final Set<String> FUNCTIONAL_PREDICATES = Set.of(
            "CEO_OF", "CHIEF_EXECUTIVE", "FOUNDED_ON", "BORN_ON", "BORN_IN",
            "DIED_ON", "ACQUIRED_BY", "LAUNCH_DATE", "HEADQUARTERED_IN"
    );

    @Override
    public String getRuleId() {
        return "FunctionalPredicateRule";
    }

    @Override
    public String getDescription() {
        return "Identifies contradictions where a single-valued relationship (e.g. CEO, Founding Date) is assigned conflicting values.";
    }

    @Override
    public Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context) {
        if (claimA.getId() != null && claimA.getId().equals(claimB.getId())) {
            return Optional.empty();
        }

        // Must share same subject and functional predicate
        if (claimA.getSubjectId() == null || !claimA.getSubjectId().equals(claimB.getSubjectId())) {
            return Optional.empty();
        }

        String predA = claimA.getPredicate() != null ? claimA.getPredicate().toUpperCase() : "";
        String predB = claimB.getPredicate() != null ? claimB.getPredicate().toUpperCase() : "";

        if (!predA.equals(predB) || !FUNCTIONAL_PREDICATES.contains(predA)) {
            return Optional.empty();
        }

        // Check if object entity or value differs
        boolean objectsDiffer = false;
        if (claimA.getObjectId() != null && claimB.getObjectId() != null) {
            objectsDiffer = !claimA.getObjectId().equalsIgnoreCase(claimB.getObjectId());
        } else if (claimA.getText() != null && claimB.getText() != null) {
            objectsDiffer = !claimA.getText().trim().equalsIgnoreCase(claimB.getText().trim());
        }

        if (objectsDiffer) {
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
                    .explanation(String.format("Single-valued predicate '%s' has conflicting assertions: '%s' vs '%s'",
                            predA, claimA.getText(), claimB.getText()))
                    .status("OPEN")
                    .build());
        }

        return Optional.empty();
    }
}
