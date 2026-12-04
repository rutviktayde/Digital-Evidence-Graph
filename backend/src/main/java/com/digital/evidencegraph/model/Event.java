package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Chronological investigative event correlated with participants, location,
 * source documents, claims, and verified evidence fragments.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "events")
@CompoundIndex(name = "project_event_time_idx", def = "{'projectId': 1, 'startTime': 1}")
public class Event {

    @Id
    private String id;

    private String projectId;

    private String runId;

    private String description;

    @Builder.Default
    private List<String> participantEntityIds = new ArrayList<>();

    @Builder.Default
    private List<String> participantNames = new ArrayList<>();

    private String locationEntityId;

    private String locationText;

    private String startTime;

    private String endTime;

    @Builder.Default
    private String timestampPrecision = "EXACT"; // YEAR | MONTH | DAY | EXACT | APPROXIMATE

    @Builder.Default
    private boolean approximateTime = false;

    private String rawTime;

    @Builder.Default
    private List<String> documentIds = new ArrayList<>();

    @Builder.Default
    private List<String> claimIds = new ArrayList<>();

    @Builder.Default
    private List<String> evidenceFragmentIds = new ArrayList<>();

    @Builder.Default
    private double confidence = 0.85;

    @Builder.Default
    private boolean hasTimelineInconsistency = false;

    private String timelineNote;

    @CreatedDate
    private Instant createdAt;
}
