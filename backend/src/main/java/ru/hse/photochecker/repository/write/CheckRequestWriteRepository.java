package ru.hse.photochecker.repository.write;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

import ru.hse.photochecker.dto.CheckRequestRecord;

@Mapper
public interface CheckRequestWriteRepository {

    @Insert("""
            INSERT INTO check_request (id, client_system_id, source, created_at, finished_at, duration_ms, status, overall,
                checks, llm_checks, local_checks, error_message, photo_ref, photo_sha256, file_name, file_size,
                content_type, llm_model, llm_request_id, client_ip)
            VALUES (#{id}, #{clientSystemId}, #{source}, #{createdAt}, #{finishedAt}, #{durationMs}, #{status}, #{overall},
                #{checks}, #{llmChecks}, #{localChecks}, #{errorMessage}, #{photoRef}, #{photoSha256}, #{fileName}, #{fileSize},
                #{contentType}, #{llmModel}, #{llmRequestId}, #{clientIp})
            """)
    void insert(CheckRequestRecord record);
}
