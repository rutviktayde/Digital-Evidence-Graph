package com.digital.evidencegraph.service;

import com.mongodb.client.gridfs.model.GridFSFile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class GridFsStorageService {

    private final GridFsTemplate gridFsTemplate;

    public String storeFile(InputStream inputStream, String filename, String contentType, Map<String, Object> metadata) {
        Document metaDoc = new Document();
        if (metadata != null) {
            metadata.forEach(metaDoc::put);
        }
        ObjectId objectId = gridFsTemplate.store(inputStream, filename, contentType, metaDoc);
        log.info("Stored file {} in GridFS with ID {}", filename, objectId.toHexString());
        return objectId.toHexString();
    }

    public GridFsResource getFile(String gridfsId) {
        GridFSFile file = gridFsTemplate.findOne(new Query(Criteria.where("_id").is(new ObjectId(gridfsId))));
        if (file == null) {
            return null;
        }
        return gridFsTemplate.getResource(file);
    }

    public void deleteFile(String gridfsId) {
        if (gridfsId != null && !gridfsId.isBlank()) {
            gridFsTemplate.delete(new Query(Criteria.where("_id").is(new ObjectId(gridfsId))));
            log.info("Deleted file with GridFS ID {}", gridfsId);
        }
    }
}
