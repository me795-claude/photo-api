package ru.hse.photochecker.repository.write;

import java.time.Instant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ClientSystemWriteRepository {

    @Select("""
            INSERT INTO client_system (code, name, description, contact, rate_limit_per_min,
                                       secret_hash, secret_prefix, secret_rotated_at)
            VALUES (#{code}, #{name}, #{description}, #{contact}, #{rateLimit}, #{secretHash}, #{secretPrefix}, #{at})
            RETURNING id
            """)
    long insert(@Param("code") String code, @Param("name") String name, @Param("description") String description,
                @Param("contact") String contact, @Param("rateLimit") int rateLimit,
                @Param("secretHash") String secretHash, @Param("secretPrefix") String secretPrefix,
                @Param("at") Instant at);

    @Update("""
            UPDATE client_system SET name = #{name}, description = #{description}, contact = #{contact},
                   rate_limit_per_min = #{rateLimit}, updated_at = now()
            WHERE id = #{id}
            """)
    int update(@Param("id") long id, @Param("name") String name, @Param("description") String description,
               @Param("contact") String contact, @Param("rateLimit") int rateLimit);

    @Update("UPDATE client_system SET is_active = #{active}, updated_at = now() WHERE id = #{id}")
    int setActive(@Param("id") long id, @Param("active") boolean active);

    @Update("""
            UPDATE client_system SET secret_hash = #{secretHash}, secret_prefix = #{secretPrefix},
                   secret_rotated_at = #{at}, updated_at = now()
            WHERE id = #{id}
            """)
    int setSecret(@Param("id") long id, @Param("secretHash") String secretHash,
                  @Param("secretPrefix") String secretPrefix, @Param("at") Instant at);
}
