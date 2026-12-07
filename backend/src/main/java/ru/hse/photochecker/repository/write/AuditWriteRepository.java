package ru.hse.photochecker.repository.write;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuditWriteRepository {

    @Insert("""
            INSERT INTO audit_log (user_id, action, object_type, object_id, details)
            VALUES (#{userId}, #{action}, #{objectType}, #{objectId}, CAST(#{detailsJson} AS jsonb))
            """)
    void insert(@Param("userId") Long userId, @Param("action") String action, @Param("objectType") String objectType,
                @Param("objectId") String objectId, @Param("detailsJson") String detailsJson);
}
