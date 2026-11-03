package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.dbms.service.SqlReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/dbms")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class DbmsReportController {

    private final SqlReportService reportService;
    private final SqlMirrorService mirrorService;

    @GetMapping("/reports/{projectId}")
    public ResponseEntity<SqlReportService.DbmsReportResponse> getProjectReports(@PathVariable String projectId) {
        return ResponseEntity.ok(reportService.generateComprehensiveReport(projectId));
    }

    @GetMapping(value = "/schema", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getRelationalSchemaDdl() {
        return ResponseEntity.ok(mirrorService.generateSchemaDdl());
    }

    @GetMapping(value = "/dump/{projectId}", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getSqlDump(@PathVariable String projectId) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=project_" + projectId + "_dump.sql");
        return ResponseEntity.ok()
                .headers(headers)
                .body(mirrorService.generateSqlDump(projectId));
    }
}
