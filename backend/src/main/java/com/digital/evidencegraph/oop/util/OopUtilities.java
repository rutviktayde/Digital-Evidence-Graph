package com.digital.evidencegraph.oop.util;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.*;
import java.util.Optional;
import java.util.function.Function;

/**
 * OOP Module: Custom Exception Hierarchy, Generics (Templates), and Serialization.
 */
public class OopUtilities {

    // --- Custom Exception Hierarchy ---
    public static class EvidenceGraphException extends RuntimeException {
        public EvidenceGraphException(String message) { super(message); }
        public EvidenceGraphException(String message, Throwable cause) { super(message, cause); }
    }

    public static class DocumentExtractionException extends EvidenceGraphException {
        public DocumentExtractionException(String message) { super(message); }
        public DocumentExtractionException(String message, Throwable cause) { super(message, cause); }
    }

    public static class ConflictDetectionException extends EvidenceGraphException {
        public ConflictDetectionException(String message) { super(message); }
    }

    public static class GraphTraversalException extends EvidenceGraphException {
        public GraphTraversalException(String message) { super(message); }
    }

    // --- Generic Template: Result<T> Monad ---
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Result<T> implements Serializable {
        private boolean success;
        private T data;
        private String errorMessage;

        public static <T> Result<T> ok(T data) {
            return new Result<>(true, data, null);
        }

        public static <T> Result<T> fail(String errorMessage) {
            return new Result<>(false, null, errorMessage);
        }

        public <R> Result<R> map(Function<T, R> mapper) {
            if (success && data != null) {
                return Result.ok(mapper.apply(data));
            }
            return Result.fail(errorMessage);
        }

        public Optional<T> toOptional() {
            return success ? Optional.ofNullable(data) : Optional.empty();
        }
    }

    // --- Java File Serialization Engine ---
    public static class ObjectSerializer {
        public static byte[] serialize(Serializable obj) throws IOException {
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                 ObjectOutputStream oos = new ObjectOutputStream(baos)) {
                oos.writeObject(obj);
                oos.flush();
                return baos.toByteArray();
            }
        }

        @SuppressWarnings("unchecked")
        public static <T extends Serializable> T deserialize(byte[] bytes) throws IOException, ClassNotFoundException {
            try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
                 ObjectInputStream ois = new ObjectInputStream(bais)) {
                return (T) ois.readObject();
            }
        }
    }
}
