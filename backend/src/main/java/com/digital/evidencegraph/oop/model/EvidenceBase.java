package com.digital.evidencegraph.oop.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.io.Serializable;

/**
 * OOP Module: Abstract Base Class for Evidence demonstrating polymorphic weight calculations.
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public abstract class EvidenceBase implements Serializable {

    private String id;
    private String claimId;
    private String documentId;
    private double score;
    private String excerpt;

    public abstract String getEvidenceKind();
    public abstract double calculateImpact(double baseConfidence);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class SupportingEvidenceModel extends EvidenceBase {
        @Override
        public String getEvidenceKind() { return "SUPPORTS"; }

        @Override
        public double calculateImpact(double baseConfidence) {
            // Bayesian reinforcement: increases confidence
            return Math.min(1.0, baseConfidence + (1.0 - baseConfidence) * (getScore() * 0.5));
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class ContradictingEvidenceModel extends EvidenceBase {
        @Override
        public String getEvidenceKind() { return "CONTRADICTS"; }

        @Override
        public double calculateImpact(double baseConfidence) {
            // Contradiction penalty: reduces confidence significantly
            return Math.max(0.0, baseConfidence - (baseConfidence * getScore() * 0.7));
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    public static class NeutralEvidenceModel extends EvidenceBase {
        @Override
        public String getEvidenceKind() { return "NEUTRAL"; }

        @Override
        public double calculateImpact(double baseConfidence) {
            return baseConfidence; // No change
        }
    }
}
