package ru.hse.photochecker.repository.write;

import java.time.Instant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import ru.hse.photochecker.dto.Role;

@Mapper
public interface UserWriteRepository {

    @Select("""
            INSERT INTO app_user (login, full_name, password_hash, role, must_change_password, created_by)
            VALUES (#{login}, #{fullName}, #{passwordHash}, #{role}, TRUE, #{createdBy})
            RETURNING id
            """)
    long insert(@Param("login") String login, @Param("fullName") String fullName,
                @Param("passwordHash") String passwordHash, @Param("role") Role role,
                @Param("createdBy") Long createdBy);

    @Update("UPDATE app_user SET full_name = #{fullName}, role = #{role} WHERE id = #{id}")
    int update(@Param("id") long id, @Param("fullName") String fullName, @Param("role") Role role);

    /** Новый пароль; mustChange = true для временного пароля. Сбрасывает блокировку входа. */
    @Update("""
            UPDATE app_user SET password_hash = #{passwordHash}, must_change_password = #{mustChange},
                   failed_attempts = 0, locked_until = NULL
            WHERE id = #{id}
            """)
    int updatePassword(@Param("id") long id, @Param("passwordHash") String passwordHash,
                       @Param("mustChange") boolean mustChange);

    @Update("UPDATE app_user SET is_active = #{active}, failed_attempts = 0, locked_until = NULL WHERE id = #{id}")
    int setActive(@Param("id") long id, @Param("active") boolean active);

    @Update("""
            UPDATE app_user SET failed_attempts = #{failedAttempts}, locked_until = #{lockedUntil}
            WHERE id = #{id}
            """)
    int updateFailedAttempts(@Param("id") long id, @Param("failedAttempts") int failedAttempts,
                             @Param("lockedUntil") Instant lockedUntil);

    @Update("UPDATE app_user SET failed_attempts = 0, locked_until = NULL, last_login_at = #{at} WHERE id = #{id}")
    int registerSuccessfulLogin(@Param("id") long id, @Param("at") Instant at);
}
