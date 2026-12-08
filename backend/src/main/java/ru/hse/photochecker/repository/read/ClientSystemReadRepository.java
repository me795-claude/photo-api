package ru.hse.photochecker.repository.read;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import ru.hse.photochecker.dto.ClientSystem;

@Mapper
public interface ClientSystemReadRepository {

    @Select("""
            SELECT id, code, name, secret_hash, is_active AS active, rate_limit_per_min
            FROM client_system WHERE lower(code) = lower(#{code})
            """)
    Optional<ClientSystem> findByCode(String code);
}
