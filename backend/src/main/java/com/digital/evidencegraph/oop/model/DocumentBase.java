package com.digital.evidencegraph.oop.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.io.Serializable;

/**
 * OOP Module: Abstract Base Class for Documents demonstrating inheritance and polymorphism.
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public abstract class DocumentBase implements Serializable {

    private String id;
    private String title;
    private String format;
    private long sizeBytes;
    private double userWeight;

    public abstract String getFormatSpecificSummary();
    public abstract boolean validateFormat();
}
