package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class FunctionalPredicateConflictRule implements ConflictRule {

    private static final Map<String, String> FUNCTIONAL_PREDICATE_CANONICAL = Map.ofEntries(
            Map.entry("CEO_OF", "CEO_OF"),
            Map.entry("IS_CEO_OF", "CEO_OF"),
            Map.entry("CHIEF_EXECUTIVE", "CEO_OF"),
            Map.entry("CHIEF_EXECUTIVE_OF", "CEO_OF"),
            Map.entry("FOUNDED_ON", "FOUNDED_ON"),
            Map.entry("FOUNDED_IN", "FOUNDED_ON"),
            Map.entry("BORN_ON", "BORN_ON"),
            Map.entry("DATE_OF_BIRTH", "BORN_ON"),
            Map.entry("BORN_IN", "BORN_IN"),
            Map.entry("DIED_ON", "DIED_ON"),
            Map.entry("ACQUIRED_BY", "ACQUIRED_BY"),
            Map.entry("PURCHASED_BY", "ACQUIRED_BY"),
            Map.entry("LAUNCH_DATE", "LAUNCH_DATE"),
            Map.entry("SCHEDULED_FOR", "LAUNCH_DATE"),
            Map.entry("LAUNCHED_ON", "LAUNCH_DATE"),
            Map.entry("HEADQUARTERED_IN", "HEADQUARTERED_IN"),
            Map.entry("BASED_IN", "HEADQUARTERED_IN"),
            Map.entry("PURCHASE_PRICE", "PURCHASE_PRICE"),
            Map.entry("VALUATION", "VALUATION")
    );

    @Override
    public String getRuleId() {
        return "FunctionalPredicateRule";
    }

    @Override
    public String getDescription() {
        return "Identifies contradictions where a single-valued relationship (e.g. CEO, Founding Date, Launch Date, Headquarters) is assigned conflicting values.";
    }

    @Override
    public Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context) {
        if (claimA.getId() != null && claimA.getId().equals(claimB.getId())) {
            return Optional.empty();
        }

        if (claimA.getSubjectId() == null || !claimA.getSubjectId().equals(claimB.getSubjectId())) {
            return Optional.empty();
        }

        String rawPredA = claimA.getPredicate() != null ? claimA.getPredicate().trim().toUpperCase().replace(' ', '_') : "";
        String rawPredB = claimB.getPredicate() != null ? claimB.getPredicate().trim().toUpperCase().replace(' ', '_') : "";

        String predA = FUNCTIONAL_PREDICATE_CANONICAL.get(rawPredA);
        String predB = FUNCTIONAL_PREDICATE_CANONICAL.get(rawPredB);

        if (predA == null || !predA.equals(predB)) {
            return Optional.empty();
        }

        // Ignore negated claims here (handled by PolarityConflictRule)
        if ("NEGATIVE".equalsIgnoreCase(claimA.getPolarity()) || "NEGATIVE".equalsIgnoreCase(claimB.getPolarity())) {
            return Optional.empty();
        }

        boolean objectsDiffer = false;
        if (claimA.getObjectId() != null && claimB.getObjectId() != null) {
            objectsDiffer = !claimA.getObjectId().equalsIgnoreCase(claimB.getObjectId());
        } else {
            String valA = extractComparableValue(claimA);
            String valB = extractComparableValue(claimB);
            if (valA != null && valB != null) {
                objectsDiffer = !valA.equalsIgnoreCase(valB);
            }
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
                            predA, safeSnippet(claimA.getText()), safeSnippet(claimB.getText())))
                    .status("OPEN")
                    .build());
        }

        return Optional.empty();
    }

    private String extractComparableValue(Claim claim) {
        if (claim.getObjectId() != null && !claim.getObjectId().isBlank()) {
            return claim.getObjectId().trim();
        }
        if (claim.getObjectValue() != null && claim.getObjectValue().get("raw") != null) {
            String raw = String.valueOf(claim.getObjectValue().get("raw")).trim();
            if (!raw.isEmpty()) return raw;
        }
        if (claim.getTime() != null && claim.getTime().getStart() != null && !claim.getTime().getStart().isBlank()) {
            return claim.getTime().getStart().trim();
        }
        return claim.getText() != null ? claim.getText().trim() : null;
    }

    private String safeSnippet(String text) {
        if (text == null) return "";
        return text.length() > 120 ? text.substring(0, 117) + "..." : text;
    }
}
