package com.digital.evidencegraph.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@Configuration
@EnableMongoAuditing
public class MongoConfig {
    // Spring Boot auto-configures MongoTemplate and GridFsTemplate
    // from spring.data.mongodb.uri and spring.data.mongodb.gridfs.*
}
