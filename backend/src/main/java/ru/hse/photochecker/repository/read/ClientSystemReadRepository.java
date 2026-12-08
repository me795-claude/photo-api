package ru.hse.photochecker.repository.read;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import ru.hse.photochecker.dto.ClientSystem;
import ru.hse.photochecker.dto.ClientSystemDto;
import ru.hse.photochecker.dto.SystemOptionDto;

@Mapper
public interface ClientSystemReadRepository {

    /** Поля карточки и число запросов с момента since (ТЗ, 7.1: «запросов за 30 дней»). */
    String DTO = """
            SELECT s.id, s.code, s.name, s.description, s.contact, s.is_active AS active, s.rate_limit_per_min,
                   s.secret_prefix, s.secret_rotated_at, s.created_at, s.updated_at,
                   (SELECT count(*) FROM check_request r
                     WHERE r.client_system_id = s.id AND r.created_at >= #{since}) AS requests30d,
                   (SELECT max(r.created_at) FROM check_request r WHERE r.client_system_id = s.id) AS last_request_at
            FROM client_system s
            """;

    @Select("""
            SELECT id, code, name, secret_hash, is_active AS active, rate_limit_per_min
            FROM client_system WHERE lower(code) = lower(#{code})
            """)
    Optional<ClientSystem> findByCode(String code);

    @Select(DTO + " ORDER BY s.is_active DESC, lower(s.name)")
    List<ClientSystemDto> findAll(@Param("since") Instant since);

    @Select(DTO + " WHERE s.id = #{id}")
    Optional<ClientSystemDto> findById(@Param("id") long id, @Param("since") Instant since);

    @Select("SELECT id, code, name, is_active AS active FROM client_system WHERE id = #{id}")
    Optional<SystemOptionDto> findOption(long id);

    @Select("SELECT id, code, name, is_active AS active FROM client_system ORDER BY lower(name)")
    List<SystemOptionDto> options();
}
