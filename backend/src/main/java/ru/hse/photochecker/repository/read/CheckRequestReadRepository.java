package ru.hse.photochecker.repository.read;

import java.util.Optional;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import ru.hse.photochecker.dto.CheckRequestRecord;

@Mapper
public interface CheckRequestReadRepository {

    String COLUMNS = """
            id, client_system_id, source, created_at, finished_at, duration_ms, status, overall,
            checks, llm_checks, local_checks, error_message, photo_ref, photo_sha256, file_name, file_size,
            content_type, llm_model, llm_request_id, client_ip
            """;

    @Select("SELECT " + COLUMNS + " FROM check_request WHERE id = #{id}")
    Optional<CheckRequestRecord> findById(@Param("id") UUID id);

    /** Запрос, выполненный указанной системой (чужие не видны). */
    @Select("SELECT " + COLUMNS + " FROM check_request WHERE id = #{id} AND client_system_id = #{systemId}")
    Optional<CheckRequestRecord> findByIdAndSystem(@Param("id") UUID id, @Param("systemId") long systemId);
}
